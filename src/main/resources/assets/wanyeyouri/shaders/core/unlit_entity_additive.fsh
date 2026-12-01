#version 150

// v55：unlit 加性片元（白焰/金焰/品脉，以及程序化焰瓣与辉光）——
// 与 cutout 版的唯一区别是**不做 alpha 丢弃**（加性混合下低 alpha 只是近零贡献，
// 保留它才能维持 v54 已验证的"白焰边缘"观感）。

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;

in vec4 vertexColor;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    color *= vertexColor * ColorModulator;
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    fragColor = color;
}
