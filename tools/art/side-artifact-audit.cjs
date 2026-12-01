'use strict';
/**
 * v63 side-artifact-audit —— 「侧视拼板感」的口径化报告（**只报数，不出 PASS/FAIL**）。
 *
 * 背景（用户 2026-09-27："这轮你得解决侧边的我不知道怎么描述这个现象"，并附 402×272 侧视裁剪）：
 * 判读结论 = 冠部→上段柱体的**侧面**读成"一摞错开的平板 + 横插纯黑直棒"，四个可量信号：
 *   A 黑杆   = 实心近黑细长块（fill 高、细长比大）；
 *   B 暗缝   = 红体内部整行变暗的横缝；
 *   C 平色/台阶 = 大块同色平色（红族）+ 逐行轮廓跳变；
 *   D 晕开   = 侧面贴图沿轴被整流拉伸的倍率（traced_side 像素/单位）。
 *
 * 口径分三层，全部可复测：
 *   [几何] 直接读 models/item/blade/*.json —— core 段数 / 边界暴露面 / 台阶幅度 / 黑质杆状元素；
 *   [贴图] 直接读 textures/item/blade/*.png —— core 平色最长游程 / bark 黑度 / traced_side 拉伸倍率；
 *   [实机] 读 run/screenshots/*.png（可选）—— A/B/C 三项像素信号。
 *
 * 用法：
 *   node tools/art/side-artifact-audit.cjs                     # 几何 + 贴图
 *   node tools/art/side-artifact-audit.cjs live=1              # 再加实机像素信号
 *   node tools/art/side-artifact-audit.cjs out=build/art/v63-side-baseline.json
 */
const fs = require('fs');
const path = require('path');
const { decodePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }
const P = (p) => path.resolve(ROOT, p);
const MODEL_DIR = args.models || 'src/main/resources/assets/wanyeyouri/models/item/blade';   // models=<dir> 可审归档基线（build/art/baseline-*/blade-models）
const TEX_DIR = 'src/main/resources/assets/wanyeyouri/textures/item/blade';

const loadModel = (n) => JSON.parse(fs.readFileSync(P(path.join(MODEL_DIR, n + '.json')), 'utf8'));
const boxOf = (e) => ({
  x0: Math.min(e.from[0], e.to[0]), x1: Math.max(e.from[0], e.to[0]),
  y0: Math.min(e.from[1], e.to[1]), y1: Math.max(e.from[1], e.to[1]),
  z0: Math.min(e.from[2], e.to[2]), z1: Math.max(e.from[2], e.to[2]),
  faces: e.faces || {},
});
const texOf = (e) => {
  const u = new Set();
  for (const f of Object.values(e.faces || {})) if (f && f.texture) u.add(String(f.texture).replace('#', ''));
  return [...u];
};
const r3 = (v) => Math.round(v * 1000) / 1000;

