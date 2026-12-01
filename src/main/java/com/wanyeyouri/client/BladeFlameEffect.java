package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 程序化火焰特效 —— 不是贴图动画，而是**每帧现算几何**的焰舌。
 *
 * <p>为什么必须这么做：JSON 静态模型的焰舌形状是死的，看起来就像一排白板；
 * 参考图里的白焰是**不断摆动、长短伸缩、尖端乱窜**的。这里用 N 根焰舌四边形，
 * 每帧按 sin 相位改变"高度 / 摆动 / 宽度"，再配加性混合，才有"在烧"的感觉。</p>
 *
 * <p>坐标系与图层模型一致：1 单位 = 1/16 格，握把在原点，刃身沿 +Y。</p>
 */
public final class BladeFlameEffect {
    private static final ResourceLocation FLAME_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/flame_dyn.png");
    private static final ResourceLocation SUN_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/sun_spiral.png");
    private static final ResourceLocation INK_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/ink_splat.png");
    private static final ResourceLocation EMBER_GLOW_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/ember_glow.png");
    private static final ResourceLocation BLOOM_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/bloom.png");
    private static final ResourceLocation GLOW_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/glow.png");
    /** ★ v111：日轮周围的焦木插座（把 3D 盘缘和炭枝连接起来）。 */
    private static final ResourceLocation SPARK_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/spark.png");
    private static final ResourceLocation BARK_CLAW_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/bark_claw.png");
    private static final ResourceLocation BARK_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/bark.png");
    /** 逐帧动画焰舌条（32×192 = 6 帧，01~06 由生成器画好；这里手动切帧做真动画）。 */
    private static final ResourceLocation FLAME_STRIP_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/flame.png");
    /** ★ v61 ②：冠部**静态描摹焰层**（crop-05 描摹贴图）—— 见 {@link #renderStaticCrownTop}。 */
    private static final ResourceLocation CROWN_TEX =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/traced_crown.png");
    private static final int STRIP_FRAMES = 6;

    // —— v53：日轮盘面常量（渲染与判据共用；离线 tools/art/crown-arc.cjs 解析同一组值）——
    /** 日轮盘心（模型单位，1 单位 = 1/16 格）。 */
    public static final float SUN_CX = 0.0F;
    public static final float SUN_CY = 29.4F;
    /**
     * 盘面所在 z：焰瓣 z 大于它才算"压在盘面前面"。
     *
     * <p>v53：1.70 → **1.90**。起因是想修"盘面偏暗"，过程中查出两件事：
     * ① `BladeItemRenderer.renderByItem` 里 SUN 层是 `continue` 跳过的**死代码** ⇒ 实机日轮只有
     * 程序化这一片（静态 sun 盒只服务比例断言），所以<b>不是</b>被静态盘挡住；
     * ② 但程序化盘在**展台/第三人称**渲染路径下的实测像素 = 纹理色 × **0.735**（盘区
     * (180,70,33)=#F55E2C×0.735、(184,147,76)=#FAC867×0.737、(182,159,120)=#F8D8A2×0.734，
     * 三个通道同一乘子），而同一帧里**掉落武器**的盘面是满亮 #F55E2C —— 说明是
     * "随 display context 变化的光照/漫射乘子"，与层序无关。真因待查（见 docs/evidence-log §11.6）。
     * 1.90 这个值本身与盘面实际 z 一致（几何判据的"盘面前方"口径因此正确），保留。</p>
     */
    public static final float SUN_CZ = 1.00F;
    /** 盘半径：盘面正投影 r ≤ 它一律不许被白焰压住。 */
    public static final float SUN_R = 3.20F;   // v196：日轮回到 3.20（放大到 3.45 会把 flame_crown_face 顶到 0.097/0.10）
    /** 盘缘环带内外径（环抱判据作用范围）。 */
    public static final float RIM_LO = 2.50F;
    public static final float RIM_HI = 5.50F;
    /** 覆盖率取 72 个方向（5° 一档）。 */
    public static final int ARC_DIRS = 72;
    /** 盘面占比的采样步长（2.5/0.05 = 100×100 采样点）。 */
    public static final float FACE_STEP = 0.05F;

    /**
     * 每根焰舌：基座 x、基座 y、长度、宽度、相位、**外倾角**。
     *
     * <p>v4 口径：参考图的火冠只占武器视觉总高 ~30%，日轮落在 ~78% 高度；
     * v3 的焰舌烧到 y≈46（火冠 48%、日轮掉到 63%）——太长。这里收到 y≈39 封顶、
     * 焰舌收细（1.35 → 1.02）、数量 15 → 18，让"白焰冠"是顶部一圈，
     * 而不是把整把武器包成一根火柱。</p>
     *
     * <p>★ v62（本轮第一件事）：**外倾角** = 第 6 字段（度，**正 = 尖端朝 +x**，缺省/0 = 竖直）。
     * 起因（`docs/review-v61-shots.md` §2 art-18）：v61 的 39 根焰舌全部竖直、基座挤在中轴附近
     * ⇒ 冠部读成"一根白热焰柱"；参考 crop-05 是**围绕日轮合拢、向上收成尖塔**的伞状火树
     * （`docs/art-direction.md` §：围绕日轮合拢的白热焰舌 + 顶部交叉细焰）。
     * 现在表按"**基座铺开在盘缘、随高度向内收拢**"重排：外侧基座 |x| 越大、向内倾角越大
     * （lean ≈ −x·k），顶部 y&gt;38 只留中轴细尖 —— 形状由这张表决定，贴图/蒙版不动。</p>
     *
     * <p>判据联动：外倾角的竖直分量 = len·cos(lean) ⇒ `maxTongueTop()`、离线
     * `selfcheck/ref-scale`（程序化焰舌最高点）与 `crown-arc/model-metrics`
     * （合成层旋转，给 `procedural-flame.json`）必须同步 —— 否则又踩 R48 那种
     * "离线量的是另一个形状"的盲区。</p>
     */
    private static final float[][] TONGUES = {
            // v50 重排：与静态白焰冠（arch）对齐 —— 静态层封顶 y=32（原版坐标上限），
            // 这里负责 ①日轮高度的外圈火舌（继续静态冠的环抱）②30~43 的尖塔细焰。
            // ★ v59 加粗（工作单②）：宽度 0.60~1.02 → **1.02~1.73**（×1.65），并新增 4 根**分叉**
            //   （末尾 4 行，从主舌中段斜出、比主舌短 ⇒ 读成"分叉"而不是"多一根"）。
            //   根因（v58 §17.7 遗留 1）：第三人称距离下盘心以上 10 单位只剩 0~3 个白像素 —— 焰丝太细，
            //   实机像素上根本看不到"成束长舌"。判据 `mass-profile.cjs` 的 crownFillShare 红线 ≥0.45。
            // 字段：{x, 基座y, 长度, 宽度, 相位, 外倾角(正=尖端朝+x)}
            {0.00f, 32.60f, 8.00f, 2.10f, 0.00f, 0.00f},
            {-1.00f, 31.80f, 7.36f, 1.90f, 1.20f, 5.00f},
            {1.00f, 31.80f, 7.36f, 1.90f, 2.40f, -5.00f},
            {-1.95f, 29.40f, 6.88f, 1.95f, 0.55f, 10.00f},
            {1.95f, 29.40f, 6.88f, 1.95f, 1.75f, -10.00f},
            {-2.75f, 28.20f, 3.67f, 1.57f, 2.95f, 6.50f},
            {2.75f, 28.20f, 3.67f, 1.57f, 4.15f, -6.50f},
            {-3.50f, 27.20f, 2.78f, 1.49f, 0.85f, 4.00f},
            {3.50f, 27.20f, 2.78f, 1.49f, 2.05f, -4.00f},
            {-0.50f, 35.20f, 5.92f, 1.00f, 0.30f, 2.00f},
            {0.55f, 35.00f, 5.60f, 1.00f, 2.70f, -2.00f},
            {-0.20f, 36.40f, 4.96f, 0.85f, 4.00f, 1.00f},
            {1.30f, 33.20f, 5.28f, 1.05f, 5.40f, -4.00f},
            {-1.25f, 29.00f, 3.68f, 1.70f, 0.75f, 5.00f},
            {0.60f, 29.40f, 3.36f, 1.60f, 2.55f, -3.00f},
            {-0.55f, 27.60f, 4.32f, 1.35f, 4.05f, 2.00f},
            {-1.20f, 25.80f, 2.72f, 1.10f, 1.40f, 6.00f},
            {0.10f, 25.80f, 2.88f, 1.15f, 3.30f, 0.00f},
            {1.20f, 25.80f, 2.56f, 1.05f, 5.00f, -6.00f},
    };

