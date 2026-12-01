#version 150

// v55：unlit cutout 片元 —— 与 rendertype_entity_cutout.fsh 一致（alpha<0.1 丢弃、
// overlay 混合、光照图相乘），但顶点侧不乘方向漫射、也不做雾。

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;

in vec4 vertexColor;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a < 0.1) {
        discard;
    }
    color *= vertexColor * ColorModulator;
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    fragColor = color;
}
