<div align="center">

<img src=".github/assets/icon.png" alt="万业有日涅槃无枝" width="144" />

# 万业有日涅槃无枝 · Wan Ye You Ri

*「焦木无枝，木心犹燃。若不能过此日，则无明日。」*

![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-4ea832?style=flat-square)
![NeoForge](https://img.shields.io/badge/NeoForge-21.1.233%2B-d86a27?style=flat-square)
![Java](https://img.shields.io/badge/Java-21-5382a1?style=flat-square)
![Version](https://img.shields.io/badge/Release-v2.2.0-16b89a?style=flat-square)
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
- **高度统一的国漫水墨 × 业火视觉体系**
  - 焦墨黑、炽绯红与熔金业火贯穿全套招式、万业蜃楼锁定阵、溯往过去残影与三界同观破障立场；唯有 8 分 20 秒的「因果律之罚 / 修正」呈现冷冽静谧的惨白冰青分形雷瀑与水平扫描线，一热一冷对比鲜明。
- **零延迟直觉按键与状态铭牌**
  - 保留最顺手的三键直切：**`V` 地形开关** · **`G` 溯往斩过去** · **`N` 三界同观**（三界开启时按住 `Alt` 或中键点选左右世界无延迟秒传），右下角附极简水墨铭牌实时显示状态。
- **全定制 13 组空间音效**
  - 13 组 44.1kHz 单声道 OGG Vorbis 空间音效：温润木心燃火、烈焰破风、日炎轰鸣、冷冽静谧的因果雷落、倒带修正与三界同开共鸣。

---

## ⚡ v2.0 核心机制

- **八分二十秒「因果律之罚」与「因果律修正」**
  - 自拿起「万业有日涅槃无枝」起静默计时 **8 分 20 秒（10,000 ticks）**，全程记录期间一切地形破坏（含百万方块视距涤空）与生灵陨落。
  - **第一击**：漫天悄无声息的惨白×冰青分形雷瀑骤降，最高规格必杀即死（穿透创造、无敌、图腾与免死事件），强制打回**生存模式**。
  - **第二击**：打入**旁观者模式**抬升回望毁灭现场，全屏浮现漫画感水平银白扫描线，亲眼见证此前毁灭的一切山河与生灵按时间倒序回放复原。
  - **第三击**：一切修正归位后最终苍白雷落，清空角色数据、删除 `playerdata/<uuid>.dat` 并将该 UUID 永久写入本存档抹除名册（OP 可用 `/wanyeyouri causal restore <uuid>` 解除）。
- **「溯往 · 斩过去」（按 `G` 键切换，此日无明日）**
  - 按 **`G`** 切入「溯往」单点精准态，周围生灵身后浮现 **4 帧焦墨暗红→炽红熔金残影长链** 与逆流业火丝带；苦力怕自爆消亡后，其过去残影仍滞留 14 秒并亮起炽金异常因果环。
  - 准心锁定过去残影时展开统一的 **橙黑「万业蜃楼」墨枝裂隙**；左键或右键轻点**仅精准斩灭锁定的那一道过去残影**（绝不误伤现世旁观生灵、绝不劈出大片峡谷），活体死于过去落点，**爆炸弹坑由底向上逐帧缝合复原，且被该苦力怕/怪物炸死或杀害的猪、村民、命名宠物亦会满血救活归位（保留完整 NBT 并清除原死亡掉落物防止刷物品）**。
- **「三界同观 · 三界同斩 · 无延迟秒传」（按 `N` 键开关）**
  - **左 1/3 下界（智能锚定开阔熔岩/绯红洞窟）｜中 1/3 主世界｜右 1/3 末地（固定锚定末地主岛黑曜石柱环带，沉浸式传送门视效）**，三界 1:1 移动与转头同步。
  - 开启即自带飞行与周身 4.2 格橙黑「万业蜃楼」破障立场，**三界同步破坏一切**（含黑曜石、熔岩、水体与全部地形，所有招式同时在三个真实维度爆发）。
  - 按住 **`Left Alt`** 或 **鼠标中键** 释放光标，点一下左屏（下界）或右屏（末地）**零阻塞无延迟秒传**进入所见真实世界。

---


---

## 🌿 v2.2 常世万法仙君 · 「常世明子」与「三真明子剑（92 格跨世门钉）」

- **本命神通 · 常世明子（`K` 键 / `wanyeyouri:chang_shi_ming_zi`）**
  - **穿盔甲史蒂夫 × 青焰仙袍覆层**：100% 保留史蒂夫穿戴的钻石 / 下界合金等盔甲，在盔甲双肩、胸背与四肢盘绕洒金漆黑枯枝、墨边青绿灵焰叶与素白鎏金三真仙袍飘带，背后升起水彩绯红暖阳。
  - **9.2 格分形洒金黑墨青焰神树 & 白青金瞳元神史蒂夫**：背后拔地展开 16 枝分形黑墨青焰法树，树冠嵌纯黑金边日蚀圆轮，轮前浮空金瞳金纹的白青元神史蒂夫；神通运转期间**元神依附、肉身因果剥离**（免疫一切致命重创与常规伤害，正面硬顶因果律雷罚）。
- **燃枝借法 · 跨六千年时间线法宝投射（`M` 键 / 潜行右键）**
  - 将自身法宝挂上燃烧的青焰枝桠（最高演化 **12 件 3D 流光法宝** 环绕青焰树冠自动索敌追猎），顺着生前身后 6000 年时间线将法宝本源投射至尘世凡器（优先点化副手 / 背包 / 地面 / 村民手中的**破木碗 `minecraft:bowl`** 等凡物），令一只乞丐破碗瞬间蜕变为 **「常世投射法宝」**（左键 280 点因果真伤 + 范围青焰震击，右键唤落十二仙兵轰炸与金钟护体）。
- **三真明子剑 / 常世明子剑（`wanyeyouri:san_zhen_ming_zi_jian`）**
  - **本代悬剑柄**：平时手持与挥击仅显化巍峨水墨飞白宝塔剑柄与翻涌青云因果切面；短按右键展开背后巨型鎏金三真法符印与半截强光剑根（忘川威慑 · 破隐压制）。
  - **远古落门钉（右键蓄力松手）**：正面硬抗多道因果律分形雷罚，跨越三千年时间轴在锁定目标或百格远空撕开 **64 格墨边青云漩涡**，垂直贯落 **92 格通天「万业尸仙的门钉」巨刃**（穿透一切护甲、无敌帧与不死图腾，并留下 10 秒门钉因果封镇领域）。

<table>
  <tr>
    <td width="50%">
      <img src=".github/assets/mingzi-sacred-tree.png" alt="常世明子青焰神树与盔甲史蒂夫" />
      <p align="center"><sub>穿盔甲史蒂夫展开 9.2 格青焰黑墨神树、绯红暖阳、枝头流光法宝与黑蚀金瞳元神史蒂夫</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/mingzi-colossal-doornail.png" alt="92格三真明子剑门钉巨刃" />
      <p align="center"><sub>本代高空悬宝塔剑柄，跨三千年自 64 格青云漩涡贯落 92 格「万业尸仙的门钉」巨刃</sub></p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src=".github/assets/mingzi-branch-projection.png" alt="燃枝借法点化乞丐破碗" />
      <p align="center"><sub>燃枝借法：将法宝挂上燃烧青焰枝桠，跨越千年时间线把普通木碗点化为绝世仙器</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/mingzi-pagoda-hilt.png" alt="三真明子剑第一人称宝塔悬柄" />
      <p align="center"><sub>第一人称手持三真明子剑水墨宝塔剑柄、青云因果切面与仙君状态铭牌</sub></p>
    </td>
  </tr>
</table>

## 🎮 招式与操作

| 操作 | 招式 / 功能 | 效果说明 |
| --- | --- | --- |
| **左键** | **斩（三连）** | 现世态 72 格三连爆山重斩；`G` 溯往态转为单点精准斩过去（零误伤现世与地形） |
| **右键轻点** | **蜃楼** | 现世态 112 格炽橙火锋破山贯敌；`G` 溯往态精准斩断锁定的过去残影并逐帧复原弹坑 |
| **右键蓄力** | **日炎** | 长按蓄势，释放 **112 格 × 27 格宽** 的咆哮业火洪流，贯穿连绵山脉 |
| **右键长蓄（≥ 2.6 秒）** | **涤空** | 蓄满提示「日炎已满」后松手，释放五环遮天洪流；视距级全视野清空 |
| **潜行 + 右键** | **显日** | 背后显化 12 秒分形雷枝大日，提供抗火与增益并持续灼烧逼近的敌对生物 |
| **`V` 键（可改键）** | **地形开关** | 一键切换常规模式下的 **地形破坏：开 / 关** |
| **`G` 键（可改键）** | **溯往斩过去** | 开启 / 关闭过去残影长链与单点精准斩过去模式 |
| **`N` 键（可改键）** | **三界同观** | 开启 / 关闭三分屏、自动飞行、三界同步破坏一切与三界同斩 |
| **按住 `Alt` / 中键** | **三界秒传** | 三界同观开启时释放光标，点击左/右世界无延迟秒传进入该真实维度 |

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
      <img src=".github/assets/temporal-echoes.png" alt="溯往锁定过去虚影" />
      <p align="center"><sub>按 G 显现焦墨绯红过去残影长链，橙黑「万业蜃楼」精准锁定苦力怕过去残影</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/past-sever.png" alt="精准单点斩过去复原弹坑" />
      <p align="center"><sub>精准单点斩断过去——旁观生灵与地面零误伤，70 格爆炸弹坑逐帧复原并救回被炸死的小猪</sub></p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src=".github/assets/trirealm-split.png" alt="三界同观沉浸式三分屏" />
      <p align="center"><sub>按 N 开启「三界同观」：左·绯红下界 ｜ 中·橙黑立场飞行 ｜ 右·末地黑曜石巨柱与水晶</sub></p>
    </td>
    <td width="50%">
      <img src=".github/assets/overcharge-beam.png" alt="超级大蓄遮天洪流" />
      <p align="center"><sub>「涤空」五环遮天日炎洪流</sub></p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src=".github/assets/mirage.png" alt="万业蜃楼" />
      <p align="center"><sub>「万业蜃楼」墨枝裂隙与超音速水墨音爆环</sub></p>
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

- **Unified Ink-Flame Aesthetic**: Custom 3D burning branchless-trunk blade with raised grip, animated white-hot sun crown, unlit shader pipeline, custom first-person & full-body third-person animations, unified charred-ink × crimson-gold VFX across combat, Sever Past, and Tri-Realm, and 13 custom mono OGG sound effects.
- **v2.0 Major Systems**:
  - **8m20s Causal Retribution & Causal Correction**: Records all terrain destruction (including horizon wipes) and entity deaths after acquiring the blade. After 8m20s (`10,000` ticks), silent fractal white-cyan lightning delivers 3 absolute strikes: (1) bypasses Creative/invulnerability/Totems and kills back to Survival, (2) forces Spectator mode with full-screen horizontal scanlines while all destruction rewinds in reverse, (3) erases player data and exiles that UUID from the world (recoverable via `/wanyeyouri causal restore <uuid>`).
  - **Surgical Sever Past (`G` Key — No Tomorrow)**: Reveals 4-frame charred-crimson historical motion trails (lingering 14s even after a Creeper explodes!), locks onto Past Echoes with the unified orange-black **Mirage Rift**, and surgically severs ONLY the locked Past Echo with zero AoE collateral or accidental terrain carving — progressively rewinding blast craters block by block.
  - **Tri-Realm Destroy-All & Instant Leap (`N` Key + `Alt`/Middle-Click)**: Splits the screen into **Left: Open Nether Cavern | Center: Overworld | Right: Main End Island Obsidian Pillars & Crystals**, grants flight + an orange-black aura that destroys everything across all three real worlds simultaneously (including Obsidian & fluids), and lets you click Left/Right panels for zero-latency (~9ms) instant dimension leap.
- **Direct Hotkeys**: `V` (Terrain toggle), `G` (Sever Past mode), `N` (Tri-Realm split), `Alt` / Middle-Click (Mouse instant leap).
- **License**: MIT License. Non-commercial fan work; all rights to the original manhua belong to its respective creators and copyright holders.
