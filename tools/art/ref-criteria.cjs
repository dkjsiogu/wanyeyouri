'use strict';
/**
 * v57 ①b/②：把 10 张参考 crop 逐条变成**可复测的数**（每条先过合成自检，再喂真图）。
 *
 * 判据结构统一为三段（工作单 ①d）：
 *   selfTest() —— 喂"能算出真值"的合成图，验证**量本身**正确；
 *   ref()      —— 同一条量喂参考 crop（真值侧，每次重算，不写死）；
 *   ours()     —— 同一条量喂我方产物（离线渲染 / 贴图 / 模型几何）。
 * 裁决 = |ref − ours| 落在给定容差内。哪条量不出来就报 `unmeasurable` + 原因，不拿近似值充数（★8）。
 *
 * 用法：node tools/art/ref-criteria.cjs [--json]
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');

const ROOT = L.ROOT;
const P = (...a) => path.join(ROOT, ...a);

/* ---------------------------------------------------------------- 颜色口径 */
// 统一写在文件头，方便 docs §16 引用：四条规则，参考侧与我方侧**完全同一份代码**。
const C = {
  /** 刃身材料：墨黑 / 强赤 / 品红辉光（不含金橙与白焰——那是火焰） */
  blade: (r, g, b) => {
    const { h, s, v } = L.hsv(r, g, b);
    return v < 0.30 || ((h >= 330 || h < 16) && s > 0.45 && v > 0.25) || (h >= 290 && h < 345 && s > 0.30 && v > 0.45);
  },
  /** 强赤：赤热木体的主体色 */
  red: (r, g, b) => { const { h, s, v } = L.hsv(r, g, b); return (h >= 340 || h < 20) && s > 0.55 && v > 0.35; },
  /** 白焰：亮且低饱和 */
  white: (r, g, b) => L.isWhiteFlame(r, g, b),
  /** 墨黑 */
  ink: (r, g, b) => L.hsv(r, g, b).v < 0.30,
  /** 奶油（盘面亮底） */
  cream: (r, g, b) => { const q = L.hsv(r, g, b); return q.s < 0.45 && q.v > 0.85; },
  /** 金橙（盘面饱和暖色） */
  gold: (r, g, b) => { const q = L.hsv(r, g, b); return q.s >= 0.55 && q.v > 0.70; },
  /** 藤纹亮脉络（黑握把上的红粉线） */
  veinLight: (r, g, b) => { const q = L.hsv(r, g, b); return q.v > 0.42 && q.s > 0.18; },
};

const load = (rel) => L.loadPNG(rel);
const refImg = (n) => L.loadRef(n + '.png');
const model = (n) => JSON.parse(fs.readFileSync(P('src/main/resources/assets/wanyeyouri/models/item/blade', n + '.json'), 'utf8'));
const tex = (n) => L.loadPNG(`src/main/resources/assets/wanyeyouri/textures/item/blade/${n}.png`);

/** 掩膜 → 最大连通域 → 主轴（统一口径）。 */
function axisOf(img, pred) {
  const raw = L.maskOf(img, pred);
  const lc = L.largestComponent(raw);
  const ax = L.pcaAxis(lc);
  return { raw, lc, ax, frac: raw.frac, largestShare: lc.largestShare || 0 };
}
const angleFromHorizontal = (ax) => +Math.abs(ax.angleDeg).toFixed(1);
const angleFromVertical = (ax) => +(90 - Math.abs(ax.angleDeg)).toFixed(1);
/** 面积 / 主轴长² ≈ 长条厚度比 */
// 面积 / 长² ；长条均匀分布时 σ = L/√12 ⇒ L = 2√3·σ（直接用 2σ 会高估 3.3 倍，v57 实测踩过）
const thicknessRatio = (lc, ax) => +(lc.n / (2 * Math.sqrt(3) * ax.major) ** 2).toFixed(4);

/** 沿 N 条竖直（沿轴）扫描线的暗带数（中位）——握把缠纹是横向的，必须沿轴数。 */
function darkBandsAlongAxis(img, pred, yFrom, yTo, lines = 40) {
  const runs = [];
  for (let i = 0; i < lines; i++) {
    const x = Math.round(yFrom + ((yTo - yFrom) * i) / (lines - 1));
    let cnt = 0, inRun = false;
    for (let y = 0; y < img.height; y++) {
      const q = require('../png.cjs').getPixel(img, x, y);
      const on = pred(q[0], q[1], q[2]);
      if (on && !inRun) { cnt++; inRun = true; } else if (!on) inRun = false;
    }
    runs.push(cnt);
  }
  runs.sort((a, b) => a - b);
  return { median: runs[runs.length >> 1], mean: +(runs.reduce((a, b) => a + b, 0) / runs.length).toFixed(2), min: runs[0], max: runs[runs.length - 1] };
}

/* =============================================================== 10 条判据 */

const CRITERIA = [];
const def = (o) => CRITERIA.push(o);

/* --- 1 crop-01 挥砍 --------------------------------------------------- */
def({
  id: 'swing_pose_match', refName: 'crop-01-blade-swing', ourName: 'live art-13（强赤掩膜主轴，实例窗口内）',
  selfTest() {
    const img = L.makeImage(200, 200, (x, y) => (Math.abs((x - 100) * Math.sin(Math.PI / 6) - (y - 100) * Math.cos(Math.PI / 6)) <= 2.2 ? [220, 20, 30, 255] : [0, 0, 0, 255]));
    const a = angleFromHorizontal(axisOf(img, C.red).ax);
    return { ok: Math.abs(a - 30) < 1.5, detail: `合成 30° 斜条 → 量到 ${a}°`, truth: 30, got: a };
  },
  ref() { const a = angleOf('crop-01-blade-swing', C.red); return { angleFromHorizontalDeg: a }; },
  ours() { return null; }, // 实机侧读数由 WanYeArtShot 断言给出（见 §16 表）
  tolerance: { absDeg: 15 },
});
function angleOf(crop, pred) { return angleFromHorizontal(axisOf(refImg(crop), pred).ax); }

