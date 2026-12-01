package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * 新的「炭黑死木」主干与枝桠：**真正的 3D 锥形弯管**，不是一摞矩形板。
 *
 * <p>旧实现（trunk.json，367 个 cuboid）在特写里读成"黑色木板/黑棍"：
 * 原版 BlockElement 的旋转只能落在 ±22.5/±45°，一根枝只能用几段直盒拼，
 * 而且为了侧视体量还要在 ±z 复制三份。用户的原话是"像树枝一样插出去"。
 * 这里改用运行时生成的管状网格：Catmull-Rom 样条 + 半径渐细 + 六边形截面，
 * 每根枝的走向可以任意弯曲，梢部收成尖；握把也换成同一个生成器的圆管。</p>
 *
 * <p>为什么不用烘焙 JSON：原版模型格式没有"管"和"任意角度"，而这里只需要
 * 位置/颜色/UV/光照图，{@code unlitCutout} 的 NEW_ENTITY 顶点格式已经够用。
 * 坐标是模型单位（1 单位 = 1/16 格），入口统一 {@code pose.scale(1/16)}。</p>
 */
final class BladeTrunkMesh {
    private static final ResourceLocation BARK =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/bark.png");
    /** 握把/项圈复用木干包裹贴图：黑树皮贴图太暗，握把会读成一根死黑棍。 */
    private static final ResourceLocation FORK_WOOD =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/fork_wood.png");
    private static final ResourceLocation SHELL =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/grip_wood.png");
    private static final ResourceLocation FLAME =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/flame_dyn.png");
    // ★ v112：6 边 → 10 边、每段 4 → 5 采样。v111 的特写里圆柱的棱线是**直接看得见**的
    //   （6 边 = 每 60° 一个硬折角，光一打就是六条亮棱），这是"低模味"最大的一项。
    //   10 边 + 半径为**扰动值**后，截面不再是正多边形，棱线被树皮起伏打散。
    private static final int SIDES = 10;
    private static final int SUB = 5; // 每两个控制点之间的采样段数

    private BladeTrunkMesh() {
    }

    /** 手工调过的枝干骨架：{x,y,z} 控制点 + 半径（基部粗、梢部细）。 */
    private static final float[][][] BRANCHES = {
            // —— 下段：从握把上方斜向下扎出去的一团根枝 ——
            {{-0.6f, 6.2f, 0.4f}, {-2.4f, 5.6f, 1.0f}, {-4.2f, 4.6f, 1.7f}, {-5.6f, 3.1f, 2.4f}},
            {{0.7f, 7.2f, -0.5f}, {2.6f, 6.6f, -1.1f}, {4.5f, 5.8f, -1.8f}, {5.9f, 4.4f, -2.5f}},
            {{-0.4f, 8.4f, 0.6f}, {-2.8f, 8.8f, 1.6f}, {-4.8f, 8.4f, 2.7f}, {-6.2f, 9.6f, 3.4f}},
            {{0.5f, 9.8f, -0.4f}, {2.9f, 10.4f, -1.3f}, {4.9f, 11.2f, -2.2f}, {6.4f, 12.6f, -3.0f}},
            // —— 中段：更细、更稀疏，给侧视/俯视一点缠结 ——
            {{-0.5f, 12.2f, 0.6f}, {-2.7f, 13.0f, 1.5f}, {-4.4f, 14.4f, 2.4f}, {-5.6f, 16.0f, 3.2f}},
            {{0.6f, 14.0f, -0.7f}, {3.0f, 14.4f, -1.5f}, {5.0f, 15.4f, -2.4f}, {6.6f, 17.0f, -3.2f}},
            {{-0.6f, 16.4f, 0.5f}, {-2.4f, 17.4f, 1.4f}, {-3.8f, 19.0f, 2.2f}, {-4.8f, 20.8f, 2.8f}},
            {{0.6f, 18.2f, -0.6f}, {2.5f, 19.0f, -1.4f}, {4.0f, 20.6f, -2.2f}, {5.2f, 22.2f, -2.8f}},
            // —— 上段：围绕日轮的黑色鹿角，参考里最抓眼的一圈 ——
            {{-1.2f, 23.4f, 0.3f}, {-3.2f, 25.6f, 0.9f}, {-4.8f, 28.4f, 1.5f}, {-5.8f, 31.8f, 2.0f}, {-6.2f, 35.0f, 2.4f}},
            {{1.3f, 24.0f, -0.4f}, {3.4f, 26.2f, -1.0f}, {5.0f, 29.2f, -1.6f}, {6.0f, 32.6f, -2.2f}, {6.4f, 35.8f, -2.6f}},
            {{-0.8f, 27.0f, 0.5f}, {-2.4f, 29.0f, 1.2f}, {-3.6f, 31.6f, 1.8f}, {-4.4f, 34.2f, 2.2f}},
            {{0.9f, 28.0f, -0.5f}, {2.6f, 30.2f, -1.2f}, {3.8f, 32.8f, -1.8f}, {4.6f, 35.4f, -2.2f}},
            // —— 前后向的枝：从侧面/俯视也有东西可看，但不复制三份 ——
            {{0.3f, 7.6f, 1.2f}, {0.8f, 6.8f, 2.8f}, {1.4f, 5.6f, 4.0f}, {2.0f, 4.4f, 4.8f}},
            {{-0.4f, 10.6f, -1.4f}, {-1.2f, 9.8f, -3.0f}, {-2.0f, 8.6f, -4.2f}, {-2.8f, 7.4f, -5.0f}},
            {{0.4f, 15.2f, 1.5f}, {1.4f, 14.4f, 3.0f}, {2.2f, 13.2f, 4.2f}, {2.8f, 12.0f, 5.0f}},
            {{-0.3f, 20.0f, -1.4f}, {-1.4f, 19.0f, -2.8f}, {-2.4f, 17.8f, -4.0f}, {-3.2f, 16.6f, -4.8f}},
    };

