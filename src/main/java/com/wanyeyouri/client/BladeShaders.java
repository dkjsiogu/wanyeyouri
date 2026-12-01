package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * v55：本模组的 **unlit 实体着色器**（在 {@link WanYeClient} 里经 {@link RegisterShadersEvent} 注册）。
 *
 * <p>为什么必须自建着色器，而不是像 v54 那样复用原版 `text_see_through`：
 * <ul>
 *   <li><b>顶点格式</b>：烘焙层走 `renderModelLists → putBulkData`，会写 UV1(overlay)/UV2(lightmap)/Normal。
 *       MC 1.21.1 里属性位置是按**VertexFormat 的元素顺序**绑的
 *       （`ShaderInstance` 构造里 `for (String s : format.getElementAttributeNames()) glBindAttribLocation(program, i++, s)`，
 *       绘制时 `drawState.format().setupBufferState()` 再按同一顺序设指针）。
 *       所以格式必须是 `DefaultVertexFormat.NEW_ENTITY`（6 元素），而原版 `text_see_through` 只有 4 个属性
 *       ⇒ 用它配 NEW_ENTITY 会错位。这里自建着色器，属性表与 NEW_ENTITY 同序。</li>
 *   <li><b>光照图</b>：`text_see_through` 不采 UV2 ⇒ 炭木/墨枝（非自发光层）会失去世界光，
 *       夜里变成自发亮的白炭。自建版保留 `lightMapColor = texelFetch(Sampler2, UV2/16, 0)`，
 *       自发光层照旧传 FULL_BRIGHT ⇒ 恒 ×1（常数色），非自发光层继续吃世界光。</li>
 *   <li><b>唯一去掉的东西</b>：`minecraft_mix_light`（按法线的方向漫射）与雾 —— 真因见
 *       docs/art-direction §13.1（同材质在不同姿态被乘 0.65~1.0）。</li>
 * </ul>
 */
public final class BladeShaders {
    private static ShaderInstance unlitCutout;
    private static ShaderInstance unlitAdditive;
    private static ShaderInstance unlitFlame;

    private BladeShaders() {
    }

    /** cutout 版（alpha&lt;0.1 丢弃）：trunk / core / ink 三层烘焙层用。 */
    public static Supplier<ShaderInstance> unlitCutout() {
        return () -> unlitCutout;
    }

    /** 加性版（不丢弃 alpha）：白焰/金焰/品脉烘焙层 + 程序化焰瓣/焰丝/辉光共用。 */
    public static Supplier<ShaderInstance> unlitAdditive() {
        return () -> unlitAdditive;
    }

    /**
     * ★ v113：**火焰专用**（texture × vertexColor，不乘 ColorModulator / 光照图 / overlay）。
     * 真因见 {@code unlit_flame.fsh} 注释：世界色调会把白焰染成粉鲑色。
     */
    public static Supplier<ShaderInstance> unlitFlame() {
        return () -> unlitFlame;
    }

    /** 资源重载安全：每次重载都重建实例，RenderType 只在绘制时通过 supplier 取当前值。 */
    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(
                    event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "unlit_entity_cutout"),
                    DefaultVertexFormat.NEW_ENTITY), shader -> unlitCutout = shader);
            event.registerShader(new ShaderInstance(
                    event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "unlit_entity_additive"),
                    DefaultVertexFormat.NEW_ENTITY), shader -> unlitAdditive = shader);
            event.registerShader(new ShaderInstance(
                    event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "unlit_flame"),
                    DefaultVertexFormat.NEW_ENTITY), shader -> unlitFlame = shader);
        } catch (IOException e) {
            throw new IllegalStateException("无法加载「万业有日涅磐无枝」的 unlit 着色器", e);
        }
    }
}
