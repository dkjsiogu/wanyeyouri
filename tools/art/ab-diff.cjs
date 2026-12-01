'use strict';
/**
 * A/B 隔离测的差值表（口径：同工具、同定义、同机位、同角色）。
 *
 * 用法：
 *   node tools/art/ab-diff.cjs a=build/art/v55-R3-legacy.json b=build/art/v55-R2-allunlit.json
 *
 * 输出（stdout + build/art/v55-ab-diff.json）：
 *   · material_pose_parity：三条路径 × (core4, sun_ring1) 的 k，A→B 的变化
 *   · 档位表：每个不透明色素在 展台/掉落/展示框 三个实例上的 k，A→B 的变化（"哪几档从多少变到多少"）
 *   · 冠部/盘面/rim 等影像指标的变化
 *
 * ★ 纪律：只回退**一个**改动才叫隔离测。a/b 两组必须只差一个变量
 *   （渲染类型：artBakedUnlit=none ↔ all；几何：芯线上段 30.6 ↔ 26.3），文件名里写清楚。
 */
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const args = Object.fromEntries(process.argv.slice(2).map((a) => {
    const i = a.indexOf('=');
    return i < 0 ? [a, true] : [a.slice(0, i), a.slice(i + 1)];
}));
if (!args.a || !args.b) {
    console.error('用法：node tools/art/ab-diff.cjs a=<A.json> b=<B.json>');
    process.exit(2);
}
const A = JSON.parse(fs.readFileSync(path.resolve(ROOT, args.a), 'utf8'));
const B = JSON.parse(fs.readFileSync(path.resolve(ROOT, args.b), 'utf8'));
const byLabel = (j) => Object.fromEntries((j.shots || []).map((s) => [s.label, s]));

const aShots = byLabel(A), bShots = byLabel(B);
const rows = [];
const roles = new Set();
for (const p of [...(A.parity?.roles || []), ...(B.parity?.roles || [])]) roles.add(p.role);

const out = { generated: new Date().toISOString(), a: args.a, b: args.b, roles: {}, pigments: [], metrics: [] };

const fmt = (v, d = 4) => (v === null || v === undefined ? 'null' : (+v).toFixed(d));
for (const role of roles) {
    const pa = (A.parity?.roles || []).find((p) => p.role === role) || {};
    const pb = (B.parity?.roles || []).find((p) => p.role === role) || {};
    out.roles[role] = {
        kCore: { a: pa.kCore, b: pb.kCore }, kSun: { a: pa.kSun, b: pb.kSun },
        corePx: { a: pa.corePx, b: pb.corePx },
    };
    console.log(`① ${role.padEnd(6)} kCore4 ${fmt(pa.kCore)} → ${fmt(pb.kCore)}   kSun_ring1 ${fmt(pa.kSun)} → ${fmt(pb.kSun)}   (corePx ${pa.corePx} → ${pb.corePx})`);
}

// 档位表（每个角色实例上量到的不透明色素乘子）
const pigmentNames = new Set();
for (const j of [A, B]) for (const s of j.shots || []) {
    const p = s.parity && s.parity.pigments;
    if (p) for (const k of Object.keys(p)) pigmentNames.add(k);
}
for (const role of roles) {
    const pa = (A.parity?.roles || []).find((p) => p.role === role) || {};
    const pb = (B.parity?.roles || []).find((p) => p.role === role) || {};
    const sa = aShots[pa.shot], sb = bShots[pb.shot];
    for (const name of [...pigmentNames].sort()) {
        const va = sa?.parity?.pigments?.[name], vb = sb?.parity?.pigments?.[name];
        if (!va && !vb) continue;
        out.pigments.push({ role, pigment: name, a: va ? va.k : null, b: vb ? vb.k : null, aPx: va ? va.px : 0, bPx: vb ? vb.px : 0 });
        console.log(`   ${role.padEnd(6)} ${name.padEnd(11)} ${fmt(va && va.k)} (${va ? va.px : 0}px) → ${fmt(vb && vb.k)} (${vb ? vb.px : 0}px)`);
    }
}

// 影像指标
const metricOf = (s) => {
    if (!s || !s.discs || !s.discs.length) return null;
    const d = s.discs[0];
    return {
        crownFamily: d.crown?.crown?.familyRatio, crownWhite: d.crown?.crown?.whiteRatio,
        crownBlownArea: d.crown?.crown?.blownAreaRatio,
        rimCircleNarrow: d.rim?.circleNarrow, rimEllipseNarrow: d.rim?.ellipseNarrow,
        rimEllipseWide: d.rim?.ellipseWide, rimCircleWide: d.rim?.circleWide,
        trunkCover: d.integrity?.trunkCover, cream: d.integrity?.creamComponents,
    };
};
for (const label of ['art-07-sun-close', 'art-08-tip-close', 'art-16-night-front']) {
    const ma = metricOf(aShots[label]), mb = metricOf(bShots[label]);
    if (!ma || !mb) continue;
    for (const key of Object.keys(ma)) {
        out.metrics.push({ shot: label, metric: key, a: ma[key], b: mb[key] });
        console.log(`   ${label.padEnd(21)} ${key.padEnd(17)} ${fmt(ma[key])} → ${fmt(mb[key])}`);
    }
}

fs.writeFileSync(path.join(ROOT, 'build/art/v55-ab-diff.json'), JSON.stringify(out, null, 2));
console.log(`\n输出：build/art/v55-ab-diff.json`);
