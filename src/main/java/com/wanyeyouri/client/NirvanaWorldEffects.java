package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「万业有日涅槃无枝」v3.1 国漫水墨×业火×万业蜃楼 世界空间战斗演出引擎。
 *
 * <ul>
 *   <li><b>「万业蜃楼」实时索敌锁定阵</b>：在锁定目标身侧撕开焦黑墨枝粉红雾裂隙，露出蓄势震颤的极速炽橙剑尖（1:1 上传图1）；</li>
 *   <li><b>「万业蜃楼 · 极速枭首」瞬杀演出</b>：极速炽橙剑尖自墨枝裂隙暴冲而出，撕裂多道超音速水墨激波音爆环，以纯粹极速将敌瞬间枭首；</li>
 *   <li><b>「涅槃日炎柱」</b>：6 面星形交叉硬边国漫作画咆哮火浪片 + 16 枝焦黑墨枝爆裂网 + 黑墨螺旋鞭；</li>
 *   <li><b>背后「此【日】」</b>：1024×1024 血红焦墨螺旋巨日 + 22 股有机分形苍白雷枝；</li>
 *   <li><b>狂草水墨斩痕</b>：42° 立体斜切硬边水墨炽白刀弧，同步驱动玩家真人三段全身挥砍骨骼动作！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaWorldEffects {
    private static final ResourceLocation TEX_GREAT_SUN = tex("great_sun_sky.png");
    private static final ResourceLocation TEX_SOFT_GLOW = tex("soft_glow.png");
    private static final ResourceLocation TEX_SLASH_ARC = tex("slash_arc.png");
    private static final ResourceLocation TEX_BEAM_SHEET = tex("beam_flame_sheet.png");
    private static final ResourceLocation TEX_MIRAGE_RIFT = tex("mirage_rift.png");
    private static final ResourceLocation TEX_MIRAGE_TIP = tex("mirage_sword_tip.png");
    private static final ResourceLocation TEX_INK_FLECK = tex("ink_fleck.png");
    private static final ResourceLocation TEX_BARK = tex("charred_bark.png");
    private static final ResourceLocation TEX_CAUSAL_LIGHTNING = tex("causal_lightning.png");
    private static final ResourceLocation TEX_TRIREALM_AURA = tex("trirealm_aura.png");
    private static final ResourceLocation TEX_TEMPORAL_RING = tex("temporal_ring.png");

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private static final class SlashVfx {
        final Vec3 origin, look;
        final float tiltDeg, scale;
        int age;
        final int maxAge = 14;

        SlashVfx(Vec3 origin, Vec3 look, float tiltDeg, float scale) {
            this.origin = origin;
            this.look = look.normalize();
            this.tiltDeg = tiltDeg;
            this.scale = scale;
        }
    }

    private static final class BeamVfx {
        final Vec3 start, end;
        final float power;
        int age;
        final int maxAge;

        BeamVfx(Vec3 start, Vec3 end, float power, int maxAge) {
            this.start = start;
            this.end = end;
            this.power = power;
            this.maxAge = Math.max(10, maxAge);
        }
    }

    private static final class MirageStrikeVfx {
        final Vec3 riftPos, exitPos;
        final float targetHeight;
        int age;
        final int maxAge;

        MirageStrikeVfx(Vec3 riftPos, Vec3 exitPos, float targetHeight, int maxAge) {
            this.riftPos = riftPos;
            this.exitPos = exitPos;
            this.targetHeight = targetHeight;
            this.maxAge = Math.max(14, maxAge);
        }
    }

    private static final class DomainVfx {
        int remainingTicks;
        final int totalTicks;
        final float powerBoost;

        DomainVfx(int duration, float powerBoost) {
            this.remainingTicks = duration;
            this.totalTicks = Math.max(20, duration);
            this.powerBoost = Math.max(1.0F, powerBoost);
        }
    }

    private static final class PowerUnleashVfx {
        final Vec3 origin;
        final float stage;
        int age;
        final int maxAge;

        PowerUnleashVfx(Vec3 origin, float stage, int maxAge) {
            this.origin = origin;
            this.stage = stage;
            this.maxAge = Math.max(14, maxAge);
        }
    }

    private static final class CausalLightningVfx {
        final Vec3 basePos;
        final float stage;
        int age;
        final int maxAge;

        CausalLightningVfx(Vec3 basePos, float stage, int maxAge) {
            this.basePos = basePos;
            this.stage = stage;
            this.maxAge = Math.max(22, maxAge);
        }
    }

    private static final class TemporalSnapVfx {
        final Vec3 fromPos, toPos;
        final boolean isMirage; // true = 溯往蜃楼精准突刺斩过去，false = 溯往重斩裂空斩过去
        int age;
        final int maxAge;

        TemporalSnapVfx(Vec3 fromPos, Vec3 toPos, boolean isMirage, int maxAge) {
            this.fromPos = fromPos;
            this.toPos = toPos;
            this.isMirage = isMirage;
            this.maxAge = Math.max(24, maxAge);
        }
    }

    private static final List<SlashVfx> SLASHES = new ArrayList<>();
    private static final List<BeamVfx> BEAMS = new ArrayList<>();
    private static final List<MirageStrikeVfx> MIRAGES = new ArrayList<>();
    private static final Map<Integer, DomainVfx> DOMAINS = new ConcurrentHashMap<>();
    private static final List<CausalLightningVfx> CAUSAL_BOLTS = new ArrayList<>();
    private static final List<TemporalSnapVfx> TEMPORAL_SNAPS = new ArrayList<>();
    private static final List<PowerUnleashVfx> UNLEASHES = new ArrayList<>();
    /** 开启「三界同观」的玩家实体 ID 集合：周身渲染橙黑水墨「万业蜃楼」风格破障立场！ */
    private static final Map<Integer, Boolean> TRIREALM_PLAYERS = new ConcurrentHashMap<>();
    private static ClientLevel lastLevel;

    private NirvanaWorldEffects() {
    }

    /** 接收服务端网络特效包，并同步触发对应实体的人物全身武打动作！ */
    public static void onPayload(NirvanaEffectPayload p) {
        Minecraft mc = Minecraft.getInstance();
        updateLevel(mc);
        if (mc.level == null) return;
        float now = mc.level.getGameTime();
        boolean localPlayer = mc.player != null && p.entityId() == mc.player.getId();
        switch (p.effectType()) {
            case NirvanaEffectPayload.TYPE_SLASH -> {
                SLASHES.add(new SlashVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), p.param2()));
                int act = p.param1() > 5.0F ? PlayerBladeAnimator.ACT_SLASH_1
                        : (p.param1() < -55.0F ? PlayerBladeAnimator.ACT_SLASH_2 : PlayerBladeAnimator.ACT_SLASH_0);
                PlayerBladeAnimator.triggerAction(p.entityId(), act, now, 10.5F);
                if (localPlayer) {
                    NirvanaCameraShake.trigger(0.34F, 7);
                    ApocalypseOverlayRenderer.triggerImpact(0.36F, 8, false);
                }
            }
            case NirvanaEffectPayload.TYPE_SOLAR_BEAM -> {
                BEAMS.add(new BeamVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), (int) p.param2()));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_BEAM_FIRE, now, 13.0F);
                boolean cataclysm = p.param1() > 2.60F;
                if (localPlayer) {
                    NirvanaCameraShake.trigger(cataclysm ? 1.0F : 0.68F, cataclysm ? 34 : 18);
                    ApocalypseOverlayRenderer.triggerImpact(cataclysm ? 0.95F : 0.64F, cataclysm ? 26 : 15, cataclysm);
                } else if (mc.player != null && mc.player.distanceToSqr(p.sx(), p.sy(), p.sz()) < 160.0 * 160.0) {
                    NirvanaCameraShake.trigger(cataclysm ? 0.72F : 0.35F, cataclysm ? 24 : 12);
                }
            }
            case NirvanaEffectPayload.TYPE_GREAT_SUN -> {
                DOMAINS.put(p.entityId(), new DomainVfx((int) p.param1(), Math.max(1.0F, p.param2())));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_GREAT_SUN, false, now, 16.0F);
                if (localPlayer) {
                    BladeFirstPersonAnimator.triggerGreatSun(now);
                    NirvanaCameraShake.trigger(0.62F, 16);
                    ApocalypseOverlayRenderer.triggerImpact(0.58F, 16, false);
                }
            }
            case NirvanaEffectPayload.TYPE_POWER_UNLEASH -> {
                boolean titan = p.param1() >= 1.5F;
                if (UNLEASHES.size() >= 16) UNLEASHES.removeFirst();
                UNLEASHES.add(new PowerUnleashVfx(new Vec3(p.sx(), p.sy(), p.sz()), p.param1(), (int) p.param2()));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_GREAT_SUN, now, titan ? 15.0F : 10.0F);
                if (localPlayer) {
                    NirvanaCameraShake.trigger(titan ? 0.92F : 0.48F, titan ? 22 : 12);
                    ApocalypseOverlayRenderer.triggerImpact(titan ? 0.85F : 0.42F, titan ? 20 : 12, titan);
                } else if (mc.player != null && mc.player.distanceToSqr(p.sx(), p.sy(), p.sz()) < 128.0 * 128.0) {
                    NirvanaCameraShake.trigger(titan ? 0.55F : 0.25F, titan ? 16 : 9);
                }
            }
            case NirvanaEffectPayload.TYPE_MIRAGE_DECAPITATION -> {
                MIRAGES.add(new MirageStrikeVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), (int) p.param2()));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_MIRAGE_THRUST, false, now, 11.0F);
                if (localPlayer) {
                    BladeFirstPersonAnimator.triggerThrust(now, 1.05F);
                    NirvanaCameraShake.trigger(0.45F, 8);
                    ApocalypseOverlayRenderer.triggerImpact(0.46F, 10, false);
                }
            }
            case NirvanaEffectPayload.TYPE_NIRVANA_THRUST -> {
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_MIRAGE_THRUST, false, now, Math.max(9.0F, p.param2()));
                if (localPlayer) {
                    BladeFirstPersonAnimator.triggerThrust(now, p.param1());
                }
            }
            case NirvanaEffectPayload.TYPE_CAUSAL_LIGHTNING -> {
                CAUSAL_BOLTS.add(new CausalLightningVfx(new Vec3(p.sx(), p.sy(), p.sz()), p.param1(), (int) p.param2()));
                if (localPlayer) CausalOverlayRenderer.triggerLightningFlash(p.param1());
            }
            case NirvanaEffectPayload.TYPE_CAUSAL_CORRECTION_HUD -> {
                if (localPlayer) CausalOverlayRenderer.triggerCorrection(p.param1(), (int) p.param2());
            }
            case NirvanaEffectPayload.TYPE_TEMPORAL_SNAP -> {
                TEMPORAL_SNAPS.add(new TemporalSnapVfx(
                        new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()),
                        p.param1() >= 0.5F, (int) p.param2()));
            }
            case NirvanaEffectPayload.TYPE_TRIREALM_STATE -> {
                boolean enabled = p.param1() >= 0.5F;
                if (enabled) {
                    TRIREALM_PLAYERS.put(p.entityId(), Boolean.TRUE);
                } else {
                    TRIREALM_PLAYERS.remove(p.entityId());
                }
                if (localPlayer) {
                    TriRealmViewportRenderer.setClientActiveHint(enabled);
                }
            }
            case NirvanaEffectPayload.TYPE_FALSE_WORLD_STATE,
                 NirvanaEffectPayload.TYPE_INK_SLICE_REWRITE,
                 NirvanaEffectPayload.TYPE_POMI_SLASH,
                 NirvanaEffectPayload.TYPE_POMI_RIGHT_SLASH,
                 NirvanaEffectPayload.TYPE_POMI_BLADE_VOLLEY,
                 NirvanaEffectPayload.TYPE_POMI_LANCE_BEAM,
                 NirvanaEffectPayload.TYPE_PREFETCH_WORLD_RIPPLE,
                 NirvanaEffectPayload.TYPE_CONDEMNED_MARK_PULSE,
                 NirvanaEffectPayload.TYPE_PREFETCH_EXTRACT_BURST -> PrefetchBodyRenderer.onEffectPayload(p);
            case NirvanaEffectPayload.TYPE_MINGZI_DOORNAIL_DESCENT,
                 NirvanaEffectPayload.TYPE_MINGZI_BRANCH_PROJECTION,
                 NirvanaEffectPayload.TYPE_MINGZI_RELIC_BURST,
                 NirvanaEffectPayload.TYPE_MINGZI_TITLE_BANNER -> ChangShiMingZiRenderer.onEffectPayload(p);
            default -> {}
        }
    }

    public static boolean isPlayerTriRealmActive(int entityId) {
        return TRIREALM_PLAYERS.containsKey(entityId);
    }

    public static void clearAll() {
        clearEffects();
        PlayerBladeAnimator.clearAll();
        PrefetchBodyRenderer.clearAll();
    }

    private static void clearEffects() {
        SLASHES.clear();
        BEAMS.clear();
        MIRAGES.clear();
        DOMAINS.clear();
        CAUSAL_BOLTS.clear();
        TEMPORAL_SNAPS.clear();
        UNLEASHES.clear();
        TRIREALM_PLAYERS.clear();
        CausalOverlayRenderer.clearAll();
        NirvanaCameraShake.clearAll();
        ApocalypseOverlayRenderer.clearAll();
    }

    private static void updateLevel(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == lastLevel) return;
        clearEffects();
        PlayerBladeAnimator.updateLevel(level);
        lastLevel = level;
        if (level != null && mc.player != null && TriRealmViewportRenderer.isActive()) {
            TRIREALM_PLAYERS.put(mc.player.getId(), Boolean.TRUE);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        updateLevel(mc);
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        SLASHES.removeIf(s -> ++s.age > s.maxAge);
        BEAMS.removeIf(b -> ++b.age > b.maxAge);
        MIRAGES.removeIf(ms -> ++ms.age > ms.maxAge);
        CAUSAL_BOLTS.removeIf(cb -> ++cb.age > cb.maxAge);
        TEMPORAL_SNAPS.removeIf(ts -> ++ts.age > ts.maxAge);
        UNLEASHES.removeIf(u -> ++u.age > u.maxAge);
        Iterator<Map.Entry<Integer, DomainVfx>> it = DOMAINS.entrySet().iterator();
        while (it.hasNext()) {
            DomainVfx d = it.next().getValue();
            if (--d.remainingTicks <= 0) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        updateLevel(mc);
        if (mc.level == null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

        boolean drewAny = false;

        // 1. 实时 3D「万业蜃楼」索敌锁定阵（溯往锁定阵由 TemporalEchoRenderer 绘制）
        if (mc.player != null && !TemporalEchoRenderer.isPastModeEnabled()
                && NirvanaTargeter.getLockedTarget() != null && NirvanaTargeter.getLockProgress() > 0.02F) {
            renderMirageLockOn(pose, buffer, camPos, mc.player, NirvanaTargeter.getLockedTarget(),
                    NirvanaTargeter.getLockProgress(), partial, time);
            drewAny = true;
        }

        // 2. 背后「此【日】」1024px 血红分形苍白雷枝巨日
        for (Player player : mc.level.players()) {
            float domainScale = 0.0F;
            DomainVfx dom = DOMAINS.get(player.getId());
            if (dom != null) {
                float elapsed = dom.totalTicks - dom.remainingTicks + partial;
                float fadeIn = Mth.clamp(elapsed / 8.0F, 0.0F, 1.0F);
                float fadeOut = Mth.clamp((dom.remainingTicks - partial) / 14.0F, 0.0F, 1.0F);
                domainScale = Math.min(fadeIn, fadeOut) * dom.powerBoost;
            }
            float chargeScale = 0.0F;
            float superBoost = 0.0F;
            if (player.isUsingItem() && player.getUseItem().is(WanYeItems.blade())) {
                float used = player.getTicksUsingItem() + partial;
                chargeScale = Mth.clamp(used / (float) NirvanaBladeItem.FULL_CHARGE_TICKS, 0.0F, 1.0F);
                superBoost = Mth.clamp((used - NirvanaBladeItem.FULL_CHARGE_TICKS)
                        / (float) (NirvanaBladeItem.SUPER_CHARGE_TICKS - NirvanaBladeItem.FULL_CHARGE_TICKS), 0.0F, 1.0F);
            }
            float active = Math.max(domainScale, chargeScale * 0.85F + superBoost * 0.55F);
            if (active > 0.01F) {
                renderGreatSunBehindPlayer(pose, buffer, camPos, player, partial, time, active, domainScale > 0.01F || superBoost > 0.45F);
                drewAny = true;
            }
        }

        // 3. 「万业蜃楼 · 极速枭首」超音速剑尖撕裂水墨音爆激波环演出
        for (MirageStrikeVfx ms : MIRAGES) {
            renderMirageDecapitation(pose, buffer, camPos, ms, partial, time);
            drewAny = true;
        }

        // 4. 「涅槃日炎柱」国漫水墨咆哮业火洪流
        for (BeamVfx beam : BEAMS) {
            renderSolarBeam(pose, buffer, camPos, beam, partial, time);
            drewAny = true;
        }

        // 5. 狂草水墨×炽白业火 3D 挥砍斩痕
        for (SlashVfx slash : SLASHES) {
            renderSlashArc(pose, buffer, camPos, slash, partial);
            drewAny = true;
        }

        // 6. 「三界同观」橙黑水墨「万业蜃楼」风格破障立场
        if (!TRIREALM_PLAYERS.isEmpty()) {
            for (Player player : mc.level.players()) {
                if (TRIREALM_PLAYERS.containsKey(player.getId())) {
                    boolean firstPersonSelf = player == mc.player && mc.options.getCameraType().isFirstPerson();
                    renderTriRealmAura(pose, buffer, camPos, player, partial, time, firstPersonSelf);
                    drewAny = true;
                }
            }
        }

        // 7. 「溯往」黑墨、绯红与熔金断时爆发
        for (TemporalSnapVfx snap : TEMPORAL_SNAPS) {
            renderTemporalSnap(pose, buffer, camPos, snap, partial, time);
            drewAny = true;
        }

        // 8. 「因果律之罚」悄无声息漫天惨白青蓝分形雷瀑（致敬参考图1~图2！）
        for (CausalLightningVfx bolt : CAUSAL_BOLTS) {
            renderCausalLightning(pose, buffer, camPos, bolt, partial, time);
            drewAny = true;
        }

        // 9. 「全威力巨剑解封」冲天金红日炎爆散震波环
        for (PowerUnleashVfx u : UNLEASHES) {
            renderPowerUnleash(pose, buffer, camPos, u, partial, time);
            drewAny = true;
        }

        if (drewAny) {
            buffer.endBatch();
        }
    }

    // =========================================================================
    // 0A. 实时 3D「万业蜃楼」索敌锁定（还原上传图1：黑枝粉雾裂隙 + 蓄势探出的炽橙剑尖！）
    // =========================================================================
    private static void renderMirageLockOn(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                           Player player, Entity target, float lockProg,
                                           float partial, float time) {
        double tx = Mth.lerp(partial, target.xo, target.getX());
        double ty = Mth.lerp(partial, target.yo, target.getY()) + target.getBbHeight() * 0.68;
        double tz = Mth.lerp(partial, target.zo, target.getZ());
        Vec3 neckPos = new Vec3(tx, ty, tz);

        Vec3 fromPlayer = neckPos.subtract(player.getEyePosition(partial));
        Vec3 viewDir = fromPlayer.lengthSqr() < 1e-4 ? player.getLookAngle() : fromPlayer.normalize();
        Vec3 rightRef = new Vec3(-viewDir.z, 0.0, viewDir.x);
        rightRef = rightRef.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : rightRef.normalize();

        // 蜃楼裂隙悬于目标侧前方 ~2.5 格，略偏右侧高处斜指敌酋咽喉（完美呈现图1侧面剑尖压迫感！）
        double offsetDist = Math.max(2.1, target.getBbWidth() * 1.45 + 1.4);
        Vec3 riftPos = neckPos.subtract(viewDir.scale(offsetDist * 0.62))
                .add(rightRef.scale(offsetDist * 0.82))
                .add(0.0, 0.45 + 0.08 * Mth.sin(time * 0.14F), 0.0);

        Vec3 aimDir = neckPos.subtract(riftPos).normalize();
        Vec3 upRef = Math.abs(aimDir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = upRef.cross(aimDir).normalize();
        Vec3 up = aimDir.cross(side).normalize();

        float open = easeOutBack(Mth.clamp(lockProg, 0.0F, 1.0F));
        float riftRadius = (1.35F + 0.18F * Math.min(2.5F, target.getBbHeight())) * open;
        float spinRad = (float) Math.toRadians(time * 0.65F);

        pose.pushPose();
        pose.translate(riftPos.x - camPos.x, riftPos.y - camPos.y, riftPos.z - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 「万业蜃楼」焦黑墨枝粉雾裂隙环（垂直于剑尖突刺方向，双面可见！）
        VertexConsumer riftVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_lock_rift", TEX_MIRAGE_RIFT));
        emitBillboardQuad(riftVc, m, side, up, riftRadius, spinRad, 255, 255, 255, (int) (242 * lockProg));

        // B. 裂隙正中蓄势探出、高速微颤的「极速炽橙剑尖」（4 面星形立体残影，直指敌酋咽喉！）
        VertexConsumer tipVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_lock_tip", TEX_MIRAGE_TIP));
        float tipLen = (1.45F + 0.18F * Mth.sin(time * 0.42F)) * open;
        float tipHalfW = 0.56F * open;
        float vibX = 0.025F * Mth.sin(time * 3.1F);
        float vibY = 0.025F * Mth.cos(time * 3.7F);
        Vec3 tipBase = side.scale(vibX).add(up.scale(vibY));
        Vec3 tipHead = tipBase.add(aimDir.scale(tipLen));

        for (int p = 0; p < 4; p++) {
            float a = (float) (Math.PI * p / 4.0) + time * 0.04F;
            Vec3 ax = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            emitQuadVec(tipVc, m,
                    tipBase.subtract(ax.scale(tipHalfW)), 0.0F, 0.0F,
                    tipBase.add(ax.scale(tipHalfW)), 0.0F, 1.0F,
                    tipHead.add(ax.scale(tipHalfW)), 1.0F, 1.0F,
                    tipHead.subtract(ax.scale(tipHalfW)), 1.0F, 0.0F,
                    255, 255, 255, (int) (238 * lockProg));
        }

        // C. 14 颗绕黑枝裂隙飘散的锐利黑墨飞滴
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_lock_ink", TEX_INK_FLECK));
        Vec3 toCam = camPos.subtract(riftPos).normalize();
        Vec3 ir = new Vec3(0, 1, 0).cross(toCam);
        ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
        Vec3 iu = toCam.cross(ir).normalize();
        for (int i = 0; i < 14; i++) {
            float lf = (time * 0.015F + i * 0.213F) % 1.0F;
            float ang = i * 2.39996F + lf * 1.4F;
            float rr = riftRadius * (0.42F + 0.58F * lf);
            Vec3 pos = side.scale(Mth.cos(ang) * rr).add(up.scale(Mth.sin(ang) * rr)).add(aimDir.scale(0.18 * lf));
            float sz = 0.036F * (1.0F - 0.5F * lf);
            emitBillboardAt(inkVc, m, pos, ir, iu, sz * 1.4F, sz * 0.72F, 10, 4, 7, (int) (225 * lockProg * Mth.sin(lf * (float) Math.PI)));
        }

        pose.popPose();
    }


    // =========================================================================
    // 0B. 「万业蜃楼 · 极速枭首」瞬杀演出（墨枝裂隙 + 超音速水墨音爆激波环 + 极速炽橙剑尖！）
    // =========================================================================
    private static void renderMirageDecapitation(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                                 MirageStrikeVfx ms, float partial, float time) {
        float life = (ms.age + partial) / (float) ms.maxAge;
        if (life >= 1.0F) return;

        // 极速爆发：前 14% 瞬间贯通全长，随后极速残影与水墨音爆环在空中定格一瞬再崩散！
        float reach = easeOutQuart(Mth.clamp(life / 0.14F, 0.15F, 1.0F));
        float env = life < 0.16F ? easeOutCubic(life / 0.16F) : (1.0F - easeInQuad((life - 0.16F) / 0.84F));
        env = Mth.clamp(env, 0.0F, 1.0F);

        Vec3 delta = ms.exitPos.subtract(ms.riftPos);
        double fullLen = delta.length();
        if (fullLen < 0.5) return;
        Vec3 fwd = delta.scale(1.0 / fullLen);
        Vec3 upRef = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = upRef.cross(fwd).normalize();
        Vec3 up = fwd.cross(side).normalize();

        pose.pushPose();
        pose.translate(ms.riftPos.x - camPos.x, ms.riftPos.y - camPos.y, ms.riftPos.z - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 起点「万业蜃楼」墨枝裂隙轰然撕开（大尺寸 + 12 枝立体狂草黑枝！）
        float riftRad = (2.35F + 0.45F * easeOutQuart(Math.min(1.0F, life * 3.0F)));
        VertexConsumer riftVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_exec_rift", TEX_MIRAGE_RIFT));
        emitBillboardQuad(riftVc, m, side, up, riftRad, (float) Math.toRadians(life * 22.0F), 255, 255, 255, (int) (248 * env));

        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        for (int i = 0; i < 12; i++) {
            float a = (float) (2.0 * Math.PI * i / 12.0 + 0.18F * Mth.sin(i * 4.1F));
            Vec3 rDir = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            Vec3 tDir = side.scale(-Mth.sin(a)).add(up.scale(Mth.cos(a)));
            double len = (1.35 + 0.55 * Mth.sin(i * 2.7F)) * (0.4 + 0.6 * env);
            double curl = (i % 2 == 0 ? 1 : -1) * 0.35 * len;
            Vec3 b0 = rDir.scale(0.55).subtract(tDir.scale(0.075 * env));
            Vec3 b1 = rDir.scale(0.55).add(tDir.scale(0.075 * env));
            Vec3 mid0 = rDir.scale(0.55 + len * 0.55).add(tDir.scale(curl * 0.45 - 0.04 * env)).add(fwd.scale(0.28 * len));
            Vec3 mid1 = rDir.scale(0.55 + len * 0.55).add(tDir.scale(curl * 0.45 + 0.04 * env)).add(fwd.scale(0.28 * len));
            Vec3 tip = rDir.scale(0.55 + len).add(tDir.scale(curl)).add(fwd.scale(0.68 * len));
            emitDoubleSidedQuad(barkVc, m, b0, b1, mid1, mid0, 12, 4, 8, 255);
            emitDoubleSidedQuad(barkVc, m, mid0, mid1, tip, tip, 12, 4, 8, 255);
        }

        // B. 纯粹超音速破空激波：「水墨×白金」后掠马赫音爆环（无多余敌方防御法宝，只留极致速度张力！）
        // 注意：Minecraft 1.21 BufferSource 同一时刻只能构建一个非固定 RenderType，故 B1 与 B2 分批顺序提交！
        float[][] machRings = {
                // {tAlong, rMin, rMax, coneSweep, spinSpeed}
                {0.22F, 0.72F, 1.95F, 0.55F,  1.0F},
                {0.46F, 0.92F, 2.55F, 0.72F, -1.2F},
                {0.70F, 0.58F, 1.60F, 0.46F,  1.4F},
        };
        // B1. 内层炽白×炽橙×黑边双弧马赫激波带（两段 205° 错位叠加，国漫作画锋利破空质感！）
        VertexConsumer machArcVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_mach_arc", TEX_SLASH_ARC));
        for (int k = 0; k < machRings.length; k++) {
            float[] mr = machRings[k];
            if (reach < mr[0] * 0.88F) continue;
            float hitAge = Mth.clamp((life - mr[0] * 0.11F) / 0.89F, 0.0F, 1.0F);
            float mFade = 1.0F - easeInQuad(hitAge);
            if (mFade <= 0.02F) continue;
            float exp = easeOutQuart(hitAge);
            float rOuter = Mth.lerp(exp, mr[1], mr[2]);
            float bandThick = (0.26F - 0.10F * hitAge) * (k == 1 ? 1.15F : 0.90F);
            float rInner = Math.max(0.24F, rOuter - bandThick);
            float sweep = mr[3] * (0.65F + 0.55F * exp);
            Vec3 center = fwd.scale(fullLen * mr[0] + hitAge * 0.45F);
            float baseSpin = k * 1.15F + hitAge * 0.85F * mr[4];

            int arcAlpha = (int) (232 * mFade);
            for (int half = 0; half < 2; half++) {
                float aStart = baseSpin + half * (float) Math.PI;
                float aSpan = (float) Math.toRadians(205.0);
                final int segs = 16;
                for (int s = 0; s < segs; s++) {
                    float u0 = s / (float) segs;
                    float u1 = (s + 1) / (float) segs;
                    float a0 = aStart + u0 * aSpan;
                    float a1 = aStart + u1 * aSpan;
                    float w0 = 1.0F + 0.06F * Mth.sin(a0 * 3.0F + k * 2.1F);
                    float w1 = 1.0F + 0.06F * Mth.sin(a1 * 3.0F + k * 2.1F);
                    Vec3 d0 = radialDir(side, up, a0);
                    Vec3 d1 = radialDir(side, up, a1);
                    Vec3 in0 = center.add(fwd.scale(sweep * 0.35)).add(d0.scale(rInner * w0));
                    Vec3 in1 = center.add(fwd.scale(sweep * 0.35)).add(d1.scale(rInner * w1));
                    Vec3 out0 = center.subtract(fwd.scale(sweep * 0.65)).add(d0.scale(rOuter * w0));
                    Vec3 out1 = center.subtract(fwd.scale(sweep * 0.65)).add(d1.scale(rOuter * w1));
                    emitQuadVec(machArcVc, m,
                            in0, u0, 0.08F,
                            in1, u1, 0.08F,
                            out1, u1, 0.92F,
                            out0, u0, 0.92F,
                            255, 255, 255, arcAlpha);
                }
            }
        }

        // B2. 外缘极细狂草漆黑墨刃音爆轮廓环（纤细锋利，拒绝厚重黑圈！）
        VertexConsumer machInkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_mach_ink", TEX_BARK));
        for (int k = 0; k < machRings.length; k++) {
            float[] mr = machRings[k];
            if (reach < mr[0] * 0.88F) continue;
            float hitAge = Mth.clamp((life - mr[0] * 0.11F) / 0.89F, 0.0F, 1.0F);
            float mFade = 1.0F - easeInQuad(hitAge);
            if (mFade <= 0.02F) continue;
            float exp = easeOutQuart(hitAge);
            float rOuter = Mth.lerp(exp, mr[1], mr[2]);
            float sweep = mr[3] * (0.65F + 0.55F * exp);
            Vec3 center = fwd.scale(fullLen * mr[0] + hitAge * 0.45F);
            float baseSpin = k * 1.15F + hitAge * 0.85F * mr[4];

            int inkAlpha = (int) (182 * mFade);
            final int inkSegs = 28;
            float inkR0 = rOuter * 0.985F;
            float inkR1 = rOuter * 1.042F;
            for (int s = 0; s < inkSegs; s++) {
                float a0 = baseSpin + (float) (2.0 * Math.PI * s / inkSegs);
                float a1 = baseSpin + (float) (2.0 * Math.PI * (s + 1) / inkSegs);
                float w0 = 1.0F + 0.07F * Mth.sin(a0 * 4.0F + k * 1.7F);
                float w1 = 1.0F + 0.07F * Mth.sin(a1 * 4.0F + k * 1.7F);
                Vec3 d0 = radialDir(side, up, a0);
                Vec3 d1 = radialDir(side, up, a1);
                Vec3 p0 = center.subtract(fwd.scale(sweep * 0.56)).add(d0.scale(inkR0 * w0));
                Vec3 p1 = center.subtract(fwd.scale(sweep * 0.56)).add(d1.scale(inkR0 * w1));
                Vec3 q1 = center.subtract(fwd.scale(sweep * 0.72)).add(d1.scale(inkR1 * w1));
                Vec3 q0 = center.subtract(fwd.scale(sweep * 0.72)).add(d0.scale(inkR1 * w0));
                emitQuadVec(machInkVc, m,
                        p0, 0, 0, p1, 1, 0, q1, 1, 1, q0, 0, 1,
                        12, 5, 8, inkAlpha);
            }
        }

        // C. 6 面星形交叉「极速炽橙剑尖」贯穿残影（从裂隙根部直刺出 exitPos，快到只剩橙金剑尖！）
        VertexConsumer tipVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_exec_tip", TEX_MIRAGE_TIP));
        double curLen = fullLen * reach;
        float spearHalfW = (1.18F - 0.35F * life) * (0.45F + 0.55F * env);
        Vec3 spearEnd = fwd.scale(curLen);
        for (int p = 0; p < 6; p++) {
            float a = (float) (Math.PI * p / 6.0) + time * 0.05F;
            Vec3 ax = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            float hw = spearHalfW * (p % 2 == 0 ? 1.0F : 0.78F);
            emitQuadVec(tipVc, m,
                    ax.scale(-hw), 0.0F, 0.0F,
                    ax.scale(hw), 0.0F, 1.0F,
                    spearEnd.add(ax.scale(hw * 0.72F)), 1.0F, 1.0F,
                    spearEnd.subtract(ax.scale(hw * 0.72F)), 1.0F, 0.0F,
                    255, 255, 255, (int) (245 * env));
        }

        // D. 42 颗随超音速剑尖撕裂飞溅的锐利黑墨针与破空星屑
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mirage_exec_ink", TEX_INK_FLECK));
        Vec3 toCam = camPos.subtract(ms.riftPos.lerp(ms.exitPos, 0.5)).normalize();
        Vec3 ir = new Vec3(0, 1, 0).cross(toCam);
        ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
        Vec3 iu = toCam.cross(ir).normalize();
        for (int i = 0; i < 42; i++) {
            float tAlong = 0.10F + 0.82F * ((i * 0.271F) % 1.0F);
            if (reach < tAlong) continue;
            float ang = i * 2.39996F;
            float spread = (0.38F + 2.40F * easeOutQuart(life)) * (0.52F + 0.48F * (i % 3 == 0 ? 1.0F : 0.5F));
            Vec3 pos = fwd.scale(fullLen * tAlong + life * 1.65F)
                    .add(side.scale(Mth.cos(ang) * spread))
                    .add(up.scale(Mth.sin(ang) * spread));
            float sz = (0.045F + 0.055F * (i % 4 == 0 ? 1.0F : 0.45F)) * (1.0F - 0.5F * life);
            emitBillboardAt(inkVc, m, pos, ir, iu, sz * 1.75F, sz * 0.72F, 10, 4, 7, (int) (235 * env));
        }

        pose.popPose();
    }


    // =========================================================================
    // 1. 背后「此【日】」1024px 血红焦墨分形苍白雷枝巨日
    // =========================================================================
    private static void renderGreatSunBehindPlayer(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                                   Player player, float partial, float time,
                                                   float intensity, boolean isDomain) {
        double px = Mth.lerp(partial, player.xo, player.getX());
        double py = Mth.lerp(partial, player.yo, player.getY());
        double pz = Mth.lerp(partial, player.zo, player.getZ());

        float bodyYawRad = (float) Math.toRadians(Mth.lerp(partial, player.yBodyRotO, player.yBodyRot));
        double backX = Mth.sin(bodyYawRad);
        double backZ = -Mth.cos(bodyYawRad);

        double cx = px + backX * (isDomain ? 2.75 : 2.35);
        double cy = py + (isDomain ? 4.35 : 3.35) + 0.14 * Mth.sin(time * 0.07F);
        double cz = pz + backZ * (isDomain ? 2.75 : 2.35);

        Vec3 toCam = camPos.subtract(cx, cy, cz);
        toCam = toCam.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : toCam.normalize();
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = worldUp.cross(toCam);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = toCam.cross(right).normalize();

        float maxRadius = isDomain ? 5.60F : 3.85F;
        float radius = maxRadius * (0.35F + 0.65F * easeOutBack(Mth.clamp(intensity, 0.0F, 1.0F)))
                * (intensity > 1.0F ? (1.0F + 0.48F * (intensity - 1.0F)) : 1.0F);
        float spinRad = (float) Math.toRadians(time * (intensity > 1.0F ? 3.4F : (isDomain ? 0.72F : 2.1F)));
        float alphaClamp = Mth.clamp(intensity, 0.0F, 1.0F);

        pose.pushPose();
        pose.translate(cx - camPos.x, cy - camPos.y, cz - camPos.z);
        Matrix4f m = pose.last().pose();

        VertexConsumer backVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_back", TEX_SOFT_GLOW));
        emitBillboardQuad(backVc, m, right, up, radius * 1.05F, 0.0F, 162, 12, 18, (int) (142 * alphaClamp));

        VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_disc", TEX_GREAT_SUN));
        emitBillboardQuad(sunVc, m, right, up, radius, spinRad, 255, 255, 255, (int) (252 * alphaClamp));

        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_ink", TEX_INK_FLECK));
        final int flecks = isDomain ? 34 : 22;
        for (int i = 0; i < flecks; i++) {
            float life = (time * (0.011F + 0.006F * (i % 3)) + i * 0.193F) % 1.0F;
            float ang = i * 2.39996F + spinRad * 0.4F + 0.3F * Mth.sin(life * 4.0F + i);
            float rr = radius * (0.56F + 0.52F * life);
            Vec3 pos = radialDir(right, up, ang).scale(rr).add(toCam.scale(0.06));
            float sz = radius * (0.015F + 0.014F * (0.5F + 0.5F * Mth.sin(i * 4.7F))) * (1.0F - 0.5F * life);
            int al = (int) (218 * alphaClamp * Mth.sin(life * (float) Math.PI));
            emitBillboardAt(inkVc, m, pos, right, up, sz, sz * 1.15F, 10, 4, 7, al);
        }
        pose.popPose();

        // 「此【日】」领域专属：脚下 28 格熔岩焦岩大阵 + 每 20 tick 向外狂涌的 48 格焚天大日冲击波环！
        if (isDomain && alphaClamp > 0.12F) {
            pose.pushPose();
            pose.translate(px - camPos.x, py + 0.12 - camPos.y, pz - camPos.z);
            Matrix4f gm = pose.last().pose();
            VertexConsumer ringVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_ground_ring", TEX_TEMPORAL_RING));
            float baseR = 26.5F * alphaClamp;
            float gSpin = (float) Math.toRadians(time * 0.55F);
            Vec3 gx = new Vec3(Mth.cos(gSpin), 0.0, Mth.sin(gSpin));
            Vec3 gz = new Vec3(-Mth.sin(gSpin), 0.0, Mth.cos(gSpin));
            emitQuadVec(ringVc, gm,
                    gx.scale(-baseR).subtract(gz.scale(baseR)), 0, 0,
                    gx.scale(baseR).subtract(gz.scale(baseR)), 1, 0,
                    gx.scale(baseR).add(gz.scale(baseR)), 1, 1,
                    gx.scale(-baseR).add(gz.scale(baseR)), 0, 1,
                    255, 108, 32, (int) (145 * alphaClamp));

            // 脉冲式向外奔涌的 48 格焚天日炎波纹（双环交替）
            VertexConsumer waveVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("great_sun_pulse_wave", TEX_TEMPORAL_RING));
            for (int w = 0; w < 2; w++) {
                float cyc = ((time * 0.045F) + w * 0.5F) % 1.0F;
                float wr = Mth.lerp(easeOutCubic(cyc), 5.0F, 48.0F);
                int wa = (int) (155 * alphaClamp * (1.0F - cyc) * (1.0F - cyc));
                if (wa <= 4) continue;
                emitQuadVec(waveVc, gm,
                        new Vec3(-wr, 0.18 + cyc * 0.5, -wr), 0, 0,
                        new Vec3(wr, 0.18 + cyc * 0.5, -wr), 1, 0,
                        new Vec3(wr, 0.18 + cyc * 0.5, wr), 1, 1,
                        new Vec3(-wr, 0.18 + cyc * 0.5, wr), 0, 1,
                        255, 168, 56, wa);
            }
            pose.popPose();
        }
    }


    // =========================================================================
    // 2. 「日炎 / 超级大蓄 · 涤空」国漫水墨咆哮业火洪流（加长加粗 + 超级大蓄遮天双层洪流与激波环！）
    // =========================================================================
    private static void renderSolarBeam(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                        BeamVfx beam, float partial, float time) {
        float life = (beam.age + partial) / (float) beam.maxAge;
        if (life >= 1.0F) return;

        boolean superBeam = beam.power > 1.65F;
        boolean horizonBeam = beam.power > 2.60F;
        float reach = Mth.clamp(life / (horizonBeam ? 0.10F : (superBeam ? 0.13F : 0.15F)), 0.18F, 1.0F);
        float env = life < 0.16F ? (life / 0.16F) : (1.0F - (life - 0.16F) / 0.84F);
        env = Mth.clamp(env, 0.0F, 1.0F);
        float titanBoost = horizonBeam ? Mth.clamp(beam.power / 3.5F, 1.0F, 1.45F) : 1.0F;
        float widthMul = (horizonBeam ? (5.25F * titanBoost) : (superBeam ? 3.10F : (1.42F + 0.90F * beam.power))) * (0.42F + 0.86F * Mth.sqrt(env));

        Vec3 delta = beam.end.subtract(beam.start);
        double rawLen = delta.length();
        if (rawLen < 0.25) return;
        // 超级大蓄「涤空 · 无穷尽」视觉直穿渲染远裁面（最远 480 格），肉眼直击贯穿苍穹尽头的天灾洪流！
        double fullLen = horizonBeam ? Math.max(rawLen, 480.0) : rawLen;
        double curLen = fullLen * reach;
        float tipStart = horizonBeam ? 0.86F : (1.0F - (float) Math.min(0.42, widthMul * 7.5 / curLen));
        Vec3 fwd = delta.scale(1.0 / rawLen);
        Vec3 ref = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = ref.cross(fwd).normalize();
        Vec3 up = fwd.cross(side).normalize();

        pose.pushPose();
        pose.translate(beam.start.x - camPos.x, beam.start.y - camPos.y, beam.start.z - camPos.z);
        Matrix4f m = pose.last().pose();

        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        final int spikes = horizonBeam ? 36 : (superBeam ? 26 : 20);
        for (int i = 0; i < spikes; i++) {
            float a = (float) (2.0 * Math.PI * i / spikes + 0.21F * Mth.sin(i * 3.7F));
            Vec3 radial = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            Vec3 tan = side.scale(-Mth.sin(a)).add(up.scale(Mth.cos(a)));
            double spikeLen = (1.28 + 0.78 * (0.5 + 0.5 * Mth.sin(i * 2.9F))) * widthMul;
            double curl = (i % 2 == 0 ? 1.0 : -1.0) * 0.36 * spikeLen;

            Vec3 b0 = radial.scale(0.18).subtract(tan.scale(0.095 * env));
            Vec3 b1 = radial.scale(0.18).add(tan.scale(0.095 * env));
            Vec3 m0 = radial.scale(spikeLen * 0.52).add(tan.scale(curl * 0.42 - 0.052 * env)).add(fwd.scale(0.32 * spikeLen));
            Vec3 m1 = radial.scale(spikeLen * 0.52).add(tan.scale(curl * 0.42 + 0.052 * env)).add(fwd.scale(0.32 * spikeLen));
            Vec3 tip = radial.scale(spikeLen * 1.08).add(tan.scale(curl * 1.18)).add(fwd.scale(0.88 * spikeLen));
            emitDoubleSidedQuad(barkVc, m, b0, b1, m1, m0, 12, 5, 9, 255);
            emitDoubleSidedQuad(barkVc, m, m0, m1, tip, tip, 12, 5, 9, 255);

            Vec3 fBase = m0.add(m1).scale(0.5);
            Vec3 fDir = radial.scale(0.65).add(tan.scale(-curl / spikeLen * 1.1)).add(fwd.scale(0.55)).normalize();
            Vec3 fTip = fBase.add(fDir.scale(spikeLen * 0.48));
            Vec3 fOff = tan.scale(0.032 * env);
            emitDoubleSidedQuad(barkVc, m, fBase.subtract(fOff), fBase.add(fOff), fTip, fTip, 12, 5, 9, 255);
        }

        VertexConsumer sheetVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("beam_sakuga", TEX_BEAM_SHEET));
        final int planes = horizonBeam ? 14 : (superBeam ? 12 : 10);
        final int segs = horizonBeam ? 28 : (superBeam ? 22 : 18);
        for (int p = 0; p < planes; p++) {
            float planeAng = (float) (Math.PI * p / planes) + time * 0.035F * (p % 2 == 0 ? 1.0F : -1.0F);
            Vec3 axis = side.scale(Mth.cos(planeAng)).add(up.scale(Mth.sin(planeAng)));
            Vec3 perp = side.scale(-Mth.sin(planeAng)).add(up.scale(Mth.cos(planeAng)));
            float sheetScale = (p % 2 == 0 ? 1.06F : 0.88F) * widthMul;
            int al = (int) ((p % 2 == 0 ? 240 : 200) * env);

            for (int s = 0; s < segs; s++) {
                float u0 = s / (float) segs;
                float u1 = (s + 1) / (float) segs;
                float sway0 = 0.26F * widthMul * Mth.sin(u0 * 9.0F - time * 0.85F + p * 1.3F) * Mth.sin(u0 * (float) Math.PI);
                float sway1 = 0.26F * widthMul * Mth.sin(u1 * 9.0F - time * 0.85F + p * 1.3F) * Mth.sin(u1 * (float) Math.PI);
                float hw0 = (1.18F + 2.85F * Mth.sqrt(u0)) * sheetScale * beamTipProfile(u0, tipStart);
                float hw1 = (1.18F + 2.85F * Mth.sqrt(u1)) * sheetScale * beamTipProfile(u1, tipStart);

                Vec3 c0 = fwd.scale(curLen * u0).add(perp.scale(sway0));
                Vec3 c1 = fwd.scale(curLen * u1).add(perp.scale(sway1));
                float vFlip0 = (p % 2 == 0) ? 0.0F : 1.0F;
                float vFlip1 = (p % 2 == 0) ? 1.0F : 0.0F;

                emitQuadVec(sheetVc, m,
                        c0.subtract(axis.scale(hw0)), u0, vFlip0,
                        c0.add(axis.scale(hw0)), u0, vFlip1,
                        c1.add(axis.scale(hw1)), u1, vFlip1,
                        c1.subtract(axis.scale(hw1)), u1, vFlip0,
                        255, 255, 255, al);
            }
        }

        renderBeamVortices(buffer, m, fwd, side, up, curLen, widthMul, tipStart, life, env, time);

        // 全等级日炎均携水墨×炽白马赫激波环；「涤空 · 无穷尽」展开 9 道高达 44 格半径的遮天音爆环直冲天际！
        {
            VertexConsumer shockVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("super_beam_shock", TEX_SLASH_ARC));
            float[] ringTs = horizonBeam
                    ? new float[]{0.03F, 0.08F, 0.15F, 0.24F, 0.35F, 0.48F, 0.62F, 0.76F, 0.89F}
                    : (superBeam ? new float[]{0.08F, 0.24F, 0.44F, 0.66F} : new float[]{0.12F, 0.34F, 0.58F});
            for (int k = 0; k < ringTs.length; k++) {
                if (reach < ringTs[k]) continue;
                float hitAge = Mth.clamp((life - ringTs[k] * 0.10F) / 0.90F, 0.0F, 1.0F);
                float sFade = 1.0F - easeInQuad(hitAge);
                if (sFade <= 0.02F) continue;
                float exp = easeOutQuart(hitAge);
                float rMul = horizonBeam ? 2.15F : (superBeam ? 1.25F : 0.85F);
                float rOut = Mth.lerp(exp, (3.4F + k * 1.15F) * rMul, (11.5F + k * 3.8F) * rMul);
                float rIn = Math.max(1.4F, rOut - 1.85F * rMul);
                float sweep = 3.2F * rMul * (0.65F + 0.55F * exp);
                Vec3 center = fwd.scale(fullLen * ringTs[k] + hitAge * (horizonBeam ? 9.0F : 4.5F));
                int al = (int) (235 * sFade);
                for (int half = 0; half < 2; half++) {
                    float aStart = k * 1.1F + hitAge * 0.72F + half * (float) Math.PI;
                    float aSpan = (float) Math.toRadians(208.0);
                    final int rSegs = 20;
                    for (int s = 0; s < rSegs; s++) {
                        float u0 = s / (float) rSegs, u1 = (s + 1) / (float) rSegs;
                        float a0 = aStart + u0 * aSpan, a1 = aStart + u1 * aSpan;
                        Vec3 d0 = radialDir(side, up, a0), d1 = radialDir(side, up, a1);
                        emitQuadVec(shockVc, m,
                                center.add(fwd.scale(sweep * 0.35)).add(d0.scale(rIn)), u0, 0.08F,
                                center.add(fwd.scale(sweep * 0.35)).add(d1.scale(rIn)), u1, 0.08F,
                                center.subtract(fwd.scale(sweep * 0.65)).add(d1.scale(rOut)), u1, 0.92F,
                                center.subtract(fwd.scale(sweep * 0.65)).add(d0.scale(rOut)), u0, 0.92F,
                                255, 255, 255, al);
                    }
                }
            }
        }

        VertexConsumer inkRibbonVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("beam_ink_whips", TEX_BARK));
        final int whips = horizonBeam ? 7 : (superBeam ? 5 : 3);
        for (int k = 0; k < whips; k++) {
            float baseAng = (float) (2.0 * Math.PI * k / whips) + time * 0.35F;
            int rSegs = 14;
            for (int s = 0; s < rSegs; s++) {
                float t0 = s / (float) rSegs, t1 = (s + 1) / (float) rSegs;
                float d0 = t0 * 0.58F, d1 = t1 * 0.58F;
                float a0 = baseAng + t0 * 6.5F, a1 = baseAng + t1 * 6.5F;
                float r0 = (0.50F + 1.35F * t0) * widthMul;
                float r1 = (0.50F + 1.35F * t1) * widthMul;
                float hw = (0.15F * (1.0F - 0.78F * t0)) * widthMul;

                Vec3 p0 = fwd.scale(curLen * d0).add(side.scale(Mth.cos(a0) * r0)).add(up.scale(Mth.sin(a0) * r0));
                Vec3 p1 = fwd.scale(curLen * d1).add(side.scale(Mth.cos(a1) * r1)).add(up.scale(Mth.sin(a1) * r1));
                Vec3 perp0 = side.scale(-Mth.sin(a0)).add(up.scale(Mth.cos(a0))).scale(hw);
                Vec3 perp1 = side.scale(-Mth.sin(a1)).add(up.scale(Mth.cos(a1))).scale(hw);
                int al = (int) (235 * env * (1.0F - t0 * 0.85F));
                emitQuadVec(inkRibbonVc, m,
                        p0.subtract(perp0), 0, t0, p0.add(perp0), 1, t0,
                        p1.add(perp1), 1, t1, p1.subtract(perp1), 0, t1,
                        12, 4, 8, al);
            }
        }

        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("beam_ink_shards", TEX_INK_FLECK));
        Vec3 toCamMid = camPos.subtract(beam.start.lerp(beam.end, 0.35)).normalize();
        Vec3 ir = new Vec3(0, 1, 0).cross(toCamMid);
        ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
        Vec3 iu = toCamMid.cross(ir).normalize();
        for (int i = 0; i < 32; i++) {
            float prog = ((i * 0.137F) + life * 1.4F) % 1.0F;
            float ang = i * 2.39996F + prog * 2.5F;
            float rad = (0.55F + 2.15F * prog) * widthMul;
            Vec3 pos = fwd.scale(curLen * prog * 0.85).add(side.scale(Mth.cos(ang) * rad)).add(up.scale(Mth.sin(ang) * rad));
            float sz = (0.055F + 0.055F * (i % 3 == 0 ? 1.0F : 0.45F)) * widthMul * (1.0F - 0.55F * prog);
            int al = (int) (220 * env * Mth.sin(prog * (float) Math.PI));
            emitBillboardAt(inkVc, m, pos, ir, iu, sz * 1.5F, sz * 0.72F, 10, 4, 7, al);
        }

        renderBeamCore(buffer, m, fwd, side, up, curLen, widthMul, tipStart, env);
        pose.popPose();
    }

    private static float beamTipProfile(float u, float tipStart) {
        float remaining = Mth.clamp((1.0F - u) / (1.0F - tipStart), 0.0F, 1.0F);
        return remaining * (0.58F + 0.42F * remaining);
    }

    private static void renderBeamCore(MultiBufferSource buffer, Matrix4f m, Vec3 fwd, Vec3 side, Vec3 up,
                                       double length, float width, float tipStart, float env) {
        VertexConsumer core = buffer.getBuffer(BladeRenderTypes.additiveLayer("beam_white_gold_core", TEX_SOFT_GLOW));
        int glowAlpha = (int) (195.0F * env);
        int coreAlpha = (int) (245.0F * env);
        for (int plane = 0; plane < 3; plane++) {
            Vec3 across = radialDir(side, up, (float) (plane * Math.PI / 3.0));
            for (int s = 0; s < 18; s++) {
                float u0 = s / 18.0F;
                float u1 = (s + 1) / 18.0F;
                Vec3 c0 = fwd.scale(length * u0);
                Vec3 c1 = fwd.scale(length * u1);
                Vec3 w0 = across.scale(width * (0.30F + 0.32F * u0) * beamTipProfile(u0, tipStart));
                Vec3 w1 = across.scale(width * (0.30F + 0.32F * u1) * beamTipProfile(u1, tipStart));
                emitQuadVec(core, m,
                        c0.subtract(w0), 0.40F, 0.04F, c0.add(w0), 0.40F, 0.96F,
                        c1.add(w1), 0.60F, 0.96F, c1.subtract(w1), 0.60F, 0.04F,
                        255, 137, 28, glowAlpha);
                Vec3 inner0 = w0.scale(0.32);
                Vec3 inner1 = w1.scale(0.32);
                emitQuadVec(core, m,
                        c0.subtract(inner0), 0.40F, 0.11F, c0.add(inner0), 0.40F, 0.89F,
                        c1.add(inner1), 0.60F, 0.89F, c1.subtract(inner1), 0.60F, 0.11F,
                        255, 244, 183, coreAlpha);
            }
        }
    }

    private static void renderBeamVortices(MultiBufferSource buffer, Matrix4f m, Vec3 fwd, Vec3 side, Vec3 up,
                                           double length, float width, float tipStart, float life, float env,
                                           float time) {
        VertexConsumer vortex = buffer.getBuffer(BladeRenderTypes.translucentLayer("beam_ink_ember_vortex", TEX_SLASH_ARC));
        double axialSpan = Math.min(length * 0.20, width * 4.0);
        for (int i = 0; i < 2; i++) {
            float t = (i * 0.5F + life * 2.15F) % 1.0F;
            float along = Mth.lerp(t, 0.12F, 0.88F);
            float radius = (1.85F + 2.35F * Mth.sqrt(along)) * width * beamTipProfile(along, tipStart);
            double axialCenter = length * along;
            float phase = i * 2.7F - time * 0.21F;
            float turn = phase + along * 4.0F;
            float turnSpan = i == 0 ? 2.05F : 2.20F;
            int alpha = (int) (210.0F * env * Mth.sin(t * (float) Math.PI));
            Vec3 prevOuter = fwd.scale(axialCenter - axialSpan * 0.5)
                    .add(radialDir(side, up, turn).scale(radius * 0.94F));
            Vec3 prevInner = prevOuter;
            for (int j = 1; j <= 20; j++) {
                float u = j / 20.0F;
                float taper = Math.max(0.0F, Mth.sin(u * (float) Math.PI));
                float flick = taper * Mth.sin(u * 12.0F + phase);
                Vec3 dir = radialDir(side, up, turn + u * turnSpan + 0.10F * flick);
                Vec3 center = fwd.scale(axialCenter + axialSpan * (u - 0.5F + 0.10F * flick));
                float outerRadius = radius * (0.94F + 0.13F * u + 0.09F * flick);
                float strokeWidth = radius * taper * (0.39F - 0.24F * u)
                        * (1.0F + 0.18F * Mth.sin(u * 23.0F + phase));
                Vec3 outer = center.add(dir.scale(outerRadius));
                Vec3 inner = center.add(dir.scale(outerRadius - strokeWidth))
                        .subtract(fwd.scale(strokeWidth * 0.35F));
                emitQuadVec(vortex, m,
                        prevOuter, (j - 1) / 20.0F, 0.0F, outer, u, 0.0F,
                        inner, u, 1.0F, prevInner, (j - 1) / 20.0F, 1.0F,
                        255, 192, 117, alpha);
                prevOuter = outer;
                prevInner = inner;
            }
        }
    }


    // =========================================================================
    // 3. 国漫狂草水墨 × 炽白业火 3D 挥砍斩痕
    // =========================================================================
    private static void renderSlashArc(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                       SlashVfx slash, float partial) {
        float life = (slash.age + partial) / (float) slash.maxAge;
        if (life >= 1.0F) return;

        // 近身狂草挥刀主弧（前 55% 生命周期干脆爆发消散，保持挥砍手感极其凌厉！）
        float nearLife = Mth.clamp(life / 0.55F, 0.0F, 1.0F);
        float headProg = easeOutQuart(Mth.clamp(nearLife / 0.28F, 0.0F, 1.0F));
        float tailProg = nearLife < 0.22F ? 0.0F : easeInQuad((nearLife - 0.22F) / 0.78F);
        float nearFade = nearLife >= 1.0F ? 0.0F : (nearLife < 0.42F ? 1.0F : 1.0F - (nearLife - 0.42F) / 0.58F);
        float waveFade = life < 0.35F ? 1.0F : 1.0F - (life - 0.35F) / 0.65F;
        int alpha = (int) (248 * nearFade);

        Vec3 fwd = slash.look;
        Vec3 worldUp = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right0 = worldUp.cross(fwd).normalize();
        Vec3 up0 = fwd.cross(right0).normalize();

        float tiltRad = (float) Math.toRadians(slash.tiltDeg);
        float ct = Mth.cos(tiltRad), st = Mth.sin(tiltRad);
        Vec3 planeX = right0.scale(ct).add(up0.scale(st));
        Vec3 planeNormal = up0.scale(ct).subtract(right0.scale(st));

        boolean reverse = slash.tiltDeg > 0.0F;
        float arcFrom = reverse ? -64.0F : 64.0F;
        float arcTo = reverse ? 64.0F : -64.0F;
        float curStartDeg = Mth.lerp(tailProg, arcFrom, arcTo);
        float curEndDeg = Mth.lerp(headProg, arcFrom, arcTo);

        float rInner = 2.45F * slash.scale;
        float rOuter = 4.15F * slash.scale;

        pose.pushPose();
        pose.translate(slash.origin.x - camPos.x, slash.origin.y - camPos.y, slash.origin.z - camPos.z);
        Matrix4f m = pose.last().pose();

        if (alpha > 4) {
            VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.translucentLayer("slash_arc", TEX_SLASH_ARC));
            final int segs = 24;
            for (int i = 0; i < segs; i++) {
                float u0 = i / (float) segs;
                float u1 = (i + 1) / (float) segs;
                float a0 = (float) Math.toRadians(Mth.lerp(u0, curStartDeg, curEndDeg));
                float a1 = (float) Math.toRadians(Mth.lerp(u1, curStartDeg, curEndDeg));

                float s0 = Mth.sin(u0 * (float) Math.PI);
                float s1 = Mth.sin(u1 * (float) Math.PI);
                float rOut0 = rOuter * (0.88F + 0.14F * s0);
                float rOut1 = rOuter * (0.88F + 0.14F * s1);
                float rIn0 = Mth.lerp(s0, rOuter * 0.86F, rInner);
                float rIn1 = Mth.lerp(s1, rOuter * 0.86F, rInner);

                Vec3 d0 = fwd.scale(Mth.cos(a0)).add(planeX.scale(Mth.sin(a0)));
                Vec3 d1 = fwd.scale(Mth.cos(a1)).add(planeX.scale(Mth.sin(a1)));

                float arch0 = 0.28F * s0 * slash.scale;
                float arch1 = 0.28F * s1 * slash.scale;
                float band0 = 0.50F * s0 * slash.scale;
                float band1 = 0.50F * s1 * slash.scale;

                Vec3 pOut0 = d0.scale(rOut0).add(planeNormal.scale(arch0 + band0 * 0.72F));
                Vec3 pOut1 = d1.scale(rOut1).add(planeNormal.scale(arch1 + band1 * 0.72F));
                Vec3 pIn0 = d0.scale(rIn0).add(planeNormal.scale(arch0 - band0 * 0.85F));
                Vec3 pIn1 = d1.scale(rIn1).add(planeNormal.scale(arch1 - band1 * 0.85F));

                emitQuadVec(vc, m,
                        pOut0, u0, 0.0F,
                        pOut1, u1, 0.0F,
                        pIn1, u1, 1.0F,
                        pIn0, u0, 1.0F,
                        255, 255, 255, alpha);
            }

            VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("slash_ink_flecks", TEX_INK_FLECK));
            Vec3 toCam = camPos.subtract(slash.origin.add(fwd.scale(2.8))).normalize();
            Vec3 ir = new Vec3(0, 1, 0).cross(toCam);
            ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
            Vec3 iu = toCam.cross(ir).normalize();
            for (int i = 0; i < 18; i++) {
                float u = 0.14F + 0.78F * (i / 17.0F);
                float sU = Mth.sin(u * (float) Math.PI);
                float ang = (float) Math.toRadians(Mth.lerp(u, curStartDeg, curEndDeg));
                Vec3 dir = fwd.scale(Mth.cos(ang)).add(planeX.scale(Mth.sin(ang)));
                float jitterR = rOuter * (0.90F + 0.18F * (0.5F + 0.5F * Mth.sin(i * 4.3F))) + nearLife * 0.55F;
                float jitterN = 0.24F * sU + 0.26F * Mth.sin(i * 7.1F) * (0.45F + nearLife);
                Vec3 pos = dir.scale(jitterR).add(planeNormal.scale(jitterN));
                float sz = (0.030F + 0.028F * (i % 3 == 0 ? 1.0F : 0.45F)) * slash.scale * (1.0F - 0.45F * nearLife);
                emitBillboardAt(inkVc, m, pos, ir, iu, sz * 1.45F, sz * 0.72F, 10, 4, 7, (int) (235 * nearFade));
            }
        }

        // 奔涌 160~220 格裂山断界巨型弯月剑气洪波（主刀浪 + 追击黑墨副浪 + 炽白熔金斩锋！）
        renderSlashFront(buffer, m, fwd, planeX, planeNormal, slash.scale, life, waveFade);
        pose.popPose();
    }

    private static void renderSlashFront(MultiBufferSource buffer, Matrix4f m, Vec3 fwd, Vec3 across, Vec3 normal,
                                         float scale, float life, float fade) {
        if (fade <= 0.02F) return;
        float travel = easeOutCubic(life);
        float maxReach = Mth.clamp(125.0F * scale, 110.0F, 220.0F);
        float reach = Mth.lerp(travel, 6.5F, maxReach);
        float span = Mth.lerp(travel, 4.2F, 22.0F) * scale;
        float intensity = Mth.clamp(life / 0.10F, 0.0F, 1.0F) * fade;

        VertexConsumer ink = buffer.getBuffer(BladeRenderTypes.translucentLayer("slash_travel_front", TEX_SLASH_ARC));
        // 主裂地炽红黑墨巨弧
        emitSlashFront(ink, m, fwd, across, normal, reach, span, 2.85F * scale,
                255, 148, 108, (int) (250 * intensity));
        // 紧随其后的第二道狂草黑墨余震弧，拉出毁天灭地的纵深厚度！
        if (reach > 14.0F) {
            emitSlashFront(ink, m, fwd, across, normal, reach * 0.74F, span * 0.84F, 1.95F * scale,
                    48, 12, 16, (int) (210 * intensity));
        }
        // 锋利刺目的白金炽炎领锋
        VertexConsumer edge = buffer.getBuffer(BladeRenderTypes.additiveLayer("slash_travel_edge", TEX_SOFT_GLOW));
        emitSlashFront(edge, m, fwd, across, normal, reach + 0.14F, span * 0.95F, 0.34F * scale,
                255, 236, 172, (int) (232 * intensity));
    }

    private static void emitSlashFront(VertexConsumer consumer, Matrix4f m, Vec3 fwd, Vec3 across, Vec3 normal,
                                       float reach, float span, float width, int r, int g, int b, int alpha) {
        Vec3 bow = fwd.scale(span * 0.58F).add(normal.scale(span * 0.25F));
        Vec3 center = fwd.scale(reach).subtract(bow);
        Vec3 trail = fwd.scale(-1.2).add(normal.scale(-0.9)).scale(width);
        Vec3 outer0 = center.subtract(across.scale(span));
        Vec3 inner0 = outer0;
        for (int i = 1; i <= 24; i++) {
            float u = i / 24.0F;
            float arch = Mth.sin(u * (float) Math.PI);
            Vec3 outer1 = center.add(across.scale(span * (2.0F * u - 1.0F))).add(bow.scale(arch));
            Vec3 inner1 = outer1.add(trail.scale(arch));
            emitQuadVec(consumer, m,
                    outer0, (i - 1) / 24.0F, 0.0F, outer1, u, 0.0F,
                    inner1, u, 1.0F, inner0, (i - 1) / 24.0F, 1.0F, r, g, b, alpha);
            outer0 = outer1;
            inner0 = inner1;
        }
    }

    // =========================================================================
    // 4. 「因果律之罚」漫天惨白×冰青分形雷网穹顶（1:1 复刻参考图1~图2！）
    // =========================================================================
    private static void renderCausalLightning(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                              CausalLightningVfx bolt, float partial, float time) {
        float life = (bolt.age + partial) / (float) bolt.maxAge;
        if (life >= 1.0F) return;

        // 极速无声降临（前 8% 瞬间贯穿天地，随后森冷惨白余晖定格并渐渐消融）
        float strikeIn = easeOutQuart(Mth.clamp(life / 0.08F, 0.0F, 1.0F));
        float env = life < 0.28F ? 1.0F : 1.0F - easeInQuad((life - 0.28F) / 0.72F);
        env = Mth.clamp(env, 0.0F, 1.0F);
        float scaleMul = 0.90F + 0.28F * bolt.stage;
        float flicker = 0.88F + 0.12F * Mth.sin(time * 2.9F + bolt.stage * 3.1F);

        pose.pushPose();
        pose.translate(bolt.basePos.x - camPos.x, bolt.basePos.y - camPos.y, bolt.basePos.z - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 落点惨白冰青地面震爆辉光与碎裂圆盘
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("causal_base_glow", TEX_SOFT_GLOW));
        float baseR = (4.8F + 2.4F * strikeIn) * scaleMul;
        int baseA = (int) (215 * env * flicker);
        emitQuadVec(glowVc, m,
                new Vec3(-baseR, 0.08, -baseR), 0, 1,
                new Vec3(baseR, 0.08, -baseR), 1, 1,
                new Vec3(baseR, 0.08, baseR), 1, 0,
                new Vec3(-baseR, 0.08, baseR), 0, 0,
                215, 248, 255, baseA);
        emitQuadVec(glowVc, m,
                new Vec3(-baseR * 0.55F, 0.14, -baseR * 0.55F), 0, 1,
                new Vec3(baseR * 0.55F, 0.14, -baseR * 0.55F), 1, 1,
                new Vec3(baseR * 0.55F, 0.14, baseR * 0.55F), 1, 0,
                new Vec3(-baseR * 0.55F, 0.14, baseR * 0.55F), 0, 0,
                255, 255, 255, (int) (245 * env));

        // B. 中央贯天分形巨雷柱 + 16 扇向外呈放射喷泉状张开的惨白雷瀑片（参考图1放射穹顶构造！）
        VertexConsumer boltVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("causal_bolt_sheets", TEX_CAUSAL_LIGHTNING));
        float mainH = 44.0F * strikeIn * scaleMul;
        float mainHalfW = (2.8F + 0.7F * bolt.stage) * (0.65F + 0.35F * env);
        float sheetOpacity = 0.68F * env * flicker;
        int mainAlpha = (int) (162 * sheetOpacity);
        for (int p = 0; p < 5; p++) {
            float a = (float) (Math.PI * p / 5.0) + 0.12F * Mth.sin(time * 0.9F + p);
            Vec3 ax = new Vec3(Mth.cos(a), 0.0, Mth.sin(a));
            float vShift = (p * 0.17F + (bolt.age / 2) * 0.11F) % 1.0F;
            emitQuadVec(boltVc, m,
                    ax.scale(-mainHalfW), 0.0F, 1.0F + vShift,
                    ax.scale(mainHalfW), 1.0F, 1.0F + vShift,
                    ax.scale(mainHalfW * 1.55F).add(0, mainH, 0), 1.0F, vShift,
                    ax.scale(-mainHalfW * 1.55F).add(0, mainH, 0), 0.0F, vShift,
                    205, 244, 255, mainAlpha);
        }

        int fanCount = 16;
        for (int i = 0; i < fanCount; i++) {
            float az = (float) (2.0 * Math.PI * i / fanCount + 0.18F * Mth.sin(i * 3.7F));
            float tilt = 0.44F + 0.42F * (i % 3) * 0.5F;
            Vec3 radial = new Vec3(Mth.cos(az), 0.0, Mth.sin(az));
            Vec3 tan = new Vec3(-Mth.sin(az), 0.0, Mth.cos(az));
            Vec3 rayDir = radial.scale(Mth.sin(tilt)).add(0.0, Mth.cos(tilt), 0.0).normalize();
            double rayLen = (20.0 + 11.0 * (i % 3)) * strikeIn * scaleMul;
            float hw0 = 1.05F * scaleMul;
            float hw1 = 5.25F * scaleMul;
            Vec3 base = radial.scale(0.85 + (i % 2) * 0.55);
            Vec3 tip = base.add(rayDir.scale(rayLen));
            int fanA = (int) ((155 + (i % 2) * 42) * sheetOpacity);
            float uFlip0 = (i % 2 == 0) ? 0.0F : 1.0F;
            float uFlip1 = (i % 2 == 0) ? 1.0F : 0.0F;
            emitQuadVec(boltVc, m,
                    base.subtract(tan.scale(hw0)), uFlip0, 1.0F,
                    base.add(tan.scale(hw0)), uFlip1, 1.0F,
                    tip.add(tan.scale(hw1)), uFlip1, 0.0F,
                    tip.subtract(tan.scale(hw1)), uFlip0, 0.0F,
                    195, 240, 255, fanA);
        }

        // C. 18 道立体折线锯齿纯白内核电弧（近距离观看极具矢量漫画雷电锋锐感，参考图2！）
        VertexConsumer coreVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("causal_zigzag_core", TEX_SOFT_GLOW));
        Vec3 toCam = camPos.subtract(bolt.basePos.add(0, 4.0, 0));
        toCam = toCam.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : toCam.normalize();
        int stepSeed = (bolt.age / 2);
        for (int b = 0; b < 18; b++) {
            float az = (float) (2.0 * Math.PI * b / 18.0 + 0.25F * Mth.sin(b * 2.9F));
            float tilt = 0.22F + 0.58F * ((b * 0.37F) % 1.0F);
            Vec3 rDir = new Vec3(Mth.cos(az), 0.0, Mth.sin(az));
            Vec3 tDir = new Vec3(-Mth.sin(az), 0.0, Mth.cos(az));
            Vec3 dir = rDir.scale(Mth.sin(tilt)).add(0.0, Mth.cos(tilt), 0.0).normalize();
            double totalL = (12.0 + 16.0 * ((b * 0.43F) % 1.0F)) * strikeIn * scaleMul;
            int segs = 9;
            Vec3 prev = new Vec3(0, 0.25, 0);
            for (int s = 1; s <= segs; s++) {
                float frac = s / (float) segs;
                float j1 = Mth.sin(b * 13.7F + s * 5.3F + stepSeed * 2.1F) * 1.45F * frac * scaleMul;
                float j2 = Mth.cos(b * 9.1F + s * 7.7F - stepSeed * 1.7F) * 1.15F * frac * scaleMul;
                Vec3 next = dir.scale(totalL * frac).add(tDir.scale(j1)).add(rDir.scale(j2));
                Vec3 segDir = next.subtract(prev);
                Vec3 perp = segDir.cross(toCam);
                perp = perp.lengthSqr() < 1e-5 ? tDir : perp.normalize();
                float wCore = (0.14F + 0.08F * (1.0F - frac)) * scaleMul;
                float wHalo = wCore * 3.2F;
                emitQuadVec(coreVc, m,
                        prev.subtract(perp.scale(wHalo)), 0.1F, 0.1F,
                        prev.add(perp.scale(wHalo)), 0.9F, 0.1F,
                        next.add(perp.scale(wHalo)), 0.9F, 0.9F,
                        next.subtract(perp.scale(wHalo)), 0.1F, 0.9F,
                        145, 232, 255, (int) (170 * env));
                emitQuadVec(coreVc, m,
                        prev.subtract(perp.scale(wCore)), 0.25F, 0.25F,
                        prev.add(perp.scale(wCore)), 0.75F, 0.25F,
                        next.add(perp.scale(wCore)), 0.75F, 0.75F,
                        next.subtract(perp.scale(wCore)), 0.25F, 0.75F,
                        255, 255, 255, (int) (250 * env));
                prev = next;
            }
        }

        // D. 54 颗贴地崩飞的细小黑灰碎点（完全呼应参考图1底部的细碎黑灰粒！）
        VertexConsumer ashVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("causal_ash_specks", TEX_INK_FLECK));
        Vec3 ir = new Vec3(0, 1, 0).cross(toCam);
        ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
        Vec3 iu = toCam.cross(ir).normalize();
        for (int i = 0; i < 54; i++) {
            float ang = i * 2.39996F;
            float dist = (1.2F + 6.8F * easeOutQuart(life) * (0.4F + 0.6F * ((i * 0.31F) % 1.0F))) * scaleMul;
            float yOff = 0.25F + (2.6F + 4.4F * ((i * 0.57F) % 1.0F)) * easeOutCubic(life);
            Vec3 p = new Vec3(Mth.cos(ang) * dist, yOff, Mth.sin(ang) * dist);
            float sz = (0.045F + 0.045F * (i % 3 == 0 ? 1.0F : 0.45F)) * (1.0F - 0.35F * life);
            emitBillboardAt(ashVc, m, p, ir, iu, sz, sz, 14, 18, 24, (int) (225 * env));
        }

        pose.popPose();
    }

    // =========================================================================
    // 5. 「三界同观」周身橙黑水墨「万业蜃楼」风格破障立场！
    // =========================================================================
    private static void renderTriRealmAura(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                           Player player, float partial, float time, boolean firstPersonSelf) {
        double px = Mth.lerp(partial, player.xo, player.getX());
        double py = Mth.lerp(partial, player.yo, player.getY()) + (firstPersonSelf ? 0.12 : 0.75);
        double pz = Mth.lerp(partial, player.zo, player.getZ());

        pose.pushPose();
        pose.translate(px - camPos.x, py - camPos.y, pz - camPos.z);
        Matrix4f m = pose.last().pose();

        float rad = firstPersonSelf ? 3.55F : 2.75F;
        int ringAlpha = firstPersonSelf ? 168 : 238;
        float spin1 = (float) Math.toRadians(time * 2.1F);
        float spin2 = (float) Math.toRadians(-time * 1.65F);

        VertexConsumer auraVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("trirealm_aura_ring", TEX_TRIREALM_AURA));
        // 水平底环（第一人称仅呈现脚下外扩光环，绝不挡准心！）
        emitBillboardQuad(auraVc, m, new Vec3(1, 0, 0), new Vec3(0, 0, 1), rad, spin1, 255, 255, 255, ringAlpha);
        if (!firstPersonSelf) {
            int tiltedAlpha = (int) (ringAlpha * 0.62F);
            Vec3 tiltR1 = new Vec3(Mth.cos(0.54F), Mth.sin(0.54F), 0);
            Vec3 tiltU1 = new Vec3(-Mth.sin(0.54F) * 0.4F, Mth.cos(0.54F) * 0.4F, 0.92F).normalize();
            emitTiltedAuraRing(auraVc, m, tiltR1, tiltU1, rad * 0.94F, spin2, 230, 186, tiltedAlpha);
            Vec3 tiltR2 = new Vec3(Mth.cos(-0.54F), Mth.sin(-0.54F), 0);
            Vec3 tiltU2 = new Vec3(Mth.sin(0.54F) * 0.4F, Mth.cos(0.54F) * 0.4F, -0.92F).normalize();
            emitTiltedAuraRing(auraVc, m, tiltR2, tiltU2, rad * 0.88F, spin1 * 1.25F, 168, 122, tiltedAlpha);
        }

        // 第三人称渲染 16 枝绕立场边缘狂舞的立体漆黑水墨枯枝；第一人称只保留脚下环与微细星火，画面 100% 通透！
        if (!firstPersonSelf) {
            VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
            int branchCount = 16;
            for (int i = 0; i < branchCount; i++) {
                float a = (float) (2.0 * Math.PI * i / branchCount) + time * 0.032F * (i % 2 == 0 ? 1.0F : -1.0F);
                float elev = Mth.sin(i * 2.1F + time * 0.045F) * 0.95F;
                Vec3 rDir = new Vec3(Mth.cos(a), 0.0, Mth.sin(a));
                Vec3 tDir = new Vec3(-Mth.sin(a), 0.0, Mth.cos(a));
                Vec3 base = rDir.scale(rad * 0.72).add(0, elev, 0);
                double len = 0.92 + 0.36 * Mth.sin(i * 3.1F);
                double curl = (i % 2 == 0 ? 1 : -1) * 0.42 * len;
                Vec3 b0 = base.subtract(tDir.scale(0.055));
                Vec3 b1 = base.add(tDir.scale(0.055));
                Vec3 mid0 = base.add(rDir.scale(len * 0.55)).add(tDir.scale(curl * 0.55 - 0.03)).add(0, 0.22, 0);
                Vec3 mid1 = base.add(rDir.scale(len * 0.55)).add(tDir.scale(curl * 0.55 + 0.03)).add(0, 0.22, 0);
                Vec3 tip = base.add(rDir.scale(len)).add(tDir.scale(curl)).add(0, 0.55, 0);
                emitDoubleSidedQuad(barkVc, m, b0, b1, mid1, mid0, 10, 4, 7, 255);
                emitDoubleSidedQuad(barkVc, m, mid0, mid1, tip, tip, 10, 4, 7, 255);
            }
        }

        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("trirealm_aura_flecks", TEX_INK_FLECK));
        Vec3 toCam = camPos.subtract(px, py, pz);
        toCam = toCam.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : toCam.normalize();
        Vec3 ir = new Vec3(0, 1, 0).cross(toCam);
        ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
        Vec3 iu = toCam.cross(ir).normalize();
        for (int i = 0; i < 22; i++) {
            float lf = (time * 0.018F + i * 0.173F) % 1.0F;
            float ang = i * 2.39996F + time * 0.055F;
            float r = rad * (0.68F + 0.36F * lf);
            float yy = firstPersonSelf ? (lf * 1.1F - 0.35F) : ((lf - 0.5F) * 2.4F);
            Vec3 p = new Vec3(Mth.cos(ang) * r, yy, Mth.sin(ang) * r);
            float sz = 0.046F * (1.0F - 0.4F * lf);
            boolean orange = (i % 3 == 0);
            emitBillboardAt(inkVc, m, p, ir, iu, sz * 1.35F, sz * 0.8F,
                    orange ? 255 : 10, orange ? 132 : 4, orange ? 32 : 7,
                    (int) ((firstPersonSelf ? 165 : 225) * Mth.sin(lf * (float) Math.PI)));
        }

        pose.popPose();
    }

    private static void emitTiltedAuraRing(VertexConsumer vc, Matrix4f m, Vec3 right, Vec3 up,
                                          float radius, float spin, int green, int blue, int alpha) {
        // Keep the outer rim and compress the brushstroke toward it to open the center.
        float innerRadius = radius * 0.64F;
        float innerUv = 0.20F;
        float outerUv = 0.50F;
        int segments = 32;
        Vec3 previous = radialDir(right, up, spin);
        float prevCos = 1.0F;
        float prevSin = 0.0F;
        for (int i = 1; i <= segments; i++) {
            float angle = (float) (2.0 * Math.PI * i / segments);
            float cos = Mth.cos(angle);
            float sin = Mth.sin(angle);
            Vec3 next = radialDir(right, up, spin + angle);
            emitQuadVec(vc, m,
                    previous.scale(radius), 0.5F + outerUv * prevCos, 0.5F - outerUv * prevSin,
                    next.scale(radius), 0.5F + outerUv * cos, 0.5F - outerUv * sin,
                    next.scale(innerRadius), 0.5F + innerUv * cos, 0.5F - innerUv * sin,
                    previous.scale(innerRadius), 0.5F + innerUv * prevCos, 0.5F - innerUv * prevSin,
                    255, green, blue, alpha);
            previous = next;
            prevCos = cos;
            prevSin = sin;
        }
    }

    // =========================================================================
    // 6. 「溯往 · 斩过去」统一水墨黑×绯红×熔金 精准单点断时斩杀演出！
    // =========================================================================
    private static void renderTemporalSnap(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                           TemporalSnapVfx snap, float partial, float time) {
        float life = (snap.age + partial) / (float) snap.maxAge;
        if (life >= 1.0F) return;
        float env = life < 0.14F ? easeOutCubic(life / 0.14F) : 1.0F - easeInQuad((life - 0.14F) / 0.86F);
        float expand = easeOutQuart(life);

        pose.pushPose();
        pose.translate(snap.toPos.x - camPos.x, snap.toPos.y - camPos.y, snap.toPos.z - camPos.z);
        Matrix4f m = pose.last().pose();

        Vec3 toCam = camPos.subtract(snap.toPos);
        toCam = toCam.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : toCam.normalize();
        Vec3 camR = new Vec3(0, 1, 0).cross(toCam);
        camR = camR.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : camR.normalize();
        Vec3 camU = toCam.cross(camR).normalize();

        // A. 斩断点焦黑墨枝空间裂隙轰然绽开（100% 统一「万业蜃楼」墨火画风！）
        VertexConsumer riftVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_snap_rift", TEX_MIRAGE_RIFT));
        float riftR = 1.65F + 1.15F * expand;
        emitBillboardQuad(riftVc, m, camR, camU, riftR, -life * 1.6F, 255, 255, 255, (int) (240 * env));

        // 脚下焦黑墨印 + 熔金业火反转时间阵
        VertexConsumer darkRingVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_snap_dark_ring", TEX_TEMPORAL_RING));
        float rOuter = 1.15F + 2.85F * expand;
        emitBillboardQuad(darkRingVc, m, new Vec3(1, 0, 0), new Vec3(0, 0, 1), rOuter * 1.10F, -life * 2.2F, 12, 4, 7, (int) (215 * env));

        VertexConsumer ringVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("past_snap_ring", TEX_TEMPORAL_RING));
        emitBillboardQuad(ringVc, m, new Vec3(1, 0, 0), new Vec3(0, 0, 1), rOuter, life * 3.2F, 255, 118, 34, (int) (245 * env));

        // B. 精准干脆的 3D 炽白×熔金×黑墨边「断时一斩」新月弧（紧束于单个目标，不乱炸满屏！）
        VertexConsumer arcVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_snap_crescent", TEX_SLASH_ARC));
        Vec3 slashR = camR.scale(0.86).add(camU.scale(0.51)).normalize();
        Vec3 slashN = camU.scale(0.86).subtract(camR.scale(0.51)).normalize();
        float arcRad = (1.65F + 1.35F * expand);
        float band = 0.62F * (1.0F - 0.42F * life);
        int segs = 20;
        for (int s = 0; s < segs; s++) {
            float u0 = s / (float) segs;
            float u1 = (s + 1) / (float) segs;
            float a0 = (float) Math.toRadians(Mth.lerp(u0, -78.0F, 78.0F));
            float a1 = (float) Math.toRadians(Mth.lerp(u1, -78.0F, 78.0F));
            Vec3 d0 = toCam.scale(Mth.cos(a0)).add(slashR.scale(Mth.sin(a0)));
            Vec3 d1 = toCam.scale(Mth.cos(a1)).add(slashR.scale(Mth.sin(a1)));
            float s0 = Mth.sin(u0 * (float) Math.PI);
            float s1 = Mth.sin(u1 * (float) Math.PI);
            Vec3 out0 = d0.scale(arcRad).add(slashN.scale(band * s0));
            Vec3 out1 = d1.scale(arcRad).add(slashN.scale(band * s1));
            Vec3 in0 = d0.scale(arcRad - band * 1.35F * s0).subtract(slashN.scale(band * 0.45F * s0));
            Vec3 in1 = d1.scale(arcRad - band * 1.35F * s1).subtract(slashN.scale(band * 0.45F * s1));
            emitQuadVec(arcVc, m,
                    out0, u0, 0.0F, out1, u1, 0.0F, in1, u1, 1.0F, in0, u0, 1.0F,
                    255, 255, 255, (int) (248 * env));
        }

        // C. 极速炽橙金剑尖贯穿过去残影心口（精准点杀质感！）
        VertexConsumer tipVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_snap_mirage_tip", TEX_MIRAGE_TIP));
        Vec3 relFrom = snap.fromPos.subtract(snap.toPos);
        Vec3 fwd = relFrom.lengthSqr() > 0.1 ? relFrom.normalize().scale(-1.0) : camR;
        Vec3 sRef = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 sSide = sRef.cross(fwd).normalize();
        Vec3 sUp = fwd.cross(sSide).normalize();
        Vec3 sp0 = fwd.scale(-3.2);
        Vec3 sp1 = fwd.scale(3.8 * easeOutQuart(Math.min(1.0F, life * 3.8F)));
        float hw = (snap.isMirage ? 0.78F : 0.62F) * env;
        for (int p = 0; p < 4; p++) {
            float a = (float) (Math.PI * p / 4.0);
            Vec3 ax = sSide.scale(Mth.cos(a)).add(sUp.scale(Mth.sin(a)));
            emitQuadVec(tipVc, m,
                    sp0.subtract(ax.scale(hw)), 0, 0,
                    sp0.add(ax.scale(hw)), 0, 1,
                    sp1.add(ax.scale(hw * 0.55F)), 1, 1,
                    sp1.subtract(ax.scale(hw * 0.55F)), 1, 0,
                    255, 255, 255, (int) (245 * env));
        }

        // D. 绯红熔金折线因果回拉丝链（从现世/爆炸弹坑狠狠拽回被斩断的过去锚点！）
        if (relFrom.lengthSqr() > 0.16) {
            VertexConsumer boltVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("past_snap_tether", TEX_SOFT_GLOW));
            Vec3 dir = relFrom.normalize();
            Vec3 sideT = dir.cross(new Vec3(0, 1, 0));
            sideT = sideT.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : sideT.normalize();
            Vec3 upT = dir.cross(sideT).normalize();
            int zSegs = 10;
            Vec3 prev = relFrom;
            int seed = snap.age / 2;
            for (int s = 1; s <= zSegs; s++) {
                float frac = s / (float) zSegs;
                float envelope = Mth.sin(frac * (float) Math.PI);
                float j1 = Mth.sin(s * 7.3F + seed * 2.9F) * 0.36F * envelope;
                float j2 = Mth.cos(s * 5.7F - seed * 2.3F) * 0.30F * envelope;
                Vec3 next = relFrom.scale(1.0 - frac).add(sideT.scale(j1)).add(upT.scale(j2));
                Vec3 perp = next.subtract(prev).cross(toCam);
                perp = perp.lengthSqr() < 1e-5 ? upT : perp.normalize();
                float wHalo = 0.24F * env;
                float wCore = 0.085F * env;
                emitQuadVec(boltVc, m,
                        prev.subtract(perp.scale(wHalo)), 0.1F, 0.1F,
                        prev.add(perp.scale(wHalo)), 0.9F, 0.1F,
                        next.add(perp.scale(wHalo)), 0.9F, 0.9F,
                        next.subtract(perp.scale(wHalo)), 0.1F, 0.9F,
                        245, 76, 26, (int) (205 * env));
                emitQuadVec(boltVc, m,
                        prev.subtract(perp.scale(wCore)), 0.25F, 0.25F,
                        prev.add(perp.scale(wCore)), 0.75F, 0.25F,
                        next.add(perp.scale(wCore)), 0.75F, 0.75F,
                        next.subtract(perp.scale(wCore)), 0.25F, 0.75F,
                        255, 236, 172, (int) (248 * env));
                prev = next;
            }
        }

        // E. 32 颗爆裂飞散的漆黑墨刃与炽红熔金余烬
        VertexConsumer shardVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_snap_shards", TEX_INK_FLECK));
        for (int i = 0; i < 32; i++) {
            float ang = i * 2.39996F;
            float elev = ((i * 0.37F) % 1.0F) * 1.8F - 0.5F;
            float dist = (0.45F + 3.0F * expand) * (0.5F + 0.5F * ((i * 0.29F) % 1.0F));
            Vec3 p = new Vec3(Mth.cos(ang) * dist, elev * (0.85F + 1.25F * expand), Mth.sin(ang) * dist);
            float sz = (0.052F + 0.052F * (i % 3 == 0 ? 1.0F : 0.5F)) * (1.0F - 0.45F * life);
            boolean ink = (i % 2 == 0);
            emitBillboardAt(shardVc, m, p, camR, camU, sz * 1.65F, sz * 0.75F,
                    ink ? 10 : 255, ink ? 4 : 118, ink ? 7 : 30, (int) (235 * env));
        }

        pose.popPose();
    }

    /** 供「三界同观」下界/末地实时 3D 视口镜像同步绘制当前挥斩、日炎柱与蜃楼特效！ */
    public static void renderMirroredCombatVfx(PoseStack pose, MultiBufferSource.BufferSource buffer,
                                               Vec3 camPos, float partial, float time) {
        boolean any = false;
        for (MirageStrikeVfx ms : MIRAGES) {
            renderMirageDecapitation(pose, buffer, camPos, ms, partial, time);
            any = true;
        }
        for (BeamVfx beam : BEAMS) {
            renderSolarBeam(pose, buffer, camPos, beam, partial, time);
            any = true;
        }
        for (SlashVfx slash : SLASHES) {
            renderSlashArc(pose, buffer, camPos, slash, partial);
            any = true;
        }
        if (any) {
            buffer.endBatch();
        }
    }

    // ---- 绘制辅助 ----
    private static Vec3 radialDir(Vec3 right, Vec3 up, float angle) {
        return right.scale(Mth.cos(angle)).add(up.scale(Mth.sin(angle)));
    }

    private static void emitDoubleSidedQuad(VertexConsumer vc, Matrix4f m,
                                            Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                            int r, int g, int b, int a) {
        emitQuadVec(vc, m, p0, 0, 1, p1, 1, 1, p2, 1, 0, p3, 0, 0, r, g, b, a);
        emitQuadVec(vc, m, p1, 1, 1, p0, 0, 1, p3, 0, 0, p2, 1, 0, r, g, b, a);
    }

    private static void emitBillboardQuad(VertexConsumer vc, Matrix4f m, Vec3 right, Vec3 up,
                                          float r, float spinRad, int cr, int cg, int cb, int a) {
        if (a <= 0) return;
        float cs = Mth.cos(spinRad), sn = Mth.sin(spinRad);
        Vec3 rx = right.scale(cs).add(up.scale(sn)).scale(r);
        Vec3 uy = right.scale(-sn).add(up.scale(cs)).scale(r);
        emitQuadVec(vc, m,
                rx.scale(-1).subtract(uy), 0, 1,
                rx.subtract(uy), 1, 1,
                rx.add(uy), 1, 0,
                rx.scale(-1).add(uy), 0, 0,
                cr, cg, cb, a);
    }

    private static void emitBillboardAt(VertexConsumer vc, Matrix4f m, Vec3 center, Vec3 right, Vec3 up,
                                        float rxScale, float uyScale, int cr, int cg, int cb, int a) {
        if (a <= 0) return;
        Vec3 rx = right.scale(rxScale);
        Vec3 uy = up.scale(uyScale);
        emitQuadVec(vc, m,
                center.subtract(rx).subtract(uy), 0, 1,
                center.add(rx).subtract(uy), 1, 1,
                center.add(rx).add(uy), 1, 0,
                center.subtract(rx).add(uy), 0, 0,
                cr, cg, cb, a);
    }

    // =========================================================================
    // 9. 「巨刃解封 / 全威力·天日真形」冲天金红激波环与立柱日炎爆发
    // =========================================================================
    private static void renderPowerUnleash(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                           PowerUnleashVfx u, float partial, float time) {
        float life = (u.age + partial) / (float) u.maxAge;
        if (life >= 1.0F) return;
        boolean titan = u.stage >= 1.5F;
        float env = life < 0.14F ? (life / 0.14F) : (1.0F - (life - 0.14F) / 0.86F);
        env = Mth.clamp(env, 0.0F, 1.0F);
        float spread = easeOutQuart(life);

        pose.pushPose();
        pose.translate(u.origin.x - camPos.x, u.origin.y + 0.15 - camPos.y, u.origin.z - camPos.z);
        Matrix4f m = pose.last().pose();

        // 地面三重同心解封冲击波：先完整提交半透明外墨环，再提交加性炽红熔金内环（严禁交叉写两个 BufferSource 导致 Not building! 崩溃）
        float maxR = titan ? 36.0F : 16.0F;
        int ringCount = titan ? 3 : 2;
        VertexConsumer darkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("power_unleash_ink", TEX_TEMPORAL_RING));
        for (int ring = 0; ring < ringCount; ring++) {
            float rl = Mth.clamp((life - ring * 0.09F) / 0.86F, 0.0F, 1.0F);
            if (rl <= 0.0F || rl >= 1.0F) continue;
            float r = Mth.lerp(easeOutCubic(rl), 2.5F, maxR * (1.0F - ring * 0.16F));
            float a = (1.0F - rl) * (1.0F - rl);
            float yOff = 0.08F + ring * 0.45F + rl * (titan ? 2.4F : 1.0F);
            emitQuadVec(darkVc, m,
                    new Vec3(-r * 1.08, yOff - 0.04, -r * 1.08), 0, 0,
                    new Vec3(r * 1.08, yOff - 0.04, -r * 1.08), 1, 0,
                    new Vec3(r * 1.08, yOff - 0.04, r * 1.08), 1, 1,
                    new Vec3(-r * 1.08, yOff - 0.04, r * 1.08), 0, 1,
                    14, 4, 8, (int) (185 * a));
        }
        VertexConsumer addVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("power_unleash_fire", TEX_TEMPORAL_RING));
        for (int ring = 0; ring < ringCount; ring++) {
            float rl = Mth.clamp((life - ring * 0.09F) / 0.86F, 0.0F, 1.0F);
            if (rl <= 0.0F || rl >= 1.0F) continue;
            float r = Mth.lerp(easeOutCubic(rl), 2.5F, maxR * (1.0F - ring * 0.16F));
            float a = (1.0F - rl) * (1.0F - rl);
            float yOff = 0.08F + ring * 0.45F + rl * (titan ? 2.4F : 1.0F);
            emitQuadVec(addVc, m,
                    new Vec3(-r, yOff, -r), 0, 0,
                    new Vec3(r, yOff, -r), 1, 0,
                    new Vec3(r, yOff, r), 1, 1,
                    new Vec3(-r, yOff, r), 0, 1,
                    255, ring == 0 ? 185 : 96, ring == 0 ? 78 : 24, (int) (235 * a));
        }

        // 冲天金红光柱（半透柔光，衬托 36 格通天巨剑剪影而不遮挡持剑人本体）
        Vec3 toCam = new Vec3(camPos.x - u.origin.x, 0.0, camPos.z - u.origin.z);
        Vec3 right = toCam.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : new Vec3(-toCam.z, 0.0, toCam.x).normalize();
        float pillarH = (titan ? 36.0F : 16.0F) * (0.45F + 0.55F * spread);
        float pillarW = (titan ? 2.6F : 1.5F) * (1.10F - 0.55F * life) * env;
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("power_unleash_pillar", TEX_SOFT_GLOW));
        emitQuadVec(glowVc, m,
                right.scale(-pillarW), 0, 1,
                right.scale(pillarW), 1, 1,
                right.scale(pillarW * 1.25).add(0, pillarH, 0), 1, 0,
                right.scale(-pillarW * 1.25).add(0, pillarH, 0), 0, 0,
                255, 138, 42, (int) (115 * env));
        emitQuadVec(glowVc, m,
                right.scale(-pillarW * 0.35), 0, 1,
                right.scale(pillarW * 0.35), 1, 1,
                right.scale(pillarW * 0.45).add(0, pillarH * 0.88, 0), 1, 0,
                right.scale(-pillarW * 0.45).add(0, pillarH * 0.88, 0), 0, 0,
                255, 240, 192, (int) (125 * env));

        // 飞溅黑墨星屑
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("power_unleash_flecks", TEX_INK_FLECK));
        Vec3 up = new Vec3(0, 1, 0);
        int flecks = titan ? 26 : 14;
        for (int i = 0; i < flecks; i++) {
            float ang = i * 2.39996F + time * 0.04F;
            float dist = Mth.lerp(spread, 1.5F, (titan ? 18.0F : 8.5F) * (0.55F + 0.45F * ((i * 37) % 10) / 10.0F));
            float h = 0.6F + spread * (titan ? 16.0F : 7.0F) * (0.35F + 0.65F * ((i * 19) % 10) / 10.0F);
            Vec3 pos = new Vec3(Math.cos(ang) * dist, h, Math.sin(ang) * dist);
            float sz = (titan ? 0.52F : 0.28F) * (1.0F - 0.55F * life);
            emitBillboardAt(inkVc, m, pos, right, up, sz * 1.4F, sz * 0.72F, 12, 4, 8, (int) (215 * env));
        }

        pose.popPose();
    }

    private static void emitQuadVec(VertexConsumer vc, Matrix4f m,
                                    Vec3 p0, float u0, float v0,
                                    Vec3 p1, float u1, float v1,
                                    Vec3 p2, float u2, float v2,
                                    Vec3 p3, float u3, float v3,
                                    int r, int g, int b, int a) {
        vc.addVertex(m, (float) p0.x, (float) p0.y, (float) p0.z).setColor(r, g, b, a).setUv(u0, v0).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        vc.addVertex(m, (float) p1.x, (float) p1.y, (float) p1.z).setColor(r, g, b, a).setUv(u1, v1).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        vc.addVertex(m, (float) p2.x, (float) p2.y, (float) p2.z).setColor(r, g, b, a).setUv(u2, v2).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        vc.addVertex(m, (float) p3.x, (float) p3.y, (float) p3.z).setColor(r, g, b, a).setUv(u3, v3).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158F;
        float c3 = c1 + 1.0F;
        float x = t - 1.0F;
        return 1.0F + c3 * x * x * x + c1 * x * x;
    }

    private static float easeOutCubic(float t) {
        float x = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - x * x * x;
    }

    private static float easeOutQuart(float t) {
        float x = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - x * x * x * x;
    }

    private static float easeInQuad(float t) {
        float x = Mth.clamp(t, 0.0F, 1.0F);
        return x * x;
    }
}
