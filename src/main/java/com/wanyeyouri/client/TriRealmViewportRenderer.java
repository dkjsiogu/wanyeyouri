package com.wanyeyouri.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.TriRealmSyncPayload;
import com.wanyeyouri.network.TriRealmSyncPayload.RealmEntitySnap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 「三界同观」三分屏实时 3D 渲染器：
 *
 * <ul>
 *   <li><b>左 1/3 屏</b>：真实 3D 下界（下界岩/玄武岩/熔岩湖/绯红雾天 + 真实下界生灵 + 同步剑气日炎特效）；</li>
 *   <li><b>中 1/3 屏</b>：原生实时 3D 主世界；</li>
 *   <li><b>右 1/3 屏</b>：真实 3D 末地（末地石/黑曜石柱/紫黑星空 + 真实末地生灵 + 同步剑气日炎特效）；</li>
 *   <li>三屏同坐标 `(X, Y, Z)`、同偏航/俯仰角丝滑联动，由橙黑「万业蜃楼」墨火裂隙竖边框精准分隔！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class TriRealmViewportRenderer {
    private static final Direction[] DIRS = Direction.values();

    private static final class CachedFace {
        final float x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3;
        final float u0, v0, u1, v1;
        final int r, g, b;

        CachedFace(float x0, float y0, float z0, float x1, float y1, float z1,
                   float x2, float y2, float z2, float x3, float y3, float z3,
                   float u0, float v0, float u1, float v1, int r, int g, int b) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0;
            this.x1 = x1; this.y1 = y1; this.z1 = z1;
            this.x2 = x2; this.y2 = y2; this.z2 = z2;
            this.x3 = x3; this.y3 = y3; this.z3 = z3;
            this.u0 = u0; this.v0 = v0; this.u1 = u1; this.v1 = v1;
            this.r = r; this.g = g; this.b = b;
        }
    }

    private static final class RealmScene {
        final byte realm;
        final List<CachedFace> faces;
        final List<RealmEntitySnap> entities;

        RealmScene(byte realm, List<CachedFace> faces, List<RealmEntitySnap> entities) {
            this.realm = realm;
            this.faces = faces;
            this.entities = entities;
        }
    }

    private static final class BlockUVSet {
        final float[][] uvs = new float[6][4]; // [dirOrdinal]{u0, v0, u1, v1}
        final boolean emissive;
        final boolean liquid;

        BlockUVSet(boolean emissive, boolean liquid) {
            this.emissive = emissive;
            this.liquid = liquid;
        }
    }

    private static volatile boolean active = false;
    private static final Map<Byte, RealmScene> SCENES = new HashMap<>();
    private static final Map<BlockState, BlockUVSet> UV_CACHE = new HashMap<>();
    private static final Map<String, Entity> DUMMY_ENTITIES = new HashMap<>();

    private TriRealmViewportRenderer() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void setClientActiveHint(boolean enabled) {
        active = enabled;
        if (!enabled) {
            SCENES.clear();
        }
    }

    public static int getLoadedFaceCount(byte realm) {
        RealmScene sc = SCENES.get(realm);
        return sc != null ? sc.faces.size() : 0;
    }

    public static void clearAll() {
        active = false;
        SCENES.clear();
        DUMMY_ENTITIES.clear();
    }

    public static void onPayload(TriRealmSyncPayload payload) {
        if (payload.realm() == TriRealmSyncPayload.REALM_DISABLE) {
            active = false;
            SCENES.clear();
            return;
        }
        active = true;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RealmScene built = buildSceneMesh(mc, payload);
        SCENES.put(payload.realm(), built);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            clearAll();
            UV_CACHE.clear();
        }
    }

    /** 在 GUI 之前将左 1/3（下界）与右 1/3（末地）实时 3D 渲染到主帧缓冲对应视口中！ */
    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        int fbW = mc.getWindow().getWidth();
        int fbH = mc.getWindow().getHeight();
        if (fbW < 30 || fbH < 30) return;

        int panelW = fbW / 3;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = level.getGameTime() + partial;
        Camera cam = mc.gameRenderer.getMainCamera();

        // 根据玩家当前所在维度决定左/右两屏对应哪两个维度（身处主世界时严格：左=下界，中=主世界，右=末地！）
        byte leftRealm;
        byte rightRealm;
        if (level.dimension().equals(Level.NETHER)) {
            leftRealm = TriRealmSyncPayload.REALM_OVERWORLD;
            rightRealm = TriRealmSyncPayload.REALM_END;
        } else if (level.dimension().equals(Level.END)) {
            leftRealm = TriRealmSyncPayload.REALM_NETHER;
            rightRealm = TriRealmSyncPayload.REALM_OVERWORLD;
        } else {
            leftRealm = TriRealmSyncPayload.REALM_NETHER;
            rightRealm = TriRealmSyncPayload.REALM_END;
        }

        RenderSystem.backupProjectionMatrix();
        Matrix4fStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushMatrix();

        try {
            // 左 1/3 屏：下界（或主世界）
            renderSideViewport(mc, cam, leftRealm, SCENES.get(leftRealm), 0, panelW, fbH, partial, time);
            // 右 1/3 屏：末地（或主世界）
            renderSideViewport(mc, cam, rightRealm, SCENES.get(rightRealm), fbW - panelW, panelW, fbH, partial, time);
        } finally {
            RenderSystem.disableScissor();
            GlStateManager._viewport(0, 0, fbW, fbH);
            RenderSystem.restoreProjectionMatrix();
            mvStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    /** 在三分屏交界处绘制「橙黑万业蜃楼」墨火裂隙竖边与极简三界名标！ */
    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        int xLeft = w / 3;
        int xRight = w - xLeft;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;

        // 1. 两条橙黑「万业蜃楼」风格次元裂隙竖分隔线
        drawDimensionalSeam(gg, xLeft, h, time);
        drawDimensionalSeam(gg, xRight, h, time + 3.7F);

        // 2. 顶部极简三界铭文（左=下界 | 中=主世界 | 右=末地，或随当前维度自适应）
        String leftKey, midKey, rightKey;
        int leftCol, midCol, rightCol;
        if (mc.level.dimension().equals(Level.NETHER)) {
            leftKey = "hud.wanyeyouri.realm_overworld"; leftCol = 0xFFEAEAEA;
            midKey = "hud.wanyeyouri.realm_nether";     midCol = 0xFFFF8844;
            rightKey = "hud.wanyeyouri.realm_end";      rightCol = 0xFFD9B8FF;
        } else if (mc.level.dimension().equals(Level.END)) {
            leftKey = "hud.wanyeyouri.realm_nether";    leftCol = 0xFFFF8844;
            midKey = "hud.wanyeyouri.realm_end";        midCol = 0xFFD9B8FF;
            rightKey = "hud.wanyeyouri.realm_overworld"; rightCol = 0xFFEAEAEA;
        } else {
            leftKey = "hud.wanyeyouri.realm_nether";    leftCol = 0xFFFF8844;
            midKey = "hud.wanyeyouri.realm_overworld";  midCol = 0xFFF2ECE4;
            rightKey = "hud.wanyeyouri.realm_end";      rightCol = 0xFFD9B8FF;
        }

        drawRealmTag(gg, mc, Component.translatable(leftKey), xLeft / 2, 10, leftCol);
        drawRealmTag(gg, mc, Component.translatable(midKey), w / 2, 10, midCol);
        drawRealmTag(gg, mc, Component.translatable(rightKey), xRight + (w - xRight) / 2, 10, rightCol);
    }

    private static void drawDimensionalSeam(GuiGraphics gg, int cx, int h, float time) {
        // 外层暖橙光晕
        gg.fill(cx - 5, 0, cx + 6, h, 0x38FF6A14);
        gg.fill(cx - 3, 0, cx + 4, h, 0x99FF8C24);
        // 内部漆黑狂草裂隙核心 + 两侧炽金刃边
        gg.fill(cx - 2, 0, cx + 3, h, 0xFF0A0406);
        gg.fill(cx - 3, 0, cx - 2, h, 0xFFE86E18);
        gg.fill(cx + 2, 0, cx + 3, h, 0xFFE86E18);
        // 动态跳动的黑墨枝刺与橙火飞点（呼应「万业蜃楼」橙黑画风！）
        int step = Math.max(14, h / 24);
        for (int y = 0; y < h; y += step) {
            float wave = Mth.sin(y * 0.09F - time * 0.25F);
            int dir = (y / step) % 2 == 0 ? 1 : -1;
            int len = 3 + (int) (Math.abs(wave) * 5.0F);
            int x0 = dir > 0 ? cx + 2 : cx - 2 - len;
            int x1 = dir > 0 ? cx + 2 + len : cx - 2;
            gg.fill(x0, y, x1, y + 2, 0xEE0B0407);
            gg.fill(x0, y + 2, x1, y + 3, 0xAAFF7A1C);
        }
    }

    private static void drawRealmTag(GuiGraphics gg, Minecraft mc, Component text, int centerX, int y, int color) {
        int tw = mc.font.width(text);
        int padX = 8;
        gg.fill(centerX - tw / 2 - padX, y - 3, centerX + tw / 2 + padX, y + 11, 0x990A0508);
        gg.fill(centerX - tw / 2 - padX, y + 11, centerX + tw / 2 + padX, y + 12, (color & 0x00FFFFFF) | 0xCC000000);
        gg.drawCenteredString(mc.font, text, centerX, y, color);
    }

    private static void renderSideViewport(Minecraft mc, Camera cam, byte realm, RealmScene scene,
                                           int vx, int panelW, int fbH, float partial, float time) {
        GlStateManager._viewport(vx, 0, panelW, fbH);
        RenderSystem.enableScissor(vx, 0, panelW, fbH);

        // 1. 清空该分屏区域的颜色与深度缓冲，并铺设专属维度氛围天空（下界绯红熔雾 / 末地深紫星渊 / 主世界晴空）
        float skyR, skyG, skyB;
        if (realm == TriRealmSyncPayload.REALM_NETHER) {
            skyR = 0.24F; skyG = 0.05F; skyB = 0.04F;
        } else if (realm == TriRealmSyncPayload.REALM_END) {
            skyR = 0.04F; skyG = 0.02F; skyB = 0.08F;
        } else {
            skyR = 0.48F; skyG = 0.67F; skyB = 0.95F;
        }
        RenderSystem.clearColor(skyR, skyG, skyB, 1.0F);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        drawBackdropGradient(realm, time);

        // 2. 配置与当前玩家视角严格同步的 3D 透视投影与相机视图矩阵！
        float aspect = Math.max(0.1F, panelW / (float) fbH);
        float fovRad = (float) Math.toRadians(Mth.clamp(mc.options.fov().get(), 55, 105));
        Matrix4f proj = new Matrix4f().setPerspective(fovRad, aspect, 0.05F, 256.0F);
        RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);

        float pitchRad = (float) Math.toRadians(cam.getXRot());
        float yawRad = (float) Math.toRadians(cam.getYRot() + 180.0F);
        Matrix4f viewRot = new Matrix4f().rotationX(pitchRad).rotateY(yawRad);

        Vec3 camPos = cam.getPosition();
        Matrix4fStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushMatrix();
        mvStack.identity();
        mvStack.mul(viewRot);
        RenderSystem.applyModelViewMatrix();

        // 3. 渲染该维度真实方块网格（真实 Minecraft BLOCK_ATLAS 贴图 + 方向阴影 + 维度雾色融合！）
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        if (scene != null && !scene.faces.isEmpty()) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
            BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            float cx = (float) camPos.x;
            float cy = (float) camPos.y;
            float cz = (float) camPos.z;
            for (CachedFace f : scene.faces) {
                float fx = f.x0 - cx, fy = f.y0 - cy, fz = f.z0 - cz;
                float dist = Mth.sqrt(fx * fx + fy * fy + fz * fz);
                float fog = Mth.clamp((dist - 10.0F) / 14.0F, 0.0F, 0.72F);
                int r = (int) Mth.lerp(fog, f.r, skyR * 255.0F);
                int g = (int) Mth.lerp(fog, f.g, skyG * 255.0F);
                int b = (int) Mth.lerp(fog, f.b, skyB * 255.0F);
                bb.addVertex(f.x0 - cx, f.y0 - cy, f.z0 - cz).setUv(f.u0, f.v1).setColor(r, g, b, 255);
                bb.addVertex(f.x1 - cx, f.y1 - cy, f.z1 - cz).setUv(f.u1, f.v1).setColor(r, g, b, 255);
                bb.addVertex(f.x2 - cx, f.y2 - cy, f.z2 - cz).setUv(f.u1, f.v0).setColor(r, g, b, 255);
                bb.addVertex(f.x3 - cx, f.y3 - cy, f.z3 - cz).setUv(f.u0, f.v0).setColor(r, g, b, 255);
            }
            MeshData mesh = bb.build();
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        }

        // 4. 渲染该维度的真实生灵模型（猪灵、恶魂、烈焰人、末影人等！）
        if (scene != null && !scene.entities.isEmpty() && mc.level != null) {
            renderRealmEntities(mc, mc.level, scene.entities, camPos);
        }

        // 5. 同步镜像渲染三界齐发的水墨斩痕、日炎柱与万业蜃楼特效！
        PoseStack vfxPose = new PoseStack();
        NirvanaWorldEffects.renderMirroredCombatVfx(vfxPose, mc.renderBuffers().bufferSource(), camPos, partial, time);

        mvStack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void drawBackdropGradient(byte realm, float time) {
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(-1, 1, -1, 1, -1, 1), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.identity();
        RenderSystem.applyModelViewMatrix();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        int topR, topG, topB, midR, midG, midB, botR, botG, botB;
        if (realm == TriRealmSyncPayload.REALM_NETHER) {
            topR = 36; topG = 8; topB = 8;
            midR = 98; midG = 22; midB = 14;
            botR = 148; botG = 46; botB = 18;
        } else if (realm == TriRealmSyncPayload.REALM_END) {
            topR = 8; topG = 5; topB = 18;
            midR = 24; midG = 14; midB = 46;
            botR = 12; botG = 8; botB = 26;
        } else {
            topR = 88; topG = 148; topB = 235;
            midR = 142; midG = 192; midB = 248;
            botR = 196; botG = 224; botB = 252;
        }

        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        bb.addVertex(-1, 0, 0).setColor(midR, midG, midB, 255);
        bb.addVertex(1, 0, 0).setColor(midR, midG, midB, 255);
        bb.addVertex(1, 1, 0).setColor(topR, topG, topB, 255);
        bb.addVertex(-1, 1, 0).setColor(topR, topG, topB, 255);

        bb.addVertex(-1, -1, 0).setColor(botR, botG, botB, 255);
        bb.addVertex(1, -1, 0).setColor(botR, botG, botB, 255);
        bb.addVertex(1, 0, 0).setColor(midR, midG, midB, 255);
        bb.addVertex(-1, 0, 0).setColor(midR, midG, midB, 255);

        // 末地专属：深邃紫黑星尘微光；下界专属：飘散炙热余烬光斑
        if (realm == TriRealmSyncPayload.REALM_END) {
            for (int i = 0; i < 42; i++) {
                float sx = ((i * 0.371F) % 1.0F) * 2.0F - 1.0F;
                float sy = ((i * 0.619F) % 1.0F) * 2.0F - 1.0F;
                float twinkle = 0.55F + 0.45F * Mth.sin(time * 0.12F + i * 2.3F);
                float sz = (i % 4 == 0) ? 0.014F : 0.008F;
                int a = (int) (195 * twinkle);
                bb.addVertex(sx - sz, sy - sz, 0).setColor(225, 200, 255, a);
                bb.addVertex(sx + sz, sy - sz, 0).setColor(225, 200, 255, a);
                bb.addVertex(sx + sz, sy + sz, 0).setColor(225, 200, 255, a);
                bb.addVertex(sx - sz, sy + sz, 0).setColor(225, 200, 255, a);
            }
        } else if (realm == TriRealmSyncPayload.REALM_NETHER) {
            for (int i = 0; i < 24; i++) {
                float sx = ((i * 0.413F + time * 0.002F) % 1.0F) * 2.0F - 1.0F;
                float sy = ((i * 0.289F + time * 0.008F) % 1.0F) * 2.0F - 1.0F;
                float sz = 0.012F;
                bb.addVertex(sx - sz, sy - sz, 0).setColor(255, 148, 42, 165);
                bb.addVertex(sx + sz, sy - sz, 0).setColor(255, 148, 42, 165);
                bb.addVertex(sx + sz, sy + sz, 0).setColor(255, 148, 42, 165);
                bb.addVertex(sx - sz, sy + sz, 0).setColor(255, 148, 42, 165);
            }
        }

        MeshData m = bb.build();
        if (m != null) {
            BufferUploader.drawWithShader(m);
        }
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void renderRealmEntities(Minecraft mc, ClientLevel level, List<RealmEntitySnap> entities, Vec3 camPos) {
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        for (RealmEntitySnap es : entities) {
            Entity dummy = DUMMY_ENTITIES.computeIfAbsent(es.entityTypeId(), id -> {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                if (rl == null) return null;
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
                return type.create(level);
            });
            if (dummy == null) continue;
            try {
                dummy.setYRot(es.yaw());
                dummy.yRotO = es.yaw();
                if (dummy instanceof LivingEntity lv) {
                    lv.yBodyRot = es.yaw();
                    lv.yBodyRotO = es.yaw();
                    lv.yHeadRot = es.yaw();
                    lv.yHeadRotO = es.yaw();
                }
                pose.pushPose();
                pose.translate(es.x() - camPos.x, es.y() - camPos.y, es.z() - camPos.z);
                var renderer = dispatcher.getRenderer(dummy);
                ((net.minecraft.client.renderer.entity.EntityRenderer) renderer)
                        .render(dummy, es.yaw(), 0.0F, pose, buf, LightTexture.FULL_BRIGHT);
                pose.popPose();
            } catch (Throwable ignored) {
            }
        }
        buf.endBatch();
    }

    /** 将服务端下发的 RLE 压缩维度方块快照解压并按面剔除生成轻量实时 3D 表面列表！ */
    private static RealmScene buildSceneMesh(Minecraft mc, TriRealmSyncPayload p) {
        int sx = p.sizeX(), sy = p.sizeY(), sz = p.sizeZ();
        int total = sx * sy * sz;
        if (total <= 0) {
            return new RealmScene(p.realm(), List.of(), p.entities());
        }

        BlockState[] pal = new BlockState[p.palette().length];
        boolean[] opaque = new boolean[pal.length];
        for (int i = 0; i < pal.length; i++) {
            BlockState st = Block.stateById(p.palette()[i]);
            pal[i] = st;
            opaque[i] = !st.isAir() && st.getFluidState().isEmpty() && st.canOcclude();
        }

        short[] grid = new short[total];
        int cursor = 0;
        int[] rle = p.rleRuns();
        for (int i = 0; i + 1 < rle.length && cursor < total; i += 2) {
            short idx = (short) Mth.clamp(rle[i], 0, pal.length - 1);
            int count = rle[i + 1];
            int end = Math.min(total, cursor + count);
            for (int k = cursor; k < end; k++) {
                grid[k] = idx;
            }
            cursor = end;
        }

        // 各维度专属色调氛围照明系数（让下界炽红幽邃、末地紫冷清澈、主世界自然通透！）
        float tintR, tintG, tintB;
        if (p.realm() == TriRealmSyncPayload.REALM_NETHER) {
            tintR = 1.05F; tintG = 0.78F; tintB = 0.72F;
        } else if (p.realm() == TriRealmSyncPayload.REALM_END) {
            tintR = 0.94F; tintG = 0.90F; tintB = 1.06F;
        } else {
            tintR = 1.0F; tintG = 1.0F; tintB = 1.0F;
        }

        BlockRenderDispatcher brd = mc.getBlockRenderer();
        List<CachedFace> faces = new ArrayList<>(4096);
        int strideY = sx * sz;

        for (int dy = 0; dy < sy; dy++) {
            int wy = p.originY() + dy;
            int yOff = dy * strideY;
            for (int dz = 0; dz < sz; dz++) {
                int wz = p.originZ() + dz;
                int zOff = yOff + dz * sx;
                for (int dx = 0; dx < sx; dx++) {
                    int palIdx = grid[zOff + dx];
                    if (palIdx == 0) continue;
                    BlockState st = pal[palIdx];
                    if (st.isAir()) continue;
                    BlockUVSet uvSet = getOrComputeBlockUV(mc, brd, st);
                    int wx = p.originX() + dx;

                    for (int d = 0; d < 6; d++) {
                        Direction dir = DIRS[d];
                        int nx = dx + dir.getStepX();
                        int ny = dy + dir.getStepY();
                        int nz = dz + dir.getStepZ();
                        if (nx >= 0 && nx < sx && ny >= 0 && ny < sy && nz >= 0 && nz < sz) {
                            int nIdx = grid[ny * strideY + nz * sx + nx];
                            if (opaque[nIdx]) continue;
                            if (uvSet.liquid && nIdx == palIdx) continue;
                        }
                        float shade = uvSet.emissive ? 1.0F : faceShade(dir);
                        int cr = (int) Mth.clamp(255.0F * shade * (uvSet.emissive ? 1.0F : tintR), 0, 255);
                        int cg = (int) Mth.clamp(255.0F * shade * (uvSet.emissive ? 1.0F : tintG), 0, 255);
                        int cb = (int) Mth.clamp(255.0F * shade * (uvSet.emissive ? 1.0F : tintB), 0, 255);
                        // 树叶/草地顶面微绿修正（主世界快照）
                        if (st.is(Blocks.GRASS_BLOCK) && dir == Direction.UP) {
                            cr = (int) (cr * 0.56F); cg = (int) (cg * 0.88F); cb = (int) (cb * 0.42F);
                        } else if (st.is(Blocks.WATER)) {
                            cr = (int) (cr * 0.28F); cg = (int) (cg * 0.55F); cb = (int) (cb * 0.96F);
                        }
                        float[] uv = uvSet.uvs[d];
                        faces.add(makeFace(wx, wy, wz, dir, uv[0], uv[1], uv[2], uv[3], cr, cg, cb));
                    }
                }
            }
        }
        return new RealmScene(p.realm(), faces, p.entities());
    }

    private static float faceShade(Direction d) {
        return switch (d) {
            case UP -> 1.00F;
            case DOWN -> 0.54F;
            case NORTH, SOUTH -> 0.80F;
            case EAST, WEST -> 0.68F;
        };
    }

    private static CachedFace makeFace(float x, float y, float z, Direction dir,
                                       float u0, float v0, float u1, float v1,
                                       int r, int g, int b) {
        return switch (dir) {
            case UP -> new CachedFace(
                    x, y + 1, z + 1, x + 1, y + 1, z + 1, x + 1, y + 1, z, x, y + 1, z,
                    u0, v0, u1, v1, r, g, b);
            case DOWN -> new CachedFace(
                    x, y, z, x + 1, y, z, x + 1, y, z + 1, x, y, z + 1,
                    u0, v0, u1, v1, r, g, b);
            case NORTH -> new CachedFace(
                    x + 1, y, z, x, y, z, x, y + 1, z, x + 1, y + 1, z,
                    u0, v0, u1, v1, r, g, b);
            case SOUTH -> new CachedFace(
                    x, y, z + 1, x + 1, y, z + 1, x + 1, y + 1, z + 1, x, y + 1, z + 1,
                    u0, v0, u1, v1, r, g, b);
            case WEST -> new CachedFace(
                    x, y, z, x, y, z + 1, x, y + 1, z + 1, x, y + 1, z,
                    u0, v0, u1, v1, r, g, b);
            case EAST -> new CachedFace(
                    x + 1, y, z + 1, x + 1, y, z, x + 1, y + 1, z, x + 1, y + 1, z + 1,
                    u0, v0, u1, v1, r, g, b);
        };
    }

    @SuppressWarnings("deprecation")
    private static BlockUVSet getOrComputeBlockUV(Minecraft mc, BlockRenderDispatcher brd, BlockState state) {
        BlockUVSet cached = UV_CACHE.get(state);
        if (cached != null) return cached;

        boolean isLava = state.is(Blocks.LAVA);
        boolean isWater = state.is(Blocks.WATER);
        boolean liquid = isLava || isWater;
        boolean emissive = isLava || state.getLightEmission() >= 7
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.GLOWSTONE) || state.is(Blocks.SHROOMLIGHT);
        BlockUVSet set = new BlockUVSet(emissive, liquid);

        TextureAtlasSprite fallback;
        if (isLava) {
            fallback = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                    .apply(ResourceLocation.withDefaultNamespace("block/lava_still"));
        } else if (isWater) {
            fallback = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                    .apply(ResourceLocation.withDefaultNamespace("block/water_still"));
        } else {
            BakedModel model = brd.getBlockModel(state);
            fallback = model.getParticleIcon();
        }

        BakedModel model = liquid ? null : brd.getBlockModel(state);
        RandomSource rng = RandomSource.create(42L);
        for (int d = 0; d < 6; d++) {
            TextureAtlasSprite sp = fallback;
            if (model != null) {
                List<BakedQuad> quads = model.getQuads(state, DIRS[d], rng);
                if (!quads.isEmpty()) {
                    sp = quads.get(0).getSprite();
                } else {
                    List<BakedQuad> gen = model.getQuads(state, null, rng);
                    if (!gen.isEmpty()) {
                        sp = gen.get(0).getSprite();
                    }
                }
            }
            set.uvs[d][0] = sp.getU0();
            set.uvs[d][1] = sp.getV0();
            set.uvs[d][2] = sp.getU1();
            set.uvs[d][3] = sp.getV1();
        }

        UV_CACHE.put(state, set);
        return set;
    }
}
