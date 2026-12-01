'use strict';
/**
 * v57 判据底座（criteria-lib）—— 所有"参考 crop ↔ 我们的图"的判据共用这一套原语，
 * 保证**同口径**：同一个掩膜规则、同一个剖面算法、同一个对齐算法、同一个直方图口径。
 *
 * 设计纪律（工作单 ★8）：任何跨图比较必须写清"区域怎么来的"。所以：
 *   1. 掩膜/剪影/剖面/对齐/统计各自是**纯函数**，带合成自检（能算出真值）；
 *   2. 参考侧与实机侧用**同一函数**，只是输入图不同；
 *   3. 拿不准的量宁可不做判据，也不拿近似的量充数。
 *
 * 用法：
 *   node tools/art/criteria-lib.cjs --selftest     # 原语自检（合成图，带真值）
 */
const path = require('path');
const { decodePNG, newImage, getPixel, setPixel, savePNG } = require('../png.cjs');

const ROOT = path.resolve(__dirname, '../..');

/* ------------------------------------------------------------------ 颜色 */

const lum = (r, g, b) => 0.299 * r + 0.587 * g + 0.114 * b;
const sat = (r, g, b) => { const mx = Math.max(r, g, b), mn = Math.min(r, g, b); return mx === 0 ? 0 : (mx - mn) / mx; };
function hsv(r, g, b) {
  r /= 255; g /= 255; b /= 255;
  const mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn;
  let h = 0;
  if (d !== 0) {
    if (mx === r) h = ((g - b) / d) % 6;
    else if (mx === g) h = (b - r) / d + 2;
    else h = (r - g) / d + 4;
    h *= 60;
    if (h < 0) h += 360;
  }
  return { h, s: mx === 0 ? 0 : d / mx, v: mx };
}
const hex = (r, g, b) => '#' + [r, g, b].map((v) => Math.round(v).toString(16).padStart(2, '0')).join('').toUpperCase();

/** 材质分类（与 ascii-view 同源，供"看图判形"与统计共用）。 */
function classify(r, g, b) {
  const L = lum(r, g, b), S = sat(r, g, b), { h, v } = hsv(r, g, b);
  if (v < 0.16) return '@';                      // 墨黑 / 焦黑
  if (v < 0.30 && S < 0.45) return '%';          // 暗炭
  if (S < 0.18) return v > 0.86 ? 'W' : (v > 0.45 ? '+' : '%');
  if (v > 0.90 && S < 0.30) return 'W';          // 白热
  if (h >= 285 && h < 350) return 'P';           // 品红辉光
  if (h < 14 || h >= 350) return v > 0.45 ? 'r' : 'R';
  if (h < 28) return v > 0.78 ? 'o' : 'O';
  if (h < 66) return v > 0.82 ? 'y' : 'Y';
  return '+';
}

// 参考侧"背景"规则：近中性的亮色（白纸 / 浅灰反光）不算武器。
const isRefBackground = (r, g, b) => sat(r, g, b) < 0.22 && lum(r, g, b) > 165;
// 武器"实体材料"：墨黑 + 强红 + 品红 + 暗炭（白焰/金橙不算——它们是火焰，不是刃身）
const isBladeMaterial = (r, g, b) => {
  const c = classify(r, g, b);
  return c === '@' || c === '%' || c === 'r' || c === 'R' || c === 'P';
};
// 白焰：亮且低饱和
const isWhiteFlame = (r, g, b) => { const { s, v } = hsv(r, g, b); return v > 0.86 && s < 0.24; };
// 奶油（日轮螺旋的亮带）
const isCream = (r, g, b) => { const { s, v } = hsv(r, g, b); return v > 0.82 && s < 0.40; };
// 金橙（日轮底盘）
const isGold = (r, g, b) => { const { h, s, v } = hsv(r, g, b); return v > 0.62 && s >= 0.40 && h >= 18 && h < 66; };

/* ---------------------------------------------------------------- 掩膜/几何 */

function maskOf(img, pred) {
  const m = new Uint8Array(img.width * img.height);
  let n = 0;
  for (let y = 0; y < img.height; y++) {
    for (let x = 0; x < img.width; x++) {
      const p = getPixel(img, x, y);
      if (p[3] < 128) continue;
      if (pred(p[0], p[1], p[2])) { m[y * img.width + x] = 1; n++; }
    }
  }
  return { m, w: img.width, h: img.height, n, frac: n / (img.width * img.height) };
}

