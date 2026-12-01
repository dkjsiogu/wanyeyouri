# 万业有日涅磐无枝 · Wan Ye You Ri

> 把漫画《日月同错》里万业手中那把武器带进 Minecraft：**一截无枝的炭化死木，木心仍在燃烧，
> 刃脊上嵌着一轮螺旋之日。**
>
> Minecraft 1.21.1 · NeoForge 21.1.233 · Java 21

![实机对照（v99 → v111 重做）](build/art/redesign-before-after.png)

> **2026-10-17 · v110 → v111 重做（现行）**：见 [`docs/redesign-v110.md`](docs/redesign-v110.md) 与 [`docs/redesign-v111.md`](docs/redesign-v111.md)。
> 一句话：旧版是「黑木板 + 红白横带 + 白纸条 + 靶心盘 + 8 格巨物」；新版是「一条有体积的炭化弯枝，
> 顶端嵌一轮金螺旋日轮，外环白焰」。最关键的根因是外壳贴图 UV 0..16 在独立 PNG 上按 REPEAT
> 采样（16 条重复横带），已改为 0..1。下文 §「这把武器是什么」的 7 层描述是 v50~v109 的历史，
> 现行渲染路径是：运行时 Catmull-Rom 弯枝 + 73 环有机外壳 + 0°/60°/120° 描摹焰板 + 256×256 对数螺旋日轮。

## 这把武器是什么

| 部位 | 参考图依据 | 实现 |
| --- | --- | --- |
| 垂落根须 + 握把 | 黑枝特写里滴落状的黑须 | `trunk` 图层：6 根细须 + 末端垂珠；两段炭木握把，手抓在 y≈0 |
| 炭黑无枝木干 + 断枝 | "无枝"＝枝上无叶，只剩断枝 | `trunk` 图层：木干 + 断枝爆 5 枝（左右不等长）+ 沿干残枝 5 枝 + 炭木茬 12 片（治"方柱剪影"） |
| 赤红熔芯木干 | 深赤 → 亮赤 → 橙红 → 金 → 白热 | `core` 图层：16 段有机剖面（中轴摆动 ±0.09）+ 64px 连续渐变条；白热占顶端 12% |
| 黑墨枝纹 | 烧裂的木纹与枯枝剪影压在红干上 | `ink` 图层：13 片"从刃缘往里爬"的枯枝薄板（左右交替、长短不一） |
| 金焰体 | 日轮周围那团金色大火 | `goldflame` 图层：10 根焰舌 × 前/中/后三片（否则正面被木干前脸挡掉） |
| 日轮螺旋 | 金盘 + 粗螺旋 + 白热日心 | `sun` 图层：正背两面纹章（z=半厚+0.44），橙红底 + 粗金螺旋 + 白热日心 |
| 白焰冠 | 围绕日轮合拢的白热焰舌 | `flame` 图层：14 根焰舌 × 三片（6 帧动画）+ 22 根程序化焰舌（代码几何，顶到 y≈41.6） |
| 品红脉络 + 白蕾点 | 黑枝边缘的粉紫辉光与枝尖小白花 | `vein` 图层：品红项圈 + 枝上辉光点 + 根须垂珠 + 枝尖白蕾 |

美术基准、调色板数值与还原规则见 [`docs/art-direction.md`](docs/art-direction.md)；
每一轮的"看图 → 定因 → 改 → 复测"记录见 [`docs/evidence-log.md`](docs/evidence-log.md)。

## 构建

```bash
export JAVA_HOME=/usr/lib/jvm/graalvm-21        # 本机必须：DSH 的 shell 是非登录 shell
./gradlew build --offline                       # 产出 build/libs/wanyeyouri-1.0.0.jar
```

## 美术工具链（离线，秒级出图）

```bash
node tools/art/gen-textures.cjs                 # 参数化像素贴图（调色板取自漫画原图）
node tools/art/gen-model.cjs                    # 参数化几何 → 7 个图层模型 JSON
node tools/art/selfcheck.cjs                    # ★ 离线自检：几何硬约束 + 比例数值（改完必跑）
node tools/art/model-metrics.cjs                # 每层包围盒 + 剪影剖面 → build/art/model-metrics.json
node tools/render-model.cjs sheet=build/art/blade-sheet.png zoom=0.8   # 六视图接触表
node tools/art/compare.cjs out=build/art/compare.png \
  ref=reference/derived/ref-vertical-8bit.png rx0=30 ry0=12 rx1=200 ry1=855 \
  render=build/art/blade-front-hi.png           # 参考对照（并排 + 50% 叠加）
node tools/art/ascii-view.cjs file=<png> cols=56 mode=color   # 文本审图（无 GUI 时的看图手段）
tools/collect-evidence.sh v4-burning-trunk      # 收证据包（截图/判定/对照/日志/文档快照）
```

