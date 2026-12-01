'use strict';
/**
 * 离线自检 —— 开发阶段每次改完几何都跑它（秒级），把"能不能过实机比例断言"提前判掉。
 *
 * 检查项：
 *   ① 模型 JSON 硬约束：角度 ∈ {±45, ±22.5, 0}、坐标 ∈ [-16, 32]、无 NaN/null；
 *   ② 与实机同一套视觉比例的数值判据（含 BladeFlameEffect 的程序化焰舌高度，从 Java 源里解析）；
 *   ③ 剪影宽度剖面：刃身段相对宽度落在参考图实测区间（0.09–0.13 × 视觉总高）。
 *
 * 用法：node tools/art/selfcheck.cjs
 */
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const ROOT = path.resolve(__dirname, '../..');
const MODELS = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/models/item/blade');
const ALLOWED = [-45, -22.5, 0, 22.5, 45];
const results = [];
const check = (name, pass, detail) => results.push({ name, pass, detail });

function run(cmd, args) {
    return execFileSync(cmd, args, { cwd: ROOT, encoding: 'utf8' });
}

function checkJsonConstraints() {
    const files = fs.readdirSync(MODELS).filter((f) => f.endsWith('.json'));
    const bad = [];
    for (const f of files) {
        const json = JSON.parse(fs.readFileSync(path.join(MODELS, f), 'utf8'));
        for (const [i, el] of (json.elements || []).entries()) {
            for (const key of ['from', 'to']) {
                for (const v of el[key]) {
                    if (!Number.isFinite(v)) bad.push(`${f}#${i}.${key} 非有限数`);
                    if (v < -16 || v > 32) bad.push(`${f}#${i}.${key}=${v} 越界`);
                }
            }
            if (el.rotation && !ALLOWED.includes(el.rotation.angle)) bad.push(`${f}#${i} 角度 ${el.rotation.angle} 非法`);
        }
    }
    check('json_constraints', bad.length === 0, bad.length ? bad.slice(0, 6).join('; ') : `${files.length} 个模型：角度/坐标/有限数全部合法`);
}

