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
 * 「三界同观」沉浸式传送门级三分屏实时 3D 渲染器 + 鼠标悬停跃迁高亮。
 *
 * <ul>
 *   <li>45×27×45 深邃体素视域 + 柔和径向大气雾化融合（无切块感！）；</li>
 *   <li>下界呈现真实开阔熔岩海大洞窟，末地固定锚定在末地传送门主岛黑曜石柱环带（含黑曜石柱、末影水晶、末影人）；</li>
 *   <li>支持按住 {@code Alt} 或鼠标中键释放光标，直接移至左/右屏点击跃迁入该真实世界！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class TriRealmViewportRenderer {
    private static final Direction[] DIRS = Direction.values();

    private static final class CachedFace {
        final float x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3;
        final float u0, v0, u1, v1;
        final int r, g, b;
        final boolean emissive;

        CachedFace(float x0, float y0, float z0, float x1, float y1, float z1,
                   float x2, float y2, float z2, float x3, float y3, float z3,
                   float u0, float v0, float u1, float v1, int r, int g, int b, boolean emissive) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0;
            this.x1 = x1; this.y1 = y1; this.z1 = z1;
            this.x2 = x2; this.y2 = y2; this.z2 = z2;
            this.x3 = x3; this.y3 = y3; this.z3 = z3;
            this.u0 = u0; this.v0 = v0; this.u1 = u1; this.v1 = v1;
            this.r = r; this.g = g; this.b = b;
            this.emissive = emissive;
        }
    }

    private static final class RealmScene {
        final byte realm;
        final double camOffsetX, camOffsetY, camOffsetZ;
        final List<CachedFace> faces;
        final List<RealmEntitySnap> entities;

        RealmScene(byte realm, double offX, double offY, double offZ,
                   List<CachedFace> faces, List<RealmEntitySnap> entities) {
            this.realm = realm;
            this.camOffsetX = offX;
            this.camOffsetY = offY;
            this.camOffsetZ = offZ;
            this.faces = faces;
            this.entities = entities;
        }
    }

    private static final class BlockUVSet {
        final float[][] uvs = new float[6][4];
        final boolean emissive;
        final boolean liquid;

        BlockUVSet(boolean emissive, boolean liquid) {
            this.emissive = emissive;
            this.liquid = liquid;
        }
    }

    private static volatile boolean active = false;
    /** 当前鼠标悬停高亮的面板（-1=无, 0=左屏, 1=中屏, 2=右屏），由 TriRealmLeapScreen 驱动！ */
    private static volatile int hoveredPanel = -1;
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
            hoveredPanel = -1;
        }
    }

    public static void setHoveredPanel(int panel) {
        hoveredPanel = panel;
    }

    public static int getLoadedFaceCount(byte realm) {
        RealmScene sc = SCENES.get(realm);
        return sc != null ? sc.faces.size() : 0;
    }

    /** 根据当前所在维度返回左/中/右三个面板分别对应的 REALM 常量。 */
    public static byte[] currentPanelRealms(ClientLevel level) {
        if (level == null || level.dimension().equals(Level.OVERWORLD)) {
            return new byte[]{TriRealmSyncPayload.REALM_NETHER, TriRealmSyncPayload.REALM_OVERWORLD, TriRealmSyncPayload.REALM_END};
        } else if (level.dimension().equals(Level.NETHER)) {
            return new byte[]{TriRealmSyncPayload.REALM_OVERWORLD, TriRealmSyncPayload.REALM_NETHER, TriRealmSyncPayload.REALM_END};
        } else {
            return new byte[]{TriRealmSyncPayload.REALM_NETHER, TriRealmSyncPayload.REALM_END, TriRealmSyncPayload.REALM_OVERWORLD};
        }
    }

    public static String realmLangKey(byte realm) {
        return switch (realm) {
            case TriRealmSyncPayload.REALM_NETHER -> "hud.wanyeyouri.realm_nether";
            case TriRealmSyncPayload.REALM_END -> "hud.wanyeyouri.realm_end";
            default -> "hud.wanyeyouri.realm_overworld";
        };
    }

    public static int realmAccentColor(byte realm) {
        return switch (realm) {
            case TriRealmSyncPayload.REALM_NETHER -> 0xFFFF7A30;
            case TriRealmSyncPayload.REALM_END -> 0xFFD4AEFF;
            default -> 0xFFF4EFE6;
        };
    }

    public static void clearAll() {
        active = false;
        hoveredPanel = -1;
        SCENES.clear();
        DUMMY_ENTITIES.clear();
    }

    public static void onPayload(TriRealmSyncPayload payload) {
        if (payload.realm() == TriRealmSyncPayload.REALM_DISABLE) {
            active = false;
            SCENES.clear();
            hoveredPanel = -1;
            return;
        }
        active = true;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        SCENES.put(payload.realm(), buildSceneMesh(mc, payload));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            clearAll();
            UV_CACHE.clear();
        }
    }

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
        byte[] realms = currentPanelRealms(level);

        RenderSystem.backupProjectionMatrix();
        Matrix4fStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushMatrix();

        try {
            renderSideViewport(mc, cam, realms[0], SCENES.get(realms[0]), 0, panelW, fbH, partial, time);
            renderSideViewport(mc, cam, realms[2], SCENES.get(realms[2]), fbW - panelW, panelW, fbH, partial, time);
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
        byte[] realms = currentPanelRealms(mc.level);

        // 1. 若处于鼠标点选跃迁态，对悬停面板渲染醒目炽金/绯红/紫曜发光边框与跃迁提示！
        int hov = hoveredPanel;
        if (hov == 0 || hov == 1 || hov == 2) {
            int px0 = hov == 0 ? 0 : (hov == 1 ? xLeft : xRight);
            int px1 = hov == 0 ? xLeft : (hov == 1 ? xRight : w);
            int accent = realmAccentColor(realms[hov]);
            int glowBg = (accent & 0x00FFFFFF) | 0x1E000000;
            int border = (accent & 0x00FFFFFF) | 0xEE000000;
            gg.fill(px0, 0, px1, h, glowBg);
            gg.fill(px0, 0, px1, 3, border);
            gg.fill(px0, h - 3, px1, h, border);
            gg.fill(px0, 0, px0 + 3, h, border);
            gg.fill(px1 - 3, 0, px1, h, border);

            Component prompt = hov == 1
                    ? Component.translatable("hud.wanyeyouri.realm_current", Component.translatable(realmLangKey(realms[hov])))
                    : Component.translatable("hud.wanyeyouri.realm_click_leap", Component.translatable(realmLangKey(realms[hov])));
            int cx = (px0 + px1) / 2;
            int cy = h / 2;
            int tw = mc.font.width(prompt);
            gg.fill(cx - tw / 2 - 12, cy - 10, cx + tw / 2 + 12, cy + 12, 0xCC0A0508);
            gg.fill(cx - tw / 2 - 12, cy + 11, cx + tw / 2 + 12, cy + 13, border);
            gg.drawCenteredString(mc.font, prompt, cx, cy - 3, accent);
        }

        // 2. 两条橙黑「万业蜃楼」风格次元裂隙竖分隔线
        drawDimensionalSeam(gg, xLeft, h, time);
        drawDimensionalSeam(gg, xRight, h, time + 3.7F);

        // 3. 顶部极简三界铭文
        drawRealmTag(gg, mc, Component.translatable(realmLangKey(realms[0])), xLeft / 2, 10, realmAccentColor(realms[0]), hov == 0);
        drawRealmTag(gg, mc, Component.translatable(realmLangKey(realms[1])), w / 2, 10, realmAccentColor(realms[1]), hov == 1);
        drawRealmTag(gg, mc, Component.translatable(realmLangKey(realms[2])), xRight + (w - xRight) / 2, 10, realmAccentColor(realms[2]), hov == 2);

        // 4. 极简底部交互微提示（仅非隐藏 GUI 且未打开选界屏幕时显示）
        if (!mc.options.hideGui && !(mc.screen instanceof TriRealmLeapScreen)) {
            Component hint = Component.translatable("hud.wanyeyouri.trirealm_hint");
            int tw = mc.font.width(hint);
            gg.fill(w / 2 - tw / 2 - 8, 25, w / 2 + tw / 2 + 8, 37, 0x77090508);
            gg.drawCenteredString(mc.font, hint, w / 2, 27, 0xFFD9C7B0);
        }
    }

    private static void drawDimensionalSeam(GuiGraphics gg, int cx, int h, float time) {
        gg.fill(cx - 5, 0, cx + 6, h, 0x38FF6A14);
        gg.fill(cx - 3, 0, cx + 4, h, 0x99FF8C24);
        gg.fill(cx - 2, 0, cx + 3, h, 0xFF0A0406);
        gg.fill(cx - 3, 0, cx - 2, h, 0xFFE86E18);
        gg.fill(cx + 2, 0, cx + 3, h, 0xFFE86E18);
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

    private static void drawRealmTag(GuiGraphics gg, Minecraft mc, Component text, int centerX, int y, int color, boolean highlight) {
        int tw = mc.font.width(text);
        int padX = highlight ? 12 : 9;
        gg.fill(centerX - tw / 2 - padX, y - 3, centerX + tw / 2 + padX, y + 11, highlight ? 0xDD1A0B0E : 0x990A0508);
        gg.fill(centerX - tw / 2 - padX, y + 11, centerX + tw / 2 + padX, y + (highlight ? 13 : 12), (color & 0x00FFFFFF) | 0xEE000000);
        gg.drawCenteredString(mc.font, text, centerX, y, color);
    }

    private static void renderSideViewport(Minecraft mc, Camera cam, byte realm, RealmScene scene,
                                           int vx, int panelW, int fbH, float partial, float time) {
        GlStateManager._viewport(vx, 0, panelW, fbH);
        RenderSystem.enableScissor(vx, 0, panelW, fbH);

        float skyR, skyG, skyB;
        if (realm == TriRealmSyncPayload.REALM_NETHER) {
            skyR = 0.28F; skyG = 0.06F; skyB = 0.04F;
        } else if (realm == TriRealmSyncPayload.REALM_END) {
            skyR = 0.045F; skyG = 0.025F; skyB = 0.10F;
        } else {
            skyR = 0.50F; skyG = 0.70F; skyB = 0.96F;
        }
        RenderSystem.clearColor(skyR, skyG, skyB, 1.0F);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        drawBackdropGradient(realm, time);

        float aspect = Math.max(0.1F, panelW / (float) fbH);
        float fovRad = (float) Math.toRadians(Mth.clamp(mc.options.fov().get(), 58, 105));
        Matrix4f proj = new Matrix4f().setPerspective(fovRad, aspect, 0.05F, 256.0F);
        RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);

        float pitchRad = (float) Math.toRadians(cam.getXRot());
        float yawRad = (float) Math.toRadians(cam.getYRot() + 180.0F);
        Matrix4f viewRot = new Matrix4f().rotationX(pitchRad).rotateY(yawRad);

        Vec3 nativeCam = cam.getPosition();
        Vec3 realmCam = scene != null
                ? nativeCam.add(scene.camOffsetX, scene.camOffsetY, scene.camOffsetZ)
                : nativeCam;

        Matrix4fStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushMatrix();
        mvStack.identity();
        mvStack.mul(viewRot);
        RenderSystem.applyModelViewMatrix();

        // 渲染真实维度 45×27×45 沉浸式体素网格（带柔和距离雾化融合，彻底消除切块边界！）
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        if (scene != null && !scene.faces.isEmpty()) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
            BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            float cx = (float) realmCam.x;
            float cy = (float) realmCam.y;
            float cz = (float) realmCam.z;
            float fogStart = realm == TriRealmSyncPayload.REALM_END ? 17.5F : 11.5F;
            float fogSpan = realm == TriRealmSyncPayload.REALM_END ? 14.0F : 13.0F;
            for (CachedFace f : scene.faces) {
                float fx = f.x0 - cx, fy = f.y0 - cy, fz = f.z0 - cz;
                float dist = Mth.sqrt(fx * fx + fy * fy + fz * fz);
                float fog = f.emissive
                        ? Mth.clamp((dist - 20.0F) / 14.0F, 0.0F, 0.40F)
                        : Mth.clamp((dist - fogStart) / fogSpan, 0.0F, 0.85F);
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

        // 渲染真实维度生灵与末影水晶
        if (scene != null && !scene.entities.isEmpty() && mc.level != null) {
            renderRealmEntities(mc, mc.level, scene.entities, realmCam);
        }

        // 同步镜像渲染三界齐发的水墨斩痕、日炎柱与蜃楼特效（相对 nativeCam 精确重合！）
        PoseStack vfxPose = new PoseStack();
        NirvanaWorldEffects.renderMirroredCombatVfx(vfxPose, mc.renderBuffers().bufferSource(), nativeCam, partial, time);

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
            topR = 44; topG = 9; topB = 8;
            midR = 112; midG = 26; midB = 14;
            botR = 178; botG = 58; botB = 20;
        } else if (realm == TriRealmSyncPayload.REALM_END) {
            topR = 8; topG = 5; topB = 22;
            midR = 28; midG = 14; midB = 56;
            botR = 14; botG = 8; botB = 30;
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

        if (realm == TriRealmSyncPayload.REALM_END) {
            for (int i = 0; i < 64; i++) {
                float sx = ((i * 0.371F) % 1.0F) * 2.0F - 1.0F;
                float sy = ((i * 0.619F) % 1.0F) * 2.0F - 1.0F;
                float twinkle = 0.55F + 0.45F * Mth.sin(time * 0.14F + i * 2.3F);
                float sz = (i % 5 == 0) ? 0.015F : 0.008F;
                int a = (int) (210 * twinkle);
                bb.addVertex(sx - sz, sy - sz, 0).setColor(225, 198, 255, a);
                bb.addVertex(sx + sz, sy - sz, 0).setColor(225, 198, 255, a);
                bb.addVertex(sx + sz, sy + sz, 0).setColor(225, 198, 255, a);
                bb.addVertex(sx - sz, sy + sz, 0).setColor(225, 198, 255, a);
            }
        } else if (realm == TriRealmSyncPayload.REALM_NETHER) {
            for (int i = 0; i < 32; i++) {
                float sx = ((i * 0.413F + time * 0.002F) % 1.0F) * 2.0F - 1.0F;
                float sy = ((i * 0.289F + time * 0.009F) % 1.0F) * 2.0F - 1.0F;
                float sz = 0.013F;
                bb.addVertex(sx - sz, sy - sz, 0).setColor(255, 152, 46, 185);
                bb.addVertex(sx + sz, sy - sz, 0).setColor(255, 152, 46, 185);
                bb.addVertex(sx + sz, sy + sz, 0).setColor(255, 152, 46, 185);
                bb.addVertex(sx - sz, sy + sz, 0).setColor(255, 152, 46, 185);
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

    private static RealmScene buildSceneMesh(Minecraft mc, TriRealmSyncPayload p) {
        int sx = p.sizeX(), sy = p.sizeY(), sz = p.sizeZ();
        int total = sx * sy * sz;
        if (total <= 0) {
            return new RealmScene(p.realm(), p.camOffsetX(), p.camOffsetY(), p.camOffsetZ(), List.of(), p.entities());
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

        float tintR, tintG, tintB;
        if (p.realm() == TriRealmSyncPayload.REALM_NETHER) {
            tintR = 1.08F; tintG = 0.80F; tintB = 0.72F;
        } else if (p.realm() == TriRealmSyncPayload.REALM_END) {
            tintR = 0.96F; tintG = 0.92F; tintB = 1.08F;
        } else {
            tintR = 1.0F; tintG = 1.0F; tintB = 1.0F;
        }

        BlockRenderDispatcher brd = mc.getBlockRenderer();
        List<CachedFace> faces = new ArrayList<>(8192);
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
                        } else {
                            // 外边界封口面跳过，防止出现人工立方体横截面（更接近沉浸式传送门自然远景！）
                            continue;
                        }
                        float shade = uvSet.emissive ? 1.0F : faceShade(dir);
                        int cr = (int) Mth.clamp(255.0F * shade * (uvSet.emissive ? 1.0F : tintR), 0, 255);
                        int cg = (int) Mth.clamp(255.0F * shade * (uvSet.emissive ? 1.0F : tintG), 0, 255);
                        int cb = (int) Mth.clamp(255.0F * shade * (uvSet.emissive ? 1.0F : tintB), 0, 255);
                        if (st.is(Blocks.GRASS_BLOCK) && dir == Direction.UP) {
                            cr = (int) (cr * 0.56F); cg = (int) (cg * 0.88F); cb = (int) (cb * 0.42F);
                        } else if (st.is(Blocks.WATER)) {
                            cr = (int) (cr * 0.28F); cg = (int) (cg * 0.55F); cb = (int) (cb * 0.96F);
                        } else if (st.is(Blocks.OBSIDIAN)) {
                            // 末地黑曜石柱微提紫辉轮廓，在深邃末地星空中更醒目立体！
                            cr = Math.min(255, cr + 22); cg = Math.min(255, cg + 10); cb = Math.min(255, cb + 36);
                        }
                        float[] uv = uvSet.uvs[d];
                        faces.add(makeFace(wx, wy, wz, dir, uv[0], uv[1], uv[2], uv[3], cr, cg, cb, uvSet.emissive));
                    }
                }
            }
        }
        return new RealmScene(p.realm(), p.camOffsetX(), p.camOffsetY(), p.camOffsetZ(), faces, p.entities());
    }

    private static float faceShade(Direction d) {
        return switch (d) {
            case UP -> 1.00F;
            case DOWN -> 0.54F;
            case NORTH, SOUTH -> 0.82F;
            case EAST, WEST -> 0.68F;
        };
    }

    private static CachedFace makeFace(float x, float y, float z, Direction dir,
                                       float u0, float v0, float u1, float v1,
                                       int r, int g, int b, boolean emissive) {
        return switch (dir) {
            case UP -> new CachedFace(
                    x, y + 1, z + 1, x + 1, y + 1, z + 1, x + 1, y + 1, z, x, y + 1, z,
                    u0, v0, u1, v1, r, g, b, emissive);
            case DOWN -> new CachedFace(
                    x, y, z, x + 1, y, z, x + 1, y, z + 1, x, y, z + 1,
                    u0, v0, u1, v1, r, g, b, emissive);
            case NORTH -> new CachedFace(
                    x + 1, y, z, x, y, z, x, y + 1, z, x + 1, y + 1, z,
                    u0, v0, u1, v1, r, g, b, emissive);
            case SOUTH -> new CachedFace(
                    x, y, z + 1, x + 1, y, z + 1, x + 1, y + 1, z + 1, x, y + 1, z + 1,
                    u0, v0, u1, v1, r, g, b, emissive);
            case WEST -> new CachedFace(
                    x, y, z, x, y, z + 1, x, y + 1, z + 1, x, y + 1, z,
                    u0, v0, u1, v1, r, g, b, emissive);
            case EAST -> new CachedFace(
                    x + 1, y, z + 1, x + 1, y, z, x + 1, y + 1, z, x + 1, y + 1, z + 1,
                    u0, v0, u1, v1, r, g, b, emissive);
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
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.GLOWSTONE)
                || state.is(Blocks.SHROOMLIGHT) || state.is(Blocks.END_PORTAL) || state.is(Blocks.FIRE);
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
