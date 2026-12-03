<div align="center">

<img src=".github/assets/icon.png" alt="万业有日涅槃无枝" width="144" />

# 万业有日涅槃无枝 · Wan Ye You Ri

*「焦木无枝，木心犹燃。若不能过此日，则无明日。」*

![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-4ea832?style=flat-square)
![NeoForge](https://img.shields.io/badge/NeoForge-21.1.233%2B-d86a27?style=flat-square)
![Java](https://img.shields.io/badge/Java-21-5382a1?style=flat-square)
![Version](https://img.shields.io/badge/Release-v2.0.0-d4621a?style=flat-square)
![License](https://img.shields.io/badge/License-MIT-6c757d?style=flat-square)

一个面向 **Minecraft 1.21.1（NeoForge）** 的非盈利同人二创武器 Mod，灵感源自漫画《日月同错》。  
所有 3D 几何、贴图、着色器、世界特效与单声道空间音效均由代码与脚本从零原创生成。

[实机展示](#-实机展示) · [招式与操作](#-招式与操作) · [v2.0 核心机制](#-v20-核心机制) · [安装与获取](#-安装与获取) · [源码构建](#-源码构建) · [English Summary](#-english-summary)

</div>

---

<p align="center">
  <img src=".github/assets/hero-showcase.png" alt="实机总览" width="100%" />
</p>

## ✨ 核心特性

- **全 3D 原创重刃模型与无光照自发光管线**
  - 上移握持重心与延长焦黑剑柄及垂落根须、炭化枯枝护手、炽红流火木干、白热捧日枝笼与 2.2 圈旋转螺旋【日】轮，随呼吸与动态风压轻微摇曳。
  - 独立第一人称三段连斩手部身法与第三人称全身骨骼挥砍 / 突刺 / 唤日动作（基于 `HumanoidModelMixin`）。
- **国漫水墨 × 业火战斗演出**
  - 三段斜切硬边水墨斩痕、112 格静默「万业蜃楼」墨枝裂隙锁定、超音速火锋与后掠式水墨马赫音爆环、跨区块咆哮日炎柱，以及背后 1024px 分形雷枝「此【日】」。
- **单键水墨轮盘，告别繁杂快捷键**
  - **短按 `R`** 瞬间切换「现世（斩现在）⇄ 溯往（斩过去）」；**长按 `R`** 呼出浮空水墨×业火轮盘，一笔滑动切换剑境、三界同观与地形破坏开关。
- **全定制 13 组空间音效**
  - 13 组 44.1kHz 单声道 OGG Vorbis 空间音效：温润木心燃火、烈焰破风、日炎轰鸣、冷冽静谧的因果雷落、倒带修正与三界同开共鸣。

---

## ⚡ v2.0 核心机制

- **八分二十秒「因果律之罚」与「因果律修正」**
  - 自拿起「万业有日涅槃无枝」起静默计时 **8 分 20 秒（10,000 ticks）**，全程记录期间一切地形破坏（含百万方块视距涤空）与生灵陨落。
  - **第一击**：漫天悄无声息的惨白×冰青分形雷瀑骤降，最高规格必杀即死（穿透创造、无敌、图腾与免死事件），强制打回**生存模式**。
  - **第二击**：打入**旁观者模式**抬升回望毁灭现场，全屏浮现漫画感水平银白扫描线，亲眼见证此前毁灭的一切山河与生灵按时间倒序回放复原。
  - **第三击**：一切修正归位后最终苍白雷落，清空角色数据、删除 `playerdata/<uuid>.dat` 并将该 UUID 永久写入本存档抹除名册（OP 可用 `/wanyeyouri causal restore <uuid>` 解除）。
- **「溯往 · 斩过去」（此日无明日，唯斩现在与过去）**
  - 短按 **`R`** 切入「溯往」态，周围生灵身后浮现 **4 帧流动靛青残影长链** 与逆流因果光带；即便苦力怕已自爆身亡，其过去残影仍滞留 14 秒并亮起白色异常因果环。
  - 准心瞄准任意过去残影即展开专属 **「溯往 · 万业蜃楼」冰青×黑墨枯枝锁定裂隙**；挥斩或轻点右键即刻爆发白青断时新月斩与因果雷链，活体死于过去落点，**被炸毁的弹坑随水平扫描线由底向上逐帧缝合复原**。
- **「三界同观 · 三界同斩 · 鼠标点选跃迁」**
  - 在 `R` 轮盘中开启 **三界同观**：**左 1/3 下界（智能锚定开阔熔岩洞窟）｜中 1/3 主世界｜右 1/3 末地（固定锚定末地传送门主岛黑曜石柱环带，沉浸式传送门视效）**，三界 1:1 移动与转头同步。
  - 开启即自带飞行与周身橙黑枯枝「万业蜃楼」破障立场，所有攻击均在三个真实维度同时爆发。
  - 按住 **`Left Alt`** 或 **鼠标中键** 释放无遮罩光标，移至左屏（下界）或右屏（末地）单击左键，**直接跨维度跃迁进入所见真实世界**。

---

## 🎮 招式与操作

| 操作 | 招式 / 功能 | 效果说明 |
| --- | --- | --- |
| **左键** | **斩（三连）** | 三段全身重刃连斩与水墨斩痕，横扫 **72 格** 劈山裂地；溯往态下瞄准过去虚影则直斩过去 |
| **右键轻点** | **蜃楼 / 溯往蜃楼** | 现世态 112 格炽橙火锋破山贯敌；溯往态以冰青黑墨裂隙精准狙杀过去虚影并逐帧复原弹坑 |
| **右键蓄力** | **日炎** | 长按蓄势，释放 **112 格 × 27 格宽** 的咆哮业火洪流，贯穿连绵山脉 |
| **右键长蓄（≥ 2.6 秒）** | **涤空** | 蓄满提示「日炎已满」后松手，释放五环遮天洪流；开启地形破坏时视距级全视野清空 |
| **潜行 + 右键** | **显日** | 背后显化 12 秒分形雷枝大日，提供抗火与增益并持续灼烧逼近的敌对生物 |
| **短按 / 长按 `R`** | **剑境 / 轮盘** | 短按秒切 **现世 ⇄ 溯往**；长按呼出水墨轮盘统一控制剑境、三界同观与地形破坏开关 |
| **按住 `Alt` / 鼠标中键** | **三界鼠标跃迁** | 三界同观开启时释放光标，移至左/右世界单击直接跨维度传送 |

### 管理与演示指令（OP 权限 2）
- `/wanyeyouri causal status` — 查看因果律阶段、剩余时间与已记录历史数
- `/wanyeyouri causal timer <秒>` — 调整因果律剩余倒计时（方便录屏演示）
- `/wanyeyouri causal trigger` — 立刻触发三阶段「因果律之罚」与「因果律修正」
- `/wanyeyouri causal reset` — 重置自身因果律倒计时
- `/wanyeyouri causal restore <uuid>` — 解除某 UUID 的存档存在抹除限制

---

## 🖼️ 实机展示

<table>
  <tr>
    <td width="50%">
      <img src=".github/assets/causal-retribution.png" alt="因果律之罚" />
      <p align="center"><sub>「因果律之罚」悄无声息的惨白青蓝分形雷瀑</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/causal-correction.png" alt="因果律修正" />
      <p align="center"><sub>「因果律修正」旁观者俯瞰水平扫描线倒带复原一切</sub></p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src=".github/assets/temporal-echoes.png" alt="溯往蜃楼锁定过去虚影" />
      <p align="center"><sub>「溯往」多帧残影长链与冰青黑墨「溯往蜃楼」锁定苦力怕过去残影</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/past-sever.png" alt="斩断过去逐帧复原弹坑" />
      <p align="center"><sub>一击斩断过去——白青断时裂隙与因果雷链逐帧缝合 69 格爆炸弹坑</sub></p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src=".github/assets/trirealm-split.png" alt="三界同观沉浸式三分屏" />
      <p align="center"><sub>「三界同观」左·绯红下界 ｜ 中·橙黑立场飞行 ｜ 右·末地黑曜石巨柱与水晶</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/blade-wheel.png" alt="单键 R 水墨剑境轮盘" />
      <p align="center"><sub>长按 R 呼出水墨×业火轮盘，一笔切换全部模式与三界</sub></p>
    </td>
  </tr>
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
</table>

---

## 📦 安装与获取

### 运行环境
- **Minecraft**：`1.21.1`
- **Mod Loader**：`NeoForge 21.1.233+`
- **Java**：`Java 21`

### 安装步骤
1. 前往 [Releases](https://github.com/dkjsiogu/wanyeyouri/releases) 下载 `wanyeyouri-2.0.0.jar`。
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
# 产物位于 build/libs/wanyeyouri-2.0.0.jar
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

- **Scratch-Made Visuals & Audio**: Custom 3D burning branchless-trunk blade with raised grip & extended charred pommel/roots, animated white-hot sun crown, unlit shader pipeline, custom first-person & full-body third-person animations, ink-flame combat VFX, and 13 custom mono OGG sound effects.
- **v2.0 Major Systems**:
  - **8m20s Causal Retribution & Causal Correction**: Records all terrain destruction (including horizon wipes) and entity deaths after acquiring the blade. After 8m20s (`10,000` ticks), silent fractal white-cyan lightning delivers 3 absolute strikes: (1) bypasses Creative/invulnerability/Totems and kills back to Survival, (2) forces Spectator mode with full-screen horizontal scanlines while all destruction rewinds in reverse, (3) erases player data and exiles that UUID from the world (recoverable via `/wanyeyouri causal restore <uuid>`).
  - **Sever the Past (No Tomorrow — Present / Past Mode via `R`)**: The blade embodies *This Day*, so there is no future — only **Present** and **Sever Past**. Tap `R` to reveal 4-frame indigo-cyan historical motion trails (lingering 14s even after a Creeper explodes!), lock onto Past Echoes with an icy-cyan × black-ink **Past Mirage Rift**, and sever the past to progressively rewind blast craters block-by-block with horizontal scanlines.
  - **Immersive Tri-Realm Split & Click-to-Leap (`Hold R` Wheel / `Alt` or Middle-Click)**: Splits the view into **Left: Open Nether Vista | Center: Overworld | Right: Main End Island Obsidian Pillars & Portal** with synchronized movement, orange-black flight/block-shattering aura, simultaneous 3-realm combat, and free-cursor click-to-leap straight into any real dimension.
- **License**: MIT License. Non-commercial fan work; all rights to the original manhua belong to its respective creators and copyright holders.