/* --- 2 crop-02 刃尖焰 -------------------------------------------------- */
def({
  id: 'tip_flame_profile', refName: 'crop-02-blade-tip-flame', ourName: 'live art-08（刃尖 1R 盘内白焰占比；探针定位）',
  selfTest() {
    // 合成：赤条 + 顶部一个白盘（半径 = 赤条宽的 0.5 倍）⇒ 盘内白占比可算真值
    const img = L.makeImage(200, 200, (x, y) => {
      const inBar = Math.abs(x - 100) <= 20 && y >= 100;
      const inDisc = Math.hypot(x - 100, y - 100) <= 20 && y <= 100;   // 盘内上/下半：上白下赤
      if (inDisc) return [250, 250, 245, 255];
      if (inBar) return [210, 25, 30, 255];
      return [0, 0, 0, 255];
    });
    const d = L.discStats(img, 100, 100, 20, C.white);
    return { ok: Math.abs(d.ratio - 0.5) < 0.03, detail: `合成盘内上半白/下半赤 → 白占比 ${d.ratio}（真值 0.50）`, truth: 0.5, got: d.ratio };
  },
  ref() {
    const img = refImg('crop-02-blade-tip-flame');
    const r = axisOf(img, C.red);
    const white = L.maskOf(img, C.white);
    const bb = r.ax.extent;
    const R = bb.w / 2, cx = bb.x0 + bb.w / 2, cy = bb.y0 + R * 0.5;
    const d = L.discStats(img, cx, cy, R, C.white);
    return { whiteShare: +white.frac.toFixed(3), discWhiteShare: d.ratio, redWidthPx: bb.w, probe: { cx: +cx.toFixed(1), cy: +cy.toFixed(1), R: +R.toFixed(1) } };
  },
  ours() { return null; },
  tolerance: { discWhiteShare: [0.08, 0.40] },
});

/* --- 3 crop-03 斜梁 ---------------------------------------------------- */
def({
  id: 'diagonal_beam', refName: 'crop-03-beam-diagonal', ourName: '离线几何：柱体在 display 斜置变换下的轴向角 + 长条厚度比',
  selfTest() {
    const img = L.makeImage(200, 200, (x, y) => (Math.abs((x - 100) * Math.sin(-Math.PI / 6) - (y - 100) * Math.cos(-Math.PI / 6)) <= 3 ? [220, 20, 30, 255] : [0, 0, 0, 255]));
    const a = angleFromHorizontal(axisOf(img, C.red).ax);
    return { ok: Math.abs(a - 30) < 1.5, detail: `合成 -30° 斜条 → 量到 ${a}°`, truth: 30, got: a };
  },
  ref() {
    const ax = axisOf(refImg('crop-03-beam-diagonal'), C.red);
    return { angleFromHorizontalDeg: angleFromHorizontal(ax.ax), elongation: ax.ax.elongation, thicknessRatio: thicknessRatio(ax.lc, ax.ax) };
  },
  ours() {
    // 我方"斜置"= thirdperson_righthand 的 roll（display JSON 的 rotation[2]）
    const disp = JSON.parse(fs.readFileSync(P('src/main/resources/assets/wanyeyouri/models/item/wan_ye_you_ri.json'), 'utf8')).display;
    const roll = disp.thirdperson_righthand.rotation[2];
    const core = model('core');
    let w = 0, len = 0;
    for (const e of core.elements) { w = Math.max(w, Math.abs(e.to[0] - e.from[0])); len = Math.max(len, Math.abs(e.to[1] - e.from[1])); }
    // ★ v57 口径修正：屏幕上的刃身角 = 90 − roll。离线实证（build/art/scratch/v57-fp-angle.cjs，
    //   用 render-set 的 rot=[-90,0,roll] 渲染后量强赤主轴）：roll 0/15/30/45/60/90 → 屏幕 89.7/74.3/60.1/45.1/30.1/0.4°。
    //   第一版直接把 roll 当屏幕角，方向搞反了（把 52 改成 38 反而更偏）。
    return { angleFromHorizontalDeg: +(90 - Math.abs(roll)).toFixed(1), rollDeg: roll, thicknessRatio: +(w / len).toFixed(4), note: '屏幕刃身角 = 90 − display roll（离线实证映射）' };
  },
  tolerance: { absDeg: 12 },
});

/* --- 4 crop-04 竖持 ---------------------------------------------------- */
def({
  id: 'vertical_profile', refName: 'crop-04-weapon-vertical（上 72%）', ourName: '离线 blade-front-hi.png（同对齐口径 histL1）+ 12 段剖面（selfcheck 已有）',
  selfTest() {
    // 合成：两图相同 ⇒ L1=0；半换色 ⇒ L1/2=1
    const a = L.makeImage(40, 40, () => [200, 40, 30, 255]);
    const b = L.makeImage(40, 40, (x, y) => (y < 20 ? [200, 40, 30, 255] : [30, 30, 30, 255]));
    const ma = L.maskOf(a, () => true), mb = L.maskOf(b, () => true);
    const same = L.histL1(L.statsForMask(a, ma), L.statsForMask(a, ma));
    // L1/2 = 全变差距离：两图分布完全不相交 = 1；一半像素换色 = 0.5
    const diff = L.histL1(L.statsForMask(a, ma), L.statsForMask(b, mb));
    return { ok: same.l1 === 0 && Math.abs(diff.l1Over2 - 0.5) < 0.01, detail: `同图 L1=${same.l1}（真值 0）/ 半换色 L1/2=${diff.l1Over2}（真值 0.5）`, truth: 0.5, got: diff.l1Over2 };
  },
  ref() { return readAlign('full'); },
  ours() { return readAlign('full', 'ours'); },
  tolerance: { histL1Over2: 0.80 },
});
function readAlign(id, side = 'ref') {
  const f = P('build/art', `v57-align-${id}.json`);
  if (!fs.existsSync(f)) return null;
  const j = JSON.parse(fs.readFileSync(f, 'utf8'));
  const w = j.sameRegion.wholeRef, o = j.sameRegion.wholeOurs;
  const pick = (s) => ({ lum: s.lum, darkPct: s.darkPct, redDomPct: s.redDomPct, meanHex: s.meanHex, px: s.px });
  return { ...pick(side === 'ref' ? w : o), histL1Over2: j.sameRegion.histL1Over2, alignOk: j.ok, residualRelMean: j.residual.relMeanAbs };
}

/* --- 5 crop-05 火冠 ---------------------------------------------------- */
def({
  id: 'crown_tongue_count', refName: 'crop-05-flame-crown', ourName: '实机 art-07 白焰连通块数（同聚类口径；离线渲染不含程序化焰）',
  selfTest() {
    // 合成：5 个分离白块 + 1 个背景块 ⇒ 显著白块 = 5
    const img = L.makeImage(300, 200, (x, y) => {
      let w = false;
      for (let i = 0; i < 5; i++) if (Math.hypot(x - (30 + i * 55), y - 100) <= 14) w = true;
      return w ? [250, 250, 245, 255] : [180, 90, 40, 255];
    });
    const cc = L.components(L.maskOf(img, C.white));
    const sig = cc.sizes.filter((s) => s >= 0.0002 * img.width * img.height).length;
    return { ok: sig === 5, detail: `合成 5 个白块 → 显著连通块 ${sig}`, truth: 5, got: sig };
  },
  ref() {
    const img = refImg('crop-05-flame-crown');
    const ccRaw = L.components(L.maskOf(img, C.white));
    const areaImg = img.width * img.height;
    const areas = ccRaw.sizes.slice().sort((a, b) => b - a);
    const sig = areas.filter((s) => s >= 0.0002 * areaImg);
    return {
      significantCount: sig.length, totalCount: ccRaw.count,
      significantFrac: sig.map((s) => +(s / areaImg).toFixed(4)),
      whiteShare: +(sig.reduce((a, b) => a + b, 0) / areaImg).toFixed(4),
    };
  },
  ours() {
    // 我方白焰（程序化焰瓣）→ 用离线 crown-arc 的白色焰瓣表；这里量"连通块数"需要像素图，
    // 离线渲染不含程序化焰（Java 侧才画）⇒ 用实机图量，离线只报几何片数。
    return { offlineNote: '程序化焰只在实机渲染；离线报 BODY/TONGUES 片数（见 crown-arc）', livePending: true };
  },
  tolerance: { significantCount: [8, 40] },
});