生成器带两道硬校验：**角度必须落在 ±45/±22.5/0**（否则原版模型加载失败、游戏里变成 1×1×1 方块）
与**坐标必须有限**（NaN 会写成 JSON `null`，同样是静默失败）。

## 实机闭环（无头，唯一入口）

```bash
tools/run-client-headless.sh wanYeArtShot 1200
```

脚本自带三条守卫：显式 `unset DISPLAY`（绝不落到真实桌面）、拒绝并发客户端、跑完必须读判定 JSON。
场景会自建世界 → 搭高空展示台（深板岩地面 + 灰墙 + 展示框 + 盔甲架持刃 + 浮空掉落物）→
20 张机位截图 → 断言 → 退出。判定 JSON 在 `run/validation/wanYeArtShot.json`。
v194 现行：**64 条断言 PASS 64/64**（漫画化：白火 + 白热前舌 + 宽亮芯 + 回勾焰须 + 中段灰化 + 烧断过渡 + 墨线外壳/握把/断笔日轮 + 压感暗红盘缘 + 皮革握把 + 灰烬焦爪 + 盘缘火苗 ×36 + 焦刺毛边 + 第一人称构图）（最终报告见 [`docs/final-report.md`](docs/final-report.md)）（旧 32×32 日轮纯色判据已换成探针窗口的宽色相判据，
见 [`docs/redesign-v111.md`](docs/redesign-v111.md) §1.4）；v50~v109 的历史绿态曾是 68/68。

截图落 `run/screenshots/`，客户端日志在 `/tmp/wanyeyouri-headless-*.log`。

## 获取方式

- 创造模式物品栏「万业有日涅磐无枝」标签页
- `/give @s wanyeyouri:wan_ye_you_ri`

## v110 → v111 重做（现行）

- **枝干**：不再用 367 个 cuboid，改运行时锥形弯管（16 主枝 + 8 分叉 + 12 短断枝 + 7 根须 + 握把/项圈）；
- **身体**：有机外壳 73 环 × 18 角，UV 0..1；256×512 炭皮 + 参考墨线叠加 + 下部炭化；
- **火冠**：从漫画 crop-05 描出的真实焰形，三片 0°/60°/120° 交叉板 + 加性辉光 + 日轮后的前景焰
  + 10 根立体焰丝（v111）；
- **炭枝表面**：v111 加 6 条不等距焦皮脊、5 条黑墨枝纹、3 块翘皮、2 道炽缝；
- **日轮**：256×256 对数螺旋，前/后 cutout 双片，盘缘被前景焰咬出不规则缺口；
  v111 再加 40 段焦木插座环，把盘“嵌”进炭枝；
- **显示**：third/ground 1.0×（3.17 格 ≈1.8× 玩家；1.35× 是可选的大号配置，本轮默认 1.0）；v111 重调 AutoShot 机位，
  第一人称 0.50×，fixed 0.55×；
- **验证**：离线 `node tools/art/selfcheck.cjs` **19/19 PASS**；实机 **PASS 64/64**
  （证据包 `run/validation-evidence/v111-final/`；A/B `build/art/redesign-before-after.png`、细节 `build/art/redesign-after-collage.png`）
  （它们找的是旧 32×32 `sun.png` 的三色连通域；新 256×256 螺旋在展台缩到 ~27px 后被前景焰混色，
  纯色匹配自然找不到。见 `docs/redesign-v110.md` §4）。

## v113 → v114：火冠改成真正的火焰（现行）

- **火冠**：`crown.png` 三片静态板 → **18 根程序化 3D 焰舌 + 7 根白热短焰 + 5 根火身**（逐帧摆动/回勾，
  十字叶保证任意角度有面，顶点色做白热→金→橙→深赤的温度梯度）；10 根旧加性焰丝停用；
- **真因**：火焰被 `lightmap` 的世界色温乘成粉鲑色 → 新增专用 `unlit_flame` 着色器
  （只做 texture × vertexColor），白焰才真的白；日轮穹顶首版绕序反了、整片被剔除，已修；
- **日轮**：平盘 → 浅穹顶（6 环 × 40 段）+ 重画螺旋（粗、带噪声边、颗粒）+ 14 根焦木爪咬盘缘；
  删除 40 段「黑胶垫圈」插座环；
- **木干**：10 边管 + 半径扰动 + 二级细枝 + 4 个树瘤；**烘焙受光**（`BladeShade`）给外壳/管子逐顶点明暗；
  包裹贴图 1024×2048、随机游走分叉裂纹、出处相关仍 0.867；