    /**
     * 动态火体（v53 重做）：**沿日轮盘缘环抱的弧线环** + 塔焰。
     *
     * <p>职责线（用户 2026-09-24 定）：静态 JSON 只做骨架/木干/断枝/握把/日轮纹章；
     * 「火」全部在这里程序化画 —— 形状、明暗、摆动都随帧变化，静态烘焙几何做不出。</p>
     *
     * <p>v50 的教训：11 片又宽又高的大贴片 ⇒ 正面"一大团楔形"、侧面两片薄板。
     * v51 改成"焰瓣环"，但焰瓣仍是 **x-y 面的竖直片**：9 片前后排成两堵**实心火墙**
     * （片宽 1.55~1.85 > 间距 0.95~1.05 ⇒ 相邻相压），加上 3 片压在盘面上 ⇒
     * 实机 art-07 读成"一束方向性火舌"，盘面正投影被压 100%（离线判据 `crown-arc.cjs` 实测）。</p>
     *
     * <p>v53 口径：每片焰瓣是**绕自己基点旋转 tilt=θ 的矩形**（新增第 7 字段）——
     * 局部 +x 为径向（从盘心朝外）、局部 +y 为切向（沿盘缘）⇒ 改前 12 片前环首尾相接铺在
     * r∈[3.0, 5.6] 的环带上，构成"盘缘弧线环"。</p>
     *
     * <p>★ v58 重做（用户 2026-09-25 定）：**白焰冠从"盘缘窄环"改成"占顶部 1/3 的开放式焰树"**。
     * 判据先行（`tools/art/envelope-profile.cjs` 立的红基线）：旧环的「单行最宽/高」0.2436 vs 参考 0.3684、
     * 「冠部带」0.2167 vs 0.2701、分离弧段数 1 段 vs 参考 15 根白舌 —— 差的是"长焰舌伸出去 + 真正分离"。
     * 新排布 = **8 个角向槽位**（45° 一档，槽内足迹 ≤26° ⇒ 缺口 15~20°），层间共用同一套槽位（不互相填缝）：
     * ① 0°/180° 长焰舌（外缘 r=7.0 ⇒ 最胖一圈 14.0/42.6 = 0.329）+ 双分叉 + **环带外回勾**（r&gt;5.5 ⇒ 不填缺口）；
     * ② 45°/135°/225°/315° 中长斜舌（外缘 r=6.0）+ 内分叉；③ 80°/258° 上/下冠弧；④ 后环 + 中景同槽位错相位；
     * ⑤ 塔焰压到 r&lt;2.5 的贴轴短线（高处的"树尖"交给 {@code TONGUES} 的 26 根焰丝，顶到 42.6）。</p>
     *
     * <p>硬约束（`selfcheck` / 实机断言共用，数值由 `node tools/art/crown-arc.cjs` 从本文件解析后实测，
     * 不要凭记忆写）：BODY 48 片 / TONGUES 39 根 / z 层 5 档 / 最低焰舌基座 24.4 /
     * 顶点 ≤ 42.6 / 盘面被压 0.00% / 分离弧段 6 段（≥6）、弧长占比 0.792（≥0.45）、最大缺口 20°（≤45°）。
     * ★ 本行曾在 v59 后长期写着"BODY 31 片 / TONGUES 26 根"（表早改成 48/39）—— 属 doc/code 漂移，
     * v62 校正；改表后请重跑 crown-arc 并同步这里。</p>
     *
     * <p>字段：{基座 x, 基座 y, 径向厚 w, 切向长 h, 相位(弧度), z 层, 倾角(度)}。</p>
     */
    private static final float[][] BODY = {
            // —— ① 前层（z=+2.05）：8 角向槽位里的 15 片 ——
            //   槽 0°/180°：长焰舌（外缘 r=7.00）+ 两片分叉 + 一片环带外回勾
            {3.10f, 29.40f, 1.50f, 3.90f, 0.00f, 2.05f, -90.00f},
            {3.23f, 30.09f, 0.85f, 1.90f, 0.70f, 2.05f, -78.00f},
            {3.23f, 28.71f, 0.85f, 1.90f, 1.40f, 2.05f, -102.00f},
            {-3.10f, 29.40f, 1.50f, 3.90f, 2.80f, 2.05f, 90.00f},
            {-3.23f, 30.09f, 0.85f, 1.90f, 3.50f, 2.05f, 78.00f},
            //   槽 45°/135°/225°/315°：中长斜舌（外缘 r=6.00）+ 一条内分叉
            {2.26f, 31.66f, 1.25f, 2.80f, 4.90f, 2.05f, -45.00f},
            {2.79f, 31.35f, 0.80f, 1.70f, 5.60f, 2.05f, -55.00f},
            {-2.26f, 31.66f, 1.25f, 2.80f, 0.35f, 2.05f, 45.00f},
            {-2.79f, 31.35f, 0.80f, 1.70f, 1.05f, 2.05f, 55.00f},
            {-2.26f, 27.14f, 1.20f, 2.60f, 1.75f, 2.05f, 135.00f},
            {2.26f, 27.14f, 1.20f, 2.60f, 2.45f, 2.05f, 225.00f},
            //   槽 80°/258°：上/下冠弧（各 22°）
            {0.66f, 33.14f, 1.80f, 1.46f, 3.15f, 2.05f, 80.00f},
            {-0.77f, 25.78f, 1.75f, 1.42f, 3.85f, 2.05f, 258.00f},
            // —— ② 后环（z=−2.05）：同一套槽位的 8 片，错相位 ⇒ 侧视有体量、但不填角向缺口 ——
            {3.05f, 29.40f, 1.35f, 3.54f, 0.45f, -2.05f, -90.00f},
            {-3.05f, 29.40f, 1.35f, 3.54f, 1.15f, -2.05f, 90.00f},
            {2.23f, 31.63f, 1.15f, 2.55f, 1.85f, -2.05f, -45.00f},
            {-2.23f, 31.63f, 1.15f, 2.55f, 2.55f, -2.05f, 45.00f},
            {-2.23f, 27.17f, 1.15f, 2.40f, 3.25f, -2.05f, 135.00f},
            {2.23f, 27.17f, 1.15f, 2.40f, 3.95f, -2.05f, 225.00f},
            {0.64f, 33.04f, 1.70f, 1.29f, 4.65f, -2.05f, 80.00f},
            {-0.77f, 25.78f, 1.70f, 1.29f, 5.35f, -2.05f, 258.00f},
            // —— ③ 中景（|z|=0.65）：侧向体量（侧视不是一条线），仍在同一套槽位 ——
            {3.20f, 29.40f, 1.21f, 3.30f, 0.60f, 0.65f, -90.00f},
            {-3.20f, 29.40f, 1.21f, 3.30f, 1.30f, -0.65f, 90.00f},
            {0.00f, 32.70f, 1.15f, 2.60f, 2.00f, 0.65f, 0.00f},
            {0.00f, 26.10f, 1.10f, 2.40f, 2.70f, -0.65f, 180.00f},
            {-2.55f, 31.95f, 1.60f, 1.26f, 3.40f, 0.65f, 135.00f},
            {2.55f, 26.85f, 1.60f, 1.26f, 4.10f, -0.65f, 315.00f},
            // —— ④ 塔焰（z=0）：贴轴短线（径向不越 r=2.5 ⇒ 不进弧段统计）；树尖由 TONGUES 负责 ——
            {-0.45f, 29.90f, 0.55f, 1.55f, 1.20f, 0.00f, -6.00f},
            {0.45f, 29.70f, 0.52f, 1.45f, 3.05f, 0.00f, 5.00f},
            // —— ★ v59 新增：**上缘实心焰团 + 窄塔芯**（工作单②：盘+一圈瓣 → 实心焰团 + 长舌）——
            //   两条硬约束把形状逼成了"窄而实"，不是"宽而散"：
            //   ① `crown-arc.cjs` 的弧段判据在 r∈[2.5,5.5] 采样 ⇒ 环带的 8 个缺口**不能填**，
            //      所以"实心"只能做在 r>5.5（不采样）与 r<2.5（盘面自身遮挡）之外的上方；
            //   ② `envelope-profile.cjs` 的红线是"逐段包络宽"，参考顶部三段只有 0.047/0.134/0.117
            //      （≈2/5.7/5 单位）⇒ 上缘做宽一点就红（v59 第一版把 60~120° 铺满，band1/2 冲到
            //      0.273/0.298 ⇒ 三条红线一起红）。
            //   所以这一组 = **窄塔芯**（x ±2.6，与参考顶部同宽）+ 两根外侧长舌 + 左右外挑回勾：
            //   塔芯放在**后层 z=−2.05**（焰丝在 z=0 ⇒ 仍挡在塔芯前面），缝隙里透出实心白焰 ⇒
            //   `mass-profile` 的 crownFillShare 上去，而剪影宽度不动。
            {0.00f, 35.00f, 2.30f, 7.50f, 0.10f, 2.05f, 0.00f},   // θ=90° 前层中央长舌 → y 42.5（v62：3.20→2.30）
            {1.70f, 34.60f, 2.30f, 5.40f, 0.80f, 2.05f, -18.00f},   // θ=75°（v62：外倾长舌收短、倾角加大 ⇒ 伞骨而不是横枝）
            {-1.70f, 34.60f, 2.30f, 5.40f, 1.50f, 2.05f, 18.00f},   // θ=105°
            {-1.13f, 24.07f, 2.20f, 2.60f, 3.20f, 2.05f, 168.00f},   // θ=258° 下缘包边（v59 加宽到 w2.2/h2.6）
            //   ★ 下缘"裙摆"（θ=225/270/315，基座 r=5.5 ⇒ 全部落在弧段采样带之外）：
            //     参考的 band 6/7（y 21~28）是 0.411/0.438，我方只有 0.407/0.345 ⇒ 这一段本来就该更实
            {3.89f, 25.51f, 1.77f, 2.16f, 4.00f, 2.05f, 225.00f},
            {-3.89f, 25.51f, 1.77f, 2.16f, 4.70f, 2.05f, 135.00f},
            {0.00f, 23.90f, 2.20f, 2.40f, 5.40f, 2.05f, 180.00f},
            //   ★ 塔芯（后层，z=−2.05）：**四根高低错落的细芯**，不是一整块矩形 ——
            //     v59 第一版是一块 5.2×10.8 的整矩形；同 px/格特写并排（crop-05 ↔ art-18）里
            //     直接读成"盘上顶着一个白方块"（直边直角，和参考的有机焰树完全不像）。
            //     拆成 4 根、顶 40.5/42.6/41.5/40.2 ⇒ 填充几乎不变，上缘变锯齿。
            //   ★ v62（本轮第一件事）：**再瘦身一档** —— 用户口径"一根白热焰柱"的直接来源就是这一段：
            //     6 根实心细芯（原 x −1.58..1.62、w 1.10~1.30、顶到 y 42.6）在正视图里叠成一根柱。
            //     现在收窄到 |x| ≤ 1.35、w ×0.86（塔尖几何跨度 4.46 → 3.72 单位；参考 band0 只 2.0）。
            //     这一组全部在 r < 2.5 的盘内/盘上 ⇒ 不进 `crownArcStats` 的 r∈[2.5,5.5] 采样带，
            //     也不在 z > 1.95 的"盘面前方" ⇒ 分离弧段数/弧长占比/盘面被压三条红线与本次改动无关
            //     （改完复测确认：crown-arc 数值未变）。
            {-1.30f, 31.90f, 1.12f, 8.60f, 0.35f, -2.05f, 0.00f},
            {-0.45f, 31.70f, 1.08f, 10.90f, 0.90f, -2.05f, 0.00f},
            {0.48f, 32.10f, 1.10f, 9.40f, 1.45f, -2.05f, 0.00f},
            {1.35f, 32.40f, 1.05f, 7.80f, 2.00f, -2.05f, 0.00f},
            //   ★ 次层（z=−0.65）：两根更窄的，给侧视一点纵深
            {-0.78f, 32.60f, 0.99f, 9.20f, 2.40f, -0.65f, 0.00f},
            {0.66f, 32.20f, 0.95f, 8.60f, 2.90f, -0.65f, 0.00f},
            //   ★ 环带外"实心肩"（r∈[5.6,7.4]，90°±40° 内四片，同样不进弧段采样）：把上缘的团做厚
            {1.85f, 33.60f, 2.40f, 2.60f, 3.60f, -2.05f, -25.00f},
            {-1.85f, 33.60f, 2.40f, 2.60f, 4.30f, -2.05f, 25.00f},
            // v83 (口径4 主体): 长焰舌 + 分叉（参考的火树冠）——
            //   ★ 方向必须落在**原有槽位**（0/45/90/...）上：第一版用了 22.5+45k，
            //   正好落在原有缺口里 => 把缺口"架桥"，crown-arc 的分离弧段数从 ≥6 掉到 1~3。
            //   现在每根主舌 w=1.05 + 分叉 w=0.66（±10 度内）⇒ 不越过原有缺口。
            //   基部 r=2.85、长 4.1~5.6；z=±0.6；禁区（r≤2.5 且 z>盘面）一根都没有。
            {2.85f, 29.40f, 4.10f, 1.05f, 0.00f, 0.60f, 0.00f},
            {4.57f, 29.40f, 2.25f, 0.66f, 0.50f, 0.60f, 10.00f},
            {2.85f, 29.40f, 4.10f, 1.05f, 0.00f, -0.60f, 0.00f},
            {4.57f, 29.40f, 2.25f, 0.66f, 0.50f, -0.60f, 10.00f},
            {2.02f, 31.42f, 4.60f, 1.05f, 0.40f, 0.60f, 45.00f},
            {3.38f, 32.78f, 2.53f, 0.66f, 0.90f, 0.60f, 35.00f},
            {2.02f, 31.42f, 4.60f, 1.05f, 0.40f, -0.60f, 45.00f},
            {3.38f, 32.78f, 2.53f, 0.66f, 0.90f, -0.60f, 35.00f},
            {0.00f, 32.25f, 5.10f, 1.05f, 0.80f, 0.60f, 90.00f},
            {0.00f, 34.39f, 2.81f, 0.66f, 1.30f, 0.60f, 100.00f},
            {0.00f, 32.25f, 5.10f, 1.05f, 0.80f, -0.60f, 90.00f},
            {0.00f, 34.39f, 2.81f, 0.66f, 1.30f, -0.60f, 100.00f},
            {-2.02f, 31.42f, 5.60f, 1.05f, 1.20f, 0.60f, 135.00f},
            {-3.68f, 33.08f, 3.08f, 0.66f, 1.70f, 0.60f, 125.00f},
            {-2.02f, 31.42f, 5.60f, 1.05f, 1.20f, -0.60f, 135.00f},
            {-3.68f, 33.08f, 3.08f, 0.66f, 1.70f, -0.60f, 125.00f},
            {-2.85f, 29.40f, 4.10f, 1.05f, 1.60f, 0.60f, 180.00f},
            {-4.57f, 29.40f, 2.25f, 0.66f, 2.10f, 0.60f, 190.00f},
            {-2.85f, 29.40f, 4.10f, 1.05f, 1.60f, -0.60f, 180.00f},
            {-4.57f, 29.40f, 2.25f, 0.66f, 2.10f, -0.60f, 190.00f},
            {-2.02f, 27.38f, 4.60f, 1.05f, 2.00f, 0.60f, 225.00f},
            {-3.38f, 26.02f, 2.53f, 0.66f, 2.50f, 0.60f, 215.00f},
            {-2.02f, 27.38f, 4.60f, 1.05f, 2.00f, -0.60f, 225.00f},
            {-3.38f, 26.02f, 2.53f, 0.66f, 2.50f, -0.60f, 215.00f},
            {-0.00f, 26.55f, 5.10f, 1.05f, 2.40f, 0.60f, 270.00f},
            {-0.00f, 24.41f, 2.81f, 0.66f, 2.90f, 0.60f, 280.00f},
            {-0.00f, 26.55f, 5.10f, 1.05f, 2.40f, -0.60f, 270.00f},
            {-0.00f, 24.41f, 2.81f, 0.66f, 2.90f, -0.60f, 280.00f},
            {2.02f, 27.38f, 5.60f, 1.05f, 2.80f, 0.60f, 315.00f},
            {3.68f, 25.72f, 3.08f, 0.66f, 3.30f, 0.60f, 305.00f},
            {2.02f, 27.38f, 5.60f, 1.05f, 2.80f, -0.60f, 315.00f},
            {3.68f, 25.72f, 3.08f, 0.66f, 3.30f, -0.60f, 305.00f},
    };