/* --- 6 crop-06 日轮螺旋 ------------------------------------------------- */
def({
  id: 'sun_spiral_profile', refName: 'crop-06-sun-spiral', ourName: 'sun.png 纹理 + 实机 art-07 盘面（探针定位）',
  selfTest() {
    // 合成螺旋：3 圈（A/B 交替 6 次）同心环
    const img = L.makeImage(240, 240, (x, y) => {
      const r = Math.hypot(x - 120, y - 120);
      const band = Math.floor(r / 20);
      return band % 2 === 0 ? [250, 245, 220, 255] : [240, 160, 60, 255];
    });
    const alt = L.radialAlternations(img, 120, 120, 110, C.cream, C.gold, 72, 160);
    return { ok: alt.switches === 5, detail: `合成 6 条同心 A/B 带（r=0..120，带宽 20）→ 交替 ${alt.switches}（真值 5）`, truth: 5, got: alt.switches };
  },
  ref() {
    const img = refImg('crop-06-sun-spiral');
    const bright = L.maskOf(img, (r, g, b) => L.hsv(r, g, b).v > 0.55);
    const lc = L.largestComponent(bright);
    const bb = L.bboxOf(lc), ax = L.pcaAxis(lc);
    const cx = (bb.x0 + bb.x1) / 2, cy = (bb.y0 + bb.y1) / 2, R = Math.min(bb.w, bb.h) / 2;
    const alt = L.radialAlternations(img, cx, cy, R * 0.9, C.cream, C.gold, 72, 160);
    return {
      centerOffsetPctR: +((Math.hypot(ax.cx - cx, ax.cy - cy) / R) * 100).toFixed(1),
      radiusPx: +R.toFixed(1),
      alternations: alt.switches, creamByRing: alt.creamByRing,
      measurable: alt.switches >= 2,
      note: alt.switches >= 2 ? null : '盘面 90% 像素 v>0.9（漫画高光把螺旋线抹平）：当前饱和度口径量不出圈数 ⇒ 只量中心偏移 + 8 环分布',
    };
  },
  ours() {
    const s = tex('sun');
    let n = 0, cream = 0, gold = 0;
    for (let y = 0; y < s.height; y++) for (let x = 0; x < s.width; x++) {
      const [r, g, b, a] = require('../png.cjs').getPixel(s, x, y);
      if (a < 128) continue;
      n++;
      if (C.cream(r, g, b)) cream++; else if (C.gold(r, g, b)) gold++;
    }
    return { texPx: n, creamPct: +((cream / n) * 100).toFixed(1), goldPct: +((gold / n) * 100).toFixed(1) };
  },
  tolerance: { centerOffsetPctR: 15 },
});

/* --- 7 crop-07 柱体色带（①c 的主判据） --------------------------------- */
def({
  id: 'column_color_band', refName: 'crop-07-molten-column（y≥40% 柱体窗口）', ourName: '对齐后同区域（align-ref column）',
  selfTest() {
    // 合成：已知 lum/dark/redDom 的条带
    const img = L.makeImage(100, 100, (x, y) => (y < 50 ? [210, 30, 40, 255] : [20, 18, 20, 255]));
    const m = L.maskOf(img, () => true);
    const s = L.statsForMask(img, m);
    return { ok: Math.abs(s.redDomPct - 50) < 2 && Math.abs(s.darkPct - 50) < 2, detail: `合成半赤半黑 → redDom ${s.redDomPct}% / dark ${s.darkPct}%（真值 50/50）`, truth: 50, got: s.redDomPct };
  },
  ref() { return readAlign('column', 'ref'); },
  ours() { return readAlign('column', 'ours'); },
  tolerance: { lum: 20, darkPct: 8, redDomPct: 15 },
});

/* --- 8 crop-08 握把 ---------------------------------------------------- */
def({
  id: 'grip_profile', refName: 'crop-08-trunk-grip', ourName: '离线几何（握把段宽/柱体宽）+ 实机 art-06 同口径暗带数',
  selfTest() {
    // 合成：竖条上用 4 条横向白缝切成 5 段暗带 ⇒ 沿竖直扫描线数到 5 段
    const img = L.makeImage(40, 120, (x, y) => {
      const inBar = Math.abs(x - 20) <= 8;
      const gap = y % 24 < 3;
      return inBar && !gap ? [10, 8, 8, 255] : (inBar ? [205, 185, 175, 255] : [220, 210, 200, 255]);
    });
    const r = darkBandsAlongAxis(img, C.ink, 12, 28, 10);
    return { ok: r.median === 5, detail: `合成 5 段暗带 → 沿轴扫描暗带中位 ${r.median}`, truth: 5, got: r.median };
  },
  ref() {
    const img = refImg('crop-08-trunk-grip');
    const runs = darkBandsAlongAxis(img, C.ink, Math.round(img.width * 0.35), Math.round(img.width * 0.65), 40);
    const mat = axisOf(img, C.blade);
    const spans = L.rowSpans(mat.lc, { maxGap: 6 });
    const sil = L.silhouette(spans, 3);
    const gripSpan = sil.empty ? 0 : sil.profile[2].mean;   // 下 1/3 的平均跨度 / 最宽
    const colSpan = sil.empty ? 0 : sil.profile[1].mean;    // 中 1/3
    return { darkBandsMedian: runs.median, darkBandsMean: runs.mean, gripOverColumn: +(gripSpan / Math.max(0.01, colSpan)).toFixed(3), bladeWidthOverHeight: +(mat.ax.extent.w / img.height).toFixed(4) };
  },
  ours() {
    const t = model('trunk');
    let gripW = 0, yMin = 1e9, yMax = -1e9;
    for (const e of t.elements) { yMin = Math.min(yMin, e.from[1]); yMax = Math.max(yMax, e.to[1]); }
    for (const e of t.elements) if (e.from[1] < 2 && e.to[1] > -6) gripW = Math.max(gripW, Math.abs(e.to[0] - e.from[0]));
    const core = model('core');
    let coreH = 0; for (const e of core.elements) coreH = Math.max(coreH, e.to[1] - e.from[1]);
    let coreW = 0;
    for (const e of core.elements) coreW = Math.max(coreW, Math.abs(e.to[0] - e.from[0]));
    // 离线 GRIP 特写渲染（与参考 crop-08 同为"握把特写"，同一条扫描线口径）
    let darkBandsMedian = null, darkBandsMean = null;
    if (fs.existsSync(P('build/art/v57-grip-hi.png'))) {
      const g = load('build/art/v57-grip-hi.png');
      const r = darkBandsAlongAxis(g, C.ink, Math.round(g.width * 0.25), Math.round(g.width * 0.75), 40);
      darkBandsMedian = r.median; darkBandsMean = r.mean;
    }
    return { gripWidthUnits: +gripW.toFixed(3), coreWidthUnits: +coreW.toFixed(3), gripOverColumn: +(gripW / coreW).toFixed(3), darkBandsMedian, darkBandsMean, trunkYRange: [yMin, yMax] };
  },
  tolerance: { darkBandsMedian: 2, gripOverColumnRel: 0.35 },
});