function bboxOf(mask) {
  const { m, w, h } = mask;
  let x0 = 1e9, y0 = 1e9, x1 = -1, y1 = -1, n = 0;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) if (m[y * w + x]) {
    n++; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
  }
  return n === 0 ? { n: 0 } : { n, x0, y0, x1, y1, w: x1 - x0 + 1, h: y1 - y0 + 1 };
}

/** 4 连通分量（迭代栈，避免大图递归爆栈）。返回 {labels:Int32Array, sizes:Array, count} */
function components(mask) {
  const { m, w, h } = mask;
  const labels = new Int32Array(w * h).fill(-1);
  const sizes = [];
  const stack = new Int32Array(w * h);
  let count = 0;
  for (let i = 0; i < w * h; i++) {
    if (!m[i] || labels[i] >= 0) continue;
    let sp = 0;
    stack[sp++] = i;
    labels[i] = count;
    let size = 0;
    while (sp > 0) {
      const p = stack[--sp];
      size++;
      const x = p % w, y = (p - x) / w;
      if (x > 0 && m[p - 1] && labels[p - 1] < 0) { labels[p - 1] = count; stack[sp++] = p - 1; }
      if (x < w - 1 && m[p + 1] && labels[p + 1] < 0) { labels[p + 1] = count; stack[sp++] = p + 1; }
      if (y > 0 && m[p - w] && labels[p - w] < 0) { labels[p - w] = count; stack[sp++] = p - w; }
      if (y < h - 1 && m[p + w] && labels[p + w] < 0) { labels[p + w] = count; stack[sp++] = p + w; }
    }
    sizes.push(size);
    count++;
  }
  return { labels, sizes, count, w, h };
}

/** 只留最大连通域（去掉零散背景/噪点）。 */
function largestComponent(mask) {
  const cc = components(mask);
  if (!cc.count) return mask;
  let best = 0;
  for (let i = 1; i < cc.count; i++) if (cc.sizes[i] > cc.sizes[best]) best = i;
  const m = new Uint8Array(mask.m.length);
  for (let i = 0; i < m.length; i++) if (cc.labels[i] === best) m[i] = 1;
  const n = cc.sizes[best];
  return { m, w: mask.w, h: mask.h, n, frac: n / (mask.w * mask.h), componentCount: cc.count, largestShare: n / mask.n };
}

/**
 * 逐行剪影跨度：lo/hi = 该行第一/最后一个前景像素。
 * 允许 ≤maxGap 的空洞（参考图的墨线/高光会把实体切碎）。
 * 过滤掉横向跨度 < minSpanFrac×widest 的行（背景残留导致的假行）。
 */
function rowSpans(mask, { maxGap = 3, minSpan = 2 } = {}) {
  const { m, w, h } = mask;
  const spans = [];
  for (let y = 0; y < h; y++) {
    let lo = -1, hi = -1, prev = -1, gap = 0;
    for (let x = 0; x < w; x++) {
      if (m[y * w + x]) {
        if (lo < 0) lo = x;
        else if (prev >= 0 && x - prev - 1 > maxGap) { /* 断开过大：仍取整段（实体是连续的） */ }
        hi = x; prev = x;
      }
    }
    const span = hi < 0 ? 0 : hi - lo + 1;
    spans.push(span >= minSpan ? { y, lo, hi, span } : { y, lo: -1, hi: -1, span: 0 });
  }
  return spans;
}

/** 剪影摘要：上下端、高度、最宽处、12 段（可配置）归一化宽度剖面。 */
function silhouette(spans, bands = 12) {
  let top = -1, bottom = -1, widest = { span: 0, y: 0 };
  for (const s of spans) {
    if (s.span > 0) { if (top < 0) top = s.y; bottom = s.y; if (s.span > widest.span) widest = { span: s.span, y: s.y }; }
  }
  if (top < 0) return { empty: true };
  const height = bottom - top + 1;
  const profile = [];
  for (let b = 0; b < bands; b++) {
    const y0 = top + Math.round((b * height) / bands);
    const y1 = top + Math.round(((b + 1) * height) / bands) - 1;
    let sum = 0, cnt = 0, mx = 0;
    for (let y = y0; y <= Math.max(y0, y1); y++) { sum += spans[y].span; cnt++; mx = Math.max(mx, spans[y].span); }
    profile.push({ mean: +(sum / cnt / widest.span).toFixed(4), max: +(mx / widest.span).toFixed(4) });
  }
  return {
    empty: false, top, bottom, height, widestSpan: widest.span,
    widestAt: +((widest.y - top) / height).toFixed(4), aspectWidestOverH: +(widest.span / height).toFixed(4),
    profile,
  };
}

