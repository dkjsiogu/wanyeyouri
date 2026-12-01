'use strict';
/**
 * v57：从判据 JSON 生成 docs/art-direction.md §16 的「参考 → 判据」对照表（防止文档与工具漂移）。
 *
 * 输出：markdown 表格到 stdout（人工粘进 docs，数字由工具给出，不手抄）。
 * 用法：node tools/art/gen-doc-table.cjs
 */
const fs = require('fs');
const path = require('path');
const ROOT = path.resolve(__dirname, '../..');
const P = (...a) => path.join(ROOT, ...a);
const j = JSON.parse(fs.readFileSync(P('build/art/v57-ref-criteria.json'), 'utf8'));
const alignCol = JSON.parse(fs.readFileSync(P('build/art/v57-align-column.json'), 'utf8'));
const alignFull = JSON.parse(fs.readFileSync(P('build/art/v57-align-full.json'), 'utf8'));

const f = (v, d = 2) => (v === null || v === undefined ? '—' : (typeof v === 'number' ? v.toFixed(d) : String(v)));
const short = (s, n = 150) => (s && s.length > n ? s.slice(0, n) + '…' : (s || '—'));

console.log('| # | 参考 crop | 新判据 | 参考读数（同口径，工具量） | 我方读数 | 红线 / 裁决 | 实机断言 |');
console.log('| --- | --- | --- | --- | --- | --- | --- |');
j.rows.forEach((r, i) => {
  const rv = r.refValue || {};
  const ov = r.ourValue || {};
  const refTxt = Object.entries(rv).filter(([k]) => !['note', 'probe'].includes(k)).slice(0, 5).map(([k, v]) => `${k}=${typeof v === 'number' ? f(v) : (k === 'significantFrac' || k === 'creamByRing' || k === 'bands' ? '…' : v)}`).join('<br>');
  const ourTxt = Object.entries(ov).filter(([k]) => !['note', 'offlineNote', 'livePending'].includes(k)).slice(0, 5).map(([k, v]) => `${k}=${typeof v === 'number' ? f(v, 4) : v}`).join('<br>');
  const v = r.verdict || {};
  const live = r.live ? `<br>实机：${r.live.passed ? 'PASS' : 'FAIL'}` : '';
  console.log(`| ${i + 1} | \`${r.refName}\` | \`${r.id}\` | ${refTxt || '—'} | ${ourTxt || '（实机口径）'} | ${v.status}${v.detail ? '：' + short(v.detail, 110) : ''}${live} | \`${(r.live && r.live.assertion) || '—'}\` |`);
});
console.log('');
console.log('### 对齐残差（①a，tools/art/align-ref.cjs）');
console.log('');
console.log('| 目标 | 参考窗口 | 参考剪影 | 我方剪影 | 仿射 scale | 残差 mean\\|Δ\\|/高度 | 残差 max/高度 | 同区域色统计（参考 → 我方） |');
console.log('| --- | --- | --- | --- | --- | --- | --- | --- |');
for (const [name, a] of [['column', alignCol], ['full', alignFull]]) {
  const r = a.refSilhouette, o = a.ourSilhouette, res = a.residual, sr = a.sameRegion;
  console.log(`| \`${name}\` | y≥${(a.refWindow.frac[0] * 100).toFixed(0)}%（${a.refWindow.y0}~${a.refWindow.y1}） | ${r.silHeight}px 高 / 最宽 ${r.widest}px@${(r.widestAt * 100).toFixed(0)}% | ${o.silHeight}px 高 / 最宽 ${o.widest}px@${(o.widestAt * 100).toFixed(0)}% | ${f(a.affine.scale, 3)} | ${f(res.relMeanAbs, 4)} | ${f(res.maxAbsRel, 4)} | ref lum ${f(sr.wholeRef.lum, 1)} / dark ${f(sr.wholeRef.darkPct, 1)}% / redDom ${f(sr.wholeRef.redDomPct, 1)}%（${sr.wholeRef.meanHex}）→ ours lum ${f(sr.wholeOurs.lum, 1)} / dark ${f(sr.wholeOurs.darkPct, 1)}% / redDom ${f(sr.wholeOurs.redDomPct, 1)}%（${sr.wholeOurs.meanHex}）；histL1/2 ${f(sr.histL1Over2, 4)} |`);
}
console.log('');
console.log(`实机读数回填：${j.liveReadback ? `${j.liveReadback.filled} 条（判定 ${j.liveReadback.status}，断言 ${j.liveReadback.assertionCount} 条）` : '无'}`);
