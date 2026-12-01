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
 * 「万业有日涅槃无枝」v2.2 国漫水墨×业火 世界空间战斗演出引擎（零劣质光污染！）。
 *
 * <ul>
 *   <li><b>背后【大日】</b>：深血红焦墨灰边螺旋巨日 + 10 股有机分杈苍白雷枝 + 24 颗飘散水墨黑屑（彻底去除廉价放射光棍！）；</li>
 *   <li><b>「涅槃日炎柱」</b>：还原《日月同错》图4——根部 16 枝焦黑墨枝爆裂网 + 6 面星形交叉硬边国漫作画咆哮火浪片 + 黑墨螺旋鞭 + 锯齿爆裂火冠（彻底告别直筒激光与圆形光斑球！）；</li>
 *   <li><b>狂草水墨斩痕</b>：高对比漆黑钩边 + 炽白锋芒 + 飞白赤金火尾 + 切向飞溅黑墨星屑，贴合三段连斩方向疾速扫过并尾迹收束！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaWorldEffects {
    private static final ResourceLocation TEX_GREAT_SUN = tex("great_sun_sky.png");
    private static final ResourceLocation TEX_SOFT_GLOW = tex("soft_glow.png");
    private static final ResourceLocation TEX_SLASH_ARC = tex("slash_arc.png");
    private static final ResourceLocation TEX_BEAM_SHEET = tex("beam_flame_sheet.png");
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

    /** 清理全部活跃世界特效。 */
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

        // 1. 渲染持刃者身后「此【日】」血红焦墨螺旋巨日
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

        // 2. 渲染「涅槃日炎柱」国漫水墨咆哮业火洪流
        for (BeamVfx beam : BEAMS) {
            renderSolarBeam(pose, buffer, camPos, beam, partial, time);
            drewAny = true;
        }

        // 3. 渲染狂草水墨×炽白业火 3D 挥砍斩痕
        for (SlashVfx slash : SLASHES) {
            renderSlashArc(pose, buffer, camPos, slash, partial);
            drewAny = true;
        }

        if (drewAny) {
            buffer.endBatch();
        }
    }

    // =========================================================================
    // 1. 背后「此【日】」血红焦墨巨日 + 苍白雷枝分杈 + 水墨灰屑（彻底去掉廉价放射光棍！）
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

        double cx = px + backX * 2.15;
        double cy = py + 3.05 + 0.12 * Mth.sin(time * 0.07F);
        double cz = pz + backZ * 2.15;

        Vec3 toCam = camPos.subtract(cx, cy, cz);
        toCam = toCam.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : toCam.normalize();
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = worldUp.cross(toCam);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = toCam.cross(right).normalize();

        float maxRadius = isDomain ? 3.55F : 2.85F;
        float radius = maxRadius * (0.35F + 0.65F * easeOutBack(intensity));
        float spinRad = (float) Math.toRadians(time * (isDomain ? 0.65F : 2.0F));

        pose.pushPose();
        pose.translate(cx - camPos.x, cy - camPos.y, cz - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 克制的深血暗红天穹底晕（半透明实色，紧贴日体核心，绝不溢出污染地板！）
        VertexConsumer backVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_back", TEX_SOFT_GLOW));
        emitBillboardQuad(backVc, m, right, up, radius * 0.92F, 0.0F, 148, 8, 16, (int) (118 * intensity));

        // B. 核心旋转 1024×1024 血红焦墨螺旋【大日】（自带 22 股有机分形苍白雷枝，绝无生硬直棍！）
        VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_disc", TEX_GREAT_SUN));
        emitBillboardQuad(sunVc, m, right, up, radius, spinRad, 255, 255, 255, (int) (248 * intensity));

        // C. 22 颗细碎锐利飘散国漫黑墨星屑（尺寸精致锋利，彻底杜绝大黑煤球！）
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("great_sun_ink", TEX_INK_FLECK));
        final int flecks = 22;
        for (int i = 0; i < flecks; i++) {
            float life = (time * (0.010F + 0.006F * (i % 3)) + i * 0.193F) % 1.0F;
            float ang = i * 2.39996F + spinRad * 0.4F + 0.3F * Mth.sin(life * 4.0F + i);
            float rr = radius * (0.56F + 0.46F * life);
            Vec3 pos = radialDir(right, up, ang).scale(rr).add(toCam.scale(0.06));
            float sz = radius * (0.014F + 0.013F * (0.5F + 0.5F * Mth.sin(i * 4.7F))) * (1.0F - 0.5F * life);
            int al = (int) (210 * intensity * Mth.sin(life * (float) Math.PI));
            emitBillboardAt(inkVc, m, pos, right, up, sz, sz * 1.15F, 10, 4, 7, al);
        }

        pose.popPose();
    }

    // =========================================================================
    // 2. 「涅槃日炎柱」国漫水墨咆哮业火洪流（1:1 还原图4，零廉价激光管、零大光斑球！）
    // =========================================================================
    private static void renderSolarBeam(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                        BeamVfx beam, float partial, float time) {
        float life = (beam.age + partial) / (float) beam.maxAge;
        if (life >= 1.0F) return;

        // 迅猛喷出（前 16% 冲抵全长）→ 剧烈咆哮扩张 → 干脆撕裂消散
        float reach = Mth.clamp(life / 0.16F, 0.18F, 1.0F);
        float env = life < 0.18F ? (life / 0.18F) : (1.0F - (life - 0.18F) / 0.82F);
        env = Mth.clamp(env, 0.0F, 1.0F);
        float widthMul = (0.85F + 0.50F * beam.power) * (0.35F + 0.85F * Mth.sqrt(env));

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

        // A. 起点爆裂「漆黑水墨枝网」（16 根多段弯曲分杈焦黑墨枝，还原图4手部黑枝狂暴炸裂！）
        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        final int spikes = 16;
        for (int i = 0; i < spikes; i++) {
            float a = (float) (2.0 * Math.PI * i / spikes + 0.21F * Mth.sin(i * 3.7F));
            Vec3 radial = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            Vec3 tan = side.scale(-Mth.sin(a)).add(up.scale(Mth.cos(a)));
            double spikeLen = (1.15 + 0.65 * (0.5 + 0.5 * Mth.sin(i * 2.9F))) * widthMul;
            double curl = (i % 2 == 0 ? 1.0 : -1.0) * 0.34 * spikeLen;

            Vec3 b0 = radial.scale(0.18).subtract(tan.scale(0.085 * env));
            Vec3 b1 = radial.scale(0.18).add(tan.scale(0.085 * env));
            Vec3 m0 = radial.scale(spikeLen * 0.52).add(tan.scale(curl * 0.42 - 0.048 * env)).add(fwd.scale(0.32 * spikeLen));
            Vec3 m1 = radial.scale(spikeLen * 0.52).add(tan.scale(curl * 0.42 + 0.048 * env)).add(fwd.scale(0.32 * spikeLen));
            Vec3 tip = radial.scale(spikeLen * 1.04).add(tan.scale(curl * 1.15)).add(fwd.scale(0.85 * spikeLen));
            emitDoubleSidedQuad(barkVc, m, b0, b1, m1, m0, 12, 5, 9, 255);
            emitDoubleSidedQuad(barkVc, m, m0, m1, tip, tip, 12, 5, 9, 255);

            // 每根主墨枝再抽出一根分杈小棘
            Vec3 fBase = m0.add(m1).scale(0.5);
            Vec3 fDir = radial.scale(0.65).add(tan.scale(-curl / spikeLen * 1.1)).add(fwd.scale(0.55)).normalize();
            Vec3 fTip = fBase.add(fDir.scale(spikeLen * 0.45));
            Vec3 fOff = tan.scale(0.028 * env);
            emitDoubleSidedQuad(barkVc, m, fBase.subtract(fOff), fBase.add(fOff), fTip, fTip, 12, 5, 9, 255);
        }

        // B. 核心主体：6 面星形交叉「国漫硬边咆哮火浪片」（beam_flame_sheet.png）
        // 彻底替代廉价几何直管：360° 任何角度看到的都是锯齿喷涌、洋红黑墨根→橙金白热火舌的漫画级火浪！
        VertexConsumer sheetVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("beam_sakuga", TEX_BEAM_SHEET));
        final int planes = 6;
        final int segs = 14;
        for (int p = 0; p < planes; p++) {
            float planeAng = (float) (Math.PI * p / planes) + time * 0.035F * (p % 2 == 0 ? 1.0F : -1.0F);
            Vec3 axis = side.scale(Mth.cos(planeAng)).add(up.scale(Mth.sin(planeAng)));
            Vec3 perp = side.scale(-Mth.sin(planeAng)).add(up.scale(Mth.cos(planeAng)));
            float sheetScale = (p % 2 == 0 ? 1.0F : 0.86F) * widthMul;
            int al = (int) ((p % 2 == 0 ? 236 : 196) * env);

            for (int s = 0; s < segs; s++) {
                float u0 = s / (float) segs;
                float u1 = (s + 1) / (float) segs;
                // 有机火浪横向翻涌起伏 + 沿轴线向前高速流动的动态扭曲
                float sway0 = 0.22F * widthMul * Mth.sin(u0 * 9.0F - time * 0.85F + p * 1.3F) * Mth.sin(u0 * (float) Math.PI);
                float sway1 = 0.22F * widthMul * Mth.sin(u1 * 9.0F - time * 0.85F + p * 1.3F) * Mth.sin(u1 * (float) Math.PI);
                // 随距离呈喇叭状狂暴撑开（模拟图4从掌心窄口轰成冲天宽阔烈焰！）
                float hw0 = (0.95F + 2.35F * Mth.sqrt(u0)) * sheetScale;
                float hw1 = (0.95F + 2.35F * Mth.sqrt(u1)) * sheetScale;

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

        // C. 3 股漆黑水墨撕裂鞭（紧缠洋红根部 0..48% 长度狂飙！）+ 3 股锋利金白高速火丝
        VertexConsumer inkRibbonVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("beam_ink_whips", TEX_BARK));
        for (int k = 0; k < 3; k++) {
            float baseAng = (float) (2.0 * Math.PI * k / 3.0) + time * 0.35F;
            int rSegs = 12;
            for (int s = 0; s < rSegs; s++) {
                float t0 = s / (float) rSegs, t1 = (s + 1) / (float) rSegs;
                float d0 = t0 * 0.50F, d1 = t1 * 0.50F;
                float a0 = baseAng + t0 * 6.5F, a1 = baseAng + t1 * 6.5F;
                float r0 = (0.45F + 1.15F * t0) * widthMul;
                float r1 = (0.45F + 1.15F * t1) * widthMul;
                float hw = (0.14F * (1.0F - 0.78F * t0)) * widthMul;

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

        // D. 沿洪流飞溅撕裂的 32 颗极细锋利水墨碎点（收细尺寸，纯正漫画飞墨感！）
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
    // 3. 国漫狂草水墨 × 炽白业火 3D 挥砍斩痕（锐利疾扫 + 飞溅黑墨星屑，彻底消除糊黄条！）
    // =========================================================================
    private static void renderSlashArc(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                       SlashVfx slash, float partial) {
        float life = (slash.age + partial) / (float) slash.maxAge;
        if (life >= 1.0F) return;

        // 刀锋前 26% 瞬间鞭甩全弧，随后尾迹顺着斩击方向干净追赶消散（动漫刀光核心质感！）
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

        // 负倾角（斜劈/纵斩）从右向左扫（+64° → -64°）；正倾角（逆撩）从左向右扫（-64° → +64°）
        boolean reverse = slash.tiltDeg > 0.0F;
        float arcFrom = reverse ? -64.0F : 64.0F;
        float arcTo = reverse ? 64.0F : -64.0F;
        float curStartDeg = Mth.lerp(tailProg, arcFrom, arcTo);
        float curEndDeg = Mth.lerp(headProg, arcFrom, arcTo);

        // 半径落在玩家前方 2.15~3.25 格，采用 42° 立体斜切弯月弧面（第一人称与正后第三人称均能完整展现宽阔凌厉水墨弧刀光，绝不侧扁成一根细线！）
        float rInner = 2.15F * slash.scale;
        float rOuter = 3.25F * slash.scale;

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

            // 关键 3D 技法：弧面沿切线自然翻转 ~42° 朝向观察者 + 中心弯月拱起（无论平视/俯视都饱满弯曲、锋芒毕露！）
            float arch0 = 0.24F * s0 * slash.scale;
            float arch1 = 0.24F * s1 * slash.scale;
            float band0 = 0.42F * s0 * slash.scale;
            float band1 = 0.42F * s1 * slash.scale;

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

        // 切向飞溅的 14 颗极细锋利黑墨飞滴（小巧锐利，彻底去除大黑点！）
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("slash_ink_flecks", TEX_INK_FLECK));
        Vec3 toCam = camPos.subtract(slash.origin.add(fwd.scale(2.6))).normalize();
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

    private static float easeOutQuart(float t) {
        float x = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - x * x * x * x;
    }

    private static float easeInQuad(float t) {
        float x = Mth.clamp(t, 0.0F, 1.0F);
        return x * x;
    }
}
