package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 武器的 7 个渲染图层。每个图层一个模型 JSON + 一种渲染方式：
 * 实体受光（炭黑死木/黑墨枝纹）或自发光（熔芯/金焰/日轮/白焰/品红脉络）。
 *
 * <p>分层是这把武器的还原关键：MC 一件物品只有一条渲染路径，但参考图里
 * 「黑木是实体、红刃是半透明发光、白焰是更亮的加性光、日轮是自发光圆盘」——
 * 只有拆层分别用不同 RenderType + 不同 lightmap 才画得出来。</p>
 */
public enum BladeLayer {
    /** 炭黑死木：木干、握把、残枝、根须 —— 吃世界光照。 */
    TRUNK("trunk", "trunk", Mode.CUTOUT, false, 0.0),
    /** 赤红熔芯：半透明自发光刃身，从刃根深赤烧到刃尖白热。 */
    // ★ v52-4 根因链：熔芯原为 TRANSLUCENT（半透明 ⇒ **不写深度**），
    //   而树干/炭木茬（CUTOUT，先画且写深度）在刃面位置留下了更近的深度 ⇒ 熔芯被深度测试挡掉，
    //   实机里读成"暗酒红 + 黑斑"。实机隔离开关铁证：`-Dwanyeyouri.artSkipLayer=trunk` 时刃面立刻变亮橙红。
    //   参考 crop-07 的刃身本来就是**不透明实体赤红块**，所以改回 CUTOUT（写深度、挡住背后的黑木）。
    CORE("core", "core", Mode.CUTOUT, true, 0.0),
    /** 黑墨枝纹：压在刃面上的枯枝剪影 —— 实体黑，吃光照。 */
    INK("ink", "ink", Mode.CUTOUT, false, 0.02),
    /**
     * v61 ②：**冠部静态描摹焰层** —— crop-05 描摹贴图铺在程序化焰之下（几何只给前/后两片 x-y 面 +
     * 一片 z-y 面，外形/暖调/分层全部来自参考原图）。TRANSLUCENT 而不是 ADDITIVE：加性会把参考的
     * 暖调层次再叠成一片白（v60 特写里的"星芒"就是这么来的）。
     */
    CROWN_STATIC("crownstatic", "traced_crown", Mode.TRANSLUCENT, true, -0.01),
    /** 金焰体：日轮周围那团金色大火（加性，和焰舌叠出过曝感）。 */
    GOLD_FLAME("goldflame", "gold", Mode.ADDITIVE, true, 0.0),
    /** 日轮：螺旋日纹圆盘，本体 cutout 保持形可读，辉光由 BladeFlameEffect 叠。 */
    // v52-1：日轮是**发光体**，不能用 CUTOUT —— MC 的 cutout 着色器会乘面朝向漫射
    // （南北面 ×0.8），#F55E2C × 0.8 ≈ 暗橙褐，实机 art-07 里就是"一块暗褐色饼"。
    // 换成 TRANSLUCENT（entityTranslucentEmissive，自发光着色器不做明暗调制）才是参考里的亮金橙。
    // v52 三种模式都试过并各自失败：
    //   CUTOUT      → 被面朝向漫射压暗（×0.8 → 暗橙褐）；
    //   ADDITIVE    → 叠进白焰里烧成纯白，盘面直接消失；
    //   TRANSLUCENT → 之前看是"灰化"，但那是 uv 2 倍采样串到图集邻居造成的假象（v52 已修 uv）。
    // 参考 crop-06 的日轮是**比周围白焰更饱和的实体盘** ⇒ 用 TRANSLUCENT（自发光不做明暗调制）
    // 且渲染顺序排在程序化火焰之后 ⇒ 它覆盖白焰而不是叠白。
    SUN("sun", "sun", Mode.TRANSLUCENT, true, 0.03),
    /** 白焰冠：静态焰舌（动态焰舌由 BladeFlameEffect 每帧现算）。 */
    FLAME("flame", "flame", Mode.ADDITIVE, true, -0.02),
    /** 品红脉络 + 白蕾点：黑枝边缘的辉光与枝尖小白花。 */
    VEIN("vein", "vein", Mode.ADDITIVE, true, 0.01);

    /** 渲染模式：实体受光 / 半透明自发光 / 加性辉光（会互相叠亮）。 */
    public enum Mode { CUTOUT, TRANSLUCENT, ADDITIVE }

    private final String path;
    private final String textureName;
    private final Mode mode;
    private final boolean emissive;
    private final double zBias;