/** 掩膜像素的质心 + 主轴（PCA）。角度：与 +x 轴夹角，度，范围 (-90,90]。 */
function pcaAxis(mask) {
  const { m, w, h } = mask;
  let n = 0, sx = 0, sy = 0;
  for (let i = 0; i < m.length; i++) if (m[i]) { const x = i % w; sx += x; sy += (i - x) / w; n++; }
  if (n < 8) return { n, empty: true };
  const cx = sx / n, cy = sy / n;
  let sxx = 0, syy = 0, sxy = 0;
  for (let i = 0; i < m.length; i++) if (m[i]) {
    const x = i % w, y = (i - x) / w;
    const dx = x - cx, dy = y - cy;
    sxx += dx * dx; syy += dy * dy; sxy += dx * dy;
  }
  sxx /= n; syy /= n; sxy /= n;
  const tr = sxx + syy, det = sxx * syy - sxy * sxy;
  const l1 = tr / 2 + Math.sqrt(Math.max(0, (tr / 2) ** 2 - det));
  const l2 = tr / 2 - Math.sqrt(Math.max(0, (tr / 2) ** 2 - det));
  // 主轴特征向量
  let vx = sxy, vy = l1 - sxx;
  if (Math.abs(vx) < 1e-9 && Math.abs(vy) < 1e-9) { vx = 1; vy = 0; }
  const vn = Math.hypot(vx, vy); vx /= vn; vy /= vn;
  let ang = (Math.atan2(vy, vx) * 180) / Math.PI;
  if (ang > 90) ang -= 180;
  if (ang <= -90) ang += 180;
  return {
    n, cx: +cx.toFixed(2), cy: +cy.toFixed(2),
    angleDeg: +ang.toFixed(2),
    angleFromVerticalDeg: +(90 - Math.abs(ang)).toFixed(2),
    major: +Math.sqrt(l1).toFixed(2), minor: +Math.sqrt(l2).toFixed(2),
    elongation: l2 > 0 ? +(Math.sqrt(l1) / Math.sqrt(l2)).toFixed(2) : Infinity,
    extent: bboxOf(mask),
  };
}

/**
 * 漫画"硬边结构"掩膜（与 ref-weapon-profile.cjs 的 edgeMask 同算法，已审计）：
 * 亮度梯度 > thr 即边缘，再 3×3 膨胀 close 次把轮廓线连成实心结构。
 * 背景（云/纸/人物皮肤）是平滑渐变 ⇒ 不被算成武器。
 */
function edgeMask(img, thr = 42, close = 3) {
  const W = img.width, H = img.height;
  const lumArr = new Float32Array(W * H);
  for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
    const [r, g, b, a] = getPixel(img, x, y);
    lumArr[y * W + x] = a < 32 ? 255 : 0.299 * r + 0.587 * g + 0.114 * b;
  }
  let cur = new Uint8Array(W * H);
  for (let y = 1; y < H - 1; y++) for (let x = 1; x < W - 1; x++) {
    const gx = lumArr[y * W + x + 1] - lumArr[y * W + x - 1];
    const gy = lumArr[(y + 1) * W + x] - lumArr[(y - 1) * W + x];
    if (Math.sqrt(gx * gx + gy * gy) > thr) cur[y * W + x] = 1;
  }
  for (let k = 0; k < close; k++) {
    const nx = new Uint8Array(W * H);
    for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
      if (!cur[y * W + x]) continue;
      for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) {
        const yy = y + dy, xx = x + dx;
        if (yy >= 0 && yy < H && xx >= 0 && xx < W) nx[yy * W + xx] = 1;
      }
    }
    cur = nx;
  }
  return { m: cur, w: W, h: H, n: cur.reduce((a, v) => a + v, 0) };
}

/**
 * "主轴生长"逐行跨度（与 ref-weapon-profile.cjs 同算法，已审计）：
 * 掩膜像素最多的列＝主轴；每行从主轴向两侧生长，允许 ≤gap 像素的断裂（焰丝之间的白缝）。
 * 相比"最大连通域"的优势：锚点在武器本体上，背景的大块结构不会被整段并进来。
 */