/* ---------------------------------------------------------------- 几何层 */
function geometry() {
  const core = loadModel('core');
  const trunk = loadModel('trunk');
  const crown = loadModel('crownstatic');

  // core 段：只取"轮廓驱动的段盒"（north/south 用 #traced 的那些；中轴芯线/焦黑环不算段），
  // 按 y 排序，统计"边界暴露"（相邻段的 hw/hz 有台阶 ⇒ 露 up/down 平色面 = 板沿）
  const isSeg = (e) => Object.values(e.faces || {}).some((f) => f && String(f.texture) === '#traced');
  const segs = core.elements.filter(isSeg).map(boxOf).sort((a, b) => a.y0 - b.y0);
  let exposed = 0, maxHwStep = 0, sumHwStep = 0, gapMax = 0, exposedBig = 0;
  const steps = [];
  for (let i = 0; i + 1 < segs.length; i++) {
    const a = segs[i], b = segs[i + 1];
    const hwA = (a.x1 - a.x0) / 2, hwB = (b.x1 - b.x0) / 2;
    const hzA = (a.z1 - a.z0) / 2, hzB = (b.z1 - b.z0) / 2;
    const dHw = Math.abs(hwA - hwB), dHz = Math.abs(hzA - hzB);
    const gap = b.y0 - a.y1; // >0 = 两段之间有空隙（露面）；<0 = 重叠（藏面）
    sumHwStep += dHw; maxHwStep = Math.max(maxHwStep, dHw); gapMax = Math.max(gapMax, gap);
    if (gap > -0.02 || dHw > 0.02 || dHz > 0.02) exposed++;
    if (dHw > 0.10) exposedBig++;
    steps.push({ i, gap: r3(gap), dHw: r3(dHw), dHz: r3(dHz) });
  }
  // ★ v64：**鳍/尖刺**口径 —— 某段宽 vs 邻域(±2 段)中位宽偏离 >0.5 单位就记一片"鳍"。
  //   用户那张裁剪的侧边读成"一摞平板"，实机 art-19/art-24 放大能看到一排锯齿状尖鳍：
  //   真因 = trace 的 redRun 每带取"带内最宽行" ⇒ 单行离群把整带撑宽 ⇒ 段宽尖刺 ×
  //   木干 7~8 单位的 z 厚度 = 一块露出来的平板（合起来就是"拼板/锯齿"）。
  const wsAll = segs.map((s) => s.x1 - s.x0);
  let fins = 0, finList = [];
  for (let i = 0; i < wsAll.length; i++) {
    const win = wsAll.slice(Math.max(0, i - 2), Math.min(wsAll.length, i + 3)).slice().sort((a, b) => a - b);
    const med = win[Math.floor(win.length / 2)];
    if (Math.abs(wsAll[i] - med) > 0.5) { fins++; finList.push({ y: r3(segs[i].y0), w: r3(wsAll[i]), med: r3(med) }); }
  }

  // 黑质（bark/branch/cut/root 走 trunk.png 深色瓦片）元素：杆状签名 = 最短边 ≤0.35 且 最长边 ≥1.2
  const darkTex = new Set(['bark', 'branch', 'cut', 'root']);
  let darkCount = 0, rods = 0;
  const rodList = [];
  for (const e of trunk.elements) {
    const t = texOf(e);
    if (!t.some((n) => darkTex.has(n))) continue;
    darkCount++;
    const b = boxOf(e);
    const d = [b.x1 - b.x0, b.y1 - b.y0, b.z1 - b.z0].sort((p, q) => p - q);
    if (d[0] <= 0.35 && d[2] >= 1.2) { rods++; rodList.push({ y: r3((b.y0 + b.y1) / 2), d: d.map(r3), tex: t.join('+') }); }
  }

  const crownEls = crown.elements.map(boxOf);
  const crownFlat = crownEls.filter((b) => (b.z1 - b.z0) <= 0.4).length;

  return {
    核心段数: segs.length,
    边界暴露面: exposed,
    边界暴露占比: r3(exposed / Math.max(1, segs.length - 1)),
    台阶幅度_平均: r3(sumHwStep / Math.max(1, segs.length - 1)),
    台阶幅度_最大: r3(maxHwStep),
    明显台阶_大于0点10: exposedBig,
    鳍数_宽偏离邻域中位大于0点5: fins,
    鳍样本: finList.slice(0, 6),
    zWisps根数: (() => { try { return loadModel('trunk').elements.filter((e) => Object.values(e.faces || {}).some((f) => f && String(f.texture) === '#flame')).length; } catch (e) { return null; } })(),
    段间最大空隙: r3(gapMax),
    trunk元素总数: trunk.elements.length,
    黑质元素数: darkCount,
    黑质杆状元素数: rods,
    杆状样本: rodList.slice(0, 8),
    crownstatic元素数: crownEls.length,
    crownstatic薄片数_z展宽小于0点4: crownFlat,
  };
}

/* ---------------------------------------------------------------- 贴图层 */
function textures() {
  const core = decodePNG(P(path.join(TEX_DIR, 'core.png')));
  const trunk = decodePNG(P(path.join(TEX_DIR, 'trunk.png')));
  const side = decodePNG(P(path.join(TEX_DIR, 'traced_side.png')));
  const px = (img, x, y) => { const i = (y * img.width + x) * 4; return [img.data[i], img.data[i + 1], img.data[i + 2], img.data[i + 3]]; };
  const lum = (p) => 0.299 * p[0] + 0.587 * p[1] + 0.114 * p[2];

  // core 平色游程：取"赤脊"列（u=6..18 的中线 u=12）沿 v 扫，统计最长同色游程 + 该列亮度标准差
  const col = 12;
  let run = 0, best = 0, prev = null, sum = 0, n = 0, sum2 = 0;
  const hist = new Map();
  for (let y = 0; y < core.height; y++) {
    const p = px(core, col, y);
    const key = p[0] + ',' + p[1] + ',' + p[2];
    hist.set(key, (hist.get(key) || 0) + 1);
    if (key === prev) run++; else run = 1;
    best = Math.max(best, run); prev = key;
    const l = lum(p); sum += l; sum2 += l * l; n++;
  }
  const mean = sum / n, sd = Math.sqrt(Math.max(0, sum2 / n - mean * mean));
  const top = [...hist.entries()].sort((a, b) => b[1] - a[1]).slice(0, 3).map(([k, v]) => `${k} ${(100 * v / core.height).toFixed(0)}%`);

  // bark 瓦片（trunk.png 左上 16×16）：黑度
  let barkMean = 0, barkN = 0, barkBlack = 0;
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) { const p = px(trunk, x, y); const l = lum(p); barkMean += l; barkN++; if (l < 24) barkBlack++; }
  barkMean /= barkN;

  // traced_side 拉伸倍率：贴图 v 像素 / 模型单位（core 的 east/west 面 v 跨度 0..64 ↔ y 跨度）
  const coreModel = loadModel('core');
  const ys = coreModel.elements.map((e) => [Math.min(e.from[1], e.to[1]), Math.max(e.from[1], e.to[1])]);
  const yLo = Math.min(...ys.map((a) => a[0])), yHi = Math.max(...ys.map((a) => a[1]));
  const spanUnits = yHi - yLo;
  return {
    core贴图: `${core.width}x${core.height}`,
    赤脊列最长同色游程_px: best,
    赤脊列同色游程占高比: r3(best / core.height),
    赤脊列亮度标准差: r3(sd),
    赤脊列主色: top,
    bark瓦片平均亮度: r3(barkMean),
    bark瓦片近黑像素占比: r3(barkBlack / barkN),
    traced_side贴图: `${side.width}x${side.height}`,
    侧面贴图纵向像素每单位: r3(side.height / spanUnits),
    侧面覆盖模型高度单位: r3(spanUnits),
  };
}

