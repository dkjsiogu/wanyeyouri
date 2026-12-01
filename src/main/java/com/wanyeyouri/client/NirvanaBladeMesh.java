package com.wanyeyouri.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * 「万业有日涅槃无枝」精修版一体化 3D 武器网格与动态渲染器。
 *
 * <p>严格对齐漫画《日月同错》原图的核心结构与视觉张力：</p>
 * <ul>
 *   <li>无缝贯通的炭黑握把 → 狂草焦黑枯枝护手（带品红微光脉点） → 笔直刚劲的绯红/朱红/橙金/白热燃烧木干；</li>
 *   <li>左右错落、顺势向上舔舐的粗壮燃烧剥裂残枝；</li>
 *   <li>与主干浑然一体无缝劈裂的 3D 立体纯白炽热「捧日枯枝笼」（非对称苍劲折角 + 参差冲天白锋）；</li>
 *   <li>日腔内饱满滚烫的绯红→亮橙热光腔 + 悬空缓慢自转的清晰大金色飞白螺旋【日】（零重影、360°立体发光）。</li>
 * </ul>
 */
public final class NirvanaBladeMesh {
    public static final float SUN_CX = 0.0F;
    public static final float SUN_CY = 38.6F;
    public static final float SUN_CZ = 0.0F;

    private static final ResourceLocation TEX_TRUNK = tex("blade_trunk_molten.png");
    private static final ResourceLocation TEX_BARK = tex("charred_bark.png");
    private static final ResourceLocation TEX_WHITE_BRANCH = tex("white_branch_glow.png");
    private static final ResourceLocation TEX_SUN_SPIRAL = tex("sun_spiral_core.png");
    private static final ResourceLocation TEX_SOFT_GLOW = tex("soft_glow.png");
    private static final ResourceLocation TEX_FLAME_WISP = tex("flame_wisp.png");
    private static final ResourceLocation TEX_OUTLINE = tex("outline.png");

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private NirvanaBladeMesh() {
    }

    /** 渲染整把「万业有日涅槃无枝」（charge ∈ [0, 1] 为蓄力解放强度）。 */
    public static void render(PoseStack pose, MultiBufferSource buffer, float ticks, float charge) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        Matrix4f m = pose.last().pose();