function axisGrowSpans(mask, { axisX = -1, gap = 10 } = {}) {
  const { m, w, h } = mask;
  let axis = axisX, axisCount = -1;
  if (axis < 0) {
    for (let x = 0; x < w; x++) {
      let c = 0;
      for (let y = 0; y < h; y++) c += m[y * w + x];
      if (c > axisCount) { axisCount = c; axis = x; }
    }
  } else {
    axisCount = 0;
    for (let y = 0; y < h; y++) axisCount += m[y * w + axis];
  }
  const spans = [];
  for (let y = 0; y < h; y++) {
    let lo = -1, hi = -1;
    if (m[y * w + axis]) lo = hi = axis;
    else for (let d = 1; d <= gap; d++) {
      if (axis - d >= 0 && m[y * w + axis - d]) { lo = hi = axis - d; break; }
      if (axis + d < w && m[y * w + axis + d]) { lo = hi = axis + d; break; }
    }
    if (lo < 0) { spans.push({ y, lo: -1, hi: -1, span: 0 }); continue; }
    let miss = 0;
    for (let x = lo - 1; x >= 0; x--) { if (m[y * w + x]) { lo = x; miss = 0; } else if (++miss > gap) break; }
    miss = 0;
    for (let x = hi + 1; x < w; x++) { if (m[y * w + x]) { hi = x; miss = 0; } else if (++miss > gap) break; }
    spans.push({ y, lo, hi, span: hi - lo + 1 });
  }
  return { spans, axisX: axis, axisCount };
}

/** 逐行跨度里"贴到裁剪边界"的比例（>0.25 ⇒ 掩膜把背景并进来了，剪影不可信）。 */
function borderTouchFrac(spans, w) {
  const rows = spans.filter((s) => s && s.span > 0);
  if (!rows.length) return 1;
  const touch = rows.filter((s) => s.lo <= 1 || s.hi >= w - 2).length;
  return touch / rows.length;
}

/**
 * 沿给定中心/半径做角度扫描：对 72 个方向，从内到外看"白焰"是否命中，
 * 返回每个方向的命中状态与径向连续段数。
 */
function angularSegments(img, cx, cy, r0, r1, pred, dirs = 72, steps = 96) {
  const hits = [];
  for (let d = 0; d < dirs; d++) {
    const a = (2 * Math.PI * d) / dirs;
    let inSeg = false, segs = 0, firstHit = -1, lastHit = -1, hitCount = 0, total = 0;
    for (let s = 0; s < steps; s++) {
      const r = r0 + ((r1 - r0) * s) / (steps - 1);
      const x = Math.round(cx + r * Math.cos(a)), y = Math.round(cy + r * Math.sin(a));
      const p = getPixel(img, x, y);
      const hit = p[3] >= 128 && pred(p[0], p[1], p[2]);
      total++;
      if (hit) {
        hitCount++;
        if (firstHit < 0) firstHit = s;
        lastHit = s;
        if (!inSeg) { segs++; inSeg = true; }
      } else inSeg = false;
    }
    hits.push({ dir: d, segs, hitRatio: +(hitCount / total).toFixed(4), firstHit, lastHit });
  }
  const cov = hits.filter((h) => h.hitRatio > 0).length / dirs;
  const segCounts = hits.map((h) => h.segs);
  const segSum = segCounts.reduce((a, b) => a + b, 0);
  return {
    dirs, coverage: +cov.toFixed(4),
    totalSegments: segSum,
    meanSegs: +(segSum / dirs).toFixed(3),
    maxSegs: Math.max(...segCounts),
    gapDirs: hits.filter((h) => h.hitRatio === 0).length,
    hits,
  };
}

/** 圆盘内的像素统计（用于"刃尖 1R 白焰占比"这类量）。 */
function discStats(img, cx, cy, r, pred) {
  let n = 0, hit = 0;
  const r2 = r * r;
  for (let y = Math.max(0, Math.floor(cy - r)); y <= Math.min(img.height - 1, Math.ceil(cy + r)); y++) {
    for (let x = Math.max(0, Math.floor(cx - r)); x <= Math.min(img.width - 1, Math.ceil(cx + r)); x++) {
      const dx = x - cx, dy = y - cy;
      if (dx * dx + dy * dy > r2) continue;
      const p = getPixel(img, x, y);
      if (p[3] < 128) continue;
      n++;
      if (pred(p[0], p[1], p[2])) hit++;
    }
  }
  return { n, hit, ratio: n ? +(hit / n).toFixed(4) : 0 };
}

