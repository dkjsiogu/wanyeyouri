'use strict';
/**
 * v62 清渣前置审计 —— 实机断言 `trunk_side_depth` 的"侧视长边 ≥36 条"到底在数谁。
 *
 * 背景（本轮用户报的"柱体侧面黑色横条"）：实机 art-21/art-24 侧视里，柱体两侧一排
 * 黑色横档。`WanYeArtShot.countSideFacingQuads` 的口径是"该 quad 的 **z 展宽** ≥ 0.075 格
 * （= 1.2 模型单位）的条数"，而当前实测 188 条。本脚本离线复算同一口径，并按
 * **元素的形状特征**把条数归属到具体来源组（gen-model.cjs 的循环），回答两个问题：
 *   ① 188 条里有多少来自四组 `barkFlakes`（炭木茬横板）？
 *   ② 把炭木茬删掉后，还剩多少条？（决定"替换式清渣"要给替身多少 z 向长度）
 *
 * 为什么按形状而不是按源码标签归属：baked JSON 里没有"来自哪个循环"的字段，
 * 但四组炭木茬的签名非常好认 —— y 极薄（≤0.30）、x 有一定长度（≥0.30）、z 展宽大（≥0.8），
 * 就是一块横插在柱体侧面的板；z 弯枝（curvedFilamentZ）每段 z 只有 0.72~0.95 ⇒ 天然不达标。
 *
 * 用法：node tools/art/side-quad-audit.cjs [--json]
 * 输出：分类表（元素数 / 达标 quad 数）+ 出口码（脚本自身不做红绿裁决，只报数）。
 */
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const TRUNK = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/models/item/blade/trunk.json');
const MIN_Z = 1.2;          // 与 WanYeArtShot.countSideFacingQuads 的 0.075 格同口径（×16）
const JSON_OUT = path.join(ROOT, 'build/art/side-quad-audit.json');

/** FaceBakery 的元素旋转：绕轴 origin 转 angle 度（与 render-model.cjs 的 xf 同约定）。 */
function rotate(p, rot) {
    if (!rot) return p;
    const a = (rot.angle * Math.PI) / 180;
    const c = Math.cos(a), s = Math.sin(a);
    const o = rot.origin || [0, 0, 0];
    const x = p[0] - o[0], y = p[1] - o[1], z = p[2] - o[2];
    if (rot.axis === 'z') return [o[0] + x * c - y * s, o[1] + x * s + y * c, p[2]];
    if (rot.axis === 'x') return [p[0], o[1] + y * c - z * s, o[2] + y * s + z * c];
    return [o[0] + x * c + z * s, p[1], o[2] - x * s + z * c];
}

/** 每个 box 面 = 4 个角；返回该面的 z 展宽（模型单位）。 */
function faceZSpan(el, faceName) {
    const f = el.from, t = el.to;
    const corner = {
        north: [[f[0], f[1], f[2]], [t[0], f[1], f[2]], [t[0], t[1], f[2]], [f[0], t[1], f[2]]],
        south: [[f[0], f[1], t[2]], [t[0], f[1], t[2]], [t[0], t[1], t[2]], [f[0], t[1], t[2]]],
        east: [[t[0], f[1], f[2]], [t[0], f[1], t[2]], [t[0], t[1], t[2]], [t[0], t[1], f[2]]],
        west: [[f[0], f[1], f[2]], [f[0], f[1], t[2]], [f[0], t[1], t[2]], [f[0], t[1], f[2]]],
        up: [[f[0], t[1], f[2]], [t[0], t[1], f[2]], [t[0], t[1], t[2]], [f[0], t[1], t[2]]],
        down: [[f[0], f[1], f[2]], [t[0], f[1], f[2]], [t[0], f[1], t[2]], [f[0], f[1], t[2]]],
    }[faceName];
    if (!corner) return null;
    let lo = Infinity, hi = -Infinity;
    for (const c of corner) {
        const z = rotate(c, el.rotation)[2];
        lo = Math.min(lo, z); hi = Math.max(hi, z);
    }
    return hi - lo;
}

/** 形状分类：认出"炭木茬横板"这一类（四组循环的签名）。 */
function classify(sp) {
    const { x, y, z } = sp;
    if (z >= 0.8 && y <= 0.30 && x >= 0.30) return '炭木茬横板(竖薄·横长·z宽)';
    if (z >= 1.2 && x >= 1.6) return '握把/项圈/断口环(z宽·x宽)';
    if (z >= 0.5 && z < 1.2 && y >= 0.30 && x <= 0.60) return 'z 向弯枝(单段≤0.95)';
    return '其它';
}

function main() {
    const json = JSON.parse(fs.readFileSync(TRUNK, 'utf8'));
    const els = json.elements || [];
    const groups = new Map();
    let totalQuads = 0, hitQuads = 0;
    for (const el of els) {
        const xSpan = Math.abs(el.to[0] - el.from[0]);
        const ySpan = Math.abs(el.to[1] - el.from[1]);
        const zSpan = Math.abs(el.to[2] - el.from[2]);
        const cls = classify({ x: xSpan, y: ySpan, z: zSpan });
        let n = 0;
        for (const name of ['north', 'south', 'east', 'west', 'up', 'down']) {
            if (!el.faces || !el.faces[name]) continue;
            const s = faceZSpan(el, name);
            if (s === null) continue;
            totalQuads++;
            if (s >= MIN_Z) { n++; hitQuads++; }
        }
        if (!groups.has(cls)) groups.set(cls, { elements: 0, hitQuads: 0, examples: [] });
        const g = groups.get(cls);
        g.elements++; g.hitQuads += n;
        if (n > 0 && g.examples.length < 3) {
            g.examples.push({ y: +((el.from[1] + el.to[1]) / 2).toFixed(1), spans: [+xSpan.toFixed(2), +ySpan.toFixed(2), +zSpan.toFixed(2)] });
        }
    }

    const rows = [...groups.entries()].sort((a, b) => b[1].hitQuads - a[1].hitQuads);
    console.log(`trunk 元素 ${els.length} / 六面 quad ${totalQuads}；z 展宽 ≥${MIN_Z} 单位的 quad = ${hitQuads}`);
    console.log('分类'.padEnd(30) + '元素'.padEnd(8) + '达标quad'.padEnd(10) + '示例(y / x·y·z 展宽)');
    for (const [cls, g] of rows) {
        const ex = g.examples.map((e) => `y${e.y} [${e.spans.join(', ')}]`).join('  ');
        console.log(cls.padEnd(28) + String(g.elements).padEnd(10) + String(g.hitQuads).padEnd(12) + ex);
    }
    const stubble = groups.get('炭木茬横板(竖薄·横长·z宽)');
    const kept = hitQuads - (stubble ? stubble.hitQuads : 0);
    console.log(`\n删掉"炭木茬横板"后：剩余达标 quad = ${kept}（实机红线 ≥36）`);

    fs.mkdirSync(path.dirname(JSON_OUT), { recursive: true });
    fs.writeFileSync(JSON_OUT, JSON.stringify({
        generated: new Date().toISOString(),
        source: path.relative(ROOT, TRUNK),
        minZUnits: MIN_Z,
        elements: els.length, totalQuads, hitQuads,
        groups: rows.map(([cls, g]) => ({ cls, elements: g.elements, hitQuads: g.hitQuads })),
        hitQuadsAfterStubbleRemoval: kept,
    }, null, 2));
    if (process.argv.includes('--json')) console.log(JSON.stringify({ hitQuads, kept }, null, 2));
}

main();
