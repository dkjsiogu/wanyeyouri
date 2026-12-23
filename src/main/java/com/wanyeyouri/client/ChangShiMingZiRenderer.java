package com.wanyeyouri.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.mingzi.ChangShiMingZiEngine;
import com.wanyeyouri.network.ChangShiMingZiSyncPayload;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「常世万法仙君 · 常世明子」3D 世界空间青焰墨树、元神史蒂夫、盔甲仙袍覆层、挂枝十二法宝与 92 格门钉天降渲染总控器。
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class ChangShiMingZiRenderer {
    private static final ResourceLocation TEX_INK_BARK = mingziTex("mingzi_ink_bark.png");
    private static final ResourceLocation TEX_CYAN_LEAF = mingziTex("mingzi_cyan_flame_leaf.png");
    private static final ResourceLocation TEX_BLACK_ECLIPSE = mingziTex("mingzi_black_eclipse.png");
    private static final ResourceLocation TEX_CRIMSON_SUN = mingziTex("mingzi_crimson_sun.png");
    private static final ResourceLocation TEX_ASTRAL_SKIN = mingziTex("mingzi_astral_skin.png");
    private static final ResourceLocation TEX_ROBE_RIBBON = mingziTex("mingzi_robe_ribbon.png");
    private static final ResourceLocation TEX_SEAL_ARRAY = mingziTex("sanzhen_seal_array.png");
    private static final ResourceLocation TEX_OUTLINE = bladeTex("outline.png");
    private static final ResourceLocation TEX_SOFT_GLOW = bladeTex("soft_glow.png");
    private static final ResourceLocation TEX_CAUSAL_LIGHTNING = bladeTex("causal_lightning.png");

    private static ResourceLocation mingziTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/mingzi/" + name);
    }

    private static ResourceLocation bladeTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    public static final class ClientTreeState {
        public final int entityId;
        public boolean active;
        public int sessionId;
        public int remainingTicks;
        public int maxTicks = 1200;
        public boolean deterrenceActive;
        public Vec3 treePos = Vec3.ZERO;
        public float treeYaw;
        public List<ItemStack> branchRelics = List.of();
        public ItemStack projectedSample = ItemStack.EMPTY;
        public int projectedEraYear = 530;
        public long activatedClientTick = -1L;

        ClientTreeState(int entityId) {
            this.entityId = entityId;
        }
    }

    private static final class DoorNailDescentVfx {
        final Vec3 hiltPos, impactPos;
        final int lightningCount;
        int age;
        final int maxAge;

        DoorNailDescentVfx(Vec3 hiltPos, Vec3 impactPos, int lightningCount, int maxAge) {
            this.hiltPos = hiltPos;
            this.impactPos = impactPos;
            this.lightningCount = Mth.clamp(lightningCount, 1, 6);
            this.maxAge = Math.max(40, maxAge);
        }
    }

    private static final class TimelineProjectionArcVfx {
        final Vec3 fromBranch, toVessel;
        final int eraYear;
        int age;
        final int maxAge = 32;

        TimelineProjectionArcVfx(Vec3 fromBranch, Vec3 toVessel, int eraYear) {
            this.fromBranch = fromBranch;
            this.toVessel = toVessel;
            this.eraYear = eraYear;
        }
    }

    private static final class RelicBurstVfx {
        final Vec3 from, to;
        final float kind, scale;
        int age;
        final int maxAge = 16;

        RelicBurstVfx(Vec3 from, Vec3 to, float kind, float scale) {
            this.from = from;
            this.to = to;
            this.kind = kind;
            this.scale = scale;
        }
    }

    private static final Map<Integer, ClientTreeState> STATES = new ConcurrentHashMap<>();
    private static final List<DoorNailDescentVfx> DOORNAILS = new ArrayList<>();
    private static final List<TimelineProjectionArcVfx> PROJECTION_ARCS = new ArrayList<>();
    private static final List<RelicBurstVfx> RELIC_BURSTS = new ArrayList<>();

    private static int bannerKind = -1;
    private static int bannerTicksLeft = 0;
    private static int bannerTotalTicks = 1;
    private static ClientLevel lastLevel;

    private static final float[][][] TREE_BRANCH_PATHS = {
            {{-0.35F, 0.02F, 0.0F}, {-1.15F, 0.95F, -0.05F}, {-1.85F, 1.80F, -0.25F}, {-2.35F, 2.55F, -0.45F}},
            {{ 0.35F, 0.02F, 0.0F}, { 1.15F, 0.95F, -0.05F}, { 1.85F, 1.80F, -0.25F}, { 2.35F, 2.55F, -0.45F}},
            {{-1.15F, 0.95F, -0.05F}, {-2.15F, 2.05F, 0.12F}, {-2.95F, 3.05F, 0.22F}, {-3.45F, 3.85F, 0.25F}},
            {{ 1.15F, 0.95F, -0.05F}, { 2.15F, 2.05F, 0.12F}, { 2.95F, 3.05F, 0.22F}, { 3.45F, 3.85F, 0.25F}},
            {{-0.65F, 0.85F, -0.02F}, {-1.25F, 2.35F, -0.45F}, {-1.65F, 3.65F, -0.82F}, {-1.85F, 4.75F, -1.05F}},
            {{ 0.65F, 0.85F, -0.02F}, { 1.25F, 2.35F, -0.45F}, { 1.65F, 3.65F, -0.82F}, { 1.85F, 4.75F, -1.05F}},
            {{-2.95F, 3.05F, 0.22F}, {-3.75F, 4.05F, 0.02F}, {-4.05F, 4.85F, -0.18F}, {-3.90F, 5.55F, -0.30F}},
            {{ 2.95F, 3.05F, 0.22F}, { 3.75F, 4.05F, 0.02F}, { 4.05F, 4.85F, -0.18F}, { 3.90F, 5.55F, -0.30F}},
            {{-3.75F, 4.05F, 0.02F}, {-3.45F, 5.15F, 0.32F}, {-3.05F, 6.05F, 0.48F}, {-2.55F, 6.65F, 0.55F}},
            {{ 3.75F, 4.05F, 0.02F}, { 3.45F, 5.15F, 0.32F}, { 3.05F, 6.05F, 0.48F}, { 2.55F, 6.65F, 0.55F}},
            {{-3.05F, 6.05F, 0.48F}, {-2.35F, 6.75F, 0.12F}, {-1.75F, 7.20F, -0.15F}, {-1.25F, 7.45F, -0.35F}},
            {{ 3.05F, 6.05F, 0.48F}, { 2.35F, 6.75F, 0.12F}, { 1.75F, 7.20F, -0.15F}, { 1.25F, 7.45F, -0.35F}},
            {{-1.85F, 1.80F, -0.25F}, {-2.85F, 2.35F, -0.75F}, {-3.55F, 2.95F, -1.05F}, {-4.05F, 3.45F, -1.25F}},
            {{ 1.85F, 1.80F, -0.25F}, { 2.95F, 2.45F, -0.65F}, { 3.65F, 3.15F, -0.95F}, { 4.18F, 3.75F, -1.15F}},
            {{-2.15F, 2.05F,  0.12F}, {-1.45F, 2.95F,  0.35F}, {-0.95F, 3.65F,  0.42F}, {-0.52F, 4.15F,  0.45F}},
            {{ 2.15F, 2.05F,  0.12F}, { 1.55F, 3.10F,  0.35F}, { 1.15F, 3.85F,  0.42F}, { 0.85F, 4.35F,  0.45F}},
    };

    private ChangShiMingZiRenderer() {
    }

    public static void clearAll() {
        STATES.clear();
        DOORNAILS.clear();
        PROJECTION_ARCS.clear();
        RELIC_BURSTS.clear();
        bannerKind = -1;
        bannerTicksLeft = 0;
    }

    public static boolean isLocalActive() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        ClientTreeState st = STATES.get(mc.player.getId());
        return st != null && st.active;
    }

    public static boolean isLocalDeterrenceActive() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        ClientTreeState st = STATES.get(mc.player.getId());
        return st != null && st.deterrenceActive;
    }

    public static ClientTreeState getLocalState() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? null : STATES.get(mc.player.getId());
    }

    public static int getActiveDoorNailCount() {
        return DOORNAILS.size();
    }

    public static void onSyncPayload(ChangShiMingZiSyncPayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (!p.active() && !p.deterrenceActive()) {
            STATES.remove(p.casterEntityId());
            return;
        }
        ClientTreeState st = STATES.computeIfAbsent(p.casterEntityId(), ClientTreeState::new);
        boolean wasActive = st.active;
        st.active = p.active();
        st.sessionId = p.sessionId();
        st.remainingTicks = p.remainingTicks();
        st.maxTicks = Math.max(1, p.maxTicks());
        st.deterrenceActive = p.deterrenceActive();
        st.treePos = new Vec3(p.treeX(), p.treeY(), p.treeZ());
        st.treeYaw = p.treeYaw();
        st.branchRelics = p.branchRelics() == null ? List.of() : p.branchRelics();
        st.projectedSample = p.projectedVesselSample() == null ? ItemStack.EMPTY : p.projectedVesselSample();
        st.projectedEraYear = p.projectedEraYear();
        if (p.active() && !wasActive && mc.level != null) {
            st.activatedClientTick = mc.level.getGameTime();
        }
    }

    public static void onEffectPayload(NirvanaEffectPayload p) {
        Minecraft mc = Minecraft.getInstance();
        boolean local = mc.player != null && p.entityId() == mc.player.getId();
        switch (p.effectType()) {
            case NirvanaEffectPayload.TYPE_MINGZI_DOORNAIL_DESCENT -> {
                if (DOORNAILS.size() >= 8) DOORNAILS.removeFirst();
                DOORNAILS.add(new DoorNailDescentVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        Math.round(p.param1()),
                        Math.round(p.param2())));
                if (local) {
                    NirvanaCameraShake.trigger(0.95F, 26);
                    ApocalypseOverlayRenderer.triggerImpact(0.75F, 18, false);
                } else if (mc.player != null && mc.player.distanceToSqr(p.ex(), p.ey(), p.ez()) < 180.0 * 180.0) {
                    NirvanaCameraShake.trigger(0.65F, 18);
                }
            }
            case NirvanaEffectPayload.TYPE_MINGZI_BRANCH_PROJECTION -> {
                if (PROJECTION_ARCS.size() >= 16) PROJECTION_ARCS.removeFirst();
                PROJECTION_ARCS.add(new TimelineProjectionArcVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        Math.round(p.param1())));
                if (local) {
                    NirvanaCameraShake.trigger(0.32F, 8);
                }
            }
            case NirvanaEffectPayload.TYPE_MINGZI_RELIC_BURST -> {
                if (RELIC_BURSTS.size() >= 24) RELIC_BURSTS.removeFirst();
                RELIC_BURSTS.add(new RelicBurstVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        p.param1(), p.param2()));
            }
            case NirvanaEffectPayload.TYPE_MINGZI_TITLE_BANNER -> {
                if (local) {
                    bannerKind = Math.round(p.param1());
                    bannerTotalTicks = Math.max(16, Math.round(p.param2()));
                    bannerTicksLeft = bannerTotalTicks;
                }
            }
            default -> {
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clearAll();
            lastLevel = null;
            return;
        }
        if (mc.level != lastLevel) {
            clearAll();
            lastLevel = mc.level;
        }
        if (mc.isPaused()) return;

        if (bannerTicksLeft > 0) bannerTicksLeft--;
        DOORNAILS.removeIf(v -> ++v.age >= v.maxAge);
        PROJECTION_ARCS.removeIf(v -> ++v.age >= v.maxAge);
        RELIC_BURSTS.removeIf(v -> ++v.age >= v.maxAge);
    }

    @SubscribeEvent
    public static void onCalculateCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        float desired = 0.0F;
        if (isLocalActive()) {
            desired = 9.2F;
        } else if (isLocalDeterrenceActive()) {
            desired = 6.5F;
        }
        if (!DOORNAILS.isEmpty()) {
            DoorNailDescentVfx latest = DOORNAILS.getLast();
            if (latest.age < 75 && mc.player.position().distanceToSqr(latest.impactPos) < 110.0 * 110.0) {
                desired = Math.max(desired, 26.0F);
            }
        }
        if (desired > event.getDistance()) {
            event.setDistance(desired);
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) return;
        if (player.isSpectator() || player.isInvisible()) return;
        ClientTreeState st = STATES.get(player.getId());
        if (st == null || (!st.active && !st.deterrenceActive)) return;

        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffer = event.getMultiBufferSource();
        PlayerRenderer renderer = event.getRenderer();
        PlayerModel<AbstractClientPlayer> model = renderer.getModel();
        float partial = event.getPartialTick();
        float time = player.tickCount + partial;
        float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);

        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            float scale = 0.9375F * player.getScale();
            pose.scale(scale, scale, scale);
            pose.scale(-1.0F, -1.0F, 1.0F);
            pose.translate(0.0F, -1.501F, 0.0F);

            if (st.active) {
                VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_INK_BARK));
                renderArmorEntwinedBranches(pose, barkVc, model);

                VertexConsumer robeVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_mortal_vestment", TEX_ROBE_RIBBON));
                renderImmortalVestmentOverArmor(pose, robeVc, model, time, false);

                VertexConsumer leafVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_armor_flames", TEX_CYAN_LEAF));
                renderArmorBurningCyanLeaves(pose, leafVc, model, time);

                VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_mortal_sun", TEX_CRIMSON_SUN));
                pose.pushPose();
                model.body.translateAndRotate(pose);
                SanZhenMingZiSwordMesh.emitZQuad(sunVc, pose.last().pose(),
                        0.0F, 0.02F, 0.36F, 1.38F, 1.38F, FastColor.ARGB32.color(246, 255, 255, 255));
                pose.popPose();
            }

            if (st.deterrenceActive) {
                pose.pushPose();
                model.body.translateAndRotate(pose);
                if (st.active) {
                    pose.translate(1.45F, -1.25F, 0.85F);
                    pose.mulPose(Axis.ZP.rotationDegrees(-16.0F));
                    pose.scale(1.45F, -1.45F, 1.45F);
                } else {
                    pose.translate(0.0F, -0.65F, 0.62F);
                    pose.scale(2.25F, -2.25F, 2.25F);
                }
                SanZhenMingZiSwordMesh.renderPagodaHilt(pose, buffer, time, 0.45F, true, 14.5F);
                pose.popPose();
            }
        } finally {
            pose.popPose();
        }
    }

    private static void renderArmorEntwinedBranches(PoseStack pose, VertexConsumer barkVc,
                                                    PlayerModel<AbstractClientPlayer> model) {
        int col = FastColor.ARGB32.color(255, 255, 255, 255);
        pose.pushPose();
        model.body.translateAndRotate(pose);
        Matrix4f bm = pose.last().pose();
        SanZhenMingZiSwordMesh.emitOctPrism(barkVc, bm, -0.28F, 0.72F,  0.16F, -0.58F, -0.28F,  0.10F, 0.048F, 0.048F, 0.018F, 0.018F, col, false);
        SanZhenMingZiSwordMesh.emitOctPrism(barkVc, bm,  0.28F, 0.72F,  0.16F,  0.58F, -0.28F,  0.10F, 0.048F, 0.048F, 0.018F, 0.018F, col, false);
        SanZhenMingZiSwordMesh.emitOctPrism(barkVc, bm, -0.26F, 0.68F, -0.18F, -0.44F,  0.02F, -0.22F, 0.036F, 0.036F, 0.015F, 0.015F, col, false);
        SanZhenMingZiSwordMesh.emitOctPrism(barkVc, bm,  0.26F, 0.68F, -0.18F,  0.44F,  0.02F, -0.22F, 0.036F, 0.036F, 0.015F, 0.015F, col, false);
        pose.popPose();

        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            if (side < 0) model.rightArm.translateAndRotate(pose);
            else model.leftArm.translateAndRotate(pose);
            Matrix4f am = pose.last().pose();
            float sx = side * 0.24F;
            SanZhenMingZiSwordMesh.emitOctPrism(barkVc, am, sx, 0.45F, 0.05F, sx * 1.85F, -0.32F, 0.14F, 0.042F, 0.042F, 0.014F, 0.014F, col, false);
            pose.popPose();
        }
    }

    private static void renderArmorBurningCyanLeaves(PoseStack pose, VertexConsumer leafVc,
                                                     PlayerModel<AbstractClientPlayer> model, float time) {
        int col = FastColor.ARGB32.color(248, 255, 255, 255);
        pose.pushPose();
        model.body.translateAndRotate(pose);
        float[][] bodyFlames = {
                {-0.54F, -0.14F,  0.10F, -36.0F, 0.68F, 0.48F, 0.4F},
                { 0.54F, -0.14F,  0.10F,  36.0F, 0.68F, 0.48F, 1.9F},
                {-0.42F,  0.62F, -0.18F, -24.0F, 0.48F, 0.38F, 2.8F},
                { 0.42F,  0.62F, -0.18F,  24.0F, 0.48F, 0.38F, 4.1F},
        };
        for (float[] f : bodyFlames) {
            emitModelSpaceFlameLeaf(pose, leafVc, f[0], f[1], f[2], f[3], f[4], f[5], time, f[6], col);
        }
        pose.popPose();

        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            if (side < 0) model.rightArm.translateAndRotate(pose);
            else model.leftArm.translateAndRotate(pose);
            emitModelSpaceFlameLeaf(pose, leafVc, side * 0.34F, -0.18F, 0.08F, side * 44.0F, 0.58F, 0.42F, time, side < 0 ? 0.9F : 3.1F, col);
            pose.popPose();
        }
    }

    private static void emitModelSpaceFlameLeaf(PoseStack pose, VertexConsumer vc,
                                                float x, float y, float z, float yawDeg,
                                                float height, float width, float time, float phase, int col) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        Matrix4f m = pose.last().pose();
        float sway = 0.06F * Mth.sin(time * 0.20F + phase);
        float hw = width * 0.5F;
        SanZhenMingZiSwordMesh.emitRawQuad(vc, m,
                -hw, 0.0F, 0.0F, 0.0F, 1.0F,
                 hw, 0.0F, 0.0F, 1.0F, 1.0F,
                 hw + sway, -height, 0.12F, 1.0F, 0.0F,
                -hw + sway, -height, 0.12F, 0.0F, 0.0F, col);
        SanZhenMingZiSwordMesh.emitRawQuad(vc, m,
                0.0F, 0.0F, -hw * 0.75F, 0.0F, 1.0F,
                0.0F, 0.0F,  hw * 0.75F, 1.0F, 1.0F,
                sway, -height,  hw * 0.75F + 0.10F, 1.0F, 0.0F,
                sway, -height, -hw * 0.75F + 0.10F, 0.0F, 0.0F, col);
        pose.popPose();
    }

    private static void renderImmortalVestmentOverArmor(PoseStack pose, VertexConsumer vc,
                                                        PlayerModel<AbstractClientPlayer> model,
                                                        float time, boolean astralWide) {
        pose.pushPose();
        model.body.translateAndRotate(pose);
        Matrix4f m = pose.last().pose();

        float lenMul = astralWide ? 1.38F : 1.05F;
        float[][] ribbons = {
                { 0.00F, 0.42F, 0.24F, 1.25F * lenMul, 0.26F,  0.05F, 0.36F, 0.0F},
                {-0.32F, 0.14F, 0.18F, 1.18F * lenMul, 0.24F, -0.56F, 0.26F, 1.4F},
                { 0.32F, 0.14F, 0.18F, 1.18F * lenMul, 0.24F,  0.56F, 0.26F, 2.8F},
                {-0.34F, 0.64F, 0.12F, 1.08F * lenMul, 0.22F, -0.44F, 0.48F, 3.9F},
                { 0.34F, 0.64F, 0.12F, 1.08F * lenMul, 0.22F,  0.44F, 0.48F, 5.1F},
        };
        int col = astralWide ? FastColor.ARGB32.color(238, 224, 252, 255)
                : FastColor.ARGB32.color(244, 255, 253, 246);
        int segs = 6;
        for (float[] r : ribbons) {
            for (int s = 0; s < segs; s++) {
                float u0 = s / (float) segs;
                float u1 = (s + 1) / (float) segs;
                float w0 = Mth.sin(time * 0.16F - u0 * 3.8F + r[7]) * 0.12F * u0;
                float w1 = Mth.sin(time * 0.16F - u1 * 3.8F + r[7]) * 0.12F * u1;
                float x0 = r[0] + r[5] * u0 + w0;
                float y0 = r[1] + r[6] * u0 - 0.10F * u0 * u0;
                float z0 = r[2] + r[3] * u0;
                float x1 = r[0] + r[5] * u1 + w1;
                float y1 = r[1] + r[6] * u1 - 0.10F * u1 * u1;
                float z1 = r[2] + r[3] * u1;
                float h0 = r[4] * (0.82F + 0.32F * u0);
                float h1 = r[4] * (0.82F + 0.32F * u1);
                SanZhenMingZiSwordMesh.emitRawQuad(vc, m,
                        x0 - h0 * 0.45F, y0 - h0, z0, u0, 0.0F,
                        x1 - h1 * 0.45F, y1 - h1, z1, u1, 0.0F,
                        x1 + h1 * 0.45F, y1 + h1, z1, u1, 1.0F,
                        x0 + h0 * 0.45F, y0 + h0, z0, u0, 1.0F, col);
            }
        }
        pose.popPose();
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (STATES.isEmpty() && DOORNAILS.isEmpty() && PROJECTION_ARCS.isEmpty() && RELIC_BURSTS.isEmpty()) return;

        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float worldTime = mc.level.getGameTime() + partial;
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        try {
            for (ClientTreeState st : STATES.values()) {
                if (!st.active) continue;
                Entity ent = mc.level.getEntity(st.entityId);
                Vec3 origin = (ent != null)
                        ? new Vec3(Mth.lerp(partial, ent.xo, ent.getX()),
                        Mth.lerp(partial, ent.yo, ent.getY()),
                        Mth.lerp(partial, ent.zo, ent.getZ()))
                        : st.treePos;
                float yaw = (ent instanceof AbstractClientPlayer p)
                        ? Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot)
                        : st.treeYaw;
                boolean isLocalFirstPerson = mc.player != null
                        && st.entityId == mc.player.getId()
                        && mc.options.getCameraType() == CameraType.FIRST_PERSON;
                renderChangShiMingZiSacredTree(mc, pose, buffer, st, ent, origin, yaw, worldTime, partial, isLocalFirstPerson);
            }

            if (!PROJECTION_ARCS.isEmpty()) {
                renderTimelineProjectionArcs(pose, buffer, partial, worldTime);
            }
            if (!RELIC_BURSTS.isEmpty()) {
                renderRelicBursts(pose, buffer, partial);
            }
            for (DoorNailDescentVfx vfx : DOORNAILS) {
                renderDoorNailEpicSequence(pose, buffer, vfx, partial, worldTime);
            }
        } finally {
            pose.popPose();
        }
    }

    private static void renderChangShiMingZiSacredTree(Minecraft mc, PoseStack pose, MultiBufferSource buffer,
                                                       ClientTreeState st, Entity casterEntity,
                                                       Vec3 origin, float yawDeg, float time, float partial,
                                                       boolean isLocalFirstPerson) {
        float grow = 1.0F;
        if (st.activatedClientTick >= 0 && mc.level != null) {
            float age = (mc.level.getGameTime() - st.activatedClientTick) + partial;
            grow = Mth.clamp(age / 12.0F, 0.08F, 1.0F);
            grow = 1.0F - (1.0F - grow) * (1.0F - grow);
        }

        float backZ = isLocalFirstPerson ? -2.15F : -1.45F;

        pose.pushPose();
        pose.translate(origin.x, origin.y, origin.z);
        pose.mulPose(Axis.YP.rotationDegrees(-yawDeg));
        pose.scale(grow, grow, grow);
        try {
            Matrix4f m = pose.last().pose();

            VertexConsumer groundSealVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_ground_seal", TEX_SEAL_ARRAY));
            SanZhenMingZiSwordMesh.emitRotatedYDisc(groundSealVc, m,
                    0.0F, 0.03F, -0.45F, 3.85F, time * 0.014F, FastColor.ARGB32.color(205, 255, 232, 148));

            VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_INK_BARK));
            int barkCol = FastColor.ARGB32.color(255, 255, 255, 255);
            float[] rootAngles = {0.0F, -0.65F, -1.35F, -1.95F, -2.55F, 3.14F};
            for (float ang : rootAngles) {
                float rx = Mth.cos(ang) * 2.35F;
                float rz = backZ + Mth.sin(ang) * 1.35F;
                SanZhenMingZiSwordMesh.emitOctPrism(barkVc, m,
                        0.0F, 0.52F, backZ, rx, 0.02F, rz,
                        0.24F, 0.24F, 0.05F, 0.05F, barkCol, false);
            }
            for (int b = 0; b < TREE_BRANCH_PATHS.length; b++) {
                float[][] pts = TREE_BRANCH_PATHS[b];
                float baseR = b < 2 ? 0.23F : (b < 6 ? 0.135F : (b < 12 ? 0.085F : 0.052F));
                float tipR = b < 2 ? 0.135F : (b < 6 ? 0.065F : (b < 12 ? 0.026F : 0.012F));
                for (int s = 0; s < pts.length - 1; s++) {
                    float t0 = s / (float) (pts.length - 1);
                    float t1 = (s + 1) / (float) (pts.length - 1);
                    SanZhenMingZiSwordMesh.emitOctPrism(barkVc, m,
                            pts[s][0], pts[s][1], backZ - pts[s][2],
                            pts[s + 1][0], pts[s + 1][1], backZ - pts[s + 1][2],
                            Mth.lerp(t0, baseR, tipR), Mth.lerp(t0, baseR, tipR),
                            Mth.lerp(t1, baseR, tipR), Mth.lerp(t1, baseR, tipR),
                            barkCol, false);
                }
            }
            SanZhenMingZiSwordMesh.emitOctPrism(barkVc, m,
                    -1.25F, 3.85F, backZ - 0.18F, -0.62F, 4.95F, backZ - 0.18F,
                    0.052F, 0.052F, 0.014F, 0.014F, barkCol, false);

            VertexConsumer eclipseVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_tree_eclipse", TEX_BLACK_ECLIPSE));
            SanZhenMingZiSwordMesh.emitZQuad(eclipseVc, m,
                    0.0F, 4.65F, backZ - 0.36F, 2.48F, 2.48F, FastColor.ARGB32.color(255, 255, 255, 255));

            VertexConsumer leafVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_tree_leaves", TEX_CYAN_LEAF));
            int leafCol = FastColor.ARGB32.color(250, 255, 255, 255);
            float[][] baseFlames = {
                    {-1.35F, 0.02F,  0.10F, 1.40F, 1.00F},
                    { 1.35F, 0.02F,  0.10F, 1.40F, 1.00F},
                    {-2.05F, 0.02F, -0.55F, 1.65F, 1.18F},
                    { 2.05F, 0.02F, -0.55F, 1.65F, 1.18F},
                    {-1.50F, 0.02F, -1.45F, 1.58F, 1.12F},
                    { 1.50F, 0.02F, -1.45F, 1.58F, 1.12F},
                    { 0.00F, 0.02F, -1.95F, 1.75F, 1.25F},
            };
            for (int i = 0; i < baseFlames.length; i++) {
                float[] bf = baseFlames[i];
                emitWorldFlameLeafCluster(pose, leafVc, bf[0], bf[1], bf[2], bf[3], bf[4], time, i * 0.95F, leafCol);
            }
            for (int i = 0; i < ChangShiMingZiEngine.BRANCH_SOCKETS.length; i++) {
                float[] sock = ChangShiMingZiEngine.BRANCH_SOCKETS[i];
                float h = (i >= 6) ? 2.28F : 1.88F;
                float w = (i >= 6) ? 1.68F : 1.38F;
                emitWorldFlameLeafCluster(pose, leafVc, sock[0], sock[1] - 0.38F, backZ - sock[2],
                        h, w, time, i * 1.17F, leafCol);
            }
            for (int b = 12; b < TREE_BRANCH_PATHS.length; b++) {
                float[] tip = TREE_BRANCH_PATHS[b][3];
                emitWorldFlameLeafCluster(pose, leafVc, tip[0], tip[1] - 0.25F, backZ - tip[2],
                        1.55F, 1.12F, time, b * 1.31F, leafCol);
            }
            emitWorldFlameLeafCluster(pose, leafVc, -0.62F, 4.92F, backZ - 0.16F, 0.65F, 0.46F, time, 2.5F, leafCol);

            renderAstralMingZiSteve(mc, pose, buffer, casterEntity, time, backZ + 0.38F);
            renderRelicsOnBurningBranches(mc, pose, buffer, st.branchRelics, time, backZ);

            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_tree_glow", TEX_SOFT_GLOW));
            SanZhenMingZiSwordMesh.emitCrossedGlow(glowVc, m, 0.0F, 4.55F, backZ + 0.20F, 1.75F, 2.05F,
                    FastColor.ARGB32.color(52, 185, 255, 245));
        } finally {
            pose.popPose();
        }
    }

    private static void emitWorldFlameLeafCluster(PoseStack pose, VertexConsumer vc,
                                                  float cx, float baseY, float cz,
                                                  float height, float width,
                                                  float time, float phase, int col) {
        float swayX = 0.14F * Mth.sin(time * 0.15F + phase);
        float swayZ = 0.10F * Mth.cos(time * 0.13F + phase * 1.3F);
        float breatheH = height * (0.94F + 0.08F * Mth.sin(time * 0.21F + phase));
        float hw = width * 0.5F;
        Matrix4f m = pose.last().pose();

        for (int p = 0; p < 3; p++) {
            float ang = p * (Mth.PI / 3.0F) + 0.15F * Mth.sin(phase);
            float dx = Mth.cos(ang) * hw;
            float dz = Mth.sin(ang) * hw;
            SanZhenMingZiSwordMesh.emitRawQuad(vc, m,
                    cx - dx, baseY, cz - dz, 0.0F, 1.0F,
                    cx + dx, baseY, cz + dz, 1.0F, 1.0F,
                    cx + dx + swayX, baseY + breatheH, cz + dz + swayZ, 1.0F, 0.0F,
                    cx - dx + swayX, baseY + breatheH, cz - dz + swayZ, 0.0F, 0.0F,
                    col);
        }
    }

    private static void renderAstralMingZiSteve(Minecraft mc, PoseStack pose, MultiBufferSource buffer,
                                                Entity casterEntity, float time, float localZ) {
        AbstractClientPlayer player = (casterEntity instanceof AbstractClientPlayer ap) ? ap : mc.player;
        if (player == null) return;
        if (!(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer pr)) return;
        PlayerModel<AbstractClientPlayer> model = pr.getModel();

        boolean prevHat = model.hat.visible;
        boolean prevJacket = model.jacket.visible;
        boolean prevLS = model.leftSleeve.visible;
        boolean prevRS = model.rightSleeve.visible;
        boolean prevLP = model.leftPants.visible;
        boolean prevRP = model.rightPants.visible;
        float pHeadX = model.head.xRot, pHeadY = model.head.yRot, pHeadZ = model.head.zRot;
        float pBodyX = model.body.xRot, pBodyY = model.body.yRot, pBodyZ = model.body.zRot;
        float pRArmX = model.rightArm.xRot, pRArmY = model.rightArm.yRot, pRArmZ = model.rightArm.zRot;
        float pLArmX = model.leftArm.xRot, pLArmY = model.leftArm.yRot, pLArmZ = model.leftArm.zRot;
        float pRLegX = model.rightLeg.xRot, pRLegY = model.rightLeg.yRot, pRLegZ = model.rightLeg.zRot;
        float pLLegX = model.leftLeg.xRot, pLLegY = model.leftLeg.yRot, pLLegZ = model.leftLeg.zRot;

        pose.pushPose();
        try {
            float hoverY = 4.55F + 0.12F * Mth.sin(time * 0.10F);
            pose.translate(0.0F, hoverY, localZ);
            pose.scale(1.30F, 1.30F, 1.30F);
            pose.mulPose(Axis.YP.rotationDegrees(180.0F));
            pose.scale(-1.0F, -1.0F, 1.0F);
            pose.translate(0.0F, -0.75F, 0.0F);

            model.head.visible = true;
            model.body.visible = true;
            model.leftArm.visible = true;
            model.rightArm.visible = true;
            model.leftLeg.visible = true;
            model.rightLeg.visible = true;
            model.hat.visible = false;
            model.jacket.visible = false;
            model.leftSleeve.visible = false;
            model.rightSleeve.visible = false;
            model.leftPants.visible = false;
            model.rightPants.visible = false;
            model.riding = false;
            model.young = false;

            float breath = Mth.sin(time * 0.09F);
            model.head.setRotation(0.06F + 0.02F * breath, -0.06F, 0.0F);
            model.body.setRotation(0.03F, 0.05F, 0.0F);
            model.rightArm.setRotation(-0.62F + 0.05F * breath, -0.18F, 0.46F + 0.04F * breath);
            model.leftArm.setRotation(-0.42F - 0.05F * breath, 0.18F, -0.62F - 0.04F * breath);
            model.rightLeg.setRotation(-0.52F + 0.04F * breath, -0.10F, 0.06F);
            model.leftLeg.setRotation(0.14F - 0.03F * breath, 0.06F, -0.05F);

            VertexConsumer astralSolid = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_ASTRAL_SKIN));
            model.renderToBuffer(pose, astralSolid, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);

            pose.pushPose();
            model.head.translateAndRotate(pose);
            Matrix4f hm = pose.last().pose();
            SanZhenMingZiSwordMesh.emitOctPrism(astralSolid, hm,
                    0.0F, -0.50F, 0.02F, 0.0F, -0.70F, 0.04F,
                    0.115F, 0.115F, 0.088F, 0.088F, FastColor.ARGB32.color(255, 255, 245, 195), false);
            pose.popPose();

            VertexConsumer sleeveVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_astral_ribbons", TEX_ROBE_RIBBON));
            renderImmortalVestmentOverArmor(pose, sleeveVc, model, time, true);
        } finally {
            model.hat.visible = prevHat;
            model.jacket.visible = prevJacket;
            model.leftSleeve.visible = prevLS;
            model.rightSleeve.visible = prevRS;
            model.leftPants.visible = prevLP;
            model.rightPants.visible = prevRP;
            model.head.setRotation(pHeadX, pHeadY, pHeadZ);
            model.body.setRotation(pBodyX, pBodyY, pBodyZ);
            model.rightArm.setRotation(pRArmX, pRArmY, pRArmZ);
            model.leftArm.setRotation(pLArmX, pLArmY, pLArmZ);
            model.rightLeg.setRotation(pRLegX, pRLegY, pRLegZ);
            model.leftLeg.setRotation(pLLegX, pLLegY, pLLegZ);
            pose.popPose();
        }
    }

    private static void renderRelicsOnBurningBranches(Minecraft mc, PoseStack pose, MultiBufferSource buffer,
                                                      List<ItemStack> relics, float time, float backZ) {
        if (relics == null || relics.isEmpty()) return;
        int count = Math.min(relics.size(), ChangShiMingZiEngine.BRANCH_SOCKETS.length);

        VertexConsumer sealVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_branch_seal", TEX_SEAL_ARRAY));
        Matrix4f treeM = pose.last().pose();
        for (int i = 0; i < count; i++) {
            ItemStack st = relics.get(i);
            if (st.isEmpty()) continue;
            float[] sock = ChangShiMingZiEngine.BRANCH_SOCKETS[i];
            float bob = 0.09F * Mth.sin(time * 0.14F + i * 0.9F);
            SanZhenMingZiSwordMesh.emitRotatedYDisc(sealVc, treeM,
                    sock[0], sock[1] + 0.08F + bob, backZ - sock[2] + 0.24F,
                    0.68F, time * 0.04F + i, FastColor.ARGB32.color(235, 255, 236, 152));
        }

        var itemRenderer = mc.getItemRenderer();
        for (int i = 0; i < count; i++) {
            ItemStack st = relics.get(i);
            if (st.isEmpty()) continue;
            float[] sock = ChangShiMingZiEngine.BRANCH_SOCKETS[i];
            float bob = 0.10F * Mth.sin(time * 0.14F + i * 0.9F);
            pose.pushPose();
            pose.translate(sock[0], sock[1] + 0.42F + bob, backZ - sock[2] + 0.26F);
            pose.mulPose(Axis.YP.rotationDegrees(time * 2.4F + i * 37.0F));
            pose.mulPose(Axis.ZP.rotationDegrees(15.0F * Mth.sin(time * 0.08F + i)));
            float sc = (st.is(WanYeItems.blade()) || st.is(WanYeItems.poMiBlade()) || st.is(WanYeItems.sanZhenMingZiJian()))
                    ? 0.85F : 1.35F;
            pose.scale(sc, sc, sc);
            itemRenderer.renderStatic(st, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, buffer, mc.level, i + 700);
            pose.popPose();
        }
    }

    private static void renderTimelineProjectionArcs(PoseStack pose, MultiBufferSource buffer,
                                                     float partial, float worldTime) {
        Matrix4f m = pose.last().pose();
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_proj_arc", TEX_SOFT_GLOW));
        for (TimelineProjectionArcVfx arc : PROJECTION_ARCS) {
            float p = Mth.clamp((arc.age + partial) / arc.maxAge, 0.0F, 1.0F);
            float env = Mth.sin(p * Mth.PI);
            int segs = 22;
            for (int s = 0; s <= segs; s++) {
                float t = s / (float) segs;
                double bx = Mth.lerp(t, arc.fromBranch.x, arc.toVessel.x);
                double bz = Mth.lerp(t, arc.fromBranch.z, arc.toVessel.z);
                double arch = Math.sin(t * Math.PI) * 2.6;
                double by = Mth.lerp(t, arc.fromBranch.y, arc.toVessel.y) + arch;
                float rad = (0.32F + 0.16F * Mth.sin(worldTime * 0.4F + s)) * env;
                int col = (s % 2 == 0)
                        ? FastColor.ARGB32.color((int) (235 * env), 96, 255, 220)
                        : FastColor.ARGB32.color((int) (235 * env), 255, 220, 78);
                SanZhenMingZiSwordMesh.emitCrossedGlow(glowVc, m, (float) bx, (float) by, (float) bz, rad, rad, col);
            }
        }

        VertexConsumer sealVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_proj_target_seal", TEX_SEAL_ARRAY));
        for (TimelineProjectionArcVfx arc : PROJECTION_ARCS) {
            float p = Mth.clamp((arc.age + partial) / arc.maxAge, 0.0F, 1.0F);
            float env = Mth.sin(p * Mth.PI);
            float r = 0.85F + 2.15F * p;
            SanZhenMingZiSwordMesh.emitRotatedYDisc(sealVc, m,
                    (float) arc.toVessel.x, (float) arc.toVessel.y + 0.05F, (float) arc.toVessel.z,
                    r, worldTime * 0.08F, FastColor.ARGB32.color((int) (245 * env), 255, 232, 138));
        }
    }

    private static void renderRelicBursts(PoseStack pose, MultiBufferSource buffer, float partial) {
        Matrix4f m = pose.last().pose();
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_relic_burst", TEX_SOFT_GLOW));
        for (RelicBurstVfx b : RELIC_BURSTS) {
            float p = Mth.clamp((b.age + partial) / b.maxAge, 0.0F, 1.0F);
            float fade = 1.0F - p;
            for (int s = 0; s <= 12; s++) {
                float t = s / 12.0F;
                float x = (float) Mth.lerp(t, b.from.x, b.to.x);
                float y = (float) Mth.lerp(t, b.from.y, b.to.y);
                float z = (float) Mth.lerp(t, b.from.z, b.to.z);
                float r = (0.26F + 0.22F * t) * b.scale * fade;
                int col = b.kind >= 1.0F
                        ? FastColor.ARGB32.color((int) (235 * fade), 255, 224, 96)
                        : FastColor.ARGB32.color((int) (225 * fade), 108, 255, 228);
                SanZhenMingZiSwordMesh.emitCrossedGlow(glowVc, m, x, y, z, r, r, col);
            }
            SanZhenMingZiSwordMesh.emitCrossedGlow(glowVc, m,
                    (float) b.to.x, (float) b.to.y, (float) b.to.z,
                    1.95F * b.scale * (0.5F + p), 1.95F * b.scale * (0.5F + p),
                    FastColor.ARGB32.color((int) (220 * fade), 175, 255, 238));
        }
    }

    private static void renderDoorNailEpicSequence(PoseStack pose, MultiBufferSource buffer,
                                                   DoorNailDescentVfx vfx, float partial, float worldTime) {
        float age = vfx.age + partial;
        float fade = age > vfx.maxAge - 20.0F ? Mth.clamp((vfx.maxAge - age) / 20.0F, 0.0F, 1.0F) : 1.0F;

        if (fade > 0.1F) {
            pose.pushPose();
            pose.translate(vfx.hiltPos.x, vfx.hiltPos.y + 4.5F + 0.18F * Mth.sin(worldTime * 0.10F), vfx.hiltPos.z);
            pose.scale(6.2F * fade, 6.2F * fade, 6.2F * fade);
            SanZhenMingZiSwordMesh.renderPagodaHilt(pose, buffer, worldTime, 1.0F, true, 6.5F);
            pose.popPose();
        }

        pose.pushPose();
        pose.translate(vfx.impactPos.x, vfx.impactPos.y, vfx.impactPos.z);
        SanZhenMingZiSwordMesh.renderColossalDoorNailBlade(pose, buffer, age, vfx.maxAge, worldTime);
        pose.popPose();

        if (age < 38.0F) {
            float boltFade = 1.0F - (age / 38.0F);
            VertexConsumer boltVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_doornail_bolts", TEX_CAUSAL_LIGHTNING));
            Matrix4f m = pose.last().pose();
            int col = FastColor.ARGB32.color(Mth.clamp((int) (245 * boltFade), 0, 255), 210, 252, 255);
            for (int b = 0; b < vfx.lightningCount; b++) {
                float ang = (b / (float) vfx.lightningCount) * Mth.TWO_PI + 0.45F;
                float dist = 7.2F + (b % 3) * 3.4F;
                float bx = (float) vfx.impactPos.x + Mth.cos(ang) * dist;
                float bz = (float) vfx.impactPos.z + Mth.sin(ang) * dist;
                float by = (float) vfx.impactPos.y;
                SanZhenMingZiSwordMesh.emitVerticalCrossLightning(boltVc, m, bx, by, bz, 84.0F, 2.2F, col);
            }
        }
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);

        ClientTreeState st = STATES.get(mc.player.getId());
        boolean holdingMingZi = mc.player.getMainHandItem().is(WanYeItems.changShiMingZi())
                || mc.player.getOffhandItem().is(WanYeItems.changShiMingZi())
                || mc.player.getMainHandItem().is(WanYeItems.sanZhenMingZiJian())
                || mc.player.getOffhandItem().is(WanYeItems.sanZhenMingZiJian());

        if ((st != null && st.active) || holdingMingZi) {
            renderMingZiHudBadge(gg, mc, w, h, st);
        }

        if (bannerTicksLeft > 0 && bannerKind >= 0) {
            float p = 1.0F - Mth.clamp((bannerTicksLeft - partial) / (float) bannerTotalTicks, 0.0F, 1.0F);
            renderMangaTitleBanner(gg, mc, w, h, p, bannerKind);
        }
    }

    private static void renderMingZiHudBadge(GuiGraphics gg, Minecraft mc, int w, int h, ClientTreeState st) {
        boolean active = st != null && st.active;
        int relics = active ? st.branchRelics.size() : 0;
        Component title = Component.translatable(active
                ? "hud.wanyeyouri.mingzi_active_title"
                : "hud.wanyeyouri.mingzi_idle_title");
        Component sub = active
                ? Component.translatable("hud.wanyeyouri.mingzi_active_sub", relics,
                st.projectedSample.isEmpty() ? "—" : st.projectedSample.getHoverName().getString())
                : Component.translatable("hud.wanyeyouri.mingzi_idle_sub");

        int boxW = Math.max(152, Math.max(mc.font.width(title), mc.font.width(sub)) + 18);
        int x0 = 10;
        int y0 = PrefetchBodyRenderer.isLocalActive() ? 52 : 10;
        int x1 = x0 + boxW;
        int y1 = y0 + (active ? 34 : 26);

        gg.fill(x0, y0, x1, y1, 0xBA070D0C);
        gg.fill(x0, y0, x0 + 3, y1, active ? 0xFF28F0C0 : 0xFFE8BE58);
        gg.fill(x0, y1 - 1, x1, y1, 0x99F2C052);
        gg.drawString(mc.font, title, x0 + 8, y0 + 4, active ? 0xFF9EFFEA : 0xFFFFDC84, true);
        gg.drawString(mc.font, sub, x0 + 8, y0 + 15, 0xCCCEE8E2, false);

        if (active) {
            float frac = Mth.clamp(st.remainingTicks / (float) st.maxTicks, 0.0F, 1.0F);
            int bx0 = x0 + 8, bx1 = x1 - 8, by = y1 - 6;
            gg.fill(bx0, by, bx1, by + 3, 0x66122420);
            int fw = Math.round((bx1 - bx0) * frac);
            if (fw > 0) {
                gg.fill(bx0, by, bx0 + fw, by + 3, 0xEE34F5C8);
            }
        }
    }

    private static void renderMangaTitleBanner(GuiGraphics gg, Minecraft mc, int w, int h, float p, int kind) {
        float env = p < 0.16F ? (p / 0.16F) : (p < 0.62F ? 1.0F : 1.0F - (p - 0.62F) / 0.38F);
        env = Mth.clamp(env, 0.0F, 1.0F);
        if (env <= 0.02F) return;

        Component sub = Component.translatable(switch (kind) {
            case 1 -> "hud.wanyeyouri.mingzi_banner_sword_sub";
            case 2 -> "hud.wanyeyouri.mingzi_banner_proj_sub";
            default -> "hud.wanyeyouri.mingzi_banner_enter_sub";
        });
        Component main = Component.translatable(switch (kind) {
            case 1 -> "hud.wanyeyouri.mingzi_banner_sword";
            case 2 -> "hud.wanyeyouri.mingzi_banner_proj";
            default -> "hud.wanyeyouri.mingzi_banner_enter";
        });

        int cy = Math.round(h * 0.24F);
        int stripW = Math.min(w - 40, 420);
        int x0 = (w - stripW) / 2;
        int x1 = x0 + stripW;
        int stripH = 38;
        int bgA = Math.round(176 * env);
        int borderA = Math.round(235 * env);

        RenderSystem.enableBlend();
        gg.fill(x0, cy - stripH / 2, x1, cy + stripH / 2, (bgA << 24) | 0x0A1412);
        gg.fill(x0, cy - stripH / 2, x1, cy - stripH / 2 + 2, (borderA << 24) | 0x2CE8BA);
        gg.fill(x0, cy + stripH / 2 - 2, x1, cy + stripH / 2, (borderA << 24) | 0xF5C254);

        int textA = Math.max(8, Math.round(255 * env));
        int subX = (w - mc.font.width(sub)) / 2;
        gg.drawString(mc.font, sub, subX, cy - 14, (textA << 24) | 0xF6CF72, true);

        poseScaledCenteredText(gg, mc, main, w / 2, cy - 1, 1.50F, (textA << 24) | 0xC4FFF0);
    }

    private static void poseScaledCenteredText(GuiGraphics gg, Minecraft mc, Component text,
                                               int cx, int y, float scale, int argb) {
        PoseStack ps = gg.pose();
        ps.pushPose();
        ps.translate(cx, y, 0.0F);
        ps.scale(scale, scale, 1.0F);
        gg.drawString(mc.font, text, -mc.font.width(text) / 2, 0, argb, true);
        ps.popPose();
    }
}