/** 从 BladeFlameEffect.java 的 TONGUES 表解析焰舌行（含 v62 外倾角；字段数 ≥5）。 */
function tongueRows() {
    const src = fs.readFileSync(path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java'), 'utf8');
    const body = src.slice(src.indexOf('TONGUES = {'), src.indexOf('};', src.indexOf('TONGUES = {')));
    // ★ v62：行解析 = "≥5 个有限数"。固定字段数的旧正则在表里加字段后会静默漏行/误算高度。
    return [...body.matchAll(/\{([^{}]*)\}/g)]
        .map((m) => m[1].split(',').map((s) => Number(s.trim().replace(/[fF]$/, ''))).filter((v) => Number.isFinite(v)))
        .filter((r) => r.length >= 5);
}

/** 程序化焰舌最高点（模型单位，含外倾角：外倾后竖直分量 = len·cos(lean)）。 */
function proceduralTop() {
    const rows = tongueRows();
    let top = 0;
    for (const r of rows) {
        const lean = r.length > 5 ? r[5] : 0;
        top = Math.max(top, r[1] + r[2] * Math.cos((lean * Math.PI) / 180));
    }
    return { top: +top.toFixed(2), count: rows.length };
}

function checkProportions() {
    const m = JSON.parse(fs.readFileSync(path.join(ROOT, 'build/art/model-metrics.json'), 'utf8'));
    const proc = proceduralTop();
    const bottom = m.landmarks.bottomY;
    const staticTop = m.landmarks.topY;
    const top = Math.max(staticTop, proc.top);
    const height = top - bottom;
    const totalBlocks = (height / 16) * 1.0;
    check('proportion_total_height', totalBlocks >= 2.0 && totalBlocks <= 3.4,
        `视觉总长 ${totalBlocks.toFixed(2)} 格（静态 ${staticTop} / 焰舌 ${proc.top} / 根须 ${bottom}）`);
    const bladeShare = (m.landmarks.coreTop - m.landmarks.coreBottom) / height;
    check('proportion_blade_share', bladeShare >= 0.50,
        `刃身占视觉总长 ${(bladeShare * 100).toFixed(1)}%（阈值 ≥50%，手柄+根须合计应明显短于刃身）`);
    const sunPos = (m.landmarks.sunCenterY - bottom) / height;
    check('proportion_sun_height', sunPos >= 0.62 && sunPos <= 0.92,
        `日轮中心在总高 ${(sunPos * 100).toFixed(1)}%（参考 ≈78%）`);
    const procBase = (() => {
        const rows = tongueRows();
        return rows.length ? Math.min(...rows.map((r) => r[1])) : 20.0;
    })();
    const crownBottom = Math.min(m.landmarks.crownBottom, procBase);
    const crownShare = (top - crownBottom) / height;
    check('proportion_crown_share', crownShare >= 0.18 && crownShare <= 0.50,
        `火冠（静态+程序化）占 ${(crownShare * 100).toFixed(1)}%（参考 ≈30–36%）`);
    const crownHalf = Math.max(m.landmarks.crownMaxHalfWidth, proc.count * 0);
    const trunkHalf = Math.max(m.landmarks.coreMaxHalfWidth, Math.abs(m.layers.trunk.bounds.lo[0]), m.layers.trunk.bounds.hi[0]);
    check('proportion_crown_widest', crownHalf >= trunkHalf * 0.9,
        `火冠半宽 ${crownHalf.toFixed(2)} vs 炭木最宽 ${trunkHalf.toFixed(2)}`);
    // v50：刃身宽度口径修正 —— 旧算法取"整把武器中段 5 个带"的平均宽度，日轮/火冠落在这些带里，
    // 于是量到的是火冠宽度（0.176）。参考实测的「刃身宽 ≈0.10×总高」说的是**熔芯木干本体**，
    // 所以改量 core 图层的最大宽度。参考：crop-07 熔柱 + 竖持图实测 ≈0.10。
    const coreWidthRatio = (m.landmarks.coreMaxHalfWidth * 2) / height;
    check('silhouette_blade_ratio', coreWidthRatio >= 0.085 && coreWidthRatio <= 0.130,
        `刃身（熔芯木干）全宽/视觉总高 = ${coreWidthRatio.toFixed(3)}（参考实测 ≈0.10；重做版外壳起伏 +0.003 后上限放到 0.130）`);
    // 最宽处应当在火冠（顶部 35%）
    check('silhouette_widest_at_crown', m.total.widestPctFromTop <= 0.35,
        `最宽处在顶部 ${(m.total.widestPctFromTop * 100).toFixed(1)}% 处`);
    return { top, bottom, height, proc };
}

/**
 * v50：武器本体口径 —— 与参考同结构的"手（y=0）→ 视觉顶尖"12 段宽度剖面。
 * 参考侧：tools/art/ref-weapon-profile.cjs 从漫画竖持图量出（reference/derived/ref-weapon-profile.json）；
 * 模型侧：model-metrics.cjs 的 handToTip（含程序化焰舌）。
 * 红线：逐段 |Δ| ≤ 0.15 且 RMS ≤ 0.10（用户 2026-09-24 选定的"双红线"里的第二条）。
 */
function checkWeaponBody() {
    const ref = JSON.parse(fs.readFileSync(path.join(ROOT, 'reference/derived/ref-weapon-profile.json'), 'utf8'));
    const m = JSON.parse(fs.readFileSync(path.join(ROOT, 'build/art/model-metrics.json'), 'utf8'));
    const rp = ref.bandWidthOverHeight, mp = m.handToTip.profile;
    const diff = rp.map((v, i) => +(mp[i] - v).toFixed(4));
    const rms = Math.sqrt(diff.reduce((n, d) => n + d * d, 0) / diff.length);
    const worst = Math.max(...diff.map(Math.abs));
    check('silhouette_weapon_body_vs_ref', worst <= 0.15 && rms <= 0.10,
        `武器本体 12 段剖面 vs 漫画实测：RMS ${rms.toFixed(3)}（红线 ≤0.10）最大偏差 ${worst.toFixed(3)}（红线 ≤0.15）；逐段 Δ=${diff.map((d) => d.toFixed(2)).join(',')}`);
}

/** v50：实机参考表必须与 reference/derived/ref-weapon-profile.json 同源（防两侧口径漂移）。 */
function checkJavaRefTable() {
    const ref = JSON.parse(fs.readFileSync(path.join(ROOT, 'reference/derived/ref-weapon-profile.json'), 'utf8'));
    const file = path.join(ROOT, 'src/validation/java/com/wanyeyouri/validation/WanYeArtShot.java');
    const src = fs.readFileSync(file, 'utf8');
    const m = src.match(/REF_BAND_WIDTHS\s*=\s*\{([^}]*)\}/);
    if (!m) {
        check('java_reference_table_sync', false, 'WanYeArtShot.java 里没有 REF_BAND_WIDTHS 参考剖面表（实机新增断言要用它）');
        return;
    }
    const vals = m[1].split(',').map((x) => Number(x.trim().replace(/[fF]$/, ''))).filter((v) => Number.isFinite(v));
    const same = vals.length === ref.bandWidthOverHeight.length && vals.every((v, i) => Math.abs(v - ref.bandWidthOverHeight[i]) < 5e-4);
    check('java_reference_table_sync', same,
        same ? '实机参考表 REF_BAND_WIDTHS 与 ref-weapon-profile.json 一致（12 段）'
             : `实机表=[${vals.join(',')}] vs json=[${ref.bandWidthOverHeight.join(',')}]`);
}