    BladeLayer(String path, String textureName, Mode mode, boolean emissive, double zBias) {
        this.path = path;
        this.textureName = textureName;
        this.mode = mode;
        this.emissive = emissive;
        this.zBias = zBias;
    }

    public Mode mode() {
        return this.mode;
    }

    public String path() {
        return this.path;
    }

    /** 贴图文件名（金焰层的模型叫 goldflame、贴图叫 gold）。 */
    public String textureName() {
        return this.textureName;
    }

    /** 自发光层用 full-bright lightmap 画，夜里也在烧。 */
    public boolean emissive() {
        return this.emissive;
    }

    /** 层与层之间的微小平移，避免同面深度打架（z-fighting）。 */
    public double zBias() {
        return this.zBias;
    }

    /** 传给 RenderType 的必须是完整贴图路径（textures/… .png）；少了前缀就会绑到缺失贴图，整层变黑。 */
    public ResourceLocation texture() {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID,
                "textures/item/blade/" + this.textureName + ".png");
    }

    public ResourceLocation modelId() {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "item/blade/" + this.path);
    }

    /**
     * v55：这一层是否走 **unlit** 渲染类型（去方向漫射、去雾；光照图保留 ⇒ 非自发光层仍吃世界光）。
     *
     * <p>开关 `-Dwanyeyouri.artBakedUnlit`：
     * <b>all</b>（缺省，全部烘焙层）/ <b>none</b>（回退到 v54 的旧类型，供 A/B 隔离测"只回退渲染类型"）/
     * 逗号分隔的层名（分步实机验证，例如先只 `goldflame` 一层）。</p>
     */
    private static final String UNLIT_SETTING = System.getProperty("wanyeyouri.artBakedUnlit", "all");

    public boolean unlit() {
        if (UNLIT_SETTING.equalsIgnoreCase("all")) {
            return true;
        }
        if (UNLIT_SETTING.equalsIgnoreCase("none")) {
            return false;
        }
        for (String s : UNLIT_SETTING.split(",")) {
            if (s.trim().equals(this.path)) {
                return true;
            }
        }
        return false;
    }

    /** 每层的动态表现：焰层轻轻摇曳、日轮缓慢自转、熔芯呼吸。 */
    public void applyAnimation(com.mojang.blaze3d.vertex.PoseStack pose, float ticks, float phase) {        float t = ticks + phase;
        switch (this) {
            case FLAME -> {
                pose.translate(0.0F, Mth.sin(t * 0.08F) * 0.18F, 0.0F);
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(Mth.sin(t * 0.05F) * 5.0F));
                float s = 1.0F + Mth.sin(t * 0.22F) * 0.018F;
                pose.scale(s, 1.0F + Mth.sin(t * 0.17F) * 0.03F, s);
            }
            case GOLD_FLAME -> {
                pose.translate(0.0F, Mth.sin(t * 0.07F + 1.1F) * 0.14F, 0.0F);
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(Mth.sin(t * 0.04F + 0.6F) * 4.0F));
                float s = 1.0F + Mth.sin(t * 0.19F + 0.8F) * 0.022F;
                pose.scale(s, 1.0F + Mth.sin(t * 0.15F) * 0.028F, s);
            }
            // ★ v53 起 SUN 层**不再做 Y 旋转**（这个 case 也不再入镜 —— 见下）。
            //   事实核对：`BladeItemRenderer.renderByItem` 里 `if (layer == BladeLayer.SUN) continue;`
            //   ⇒ 实机从来只画程序化日轮（`BladeFlameEffect.renderSunDisc`），静态 sun 盒只服务
            //   比例断言（quadBox）与"兜底"。既然静态盘不会入镜，±4.5° 摆动也就没有意义；
            //   同时把 `SUN_CZ` 提到 1.90（贴近盘面真实 z），让"盘面前方"这个几何口径保持正确。
            //   遗留问题（下一轮）：程序化盘在展台/第三人称路径下实测被乘 ≈0.735（掉落武器是满亮），
            //   怀疑与 display context 的光照/漫射乘子有关，见 docs/evidence-log §11.6。
            case SUN -> {
            }
            case CORE -> {
                float s = 1.0F + Mth.sin(t * 0.11F) * 0.012F;
                pose.scale(s, 1.0F, s);
            }
            case VEIN -> {
                float s = 1.0F + Mth.sin(t * 0.25F + 2.0F) * 0.03F;
                pose.scale(s, s, s);
            }
            default -> {
            }
        }
    }
}