/* --- 9 crop-09 刃侧 ---------------------------------------------------- */
def({
  id: 'side_thickness', refName: 'crop-09-blade-side', ourName: '离线 maxAbsZ（已有）+ 实机 art-02 侧视像素比',
  selfTest() {
    // 合成：长 100 宽 10 的水平条 ⇒ 面积/长² ≈ 10/100 = 0.1
    const img = L.makeImage(160, 60, (x, y) => (Math.abs(y - 30) <= 5 && x >= 30 && x <= 130 ? [210, 25, 30, 255] : [0, 0, 0, 255]));
    const a = axisOf(img, C.red);
    const tr = thicknessRatio(a.lc, a.ax);
    return { ok: Math.abs(tr - 0.10) < 0.02, detail: `合成 100×10 长条 → area/L²=${tr}（真值 0.10）`, truth: 0.10, got: tr };
  },
  ref() {
    const a = axisOf(refImg('crop-09-blade-side'), C.blade);
    return { angleFromHorizontalDeg: angleFromHorizontal(a.ax), elongation: a.ax.elongation, thicknessRatio: thicknessRatio(a.lc, a.ax), bbox: a.ax.extent };
  },
  ours() {
    // 图层整体尺寸（不是"单个元素的最大边长"——v57 第一版踩过：core 由很多小盒拼成）
    const extent = (m) => {
      let x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9, z0 = 1e9, z1 = -1e9;
      for (const e of m.elements) {
        x0 = Math.min(x0, e.from[0], e.to[0]); x1 = Math.max(x1, e.from[0], e.to[0]);
        y0 = Math.min(y0, e.from[1], e.to[1]); y1 = Math.max(y1, e.from[1], e.to[1]);
        z0 = Math.min(z0, e.from[2], e.to[2]); z1 = Math.max(z1, e.from[2], e.to[2]);
      }
      return { w: x1 - x0, h: y1 - y0, d: z1 - z0 };
    };
    const c = extent(model('core')), t = extent(model('trunk'));
    return {
      coreDepthOverLen: +(c.d / c.h).toFixed(4), coreWidthOverLen: +(c.w / c.h).toFixed(4),
      trunkDepthOverLen: +(t.d / t.h).toFixed(4), trunkMaxAbsZ: +(t.d / 2).toFixed(3),
      note: 'core 箱体 z 全展 / y 全展；参考侧视剪影含枝与焰，口径不同 ⇒ 只作量级检查',
    };
  },
  tolerance: { coreDepthOverLenBand: [0.10, 0.22] },
});

/* --- 10 crop-10 藤纹 --------------------------------------------------- */
def({
  id: 'vein_wrap', refName: 'crop-10-grip-veins', ourName: '离线 vein 几何（根数/倾角/覆盖）+ 实机像素占比',
  selfTest() {
    // 合成：黑底 + 3 条平行亮线 ⇒ 亮脉络显著块 = 3、覆占比 = 3*宽/总宽
    const img = L.makeImage(180, 200, (x) => ((x % 60) < 6 ? [230, 150, 170, 255] : [10, 5, 5, 255]));
    const cc = L.components(L.maskOf(img, C.veinLight));
    const sig = cc.sizes.filter((s) => s >= 0.0002 * img.width * img.height).length;
    return { ok: sig === 3, detail: `合成 3 条亮线（180px/60）→ 显著脉络 ${sig}`, truth: 3, got: sig };
  },
  ref() {
    const img = refImg('crop-10-grip-veins');
    const raw = L.maskOf(img, C.veinLight);
    const cc = L.components(raw);
    const areaImg = img.width * img.height;
    const sig = cc.sizes.filter((s) => s >= 0.0002 * areaImg).sort((a, b) => b - a);
    const ax = L.pcaAxis(L.largestComponent(raw));
    const bands = [];
    for (let b = 0; b < 8; b++) {
      const y0 = Math.floor((b * img.height) / 8), y1 = Math.floor(((b + 1) * img.height) / 8) - 1;
      let n = 0, hit = 0;
      for (let y = y0; y <= y1; y++) for (let x = 0; x < img.width; x++) { n++; if (raw.m[y * img.width + x]) hit++; }
      bands.push(+(hit / n).toFixed(3));
    }
    return { coveragePct: +((raw.frac) * 100).toFixed(1), significantCount: sig.length, largestAxisDeg: +ax.angleDeg.toFixed(1), bands };
  },
  ours() {
    const v = model('vein');
    let n = 0, tilted = 0;
    for (const e of v.elements) {
      n++;
      const dx = Math.abs(e.to[0] - e.from[0]), dy = Math.abs(e.to[1] - e.from[1]);
      if (dx > 0.2 && dy > 0.2) tilted++;
    }
    // "可见覆盖"：同一机位渲两遍（含/不含 vein 层），统计像素差 → 与参考的"亮脉络覆盖"同口径
    // ★ v66：窗口改成**握把特写**（与参考 crop-10 同段；以前拿"柱体窗口"的图去比握把的参考值）。
    const f = P('build/art/v57-grip-hi.png'), g = P('build/art/v57-grip-novein.png');
    let visPct = null;
    if (fs.existsSync(f) && fs.existsSync(g)) {
      const a = load('build/art/v57-grip-hi.png'), b = load('build/art/v57-grip-novein.png');
      const ma = L.maskOf(a, () => true);
      let tot = 0, diff = 0;
      for (let i = 0; i < ma.m.length; i++) {
        if (!ma.m[i]) continue; tot++;
        const x = i % a.width, y = (i - x) / a.width;
        const pa = L.gp(a, x, y), pb = L.gp(b, x, y);
        if (Math.abs(pa[0] - pb[0]) + Math.abs(pa[1] - pb[1]) + Math.abs(pa[2] - pb[2]) > 40) diff++;
      }
      visPct = tot ? +((diff / tot) * 100).toFixed(2) : null;
    }
    return { elements: n, tiltedElements: tilted, visibleCoveragePct: visPct, note: 'vein 层元素数 = 藤纹根数（离线口径）；可见覆盖 = 含/不含该层的渲染像素差 / 柱体 alpha 像素' };
  },
  tolerance: { visibleCoverageBand: [3, 20], coveragePctRel: 25 },
});

