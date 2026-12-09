package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 「破迷除信剑」（高皓光 · 借宝三真万法剑）3D 国漫厚涂实模渲染器。
 *
 * <h3>1:1 还原漫画实模拓扑（单位：1/16 方块，y=0 为手握双轨铁柄中心）：</h3>
 * <ol>
 *   <li><b>剑首（y = -6.0 .. -3.2）</b>：深铁圆环底座 + 国漫黑墨轮廓壳 + 正反两面炽红三曲符徽章；</li>
 *   <li><b>镂空双轨钢柄（y = -3.2 .. +5.2）</b>：左右两根独立拉丝寒铁直轨（中缝真实透空！）+ 6 道横向暗铁铆筋；</li>
 *   <li><b>梯形暗铁护手领（y = +5.2 .. +9.2）</b>：上宽下窄厚重金属梯形领 + 正反两面发光赤红符纹圆徽；</li>
 *   <li><b>借宝烈焰长锋（y = +9.2 .. +41.0 × lengthScale）</b>：立体菱形熔金炽心剑脊 + 4 面星形交叉向上飞掠火焰剑舌片
 *       （带黑墨手绘描边），右键蓄力「贯界长锋」时实机动态延展至 2.35 倍！</li>
 * </ol>
 */
public final class PoMiBladeMesh {
    private static final ResourceLocation TEX_STEEL = tex("pomi_steel_rail.png");
    private static final ResourceLocation TEX_EMBLEM = tex("pomi_crimson_emblem.png");
    private static final ResourceLocation TEX_FLAME_BLADE = tex("pomi_flame_blade.png");
    private static final ResourceLocation TEX_OUTLINE = bladeTex("outline.png");
    private static final ResourceLocation TEX_SOFT_GLOW = bladeTex("soft_glow.png");

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/pomi/" + name);
    }

    private static ResourceLocation bladeTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private PoMiBladeMesh() {
    }

    /** 渲染完整手持/展示用「破迷除信剑」（charge ∈ [0, 1] 时剑锋平滑延展至 2.35 倍！）。 */
    public static void render(PoseStack pose, MultiBufferSource buffer, float ticks, float charge) {
        float c = Mth.clamp(charge, 0.0F, 1.0F);
        float lenScale = 1.0F + 1.35F * (c * c * (3.0F - 2.0F * c));
        renderInternal(pose, buffer, ticks, lenScale, c, 1.0F, false);
    }

    /** 渲染浮空灵剑（用于「借宝 · 万法剑阵」5 剑齐发、假世环绕预取剑刃及「退！」钉敌留剑）。 */
    public static void renderFloatingSpiritBlade(PoseStack pose, MultiBufferSource buffer,
                                                 float ticks, float lengthScale, float alpha) {
        renderInternal(pose, buffer, ticks, Math.max(0.55F, lengthScale), 0.35F, Mth.clamp(alpha, 0.08F, 1.0F), true);
    }

    private static void renderInternal(PoseStack pose, MultiBufferSource buffer,
                                       float ticks, float bladeLenScale, float charge, float alpha, boolean spirit) {
        pose.pushPose();
        try {
            pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            Matrix4f m = pose.last().pose();
            int aFull = Mth.clamp(Math.round(alpha * 255.0F), 16, 255);

            // =================================================================
            // Pass 1：不透明 3D 寒铁双轨柄 + 梯形护手 + 圆盘剑首 + 立体熔金菱形剑心
            // （严格按 RenderType 顺序分批，绝不交叉调用 buffer.getBuffer！）
            // =================================================================
            VertexConsumer steelVc = buffer.getBuffer(spirit
                    ? BladeRenderTypes.translucentLayer("pomi_spirit_steel", TEX_STEEL)
                    : BladeRenderTypes.solidUnlit(TEX_STEEL));
            emitSteelBody(steelVc, m, bladeLenScale, charge, aFull);

            // =================================================================
            // Pass 2：国漫黑墨轮廓壳（Inverted Hull：绕序外翻，令机械剑柄与梯形护手拥有漫画锐利粗描边！）
            // =================================================================
            if (!spirit) {
                VertexConsumer outVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
                emitSteelOutline(outVc, m);
            }

            // =================================================================
            // Pass 3：剑首与梯形护手正反两面发光「赤红三曲符徽章」（pomi_crimson_emblem.png）
            // =================================================================
            VertexConsumer embVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("pomi_emblem", TEX_EMBLEM));
            emitEmblemMedallions(embVc, m, ticks, charge, aFull);

            // =================================================================
            // Pass 4：4 面立体交叉「破迷烈焰长锋」（pomi_flame_blade.png：向上飞掠火舌 + 黑墨硬边）
            // =================================================================
            VertexConsumer flameVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("pomi_flame_blade", TEX_FLAME_BLADE));
            emitCrossedFlameBlade(flameVc, m, ticks, bladeLenScale, charge, aFull);

            // =================================================================
            // Pass 5：炽烈加性内焰锋芒（Additive pomi_flame_blade.png，白昼同样耀眼炽白金橙！）
            // =================================================================
            VertexConsumer addFlameVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("pomi_flame_add", TEX_FLAME_BLADE));
            emitAdditiveFlameCore(addFlameVc, m, ticks, bladeLenScale, charge, alpha);

            // =================================================================
            // Pass 6：赤红护手脉动光晕 + 剑锋炽白熔金火星（Additive soft_glow.png）
            // =================================================================
            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("pomi_glow", TEX_SOFT_GLOW));
            emitGlowAndSparks(glowVc, m, ticks, bladeLenScale, charge, alpha, spirit);
        } finally {
            pose.popPose();
        }
    }

    /** 构造机械钢柄、镂空双轨、6 道横向铆筋、梯形暗铁护手领、圆形剑首与立体熔金剑心。 */
    private static void emitSteelBody(VertexConsumer vc, Matrix4f m, float bladeLenScale, float charge, int alpha) {
        int railCol = FastColor.ARGB32.color(alpha, 186, 194, 206);
        int darkSteel = FastColor.ARGB32.color(alpha, 96, 102, 114);
        int collarCol = FastColor.ARGB32.color(alpha, 128, 134, 146);
        int rimBright = FastColor.ARGB32.color(alpha, 214, 222, 232);

        // 1) 圆形剑首底座 (y = -6.2 .. -3.2)
        emitOctPrism(vc, m, 0.0F, -6.2F, 0.0F, 0.0F, -3.2F, 0.0F, 1.85F, 1.02F, 1.55F, 0.92F, darkSteel, false);
        // 剑首底部金属端环
        emitBox(vc, m, -1.35F, -6.45F, -0.78F, 1.35F, -5.85F, 0.78F, rimBright, false);

        // 2) 镂空双轨钢柄 (y = -3.2 .. +5.2)：左右独立钢轨，中缝 x ∈ [-0.42, +0.42] 真实镂空！
        emitBox(vc, m, -1.22F, -3.2F, -0.68F, -0.44F, 5.25F, 0.68F, railCol, false);
        emitBox(vc, m, 0.44F, -3.2F, -0.68F, 1.22F, 5.25F, 0.68F, railCol, false);

        // 6 道精密横向暗铁铆筋连接双轨（保留中缝呼吸感与强烈工业漫画机械感）
        float[] ribYs = {-2.2F, -0.8F, 0.6F, 2.0F, 3.4F, 4.65F};
        for (float ry : ribYs) {
            emitBox(vc, m, -1.30F, ry - 0.24F, -0.76F, 1.30F, ry + 0.24F, 0.76F, darkSteel, false);
        }

        // 3) 上宽下窄梯形暗铁护手领 (y = +5.2 .. +9.3)
        emitTaperedBox(vc, m,
                5.15F, 1.68F, 0.96F,
                9.25F, 2.92F, 1.16F,
                collarCol, false);
        // 护手领上下金属亮沿边
        emitTaperedBox(vc, m,
                5.00F, 1.56F, 1.00F,
                5.52F, 1.82F, 1.04F,
                rimBright, false);
        emitTaperedBox(vc, m,
                8.95F, 2.86F, 1.20F,
                9.52F, 3.12F, 1.22F,
                rimBright, false);
        // 护手两侧锋锐侧翼小耳（呼应漫画图 0 & 图 6 护手顶角折边！）
        emitTaperedBox(vc, m,
                8.45F, 2.75F, 0.72F,
                10.10F, 3.35F, 0.56F,
                darkSteel, false);

        // 4) 立体熔金炽心剑脊（写深度菱形四面剑骨，保证正面/侧面/俯视皆立体不纸片！）
        float baseY = 9.2F;
        float totalLen = 30.8F * bladeLenScale;
        int segs = 12;
        for (int i = 0; i < segs; i++) {
            float t0 = i / (float) segs;
            float t1 = (i + 1) / (float) segs;
            float y0 = baseY + totalLen * t0;
            float y1 = baseY + totalLen * t1;
            float w0 = bladeCoreHalfWidth(t0);
            float w1 = bladeCoreHalfWidth(t1);
            float z0 = bladeCoreHalfDepth(t0);
            float z1 = bladeCoreHalfDepth(t1);

            int col0 = bladeCoreColor(t0, charge, alpha);
            int col1 = bladeCoreColor(t1, charge, alpha);
            emitDiamondSegment(vc, m, y0, w0, z0, col0, y1, w1, z1, col1);
        }
    }

    private static float bladeCoreHalfWidth(float t) {
        if (t < 0.08F) return Mth.lerp(t / 0.08F, 1.55F, 1.22F);
        float u = (t - 0.08F) / 0.92F;
        return Math.max(0.05F, 1.22F * (float) Math.pow(1.0F - u, 0.78));
    }

    private static float bladeCoreHalfDepth(float t) {
        return Math.max(0.06F, 0.56F * (1.0F - 0.88F * t));
    }

    private static int bladeCoreColor(float t, float charge, int alpha) {
        // 根部炽红血焰 → 中段滚烫橙金 → 剑脊尖端刺眼白金
        int r, g, b;
        if (t < 0.24F) {
            float k = t / 0.24F;
            r = 255;
            g = (int) Mth.lerp(k, 78.0F, 168.0F);
            b = (int) Mth.lerp(k, 28.0F, 48.0F);
        } else if (t < 0.72F) {
            float k = (t - 0.24F) / 0.48F;
            r = 255;
            g = (int) Mth.lerp(k, 168.0F, 240.0F);
            b = (int) Mth.lerp(k, 48.0F, 162.0F);
        } else {
            float k = (t - 0.72F) / 0.28F;
            r = 255;
            g = (int) Mth.lerp(k, 240.0F, 255.0F);
            b = (int) Mth.lerp(k, 162.0F, 232.0F);
        }
        if (charge > 0.05F) {
            g = Math.min(255, g + (int) (32.0F * charge));
            b = Math.min(255, b + (int) (54.0F * charge));
        }
        return FastColor.ARGB32.color(alpha, r, g, b);
    }

    /** 国漫黑墨外翻轮廓壳：仅包裹机械钢柄、剑首与梯形护手，令硬朗金属件极具漫画手绘感！ */
    private static void emitSteelOutline(VertexConsumer vc, Matrix4f m) {
        int ink = FastColor.ARGB32.color(255, 16, 12, 18);
        float pad = 0.24F;
        emitBox(vc, m, -1.22F - pad, -3.2F - pad, -0.68F - pad, -0.44F + pad * 0.45F, 5.25F + pad, 0.68F + pad, ink, true);
        emitBox(vc, m, 0.44F - pad * 0.45F, -3.2F - pad, -0.68F - pad, 1.22F + pad, 5.25F + pad, 0.68F + pad, ink, true);
        emitTaperedBox(vc, m,
                5.00F - pad, 1.68F + pad, 0.96F + pad,
                9.45F + pad, 2.95F + pad, 1.18F + pad,
                ink, true);
        emitOctPrism(vc, m, 0.0F, -6.35F, 0.0F, 0.0F, -3.05F, 0.0F,
                1.85F + pad, 1.02F + pad, 1.55F + pad, 0.92F + pad, ink, true);
    }

    /** 剑首与梯形护手正反两面的发光「赤红三曲符徽章」。 */
    private static void emitEmblemMedallions(VertexConsumer vc, Matrix4f m, float ticks, float charge, int alpha) {
        float pulse = 0.92F + 0.08F * Mth.sin(ticks * 0.22F) + 0.14F * charge;
        int r = 255;
        int g = Mth.clamp((int) (228.0F * pulse), 200, 255);
        int b = Mth.clamp((int) (224.0F * pulse), 196, 255);
        int col = FastColor.ARGB32.color(alpha, r, g, b);

        // 梯形护手正反大徽章 (y = 7.35, radius = 1.68)
        float guardZ = 1.24F;
        emitFlatQuadZ(vc, m, 0.0F, 7.35F, guardZ, 1.68F, 1.68F, col);
        emitFlatQuadZ(vc, m, 0.0F, 7.35F, -guardZ, 1.68F, 1.68F, col);

        // 剑首圆盘正反徽章 (y = -4.75, radius = 1.48)
        float pomZ = 1.08F;
        emitFlatQuadZ(vc, m, 0.0F, -4.75F, pomZ, 1.48F, 1.48F, col);
        emitFlatQuadZ(vc, m, 0.0F, -4.75F, -pomZ, 1.48F, 1.48F, col);
    }

    /**
     * 4 面立体交叉「破迷烈焰长锋」贴图片（pomi_flame_blade.png）：
     * 每一面拆成 10 段带微弱高频热浪摇曳，令火焰剑舌从任意角度观察都拥有灵动的向上跃动轮廓！
     */
    private static void emitCrossedFlameBlade(VertexConsumer vc, Matrix4f m, float ticks,
                                              float bladeLenScale, float charge, int alpha) {
        float yStart = 8.4F;
        float yEnd = 9.2F + 34.5F * bladeLenScale;
        float halfW = 5.45F * (1.0F + 0.14F * charge);
        int col = FastColor.ARGB32.color(alpha, 255, 250, 240);

        float[] anglesDeg = {0.0F, 90.0F, 45.0F, -45.0F};
        float[] widthMult = {1.00F, 0.72F, 0.86F, 0.86F};
        int segs = 10;

        for (int p = 0; p < anglesDeg.length; p++) {
            float rad = anglesDeg[p] * Mth.DEG_TO_RAD;
            float cos = Mth.cos(rad);
            float sin = Mth.sin(rad);
            float w = halfW * widthMult[p];
            // 每片微微错开相位，形成三维立体跳跃火舌！
            float phase = p * 1.45F;

            for (int i = 0; i < segs; i++) {
                float t0 = i / (float) segs;
                float t1 = (i + 1) / (float) segs;
                float y0 = Mth.lerp(t0, yStart, yEnd);
                float y1 = Mth.lerp(t1, yStart, yEnd);
                // 纹理顶部 v=0 为剑尖，底部 v=1 为剑根
                float v0 = 1.0F - t0;
                float v1 = 1.0F - t1;

                float sway0 = (0.18F + 0.14F * charge) * t0 * Mth.sin(ticks * 0.34F - t0 * 4.5F + phase);
                float sway1 = (0.18F + 0.14F * charge) * t1 * Mth.sin(ticks * 0.34F - t1 * 4.5F + phase);

                float x0L = (-w + sway0) * cos;
                float z0L = (-w + sway0) * sin;
                float x0R = (w + sway0) * cos;
                float z0R = (w + sway0) * sin;

                float x1L = (-w + sway1) * cos;
                float z1L = (-w + sway1) * sin;
                float x1R = (w + sway1) * cos;
                float z1R = (w + sway1) * sin;

                emitQuad(vc, m,
                        x0L, y0, z0L, 0.0F, v0,
                        x0R, y0, z0R, 1.0F, v0,
                        x1R, y1, z1R, 1.0F, v1,
                        x1L, y1, z1L, 0.0F, v1,
                        col);
            }
        }
    }

    /** 加性炽白金橙内焰（Additive）：强化借宝剑锋的自发光压迫感，蓄力时剧烈炽亮！ */
    private static void emitAdditiveFlameCore(VertexConsumer vc, Matrix4f m, float ticks,
                                              float bladeLenScale, float charge, float alpha) {
        float yStart = 8.8F;
        float yEnd = 9.2F + 34.0F * bladeLenScale;
        float halfW = (3.4F + 1.3F * charge);
        float flick = 0.84F + 0.16F * Mth.sin(ticks * 0.48F);
        int a = Mth.clamp((int) ((115.0F + 95.0F * charge) * flick * alpha), 16, 235);
        int col = FastColor.ARGB32.color(a, 255, 196, 86);

        float[] anglesDeg = {0.0F, 90.0F};
        for (float deg : anglesDeg) {
            float rad = deg * Mth.DEG_TO_RAD;
            float cos = Mth.cos(rad);
            float sin = Mth.sin(rad);
            emitQuad(vc, m,
                    -halfW * cos, yStart, -halfW * sin, 0.0F, 1.0F,
                    halfW * cos, yStart, halfW * sin, 1.0F, 1.0F,
                    halfW * cos, yEnd, halfW * sin, 1.0F, 0.0F,
                    -halfW * cos, yEnd, -halfW * sin, 0.0F, 0.0F,
                    col);
        }
    }

    /** 赤红护手符晕 + 剑锋沿线升腾熔金赤炎星火。 */
    private static void emitGlowAndSparks(VertexConsumer vc, Matrix4f m, float ticks,
                                          float bladeLenScale, float charge, float alpha, boolean spirit) {
        // 1) 护手赤红符纹辉光
        int guardGlow = FastColor.ARGB32.color(
                Mth.clamp((int) ((95.0F + 75.0F * charge) * alpha), 12, 200), 255, 58, 36);
        emitCrossedGlow(vc, m, 0.0F, 7.5F, 0.0F, 3.8F + 1.2F * charge, guardGlow);

        // 2) 剑根烈焰喷涌晕
        int rootGlow = FastColor.ARGB32.color(
                Mth.clamp((int) ((110.0F + 80.0F * charge) * alpha), 12, 210), 255, 146, 42);
        emitCrossedGlow(vc, m, 0.0F, 10.6F, 0.0F, 4.4F + 1.6F * charge, rootGlow);

        // 3) 剑尖炽白锋芒星光（蓄力「贯界长锋」时耀眼如刺破苍穹之星！）
        float tipY = 9.2F + 31.8F * bladeLenScale;
        int tipGlow = FastColor.ARGB32.color(
                Mth.clamp((int) ((105.0F + 115.0F * charge) * alpha), 12, 230), 255, 224, 132);
        emitCrossedGlow(vc, m, 0.0F, tipY, 0.0F, 3.0F + 2.4F * charge, tipGlow);

        if (spirit) return;

        // 4) 沿剑刃向上飘舞的 14 颗炽橙/金白火星
        int count = 14;
        float span = 30.0F * bladeLenScale;
        for (int i = 0; i < count; i++) {
            float cycle = ((ticks * (0.022F + 0.008F * (i % 3))) + i * 0.193F) % 1.0F;
            float sy = 9.8F + cycle * span;
            float ang = i * 2.39996F + ticks * 0.09F;
            float rad = (1.15F + 1.35F * (1.0F - cycle) + 0.45F * Mth.sin(ticks * 0.25F + i)) * (1.0F + 0.25F * charge);
            float sx = Mth.cos(ang) * rad;
            float sz = Mth.sin(ang) * rad * 0.65F;
            float fade = Mth.sin(cycle * Mth.PI);
            float szQuad = (0.42F + 0.36F * (i % 2)) * (0.65F + 0.5F * fade);
            int sa = Mth.clamp((int) (185.0F * fade * alpha), 0, 220);
            int col = (i % 3 == 0)
                    ? FastColor.ARGB32.color(sa, 255, 240, 175)
                    : FastColor.ARGB32.color(sa, 255, 118, 38);
            emitCrossedGlow(vc, m, sx, sy, sz, szQuad, col);
        }
    }

    // =========================================================================
    // 底层立体几何构建工具（零分配高频发射，支持正反绕序外翻轮廓壳）
    // =========================================================================

    private static void emitDiamondSegment(VertexConsumer vc, Matrix4f m,
                                           float y0, float w0, float z0, int c0,
                                           float y1, float w1, float z1, int c1) {
        // 4 条棱：+X, +Z, -X, -Z，形成锋锐双刃菱形剑体
        float[][] ring0 = {{w0, 0.0F}, {0.0F, z0}, {-w0, 0.0F}, {0.0F, -z0}};
        float[][] ring1 = {{w1, 0.0F}, {0.0F, z1}, {-w1, 0.0F}, {0.0F, -z1}};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            emitGradQuad(vc, m,
                    ring0[i][0], y0, ring0[i][1], 0.0F, 1.0F, c0,
                    ring0[j][0], y0, ring0[j][1], 1.0F, 1.0F, c0,
                    ring1[j][0], y1, ring1[j][1], 1.0F, 0.0F, c1,
                    ring1[i][0], y1, ring1[i][1], 0.0F, 0.0F, c1);
        }
    }

    private static void emitOctPrism(VertexConsumer vc, Matrix4f m,
                                     float cx0, float y0, float cz0,
                                     float cx1, float y1, float cz1,
                                     float rx0, float rz0, float rx1, float rz1,
                                     int col, boolean flipWinding) {
        int sides = 8;
        for (int i = 0; i < sides; i++) {
            float a0 = (i / (float) sides) * Mth.TWO_PI;
            float a1 = ((i + 1) / (float) sides) * Mth.TWO_PI;
            float x00 = cx0 + Mth.cos(a0) * rx0, z00 = cz0 + Mth.sin(a0) * rz0;
            float x01 = cx0 + Mth.cos(a1) * rx0, z01 = cz0 + Mth.sin(a1) * rz0;
            float x10 = cx1 + Mth.cos(a0) * rx1, z10 = cz1 + Mth.sin(a0) * rz1;
            float x11 = cx1 + Mth.cos(a1) * rx1, z11 = cz1 + Mth.sin(a1) * rz1;
            float u0 = i / (float) sides, u1 = (i + 1) / (float) sides;
            emitDirectedQuad(vc, m,
                    x00, y0, z00, u0, 1.0F,
                    x01, y0, z01, u1, 1.0F,
                    x11, y1, z11, u1, 0.0F,
                    x10, y1, z10, u0, 0.0F,
                    col, flipWinding);
        }
    }

    private static void emitTaperedBox(VertexConsumer vc, Matrix4f m,
                                       float y0, float hx0, float hz0,
                                       float y1, float hx1, float hz1,
                                       int col, boolean flip) {
        // Front (+Z)
        emitDirectedQuad(vc, m, -hx0, y0, hz0, 0, 1, hx0, y0, hz0, 1, 1, hx1, y1, hz1, 1, 0, -hx1, y1, hz1, 0, 0, col, flip);
        // Back (-Z)
        emitDirectedQuad(vc, m, hx0, y0, -hz0, 0, 1, -hx0, y0, -hz0, 1, 1, -hx1, y1, -hz1, 1, 0, hx1, y1, -hz1, 0, 0, col, flip);
        // Right (+X)
        emitDirectedQuad(vc, m, hx0, y0, hz0, 0, 1, hx0, y0, -hz0, 1, 1, hx1, y1, -hz1, 1, 0, hx1, y1, hz1, 0, 0, col, flip);
        // Left (-X)
        emitDirectedQuad(vc, m, -hx0, y0, -hz0, 0, 1, -hx0, y0, hz0, 1, 1, -hx1, y1, hz1, 1, 0, -hx1, y1, -hz1, 0, 0, col, flip);
        // Top (+Y)
        emitDirectedQuad(vc, m, -hx1, y1, hz1, 0, 1, hx1, y1, hz1, 1, 1, hx1, y1, -hz1, 1, 0, -hx1, y1, -hz1, 0, 0, col, flip);
        // Bottom (-Y)
        emitDirectedQuad(vc, m, -hx0, y0, -hz0, 0, 1, hx0, y0, -hz0, 1, 1, hx0, y0, hz0, 1, 0, -hx0, y0, hz0, 0, 0, col, flip);
    }

    private static void emitBox(VertexConsumer vc, Matrix4f m,
                                float x0, float y0, float z0,
                                float x1, float y1, float z1,
                                int col, boolean flip) {
        // Front (+Z)
        emitDirectedQuad(vc, m, x0, y0, z1, 0, 1, x1, y0, z1, 1, 1, x1, y1, z1, 1, 0, x0, y1, z1, 0, 0, col, flip);
        // Back (-Z)
        emitDirectedQuad(vc, m, x1, y0, z0, 0, 1, x0, y0, z0, 1, 1, x0, y1, z0, 1, 0, x1, y1, z0, 0, 0, col, flip);
        // Right (+X)
        emitDirectedQuad(vc, m, x1, y0, z1, 0, 1, x1, y0, z0, 1, 1, x1, y1, z0, 1, 0, x1, y1, z1, 0, 0, col, flip);
        // Left (-X)
        emitDirectedQuad(vc, m, x0, y0, z0, 0, 1, x0, y0, z1, 1, 1, x0, y1, z1, 1, 0, x0, y1, z0, 0, 0, col, flip);
        // Top (+Y)
        emitDirectedQuad(vc, m, x0, y1, z1, 0, 1, x1, y1, z1, 1, 1, x1, y1, z0, 1, 0, x0, y1, z0, 0, 0, col, flip);
        // Bottom (-Y)
        emitDirectedQuad(vc, m, x0, y0, z0, 0, 1, x1, y0, z0, 1, 1, x1, y0, z1, 1, 0, x0, y0, z1, 0, 0, col, flip);
    }

    private static void emitFlatQuadZ(VertexConsumer vc, Matrix4f m,
                                      float cx, float cy, float z, float hx, float hy, int col) {
        emitQuad(vc, m,
                cx - hx, cy - hy, z, 0.0F, 1.0F,
                cx + hx, cy - hy, z, 1.0F, 1.0F,
                cx + hx, cy + hy, z, 1.0F, 0.0F,
                cx - hx, cy + hy, z, 0.0F, 0.0F,
                col);
    }

    private static void emitCrossedGlow(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float r, int col) {
        emitQuad(vc, m, cx - r, cy - r, cz, 0, 1, cx + r, cy - r, cz, 1, 1, cx + r, cy + r, cz, 1, 0, cx - r, cy + r, cz, 0, 0, col);
        emitQuad(vc, m, cx, cy - r, cz - r, 0, 1, cx, cy - r, cz + r, 1, 1, cx, cy + r, cz + r, 1, 0, cx, cy + r, cz - r, 0, 0, col);
    }

    private static void emitDirectedQuad(VertexConsumer vc, Matrix4f m,
                                         float x0, float y0, float z0, float u0, float v0,
                                         float x1, float y1, float z1, float u1, float v1,
                                         float x2, float y2, float z2, float u2, float v2,
                                         float x3, float y3, float z3, float u3, float v3,
                                         int col, boolean flip) {
        if (!flip) {
            emitQuad(vc, m, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3, col);
        } else {
            emitQuad(vc, m, x0, y0, z0, u0, v0, x3, y3, z3, u3, v3, x2, y2, z2, u2, v2, x1, y1, z1, u1, v1, col);
        }
    }

    private static void emitQuad(VertexConsumer vc, Matrix4f m,
                                 float x0, float y0, float z0, float u0, float v0,
                                 float x1, float y1, float z1, float u1, float v1,
                                 float x2, float y2, float z2, float u2, float v2,
                                 float x3, float y3, float z3, float u3, float v3,
                                 int col) {
        emitGradQuad(vc, m,
                x0, y0, z0, u0, v0, col,
                x1, y1, z1, u1, v1, col,
                x2, y2, z2, u2, v2, col,
                x3, y3, z3, u3, v3, col);
    }

    private static void emitGradQuad(VertexConsumer vc, Matrix4f m,
                                     float x0, float y0, float z0, float u0, float v0, int c0,
                                     float x1, float y1, float z1, float u1, float v1, int c1,
                                     float x2, float y2, float z2, float u2, float v2, int c2,
                                     float x3, float y3, float z3, float u3, float v3, int c3) {
        Vector3f p = new Vector3f();
        m.transformPosition(x0, y0, z0, p);
        vc.addVertex(p.x, p.y, p.z).setColor(c0).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        m.transformPosition(x1, y1, z1, p);
        vc.addVertex(p.x, p.y, p.z).setColor(c1).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        m.transformPosition(x2, y2, z2, p);
        vc.addVertex(p.x, p.y, p.z).setColor(c2).setUv(u2, v2)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        m.transformPosition(x3, y3, z3, p);
        vc.addVertex(p.x, p.y, p.z).setColor(c3).setUv(u3, v3)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }
}
