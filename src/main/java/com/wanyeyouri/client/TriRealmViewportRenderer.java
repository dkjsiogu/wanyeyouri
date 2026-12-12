package com.wanyeyouri.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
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
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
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
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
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
import java.util.Arrays;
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
    private static final float FOG_VERTICAL_SCALE = 2.2F;

    private enum SurfaceGlow { NONE, LAVA, OBSIDIAN }

    private static final class CachedFace {
        final float x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3;
        final float u0, v0, u1, v1;
        final int r, g, b;
        final SurfaceGlow glow;
        final float glowPhase;

        CachedFace(float x0, float y0, float z0, float x1, float y1, float z1,
                   float x2, float y2, float z2, float x3, float y3, float z3,
                   float u0, float v0, float u1, float v1, int r, int g, int b, SurfaceGlow glow, float glowPhase) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0;
            this.x1 = x1; this.y1 = y1; this.z1 = z1;
            this.x2 = x2; this.y2 = y2; this.z2 = z2;
            this.x3 = x3; this.y3 = y3; this.z3 = z3;
            this.u0 = u0; this.v0 = v0; this.u1 = u1; this.v1 = v1;
            this.r = r; this.g = g; this.b = b;
            this.glow = glow;
            this.glowPhase = glowPhase;
        }
    }

    private static final class RealmScene {
        final TriRealmSyncPayload snapshot;
        final double camOffsetX, camOffsetY, camOffsetZ;
        final Vec3 min, max;
        final List<CachedFace> faces;
        final List<RealmEntitySnap> entities;

        RealmScene(TriRealmSyncPayload payload, List<CachedFace> faces) {
            this.snapshot = payload;
            this.camOffsetX = payload.camOffsetX();
            this.camOffsetY = payload.camOffsetY();
            this.camOffsetZ = payload.camOffsetZ();
            this.min = new Vec3(payload.originX(), payload.originY(), payload.originZ());
            this.max = min.add(payload.sizeX(), payload.sizeY(), payload.sizeZ());
            this.faces = faces;
            this.entities = payload.entities();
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
    private static ClientLevel lastClientLevel;
    private static TextureAtlas lastBlockAtlas;
    private static TextureAtlasSprite lastMissingSprite;

    private TriRealmViewportRenderer() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void setClientActiveHint(boolean enabled) {
        active = enabled;
        if (!enabled) {
            // 保留持剑预加载的 SCENES 缓存，让再次按 N 开启或切换三界做到真正 0ms 零延迟！
            hoveredPanel = -1;
        }
    }

    public static void setHoveredPanel(int panel) {
        hoveredPanel = panel;
    }

    public static boolean hasLoadedSnapshot(byte realm) {
        return SCENES.containsKey(realm);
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
            hoveredPanel = -1;
            if (!payload.preloadOnly()) {
                SCENES.clear();
            }
            return;
        }
        if (!payload.preloadOnly()) {
            active = true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        refreshBlockAtlas(mc);
        RealmScene prev = SCENES.get(payload.realm());
        if (prev != null && sameGeometry(prev.snapshot, payload)) {
            SCENES.put(payload.realm(), new RealmScene(payload, prev.faces));
        } else {
            SCENES.put(payload.realm(), buildSceneMesh(mc, payload));
        }
    }

    private static boolean sameGeometry(TriRealmSyncPayload a, TriRealmSyncPayload b) {
        return a.originX() == b.originX() && a.originY() == b.originY() && a.originZ() == b.originZ()
                && a.sizeX() == b.sizeX() && a.sizeY() == b.sizeY() && a.sizeZ() == b.sizeZ()
                && Arrays.equals(a.palette(), b.palette()) && Arrays.equals(a.rleRuns(), b.rleRuns());
    }

    private static void refreshBlockAtlas(Minecraft mc) {
        TextureAtlas atlas = mc.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        // Atlas uploads replace sprites in place, and the meshes also hold baked UVs.
        TextureAtlasSprite missingSprite = atlas.getSprite(MissingTextureAtlasSprite.getLocation());
        if (atlas == lastBlockAtlas && missingSprite == lastMissingSprite) return;

        UV_CACHE.clear();
        SCENES.replaceAll((realm, scene) -> buildSceneMesh(mc, scene.snapshot));
        lastBlockAtlas = atlas;
        lastMissingSprite = missingSprite;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != lastClientLevel) {
            DUMMY_ENTITIES.clear();
            lastClientLevel = level;
        }
        if (level == null) {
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
        if (!SCENES.isEmpty()) refreshBlockAtlas(mc);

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
            RenderSystem.enableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 1.0F);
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

        drawDimensionalSeam(gg, xLeft, h, time);
        drawDimensionalSeam(gg, xRight, h, time + 3.7F);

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

            boolean ready = hov != 1 && hasLoadedSnapshot(realms[hov]);
            Component prompt = hov == 1
                    ? Component.translatable("hud.wanyeyouri.realm_current", Component.translatable(realmLangKey(realms[hov])))
                    : ready ? Component.translatable("hud.wanyeyouri.realm_click_leap",
                            Component.translatable(realmLangKey(realms[hov]))) : Component.literal("Syncing...");
            int cx = (px0 + px1) / 2;
            int cy = h / 2;
            if (ready) {
                drawArrivalReticle(gg, cx, cy, time);
                cy += 27;
            }
            int tw = mc.font.width(prompt);
            gg.fill(cx - tw / 2 - 12, cy - 10, cx + tw / 2 + 12, cy + 12, 0xCC0A0508);
            gg.fill(cx - tw / 2 - 12, cy + 11, cx + tw / 2 + 12, cy + 13, border);
            gg.drawCenteredString(mc.font, prompt, cx, cy - 3, accent);
        }

        if (hov != 0 && !hasLoadedSnapshot(realms[0])) {
            gg.drawCenteredString(mc.font, Component.literal("Syncing..."), xLeft / 2, h / 2, 0xFFE7BA87);
        }
        if (hov != 2 && !hasLoadedSnapshot(realms[2])) {
            gg.drawCenteredString(mc.font, Component.literal("Syncing..."), xRight + (w - xRight) / 2, h / 2, 0xFFE7BA87);
        }

        // 3. 顶部极简三界铭文
        drawRealmTag(gg, mc, Component.translatable(realmLangKey(realms[0])), xLeft / 2, 10, realmAccentColor(realms[0]), hov == 0);
        drawRealmTag(gg, mc, Component.translatable(realmLangKey(realms[1])), w / 2, 10, realmAccentColor(realms[1]), hov == 1);
        drawRealmTag(gg, mc, Component.translatable(realmLangKey(realms[2])), xRight + (w - xRight) / 2, 10, realmAccentColor(realms[2]), hov == 2);

        // 4. 极简底部交互微提示（仅非隐藏 GUI 且未打开选界屏幕时显示，自动缩放入中屏 1/3 宽内绝不压线）
        if (!mc.options.hideGui && !(mc.screen instanceof TriRealmLeapScreen)) {
            Component hint = Component.translatable("hud.wanyeyouri.trirealm_hint");
            int tw = mc.font.width(hint);
            int maxW = Math.max(60, (xRight - xLeft) - 20);
            float scale = tw > maxW ? (float) maxW / (float) tw : 1.0F;
            int boxHalfW = (int) Math.ceil((tw * scale) * 0.5F) + 6;
            gg.fill(w / 2 - boxHalfW, 25, w / 2 + boxHalfW, 36, 0x88090508);
            gg.pose().pushPose();
            gg.pose().translate(w / 2.0F, 27.0F, 0.0F);
            gg.pose().scale(scale, scale, 1.0F);
            gg.drawCenteredString(mc.font, hint, 0, 0, 0xFFD9C7B0);
            gg.pose().popPose();
        }
    }

    private static void drawDimensionalSeam(GuiGraphics gg, int cx, int h, float time) {
        int width = Math.min(19, Math.max(6, gg.guiWidth() / 30));
        for (int i = 0; i < width; i++) {
            float fade = 1.0F - i / (float) width;
            int shade = ((int) (130 * fade * fade) << 24) | 0x070306;
            gg.fill(cx - 3 - i, 0, cx - 2 - i, h, shade);
            gg.fill(cx + 2 + i, 0, cx + 3 + i, h, shade);
        }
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

    private static void drawArrivalReticle(GuiGraphics gg, int x, int y, float time) {
        int ink = 0xAE080406;
        int glow = ((int) (155 + 30 * Mth.sin(time * 0.19F)) << 24) | 0xFFBD64;
        gg.fill(x - 14, y - 1, x + 15, y + 2, ink);
        gg.fill(x - 1, y - 14, x + 2, y + 15, ink);
        gg.fill(x - 13, y, x - 5, y + 1, glow);
        gg.fill(x + 6, y, x + 14, y + 1, glow);
        gg.fill(x, y - 13, x + 1, y - 5, glow);
        gg.fill(x, y + 6, x + 1, y + 14, glow);
        gg.fill(x, y, x + 1, y + 1, glow);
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
        RenderSystem.depthMask(true);

        float skyR, skyG, skyB;
        if (realm == TriRealmSyncPayload.REALM_NETHER) {
            skyR = 0.29F; skyG = 0.065F; skyB = 0.045F;
        } else if (realm == TriRealmSyncPayload.REALM_END) {
            skyR = 0.075F; skyG = 0.039F; skyB = 0.135F;
        } else {
            skyR = 0.50F; skyG = 0.70F; skyB = 0.96F;
        }
        RenderSystem.clearColor(skyR, skyG, skyB, 1.0F);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        // 先绘制天穹渐变与星尘背景，确保星空永远处于末地黑曜石柱与下界岩壁之后（绝不穿模透在方块前！）
        drawAtmosphere(realm, time);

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
        try {
            mvStack.set(viewRot);
            RenderSystem.applyModelViewMatrix();

            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            if (scene != null && !scene.faces.isEmpty()) {
                renderTerrain(mc, mvStack, realm, scene, realmCam, time, skyR, skyG, skyB);
            }
            if (scene != null && !scene.entities.isEmpty() && mc.level != null) {
                renderRealmEntities(mc, mc.level, scene, realmCam, partial, time);
            }

            PoseStack vfxPose = new PoseStack();
            NirvanaWorldEffects.renderMirroredCombatVfx(vfxPose, mc.renderBuffers().bufferSource(), nativeCam, partial, time);
        } finally {
            mvStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void renderTerrain(Minecraft mc, Matrix4fStack mvStack, byte realm, RealmScene scene, Vec3 camera,
                                      float time, float skyR, float skyG, float skyB) {
        float oldFogStart = RenderSystem.getShaderFogStart();
        float oldFogEnd = RenderSystem.getShaderFogEnd();
        float[] oldFogColor = RenderSystem.getShaderFogColor().clone();
        FogShape oldFogShape = RenderSystem.getShaderFogShape();
        int oldLightTexture = RenderSystem.getShaderTexture(2);
        mvStack.pushMatrix();
        try {
            // Stretch the terrain positions for the fog calculation and undo it in the view transform.
            mvStack.scale(1.0F, 1.0F / FOG_VERTICAL_SCALE, 1.0F);
            RenderSystem.applyModelViewMatrix();
            double edgeX = Math.min(camera.x - scene.min.x, scene.max.x - camera.x);
            double edgeY = Math.min(camera.y - scene.min.y, scene.max.y - camera.y) * FOG_VERTICAL_SCALE;
            double edgeZ = Math.min(camera.z - scene.min.z, scene.max.z - camera.z);
            float maxFogEnd = realm == TriRealmSyncPayload.REALM_END ? 26.5F : 22.0F;
            float fogEnd = Mth.clamp((float) Math.min(edgeY, Math.min(edgeX, edgeZ)) - 0.8F, 0.2F, maxFogEnd);
            RenderSystem.setShaderFogStart(fogEnd * 0.68F);
            RenderSystem.setShaderFogEnd(fogEnd);
            RenderSystem.setShaderFogShape(FogShape.SPHERE);
            RenderSystem.setShaderFogColor(skyR, skyG, skyB, 1.0F);

            // The block shader applies fog after sampling the texture, so even emissive faces reach the sky color.
            var shader = GameRenderer.getRendertypeCutoutShader();
            if (shader == null) return;
            if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0.0F, 0.0F, 0.0F);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            float cx = (float) camera.x;
            float cy = (float) camera.y;
            float cz = (float) camera.z;
            for (CachedFace f : scene.faces) {
                int r = f.r, g = f.g, b = f.b;
                if (f.glow == SurfaceGlow.LAVA) {
                    float pulse = 0.88F + 0.12F * Mth.sin(time * 0.14F + f.glowPhase);
                    r = (int) (r * pulse);
                    g = (int) (g * pulse);
                    b = (int) (b * pulse);
                } else if (f.glow == SurfaceGlow.OBSIDIAN) {
                    float shimmer = 0.5F + 0.5F * Mth.sin(time * 0.11F + f.glowPhase);
                    r = Math.min(255, r + (int) Mth.lerp(shimmer, 22.0F, 39.0F));
                    g = Math.min(255, g + (int) Mth.lerp(shimmer, 7.0F, 26.0F));
                    b = Math.min(255, b + (int) Mth.lerp(shimmer, 39.0F, 14.0F));
                }
                emitTerrainVertex(bb, f.x0 - cx, f.y0 - cy, f.z0 - cz, f.u0, f.v1, r, g, b);
                emitTerrainVertex(bb, f.x1 - cx, f.y1 - cy, f.z1 - cz, f.u1, f.v1, r, g, b);
                emitTerrainVertex(bb, f.x2 - cx, f.y2 - cy, f.z2 - cz, f.u1, f.v0, r, g, b);
                emitTerrainVertex(bb, f.x3 - cx, f.y3 - cy, f.z3 - cz, f.u0, f.v0, r, g, b);
            }
            MeshData mesh = bb.build();
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        } finally {
            RenderSystem.setShaderTexture(2, oldLightTexture);
            RenderSystem.setShaderFogStart(oldFogStart);
            RenderSystem.setShaderFogEnd(oldFogEnd);
            RenderSystem.setShaderFogColor(oldFogColor[0], oldFogColor[1], oldFogColor[2], oldFogColor[3]);
            RenderSystem.setShaderFogShape(oldFogShape);
            mvStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void emitTerrainVertex(BufferBuilder bb, float x, float y, float z, float u, float v,
                                          int r, int g, int b) {
        bb.addVertex(x, y * FOG_VERTICAL_SCALE, z).setColor(r, g, b, 255)
                .setUv(u, v).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
    }

    private static void drawAtmosphere(byte realm, float time) {
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(-1, 1, -1, 1, -1, 1), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        try {
            mv.identity();
            RenderSystem.applyModelViewMatrix();

            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            int top, bottom;
            if (realm == TriRealmSyncPayload.REALM_NETHER) {
                top = 0x5A20060A;
                bottom = 0x60C74415;
            } else if (realm == TriRealmSyncPayload.REALM_END) {
                top = 0x60070314;
                bottom = 0x38280F38;
            } else {
                top = 0x4B285CD1;
                bottom = 0x58D0E6FD;
            }

            BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            bb.addVertex(-1, 0, 0).setColor(top & 0x00FFFFFF);
            bb.addVertex(1, 0, 0).setColor(top & 0x00FFFFFF);
            bb.addVertex(1, 1, 0).setColor(top);
            bb.addVertex(-1, 1, 0).setColor(top);

            bb.addVertex(-1, -1, 0).setColor(bottom);
            bb.addVertex(1, -1, 0).setColor(bottom);
            bb.addVertex(1, 0, 0).setColor(bottom & 0x00FFFFFF);
            bb.addVertex(-1, 0, 0).setColor(bottom & 0x00FFFFFF);

            if (realm == TriRealmSyncPayload.REALM_END) {
                for (int i = 0; i < 48; i++) {
                    float x = ((i * 0.371F) % 1.0F) * 2.0F - 1.0F;
                    float y = (i * 0.619F) % 1.0F;
                    float twinkle = 0.55F + 0.45F * Mth.sin(time * 0.14F + i * 2.3F);
                    float size = i % 5 == 0 ? 0.013F : 0.006F;
                    drawAtmosphereSpeck(bb, x, y, size, ((int) (195.0F * twinkle) << 24) | 0xE8D4FF);
                }
            } else if (realm == TriRealmSyncPayload.REALM_NETHER) {
                for (int i = 0; i < 24; i++) {
                    float x = ((i * 0.413F + time * 0.002F) % 1.0F) * 2.0F - 1.0F;
                    float y = ((i * 0.289F + time * 0.009F) % 1.0F) * 2.0F - 1.0F;
                    drawAtmosphereSpeck(bb, x, y, 0.010F, 0x73FF982E);
                }
            }

            MeshData mesh = bb.build();
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void drawAtmosphereSpeck(BufferBuilder bb, float x, float y, float size, int color) {
        bb.addVertex(x - size, y - size, 0).setColor(color);
        bb.addVertex(x + size, y - size, 0).setColor(color);
        bb.addVertex(x + size, y + size, 0).setColor(color);
        bb.addVertex(x - size, y + size, 0).setColor(color);
    }

    private static void renderRealmEntities(Minecraft mc, ClientLevel level, RealmScene scene,
                                            Vec3 camPos, float partial, float time) {
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        // P1-9: 本人镜像使用当前帧插值坐标 + 场景锚点偏移，仅在第三人称绘制，零第一人称闪现、零延迟跳动！
        if (mc.player != null && !mc.options.getCameraType().isFirstPerson()) {
            double mx = Mth.lerp(partial, mc.player.xo, mc.player.getX()) + scene.camOffsetX;
            double my = Mth.lerp(partial, mc.player.yo, mc.player.getY()) + scene.camOffsetY;
            double mz = Mth.lerp(partial, mc.player.zo, mc.player.getZ()) + scene.camOffsetZ;
            float yaw = Mth.rotLerp(partial, mc.player.yBodyRotO, mc.player.yBodyRot);
            float headYaw = Mth.rotLerp(partial, mc.player.yHeadRotO, mc.player.yHeadRot);
            TemporalEchoRenderer.renderGhostEntityAt(
                    dispatcher, mc.player,
                    mx, my, mz, yaw, headYaw, mc.player.getXRot(),
                    camPos, new PoseStack(), buf,
                    255, 204, 128, 224, "trirealm_mirror_self");
        }
        for (RealmEntitySnap es : scene.entities) {
            if ("minecraft:player".equals(es.entityTypeId())) {
                continue;
            }
            Entity dummy = DUMMY_ENTITIES.computeIfAbsent(es.entityTypeId(), id -> {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                if (rl == null) return null;
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
                return type.create(level);
            });
            if (dummy == null) continue;
            try {
                dummy.tickCount = (int) time;
                if (dummy instanceof EndCrystal crystal) {
                    crystal.time = (int) time;
                }
                dummy.setYRot(es.yaw());
                dummy.yRotO = es.yaw();
                if (dummy instanceof LivingEntity lv) {
                    lv.yBodyRot = es.yaw();
                    lv.yBodyRotO = es.yaw();
                    lv.yHeadRot = es.yaw();
                    lv.yHeadRotO = es.yaw();
                }
                PoseStack pose = new PoseStack();
                pose.translate(es.x() - camPos.x, es.y() - camPos.y, es.z() - camPos.z);
                dispatcher.getRenderer(dummy).render(dummy, es.yaw(), partial, pose, buf, LightTexture.FULL_BRIGHT);
            } catch (Throwable ignored) {
            }
        }
        buf.endBatch();
    }

    private static RealmScene buildSceneMesh(Minecraft mc, TriRealmSyncPayload p) {
        int sx = p.sizeX(), sy = p.sizeY(), sz = p.sizeZ();
        int total = sx * sy * sz;
        if (total <= 0) {
            return new RealmScene(p, List.of());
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
                    SurfaceGlow glow = SurfaceGlow.NONE;
                    if (p.realm() == TriRealmSyncPayload.REALM_NETHER && (st.is(Blocks.LAVA) || st.is(Blocks.MAGMA_BLOCK))) {
                        glow = SurfaceGlow.LAVA;
                    } else if (p.realm() == TriRealmSyncPayload.REALM_END && st.is(Blocks.OBSIDIAN)) {
                        glow = SurfaceGlow.OBSIDIAN;
                    }
                    float phase = glow == SurfaceGlow.NONE ? 0.0F : (float) ((wx + (double) wz) % (2.0 * Math.PI));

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
                        }
                        float[] uv = uvSet.uvs[d];
                        faces.add(makeFace(wx, wy, wz, dir, uv[0], uv[1], uv[2], uv[3], cr, cg, cb, glow, phase));
                    }
                }
            }
        }
        return new RealmScene(p, faces);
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
                                       int r, int g, int b, SurfaceGlow glow, float phase) {
        return switch (dir) {
            case UP -> new CachedFace(
                    x, y + 1, z + 1, x + 1, y + 1, z + 1, x + 1, y + 1, z, x, y + 1, z,
                    u0, v0, u1, v1, r, g, b, glow, phase);
            case DOWN -> new CachedFace(
                    x, y, z, x + 1, y, z, x + 1, y, z + 1, x, y, z + 1,
                    u0, v0, u1, v1, r, g, b, glow, phase);
            case NORTH -> new CachedFace(
                    x + 1, y, z, x, y, z, x, y + 1, z, x + 1, y + 1, z,
                    u0, v0, u1, v1, r, g, b, glow, phase);
            case SOUTH -> new CachedFace(
                    x, y, z + 1, x + 1, y, z + 1, x + 1, y + 1, z + 1, x, y + 1, z + 1,
                    u0, v0, u1, v1, r, g, b, glow, phase);
            case WEST -> new CachedFace(
                    x, y, z, x, y, z + 1, x, y + 1, z + 1, x, y + 1, z,
                    u0, v0, u1, v1, r, g, b, glow, phase);
            case EAST -> new CachedFace(
                    x + 1, y, z + 1, x + 1, y, z, x + 1, y + 1, z, x + 1, y + 1, z + 1,
                    u0, v0, u1, v1, r, g, b, glow, phase);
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