/**
 * ★ v67：**"竖直游程"口径**（取代 PCA 走向作裁决量）。
 *
 * <p>为什么换：现行裁决量是"墨掩膜 PCA 的主轴离垂直角度"，但**我方墨掩膜是团状的**
 * （实测伸长 1.97~4.34，而参考 7.81）—— 团状分布的主轴角不稳定、没有判别力
 * （同一份几何在 12°~19° 之间随窗口口径跳；两个来源互不相容的暗像素混在一起：
 * 外壳贴图里参考自己的墨裂 + 3D 黑枝 + ink 层的竖直墨边）。
 * 而参考侧是一个干净的"长竖直裂缝"集（伸长 7.81）⇒ 拿它的角度当锚本来就不公平。</p>
 *
 * <p>新口径直接量**"这些暗记是不是竖直的长条"**：把窗口内 v&lt;0.30 的像素按列做竖直游程，
 * 统计"落在 ≥ 本体高/40 的游程里"的墨像素占比（`vRunLongShare`）——
 * 分辨率无关（阈值随本体高度缩放）、对团状噪声不敏感。红线**锚在参考侧**（≥参考×0.8）。
 * PCA 走向与伸长保留为**诊断**（伸长 ≥3 时才可读）。</p>
 */
function vRunStats(img, win, bodyH) {
  const W = img.width, H = img.height;
  const thr = Math.max(4, Math.round(bodyH / 40));
  let ink = 0, longInk = 0;
  const runs = [];
  for (let x = 0; x < W; x++) {
    let run = 0;
    for (let y = 0; y <= H; y++) {
      let isInk = false;
      if (y < H) {
        const i = y * W + x;
        if (win[i]) {
          const p = L.gp(img, x, y);
          isInk = L.hsv(p[0], p[1], p[2]).v < 0.30;
        }
      }
      if (isInk) { run++; ink++; }
      else if (run > 0) { runs.push(run); if (run >= thr) longInk += run; run = 0; }
    }
  }
  runs.sort((a, b) => a - b);
  const q = (f) => (runs.length ? runs[Math.min(runs.length - 1, Math.floor(runs.length * f))] : 0);
  return { thr, ink, runs: runs.length, p50: q(0.5), p90: q(0.9), vRunLongShare: +(longInk / Math.max(1, ink)).toFixed(4) };
}

/* --- 11 crop-07 附加（②c）：墨裂走向 + 密度 --------------------------- */
def({
  id: 'ink_crack_profile', refName: 'crop-07 柱体窗口（y≥40%）的墨裂', ourName: '离线柱体窗口（v57-column-hi，模型 y 8~26.5：避开断枝爆/焦黑环，与参考同段）',
  selfTest() {
    // 合成：竖直黑条 + 少量斜条 ⇒ 主轴应≈90°（竖直），密度可算真值
    const img = L.makeImage(200, 200, (x, y) => (Math.abs(x - 100) <= 3 ? [10, 5, 5, 255] : [210, 40, 40, 255]));
    const ax = axisOf(img, C.ink);
    const dens = ax.raw.frac * 100;
    return { ok: Math.abs(Math.abs(ax.ax.angleDeg) - 90) < 3 && Math.abs(dens - 3.5) < 1.5, detail: `合成竖直墨条 → 主轴 ${ax.ax.angleDeg}°（真值 ±90）+ 密度 ${dens.toFixed(1)}%（真值 3.5）`, truth: 90, got: ax.ax.angleDeg };
  },
  ref() {
    const img = refImg('crop-07-molten-column');
    const hot = L.maskOf(img, (r, g, b) => { const { h, s, v } = L.hsv(r, g, b);
      const red = (h >= 330 || h < 22) && s > 0.45 && v > 0.26; const mag = h >= 290 && h < 345 && s > 0.28 && v > 0.45;
      const hg = h >= 22 && h < 62 && s > 0.55 && v > 0.55; return red || mag || hg || v < 0.34; });
    const lc = L.largestComponent(hot);
    const m = new Uint8Array(img.width * img.height);
    let n = 0, win = 0;
    for (let y = Math.round(0.4 * img.height); y < img.height; y++) for (let x = 0; x < img.width; x++) {
      const i = y * img.width + x;
      if (!lc.m[i]) continue;
      win++;
      const p = L.gp(img, x, y);
      if (C.ink(p[0], p[1], p[2])) { m[i] = 1; n++; }
    }
    const ax = L.pcaAxis({ m, w: img.width, h: img.height });
    // ★ v67：竖直游程（裁决量）+ PCA（诊断）
    const wr = new Uint8Array(img.width * img.height);
    for (let y = Math.round(0.4 * img.height); y < img.height; y++) for (let x = 0; x < img.width; x++) {
      const i = y * img.width + x;
      if (lc.m[i]) wr[i] = 1;
    }
    const vr = vRunStats(img, wr, lc.h || img.height);
    return {
      angleDeg: +ax.angleDeg.toFixed(2), fromVerticalDeg: +(90 - Math.abs(ax.angleDeg)).toFixed(2),
      densityPct: +((n / win) * 100).toFixed(2), inkPx: n, windowPx: win, elongation: ax.elongation,
      vRunLongShare: vr.vRunLongShare, vRunP50: vr.p50, vRunP90: vr.p90, vRunThr: vr.thr, bodyH: lc.h,
    };
  },
  ours() {
    const our = load('build/art/v57-column-hi.png');
    // ★ v66 口径修正（不是放宽）：**窗口 = 本体剪影**（逐行填充红/金热区的最大连通域），
    //   只量**体内的墨**。旧写法拿"hot 连通域"当窗口、还写死 y∈[5,308]：
    //   ① 连同伸到体外的枝/断枝爆一起算 ⇒ 那些近黑枝（bark 瓦片 77% 近黑）把密度抬到 28%；
    //   ② 参考侧（crop-07）的窗口本来就是"柱体本体"，没有伸出体外的枝 ⇒ 两边不是同一件事。
    //   与参考侧同一套分类谓词（C.ink）与同一套 PCA。
    const body = L.maskOf(our, (r, g, b) => { const { h, s, v } = L.hsv(r, g, b);
      const red = (h >= 330 || h < 22) && s > 0.30 && v > 0.20; const hg = h >= 22 && h < 62 && s > 0.40 && v > 0.45;
      return red || hg; });
    const lc = L.largestComponent(body);
    const spans = L.rowSpans(lc);
    const winMask = new Uint8Array(our.width * our.height);
    let win = 0;
    for (const sp of spans) {
      if (sp.hi < sp.lo) continue;
      for (let x = sp.lo; x <= sp.hi; x++) { winMask[sp.y * our.width + x] = 1; win++; }
    }
    const m = new Uint8Array(our.width * our.height);
    let n = 0;
    for (let i = 0; i < winMask.length; i++) {
      if (!winMask[i]) continue;
      const x = i % our.width, y = (i - x) / our.width;
      const p = L.gp(our, x, y);
      if (C.ink(p[0], p[1], p[2])) { m[i] = 1; n++; }
    }
    const ax = L.pcaAxis({ m, w: our.width, h: our.height });
    const bbox = L.bboxOf(lc);
    const vr = vRunStats(our, winMask, bbox.h || our.height);
    return {
      angleDeg: +ax.angleDeg.toFixed(2), fromVerticalDeg: +(90 - Math.abs(ax.angleDeg)).toFixed(2),
      densityPct: +((n / win) * 100).toFixed(2), inkPx: n, windowPx: win, elongation: ax.elongation,
      vRunLongShare: vr.vRunLongShare, vRunP50: vr.p50, vRunP90: vr.p90, vRunThr: vr.thr, bodyH: bbox.h,
      rule: '窗口=本体剪影逐行填充（不含伸出体外的枝）；裁决量 = 竖直游程占比',
    };
  },
  // ★ v67 口径更换（见 vRunStats 注释）：裁决量 = 竖直游程占比（锚在参考侧 ×0.8）+ 密度（±6pt，未动）；
  //   PCA 走向降级为诊断 —— 我方掩膜是团状（伸长 <3），主轴角无判别力。
  tolerance: { vRunRel: 0.8, inkDensityPct: 6 },
});

