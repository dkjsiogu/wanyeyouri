'use strict';
/**
 * v57 ①a：参考 crop ↔ 我们渲染 的**区域对齐**工具（先对齐区域，再谈还原度）。
 *
 * 为什么需要它：历轮的"还原度"是拿"模组 core 贴图中段 v20-44"比"参考 crop-07 整段柱体"——
 * 不是同一块区域，跨区域色统计不能当还原度（工作单背景第 2 条）。
 *
 * 口径（写死；别的工具不许另起一套）：
 *   掩膜 = "武器热材料"规则（赤/品红/高饱和金/墨黑；与 ref-weapon-profile.cjs 的 redink 同源）
 *          → 最大连通域 → 逐行跨度（允许 ≤6px 断裂）→ 剪影（高度 / 最宽 / 12 段剖面 / 质心）。
 *   两侧用**同一条规则**，只是输入图不同（我方渲染 vs 参考 crop 的窗口）。
 *   仿射 = 等比例缩放（参考窗口剪影高 ÷ 我方剪影高）+ 平移（两个剪影质心重合）。
 *   残差 = 24 个采样行的逐行跨度差（绝对 px + 相对参考剪影高）。
 *   可信度 = ①参考掩膜"贴裁剪边界"的行占比 ≤0.25（否则说明背景被并进来）；
 *            ②两侧最宽/高比值的差 ≤0.35（形状量级一致）。
 *   同一区域 = 参考画布上、两侧掩膜**交集**、按参考剪影高度分的 6 带。
 *   对不齐就报 ok:false + 原因（工作单 ★8：不许拿近似的量充数）。
 *
 * 用法：
 *   node tools/art/align-ref.cjs                       # column(crop-07 下 80% 柱体) + full(crop-04)
 *   node tools/art/align-ref.cjs target=column
 *   node tools/art/align-ref.cjs colRender=build/art/v57-column-hi.png
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');

const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

const RENDER_FULL = args.fullRender || 'build/art/blade-front-hi.png';
const RENDER_COL = args.colRender || 'build/art/v57-column-hi.png';
const BANDS = Number(args.bands || 6);
// ★ 两件事分开判：
//   alignOk = "这块区域对得上吗"（掩膜可信 + 仿射自洽）——工具的裁决；
//   shapeResidual = "对上了以后，形状差多少"——这是**还原度的度量**，进 docs/证据包，不当对齐失败的判据。
const TH = {
  borderTouchMax: 0.25,      // 参考掩膜贴裁剪边界行占比
  aspectDeltaMax: 0.40,      // 两侧"最宽/高"相对差
  scaleMin: 0.4, scaleMax: 12,
  shapeRelMeanMax: Number(args.shapeMax || 0.20),   // 残差红线（粗判"形状是否离谱"）
};

/** 武器热材料掩膜（两侧同规则）。 */
function hotMask(img) {
  return L.maskOf(img, (r, g, b) => {
    const { h, s, v } = L.hsv(r, g, b);
    const red = (h >= 330 || h < 22) && s > 0.45 && v > 0.26;
    const magenta = h >= 290 && h < 345 && s > 0.28 && v > 0.45;
    const hotGold = h >= 22 && h < 62 && s > 0.55 && v > 0.55;
    return red || magenta || hotGold || v < 0.34;
  });
}

/** 剪影（掩膜 → 最大连通域 → 逐行跨度 → silhouette），带贴边率。 */
function silhouetteOf(img, { maxGap = 6 } = {}) {
  const raw = hotMask(img);
  const lc = L.largestComponent(raw);
  raw.m = lc.m;
  const spans = L.rowSpans(lc, { maxGap });
  const sil = L.silhouette(spans, 12);
  const ax = L.pcaAxis(lc);
  return {
    mask: lc, spans, sil, ax,
    rawFrac: +raw.frac.toFixed(4), largestShare: +(lc.largestShare || 0).toFixed(4),
    borderTouch: +L.borderTouchFrac(spans, img.width).toFixed(4),
  };
}

/** 在参考画布坐标系里，把窗口行范围之外清零。 */
function windowRows(sil, img, y0, y1) {
  const m = new Uint8Array(sil.mask.m.length);
  for (let y = Math.max(0, y0); y <= Math.min(img.height - 1, y1); y++) {
    for (let x = 0; x < img.width; x++) if (sil.mask.m[y * img.width + x]) m[y * img.width + x] = 1;
  }
  const spans = L.rowSpans({ m, w: img.width, h: img.height }, { maxGap: 6 });
  const s = L.silhouette(spans, 12);
  return { mask: { m, w: img.width, h: img.height }, spans, sil: s, ax: L.pcaAxis({ m, w: img.width, h: img.height }) };
}