    private static final float[][] BRANCH_RADII = {
            {0.55f, 0.40f, 0.22f, 0.04f},
            {0.55f, 0.42f, 0.24f, 0.04f},
            {0.48f, 0.36f, 0.20f, 0.04f},
            {0.46f, 0.34f, 0.18f, 0.03f},
            {0.42f, 0.30f, 0.16f, 0.03f},
            {0.42f, 0.30f, 0.16f, 0.03f},
            {0.36f, 0.26f, 0.14f, 0.03f},
            {0.36f, 0.26f, 0.14f, 0.03f},
            {0.42f, 0.31f, 0.18f, 0.08f, 0.02f},
            {0.42f, 0.31f, 0.18f, 0.08f, 0.02f},
            {0.30f, 0.22f, 0.12f, 0.02f},
            {0.30f, 0.22f, 0.12f, 0.02f},
            {0.35f, 0.25f, 0.12f, 0.02f},
            {0.32f, 0.22f, 0.10f, 0.02f},
            {0.28f, 0.20f, 0.10f, 0.02f},
            {0.24f, 0.16f, 0.08f, 0.02f},
    };

    /**
     * ★ v116：**三根真正的主分叉**（基部半径 1.0~1.2，几乎和躯干一样粗）。
     *
     * <p>v114 的 16 根枝最粗也只有 0.7，实机里始终读成"一根红柱 + 一圈细刺"。
     * 参考的炭木是**分叉的树**：中段就有一两根和主干同量级的大枝斜插出去。
     * 这三根从 y≈9~13 的树干表面长出、先横后竖，带自己的二级细枝。</p>
     */
    private static final float[][][] THICK = {
            {{1.20F, 9.2F, 0.35F}, {2.55F, 11.8F, 1.05F}, {3.45F, 15.2F, 1.85F}, {3.95F, 19.4F, 2.45F}},
            {{-1.15F, 12.8F, -0.30F}, {-2.60F, 15.0F, -0.95F}, {-3.55F, 18.4F, -1.70F}, {-4.05F, 22.6F, -2.25F}},
            {{-0.95F, 6.8F, 1.05F}, {-2.30F, 8.8F, 2.30F}, {-3.20F, 11.6F, 3.35F}, {-3.85F, 15.2F, 4.10F}},
    };
    private static final float[][] THICK_RADII = {
            {1.18F, 0.92F, 0.55F, 0.10F},
            {1.10F, 0.86F, 0.50F, 0.09F},
            {1.05F, 0.80F, 0.46F, 0.09F},
    };

    private static final float[][][] FORKS = {
            {{-2.4f, 5.6f, 1.0f}, {-3.6f, 6.8f, 1.8f}, {-4.4f, 8.2f, 2.4f}},
            {{2.6f, 6.6f, -1.1f}, {3.8f, 7.8f, -1.8f}, {4.6f, 9.2f, -2.4f}},
            {{-2.8f, 8.8f, 1.6f}, {-4.2f, 9.8f, 2.5f}, {-5.0f, 11.2f, 3.2f}},
            {{2.9f, 10.4f, -1.3f}, {4.2f, 11.4f, -2.1f}, {5.0f, 12.8f, -2.8f}},
            {{-2.7f, 13.0f, 1.5f}, {-4.0f, 12.2f, 2.3f}, {-5.0f, 11.2f, 3.0f}},
            {{3.0f, 14.4f, -1.5f}, {4.4f, 13.8f, -2.3f}, {5.4f, 12.8f, -3.0f}},
            {{-3.2f, 25.6f, 0.9f}, {-4.8f, 26.6f, 1.7f}, {-5.8f, 28.0f, 2.2f}},
            {{3.4f, 26.2f, -1.0f}, {5.0f, 27.2f, -1.8f}, {6.0f, 28.6f, -2.3f}},
    };

    private static final float[][] FORK_RADII = {
            {0.22f, 0.12f, 0.02f}, {0.22f, 0.12f, 0.02f},
            {0.18f, 0.10f, 0.02f}, {0.18f, 0.10f, 0.02f},
            {0.18f, 0.10f, 0.02f}, {0.18f, 0.10f, 0.02f},
            {0.20f, 0.12f, 0.02f}, {0.20f, 0.12f, 0.02f},
    };

    private static VertexConsumer OUTLINE_VC = null;

    private static boolean outline() {
        return OUTLINE_VC != null;
    }

    /** ★ v139：枝条墨线（inverted hull）：半径 ×1.06、反向绕序、近黑。 */
    static void renderOutline(PoseStack pose, MultiBufferSource buffer, int light, int overlay, float ticks) {
        OUTLINE_VC = buffer.getBuffer(BladeRenderTypes.unlitCutout(OUTLINE_TEX));
        try {
            render(pose, buffer, light, overlay, ticks);
        } finally {
            OUTLINE_VC = null;
        }
    }

    private static final ResourceLocation OUTLINE_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/outline2.png");