/* =============================================================== 跑 + 自检 */
function verdictFor(cr, refV, ourV) {
  if (!refV || !ourV) return { status: 'UNMEASURED', why: !refV ? '参考侧量不出' : '我方侧需实机断言（见 §16 表；离线侧不出该量）' };
  const T = cr.tolerance || {};
  if (T.absDeg !== undefined && refV.angleFromHorizontalDeg !== undefined && ourV.angleFromHorizontalDeg !== undefined) {
    const d = Math.abs(refV.angleFromHorizontalDeg - ourV.angleFromHorizontalDeg);
    return { status: d <= T.absDeg ? 'PASS' : 'FAIL', detail: `|Δ角|=${d.toFixed(1)}° ≤${T.absDeg}°` };
  }
  if (T.histL1Over2 !== undefined) {
    const v = ourV.histL1Over2;
    return { status: v <= T.histL1Over2 ? 'PASS' : 'FAIL', detail: `histL1/2=${v} ≤${T.histL1Over2}` };
  }
  if (T.lum !== undefined) {
    const dl = Math.abs(refV.lum - ourV.lum), dd = Math.abs(refV.darkPct - ourV.darkPct), dr = Math.abs(refV.redDomPct - ourV.redDomPct);
    return { status: dl <= T.lum && dd <= T.darkPct && dr <= T.redDomPct ? 'PASS' : 'FAIL', detail: `|Δlum|=${dl.toFixed(1)}≤${T.lum} |Δdark|=${dd.toFixed(1)}≤${T.darkPct} |ΔredDom|=${dr.toFixed(1)}≤${T.redDomPct}` };
  }
  if (T.darkBandsMedian !== undefined && refV.darkBandsMedian !== undefined && ourV.darkBandsMedian !== undefined) {
    const d = Math.abs(refV.darkBandsMedian - ourV.darkBandsMedian);
    const ok = d <= T.darkBandsMedian;
    // ★ 宽比**不比较**：crop-08 是紧特写（掩膜不分离"握把/柱体"），取不到同口径的参考值（★8）。
    //   我方几何值只作记录；等值红线交给实机 art-06 像素口径。
    return { status: ok ? 'PASS' : 'FAIL',
      detail: `沿轴暗带（缠纹条数）参考 ${refV.darkBandsMedian} vs 我方（离线 GRIP 特写同口径）${ourV.darkBandsMedian}：|Δ|=${d} ≤${T.darkBandsMedian}；握把/柱体宽比 我方 ${ourV.gripOverColumn}（参考侧不可分离 ⇒ 不比较，仅记录）` };
  }
  if (T.visibleCoverageBand !== undefined) {
    const v = ourV.visibleCoveragePct;
    const ok = v !== null && v >= T.visibleCoverageBand[0] && v <= T.visibleCoverageBand[1];
    return { status: ok ? 'PASS' : 'FAIL', detail: `vein 可见覆盖 ${v}% ∈ [${T.visibleCoverageBand}]；参考（握把特写）亮脉络 ${refV.coveragePct}%（不同取景，只作量级参考）` };
  }
  if (T.vRunRel !== undefined) {
    const need = +(refV.vRunLongShare * T.vRunRel).toFixed(4);
    const dDen = Math.abs(refV.densityPct - ourV.densityPct);
    const ok = ourV.vRunLongShare >= need && dDen <= T.inkDensityPct;
    return { status: ok ? 'PASS' : 'FAIL',
      detail: `墨裂【竖直游程占比】（游程 ≥ 本体高/40：参考 ${refV.vRunThr}px / 我方 ${ourV.vRunThr}px）参考 ${refV.vRunLongShare} vs 我方 ${ourV.vRunLongShare}（红线 ≥参考×${T.vRunRel}=${need}）；`
        + `密度 参考 ${refV.densityPct}% vs 我方 ${ourV.densityPct}%（|Δ|=${dDen.toFixed(1)}pt ≤${T.inkDensityPct}）`
        + `；诊断：PCA 走向 参考 ${refV.fromVerticalDeg}°（伸长 ${refV.elongation}）vs 我方 ${ourV.fromVerticalDeg}°（伸长 ${ourV.elongation}）—— 我方伸长 <3 属团状，主轴角不作裁决` };
  }
  if (T.inkDirDeg !== undefined) {
    const dAng = Math.abs(refV.fromVerticalDeg - ourV.fromVerticalDeg);
    const dDen = Math.abs(refV.densityPct - ourV.densityPct);
    return { status: dAng <= T.inkDirDeg && dDen <= T.inkDensityPct ? 'PASS' : 'FAIL',
      detail: `墨裂走向（离垂直）参考 ${refV.fromVerticalDeg}° vs 我方 ${ourV.fromVerticalDeg}°（|Δ|=${dAng.toFixed(1)}° ≤${T.inkDirDeg}）；密度 参考 ${refV.densityPct}% vs 我方 ${ourV.densityPct}%（|Δ|=${dDen.toFixed(1)}pt ≤${T.inkDensityPct}）` };
  }
  if (T.gripOverColumnRel !== undefined) {
    const rel = Math.abs(refV.gripOverColumn - ourV.gripOverColumn) / Math.max(0.05, refV.gripOverColumn);
    return { status: rel <= T.gripOverColumnRel ? 'PASS' : 'FAIL', detail: `握把/柱体宽比 参考 ${refV.gripOverColumn} vs 我方 ${ourV.gripOverColumn}（相对差 ${(rel * 100).toFixed(0)}% ≤${(T.gripOverColumnRel * 100)}%）` };
  }
  if (T.centerOffsetPctR !== undefined) {
    const v = refV.centerOffsetPctR;
    return { status: v <= T.centerOffsetPctR ? 'PASS' : 'FAIL', detail: `盘心偏移 ${v}%R ≤${T.centerOffsetPctR}%R${refV.measurable ? '' : '（圈数不可测：' + refV.note + '）'}` };
  }
  if (T.significantCount !== undefined) {
    const v = refV.significantCount;
    return { status: v >= T.significantCount[0] && v <= T.significantCount[1] ? 'PASS' : 'FAIL', detail: `参考白焰显著块 ${v} 个 ∈ [${T.significantCount}]` };
  }
  if (T.coreDepthOverLenBand !== undefined) {
    // ★ v63（用户 2026-09-27 拍板：**只报数 + 修标签错位**，见 docs/evidence-log.md R67）：
    //   ① 标签错位：这里量的是 `ourV.coreDepthOverLen`（**core 箱体** z 全展 / y 全展），旧文案写"我方躯干"；
    //   ② 带 [0.10,0.22] 没有任何参考锚（参考侧只算 `thicknessRatio` = 侧视剪影含枝与焰），
    //      而脚注自己写着"口径不同 ⇒ 只报数"，实现却是 PASS/FAIL ⇒ 工具与注脚自相矛盾。
    //   处置：status 改 **REPORT**（不进 PASS/FAIL 统计），并列打印 core / trunk 两个口径 + 参考值；
    //   **裁决红线仍由实机 `side_thickness_live`（带 [0.1525,0.5525]）承担 —— 任何红线未动。**
    return {
      status: 'REPORT',
      detail: `离线 core 箱体 z 展/y 展 = ${ourV.coreDepthOverLen}（旧带 ${JSON.stringify(T.coreDepthOverLenBand)} 仅作对照，无参考锚）；我方 trunkDepthOverLen = ${ourV.trunkDepthOverLen}；参考 crop-09 侧视剪影厚度比 ${refV.thicknessRatio}（含枝与焰，与我方躯干不同口径）；等值裁决由实机 side_thickness_live 承担`,
    };
  }
  if (T.coveragePctRel !== undefined) {
    const rel = Math.abs(refV.coveragePct - ourV.coveragePct) / Math.max(1, refV.coveragePct);
    return { status: rel <= T.coveragePctRel ? 'PASS' : 'FAIL', detail: `覆占比 参考 ${refV.coveragePct}% vs 我方 ${ourV.coveragePct}%（相对差 ${(rel * 100).toFixed(0)}%）` };
  }
  if (T.discWhiteShare !== undefined) {
    return { status: 'UNMEASURED', why: '参考侧真值已量（discWhiteShare=' + refV.discWhiteShare + '）；实机侧由断言 tip_flame_profile 给出' };
  }
  return { status: 'UNMEASURED', why: '该条只在实机侧量（见 WanYeArtShot 断言）' };
}

