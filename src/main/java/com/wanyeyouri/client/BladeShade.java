package com.wanyeyouri.client;

/**
 * ★ v112：**模型空间烘焙受光**。
 *
 * <p>本模组的实体层走 unlit 管线（{@code BladeRenderTypes.unlitCutout}），片元里没有
 * {@code minecraft_mix_light}，也没有雾 —— 这是为了"同材质不同姿态亮度一致"（见
 * {@code material_pose_parity}）必须付的代价。代价的另一面是：**顶点色成了唯一的明暗通道**。
 * v111 及以前所有管的顶点色都是常数 ⇒ 圆柱在屏幕上读成一条纯色带，特写下就是"塑料管"。</p>
 *
 * <p>这里给一把**固定方向的主光 + 一盏反向补光**，全部在模型空间算：它不依赖相机、
 * 不依赖 display context，所以不会把"姿态不同 ⇒ 亮度不同"的老问题带回来；
 * 但足以让圆柱的受光面/背光面分开、让枝桠的弯折在平光下读得出来。</p>
 *
 * <p>主光方向按参考图挑：光从**左上前方**来（观众视角的左上方），枝干右侧/背面压暗。
 * 色相不动，只乘明度系数 —— 判据里所有"红主导/暖色"统计的色相都不受影响。</p>
 */
final class BladeShade {
    /** 主光：左上前（模型空间；-x = 屏幕左，+y = 上，+z = 观众方向）。 */
    private static final float LX = -0.404F, LY = 0.779F, LZ = 0.480F;
    /** 补光：右后下，把背光面从死黑里拉回来一点。 */
    private static final float FX = 0.524F, FY = -0.288F, FZ = -0.802F;

    private BladeShade() {
    }

    /**
     * 一个法线对应的明度系数。
     *
     * @param lo 完全背光时的下限（0.35 = 很暗、0.62 = 只是压暗）
     * @param hi 正对主光时的上限（&gt;1 允许过曝，模拟金属/湿面高光）
     */
    static float lit(float nx, float ny, float nz, float lo, float hi) {
        float d = nx * LX + ny * LY + nz * LZ;
        if (d < 0.0F) d = 0.0F; else if (d > 1.0F) d = 1.0F;
        float f = nx * FX + ny * FY + nz * FZ;
        if (f < 0.0F) f = 0.0F; else if (f > 1.0F) f = 1.0F;
        // 主光占八成、补光两成；最后一段指数让"正对光"的那一小片更亮，读出弧面高光
        float s = d * d * 0.30F + d * 0.52F + f * 0.18F;
        if (s > 1.0F) s = 1.0F;
        return lo + (hi - lo) * s;
    }

    /** 把系数乘进 8 位颜色（四舍五入并夹紧）。 */
    static int mul(int c, float k) {
        int v = Math.round(c * k);
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