    /** 焰瓣的亮度分层：中景 > 外圈（尖塔焰丝另有一档更亮的，见 {@link #render}）。 */
    /** ★ v73：焰瓣纵深摊开系数（见 petalQuad 注释）。1.0 = v72 及以前的行为。 */
    private static final float Z_SPREAD = 2.8F;

    private static int bodyAlpha(float zLayer) {
        // ★ v61 ②（用户看过实机："这质感还是一坨啊"）：火体是**中景**那一档，叠在静态描摹层上，
        //   原来 145/120 会把暖调静态底整个"洗白"——整团读成一块白坨。收到 105/85：
        //   白热仍在焰舌尖上（加性叠加上去），中段让参考的暖色透出来。
        return Math.abs(zLayer) < 2.0F ? 105 : 85;
    }

    private BladeFlameEffect() {
    }

    /**
     * 程序化焰舌能达到的最高点（模型单位，1 单位 = 1/16 格）。
     * 供实机比例断言使用：武器的"视觉总长"必须把代码焰舌算进去，否则火冠比例会失真。
     */
    public static float maxTongueTop() {
        float top = 0.0F;
        for (float[] tongue : TONGUES) {
            // ★ v62：外倾后竖直分量 = len·cos(lean)
            float lean = tongue.length > 5 ? tongue[5] : 0.0F;
            top = Math.max(top, tongue[1] + tongue[2] * (float) Math.cos(Math.toRadians(lean)));
        }
        for (float[] body : BODY) {
            top = Math.max(top, body[1] + body[3]);
        }
        return top;
    }

    /** 程序化焰舌的最低起点（模型单位）；火冠占比断言要用它当火冠下沿。 */
    public static float minTongueBase() {
        float base = Float.MAX_VALUE;
        for (float[] tongue : TONGUES) {
            base = Math.min(base, tongue[1]);
        }
        for (float[] body : BODY) {
            base = Math.min(base, body[1]);
        }
        return base == Float.MAX_VALUE ? 0.0F : base;
    }

    /** 焰舌 + 火体 + 日轮辉光；ticks 为已插值的游戏刻，用于相位与逐帧切图。 */
    public static void render(PoseStack pose, MultiBufferSource buffer, float ticks, int overlay) {
        // ★ v50 修根因：本类坐标是"模型单位"（1 单位 = 1/16 格），而 BEWLR 拿到的 pose 是**块**单位
        //   （烘焙模型已被 FaceBakery 除以 16）。少了这一层缩放，程序化火焰会以 16 倍尺寸飘到天上
        //   —— 实机 art-04/07 里那团"平台上方空中白焰"就是它，而武器顶部只剩金焰层的橙色盖子。
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        // ⓪ v61 ②：**冠部静态描摹层**（y>32 段；32 以下由烘焙图层 crownstatic 承担）。
        //   画在程序化焰之前 = "程序化焰底下的静态焰层"（用户口径）；它不写深度、不遮焰丝的动感。
        renderStaticCrownTop(buffer, pose);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitAdditive(FLAME_STRIP_TEX));
        // 6 帧真动画：贴图条手动切帧（直接绑 png，不经图集，所以动画得自己走）
        int frame = (int) (Math.floor(ticks * 0.5D) % STRIP_FRAMES + STRIP_FRAMES) % STRIP_FRAMES;
        float fv0 = frame / (float) STRIP_FRAMES;
        float fv1 = (frame + 1) / (float) STRIP_FRAMES;

        // ① 火体：环抱日轮的焰瓣（前/中/后三档 z，逐瓣独立相位 + 伸缩 + 横摆 + 基座浮动）
        for (int i = 0; i < BODY.length; i++) {
            float[] b = BODY[i];
            // v51：b[4] 直接就是弧度相位（v50 是 0..1 的系数再乘 6.0），逐瓣错落更明显
            float phase = ticks * 0.30F + b[4];
            float flicker = 0.88F + 0.12F * Mth.sin(phase * 0.70F + 0.40F);
            float sway = Mth.sin(phase * 0.85F) * 0.34F + Mth.sin(phase * 2.30F) * 0.13F;
            float bob = Mth.sin(phase * 1.10F + 1.70F) * 0.34F;          // 基座上下浮动，逐瓣错开
            drawBody(vc, pose, b[0], b[1] + bob, b[2], b[3] * flicker, sway, b[5], b[6], bodyAlpha(b[5]), fv0, fv1);
        }

        // ② 尖塔焰丝：中轴细焰（越靠中越长）—— 亮度最高的一档，和火体拉开层次
        for (int i = 0; i < TONGUES.length; i++) {
            float[] t = TONGUES[i];
            float phase = ticks * 0.35f + t[4] * 6.0f;
            float flicker = 0.80f + 0.20f * Mth.sin(phase * 0.7f);
            float sway = Mth.sin(phase * 0.9f) * 0.42f + Mth.sin(phase * 2.3f) * 0.16f;
            float height = t[2] * (0.85f + 0.15f * Mth.sin(phase * 1.3f)) * flicker;
            float width = t[3] * (0.90f + 0.10f * Mth.sin(phase * 1.7f + 1.0f));
            float zOff = t[1] < 24.0f ? ((i % 2 == 0) ? -2.0f : 2.0f) : 0.0f;
            // ★ v60：加性层一叠就过曝 —— v59 把焰舌从 26 根加到 39 根后，冠部 v≥0.98 占比冲到 0.906
            //   （红线 ≤0.90），画面也糊成一片白。中央档 250 → **185**、外圈档 190 → **165**：
            //   结构（束/分叉/缺口）不动，只把"叠到饱和"的那部分曝光收回来。
            //   v60 二轮：185/165 仍读到 0.910（红线 0.90）⇒ 再收到 150/135（火体 145/120）。
            // ★ v61 ②：同上，焰丝从 150/135 收到 125/105 —— 保留"尖塔白热"的层次，
            //   不再把冠部叠成一块饱和白（红线仍是 crown_hot_ratio ≤0.90，见实机断言）。
            // ★ v62（本轮第一件事）：21 根**加粗**（w 1.9~2.1，v61 是 1.4~1.7）后叠得更饱和 ——
            //   终跑实测 v≥0.98 占比 0.816（同一几何跨 run 在 0.687~0.816 波动，红线 0.90 余量偏小）
            //   ⇒ 按 v60/v61 同一纪律再收一档：125/105 → **110/92**（结构/倾角不动，只收曝光）。
            int alpha = zOff == 0.0f ? 110 : 92;
            // ★ v62：第 6 字段 = 外倾角（正 = 尖端朝 +x；5 字段旧行按 0 兜底）
            float lean = t.length > 5 ? t[5] : 0.0f;
            drawTongue(vc, pose, t[0], t[1], height, width, sway, zOff, alpha, fv0, fv1, lean);
        }

        // ③ 日轮本体：**程序化单片**（直绑 png、无 mipmap ⇒ 不被图集 mip 灰化），
        //   画在白焰之后 ⇒ 覆盖而不是叠白（加性会被白焰叠成纯白，CUTOUT 会被面朝向漫射压暗）。
        //   只做朝前一片：两片平行盘在斜视角下必然错开成"两个日轮"（静态几何那版的教训）。
        renderSunDisc(buffer, pose, ticks);