    static void render(PoseStack pose, MultiBufferSource buffer, int light, int overlay, float ticks) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);

        // ★ v114：握把先单独取一张"红木"贴图（shell_wrap），用完后才切到枝桠的黑树皮。
        //   BufferSource 的 builder 按「取 buffer 的顺序」依次结束/落盘，所以先 wood 后 bark 是安全的。
        VertexConsumer wood = outline() ? OUTLINE_VC : buffer.getBuffer(BladeRenderTypes.unlitCutout(SHELL));

        // 握把：圆管 + 底端折断的短茬 + 缠枝
        tube(wood, pose, new float[][]{
                {0.0f, -4.30f, 0.0f}, {0.0f, -2.60f, 0.0f}, {0.0f, -0.60f, 0.0f},
                {0.0f, 1.40f, 0.0f}, {0.0f, 2.80f, 0.0f}
        }, new float[]{1.06f, 1.04f, 1.00f, 0.96f, 0.94f}, 8, 196, 150, 132, light, overlay, 0.22f, 0.0f, 0.50F);

        tube(wood, pose, new float[][]{
                {0.0f, -4.30f, 0.0f}, {0.15f, -4.90f, 0.0f}, {-0.05f, -5.55f, 0.10f}
        }, new float[]{1.00f, 0.62f, 0.14f}, 8, 176, 136, 120, light, overlay, 2.0f, 0.0f, 0.50F);

        // 握把上的细缠枝（螺旋）
        float[][] helix = new float[26][3];
        for (int i = 0; i < 26; i++) {
            float t = i / 25.0F;
            float a = (float) (t * Math.PI * 4.6 + 0.4);
            float r = 0.93F - 0.05F * t;
            helix[i] = new float[]{(float) Math.cos(a) * r, Mth.lerp(t, -3.9F, 2.45F), (float) Math.sin(a) * r};
        }
        tube(wood, pose, helix, uniform(26, 0.105f), 6, 120, 88, 78, light, overlay, 1.0f, 1.5f, 0.52F);
        // 第二股反向缠绳：两根交叉才像"缠过"的柄，而不是套了个弹簧
        float[][] helix2 = new float[26][3];
        for (int i = 0; i < 26; i++) {
            float t = i / 25.0F;
            float a = (float) (-t * Math.PI * 4.6 + 2.1);
            float r = 1.01F - 0.04F * t;
            helix2[i] = new float[]{(float) Math.cos(a) * r, Mth.lerp(t, -3.95F, 2.5F), (float) Math.sin(a) * r};
        }
        tube(wood, pose, helix2, uniform(26, 0.090f), 6, 108, 80, 72, light, overlay, 1.0f, 2.7f, 0.52F);

        // 断面/项圈：把握把与熔芯外壳接起来
        tube(wood, pose, new float[][]{
                {0.0f, 3.20f, 0.0f}, {0.0f, 4.20f, 0.0f}, {0.0f, 5.40f, 0.0f}
        }, new float[]{1.10f, 1.34f, 1.22f}, 8, 170, 132, 118, light, overlay, 3.0f, 0.0f, 0.50F);

        // 断桩：从项圈斜出，短、粗、收尖
        for (int i = 0; i < 6; i++) {
            float side = (i % 2 == 0) ? 1 : -1;
            float y = 3.7f + i * 0.30f;
            float z = ((i % 3) - 1) * 0.55f;
            tube(wood, pose, new float[][]{
                    {side * 0.7f, y, z},
                    {side * 1.6f, y + 0.4f, z + 0.35f},
                    {side * 2.3f, y + 0.1f, z + 0.65f}
            }, new float[]{0.24f, 0.13f, 0.02f}, 5, 160, 132, 120, light, overlay, 4.0f, i * 0.7f, 0.50F);
        }

        // 底端爪根：四根从柄底向外下方钩起，代替“一根直棍”
        for (int i = 0; i < 4; i++) {
            float a = (float) (i * Math.PI * 0.5 + 0.45);
            float ca = Mth.cos(a), sa = Mth.sin(a);
            tube(wood, pose, new float[][]{
                    {ca * 0.10f, -4.15f, sa * 0.10f},
                    {ca * 0.85f, -4.95f, sa * 0.85f},
                    {ca * 1.50f, -5.45f, sa * 1.50f},
                    {ca * 2.05f, -5.05f, sa * 2.05f}
            }, new float[]{0.46f, 0.36f, 0.20f, 0.035f}, 7, 150, 112, 100, light, overlay, 6.0f, i * 1.3f, 0.50F);
        }

        // 主分叉用红木贴图（独立文件 ⇒ 独立 RenderType）：它们是树干的延续，不该读成黑刺
        VertexConsumer fork = outline() ? OUTLINE_VC : buffer.getBuffer(BladeRenderTypes.unlitCutout(FORK_WOOD));
        // 主分叉（粗）
        for (int i = 0; i < THICK.length; i++) {
            tube(fork, pose, THICK[i], scaled(THICK_RADII[i], 1.0F), SIDES,
                    196, 152, 132, light, overlay, 0.55f + i * 0.12f, 1.9f + i * 0.7f, 0.50F);
            // 瘤环：在分叉长出来的地方套一圈鼓起，遮住"管直接插进外壳"的接缝
            float[] b0 = THICK[i][0];
            float[] b1 = THICK[i][1];
            float dx0 = b1[0] - b0[0], dy0 = b1[1] - b0[1], dz0 = b1[2] - b0[2];
            float dl = (float) Math.sqrt(dx0 * dx0 + dy0 * dy0 + dz0 * dz0);
            if (dl > 1.0E-4F) {
                dx0 /= dl; dy0 /= dl; dz0 /= dl;
                float[][] collar = {
                        {b0[0] - dx0 * 0.75F, b0[1] - dy0 * 0.75F, b0[2] - dz0 * 0.75F},
                        {b0[0] + dx0 * 0.15F, b0[1] + dy0 * 0.15F, b0[2] + dz0 * 0.15F},
                        {b0[0] + dx0 * 1.05F, b0[1] + dy0 * 1.05F, b0[2] + dz0 * 1.05F}
                };
                tube(fork, pose, collar, new float[]{1.62F, 1.48F, 0.98F}, SIDES,
                        176, 132, 112, light, overlay, 0.18f, 2.2f + i * 0.6f, 0.50F);
            }
            // 每根粗枝再分两根细枝
            float[][] br = THICK[i];
            for (int k = 0; k < 2; k++) {
                float t = 0.38F + k * 0.30F;
                float[] b = catmull(br, t);
                float[] tan = catmullTangent(br, t);
                float tl = (float) Math.sqrt(tan[0] * tan[0] + tan[1] * tan[1] + tan[2] * tan[2]);
                if (tl < 1.0E-4F) continue;
                tan[0] /= tl; tan[1] /= tl; tan[2] /= tl;
                float[][] fr = frame(tan);
                float[] sd = fr[0], upv = fr[1];
                float sign = ((i + k) % 2 == 0) ? 1.0F : -1.0F;
                float len = 3.4F * (1.0F - 0.25F * t);
                float[] p1 = {b[0] + sd[0] * sign * len * 0.45F + tan[0] * len * 0.25F,
                        b[1] + sd[1] * sign * len * 0.45F + tan[1] * len * 0.25F,
                        b[2] + sd[2] * sign * len * 0.45F + tan[2] * len * 0.25F};
                float[] p2 = {b[0] + sd[0] * sign * len * 0.85F + tan[0] * len * 0.70F + upv[0] * len * 0.15F,
                        b[1] + sd[1] * sign * len * 0.85F + tan[1] * len * 0.70F + upv[1] * len * 0.15F,
                        b[2] + sd[2] * sign * len * 0.85F + tan[2] * len * 0.70F + upv[2] * len * 0.15F};
                tube(fork, pose, new float[][]{b, p1, p2},
                        new float[]{0.28F, 0.16F, 0.02F}, 6,
                        170, 132, 114, light, overlay, 1.1f + i * 0.15f + k * 0.1f, i * 1.3f + k, 0.50F);
            }
        }

        // 切到黑树皮：枝桠/断桩/树瘤
        VertexConsumer vc = outline() ? OUTLINE_VC : buffer.getBuffer(BladeRenderTypes.unlitCutout(BARK));

        // 主枝
        for (int i = 0; i < BRANCHES.length; i++) {
            tube(vc, pose, BRANCHES[i], scaled(BRANCH_RADII[i], i >= 8 ? 1.55F : 1.30F), SIDES,
                    148, 118, 110, light, overlay, 5.0f + i * 0.37f, i * 0.83f, 0.48F);
        }
        // 分叉
        for (int i = 0; i < FORKS.length; i++) {
            tube(vc, pose, FORKS[i], scaled(FORK_RADII[i], 1.30F), 7,
                    142, 114, 106, light, overlay, 13.0f + i * 0.29f, i * 1.21f, 0.48F);
        }
        // ★ v112：二级细枝 —— 主枝在 42%/68% 处各分出一根更细的枝，梢部回勾。
        //   参考里的枝是"一团纠缠的黑线"，不是 16 根互不相干的尖刺；这些细枝专门负责在
        //   剪影上制造分叉与回勾，近看也有层次。
        for (int i = 0; i < BRANCHES.length; i++) {
            float[][] br = BRANCHES[i];
            for (int k = 0; k < 2; k++) {
                float t = 0.42F + k * 0.26F;
                float[] b = catmull(br, t);
                float[] tan = catmullTangent(br, t);
                float tl = (float) Math.sqrt(tan[0] * tan[0] + tan[1] * tan[1] + tan[2] * tan[2]);
                if (tl < 1.0E-4F) continue;
                tan[0] /= tl; tan[1] /= tl; tan[2] /= tl;
                float[][] fr = frame(tan);
                float[] sd = fr[0], upv = fr[1];
                float sign = ((i + k) % 2 == 0) ? 1.0F : -1.0F;
                float len = 2.9F * (1.0F - 0.30F * t);
                float[] p1 = {b[0] + sd[0] * sign * len * 0.45F + tan[0] * len * 0.22F,
                        b[1] + sd[1] * sign * len * 0.45F + tan[1] * len * 0.22F,
                        b[2] + sd[2] * sign * len * 0.45F + tan[2] * len * 0.22F};
                float[] p2 = {b[0] + sd[0] * sign * len * 0.88F + tan[0] * len * 0.62F + upv[0] * len * 0.12F,
                        b[1] + sd[1] * sign * len * 0.88F + tan[1] * len * 0.62F + upv[1] * len * 0.12F,
                        b[2] + sd[2] * sign * len * 0.88F + tan[2] * len * 0.62F + upv[2] * len * 0.12F};
                float[] p3 = {p2[0] + sd[0] * sign * len * 0.30F + tan[0] * len * 0.30F - upv[0] * len * 0.22F,
                        p2[1] + sd[1] * sign * len * 0.30F + tan[1] * len * 0.30F - upv[1] * len * 0.22F,
                        p2[2] + sd[2] * sign * len * 0.30F + tan[2] * len * 0.30F - upv[2] * len * 0.22F};
                tube(vc, pose, new float[][]{b, p1, p2, p3},
                        new float[]{0.17F, 0.11F, 0.055F, 0.012F}, 6,
                        138, 110, 102, light, overlay, 18.0f + i * 0.51f + k, i * 1.7f + k * 0.9f, 0.48F);
            }
        }
        // ★ 躯干上的短断枝：不需要很长，只要在剪影上“咬”出几个缺口。
        //   参考的炭木不是光滑圆柱，而是一段到处是断枝的烧焦树干。
        float[][] stubs = {
                {1.15f, 9.0f, 0.55f, 1.35f, -0.55f, 0.45f},
                {-1.20f, 10.8f, -0.50f, -1.45f, -0.50f, -0.40f},
                {1.25f, 12.6f, 0.30f, 1.55f, -0.40f, 0.30f},
                {-1.15f, 14.4f, 0.60f, -1.35f, -0.55f, 0.50f},
                {1.20f, 16.2f, -0.60f, 1.40f, -0.45f, -0.55f},
                {-1.25f, 18.0f, 0.35f, -1.50f, -0.60f, 0.35f},
                {1.15f, 20.2f, 0.55f, 1.35f, -0.45f, 0.50f},
                {-1.10f, 22.2f, -0.45f, -1.30f, -0.50f, -0.40f},
                {0.55f, 11.5f, 1.55f, 0.70f, -0.35f, 2.15f},
                {-0.50f, 15.8f, -1.50f, -0.65f, -0.40f, -2.10f},
                {0.45f, 20.0f, 1.45f, 0.60f, -0.30f, 2.00f},
                {-0.40f, 23.6f, -1.35f, -0.55f, -0.35f, -1.90f},
        };
        for (int i = 0; i < stubs.length; i++) {
            float[] q = stubs[i];
            float x0 = q[0], y0 = q[1], z0 = q[2];
            float x1 = x0 + q[3] * 1.45F, y1 = y0 + q[4] * 1.45F, z1 = z0 + q[5] * 1.45F;
            tube(vc, pose, new float[][]{
                    {x0, y0, z0},
                    {x0 + q[3] * 0.55f, y0 + q[4] * 0.55f, z0 + q[5] * 0.55f},
                    {x1, y1, z1}
            }, new float[]{0.46f, 0.25f, 0.03f}, 6, 132, 106, 96, light, overlay, 28.0f + i * 0.23f, i * 1.1f, 0.48F);
        }
        // 垂落的根须
        float[][] rootDefs = {
                {-1.40f, -0.40f, 2.8f}, {-0.80f, 0.50f, 3.2f}, {-0.20f, -0.20f, 3.9f},
                {0.45f, 0.40f, 3.4f}, {1.00f, 0.00f, 2.7f}, {1.50f, -0.50f, 2.3f}, {-0.45f, 0.75f, 2.2f}
        };
        for (int i = 0; i < rootDefs.length; i++) {
            float x = rootDefs[i][0], z = rootDefs[i][1], len = rootDefs[i][2];
            tube(vc, pose, new float[][]{
                    {x * 0.55f, -3.95f, z * 0.55f},
                    {x * 1.25f, -3.95f - len * 0.45f, z * 1.15f},
                    {x * 1.75f, -3.95f - len * 0.85f, z * 1.65f}
            }, new float[]{0.21f, 0.13f, 0.018f}, 6, 134, 108, 100, light, overlay, 23.0f + i * 0.41f, i * 0.9f, 0.48F);
        }

        // ★ v111：贴着有机外壳走的焦皮脊线 / 墨线 / 炽缝 —— 把“光滑红管”变成一段烧裂的炭木。
        //   注意：BufferSource 一次只能有一个正在构建的 buffer；焦皮（cutout）全部写完后
        //   才能 getBuffer(加性)，否则会把正在写的 cutout builder 结束掉（Not building! 崩溃）。
        bodyBark(vc, buffer, pose, light, overlay);

        pose.popPose();
    }

    /** 贴在外壳表面的焦皮脊线 / 黑墨枝纹 / 炽热裂缝（v111）。 */
    private static void bodyBark(VertexConsumer vc, MultiBufferSource buffer, PoseStack pose, int light, int overlay) {
        // —— 纵向焦皮脊：6 条，**不等距/不等长**，避免读成“一条一条的条纹” ——
        //   {theta, y0, y1, baseRadius, amp, phase}
        float[][] ridges = {
                {-1.04F, 6.0F, 19.5F, 0.070F, 0.040F, 0.2F},
                {-0.55F, 8.5F, 22.0F, 0.052F, 0.050F, 1.7F},
                {-0.10F, 5.4F, 16.4F, 0.085F, 0.035F, 3.1F},
                {0.42F, 9.0F, 21.0F, 0.058F, 0.055F, 4.6F},
                {0.90F, 6.8F, 18.2F, 0.048F, 0.042F, 5.9F},
                {1.20F, 10.2F, 20.8F, 0.062F, 0.030F, 2.4F},
        };
        for (int i = 0; i < ridges.length; i++) {
            float[] q = ridges[i];
            float baseTheta = q[0], y0 = q[1], y1 = q[2], baseRad = q[3], amp = q[4], ph = q[5];
            int n = 12;
            float[][] pts = new float[n][3];
            float[] radii = new float[n];
            for (int j = 0; j < n; j++) {
                float t = j / (float) (n - 1);
                float y = Mth.lerp(t, y0, y1);
                float th = baseTheta + 0.060F * Mth.sin(y * 1.35F + ph) + 0.030F * Mth.sin(y * 3.7F + ph * 1.7F);
                BladeOrganicShell.surfacePoint(y, th, pts[j]);
                float nx = pts[j][0], nz = pts[j][2];
                float nl = (float) Math.sqrt(nx * nx + nz * nz);
                if (nl < 1.0E-4F) { nx = 0; nz = 1; nl = 1; }
                float off = 0.032F + 0.022F * (float) Math.sin(t * 2.7F + ph);
                pts[j][0] += nx / nl * off;
                pts[j][2] += nz / nl * off;
                radii[j] = 0.018F + (baseRad + amp * (float) Math.sin(Math.PI * t)) * (0.80F + 0.20F * (float) Math.sin(t * 4.3F + ph));
            }
            tube(vc, pose, pts, radii, 6, 68, 52, 44, light, overlay, 9.0f + i * 0.7f, ph, 0.46F);
        }

        // —— 正面黑墨枝纹：5 条横穿红芯的细枝，参考里最显眼的“墨线” ——
        for (int i = 0; i < 5; i++) {
            int n = 13;
            float[][] pts = new float[n][3];
            float[] radii = new float[n];
            for (int j = 0; j < n; j++) {
                float t = j / (float) (n - 1);
                float th = -1.28F + 2.56F * t;
                float y = 8.0F + i * 2.7F + 1.35F * (float) Math.sin(t * 6.2F + i * 1.7F) + 0.9F * t;
                BladeOrganicShell.surfacePoint(y, th, pts[j]);
                float nx = pts[j][0], nz = pts[j][2];
                float nl = (float) Math.sqrt(nx * nx + nz * nz);
                if (nl < 1.0E-4F) { nx = 0; nz = 1; nl = 1; }
                pts[j][0] += nx / nl * 0.055F;
                pts[j][2] += nz / nl * 0.055F;
                radii[j] = 0.038F + 0.018F * (float) Math.sin(Math.PI * t);
            }
            tube(vc, pose, pts, radii, 4, 12, 8, 7, light, overlay, 12.0f + i * 0.5f, i * 1.1f, 0.60F);
        }

        // —— 三块翘起的焦皮：短、厚、只在侧面/下段 ——
        float[][] plates = {
                {-0.62F, 9.0F, 12.2F, 0.14F},
                {0.55F, 14.0F, 17.0F, 0.12F},
                {-0.35F, 18.0F, 21.4F, 0.10F},
        };
        for (int i = 0; i < plates.length; i++) {
            float th = plates[i][0], y0 = plates[i][1], y1 = plates[i][2], rad = plates[i][3];
            int n = 7;
            float[][] pts = new float[n][3];
            float[] radii = new float[n];
            for (int j = 0; j < n; j++) {
                float t = j / (float) (n - 1);
                float y = Mth.lerp(t, y0, y1);
                float theta = th + 0.10F * (float) Math.sin(t * 3.0F + i);
                BladeOrganicShell.surfacePoint(y, theta, pts[j]);
                float nx = pts[j][0], nz = pts[j][2];
                float nl = (float) Math.sqrt(nx * nx + nz * nz);
                if (nl < 1.0E-4F) { nx = 0; nz = 1; nl = 1; }
                pts[j][0] += nx / nl * 0.08F;
                pts[j][2] += nz / nl * 0.08F;
                radii[j] = rad * (0.55F + 0.45F * (float) Math.sin(Math.PI * t));
            }
            tube(vc, pose, pts, radii, 6, 54, 40, 34, light, overlay, 15.0f + i * 0.8f, i * 1.4f, 0.46F);
        }

        // —— 树瘤：四个"环 + 隆心"的凸起，打破光滑圆柱的剪影 ——
        float[][] knots = {{-0.62F, 7.0F}, {0.58F, 12.6F}, {-0.30F, 17.2F}, {0.70F, 21.0F}};
        for (int i = 0; i < knots.length; i++) {
            float theta = knots[i][0], yy = knots[i][1];
            float[] base = new float[3];
            BladeOrganicShell.surfacePoint(yy, theta, base);
            float nx = base[0], nz = base[2];
            float nl = (float) Math.sqrt(nx * nx + nz * nz);
            if (nl < 1.0E-4F) { nx = 0; nz = 1; nl = 1; }
            nx /= nl; nz /= nl;
            float tx = -nz, tz = nx;   // 切向
            int n = 11;
            float[][] ring = new float[n][3];
            float[] rr2 = new float[n];
            for (int j = 0; j < n; j++) {
                float a = (float) (2.0 * Math.PI * j / (n - 1));
                float rad = 0.34F;
                ring[j] = new float[]{
                        base[0] + nx * 0.02F + tx * Mth.cos(a) * rad,
                        yy + Mth.sin(a) * rad * 0.85F,
                        base[2] + nz * 0.02F + tz * Mth.cos(a) * rad};
                rr2[j] = 0.085F;
            }
            tube(vc, pose, ring, rr2, 5, 54, 38, 32, light, overlay, 4.0f, i * 1.7f, 0.46F);
            tube(vc, pose, new float[][]{
                    {base[0] + nx * 0.02F, yy, base[2] + nz * 0.02F},
                    {base[0] + nx * 0.16F, yy + 0.10F, base[2] + nz * 0.16F},
                    {base[0] + nx * 0.30F, yy + 0.14F, base[2] + nz * 0.30F}
            }, new float[]{0.26F, 0.18F, 0.04F}, 6, 58, 42, 36, light, overlay, 3.0f, i * 2.1f, 0.46F);
        }

        // —— 两道炽缝：细、暖、加性，藏在焦皮缝里 ——
        //   ★ 必须在所有 cutout 焦皮写完之后再 getBuffer(加性)，否则 BufferSource 会提前结束上一个 builder。
        VertexConsumer ember = outline() ? OUTLINE_VC : buffer.getBuffer(BladeRenderTypes.unlitAdditive(FLAME));
        for (int i = 0; i < 2; i++) {
            int n = 9;
            float[][] pts = new float[n][3];
            float[] radii = new float[n];
            float baseTheta = (i == 0) ? -0.50F : 0.42F;
            for (int j = 0; j < n; j++) {
                float t = j / (float) (n - 1);
                float y = Mth.lerp(t, 8.5F + i * 2.0F, 19.5F - i * 1.5F);
                float theta = baseTheta + 0.10F * (float) Math.sin(t * 5.0F + i * 2.0F);
                BladeOrganicShell.surfacePoint(y, theta, pts[j]);
                float nx = pts[j][0], nz = pts[j][2];
                float nl = (float) Math.sqrt(nx * nx + nz * nz);
                if (nl < 1.0E-4F) { nx = 0; nz = 1; nl = 1; }
                pts[j][0] += nx / nl * 0.095F;
                pts[j][2] += nz / nl * 0.095F;
                radii[j] = 0.030F;
            }
            tube(ember, pose, pts, radii, 5, 255, 126, 52, light, overlay, 2.4f, i * 0.7f, 1.0F);
        }
        // —— 握把上的两道红热裂缝：让黑柄不是一根死黑的棍 ——
        for (int i = 0; i < 2; i++) {
            int n = 9;
            float[][] pts = new float[n][3];
            float[] radii = new float[n];
            float a0 = (i == 0) ? 0.7F : 3.6F;
            for (int j = 0; j < n; j++) {
                float t = j / (float) (n - 1);
                float a = a0 + 0.9F * t + 0.12F * Mth.sin(t * 7.0F + i);
                pts[j] = new float[]{(float) Math.cos(a) * 1.00F, Mth.lerp(t, -3.7F, 2.1F), (float) Math.sin(a) * 1.00F};
                radii[j] = 0.040F + 0.012F * Mth.sin(t * 5.0F + i);
            }
            tube(ember, pose, pts, radii, 5, 255, 118, 46, light, overlay, 2.0f, 1.3f + i, 1.0F);
        }
    }

    /**
     * 沿 Catmull-Rom 样条放样一根锥形管。
     *
     * @param pts    控制点（至少 2 个，模型单位）
     * @param radii  与 pts 等长的半径
     * @param sides  圆周分段
     * @param r,g,b  顶点色乘子
     * @param uvScale v 方向的贴图重复尺度（越大纹理越密）
     * @param uvShift u 方向偏移，避免每根枝纹理完全一样
     */
    private static void tube(VertexConsumer vc, PoseStack pose, float[][] pts, float[] radii, int sides,
                             int r, int g, int b, int light, int overlay, float uvScale, float uvShift,
                             float shadeLo) {
        int n = pts.length;
        if (n < 2) return;
        // 墨线壳跳过"比外壳还粗"的瘤环/项圈：它们的黑壳会从外壳里鼓出来，盖掉亮赤行
        if (outline() && radii[0] > 1.30F) return;
        // ★ v149：墨线只加在**握把段**（y<12.5），上半身交给外壳墨线；
        //   否则枝条的黑壳会把 art-19 的亮赤行切碎（v139 的教训）。
        if (outline()) {
            float ySum = 0.0F;
            for (float[] p : pts) ySum += p[1];
            if (ySum / pts.length > 12.5F) return;
        }
        int steps = (n - 1) * SUB;
        float[][][] rings = new float[steps + 1][sides][3];
        float[][][] normals = new float[steps + 1][sides][3];
        float[] vAt = new float[steps + 1];
        float total = 0.0F;
        float[] prev = null;
        float seed = uvShift * 17.3F + 1.7F;

        for (int s = 0; s <= steps; s++) {
            float t = s / (float) steps;
            float[] c = catmull(pts, t);
            float rad = catmull1(radii, t);
            float[] tangent = catmullTangent(pts, t);
            float[][] frame = frame(tangent);
            float[] side = frame[0];
            float[] up = frame[1];
            // 沿长度缓慢起伏（0.93..1.07）+ 沿圆周的树皮鼓包：让管不再是一根等径圆管
            float along = 1.0F + 0.070F * Mth.sin(s * 0.87F + seed)
                    + 0.030F * Mth.sin(s * 2.31F + seed * 1.9F);
            for (int j = 0; j < sides; j++) {
                float a = (float) (Math.PI * 2.0 * j / sides);
                float cs = Mth.cos(a), sn = Mth.sin(a);
                float nx = side[0] * cs + up[0] * sn;
                float ny = side[1] * cs + up[1] * sn;
                float nz = side[2] * cs + up[2] * sn;
                normals[s][j][0] = nx;
                normals[s][j][1] = ny;
                normals[s][j][2] = nz;
                float bump = along * (1.0F
                        + 0.055F * Mth.sin(a * 2.0F + s * 0.71F + seed * 2.1F)
                        + 0.030F * Mth.sin(a * 5.0F + s * 1.37F + seed));
                float rr = rad * bump * (outline() ? 1.06F : 1.0F);
                rings[s][j][0] = c[0] + nx * rr;
                rings[s][j][1] = c[1] + ny * rr;
                rings[s][j][2] = c[2] + nz * rr;
            }
            if (prev != null) {
                total += (float) Math.sqrt(sq(c[0] - prev[0]) + sq(c[1] - prev[1]) + sq(c[2] - prev[2]));
            }
            vAt[s] = total;
            prev = c;
        }

        Matrix4f m = pose.last().pose();
        for (int s = 0; s < steps; s++) {
            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                float u0 = j / (float) sides + uvShift;
                float u1 = (j + 1) / (float) sides + uvShift;
                float v0 = vAt[s] * uvScale;
                float v1 = vAt[s + 1] * uvScale;
                if (outline()) {
                    // 与外壳相反：管子的原始绕序已经是"从外看逆时针"，这里保持原序、只外扩
                    vertex(vc, m, rings[s][j], u0, v0, normals[s][j], 14, 8, 10, light, overlay, 1.0F);
                    vertex(vc, m, rings[s][j2], u1, v0, normals[s][j2], 14, 8, 10, light, overlay, 1.0F);
                    vertex(vc, m, rings[s + 1][j2], u1, v1, normals[s + 1][j2], 14, 8, 10, light, overlay, 1.0F);
                    vertex(vc, m, rings[s + 1][j], u0, v1, normals[s + 1][j], 14, 8, 10, light, overlay, 1.0F);
                } else {
                    vertex(vc, m, rings[s][j], u0, v0, normals[s][j], r, g, b, light, overlay, shadeLo);
                    vertex(vc, m, rings[s][j2], u1, v0, normals[s][j2], r, g, b, light, overlay, shadeLo);
                    vertex(vc, m, rings[s + 1][j2], u1, v1, normals[s + 1][j2], r, g, b, light, overlay, shadeLo);
                    vertex(vc, m, rings[s + 1][j], u0, v1, normals[s + 1][j], r, g, b, light, overlay, shadeLo);
                }
            }
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, float[] p, float u, float v, float[] n,
                               int r, int g, int b, int light, int overlay, float shadeLo) {
        float k = shadeLo >= 1.0F ? 1.0F : BladeShade.lit(n[0], n[1], n[2], shadeLo, 1.10F);
        vc.addVertex(m, p[0], p[1], p[2])
                .setColor(BladeShade.mul(r, k), BladeShade.mul(g, k), BladeShade.mul(b, k), 255)
                .setUv(u, v)
                .setOverlay(overlay)
                .setLight(light)
                .setNormal(n[0], n[1], n[2]);
    }

    private static float[] catmull(float[][] p, float t) {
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

    private static float[] catmullTangent(float[][] p, float t) {
        float e = 0.01F;
        float[] a = catmull(p, Math.max(0.0F, t - e));
        float[] b = catmull(p, Math.min(1.0F, t + e));
        return new float[]{b[0] - a[0], b[1] - a[1], b[2] - a[2]};
    }

    private static float catmull1(float[] p, float t) {
        int n = p.length;
        float ft = t * (n - 1);
        int i = Math.min(n - 2, Math.max(0, (int) Math.floor(ft)));
        float f = ft - i;
        float p0 = p[Math.max(0, i - 1)], p1 = p[i], p2 = p[i + 1], p3 = p[Math.min(n - 1, i + 2)];
        float v = cr(p0, p1, p2, p3, f);
        return Math.max(0.008F, v);
    }

    private static float cr(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        return 0.5F * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    private static float[][] frame(float[] tangent) {
        float len = (float) Math.sqrt(tangent[0] * tangent[0] + tangent[1] * tangent[1] + tangent[2] * tangent[2]);
        if (len < 1e-5F) return new float[][]{{1, 0, 0}, {0, 0, 1}};
        float tx = tangent[0] / len, ty = tangent[1] / len, tz = tangent[2] / len;
        float ux = 0, uy = 1, uz = 0;
        if (Math.abs(ty) > 0.92F) { ux = 1; uy = 0; uz = 0; }
        // side = normalize(t × up)
        float sx = ty * uz - tz * uy;
        float sy = tz * ux - tx * uz;
        float sz = tx * uy - ty * ux;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1e-5F) { sx = 1; sy = 0; sz = 0; sl = 1; }
        sx /= sl; sy /= sl; sz /= sl;
        // up2 = side × t
        float ux2 = sy * tz - sz * ty;
        float uy2 = sz * tx - sx * tz;
        float uz2 = sx * ty - sy * tx;
        float ul = (float) Math.sqrt(ux2 * ux2 + uy2 * uy2 + uz2 * uz2);
        if (ul < 1e-5F) { ux2 = 0; uy2 = 0; uz2 = 1; ul = 1; }
        return new float[][]{{sx, sy, sz}, {ux2 / ul, uy2 / ul, uz2 / ul}};
    }

    private static float[] scaled(float[] a, float k) {
        float[] out = new float[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[i] * k;
        return out;
    }

    private static float[] uniform(int n, float v) {
        float[] a = new float[n];
        java.util.Arrays.fill(a, v);
        return a;
    }

    private static float sq(float v) {
        return v * v;
    }
}