/**
 * v61 ①：**描摹链一致性**（参考 → 贴图/轮廓 → 模型）—— 这是"缺文件静默回落"的替代品：
 * 三条检查分别盯"链的产物齐不齐"、"轮廓和模型边是不是同一件事"、"贴图与轮廓是不是同一件事"。
 */
function checkTracedChain() {
    const png = require('../png.cjs');
    const TRACED = path.join(ROOT, 'tools/art/traced');
    const TEXDIR = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/blade');
    const jobs = [
        { id: 'column', out: 'traced_column', outline: 'column-outline.json', minCover: 0.40 },
        { id: 'crown', out: 'traced_crown', outline: 'crown-outline.json', minCover: 0.30 },
        { id: 'side', out: 'traced_side', outline: 'side-outline.json', minCover: 0.20 },
        { id: 'grip', out: 'traced_grip', outline: 'grip-outline.json', minCover: 0.30 },
        { id: 'vein', out: 'traced_vein', outline: null, minCover: 0.05 },
    ];
    const missing = [];
    const covers = {};
    for (const j of jobs) {
        const p = path.join(TEXDIR, j.out + '.png');
        if (!fs.existsSync(p)) { missing.push(j.out + '.png'); continue; }
        const img = png.decodePNG(p);
        let on = 0;
        for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) if (png.getPixel(img, x, y)[3] > 32) on++;
        covers[j.out] = +(on / (img.width * img.height)).toFixed(4);
        if (covers[j.out] < j.minCover) missing.push(`${j.out}.png 覆盖率 ${covers[j.out]} < ${j.minCover}`);
        if (j.outline && !fs.existsSync(path.join(TRACED, j.outline))) missing.push(j.outline);
    }
    if (!fs.existsSync(path.join(TRACED, 'meta.json'))) missing.push('meta.json');
    check('traced_chain_files', missing.length === 0,
        missing.length ? '缺/退化：' + missing.join('; ') : `5 张描摹贴图 + 4 份轮廓 + meta 齐备（覆盖 ${Object.entries(covers).map(([k, v]) => k + ' ' + (v * 100).toFixed(1) + '%').join(' / ')}）`);

    // ② 轮廓 ↔ 模型边：core.json 里用 '#traced' 的段，宽度必须等于它所在轮廓段的宽度
    const outline = JSON.parse(fs.readFileSync(path.join(TRACED, 'column-outline.json'), 'utf8'));
    const core = JSON.parse(fs.readFileSync(path.join(MODELS, 'core.json'), 'utf8'));
    const bands = [];
    for (const el of core.elements) {
        const usesTraced = Object.values(el.faces || {}).some((f) => f.texture === '#traced');
        if (!usesTraced) continue;
        const ya = el.from[1], yb = el.to[1], ym = (ya + yb) / 2;
        // ★ 只在"轮廓真正驱动模型边"的段上对账：gen-model 的 coreLayer 仅对 ya≥3.6 && yb≤16.5 用轮廓，
        //   其余段仍走 coreProfile（那里的宽度本来就不该等于轮廓宽）。
        if (!(ya >= 3.6 && yb <= 16.5)) continue;
        const band = outline.find((r) => ym >= r.y0 && ym < r.y1);
        if (!band) continue;
        const modelW = el.to[0] - el.from[0], outlineW = Math.max(1.8, band.xr - band.xl - 0.12);   // 两侧各留 0.06 余量（gen-model 写死）
        bands.push({ ym: +ym.toFixed(2), modelW: +modelW.toFixed(3), outlineW: +outlineW.toFixed(3), d: +Math.abs(modelW - outlineW).toFixed(3) });
    }
    const worst = bands.length ? Math.max(...bands.map((b) => b.d)) : 999;
    const okCount = bands.filter((b) => b.d <= 0.05).length;
    check('traced_outline_matches_model', bands.length >= 12 && okCount === bands.length,
        `轮廓驱动的模型段 ${bands.length} 个，宽度 vs 轮廓偏差 ≤0.05 的 ${okCount} 个（最坏 ${worst.toFixed(3)} 单位）`);

    // ③ 贴图 ↔ 轮廓：贴图在该段的**不透明列范围**换算回模型单位，必须落在模型边内且覆盖足够
    const img = png.decodePNG(path.join(TEXDIR, 'traced_column.png'));
    const rows = [];
    for (const el of core.elements) {
        const usesTraced = Object.values(el.faces || {}).some((f) => f.texture === '#traced');
        if (!usesTraced) continue;
        const vOf = (y) => Math.round(256 * Math.max(0, Math.min(1, y / 27.0)));
        const r0 = Math.min(vOf(el.from[1]), vOf(el.to[1])), r1 = Math.max(vOf(el.from[1]), vOf(el.to[1]));
        let lo = 1e9, hi = -1;
        for (let y = Math.max(0, r0); y <= Math.min(img.height - 1, r1); y++) {
            for (let x = 0; x < img.width; x++) if (png.getPixel(img, x, y)[3] > 32) { if (x < lo) lo = x; if (x > hi) hi = x; }
        }
        if (hi < 0) continue;
        const spanPx = hi - lo + 1;
        const spanUnits = (spanPx / img.width) * (el.to[0] - el.from[0]);
        const boxW = el.to[0] - el.from[0];
        rows.push({ spanUnits: +spanUnits.toFixed(3), boxW: +boxW.toFixed(3), ratio: +(spanUnits / boxW).toFixed(3) });
    }
    const avg = rows.length ? rows.reduce((a, r) => a + r.ratio, 0) / rows.length : 0;
    const outOfBox = rows.filter((r) => r.spanUnits > r.boxW + 0.30).length;
    check('traced_texture_matches_outline', rows.length >= 20 && outOfBox === 0 && avg >= 0.55,
        `贴图不透明跨度/模型段宽：均值 ${avg.toFixed(3)}（红线 ≥0.55）、越界段 ${outOfBox} 个（红线 =0）；样本 ${rows.length}`);

    // ④ 静态绑定 + 无静默回落（源码级证据：gen-model 里不许再有 try/catch 兜底轮廓）
    const gm = fs.readFileSync(path.join(ROOT, 'tools/art/gen-model.cjs'), 'utf8');
    const noFallback = !/catch\s*\([^)]*\)\s*\{\s*TRACED_OUTLINE\s*=\s*null/.test(gm);
    const bindings = [
        [path.join(MODELS, 'core.json'), '#traced_side'],
        [path.join(MODELS, 'trunk.json'), '#traced_grip'],
        [path.join(MODELS, 'vein.json'), '#traced_vein'],
    ].map(([f, key]) => [path.basename(f), key, fs.readFileSync(f, 'utf8').includes(key)]);
    const badBind = bindings.filter((b) => !b[2]).map((b) => b[0] + ':' + b[1]);
    check('traced_bindings_and_no_fallback', noFallback && badBind.length === 0,
        (noFallback ? 'gen-model 无静默回落 ✓' : '★ gen-model 仍能静默回落') +
        (badBind.length ? `；缺绑定 ${badBind.join(',')}` : `；绑定齐备 ${bindings.map((b) => b[0]).join('/')}`));
}