const TARGETS = [
  {
    id: 'column',
    ref: 'crop-07-molten-column.png',
    ourRender: RENDER_COL,
    // crop-07 是"纯熔柱特写"（docs/evidence-log R52）。上 20% 是冠部/日轮区域，
    // 其白焰与纸白背景同色系 ⇒ 掩膜会贴边；柱体本体在下 80%（实测 span 220~300px 稳定）。
    refWindowFrac: [0.40, 1.0],
    // 我方只取"熔芯柱体"的模型 y 区间（core 图层的 y 范围），根须/顶冠不参与柱体口径。
    ourModelY: [3.5, 26.9],
    ourModelYAll: [31.625, -8.59],
    why: 'crop-07 = 纯熔柱特写（无人物）；实测 y<40% 是金橙日轮区（金占比 26~85%、无暗块），y≥40% 才是赤红柱体（金 0%、暗 13~48%）⇒ 柱体窗口取 y∈[40%,100%]；我方取 core 图层在日轮下沿以下（模型 y 3.5~26.9）',
  },
  {
    id: 'full',
    ref: 'crop-04-weapon-vertical.png',
    ourRender: RENDER_FULL,
    refWindowFrac: [0.0, 0.72],
    why: 'crop-04 = 竖持整把武器；已知含人物下半身（docs/evidence-log.md R51）⇒ 只取上 72%（武器本体段）做同区域比较',
  },
];