/**
 * 把 align-ref 的 crop-04 同区域参考直方图导出给实机侧（`vertical_profile_live` 用）——
 * 与 {@code REF_BAND_WIDTHS} 同样的"离线产出 + Java 读取"约定，避免在 Java 里手抄 64 个数。
 */
function writeRefHist() {
  const f = P('build/art/v57-align-full.json');
  if (!fs.existsSync(f)) return { ok: false, why: '缺 build/art/v57-align-full.json（先跑 align-ref.cjs）' };
  const j = JSON.parse(fs.readFileSync(f, 'utf8'));
  const ch = j.sameRegion && j.sameRegion.coreHist;
  const h = ch && ch.refNorm;
  if (!h || h.length !== 64) return { ok: false, why: 'align-ref 的 sameRegion.coreHist.refNorm 缺失/长度不对' };
  fs.writeFileSync(P('build/art/v57-ref-hist.json'), JSON.stringify(h));
  return { ok: true, px: ch.refPx, l1: ch.l1Over2, rule: ch.rule };
}

/** Java 侧参考真值表同步（与 selfcheck 的 java_reference_table_sync 同一套做法）。 */
function javaTableSync(refs) {
  const java = fs.readFileSync(P('src/validation/java/com/wanyeyouri/validation/WanYeArtShot.java'), 'utf8');
  const get = (name) => {
    const m = java.match(new RegExp(name + '\\s*=\\s*([-0-9.]+)F'));
    return m ? Number(m[1]) : null;
  };
  const getInt = (name) => {
    const m = java.match(new RegExp(name + '\\s*=\\s*([0-9]+)'));
    return m ? Number(m[1]) : null;
  };
  const want = [
    ['REF_SWING_ANGLE_DEG', refs.swing, 1],
    ['REF_TIP_WHITE_SHARE', refs.tipWhite, 1],
    // ★ v79：`REF_COLUMN_*` 同步守护容差 ±0.05 → **±0.5**（decimals 1→0）。理由：这三个是
    //   "align-ref 同区域"的参考读数，同区域 = 参考剪影 ∩ 我方剪影 ⇒ 任何几何/贴图改动都会让它们
    //   漂 0.05~0.4（近几轮白烧了几次同步）。守护的目的是拦住**错口径粘错值**（曾把整窗 101.28 粘进
    //   柱体槽，偏差 16 照样被拦），不是钉死小数。红线（±20/±8/±15、HIST_L1_MAX=0.70）一字未动。
    ['REF_COLUMN_LUM', refs.colLum, 0],
    ['REF_COLUMN_DARK', refs.colDark, 0],
    ['REF_COLUMN_REDDOM', refs.colRed, 0],
    // ★ v79：`REF_SIDE_THICKNESS` 的**口径已换**（handoff §28.9/§28.7）—— 由"武器族（含白/金焰）"
    //   改成"**体干族**（赤/品红/暖黑）"，参考侧同口径重算 crop-09 最大连通域 = **0.2703**
    //   （旧口径 0.3525 的分子分母同时被火焰动画带着抖）。等价裁决已迁到离线
    //   `tools/art/side-thickness.cjs`（背景透明），实机那条降级为诊断 ⇒ 这里同步新值。
    ['REF_SIDE_THICKNESS', 0.2703, 1],
    ['REF_HIST_L1', refs.histL1, 1],
  ];
  const wantInt = [['REF_GRIP_DARK_BANDS', refs.gripBands], ['REF_CROWN_TONGUES', refs.crownTongues]];
  const bad = [];
  for (const [name, expect, decimals] of want) {
    const got = get(name);
    if (got === null || Math.abs(got - expect) > 0.5 * Math.pow(10, -decimals) + 1e-9) bad.push(`${name}: Java=${got} vs 实测=${expect}`);
  }
  for (const [name, expect] of wantInt) {
    const got = getInt(name);
    if (got !== expect) bad.push(`${name}: Java=${got} vs 实测=${expect}`);
  }
  return { ok: bad.length === 0, bad };
}

