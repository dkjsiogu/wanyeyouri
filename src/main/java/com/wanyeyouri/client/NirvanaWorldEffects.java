package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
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

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private static final class SlashVfx {
        final Vec3 origin, look;
        final float tiltDeg, scale;
        int age;
        final int maxAge = 7;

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

        DomainVfx(int duration) {
            this.remainingTicks = duration;
            this.totalTicks = Math.max(20, duration);
        }
    }

    private static final List<SlashVfx> SLASHES = new ArrayList<>();
    private static final List<BeamVfx> BEAMS = new ArrayList<>();
    private static final List<MirageStrikeVfx> MIRAGES = new ArrayList<>();
    private static final Map<Integer, DomainVfx> DOMAINS = new ConcurrentHashMap<>();

    private NirvanaWorldEffects() {
    }

    /** 接收服务端网络特效包，并同步触发对应实体的人物全身武打动作！ */
    public static void onPayload(NirvanaEffectPayload p) {
        Minecraft mc = Minecraft.getInstance();
        float now = mc.level != null ? mc.level.getGameTime() : 0.0F;
        switch (p.effectType()) {
            case NirvanaEffectPayload.TYPE_SLASH -> {
                SLASHES.add(new SlashVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), p.param2()));
                int act = p.param1() > 5.0F ? PlayerBladeAnimator.ACT_SLASH_1
                        : (p.param1() < -55.0F ? PlayerBladeAnimator.ACT_SLASH_2 : PlayerBladeAnimator.ACT_SLASH_0);
                PlayerBladeAnimator.triggerAction(p.entityId(), act, now, 10.5F);
            }
            case NirvanaEffectPayload.TYPE_SOLAR_BEAM -> {
                BEAMS.add(new BeamVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), (int) p.param2()));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_BEAM_FIRE, now, 13.0F);
            }
            case NirvanaEffectPayload.TYPE_GREAT_SUN -> {
                DOMAINS.put(p.entityId(), new DomainVfx((int) p.param1()));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_GREAT_SUN, now, 16.0F);
            }
            case NirvanaEffectPayload.TYPE_MIRAGE_DECAPITATION -> {
                MIRAGES.add(new MirageStrikeVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), (int) p.param2()));
                PlayerBladeAnimator.triggerAction(p.entityId(), PlayerBladeAnimator.ACT_MIRAGE_THRUST, now, 11.0F);
            }
            default -> {}
        }
    }

    public static void clearAll() {
        SLASHES.clear();
        BEAMS.clear();
        MIRAGES.clear();
        DOMAINS.clear();
        PlayerBladeAnimator.clearAll();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clearAll();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        SLASHES.removeIf(s -> ++s.age > s.maxAge);
        BEAMS.removeIf(b -> ++b.age > b.maxAge);
        MIRAGES.removeIf(ms -> ++ms.age > ms.maxAge);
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
        if (mc.level == null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

        boolean drewAny = false;

        // 1. 实时 3D「万业蜃楼」索敌锁定阵（焦黑墨枝裂隙 + 蓄势极速炽橙剑尖！）
        if (mc.player != null && NirvanaTargeter.getLockedTarget() != null && NirvanaTargeter.getLockProgress() > 0.02F) {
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
                domainScale = Math.min(fadeIn, fadeOut);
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

        double cx = px + backX * 2.25;
        double cy = py + 3.20 + 0.12 * Mth.sin(time * 0.07F);
        double cz = pz + backZ * 2.25;

        Vec3 toCam = camPos.subtract(cx, cy, cz);
        toCam = toCam.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : toCam.normalize();
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = worldUp.cross(toCam);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = toCam.cross(right).normalize();

        float maxRadius = isDomain ? 4.10F : 3.00F;
        float radius = maxRadius * (0.35F + 0.65F * easeOutBack(Mth.clamp(intensity, 0.0F, 1.0F)))
                * (intensity > 1.0F ? (1.0F + 0.42F * (intensity - 1.0F)) : 1.0F);
        float spinRad = (float) Math.toRadians(time * (intensity > 1.0F ? 3.2F : (isDomain ? 0.65F : 2.0F)));
        float alphaClamp = Mth.clamp(intensity, 0.0F, 1.0F);

        pose.pushPose();
        pose.translate(cx - camPos.x, cy - camPos.y, cz - camPos.z);
        Matrix4f m = pose.last().pose();

        VertexConsumer backVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_back", TEX_SOFT_GLOW));
        emitBillboardQuad(backVc, m, right, up, radius * 0.92F, 0.0F, 148, 8, 16, (int) (126 * alphaClamp));

        VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_disc", TEX_GREAT_SUN));
        emitBillboardQuad(sunVc, m, right, up, radius, spinRad, 255, 255, 255, (int) (248 * alphaClamp));

        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_ink", TEX_INK_FLECK));
        final int flecks = 22;
        for (int i = 0; i < flecks; i++) {
            float life = (time * (0.010F + 0.006F * (i % 3)) + i * 0.193F) % 1.0F;
            float ang = i * 2.39996F + spinRad * 0.4F + 0.3F * Mth.sin(life * 4.0F + i);
            float rr = radius * (0.56F + 0.46F * life);
            Vec3 pos = radialDir(right, up, ang).scale(rr).add(toCam.scale(0.06));
            float sz = radius * (0.014F + 0.013F * (0.5F + 0.5F * Mth.sin(i * 4.7F))) * (1.0F - 0.5F * life);
            int al = (int) (210 * alphaClamp * Mth.sin(life * (float) Math.PI));
            emitBillboardAt(inkVc, m, pos, right, up, sz, sz * 1.15F, 10, 4, 7, al);
        }

        pose.popPose();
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
        float reach = Mth.clamp(life / (horizonBeam ? 0.12F : (superBeam ? 0.14F : 0.16F)), 0.18F, 1.0F);
        float env = life < 0.18F ? (life / 0.18F) : (1.0F - (life - 0.18F) / 0.82F);
        env = Mth.clamp(env, 0.0F, 1.0F);
        float widthMul = (horizonBeam ? 3.85F : (superBeam ? 2.55F : (1.10F + 0.72F * beam.power))) * (0.40F + 0.85F * Mth.sqrt(env));

        Vec3 delta = beam.end.subtract(beam.start);
        double fullLen = delta.length();
        if (fullLen < 0.25) return;
        double curLen = fullLen * reach;
        Vec3 fwd = delta.scale(1.0 / fullLen);
        Vec3 ref = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = ref.cross(fwd).normalize();
        Vec3 up = fwd.cross(side).normalize();

        pose.pushPose();
        pose.translate(beam.start.x - camPos.x, beam.start.y - camPos.y, beam.start.z - camPos.z);
        Matrix4f m = pose.last().pose();

        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        final int spikes = horizonBeam ? 26 : (superBeam ? 22 : 16);
        for (int i = 0; i < spikes; i++) {
            float a = (float) (2.0 * Math.PI * i / spikes + 0.21F * Mth.sin(i * 3.7F));
            Vec3 radial = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            Vec3 tan = side.scale(-Mth.sin(a)).add(up.scale(Mth.cos(a)));
            double spikeLen = (1.20 + 0.68 * (0.5 + 0.5 * Mth.sin(i * 2.9F))) * widthMul;
            double curl = (i % 2 == 0 ? 1.0 : -1.0) * 0.34 * spikeLen;

            Vec3 b0 = radial.scale(0.18).subtract(tan.scale(0.085 * env));
            Vec3 b1 = radial.scale(0.18).add(tan.scale(0.085 * env));
            Vec3 m0 = radial.scale(spikeLen * 0.52).add(tan.scale(curl * 0.42 - 0.048 * env)).add(fwd.scale(0.32 * spikeLen));
            Vec3 m1 = radial.scale(spikeLen * 0.52).add(tan.scale(curl * 0.42 + 0.048 * env)).add(fwd.scale(0.32 * spikeLen));
            Vec3 tip = radial.scale(spikeLen * 1.04).add(tan.scale(curl * 1.15)).add(fwd.scale(0.85 * spikeLen));
            emitDoubleSidedQuad(barkVc, m, b0, b1, m1, m0, 12, 5, 9, 255);
            emitDoubleSidedQuad(barkVc, m, m0, m1, tip, tip, 12, 5, 9, 255);

            Vec3 fBase = m0.add(m1).scale(0.5);
            Vec3 fDir = radial.scale(0.65).add(tan.scale(-curl / spikeLen * 1.1)).add(fwd.scale(0.55)).normalize();
            Vec3 fTip = fBase.add(fDir.scale(spikeLen * 0.45));
            Vec3 fOff = tan.scale(0.028 * env);
            emitDoubleSidedQuad(barkVc, m, fBase.subtract(fOff), fBase.add(fOff), fTip, fTip, 12, 5, 9, 255);
        }

        VertexConsumer sheetVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("beam_sakuga", TEX_BEAM_SHEET));
        final int planes = horizonBeam ? 12 : (superBeam ? 10 : 8);
        final int segs = horizonBeam ? 24 : (superBeam ? 20 : 16);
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
                float hw0 = (1.18F + 2.85F * Mth.sqrt(u0)) * sheetScale;
                float hw1 = (1.18F + 2.85F * Mth.sqrt(u1)) * sheetScale;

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

        // 超级大蓄专属：多道沿遮天洪流奔向天际的巨型水墨×炽白马赫激波环！
        if (superBeam) {
            VertexConsumer shockVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("super_beam_shock", TEX_SLASH_ARC));
            float[] ringTs = horizonBeam
                    ? new float[]{0.06F, 0.16F, 0.30F, 0.48F, 0.68F}
                    : new float[]{0.10F, 0.28F, 0.50F};
            for (int k = 0; k < ringTs.length; k++) {
                if (reach < ringTs[k]) continue;
                float hitAge = Mth.clamp((life - ringTs[k] * 0.12F) / 0.88F, 0.0F, 1.0F);
                float sFade = 1.0F - easeInQuad(hitAge);
                if (sFade <= 0.02F) continue;
                float exp = easeOutQuart(hitAge);
                float rMul = horizonBeam ? 1.55F : 1.0F;
                float rOut = Mth.lerp(exp, (3.2F + k * 1.4F) * rMul, (10.5F + k * 4.2F) * rMul);
                float rIn = Math.max(1.2F, rOut - 1.55F * rMul);
                float sweep = 2.8F * rMul * (0.6F + 0.5F * exp);
                Vec3 center = fwd.scale(fullLen * ringTs[k] + hitAge * 4.0F);
                int al = (int) (225 * sFade);
                for (int half = 0; half < 2; half++) {
                    float aStart = k * 1.2F + hitAge * 0.65F + half * (float) Math.PI;
                    float aSpan = (float) Math.toRadians(205.0);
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

        pose.popPose();
    }

    // =========================================================================
    // 3. 国漫狂草水墨 × 炽白业火 3D 挥砍斩痕
    // =========================================================================
    private static void renderSlashArc(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                       SlashVfx slash, float partial) {
        float life = (slash.age + partial) / (float) slash.maxAge;
        if (life >= 1.0F) return;

        float headProg = easeOutQuart(Mth.clamp(life / 0.28F, 0.0F, 1.0F));
        float tailProg = life < 0.22F ? 0.0F : easeInQuad((life - 0.22F) / 0.78F);
        float fade = life < 0.42F ? 1.0F : 1.0F - (life - 0.42F) / 0.58F;
        int alpha = (int) (248 * fade);
        if (alpha <= 4 || headProg - tailProg < 0.04F) return;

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

        float rInner = 2.35F * slash.scale;
        float rOuter = 3.75F * slash.scale;

        pose.pushPose();
        pose.translate(slash.origin.x - camPos.x, slash.origin.y - camPos.y, slash.origin.z - camPos.z);
        Matrix4f m = pose.last().pose();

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

            float arch0 = 0.26F * s0 * slash.scale;
            float arch1 = 0.26F * s1 * slash.scale;
            float band0 = 0.46F * s0 * slash.scale;
            float band1 = 0.46F * s1 * slash.scale;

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
        for (int i = 0; i < 14; i++) {
            float u = 0.14F + 0.78F * (i / 13.0F);
            float sU = Mth.sin(u * (float) Math.PI);
            float ang = (float) Math.toRadians(Mth.lerp(u, curStartDeg, curEndDeg));
            Vec3 dir = fwd.scale(Mth.cos(ang)).add(planeX.scale(Mth.sin(ang)));
            float jitterR = rOuter * (0.90F + 0.18F * (0.5F + 0.5F * Mth.sin(i * 4.3F))) + life * 0.45F;
            float jitterN = 0.24F * sU + 0.26F * Mth.sin(i * 7.1F) * (0.45F + life);
            Vec3 pos = dir.scale(jitterR).add(planeNormal.scale(jitterN));
            float sz = (0.026F + 0.026F * (i % 3 == 0 ? 1.0F : 0.45F)) * slash.scale * (1.0F - 0.45F * life);
            emitBillboardAt(inkVc, m, pos, ir, iu, sz * 1.45F, sz * 0.72F, 10, 4, 7, (int) (230 * fade));
        }

        pose.popPose();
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