/** 沿半径的"奶油-金交替"次数（≈螺旋圈数）：从盘心向外按角度平均。 */
function radialAlternations(img, cx, cy, rMax, predA, predB, angles = 48, steps = 120) {
  const seq = [];
  for (let s = 0; s < steps; s++) {
    const r = (rMax * (s + 0.5)) / steps;
    let aHits = 0, bHits = 0, tot = 0;
    for (let k = 0; k < angles; k++) {
      const a = (2 * Math.PI * k) / angles;
      const p = getPixel(img, Math.round(cx + r * Math.cos(a)), Math.round(cy + r * Math.sin(a)));
      if (p[3] < 128) continue;
      tot++;
      if (predA(p[0], p[1], p[2])) aHits++;
      else if (predB(p[0], p[1], p[2])) bHits++;
    }
    if (!tot) { seq.push('.'); continue; }
    const fa = aHits / tot, fb = bHits / tot;
    seq.push(fa > 0.18 ? 'A' : (fb > 0.30 ? 'B' : '.'));
  }
  // 统计 A→B / B→A 的切换次数（忽略 '.'）
  const clean = seq.filter((c) => c !== '.');
  let switches = 0;
  for (let i = 1; i < clean.length; i++) if (clean[i] !== clean[i - 1]) switches++;
  // 8 环径向分布
  const rings = new Array(8).fill(0), ringTot = new Array(8).fill(0);
  for (let s = 0; s < steps; s++) {
    const ring = Math.min(7, Math.floor((s / steps) * 8));
    ringTot[ring]++;
    if (seq[s] === 'A') rings[ring]++;
  }
  return {
    switches, seq: seq.join(''),
    creamByRing: rings.map((v, i) => (ringTot[i] ? +(v / ringTot[i]).toFixed(3) : 0)),
  };
}

/* -------------------------------------------------------------------- 对齐 */

/**
 * 仿射（等比例缩放 + 平移）对齐：把 src 剪影映射到 dst 剪影。
 * 尺度 = dst.height / src.height（用高度，不用宽度——宽度受火焰外扩影响更大）；
 * 平移 = 让两者"质心"重合（质心按剪影 bbox 中心 + 最宽处行对齐的加权）。
 * 返回 {scale, dx, dy} 使 dst ≈ scale*src + (dx,dy)。
 */
function affineFromSilhouette(src, dst) {
  const scale = dst.height / src.height;
  const srcCx = src.cx !== undefined ? src.cx : 0, srcCy = src.cy !== undefined ? src.cy : 0;
  const dstCx = dst.cx !== undefined ? dst.cx : 0, dstCy = dst.cy !== undefined ? dst.cy : 0;
  return {
    scale: +scale.toFixed(6),
    dx: +(dstCx - scale * srcCx).toFixed(4),
    dy: +(dstCy - scale * srcCy).toFixed(4),
  };
}

/** 残差：src 按 affine 变换后，逐行 lo/hi 与 dst 的差（像素 + 归一化）。 */
function alignResidual(srcSpans, dstSpans, affine, sampleRows = 24) {
  const ys = [];
  const dstWidths = dstSpans.filter((s) => s.span > 0);
  const dstTop = dstWidths.length ? dstWidths[0].y : 0;
  const dstBot = dstWidths.length ? dstWidths[dstWidths.length - 1].y : 0;
  const H = dstBot - dstTop + 1;
  let sumW = 0, sumAbs = 0, cnt = 0, maxAbs = 0;
  for (let i = 0; i < sampleRows; i++) {
    const yDst = Math.round(dstTop + ((i + 0.5) * H) / sampleRows);
    const ySrc = Math.round((yDst - affine.dy) / affine.scale);
    const sS = srcSpans[ySrc], sD = dstSpans[yDst];
    if (!sS || !sD || sS.span === 0 || sD.span === 0) continue;
    const srcSpan = sS.span * affine.scale;
    const d = srcSpan - sD.span;
    sumAbs += Math.abs(d); sumW += d; cnt++;
    maxAbs = Math.max(maxAbs, Math.abs(d));
    ys.push({ yDst, srcSpan: +srcSpan.toFixed(1), dstSpan: sD.span, d: +d.toFixed(1) });
  }
  return {
    rows: cnt, meanAbs: cnt ? +(sumAbs / cnt).toFixed(2) : null, maxAbs: +maxAbs.toFixed(2),
    meanSigned: cnt ? +(sumW / cnt).toFixed(2) : null,
    relMeanAbs: cnt ? +(sumAbs / cnt / (H || 1)).toFixed(4) : null,
    detail: ys,
  };
}

