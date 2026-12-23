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
 * 「常世万法仙君 · 常世明子」v2.4 水墨重彩质感精修 3D 渲染总控器：
 * <ul>
 *   <li>曲铁盘龙连续焊接 Catmull-Rom 古梅虬枝：横逸盘根、树节鼓包、焦墨外轮廓 + 洒金皴擦树皮 + 逐顶点青碧火光圆柱漫射；</li>
 *   <li>四形态手绘水墨勾边青碧灵火图集（{@code mingzi_cyan_flame_atlas.png}）：顺枝蜿蜒舔舐斜火、托宝分叉火巢、修长 S 型冠火与簇拥根火，全程轴向正对相机波浪摇曳，彻底消除十字交叉纸片黑条纹；</li>
 *   <li>穿盔甲史蒂夫双肩与双臂生长弯曲盘折古木燃枝，不覆盖原版盔甲；</li>
 *   <li>三真明子剑多层景深手绘青绿重彩祥云海与游离丝云。</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class ChangShiMingZiRenderer {
    private static final ResourceLocation TEX_INK_BARK = mingziTex("mingzi_ink_bark.png");
    private static final ResourceLocation TEX_CYAN_FLAME_ATLAS = mingziTex("mingzi_cyan_flame_atlas.png");
    private static final ResourceLocation TEX_BLACK_ECLIPSE = mingziTex("mingzi_black_eclipse.png");
    private static final ResourceLocation TEX_CRIMSON_SUN = mingziTex("mingzi_crimson_sun.png");
    private static final ResourceLocation TEX_ASTRAL_SKIN = mingziTex("mingzi_astral_skin.png");
    private static final ResourceLocation TEX_ROBE_RIBBON = mingziTex("mingzi_robe_ribbon.png");
    private static final ResourceLocation TEX_CLOUD_WISP = mingziTex("mingzi_cloud_wisp.png");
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

    private static final float[][][] GNARLED_DRAGON_ROOTS = {
            {{-0.12F, 0.58F,  0.02F}, {-0.95F, 0.22F, -0.35F}, {-2.05F, 0.28F, -0.68F}, {-3.15F, 0.03F, -1.12F}},
            {{ 0.12F, 0.58F,  0.02F}, { 0.98F, 0.20F, -0.32F}, { 2.12F, 0.26F, -0.72F}, { 3.22F, 0.03F, -1.08F}},
            {{-0.20F, 0.46F, -0.05F}, {-1.25F, 0.16F,  0.22F}, {-2.42F, 0.19F,  0.55F}, {-3.48F, 0.02F,  0.72F}},
            {{ 0.20F, 0.46F, -0.05F}, { 1.28F, 0.15F,  0.24F}, { 2.48F, 0.18F,  0.52F}, { 3.52F, 0.02F,  0.76F}},
            {{-0.08F, 0.48F,  0.10F}, {-0.62F, 0.18F,  0.78F}, {-1.38F, 0.12F,  1.45F}, {-2.05F, 0.02F,  1.95F}},
            {{ 0.08F, 0.48F,  0.10F}, { 0.65F, 0.18F,  0.80F}, { 1.42F, 0.12F,  1.48F}, { 2.10F, 0.02F,  1.92F}},
            {{-0.10F, 0.42F, -0.14F}, {-0.55F, 0.16F, -0.88F}, {-0.95F, 0.03F, -1.68F}},
            {{ 0.10F, 0.42F, -0.14F}, { 0.58F, 0.16F, -0.86F}, { 0.98F, 0.03F, -1.65F}},
    };

    private static final float[][][] PRIMARY_GNARLED_BOUGHS = {
            {{-0.14F, 0.12F,  0.00F}, {-1.35F, 0.48F, -0.18F}, {-2.55F, 1.32F, -0.36F}, {-2.35F, 2.55F, -0.45F},
             {-3.42F, 3.72F, -0.52F}, {-4.25F, 4.68F, -0.42F}, {-3.90F, 5.55F, -0.30F}, {-2.68F, 6.72F, -0.38F}, {-1.25F, 7.45F, -0.35F}},
            {{ 0.14F, 0.12F,  0.00F}, { 1.42F, 0.44F, -0.15F}, { 2.62F, 1.25F, -0.34F}, { 2.35F, 2.55F, -0.45F},
             { 3.48F, 3.65F, -0.48F}, { 4.28F, 4.62F, -0.38F}, { 3.90F, 5.55F, -0.30F}, { 2.62F, 6.68F, -0.36F}, { 1.25F, 7.45F, -0.35F}},
            {{-1.18F, 0.45F, -0.12F}, {-2.38F, 1.05F,  0.14F}, {-3.58F, 2.25F,  0.32F}, {-3.45F, 3.85F,  0.25F},
             {-3.82F, 5.15F,  0.48F}, {-2.55F, 6.65F,  0.55F}, {-1.68F, 7.62F,  0.42F}},
            {{ 1.22F, 0.42F, -0.12F}, { 2.45F, 1.02F,  0.16F}, { 3.62F, 2.20F,  0.30F}, { 3.45F, 3.85F,  0.25F},
             { 3.78F, 5.12F,  0.46F}, { 2.55F, 6.65F,  0.55F}, { 1.65F, 7.58F,  0.40F}},
            {{-0.28F, 0.22F, -0.04F}, {-1.12F, 1.28F, -0.32F}, {-1.05F, 2.65F, -0.68F}, {-1.85F, 4.75F, -1.05F}, {-1.42F, 6.25F, -0.95F}},
            {{ 0.28F, 0.22F, -0.04F}, { 1.15F, 1.24F, -0.30F}, { 1.08F, 2.62F, -0.66F}, { 1.85F, 4.75F, -1.05F}, { 1.45F, 6.22F, -0.92F}},
    };

    private static final float[][][] SECONDARY_CROOKED_BOUGHS = {
            {{-2.38F, 1.05F,  0.14F}, {-3.45F, 1.18F,  0.02F}, {-4.38F, 1.82F, -0.18F}, {-4.85F, 2.75F, -0.32F}},
            {{ 2.45F, 1.02F,  0.16F}, { 3.52F, 1.14F,  0.04F}, { 4.42F, 1.78F, -0.16F}, { 4.88F, 2.72F, -0.30F}},
            {{-2.35F, 2.55F, -0.45F}, {-1.65F, 3.12F, -0.22F}, {-1.12F, 3.78F, -0.08F}},
            {{ 2.35F, 2.55F, -0.45F}, { 1.68F, 3.08F, -0.20F}, { 1.15F, 3.74F, -0.06F}},
            {{-3.45F, 3.85F,  0.25F}, {-4.45F, 4.12F,  0.32F}, {-5.18F, 4.95F,  0.22F}, {-5.35F, 5.82F,  0.08F}},
            {{ 3.45F, 3.85F,  0.25F}, { 4.48F, 4.08F,  0.30F}, { 5.20F, 4.92F,  0.20F}, { 5.38F, 5.78F,  0.06F}},
            {{-2.55F, 1.32F, -0.36F}, {-3.35F, 2.05F, -0.82F}, {-4.12F, 3.08F, -1.15F}, {-4.62F, 4.05F, -1.28F}},
            {{ 2.62F, 1.25F, -0.34F}, { 3.38F, 2.02F, -0.80F}, { 4.15F, 3.05F, -1.12F}, { 4.65F, 4.02F, -1.25F}},
            {{-3.90F, 5.55F, -0.30F}, {-4.55F, 6.45F, -0.18F}, {-4.32F, 7.55F, -0.05F}, {-3.78F, 8.35F,  0.05F}},
            {{ 3.90F, 5.55F, -0.30F}, { 4.58F, 6.42F, -0.16F}, { 4.35F, 7.52F, -0.04F}, { 3.80F, 8.32F,  0.06F}},
            {{-2.55F, 6.65F,  0.55F}, {-3.12F, 7.58F,  0.52F}, {-2.88F, 8.58F,  0.38F}},
            {{ 2.55F, 6.65F,  0.55F}, { 3.15F, 7.55F,  0.50F}, { 2.90F, 8.55F,  0.36F}},
            {{-1.25F, 7.45F, -0.35F}, {-1.52F, 8.35F, -0.28F}, {-1.05F, 9.08F, -0.18F}},
            {{ 1.25F, 7.45F, -0.35F}, { 1.54F, 8.32F, -0.26F}, { 1.08F, 9.05F, -0.16F}},
    };

    private static final float[][][] PIERCING_CALLIGRAPHIC_TWIGS = {
            {{-1.12F, 1.28F, -0.32F}, {-0.62F, 1.72F, -0.12F}, {-0.38F, 2.28F, -0.06F}, {-0.18F, 2.62F, -0.04F}},
            {{-0.62F, 1.72F, -0.12F}, {-0.84F, 2.18F, -0.08F}},
            {{ 1.15F, 1.24F, -0.30F}, { 0.66F, 1.76F, -0.12F}, { 0.42F, 2.32F, -0.06F}},
            {{-1.05F, 2.65F, -0.68F}, {-0.88F, 3.55F, -0.36F}, {-0.64F, 4.25F, -0.24F}, {-0.45F, 4.92F, -0.20F}},
            {{-0.64F, 4.25F, -0.24F}, {-0.96F, 4.68F, -0.22F}},
            {{-0.54F, 4.55F, -0.22F}, {-0.18F, 4.82F, -0.20F}},
            {{-3.45F, 1.18F,  0.02F}, {-3.95F, 0.78F,  0.24F}, {-4.45F, 0.92F,  0.38F}},
            {{ 3.52F, 1.14F,  0.04F}, { 4.02F, 0.76F,  0.26F}, { 4.50F, 0.90F,  0.40F}},
            {{-4.85F, 2.75F, -0.32F}, {-5.45F, 3.18F, -0.45F}, {-5.78F, 3.72F, -0.52F}},
            {{-5.45F, 3.18F, -0.45F}, {-5.72F, 2.88F, -0.56F}},
            {{ 4.88F, 2.72F, -0.30F}, { 5.48F, 3.15F, -0.44F}, { 5.80F, 3.68F, -0.50F}},
            {{ 5.48F, 3.15F, -0.44F}, { 5.75F, 2.85F, -0.54F}},
            {{-2.35F, 2.55F, -0.45F}, {-2.98F, 2.95F, -0.68F}, {-3.48F, 3.48F, -0.82F}},
            {{-2.98F, 2.95F, -0.68F}, {-3.32F, 2.68F, -0.85F}},
            {{ 2.35F, 2.55F, -0.45F}, { 2.98F, 2.95F, -0.68F}, { 3.48F, 3.48F, -0.82F}},
            {{ 2.98F, 2.95F, -0.68F}, { 3.32F, 2.68F, -0.85F}},
            {{-3.45F, 3.85F,  0.25F}, {-4.12F, 4.52F,  0.48F}, {-4.68F, 5.18F,  0.58F}},
            {{-4.12F, 4.52F,  0.48F}, {-4.58F, 4.28F,  0.62F}},
            {{ 3.45F, 3.85F,  0.25F}, { 4.12F, 4.52F,  0.48F}, { 4.68F, 5.18F,  0.58F}},
            {{ 4.12F, 4.52F,  0.48F}, { 4.58F, 4.28F,  0.62F}},
            {{-1.85F, 4.75F, -1.05F}, {-2.38F, 5.42F, -1.26F}, {-2.68F, 6.02F, -1.35F}},
            {{ 1.85F, 4.75F, -1.05F}, { 2.38F, 5.42F, -1.26F}, { 2.68F, 6.02F, -1.35F}},
            {{-3.90F, 5.55F, -0.30F}, {-4.68F, 6.12F, -0.48F}, {-5.22F, 6.78F, -0.58F}},
            {{-4.68F, 6.12F, -0.48F}, {-5.05F, 5.78F, -0.62F}},
            {{ 3.90F, 5.55F, -0.30F}, { 4.68F, 6.12F, -0.48F}, { 5.22F, 6.78F, -0.58F}},
            {{ 4.68F, 6.12F, -0.48F}, { 5.05F, 5.78F, -0.62F}},
            {{-5.35F, 5.82F,  0.08F}, {-5.88F, 6.42F,  0.14F}, {-6.08F, 7.05F,  0.18F}},
            {{ 5.38F, 5.78F,  0.06F}, { 5.90F, 6.38F,  0.12F}, { 6.10F, 7.02F,  0.16F}},
            {{-2.55F, 6.65F,  0.55F}, {-3.05F, 7.38F,  0.76F}, {-3.35F, 8.12F,  0.88F}},
            {{ 2.55F, 6.65F,  0.55F}, { 3.05F, 7.38F,  0.76F}, { 3.35F, 8.12F,  0.88F}},
            {{-1.25F, 7.45F, -0.35F}, {-0.68F, 8.18F, -0.44F}, {-0.24F, 8.85F, -0.48F}},
            {{ 1.25F, 7.45F, -0.35F}, { 0.68F, 8.18F, -0.44F}, { 0.24F, 8.85F, -0.48F}},
            {{-3.78F, 8.35F,  0.05F}, {-4.18F, 9.02F,  0.12F}},
            {{ 3.80F, 8.32F,  0.06F}, { 4.20F, 8.98F,  0.12F}},
            {{-1.05F, 9.08F, -0.18F}, {-0.65F, 9.58F, -0.14F}},
            {{ 1.08F, 9.05F, -0.16F}, { 0.68F, 9.55F, -0.12F}},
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
            desired = 9.5F;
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
                renderArmorEntwinedBranches(pose, barkVc, model, false);
                VertexConsumer rimVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
                renderArmorEntwinedBranches(pose, rimVc, model, true);

                VertexConsumer robeVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_mortal_vestment", TEX_ROBE_RIBBON));
                renderImmortalVestmentOverArmor(pose, robeVc, model, time, false);

                VertexConsumer leafVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_armor_flames", TEX_CYAN_FLAME_ATLAS));
                renderArmorBurningCyanLeaves(pose, leafVc, model, time);

                VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_mortal_sun", TEX_CRIMSON_SUN));
                pose.pushPose();
                model.body.translateAndRotate(pose);
                SanZhenMingZiSwordMesh.emitZQuad(sunVc, pose.last().pose(),
                        0.0F, 0.02F, 0.36F, 1.42F, 1.42F, FastColor.ARGB32.color(248, 255, 255, 255));
                pose.popPose();
            }

            if (st.deterrenceActive && !st.active) {
                pose.pushPose();
                model.body.translateAndRotate(pose);
                pose.translate(0.0F, -0.65F, 0.62F);
                pose.scale(2.15F, -2.15F, 2.15F);
                SanZhenMingZiSwordMesh.renderPagodaHilt(pose, buffer, time, 0.45F, true, 13.5F);
                pose.popPose();
            }
        } finally {
            pose.popPose();
        }
    }

    private static void renderArmorEntwinedBranches(PoseStack pose, VertexConsumer vc,
                                                    PlayerModel<AbstractClientPlayer> model, boolean rimPass) {
        pose.pushPose();
        model.body.translateAndRotate(pose);
        Matrix4f bm = pose.last().pose();
        for (int s = -1; s <= 1; s += 2) {
            float[][] shoulderBough = {
                    {s * 0.18F,  0.68F, -0.17F},
                    {s * 0.42F,  0.26F, -0.16F},
                    {s * 0.64F, -0.16F, -0.12F},
                    {s * 0.96F, -0.58F, -0.18F},
                    {s * 0.88F, -0.92F, -0.14F},
            };
            float[][] shoulderFork = {
                    {s * 0.58F, -0.06F, -0.13F},
                    {s * 0.88F, -0.18F,  0.04F},
                    {s * 1.08F, -0.42F,  0.10F},
            };
            float[][] waistSpur = {
                    {s * 0.20F,  0.64F,  0.16F},
                    {s * 0.48F,  0.38F,  0.19F},
                    {s * 0.72F,  0.16F,  0.14F},
            };
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, bm, shoulderBough, 0.0F, 0.058F, 0.011F, 3, 0.18F, true, rimPass);
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, bm, shoulderFork, 0.0F, 0.034F, 0.009F, 3, 0.12F, true, rimPass);
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, bm, waistSpur, 0.0F, 0.042F, 0.010F, 3, 0.14F, true, rimPass);
        }
        pose.popPose();

        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            if (side < 0) model.rightArm.translateAndRotate(pose);
            else model.leftArm.translateAndRotate(pose);
            Matrix4f am = pose.last().pose();
            float sx = side * 0.22F;
            float[][] armBough = {
                    {sx,         0.52F, -0.06F},
                    {sx * 1.65F, 0.12F, -0.12F},
                    {sx * 2.15F,-0.26F, -0.14F},
            };
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, am, armBough, 0.0F, 0.044F, 0.011F, 3, 0.15F, true, rimPass);
            pose.popPose();
        }
    }

    private static void renderArmorBurningCyanLeaves(PoseStack pose, VertexConsumer leafVc,
                                                     PlayerModel<AbstractClientPlayer> model, float time) {
        int col = FastColor.ARGB32.color(248, 255, 255, 255);
        pose.pushPose();
        model.body.translateAndRotate(pose);
        emitModelSpaceAtlasFlame(pose, leafVc, -0.82F, -0.26F, 0.14F, -18.0F, 0.72F, 0.48F, 0, false, time, 0.4F, col);
        emitModelSpaceAtlasFlame(pose, leafVc,  0.82F, -0.26F, 0.14F,  18.0F, 0.72F, 0.48F, 0, true,  time, 1.9F, col);
        emitModelSpaceAtlasFlame(pose, leafVc, -0.62F,  0.34F, -0.16F, -14.0F, 0.52F, 0.38F, 3, false, time, 2.8F, col);
        emitModelSpaceAtlasFlame(pose, leafVc,  0.62F,  0.34F, -0.16F,  14.0F, 0.52F, 0.38F, 3, true,  time, 4.1F, col);
        pose.popPose();

        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            if (side < 0) model.rightArm.translateAndRotate(pose);
            else model.leftArm.translateAndRotate(pose);
            emitModelSpaceAtlasFlame(pose, leafVc, side * 0.42F, -0.10F, 0.10F, side * 24.0F, 0.56F, 0.38F,
                    0, side > 0, time, side < 0 ? 0.9F : 3.1F, col);
            pose.popPose();
        }
    }

    private static void emitModelSpaceAtlasFlame(PoseStack pose, VertexConsumer vc,
                                                 float x, float y, float z, float yawDeg,
                                                 float height, float width, int variant, boolean flipU,
                                                 float time, float phase, int col) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        Matrix4f m = pose.last().pose();

        float uMin = ((variant & 1) == 0 ? 0.005F : 0.505F);
        float uMax = ((variant & 1) == 0 ? 0.495F : 0.995F);
        float vMin = ((variant >> 1) == 0 ? 0.005F : 0.505F);
        float vMax = ((variant >> 1) == 0 ? 0.495F : 0.995F);
        float uL = flipU ? uMax : uMin;
        float uR = flipU ? uMin : uMax;

        int segs = 4;
        float hw = width * 0.5F;
        for (int s = 0; s < segs; s++) {
            float t0 = s / (float) segs;
            float t1 = (s + 1) / (float) segs;
            float sw0 = 0.07F * t0 * t0 * Mth.sin(time * 0.22F - t0 * 2.8F + phase);
            float sw1 = 0.07F * t1 * t1 * Mth.sin(time * 0.22F - t1 * 2.8F + phase);
            float v0 = Mth.lerp(t0, vMax, vMin);
            float v1 = Mth.lerp(t1, vMax, vMin);
            SanZhenMingZiSwordMesh.emitRawQuad(vc, m,
                    -hw + sw0, -height * t0, 0.05F * t0, uL, v0,
                     hw + sw0, -height * t0, 0.05F * t0, uR, v0,
                     hw + sw1, -height * t1, 0.05F * t1, uR, v1,
                    -hw + sw1, -height * t1, 0.05F * t1, uL, v1, col);
        }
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
                renderChangShiMingZiSacredTree(mc, pose, buffer, st, ent, origin, cam, yaw, worldTime, partial, isLocalFirstPerson);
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
                                                       Vec3 origin, Vec3 camWorld, float yawDeg, float time, float partial,
                                                       boolean isLocalFirstPerson) {
        float grow = 1.0F;
        if (st.activatedClientTick >= 0 && mc.level != null) {
            float age = (mc.level.getGameTime() - st.activatedClientTick) + partial;
            grow = Mth.clamp(age / 12.0F, 0.08F, 1.0F);
            grow = 1.0F - (1.0F - grow) * (1.0F - grow);
        }

        float backZ = isLocalFirstPerson ? -2.15F : -1.45F;

        float relCamX = (float) (camWorld.x - origin.x);
        float relCamZ = (float) (camWorld.z - origin.z);
        float radYaw = yawDeg * Mth.DEG_TO_RAD;
        float cosY = Mth.cos(radYaw);
        float sinY = Mth.sin(radYaw);
        float camLocalX = relCamX * cosY - relCamZ * sinY;
        float camLocalZ = relCamX * sinY + relCamZ * cosY;

        pose.pushPose();
        pose.translate(origin.x, origin.y, origin.z);
        pose.mulPose(Axis.YP.rotationDegrees(-yawDeg));
        pose.scale(grow, grow, grow);
        try {
            Matrix4f m = pose.last().pose();

            VertexConsumer eclipseVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_tree_eclipse", TEX_BLACK_ECLIPSE));
            SanZhenMingZiSwordMesh.emitZQuad(eclipseVc, m,
                    0.0F, 4.70F, backZ - 0.54F, 2.52F, 2.52F, FastColor.ARGB32.color(255, 255, 255, 255));

            emitAllSacredTreeBranches(buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_INK_BARK)), m, backZ, false);
            emitAllSacredTreeBranches(buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE)), m, backZ, true);

            VertexConsumer flameVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_tree_flames", TEX_CYAN_FLAME_ATLAS));

            float[][] rootBedFlames = {
                    {-1.25F, -0.04F,  0.22F, 1.45F, 1.32F, -12.0F, 3},
                    { 1.25F, -0.04F,  0.22F, 1.45F, 1.32F,  12.0F, 3},
                    {-2.25F, -0.02F, -0.45F, 1.68F, 1.48F, -24.0F, 2},
                    { 2.25F, -0.02F, -0.45F, 1.68F, 1.48F,  24.0F, 2},
                    {-2.95F,  0.02F, -1.05F, 1.52F, 1.35F, -32.0F, 3},
                    { 2.95F,  0.02F, -1.05F, 1.52F, 1.35F,  32.0F, 3},
                    { 0.00F, -0.04F, -1.95F, 1.62F, 1.52F,   0.0F, 3},
            };
            for (int i = 0; i < rootBedFlames.length; i++) {
                float[] bf = rootBedFlames[i];
                emitPainterlyFlamePlume(flameVc, m, bf[0], bf[1], bf[2],
                        bf[3], bf[4], bf[5], (int) bf[6], bf[0] > 0.0F,
                        camLocalX, camLocalZ, time, i * 0.92F, 250);
            }

            float[][] boughLickingFlames = {
                    {-1.85F, 0.72F, -1.68F, 1.55F, 1.28F, -34.0F},
                    { 1.85F, 0.72F, -1.68F, 1.55F, 1.28F,  34.0F},
                    {-3.15F, 1.45F, -1.42F, 1.72F, 1.38F, -38.0F},
                    { 3.15F, 1.45F, -1.42F, 1.72F, 1.38F,  38.0F},
                    {-3.85F, 4.15F, -1.85F, 1.78F, 1.42F, -26.0F},
                    { 3.85F, 4.15F, -1.85F, 1.78F, 1.42F,  26.0F},
            };
            for (int i = 0; i < boughLickingFlames.length; i++) {
                float[] lf = boughLickingFlames[i];
                emitPainterlyFlamePlume(flameVc, m, lf[0], lf[1], backZ + (lf[2] + 1.45F),
                        lf[3], lf[4], lf[5], 2, lf[0] > 0.0F,
                        camLocalX, camLocalZ, time, i * 1.23F + 0.5F, 246);
            }

            for (int i = 0; i < ChangShiMingZiEngine.BRANCH_SOCKETS.length; i++) {
                float[] sock = ChangShiMingZiEngine.BRANCH_SOCKETS[i];
                float tilt = sock[0] < 0 ? -15.0F : 15.0F;
                boolean hasRelic = i < st.branchRelics.size() && !st.branchRelics.get(i).isEmpty();
                int variant = (hasRelic || i % 2 == 0) ? 1 : 0;
                float h = (variant == 1) ? 2.15F : 2.38F;
                float w = (variant == 1) ? 2.05F : 1.56F;
                emitPainterlyFlamePlume(flameVc, m, sock[0], sock[1] - 0.24F, backZ - sock[2],
                        h, w, tilt, variant, sock[0] > 0.0F,
                        camLocalX, camLocalZ, time, i * 1.17F, 252);
            }

            int[] crownForkIndices = {0, 1, 4, 5, 8, 9, 10, 11, 12, 13};
            for (int idx = 0; idx < crownForkIndices.length; idx++) {
                float[][] bough = SECONDARY_CROOKED_BOUGHS[crownForkIndices[idx]];
                float[] tip = bough[bough.length - 1];
                float tilt = tip[0] < 0 ? -18.0F : 18.0F;
                int var = (idx < 4) ? 2 : 0;
                emitPainterlyFlamePlume(flameVc, m, tip[0], tip[1] - 0.20F, backZ - tip[2],
                        1.95F, 1.42F, tilt, var, tip[0] > 0.0F,
                        camLocalX, camLocalZ, time, idx * 1.37F + 0.7F, 248);
            }

            emitPainterlyFlamePlume(flameVc, m, -0.45F, 4.86F, backZ - 0.18F,
                    0.72F, 0.48F, 4.0F, 0, false, camLocalX, camLocalZ, time, 2.5F, 252);

            for (int e = 0; e < 16; e++) {
                float life = (time * 0.017F + e / 16.0F) - Mth.floor(time * 0.017F + e / 16.0F);
                float env = Mth.sin(life * Mth.PI);
                float[] baseSock = ChangShiMingZiEngine.BRANCH_SOCKETS[e % ChangShiMingZiEngine.BRANCH_SOCKETS.length];
                float ex = baseSock[0] * (0.86F + 0.28F * Mth.sin(e * 2.1F)) + 0.36F * Mth.sin(time * 0.11F + e);
                float ey = baseSock[1] * 0.62F + life * 2.95F;
                float ez = backZ - baseSock[2] + 0.32F * Mth.cos(e * 1.7F);
                int eAlpha = Mth.clamp((int) (245 * env), 0, 248);
                float sc = 0.48F + 0.46F * env;
                emitPainterlyFlamePlume(flameVc, m, ex, ey, ez,
                        0.72F * sc, 0.48F * sc, 14.0F * Mth.sin(time * 0.14F + e),
                        0, (e % 2 == 1), camLocalX, camLocalZ, time * 1.25F, e * 0.9F, eAlpha);
            }

            renderAstralMingZiSteve(mc, pose, buffer, casterEntity, time, backZ + 0.38F);
            renderRelicsOnBurningBranches(mc, pose, buffer, st.branchRelics, time, backZ);

            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_tree_glow", TEX_SOFT_GLOW));
            SanZhenMingZiSwordMesh.emitCrossedGlow(glowVc, m, 0.0F, 4.55F, backZ + 0.20F, 1.60F, 1.90F,
                    FastColor.ARGB32.color(44, 185, 255, 245));
        } finally {
            pose.popPose();
        }
    }

    private static void emitAllSacredTreeBranches(VertexConsumer vc, Matrix4f m, float backZ, boolean rimPass) {
        for (float[][] root : GNARLED_DRAGON_ROOTS) {
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, m, root, backZ, 0.32F, 0.038F, 4, 0.16F, true, rimPass);
        }
        for (int i = 0; i < PRIMARY_GNARLED_BOUGHS.length; i++) {
            float[][] pts = PRIMARY_GNARLED_BOUGHS[i];
            float baseR = (i < 2) ? 0.36F : ((i < 4) ? 0.26F : 0.23F);
            float tipR = (i < 2) ? 0.088F : ((i < 4) ? 0.072F : 0.068F);
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, m, pts, backZ, baseR, tipR, 4, 0.20F, false, rimPass);
        }
        for (float[][] pts : SECONDARY_CROOKED_BOUGHS) {
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, m, pts, backZ, 0.148F, 0.026F, 4, 0.18F, true, rimPass);
        }
        for (float[][] pts : PIERCING_CALLIGRAPHIC_TWIGS) {
            SanZhenMingZiSwordMesh.emitGnarledBoughSpline(vc, m, pts, backZ, 0.068F, 0.008F, 3, 0.12F, true, rimPass);
        }
    }

    private static void emitPainterlyFlamePlume(VertexConsumer vc, Matrix4f m,
                                                float cx, float baseY, float cz,
                                                float height, float width, float tiltDeg,
                                                int variant, boolean flipU,
                                                float camLocalX, float camLocalZ,
                                                float time, float phase, int alpha) {
        if (alpha <= 2) return;
        float dxCam = camLocalX - cx;
        float dzCam = camLocalZ - cz;
        float hLen = Mth.sqrt(dxCam * dxCam + dzCam * dzCam);
        float rx, rz;
        if (hLen < 1e-3F) {
            rx = 1.0F;
            rz = 0.0F;
        } else {
            rx = -dzCam / hLen;
            rz = dxCam / hLen;
        }

        float uMin = ((variant & 1) == 0 ? 0.005F : 0.505F);
        float uMax = ((variant & 1) == 0 ? 0.495F : 0.995F);
        float vMin = ((variant >> 1) == 0 ? 0.005F : 0.505F);
        float vMax = ((variant >> 1) == 0 ? 0.495F : 0.995F);
        float uL = flipU ? uMax : uMin;
        float uR = flipU ? uMin : uMax;

        float breatheH = height * (0.94F + 0.08F * Mth.sin(time * 0.20F + phase));
        float hw = width * 0.5F * (0.96F + 0.05F * Mth.cos(time * 0.17F + phase));
        float tiltX = Mth.sin(tiltDeg * Mth.DEG_TO_RAD) * breatheH * 0.34F;
        int col = FastColor.ARGB32.color(alpha, 255, 255, 255);

        int segs = 5;
        for (int s = 0; s < segs; s++) {
            float f0 = s / (float) segs;
            float f1 = (s + 1) / (float) segs;

            float sway0 = 0.13F * width * f0 * f0 * Mth.sin(f0 * 4.0F - time * 0.24F + phase);
            float sway1 = 0.13F * width * f1 * f1 * Mth.sin(f1 * 4.0F - time * 0.24F + phase);
            float depth0 = 0.06F * width * f0 * Mth.cos(f0 * 3.2F - time * 0.19F + phase);
            float depth1 = 0.06F * width * f1 * Mth.cos(f1 * 3.2F - time * 0.19F + phase);

            float x0c = cx + tiltX * f0 + rx * sway0 - rz * depth0;
            float z0c = cz + rz * sway0 + rx * depth0;
            float x1c = cx + tiltX * f1 + rx * sway1 - rz * depth1;
            float z1c = cz + rz * sway1 + rx * depth1;

            float y0 = baseY + breatheH * f0;
            float y1 = baseY + breatheH * f1;
            float tv0 = Mth.lerp(f0, vMax, vMin);
            float tv1 = Mth.lerp(f1, vMax, vMin);

            SanZhenMingZiSwordMesh.emitRawQuad(vc, m,
                    x0c - rx * hw, y0, z0c - rz * hw, uL, tv0,
                    x0c + rx * hw, y0, z0c + rz * hw, uR, tv0,
                    x1c + rx * hw, y1, z1c + rz * hw, uR, tv1,
                    x1c - rx * hw, y1, z1c - rz * hw, uL, tv1,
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
            float hoverY = 4.62F + 0.12F * Mth.sin(time * 0.10F);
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

        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_relic_aura", TEX_SOFT_GLOW));
        Matrix4f treeM = pose.last().pose();
        for (int i = 0; i < count; i++) {
            ItemStack st = relics.get(i);
            if (st.isEmpty()) continue;
            float[] sock = ChangShiMingZiEngine.BRANCH_SOCKETS[i];
            float bob = 0.09F * Mth.sin(time * 0.14F + i * 0.9F);
            SanZhenMingZiSwordMesh.emitCrossedGlow(glowVc, treeM,
                    sock[0], sock[1] + 0.44F + bob, backZ - sock[2] + 0.24F,
                    0.50F, 0.50F, FastColor.ARGB32.color(88, 96, 255, 210));
        }

        var itemRenderer = mc.getItemRenderer();
        for (int i = 0; i < count; i++) {
            ItemStack st = relics.get(i);
            if (st.isEmpty()) continue;
            float[] sock = ChangShiMingZiEngine.BRANCH_SOCKETS[i];
            float bob = 0.10F * Mth.sin(time * 0.14F + i * 0.9F);
            pose.pushPose();
            pose.translate(sock[0], sock[1] + 0.44F + bob, backZ - sock[2] + 0.26F);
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
                        ? FastColor.ARGB32.color((int) (235 * env), 64, 255, 200)
                        : FastColor.ARGB32.color((int) (225 * env), 210, 255, 240);
                SanZhenMingZiSwordMesh.emitCrossedGlow(glowVc, m, (float) bx, (float) by, (float) bz, rad, rad, col);
            }
        }

        Vec3 camWorld = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_proj_wisps", TEX_CLOUD_WISP));
        for (TimelineProjectionArcVfx arc : PROJECTION_ARCS) {
            float p = Mth.clamp((arc.age + partial) / arc.maxAge, 0.0F, 1.0F);
            float env = Mth.sin(p * Mth.PI);
            int wAlpha = Mth.clamp((int) (242 * env), 0, 248);
            for (int k = 0; k < 6; k++) {
                float ang = k * (Mth.TWO_PI / 6.0F) + p * 3.2F;
                float rad = 0.55F + 1.45F * p;
                float wx = (float) arc.toVessel.x + Mth.cos(ang) * rad;
                float wy = (float) arc.toVessel.y + p * 1.65F + (k % 2) * 0.25F;
                float wz = (float) arc.toVessel.z + Mth.sin(ang) * rad;
                SanZhenMingZiSwordMesh.emitCameraFacingWaveSprite(wispVc, m,
                        wx, wy, wz, (float) camWorld.x, (float) camWorld.y, (float) camWorld.z,
                        0.48F * env, 0.38F * env, worldTime, k, 0.06F, (k % 2 == 1), wAlpha);
            }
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
                int col = FastColor.ARGB32.color((int) (230 * fade), 88, 255, 212);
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
            SanZhenMingZiSwordMesh.renderPagodaHilt(pose, buffer, worldTime, 1.0F, true, 5.5F);
            pose.popPose();
        }

        pose.pushPose();
        pose.translate(vfx.impactPos.x, vfx.impactPos.y, vfx.impactPos.z);
        SanZhenMingZiSwordMesh.renderColossalDoorNailBlade(pose, buffer, vfx.impactPos, age, vfx.maxAge, worldTime);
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
        gg.fill(x0, y1 - 1, x1, y1, 0x992CE8BA);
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
