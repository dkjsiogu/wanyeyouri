#version 150

// v113：**纯火焰片元着色器** —— 只做 texture × vertexColor。
//
// 为什么另开一个而不是复用 unlit_entity_additive：实机 run 发现
// `ColorModulator` 这一帧带着一层暖色（(1.0, 0.68, 0.63) 左右，来自天空/光照的
// 全局着色），把白焰乘成了粉鲑色（268→实测 (252,0,176) 的洋红调试色证明了这个乘子）。
// 火焰是自发光体，不应该被世界色调二次染色；日轮/木干仍走原 shader（它们的橙/红不受影响，
// 而且判据口径已经按原样立好）。
//
// 不采光照图、不混 overlay —— 这两项对白焰只会把它压灰。

uniform sampler2D Sampler0;

in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    if (color.a < 0.004) {
        discard;
    }
    fragColor = color;
}
