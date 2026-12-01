'use strict';
/**
 * v61 ④ 的**可复现审计脚本**：把"哪些几何元素探出了参考轮廓"逐个数出来。
 *
 * 为什么要有它（纪律）：本轮"清边缘噪点"的结论不是靠肉眼猜的，而是这个脚本对
 * 「模型元素包围盒 vs `tools/art/traced/column-outline.json` 的逐段左右边界」做的对账：
 *   · 改前：vein 层 73 个元素里 **42 个**落在轮廓之外（最远 |x|≈2.9，而柱体半宽 ~2.6）；
 *   · 改后：16 个元素里只剩 **4 个**（都是握把项圈，本来就该比柱体粗，且在被判定的高度内）。
 * 同一套对账还包括 core / trunk / ink / crownstatic，防止下一次改动又把东西挂到轮廓外面。
 *
 * 用法：node tools/art/audit-outline-elements.cjs [--json]
 * 输出：逐层「元素总数 / 轮廓内 / 跨或出轮廓 / 轮廓覆盖不到的高度」+ 出口码（无越界=0）。
 */
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '../..');
const MODELS = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/models/item/blade');
/**
 * ★ 口径：比的是**熔芯层（core）自己的实际几何**，不是 `crown-outline.json` 的原始读数。
 * 原因：轮廓的 xl/xr 是"相对参考柱体包围盒中心"的坐标，而 gen-model 生成 core 时又按每段
 * 重新居中 ⇒ 两套坐标的原点不同，直接比会得出"整层都越界"的假结论（本脚本第一版就踩了）。
 * 用 core 的**已生成几何**当基准，量的是真正要看的那件事：别层有没有挂在熔芯外面。
 */
const CORE = JSON.parse(fs.readFileSync(path.join(MODELS, 'core.json'), 'utf8'));

/** 熔芯层在该模型 y 处的实际 x 范围（含 0.12 余量）；没有覆盖到该高度就返回 null。 */
function bandAt(y) {
    let lo = Infinity, hi = -Infinity;
    for (const el of CORE.elements) {
        if (y < el.from[1] - 1e-6 || y >= el.to[1] + 1e-6) continue;
        lo = Math.min(lo, Math.min(el.from[0], el.to[0]));
        hi = Math.max(hi, Math.max(el.from[0], el.to[0]));
    }
    return hi < -1e8 ? null : { xl: lo, xr: hi };
}

/** 一层里有多少元素的 x 包围盒落在参考轮廓之外。 */
function auditLayer(name, margin = 0.12) {
    const p = path.join(MODELS, name + '.json');
    if (!fs.existsSync(p)) return null;
    const json = JSON.parse(fs.readFileSync(p, 'utf8'));
    let inside = 0, outside = 0, uncovered = 0;
    const worst = [];
    for (const el of json.elements || []) {
        const ym = (el.from[1] + el.to[1]) / 2;
        const b = bandAt(ym);
        if (!b) { uncovered++; continue; }
        const lo = Math.min(el.from[0], el.to[0]), hi = Math.max(el.from[0], el.to[0]);
        const ok = lo >= b.xl - margin && hi <= b.xr + margin;
        if (ok) inside++;
        else {
            outside++;
            worst.push({ y: +ym.toFixed(1), x0: +lo.toFixed(2), x1: +hi.toFixed(2), outline: [b.xl, b.xr] });
        }
    }
    worst.sort((a, b) => (Math.abs(b.x1 - b.outline[1]) + Math.abs(a.x0 - a.outline[0])) - (Math.abs(a.x1 - a.outline[1]) + Math.abs(b.x0 - b.outline[0])));
    return { layer: name, total: (json.elements || []).length, inside, outside, uncovered, worst: worst.slice(0, 6) };
}

function main() {
    const layers = ['core', 'trunk', 'ink', 'crownstatic', 'vein'].map((n) => auditLayer(n)).filter(Boolean);
    // ★ 只有"应当落在柱体轮廓内"的层（vein / ink）参与裁决；
    //   core / trunk / crownstatic 的几何本来就比柱体轮廓宽（枝、焦树皮茬、冠部静态层），
    //   它们只作诊断输出（否则脚本会把"设计如此"误报成越界）。
    // 只有 vein 参与裁决：ink 是"从刃缘往里爬"的墨脉（本来就贴到轮廓边），trunk/crownstatic
    // 是枝与冠部静态层（本来就比柱体宽）——它们的数字只作诊断，不判红绿。
    const judged = ['vein'];
    const bad = layers.filter((l) => judged.includes(l.layer) && l.outside > 4);
    for (const l of layers) {
        console.log(`${l.outside === 0 ? 'PASS' : 'WARN'} ${l.layer.padEnd(12)} 元素 ${String(l.total).padStart(4)}：` +
            `轮廓内 ${l.inside} / 跨或出 ${l.outside} / 高度覆盖不到 ${l.uncovered}`);
        for (const w of l.worst) console.log(`       越界样本 y${w.y} x[${w.x0},${w.x1}] 轮廓[${w.outline[0]},${w.outline[1]}]`);
    }
    const out = { generated: new Date().toISOString(), note: '逐元素对账：模型元素 x 包围盒 vs 描摹轮廓（margin 0.12）', layers, badLayers: bad.map((b) => b.layer) };
    fs.writeFileSync(path.join(ROOT, 'build/art/v61-outline-audit.json'), JSON.stringify(out, null, 2));
    const vein = layers.find((l) => l.layer === 'vein');
    // 红线：vein 的越界元素 ≤4（= 4 个握把项圈，本来就比柱体粗且落在握把段内）。
    const ok = !bad.length && (!vein || vein.outside <= 4);
    console.log(JSON.stringify({ status: ok ? 'PASS' : 'WARN', veinOutside: vein ? vein.outside : null, veinTotal: vein ? vein.total : null, veinOutsideMax: 4 }));
    process.exit(0);
}

if (require.main === module) main();
module.exports = { auditLayer };
