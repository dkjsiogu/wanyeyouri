<div align="center">

<img src=".github/assets/icon.png" alt="万业有日涅槃无枝" width="144" />

# 万业有日涅槃无枝 · Wan Ye You Ri

*「焦木无枝，木心犹燃。若不能过此日，则无明日。」*

![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-4ea832?style=flat-square)
![NeoForge](https://img.shields.io/badge/NeoForge-21.1.233%2B-d86a27?style=flat-square)
![Java](https://img.shields.io/badge/Java-21-5382a1?style=flat-square)
![License](https://img.shields.io/badge/License-MIT-6c757d?style=flat-square)

一个面向 **Minecraft 1.21.1（NeoForge）** 的非盈利同人二创武器 Mod，灵感源自漫画《日月同错》。  
所有 3D 几何、贴图、着色器、世界特效与单声道空间音效均由代码与脚本从零原创生成。

[实机展示](#-实机展示) · [招式与操作](#-招式与操作) · [安装与获取](#-安装与获取) · [源码构建](#-源码构建) · [English Summary](#-english-summary)

</div>

---

<p align="center">
  <img src=".github/assets/hero-showcase.png" alt="实机总览" width="100%" />
</p>

## ✨ 核心特性

- **全 3D 原创重刃模型与无光照自发光管线**
  - 垂落焦黑根须、炭化枯枝护手、炽红流火木干、白热捧日枝笼与 2.2 圈旋转螺旋【日】轮，随呼吸与动态风压轻微摇曳。
  - 独立第一人称三段连斩手部身法与第三人称全身骨骼挥砍 / 突刺 / 唤日动作（基于 `HumanoidModelMixin`）。
- **国漫水墨 × 业火战斗演出**
  - 三段斜切硬边水墨斩痕、112 格静默「万业蜃楼」墨枝裂隙锁定、超音速火锋与后掠式水墨马赫音爆环、跨区块咆哮日炎柱，以及背后 1024px 分形雷枝「此【日】」。
- **多档跨区块地形破坏 + 一键开关**
  - 零重叠 `MutableBlockPos` 渐进雕刻 + `LevelChunkSection` 区块直写同步，从裂山剑峡到视距级「涤空」皆可分帧流畅推进。
  - 按 **`V`** 键（可在按键设置自定义）随时切换 `地形破坏：开 / 关`，建筑附近战斗只留伤害与特效、不伤一草一木。
- **全定制温润烈焰音效**
  - 9 组 44.1kHz 单声道 OGG Vorbis 空间音效：日常静谧木心微燃，挥砍与蓄力为厚重暖焰，蓄满爆发与超级大蓄保留震撼低频爆裂。

---

## 🎮 招式与操作

| 操作 | 招式 | 效果说明 |
| --- | --- | --- |
| **左键** | **斩（三连）** | 三段全身重刃连斩与水墨斩痕，横扫前方 **72 格（4.5 区块）**，开启地形破坏时劈开焦岩剑峡 |
| **右键轻点** | **蜃楼** | 静默锁定前方 **112 格（7 区块）** 内目标，撕开墨枝裂隙以极速火锋穿透并击穿后方 40 格山体 |
| **右键蓄力** | **日炎** | 长按蓄势，松手释放 **112 格（7 区块）× 27 格宽** 的咆哮业火洪流，贯穿连绵山脉 |
| **右键长蓄（≥ 2.6 秒）** | **涤空** | 蓄满提示「日炎已满」后松手，释放五环遮天洪流；开启地形破坏时以 **118° 全屏视野直清至视距尽头**，底穿基岩顶清天际 |
| **潜行 + 右键** | **显日** | 背后显化 12 秒分形雷枝大日，提供抗火与增益并持续灼烧逼近的敌对生物 |
| **`V` 键（可改键）** | **模式切换** | 一键切换 **地形破坏：开 / 关**，状态随武器持久保存并在说明栏实时显示 |

---

## 🖼️ 实机展示

<table>
  <tr>
    <td width="50%">
      <img src=".github/assets/mirage.png" alt="万业蜃楼" />
      <p align="center"><sub>「万业蜃楼」墨枝裂隙与超音速水墨音爆环</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/overcharge-beam.png" alt="超级大蓄遮天洪流" />
      <p align="center"><sub>「涤空」五环遮天日炎洪流</sub></p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src=".github/assets/solar-canyon.png" alt="日炎劈山" />
      <p align="center"><sub>普通蓄力「日炎」贯穿整座雪峰</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/horizon-wipe.png" alt="超级大蓄涤空" />
      <p align="center"><sub>超级大蓄「涤空」后——面向方向视距级清空</sub></p>
    </td>
  </tr>
</table>

---

## 📦 安装与获取

### 运行环境
- **Minecraft**：`1.21.1`
- **Mod Loader**：`NeoForge 21.1.233+`
- **Java**：`Java 21`

### 安装步骤
1. 前往 [Releases](https://github.com/dkjsiogu/wanyeyouri/releases) 下载 `wanyeyouri-1.0.0.jar`。
2. 放入客户端 / 服务端的 `mods/` 目录后启动游戏。

### 游戏内获取
- 创造模式物品栏 → **「万业有日涅槃无枝」** 标签页
- 指令获取：
  ```mcfunction
  /give @s wanyeyouri:wan_ye_you_ri
  ```

---

## 🛠️ 源码构建

```bash
# 需要 JDK 21
./gradlew build
# 产物位于 build/libs/wanyeyouri-1.0.0.jar
```

仓库内同时包含原创贴图 / 音效程序化生成脚本与实机验证驱动：
- 贴图生成：`tools/art/gen_nirvana_textures.py`
- 音效合成：`tools/audio/gen_nirvana_sounds.py`
- 实机无头验证场景：`src/validation/java/com/wanyeyouri/validation/WanYeArtShot.java`（不打包进入发布 jar）

---

## 📜 声明与协议

- **非盈利同人二创声明**：本项目为纯粹的个人爱好与非商业开源二创作品，灵感致敬漫画《日月同错》。原作角色、世界观及相关知识产权归原作者与版权方所有；本 Mod 不包含任何原作图片、音频或官方提取素材。若版权方认为存在任何不当之处，请随时联系，我们将第一时间配合处理或下架。
- **AI 辅助开发说明**：本项目的部分代码实现、程序化贴图脚本与合成音效脚本在开发过程中借助了 AI 编程助手协助完成，并经过作者多轮实机调优与审图验收。
- **开源协议**：本项目原创源代码与程序化生成资源采用 [MIT License](LICENSE) 开源。

---

## 🌐 English Summary

**Wan Ye You Ri (万业有日涅槃无枝)** is a non-commercial, open-source Minecraft **1.21.1 (NeoForge)** weapon mod inspired by the manhua *Sun and Moon Coincident (《日月同错》)*.

- **Scratch-Made Visuals & Audio**: Custom 3D burning branchless-trunk blade with animated white-hot sun crown, unlit shader pipeline, custom first-person & full-body third-person animations, ink-flame combat VFX, and 9 custom mono OGG fire/explosion sound effects.
- **Controls**:
  - **Left-Click**: 3-hit heavy cleave (72-block causal sweep & canyon cut)
  - **Right-Click Tap**: *Mirage* — 112-block silent target-lock & hypersonic flame-lance pierce
  - **Hold Right-Click**: *Solar Flame* — 112-block wide roaring flame torrent
  - **Full Hold Right-Click (≥ 2.6s)**: *Clear Horizon* — colossal 5-ring solar torrent that erases loaded terrain ahead to the render horizon via direct `LevelChunkSection` updates
  - **Sneak + Right-Click**: Manifest the Great Sun domain (12s)
  - **`V` Key (Remappable)**: Toggle **Terrain Destruction: ON / OFF** per blade (combat VFX & damage remain intact when OFF)
- **Non-Commercial Fan Work**: All code, models, textures, and audio are created from scratch (with AI-assisted development). All rights to the original manhua belong to its respective creators and copyright holders. Mod source code is licensed under **MIT**.