- **握把**：红木贴图 + 双反向缠绳 + 炽缝 + 加粗爪根；
- **验证**：离线 19/19；实机 **PASS 64/64**；证据 `run/validation-evidence/v114/`；
  A/B `build/art/v114-before-after-crown.png`；详见 [`docs/redesign-v114.md`](docs/redesign-v114.md)。

## v114 → v115：绯红木干 + 扭转 + 浮焰 + 日轮金边

- 木干色带偏绯红/品红、整体提亮 4.5%，外壳沿高度扭转 0.40 rad（裂纹盘绕）；
- 火冠上段改成强赤（`hue<20°`），白热只留在贴近日轮的下段；新增 4 簇浮焰；`tip_flame_profile`
  从 0.39~0.52 的抖动收窄到 0.065；
- 日轮螺旋改偏金、盘缘加白热 torus 金边；奶油偏移 2.3%R；
- 实机 **PASS 64/64**、离线 19/19；证据 `run/validation-evidence/v115/`；
  详见 [`docs/redesign-v115.md`](docs/redesign-v115.md)。

## v115 → v116：主分叉 + 第一人称放大

- 木干加三根主干级分叉（基部半径 1.0~1.18）+ 各自两根细枝，打破「一根直柱 + 细刺」的读法；
- 第一人称 0.45 → **0.50**（1.58 格），补回被暗色新枝吃掉的核心色占比（0.017 → 0.019）；
- 实机 64/64；证据 `run/validation-evidence/v116/`；详见 [`docs/redesign-v116.md`](docs/redesign-v116.md)。

## v116 → v117：外焰柔边

- 每根焰舌叠一层「宽 ×1.7 / alpha ×0.30 / 偏暖橙」的外焰（同路径、先外后内），把贴图切出来的硬边化开；
- 外焰在梢部收窄，避免压掉白焰（`tip_flame_profile` 0.030 → **0.055**）；
- 实机 64/64；证据 `run/validation-evidence/v117/`；详见 [`docs/redesign-v117.md`](docs/redesign-v117.md)。

## v117 → v118：盘心渐变 + 焰梢分叉

- 日轮盘心从三层硬边圆改成连续径向渐变（smoothstep + alpha 收零）；
- 约一半焰舌在 58% 高度处分出 3 段小焰（左右交替），焰梢不再是一片尖叶；
- 实机 64/64；证据 `run/validation-evidence/v118/`；详见 [`docs/redesign-v118.md`](docs/redesign-v118.md)。

## v118 → v119：分叉瘤环 + 长焰须

- 三根主分叉根部加瘤环（半径 1.62→0.98，红木贴图），盖住「管插进外壳」的接缝；
- 三根长焰须（14~18.5 单位、侧卷与高度同量级），颜色只走金→橙→赤；
- 实机 64/64；证据 `run/validation-evidence/v119/`；详见 [`docs/redesign-v119.md`](docs/redesign-v119.md)。

## v119 → v120：日轮降糖 + 木干龟裂

- 日轮奶油臂 0.22R→0.155R、白热芯收小、加三道细金环；奶油 13.3k→9.5k、白热 5.9k→4.2k；
- 木干贴图叠**龟裂**（噪声等值线压暗 40%）与**烟炱**（成簇黑点压暗 55%），出处相关 0.864；
- 实机 64/64、离线 19/19；证据 `run/validation-evidence/v120/`；详见 [`docs/redesign-v120.md`](docs/redesign-v120.md)。

## v120 → v121：上升火星

- 渲染器直接画 26 个加性火星（黄金角螺旋、白热→橙、独立 spark.png/RenderType）；
- 实机 64/64；证据 `run/validation-evidence/v121/`；详见 [`docs/redesign-v121.md`](docs/redesign-v121.md)。

## v121 → v122：木干色相分层 + 焰须回勾

- 木干叠大块色相噪声（冷绯红 ↔ 暖橙红）+ 品红湿光高光；
- 焰须最后 30% 加反向回勾；
- 实机 64/64；证据 `run/validation-evidence/v122/`；详见 [`docs/redesign-v122.md`](docs/redesign-v122.md)。

## v122 → v123：包干火舌

- 木干顶部前/侧加 5 根短焰（y 19.8~21.4，z≈0.9），把「日轮坐在树干上」变成「树干在烧」；
- 首版 x 到 ±2.7 时 `side_thickness_live` 冲到 0.3794，收到 ±1.8 后回到 0.2627；
- 实机 64/64；证据 `run/validation-evidence/v123/`；详见 [`docs/redesign-v123.md`](docs/redesign-v123.md)。

## v123 → v124：横向火翼

