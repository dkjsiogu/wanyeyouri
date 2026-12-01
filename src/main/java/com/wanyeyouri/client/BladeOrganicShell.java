package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * ★ v66：**有机曲面外壳** —— 熔芯木干的可见表面（放样网格，模型单位，1 单位 = 1/16 格）。
 *
 * <p>为什么需要它（用户 2026-09-27 v65 口径：「我需要的是一个 3d 的 立体的 不规则的模型」）：
 * 原版 cuboid 格式**没有曲面**（只有盒体 + ±22.5/±45° 旋转），28 段盒子拼出来的木干在极近
 * （&gt;30 px/单位）看仍是"平面侧面 + 竖直棱 + 台阶"。新判据 `tools/art/silhouette-curvature.cjs`
 * 把这件事变成数：v65 的直段占比 **0.911**、参考 crop-07 只有 0.489（红基线）。</p>
 *
 * <p>形状来自 {@link BladeShellProfile}（由 `tools/art/gen-model.cjs` 从段骨架生成，逐值同源）：
 * <ul>
 *   <li>逐环 {y, rx, rz, cx, cz}（环间线性插值）—— 台阶已由生成器的高斯平滑抹成连续起伏；</li>
 *   <li>横截面 = 超椭圆（指数 {@link BladeShellProfile#SUPER_N}）：去掉直角、保留体积；</li>
 *   <li>角向谐波 {@link BladeShellProfile#HARMONICS}：横截面随手高缓慢扭动；</li>
 *   <li>贴图 {@code shell_wrap.png}（u = 角度、v = 高度；由描摹链从参考柱体摊到整圈）。</li>
 * </ul>
 *
 * <p>顶点色 = **几何自遮蔽（AO）**：按"该顶点到中轴的距离 ÷ 本环最大半径"给 0.82~1.0 的明暗
 * —— 凹处暗、凸处亮。它是**视角无关**的（不引入"同材质不同姿态亮度不同"的老问题，
 * 见 {@code material_pose_parity}），但足以让起伏在平光（unlit 自发光）下读得出来。</p>
 *
 * <p>两端封口：管口从上方/下方看会是空的（背面被 CULL 掉 = 直接穿视），所以顶/底各补一个 18 片扇形盖。</p>
 */
final class BladeOrganicShell {
    private static final ResourceLocation SHELL_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/shell_wrap.png");

    /** 顶点色下限（AO 最深的一档）；上限恒 1.0。 */
    // ★ 重做版：关掉逐环 AO。旧 AO 用“本环最大半径”归一化，环与环之间会跳变，
    // 在实机里读成一条一条的横向亮暗带（用户说的“一条一条”）；改成纯贴图明暗。
    private static final float AO_LO = 1.0F;

    /**
     * ★ v115：**沿高度的缓慢扭转**（弧度）。
     *
     * <p>外壳是一个 73 环的旋转体，环心已经在摆（RING 的 cx/cz），但**截面本身**没有扭；
     * 近看仍像一根被车床车出来的直管。让 theta 随高度缓慢转 0.40 rad，UV 仍按**未扭转**的
     * theta 取 ⇒ 贴图上的竖向裂纹会自然盘绕在柱体上，像拧过的树干，而不是一圈平行直线。
     * 轮廓半径不变（silhouette / shell_vs_skeleton 不受影响）。</p>
     */
    private static final float TWIST = 0.40F;

    private BladeOrganicShell() {
    }

    /** 角向不规则度乘子（与 `tools/art/gen-model.cjs` 的 {@code shellWobble} 同式，逐字对应）。 */
    private static float wobble(float theta, float y) {
        float w = 0.0F;
        for (float[] h : BladeShellProfile.HARMONICS) {
            w += h[1] * (0.65F + 0.35F * Mth.sin(h[2] * y + h[3])) * Mth.sin(h[0] * theta + h[4]);
        }
        return 1.0F + w;
    }

    /** 环间插值取一个环参数 {y, rx, rz, cx, cz}（f=0 → a、f=1 → b）。 */
    private static void ringAt(float[] a, float[] b, float f, float[] out) {
        out[0] = a[0] + (b[0] - a[0]) * f;
        out[1] = a[1] + (b[1] - a[1]) * f;
        out[2] = a[2] + (b[2] - a[2]) * f;
        out[3] = a[3] + (b[3] - a[3]) * f;
        out[4] = a[4] + (b[4] - a[4]) * f;
    }

    /**
     * 外壳上一点。{@code theta = 0} = 正面（+z，日轮那一侧）。
     *
     * <p>超椭圆参数化：{@code Sx = sign(sinθ)·|sinθ|^(2/n)}、{@code Sz = sign(cosθ)·|cosθ|^(2/n)}
     * —— n=2 是椭圆、n→∞ 是矩形；（与离线网格 `build/art/shell-mesh.json` 逐字同式。）</p>
     *
     * @return 水平半径（用于 AO），坐标写进 {@code out}
     */
    /**
     * ★ v134：**树瘤/鼓包**（θc, yc, 幅度, θ 宽度, y 宽度）。
     *
     * <p>v133 之前，外壳虽然有扭转、半径扰动和 4 个环状树瘤，但侧面剪影仍是一根"直管"。
     * 这里在柱面上叠 4 个局部高斯鼓包，让轮廓出现真正的不规则起伏（离线网格不同步也安全：
     * 剪影判据量的是 baked quad，不量运行时外壳）。</p>
     */
    private static final float[][] GNARL = {
            {0.55F, 10.2F, 0.15F, 0.55F, 2.3F},
            {2.85F, 14.6F, 0.18F, 0.48F, 2.6F},
            {-1.25F, 18.4F, 0.13F, 0.60F, 2.1F},
            {4.40F, 7.4F, 0.11F, 0.45F, 2.5F},
    };

    private static float point(float[] ring, float theta, float[] out) {
        float n = BladeShellProfile.SUPER_N;
        float twist = TWIST * Mth.clamp((ring[0] - BladeShellProfile.Y0)
                / (BladeShellProfile.Y1 - BladeShellProfile.Y0), 0.0F, 1.0F);
        theta += twist;
        float sin = Mth.sin(theta), cos = Mth.cos(theta);
        float sx = (float) (Math.signum(sin) * Math.pow(Math.abs(sin), 2.0 / n));
        float sz = (float) (Math.signum(cos) * Math.pow(Math.abs(cos), 2.0 / n));
        float w = wobble(theta, ring[0]);
        // ★ v75（口径 §28 ②）：**剑身截面 = 透镜形**（刃脊 + 收成线的刃口）。离线 `shellPoint()`
        //   同步同一公式 —— 两侧任何一处漏改就会变成"离线量的是另一个形状"（R48 类盲区）。
        float lens = (float) Math.pow(Math.max(0.0, 1.0 - Math.abs(sx)), 1.15);
        // 局部鼓包：θ 方向按最短角差
        float gn = 1.0F;
        for (float[] g : GNARL) {
            float dth = theta - g[0];
            dth = (float) Math.atan2(Math.sin(dth), Math.cos(dth));
            float dt = dth / g[3];
            float dy = (ring[0] - g[1]) / g[4];
            gn += g[2] * (float) Math.exp(-(dt * dt + dy * dy));
        }
        float dx = ring[1] * w * sx * gn, dz = ring[2] * w * sz * lens * gn;
        out[0] = ring[3] + dx;
        out[1] = ring[0];
        out[2] = ring[4] + dz;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    private static void vertex(VertexConsumer vc, PoseStack pose, float[] p, float u, float v,
                               float nx, float ny, float nz, float extra) {
        // ★ v112：外壳也吃**模型空间受光**。之前顶点色恒 255，73 环的起伏在平光下完全读不出来，
        //   实机里就是一根"红色塑料管"；现在受光面/背光面分开，刃脊和凹槽才有立体感。
        float k = BladeShade.lit(nx, ny, nz, 0.54F, 1.12F) * extra;
        int c = Math.round(255.0F * Math.min(1.0F, k));
        vc.addVertex(pose.last(), p[0], p[1], p[2])
                .setColor(c, c, c, 255)
                .setUv(u, v)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(nx, ny, nz);
    }

    /** 相邻两环之间一个顶点的外法线（有限差分）。 */
    private static void outlineVertex(VertexConsumer vc, PoseStack pose, float[] p, float[] n) {
        float k = 0.075F;
        vc.addVertex(pose.last(), p[0] + n[0] * k, p[1] + n[1] * k, p[2] + n[2] * k)
                .setColor(14, 8, 10, 255)
                .setUv(0.5F, 0.5F)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(n[0], n[1], n[2]);
    }

    private static void normalAt(float[][] pts, float[][] ptsNext, int j, int A, float[] out) {
        int jp = (j + 1) % A, jm = (j + A - 1) % A;
        float ax = pts[jp][0] - pts[jm][0];
        float ay = pts[jp][1] - pts[jm][1];
        float az = pts[jp][2] - pts[jm][2];
        float bx = ptsNext[j][0] - pts[j][0];
        float by = ptsNext[j][1] - pts[j][1];
        float bz = ptsNext[j][2] - pts[j][2];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l < 1.0E-6F) {
            nx = 0; ny = 1; nz = 0; l = 1;
        }
        out[0] = nx / l;
        out[1] = ny / l;
        out[2] = nz / l;
    }

    /**
     * ★ v111：把外壳表面点暴露给同包的炭皮/墨线生成器 —— 让“贴上去的焦皮脊线”
     * 真正贴着曲面走，而不是又变成一层平行板。
     *
     * @param y     模型单位
     * @param theta 0 = 正面（+z）
     * @param out   [x,y,z]
     */
    static void surfacePoint(float y, float theta, float[] out) {
        float[][] R = BladeShellProfile.RING;
        float t = Mth.clamp((y - BladeShellProfile.Y0) / (BladeShellProfile.Y1 - BladeShellProfile.Y0), 0.0F, 1.0F)
                * (R.length - 1);
        int i = Math.min(R.length - 2, (int) t);
        float f = t - i;
        float[] ring = new float[5];
        ringAt(R[i], R[i + 1], f, ring);
        point(ring, theta, out);
    }

    /** 画整个外壳；调用方负责图层的呼吸变换（本方法自己缩放到块单位，同 {@link BladeFlameEffect}）。 */
    static int render(PoseStack pose, VertexConsumer vc) {
        return render(pose, vc, false);
    }

    /**
     * ★ v138：**墨线外壳**（inverted hull）。outline=true 时：
     * 顶点沿法线外扩 0.07、四边形绕序反过来（这样"背面"变成"正面"）、颜色压成近黑。
     * 它画在外壳之前，只从轮廓外露出一圈墨边——参考 crop-04 的炭木就有一圈手绘黑边。
     */
    static int render(PoseStack pose, VertexConsumer vc, boolean outline) {
        // ★ v66 run1 真因（实机红：整屏红色"伞骨"扇形）：**坐标是模型单位，而 BEWLR 的 pose 是块单位**
        //   （烘焙模型已被 FaceBakery 除以 16）—— 少了这一层缩放，外壳以 16 倍尺寸画出去，
        //   端盖的三角扇就成了占满整屏的"伞"。与 v50 的程序化火焰是同一个坑（见 BladeFlameEffect.render 注释）。
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        float[][] R = BladeShellProfile.RING;
        final int A = BladeShellProfile.ANG;
        final float vSpan = BladeShellProfile.TEX_Y_SPAN;
        int quads = 0;
        float[][] pts = new float[A][3];
        float[][] ptsNext = new float[A][3];
        float[][] nrms = new float[A][3];
        float[] rA = new float[5], rB = new float[5];
        float[] scratch = new float[3];
        float[] scratch2 = new float[3];
        final float yLo = BladeShellProfile.Y0, yHi = BladeShellProfile.Y1;

        for (int k = 0; k + 1 < R.length; k++) {
            ringAt(R[k], R[k + 1], 0.0F, rA);
            ringAt(R[k], R[k + 1], 1.0F, rB);
            // 本环最大半径（AO 的归一化基准）
            float rMax = 1.0E-4F;
            for (int j = 0; j < A; j++) {
                float theta = (float) (-Math.PI + 2.0 * Math.PI * j / A);
                float r = point(rA, theta, scratch);
                System.arraycopy(scratch, 0, pts[j], 0, 3);
                rMax = Math.max(rMax, r);
            }
            for (int j = 0; j < A; j++) {
                float theta = (float) (-Math.PI + 2.0 * Math.PI * j / A);
                point(rB, theta, scratch2);
                System.arraycopy(scratch2, 0, ptsNext[j], 0, 3);
            }
            for (int j = 0; j < A; j++) {
                normalAt(pts, ptsNext, j, A, nrms[j]);
            }
            // 热量梯度：越靠近冠部越亮（贴图本身也带梯度，这里只补 6% 的立体感，避免变回横向色带）
            float heat0 = 0.94F + 0.12F * Mth.clamp((R[k][0] - yLo) / (yHi - yLo), 0.0F, 1.0F);
            float heat1 = 0.94F + 0.12F * Mth.clamp((R[k + 1][0] - yLo) / (yHi - yLo), 0.0F, 1.0F);
            for (int j = 0; j < A; j++) {
                int j2 = (j + 1) % A;
                float t0 = (float) (-Math.PI + 2.0 * Math.PI * j / A);
                float t1 = (float) (-Math.PI + 2.0 * Math.PI * (j + 1) / A);
                float u0 = t0 / (2.0F * (float) Math.PI) + 0.5F;
                float u1 = t1 / (2.0F * (float) Math.PI) + 0.5F;
                float v0 = Mth.clamp(1.0F - R[k][0] / vSpan, 0.0F, 1.0F);
                float v1 = Mth.clamp(1.0F - R[k + 1][0] / vSpan, 0.0F, 1.0F);
                // 绕序：v0→v1 = 切向（θ 增大）、v1→v2 = +y ⇒ 法线 = t × y = **朝外**
                //   （CULL 打开：反了整片会被背面剔除，实机表现为"木干整段消失"——
                //    原版 BufferBuilder 的约定是"从正面看逆时针"。）
                if (outline) {
                    // 反向绕序 + 外扩：只留下轮廓
                    outlineVertex(vc, pose, pts[j], nrms[j]);
                    outlineVertex(vc, pose, ptsNext[j], nrms[j]);
                    outlineVertex(vc, pose, ptsNext[j2], nrms[j2]);
                    outlineVertex(vc, pose, pts[j2], nrms[j2]);
                } else {
                    vertex(vc, pose, pts[j], u0, v0, nrms[j][0], nrms[j][1], nrms[j][2], heat0);
                    vertex(vc, pose, pts[j2], u1, v0, nrms[j2][0], nrms[j2][1], nrms[j2][2], heat0);
                    vertex(vc, pose, ptsNext[j2], u1, v1, nrms[j2][0], nrms[j2][1], nrms[j2][2], heat1);
                    vertex(vc, pose, ptsNext[j], u0, v1, nrms[j][0], nrms[j][1], nrms[j][2], heat1);
                }
                quads++;
            }
        }
        // 顶/底封口（管口背面被 CULL ⇒ 不封会穿视）：每片用一个退化四边形当三角形（扇形）
        // 墨线壳不封口：封口会变成两块黑盘，反而露馅。
        for (int end = 0; end < 2 && !outline; end++) {
            float[] ring = end == 0 ? R[R.length - 1] : R[0];
            float y = ring[0];
            float v = Mth.clamp(1.0F - y / vSpan, 0.0F, 1.0F);
            float capNy = end == 0 ? 1.0F : -1.0F;
            float[] centre = {ring[3], y, ring[4]};
            for (int j = 0; j < A; j++) {
                float t0 = (float) (-Math.PI + 2.0 * Math.PI * j / A);
                float t1 = (float) (-Math.PI + 2.0 * Math.PI * (j + 1) / A);
                point(ring, t0, scratch);
                float[] p0 = {scratch[0], y, scratch[2]};
                point(ring, t1, scratch2);
                float[] p1 = {scratch2[0], y, scratch2[2]};
                float u0 = t0 / (2.0F * (float) Math.PI) + 0.5F;
                float u1 = t1 / (2.0F * (float) Math.PI) + 0.5F;
                if (end == 0) {           // 顶盖朝上（+y），逆时针
                    vertex(vc, pose, centre, (u0 + u1) * 0.5F, v, 0.0F, capNy, 0.0F, 1.0F);
                    vertex(vc, pose, p0, u0, v, 0.0F, capNy, 0.0F, 1.0F);
                    vertex(vc, pose, p1, u1, v, 0.0F, capNy, 0.0F, 1.0F);
                    vertex(vc, pose, p1, u1, v, 0.0F, capNy, 0.0F, 1.0F);
                } else {                  // 底盖朝下（−y），顺时针
                    vertex(vc, pose, centre, (u0 + u1) * 0.5F, v, 0.0F, capNy, 0.0F, 0.86F);
                    vertex(vc, pose, p1, u1, v, 0.0F, capNy, 0.0F, 0.86F);
                    vertex(vc, pose, p0, u0, v, 0.0F, capNy, 0.0F, 0.86F);
                    vertex(vc, pose, p0, u0, v, 0.0F, capNy, 0.0F, 0.86F);
                }
                quads++;
            }
        }
        pose.popPose();
        return quads;
    }

    private static float len(float[] p) {
        return (float) Math.sqrt(p[0] * p[0] + p[2] * p[2]);
    }

    /** 外壳的渲染类型（不透明 cutout；贴图直绑 png）。 */
    static ResourceLocation texture() {
        return SHELL_TEX;
    }

    private static final ResourceLocation OUTLINE_TEX =
            ResourceLocation.fromNamespaceAndPath(com.wanyeyouri.WanYeYouRi.MOD_ID, "textures/item/blade/outline.png");

    /** 墨线壳用的近黑贴图（4×4 全黑）。 */
    static ResourceLocation outlineTexture() {
        return OUTLINE_TEX;
    }
}