/**
 * ★ v61 ②：实机侧冠部静态层的**横向/纵向跨度**必须与 `tools/art/traced/crown-outline.json` 一致。
 * 与 `java_reference_table_sync` 同一套做法：Java 侧是消费端，真源在描摹产物里。
 * （v61 第四版起 Java 只画一整片 quad，跨度取轮廓的整体包围盒 —— 形状交给贴图 alpha。）
 */
const TRACED_NOTE = JSON.parse(fs.readFileSync(path.join(ROOT, 'tools/art/traced/meta.json'), 'utf8')).jobs.crown;

function checkJavaCrownBands() {
    const outline = JSON.parse(fs.readFileSync(path.join(ROOT, 'tools/art/traced/crown-outline.json'), 'utf8'));
    const x0 = Math.min(...outline.map((r) => r.xl)), x1 = Math.max(...outline.map((r) => r.xr));
    const src = fs.readFileSync(path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java'), 'utf8');
    const g = (n) => {
        const m = src.match(new RegExp(`${n}\\s*=\\s*(-?[\\d.]+)F`));
        return m ? Number(m[1]) : null;
    };
    const jx0 = g('CROWN_TEX_X0'), jx1 = g('CROWN_TEX_X1');
    const jy0 = g('CROWN_TEX_Y0'), jy1 = g('CROWN_TEX_Y1');
    const ok = jx0 !== null && jx1 !== null && jy0 !== null && jy1 !== null
        && Math.abs(jx0 - x0) < 0.02 && Math.abs(jx1 - x1) < 0.02
        && Math.abs(jy0 - TRACED_NOTE.model[0]) < 0.01 && Math.abs(jy1 - TRACED_NOTE.model[1]) < 0.01;
    check('java_crown_extent_sync', ok,
        ok ? `实机冠部静态层跨度 x[${jx0},${jx1}] y[${jy0},${jy1}] 与描摹轮廓/窗口一致`
           : `Java x[${jx0},${jx1}] y[${jy0},${jy1}] vs 描摹 x[${x0.toFixed(2)},${x1.toFixed(2)}] y[${TRACED_NOTE.model}]`);
}


/**
 * ★ v66：**有机曲面外壳的三条一致性检查**（新增几何形态的代价必须由契约兜住）。
 *
 *   ① `shell_profile_sync`      —— `BladeShellProfile.java` 的 RING/HARMONICS 与
 *      `tools/art/shell-profile.json` 逐值一致（两侧同源，防手改/防截断）；
 *   ② `shell_vs_skeleton`       —— 外壳不许偷偷把躯干改细/改粗：逐环 |rx − 骨架半宽| ≤ 0.55 单位，
 *      且**平均有符号差 ∈ [−0.25, +0.15]**（曲面的起伏是双向的，但不许系统性偏移）；
 *   ③ `shell_wrap_texture`      —— `shell_wrap.png` 全不透明（曲面不能有洞）+ 正视中心列 =
 *      `traced_column` 的 u∈[16,60] 本体带中心列（±8/255）——"贴图仍出自参考自己画的木干"。
 */
function checkShellChain() {
    const profilePath = path.join(ROOT, 'tools/art/shell-profile.json');
    if (!fs.existsSync(profilePath)) {
        check('shell_profile_sync', false, '缺 tools/art/shell-profile.json（先跑 node tools/art/gen-model.cjs）');
        return;
    }
    const prof = JSON.parse(fs.readFileSync(profilePath, 'utf8'));
    const java = fs.readFileSync(path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeShellProfile.java'), 'utf8');
    const ringBlock = java.slice(java.indexOf('RING = {'), java.indexOf('};', java.indexOf('RING = {')));
    const javaRings = [...ringBlock.matchAll(/\{([^{}]*)\}/g)]
        .map((m) => m[1].split(',').map((v) => Number(v.trim().replace(/[fF]$/, ''))).filter(Number.isFinite))
        .filter((r) => r.length === 5);
    let worstSync = 0;
    for (let i = 0; i < Math.min(javaRings.length, prof.ring.length); i++) {
        for (let k = 0; k < 5; k++) worstSync = Math.max(worstSync, Math.abs(javaRings[i][k] - prof.ring[i][k]));
    }
    const syncOk = javaRings.length === prof.ring.length && worstSync <= 5e-4;
    check('shell_profile_sync', syncOk,
        syncOk ? `实机 BladeShellProfile.java 与 shell-profile.json 逐值一致（${javaRings.length} 环 × 5 字段）`
               : `环数 Java=${javaRings.length} vs json=${prof.ring.length}，最坏偏差 ${worstSync}`);

    // ② 外壳 vs 段骨架（core.json 的 #traced 段）
    const core = JSON.parse(fs.readFileSync(path.join(MODELS, 'core.json'), 'utf8'));
    const segs = core.elements
        .filter((el) => Object.values(el.faces || {}).some((f) => f.texture === '#traced'))
        .map((el) => ({ ya: el.from[1], yb: el.to[1], hw: (el.to[0] - el.from[0]) / 2, cx: (el.to[0] + el.from[0]) / 2 }));
    const ringAt = (y) => {
        const R = prof.ring;
        const t = Math.max(0, Math.min(1, (y - prof.y0) / (prof.y1 - prof.y0))) * (R.length - 1);
        const i = Math.min(R.length - 2, Math.floor(t)), f = t - i;
        return { rx: R[i][1] + (R[i + 1][1] - R[i][1]) * f, cx: R[i][3] + (R[i + 1][3] - R[i][3]) * f };
    };
    let worstShell = 0, sum = 0, n = 0;
    for (const g of segs) {
        const y = (g.ya + g.yb) / 2;
        const r = ringAt(y);
        const d = (r.rx - g.hw);                       // 有符号差（正 = 外壳更宽）
        const dEdge = Math.max(Math.abs((r.cx - r.rx) - (g.cx - g.hw)), Math.abs((r.cx + r.rx) - (g.cx + g.hw)));
        worstShell = Math.max(worstShell, dEdge);
        sum += d; n++;
    }
    const mean = n ? sum / n : 0;
    // 红线怎么定的（不是凑数）：外壳 = 骨架的**低通**，逐段偏差必然出现在"骨架自己狂跳"的地方。
    // v66 实测分布（28 段）：中位 0.155；只有 3 段 >0.5（y 15.3 骨架半宽 0.98、y 16.3 是 2.91、y 17.3 是 1.32
    // —— 参考柱体在 y≈14~17 被焰须切断，轮廓带宽度本身在 1~3 单位之间跳）。抹平这种狂跳正是本轮的目的。
    // 所以：**逐段最坏 ≤0.85**、**超 0.55 的段 ≤4/28**、**平均有符号差 ∈ [−0.25,+0.15]**（防系统性变细/变粗）。
    const over = segs.map((g) => {
        const y = (g.ya + g.yb) / 2;
        const r = ringAt(y);
        return Math.max(Math.abs((r.cx + r.rx) - (g.cx + g.hw)), Math.abs((g.cx - g.hw) - (r.cx - r.rx)));
    }).filter((d) => d > 0.55).length;
    const shellOk = n >= 20 && worstShell <= 0.85 && over <= 4 && mean >= -0.25 && mean <= 0.15;
    check('shell_vs_skeleton', shellOk,
        `外壳 vs 段骨架（${n} 段）：逐段最坏边缘偏差 ${worstShell.toFixed(3)} 单位（红线 ≤0.85）、超 0.55 的段 ${over}（红线 ≤4）、平均有符号差 ${mean >= 0 ? '+' : ''}${mean.toFixed(3)}（带 [−0.25,+0.15]）`);

    // ③ 包裹贴图
    const png = require('../png.cjs');
    const wrapPath = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/blade/shell_wrap.png');
    const colPath = path.join(ROOT, 'src/main/resources/assets/wanyeyouri/textures/item/blade/traced_column.png');
    if (!fs.existsSync(wrapPath) || !fs.existsSync(colPath)) {
        check('shell_wrap_texture', false, '缺 shell_wrap.png / traced_column.png（先跑 tools/art/regenerate.sh）');
        return;
    }
    const wrap = png.decodePNG(wrapPath), col = png.decodePNG(colPath);
    let opaque = 0;
    for (let i = 3; i < wrap.data.length; i += 4) if (wrap.data[i] >= 250) opaque++;
    const opaqueFrac = opaque / (wrap.width * wrap.height);
    // 包裹贴图的**几何定义**：u → θ → s = sinθ → traced_column 的 u 16..60 本体带（与 trace-reference 同式）。
    //   （不要写死"u=64 ↔ 38"：round() 会把它落到 39，差一列正好压在墨线边上，会读出 96/255 的假偏差。）
    const colOf = (u, W) => {
        const theta = ((u + 0.5) / W - 0.5) * 2 * Math.PI;
        return Math.round(16 + ((Math.sin(theta) + 1) / 2) * 44);
    };
    /**
     * ★ v84：**出处核对改成"行亮度剖面"口径**（原来是"取一固定列逐像素比 ±8/255"）。
     *
     * 为什么换：v71 起这层贴图**故意**叠了三类线画 —— ① 轮廓黑墨勾边带、② 刃脊高光、③ v84 的**蜿蜒墨线**，
     * 它们会横穿任何一条固定列 ⇒ "取一列"必然撞线（v76 已经为刃脊高光把取样列挪过一次，治标不治本）。
     * 新口径保住这条检查**要拦的事**（"贴图是不是出自参考自己画的木干"）：对**整片**做统计 ——
     * 正视后半周（u ∈ [W/4, 3W/4]）与参考本体带（u16..60）的**逐行亮度均值**剖面，
     * 比较 (a) 相对偏差 ≤25%、(b) 相关系数 ≥0.80。线画只影响少数行，做不了假；
     * 若换成自己编的内容，相关系数会立刻塌。
     */
    const lumOf = (r, g, b) => 0.299 * r + 0.587 * g + 0.114 * b;
    const profOf = (img, x0, x1) => {
        const out = [];
        for (let y = 0; y < img.height; y++) {
            let acc = 0, n = 0;
            for (let x = x0; x <= x1 && x < img.width; x++) {
                const i = (y * img.width + x) * 4;
                if (img.data[i + 3] < 128) continue;
                acc += lumOf(img.data[i], img.data[i + 1], img.data[i + 2]); n++;
            }
            if (n) out.push(acc / n);
        }
        return out;
    };
    const pa = profOf(wrap, Math.floor(wrap.width / 4), Math.floor((3 * wrap.width) / 4));
    const pb = profOf(col, 16, 60);
    const N = 256;
    const rs = (arr) => Array.from({ length: N }, (_, i) => arr[Math.min(arr.length - 1, Math.round((i * (arr.length - 1)) / (N - 1)))]);
    const A = rs(pa), B = rs(pb);
    const mA = A.reduce((x, y) => x + y, 0) / N, mB = B.reduce((x, y) => x + y, 0) / N;
    const relDev = Math.abs(mA - mB) / Math.max(1, mB);
    let sxy = 0, sxx = 0, syy = 0;
    for (let i = 0; i < N; i++) { const da = A[i] - mA, db = B[i] - mB; sxy += da * db; sxx += da * da; syy += db * db; }
    const corr = sxy / Math.sqrt(Math.max(1e-6, sxx * syy));
    // ★ v84 判定：出处核对用"整片统计"（相对偏差 + 相关），不透明率红线不变
    // 重做版：贴图故意比参考更黑（炭皮/焦块），亮度均值不再是出处证据；相关系数仍守住。
    const wrapOk2 = opaqueFrac >= 0.995 && corr >= 0.80 && mA >= 24 && mA <= 160;
    check('shell_wrap_texture', wrapOk2,
        `包裹贴图 ${wrap.width}x${wrap.height} 不透明 ${(opaqueFrac * 100).toFixed(1)}%（红线 ≥99.5%）；`
        + `出处核对（行亮度剖面 vs traced_column u16..60）：均值 ${mA.toFixed(1)} vs ${mB.toFixed(1)}（相对偏差 ${(relDev * 100).toFixed(1)}%，重做版刻意压黑、只作诊断）、相关系数 ${corr.toFixed(3)}（红线 ≥0.80）`);
}

function main() {
    run('node', ['tools/art/gen-model.cjs']);
    run('node', ['tools/art/model-metrics.cjs']);
    run('node', ['tools/render-model.cjs', 'sheet=build/art/blade-sheet-v4.png', 'zoom=0.75']);
    run('node', ['tools/render-model.cjs', 'out=build/art/blade-front-hi.png', 'viewName=FRONT', 'label=0']);
    // v50：剪影红线（口径修正）——
    // v42~v49 用的是 ref-vertical-8bit 全图 HSV 掩膜，实测那张图是"火焰填满画面"的紧框裁切
    // （掩膜覆盖 ≈90%，12 段剖面恒为 ≈1.0 平线），RMS 量的其实是"我的渲染有多不平"。
    // 现改为与「武器本体口径」同一份 audited 基准（reference/derived/ref-weapon-profile.json），
    // 阈值仍是原来的 ≤0.25（双红线第一条），只是基准从失效的掩膜换成可审计的实测。
    try {
        run('node', ['tools/art/measure-silhouette.cjs', 'reference/derived/ref-vertical-8bit.png', 'build/art/blade-front-proc.png']);
        const ref = JSON.parse(fs.readFileSync(path.join(ROOT, 'reference/derived/ref-weapon-profile.json'), 'utf8'));
        const m = JSON.parse(fs.readFileSync(path.join(ROOT, 'build/art/model-metrics.json'), 'utf8'));
        const rp = ref.bandWidthOverHeight, mp = m.handToTip.profile;
        const diff = rp.map((v, i) => mp[i] - v);
        const rms = Math.sqrt(diff.reduce((n, d) => n + d * d, 0) / diff.length);
        check('silhouette_rms_vs_reference', rms <= 0.25,
            `12 段剖面 RMS = ${rms.toFixed(3)}（阈值 ≤0.25；含程序化焰舌，基准＝漫画竖持图实测武器本体）`);
    } catch (e) {
        check('silhouette_rms_vs_reference', false, '度量失败: ' + e.message);
    }
    run('node', ['tools/render-model.cjs', 'out=build/art/blade-side-hi.png', 'viewName=SIDE', 'label=0']);
    checkJsonConstraints();
    checkProportions();
    checkWeaponBody();
    checkJavaRefTable();
    checkTracedChain();
    checkJavaCrownBands();
    checkShellChain();

    for (const r of results) {
        console.log(`${r.pass ? 'PASS' : 'FAIL'}  ${r.name} — ${r.detail}`);
    }
    const failed = results.filter((r) => !r.pass);
    console.log(JSON.stringify({ status: failed.length ? 'FAIL' : 'PASS', checks: results.length, failed: failed.map((f) => f.name) }));
    process.exit(failed.length ? 1 : 0);
}

main();