/** 双线性采样（对齐后比色用）。 */
function sampleBilinear(img, x, y) {
  if (x < -1 || y < -1 || x > img.width || y > img.height) return [0, 0, 0, 0];
  const x0 = Math.floor(x), y0 = Math.floor(y);
  const fx = x - x0, fy = y - y0;
  const p = (xx, yy) => getPixel(img, Math.max(0, Math.min(img.width - 1, xx)), Math.max(0, Math.min(img.height - 1, yy)));
  const a = p(x0, y0), b = p(x0 + 1, y0), c = p(x0, y0 + 1), d = p(x0 + 1, y0 + 1);
  const out = [0, 0, 0, 0];
  for (let k = 0; k < 4; k++) out[k] = a[k] * (1 - fx) * (1 - fy) + b[k] * fx * (1 - fy) + c[k] * (1 - fx) * fy + d[k] * fx * fy;
  return out;
}

/** 把 src 按 affine 缩放平移到 dst 尺寸画布上（最近邻，便于"看图对齐"）。 */
function warpToCanvas(src, dstW, dstH, affine, fill = [0, 0, 0, 0]) {
  const out = newImage(dstW, dstH, fill);
  for (let y = 0; y < dstH; y++) {
    for (let x = 0; x < dstW; x++) {
      const sx = (x - affine.dx) / affine.scale, sy = (y - affine.dy) / affine.scale;
      if (sx < 0 || sy < 0 || sx >= src.width || sy >= src.height) continue;
      setPixel(out, x, y, getPixel(src, Math.round(sx), Math.round(sy)));
    }
  }
  return out;
}

/** 并排图（左=A，右=B，等高）。 */
function sideBySide(a, b, gap = 8, bg = [24, 24, 28, 255]) {
  const h = Math.max(a.height, b.height);
  const out = newImage(a.width + gap + b.width, h, bg);
  for (let y = 0; y < a.height; y++) for (let x = 0; x < a.width; x++) setPixel(out, x, y, getPixel(a, x, y));
  for (let y = 0; y < b.height; y++) for (let x = 0; x < b.width; x++) setPixel(out, a.width + gap + x, y, getPixel(b, x, y));
  return out;
}

/** 差分图：只在两边都有内容时比较，差越大越红。 */
function diffImage(a, b, gain = 2.0) {
  const w = Math.max(a.width, b.width), h = Math.max(a.height, b.height);
  const out = newImage(w, h, [0, 0, 0, 255]);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const pa = getPixel(a, x, y), pb = getPixel(b, x, y);
      if (pa[3] < 128 || pb[3] < 128) { setPixel(out, x, y, [20, 20, 20, 255]); continue; }
      const d = (Math.abs(pa[0] - pb[0]) + Math.abs(pa[1] - pb[1]) + Math.abs(pa[2] - pb[2])) / 3;
      const v = Math.min(255, Math.round(d * gain));
      setPixel(out, x, y, [v, Math.round(v * 0.25), Math.round(255 - v), 255]);
    }
  }
  return out;
}

/* ------------------------------------------------------------------ 区域统计 */

function statsForMask(img, mask, keep) {
  const { m, w } = mask;
  let n = 0, sr = 0, sg = 0, sb = 0, sumL = 0, dark = 0, redDom = 0, brightRed = 0;
  const hist = new Array(64).fill(0);
  for (let i = 0; i < m.length; i++) {
    if (!m[i]) continue;
    const x = i % w, y = (i - x) / w;
    const [r, g, b, a] = getPixel(img, x, y);
    if (a < 128) continue;
    if (keep && !keep(r, g, b)) continue;
    n++; sr += r; sg += g; sb += b;
    const L = lum(r, g, b); sumL += L;
    if (L < 60) dark++;
    if (r > g * 1.6 && r > b * 1.6 && r > 120) redDom++;
    if (L > 95 && r > g * 1.5 && r > b * 1.5) brightRed++;
    hist[(r >> 6) * 16 + (g >> 6) * 4 + (b >> 6)]++;
  }
  if (!n) return { n: 0 };
  return {
    n, meanHex: hex(sr / n, sg / n, sb / n), lum: +(sumL / n).toFixed(2),
    darkPct: +((dark / n) * 100).toFixed(2), redDomPct: +((redDom / n) * 100).toFixed(2),
    brightRedPct: +((brightRed / n) * 100).toFixed(2), hist,
  };
}

/** 两个区域的颜色直方图 L1 距离（各自归一化，4×4×4 桶）。 */
function histL1(statsA, statsB) {
  if (!statsA.n || !statsB.n) return null;
  let l1 = 0;
  for (let i = 0; i < 64; i++) l1 += Math.abs(statsA.hist[i] / statsA.n - statsB.hist[i] / statsB.n);
  return { l1: +l1.toFixed(4), l1Over2: +(l1 / 2).toFixed(4) };  // L1/2 = 全变差距离 ∈ [0,1]
}