/* ---------------------------------------------------------------- 实机像素层 */
function liveMetrics(file) {
  const img = decodePNG(P(file));
  const W = img.width, H = img.height, GUI_Y = H - 90; // 排除物品栏
  const px = (x, y) => { const i = (y * W + x) * 4; return [img.data[i], img.data[i + 1], img.data[i + 2]]; };
  const lum = (p) => 0.299 * p[0] + 0.587 * p[1] + 0.114 * p[2];
  const isRed = (p) => p[0] > 90 && p[0] > p[1] + 30 && p[0] > p[2] + 30;
  const isDark = (p) => lum(p) < 60;

  // A 黑杆：近黑连通块，细长比大、fill 高，且四周（bbox 外扩 2px）多为亮像素（=在武器上，不是背景/墙）
  const mask = new Uint8Array(W * H);
  for (let y = 0; y < GUI_Y; y++) for (let x = 0; x < W; x++) if (isDark(px(x, y))) mask[y * W + x] = 1;
  const lab = new Int32Array(W * H).fill(-1);
  let bars = 0, barPx = 0; const barList = [];
  for (let i = 0; i < W * GUI_Y; i++) {
    if (!mask[i] || lab[i] >= 0) continue;
    const id = bars + barList.length, q = [i]; lab[i] = 1;
    let n = 0, x0 = 1e9, x1 = -1, y0 = 1e9, y1 = -1;
    while (q.length) {
      const k = q.pop(), x = k % W, y = (k - x) / W;
      n++; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
      for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        const nx = x + dx, ny = y + dy;
        if (nx < 0 || ny < 0 || nx >= W || ny >= GUI_Y) continue;
        const k2 = ny * W + nx;
        if (mask[k2] && lab[k2] < 0) { lab[k2] = 1; q.push(k2); }
      }
    }
    const w = x1 - x0 + 1, h = y1 - y0 + 1, aspect = Math.max(w, h) / Math.max(1, Math.min(w, h)), fill = n / (w * h);
    if (aspect < 4 || fill < 0.85 || Math.min(w, h) < 8 || n < 80) continue;
    // 外圈亮度：亮 ≥ 45% ⇒ 判为"压在武器上的黑杆"
    let bright = 0, tot = 0;
    for (let x = x0 - 2; x <= x1 + 2; x++) for (const y of [y0 - 2, y1 + 2]) { if (x < 0 || y < 0 || x >= W || y >= GUI_Y) continue; tot++; if (lum(px(x, y)) > 90) bright++; }
    for (let y = y0; y <= y1; y++) for (const x of [x0 - 2, x1 + 2]) { if (x < 0 || y < 0 || x >= W || y >= GUI_Y) continue; tot++; if (lum(px(x, y)) > 90) bright++; }
    if (tot && bright / tot >= 0.45) { bars++; barPx += n; barList.push({ n, bbox: [x0, y0, w, h], ang: r3((Math.atan2(0, 1) * 180) / Math.PI), aspect: r3(aspect), fill: r3(fill) }); }
  }

  // C1 平色大块：16 级量化后的同色连通块（红族、面积 ≥ 400px）
  const qbin = new Int32Array(W * GUI_Y);
  for (let y = 0; y < GUI_Y; y++) for (let x = 0; x < W; x++) { const p = px(x, y); qbin[y * W + x] = ((p[0] >> 4) << 8) | ((p[1] >> 4) << 4) | (p[2] >> 4); }
  const seen = new Uint8Array(W * GUI_Y);
  let flatBlocks = 0, flatMax = 0, flatPx = 0; const flatTop = [];
  for (let i = 0; i < W * GUI_Y; i++) {
    if (seen[i]) continue;
    const key = qbin[i], q = [i]; seen[i] = 1;
    let n = 0, x0 = 1e9, x1 = -1, y0 = 1e9, y1 = -1, rs = 0, gs = 0, bs = 0;
    while (q.length) {
      const k = q.pop(), x = k % W, y = (k - x) / W;
      n++; const p = px(x, y); rs += p[0]; gs += p[1]; bs += p[2];
      x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
      for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
        const nx = x + dx, ny = y + dy;
        if (nx < 0 || ny < 0 || nx >= W || ny >= GUI_Y) continue;
        const k2 = ny * W + nx;
        if (!seen[k2] && qbin[k2] === key) { seen[k2] = 1; q.push(k2); }
      }
    }
    if (n < 400) continue;
    const c = [rs / n, gs / n, bs / n];
    if (!isRed(c)) continue;
    flatBlocks++; flatPx += n; flatMax = Math.max(flatMax, n);
    flatTop.push({ n, bbox: [x0, y0, x1 - x0 + 1, y1 - y0 + 1], rgb: c.map((v) => Math.round(v)) });
  }
  flatTop.sort((a, b) => b.n - a.n);

  // B 暗缝行 + C2 边界跳变（在红体掩膜内）
  const red = new Uint8Array(W * GUI_Y);
  for (let y = 0; y < GUI_Y; y++) for (let x = 0; x < W; x++) if (isRed(px(x, y))) red[y * W + x] = 1;
  const rows = [];
  for (let y = 0; y < GUI_Y; y++) { let lo = -1, hi = -1, n = 0; for (let x = 0; x < W; x++) if (red[y * W + x]) { if (lo < 0) lo = x; hi = x; n++; } rows.push({ y, lo, hi, n }); }
  let jumps = 0, rowPairs = 0, seams = 0;
  for (let y = 1; y < GUI_Y; y++) {
    const a = rows[y - 1], b = rows[y];
    if (a.n < 40 || b.n < 40) continue;
    rowPairs++;
    if (Math.abs(b.lo - a.lo) >= 2 || Math.abs(b.hi - a.hi) >= 2) jumps++;
  }
  for (let y = 4; y < GUI_Y - 4; y++) {
    const r = rows[y]; if (r.n < 40) continue;
    let s = 0, n = 0;
    for (let x = r.lo; x <= r.hi; x++) if (red[y * W + x]) { s += lum(px(x, y)); n++; }
    if (!n) continue;
    const m = s / n;
    let sN = 0, nN = 0;
    for (let d = -4; d <= 4; d++) { if (!d) continue; const rr = rows[y + d]; if (rr.n < 40) continue; for (let x = rr.lo; x <= rr.hi; x++) if (red[(y + d) * W + x]) { sN += lum(px(x, y + d)); nN++; } }
    if (!nN) continue;
    if (m < (sN / nN) * 0.8) seams++;
  }

  // 白/粉"糊膜"：近白像素（去饱和高亮）在武器 bbox 内的占比
  let pale = 0, redAll = 0, x0 = 1e9, x1 = -1, y0 = 1e9, y1 = -1;
  for (let y = 0; y < GUI_Y; y++) for (let x = 0; x < W; x++) { const p = px(x, y); if (isRed(p)) { redAll++; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); } }
  for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) { const p = px(x, y); const mx = Math.max(...p), mn = Math.min(...p); if (mx > 200 && (mx - mn) / mx < 0.28) pale++; }

  return {
    文件: file, 尺寸: `${W}x${H}`,
    A_实心黑杆数: bars, A_黑杆像素: barPx, A_黑杆样本: barList.slice(0, 6),
    B_横向暗缝行: seams,
    C1_红族平色大块数: flatBlocks, C1_最大平色块像素: flatMax, C1_平色像素占比: r3(flatPx / Math.max(1, redAll)), C1_平色块样本: flatTop.slice(0, 4),
    C2_轮廓跳变行占比: r3(jumps / Math.max(1, rowPairs)),
    红体像素: redAll,
    白糊膜占武器框比: r3(pale / Math.max(1, (x1 - x0 + 1) * (y1 - y0 + 1))),
  };
}

const report = { generated: new Date().toISOString(), spec: 'v63 side-artifact-audit（只报数）', geometry: geometry(), textures: textures() };
if (args.live === '1') {
  report.live = {};
  for (const f of ['run/screenshots/art-22-trunk-mid.png', 'run/screenshots/art-24-blade-side-macro.png', 'run/screenshots/art-19-blade-macro.png', 'run/screenshots/art-02-side.png']) {
    if (fs.existsSync(P(f))) report.live[path.basename(f)] = liveMetrics(f);
  }
}
console.log(JSON.stringify(report, null, 2));
if (args.out) { fs.writeFileSync(P(args.out), JSON.stringify(report, null, 2)); console.error(`→ ${args.out}`); }
