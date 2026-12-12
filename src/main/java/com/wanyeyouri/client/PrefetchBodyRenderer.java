package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.FalseWorldSyncPayload;
import com.wanyeyouri.network.FalseWorldSyncPayload.FutureEchoEntry;
import com.wanyeyouri.network.NirvanaEffectPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「假世真界预取身」与「破迷除信剑」3D 世界空间国漫视觉渲染总控器。
 *
 * <h3>核心视觉支柱（1:1 对齐《日月同错》原画 11 张分镜）：</h3>
 * <ol>
 *   <li><b>荧光翡翠绿焰灵躯</b>：高饱和柠黄炽心 → 荧绿灵躯 → 翡翠暗青翻涌火尾披风 + 旋转亮绿肩部气环 + 燃烧头冠 + 荧光绿双瞳；</li>
 *   <li><b>假世真界锚点与未来预知残影</b>：冷蓝白碎裂空间锚柱 + 绿金虚线轨迹弧 + 淡绿半透明未来预知虚影 + 环绕蓄势的 3D「破迷除信剑」预取灵刃；</li>
 *   <li><b>破迷除信剑招式演出</b>：赤金黑墨硬边三连剑弧、5 柄 3D 浮空灵剑齐发「借宝 · 万法剑阵」、超长「贯界长锋」熔金光矛与激波环、
 *       「退！」钉敌留剑与高速坍缩的荧光绿焰漩涡、以及「预取未来。」横向墨片剪切与降临斩爆！</li>
 * </ol>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class PrefetchBodyRenderer {
    private static final ResourceLocation TEX_SPIRIT_FLAME = pomiTex("emerald_spirit_flame.png");
    private static final ResourceLocation TEX_SPIRIT_SPARK = pomiTex("spirit_spark.png");
    private static final ResourceLocation TEX_SPIRAL_VORTEX = pomiTex("emerald_spiral_vortex.png");
    private static final ResourceLocation TEX_SLASH_ARC = pomiTex("pomi_slash_arc.png");
    private static final ResourceLocation TEX_CRACK = pomiTex("false_world_crack.png");
    private static final ResourceLocation TEX_INK_SLICE = pomiTex("ink_slice_strip.png");
    private static final ResourceLocation TEX_FLAME_BLADE = pomiTex("pomi_flame_blade.png");
    private static final ResourceLocation TEX_SOFT_GLOW = bladeTex("soft_glow.png");

    private static ResourceLocation pomiTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/pomi/" + name);
    }

    private static ResourceLocation bladeTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    // ---- 本地假世状态快照 ----
    private static volatile boolean localActive = false;
    private static volatile int localSessionId = 0;
    private static volatile int localRevision = 0;
    private static volatile int lastClosedSessionId = 0;
    private static volatile int lastClosedRevision = 0;
    private static volatile int remainingTicks = 0;
    private static volatile int maxTicks = 300;
    private static volatile Vec3 anchorPos = Vec3.ZERO;
    private static volatile float anchorYaw = 0.0F;
    private static volatile int totalMarkedBlades = 0;
    private static volatile List<FutureEchoEntry> echoes = Collections.emptyList();

    /** 当前展现「预取灵躯」的全部实体 ID（支持本人第三人称与多人联机观测！）。 */
    private static final Map<Integer, Integer> ACTIVE_BODY_ENTITIES = new ConcurrentHashMap<>();
    /** 记录每个假世施法者留在原地的现世空壳锚点（让多人/敌方观测者均能看到留在原地的空壳！）。 */
    private static final Map<Integer, Vec3> ACTIVE_ANCHORS = new ConcurrentHashMap<>();
    /** 记录每个实体步入假世的客户端 gameTime，用于驱动首 18 tick 颈部疾旋风环（随后自然消散）。 */
    private static final Map<Integer, Long> ACTIVE_BODY_START_TICK = new ConcurrentHashMap<>();

    // ---- 破迷除信剑 & 假世 3D 世界特效列表 ----
    private static final class PoMiSlashVfx {
        final Vec3 origin, look;
        final float tiltDeg, scale;
        int age;
        final int maxAge = 8;

        PoMiSlashVfx(Vec3 origin, Vec3 look, float tiltDeg, float scale) {
            this.origin = origin;
            this.look = look.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : look.normalize();
            this.tiltDeg = tiltDeg;
            this.scale = scale;
        }
    }

    private static final class PoMiVolleyVfx {
        final Vec3 launch, target;
        final int bladeIndex;
        int age;
        final int maxAge;

        PoMiVolleyVfx(Vec3 launch, Vec3 target, int bladeIndex, int maxAge) {
            this.launch = launch;
            this.target = target;
            this.bladeIndex = bladeIndex;
            this.maxAge = Math.max(12, maxAge);
        }
    }

    private static final class PoMiLanceVfx {
        final Vec3 start, end;
        final float power;
        int age;
        final int maxAge;

        PoMiLanceVfx(Vec3 start, Vec3 end, float power, int maxAge) {
            this.start = start;
            this.end = end;
            this.power = power;
            this.maxAge = Math.max(14, maxAge);
        }
    }

    private static final class PoMiRightSweepVfx {
        final Vec3 origin, look;
        final int step;
        final float scale;
        int age;
        final int maxAge = 10;

        PoMiRightSweepVfx(Vec3 origin, Vec3 look, int step, float scale) {
            this.origin = origin;
            this.look = look.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : look.normalize();
            this.step = step;
            this.scale = scale;
        }
    }

    private static final class PrefetchRippleVfx {
        final Vec3 center;
        final float radius;
        int age;
        final int maxAge;

        PrefetchRippleVfx(Vec3 center, float radius, int maxAge) {
            this.center = center;
            this.radius = Mth.clamp(radius, 1.0F, 6.0F);
            this.maxAge = Math.max(14, maxAge);
        }
    }

    private static final class CondemnedPulseVfx {
        final Vec3 pos;
        final float urgency;
        int age;
        final int maxAge = 14;

        CondemnedPulseVfx(Vec3 pos, float urgency) {
            this.pos = pos;
            this.urgency = Mth.clamp(urgency, 0.0F, 1.0F);
        }
    }

    private static final class PrefetchBurstVfx {
        final Vec3 targetPos, futurePos;
        final int bladeCount;
        int age;
        final int maxAge;

        PrefetchBurstVfx(Vec3 targetPos, Vec3 futurePos, int bladeCount, int maxAge) {
            this.targetPos = targetPos;
            this.futurePos = futurePos;
            this.bladeCount = Mth.clamp(bladeCount, 1, 8);
            this.maxAge = Math.max(16, maxAge);
        }
    }

    private static final List<PoMiSlashVfx> SLASHES = new ArrayList<>();
    private static final List<PoMiRightSweepVfx> RIGHT_SWEEPS = new ArrayList<>();
    private static final List<PoMiVolleyVfx> VOLLEYS = new ArrayList<>();
    private static final List<PoMiLanceVfx> LANCES = new ArrayList<>();
    private static final List<PrefetchRippleVfx> RIPPLES = new ArrayList<>();
    private static final List<CondemnedPulseVfx> CONDEMNED_PULSES = new ArrayList<>();
    private static final List<PrefetchBurstVfx> BURSTS = new ArrayList<>();
    private static ClientLevel lastLevel;

    private PrefetchBodyRenderer() {
    }

    public static boolean isLocalActive() {
        return localActive;
    }

    public static int getLocalSessionId() {
        return localSessionId;
    }

    public static int getRemainingTicks() {
        return remainingTicks;
    }

    public static int getMaxTicks() {
        return Math.max(1, maxTicks);
    }

    public static int getTotalMarkedBlades() {
        return totalMarkedBlades;
    }

    public static int getLocalEchoCount() {
        return echoes.size();
    }

    public static Vec3 getAnchorPos() {
        return anchorPos;
    }

    public static boolean isEntityInFalseWorld(int entityId) {
        return ACTIVE_BODY_ENTITIES.containsKey(entityId);
    }

    public static int getBodyAgeTicks(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return -1;
        Long start = ACTIVE_BODY_START_TICK.get(entityId);
        if (start == null) return -1;
        long age = mc.level.getGameTime() - start;
        return age < 0 ? 0 : (int) Math.min(age, Integer.MAX_VALUE);
    }

    public static void clearAll() {
        localActive = false;
        localSessionId = 0;
        localRevision = 0;
        lastClosedSessionId = 0;
        lastClosedRevision = 0;
        remainingTicks = 0;
        maxTicks = 300;
        anchorPos = Vec3.ZERO;
        totalMarkedBlades = 0;
        echoes = Collections.emptyList();
        ACTIVE_BODY_ENTITIES.clear();
        ACTIVE_ANCHORS.clear();
        ACTIVE_BODY_START_TICK.clear();
        SLASHES.clear();
        RIGHT_SWEEPS.clear();
        VOLLEYS.clear();
        LANCES.clear();
        RIPPLES.clear();
        CONDEMNED_PULSES.clear();
        BURSTS.clear();
        FalseWorldOverlayRenderer.clearAll();
    }

    public static void onSyncPayload(FalseWorldSyncPayload p) {
        // 严格记录已终结会话与版本号，杜绝乱序旧活跃包把已关闭会话“复活”或误传旧 sessionId！
        if (!p.active()) {
            if (p.sessionId() > lastClosedSessionId
                    || (p.sessionId() == lastClosedSessionId && p.revision() > lastClosedRevision)) {
                lastClosedSessionId = p.sessionId();
                lastClosedRevision = p.revision();
            }
            if (p.sessionId() == 0 || p.sessionId() == localSessionId) {
                localActive = false;
                localSessionId = 0;
                localRevision = 0;
                remainingTicks = 0;
                totalMarkedBlades = 0;
                echoes = Collections.emptyList();
            }
            return;
        }
        if (p.sessionId() <= 0
                || p.sessionId() < lastClosedSessionId
                || (p.sessionId() == lastClosedSessionId && p.revision() <= lastClosedRevision)) {
            return;
        }
        if (p.sessionId() == localSessionId && p.revision() < localRevision) {
            return;
        }
        boolean wasActive = localActive;
        localActive = true;
        localSessionId = p.sessionId();
        localRevision = p.revision();
        remainingTicks = p.remainingTicks();
        maxTicks = Math.max(1, p.maxTicks());
        anchorPos = new Vec3(p.anchorX(), p.anchorY(), p.anchorZ());
        anchorYaw = p.anchorYaw();
        totalMarkedBlades = p.totalMarkedBlades();
        echoes = p.echoes();
        if (!wasActive) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.player != null) {
                ACTIVE_BODY_START_TICK.put(mc.player.getId(), mc.level.getGameTime());
            }
        }
    }

    public static void onEffectPayload(NirvanaEffectPayload p) {
        Minecraft mc = Minecraft.getInstance();
        updateLevel(mc);
        if (mc.level == null) return;
        float now = mc.level.getGameTime();
        boolean isLocal = mc.player != null && p.entityId() == mc.player.getId();

        switch (p.effectType()) {
            case NirvanaEffectPayload.TYPE_FALSE_WORLD_STATE -> {
                boolean enabled = p.param1() >= 0.5F;
                if (enabled) {
                    if (!ACTIVE_BODY_ENTITIES.containsKey(p.entityId())) {
                        ACTIVE_BODY_START_TICK.put(p.entityId(), mc.level.getGameTime());
                    }
                    ACTIVE_BODY_ENTITIES.put(p.entityId(), Math.max(40, (int) p.param2() + 20));
                    ACTIVE_ANCHORS.put(p.entityId(), new Vec3(p.ex(), p.ey(), p.ez()));
                } else {
                    ACTIVE_BODY_ENTITIES.remove(p.entityId());
                    ACTIVE_ANCHORS.remove(p.entityId());
                    ACTIVE_BODY_START_TICK.remove(p.entityId());
                }
            }
            case NirvanaEffectPayload.TYPE_INK_SLICE_REWRITE -> {
                if (isLocal) {
                    boolean isExtract = p.param1() >= 0.5F;
                    FalseWorldOverlayRenderer.triggerInkSlice(isExtract, Math.max(10, (int) p.param2()));
                }
            }
            case NirvanaEffectPayload.TYPE_POMI_SLASH -> {
                SLASHES.add(new PoMiSlashVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        p.param1(), p.param2()));
                int act = p.param1() > 5.0F ? PlayerBladeAnimator.ACT_SLASH_1
                        : (p.param1() < -55.0F ? PlayerBladeAnimator.ACT_SLASH_2 : PlayerBladeAnimator.ACT_SLASH_0);
                PlayerBladeAnimator.triggerAction(p.entityId(), act, true, now, 7.6F);
            }
            case NirvanaEffectPayload.TYPE_POMI_RIGHT_SLASH -> {
                int step = Math.round(p.param1()) & 1;
                RIGHT_SWEEPS.add(new PoMiRightSweepVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        step, p.param2()));
                PlayerBladeAnimator.triggerAction(p.entityId(),
                        step == 1 ? PlayerBladeAnimator.ACT_POMI_RIGHT_SLASH_1 : PlayerBladeAnimator.ACT_POMI_RIGHT_SLASH_0,
                        true, now, 9.6F);
                if (isLocal) {
                    PoMiFirstPersonAnimator.triggerRightSlashFromServer(step, now);
                }
            }
            case NirvanaEffectPayload.TYPE_POMI_BLADE_VOLLEY -> {
                VOLLEYS.add(new PoMiVolleyVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        (int) p.param1(), (int) p.param2()));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_POMI_RIGHT_SLASH_0, true, now, 9.0F);
            }
            case NirvanaEffectPayload.TYPE_POMI_LANCE_BEAM -> {
                LANCES.add(new PoMiLanceVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        p.param1(), (int) p.param2()));
            }
            case NirvanaEffectPayload.TYPE_PREFETCH_WORLD_RIPPLE -> {
                RIPPLES.add(new PrefetchRippleVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()), p.param1(), (int) p.param2()));
            }
            case NirvanaEffectPayload.TYPE_CONDEMNED_MARK_PULSE -> {
                CONDEMNED_PULSES.add(new CondemnedPulseVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()), p.param1()));
            }
            case NirvanaEffectPayload.TYPE_PREFETCH_EXTRACT_BURST -> {
                BURSTS.add(new PrefetchBurstVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()),
                        new Vec3(p.ex(), p.ey(), p.ez()),
                        (int) p.param1(), (int) p.param2()));
            }
            default -> {}
        }
    }

    private static void updateLevel(Minecraft mc) {
        if (mc.level != lastLevel) {
            clearAll();
            PoMiFirstPersonAnimator.updateLevel(mc.level);
            lastLevel = mc.level;
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        updateLevel(mc);
        if (mc.level == null || mc.isPaused()) return;
        SLASHES.removeIf(v -> ++v.age > v.maxAge);
        RIGHT_SWEEPS.removeIf(v -> ++v.age > v.maxAge);
        VOLLEYS.removeIf(v -> ++v.age > v.maxAge);
        LANCES.removeIf(v -> ++v.age > v.maxAge);
        RIPPLES.removeIf(v -> ++v.age > v.maxAge);
        CONDEMNED_PULSES.removeIf(v -> ++v.age > v.maxAge);
        BURSTS.removeIf(v -> ++v.age > v.maxAge);
        for (Integer id : List.copyOf(ACTIVE_BODY_ENTITIES.keySet())) {
            Integer next = ACTIVE_BODY_ENTITIES.computeIfPresent(id, (k, rem) -> rem <= 1 ? null : rem - 1);
            if (next == null) {
                ACTIVE_BODY_START_TICK.remove(id);
                ACTIVE_ANCHORS.remove(id);
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (!localActive && ACTIVE_BODY_ENTITIES.isEmpty()
                && SLASHES.isEmpty() && RIGHT_SWEEPS.isEmpty() && VOLLEYS.isEmpty() && LANCES.isEmpty()
                && RIPPLES.isEmpty() && CONDEMNED_PULSES.isEmpty() && BURSTS.isEmpty()) {
            return;
        }

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = level.getGameTime() + partial;
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        pose.pushPose();
        try {
            // 1) 非玩家实体的灵躯兜底（玩家本体已由 SpiritBodyPlayerRenderer 在 RenderPlayerEvent.Pre 全关节实模替换！）
            for (Integer entityId : ACTIVE_BODY_ENTITIES.keySet()) {
                if (firstPerson && entityId == mc.player.getId()) continue;
                Entity ent = level.getEntity(entityId);
                if (ent instanceof Player) continue;
                if (ent instanceof LivingEntity living && living.isAlive()) {
                    renderEmeraldSpiritBody(pose, buffer, living, camPos, partial, time);
                }
            }

            // 2) 假世中：为所有已观察施法者渲染留在原地的现世空壳锚点（本人 + 多人联机观察者均可见！）
            for (Map.Entry<Integer, Vec3> ae : ACTIVE_ANCHORS.entrySet()) {
                int casterId = ae.getKey();
                if (localActive && casterId == mc.player.getId()) continue;
                Entity caster = level.getEntity(casterId);
                if (caster instanceof LivingEntity lv && lv.isAlive()) {
                    renderAnchorShellFor(mc, pose, buffer, lv, ae.getValue(), lv.yBodyRot, camPos, time);
                }
            }
            if (localActive) {
                renderAnchorShellFor(mc, pose, buffer, mc.player, anchorPos, anchorYaw, camPos, time);
                List<FutureEchoEntry> snap = echoes;
                for (FutureEchoEntry e : snap) {
                    renderFutureEchoAndBlades(mc, level, pose, buffer, e, camPos, time);
                }
            }

            // 3) 破迷除信剑左键三连斩 & 右键独立双段广域挥砍
            for (PoMiSlashVfx s : SLASHES) {
                renderPoMiSlash(pose, buffer, s, camPos, partial);
            }
            for (PoMiRightSweepVfx sw : RIGHT_SWEEPS) {
                renderPoMiRightSweep(pose, buffer, sw, camPos, partial);
            }

            // 4) 浮空灵剑与光矛
            for (PoMiVolleyVfx v : VOLLEYS) {
                renderPoMiVolley(pose, buffer, v, camPos, partial, time);
            }
            for (PoMiLanceVfx l : LANCES) {
                renderPoMiLance(pose, buffer, l, camPos, partial, time);
            }

            // 5) 预取世界/自身未来涟漪 + 假世退出后必杀因果倒计时脉冲
            for (PrefetchRippleVfx rp : RIPPLES) {
                renderPrefetchRipple(pose, buffer, rp, camPos, partial, time);
            }
            for (CondemnedPulseVfx cp : CONDEMNED_PULSES) {
                renderCondemnedPulse(pose, buffer, cp, camPos, partial, time);
            }

            // 6) 「预取未来。」因果兑现斩爆！
            for (PrefetchBurstVfx b : BURSTS) {
                renderPrefetchBurst(pose, buffer, b, camPos, partial, time);
            }
        } finally {
            pose.popPose();
        }
    }

    // =========================================================================
    // 1. 荧光翡翠绿焰灵躯（1:1 还原漫画图 3/5/6 柠黄炽心 + 翠绿翻涌披风 + 旋转亮绿肩环）
    // =========================================================================
    private static void renderEmeraldSpiritBody(PoseStack pose, MultiBufferSource buffer,
                                                LivingEntity ent, Vec3 camPos, float partial, float time) {
        double ex = Mth.lerp(partial, ent.xo, ent.getX());
        double ey = Mth.lerp(partial, ent.yo, ent.getY());
        double ez = Mth.lerp(partial, ent.zo, ent.getZ());
        float bodyYaw = Mth.rotLerp(partial, ent.yBodyRotO, ent.yBodyRot);
        float headYaw = Mth.rotLerp(partial, ent.yHeadRotO, ent.yHeadRot);
        float h = Math.max(1.6F, ent.getBbHeight());

        pose.pushPose();
        pose.translate(ex - camPos.x, ey - camPos.y, ez - camPos.z);

        // Pass A: 4 面立体交叉主体荧光绿焰披身 + 背后飘飞的 5 片翡翠暗绿火焰尾袍（Translucent）
        VertexConsumer flameVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_spirit_body", TEX_SPIRIT_FLAME));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        Matrix4f bm = pose.last().pose();

        // 主体包裹 4 面星形交叉绿焰（更高更紧密包覆肩颈头冠，呈现 1:1 漫画柠黄炽心 + 翠绿灵躯！）
        int bodyCol = FastColor.ARGB32.color(246, 236, 255, 198);
        float[] degs = {0.0F, 90.0F, 45.0F, -45.0F};
        for (int p = 0; p < degs.length; p++) {
            float rad = degs[p] * Mth.DEG_TO_RAD;
            float cos = Mth.cos(rad);
            float sin = Mth.sin(rad);
            float hw = (p < 2 ? 0.72F : 0.64F);
            float sway = 0.08F * Mth.sin(time * 0.24F + p * 1.3F);
            emitQuad(flameVc, bm,
                    -hw * cos, -0.04F, -hw * sin, 0.0F, 1.0F,
                    hw * cos, -0.04F, hw * sin, 1.0F, 1.0F,
                    (hw + sway) * cos, h + 0.74F, (hw + sway) * sin, 1.0F, 0.0F,
                    (-hw + sway) * cos, h + 0.74F, (-hw + sway) * sin, 0.0F, 0.0F,
                    bodyCol);
        }

        // 背后向一侧逆风扬起的 4 股翡翠暗青绿焰衣摆（1:1 漫画图 3 & 图 6 侧向猎猎飘飞的炎衣下摆！）
        int tailCol = FastColor.ARGB32.color(224, 128, 236, 138);
        for (int i = 0; i < 4; i++) {
            float side = -0.10F + i * 0.16F;
            float phase = time * 0.26F + i * 1.08F;
            float tailLen = 1.05F + 0.28F * Mth.sin(phase) + i * 0.14F;
            float windX = 0.55F + i * 0.18F + 0.16F * Mth.sin(phase * 1.2F);
            float waveY = 0.20F + 0.12F * Mth.cos(phase);
            float z0 = -0.18F;
            float z1 = -0.18F - tailLen;
            emitQuad(flameVc, bm,
                    side - 0.14F, 0.88F + i * 0.08F, z0, 0.18F, 0.95F,
                    side + 0.14F, 0.88F + i * 0.08F, z0, 0.82F, 0.95F,
                    windX + 0.24F, waveY + 0.62F, z1, 0.92F, 0.08F,
                    windX - 0.24F, waveY, z1, 0.08F, 0.08F,
                    tailCol);
        }

        // 旋转的亮柠绿肩部灵气光环（1:1 漫画图 5 脖颈/双肩环绕的急速旋流绿环！）
        float haloY = h * 0.78F;
        float haloRot = time * 0.34F;
        int ringCol = FastColor.ARGB32.color(228, 210, 255, 118);
        int segs = 16;
        float rIn = 0.52F, rOut = 0.86F;
        for (int i = 0; i < segs; i++) {
            float a0 = haloRot + (i / (float) segs) * Mth.TWO_PI;
            float a1 = haloRot + ((i + 1) / (float) segs) * Mth.TWO_PI;
            float yWave0 = haloY + 0.05F * Mth.sin(a0 * 2.0F + time * 0.4F);
            float yWave1 = haloY + 0.05F * Mth.sin(a1 * 2.0F + time * 0.4F);
            emitQuad(flameVc, bm,
                    Mth.cos(a0) * rIn, yWave0 - 0.05F, Mth.sin(a0) * rIn, 0.2F, 0.8F,
                    Mth.cos(a1) * rIn, yWave1 - 0.05F, Mth.sin(a1) * rIn, 0.8F, 0.8F,
                    Mth.cos(a1) * rOut, yWave1 + 0.06F, Mth.sin(a1) * rOut, 0.8F, 0.2F,
                    Mth.cos(a0) * rOut, yWave0 + 0.06F, Mth.sin(a0) * rOut, 0.2F, 0.2F,
                    ringCol);
        }
        pose.popPose();

        // Pass B: 炽热柠黄内芯辉光 + 荧光绿双瞳 + 环身升腾翡翠火星（Additive soft_glow.png）
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("fw_spirit_glow", TEX_SOFT_GLOW));
        Matrix4f m = pose.last().pose();
        int coreCol = FastColor.ARGB32.color(185, 242, 255, 118);
        emitCrossedQuad(glowVc, m, 0.0F, h * 0.60F, 0.0F, 0.96F, 1.25F, coreCol);
        int headGlow = FastColor.ARGB32.color(215, 248, 255, 152);
        emitCrossedQuad(glowVc, m, 0.0F, h * 0.94F, 0.0F, 0.64F, 0.72F, headGlow);

        // 荧光绿双瞳（随头部朝向精准浮现于眼部前方）
        float headRad = headYaw * Mth.DEG_TO_RAD;
        float fx = -Mth.sin(headRad);
        float fz = Mth.cos(headRad);
        float rx = fz, rz = -fx;
        float eyeY = h * 0.86F;
        int eyeCol = FastColor.ARGB32.color(245, 145, 255, 88);
        for (float side : new float[]{-0.13F, 0.13F}) {
            float px = fx * 0.30F + rx * side;
            float pz = fz * 0.30F + rz * side;
            emitCrossedQuad(glowVc, m, px, eyeY, pz, 0.095F, 0.065F, eyeCol);
        }

        // 12 颗围绕灵躯向上飘散的柠绿火星
        for (int i = 0; i < 12; i++) {
            float cyc = ((time * (0.028F + 0.009F * (i % 3))) + i * 0.237F) % 1.0F;
            float ang = i * 2.18F + time * 0.11F;
            float rad = 0.55F + 0.55F * (1.0F - cyc);
            float fade = Mth.sin(cyc * Mth.PI);
            int sa = Mth.clamp((int) (200.0F * fade), 0, 220);
            int sc = (i % 2 == 0)
                    ? FastColor.ARGB32.color(sa, 238, 255, 128)
                    : FastColor.ARGB32.color(sa, 72, 248, 118);
            emitCrossedQuad(glowVc, m, Mth.cos(ang) * rad, 0.15F + cyc * (h + 0.85F), Mth.sin(ang) * rad,
                    0.12F * fade + 0.04F, 0.16F * fade + 0.04F, sc);
        }

        pose.popPose();
    }

    // =========================================================================
    // 2. 真界空间锚柱 + 敌对未来预知残影 + 环绕预取 3D 破迷除信剑
    // =========================================================================
    private static void renderAnchorShellFor(Minecraft mc, PoseStack pose, MultiBufferSource buffer,
                                             LivingEntity caster, Vec3 anchor, float yaw, Vec3 camPos, float time) {
        pose.pushPose();
        pose.translate(anchor.x - camPos.x, anchor.y - camPos.y, anchor.z - camPos.z);
        Matrix4f m = pose.last().pose();

        VertexConsumer crackVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_anchor_crack", TEX_CRACK));
        float spin = time * 0.045F;
        int col = FastColor.ARGB32.color(165, 206, 228, 248);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation(spin));
        Matrix4f rm = pose.last().pose();
        emitHorizontalQuad(crackVc, rm, 0.0F, 0.08F, 0.0F, 1.35F, col);
        pose.popPose();

        double dist = caster.position().distanceTo(anchor);
        float pillarVis = Mth.clamp((float) ((dist - 0.9) / 1.1), 0.0F, 1.0F);
        if (pillarVis > 0.04F) {
            if (buffer instanceof MultiBufferSource.BufferSource bs) {
                pose.popPose();
                TemporalEchoRenderer.renderGhostEntityAt(
                        mc.getEntityRenderDispatcher(), caster,
                        anchor.x, anchor.y, anchor.z, yaw, yaw, 0.0F,
                        camPos, pose, bs,
                        198, 224, 244, (int) (152 * pillarVis),
                        "fw_anchor_shell_" + (caster.getId() & 7));
                pose.pushPose();
                pose.translate(anchor.x - camPos.x, anchor.y - camPos.y, anchor.z - camPos.z);
                m = pose.last().pose();
            }
            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("fw_anchor_pillar", TEX_SOFT_GLOW));
            int pillarCol = FastColor.ARGB32.color((int) (108 * pillarVis), 186, 226, 255);
            emitCrossedQuad(glowVc, m, 0.0F, 1.8F, 0.0F, 0.38F, 2.1F, pillarCol);
        }

        pose.popPose();
    }

    private static void renderFutureEchoAndBlades(Minecraft mc, ClientLevel level, PoseStack pose,
                                                  MultiBufferSource.BufferSource buffer,
                                                  FutureEchoEntry e, Vec3 camPos, float time) {
        Vec3 cur = new Vec3(e.curX(), e.curY(), e.curZ());
        Vec3 fut = new Vec3(e.futureX(), e.futureY(), e.futureZ());
        float h = Math.max(0.9F, e.height());
        float w = Math.max(0.55F, e.width());

        // 1) 真实半透明苍青薄雾未来预知剪影（1:1 漫画图 3/6 假世内淡翠薄雾虚影！）+ 地面细裂预知环
        Entity liveEnt = level.getEntity(e.entityId());
        if (liveEnt != null) {
            TemporalEchoRenderer.renderGhostEntityAt(
                    mc.getEntityRenderDispatcher(), liveEnt,
                    fut.x, fut.y, fut.z, e.yaw(), e.yaw(), 0.0F,
                    camPos, pose, buffer,
                    182, 232, 186, 128,
                    "fw_future_" + (e.entityId() & 7));
        }
        pose.pushPose();
        pose.translate(fut.x - camPos.x, fut.y - camPos.y, fut.z - camPos.z);
        VertexConsumer ringVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_future_ring", TEX_CRACK));
        emitHorizontalQuad(ringVc, pose.last().pose(), 0.0F, 0.06F, 0.0F, w * 0.92F,
                FastColor.ARGB32.color(148, 206, 246, 182));
        pose.popPose();

        // 2) 从真身 → 未来落点的手绘黑边柠黄星屑轨迹弧（spirit_spark.png — 拒绝模糊圆球！）
        VertexConsumer arcVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_future_arc_sparks", TEX_SPIRIT_SPARK));
        int dots = 9;
        int dotCol = e.markedBlades() > 0
                ? FastColor.ARGB32.color(235, 255, 224, 138)
                : FastColor.ARGB32.color(218, 242, 255, 208);
        for (int i = 1; i < dots; i++) {
            float t = ((i / (float) dots) + (time * 0.032F)) % 1.0F;
            Vec3 p = cur.lerp(fut, t).add(0.0, h * 0.5 + Mth.sin(t * Mth.PI) * 0.65, 0.0);
            pose.pushPose();
            pose.translate(p.x - camPos.x, p.y - camPos.y, p.z - camPos.z);
            emitCrossedQuad(arcVc, pose.last().pose(), 0, 0, 0, 0.085F, 0.145F, dotCol);
            pose.popPose();
        }

        // 3) 若目标已烙印预取因果：悬停环绕目标的 3D「破迷除信剑」预取灵刃（剑尖直指目标中心！）
        int blades = Math.min(e.markedBlades(), 6);
        if (blades > 0) {
            Vec3 center = cur.add(0.0, h * 0.55, 0.0);
            float orbitR = Math.max(1.35F, w * 1.25F + 0.65F);
            for (int i = 0; i < blades; i++) {
                float ang = time * 0.075F + (i / (float) blades) * Mth.TWO_PI;
                float bx = (float) center.x + Mth.cos(ang) * orbitR;
                float by = (float) center.y + 0.55F + 0.25F * Mth.sin(time * 0.14F + i * 1.4F);
                float bz = (float) center.z + Mth.sin(ang) * orbitR;
                Vec3 dir = center.subtract(bx, by, bz).normalize();

                pose.pushPose();
                pose.translate(bx - camPos.x, by - camPos.y, bz - camPos.z);
                orientUpToDir(pose, dir);
                pose.scale(0.62F, 0.62F, 0.62F);
                PoMiBladeMesh.renderFloatingSpiritBlade(pose, buffer, time + i * 7.0F, 0.95F, 0.92F);
                pose.popPose();
            }
        }
    }

    // =========================================================================
    // 3. 破迷除信剑三连斩：赤金黑墨硬边国漫弯月斩弧
    // =========================================================================
    private static void renderPoMiSlash(PoseStack pose, MultiBufferSource buffer,
                                        PoMiSlashVfx s, Vec3 camPos, float partial) {
        float p = Mth.clamp((s.age + partial) / s.maxAge, 0.0F, 1.0F);
        float alpha = (1.0F - p * p);
        Vec3 pos = s.origin.add(s.look.scale(2.1 + 3.2 * p));
        float rad = (2.6F + 2.4F * p) * s.scale;

        pose.pushPose();
        pose.translate(pos.x - camPos.x, pos.y - camPos.y, pos.z - camPos.z);
        float yaw = (float) Math.atan2(-s.look.x, s.look.z);
        float pitch = (float) Math.asin(Mth.clamp(s.look.y, -1.0, 1.0));
        pose.mulPose(Axis.YP.rotation(-yaw));
        pose.mulPose(Axis.XP.rotation(-pitch));
        pose.mulPose(Axis.ZP.rotationDegrees(s.tiltDeg));
        pose.mulPose(Axis.YP.rotationDegrees(-24.0F + 64.0F * p));

        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.translucentLayer("pomi_slash_arc", TEX_SLASH_ARC));
        int col = FastColor.ARGB32.color(Mth.clamp((int) (245.0F * alpha), 0, 255), 255, 245, 225);
        emitQuad(vc, m,
                -rad, 0.0F, -rad * 0.55F, 0.0F, 1.0F,
                rad, 0.0F, -rad * 0.55F, 1.0F, 1.0F,
                rad, 0.0F, rad * 0.72F, 1.0F, 0.0F,
                -rad, 0.0F, rad * 0.72F, 0.0F, 0.0F,
                col);

        VertexConsumer addVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("pomi_slash_add", TEX_SLASH_ARC));
        int addCol = FastColor.ARGB32.color(Mth.clamp((int) (180.0F * alpha), 0, 220), 255, 186, 84);
        emitQuad(addVc, m,
                -rad * 0.92F, 0.04F, -rad * 0.45F, 0.0F, 1.0F,
                rad * 0.92F, 0.04F, -rad * 0.45F, 1.0F, 1.0F,
                rad * 0.92F, 0.04F, rad * 0.65F, 1.0F, 0.0F,
                -rad * 0.92F, 0.04F, rad * 0.65F, 0.0F, 0.0F,
                addCol);
        pose.popPose();
    }

    // =========================================================================
    // 4. 「借宝 · 万法剑阵」：5 柄 3D 破迷除信剑疾射索敌 + 炽金火尾
    // =========================================================================
    private static void renderPoMiVolley(PoseStack pose, MultiBufferSource buffer,
                                         PoMiVolleyVfx v, Vec3 camPos, float partial, float time) {
        float p = Mth.clamp((v.age + partial) / v.maxAge, 0.0F, 1.0F);
        float fly = Math.min(1.0F, p / 0.52F);
        float ease = 1.0F - (1.0F - fly) * (1.0F - fly) * (1.0F - fly);
        float alpha = p < 0.70F ? 1.0F : (1.0F - (p - 0.70F) / 0.30F);

        Vec3 cur = v.launch.lerp(v.target, ease);
        Vec3 dir = v.target.subtract(v.launch);
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(0, 0, 1);
        else dir = dir.normalize();

        // 浮空 3D 破迷除信剑实模
        pose.pushPose();
        pose.translate(cur.x - camPos.x, cur.y - camPos.y, cur.z - camPos.z);
        orientUpToDir(pose, dir);
        pose.scale(0.86F, 0.94F, 0.86F);
        PoMiBladeMesh.renderFloatingSpiritBlade(pose, buffer, time + v.bladeIndex * 5.0F, 1.15F, alpha);
        pose.popPose();

        // 剑后炽金赤炎流星尾焰丝带
        Vec3 tail = v.launch.lerp(cur, Math.max(0.0F, ease - 0.35F));
        renderFlameRibbon(pose, buffer, tail, cur, camPos, 0.28F,
                FastColor.ARGB32.color(Mth.clamp((int) (210.0F * alpha), 0, 230), 255, 168, 54), "pomi_volley_trail");
    }

    // =========================================================================
    // 5. 「破迷 · 贯界长锋」：超长赤金烈焰长矛光柱 + 多道激波环
    // =========================================================================
    private static void renderPoMiLance(PoseStack pose, MultiBufferSource buffer,
                                        PoMiLanceVfx l, Vec3 camPos, float partial, float time) {
        float p = Mth.clamp((l.age + partial) / l.maxAge, 0.0F, 1.0F);
        float alpha = 1.0F - p * p;
        Vec3 delta = l.end.subtract(l.start);
        float len = (float) delta.length();
        if (len < 0.5F) return;
        Vec3 dir = delta.scale(1.0 / len);

        float width = (0.48F + 0.34F * l.power) * (1.0F - 0.30F * p);

        // Pass 0: 发射起点浮现「破迷除信剑」实体剑柄与梯形赤红护手，将光矛无缝连接为无限伸长的借宝长锋！
        pose.pushPose();
        pose.translate(l.start.x - camPos.x, l.start.y - camPos.y, l.start.z - camPos.z);
        orientUpToDir(pose, dir);
        pose.scale(1.15F, 1.15F, 1.15F);
        PoMiBladeMesh.renderFloatingSpiritBlade(pose, buffer, time, 2.2F, alpha);
        pose.popPose();

        // Pass 1: 4 面立体赤金烈焰枪锋片（Translucent pomi_flame_blade.png，锋锐细长！）
        pose.pushPose();
        pose.translate(l.start.x - camPos.x, l.start.y - camPos.y, l.start.z - camPos.z);
        orientUpToDir(pose, dir);
        Matrix4f m = pose.last().pose();

        VertexConsumer bladeVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("pomi_lance_blade", TEX_FLAME_BLADE));
        int bladeCol = FastColor.ARGB32.color(Mth.clamp((int) (245.0F * alpha), 0, 255), 255, 246, 222);
        for (float deg : new float[]{0.0F, 90.0F, 45.0F, -45.0F}) {
            float rad = deg * Mth.DEG_TO_RAD;
            float cos = Mth.cos(rad) * width * 1.45F;
            float sin = Mth.sin(rad) * width * 1.45F;
            emitQuad(bladeVc, m,
                    -cos, 0.5F, -sin, 0.0F, 1.0F,
                    cos, 0.5F, sin, 1.0F, 1.0F,
                    cos * 0.45F, len, sin * 0.45F, 1.0F, 0.0F,
                    -cos * 0.45F, len, -sin * 0.45F, 0.0F, 0.0F,
                    bladeCol);
        }

        // Pass 2: 刺眼白金内芯 + 5 道锐利赤金音爆激波环（Additive）
        VertexConsumer addVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("pomi_lance_add", TEX_SOFT_GLOW));
        int coreCol = FastColor.ARGB32.color(Mth.clamp((int) (242.0F * alpha), 0, 255), 255, 238, 168);
        for (float deg : new float[]{0.0F, 90.0F}) {
            float rad = deg * Mth.DEG_TO_RAD;
            float cos = Mth.cos(rad) * width * 0.62F;
            float sin = Mth.sin(rad) * width * 0.62F;
            emitQuad(addVc, m,
                    -cos, 0.4F, -sin, 0.0F, 1.0F,
                    cos, 0.4F, sin, 1.0F, 1.0F,
                    cos * 0.32F, len, sin * 0.32F, 1.0F, 0.0F,
                    -cos * 0.32F, len, -sin * 0.32F, 0.0F, 0.0F,
                    coreCol);
        }

        // 沿光矛轴线绽放的 5 道炽金赤红破空激波环
        int ringCol = FastColor.ARGB32.color(Mth.clamp((int) (220.0F * alpha), 0, 240), 255, 132, 38);
        for (int i = 0; i < 5; i++) {
            float ringY = Math.min(len * 0.90F, (2.2F + i * (len * 0.17F)) + p * 3.5F);
            float ringR = (1.35F + (i % 3) * 0.42F + p * 1.8F) * (0.85F + 0.3F * l.power);
            emitHorizontalQuad(addVc, m, 0.0F, ringY, 0.0F, ringR, ringCol);
        }
        pose.popPose();
    }

    // =========================================================================
    // 6. 破迷右键广域大挥砍 + 预取未来时间涟漪 + 必杀因果倒计时脉动
    // =========================================================================
    private static void renderPoMiRightSweep(PoseStack pose, MultiBufferSource buffer,
                                             PoMiRightSweepVfx s, Vec3 camPos, float partial) {
        float p = Mth.clamp((s.age + partial) / s.maxAge, 0.0F, 1.0F);
        float alpha = 1.0F - p * p;
        Vec3 pos = s.origin.add(s.look.scale(1.8 + 4.8 * p));
        float rad = (4.2F + 4.0F * p) * s.scale;
        float tilt = s.step == 1 ? 26.0F : -8.0F;
        float sweepYaw = s.step == 1 ? (52.0F - 116.0F * p) : (-54.0F + 118.0F * p);

        pose.pushPose();
        pose.translate(pos.x - camPos.x, pos.y - camPos.y, pos.z - camPos.z);
        float yaw = (float) Math.atan2(-s.look.x, s.look.z);
        float pitch = (float) Math.asin(Mth.clamp(s.look.y, -1.0, 1.0));
        pose.mulPose(Axis.YP.rotation(-yaw));
        pose.mulPose(Axis.XP.rotation(-pitch));
        pose.mulPose(Axis.ZP.rotationDegrees(tilt));
        pose.mulPose(Axis.YP.rotationDegrees(sweepYaw));

        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.translucentLayer("pomi_right_sweep", TEX_SLASH_ARC));
        int col = FastColor.ARGB32.color(Mth.clamp((int) (250.0F * alpha), 0, 255), 255, 232, 196);
        emitQuad(vc, m,
                -rad, 0.0F, -rad * 0.58F, 0.0F, 1.0F,
                rad, 0.0F, -rad * 0.58F, 1.0F, 1.0F,
                rad, 0.0F, rad * 0.80F, 1.0F, 0.0F,
                -rad, 0.0F, rad * 0.80F, 0.0F, 0.0F,
                col);

        VertexConsumer addVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("pomi_right_sweep_add", TEX_SLASH_ARC));
        int addCol = FastColor.ARGB32.color(Mth.clamp((int) (215.0F * alpha), 0, 235), 255, 118, 42);
        emitQuad(addVc, m,
                -rad * 1.06F, 0.08F, -rad * 0.52F, 0.0F, 1.0F,
                rad * 1.06F, 0.08F, -rad * 0.52F, 1.0F, 1.0F,
                rad * 1.06F, 0.08F, rad * 0.74F, 1.0F, 0.0F,
                -rad * 1.06F, 0.08F, rad * 0.74F, 0.0F, 0.0F,
                addCol);
        pose.popPose();
    }

    private static void renderPrefetchRipple(PoseStack pose, MultiBufferSource buffer,
                                             PrefetchRippleVfx rp, Vec3 camPos, float partial, float time) {
        float p = Mth.clamp((rp.age + partial) / rp.maxAge, 0.0F, 1.0F);
        float alpha = 1.0F - p * p;
        float r = rp.radius * (0.45F + 0.95F * p);

        pose.pushPose();
        pose.translate(rp.center.x - camPos.x, rp.center.y - camPos.y, rp.center.z - camPos.z);
        pose.mulPose(Axis.YP.rotation(time * 0.14F));
        Matrix4f m = pose.last().pose();

        VertexConsumer crackVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_prefetch_ripple", TEX_CRACK));
        int ringCol = FastColor.ARGB32.color(Mth.clamp((int) (215.0F * alpha), 0, 230), 192, 255, 152);
        emitHorizontalQuad(crackVc, m, 0.0F, 0.12F + p * 0.35F, 0.0F, r, ringCol);

        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("fw_prefetch_ripple_glow", TEX_SOFT_GLOW));
        int goldCol = FastColor.ARGB32.color(Mth.clamp((int) (200.0F * alpha), 0, 220), 255, 226, 128);
        emitHorizontalQuad(glowVc, m, 0.0F, 0.18F + p * 0.55F, 0.0F, r * 0.82F, goldCol);
        emitCrossedQuad(glowVc, m, 0.0F, 0.65F + p * 1.1F, 0.0F, 0.55F * alpha, 1.15F, ringCol);
        pose.popPose();
    }

    private static void renderCondemnedPulse(PoseStack pose, MultiBufferSource buffer,
                                             CondemnedPulseVfx cp, Vec3 camPos, float partial, float time) {
        float p = Mth.clamp((cp.age + partial) / cp.maxAge, 0.0F, 1.0F);
        float alpha = (1.0F - p) * (0.75F + 0.25F * cp.urgency);
        float rad = (1.65F - 0.85F * p) * (1.0F + 0.25F * cp.urgency);

        pose.pushPose();
        pose.translate(cp.pos.x - camPos.x, cp.pos.y - camPos.y, cp.pos.z - camPos.z);
        pose.mulPose(Axis.YP.rotation(time * 0.28F + p * 3.0F));
        Matrix4f m = pose.last().pose();

        VertexConsumer crackVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_condemned_ring", TEX_CRACK));
        int rC = (int) Mth.lerp(cp.urgency, 180.0F, 255.0F);
        int gC = (int) Mth.lerp(cp.urgency, 255.0F, 92.0F);
        int bC = (int) Mth.lerp(cp.urgency, 148.0F, 72.0F);
        emitHorizontalQuad(crackVc, m, 0.0F, 0.45F, 0.0F, rad,
                FastColor.ARGB32.color(Mth.clamp((int) (220.0F * alpha), 0, 240), rC, gC, bC));

        VertexConsumer addVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("fw_condemned_glow", TEX_SOFT_GLOW));
        emitCrossedQuad(addVc, m, 0.0F, 0.75F, 0.0F, 0.48F * alpha + 0.12F, 1.35F,
                FastColor.ARGB32.color(Mth.clamp((int) (210.0F * alpha), 0, 235), 255, 108, 72));
        pose.popPose();
    }

    // =========================================================================
    // 7. 「预取未来。」因果兑现大爆发（横向墨片错位剪切 + 降临 3D 破迷灵刃 + 绿金冲击波！）
    // =========================================================================
    private static void renderPrefetchBurst(PoseStack pose, MultiBufferSource buffer,
                                            PrefetchBurstVfx b, Vec3 camPos, float partial, float time) {
        float p = Mth.clamp((b.age + partial) / b.maxAge, 0.0F, 1.0F);
        float alpha = 1.0F - p * p;

        // 1) 多柄 3D 破迷除信剑从高空与斜侧瞬间贯入目标！
        int count = Math.min(b.bladeCount, 6);
        for (int i = 0; i < count; i++) {
            float ang = (i / (float) count) * Mth.TWO_PI + 0.4F;
            float drop = Mth.clamp(p / 0.32F, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - drop) * (1.0F - drop);
            Vec3 from = b.targetPos.add(Mth.cos(ang) * 2.8, 3.8 + (i % 2) * 1.1, Mth.sin(ang) * 2.8);
            Vec3 pos = from.lerp(b.targetPos, ease);
            Vec3 dir = b.targetPos.subtract(from).normalize();

            pose.pushPose();
            pose.translate(pos.x - camPos.x, pos.y - camPos.y, pos.z - camPos.z);
            orientUpToDir(pose, dir);
            pose.scale(0.85F, 0.95F, 0.85F);
            PoMiBladeMesh.renderFloatingSpiritBlade(pose, buffer, time + i * 9.0F, 1.25F, alpha);
            pose.popPose();
        }

        // 2) 横向水墨错位剪切切片（ink_slice_strip.png — 1:1 漫画图 4 & 图 5！）
        pose.pushPose();
        pose.translate(b.targetPos.x - camPos.x, b.targetPos.y - camPos.y, b.targetPos.z - camPos.z);
        VertexConsumer sliceVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_burst_ink_slice", TEX_INK_SLICE));
        Matrix4f sm = pose.last().pose();
        int sliceCol = FastColor.ARGB32.color(Mth.clamp((int) (235.0F * alpha), 0, 255), 255, 255, 255);
        for (int i = 0; i < 4; i++) {
            float yOff = -0.6F + i * 0.58F;
            float shift = ((i & 1) == 0 ? 1.0F : -1.0F) * (0.4F + p * 3.2F);
            float hw = 2.4F + p * 2.2F;
            emitQuad(sliceVc, sm,
                    shift - hw, yOff - 0.22F, 0.0F, 0.0F, 1.0F,
                    shift + hw, yOff - 0.22F, 0.0F, 1.0F, 1.0F,
                    shift + hw, yOff + 0.22F, 0.0F, 1.0F, 0.0F,
                    shift - hw, yOff + 0.22F, 0.0F, 0.0F, 0.0F,
                    sliceCol);
            emitQuad(sliceVc, sm,
                    0.0F, yOff - 0.22F, shift - hw, 0.0F, 1.0F,
                    0.0F, yOff - 0.22F, shift + hw, 1.0F, 1.0F,
                    0.0F, yOff + 0.22F, shift + hw, 1.0F, 0.0F,
                    0.0F, yOff + 0.22F, shift - hw, 0.0F, 0.0F,
                    sliceCol);
        }

        // 3) 淡柠黄 × 炽金因果冲击环（Additive — 告别刺眼荧光绿！）
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("fw_burst_glow", TEX_SOFT_GLOW));
        float shockR = 1.2F + p * 4.8F;
        int greenRing = FastColor.ARGB32.color(Mth.clamp((int) (205.0F * alpha), 0, 225), 220, 255, 148);
        int goldCore = FastColor.ARGB32.color(Mth.clamp((int) (225.0F * alpha), 0, 245), 255, 212, 118);
        emitHorizontalQuad(glowVc, sm, 0.0F, 0.15F, 0.0F, shockR, greenRing);
        emitCrossedQuad(glowVc, sm, 0.0F, 0.45F, 0.0F, 1.35F + p * 1.8F, 1.65F + p * 1.8F, goldCore);
        pose.popPose();
    }

    // =========================================================================
    // 公共 3D 几何与朝向工具
    // =========================================================================

    private static void renderFlameRibbon(PoseStack pose, MultiBufferSource buffer,
                                          Vec3 a, Vec3 b, Vec3 camPos, float halfW, int col, String tag) {
        Vec3 delta = b.subtract(a);
        float len = (float) delta.length();
        if (len < 0.08F) return;
        Vec3 dir = delta.scale(1.0 / len);
        pose.pushPose();
        pose.translate(a.x - camPos.x, a.y - camPos.y, a.z - camPos.z);
        orientUpToDir(pose, dir);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.additiveLayer(tag, TEX_SOFT_GLOW));
        emitQuad(vc, m, -halfW, 0, 0, 0, 1, halfW, 0, 0, 1, 1, halfW * 0.3F, len, 0, 1, 0, -halfW * 0.3F, len, 0, 0, 0, col);
        emitQuad(vc, m, 0, 0, -halfW, 0, 1, 0, 0, halfW, 1, 1, 0, len, halfW * 0.3F, 1, 0, 0, len, -halfW * 0.3F, 0, 0, col);
        pose.popPose();
    }

    /** 将局部 +Y 轴精准旋转对齐到任意世界方向向量 {@code dir}。 */
    private static void orientUpToDir(PoseStack pose, Vec3 dir) {
        Vector3f to = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
        if (to.lengthSquared() < 1e-6F) return;
        to.normalize();
        Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0.0F, 1.0F, 0.0F), to);
        pose.mulPose(q);
    }

    private static void emitHorizontalQuad(VertexConsumer vc, Matrix4f m,
                                           float cx, float y, float cz, float r, int col) {
        emitQuad(vc, m,
                cx - r, y, cz - r, 0.0F, 0.0F,
                cx + r, y, cz - r, 1.0F, 0.0F,
                cx + r, y, cz + r, 1.0F, 1.0F,
                cx - r, y, cz + r, 0.0F, 1.0F,
                col);
    }

    private static void emitCrossedQuad(VertexConsumer vc, Matrix4f m,
                                        float cx, float cy, float cz, float hx, float hy, int col) {
        emitQuad(vc, m, cx - hx, cy - hy, cz, 0, 1, cx + hx, cy - hy, cz, 1, 1, cx + hx, cy + hy, cz, 1, 0, cx - hx, cy + hy, cz, 0, 0, col);
        emitQuad(vc, m, cx, cy - hy, cz - hx, 0, 1, cx, cy - hy, cz + hx, 1, 1, cx, cy + hy, cz + hx, 1, 0, cx, cy + hy, cz - hx, 0, 0, col);
    }

    private static void emitQuad(VertexConsumer vc, Matrix4f m,
                                 float x0, float y0, float z0, float u0, float v0,
                                 float x1, float y1, float z1, float u1, float v1,
                                 float x2, float y2, float z2, float u2, float v2,
                                 float x3, float y3, float z3, float u3, float v3,
                                 int col) {
        Vector3f p = new Vector3f();
        m.transformPosition(x0, y0, z0, p);
        vc.addVertex(p.x, p.y, p.z).setColor(col).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        m.transformPosition(x1, y1, z1, p);
        vc.addVertex(p.x, p.y, p.z).setColor(col).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        m.transformPosition(x2, y2, z2, p);
        vc.addVertex(p.x, p.y, p.z).setColor(col).setUv(u2, v2)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        m.transformPosition(x3, y3, z3, p);
        vc.addVertex(p.x, p.y, p.z).setColor(col).setUv(u3, v3)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }
}
