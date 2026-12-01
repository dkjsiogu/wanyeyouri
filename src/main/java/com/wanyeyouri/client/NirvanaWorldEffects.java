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
 * 「万业有日涅槃无枝」世界空间 3D 战斗与漫画演出渲染引擎。
 *
 * <ul>
 *   <li><b>背后巨大【大日】</b>：蓄力与「此【日】」领域期间在持刃者身后展开血红苍白雷枝巨日（图1/图5）；</li>
 *   <li><b>涅槃日炎柱</b>：长达 22 格的 3D 炽白核心 + 螺旋赤金焰带 + 焦黑墨枝爆裂环（图4）；</li>
 *   <li><b>3D 挥砍月牙炽焰斩痕</b>：每次挥砍扫出凌厉弯曲的赤金白热月牙弧光。</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaWorldEffects {
    private static final ResourceLocation TEX_GREAT_SUN = tex("great_sun_sky.png");
    private static final ResourceLocation TEX_SOFT_GLOW = tex("soft_glow.png");
    private static final ResourceLocation TEX_FLAME_WISP = tex("flame_wisp.png");
    private static final ResourceLocation TEX_SLASH_ARC = tex("slash_arc.png");
    private static final ResourceLocation TEX_BARK = tex("charred_bark.png");

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private static final class SlashVfx {
        final Vec3 origin, look;
        final float tiltDeg, scale;
        int age;
        final int maxAge = 8;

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
            this.maxAge = Math.max(8, maxAge);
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
    private static final Map<Integer, DomainVfx> DOMAINS = new ConcurrentHashMap<>();

    private NirvanaWorldEffects() {
    }

    /** 接收服务端网络特效包（也可由审图场景直接调用展示）。 */
    public static void onPayload(NirvanaEffectPayload p) {
        switch (p.effectType()) {
            case NirvanaEffectPayload.TYPE_SLASH ->
                    SLASHES.add(new SlashVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), p.param2()));
            case NirvanaEffectPayload.TYPE_SOLAR_BEAM ->
                    BEAMS.add(new BeamVfx(new Vec3(p.sx(), p.sy(), p.sz()), new Vec3(p.ex(), p.ey(), p.ez()), p.param1(), (int) p.param2()));
            case NirvanaEffectPayload.TYPE_GREAT_SUN ->
                    DOMAINS.put(p.entityId(), new DomainVfx((int) p.param1()));
            default -> {}
        }
    }

    /** 清理全部活跃世界特效（切换世界/重置场景时调用）。 */
    public static void clearAll() {
        SLASHES.clear();
        BEAMS.clear();
        DOMAINS.clear();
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

        // 1. 渲染所有正在蓄力或激活「此【日】」领域玩家身后的巨大血红苍白螺旋【大日】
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
            if (player.isUsingItem() && player.getUseItem().is(WanYeItems.blade())) {
                float used = player.getTicksUsingItem() + partial;
                chargeScale = Mth.clamp(used / (float) NirvanaBladeItem.FULL_CHARGE_TICKS, 0.0F, 1.0F);
            }
            float active = Math.max(domainScale, chargeScale * 0.85F);
            if (active > 0.01F) {
                renderGreatSunBehindPlayer(pose, buffer, camPos, player, partial, time, active, domainScale > 0.01F);
                drewAny = true;
            }
        }

        // 2. 渲染 3D「涅槃日炎柱」
        for (BeamVfx beam : BEAMS) {
            renderSolarBeam(pose, buffer, camPos, beam, partial, time);
            drewAny = true;
        }

        // 3. 渲染 3D 挥砍月牙炽焰斩痕
        for (SlashVfx slash : SLASHES) {
            renderSlashArc(pose, buffer, camPos, slash, partial);
            drewAny = true;
        }

        if (drewAny) {
            buffer.endBatch();
        }
    }

    // =========================================================================
    // 1. 万业背后浮现的巨大血红苍白雷枝螺旋【大日】（图1/图5标志性演出！）
    // =========================================================================
    private static void renderGreatSunBehindPlayer(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                                   Player player, float partial, float time,
                                                   float intensity, boolean isDomain) {
        double px = Mth.lerp(partial, player.xo, player.getX());
        double py = Mth.lerp(partial, player.yo, player.getY());
        double pz = Mth.lerp(partial, player.zo, player.getZ());

        float bodyYawRad = (float) Math.toRadians(Mth.lerp(partial, player.yBodyRotO, player.yBodyRot));
        // 玩家背后方向（+Z 是 yaw=0 时前方，所以背后是 (+sin, 0, -cos)）
        double backX = Mth.sin(bodyYawRad);
        double backZ = -Mth.cos(bodyYawRad);

        double cx = px + backX * 1.95;
        double cy = py + 2.85 + 0.14 * Mth.sin(time * 0.08F);
        double cz = pz + backZ * 1.95;

        // 始终温和朝向摄像机，确保 360° 都看到震撼圆日！
        Vec3 toCam = camPos.subtract(cx, cy, cz);
        if (toCam.lengthSqr() < 1e-4) {
            toCam = new Vec3(0, 0, 1);
        } else {
            toCam = toCam.normalize();
        }
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = worldUp.cross(toCam);
        if (right.lengthSqr() < 1e-4) {
            right = new Vec3(1, 0, 0);
        } else {
            right = right.normalize();
        }
        Vec3 up = toCam.cross(right).normalize();

        float maxRadius = isDomain ? 2.95F : 2.35F;
        float radius = maxRadius * (0.35F + 0.65F * easeOutBack(intensity));
        float spinRad = (float) Math.toRadians(time * (isDomain ? 0.85F : 2.6F));

        pose.pushPose();
        pose.translate(cx - camPos.x, cy - camPos.y, cz - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 底层深血红/洋红天穹染晕（Translucent 深红底 + Additive 炽橙火晕，色气更浓！）
        VertexConsumer backVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_back", TEX_SOFT_GLOW));
        emitBillboardQuad(backVc, m, right, up, radius * 1.48F, 0.0F, 196, 8, 22, (int) (155 * intensity));
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("great_sun_glow", TEX_SOFT_GLOW));
        emitBillboardQuad(glowVc, m, right, up, radius * 1.62F, 0.0F, 228, 12, 34, (int) (165 * intensity));
        emitBillboardQuad(glowVc, m, right, up, radius * 1.12F, 0.0F, 255, 108, 22, (int) (120 * intensity));

        // B. 核心旋转血红苍白雷枝大日（Translucent）
        VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_disc", TEX_GREAT_SUN));
        emitBillboardQuad(sunVc, m, right, up, radius, spinRad, 255, 255, 255, (int) (248 * intensity));

        // C. 外圈 12 道苍白金黄放射日冕光丝（Additive）
        VertexConsumer rayVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("great_sun_rays", TEX_FLAME_WISP));
        final int rays = 12;
        for (int i = 0; i < rays; i++) {
            float a = (float) (2.0 * Math.PI * i / rays) - spinRad * 0.45F;
            float ca = Mth.cos(a), sa = Mth.sin(a);
            Vec3 dir = right.scale(ca).add(up.scale(sa));
            Vec3 perp = right.scale(-sa).add(up.scale(ca));
            float r0 = radius * 0.58F;
            float r1 = radius * (1.28F + 0.22F * Mth.sin(time * 0.15F + i * 1.7F));
            float hw = radius * 0.14F;
            int al = (int) ((78 + 32 * Mth.sin(time * 0.2F + i)) * intensity);
            emitQuadVec(rayVc, m,
                    dir.scale(r0).subtract(perp.scale(hw)), 0, 1,
                    dir.scale(r0).add(perp.scale(hw)), 1, 1,
                    dir.scale(r1).add(perp.scale(hw * 0.35F)), 1, 0,
                    dir.scale(r1).subtract(perp.scale(hw * 0.35F)), 0, 0,
                    255, 236, 178, al);
        }

        pose.popPose();
    }

    // =========================================================================
    // 2. 贯穿天际的 3D「涅槃日炎柱」（还原图4！）
    // =========================================================================
    private static void renderSolarBeam(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                        BeamVfx beam, float partial, float time) {
        float life = (beam.age + partial) / (float) beam.maxAge;
        if (life >= 1.0F) return;

        // 前 18% 迅猛撑开，后 82% 炽焰收束燃尽
        float env = life < 0.18F ? (life / 0.18F) : (1.0F - (life - 0.18F) / 0.82F);
        env = Mth.clamp(env, 0.0F, 1.0F);
        float widthMul = (0.70F + 0.55F * beam.power) * (0.28F + 0.92F * Mth.sqrt(env));

        Vec3 delta = beam.end.subtract(beam.start);
        double len = delta.length();
        if (len < 0.2) return;
        Vec3 fwd = delta.scale(1.0 / len);
        Vec3 ref = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = ref.cross(fwd).normalize();
        Vec3 up = fwd.cross(side).normalize();

        pose.pushPose();
        pose.translate(beam.start.x - camPos.x, beam.start.y - camPos.y, beam.start.z - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 起点爆裂绯红焦墨冲击环（柔和多层交叉爆环 + 弯曲墨枝，呼应图4手部黑枝爆开！）
        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        final int spikes = 12;
        for (int i = 0; i < spikes; i++) {
            float a = (float) (2.0 * Math.PI * i / spikes + 0.31F);
            Vec3 radial = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            Vec3 tan = side.scale(-Mth.sin(a)).add(up.scale(Mth.cos(a)));
            double spikeLen = (1.05 + 0.55 * Mth.sin(i * 2.9F)) * widthMul;
            double curl = (i % 2 == 0 ? 1.0 : -1.0) * 0.28 * spikeLen;
            Vec3 b0 = radial.scale(0.24).subtract(tan.scale(0.08 * env));
            Vec3 b1 = radial.scale(0.24).add(tan.scale(0.08 * env));
            Vec3 mid0 = radial.scale(spikeLen * 0.55).add(tan.scale(curl * 0.4 - 0.045 * env)).add(fwd.scale(0.25 * spikeLen));
            Vec3 mid1 = radial.scale(spikeLen * 0.55).add(tan.scale(curl * 0.4 + 0.045 * env)).add(fwd.scale(0.25 * spikeLen));
            Vec3 tip = radial.scale(spikeLen).add(tan.scale(curl)).add(fwd.scale(0.68 * spikeLen));
            emitQuadVec(barkVc, m, b0, 0, 1, b1, 1, 1, mid1, 1, 0.5F, mid0, 0, 0.5F, 14, 8, 12, 255);
            emitQuadVec(barkVc, m, b1, 1, 1, b0, 0, 1, mid0, 0, 0.5F, mid1, 1, 0.5F, 14, 8, 12, 255);
            emitQuadVec(barkVc, m, mid0, 0, 0.5F, mid1, 1, 0.5F, tip, 0.5F, 0, tip, 0.5F, 0, 14, 8, 12, 255);
            emitQuadVec(barkVc, m, mid1, 1, 0.5F, mid0, 0, 0.5F, tip, 0.5F, 0, tip, 0.5F, 0, 14, 8, 12, 255);
        }

        // B. 外层扩张洋红绯红→滚烫浓橙烈焰巨柱（带火焰浪涌起伏，还原图4咆哮日炎柱！）
        VertexConsumer beamGlowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("beam_body", TEX_SOFT_GLOW));
        emitContinuousBeamTube(beamGlowVc, m, fwd, side, up, (float) len,
                0.46F * widthMul, 1.98F * widthMul, 12, 22, time, 0.14F,
                248, 10, 58, 255, 128, 18, (int) (208 * env));

        // C. 内核耀眼纯白炽热光柱芯（无断层贯穿长空！）
        emitContinuousBeamTube(beamGlowVc, m, fwd, side, up, (float) len,
                0.24F * widthMul, 0.78F * widthMul, 10, 18, time, 0.06F,
                255, 248, 224, 255, 255, 248, (int) (248 * env));

        // D. 中层 4 股高速螺旋金白/赤红烈焰流带（缠绕光柱狂飙向前！）
        VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("beam_ribbons", TEX_FLAME_WISP));
        final int ribbons = 4;
        final int rSegs = 24;
        for (int k = 0; k < ribbons; k++) {
            float baseAng = (float) (2.0 * Math.PI * k / ribbons) + time * 0.55F;
            for (int s = 0; s < rSegs; s++) {
                float t0 = s / (float) rSegs, t1 = (s + 1) / (float) rSegs;
                float a0 = baseAng + t0 * 10.5F, a1 = baseAng + t1 * 10.5F;
                float r0 = Mth.lerp(t0, 0.34F, 1.65F) * widthMul;
                float r1 = Mth.lerp(t1, 0.34F, 1.65F) * widthMul;
                float hw = (0.30F + 0.16F * t0) * widthMul;

                Vec3 p0 = fwd.scale(len * t0).add(side.scale(Mth.cos(a0) * r0)).add(up.scale(Mth.sin(a0) * r0));
                Vec3 p1 = fwd.scale(len * t1).add(side.scale(Mth.cos(a1) * r1)).add(up.scale(Mth.sin(a1) * r1));
                Vec3 perp0 = side.scale(-Mth.sin(a0)).add(up.scale(Mth.cos(a0))).scale(hw);
                Vec3 perp1 = side.scale(-Mth.sin(a1)).add(up.scale(Mth.cos(a1))).scale(hw);

                int al = (int) (220 * env * (1.0F - 0.25F * t0));
                int cg = (int) Mth.lerp(t0, 128, 250);
                int cb = (int) Mth.lerp(t0, 34, 198);
                emitQuadVec(wispVc, m,
                        p0.subtract(perp0), 0, 0.18F + 0.64F * (1.0F - t0),
                        p0.add(perp0), 1, 0.18F + 0.64F * (1.0F - t0),
                        p1.add(perp1), 1, 0.18F + 0.64F * (1.0F - t1),
                        p1.subtract(perp1), 0, 0.18F + 0.64F * (1.0F - t1),
                        255, cg, cb, al);
            }
        }

        // E. 起点绯红爆发晕 & 终点炽白大日冲击球
        VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("beam_caps", TEX_SOFT_GLOW));
        Vec3 toCamStart = camPos.subtract(beam.start).normalize();
        Vec3 sr = new Vec3(0, 1, 0).cross(toCamStart);
        sr = sr.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : sr.normalize();
        Vec3 su = toCamStart.cross(sr).normalize();
        emitBillboardQuad(glowVc, m, sr, su, 2.5F * widthMul, 0, 240, 28, 56, (int) (200 * env));
        emitBillboardQuad(glowVc, m, sr, su, 1.4F * widthMul, 0, 255, 246, 200, (int) (230 * env));

        pose.translate(delta.x, delta.y, delta.z);
        Matrix4f mEnd = pose.last().pose();
        emitBillboardQuad(glowVc, mEnd, sr, su, 4.2F * widthMul, 0, 255, 118, 28, (int) (215 * env));
        emitBillboardQuad(glowVc, mEnd, sr, su, 2.4F * widthMul, 0, 255, 254, 238, (int) (245 * env));

        pose.popPose();
    }

    /** 连续无缝扩张能量光柱管（带火焰波浪起伏 + soft_glow 中心高光带，绝无回绕断层）。 */
    private static void emitContinuousBeamTube(VertexConsumer vc, Matrix4f m, Vec3 fwd, Vec3 side, Vec3 up,
                                               float len, float rStart, float rEnd, int sides, int segs,
                                               float time, float waveAmp,
                                               int r0, int g0, int b0, int r1, int g1, int b1, int alpha) {
        if (alpha <= 0) return;
        for (int s = 0; s < segs; s++) {
            float t0 = s / (float) segs, t1 = (s + 1) / (float) segs;
            float w0 = 1.0F + waveAmp * Mth.sin(t0 * 16.0F - time * 0.95F) * Mth.sin(t0 * (float) Math.PI);
            float w1 = 1.0F + waveAmp * Mth.sin(t1 * 16.0F - time * 0.95F) * Mth.sin(t1 * (float) Math.PI);
            float rad0 = Mth.lerp(t0, rStart, rEnd) * w0;
            float rad1 = Mth.lerp(t1, rStart, rEnd) * w1;
            Vec3 c0 = fwd.scale(len * t0);
            Vec3 c1 = fwd.scale(len * t1);
            int cr = (int) Mth.lerp(t0, r0, r1);
            int cg = (int) Mth.lerp(t0, g0, g1);
            int cb = (int) Mth.lerp(t0, b0, b1);
            // 沿柱体从起点 0.5 柔化到末端 0.92 淡出，中心始终饱满发光
            float v0 = Mth.lerp(t0, 0.45F, 0.88F);
            float v1 = Mth.lerp(t1, 0.45F, 0.88F);

            for (int j = 0; j < sides; j++) {
                float a0 = (float) (2.0 * Math.PI * j / sides);
                float a1 = (float) (2.0 * Math.PI * (j + 1) / sides);
                Vec3 n0 = side.scale(Mth.cos(a0)).add(up.scale(Mth.sin(a0)));
                Vec3 n1 = side.scale(Mth.cos(a1)).add(up.scale(Mth.sin(a1)));
                emitQuadVec(vc, m,
                        c0.add(n0.scale(rad0)), 0.5F, v0,
                        c0.add(n1.scale(rad0)), 0.5F, v0,
                        c1.add(n1.scale(rad1)), 0.5F, v1,
                        c1.add(n0.scale(rad1)), 0.5F, v1,
                        cr, cg, cb, alpha);
            }
        }
    }

    // =========================================================================
    // 3. 立体 3D 挥砍月牙炽焰斩痕（三面交叉曲面，任何视角都饱满霸气、零纸片细线！）
    // =========================================================================
    private static void renderSlashArc(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                       SlashVfx slash, float partial) {
        float life = (slash.age + partial) / (float) slash.maxAge;
        if (life >= 1.0F) return;

        float sweep = Mth.clamp(life / 0.35F, 0.0F, 1.0F);
        float fade = life < 0.30F ? 1.0F : 1.0F - (life - 0.30F) / 0.70F;
        int alpha = (int) (240 * fade);

        Vec3 fwd = slash.look;
        Vec3 worldUp = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right0 = worldUp.cross(fwd).normalize();
        Vec3 up0 = fwd.cross(right0).normalize();

        float tiltRad = (float) Math.toRadians(slash.tiltDeg);
        float ct = Mth.cos(tiltRad), st = Mth.sin(tiltRad);
        Vec3 planeX = right0.scale(ct).add(up0.scale(st));
        Vec3 planeNormal = up0.scale(ct).subtract(right0.scale(st)); // 垂直于斩击平面的法向

        float rInner = 1.45F * slash.scale;
        float rOuter = 3.05F * slash.scale;
        float startDeg = -82.0F;
        float endDeg = Mth.lerp(sweep, -22.0F, 82.0F);

        pose.pushPose();
        pose.translate(slash.origin.x - camPos.x, slash.origin.y - camPos.y, slash.origin.z - camPos.z);
        Matrix4f m = pose.last().pose();

        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.translucentLayer("slash_arc", TEX_SLASH_ARC));
        final int segs = 18;
        // (1) 主月牙弯弧带（带立体上下倾曲，即使正后视角也有饱满弧高！）
        for (int i = 0; i < segs; i++) {
            float u0 = i / (float) segs;
            float u1 = (i + 1) / (float) segs;
            float a0 = (float) Math.toRadians(Mth.lerp(u0, startDeg, endDeg));
            float a1 = (float) Math.toRadians(Mth.lerp(u1, startDeg, endDeg));

            Vec3 d0 = fwd.scale(Mth.cos(a0)).add(planeX.scale(Mth.sin(a0)));
            Vec3 d1 = fwd.scale(Mth.cos(a1)).add(planeX.scale(Mth.sin(a1)));
            // 外锋略向法向拱起、内尾回拉，形成锋利的 3D 碗状剑气面！
            Vec3 liftOuter0 = planeNormal.scale(0.32F * Mth.sin(u0 * (float) Math.PI));
            Vec3 liftOuter1 = planeNormal.scale(0.32F * Mth.sin(u1 * (float) Math.PI));
            Vec3 liftInner0 = planeNormal.scale(-0.22F * Mth.sin(u0 * (float) Math.PI));
            Vec3 liftInner1 = planeNormal.scale(-0.22F * Mth.sin(u1 * (float) Math.PI));

            emitQuadVec(vc, m,
                    d0.scale(rOuter).add(liftOuter0), u0, 0.0F,
                    d1.scale(rOuter).add(liftOuter1), u1, 0.0F,
                    d1.scale(rInner).add(liftInner1), u1, 1.0F,
                    d0.scale(rInner).add(liftInner0), u0, 1.0F,
                    255, 255, 255, alpha);

            // (2) 垂直于刀锋的立体剑气壁（确保正后方共面视角下依然是一道震撼宽阔的赤白月牙弧！）
            float wallH0 = 0.44F * slash.scale * Mth.sin(u0 * (float) Math.PI);
            float wallH1 = 0.44F * slash.scale * Mth.sin(u1 * (float) Math.PI);
            Vec3 rim0 = d0.scale(rOuter * 0.92F);
            Vec3 rim1 = d1.scale(rOuter * 0.92F);
            emitQuadVec(vc, m,
                    rim0.add(planeNormal.scale(wallH0)), u0, 0.05F,
                    rim1.add(planeNormal.scale(wallH1)), u1, 0.05F,
                    rim1.subtract(planeNormal.scale(wallH1)), u1, 0.85F,
                    rim0.subtract(planeNormal.scale(wallH0)), u0, 0.85F,
                    255, 240, 210, (int) (alpha * 0.85F));
        }
        pose.popPose();
    }

    // ---- 绘制辅助 ----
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
}