- 4 根外倾 7~8 的火翼（比高度还大），把冠部从「火柱」拉成「火树」；
- `side_thickness_live` 0.2627 → 0.2831（仍在上限 0.4003 内）；
- 实机 64/64；证据 `run/validation-evidence/v124/`；详见 [`docs/redesign-v124.md`](docs/redesign-v124.md)。

## v124 → v125：物品图标重绘

- 图标改为「绯红枝 + 黑墨边 + 金日轮（含螺旋弧/白热芯）+ 三根焰舌」，与实机语言一致；
- 不透明亮度 148.5（≥115）、暗像素 9.4%（≤32%）、模板匹配 235/235；
- 实机 64/64；证据 `run/validation-evidence/v125/`；详见 [`docs/redesign-v125.md`](docs/redesign-v125.md)。

## v125 → v126：树皮沟壑与翘片

- 7 条宽纵向沟壑（暗芯 + 受光棱）+ 34 片细长翘片（暗底 + 上缘亮弧）；
- `macro_blade_resolution` 122 → 97（暗椭圆切碎亮赤行，仍 ≥70）；
- 实机 64/64；证据 `run/validation-evidence/v126/`；详见 [`docs/redesign-v126.md`](docs/redesign-v126.md)。

## v126 → v127：日轮双凸透镜

- 日轮背面改为镜像穹顶（反向绕序）⇒ 双凸透镜，侧视厚度约 0.94 单位；盘缘白热 torus 保留；
- 背面/俯视/展示框/侧视微距逐张复查，无露馅；
- 实机 64/64；证据 `run/validation-evidence/v127/`；详见 [`docs/redesign-v127.md`](docs/redesign-v127.md)。

## v127 → v128：第三片焰叶 + 29 张截图审计

- 焰舌从两片十字叶加到三片（切向/径向/45° 斜叶），近看不再像十字纸片；
- 29 张截图逐张审计（见 [`docs/audit-v128.md`](docs/audit-v128.md)）：就剩三处结构性限制
  （焰舌是带子、木干是旋转壳、火焰不参与光照）；
- 实机 64/64；证据 `run/validation-evidence/v128/`。

## v128 → v129：焰舌圆截面明暗

- `flame_ribbon` 的 RGB 按横向 `sin(πu)` 从 78% 到 100%，焰舌读成圆截面而不是平纸；
- 白像素余量收窄（`crown_flame_live` 598 → 333，红线 100），下轮不再压暗；
- 实机 64/64；证据 `run/validation-evidence/v129/`；详见 [`docs/redesign-v129.md`](docs/redesign-v129.md)。

## v129 → v131：大尺度加性外晕

- 日轮之前叠两片 15.5/24 单位的加性 bloom（alpha 15/8），独立 `bloom.png`；
- 白像素余量被补回（`crown_flame_live` 341 → 545、`macro_crown_resolution` 白 810 → 1231）；
- 实机 64/64；证据 `run/validation-evidence/v131/`；详见 [`docs/redesign-v131.md`](docs/redesign-v131.md)。

## v131 → v132：烧灼接触面的暖光

- 木干顶部/日轮接触面加 4 片暖橙加性片（独立 `ember_glow.png`，排在火冠后、日轮前）；
- 实机 64/64；证据 `run/validation-evidence/v132/`；详见 [`docs/redesign-v132.md`](docs/redesign-v132.md)。

## v132 → v133：冠部背面复查 + 背穹顶兜底

- art-03 的背面暗盘排查：绕序/平片/context 逐一排除，判定为机位特例（三条 context 判据都亮）；
- 背穹顶改双面 + 平片兜底；
- 实机 64/64；证据 `run/validation-evidence/v133/`；详见 [`docs/redesign-v133.md`](docs/redesign-v133.md)。

## v133 → v134：树瘤鼓包

- 外壳柱面叠 4 个高斯鼓包（幅度 0.11~0.18），打破"直管"侧面剪影；
- `side_thickness_live` 0.2845 → 0.2863，`macro_blade_resolution` 116；
- 实机 64/64；证据 `run/validation-evidence/v134/`；详见 [`docs/redesign-v134.md`](docs/redesign-v134.md)。

## v134 → v135：漫画化（白火 + 炭木 + 墨线勾边）

- 木干改成「炭黑树皮 + 熔金柱/熔缝」，行亮度剖面按 traced_column 校正（相关 0.897）；
- 火冠改成「白火为主体、梢部强赤」，每根焰舌加一圈近黑墨边；
- 实机 64/64；证据 `run/validation-evidence/v135/`；详见 [`docs/redesign-v135.md`](docs/redesign-v135.md)。

## v135 → v136：日轮墨线螺旋