        // ------------------------------------------------------------------
        // Pass 1：不透明 3D 实体主体（写深度，绝对立体无穿帮）
        // ------------------------------------------------------------------
        // 1A. 一体化连续燃烧枯木巨刃主干（握把 -4.2 → 无缝锥化汇入白枝分叉 +31.6）
        VertexConsumer trunkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_TRUNK));
        renderMainTrunk(trunkVc, m, false);
        renderTrunkSideBranches(trunkVc, m);

        // 1B. 国漫黑墨轮廓壳（仅覆盖中下段 y < 23.5，上段金白无黑边）
        VertexConsumer outlineVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
        renderMainTrunk(outlineVc, m, true);

        // 1C. 垂落枯根须 & 护手水墨狂草焦黑枯枝爆 & 刃根盘爬黑枝
        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        renderHangingRoots(barkVc, m, ticks);
        renderGuardBranches(barkVc, m, ticks);
        renderClimbingCharBranches(barkVc, m);

        // 1D. 核心灵魂：3D 立体纯白炽热「捧日枯枝笼」
        VertexConsumer whiteVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_WHITE_BRANCH));
        renderWhiteBranchCage(whiteVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 2：日腔饱满赤红火焰底（Translucent，保证暗夜/灰墙下日腔依然炽红充盈！）
        // ------------------------------------------------------------------
        VertexConsumer redCavityVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("sun_cavity_base", TEX_SOFT_GLOW));
        renderSunCavityBase(redCavityVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 3：日腔炽橙加性辉光 + 冠顶金耀天光 + 护手猩红背光（Additive）
        // ------------------------------------------------------------------
        VertexConsumer addGlowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("sun_cavity_add", TEX_SOFT_GLOW));
        renderAtmosphericGlows(addGlowVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 4：悬空缓慢自转的清晰大金色飞白螺旋【日】（Translucent，无原子重影！）
        // ------------------------------------------------------------------
        VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("sun_core", TEX_SUN_SPIRAL));
        renderFloatingSun(sunVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 5：动态轻盈上升火丝 + 上升金白火星 + 护手品红光点（Additive）
        // ------------------------------------------------------------------
        VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("flame_wisps", TEX_FLAME_WISP));
        renderDynamicWisps(wispVc, m, ticks, charge);

        VertexConsumer sparkVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("sparks_and_veins", TEX_SOFT_GLOW));
        renderSparksAndVeinDots(sparkVc, m, ticks, charge);

        pose.popPose();
    }

    // =========================================================================
    // 1. 一体化连续燃烧巨刃主干（握把 y=-4.2 → 无缝锥化汇入白枝分叉 y=+32.4）
    // =========================================================================
    private static void renderMainTrunk(VertexConsumer vc, Matrix4f m, boolean outline) {
        final float yMin = -4.2F;
        final float yMax = 32.4F;
        final int rings = outline ? 40 : 60;
        final int sides = 18;
        final float endY = outline ? 23.8F : yMax;

        float[][][] pts = new float[rings + 1][sides][3];
        float[][][] nrm = new float[rings + 1][sides][3];
        float[] ys = new float[rings + 1];

        for (int r = 0; r <= rings; r++) {
            float frac = r / (float) rings;
            float y = Mth.lerp(frac, yMin, endY);
            ys[r] = y;
            float[] prof = trunkProfile(y);
            float rx = prof[0], rz = prof[1], cx = prof[2], cz = prof[3];

            float outlineGrow = outline
                    ? 0.145F * (1.0F - smoothstep(16.5F, 23.8F, y))
                    : 0.0F;

            float twist = 0.20F * (y - yMin) / (yMax - yMin);

            for (int j = 0; j < sides; j++) {
                float theta = (float) (2.0 * Math.PI * j / sides);
                float sn = Mth.sin(theta);
                float cs = Mth.cos(theta);

                float bladeFactor = smoothstep(4.5F, 9.5F, y);
                float superExp = Mth.lerp(bladeFactor, 1.0F, 0.85F);
                float sx = (float) (Math.signum(sn) * Math.pow(Math.abs(sn), superExp));
                float sz = (float) (Math.signum(cs) * Math.pow(Math.abs(cs), 1.06F));

                float barkGroove = 1.0F
                        + 0.060F * Mth.sin(theta * 5.0F + y * 0.28F + twist)
                        + 0.035F * Mth.sin(theta * 3.0F - y * 0.19F + 1.2F);

                float px = cx + rx * sx * barkGroove;
                float pz = cz + rz * sz * barkGroove;

                float nx = sx / Math.max(rx, 0.2F);
                float nz = sz / Math.max(rz, 0.2F);
                float nl = Mth.sqrt(nx * nx + nz * nz);
                if (nl < 1e-4F) { nx = 0.0F; nz = 1.0F; nl = 1.0F; }
                nx /= nl;
                nz /= nl;

                pts[r][j][0] = px + nx * outlineGrow;
                pts[r][j][1] = y;
                pts[r][j][2] = pz + nz * outlineGrow;
                nrm[r][j][0] = nx;
                nrm[r][j][1] = 0.0F;
                nrm[r][j][2] = nz;
            }
        }

        for (int r = 0; r < rings; r++) {
            float v0 = Mth.clamp(1.0F - (ys[r] - yMin) / (30.2F - yMin), 0.005F, 0.995F);
            float v1 = Mth.clamp(1.0F - (ys[r + 1] - yMin) / (30.2F - yMin), 0.005F, 0.995F);
            float selfLit0 = smoothstep(5.0F, 21.0F, ys[r]);
            float selfLit1 = smoothstep(5.0F, 21.0F, ys[r + 1]);

            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                float u0 = j / (float) sides;
                float u1 = (j + 1) / (float) sides;

                if (outline) {
                    emitV(vc, m, pts[r][j], 0.5F, 0.5F, nrm[r][j], 10, 5, 8, 255);
                    emitV(vc, m, pts[r + 1][j], 0.5F, 0.5F, nrm[r + 1][j], 10, 5, 8, 255);
                    emitV(vc, m, pts[r + 1][j2], 0.5F, 0.5F, nrm[r + 1][j2], 10, 5, 8, 255);
                    emitV(vc, m, pts[r][j2], 0.5F, 0.5F, nrm[r][j2], 10, 5, 8, 255);
                } else {
                    float s00 = Mth.lerp(selfLit0, BladeShade.lit(nrm[r][j][0], 0.1F, nrm[r][j][2], 0.72F, 1.08F), 1.0F);
                    float s01 = Mth.lerp(selfLit0, BladeShade.lit(nrm[r][j2][0], 0.1F, nrm[r][j2][2], 0.72F, 1.08F), 1.0F);
                    float s11 = Mth.lerp(selfLit1, BladeShade.lit(nrm[r + 1][j2][0], 0.1F, nrm[r + 1][j2][2], 0.72F, 1.08F), 1.0F);
                    float s10 = Mth.lerp(selfLit1, BladeShade.lit(nrm[r + 1][j][0], 0.1F, nrm[r + 1][j][2], 0.72F, 1.08F), 1.0F);

                    emitV(vc, m, pts[r][j], u0, v0, nrm[r][j], toByte(s00), toByte(s00), toByte(s00), 255);
                    emitV(vc, m, pts[r][j2], u1, v0, nrm[r][j2], toByte(s01), toByte(s01), toByte(s01), 255);
                    emitV(vc, m, pts[r + 1][j2], u1, v1, nrm[r + 1][j2], toByte(s11), toByte(s11), toByte(s11), 255);
                    emitV(vc, m, pts[r + 1][j], u0, v1, nrm[r + 1][j], toByte(s10), toByte(s10), toByte(s10), 255);
                }
            }
        }

        // 底端封口（顶端自然收成极细尖锥汇入托日白针，再无平顶接缝！）
        if (!outline) {
            float[] botC = {0.0F, yMin, 0.0F};
            float[] dn = {0, -1, 0};
            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                emitV(vc, m, botC, 0.5F, 0.99F, dn, 180, 180, 180, 255);
                emitV(vc, m, pts[0][j2], 0.5F, 0.99F, dn, 180, 180, 180, 255);
                emitV(vc, m, pts[0][j], 0.5F, 0.99F, dn, 180, 180, 180, 255);
                emitV(vc, m, pts[0][j], 0.5F, 0.99F, dn, 180, 180, 180, 255);
            }
        }
    }

    /** 主干连续截面剖面 {rx, rz, cx, cz}：顶端丝滑锥化收尖，与左右白枝无缝融合！ */
    private static float[] trunkProfile(float y) {
        float rx, rz;
        if (y < 2.6F) {
            float t = (y + 4.2F) / 6.8F;
            rx = Mth.lerp(t, 0.78F, 0.92F) + 0.05F * Mth.sin(y * 1.6F);
            rz = Mth.lerp(t, 0.74F, 0.88F);
        } else if (y < 7.0F) {
            float t = smoothstep(2.6F, 7.0F, y);
            rx = Mth.lerp(t, 0.92F, 1.92F);
            rz = Mth.lerp(t, 0.88F, 1.14F);
        } else if (y < 27.6F) {
            float t = (y - 7.0F) / 20.6F;
            rx = Mth.lerp(t, 1.92F, 1.56F) + 0.11F * Mth.sin(t * (float) Math.PI * 2.4F);
            rz = Mth.lerp(t, 1.14F, 0.80F);
        } else {
            // 顶端自然收细为托日白针基部，彻底消灭平顶台阶！
            float t = smoothstep(27.6F, 32.4F, y);
            rx = Mth.lerp(t, 1.56F, 0.18F);
            rz = Mth.lerp(t, 0.80F, 0.16F);
        }
        float cx = 0.10F * Mth.sin(y * 0.21F + 0.35F) * smoothstep(2.0F, 8.0F, y);
        float cz = 0.05F * Mth.cos(y * 0.18F) * smoothstep(2.0F, 8.0F, y);
        return new float[]{rx, rz, cx, cz};
    }

    // =========================================================================
    // 2. 刃身两侧粗壮错落的燃烧剥裂残枝（打破对称胡须感，还原图3动势！）
    // =========================================================================
    private static void renderTrunkSideBranches(VertexConsumer vc, Matrix4f m) {
        // {side(+1/-1), yStart, zStart, outX, riseY, zDrift, baseR, curlIn}
        float[][] specs = {
                {-1.0F,  8.6F,  0.22F, 2.75F, 5.8F,  0.55F, 0.62F, -0.35F},
                { 1.0F, 10.8F, -0.25F, 3.15F, 6.8F, -0.60F, 0.66F,  0.25F},
                {-1.0F, 14.4F, -0.18F, 2.90F, 6.4F, -0.50F, 0.58F,  0.30F},
                { 1.0F, 17.8F,  0.22F, 2.55F, 5.8F,  0.48F, 0.52F, -0.20F},
                {-1.0F, 19.6F,  0.24F, 3.25F, 7.2F,  0.52F, 0.56F, -0.40F},
                { 1.0F, 22.8F, -0.20F, 3.10F, 6.5F, -0.45F, 0.54F,  0.35F},
                {-1.0F, 24.8F, -0.15F, 3.40F, 6.8F, -0.35F, 0.52F,  0.20F},
                { 1.0F, 26.2F,  0.15F, 3.20F, 6.2F,  0.35F, 0.50F, -0.25F},
                // 前后立体翘裂木皮
                { 0.35F, 12.6F,  0.92F, 0.85F, 5.2F,  1.95F, 0.44F,  0.15F},
                {-0.35F, 16.5F, -0.88F,-0.80F, 5.4F, -1.90F, 0.42F, -0.15F},
                { 0.25F, 22.0F,  0.75F, 0.65F, 4.8F,  1.70F, 0.38F,  0.10F},
        };
        for (int i = 0; i < specs.length; i++) {
            float[] s = specs[i];
            float side = s[0], y0 = s[1], z0 = s[2], ox = s[3], ry = s[4], zd = s[5], r0 = s[6], curl = s[7];
            float[] prof = trunkProfile(y0);
            float bx = prof[2] + (Math.abs(side) > 0.5F ? Math.signum(side) * (prof[0] * 0.65F) : side);
            float sx = Math.abs(side) > 0.5F ? Math.signum(side) * ox : ox;

            // 带凌厉折角的燃烧枯木剥裂枝（基部嵌进主干，无缝生长！）
            float[][] pts = {
                    {bx * 0.72F, y0 - 0.6F, z0 * 0.6F},
                    {bx + sx * 0.48F, y0 + ry * 0.25F, z0 + zd * 0.42F},
                    {bx + sx * 0.92F, y0 + ry * 0.62F, z0 + zd * 0.82F},
                    {bx + sx * (0.98F + curl * 0.25F), y0 + ry * 1.02F, z0 + zd * 1.05F},
            };
            float[] rad = {r0, r0 * 0.66F, r0 * 0.32F, 0.035F};
            emitHeightMappedTube(vc, m, pts, rad, 7, 4, -4.2F, 30.2F, 255, 255, 255);

            // 主分杈：外斜分枝
            float[] mid = pts[1];
            float[][] twig = {
                    mid,
                    {mid[0] + sx * 0.52F, mid[1] + ry * 0.34F, mid[2] + zd * 0.38F},
                    {mid[0] + sx * 0.72F, mid[1] + ry * 0.70F, mid[2] + zd * 0.55F},
            };
            emitHeightMappedTube(vc, m, twig, new float[]{r0 * 0.45F, r0 * 0.22F, 0.025F}, 5, 3, -4.2F, 30.2F, 255, 255, 255);
        }
    }

    // =========================================================================
    // 3. 垂落枯根须（y = -3.6 .. -9.2）
    // =========================================================================
    private static void renderHangingRoots(VertexConsumer vc, Matrix4f m, float ticks) {
        float[][] roots = {
                {-0.45F,  0.22F, -1.85F,  0.65F, 4.6F, 0.0F},
                { 0.48F, -0.18F,  1.90F, -0.55F, 5.0F, 1.3F},
                {-0.18F, -0.42F, -0.95F, -1.55F, 5.4F, 2.6F},
                { 0.22F,  0.40F,  1.00F,  1.45F, 4.3F, 3.9F},
                { 0.02F,  0.05F, -0.35F,  0.25F, 5.7F, 5.1F},
                {-0.52F, -0.12F, -2.35F, -0.30F, 3.8F, 0.8F},
                { 0.50F,  0.15F,  2.25F,  0.45F, 4.0F, 4.2F},
        };
        for (int i = 0; i < roots.length; i++) {
            float[] r = roots[i];
            float sway = 0.10F * Mth.sin(ticks * 0.06F + r[5]);
            float y0 = -3.65F;
            float[][] pts = {
                    {r[0], y0, r[1]},
                    {r[0] + r[2] * 0.42F, y0 - r[4] * 0.36F, r[1] + r[3] * 0.42F},
                    {r[0] + r[2] * 0.82F + sway, y0 - r[4] * 0.74F, r[1] + r[3] * 0.78F},
                    {r[0] + r[2] * 0.65F + sway * 1.4F, y0 - r[4], r[1] + r[3] * 0.62F},
            };
            float[] rad = {0.28F, 0.17F, 0.10F, 0.04F};
            emitSolidTube(vc, m, pts, rad, 6, 4, 210, 195, 200, 0.65F);
        }
    }

    // =========================================================================
    // 4. 护手「水墨狂草」焦黑枯枝爆（更狂野粗细对比，还原图1/图3/图5手部黑枝！）
    // =========================================================================
    private static void renderGuardBranches(VertexConsumer vc, Matrix4f m, float ticks) {
        float[][] mainGuard = {
                // 左右两翼极具爆发力的狂野主黑枝
                {  0.0F, 4.4F, 7.6F, 5.4F, 0.52F, 1.2F},
                {180.0F, 4.7F, 8.0F, 5.8F, 0.54F, 1.3F},
                { 16.0F, 5.3F, 6.4F, 6.8F, 0.44F, 1.1F},
                {164.0F, 5.1F, 6.8F, 6.4F, 0.44F, 1.1F},
                {-22.0F, 4.1F, 6.2F, 3.6F, 0.40F, 0.8F},
                {202.0F, 4.0F, 6.5F, 3.9F, 0.42F, 0.8F},
                // 向下反勾的狂野根枝
                {-10.0F, 3.3F, 5.0F, -1.8F, 0.36F, -0.5F},
                {190.0F, 3.4F, 5.4F, -2.0F, 0.36F, -0.5F},
                // 前后立体方向（±Z）
                { 78.0F, 4.6F, 4.4F, 5.0F, 0.38F, 0.9F},
                {108.0F, 4.4F, 4.1F, 4.2F, 0.35F, 0.8F},
                {255.0F, 4.7F, 4.5F, 5.2F, 0.38F, 0.9F},
                {288.0F, 4.3F, 4.0F, 4.0F, 0.35F, 0.8F},
        };

        for (int i = 0; i < mainGuard.length; i++) {
            float[] g = mainGuard[i];
            float ang = (float) Math.toRadians(g[0]);
            float dx = Mth.cos(ang), dz = Mth.sin(ang);
            float px = -dz, pz = dx;
            float y0 = g[1], len = g[2], rise = g[3], r0 = g[4], curl = g[5];
            float jitter = Mth.sin(i * 2.31F) * 0.65F;
            float breath = 0.05F * Mth.sin(ticks * 0.05F + i * 1.1F);

            float[][] pts = {
                    {dx * 0.75F, y0, dz * 0.75F},
                    {dx * (0.9F + len * 0.38F) + px * jitter * 0.45F, y0 + rise * 0.22F, dz * (0.9F + len * 0.38F) + pz * jitter * 0.45F},
                    {dx * (0.9F + len * 0.74F) - px * jitter * 0.35F, y0 + rise * 0.62F, dz * (0.9F + len * 0.74F) - pz * jitter * 0.35F},
                    {dx * (0.9F + len * 0.98F) + px * (jitter * 0.55F + breath), y0 + rise * 1.06F + curl * 0.75F, dz * (0.9F + len * 0.98F) + pz * jitter * 0.55F},
            };
            float[] rad = {r0, r0 * 0.64F, r0 * 0.28F, 0.028F};
            emitSolidTube(vc, m, pts, rad, 7, 4, 210, 195, 200, 0.65F);

            // 二级枯枝分杈
            for (int f = 0; f < 2; f++) {
                float[] anchor = pts[f == 0 ? 1 : 2];
                float sideSign = ((i + f) % 2 == 0) ? 1.0F : -1.0F;
                float flen = len * (f == 0 ? 0.45F : 0.32F);
                float frise = rise * (f == 0 ? 0.50F : 0.38F) + 0.9F;
                float fdx = dx * 0.68F + px * sideSign * 0.68F;
                float fdz = dz * 0.68F + pz * sideSign * 0.68F;
                float[][] sub = {
                        anchor,
                        {anchor[0] + fdx * flen * 0.55F, anchor[1] + frise * 0.42F, anchor[2] + fdz * flen * 0.55F},
                        {anchor[0] + fdx * flen, anchor[1] + frise, anchor[2] + fdz * flen},
                };
                float fr = r0 * (f == 0 ? 0.46F : 0.28F);
                emitSolidTube(vc, m, sub, new float[]{fr, fr * 0.46F, 0.022F}, 5, 3, 205, 190, 195, 0.65F);

                // 三级细刺枝
                if (f == 0 && i < 8) {
                    float[] a2 = sub[1];
                    float[][] sub2 = {
                            a2,
                            {a2[0] + (fdx * 0.38F - px * sideSign * 0.52F) * flen * 0.55F, a2[1] + frise * 0.58F, a2[2] + (fdz * 0.38F - pz * sideSign * 0.52F) * flen * 0.55F},
                    };
                    emitSolidTube(vc, m, sub2, new float[]{fr * 0.44F, 0.018F}, 4, 2, 200, 185, 190, 0.65F);
                }
            }
        }
    }

    private static void renderClimbingCharBranches(VertexConsumer vc, Matrix4f m) {
        float[][] climbs = {
                { 0.35F,  1.25F, 4.0F, 15.8F, 0.28F},
                {-0.45F, -1.35F, 4.2F, 16.5F, 0.28F},
                { 2.70F,  1.90F, 4.4F, 15.2F, 0.25F},
                {-2.60F, -1.80F, 4.1F, 14.5F, 0.25F},
        };
        for (int c = 0; c < climbs.length; c++) {
            float[] cl = climbs[c];
            int n = 6;
            float[][] pts = new float[n][3];
            float[] rad = new float[n];
            for (int k = 0; k < n; k++) {
                float t = k / (float) (n - 1);
                float y = Mth.lerp(t, cl[2], cl[3]);
                float th = Mth.lerp(t, cl[0], cl[1]) + 0.18F * Mth.sin(t * 7.0F + c * 1.9F);
                float[] prof = trunkProfile(y);
                float rOff = 1.03F;
                pts[k][0] = prof[2] + prof[0] * rOff * Mth.sin(th);
                pts[k][1] = y;
                pts[k][2] = prof[3] + prof[1] * rOff * Mth.cos(th);
                rad[k] = cl[4] * (1.0F - 0.88F * t) + 0.025F;
            }
            emitSolidTube(vc, m, pts, rad, 5, 3, 210, 195, 200, 0.65F);
        }
    }

    // =========================================================================
    // 5. 核心灵魂：无缝生长、苍劲非对称的 3D「纯白炽热捧日枯枝笼」
    // =========================================================================
    private static void renderWhiteBranchCage(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float shimmer = 0.14F + 0.16F * charge;

        // ----- (A) 左右两条苍劲粗壮的捧日白热主巨臂（根部下插至 y=26.6 与主干浑然一体！）-----
        for (int side = -1; side <= 1; side += 2) {
            float s = (float) side;
            // 打破死板镜像：左右在高度与折角上自然错落（左略高挺、右略外展）
            float asymY = side < 0 ? 0.65F : -0.45F;
            float asymX = side < 0 ? -0.18F : 0.28F;
            float w1 = shimmer * Mth.sin(ticks * 0.22F + s * 1.4F);
            float w2 = shimmer * Mth.sin(ticks * 0.31F + s * 2.7F + 0.8F);

            float[][] arm = {
                    {s * 0.42F, 26.6F, 0.00F},                          // 深嵌主干，彻底无缝！
                    {s * 1.38F, 29.2F, 0.02F},
                    {s * (3.65F + asymX), 32.4F + asymY * 0.4F, s * 0.18F},
                    {s * (5.25F + asymX), 36.4F + asymY * 0.5F, s * 0.26F},
                    {s * (5.05F + asymX), 41.2F + asymY * 0.5F, -s * 0.14F},
                    {s * (3.25F + asymX * 0.5F), 45.6F + asymY, -s * 0.16F},
                    {s * 2.10F + w1, 50.0F + asymY * 1.1F, 0.06F},
                    {s * (side < 0 ? 1.55F : 1.95F) + w2, side < 0 ? 54.4F : 53.6F, 0.0F},
            };
            float[] armRad = {1.16F, 1.02F, 0.86F, 0.72F, 0.62F, 0.48F, 0.28F, 0.04F};
            emitSolidTube(vc, m, arm, armRad, 9, 4, 255, 255, 255, 1.0F);

            // 冠顶参差直立冲天白锋（还原图3顶部那几道如剑似焰的笔直冲天纯白尖柱！）
            float[][] spire1 = {
                    {s * (3.70F + asymX * 0.6F), 44.0F + asymY * 0.6F, -s * 0.14F},
                    {s * 3.15F, 47.8F, 0.10F},
                    {s * 3.30F + w2 * 0.8F, 51.6F, 0.14F},
                    {s * 2.95F + w1 * 1.1F, side < 0 ? 53.8F : 55.2F, 0.08F},
            };
            emitSolidTube(vc, m, spire1, new float[]{0.44F, 0.34F, 0.20F, 0.032F}, 7, 3, 255, 255, 255, 1.0F);

            float[][] innerNeedle = {
                    {s * 2.35F, 47.0F + asymY * 0.5F, 0.0F},
                    {s * 1.25F, 50.2F, 0.05F},
                    {s * 0.95F + w2, side < 0 ? 53.5F : 52.6F, 0.0F},
            };
            emitSolidTube(vc, m, innerNeedle, new float[]{0.32F, 0.20F, 0.028F}, 6, 3, 255, 255, 255, 1.0F);

            // 外侧狂野折转枯枝分杈（带国漫白电/火树杈骨感）
            float[][][] outerTwigs = {
                    {
                            {s * (3.10F + asymX * 0.4F), 31.4F, s * 0.15F},
                            {s * 5.85F, 33.6F + asymY * 0.5F, s * 0.45F},
                            {s * 7.25F, 36.8F + asymY * 0.5F, s * 0.68F},
                            {s * 7.80F + w1, 39.2F + asymY, s * 0.74F},
                    },
                    {
                            {s * (5.20F + asymX), 37.2F, s * 0.18F},
                            {s * 6.80F, 40.4F - asymY * 0.4F, -s * 0.36F},
                            {s * 7.45F, 43.8F - asymY * 0.3F, -s * 0.56F},
                            {s * 7.05F + w2, 46.8F, -s * 0.60F},
                    },
                    {
                            {s * (4.70F + asymX * 0.8F), 42.2F, -s * 0.14F},
                            {s * 5.90F, 45.4F + asymY * 0.4F, s * 0.40F},
                            {s * 6.05F + w1, 48.8F + asymY * 0.5F, s * 0.54F},
                            {s * 5.45F + w2, 51.6F + asymY * 0.5F, s * 0.48F},
                    },
                    {
                            {s * 2.85F, 47.0F, 0.05F},
                            {s * 4.25F, 49.6F, -s * 0.26F},
                            {s * 4.55F + w2, 52.4F, -s * 0.30F},
                    },
            };
            float[][] outerRads = {
                    {0.52F, 0.32F, 0.16F, 0.028F},
                    {0.46F, 0.28F, 0.14F, 0.026F},
                    {0.38F, 0.24F, 0.11F, 0.024F},
                    {0.28F, 0.14F, 0.022F},
            };
            for (int k = 0; k < outerTwigs.length; k++) {
                emitSolidTube(vc, m, outerTwigs[k], outerRads[k], 6, 3, 255, 255, 255, 1.0F);
                float[] base = outerTwigs[k][1];
                float[][] micro = {
                        base,
                        {base[0] + s * 1.25F, base[1] + 1.55F, base[2] + (k % 2 == 0 ? 0.55F : -0.55F)},
                        {base[0] + s * 1.55F + w2 * 0.5F, base[1] + 3.25F, base[2] + (k % 2 == 0 ? 0.78F : -0.78F)},
                };
                emitSolidTube(vc, m, micro, new float[]{outerRads[k][1] * 0.68F, 0.09F, 0.020F}, 5, 2, 255, 255, 255, 1.0F);
            }

            // 日腔底部内侧托日棘芽（还原图3太阳下方白弧内侧生出的小尖刺！）
            float[][] innerThorn1 = {
                    {s * 2.45F, 31.0F, 0.05F},
                    {s * 1.70F, 33.0F, 0.12F},
                    {s * 1.42F, 34.8F, 0.08F},
            };
            emitSolidTube(vc, m, innerThorn1, new float[]{0.32F, 0.16F, 0.024F}, 5, 2, 255, 255, 255, 1.0F);

            float[][] innerThorn2 = {
                    {s * 4.55F, 34.8F, 0.0F},
                    {s * 3.45F, 36.0F, 0.08F},
                    {s * 3.15F, 37.3F, 0.05F},
            };
            emitSolidTube(vc, m, innerThorn2, new float[]{0.26F, 0.12F, 0.022F}, 5, 2, 255, 255, 255, 1.0F);
        }

        // 中轴正下方无缝延续主干锥顶的托日白针
        float[][] bottomPin = {
                {0.0F, 29.8F, 0.0F},
                {0.08F, 32.6F, 0.05F},
                {0.0F, 35.0F, 0.0F},
        };
        emitSolidTube(vc, m, bottomPin, new float[]{0.36F, 0.16F, 0.024F}, 6, 3, 255, 255, 255, 1.0F);

        // ----- (B) 3D 立体前后环抱次级弧枝（留出正背大日视窗，侧面/斜视 360° 立体震撼！）-----
        float[][] quadDirs = {
                { 0.74F,  0.67F},
                {-0.74F,  0.67F},
                { 0.74F, -0.67F},
                {-0.74F, -0.67F},
        };
        for (int q = 0; q < quadDirs.length; q++) {
            float dx = quadDirs[q][0], dz = quadDirs[q][1];
            float w = shimmer * Mth.sin(ticks * 0.26F + q * 1.7F);
            float[][] rib = {
                    {dx * 0.75F, 27.4F, dz * 0.45F},
                    {dx * 3.15F, 32.2F, dz * 2.25F},
                    {dx * 4.35F, 37.2F, dz * 3.25F},
                    {dx * 3.90F, 42.0F, dz * 2.75F},
                    {dx * 2.45F, 46.6F, dz * 1.55F},
                    {dx * 1.55F + w, 51.0F + (q % 2) * 1.6F, dz * 0.90F},
            };
            float[] rad = {0.64F, 0.50F, 0.40F, 0.34F, 0.22F, 0.032F};
            emitSolidTube(vc, m, rib, rad, 7, 3, 255, 254, 248, 1.0F);

            float[] a = rib[2];
            float[][] sideTwig = {
                    a,
                    {a[0] + dx * 1.65F, a[1] + 2.9F, a[2] + dz * 1.85F},
                    {a[0] + dx * 1.95F + w, a[1] + 6.0F, a[2] + dz * 2.25F},
            };
            emitSolidTube(vc, m, sideTwig, new float[]{0.28F, 0.14F, 0.024F}, 5, 2, 255, 254, 248, 1.0F);
        }
    }

    // =========================================================================
    // 6A. 日腔饱满赤红火焰底（Translucent，填充纯白枝笼内腔，360° 无交叉折线！）
    // =========================================================================
    private static void renderSunCavityBase(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float pulse = 1.0F + 0.04F * Mth.sin(ticks * 0.13F) + 0.14F * charge;
        float[][] cam = cameraBasisInModelSpace(m);
        float[] right = cam[0];
        // 日腔沿武器自身 +Y 拉长（柱形/椭圆腔），横向随视线旋转，永远完美贴合白枝弧腔且零交叉硬线！
        float[] up = {0.0F, 1.0F, 0.0F};
        emitOrientedGlow(vc, m, SUN_CX, SUN_CY + 0.6F, SUN_CZ, right, up,
                10.6F * pulse, 17.8F * pulse, 226, 20, 16, (int) (215 + 32 * charge));
        emitOrientedGlow(vc, m, SUN_CX, SUN_CY, SUN_CZ, right, up,
                9.2F * pulse, 11.8F * pulse, 252, 74, 20, (int) (198 + 42 * charge));
    }

    // =========================================================================
    // 6B. 冠顶金耀天光 + 护手猩红雾 + 日腔亮橙加性晕（Additive）
    // =========================================================================
    private static void renderAtmosphericGlows(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float pulse = 1.0F + 0.05F * Mth.sin(ticks * 0.14F) + 0.18F * charge;
        float[][] cam = cameraBasisInModelSpace(m);
        float[] right = cam[0];
        float[] upAxis = {0.0F, 1.0F, 0.0F};

        // 日腔亮橙金加性热芒
        emitOrientedGlow(vc, m, SUN_CX, SUN_CY, SUN_CZ, right, upAxis, 11.0F * pulse, 13.0F * pulse, 255, 102, 24, (int) (118 + 52 * charge));

        // 冠顶神圣金黄日耀天光（还原图3顶部金黄天光！）
        emitOrientedGlow(vc, m, 0.0F, 49.4F, 0.0F, right, upAxis, 13.4F * pulse, 16.0F * pulse, 255, 198, 48, (int) (132 + 55 * charge));
        emitOrientedGlow(vc, m, 0.0F, 52.2F, 0.0F, right, upAxis, 8.8F * pulse, 10.6F * pulse, 255, 238, 138, (int) (88 + 46 * charge));

        // 刃身中上段暖红空气辉光
        emitOrientedGlow(vc, m, 0.0F, 22.0F, 0.0F, right, upAxis, 7.6F * pulse, 19.0F, 245, 52, 26, (int) (50 + 32 * charge));

        // 护手枯枝背后的绯红/品红血色光雾（图2/图3手部背光）
        emitOrientedGlow(vc, m, 0.0F, 5.2F, 0.0F, right, upAxis, 13.5F, 9.5F, 214, 16, 72, (int) (82 + 38 * charge));
    }

    // =========================================================================
    // 7. 悬空缓慢自转的 360° 球形清晰大金色飞白螺旋【日】（零重影、永不压扁！）
    // =========================================================================
    private static void renderFloatingSun(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float pulse = 1.0F + 0.035F * Mth.sin(ticks * 0.16F) + 0.12F * charge;
        float radius = 4.65F * pulse;
        float spinRad = (float) Math.toRadians(ticks * (1.2F + 4.8F * charge));

        // 求出模型空间中严格垂直于视线的 (camRight, camUp) 基向量，并绕视线轴平滑自转！
        float[][] cam = cameraBasisInModelSpace(m);
        float[] cr = cam[0];
        float[] cu = cam[1];
        float cs = Mth.cos(spinRad), sn = Mth.sin(spinRad);

        float rx = cr[0] * cs + cu[0] * sn;
        float ry = cr[1] * cs + cu[1] * sn;
        float rz = cr[2] * cs + cu[2] * sn;

        float ux = -cr[0] * sn + cu[0] * cs;
        float uy = -cr[1] * sn + cu[1] * cs;
        float uz = -cr[2] * sn + cu[2] * cs;

        float x0 = SUN_CX + (-rx - ux) * radius, y0 = SUN_CY + (-ry - uy) * radius, z0 = SUN_CZ + (-rz - uz) * radius;
        float x1 = SUN_CX + ( rx - ux) * radius, y1 = SUN_CY + ( ry - uy) * radius, z1 = SUN_CZ + ( rz - uz) * radius;
        float x2 = SUN_CX + ( rx + ux) * radius, y2 = SUN_CY + ( ry + uy) * radius, z2 = SUN_CZ + ( rz + uz) * radius;
        float x3 = SUN_CX + (-rx + ux) * radius, y3 = SUN_CY + (-ry + uy) * radius, z3 = SUN_CZ + (-rz + uz) * radius;

        emitQuadSimple(vc, m,
                x0, y0, z0, 0.0F, 1.0F,
                x1, y1, z1, 1.0F, 1.0F,
                x2, y2, z2, 1.0F, 0.0F,
                x3, y3, z3, 0.0F, 0.0F,
                255, 255, 255, 255);
    }

    /** 求出当前渲染视角在模型本地空间中的 {screenRight, screenUp} 单位正交基向量。 */
    private static float[][] cameraBasisInModelSpace(Matrix4f modelMat) {
        try {
            Matrix4f inv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(modelMat).invert();
            Vector4f r = new Vector4f(1.0F, 0.0F, 0.0F, 0.0F).mul(inv);
            Vector4f u = new Vector4f(0.0F, 1.0F, 0.0F, 0.0F).mul(inv);
            return new float[][]{
                    normalize3(new float[]{r.x, r.y, r.z}),
                    normalize3(new float[]{u.x, u.y, u.z})
            };
        } catch (Throwable ignored) {
            return new float[][]{{1, 0, 0}, {0, 1, 0}};
        }
    }

    private static void emitOrientedGlow(VertexConsumer vc, Matrix4f m,
                                         float cx, float cy, float cz,
                                         float[] right, float[] up, float w, float h,
                                         int r, int g, int b, int a) {
        if (a <= 0) return;
        float hw = w * 0.5F, hh = h * 0.5F;
        float rx = right[0] * hw, ry = right[1] * hw, rz = right[2] * hw;
        float ux = up[0] * hh, uy = up[1] * hh, uz = up[2] * hh;
        emitQuadSimple(vc, m,
                cx - rx - ux, cy - ry - uy, cz - rz - uz, 0, 1,
                cx + rx - ux, cy + ry - uy, cz + rz - uz, 1, 1,
                cx + rx + ux, cy + ry + uy, cz + rz + uz, 1, 0,
                cx - rx + ux, cy - ry + uy, cz - rz + uz, 0, 0,
                r, g, b, a);
    }

    // =========================================================================
    // 8. 动态上升轻盈火丝（克制飘逸，不糊白枝剪影！）
    // =========================================================================
    private static void renderDynamicWisps(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float[][] wisps = {
                {  0.0F, 21.0F, 14.5F, 2.05F, 0.72F, 0.28F, 0.0F},
                {180.0F, 22.0F, 14.0F, 2.05F, 0.72F, 0.31F, 0.0F},
                { 90.0F, 23.0F, 13.0F, 1.35F, 0.65F, 0.26F, 0.0F},
                {270.0F, 23.5F, 12.5F, 1.35F, 0.65F, 0.29F, 0.0F},
                { 18.0F, 33.0F, 18.5F, 4.50F, 0.76F, 0.34F, 1.0F},
                {162.0F, 33.5F, 18.0F, 4.50F, 0.76F, 0.36F, 1.0F},
        };
        final int segs = 10;
        for (int i = 0; i < wisps.length; i++) {
            float[] w = wisps[i];
            float a0 = (float) Math.toRadians(w[0]);
            float y0 = w[1], h = w[2] * (1.0F + 0.14F * charge), r0 = w[3], hw = w[4];
            float phase = ticks * w[5] + i * 1.93F;
            boolean whiteHot = w[6] > 0.5F;

            float[][] p = new float[segs + 1][3];
            float[] ww = new float[segs + 1];
            for (int s = 0; s <= segs; s++) {
                float t = s / (float) segs;
                float a = a0 + 0.48F * t + 0.16F * Mth.sin(t * 5.0F - phase);
                float rad = r0 * (1.0F - 0.28F * t) + 0.25F * Mth.sin(t * 6.0F - phase * 1.2F);
                p[s][0] = Mth.cos(a) * rad;
                p[s][1] = y0 + h * t;
                p[s][2] = Mth.sin(a) * rad * 0.75F;
                ww[s] = hw * (0.45F + 0.65F * Mth.sin(t * (float) Math.PI)) * (1.0F - 0.55F * t);
            }

            for (int plane = 0; plane < 2; plane++) {
                float wx = plane == 0 ? 1.0F : 0.0F;
                float wz = plane == 0 ? 0.0F : 1.0F;
                for (int s = 0; s < segs; s++) {
                    float t0 = s / (float) segs, t1 = (s + 1) / (float) segs;
                    int cr = 255;
                    int cg0 = whiteHot ? (int) Mth.lerp(t0, 224, 255) : (int) Mth.lerp(t0, 108, 232);
                    int cb0 = whiteHot ? (int) Mth.lerp(t0, 138, 245) : (int) Mth.lerp(t0, 30, 128);
                    int al0 = (int) ((whiteHot ? 82 : 76) * (1.0F + 0.45F * charge) * Mth.sin(t0 * (float) Math.PI));

                    emitQuadSimple(vc, m,
                            p[s][0] - wx * ww[s], p[s][1], p[s][2] - wz * ww[s], 0.0F, 1.0F - t0,
                            p[s][0] + wx * ww[s], p[s][1], p[s][2] + wz * ww[s], 1.0F, 1.0F - t0,
                            p[s + 1][0] + wx * ww[s + 1], p[s + 1][1], p[s + 1][2] + wz * ww[s + 1], 1.0F, 1.0F - t1,
                            p[s + 1][0] - wx * ww[s + 1], p[s + 1][1], p[s + 1][2] - wz * ww[s + 1], 0.0F, 1.0F - t1,
                            cr, cg0, cb0, Math.min(255, Math.max(0, al0)));
                }
            }
        }
    }

    // =========================================================================
    // 9. 上升金白火星 + 护手品红发光脉点
    // =========================================================================
    private static void renderSparksAndVeinDots(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        final int sparks = 34;
        for (int i = 0; i < sparks; i++) {
            float spd = 0.011F + 0.008F * (0.5F + 0.5F * Mth.sin(i * 2.13F));
            float life = (ticks * spd * (1.0F + 1.5F * charge) + i * 0.173F) % 1.0F;
            float ang = i * 2.39996F + ticks * 0.015F;
            float rad = 1.8F + 4.8F * (0.35F + 0.65F * life) + 0.85F * Mth.sin(i * 3.1F);
            float y = 26.0F + life * 30.0F;
            float x = Mth.cos(ang) * rad;
            float z = Mth.sin(ang) * rad * 0.72F;
            float sz = (0.40F + 0.30F * (1.0F - life)) * (1.0F + 0.35F * charge);
            int al = (int) (225.0F * Mth.sin(life * (float) Math.PI));
            int cg = (int) Mth.lerp(life, 250.0F, 152.0F);
            int cb = (int) Mth.lerp(life, 222.0F, 45.0F);
            emitCrossedGlowPlanes(vc, m, x, y, z, sz, sz, 255, cg, cb, al);
        }

        float[][] veinDots = {
                {-2.6F, 5.8F,  0.55F, 0.68F},
                { 2.8F, 6.2F, -0.50F, 0.72F},
                {-4.6F, 7.6F,  0.90F, 0.58F},
                { 4.8F, 8.0F, -0.85F, 0.62F},
                {-2.0F, 4.6F,  1.25F, 0.56F},
                { 2.1F, 4.9F, -1.20F, 0.56F},
                {-1.1F, 7.4F,  1.15F, 0.52F},
                { 1.2F, 8.8F, -1.05F, 0.52F},
                {-3.6F, 5.0F, -0.75F, 0.54F},
                { 3.8F, 5.4F,  0.80F, 0.54F},
                {-1.6F, -8.0F,  0.65F, 0.48F},
                { 1.7F, -8.3F, -0.55F, 0.48F},
                {-0.6F, -8.9F, -1.00F, 0.46F},
                { 0.2F, -9.2F,  0.25F, 0.50F},
        };
        for (int i = 0; i < veinDots.length; i++) {
            float[] d = veinDots[i];
            float blink = 0.68F + 0.32F * Mth.sin(ticks * 0.14F + i * 1.4F);
            int al = (int) (235.0F * blink);
            emitCrossedGlowPlanes(vc, m, d[0], d[1], d[2], d[3], d[3], 255, 58, 136, al);
        }
    }

    // =========================================================================
    // 几何工具：Parallel Transport Frame 3D 锥形弯管（100% 朝外正面绕序）
    // =========================================================================
    private static void emitSolidTube(VertexConsumer vc, Matrix4f m, float[][] ctrl, float[] radii,
                                      int sides, int sub, int cr, int cg, int cb, float shadeLo) {
        emitTubeInternal(vc, m, ctrl, radii, sides, sub, false, 0.0F, 1.0F, cr, cg, cb, shadeLo);
    }

    private static void emitHeightMappedTube(VertexConsumer vc, Matrix4f m, float[][] ctrl, float[] radii,
                                             int sides, int sub, float yMin, float yMax,
                                             int cr, int cg, int cb) {
        emitTubeInternal(vc, m, ctrl, radii, sides, sub, true, yMin, yMax, cr, cg, cb, 0.92F);
    }

    private static void emitTubeInternal(VertexConsumer vc, Matrix4f m, float[][] ctrl, float[] radii,
                                         int sides, int sub, boolean heightMapUv, float yMin, float yMax,
                                         int cr, int cg, int cb, float shadeLo) {
        int n = ctrl.length;
        if (n < 2) return;
        int steps = (n - 1) * sub;

        float[][] centers = new float[steps + 1][3];
        float[][] tangents = new float[steps + 1][3];
        float[] rads = new float[steps + 1];

        for (int s = 0; s <= steps; s++) {
            float t = s / (float) steps;
            centers[s] = catmullPos(ctrl, t);
            tangents[s] = normalize3(catmullTan(ctrl, t));
            rads[s] = Math.max(0.008F, catmullScalar(radii, t));
        }

        float[] t0 = tangents[0];
        float[] ref = Math.abs(t0[1]) < 0.90F ? new float[]{0, 1, 0} : new float[]{1, 0, 0};
        float[] sideVec = normalize3(cross(ref, t0));
        float[] upVec = normalize3(cross(t0, sideVec));

        float[][][] rings = new float[steps + 1][sides][3];
        float[][][] nrms = new float[steps + 1][sides][3];

        for (int s = 0; s <= steps; s++) {
            if (s > 0) {
                float[] curT = tangents[s];
                float dot = sideVec[0] * curT[0] + sideVec[1] * curT[1] + sideVec[2] * curT[2];
                float sx = sideVec[0] - curT[0] * dot;
                float sy = sideVec[1] - curT[1] * dot;
                float sz = sideVec[2] - curT[2] * dot;
                float sl = Mth.sqrt(sx * sx + sy * sy + sz * sz);
                if (sl > 1e-4F) {
                    sideVec = new float[]{sx / sl, sy / sl, sz / sl};
                }
                upVec = normalize3(cross(curT, sideVec));
            }
            float[] c = centers[s];
            float rad = rads[s];
            for (int j = 0; j < sides; j++) {
                float a = (float) (2.0 * Math.PI * j / sides);
                float ca = Mth.cos(a), sa = Mth.sin(a);
                float nx = sideVec[0] * ca + upVec[0] * sa;
                float ny = sideVec[1] * ca + upVec[1] * sa;
                float nz = sideVec[2] * ca + upVec[2] * sa;
                nrms[s][j][0] = nx;
                nrms[s][j][1] = ny;
                nrms[s][j][2] = nz;
                rings[s][j][0] = c[0] + nx * rad;
                rings[s][j][1] = c[1] + ny * rad;
                rings[s][j][2] = c[2] + nz * rad;
            }
        }

        for (int s = 0; s < steps; s++) {
            float f0 = s / (float) steps;
            float f1 = (s + 1) / (float) steps;
            float v0 = heightMapUv ? Mth.clamp(1.0F - (centers[s][1] - yMin) / (yMax - yMin), 0.008F, 0.992F) : (1.0F - f0);
            float v1 = heightMapUv ? Mth.clamp(1.0F - (centers[s + 1][1] - yMin) / (yMax - yMin), 0.008F, 0.992F) : (1.0F - f1);

            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                float u0 = j / (float) sides;
                float u1 = (j + 1) / (float) sides;

                float k00 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s][j][0], nrms[s][j][1], nrms[s][j][2], shadeLo, 1.08F);
                float k01 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s][j2][0], nrms[s][j2][1], nrms[s][j2][2], shadeLo, 1.08F);
                float k11 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s + 1][j2][0], nrms[s + 1][j2][1], nrms[s + 1][j2][2], shadeLo, 1.08F);
                float k10 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s + 1][j][0], nrms[s + 1][j][1], nrms[s + 1][j][2], shadeLo, 1.08F);

                emitV(vc, m, rings[s][j], u0, v0, nrms[s][j], mulByte(cr, k00), mulByte(cg, k00), mulByte(cb, k00), 255);
                emitV(vc, m, rings[s][j2], u1, v0, nrms[s][j2], mulByte(cr, k01), mulByte(cg, k01), mulByte(cb, k01), 255);
                emitV(vc, m, rings[s + 1][j2], u1, v1, nrms[s + 1][j2], mulByte(cr, k11), mulByte(cg, k11), mulByte(cb, k11), 255);
                emitV(vc, m, rings[s + 1][j], u0, v1, nrms[s + 1][j], mulByte(cr, k10), mulByte(cg, k10), mulByte(cb, k10), 255);
            }
        }
    }

    private static void emitCrossedGlowPlanes(VertexConsumer vc, Matrix4f m,
                                              float cx, float cy, float cz, float w, float h,
                                              int r, int g, int b, int a) {
        if (a <= 0) return;
        float hw = w * 0.5F, hh = h * 0.5F;
        emitQuadSimple(vc, m,
                cx - hw, cy - hh, cz, 0, 1,
                cx + hw, cy - hh, cz, 1, 1,
                cx + hw, cy + hh, cz, 1, 0,
                cx - hw, cy + hh, cz, 0, 0, r, g, b, a);
        float hz = hw * 0.78F;
        emitQuadSimple(vc, m,
                cx, cy - hh, cz - hz, 0, 1,
                cx, cy - hh, cz + hz, 1, 1,
                cx, cy + hh, cz + hz, 1, 0,
                cx, cy + hh, cz - hz, 0, 0, r, g, b, a);
    }

    private static void emitV(VertexConsumer vc, Matrix4f m, float[] p, float u, float v, float[] n,
                              int r, int g, int b, int a) {
        vc.addVertex(m, p[0], p[1], p[2])
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(n[0], n[1], n[2]);
    }

    private static void emitQuadSimple(VertexConsumer vc, Matrix4f m,
                                       float x0, float y0, float z0, float u0, float v0,
                                       float x1, float y1, float z1, float u1, float v1,
                                       float x2, float y2, float z2, float u2, float v2,
                                       float x3, float y3, float z3, float u3, float v3,
                                       int r, int g, int b, int a) {
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static int toByte(float k) {
        return Mth.clamp(Math.round(255.0F * k), 0, 255);
    }

    private static int mulByte(int c, float k) {
        return Mth.clamp(Math.round(c * k), 0, 255);
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{
                a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]
        };
    }

    private static float[] normalize3(float[] v) {
        float l = Mth.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l < 1e-5F) return new float[]{0, 1, 0};
        return new float[]{v[0] / l, v[1] / l, v[2] / l};
    }

    private static float[] catmullPos(float[][] p, float t) {
        int n = p.length;
        float ft = t * (n - 1);
        int i = Math.min(n - 2, Math.max(0, (int) Math.floor(ft)));
        float f = ft - i;
        float[] p0 = p[Math.max(0, i - 1)];
        float[] p1 = p[i];
        float[] p2 = p[i + 1];
        float[] p3 = p[Math.min(n - 1, i + 2)];
        return new float[]{
                cr(p0[0], p1[0], p2[0], p3[0], f),
                cr(p0[1], p1[1], p2[1], p3[1], f),
                cr(p0[2], p1[2], p2[2], p3[2], f)
        };
    }

    private static float[] catmullTan(float[][] p, float t) {
        float e = 0.01F;
        float[] a = catmullPos(p, Math.max(0.0F, t - e));
        float[] b = catmullPos(p, Math.min(1.0F, t + e));
        return new float[]{b[0] - a[0], b[1] - a[1], b[2] - a[2]};
    }

    private static float catmullScalar(float[] p, float t) {
        int n = p.length;
        float ft = t * (n - 1);
        int i = Math.min(n - 2, Math.max(0, (int) Math.floor(ft)));
        float f = ft - i;
        float p0 = p[Math.max(0, i - 1)], p1 = p[i], p2 = p[i + 1], p3 = p[Math.min(n - 1, i + 2)];
        return cr(p0, p1, p2, p3, f);
    }

    private static float cr(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        return 0.5F * ((2.0F * p1)
                + (-p0 + p2) * t
                + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * t2
                + (-p0 + 3.0F * p1 - 3.0F * p2 + p3) * t3);
    }
}