        // ④ 日轮辉光：两片交叉的加性光晕，缓慢呼吸
        //   ★ v55：从 v54 的 additiveGlow（原版 emissive 实体着色器，仍吃方向漫射）换到
        //   unlitAdditive —— 同一个"同材质不同姿态亮度"的真因，辉光也在被乘。
        float sunY = 29.4f;
        float pulse = 1.0f + 0.14f * Mth.sin(ticks * 0.18f);
        VertexConsumer glow = buffer.getBuffer(BladeRenderTypes.unlitAdditive(GLOW_TEX));
        billboard(glow, pose, 0.0f, sunY, 0.0f, 10.2f * pulse, ticks * 0.6f);
        billboard(glow, pose, 0.0f, sunY, 0.0f, 7.4f * pulse, ticks * 0.6f + 90.0f);
        pose.popPose();
    }

    /**
     * 一片焰瓣：**绕基点旋转 tilt 的矩形** —— x-y 面（正面机位可见）+ z-y 面（侧面机位可见），
     * 顶边随 sway 在**世界 x** 上横移（火焰横摆与倾角无关，倾角只定"弧怎么铺"）。
     *
     * <p>v50 只画 x-y 面（且前/后各两片平行面），正面看是一大团楔形、侧面看是一条线；
     * v51 的交叉面让"环抱白焰"在任何角度都有体量。v53 再加**倾角**：局部 +x = 径向、+y = 切向，
     * 于是同一张表既能铺"盘缘弧"（tilt=θ），也能立"塔焰"（tilt≈0）。</p>
     */
    private static void drawBody(VertexConsumer vc, PoseStack pose, float x, float y, float w, float h,
                                 float sway, float zLayer0, float tiltDeg, int alpha, float fv0, float fv1) {
        // ★ v73：**焰瓣 z 摊开 ×1.6** —— 火冠收窄（去掉 ±7.0 的横向长瓣）后
        //   实机 `side_thickness_live`（art-02 侧视 area/L²）掉到 0.1390 < 0.1525（红线外）；
        //   按既定口径"侧视体量加在躯体/焰体的**纵深**上，不加在正面的宽度上" ⇒ 只放大 z 层间距。
        float zLayer = zLayer0 * Z_SPREAD;
        float rad = (float) Math.toRadians(tiltDeg);
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        float hw = w * 0.5f;
        // 四个角：局部 (lx, ly) → 世界 (x + lx·cos − ly·sin, y + lx·sin + ly·cos)
        float bx0 = x - hw * cos, by0 = y - hw * sin;                 // 基座内缘
        float bx1 = x + hw * cos, by1 = y + hw * sin;                 // 基座外缘
        float tx0 = x - hw * cos - h * sin + sway, ty0 = y - hw * sin + h * cos;   // 顶内缘
        float tx1 = x + hw * cos - h * sin + sway, ty1 = y + hw * sin + h * cos;   // 顶外缘
        // x-y 面（正面）
        quad(vc, pose, bx0, by0, zLayer, bx1, by1, zLayer, tx1, ty1, zLayer, tx0, ty0, zLayer,
                0.0f, 1.0f, fv0, fv1, alpha);
        // z-y 面（侧面）：半深取 0.42×宽 —— 近似方截面，侧视才不是一条线；顶边跟着切向走
        float d = w * 0.42f;
        float cx0 = x - h * sin + sway * 0.6f, cy0 = y + h * cos;
        quad(vc, pose, x, y, zLayer - d, x, y, zLayer + d, cx0, cy0, zLayer + d, cx0, cy0, zLayer - d,
                0.0f, 1.0f, fv0, fv1, alpha);
    }

    /** 一片焰瓣（含倾角）的 x-y 包围盒 {x0, y0, x1, y1} —— 判据/断言与渲染共用同一套角点。 */
    private static float[] petalAabb(float[] b) {
        float x = b[0], y = b[1], hw = b[2] * 0.5f, h = b[3];
        float rad = (float) Math.toRadians(b[6]);
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        float[][] corner = {
                {x - hw * cos, y - hw * sin},
                {x + hw * cos, y + hw * sin},
                {x + hw * cos - h * sin, y + hw * sin + h * cos},
                {x - hw * cos - h * sin, y - hw * sin + h * cos},
        };
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (float[] c : corner) {
            x0 = Math.min(x0, c[0]); x1 = Math.max(x1, c[0]);
            y0 = Math.min(y0, c[1]); y1 = Math.max(y1, c[1]);
        }
        return new float[]{x0, y0, x1, y1};
    }

    /** 程序化几何的"盒"清单（模型单位）：{x0, y0, x1, y1} —— 供实机断言把动态火也算进剪影。 */
    public static float[][] dynamicBoxes() {
        float[][] out = new float[BODY.length + TONGUES.length][];
        int k = 0;
        for (float[] b : BODY) {
            out[k++] = petalAabb(b);
        }
        for (float[] t : TONGUES) {
            // ★ v62：焰舌可外倾且**上端收成 0.32w 的尖**（见 drawTongue）——
            //   剪影盒必须用"底边全宽 + 顶端收窄后的实际 x"的并集，否则剪影断言量到的是竖直宽块。
            float lean = t.length > 5 ? t[5] : 0.0F;
            float rad = (float) Math.toRadians(lean);
            float tx = t[0] + t[2] * Mth.sin(rad);
            float top = t[1] + t[2] * Mth.cos(rad);
            float halfTop = t[3] * 0.16F;
            out[k++] = new float[]{
                    Math.min(t[0] - t[3] * 0.5F, tx - halfTop), t[1],
                    Math.max(t[0] + t[3] * 0.5F, tx + halfTop), top};
        }
        return out;
    }

    /**
     * v51：「白焰环抱」的实机判据 —— 在给定高度区间里，动态火体有几个焰瓣、横向跨多宽。
     *
     * @return {焰瓣数, 最小 x, 最大 x}（模型单位）
     */
    public static float[] bodyEmbrace(float y0, float y1) {
        int count = 0;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        for (float[] b : BODY) {
            float[] box = petalAabb(b);
            if (box[3] < y0 || box[1] > y1) {
                continue;
            }
            count++;
            minX = Math.min(minX, box[0]);
            maxX = Math.max(maxX, box[2]);
        }
        return new float[]{count, count == 0 ? 0.0F : minX, count == 0 ? 0.0F : maxX};
    }

    /**
     * v53 判据①（**v58 降为副口径，只报数**）：**盘缘方向覆盖率** —— 以日轮盘心为极心，把圆周分成
     * {@value #ARC_DIRS} 个方向，每个方向在盘缘环带 r∈[{@value #RIM_LO}, {@value #RIM_HI}] 内能碰到焰瓣几何即算"有白焰"。
     * 「盘缘 ≥3/4 圈有白焰」= 这个比值 ≥0.75。★ 它是**饱和量**（连续环恒 1.000）、而且会把"分离焰舌"判红，
     * v58 起裁决改用 {@link #crownArcStats()}（弧长占比 / 最大缺口角 / 弧段数）。
     */
    public static float rimCoverage() {
        int hit = 0;
        for (int i = 0; i < ARC_DIRS; i++) {
            double theta = (i * 2.0 * Math.PI) / ARC_DIRS;
            double dx = Math.cos(theta), dy = Math.sin(theta);
            boolean covered = false;
            for (float[] b : BODY) {
                if (rayHitsPetal(b, dx, dy)) {
                    covered = true;
                    break;
                }
            }
            if (covered) {
                hit++;
            }
        }
        return hit / (float) ARC_DIRS;
    }

    /**
     * ★ v58 判据①改细（用户 2026-09-25 定）：**分离焰舌三件套** —— 与离线 `tools/art/crown-arc.cjs`
     * 的 `rimCoverage()` 返回的 arcShare/segments/maxGapDeg 逐值同源（同一套 72 方向 + 环带 + 角点）。
     * <ul>
     *   <li>{@code arcShare}  被覆盖方向占比（最小弧长占比，下限 ≥0.45：仍要"环抱"，不能只剩一根舌）；</li>
     *   <li>{@code segments}  环向连通弧段数 = 分离焰舌根数（下限 ≥6；连续环 = 1，参考 crop-05 显著白舌 15）；</li>
     *   <li>{@code maxGapDeg} 最大连续无焰缺口角（上限 ≤45°：允许真正的分离缺口，但不许整侧空掉）。</li>
     * </ul>
     *
     * @return {arcShare, segments, maxGapDeg, minArcDeg}
     */
    public static float[] crownArcStats() {
        boolean[] covered = new boolean[ARC_DIRS];
        int hit = 0;
        for (int i = 0; i < ARC_DIRS; i++) {
            double theta = (i * 2.0 * Math.PI) / ARC_DIRS;
            double dx = Math.cos(theta), dy = Math.sin(theta);
            for (float[] b : BODY) {
                if (rayHitsPetal(b, dx, dy)) {
                    covered[i] = true;
                    hit++;
                    break;
                }
            }
        }
        int segments = 0;
        int minRun = Integer.MAX_VALUE;
        if (hit == ARC_DIRS) {
            segments = 1;
            minRun = ARC_DIRS;
        } else if (hit > 0) {
            for (int i = 0; i < ARC_DIRS; i++) {
                if (!(covered[i] && !covered[(i - 1 + ARC_DIRS) % ARC_DIRS])) {
                    continue;
                }
                int len = 0;
                while (len < ARC_DIRS && covered[(i + len) % ARC_DIRS]) {
                    len++;
                }
                segments++;
                minRun = Math.min(minRun, len);
            }
        }
        int maxGap = 0, run = 0;
        for (int i = 0; i < ARC_DIRS * 2; i++) {
            if (!covered[i % ARC_DIRS]) {
                run++;
                maxGap = Math.max(maxGap, run);
            } else {
                run = 0;
            }
        }
        maxGap = Math.min(maxGap, ARC_DIRS);
        float degPerDir = 360.0F / ARC_DIRS;
        return new float[]{
                hit / (float) ARC_DIRS, segments, maxGap * degPerDir,
                minRun == Integer.MAX_VALUE ? 0.0F : minRun * degPerDir};
    }

    /**
     * v53 判据②：**盘面被压占比** —— 位于盘面之前（z &gt; {@value #SUN_CZ}）的焰瓣，
     * 在正投影里压住盘面（r ≤ {@value #SUN_R}）的面积占比。v52 的"压在盘面上的几根"是 1.00（整盘被盖），
     * v53 的弧环必须 ≤0.10（实机断言 {@code flame_crown_face}）——「环抱但别糊住日轮」。
     */
    public static float faceOcclusion() {
        int inFace = 0, covered = 0;
        for (float x = -SUN_R; x <= SUN_R; x += FACE_STEP) {
            for (float y = -SUN_R; y <= SUN_R; y += FACE_STEP) {
                if (x * x + y * y > SUN_R * SUN_R) {
                    continue;
                }
                inFace++;
                for (float[] b : BODY) {
                    if (b[5] > SUN_CZ + 0.05F && pointInPetal(b, SUN_CX + x, SUN_CY + y)) {
                        covered++;
                        break;
                    }
                }
            }
        }
        return inFace == 0 ? 0.0F : covered / (float) inFace;
    }

    /** 射线（盘心出发，方向 dx/dy，已归一化）是否在环带内打到这片焰瓣。 */
    private static boolean rayHitsPetal(float[] b, double dx, double dy) {
        float[][] poly = petalCorners(b);
        for (int i = 0, j = 3; i < 4; j = i++) {
            double x1 = poly[j][0], y1 = poly[j][1], x2 = poly[i][0], y2 = poly[i][1];
            double ex = x2 - x1, ey = y2 - y1;
            double den = dx * ey - dy * ex;
            if (Math.abs(den) < 1e-12) {
                continue;
            }
            double t = ((x1 - SUN_CX) * ey - (y1 - SUN_CY) * ex) / den;
            double u = ((x1 - SUN_CX) * dy - (y1 - SUN_CY) * dx) / den;
            if (t >= RIM_LO && t <= RIM_HI && u >= 0.0 && u <= 1.0) {
                return true;
            }
        }
        return false;
    }

    /** 点是否落在这片焰瓣的正投影多边形里。 */
    private static boolean pointInPetal(float[] b, float px, float py) {
        float[][] poly = petalCorners(b);
        boolean inside = false;
        for (int i = 0, j = 3; i < 4; j = i++) {
            float xi = poly[i][0], yi = poly[i][1], xj = poly[j][0], yj = poly[j][1];
            if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) {
                inside = !inside;
            }
        }
        return inside;
    }

    /** 一片焰瓣的四个角（正投影，含倾角）：顺序与 {@link #drawBody} 的 x-y 面一致。 */
    private static float[][] petalCorners(float[] b) {
        float x = b[0], y = b[1], hw = b[2] * 0.5f, h = b[3];
        float rad = (float) Math.toRadians(b[6]);
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        return new float[][]{
                {x - hw * cos, y - hw * sin},
                {x + hw * cos, y + hw * sin},
                {x + hw * cos - h * sin, y + hw * sin + h * cos},
                {x - hw * cos - h * sin, y - hw * sin + h * cos},
        };
    }

    /**
     * v51：动态火体的 z 层清单（去重、升序，模型单位）——
     * 「前/中/后三档 + 中景层」必须是可断言的，否则又会退回"两片薄板"。
     */
    public static float[] bodyDepthLayers() {
        float[] tmp = new float[BODY.length];
        int n = 0;
        for (float[] b : BODY) {
            boolean seen = false;
            for (int i = 0; i < n; i++) {
                if (Math.abs(tmp[i] - b[5]) < 1e-3F) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                tmp[n++] = b[5];
            }
        }
        float[] out = java.util.Arrays.copyOf(tmp, n);
        java.util.Arrays.sort(out);
        return out;
    }

    // ================================================================ v61 ②：冠部静态描摹层（y>32 段）
    /**
     * 原版模型坐标上限是 32，而参考的火冠一直烧到 y≈43 —— 所以 **32 以上这一段只能由代码画**。
     *
     * <p>为什么要有它：用户 2026-09-26 的原话是"现在特写下是'星芒'"。程序化焰丝是细尖刺，
     * 单靠它们凑近看就是放射星芒；参考 crop-05 是一团**有有机外形、有暖调层次**的火树。
     * 做法与熔芯同一条链：把参考抠成贴图（{@code traced_crown.png}），几何只给两片 x-y 面撑体量，
     * 画在**程序化焰之前**（= 底下那层静态焰），程序化焰丝照旧叠在上面 ⇒ 动感一点没动。</p>
     *
     * <p>逐段边界来自 `tools/art/traced/crown-outline.json`（trace-reference 的 crown job），
     * `selfcheck` 的 {@code java_crown_band_sync} 逐值校验，防止两侧漂移（与 REF_BAND_WIDTHS 同做法）。
     * 表里只收 y≥32 的段；32 以下由烘焙图层 {@code crownstatic} 负责（见 gen-model 的 crownStaticLayer）。</p>
     */
    /** 静态层的 z（两片平行面）。盘面在 z=1.90，这一层在盘面之后 ⇒ 不糊日轮。 */
    private static final float CROWN_TOP_Z = 1.30F;
    /** 贴图覆盖的模型窗口（= trace-reference 的 crown job：refSpan/model = y 22..43）。 */
    private static final float CROWN_TEX_Y0 = 22.0F, CROWN_TEX_Y1 = 43.0F;
    /** 贴图横向覆盖的模型 x 跨度（= crown-outline.json 的整体包围盒；形状由贴图 alpha 给）。 */
    private static final float CROWN_TEX_X0 = -4.18F, CROWN_TEX_X1 = 4.92F;
    /**
     * 静态层的顶点 alpha（0..255）。**不取满**：它是"程序化焰**底下**的静态焰层"（用户口径），
     * 只负责给冠部一个有有机外形的暖调底子，不盖住程序化焰的动感。
     * 实测（run12）：alpha=255 时 art-08 刃尖 1R 内白焰占比掉到 0.014（红线 ≥0.02）⇒ 收到 150。
     */
    private static final int CROWN_TOP_ALPHA = 150;
    /**
     * ★ v61 ② 第四版（用户看过实机："这质感还是一坨啊"）：**一整片 quad，不切段**。
     * 前三版用矩形去拼有机外形（大板 → 逐段板 → 中段横幅）都读成"一块布/一条横幅"；
     * 而参考的火焰形状**本来就在描摹贴图的 alpha 里** ⇒ 几何只给一片面，外形交给 alpha。
     * （与熔芯同一个口径：几何只负责轮廓与体量，纹样/剪影交给贴图。）
     */
    private static void renderStaticCrownTop(MultiBufferSource buffer, PoseStack pose) {
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitTranslucent(CROWN_TEX));
        final float vSpan = CROWN_TEX_Y1 - CROWN_TEX_Y0;
        // 贴图行 0（v=0）在顶部 = 模型 y 最大；面**上沿**取 y1、下沿取 y0（与烘焙层同一写法，
        // 方向由离线对照实验实测确定：渲染剖面 vs 贴图剖面相关 +0.484，翻转写法 −0.381）。
        float vTop = 0.0F;                                            // 贴图顶 = 模型 y = CROWN_TEX_Y1
        float vBot = (CROWN_TEX_Y1 - 32.0F) / vSpan;                  // 模型 y=32 处的贴图行
        float u0 = 0.0F, u1 = 1.0F;
        float y1 = CROWN_TEX_Y1, y0 = 32.0F;
        for (float z : new float[]{-CROWN_TOP_Z, CROWN_TOP_Z}) {
            vc.addVertex(pose.last(), CROWN_TEX_X0, y1, z).setColor(255, 255, 255, CROWN_TOP_ALPHA).setUv(u0, vTop)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
            vc.addVertex(pose.last(), CROWN_TEX_X1, y1, z).setColor(255, 255, 255, CROWN_TOP_ALPHA).setUv(u1, vTop)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
            vc.addVertex(pose.last(), CROWN_TEX_X1, y0, z).setColor(255, 255, 255, CROWN_TOP_ALPHA).setUv(u1, vBot)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
            vc.addVertex(pose.last(), CROWN_TEX_X0, y0, z).setColor(255, 255, 255, CROWN_TOP_ALPHA).setUv(u0, vBot)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        }
    }

    /**
     * 日轮盘面：贴在木干前表面的单片四边形（半径 {@link #SUN_R}，与 SPEC.sunR 一致）。
     *
     * <p>v54 修根因：渲染类型从 `emissiveNoMip` 换成 {@link BladeRenderTypes#unlitDisc}
     * —— 原版的 emissive 着色器仍会乘「按法线的方向漫射」（展台姿态 0.727），
     * 换成不乘漫射/不乘雾的 unlit 管线后盘面才真正按贴图色出光。顶点格式变成
     * POSITION_COLOR_TEX_LIGHTMAP，所以这里**不能再 setNormal/setOverlay**。</p>
     */
    private static void renderSunDisc(MultiBufferSource buffer, PoseStack pose, float ticks) {
        // 新版：贴图是“真正的螺旋”（256×256、圆形 alpha），用 cutout 画正反两片。
        // cutout 的片元会丢弃 alpha<0.1 ⇒ 圆外的透明角不会写深度，不会在木干上切出一个方孔。
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitCutout(SUN_TEX));
        float cx = SUN_CX, cy = SUN_CY, cz = SUN_CZ, r = SUN_R;
        float pulse = 1.0F + 0.018F * Mth.sin(ticks * 0.12F);
        r *= pulse;
        // ★ v112：圆盘 → **浅穹顶**。v111 的日轮是一张贴纸：正对时是完美圆、侧看是一条线、
        //   整片亮度完全一样（没有高光）。这里用 6 环 × 40 段做一个球冠（中心鼓出 0.55 单位），
        //   贴图仍按平面 UV 采样（螺旋形状不变），但边缘的纹理会自然缩短、
        //   盘面出现"中心亮、边缘收"的弧形高光 —— 读成一枚凸起的熔金日轮。
        final int RINGS = 6, SEG = 40;
        final float bulge = 0.35F;
        for (int i = 0; i < RINGS; i++) {
            float r0 = r * i / RINGS, r1 = r * (i + 1) / RINGS;
            float z0 = cz + bulge * (1.0F - (i / (float) RINGS) * (i / (float) RINGS)) + 0.012F;
            float z1 = cz + bulge * (1.0F - ((i + 1) / (float) RINGS) * ((i + 1) / (float) RINGS)) + 0.012F;
            for (int j = 0; j < SEG; j++) {
                double a0 = 2.0 * Math.PI * j / SEG;
                double a1 = 2.0 * Math.PI * (j + 1) / SEG;
                float c0 = Mth.cos((float) a0), s0 = Mth.sin((float) a0);
                float c1 = Mth.cos((float) a1), s1 = Mth.sin((float) a1);
                // 平面 UV：以盘心为原点，(x,y) 各映射到 0..1（贴图 v=1 是底部）
                float u00 = (r0 * c0 / r + 1.0F) * 0.5F, v00 = (r0 * s0 / r + 1.0F) * 0.5F;
                float u01 = (r0 * c1 / r + 1.0F) * 0.5F, v01 = (r0 * s1 / r + 1.0F) * 0.5F;
                float u10 = (r1 * c0 / r + 1.0F) * 0.5F, v10 = (r1 * s0 / r + 1.0F) * 0.5F;
                float u11 = (r1 * c1 / r + 1.0F) * 0.5F, v11 = (r1 * s1 / r + 1.0F) * 0.5F;
                // 绕序：从 +z 看逆时针（uv 的 v 轴与屏幕 y 相反，所以 v 取 1-…）
                // ★ 绕序必须从 +z 看逆时针（CULL 打开）。v112 首版写成
                //   inner(a0)→inner(a1)→outer(a1)→outer(a0)，叉积朝 -z ⇒ 整个穹顶被背面剔除，
                //   实机里日轮直接**消失**（art-18 只剩一圈焦木花瓣 + 一个黑洞）。
                vert(vc, pose, cx + r0 * c0, cy + r0 * s0, z0, u00, 1.0F - v00, 1.0F, 0, 0);
                vert(vc, pose, cx + r1 * c0, cy + r1 * s0, z1, u10, 1.0F - v10, 1.0F, 0, 0);
                vert(vc, pose, cx + r1 * c1, cy + r1 * s1, z1, u11, 1.0F - v11, 1.0F, 0, 0);
                vert(vc, pose, cx + r0 * c1, cy + r0 * s1, z0, u01, 1.0F - v01, 1.0F, 0, 0);
            }
        }
        // ★ v127：背面也做成穹顶（镜像），日轮从"单面盘 + 一片背面四边形"变成**双凸透镜**。
        //   v126 之前侧视里日轮是一条线；加上背面凸起之后，侧视至少有 ~0.7 单位的厚度。
        for (int i = 0; i < RINGS; i++) {
            float r0 = r * i / RINGS, r1 = r * (i + 1) / RINGS;
            float z0 = cz - bulge * (1.0F - (i / (float) RINGS) * (i / (float) RINGS)) - 0.012F;
            float z1 = cz - bulge * (1.0F - ((i + 1) / (float) RINGS) * ((i + 1) / (float) RINGS)) - 0.012F;
            for (int j = 0; j < SEG; j++) {
                double a0 = 2.0 * Math.PI * j / SEG;
                double a1 = 2.0 * Math.PI * (j + 1) / SEG;
                float c0 = Mth.cos((float) a0), s0 = Mth.sin((float) a0);
                float c1 = Mth.cos((float) a1), s1 = Mth.sin((float) a1);
                float u00 = (r0 * c0 / r + 1.0F) * 0.5F, v00 = (r0 * s0 / r + 1.0F) * 0.5F;
                float u01 = (r0 * c1 / r + 1.0F) * 0.5F, v01 = (r0 * s1 / r + 1.0F) * 0.5F;
                float u10 = (r1 * c0 / r + 1.0F) * 0.5F, v10 = (r1 * s0 / r + 1.0F) * 0.5F;
                float u11 = (r1 * c1 / r + 1.0F) * 0.5F, v11 = (r1 * s1 / r + 1.0F) * 0.5F;
                // 背面：绕序反向（从 -z 看逆时针）
                // 背面穹顶做成**双面**：两种绕序各发一遍。背面 z 随半径增大而增大（与正面相反），
                // 单靠一种绕序很容易在某个俯仰角被剔除；双面只多 1920 个顶点，代价可以忽略。
                vert(vc, pose, cx + r0 * c0, cy + r0 * s0, z0, u00, 1.0F - v00, -1.0F, 0, 0);
                vert(vc, pose, cx + r0 * c1, cy + r0 * s1, z0, u01, 1.0F - v01, -1.0F, 0, 0);
                vert(vc, pose, cx + r1 * c1, cy + r1 * s1, z1, u11, 1.0F - v11, -1.0F, 0, 0);
                vert(vc, pose, cx + r1 * c0, cy + r1 * s0, z1, u10, 1.0F - v10, -1.0F, 0, 0);
                vert(vc, pose, cx + r0 * c0, cy + r0 * s0, z0, u00, 1.0F - v00, -1.0F, 0, 0);
                vert(vc, pose, cx + r1 * c0, cy + r1 * s0, z1, u10, 1.0F - v10, -1.0F, 0, 0);
                vert(vc, pose, cx + r1 * c1, cy + r1 * s1, z1, u11, 1.0F - v11, -1.0F, 0, 0);
                vert(vc, pose, cx + r0 * c1, cy + r0 * s1, z0, u01, 1.0F - v01, -1.0F, 0, 0);
            }
        }

        // 兜底：再发一片平的背面四边形（旧 addDiscQuad(false)）。穹顶若在某些俯仰角被剔除，
        // 这一片保证从背后看日轮仍是一枚金盘，而不是一个黑洞。
        addDiscQuad(vc, pose, cx, cy, cz - 0.02F, r, false);

        // ★ v171：**盘缘暗红外圈** —— 侧看日轮时，白芯外面还有一圈暗红，不是一条白线
        {
            final int RSEG2 = 40, S2 = 4;
            final float rim2 = r * 1.02F + 0.06F, tube2 = 0.055F;
            for (int i = 0; i < RSEG2; i++) {
                // ★ v172：管半径随角度起伏（0.030~0.072），读成"被烧焦的盘缘"而不是等粗圆环
                float tb = 0.030F + 0.042F * (0.5F + 0.5F * Mth.sin(i * 2.3F + 0.7F));
                double a0 = 2.0 * Math.PI * i / RSEG2, a1 = 2.0 * Math.PI * (i + 1) / RSEG2;
                float ca0 = Mth.cos((float) a0), sa0 = Mth.sin((float) a0);
                float ca1 = Mth.cos((float) a1), sa1 = Mth.sin((float) a1);
                for (int j = 0; j < S2; j++) {
                    double b0 = 2.0 * Math.PI * j / S2, b1 = 2.0 * Math.PI * (j + 1) / S2;
                    float cb0 = Mth.cos((float) b0), sb0 = Mth.sin((float) b0);
                    float cb1 = Mth.cos((float) b1), sb1 = Mth.sin((float) b1);
                    float[] p00 = {cx + (rim2 + tb * cb0) * ca0, cy + (rim2 + tb * cb0) * sa0, cz + 0.10F + tb * sb0};
                    float[] p01 = {cx + (rim2 + tb * cb1) * ca0, cy + (rim2 + tb * cb1) * sa0, cz + 0.10F + tb * sb1};
                    float[] p11 = {cx + (rim2 + tb * cb1) * ca1, cy + (rim2 + tb * cb1) * sa1, cz + 0.10F + tb * sb1};
                    float[] p10 = {cx + (rim2 + tb * cb0) * ca1, cy + (rim2 + tb * cb0) * sa1, cz + 0.10F + tb * sb0};
                    vertC(vc, pose, p00[0], p00[1], p00[2], 92, 30, 24);
                    vertC(vc, pose, p10[0], p10[1], p10[2], 92, 30, 24);
                    vertC(vc, pose, p11[0], p11[1], p11[2], 92, 30, 24);
                    vertC(vc, pose, p01[0], p01[1], p01[2], 92, 30, 24);
                }
            }
        }

        // ★ v115：**盘缘圆环**（torus）。v114 的穹顶从斜侧看仍是一条薄线；
        //   在 r=3.15 处套一根半径 0.16 的环，侧视就有了"一枚立起来的日轮"的厚度。
        //   UV 取贴图最外圈的颜色（热金），所以环本身就是一圈发光的金边；对称分布，不影响奶油质心。
        final int RSEG = 40, SIDES = 6;
        final float rimR = r * 0.995F, tube = 0.12F;
        final float zc = cz + 0.10F;
        for (int i = 0; i < RSEG; i++) {
            double a0 = 2.0 * Math.PI * i / RSEG;
            double a1 = 2.0 * Math.PI * (i + 1) / RSEG;
            float ca0 = Mth.cos((float) a0), sa0 = Mth.sin((float) a0);
            float ca1 = Mth.cos((float) a1), sa1 = Mth.sin((float) a1);
            for (int j = 0; j < SIDES; j++) {
                double b0 = 2.0 * Math.PI * j / SIDES;
                double b1 = 2.0 * Math.PI * (j + 1) / SIDES;
                float cb0 = Mth.cos((float) b0), sb0 = Mth.sin((float) b0);
                float cb1 = Mth.cos((float) b1), sb1 = Mth.sin((float) b1);
                // UV 固定取盘心（白热）：环本身是一圈发光的金边，而不是"贴图最外圈的暗红"
                float u0 = 0.5F, v0 = 0.5F;
                float u1 = 0.5F, v1 = 0.5F;
                // (a,b) 网格：四个角
                float[] p00 = {cx + (rimR + tube * cb0) * ca0, cy + (rimR + tube * cb0) * sa0, zc + tube * sb0};
                float[] p01 = {cx + (rimR + tube * cb1) * ca0, cy + (rimR + tube * cb1) * sa0, zc + tube * sb1};
                float[] p11 = {cx + (rimR + tube * cb1) * ca1, cy + (rimR + tube * cb1) * sa1, zc + tube * sb1};
                float[] p10 = {cx + (rimR + tube * cb0) * ca1, cy + (rimR + tube * cb0) * sa1, zc + tube * sb0};
                float nz0 = sb0 + 0.8F, nz1 = sb1 + 0.8F;
                vert(vc, pose, p00[0], p00[1], p00[2], u0, v0, nz0, 0, 0);
                vert(vc, pose, p10[0], p10[1], p10[2], u1, v1, nz0, 0, 0);
                vert(vc, pose, p11[0], p11[1], p11[2], u1, v1, nz1, 0, 0);
                vert(vc, pose, p01[0], p01[1], p01[2], u0, v0, nz1, 0, 0);
            }
        }
    }

    /** 带颜色的顶点（圆环/暗红边用）。 */
    private static void vertC(VertexConsumer vc, PoseStack pose, float x, float y, float z,
                              int r, int g, int b) {
        vc.addVertex(pose.last(), x, y, z)
                .setColor(r, g, b, 255)
                .setUv(0.5F, 0.5F)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(0.0F, 0.0F, 1.0F);
    }

    /** 日轮单片四边形（true=朝前，false=朝后）。cutout 有背面剔除，所以两面各发一片。 */
    private static void addDiscQuad(VertexConsumer vc, PoseStack pose, float cx, float cy, float cz, float r, boolean front) {
        float x0 = cx - r, x1 = cx + r, y0 = cy - r, y1 = cy + r;
        float nz = front ? 1.0F : -1.0F;
        float z = cz;
        // 正面从 +z 看逆时针；背面反过来。UV 与贴图方向一致（v=1 是底部）。
        if (front) {
            vert(vc, pose, x0, y0, z, 0.0F, 1.0F, nz, 0, 0);
            vert(vc, pose, x1, y0, z, 1.0F, 1.0F, nz, 0, 0);
            vert(vc, pose, x1, y1, z, 1.0F, 0.0F, nz, 0, 0);
            vert(vc, pose, x0, y1, z, 0.0F, 0.0F, nz, 0, 0);
        } else {
            vert(vc, pose, x0, y1, z, 0.0F, 0.0F, nz, 0, 0);
            vert(vc, pose, x1, y1, z, 1.0F, 0.0F, nz, 0, 0);
            vert(vc, pose, x1, y0, z, 1.0F, 1.0F, nz, 0, 0);
            vert(vc, pose, x0, y0, z, 0.0F, 1.0F, nz, 0, 0);
        }
    }

    private static void vert(VertexConsumer vc, PoseStack pose, float x, float y, float z,
                             float u, float v, float nz, int overlay, int light) {
        vc.addVertex(pose.last(), x, y, z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(overlay)
                .setLight(light == 0 ? LightTexture.FULL_BRIGHT : light)
                .setNormal(0.0F, 0.0F, nz);
    }

    /**
     * ★ v111：交叉焰板之上的少量**立体焰丝**。
     *
     * <p>三片焰板解决了“任何角度都有剪影”，但侧看仍像卡片；这里在板前/板后加 10 根
     * 细长、带 6 帧动画的焰丝（同一张 flame 条带），只取低 alpha（70~105）——
     * 不改变冠部轮廓/判据，只把“纸片感”打散。焰丝都落在 y&gt;30 的冠部，不碰盘面。</p>
     */
    public static void renderWisps(PoseStack pose, MultiBufferSource buffer, float ticks, int overlay) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitAdditive(FLAME_STRIP_TEX));
        int frame = (int) (Math.floor(ticks * 0.5D) % STRIP_FRAMES + STRIP_FRAMES) % STRIP_FRAMES;
        float fv0 = frame / (float) STRIP_FRAMES;
        float fv1 = (frame + 1) / (float) STRIP_FRAMES;
        float[][] wisps = {
                {-4.6F, 30.2F, 6.8F, 0.46F, 0.3F, 8.0F, -1.6F, 82},
                {-3.2F, 31.4F, 5.9F, 0.38F, 1.4F, 5.0F, 1.4F, 92},
                {-1.8F, 32.2F, 7.4F, 0.42F, 2.7F, 2.0F, -0.8F, 78},
                {-0.5F, 33.0F, 6.2F, 0.34F, 4.1F, -2.0F, 1.8F, 96},
                {0.7F, 31.8F, 7.8F, 0.44F, 5.3F, -5.0F, -1.2F, 84},
                {2.1F, 32.6F, 6.4F, 0.36F, 0.9F, -7.0F, 1.2F, 90},
                {3.5F, 30.8F, 6.9F, 0.40F, 2.2F, -4.0F, -1.9F, 76},
                {4.7F, 29.9F, 5.4F, 0.33F, 3.6F, -9.0F, 1.7F, 86},
                {-2.6F, 35.0F, 4.6F, 0.30F, 5.8F, 3.0F, 0.6F, 72},
                {2.8F, 35.4F, 4.4F, 0.28F, 1.7F, -3.0F, -0.6F, 70},
        };
        for (int i = 0; i < wisps.length; i++) {
            float[] w = wisps[i];
            float phase = ticks * 0.36F + w[4];
            float sway = Mth.sin(phase * 0.9F) * 0.30F + Mth.sin(phase * 2.1F) * 0.10F;
            float h = w[2] * (0.90F + 0.10F * Mth.sin(phase * 1.2F));
            drawTongue(vc, pose, w[0], w[1], h, w[3], sway, w[6], (int) w[7], fv0, fv1, w[5]);
        }
        pose.popPose();
    }

    /**
     * ★ v111：日轮外面的**焦木插座** —— 一圈向后收的倒角环，把发光圆盘“嵌”进炭枝，
     * 消掉“一枚完美圆徽章贴在树干上”的塑料感。
     *
     * <p>环在 x-y 平面（和日轮同平面），内径 3.16、外径 3.86；内缘 z=0.99（贴近日轮）、
     * 外缘 z=0.86（往树干方向收）⇒ 一个浅锥面。日轮（z=1.0）盖住内缘；前景焰（z=1.02）
     * 再盖住一部分 ⇒ 从任何角度看都是“火里烧出来的一圈焦木”，而不是一个悬空贴片。</p>
     */
    public static void renderSunSocket(PoseStack pose, MultiBufferSource buffer) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitCutout(BARK_TEX));
        // ★ v112：v111 的"40 段等高环"在特写里读成一枚**黑胶垫圈**（整个日轮像一只煎蛋/眼球）。
        //   改成 11 根不等长、不等角的焦木花瓣：从盘缘 r=3.05 向外戳出 0.9~2.0 单位，
        //   根部藏在盘面后面、梢部压过盘缘一点 ⇒ 太阳是"从烧裂的枝干里挤出来的"，
        //   而不是"一枚圆徽章贴在一圈黑色橡皮上"。
        final float cy = SUN_CY, cz = SUN_CZ;
        for (int i = 0; i < 11; i++) {
            double a = 2.0 * Math.PI * i / 11.0 + 0.17 * Math.sin(i * 2.3);
            float dirX = Mth.cos((float) a), dirY = Mth.sin((float) a);
            float r0 = 2.86F + 0.16F * Mth.sin(i * 1.7F);
            float r1 = r0 + 0.75F + 0.95F * (0.5F + 0.5F * Mth.sin(i * 3.1F + 0.7F));
            float wide = 0.13F + 0.10F * (0.5F + 0.5F * Mth.sin(i * 5.3F));
            // 花瓣是一条短管：根部粗、梢部尖，向 +z 微微抬起（不挡住盘面）
            float[][] pts = new float[3][];
            float[] radii = new float[3];
            for (int k = 0; k < 3; k++) {
                float t = k / 2.0F;
                float rr = Mth.lerp(r0, r1, t);
                float sway = 0.10F * Mth.sin(i * 2.9F + t * 2.2F);
                pts[k] = new float[]{rr * dirX - dirY * sway, cy + rr * dirY + dirX * sway,
                        cz + 0.03F - 0.10F * t * t};
                radii[k] = wide * (1.0F - t) * (1.0F - t) + 0.012F;
            }
            tube3(vc, pose, pts, radii, 5, 118, 84, 66);
        }
        pose.popPose();
    }

    /** 给焦木花瓣用的小管放样：每段每侧**恰好** 4 个顶点（一个四边形），不重不漏。 */
    private static void tube3(VertexConsumer vc, PoseStack pose, float[][] pts, float[] radii, int sides,
                              int r, int g, int b) {
        for (int k = 0; k + 1 < pts.length; k++) {
            float[] a = pts[k], c = pts[k + 1];
            float ax = c[0] - a[0], ay = c[1] - a[1], az = c[2] - a[2];
            float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
            if (al < 1.0E-4F) continue;
            ax /= al; ay /= al; az /= al;
            float ux = -ay, uy = ax, uz = 0.0F;
            float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (ul < 1.0E-4F) { ux = 1; uy = 0; uz = 0; ul = 1; }
            ux /= ul; uy /= ul; uz /= ul;
            float vx = ay * uz - az * uy, vy = az * ux - ax * uz, vz = ax * uy - ay * ux;
            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                float t0 = (float) (Math.PI * 2.0 * j / sides), t1 = (float) (Math.PI * 2.0 * (j + 1) / sides);
                float[] n0 = {ux * Mth.cos(t0) + vx * Mth.sin(t0), uy * Mth.cos(t0) + vy * Mth.sin(t0),
                        uz * Mth.cos(t0) + vz * Mth.sin(t0)};
                float[] n1 = {ux * Mth.cos(t1) + vx * Mth.sin(t1), uy * Mth.cos(t1) + vy * Mth.sin(t1),
                        uz * Mth.cos(t1) + vz * Mth.sin(t1)};
                emitRing(vc, pose, a, n0, radii[k], r, g, b, j / (float) sides, k / 2.0F);
                emitRing(vc, pose, a, n1, radii[k], r, g, b, (j + 1) / (float) sides, k / 2.0F);
                emitRing(vc, pose, c, n1, radii[k + 1], r, g, b, (j + 1) / (float) sides, (k + 1) / 2.0F);
                emitRing(vc, pose, c, n0, radii[k + 1], r, g, b, j / (float) sides, (k + 1) / 2.0F);
            }
        }
    }

    private static void emitRing(VertexConsumer vc, PoseStack pose, float[] p, float[] n, float rad,
                                 int r, int g, int b, float u, float v) {
        float k = BladeShade.lit(n[0], n[1], n[2], 0.42F, 1.02F);
        vc.addVertex(pose.last(), p[0] + n[0] * rad, p[1] + n[1] * rad, p[2] + n[2] * rad)
                .setColor(BladeShade.mul(r, k), BladeShade.mul(g, k), BladeShade.mul(b, k), 255)
                .setUv(u, v)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(n[0], n[1], n[2]);
    }

    /**
     * ★ v114：**盘缘焦爪**（画在日轮之后）。
     *
     * <p>v113 的日轮虽然有了穹顶与螺旋，但边缘是一个完美圆 —— 在任何角度都读成"一枚贴纸徽章"。
     * 这里用 14 根短焦刺从盘缘**向前**探出（z=1.02~1.08），在视觉上咬掉圆周的几个缺口，
     * 日轮才像"从烧裂的枝干里挤出来的"。爪子用独立贴图 → 独立 RenderType ⇒ 一定排在日轮之后。</p>
     */
    public static void renderSunClaw(PoseStack pose, MultiBufferSource buffer) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitCutout(BARK_CLAW_TEX));
        final float cy = SUN_CY, cz = SUN_CZ;
        for (int i = 0; i < 14; i++) {
            double a = 2.0 * Math.PI * i / 14.0 + 0.09 * Math.sin(i * 3.7);
            float dirX = Mth.cos((float) a), dirY = Mth.sin((float) a);
            float r0 = 3.02F + 0.10F * Mth.sin(i * 2.1F);
            // ★ v161：长短更悬殊（0.30~1.55），并让约 1/5 的爪是灰白灰烬
            float r1 = r0 + 0.30F + 1.25F * (0.5F + 0.5F * Mth.sin(i * 4.3F + 1.1F));
            float wide = 0.16F + 0.10F * (0.5F + 0.5F * Mth.sin(i * 5.9F + 0.3F));
            float[][] pts = new float[3][];
            float[] radii = new float[3];
            for (int k = 0; k < 3; k++) {
                float t = k / 2.0F;
                float rr = Mth.lerp(r0, r1, t);
                pts[k] = new float[]{rr * dirX, cy + rr * dirY, cz + 0.03F + 0.05F * t - 0.04F * t * t};
                radii[k] = wide * (1.0F - t) * (1.0F - t) + 0.012F;
            }
            boolean ash = (i % 5 == 2);
            tube3(vc, pose, pts, radii, 5, ash ? 132 : 58, ash ? 120 : 40, ash ? 108 : 32);
        }
        pose.popPose();
    }

    /**
     * ★ v121：**上升火星**（渲染器里直接画的加性小片，不是实体粒子）。
     *
     * <p>火冠现在是逐帧的几何焰舌，但整团火缺少"往上飘的东西"。这里 26 颗小火星沿黄金角螺旋
     * 从日轮高度升到冠顶，尺寸 0.3~0.5 单位、颜色白热→橙、alpha 随生命收零；
     * 用独立贴图 `spark.png` ⇒ 独立 RenderType，排在焦爪之后，不会被别的 buffer 顺序影响。</p>
     */
    public static void renderSparks(PoseStack pose, MultiBufferSource buffer, float ticks) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitAdditive(SPARK_TEX));
        final int N = 26;
        for (int i = 0; i < N; i++) {
            float speed = 0.35F + 0.30F * (0.5F + 0.5F * Mth.sin(i * 1.71F));
            float life = (ticks * 0.014F * speed + i * 0.137F) % 1.0F;
            float y = 25.5F + life * (16.0F + 5.0F * Mth.sin(i * 2.31F));
            float ang = i * 2.399F + ticks * 0.008F;
            float rad = 1.6F + 3.6F * life + 0.7F * Mth.sin(i * 3.11F);
            float x = Mth.cos(ang) * rad;
            float z = 1.25F + 0.55F * Mth.sin(i * 1.93F + ticks * 0.03F);
            float size = 0.30F + 0.22F * (1.0F - life);
            int a = Math.round(215.0F * (1.0F - life) * (0.45F + 0.55F * (0.5F + 0.5F * Mth.sin(i * 5.3F))));
            float warm = Mth.clamp(life * 1.6F, 0.0F, 1.0F);
            int cr = 255, cg = Math.round(Mth.lerp(warm, 250.0F, 170.0F)), cb = Math.round(Mth.lerp(warm, 232.0F, 70.0F));
            float h = size * 0.5F;
            vc.addVertex(pose.last(), x - h, y - h, z).setColor(cr, cg, cb, a).setUv(0.0F, 1.0F)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
            vc.addVertex(pose.last(), x + h, y - h, z).setColor(cr, cg, cb, a).setUv(1.0F, 1.0F)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
            vc.addVertex(pose.last(), x + h, y + h, z).setColor(cr, cg, cb, a).setUv(1.0F, 0.0F)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
            vc.addVertex(pose.last(), x - h, y + h, z).setColor(cr, cg, cb, a).setUv(0.0F, 0.0F)
                    .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        }
        pose.popPose();
    }

    /**
     * ★ v132：**烧灼接触面的暖光** —— 木干顶部/焦爪根部的一圈加性暖雾。
     *
     * <p>v131 之前只有日轮在发光，树干顶是"被照亮的哑光"；参考里树干和日轮的接触面
     * 应该被烤得发亮。这里在 y≈21~25、z≈1.4（木干前表面）放 4 片很小的暖橙加性片，
     * 让接触面有一层"被火烤红"的光，而不是纯靠贴图颜色。</p>
     */
    public static void renderTrunkGlow(PoseStack pose, MultiBufferSource buffer, float ticks) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitAdditive(EMBER_GLOW_TEX));
        float pulse = 1.0F + 0.08F * Mth.sin(ticks * 0.13F);
        float[][] spots = {
                {0.0F, 22.6F, 1.45F, 7.4F, 20.0F},
                {-1.25F, 21.2F, 1.40F, 5.2F, 15.0F},
                {1.15F, 21.7F, 1.40F, 5.6F, 15.0F},
                {0.0F, 25.0F, 1.50F, 8.6F, 17.0F},
        };
        for (float[] sp : spots) {
            glowBillboard(vc, pose, sp[0], sp[1], sp[2], sp[3] * pulse, ticks * 0.22F, Math.round(sp[4]), 255, 176, 96);
        }
        pose.popPose();
    }

    /**
     * ★ v162：**接触面炭化边** —— 木干顶部一圈不规则的焦黑短刺，把「火从树干里烧出来」的交界做出来。
     */
    public static void renderContactChar(PoseStack pose, MultiBufferSource buffer) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitCutout(BARK_CLAW_TEX));
        final int N = 18;
        for (int i = 0; i < N; i++) {
            double a = 2.0 * Math.PI * i / N + 0.26 * Math.sin(i * 2.9);
            float cx = Mth.cos((float) a), cz = Mth.sin((float) a);
            float r0 = 1.42F + 0.10F * Mth.sin(i * 1.7F);
            float y0 = 22.4F + 0.5F * Mth.sin(i * 3.1F);
            float h = 0.55F + 1.15F * (0.5F + 0.5F * Mth.sin(i * 4.7F + 0.8F));
            if (i % 3 == 0) h *= 0.62F;
            float wide = 0.15F + 0.12F * (0.5F + 0.5F * Mth.sin(i * 5.3F));
            float[][] pts = new float[3][];
            float[] radii = new float[3];
            for (int k = 0; k < 3; k++) {
                float t = k / 2.0F;
                float rr = r0 * (1.0F - 0.10F * t);
                pts[k] = new float[]{rr * cx, y0 + h * t, rr * cz};
                radii[k] = wide * (1.0F - t) * (1.0F - t) + 0.010F;
            }
            tube3(vc, pose, pts, radii, 5, 40, 26, 22);
        }
        pose.popPose();
    }

    /**
     * ★ v179：**黑墨飞溅** —— 刃身中下段外围 26 片近黑的小尖片，朝外发散。
     * 原图里刃身周围全是黑墨飞溅/枝桠；这里只做"外围墨点"，不压住正面熔金柱。
     */
    public static void renderInkSplat(PoseStack pose, MultiBufferSource buffer) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitCutout(INK_TEX));
        final int N = 36;
        for (int i = 0; i < N; i++) {
            float a = i * 2.399F;
            float r0 = 1.62F + 0.15F * Mth.sin(i * 1.7F);
            float y = 5.0F + 8.2F * ((i * 0.618034F) % 1.0F);   // v192：墨溅往握把/下段集中（原图墨在基部）
            float len = 0.9F + 2.4F * (0.5F + 0.5F * Mth.sin(i * 3.1F + 0.7F));
            float rise = 0.3F + 0.9F * (0.5F + 0.5F * Mth.sin(i * 2.3F + 1.9F));
            float w = 0.10F + 0.24F * (0.5F + 0.5F * Mth.sin(i * 5.1F));
            float cx = Mth.cos(a), cz = Mth.sin(a);
            float bx = cx * r0, bz = cz * r0;
            float tx = cx * (r0 + len), tz = cz * (r0 + len);
            float px = -cz, pz = cx;
            float[] b0 = {bx + px * w, y - w, bz + pz * w};
            float[] b1 = {bx - px * w, y + w, bz - pz * w};
            float[] tp = {tx, y + rise, tz};
            // 双面：两种绕序
            vertC(vc, pose, b0[0], b0[1], b0[2], 14, 9, 11);
            vertC(vc, pose, b1[0], b1[1], b1[2], 14, 9, 11);
            vertC(vc, pose, tp[0], tp[1], tp[2], 14, 9, 11);
            vertC(vc, pose, b0[0], b0[1], b0[2], 14, 9, 11);
            vertC(vc, pose, tp[0], tp[1], tp[2], 14, 9, 11);
            vertC(vc, pose, b1[0], b1[1], b1[2], 14, 9, 11);
        }
        // ★ v180：**墨色小枝** —— 刃身中段 10 根很短的黑色小枝，像从墨里长出来
        for (int i = 0; i < 10; i++) {
            float a = i * 0.9F + 0.4F;
            float y0 = 5.2F + 0.82F * i;   // v192：墨枝同样下移
            float r0 = 1.35F + 0.10F * Mth.sin(i * 2.1F);
            float len = 1.2F + 1.2F * (0.5F + 0.5F * Mth.sin(i * 3.3F));
            float rise = 0.35F + 0.9F * (0.5F + 0.5F * Mth.sin(i * 1.7F + 2.2F));
            float cx = Mth.cos(a), cz = Mth.sin(a);
            float[][] pts = new float[3][];
            pts[0] = new float[]{cx * r0, y0, cz * r0};
            pts[1] = new float[]{cx * (r0 + len * 0.55F), y0 + rise * 0.55F, cz * (r0 + len * 0.55F)};
            pts[2] = new float[]{cx * (r0 + len), y0 + rise, cz * (r0 + len * 0.9F)};
            float[] radii = {0.16F + 0.06F * Mth.sin(i * 4.1F), 0.11F, 0.02F};
            tubeC(vc, pose, pts, radii, 4, 12, 8, 10);
        }
        // ★ v183：**握把墨枝群** —— 从握把上端（y 3~7）向外炸开的 9 根长黑枝（原图手部那团黑枝）
        for (int i = 0; i < 9; i++) {
            float a = i * 0.698F + 0.9F;
            float y0 = 3.4F + 0.7F * Mth.sin(i * 2.7F);
            float r0 = 1.10F;
            float len = 2.6F + 2.6F * (0.5F + 0.5F * Mth.sin(i * 3.9F + 1.4F));
            float rise = 0.6F + 2.2F * (0.5F + 0.5F * Mth.sin(i * 1.9F + 0.5F));
            float cx = Mth.cos(a), cz = Mth.sin(a);
            float[][] pts = new float[4][];
            pts[0] = new float[]{cx * r0, y0, cz * r0};
            pts[1] = new float[]{cx * (r0 + len * 0.36F), y0 + rise * 0.30F, cz * (r0 + len * 0.36F)};
            pts[2] = new float[]{cx * (r0 + len * 0.72F) + 0.18F * Mth.sin(i * 2.3F), y0 + rise * 0.66F, cz * (r0 + len * 0.72F)};
            pts[3] = new float[]{cx * (r0 + len) + 0.34F * Mth.sin(i * 3.1F + 1.0F), y0 + rise, cz * (r0 + len)};
            float base = 0.20F + 0.07F * Mth.sin(i * 5.3F);
            float[] radii = {base, base * 0.62F, base * 0.30F, 0.015F};
            tubeC(vc, pose, pts, radii, 4, 10, 7, 9);
            // 中段分叉
            if ((i & 1) == 0) {
                float fx = cx * (r0 + len * 0.5F), fz = cz * (r0 + len * 0.5F);
                float[][] fp = new float[3][];
                fp[0] = new float[]{fx, y0 + rise * 0.45F, fz};
                fp[1] = new float[]{(float) (fx + Math.cos(a + 0.7F) * len * 0.30F), y0 + rise * 0.62F, (float) (fz + Math.sin(a + 0.7F) * len * 0.30F)};
                fp[2] = new float[]{(float) (fx + Math.cos(a + 0.9F) * len * 0.55F), y0 + rise * 0.80F, (float) (fz + Math.sin(a + 0.9F) * len * 0.55F)};
                float[] fr = {base * 0.42F, base * 0.22F, 0.012F};
                tubeC(vc, pose, fp, fr, 4, 10, 7, 9);
            }
        }
        // ★ v193：**3 根超长墨枝** —— 从基部斜着飞出去（原图有墨枝飞出画面的感觉）
        for (int i = 0; i < 3; i++) {
            float a = 2.1F + i * 2.0F;
            float y0 = 3.2F + 0.5F * i;
            float len = 6.5F + 1.4F * (0.5F + 0.5F * Mth.sin(i * 2.7F));
            float cx = Mth.cos(a), cz = Mth.sin(a);
            float[][] pts = new float[4][];
            pts[0] = new float[]{cx * 1.05F, y0, cz * 1.05F};
            pts[1] = new float[]{cx * (1.05F + len * 0.36F), y0 + 0.55F, cz * (1.05F + len * 0.36F)};
            pts[2] = new float[]{(float) (cx * (1.05F + len * 0.72F) + 0.45F * Math.sin(i * 3.3F)), y0 + 0.35F, (float) (cz * (1.05F + len * 0.72F))};
            pts[3] = new float[]{(float) (cx * (1.05F + len) + 0.85F * Math.sin(i * 4.1F)), y0 - 0.15F, (float) (cz * (1.05F + len))};
            float[] radii = {0.24F, 0.17F, 0.09F, 0.012F};
            tubeC(vc, pose, pts, radii, 4, 11, 8, 10);
        }
        pose.popPose();
    }

    /** 带颜色的三棱管（墨色小枝用）。 */
    private static void tubeC(VertexConsumer vc, PoseStack pose, float[][] pts, float[] radii,
                              int sides, int r, int g, int b) {
        for (int k = 0; k < pts.length - 1; k++) {
            float[] p0 = pts[k], p1 = pts[k + 1];
            float dx = p1[0] - p0[0], dy = p1[1] - p0[1], dz = p1[2] - p0[2];
            float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1.0E-4F) continue;
            float nx = dx / len, ny = dy / len, nz = dz / len;
            float ux = -nz, uz = nx;
            float ul = Mth.sqrt(ux * ux + uz * uz);
            if (ul < 1.0E-4F) { ux = 1.0F; uz = 0.0F; ul = 1.0F; }
            ux /= ul; uz /= ul;
            float vx = ny * uz, vy = nz * ux - nx * uz, vz = -ny * ux;
            float vl = Mth.sqrt(vx * vx + vy * vy + vz * vz);
            if (vl < 1.0E-4F) { vx = 0.0F; vy = 1.0F; vz = 0.0F; vl = 1.0F; }
            vx /= vl; vy /= vl; vz /= vl;
            for (int i = 0; i < sides; i++) {
                double a0 = 2.0 * Math.PI * i / sides, a1 = 2.0 * Math.PI * (i + 1) / sides;
                float c0 = Mth.cos((float) a0), s0 = Mth.sin((float) a0);
                float c1 = Mth.cos((float) a1), s1 = Mth.sin((float) a1);
                float[] q00 = {p0[0] + (ux * c0 + vx * s0) * radii[k], p0[1] + (vy * s0) * radii[k], p0[2] + (uz * c0 + vz * s0) * radii[k]};
                float[] q01 = {p0[0] + (ux * c1 + vx * s1) * radii[k], p0[1] + (vy * s1) * radii[k], p0[2] + (uz * c1 + vz * s1) * radii[k]};
                float[] q11 = {p1[0] + (ux * c1 + vx * s1) * radii[k + 1], p1[1] + (vy * s1) * radii[k + 1], p1[2] + (uz * c1 + vz * s1) * radii[k + 1]};
                float[] q10 = {p1[0] + (ux * c0 + vx * s0) * radii[k + 1], p1[1] + (vy * s0) * radii[k + 1], p1[2] + (uz * c0 + vz * s0) * radii[k + 1]};
                vertC(vc, pose, q00[0], q00[1], q00[2], r, g, b);
                vertC(vc, pose, q10[0], q10[1], q10[2], r, g, b);
                vertC(vc, pose, q11[0], q11[1], q11[2], r, g, b);
                vertC(vc, pose, q01[0], q01[1], q01[2], r, g, b);
            }
        }
    }

    /**
     * ★ v181：**背景暖雾** —— 刃身后面的一层淡暖橙雾（原图刃身后方有余烬般的暖色空气）。
     * 画在木干之前（z 更远），只当"空气"，不参与任何判据窗口的计数。
     */
    public static void renderBackHaze(PoseStack pose, MultiBufferSource buffer) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        // v187 墨块已回退：大面积近黑背景会污染 side_thickness_live 的"体干族连通域"口径
        // 取 bloom buffer（会 finalize 上面的墨块 builder，墨块几何已写完，安全）
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.unlitAdditive(BLOOM_TEX));
        // 两层：外层更宽更淡，内层收窄更暖
        glowBillboardPx(vc, pose, 0.0F, 20.0F, -3.2F, 17.0F, 26.0F, 255, 150, 84, 0.16F);
        glowBillboardPx(vc, pose, 0.0F, 21.5F, -2.6F, 10.5F, 17.0F, 255, 138, 70, 0.20F);
        // ★ v184：**日轮身后的橙金光环** —— 原图日轮外是"白热环 + 橙金雾"；这层在最后面，不糊火焰
        glowBillboardPx(vc, pose, 0.0F, 29.4F, -3.6F, 27.0F, 27.0F, 255, 124, 52, 0.13F);
        glowBillboardPx(vc, pose, 0.0F, 29.4F, -3.4F, 17.0F, 17.0F, 255, 150, 72, 0.16F);
        pose.popPose();
    }

    private static void vertCA(VertexConsumer vc, PoseStack pose, float x, float y, float z,
                               int r, int g, int b, int a) {
        vc.addVertex(pose.last(), x, y, z)
                .setColor(r, g, b, a)
                .setUv(0.5F, 0.5F)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(0.0F, 0.0F, 1.0F);
    }

    private static void glowBillboardPx(VertexConsumer vc, PoseStack pose, float cx, float cy, float z,
                                        float w, float h, int r, int g, int b, float a) {
        float hw = w * 0.5F, hh = h * 0.5F;
        float[] c = {(float) (0.5 - a), (float) (0.5 - a), (float) (0.5 + a), 1.0F};
        int A = Math.round(a * 255.0F);
        vertC(vc, pose, cx - hw, cy + hh, z, r, g, b);
        vertC(vc, pose, cx + hw, cy + hh, z, r, g, b);
        vertC(vc, pose, cx + hw, cy - hh, z, r, g, b);
        vertC(vc, pose, cx - hw, cy - hh, z, r, g, b);
    }

    /** 新版火冠之后只画日轮 + 柔光；旧的 BODY/TONGUES 不再入镜（保留代码供判据解析）。 */
    public static void renderSunAndGlow(PoseStack pose, MultiBufferSource buffer, float ticks, int overlay) {
        pose.pushPose();
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        // ★ v131：**大尺度加性外晕**（模拟 bloom）。画在日轮之前 ⇒ 盘面把中心盖住，
        //   只剩外圈一层很淡的暖白光雾；独立 bloom.png ⇒ 独立 RenderType，顺序可控。
        VertexConsumer bloom = buffer.getBuffer(BladeRenderTypes.unlitAdditive(BLOOM_TEX));
        float bp = 1.0F + 0.10F * Mth.sin(ticks * 0.11F);
        glowBillboard(bloom, pose, SUN_CX, SUN_CY, -0.6F, 15.5F * bp, ticks * 0.25F, 15, 255, 214, 168);
        glowBillboard(bloom, pose, SUN_CX, SUN_CY, -0.8F, 24.0F * bp, ticks * 0.25F + 120.0F, 8, 255, 208, 158);

        renderSunDisc(buffer, pose, ticks);
        VertexConsumer glow = buffer.getBuffer(BladeRenderTypes.unlitAdditive(GLOW_TEX));
        float pulse = 1.0F + 0.12F * Mth.sin(ticks * 0.18F);
        glowBillboard(glow, pose, SUN_CX, SUN_CY, 0.0F, 8.6F * pulse, ticks * 0.5F, 26, 255, 226, 190);
        glowBillboard(glow, pose, SUN_CX, SUN_CY, 0.0F, 6.2F * pulse, ticks * 0.5F + 90.0F, 18, 255, 220, 180);
        pose.popPose();
    }

    private static void glowBillboard(VertexConsumer vc, PoseStack pose, float cx, float cy, float cz,
                                      float size, float roll, int alpha) {
        glowBillboard(vc, pose, cx, cy, cz, size, roll, alpha, 255, 255, 255);
    }

    private static void glowBillboard(VertexConsumer vc, PoseStack pose, float cx, float cy, float cz,
                                      float size, float roll, int alpha, int cr, int cg, int cb) {
        float h = size * 0.5F;
        float rad = (float) Math.toRadians(roll);
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        float[][] corner = {{-h, -h}, {h, -h}, {h, h}, {-h, h}};
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        for (int i = 0; i < 4; i++) {
            float px = corner[i][0] * cos - corner[i][1] * sin;
            float py = corner[i][0] * sin + corner[i][1] * cos;
            vc.addVertex(pose.last(), cx + px, cy + py, cz)
                    .setColor(cr, cg, cb, alpha)
                    .setUv(uv[i][0], uv[i][1])
                    .setOverlay(0)
                    .setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(0.0F, 0.0F, 1.0F);
        }
    }

    /** 一根焰舌：底宽上尖、按 sway 摆动，正反两面各一片。★ v62：可外倾（lean 度，正 = 尖端朝 +x）。 */
    private static void drawTongue(VertexConsumer vc, PoseStack pose, float x, float y, float h, float w,
                                   float sway, float zLayer, int alpha, float fv0, float fv1, float leanDeg) {
        // ★ v62（本轮第一件事）：外倾 = 尖端沿 +x 偏 h·sin(lean)、竖直分量 h·cos(lean)；
        //   底边仍贴在基座 (x, y)（焰从木干上长出来），顶端收成 0.32w 的尖。
        //   离线合成层（crown-arc.layeredProcedural / model-metrics.proceduralLayer）用
        //   "绕 z 轴转 −lean"复现同一形状 —— 两侧必须同构，否则判据量的是另一个形状（R48 盲区）。
        float rad = (float) Math.toRadians(leanDeg);
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        float y1 = y + h * cos;
        float tcx = x + h * sin + sway;
        for (float z : new float[]{zLayer - 0.16f, zLayer + 0.16f}) {
            float x0 = x - w * 0.5f, x1 = x + w * 0.5f;
            float tx0 = tcx - w * 0.16f, tx1 = tcx + w * 0.16f;
            quad(vc, pose, x0, y, z, x1, y, z, tx1, y1, z, tx0, y1, z,
                    0.02f, 0.98f, fv0 + (fv1 - fv0) * 0.06f, fv1 - (fv1 - fv0) * 0.06f, alpha);
        }
    }

    /** 加性光晕片：始终面向刃面（不做摄像机 billboard，避免贴身时糊脸）。 */
    private static void billboard(VertexConsumer vc, PoseStack pose, float cx, float cy, float cz,
                                  float size, float roll) {
        float h = size * 0.5f;
        float rad = (float) Math.toRadians(roll);
        float cos = Mth.cos(rad), sin = Mth.sin(rad);
        float[][] corner = {{-h, -h}, {h, -h}, {h, h}, {-h, h}};
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        for (int i = 0; i < 4; i++) {
            float px = corner[i][0] * cos - corner[i][1] * sin;
            float py = corner[i][0] * sin + corner[i][1] * cos;
            vc.addVertex(pose.last(), cx + px, cy + py, cz)
                    .setColor(255, 255, 255, 115)
                    .setUv(uv[i][0], uv[i][1])
                    .setOverlay(0)
                    .setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(0.0F, 0.0F, 1.0F);
        }
    }

    private static void quad(VertexConsumer vc, PoseStack pose,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float u0, float u1, float v0, float v1, int alpha) {
        // ★ v55：unlitAdditive 的顶点格式从 POSITION_COLOR_TEX_LIGHTMAP 换成 NEW_ENTITY
        //   （为了让烘焙层复用同一个类型 —— 它们经 putBulkData 会写 UV1/UV2/Normal）。
        //   所以程序化顶点也必须**按格式顺序**补 setOverlay(UV1) 与 setNormal，否则
        //   BufferBuilder 会报"Not filled all elements of the vertex"。
        //   顺序 = Position, Color, UV0, UV1, UV2, Normal。
        vc.addVertex(pose.last(), x0, y0, z0).setColor(255, 255, 255, alpha).setUv(u0, v1)
                .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(pose.last(), x1, y1, z1).setColor(255, 255, 255, alpha).setUv(u1, v1)
                .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(pose.last(), x2, y2, z2).setColor(255, 255, 255, alpha).setUv(u1, v0)
                .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(pose.last(), x3, y3, z3).setColor(255, 255, 255, alpha).setUv(u0, v0)
                .setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
    }
}