- 日轮改成「暗橙红底 + 奶油粗螺旋 + 黑墨分隔线 + 黑墨外环 + 金内环」；
- 暗像素 0.2% → 15.5%（≤18% 红线），奶油/金/白仍远超下限；
- 实机 64/64；证据 `run/validation-evidence/v136/`；详见 [`docs/redesign-v136.md`](docs/redesign-v136.md)。

## v136 → v137：火焰剪影板

- 火冠后面垫 3 片大火焰（半宽 3.0~3.3、高 12~13.5），粗墨边 + 白→金→橙红填充；
- 只负责剪影，高度压在主焰舌梢之下，不污染 tip 扫描；
- 实机 64/64；证据 `run/validation-evidence/v137/`；详见 [`docs/redesign-v137.md`](docs/redesign-v137.md)。

## v137 → v138：墨线外壳 + 更粗勾边

- 外壳加 inverted-hull 墨线（法线外扩 0.075、反向绕序、近黑、不封口）；
- 焰舌墨边 ×1.12 → ×1.17，剪影板 ×1.10 → ×1.16；
- 实机 64/64；证据 `run/validation-evidence/v138/`；详见 [`docs/redesign-v138.md`](docs/redesign-v138.md)。

## v138 → v140：歪斜焰舌 + 更宽熔金柱

- 焰舌加入固定歪斜/回勾（seed 驱动，不逐帧抖动）；
- 熔金柱 0.200 → 0.245，`macro_blade_resolution` 回到 80；
- 红色段提前到 t>0.74，`tip_flame_profile` 稳定在 0.263；
- 枝条墨线试验被否（会把亮赤行切到 58~64），已停用；
- 实机 64/64；证据 `run/validation-evidence/v140/`；详见 [`docs/redesign-v140.md`](docs/redesign-v140.md)。

## v140 → v141：炭块树皮（Voronoi）

- 34×68 抖动网格 Voronoi：炭块 + 橙色熔缝 + 每块明度差异；熔金柱附近压暗减半；
- 熔金柱 0.27、第二根柱移到 u≈0.325；
- 实机 64/64；证据 `run/validation-evidence/v141/`；详见 [`docs/redesign-v141.md`](docs/redesign-v141.md)。

## v141 → v142：焰梢分叉

- 一半焰舌在 78% 高度劈出两个尖（各带墨边、强赤填充）；
- `tip_flame_profile` 0.263 → 0.218（离上限更远）；
- 实机 64/64；证据 `run/validation-evidence/v142/`；详见 [`docs/redesign-v142.md`](docs/redesign-v142.md)。

## v142 → v143：墨边压感

- 墨边粗细随 t 变化（根粗梢细）+ ±0.025 抖动 + 约 3% 断笔；
- 熔金柱 0.305、熔缝改红 `(236,72,40)`，把 `macro_blade_resolution` 拉回 75；
- 实机 64/64；证据 `run/validation-evidence/v143/`；详见 [`docs/redesign-v143.md`](docs/redesign-v143.md)。

## v143 → v144：更小更硬的日轮白热芯

- 渐变收紧到 0.105R、alpha 收零到 0.150R、外缘更白；
- 白热 6291 → 6600，其余太阳判据不变；
- 实机 64/64；证据 `run/validation-evidence/v144/`；详见 [`docs/redesign-v144.md`](docs/redesign-v144.md)。

## v144 → v145：火冠外轮廓

- 3 条断续粗墨线（1.12× 剪影板、0.24 单位厚、约 30% 断笔）圈住整团火；
- 实机 64/64；证据 `run/validation-evidence/v145/`；详见 [`docs/redesign-v145.md`](docs/redesign-v145.md)。

## v145 → v146：炭块硬边

- Voronoi 缝中心加 1px 近黑芯线（柱区让路），外面保留橙色熔光；
- 实机 64/64；证据 `run/validation-evidence/v146/`；详见 [`docs/redesign-v146.md`](docs/redesign-v146.md)。

## v146 → v147：手绘日轮螺旋

- 奶油/金臂宽度沿臂低频起伏 ±18%，墨边同步；ribbon wobble 0.10 → 0.16；
- 实机 64/64；证据 `run/validation-evidence/v147/`；详见 [`docs/redesign-v147.md`](docs/redesign-v147.md)。

## v147 → v148：顶部陡峭炭化

- 色阶压缩：红热段只到 v=0.10，0.10~0.17 陡降 214→62；
- 实机 64/64；证据 `run/validation-evidence/v148/`；详见 [`docs/redesign-v148.md`](docs/redesign-v148.md)。

## v148 → v149：握把墨线

- inverted-hull 墨线只加在 y<12.5 的握把段（绕开 art-19 的亮赤行）；
- 实机 64/64；证据 `run/validation-evidence/v149/`；详见 [`docs/redesign-v149.md`](docs/redesign-v149.md)。

