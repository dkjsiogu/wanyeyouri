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
- **多档跨区块地形破坏 + 一键开关**
  - 零重叠 `MutableBlockPos` 渐进雕刻 + `LevelChunkSection` 区块直写同步，从裂山剑峡到视距级「涤空」皆可分帧流畅推进。
  - 按 **`V`** 键随时切换 `地形破坏：开 / 关`，建筑附近战斗只留伤害与特效、不伤一草一木。
- **全定制 13 组空间音效**
  - 13 组 44.1kHz 单声道 OGG Vorbis 空间音效：温润木心燃火、烈焰破风、日炎轰鸣、冷冽静谧的因果雷落、倒带修正与三界同开共鸣。

---

## ⚡ v2.0 核心机制

- **八分二十秒「因果律之罚」与「因果律修正」**
  - 自拿起「万业有日涅槃无枝」起静默计时 **8 分 20 秒（10,000 ticks）**，全程记录期间一切地形破坏（含百万方块视距涤空）与生灵陨落。
  - **第一击**：漫天悄无声息的惨白×冰青分形雷瀑骤降，最高规格必杀即死（穿透创造、无敌、图腾与免死事件），强制打回**生存模式**。
  - **第二击**：打入**旁观者模式**浮空俯瞰大地，全屏浮现漫画感水平银白扫描线，亲眼见证此前毁灭的一切山河与生灵按时间倒序回放复原。
  - **第三击**：一切修正归位后最终苍白雷落，清空角色数据、删除 `playerdata/<uuid>.dat` 并将该 UUID 写入本存档因果抹除名册（管理员可用 `/wanyeyouri causal restore <uuid>` 解除）。
- **「斩三世」过去 · 现在 · 未来**（按 **`B`** 键开关三世视界）
  - **过去虚影（冷靛青）**：浮现周围生灵约 3 秒前的 3D 幽影与时间丝线；即便苦力怕已经自爆消亡，其过去虚影仍滞留 12 秒——一刀斩断其过去虚影，目标死于过去那一刻，后续移动与**爆炸坑洞全部撤销复原**。
  - **未来虚影（琥珀鎏金）**：依据真实生物 AI 寻路路径与运动矢量预测未来落点；一刀斩中未来虚影即刻**命运锁定**（头顶悬停炽金剑印），牵引目标步入该点并在未来时刻轰然爆发必杀一斩。
- **「三界同观 · 三界同斩」**（按 **`N`** 键开关三分屏）
  - 视角一分为三：**左 1/3 下界 · 中 1/3 主世界 · 右 1/3 末地**，由橙黑「万业蜃楼」裂隙边框分隔，三界同坐标 `(X, Y, Z)` 同步移动与视角联动。
  - 开启即自带飞行与周身橙黑枯枝「万业蜃楼」破障立场，飞行所过之处自动粉碎三界障碍；**所有挥斩、蜃楼、日炎、涤空与显日动作均在三个真实维度同时爆发**。

---

## 🎮 招式与操作

| 操作 | 招式 / 功能 | 效果说明 |
| --- | --- | --- |
| **左键** | **斩（三连）** | 三段全身重刃连斩与水墨斩痕，横扫前方 **72 格（4.5 区块）**，开启地形破坏时劈开焦岩剑峡；瞄准三世虚影时触发斩过去/锁未来 |
| **右键轻点** | **蜃楼** | 静默锁定前方 **112 格（7 区块）** 内目标，撕开墨枝裂隙以极速火锋穿透并击穿后方 40 格山体 |
| **右键蓄力** | **日炎** | 长按蓄势，松手释放 **112 格（7 区块）× 27 格宽** 的咆哮业火洪流，贯穿连绵山脉 |
| **右键长蓄（≥ 2.6 秒）** | **涤空** | 蓄满提示「日炎已满」后松手，释放五环遮天洪流；开启地形破坏时以 **118° 全屏视野直清至视距尽头**，底穿基岩顶清天际 |
| **潜行 + 右键** | **显日** | 背后显化 12 秒分形雷枝大日，提供抗火与增益并持续灼烧逼近的敌对生物 |
| **`V` 键（可改键）** | **地形开关** | 一键切换 **地形破坏：开 / 关**，状态随武器持久保存并在说明栏实时显示 |
| **`B` 键（可改键）** | **三世视界** | 开启 / 关闭过去（冷靛青）与未来（琥珀金）3D 虚影显现 |
| **`N` 键（可改键）** | **三界同观** | 开启 / 关闭「下界 \| 主世界 \| 末地」三分屏同步视角、橙黑破障飞行立场与三界同斩 |

### 管理与演示指令（OP 权限 2）
- `/wanyeyouri causal status` — 查看当前因果律阶段、剩余倒计时与已记录历史数
- `/wanyeyouri causal timer <秒>` — 自定义剩余倒计时（方便录屏演示）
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
      <img src=".github/assets/temporal-echoes.png" alt="斩三世虚影" />
      <p align="center"><sub>「斩三世」过去（冷青）/ 现在 / 未来（鎏金）虚影、苦力怕滞留残影与命运锁定</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/trirealm-split.png" alt="三界同观三分屏" />
      <p align="center"><sub>「三界同观」左·下界 ｜ 中·主世界橙黑立场飞行 ｜ 右·末地 实时三分屏</sub></p>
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
  - **Sever the Three Times (`B` Key)**: Reveals translucent cyan **Past Echoes** (lingering 12s even after death/explosion — slashing a Creeper's Past Echo retroactively undoes its blast crater!) and amber-gold **Future Echoes** (slashing locks the mob's fate to walk into a delayed lethal detonation).
  - **Tri-Realm Split & Sync (`N` Key)**: Splits the screen into **Left: Nether | Center: Overworld | Right: The End** at the identical synchronized `(X, Y, Z)` camera, grants flight + an orange-black sumi-e block-breaking aura field, and mirrors every blade attack simultaneously across all three real dimensions.
- **Core Controls**: Left-Click (3-hit cleave), Right-Click Tap (112-block Mirage pierce), Hold Right-Click (Solar Flame), Full Hold ≥ 2.6s (Clear Horizon), Sneak + Right-Click (Manifest Sun), `V` (Terrain Destruction toggle), `B` (Temporal Sight), `N` (Tri-Realm Split).
- **License**: MIT License. Non-commercial fan work; all rights to the original manhua belong to its respective creators and copyright holders.