function runTarget(t) {
  const refImg = L.loadRef(t.ref);
  const ourImg = L.loadPNG(t.ourRender);
  const refAll = silhouetteOf(refImg);
  const y0 = Math.round(t.refWindowFrac[0] * refImg.height);
  const y1 = Math.round(t.refWindowFrac[1] * refImg.height) - 1;
  const refWin = windowRows(refAll, refImg, y0, y1);
  const ourAll = silhouetteOf(ourImg);
  // 我方窗口：按模型 y 区间折算到渲染像素行（alpha bbox 的上下端 = 模型 y 的上下端）
  let our = ourAll;
  if (t.ourModelY) {
    const bb = L.bboxOf(L.maskOf(ourImg, () => true));
    const [mA, mB] = t.ourModelYAll;      // mA = 顶部（像素 y 小）
    const pxPerUnit = (bb.y1 - bb.y0) / (mA - mB);
    const py = (modelY) => Math.round(bb.y0 + (mA - modelY) * pxPerUnit);
    const oy0 = py(t.ourModelY[1]), oy1 = py(t.ourModelY[0]);
    const win = windowRows(ourAll, ourImg, oy0, oy1);
    our = { ...ourAll, mask: win.mask, spans: win.spans, sil: win.sil, ax: win.ax };
    our.pixelWindow = { y0: oy0, y1: oy1, pxPerUnit: +pxPerUnit.toFixed(3) };
  }
  const out = {
    id: t.id, ref: t.ref, ourRender: t.ourRender, why: t.why,
    refWindow: { y0, y1, frac: t.refWindowFrac },
  };
  if (t.ourModelY) out.ourWindow = { modelY: t.ourModelY, ...our.pixelWindow };
  if (refWin.sil.empty || our.sil.empty) {
    return { ...out, ok: false, reason: `剪影为空（refEmpty=${!!refWin.sil.empty} ourEmpty=${!!our.sil.empty}）` };
  }
  const aff = L.affineFromSilhouette(
    { height: our.sil.height, cx: our.ax.cx, cy: our.ax.cy },
    { height: refWin.sil.height, cx: refWin.ax.cx, cy: refWin.ax.cy });
  const aligned = L.warpToCanvas(ourImg, refImg.width, refImg.height, aff);
  const alignedSil = silhouetteOf(aligned);
  const res = L.alignResidual(ourAll.spans, refWin.spans, aff, 24);
  // 交集掩膜 = 同一区域
  const inter = new Uint8Array(refImg.width * refImg.height);
  let interN = 0;
  for (let i = 0; i < inter.length; i++) if (refWin.mask.m[i] && alignedSil.mask.m[i]) { inter[i] = 1; interN++; }
  const interMask = { m: inter, w: refImg.width, h: refImg.height, n: interN };
  const aspectDelta = Math.abs(refWin.sil.aspectWidestOverH - our.sil.aspectWidestOverH);
  const credible = refWin.borderTouch === undefined ? refAll.borderTouch <= TH.borderTouchMax : L.borderTouchFrac(refWin.spans, refImg.width) <= TH.borderTouchMax;
  const borderTouch = L.borderTouchFrac(refWin.spans, refImg.width);
  const bands = [];
  for (let b = 0; b < BANDS; b++) {
    const by0 = Math.round(refWin.sil.top + (b * refWin.sil.height) / BANDS);
    const by1 = Math.round(refWin.sil.top + ((b + 1) * refWin.sil.height) / BANDS) - 1;
    const bm = new Uint8Array(inter.length);
    let n = 0;
    for (let y = Math.max(0, by0); y <= Math.min(refImg.height - 1, by1); y++) {
      for (let x = 0; x < refImg.width; x++) {
        const i = y * refImg.width + x;
        if (inter[i]) { bm[i] = 1; n++; }
      }
    }
    if (!n) { bands.push({ band: b, y0: by0, y1: by1, px: 0 }); continue; }
    const m = { m: bm, w: refImg.width, h: refImg.height, n };
    const a = L.statsForMask(refImg, m), c = L.statsForMask(aligned, m);
    bands.push({
      band: b, y0: by0, y1: by1, px: n,
      ref: { meanHex: a.meanHex, lum: a.lum, darkPct: a.darkPct, redDomPct: a.redDomPct, brightRedPct: a.brightRedPct },
      ours: { meanHex: c.meanHex, lum: c.lum, darkPct: c.darkPct, redDomPct: c.redDomPct, brightRedPct: c.brightRedPct },
    });
  }
  const wholeRef = L.statsForMask(refImg, interMask), wholeOurs = L.statsForMask(aligned, interMask);
  const normHist = (st) => (st.n ? st.hist.map((v) => +(v / st.n).toFixed(6)) : null);
  // ★ v57：实机侧 `vertical_profile_live` 用的是"武器核心色"（赤/品红/白热）——参考侧必须同口径，
  //   否则量的不是同一件事（第一版拿"武器族"口径，实测 L1/2 0.85 全是背景干扰）。
  const isCore = (r, g, b) => {
    const { h, s, v } = L.hsv(r, g, b);
    const red = (h >= 330 || h < 16) && s > 0.45 && v > 0.25;
    const magenta = h >= 290 && h < 345 && s > 0.30 && v > 0.45;
    return red || magenta || (v > 0.86 && s < 0.24);
  };
  const coreMaskRef = { m: new Uint8Array(inter.length), w: refImg.width, h: refImg.height, n: 0 };
  const coreMaskOurs = { m: new Uint8Array(inter.length), w: refImg.width, h: refImg.height, n: 0 };
  for (let i = 0; i < inter.length; i++) {
    if (!inter[i]) continue;
    const x = i % refImg.width, y = (i - x) / refImg.width;
    const a = L.gp(refImg, x, y), b2 = L.gp(aligned, x, y);
    if (isCore(a[0], a[1], a[2])) { coreMaskRef.m[i] = 1; coreMaskRef.n++; }
    if (isCore(b2[0], b2[1], b2[2])) { coreMaskOurs.m[i] = 1; coreMaskOurs.n++; }
  }
  const coreRefStats = L.statsForMask(refImg, coreMaskRef), coreOursStats = L.statsForMask(aligned, coreMaskOurs);
  const coreL1 = L.histL1(coreRefStats, coreOursStats);
  const l1 = interN > 500 ? L.histL1(wholeRef, wholeOurs) : null;
  const shapeOk = res.relMeanAbs !== null && res.relMeanAbs <= TH.shapeRelMeanMax;
  const ok = credible && aspectDelta <= TH.aspectDeltaMax && aff.scale >= TH.scaleMin && aff.scale <= TH.scaleMax;
  const restxt = [
    credible ? null : `参考剪影不可信：掩膜贴裁剪边界行占比 ${(borderTouch * 100).toFixed(0)}% > ${(TH.borderTouchMax * 100).toFixed(0)}%`,
    aspectDelta <= TH.aspectDeltaMax ? null : `最宽/高比差 ${aspectDelta.toFixed(3)} > ${TH.aspectDeltaMax}（形状量级不一致，对齐结果不可用）`,
    aff.scale >= TH.scaleMin && aff.scale <= TH.scaleMax ? null : `缩放 ${aff.scale} 超出合理区间`,
  ].filter(Boolean);
  out.ok = ok;
  out.shapeOk = shapeOk;
  out.reason = ok ? null : restxt.join('；');
  out.ourSilhouette = { w: ourImg.width, h: ourImg.height, silHeight: our.sil.height, widest: our.sil.widestSpan, widestAt: our.sil.widestAt, aspect: our.sil.aspectWidestOverH, profile: our.sil.profile.map((p) => p.mean), cx: +our.ax.cx.toFixed(1), cy: +our.ax.cy.toFixed(1) };
  out.refSilhouette = { w: refImg.width, h: refImg.height, rawFrac: refAll.rawFrac, windowFrac: borderTouch, silHeight: refWin.sil.height, top: refWin.sil.top, bottom: refWin.sil.bottom, widest: refWin.sil.widestSpan, widestAt: refWin.sil.widestAt, aspect: refWin.sil.aspectWidestOverH, profile: refWin.sil.profile.map((p) => p.mean), cx: +refWin.ax.cx.toFixed(1), cy: +refWin.ax.cy.toFixed(1) };
  out.affine = aff;
  out.residual = { rows: res.rows, meanAbsPx: res.meanAbs, maxAbsPx: res.maxAbs, meanSignedPx: res.meanSigned, relMeanAbs: res.relMeanAbs, maxAbsRel: +(res.maxAbs / refWin.sil.height).toFixed(4), shapeOk, shapeRelMeanMax: TH.shapeRelMeanMax, note: '残差 = 对齐后两侧逐行跨度的差，是"形状差多少"的度量；对齐成不成立看 ok（掩膜可信 + 仿射自洽）' };
  out.sameRegion = {
    definition: `参考窗口剪影内、两侧掩膜交集、按参考剪影高度 ${BANDS} 带`,
    intersectPx: interN,
    wholeRef: { ...wholeRef, hist: undefined, histNorm: normHist(wholeRef) },
    wholeOurs: { ...wholeOurs, hist: undefined, histNorm: normHist(wholeOurs) },
    coreHist: {
      rule: '武器核心色：赤(h≥330 或 <16, s>0.45, v>0.25) / 品红(290~345, s>0.30, v>0.45) / 白热(v>0.86, s<0.24)',
      refPx: coreMaskRef.n, oursPx: coreMaskOurs.n,
      refNorm: normHist(coreRefStats), oursNorm: normHist(coreOursStats),
      l1Over2: coreL1 ? coreL1.l1Over2 : null,
    },
    histL1Over2: l1 ? l1.l1Over2 : null, bands,
  };
  out.thresholds = TH;

  L.savePNG(`build/art/v57-align-${t.id}.png`, L.sideBySide(refImg, aligned, 10));
  L.savePNG(`build/art/v57-align-${t.id}-diff.png`, L.diffImage(refImg, aligned));
  fs.writeFileSync(path.join(L.ROOT, `build/art/v57-align-${t.id}.json`), JSON.stringify(out, null, 2));
  return out;
}