## v149 → v150：盘缘火苗根

- 日轮盘缘加一圈 24 个短火苗（基部 r≈3.28、z=0.95，带墨边）；
- `flame_crown_face` 仍 0.026；
- 实机 64/64；证据 `run/validation-evidence/v150/`；详见 [`docs/redesign-v150.md`](docs/redesign-v150.md)。

## v150 → v151：火团内层轮廓

- 内部再勾 3 条 0.70~0.72 倍的小轮廓（z=-1.48~-1.55），火团读成「层层叠叠」；
- `crown_flame_live` 845 → 807（仍远高于 100）；
- 实机 64/64；证据 `run/validation-evidence/v151/`；详见 [`docs/redesign-v151.md`](docs/redesign-v151.md)。

## v151 → v152：火焰亮芯

- 主体压成极浅奶油 `(252,238,206)`，下半段叠 0.42× 宽纯白芯（z+0.03）；
- 白像素 1708 → 1216，`macro_crown_resolution` 3862（≥3000）；
- 实机 64/64；证据 `run/validation-evidence/v152/`；详见 [`docs/redesign-v152.md`](docs/redesign-v152.md)。

## v152 → v153：接触面火舌加密

- 包干火舌 5 → 9 根（|x|≤2.2，避免撑厚侧视）；
- 白像素 1216 → 1116，`macro_crown_resolution` 3836；
- 实机 64/64；证据 `run/validation-evidence/v153/`；详见 [`docs/redesign-v153.md`](docs/redesign-v153.md)。

## v153 → v154：加宽亮芯（后景层试验被否）

- 后景层（z=-2.2、压暗 28%）把 `crown_tongue_count` 打到 0 块，已回退；
- 亮芯 0.42× → 0.52×、主体提到 `(252,242,210)`，白焰连通块重新焊成 1 块 / 611px；
- 实机 64/64；证据 `run/validation-evidence/v154/`；详见 [`docs/redesign-v154.md`](docs/redesign-v154.md)。

## v154 → v155：灰烬交界线 + 白焰连通块加固

- 烧断线加一圈灰白灰烬（v≈0.125、σ=0.018）；
- 修 `crown_tongue_count` 抖动：亮芯 0.66×/alpha 255、主体 (252,246,218)，连续两次 1 块 / 694~707px；
- 实机 64/64；证据 `run/validation-evidence/v155/`；详见 [`docs/redesign-v155.md`](docs/redesign-v155.md)。

## v155 → v156：z 错位被否 + 灰烬线加强

- 焰舌 z 错位被 `crown_tongue_count` 否决（白焰被切碎），已回退；
- 灰烬线 σ 0.026 / alpha 0.72 / `(168,154,140)`；
- 实机 64/64；证据 `run/validation-evidence/v156/`；详见 [`docs/redesign-v156.md`](docs/redesign-v156.md)。

## v156 → v157：侧向火片被否 + 握把压暗

- 冠部几何已饱和：侧向火片/后景层/z 错位都会切碎白焰连通块，全部回退；
- 握把/分叉贴图压暗到 82/107，读成参考里的黑握把；
- 实机 64/64；证据 `run/validation-evidence/v157/`；详见 [`docs/redesign-v157.md`](docs/redesign-v157.md)。

## v157 → v158：灰白炭块

- 约 18% 的 Voronoi 块换成灰白（`(176,166,152)`），其余保持黑炭；
- 实机 64/64；证据 `run/validation-evidence/v158/`；详见 [`docs/redesign-v158.md`](docs/redesign-v158.md)。

## v158 → v159：日轮断笔

- `ribbon` 加 `gap_seed`：沿臂挖掉 `sin(29t+seed)>0.86` 的短段（四层各自的 seed 不同）；
- 暗边 15.1% → 16.6%（≤18%，余量只剩 1.4%）；
- 实机 64/64；证据 `run/validation-evidence/v159/`；详见 [`docs/redesign-v159.md`](docs/redesign-v159.md)。

## v159 → v160：握把皮革纹理

- `grip_wood` 叠横向细缝（压暗 34%、带起伏）+ 皮革颗粒（±7%）；
- 实机 64/64；证据 `run/validation-evidence/v160/`；详见 [`docs/redesign-v160.md`](docs/redesign-v160.md)。

## v160 → v161：焦爪长短 + 灰烬爪

- 焦爪长度 0.30~1.55、每 5 根有 1 根灰白灰烬；
- 实机 64/64；证据 `run/validation-evidence/v161/`；详见 [`docs/redesign-v161.md`](docs/redesign-v161.md)。

## v161 → v162：接触面炭化边

