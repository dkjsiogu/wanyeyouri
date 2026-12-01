package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * 「万业有日涅槃无枝」专用渲染管线类型。
 *
 * <p>统一使用本模组的 {@code unlit_flame} 纯色自发光着色器（texture × vertexColor，
 * 不受原版方向漫射与天空色温染色影响），并通过独立分组名称精确控制
 * 不透明主体 → 轮廓墨线 → 日腔加性光晕 → 悬空螺旋日轮 → 动态火丝/火星 的绘制顺序。</p>
 */
public final class BladeRenderTypes {
    private static final Map<String, RenderType> CACHE = new HashMap<>();

    private BladeRenderTypes() {
    }

    /** 不透明自发光实体表面（写深度、背面剔除）：燃烧木干、纯白枯枝笼、焦黑枯枝。 */
    public static RenderType solidUnlit(ResourceLocation texture) {
        return CACHE.computeIfAbsent("solid|" + texture, key -> RenderType.create(
                "wanyeyouri_solid_unlit",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                4096,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(BladeShaders.unlitFlame()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, true, false))
                        .setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
                        .setCullState(RenderStateShard.CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE)
                        .createCompositeState(false)));
    }

    /** 国漫黑墨轮廓壳（Inverted Hull：绕序外翻，写深度，背面剔除）。 */
    public static RenderType outlineUnlit(ResourceLocation texture) {
        return CACHE.computeIfAbsent("outline|" + texture, key -> RenderType.create(
                "wanyeyouri_outline_unlit",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                2048,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(BladeShaders.unlitFlame()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, true, false))
                        .setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
                        .setCullState(RenderStateShard.CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE)
                        .createCompositeState(false)));
    }

    /** 半透明纯色自发光层（不写深度、双面、严格按 layerTag 独立成批）：悬空螺旋日轮、巨大大日、斩痕。 */
    public static RenderType translucentLayer(String layerTag, ResourceLocation texture) {
        return CACHE.computeIfAbsent("trans|" + layerTag + "|" + texture, key -> RenderType.create(
                "wanyeyouri_trans_" + layerTag,
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                2048,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(BladeShaders.unlitFlame()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, true, false))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)));
    }

    /** 加性发光层（不写深度、双面、按 layerTag 独立成批）：日腔绯红光晕、冠顶金光、白枝微晕、火星与光柱。 */
    public static RenderType additiveLayer(String layerTag, ResourceLocation texture) {
        return CACHE.computeIfAbsent("add|" + layerTag + "|" + texture, key -> RenderType.create(
                "wanyeyouri_add_" + layerTag,
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                2048,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(BladeShaders.unlitFlame()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, true, false))
                        .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)));
    }

    // ---- 保留旧方法签名（兼容遗留辅助代码，内部已指向新管线）----
    public static RenderType unlitCutout(ResourceLocation texture) {
        return solidUnlit(texture);
    }

    public static RenderType unlitAdditive(ResourceLocation texture) {
        return additiveLayer("legacy", texture);
    }

    public static RenderType legacyAdditiveGlow(ResourceLocation texture) {
        return additiveLayer("legacy_glow", texture);
    }

    public static RenderType unlitTranslucent(ResourceLocation texture) {
        return translucentLayer("legacy", texture);
    }

    public static RenderType unlitTranslucentFront(ResourceLocation texture) {
        return translucentLayer("legacy_front", texture);
    }

    public static RenderType unlitFlameTranslucent(ResourceLocation texture) {
        return translucentLayer("legacy_flame", texture);
    }

    public static RenderType unlitDisc(ResourceLocation texture) {
        return translucentLayer("legacy_disc", texture);
    }
}