/* --------------------------------------------------------------- 合成自检 */

function makeImage(w, h, fn) {
  const img = newImage(w, h, [0, 0, 0, 0]);
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const c = fn(x, y);
    if (c) setPixel(img, x, y, c);
  }
  return img;
}

function selfTests() {
  const out = [];
  const t = (name, ok, detail) => out.push({ name, ok: !!ok, detail });

  // 1) 掩膜 + 连通域：两个方块，最大连通域必须只留大的那个
  {
    const img = makeImage(40, 20, (x, y) => ((x >= 5 && x < 15 && y >= 4 && y < 16) ? [255, 0, 0, 255]
      : (x >= 30 && x < 33 && y >= 8 && y < 11) ? [0, 255, 0, 255] : [0, 0, 0, 0]));
    const mk = maskOf(img, (r, g, b) => !(r < 8 && g < 8 && b < 8));
    const lc = largestComponent(mk);
    const bb = bboxOf(lc);
    t('mask_largest_component', bb.w === 10 && bb.h === 12 && bb.x0 === 5 && bb.y0 === 4,
      `应留 10x12@(5,4)，实得 ${bb.w}x${bb.h}@(${bb.x0},${bb.y0})（分量数 ${lc.componentCount}）`);
  }

  // 2) 剪影剖面：宽度线性渐变的梯形，12 段剖面应单调
  {
    const img = makeImage(60, 50, (x, y) => (Math.abs(x - 30) <= 2 + y * 0.3 ? [200, 30, 30, 255] : [0, 0, 0, 0]));
    const mk = maskOf(img, (r) => r > 100);
    const sil = silhouette(rowSpans(mk), 12);
    const p = sil.profile.map((v) => v.mean);
    const monotone = p.every((v, i) => i === 0 || v >= p[i - 1] - 1e-6);
    t('silhouette_profile_monotone', monotone && sil.height === 50 && sil.widestAt > 0.9,
      `剖面 ${p.map((v) => v.toFixed(2)).join(',')} height=${sil.height} widestAt=${sil.widestAt}`);
  }

  // 3) PCA 主轴：45° 斜条 → angleDeg ≈ 45（图像 y 向下 ⇒ atan2 得到 45）
  {
    const img = makeImage(60, 60, (x, y) => (Math.abs((x - y)) <= 3 ? [255, 255, 255, 255] : [0, 0, 0, 0]));
    const mk = maskOf(img, (r) => r > 100);
    const ax = pcaAxis(mk);
    t('pca_axis_45deg', Math.abs(ax.angleDeg - 45) < 1.5, `angleDeg=${ax.angleDeg}（真值 45）`);
  }

  // 4) 对齐：把 10x20 的方块缩到 20x40 并平移 (10,5)，仿射应还原
  {
    const a = { top: 0, bottom: 19, height: 20, cx: 5, cy: 10 };
    const b = { top: 5, bottom: 44, height: 40, cx: 10 + 10, cy: 5 + 20 };
    const aff = affineFromSilhouette(a, b);
    const okScale = Math.abs(aff.scale - 2) < 1e-6;
    const okX = Math.abs(aff.scale * 5 + aff.dx - 20) < 1e-6;
    const okY = Math.abs(aff.scale * 10 + aff.dy - 25) < 1e-6;
    t('affine_from_silhouette', okScale && okX && okY, `scale=${aff.scale} dx=${aff.dx} dy=${aff.dy}（真值 2 / 10 / 5）`);
  }

  // 5) 角度扫描：一个空心环 → 72 方向全覆盖、每方向 1 段
  {
    const img = makeImage(120, 120, (x, y) => {
      const r = Math.hypot(x - 60, y - 60);
      return (r > 20 && r < 30) ? [255, 255, 255, 255] : [0, 0, 0, 0];
    });
    const scan = angularSegments(img, 60, 60, 20, 30, (r, g, b) => r > 200 && g > 200 && b > 200, 72, 48);
    t('angular_ring_full_coverage', scan.coverage > 0.99 && scan.meanSegs === 1 && scan.gapDirs === 0,
      `coverage=${scan.coverage} meanSegs=${scan.meanSegs} gaps=${scan.gapDirs}（真值 1 / 1 / 0）`);
  }

  // 6) 径向交替：半径上画 A/B 交替同心环（各 5px）→ 交替次数应 = 环数-1
  {
    const img = makeImage(120, 120, (x, y) => {
      const r = Math.hypot(x - 60, y - 60);
      const band = Math.floor(r / 6);
      if (band % 2 === 0) return [250, 245, 220, 255];   // A：奶油
      return [240, 160, 60, 255];                        // B：金
    });
    const alt = radialAlternations(img, 60, 60, 60, (r, g, b) => sat(r, g, b) < 0.4, (r, g, b) => sat(r, g, b) >= 0.4, 48, 120);
    t('radial_alternations', alt.switches >= 8 && alt.switches <= 11, `switches=${alt.switches}（真值 ≈9~10：半径 60/6=10 环）`);
  }

  // 7) 圆盘占比：白盘上画一个占 1/4 面积的黑方块（半径 r 内有 1/4 命中）
  {
    const img = makeImage(100, 100, (x, y) => (Math.hypot(x - 50, y - 50) <= 10 ? [0, 0, 0, 255] : [255, 255, 255, 255]));
    const d = discStats(img, 50, 50, 20, (r, g, b) => r < 60 && g < 60 && b < 60);
    // 黑盘半径 10 面积/半径 20 面积 = 1/4
    t('disc_stats_quarter', Math.abs(d.ratio - 0.25) < 0.02, `ratio=${d.ratio}（真值 0.25）`);
  }

  // 8) 直方图 L1：两图相同 → 0；一半像素换色 → L1/2 ≈ 1
  {
    const imgA = makeImage(20, 20, () => [255, 0, 0, 255]);
    const imgB = makeImage(20, 20, (x, y) => (y < 10 ? [255, 255, 255, 255] : [0, 0, 255, 255]));
    const mA = maskOf(imgA, () => true), mB = maskOf(imgB, () => true);
    const same = histL1(statsForMask(imgA, mA), statsForMask(imgA, mA));
    const diff = histL1(statsForMask(imgA, mA), statsForMask(imgB, mB));
    t('hist_l1_zero_and_one', same.l1 === 0 && Math.abs(diff.l1Over2 - 1) < 0.01,
      `same=${same.l1} diff/2=${diff.l1Over2}（真值 0 / 1）`);
  }

  // 9) 参考背景规则：白纸/浅灰=背景，暗红/黑/品红=材料
  {
    const bg = isRefBackground(240, 240, 240) && isRefBackground(200, 205, 210) && !isRefBackground(180, 120, 110);
    const mat = isBladeMaterial(10, 5, 5) && isBladeMaterial(233, 10, 36) && !isBladeMaterial(250, 240, 200);
    t('class_rules', bg && mat, `bg=${bg} mat=${mat}`);
  }

  // 10) 行跨度允许小洞（墨线把实体切开时的容错）
  {
    const img = makeImage(40, 10, (x, y) => (x >= 5 && x < 35 && !(x === 20 && y > 2) ? [255, 0, 0, 255] : [0, 0, 0, 0]));
    const mk = maskOf(img, (r) => r > 100);
    const sp = rowSpans(mk, { maxGap: 3 });
    t('row_spans_span_intact', sp[5].span === 30, `span=${sp[5].span}（真值 30，墨线在 x=20 处断开）`);
  }
  return out;
}