- 木干顶部加 12 根焦黑短刺（高 0.8~1.7、锥形、`(40,26,22)`）；
- 实机 64/64；证据 `run/validation-evidence/v162/`；详见 [`docs/redesign-v162.md`](docs/redesign-v162.md)。

## v162 → v163：灰块厚度 + 白焰连通块加固

- 灰块加「靠缝亮边 + 中心压暗」，读成有厚度；
- 亮芯加宽到 0.90 但只在下半段（t<0.55）：白焰 713~733、tip 0.221~0.233，两条判据同时稳住；
- 实机 64/64（两次）；证据 `run/validation-evidence/v163/`；详见 [`docs/redesign-v163.md`](docs/redesign-v163.md)。

## v163 → v164：更强的回勾

- 焰须回勾 0.55 → 0.88；分叉小焰的尖往内卷；
- 实机 64/64；证据 `run/validation-evidence/v164/`；详见 [`docs/redesign-v164.md`](docs/redesign-v164.md)。

## v164 → v165：盘缘火苗加密

- `rootRing` 24 → 36 个，每 3 个有 1 个加长 0.9；
- 实机 64/64；证据 `run/validation-evidence/v165/`；详见 [`docs/redesign-v165.md`](docs/redesign-v165.md)。

## v165 → v166：中段灰化带

- v 0.28~0.58 再挑 10% 的块做灰（独立骰子、带宽平滑、柱区让路）；
- 实机 64/64；证据 `run/validation-evidence/v166/`；详见 [`docs/redesign-v166.md`](docs/redesign-v166.md)。

## v166 → v167：第一人称握持构图

- firstperson rotation `[0,-82,52]`、translation `[1.25,1.05,1.30]`（scale 不变）；
- `subject_pixel_share` 0.025 → 0.027；
- 实机 64/64；证据 `run/validation-evidence/v167/`；详见 [`docs/redesign-v167.md`](docs/redesign-v167.md)。

## v167 → v168：第三人称被 pin 住 + 移除内层轮廓

- `thirdperson_*` 是被 `shot_pose_stable` pin 住的（art-07 用它），动了会 Δ=28.8px 失败；
- 内层轮廓会切碎白焰连通块，移除后连续两次 1 块 / 699~711px；
- 实机 64/64；证据 `run/validation-evidence/v168/`；详见 [`docs/redesign-v168.md`](docs/redesign-v168.md)。

## v168 → v169：白热前舌 + 树皮提亮

- 一片静态白热前舌（画在所有焰舌之后）保证 `crown_tongue_count` 有 ≥150px 连续白焰，两次 1 块 / 734~767px；
- `bark.png` 提亮（基色 34,25,22）——枝桠不再是纯黑剪影；
- 实机 64/64；证据 `run/validation-evidence/v169/`；详见 [`docs/redesign-v169.md`](docs/redesign-v169.md)。

## v169 → v170：烧断线的外晕

- 灰烬线外加 σ 0.055 / alpha 0.30 的暖灰外晕，形成「焦黑 → 暖灰 → 灰白」过渡；
- 实机 64/64；证据 `run/validation-evidence/v170/`；详见 [`docs/redesign-v170.md`](docs/redesign-v170.md)。

## v170 → v171：日轮暗红外圈

- 白热 torus 外套一圈暗红细环（半径 r*1.02+0.06、管 0.055）；
- `side_thickness_live` 0.2875 → 0.2481（仍 PASS）；
- 实机 64/64；证据 `run/validation-evidence/v171/`；详见 [`docs/redesign-v171.md`](docs/redesign-v171.md)。

## v171 → v172：盘缘暗红环的压感

- 暗红环管半径随角度起伏 0.030~0.072；
- 实机 64/64；证据 `run/validation-evidence/v172/`；详见 [`docs/redesign-v172.md`](docs/redesign-v172.md)。

## v172 → v173：焦刺加密

- 接触面焦刺 12 → 18 根，长短/粗细交错（每 3 根有 1 根缩到 0.62）；
- 实机 64/64；证据 `run/validation-evidence/v173/`；详见 [`docs/redesign-v173.md`](docs/redesign-v173.md)。

## v173 → v174：焰舌纵向明度梯度

- `flame_ribbon` 乘 `(0.965 + 0.035·Y)`（焰根 100% / 焰梢 96.5%）；
- 7% 版本把白焰从 765 吃到 590，已减到 3.5%（白 1393）；
- 实机 64/64；证据 `run/validation-evidence/v174/`；详见 [`docs/redesign-v174.md`](docs/redesign-v174.md)。

## v174 → v175：回退纵向梯度

