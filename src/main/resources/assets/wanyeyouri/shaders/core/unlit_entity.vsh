#version 150

// v55：unlit 实体顶点着色器 —— 与 rendersolid/rendertype_entity_* 的**唯一区别**是没有
// `vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color)`。
//
// 真因（docs/art-direction §13.1）：原版 entity 系列顶点里都做方向漫射 ⇒ 同一材质在
// 展台/第三人称/掉落/展示框各姿态被乘 0.65~1.0（实测展台 ≈0.727、掉落 1.0），
// 这就是"同材质不同姿态亮度"的来源。这里只保留：贴图 × 顶点色 × 光照图 × overlay。
//
// 【顶点格式必须与 DefaultVertexFormat.NEW_ENTITY 同序】：
//   0 Position / 1 Color / 2 UV0 / 3 UV1(overlay) / 4 UV2(lightmap) / 5 Normal
// 烘焙层走 `itemRenderer.renderModelLists → putBulkData`，它会写 UV1/UV2/Normal；
// 格式里少了任何一个都会错位/丢面（不能像程序化焰那样只用 POSITION_COLOR_TEX_LIGHTMAP）。
// Normal 这里声明但不用 —— MC 是按**顶点格式的元素名**绑定属性位置的，多声明一个无害。

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    // ★ 不乘 minecraft_mix_light（方向漫射）
    vertexColor = Color;
    // 光照图**保留**：非自发光层（trunk/ink）仍吃世界光（夜里是暗炭木、不是自发亮的白炭）；
    // 自发光层传 LightTexture.FULL_BRIGHT ⇒ 这一项恒为 1.0（常数色）。
    lightMapColor = texelFetch(Sampler2, UV2 / 16, 0);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    texCoord0 = UV0;
}