const list = args.target ? TARGETS.filter((t) => t.id === args.target) : TARGETS;
let pass = 0;
for (const t of list) {
  const r = runTarget(t);
  console.log(`\n[${r.id}] ${r.ref} ↔ ${r.ourRender}`);
  console.log(`  窗口：y∈[${r.refWindow.y0},${r.refWindow.y1}]（${(r.refWindow.frac[0] * 100).toFixed(0)}%~${(r.refWindow.frac[1] * 100).toFixed(0)}%）—— ${r.why}`);
  if (r.refSilhouette) {
    console.log(`  参考剪影：高 ${r.refSilhouette.silHeight}px 最宽 ${r.refSilhouette.widest}px@${(r.refSilhouette.widestAt * 100).toFixed(0)}% 最宽/高=${r.refSilhouette.aspect} 贴边率=${(r.refSilhouette.windowFrac * 100).toFixed(0)}%`);
    console.log(`  我方剪影：高 ${r.ourSilhouette.silHeight}px 最宽 ${r.ourSilhouette.widest}px@${(r.ourSilhouette.widestAt * 100).toFixed(0)}% 最宽/高=${r.ourSilhouette.aspect}`);
    console.log(`  仿射 scale=${r.affine.scale.toFixed(3)} 对齐残差(形状差) mean|Δ|=${r.residual.meanAbsPx}px（相对 ${r.residual.relMeanAbs}，粗线 ≤${TH.shapeRelMeanMax}）max=${r.residual.maxAbsPx}px（相对 ${r.residual.maxAbsRel}） shapeOk=${r.shapeOk}`);
    console.log(`  同区域整段（交集 ${r.sameRegion.intersectPx}px）：参考 ${r.sameRegion.wholeRef.meanHex} lum=${r.sameRegion.wholeRef.lum} dark=${r.sameRegion.wholeRef.darkPct}% redDom=${r.sameRegion.wholeRef.redDomPct}%`);
    console.log(`                              我方 ${r.sameRegion.wholeOurs.meanHex} lum=${r.sameRegion.wholeOurs.lum} dark=${r.sameRegion.wholeOurs.darkPct}% redDom=${r.sameRegion.wholeOurs.redDomPct}%  histL1/2=${r.sameRegion.histL1Over2}`);
    console.log(`  → ${r.ok ? 'PASS' : 'FAIL: ' + r.reason}`);
  } else {
    console.log(`  → FAIL: ${r.reason || '(无剪影)'}`);
  }
  if (r.ok) pass++;
}
console.log(`\nalign-ref: ${pass}/${list.length} PASS`);
process.exit(pass === list.length ? 0 : 1);