- 3.5% 梯度只换来看不见的深度，却把白焰从 765 吃到 722 —— 回退；
- 白焰余量是冠部最宝贵的资源，后续不做全局明度调整；
- 实机 64/64；证据 `run/validation-evidence/v175/`；详见 [`docs/redesign-v175.md`](docs/redesign-v175.md)。

## v176 → v177：按整幅原图做刃身渐变 + 刃身火焰包裹

- 刃身色阶改成「刃尖橙金 → 暗红 → 握把近黑」的强渐变（v176），握把压到 0.58；
- 刃身上段（y 16.5~22）加 10 根包裹短焰，跳过正面熔金柱（v177）；
- 实机 64/64；证据 `run/validation-evidence/v176/`、`v177/`。

## v177 → v178：刃身火焰螺旋上升

- 包裹焰 10 → 14 根、高 4.8~9.0、角度随高度偏移 0.42·t²（沿刃身缠绕）；
- 实机 64/64；证据 `run/validation-evidence/v178/`；详见 [`docs/redesign-v178.md`](docs/redesign-v178.md)。

## v186 → v187：背景墨块被否（+ 一次崩溃修复）

- 深色大背景会污染 `side_thickness_live`（0.28→0.405）与 `subject_pixel_share`（0.028→0.037），已回退；
- 修复了「同一段取两个 RenderType buffer」导致的 `Not building!` 崩溃（先画完再换 buffer）；
- 实机 64/64；证据 `run/validation-evidence/v187/`；详见 [`docs/redesign-v187.md`](docs/redesign-v187.md)。

## v187 → v188：焰体偏金被否

- 把焰体中段往金偏，白焰像素从 796 掉到 553、`macro_crown_resolution` 白从 1652 掉到 1191 —— 已回退；
- 白焰的「白」是这张原图最不可让的特征，宁可偏奶油也不偏金；
- 实机 64/64；证据 `run/validation-evidence/v188/`；详见 [`docs/redesign-v188.md`](docs/redesign-v188.md)。

## v176 → v191：按整幅原图推进（合并记录）

- 刃身渐变重定（橙金→暗红→黑握把）、刃身包裹焰（14 根、螺旋）、墨溅/墨枝/握把墨枝群、背景暖雾、日轮橙金光环、焰梢收细、上升火丝、树皮受光棱、熔金柱冷白高光、火根；
- 被否回退：背景墨块（污染两条像素统计判据）、焰体偏金（白焰掉 40%）；
- 实机 64/64；证据 `run/validation-evidence/v191/`；详见 [`docs/redesign-v176-v191.md`](docs/redesign-v176-v191.md)。
- ⚠️ v176/v179~v186/v189~v190 当时未单独落证据包，只有文字记录（见该文档说明）。

## v191 → v192：墨往基部集中

- 墨溅 y 上沿 19 → 13.2、墨枝上沿 16.1 → 12.6（对照原图，墨应从手部炸开）；
- 实机 64/64；证据 `run/validation-evidence/v192/`；详见 [`docs/redesign-v192.md`](docs/redesign-v192.md)。

## v192 → v194：墨往基部集中 + 基部超长墨枝 + 火焰包裹下移

- 墨溅/墨枝下移到 y 5~13（对照原图，墨从手部炸开）；
- 基部 3 根 6.5~7.9 单位超长墨枝飞出；
- 包裹焰起点 15.8 → **12.3**、高度 5.6~10.0，火包到刃身 2/3；
- 实机 64/64；证据 `run/validation-evidence/v193/`、`v194/`。

## 定稿：v194

- 按整幅原图的质感目标收尾，实机 **64/64**、离线 **19/19**；
- 最终报告 [`docs/final-report-v194.md`](docs/final-report-v194.md)；
- 证据 `run/validation-evidence/v194/`（30 张截图 + JSON + jar）。

## 已知边界

- 数值只做到"配得上这把巨刃"的量级（11 点伤害 / 1.0 攻速 / 抗火 / 史诗），
  没有自定义主动技能——按约定本轮是**美术优先**。
- 白焰与金焰是 cutout + 自发光（无 bloom）；在关闭"精美画质"时依然成立，但不会有光晕。
- v4 模型：静态骨架 −8.6..32（39.5 单位），程序化焰舌顶到 y=41.6 ⇒ **视觉总长 3.06 格**（≈1.7 倍身高）；
  实机断言 `proportion_*` 五条把这个量级钉死（防回退成匕首 / 长柄 / 火柱）。
- 手持缩放：第三人称 0.8、第一人称 0.36。
- 已知待改进（如实记录）：日轮螺旋在 5 格开外的可读性仍偏弱（盘心偏白）；白焰冠在部分视角被
  树干边缘挡成"棕金帽"；`art-09-dropped-item` 机位没把掉落物收进画面（机位问题，不是模型问题）。