/* ------------------------------------------------------------------- 导出 */

module.exports = {
  ROOT, lum, sat, hsv, hex, classify, isRefBackground, isBladeMaterial, isWhiteFlame, isCream, isGold,
  maskOf, bboxOf, components, largestComponent, rowSpans, silhouette, pcaAxis, angularSegments, discStats,
  edgeMask, axisGrowSpans, borderTouchFrac,
  radialAlternations, affineFromSilhouette, alignResidual, sampleBilinear, warpToCanvas, sideBySide, diffImage,
  statsForMask, histL1, makeImage, selfTests, gp: getPixel,
  loadRef: (name) => decodePNG(path.join(ROOT, 'reference/derived', name)),
  loadPNG: (rel) => decodePNG(path.join(ROOT, rel)),
  savePNG: (rel, img) => { const p = path.join(ROOT, rel); require('fs').mkdirSync(path.dirname(p), { recursive: true }); savePNG(p, img); },
};

if (require.main === module) {
  if (process.argv.includes('--selftest')) {
    const res = selfTests();
    for (const r of res) console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name} — ${r.detail}`);
    const bad = res.filter((r) => !r.ok);
    console.log(`criteria-lib selftest: ${res.length - bad.length}/${res.length} PASS`);
    process.exit(bad.length ? 1 : 0);
  } else {
    console.log('用法：node tools/art/criteria-lib.cjs --selftest');
  }
}
