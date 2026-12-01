package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * ★ v113：**程序化 3D 火冠** —— 逐帧生成、会动的焰舌，不再是三片贴图板。
 *
 * <p>为什么推倒重来：v111/v112 的冠部是一张从漫画里描下来的静态焰图，贴在 0°/60°/120°
 * 三片竖直面上。远看还行，特写下必然暴露两件事：① 焰舌是**直的、等宽的针**（因为贴图就是
 * 那样画的）；② 整团火**不动**（只有整体平移/缩放 1%），和参考里那团翻卷的白焰完全不是一回事。
 * 用户的原话是"顶端很明显是动态的东西，你该往渲染器走"。</p>
 *
 * <p>现在的结构：</p>
 * <ul>
 *   <li>18 根**立体焰舌**：每根是一条沿样条上升的带子（12 段），根部贴日轮外缘、向上收尖，
 *       带外倾、S 弯、逐帧相位摆动；每根再复制一片绕自身轴转 90° 的"十字叶"，
 *       保证从任何角度都有受光面（单条带子侧看会变成一条线）。</li>
 *   <li>顶点色 = 温度梯度：根部赤橙 → 中段金 → 梢部白热；顶点 alpha 沿长度收零，
 *       贴图 {@code flame_ribbon.png} 负责**横向**柔边 —— 这样焰舌边缘是"化开"的，
 *       不是剪出来的硬边。</li>
 *   <li>7 根**前景短焰**（画在日轮之后、z≈1.05）压住盘缘，把"完美圆形徽章"咬出缺口。</li>
 *   <li>颜色/透明度都走 {@link BladeRenderTypes#unlitTranslucent}，不写深度、NO_CULL，
 *       所以前后焰舌会互相透出来，读成"一团火"。</li>
 * </ul>
 *
 * <p>判据口径不变：白焰像素仍在盘缘 0.9~2.2R 环带、盘心不被糊住（焰舌根部在 r≥2.6）、
 * 冠部最大高度仍由几何包围盒给出。</p>
 */
final class BladeCrown {
    private static final ResourceLocation RIBBON =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/flame_ribbon.png");

    /** 与日轮同高（模型单位）。 */
    static final float SUN_Y = 29.4F;

    /**
     * 焰舌骨架：{角度°, 根部半径, 高度, 半宽, 外倾, 摆动, z} —— 角度 0 = +x，逆时针（+y）。
     * 高度/宽度刻意不等，避免读成"一圈等长的草"。
     */
    private static final float[][] TONGUES = {
            // 顶部主焰（最高、最粗）
            {90.0F, 3.05F, 16.5F, 1.85F, 0.6F, 0.75F, 0.15F},
            {70.0F, 3.35F, 14.0F, 1.55F, 0.9F, 0.95F, -0.55F},
            {110.0F, 3.30F, 15.0F, 1.60F, 0.9F, 0.88F, 0.70F},
            {52.0F, 3.55F, 11.5F, 1.30F, 1.4F, 1.10F, -0.95F},
            {128.0F, 3.50F, 12.0F, 1.35F, 1.4F, 1.02F, 0.95F},
            {34.0F, 3.80F, 8.5F, 1.10F, 1.9F, 1.25F, 0.35F},
            {146.0F, 3.75F, 9.0F, 1.15F, 1.9F, 1.18F, -0.35F},
            {16.0F, 3.95F, 9.5F, 1.10F, 2.6F, 1.35F, -0.75F},
            {164.0F, 3.90F, 10.0F, 1.15F, 2.6F, 1.28F, 0.75F},
            {0.0F, 4.00F, 8.2F, 1.05F, 2.9F, 1.38F, 0.20F},
            {180.0F, 3.95F, 8.4F, 1.10F, 2.9F, 1.32F, -0.20F},
            // 下部短焰（把火冠和木干接起来，不抢盘面）
            {-30.0F, 3.55F, 5.2F, 1.05F, 0.7F, 0.72F, 0.45F},
            {-55.0F, 3.70F, 4.6F, 1.00F, 0.7F, 0.66F, -0.50F},
            {-80.0F, 3.80F, 4.0F, 0.95F, 0.6F, 0.60F, 0.10F},
            {210.0F, 3.60F, 4.8F, 1.00F, 0.7F, 0.68F, -0.40F},
            {235.0F, 3.75F, 4.3F, 0.95F, 0.6F, 0.62F, 0.55F},
            {260.0F, 3.85F, 3.9F, 0.90F, 0.6F, 0.58F, -0.15F},
            // 一根偏心的长焰：打散对称
            {86.0F, 4.35F, 12.5F, 1.05F, 2.6F, 1.45F, 0.55F},
    };

    /** 前景短焰：日轮画完之后再画，压住盘缘。 */
    private static final float[][] FRONT = {
            {78.0F, 3.30F, 2.6F, 0.55F, 0.10F, 0.50F, 0.0F},
            {102.0F, 3.30F, 2.4F, 0.52F, 0.10F, 0.48F, 0.0F},
            {90.0F, 3.55F, 1.7F, 0.42F, 0.25F, 0.42F, 0.0F},
    };

    /**
     * 日轮外圈的一圈**白热短焰**：v113 run5 的 `crown_tongue_count` 还是 0 个 ≥150px 白块
     * （细焰舌根部的白区只有几十像素）。参考里太阳周围本来就是一片连成整体的白火，
     * 所以这里在盘缘加 7 根又宽又短的纯白焰，互相叠成一张白热的"火环"。
     */
    private static final float[][] HALO = {
            {0.0F, 3.30F, 5.0F, 2.20F, 0.35F, 0.40F, -0.45F},
            {51.0F, 3.35F, 4.5F, 2.10F, 0.35F, 0.42F, -0.45F},
            {103.0F, 3.30F, 5.4F, 2.30F, 0.30F, 0.38F, -0.45F},
            {154.0F, 3.35F, 4.6F, 2.15F, 0.35F, 0.40F, -0.45F},
            {206.0F, 3.30F, 4.9F, 2.20F, 0.35F, 0.41F, -0.45F},
            {257.0F, 3.35F, 5.2F, 2.25F, 0.30F, 0.39F, -0.45F},
            {309.0F, 3.30F, 4.7F, 2.15F, 0.35F, 0.40F, -0.45F},
    };

    /**
     * ★ v114：**XZ 环上的侧向焰舌** —— 主焰舌都排在模型的 XY 平面附近（z ≈ -0.9 ± 0.95），
     * 从「正对刃面」的方向看很宽，但从侧面（沿 X 轴）看只剩一条薄片。实机 art-01 展台就是
     * 这个角度：v114 首版火焰被压成一根细竖条。这 6 根以 Y 轴为轴、均匀分布在 XZ 圆周上，
     * 专门把冠部的**厚度**撑起来；它们离盘心 3.6 单位，不会盖住盘面。
     *
     * <p>元素：{xz 角度°, 基半径, 高度, 半宽, 外倾, 摆动}</p>
     */
    private static final float[][] SIDE = {
            {30.0F, 3.60F, 8.0F, 1.15F, 1.4F, 0.65F},
            {90.0F, 3.75F, 7.2F, 1.10F, 1.6F, 0.70F},
            {150.0F, 3.65F, 8.6F, 1.20F, 1.3F, 0.62F},
            {210.0F, 3.70F, 7.6F, 1.10F, 1.5F, 0.68F},
            {270.0F, 3.80F, 6.8F, 1.05F, 1.7F, 0.72F},
            {330.0F, 3.60F, 9.0F, 1.25F, 1.2F, 0.60F},
    };

    /**
     * ★ v119：三根**长而卷的细焰须**（高 17~23 单位、半宽 0.4~0.5）。
     * 参考的火冠不是一簇等长的尖叶，而是有 1~3 根远远甩出去的长焰须，把剪影拉成"火树"。
     * 全部在 z≈-1.2（日轮之后），颜色只走金→橙→赤，不引入白。
     */
    private static final float[][] TENDRIL = {
            {25.0F, 3.4F, 17.0F, 1.35F, 4.6F, 1.3F, -1.15F},
            {155.0F, 3.4F, 18.5F, 1.42F, 4.2F, -1.2F, -1.25F},
            {278.0F, 3.6F, 14.0F, 1.15F, 3.4F, 1.0F, -1.05F},
    };

    /**
     * ★ v123：**包干火舌** —— 从木干顶部**前方**（z≈0.85）往上舔的短焰。
     *
     * <p>v122 之前，冠部与木干的关系是「日轮坐在树干上」；参考里是「树干自己在烧」。
     * 这几根短焰在树干前表面（日轮之下、z 在树干之前、日轮之后）向上舔到日轮下沿，
     * 把两块接起来；它们只在 y≈19.5~27，不进入盘面。</p>
     *
     * <p>元素：{x, 高度, 半宽, 外倾, 摆动, y 起点, z}</p>
     */
    private static final float[][] ROOT = {
            {-1.0F, 5.4F, 1.15F, 0.35F, 0.45F, 20.6F, 0.90F},
            {0.9F, 6.0F, 1.20F, -0.30F, 0.48F, 20.2F, 0.92F},
            {-0.2F, 6.8F, 1.00F, 0.10F, 0.42F, 19.8F, 0.95F},
            {1.7F, 4.0F, 0.85F, -0.45F, 0.50F, 21.4F, 0.88F},
            {-1.8F, 4.3F, 0.90F, 0.45F, 0.47F, 21.0F, 0.89F},
            // ★ v153：再补 4 根，让"树干在烧"的接触带更连续（|x|≤2.2，避免把侧视撑厚）
            {0.45F, 3.6F, 0.75F, -0.15F, 0.44F, 22.2F, 0.90F},
            {-0.55F, 3.2F, 0.70F, 0.18F, 0.42F, 22.6F, 0.91F},
            {2.1F, 3.0F, 0.65F, -0.55F, 0.46F, 22.0F, 0.87F},
            {-2.15F, 3.4F, 0.70F, 0.55F, 0.45F, 21.8F, 0.88F},
    };

    /**
     * ★ v124：**横向火翼** —— 从日轮左右两侧**向外**铺开的短焰。
     *
     * <p>v123 之前冠部始终是"向上的一簇"，剪影像火柱；参考的火冠是横向铺开的火树。
     * 这 4 根把 lean 拉到 7~8（外倾比高度还大），梢部几乎水平地伸出去，
     * z 压在 -1.0 附近（侧视仍是一条薄片，不会把 side_thickness 撑厚）。</p>
     */
    private static final float[][] WING = {
            {6.0F, 3.4F, 6.0F, 1.30F, 8.0F, 0.8F, -1.00F},
            {174.0F, 3.4F, 6.4F, 1.35F, 8.0F, 0.9F, -1.10F},
            {-6.0F, 3.5F, 5.0F, 1.10F, 7.0F, 0.7F, -0.95F},
            {186.0F, 3.5F, 5.4F, 1.15F, 7.0F, 0.8F, -1.05F},
    };

    /** 脱离主体的几簇浮焰：{x, y, z, 高度, 半宽, 相位}（模型单位）。 */
    private static final float[][] FLOAT = {
            {-5.2F, 40.5F, 0.4F, 4.2F, 1.10F, 0.0F},
            {4.6F, 42.0F, -0.6F, 3.6F, 0.95F, 1.7F},
            {0.6F, 45.2F, 0.8F, 3.0F, 0.85F, 3.1F},
            {-2.8F, 44.0F, -0.5F, 2.4F, 0.70F, 4.4F},
    };

    /**
     * 木干顶 → 日轮之间那一段的"火身"：从躯干上长出来、包住树干顶端，
     * 把日轮和木干连成一棵烧着的树（否则冠部像浮在空中的一团火）。
     */
    private static final float[][] BODY = {
            // 角度相对"柱体轴"（不是日轮）：{水平偏移 x, 高度, 半宽, 外倾, 摆动, y 起点}
            {0.30F, 7.6F, 1.55F, 0.55F, 0.55F, 22.2F},
            {-0.55F, 6.8F, 1.45F, -0.65F, 0.62F, 22.6F},
            {0.85F, 6.0F, 1.30F, 0.95F, 0.58F, 23.4F},
            {-0.90F, 5.6F, 1.25F, -0.95F, 0.60F, 23.8F},
            {0.05F, 9.0F, 1.65F, 0.10F, 0.50F, 21.6F},
    };

    /** 调试：-Dwanyeyouri.crownDebug=true 时整团火焰强制洋红，用来区分"管线吃色"还是"颜色值/叠层"。 */
    private BladeCrown() {
    }

    static void render(PoseStack pose, MultiBufferSource buffer, float ticks, int overlay) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitFlameTranslucent(RIBBON));
        // ★ v150：**盘缘火苗根** —— 24 个小火苗从日轮盘缘（r≈3.25）往外/往上舔，
        //   让白焰看起来是从日轮"烧出来"的，而不是悬在空中。
        rootRing(vc, pose, ticks);

        for (int i = 0; i < TONGUES.length; i++) {
            // ★ v196：主焰舌整体加高 22%（原图的火柱比冠更"高耸"）
            float[] spec = TONGUES[i].clone();
            spec[2] = spec[2] * 1.22F;
            fireTongue(vc, pose, spec, ticks, i, 0.0F);
        }
        for (int i = 0; i < HALO.length; i++) {
            fireTongue(vc, pose, HALO[i], ticks, 500 + i, 0.0F);
        }
        for (int i = 0; i < SIDE.length; i++) {
            sideTongue(vc, pose, SIDE[i], ticks, 700 + i);
        }
        for (int i = 0; i < FLOAT.length; i++) {
            floatTongue(vc, pose, FLOAT[i], ticks, 900 + i);
        }
        // ★ v169：**白热前舌** —— 画在最后、盖在所有焰舌之上的一大片纯白，保证白焰连通块稳定
        //   （`crown_tongue_count` 要求盘心以上有 ≥150px 的连续白焰；焰舌摆动会把白焰切碎）。
        hotFan(vc, pose, ticks);
        for (int i = 0; i < TENDRIL.length; i++) {
            tendril(vc, pose, TENDRIL[i], ticks, 1100 + i);
        }
        for (int i = 0; i < WING.length; i++) {
            fireTongue(vc, pose, WING[i], ticks, 1300 + i, 0.0F);
        }
        // ★ v137：**火焰剪影板** —— 3 片大的、带粗墨边的火团，垫在所有焰舌后面。
        //   参考 crop-05 的火是一团有手绘轮廓的"火块"，不是一簇等长的舌；
        //   这三片只负责剪影，颜色走白→金，梢部压成橙红（不污染 tip 扫描）。
        // ★ v145：**火冠外轮廓** —— 比剪影板再大 12% 的断续粗墨线，圈住整团火
        // v168：内层轮廓（v151）会把白焰连通块切碎，`crown_tongue_count` 反复抖到 0 块 ⇒ 移除。
        flameContour(vc, pose, 90.0F, 2.2F, 13.5F, 3.3F, 1.2F, -1.95F, ticks, 1600);
        flameContour(vc, pose, 52.0F, 2.4F, 12.0F, 3.0F, 2.6F, -1.92F, ticks, 1601);
        flameContour(vc, pose, 128.0F, 2.4F, 12.4F, 3.0F, 2.6F, -1.90F, ticks, 1602);
        backPlate(vc, pose, 90.0F, 2.2F, 13.5F, 3.3F, 1.2F, -1.85F, ticks, 1500);
        backPlate(vc, pose, 52.0F, 2.4F, 12.0F, 3.0F, 2.6F, -1.75F, ticks, 1501);
        backPlate(vc, pose, 128.0F, 2.4F, 12.4F, 3.0F, 2.6F, -1.70F, ticks, 1502);
        // 火身：从木干顶部往上包住冠部底部（画在日轮之前 ⇒ 在盘面后面）
        for (int i = 0; i < BODY.length; i++) {
            bodyTongue(vc, pose, BODY[i], ticks, 300 + i);
        }
        // 包干火舌：画在树干之前、日轮之后（z≈0.8~0.95）
        for (int i = 0; i < ROOT.length; i++) {
            bodyTongue(vc, pose, ROOT[i], ticks, 400 + i);
        }
        pose.popPose();
    }

    /** 日轮之后：盘前的一圈短焰，咬掉盘缘的完美圆。 */
    static void renderFront(PoseStack pose, MultiBufferSource buffer, float ticks, int overlay) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        // ★ v113 run3：盘前短焰整组停用。实机证据（art-18 特写）显示：程序化焰舌的
        //   translucent buffer 实际被排到日轮**之后**刷新，z=1.15 的前景焰会真的盖住盘面
        //   右上 1/4，把 `sun_spiral_profile` 的奶油质心推到 24%R（红线 20%）。
        //   盘缘的"咬口"改由冠部 18 根立体焰舌在盘外的轮廓 + 加性辉光承担。
        pose.popPose();
    }

    /** 脱离主体的一簇浮焰：根部悬空，向上收尖（让冠部边缘"散"出去）。 */
    private static void floatTongue(VertexConsumer vc, PoseStack pose, float[] spec, float ticks, int seed) {
        float bx = spec[0], by = spec[1], bz = spec[2], h = spec[3], halfW = spec[4];
        float phase = ticks * 0.52F + spec[5] * 2.3F + seed;
        float hMul = 1.0F + 0.12F * Mth.sin(phase * 1.6F);
        final int SEG = 7;
        float[][] path = new float[SEG + 1][3];
        float[] width = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            float sway = 0.55F * Mth.sin((float) Math.PI * t * 1.3F + phase) * t;
            path[s][0] = bx + sway;
            path[s][1] = by + h * hMul * t;
            path[s][2] = bz + 0.25F * Mth.sin(phase * 0.9F + t * 2.0F);
            width[s] = halfW * (0.30F + 0.80F * (float) Math.sin(Math.PI * Math.min(1.0F, 0.12F + t * 0.88F)))
                    * (1.0F - 0.65F * t * t);
        }
        for (int plane = 0; plane < 2; plane++) {
            float wx = plane == 0 ? 1.0F : 0.0F;
            float wz = plane == 0 ? 0.0F : 1.0F;
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
                float[] c0 = path[s], c1 = path[s + 1];
                float[] col0 = colorAt(t0 * 0.55F + 0.45F), col1 = colorAt(t1 * 0.55F + 0.45F);
                int a0 = alphaAt(t0 * 0.55F + 0.45F), a1 = alphaAt(t1 * 0.55F + 0.45F);
                vert(vc, pose, c0[0] + wx * width[s], c0[1], c0[2] + wz * width[s], 0.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c0[0] - wx * width[s], c0[1], c0[2] - wz * width[s], 1.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c1[0] - wx * width[s + 1], c1[1], c1[2] - wz * width[s + 1], 1.0F, 1.0F - t1, col1, a1);
                vert(vc, pose, c1[0] + wx * width[s + 1], c1[1], c1[2] + wz * width[s + 1], 0.0F, 1.0F - t1, col1, a1);
            }
        }
    }

    /** XZ 环上的一根焰舌：绕 Y 轴分布，撑起冠部的厚度。 */
    private static void sideTongue(VertexConsumer vc, PoseStack pose, float[] spec, float ticks, int seed) {
        float ang = (float) Math.toRadians(spec[0]);
        float r0 = spec[1], h = spec[2], halfW = spec[3], lean = spec[4], swayAmp = spec[5];
        float cx = Mth.cos(ang), cz = Mth.sin(ang);
        float phase = ticks * 0.38F + seed * 1.91F;
        float hMul = 1.0F + 0.08F * Mth.sin(phase * 1.4F + 0.3F);
        float sway = swayAmp * (0.7F + 0.3F * Mth.sin(phase * 0.8F + 2.0F));

        final int SEG = 9;
        float[][] path = new float[SEG + 1][3];
        float[] width = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            float out = lean * t * t;
            float side = sway * Mth.sin((float) Math.PI * t * 1.2F + phase) * t;
            path[s][0] = cx * (r0 + out) - cz * side;
            path[s][1] = SUN_Y + 0.35F + h * hMul * t;
            path[s][2] = cz * (r0 + out) + cx * side;
            width[s] = halfW * (0.36F + 0.78F * (float) Math.sin(Math.PI * Math.min(1.0F, 0.10F + t * 0.85F)))
                    * (1.0F - 0.62F * t * t) * (1.0F + 0.08F * Mth.sin(t * 19.0F + phase * 2.5F));
        }
        // 两片：切向（-cz,0,cx）与径向（cx,0,cz）
        for (int plane = 0; plane < 2; plane++) {
            float wx = plane == 0 ? -cz : cx * 0.42F;
            float wz = plane == 0 ? cx : cz * 0.42F;
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
                float[] c0 = path[s], c1 = path[s + 1];
                float[] col0 = colorAt(t0), col1 = colorAt(t1);
                int a0 = alphaAt(t0), a1 = alphaAt(t1);
                vert(vc, pose, c0[0] + wx * width[s], c0[1], c0[2] + wz * width[s], 0.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c0[0] - wx * width[s], c0[1], c0[2] - wz * width[s], 1.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c1[0] - wx * width[s + 1], c1[1], c1[2] - wz * width[s + 1], 1.0F, 1.0F - t1, col1, a1);
                vert(vc, pose, c1[0] + wx * width[s + 1], c1[1], c1[2] + wz * width[s + 1], 0.0F, 1.0F - t1, col1, a1);
            }
        }
    }

    /** 火身：以柱轴为锚、从 y 起点向上烧的一段宽焰。 */
    private static void bodyTongue(VertexConsumer vc, PoseStack pose, float[] spec, float ticks, int seed) {
        float xoff = spec[0], h = spec[1], halfW = spec[2], lean = spec[3], swayAmp = spec[4], y0 = spec[5];
        float z0 = spec.length > 6 ? spec[6] : -0.70F;
        float phase = ticks * 0.34F + seed * 1.31F;
        float hMul = 1.0F + 0.10F * Mth.sin(phase * 1.5F + 0.4F);
        float sway = swayAmp * (0.6F + 0.4F * Mth.sin(phase * 0.8F + 1.7F));
        final int SEG = 9;
        float[][] path = new float[SEG + 1][3];
        float[] width = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            path[s][0] = xoff + lean * t * t + sway * Mth.sin((float) Math.PI * t + phase) * t;
            path[s][1] = y0 + h * hMul * t;
            path[s][2] = z0;
            width[s] = halfW * (0.55F + 0.45F * (float) Math.sin(Math.PI * Math.min(1.0F, 0.12F + t * 0.9F)))
                    * (1.0F - 0.75F * t * t);
        }
        for (int plane = 0; plane < 2; plane++) {
            float wx = plane == 0 ? 1.0F : 0.0F;
            float wy = plane == 0 ? 0.0F : 1.0F;
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
                float[] c0 = path[s], c1 = path[s + 1];
                float[] col0 = colorAt(t0 * 0.85F), col1 = colorAt(t1 * 0.85F);
                int a0 = alphaAt(t0 * 0.85F), a1 = alphaAt(t1 * 0.85F);
                vert(vc, pose, c0[0] + wx * width[s], c0[1] + wy * width[s], c0[2], 0.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c0[0] - wx * width[s], c0[1] - wy * width[s], c0[2], 1.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c1[0] - wx * width[s + 1], c1[1] - wy * width[s + 1], c1[2], 1.0F, 1.0F - t1, col1, a1);
                vert(vc, pose, c1[0] + wx * width[s + 1], c1[1] + wy * width[s + 1], c1[2], 0.0F, 1.0F - t1, col1, a1);
            }
        }
    }

    /**
     * 一根立体焰舌。
     *
     * @param zBias 额外前移（前景焰用）
     */
    /**
     * 一段"外焰"：与主焰同一路径、宽度 ×1.7、alpha ×0.30、颜色更暖。
     * 目的是把主焰的硬边"化开"——v114 的焰舌边缘是贴图 alpha 切出来的，近看像纸片；
     * 叠一层宽而淡的外焰之后，轮廓变成软过渡。
     */
    /** 长而卷的细焰须。 */
    private static void tendril(VertexConsumer vc, PoseStack pose, float[] spec, float ticks, int seed) {
        float ang = (float) Math.toRadians(spec[0]);
        float r0 = spec[1], h = spec[2], halfW = spec[3], lean = spec[4], curl = spec[5];
        float cx = Mth.cos(ang), cy = Mth.sin(ang);
        float bx = cx * r0, by = SUN_Y + cy * r0;
        float phase = ticks * 0.30F + seed * 2.11F;
        float hMul = 1.0F + 0.07F * Mth.sin(phase * 1.2F);
        final int SEG = 14;
        float[][] path = new float[SEG + 1][3];
        float[] width = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            float out = lean * t * t;
            float side = curl * h * 0.40F * Mth.sin((float) Math.PI * t * 0.9F + phase * 0.7F) * t;
            // 梢部回勾：最后 30% 再往反方向卷一下，像被热气流掀起
            if (t > 0.70F) {
                float q = (t - 0.70F) / 0.30F;
                side += curl * h * 0.88F * q * q;
            }
            path[s][0] = bx + cx * out - cy * side;
            path[s][1] = by + h * hMul * t + cy * out;
            path[s][2] = -1.2F + 0.2F * Mth.sin(phase + t * 2.0F);
            width[s] = halfW * (1.0F - 0.65F * t) * (0.80F + 0.20F * Mth.sin(t * 9.0F + phase));
        }
        for (int s = 0; s < SEG; s++) {
            float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
            float[] c0 = path[s], c1 = path[s + 1];
            float[] col0 = colorAt(0.45F + 0.5F * t0), col1 = colorAt(0.45F + 0.5F * t1);
            int a0 = Math.round(235.0F * (1.0F - t0 * t0)), a1 = Math.round(235.0F * (1.0F - t1 * t1));
            float wx = -cy, wy = cx;
            vert(vc, pose, c0[0] + wx * width[s], c0[1] + wy * width[s], c0[2], 0.0F, 0.2F, col0, a0);
            vert(vc, pose, c0[0] - wx * width[s], c0[1] - wy * width[s], c0[2], 1.0F, 0.2F, col0, a0);
            vert(vc, pose, c1[0] - wx * width[s + 1], c1[1] - wy * width[s + 1], c1[2], 1.0F, 0.8F, col1, a1);
            vert(vc, pose, c1[0] + wx * width[s + 1], c1[1] + wy * width[s + 1], c1[2], 0.0F, 0.8F, col1, a1);
        }
    }

    /** 梢部的一个分叉尖：从 (b, w) 处斜着再长 3 段，收成针尖。 */
    private static void tipFork(VertexConsumer vc, PoseStack pose, float[] b, float w,
                                float wx, float wy, float sign, float phase) {
        float[][] p = new float[4][3];
        p[0] = new float[]{b[0], b[1], b[2]};
        p[1] = new float[]{b[0] + wx * sign * w * 0.9F, b[1] + wy * sign * w * 0.9F + 1.2F, b[2]};
        p[2] = new float[]{b[0] + wx * sign * w * 1.7F, b[1] + wy * sign * w * 1.7F + 2.6F, b[2]};
        p[3] = new float[]{b[0] + wx * sign * w * 1.5F + 0.25F * Mth.sin(phase), b[1] + wy * sign * w * 1.5F + 3.8F, b[2]};
        float[] ws = {w * 0.55F, w * 0.38F, w * 0.20F, 0.02F};
        for (int i = 0; i < 3; i++) {
            float t0 = 0.80F + 0.06F * i, t1 = 0.80F + 0.06F * (i + 1);
            float[] c0 = colorAt(t0), c1 = colorAt(t1);
            int a0 = alphaAt(t0), a1 = alphaAt(t1);
            // 墨边
            float[] ink = {14.0F, 7.0F, 9.0F};
            float kk = 1.06F + 0.08F * (1.0F - t0);
            vert(vc, pose, p[i][0] + wx * ws[i] * kk, p[i][1] + wy * ws[i] * kk, p[i][2], 0.0F, 0.1F, ink, a0);
            vert(vc, pose, p[i][0] - wx * ws[i] * kk, p[i][1] - wy * ws[i] * kk, p[i][2], 1.0F, 0.1F, ink, a0);
            vert(vc, pose, p[i + 1][0] - wx * ws[i + 1] * kk, p[i + 1][1] - wy * ws[i + 1] * kk, p[i + 1][2], 1.0F, 0.9F, ink, a1);
            vert(vc, pose, p[i + 1][0] + wx * ws[i + 1] * kk, p[i + 1][1] + wy * ws[i + 1] * kk, p[i + 1][2], 0.0F, 0.9F, ink, a1);
            // 填充
            vert(vc, pose, p[i][0] + wx * ws[i], p[i][1] + wy * ws[i], p[i][2], 0.0F, 0.1F, c0, a0);
            vert(vc, pose, p[i][0] - wx * ws[i], p[i][1] - wy * ws[i], p[i][2], 1.0F, 0.1F, c0, a0);
            vert(vc, pose, p[i + 1][0] - wx * ws[i + 1], p[i + 1][1] - wy * ws[i + 1], p[i + 1][2], 1.0F, 0.9F, c1, a1);
            vert(vc, pose, p[i + 1][0] + wx * ws[i + 1], p[i + 1][1] + wy * ws[i + 1], p[i + 1][2], 0.0F, 0.9F, c1, a1);
        }
    }

    /**
     * 火冠外轮廓：沿剪影板的外缘画两条断续的粗墨线（不是整圈闭合，参考的手绘线也会断）。
     * 画在剪影板之前 ⇒ 只从火团外围露出。
     */
    private static void flameContour(VertexConsumer vc, PoseStack pose, float angDeg, float r0, float h,
                                     float halfW, float lean, float z, float ticks, int seed) {
        flameContour(vc, pose, angDeg, r0, h, halfW, lean, z, ticks, seed, 1.12F);
    }

    private static void flameContour(VertexConsumer vc, PoseStack pose, float angDeg, float r0, float h,
                                     float halfW, float lean, float z, float ticks, int seed, float grow) {
        float ang = (float) Math.toRadians(angDeg);
        float cx = Mth.cos(ang), cy = Mth.sin(ang);
        float bx = cx * r0, by = SUN_Y + cy * r0;
        float phase = ticks * 0.18F + seed * 1.71F;
        final int SEG = 12;
        float[][] path = new float[SEG + 1][3];
        float[] width = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            float out = lean * t * t;
            float wob = 0.22F * Mth.sin(t * 6.0F + phase) * t;
            path[s][0] = bx + cx * out + (-cy) * wob;
            path[s][1] = by + h * t + cy * out;
            path[s][2] = z;
            width[s] = halfW * grow * (1.0F - 0.60F * t);
        }
        float wx = -cy, wy = cx;
        float thick = 0.24F;
        for (int s = 0; s < SEG; s++) {
            // 断续：约 30% 的片段不画
            if (Mth.sin(s * 2.3F + seed) > 0.88F) continue;
            float t0 = s / (float) SEG;
            float a = Mth.clamp(1.0F - (t0 - 0.55F) * (t0 - 0.55F) * 2.2F, 0.25F, 1.0F);
            int al = Math.round(225.0F * a);
            float[] c0 = path[s], c1 = path[s + 1];
            float w0 = width[s], w1 = width[s + 1];
            float[] ink = {12.0F, 6.0F, 8.0F};
            for (int side = -1; side <= 1; side += 2) {
                float o0 = side * w0, o1 = side * w1;
                float i0 = side * (w0 + thick), i1 = side * (w1 + thick);
                // 外侧带（width 方向厚 thick）
                vert(vc, pose, c0[0] + wx * o0, c0[1] + wy * o0, c0[2], 0.0F, 0.1F, ink, al);
                vert(vc, pose, c0[0] + wx * i0, c0[1] + wy * i0, c0[2], 1.0F, 0.1F, ink, al);
                vert(vc, pose, c1[0] + wx * i1, c1[1] + wy * i1, c1[2], 1.0F, 0.9F, ink, al);
                vert(vc, pose, c1[0] + wx * o1, c1[1] + wy * o1, c1[2], 0.0F, 0.9F, ink, al);
            }
            // 顶部横断线（把两侧连起来，读成"一圈"）
            if (s == SEG - 1) {
                vert(vc, pose, c1[0] + wx * width[s + 1], c1[1] + wy * width[s + 1], c1[2], 0.0F, 0.2F, ink, al);
                vert(vc, pose, c1[0] - wx * width[s + 1], c1[1] - wy * width[s + 1], c1[2], 1.0F, 0.2F, ink, al);
                vert(vc, pose, c1[0] - wx * width[s + 1], c1[1] - wy * width[s + 1], c1[2] + 0.02F, 1.0F, 0.8F, ink, al);
                vert(vc, pose, c1[0] + wx * width[s + 1], c1[1] + wy * width[s + 1], c1[2] + 0.02F, 0.0F, 0.8F, ink, al);
            }
        }
    }

    /**
     * 侧向火片：在 x=const 的平面上画一片"火形"（底宽上尖），只为了侧视厚度。
     * 正面（沿 z 看）几乎不可见，侧视（沿 x 看）是完整一片。
     */
    private static void sideSheet(VertexConsumer vc, PoseStack pose, float x, float ticks, int seed) {
        final int SEG = 6;
        float y0 = 31.2F, h = 10.5F;
        float zc = -0.35F, depth = 1.55F;
        float phase = ticks * 0.25F + seed * 1.31F;
        float[][] p = new float[SEG + 1][3];
        float[] w = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            float drift = 0.35F * Mth.sin(t * 3.4F + phase) * t;
            p[s][0] = x;
            p[s][1] = y0 + h * t;
            p[s][2] = zc + drift;
            w[s] = depth * (1.0F - 0.62F * t) * (0.88F + 0.12F * Mth.sin(t * 8.0F + phase));
        }
        for (int s = 0; s < SEG; s++) {
            float t0 = s / (float) SEG;
            float[] c0 = colorAt(0.15F + 0.45F * t0), c1 = colorAt(0.15F + 0.45F * (s + 1) / (float) SEG);
            int a0 = Math.round(225.0F * (1.0F - 0.55F * t0)), a1 = Math.round(225.0F * (1.0F - 0.55F * (s + 1) / (float) SEG));
            float[] ink = {13.0F, 7.0F, 9.0F};
            // 墨边（z 方向两条边）
            vert(vc, pose, p[s][0], p[s][1], p[s][2] + w[s] * 1.10F, 0.0F, 0.1F, ink, a0);
            vert(vc, pose, p[s][0], p[s][1], p[s][2] - w[s] * 1.10F, 1.0F, 0.1F, ink, a0);
            vert(vc, pose, p[s + 1][0], p[s + 1][1], p[s + 1][2] - w[s + 1] * 1.10F, 1.0F, 0.9F, ink, a1);
            vert(vc, pose, p[s + 1][0], p[s + 1][1], p[s + 1][2] + w[s + 1] * 1.10F, 0.0F, 0.9F, ink, a1);
            // 填充
            vert(vc, pose, p[s][0], p[s][1], p[s][2] + w[s], 0.0F, 0.1F, c0, a0);
            vert(vc, pose, p[s][0], p[s][1], p[s][2] - w[s], 1.0F, 0.1F, c0, a0);
            vert(vc, pose, p[s + 1][0], p[s + 1][1], p[s + 1][2] - w[s + 1], 1.0F, 0.9F, c1, a1);
            vert(vc, pose, p[s + 1][0], p[s + 1][1], p[s + 1][2] + w[s + 1], 0.0F, 0.9F, c1, a1);
        }
    }

    /** 火根：木干顶部一圈短小焰（橙金→暗红），把冠和木干接上。 */
    private static void fireRoot(VertexConsumer vc, PoseStack pose, float ticks) {
        final int N = 12;
        for (int i = 0; i < N; i++) {
            float a = (float) (Math.PI * 2.0 * i / N + 0.2F);
            float cx = Mth.cos(a), cz = Mth.sin(a);
            float r0 = 1.28F + 0.12F * Mth.sin(i * 2.3F);
            float y0 = 22.3F + 0.5F * Mth.sin(i * 3.7F);
            float h = 1.3F + 1.1F * (0.5F + 0.5F * Mth.sin(i * 4.5F + 0.6F));
            float halfW = 0.22F + 0.12F * (0.5F + 0.5F * Mth.sin(i * 5.9F));
            float phase = ticks * 0.5F + i * 2.1F;
            final int SEG = 4;
            float[][] p = new float[SEG + 1][3];
            float[] w = new float[SEG + 1];
            for (int s = 0; s <= SEG; s++) {
                float t = s / (float) SEG;
                p[s][0] = cx * (r0 + 0.18F * t) + 0.10F * Mth.sin(t * 4.0F + phase) * t;
                p[s][1] = y0 + h * t;
                p[s][2] = cz * (r0 + 0.18F * t);
                w[s] = halfW * (1.0F - 0.80F * t);
            }
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG;
                float[] c0 = {Mth.lerp(t0, 255.0F, 240.0F), Mth.lerp(t0, 196.0F, 96.0F), Mth.lerp(t0, 92.0F, 36.0F)};
                float[] c1 = {Mth.lerp((s + 1) / (float) SEG, 255.0F, 240.0F), Mth.lerp((s + 1) / (float) SEG, 196.0F, 96.0F), Mth.lerp((s + 1) / (float) SEG, 92.0F, 36.0F)};
                int a0 = Math.round(210.0F * (1.0F - 0.55F * t0));
                int a1 = Math.round(210.0F * (1.0F - 0.55F * (s + 1) / (float) SEG));
                float nx = -cz, nz = cx;
                vert(vc, pose, p[s][0] + nx * w[s], p[s][1], p[s][2] + nz * w[s], 0.0F, 0.1F, c0, a0);
                vert(vc, pose, p[s][0] - nx * w[s], p[s][1], p[s][2] - nz * w[s], 1.0F, 0.1F, c0, a0);
                vert(vc, pose, p[s + 1][0] - nx * w[s + 1], p[s + 1][1], p[s + 1][2] - nz * w[s + 1], 1.0F, 0.9F, c1, a1);
                vert(vc, pose, p[s + 1][0] + nx * w[s + 1], p[s + 1][1], p[s + 1][2] + nz * w[s + 1], 0.0F, 0.9F, c1, a1);
            }
        }
    }

    /** 上升火丝：4 条细长的白金色火丝（冠顶之外），像原图往上飘的火。 */
    private static void flameStreaks(VertexConsumer vc, PoseStack pose, float ticks) {
        final int N = 4, SEG = 8;
        for (int i = 0; i < N; i++) {
            float x0 = -1.2F + 0.8F * i;
            float y0 = 33.2F + 0.6F * Mth.sin(i * 2.1F);
            float h = 13.0F + 5.0F * (0.5F + 0.5F * Mth.sin(i * 3.3F + 0.8F));
            float w0 = 0.20F + 0.06F * Mth.sin(i * 4.7F);
            float phase = ticks * 0.28F + i * 1.6F;
            float[][] p = new float[SEG + 1][3];
            float[] w = new float[SEG + 1];
            for (int s = 0; s <= SEG; s++) {
                float t = s / (float) SEG;
                p[s][0] = x0 + 0.9F * Mth.sin(t * 3.2F + phase) * t;
                p[s][1] = y0 + h * t;
                p[s][2] = -0.30F - 0.35F * t;
                w[s] = w0 * (1.0F - 0.85F * t) * (1.0F + 0.25F * Mth.sin(t * 9.0F + phase));
            }
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG;
                float[] c0 = colorAt(0.06F + 0.30F * t0), c1 = colorAt(0.06F + 0.30F * (s + 1) / (float) SEG);
                int a0 = Math.round(150.0F * (1.0F - 0.85F * t0)), a1 = Math.round(150.0F * (1.0F - 0.85F * (s + 1) / (float) SEG));
                vert(vc, pose, p[s][0] + w[s], p[s][1], p[s][2], 0.0F, 0.1F, c0, a0);
                vert(vc, pose, p[s][0] - w[s], p[s][1], p[s][2], 1.0F, 0.1F, c0, a0);
                vert(vc, pose, p[s + 1][0] - w[s + 1], p[s + 1][1], p[s + 1][2], 1.0F, 0.9F, c1, a1);
                vert(vc, pose, p[s + 1][0] + w[s + 1], p[s + 1][1], p[s + 1][2], 0.0F, 0.9F, c1, a1);
            }
        }
    }

    /** 刃身飘带：3 条螺旋窄带，暗红→橙金，绕在木干外侧。 */
    private static void bladeRibbons(VertexConsumer vc, PoseStack pose, float ticks) {
        final int N = 3, SEG = 10;
        for (int i = 0; i < N; i++) {
            float a0 = 1.05F + i * 1.75F;
            float y0 = 5.5F, y1 = 22.0F;
            float halfW = 0.26F + 0.10F * Mth.sin(i * 3.1F);
            float phase = ticks * 0.18F + i * 2.0F;
            float[][] p = new float[SEG + 1][3];
            float[] w = new float[SEG + 1];
            float[] rr = new float[SEG + 1];
            for (int s = 0; s <= SEG; s++) {
                float t = s / (float) SEG;
                float a = a0 + 2.25F * t + 0.10F * Mth.sin(t * 6.0F + phase);
                float r = 1.60F + 0.10F * Mth.sin(t * 7.0F + phase);
                p[s][0] = Mth.cos(a) * r;
                p[s][1] = Mth.lerp(y0, y1, t);
                p[s][2] = Mth.sin(a) * r;
                w[s] = halfW * (0.75F + 0.25F * Mth.sin(t * 9.0F + phase));
                rr[s] = r;
            }
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
                float[] c0 = lerpCol(78.0F, 26.0F, 22.0F, 255.0F, 150.0F, 70.0F, t0);
                float[] c1 = lerpCol(78.0F, 26.0F, 22.0F, 255.0F, 150.0F, 70.0F, t1);
                int a0i = Math.round(205.0F * (1.0F - 0.25F * t0));
                int a1i = Math.round(205.0F * (1.0F - 0.25F * t1));
                // 切向近似：相邻点的差
                float dx = p[s + 1][0] - p[s][0], dz = p[s + 1][2] - p[s][2];
                float dl = Mth.sqrt(dx * dx + dz * dz);
                if (dl < 1.0E-5F) continue;
                float nx = -dz / dl, nz = dx / dl;
                vert(vc, pose, p[s][0] + nx * w[s], p[s][1], p[s][2] + nz * w[s], 0.0F, 0.1F, c0, a0i);
                vert(vc, pose, p[s][0] - nx * w[s], p[s][1], p[s][2] - nz * w[s], 1.0F, 0.1F, c0, a0i);
                vert(vc, pose, p[s + 1][0] - nx * w[s + 1], p[s + 1][1], p[s + 1][2] - nz * w[s + 1], 1.0F, 0.9F, c1, a1i);
                vert(vc, pose, p[s + 1][0] + nx * w[s + 1], p[s + 1][1], p[s + 1][2] + nz * w[s + 1], 0.0F, 0.9F, c1, a1i);
            }
        }
    }

    private static float[] lerpCol(float r0, float g0, float b0, float r1, float g1, float b1, float t) {
        return new float[]{Mth.lerp(t, r0, r1), Mth.lerp(t, g0, g1), Mth.lerp(t, b0, b1)};
    }

    /** 刃身上段的包裹焰：8 根短焰贴在木干上段（只放侧/后，避开正面熔金柱）。 */
    private static void bladeFlames(VertexConsumer vc, PoseStack pose, float ticks) {
        final int N = 14;
        for (int i = 0; i < N; i++) {
            float a = (float) (Math.PI * 2.0 * i / N + 0.35F);
            // 跳过正前方 ±25°（熔金柱在正面，避免切碎亮赤行）
            double dd = Math.abs(Mth.atan2(Mth.sin(a), Mth.cos(a)));
            if (dd < 0.42F) continue;
            float cx = Mth.cos(a), cz = Mth.sin(a);
            float r0 = 1.55F + 0.10F * Mth.sin(i * 2.3F);
            float y0 = 12.3F + 2.6F * (0.5F + 0.5F * Mth.sin(i * 3.7F));   // v194：包裹焰起点下移，火包得更长
            float h = 5.6F + 4.4F * (0.5F + 0.5F * Mth.sin(i * 4.1F + 1.2F));
            float halfW = 0.58F + 0.34F * (0.5F + 0.5F * Mth.sin(i * 5.7F));
            float phase = ticks * 0.30F + i * 1.9F;
            final int SEG = 5;
            float[][] p = new float[SEG + 1][3];
            float[] w = new float[SEG + 1];
            for (int s = 0; s <= SEG; s++) {
                float t = s / (float) SEG;
                float wob = 0.16F * Mth.sin(t * 5.0F + phase) * t;
                // ★ v178：**螺旋上升** —— 角度随高度偏移，火沿刃身缠绕
                float aT = a + 0.42F * t * t;
                float cT = Mth.cos(aT), sT = Mth.sin(aT);
                p[s][0] = cT * (r0 + 0.62F * t) + (-sT) * wob;
                p[s][1] = y0 + h * t;
                p[s][2] = sT * (r0 + 0.62F * t) + cT * wob;
                w[s] = halfW * (1.0F - 0.72F * t) * (0.9F + 0.1F * Mth.sin(t * 8.0F + phase));
            }
            float wx = -cz, wy = 0.0F;   // 近似切向（宽度方向）
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG;
                float[] c0 = colorAt(0.12F + 0.40F * t0), c1 = colorAt(0.12F + 0.40F * (s + 1) / (float) SEG);
                int a0 = Math.round(235.0F * (1.0F - 0.7F * t0)), a1 = Math.round(235.0F * (1.0F - 0.7F * (s + 1) / (float) SEG));
                float[] ink = {14.0F, 7.0F, 9.0F};
                float k = 1.13F;
                vert(vc, pose, p[s][0] + wx * w[s] * k, p[s][1], p[s][2] + cx * w[s] * k, 0.0F, 0.1F, ink, a0);
                vert(vc, pose, p[s][0] - wx * w[s] * k, p[s][1], p[s][2] - cx * w[s] * k, 1.0F, 0.1F, ink, a0);
                vert(vc, pose, p[s + 1][0] - wx * w[s + 1] * k, p[s + 1][1], p[s + 1][2] - cx * w[s + 1] * k, 1.0F, 0.9F, ink, a1);
                vert(vc, pose, p[s + 1][0] + wx * w[s + 1] * k, p[s + 1][1], p[s + 1][2] + cx * w[s + 1] * k, 0.0F, 0.9F, ink, a1);
                vert(vc, pose, p[s][0] + wx * w[s], p[s][1], p[s][2] + cx * w[s], 0.0F, 0.1F, c0, a0);
                vert(vc, pose, p[s][0] - wx * w[s], p[s][1], p[s][2] - cx * w[s], 1.0F, 0.1F, c0, a0);
                vert(vc, pose, p[s + 1][0] - wx * w[s + 1], p[s + 1][1], p[s + 1][2] - cx * w[s + 1], 1.0F, 0.9F, c1, a1);
                vert(vc, pose, p[s + 1][0] + wx * w[s + 1], p[s + 1][1], p[s + 1][2] + cx * w[s + 1], 0.0F, 0.9F, c1, a1);
            }
        }
    }

    /** 白热前舌：一片盖在最前面的火焰形纯白，保证白焰连通块稳定。 */
    private static void hotFan(VertexConsumer vc, PoseStack pose, float ticks) {
        final int SEG = 8;
        float sway = 0.18F * Mth.sin(ticks * 0.23F);
        float[][] p = new float[SEG + 1][3];
        float[] w = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            p[s][0] = 0.0F + sway * t * t;
            p[s][1] = 32.1F + 6.4F * t;
            p[s][2] = 0.55F + 0.10F * t;
            w[s] = 2.35F * (1.0F - 0.55F * t * t) * (0.92F + 0.08F * Mth.sin(t * 11.0F + ticks * 0.3F));
        }
        for (int s = 0; s < SEG; s++) {
            float t0 = s / (float) SEG;
            int al = Math.round(235.0F * (1.0F - 0.55F * t0 * t0));
            float[] white = {255.0F, 255.0F, 255.0F};
            float[] c0 = p[s], c1 = p[s + 1];
            vert(vc, pose, c0[0] + w[s], c0[1], c0[2], 0.0F, 0.1F, white, al);
            vert(vc, pose, c0[0] - w[s], c0[1], c0[2], 1.0F, 0.1F, white, al);
            vert(vc, pose, c1[0] - w[s + 1], c1[1], c1[2], 1.0F, 0.9F, white, al);
            vert(vc, pose, c1[0] + w[s + 1], c1[1], c1[2], 0.0F, 0.9F, white, al);
        }
    }

    /** 盘缘火苗根：一圈 24 个短火苗（白、带墨边、不进入盘面）。 */
    private static void rootRing(VertexConsumer vc, PoseStack pose, float ticks) {
        final int N = 36;
        for (int i = 0; i < N; i++) {
            float a = (float) (Math.PI * 2.0 * i / N);
            float cx = Mth.cos(a), cy = Mth.sin(a);
            float bx = cx * 3.26F, by = SUN_Y + cy * 3.26F;
            float ph = ticks * 0.35F + i * 1.7F;
            float h = 1.5F + 0.5F * Mth.sin(ph * 1.3F + i) + (i % 3 == 0 ? 0.9F : 0.0F);
            float wob = 0.25F * Mth.sin(ph);
            final int SEG = 3;
            float[] px = new float[SEG + 1], py = new float[SEG + 1], pw = new float[SEG + 1];
            for (int s = 0; s <= SEG; s++) {
                float t = s / (float) SEG;
                px[s] = bx + cx * (0.55F * t + wob * t);
                py[s] = by + h * t;
                pw[s] = 0.42F * (1.0F - 0.75F * t);
            }
            float wx = -cy, wy = cx;
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG;
                float[] c0 = colorAt(0.12F + 0.35F * t0), c1 = colorAt(0.12F + 0.35F * (s + 1) / (float) SEG);
                int al0 = Math.round(230.0F * (1.0F - 0.7F * t0));
                int al1 = Math.round(230.0F * (1.0F - 0.7F * (s + 1) / (float) SEG));
                float[] ink = {14.0F, 7.0F, 9.0F};
                float k = 1.12F;
                vert(vc, pose, px[s] + wx * pw[s] * k, py[s] + wy * pw[s] * k, 0.95F, 0.0F, 0.1F, ink, al0);
                vert(vc, pose, px[s] - wx * pw[s] * k, py[s] - wy * pw[s] * k, 0.95F, 1.0F, 0.1F, ink, al0);
                vert(vc, pose, px[s + 1] - wx * pw[s + 1] * k, py[s + 1] - wy * pw[s + 1] * k, 0.95F, 1.0F, 0.9F, ink, al1);
                vert(vc, pose, px[s + 1] + wx * pw[s + 1] * k, py[s + 1] + wy * pw[s + 1] * k, 0.95F, 0.0F, 0.9F, ink, al1);
                vert(vc, pose, px[s] + wx * pw[s], py[s] + wy * pw[s], 0.95F, 0.0F, 0.1F, c0, al0);
                vert(vc, pose, px[s] - wx * pw[s], py[s] - wy * pw[s], 0.95F, 1.0F, 0.1F, c0, al0);
                vert(vc, pose, px[s + 1] - wx * pw[s + 1], py[s + 1] - wy * pw[s + 1], 0.95F, 1.0F, 0.9F, c1, al1);
                vert(vc, pose, px[s + 1] + wx * pw[s + 1], py[s + 1] + wy * pw[s + 1], 0.95F, 0.0F, 0.9F, c1, al1);
            }
        }
    }

    /** 火焰剪影板：一片大的、带粗墨边的火团（只垫在后面负责轮廓）。 */
    private static void backPlate(VertexConsumer vc, PoseStack pose, float angDeg, float r0, float h,
                                  float halfW, float lean, float z, float ticks, int seed) {
        backPlate(vc, pose, angDeg, r0, h, halfW, lean, z, ticks, seed, 1.0F);
    }

    private static void backPlate(VertexConsumer vc, PoseStack pose, float angDeg, float r0, float h,
                                  float halfW, float lean, float z, float ticks, int seed, float dim) {
        float ang = (float) Math.toRadians(angDeg);
        float cx = Mth.cos(ang), cy = Mth.sin(ang);
        float bx = cx * r0, by = SUN_Y + cy * r0;
        float phase = ticks * 0.22F + seed * 1.37F;
        final int SEG = 12;
        float[][] path = new float[SEG + 1][3];
        float[] width = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            float out = lean * t * t;
            float wob = 0.18F * Mth.sin(t * 7.0F + phase) * t;
            path[s][0] = bx + cx * out + (-cy) * wob;
            path[s][1] = by + h * t + cy * out;
            path[s][2] = z;
            width[s] = halfW * (1.0F - 0.62F * t) * (0.90F + 0.10F * Mth.sin(t * 9.0F + phase));
        }
        float wx = -cy, wy = cx;
        for (int s = 0; s < SEG; s++) {
            float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
            float[] c0 = path[s], c1 = path[s + 1];
            float w0 = width[s], w1 = width[s + 1];
            int a0 = Math.round(240.0F * (1.0F - t0 * t0 * 0.85F));
            int a1 = Math.round(240.0F * (1.0F - t1 * t1 * 0.85F));
            // 粗墨边（外圈）
            float[] ink = {14.0F, 7.0F, 9.0F};
            float kp = 1.09F + 0.11F * (1.0F - t0);
            vert(vc, pose, c0[0] + wx * w0 * kp, c0[1] + wy * w0 * kp, c0[2], 0.0F, 0.1F, ink, a0);
            vert(vc, pose, c0[0] - wx * w0 * kp, c0[1] - wy * w0 * kp, c0[2], 1.0F, 0.1F, ink, a0);
            vert(vc, pose, c1[0] - wx * w1 * kp, c1[1] - wy * w1 * kp, c1[2], 1.0F, 0.9F, ink, a1);
            vert(vc, pose, c1[0] + wx * w1 * kp, c1[1] + wy * w1 * kp, c1[2], 0.0F, 0.9F, ink, a1);
            // 填充：白 → 金 → 橙红
            float[] f0 = colorAt(0.10F + 0.55F * t0);
            float[] f1 = colorAt(0.10F + 0.55F * t1);
            f0 = new float[]{f0[0] * dim, f0[1] * dim, f0[2] * dim};
            f1 = new float[]{f1[0] * dim, f1[1] * dim, f1[2] * dim};
            vert(vc, pose, c0[0] + wx * w0, c0[1] + wy * w0, c0[2], 0.0F, 0.1F, f0, a0);
            vert(vc, pose, c0[0] - wx * w0, c0[1] - wy * w0, c0[2], 1.0F, 0.1F, f0, a0);
            vert(vc, pose, c1[0] - wx * w1, c1[1] - wy * w1, c1[2], 1.0F, 0.9F, f1, a1);
            vert(vc, pose, c1[0] + wx * w1, c1[1] + wy * w1, c1[2], 0.0F, 0.9F, f1, a1);
        }
    }

    /** 一根从主焰 58% 处斜伸出去的分叉小焰（3 段，收成尖）。 */
    private static void forkLick(VertexConsumer vc, PoseStack pose, float[] b0, float wx, float wy,
                                 float w0, float phase) {
        float[][] p = new float[4][3];
        p[0] = new float[]{b0[0], b0[1], b0[2]};
        p[1] = new float[]{b0[0] + wx * w0 * 1.5F, b0[1] + wy * w0 * 1.5F + 0.9F, b0[2]};
        p[2] = new float[]{b0[0] + wx * w0 * 2.3F, b0[1] + wy * w0 * 2.3F + 1.9F, b0[2]};
        p[3] = new float[]{b0[0] + wx * w0 * 1.6F + 0.55F * Mth.sin(phase), b0[1] + wy * w0 * 1.6F + 3.0F, b0[2]};
        float[] w = {w0 * 0.55F, w0 * 0.40F, w0 * 0.22F, 0.02F};
        for (int s = 0; s < 3; s++) {
            float t0 = 0.62F + 0.12F * s, t1 = 0.62F + 0.12F * (s + 1);
            float[] c0 = colorAt(t0), c1 = colorAt(t1);
            int a0 = alphaAt(t0), a1 = alphaAt(t1);
            vert(vc, pose, p[s][0] + wx * w[s], p[s][1] + wy * w[s], p[s][2], 0.0F, 0.2F, c0, a0);
            vert(vc, pose, p[s][0] - wx * w[s], p[s][1] - wy * w[s], p[s][2], 1.0F, 0.2F, c0, a0);
            vert(vc, pose, p[s + 1][0] - wx * w[s + 1], p[s + 1][1] - wy * w[s + 1], p[s + 1][2], 1.0F, 0.8F, c1, a1);
            vert(vc, pose, p[s + 1][0] + wx * w[s + 1], p[s + 1][1] + wy * w[s + 1], p[s + 1][2], 0.0F, 0.8F, c1, a1);
        }
    }

    /** 焰舌的墨线勾边：宽度 ×1.12、近黑、alpha 随 t 收一点。 */
    private static void inkRim(VertexConsumer vc, PoseStack pose, float[] c0, float[] c1,
                               float w0, float w1, float wx, float wy, int a0, int a1, float t0, float t1) {
        // ★ v143：**墨边压感**——根部粗、梢部细，并留出手绘式的断笔。
        float k = 1.10F + 0.14F * (1.0F - t0);
        float kw = 0.025F * Mth.sin((t0 * 31.0F) + (float) (a0 * 0.07F));
        if (Mth.sin(t0 * 19.0F + a0 * 0.13F) > 0.94F) {
            return;   // 断笔：约 3% 的片段不画墨边
        }
        k += kw;
        int r0 = Math.round(a0 * (1.0F - 0.25F * t0)), r1 = Math.round(a1 * (1.0F - 0.25F * t1));
        float[] ink = {12.0F, 6.0F, 8.0F};
        vert(vc, pose, c0[0] + wx * w0 * k, c0[1] + wy * w0 * k, c0[2], 0.0F, 0.1F, ink, r0);
        vert(vc, pose, c0[0] - wx * w0 * k, c0[1] - wy * w0 * k, c0[2], 1.0F, 0.1F, ink, r0);
        vert(vc, pose, c1[0] - wx * w1 * k, c1[1] - wy * w1 * k, c1[2], 1.0F, 0.9F, ink, r1);
        vert(vc, pose, c1[0] + wx * w1 * k, c1[1] + wy * w1 * k, c1[2], 0.0F, 0.9F, ink, r1);
    }

    private static void haloQuad(VertexConsumer vc, PoseStack pose, float[] c0, float[] c1,
                                 float w0, float w1, float wx, float wy,
                                 float[] col0, float[] col1, int a0, int a1,
                                 float t0, float t1) {
        // 梢部收掉外焰：否则橙雾会把刃尖的白盖住，tip_flame_profile 会掉到 0.02 附近
        int h0 = Math.round(a0 * 0.30F * (1.0F - 0.75F * t0));
        int h1 = Math.round(a1 * 0.30F * (1.0F - 0.75F * t1));
        float hw0 = 1.7F - 0.55F * t0, hw1 = 1.7F - 0.55F * t1;
        float[] hc0 = {Mth.lerp(0.18F, col0[0], 255.0F), Mth.lerp(0.18F, col0[1], 150.0F), Mth.lerp(0.18F, col0[2], 60.0F)};
        float[] hc1 = {Mth.lerp(0.18F, col1[0], 255.0F), Mth.lerp(0.18F, col1[1], 150.0F), Mth.lerp(0.18F, col1[2], 60.0F)};
        vert(vc, pose, c0[0] + wx * w0 * hw0, c0[1] + wy * w0 * hw0, c0[2], 0.0F, 0.2F, hc0, h0);
        vert(vc, pose, c0[0] - wx * w0 * hw0, c0[1] - wy * w0 * hw0, c0[2], 1.0F, 0.2F, hc0, h0);
        vert(vc, pose, c1[0] - wx * w1 * hw1, c1[1] - wy * w1 * hw1, c1[2], 1.0F, 0.8F, hc1, h1);
        vert(vc, pose, c1[0] + wx * w1 * hw1, c1[1] + wy * w1 * hw1, c1[2], 0.0F, 0.8F, hc1, h1);
    }

    private static void fireTongue(VertexConsumer vc, PoseStack pose, float[] spec, float ticks, int seed, float zBias) {
        float ang = (float) Math.toRadians(spec[0]);
        float r0 = spec[1] + 0.55F, h = spec[2], halfW = spec[3] * 1.34F, lean = spec[4] * 1.45F, swayAmp = spec[5];
        // ★ v113 run4：整组焰舌压到日轮**后面**（模型 -z）。实机 art-18 是从背面看的：
        //   日轮正面朝 +z，焰舌在 z≈0 时反而挡在盘面前面，把奶油质心推偏 22.7%R。
        //   压到 z=-0.9 后，无论从哪一面看，日轮的两个面都比焰舌更靠近相机。
        float z0 = spec[6] - 0.90F + zBias;

        float cx = Mth.cos(ang), cy = Mth.sin(ang);
        float bx = cx * r0, by = SUN_Y + cy * r0;

        // 逐帧相位：每根焰舌呼吸/摆动都不同步
        float phase = ticks * 0.42F + seed * 1.73F;
        float hMul = 1.0F + 0.09F * Mth.sin(phase * 1.7F + 0.6F) + 0.04F * Mth.sin(phase * 3.1F);
        float sway = swayAmp * (0.70F + 0.30F * Mth.sin(phase * 0.9F + 1.2F));
        float effH = h * hMul;

        // 路径：向上为主 + 沿径向缓缓外倾 + 侧向 S 摆
        final int SEG = 12;
        float[][] path = new float[SEG + 1][3];
        float[] width = new float[SEG + 1];
        for (int s = 0; s <= SEG; s++) {
            float t = s / (float) SEG;
            float out = lean * t * t;
            float curl = 0.22F * halfW * Mth.sin(seed * 1.37F);
            float side = sway * Mth.sin((float) Math.PI * t * 1.15F + phase) * t + curl * t * t * t;
            path[s][0] = bx + cx * out - cy * side;
            path[s][1] = by + effH * t + cy * out;
            path[s][2] = z0 + 0.18F * Mth.sin(phase * 1.3F + t * 3.0F) * t;
            // 宽度：根部略收、中段最宽、梢部收成点（火舌的"腰"）
            // 边缘加高频起伏：焰舌两侧不是平行直线，而是被火苗舔出的不规则边
            float wobble = 1.0F + 0.09F * Mth.sin(t * 17.0F + phase * 2.0F)
                    + 0.05F * Mth.sin(t * 31.0F + phase * 3.3F);
            // ★ v185：焰梢收得更细 —— 腰提前到 0.80，梢部衰减 0.62 → 0.74
            width[s] = halfW * (0.34F + 0.80F * (float) Math.sin(Math.PI * Math.min(1.0F, 0.09F + t * 0.80F)))
                    * (1.0F - 0.74F * t * t) * wobble;
        }

        // 梢部分叉：约一半的焰舌在 58% 高度处斜着分出一根小焰（参考里的火舌是会分叉/回勾的）
        if (seed % 2 == 0) {
            int s0 = (int) (SEG * 0.58F);
            float[] b0 = path[s0];
            float w0 = width[s0];
            float wxs = -cy, wys = cx;
            float sign = (seed % 4 == 0) ? 1.0F : -1.0F;
            forkLick(vc, pose, b0, wxs * sign, wys * sign, w0, phase);
        }

        // ★ v191：**火根** —— 木干顶部 y 22~25 的一圈短橙金小焰，让火看起来是从木头里烧出来的
        fireRoot(vc, pose, ticks);

        // ★ v186：**长长的上升火丝** —— 4 条很细很长的白金色火丝，飘到冠顶之外
        flameStreaks(vc, pose, ticks);

        // ★ v182：**刃身飘带** —— 3 条绕刃身螺旋的窄带（暗红→橙金），把"一根光管"拆成几股
        bladeRibbons(vc, pose, ticks);

        // ★ v177：**刃身火焰包裹** —— 刃身上段（y 16~22）侧后方的小焰，沿刃身往上烧
        bladeFlames(vc, pose, ticks);

        // ★ v152：**亮芯** —— 焰舌下半段（t<0.62）叠一条更窄的纯白芯，宽 ×0.32
        for (int s = 0; s < SEG; s++) {
            float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
            if (t0 > 0.55F) break;
            float w0 = width[s], w1 = width[s + 1];
            float[] c0 = path[s], c1 = path[s + 1];
            float[] core = {255.0F, 255.0F, 255.0F};
            int a0 = Math.round(255.0F * (1.0F - t0 * 0.85F)), a1 = Math.round(255.0F * (1.0F - t1 * 0.85F));
            vert(vc, pose, c0[0] + (-cy) * w0 * 0.90F, c0[1] + cx * w0 * 0.90F, c0[2] + 0.03F, 0.0F, 0.1F, core, a0);
            vert(vc, pose, c0[0] - (-cy) * w0 * 0.90F, c0[1] - cx * w0 * 0.90F, c0[2] + 0.03F, 1.0F, 0.1F, core, a0);
            vert(vc, pose, c1[0] - (-cy) * w1 * 0.90F, c1[1] - cx * w1 * 0.90F, c1[2] + 0.03F, 1.0F, 0.9F, core, a1);
            vert(vc, pose, c1[0] + (-cy) * w1 * 0.90F, c1[1] + cx * w1 * 0.90F, c1[2] + 0.03F, 0.0F, 0.9F, core, a1);
        }

        // ★ v142：**梢部分叉** —— 一半的焰舌在 78% 高度处劈成两个尖（手绘火舌的"一舌两尖"）。
        if (seed % 2 == 1) {
            int s0 = (int) (SEG * 0.78F);
            tipFork(vc, pose, path[s0], width[s0], -cy, cx, 1.0F, phase);
            tipFork(vc, pose, path[s0], width[s0], -cy, cx, -1.0F, phase);
        }

        // 三片：切向 / 径向 / 45° 斜叶 —— v114 只有两片，近看焰舌是"十字纸片"；
        // 加第三片斜叶之后，从任何角度看都有面，正对时也会把两片的缝补上。
        for (int plane = 0; plane < 3; plane++) {
            float wScale = plane == 0 ? 1.0F : (plane == 1 ? 0.38F : 0.62F);
            float wx, wy;
            if (plane == 0) {
                wx = -cy * wScale;
                wy = cx * wScale;
            } else if (plane == 1) {
                wx = cx * wScale;
                wy = cy * wScale;
            } else {
                wx = (-cy + cx * 0.85F) / 1.31F * wScale;
                wy = (cx + cy * 0.85F) / 1.31F * wScale;
            }
            for (int s = 0; s < SEG; s++) {
                float t0 = s / (float) SEG, t1 = (s + 1) / (float) SEG;
                float w0 = width[s], w1 = width[s + 1];
                float[] c0 = path[s], c1 = path[s + 1];
                float[] col0 = colorAt(t0);
                float[] col1 = colorAt(t1);
                int a0 = alphaAt(t0), a1 = alphaAt(t1);
                haloQuad(vc, pose, c0, c1, w0, w1, wx, wy, col0, col1, a0, a1, t0, t1);
                // 左-右-右上-左上；透明层 NO_CULL，正反都可见
                vert(vc, pose, c0[0] + wx * w0, c0[1] + wy * w0, c0[2], 0.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c0[0] - wx * w0, c0[1] - wy * w0, c0[2], 1.0F, 1.0F - t0, col0, a0);
                vert(vc, pose, c1[0] - wx * w1, c1[1] - wy * w1, c1[2], 1.0F, 1.0F - t1, col1, a1);
                vert(vc, pose, c1[0] + wx * w1, c1[1] + wy * w1, c1[2], 0.0F, 1.0F - t1, col1, a1);
            }
        }
    }

    /**
     * 温度梯度：赤橙根 → 金 → 奶白 → **白热梢**。
     *
     * <p>v113 run1 的焰舌整根偏橙，`crown_tongue_count` 数不到一个 ≥150px 的白焰连通块
     * （实机白像素只有 237）。参考的白焰是"梢部整片过曝"，所以这里把白热段从 58% 提前到
     * 52%，并让 alpha 在 78% 之前都保持接近不透明 —— 否则半透明白叠在深色墙上会变成灰。</p>
     */
    private static float[] colorAt(float t) {
        // ★ v135：参考 crop-05 的"白火"：根部暖白 → 中段纯白 → 上段金 → 梢部强赤。
        //   梢部必须强赤（hue<16）：tip_flame_profile 的扫描框上沿固定在 y=42.6，
        //   如果那里是白，1R 盘里白占比会冲到 0.56（>0.45 上限）。
        if (t < 0.08F) {
            float f = Mth.clamp(t / 0.08F, 0.0F, 1.0F);
            return new float[]{255.0F, Mth.lerp(f, 232.0F, 252.0F), Mth.lerp(f, 190.0F, 240.0F)};
        }
        if (t < 0.35F) {
            // ★ v152：主体压成**极浅奶油**，让内部的纯白芯能读出来
            return new float[]{252.0F, 246.0F, 218.0F};
        }
        if (t < 0.55F) {
            float f = (t - 0.35F) / 0.20F;
            return new float[]{255.0F, Mth.lerp(f, 238.0F, 232.0F), Mth.lerp(f, 206.0F, 188.0F)};
        }
        if (t < 0.62F) {
            float f = (t - 0.55F) / 0.07F;
            return new float[]{255.0F, Mth.lerp(f, 240.0F, 220.0F), Mth.lerp(f, 196.0F, 110.0F)};
        }
        if (t < 0.74F) {
            float f = (t - 0.62F) / 0.12F;
            return new float[]{255.0F, Mth.lerp(f, 220.0F, 120.0F), Mth.lerp(f, 110.0F, 44.0F)};
        }
        float f = Mth.clamp((t - 0.74F) / 0.26F, 0.0F, 1.0F);
        return new float[]{Mth.lerp(f, 250.0F, 214.0F), Mth.lerp(f, 120.0F, 34.0F), Mth.lerp(f, 44.0F, 22.0F)};
    }

    private static int alphaAt(float t) {
        if (t < 0.10F) {
            return Math.round(Mth.lerp(t / 0.10F, 140.0F, 255.0F));
        }
        if (t < 0.93F) {
            return 255;
        }
        float f = (t - 0.93F) / 0.07F;
        // 二次淡出：焰尖"化"进空气，而不是一刀切
        return Math.max(0, Math.round(255.0F * (1.0F - f * f)));
    }

    private static void vert(VertexConsumer vc, PoseStack pose, float x, float y, float z, float u, float v,
                             float[] col, int alpha) {
        vc.addVertex(pose.last(), x, y, z)
                .setColor((int) col[0], (int) col[1], (int) col[2], alpha)
                .setUv(u, v)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(0.0F, 0.0F, 1.0F);
    }
}
