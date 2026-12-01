#!/usr/bin/env node
/**
 * v56 机位守卫基线记录器：从一次实机摇到的探针/诊断 JSON 生成 `tools/art/v56-shot-pose-baseline.json`。
 *
 * 基线随证据包走（`tools/collect-evidence.sh` 会把它复制进证据包），实机断言 `shot_pose_stable`
 * 在**下一次** run 里与它比对（≤8px / 比例尺 ≤5%）——所以记录基线与验收必须是两次不同的 run。
 *
 * 用法：
 *   node tools/art/shot-pose-baseline.cjs                 # 用 run/validation 下的最近一次实机数据
 *   node tools/art/shot-pose-baseline.cjs <probes.json> <diagnostics.json> [输出路径]
 *
 * 量口径：
 *   - art-07-sun-close / THIRD_PERSON_RIGHT_HAND：盘心投影 + pxPerUnit（静态位姿）
 *   - art-10-item-frame / FIXED：盘心投影 + pxPerUnit（静态位姿）
 *   - art-09-dropped-item / GROUND：**掉落物实体锚点**投影 + 锚点竖直 pxPerUnit（自旋相位无关）
 *     —— 盘心会随掉落物自转绕轴移动（声明为随机量），只作为诊断字段存进 note。
 */
const fs = require('fs');
const path = require('path');

const REPO = path.resolve(__dirname, '..', '..');
const probesPath = process.argv[2] || path.join(REPO, 'run/validation/wanYeArtShot-probes.json');
const diagPath = process.argv[3] || path.join(REPO, 'run/validation/wanYeArtShot-diagnostics.json');
const outPath = process.argv[4] || path.join(REPO, 'tools/art/v56-shot-pose-baseline.json');

const probes = JSON.parse(fs.readFileSync(probesPath, 'utf8'));
const diag = JSON.parse(fs.readFileSync(diagPath, 'utf8'));

function probe(shot, ctx) {
    const s = probes.shots && probes.shots[shot];
    if (!s || !s[ctx]) throw new Error(`probes 缺少 ${shot}/${ctx}`);
    return s[ctx];
}
function anchor(shot, type) {
    const s = diag.shots && diag.shots[shot];
    const ents = (s && s.sceneEntities) || [];
    const e = ents.find((x) => x.type === type);
    if (!e || !e.px) throw new Error(`diagnostics 缺少 ${shot} 的 ${type} 锚点投影`);
    return e;
}

const art07 = probe('art-07-sun-close', 'THIRD_PERSON_RIGHT_HAND');
const art10 = probe('art-10-item-frame', 'FIXED');
const drop = probe('art-09-dropped-item', 'GROUND');
const dropAnchor = anchor('art-09-dropped-item', 'item');

const out = {
    note: 'v56 机位守卫基线：由 tools/art/shot-pose-baseline.cjs 从一次实机 run 记录；'
        + 'shot_pose_stable 在后续 run 里比对（位置 ≤8px、比例尺 ≤5%）。'
        + 'GROUND 用掉落物实体锚点（自旋轴）而不是盘心：盘心随自转绕轴移动（随机量）。'
        + `记录时 art-09 盘心读数 (${drop.x.toFixed(1)},${drop.y.toFixed(1)}) pxPerUnit=${drop.pxPerUnit.toFixed(2)}（仅诊断）。`,
    tolerancePx: 8.0,
    toleranceScale: 0.05,
    pins: [
        { shot: 'art-07-sun-close', ctx: 'THIRD_PERSON_RIGHT_HAND', x: art07.x, y: art07.y, pxPerUnit: art07.pxPerUnit },
        { shot: 'art-09-dropped-item', ctx: 'GROUND', x: dropAnchor.px[0], y: dropAnchor.px[1], pxPerUnit: dropAnchor.pxPerUnit, anchorX: dropAnchor.px[0], anchorY: dropAnchor.px[1] },
        { shot: 'art-10-item-frame', ctx: 'FIXED', x: art10.x, y: art10.y, pxPerUnit: art10.pxPerUnit },
    ],
};
fs.writeFileSync(outPath, JSON.stringify(out, null, 2) + '\n');
console.log('基线已写入', path.relative(REPO, outPath));
for (const p of out.pins) {
    console.log(`  ${p.shot}/${p.ctx}: (${p.x.toFixed(1)},${p.y.toFixed(1)}) pxPerUnit=${p.pxPerUnit.toFixed(2)}`);
}