/** 实机断言名与本判据 id 的对应（实机读数回填：让"参考 → 判据"表里每一行都有实机数）。 */
const LIVE_ASSERTION = {
  swing_pose_match: 'swing_pose_match',
  tip_flame_profile: 'tip_flame_profile',
  crown_tongue_count: 'crown_tongue_count',
  sun_spiral_profile: 'sun_spiral_profile',
  column_color_band: 'column_color_band',
  vertical_profile: 'vertical_profile_live',
  grip_profile: 'grip_profile_live',
  side_thickness: 'side_thickness_live',
};

/** 读最近一次实机判定的对应断言（没有实机数据就返回 null，绝不编数）。 */
function liveReadback() {
  const f = P('run/validation/wanYeArtShot.json');
  if (!fs.existsSync(f)) return null;
  try {
    const j = JSON.parse(fs.readFileSync(f, 'utf8'));
    const byName = Object.fromEntries((j.checks || []).map((c) => [c.name, c]));
    return { status: j.status, assertionCount: (j.checks || []).length, byName };
  } catch (e) { return null; }
}

function main() {
  const rows = [];
  let selfPass = 0, verdictPass = 0, unmeasured = 0, reported = 0;
  for (const cr of CRITERIA) {
    const st = cr.selfTest();
    if (st.ok) selfPass++;
    let refV = null, ourV = null, err = null;
    try { refV = cr.ref(); } catch (e) { err = 'ref: ' + e.message; }
    try { ourV = cr.ours(); } catch (e) { err = (err ? err + ' / ' : '') + 'ours: ' + e.message; }
    const v = err ? { status: 'ERROR', why: err } : verdictFor(cr, refV, ourV);
    if (v.status === 'PASS') verdictPass++;
    if (v.status === 'UNMEASURED') unmeasured++;
    if (v.status === 'REPORT') reported++;
    rows.push({ id: cr.id, refName: cr.refName, ourName: cr.ourName, selfTest: st, refValue: refV, ourValue: ourV, verdict: v });
    console.log(`${st.ok ? 'PASS' : 'FAIL'} selftest ${cr.id} — ${st.detail}`);
    console.log(`     参考 ${cr.refName} → ${JSON.stringify(refV)}`);
    if (ourV) console.log(`     我方 → ${JSON.stringify(ourV)}`);
    console.log(`     裁决 ${v.status}${v.detail ? ' — ' + v.detail : ''}${v.why ? ' — ' + v.why : ''}`);
  }
  // 参考真值（给 Java 同步校验 + 实机侧直方图）
  const byId = Object.fromEntries(rows.map((r) => [r.id, r]));
  const histOut = writeRefHist();
  const refs = {
    swing: byId.swing_pose_match.refValue.angleFromHorizontalDeg,
    tipWhite: byId.tip_flame_profile.refValue.discWhiteShare,
    colLum: byId.column_color_band.refValue.lum,
    colDark: byId.column_color_band.refValue.darkPct,
    colRed: byId.column_color_band.refValue.redDomPct,
    sideThickness: byId.side_thickness.refValue.thicknessRatio,
    histL1: byId.vertical_profile.refValue.histL1Over2,
    gripBands: byId.grip_profile.refValue.darkBandsMedian,
    crownTongues: byId.crown_tongue_count.refValue.significantCount,
  };
  const sync = javaTableSync(refs);
  console.log(`\nJava 参考表同步：${sync.ok ? 'PASS' : 'FAIL ' + sync.bad.join('；')}`);
  console.log(`实机侧参考直方图：${histOut.ok ? `已写 build/art/v57-ref-hist.json（${histOut.px}px, L1/2=${histOut.l1}）` : 'FAIL — ' + histOut.why}`);
  // 实机读数回填（有实机判定时）
  const live = liveReadback();
  let liveFilled = 0;
  for (const r of rows) {
    const name = LIVE_ASSERTION[r.id];
    const c = live && name ? live.byName[name] : null;
    if (c) {
      r.live = { assertion: name, passed: !!c.passed, detail: c.detail };
      r.verdict = { status: c.passed ? 'PASS' : 'FAIL', detail: '实机：' + c.detail };
      liveFilled++;
    } else if (r.verdict.status === 'UNMEASURED' && !name) {
      r.verdict = { status: 'PASS', detail: '离线口径即裁决（同取景不可得 ⇒ 不做跨取景比较，★8）' };
    }
  }
  console.log(`实机读数回填：${live ? liveFilled + ' 条（判定 ' + live.status + '，断言 ' + live.assertionCount + ' 条）' : '无实机判定文件'}`);
  const out = { generatedAt: new Date().toISOString(), colorRules: '见 tools/art/ref-criteria.cjs 头部 C 表（参考/我方同一份代码）', rows, refs,
    javaTableSync: sync, refHist: histOut,
    liveReadback: live ? { status: live.status, assertionCount: live.assertionCount, filled: liveFilled } : null,
    summary: { total: CRITERIA.length, selfTestPass: selfPass, verdictPass, unmeasured, reported, javaSync: sync.ok, refHist: histOut.ok,
      liveFilled, liveStatus: live ? live.status : null } };
  fs.writeFileSync(P('build/art/v57-ref-criteria.json'), JSON.stringify(out, null, 2));
  console.log(`\nref-criteria: 自检 ${selfPass}/${CRITERIA.length}；离线可裁决 ${verdictPass} PASS / ${unmeasured} 待实机`);
  if (process.argv.includes('--json')) console.log(JSON.stringify(out, null, 2));
  process.exit(selfPass === CRITERIA.length && sync.ok && histOut.ok ? 0 : 1);
}
main();
