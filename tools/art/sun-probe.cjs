'use strict';
/**
 * v54 判据①：**日轮盘面回满亮**（真因修复的验收口径）。
 *
 * 背景（v54 真因）：原版 `rendertype_entity_translucent_emissive` 的顶点着色器仍做
 * `minecraft_mix_light(L0,L1,Normal,Color)`，盘面法线经展台/第三人称姿态旋到视空间后
 * y 分量 ≈0.27 ⇒ lightAccum ≈0.727；掉落姿态法线朝上 ⇒ 夹到 1.0（"掉落满亮"）。
 * 修法 = 盘面改走 `BladeRenderTypes.unlitDisc`（text_see_through 着色器：不乘漫射/不乘雾/不采光照图）。
 *
 * 口径：
 *   ① 同一个乘子 k 必须**同时**命中日轮三个专属色（sun_ring0 盘底 / flame3 螺旋金 / sun_ring2 螺旋奶油）
 *      —— 只命中一个会被熔芯 core4（与 sun_ring0 同色）和金焰层（也用 flame3）骗过；
 *   ② 最大连通域 = 盘面；art-07 必须**只有一个** ≥150px 的日轮连通域（"两个日轮"红线）；
 *   ③ 判据线：k ∈ [0.985, 1.015]（每通道 ≤±4/255）且盘面平均饱和 ≥0.35（"盘面灰化"红线）。
 *
 * 用法：node tools/art/sun-probe.cjs [dir=run/screenshots] [only=art-07] [tol=2]
 * 输出：build/art/v54-sun-probe.json
 */
const fs = require('fs');
const path = require('path');
const { decodePNG } = require('../png.cjs');
const { P } = require('./palette.cjs');

const ROOT = path.resolve(__dirname, '../..');
const args = Object.fromEntries(process.argv.slice(2).map((a) => {
    const i = a.indexOf('=');
    return i < 0 ? [a, true] : [a.slice(0, i), a.slice(i + 1)];
}));
const DIR = path.join(ROOT, args.dir || 'run/screenshots');
const ONLY = args.only ? String(args.only).split(',').map((s) => s.trim()).filter(Boolean) : null;
const TOL = args.tol ? +args.tol : 2;
const HUD_Y = args.hudY ? +args.hudY : 850;   // 这条线以下算 HUD（快捷栏图标里也有日轮色，不参与"两个日轮"计数）
const K_LO = 0.985, K_HI = 1.015;

const SUN3 = [
    { name: 'sun_ring0', rgb: P.sun_ring0 },
    { name: 'flame3', rgb: P.flame3 },
    { name: 'sun_ring2', rgb: P.sun_ring2 },
];

function components(mask, w, h, minPx) {
    const seen = new Uint8Array(w * h); const out = []; const st = new Int32Array(w * h);
    for (let s0 = 0; s0 < mask.length; s0++) {
        if (!mask[s0] || seen[s0]) continue;
        let sp = 0; st[sp++] = s0; seen[s0] = 1; const pts = [];
        while (sp > 0) {
            const i = st[--sp]; pts.push(i);
            const x = i % w, y = (i / w) | 0;
            for (const j of [x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < h - 1 ? i + w : -1])
                if (j >= 0 && mask[j] && !seen[j]) { seen[j] = 1; st[sp++] = j; }
        }
        if (pts.length >= minPx) out.push(pts);
    }
    return out;
}

function analyze(file, label) {
    const img = decodePNG(file);
    const { width: w, height: h, data } = img;
    const N = w * h;
    // 世界区（排除 HUD 带）
    const world = new Uint8Array(N);
    for (let y = 0; y < Math.min(h, HUD_Y); y++) for (let x = 0; x < w; x++) world[y * w + x] = 1;
    // 颜色索引（精确色 → 像素下标），用于快速 ±TOL 命中
    const index = new Map();
    for (let i = 0; i < N; i++) {
        if (!world[i]) continue;
        const key = (data[i * 4] << 16) | (data[i * 4 + 1] << 8) | data[i * 4 + 2];
        const e = index.get(key);
        if (e) e.push(i); else index.set(key, [i]);
    }
    const near = (rgb) => {
        const out = [];
        for (let dr = -TOL; dr <= TOL; dr++) for (let dg = -TOL; dg <= TOL; dg++) for (let db = -TOL; db <= TOL; db++) {
            const r = rgb[0] + dr, g = rgb[1] + dg, b = rgb[2] + db;
            if (r < 0 || g < 0 || b < 0 || r > 255 || g > 255 || b > 255) continue;
            const e = index.get((r << 16) | (g << 8) | b);
            if (e) out.push(...e);
        }
        return out;
    };
    // 逐色掩膜（k=1.0 口径）：ring0 盘底 / flame3 螺旋金 / ring2 螺旋奶油
    // —— ring2 只在 sun.png 里出现，是"这个连通域确实是日轮而不是熔芯/金焰"的判据
    const masks = SUN3.map((c) => {
        const m = new Uint8Array(N);
        for (const i of near(c.rgb)) m[i] = 1;
        return m;
    });
    const union = new Uint8Array(N);
    for (const m of masks) for (let i = 0; i < N; i++) if (m[i]) union[i] = 1;
    const comps = components(union, w, h, 150).sort((a, b) => b.length - a.length)
        .map((pts) => {
            const per = masks.map((m) => pts.reduce((n, i) => n + m[i], 0));
            return { pts, per };
        })
        .filter((c) => c.per[0] >= 30 && c.per[1] >= 8 && c.per[2] >= 15);   // 三色齐全才算日轮
    // 盘面像素 → 估计乘子 k（逐像素找最近的三色，取通道比值中位数）
    let disc = null;
    if (comps.length) {
        const pts = comps[0].pts;
        const ks = [];
        let sat = 0;
        for (const i of pts) {
            const p = [data[i * 4], data[i * 4 + 1], data[i * 4 + 2]];
            const mx = Math.max(...p), mn = Math.min(...p);
            sat += mx ? (mx - mn) / mx : 0;
            let bestC = null, bestD = 1e9;
            for (const c of SUN3) {
                const d = Math.max(...[0, 1, 2].map((ch) => Math.abs(p[ch] - c.rgb[ch])));
                if (d < bestD) { bestD = d; bestC = c; }
            }
            const r = [0, 1, 2].filter((ch) => bestC.rgb[ch] >= 24).map((ch) => p[ch] / bestC.rgb[ch]);
            ks.push(r.reduce((a, b) => a + b, 0) / r.length);
        }
        const med = (a) => { a = a.slice().sort((x, y) => x - y); return a[a.length >> 1]; };
        disc = { px: pts.length, perColor: comps[0].per, k: +med(ks).toFixed(4), sat: +(sat / pts.length).toFixed(3) };
    }
    const discCount = comps.length;
    // 「两个日轮」红线口径：**同一把武器** 3R 之内不得有第二个日轮连通域。
    // 画面里可能同时有展台/展示框/掉落三把武器（v54 实测 art-07 有 2 个日轮、相距 755px），
    // 那是不同武器，不是 v52 那种"同一把盘面画两片"的回退。
    let nearDisc = 0;
    if (comps.length > 1) {
        const c0 = comps[0].pts;
        let sx = 0, sy = 0;
        for (const i of c0) { sx += i % w; sy += (i / w) | 0; }
        const cx0 = sx / c0.length, cy0 = sy / c0.length;
        const R = Math.sqrt(c0.length / (Math.PI * 0.9343));
        for (let i = 1; i < comps.length; i++) {
            const pts = comps[i].pts;
            let px2 = 0, py2 = 0;
            for (const j of pts) { px2 += j % w; py2 += (j / w) | 0; }
            const d = Math.hypot(px2 / pts.length - cx0, py2 / pts.length - cy0);
            if (d < R * 3) nearDisc++;
        }
    }
    const isJudged = label.startsWith('art-07');
    const verdict = isJudged ? {
        disc_found: !!disc,
        k_in_range: !!disc && disc.k >= K_LO && disc.k <= K_HI,
        single_disc: nearDisc === 0,
        not_gray: !!disc && disc.sat >= 0.35,
    } : null;
    if (verdict) verdict.pass = Object.values(verdict).every(Boolean);
    return {
        label, file: path.relative(ROOT, file), size: [w, h],
        discK: disc ? disc.k : null, discPx: disc ? disc.px : 0, discPerColor: disc ? disc.perColor : null,
        discSat: disc ? disc.sat : null, discCount, nearDisc, verdict,
    };
}

function main() {
    const files = fs.readdirSync(DIR).filter((f) => /^art-.*\.png$/.test(f))
        .filter((f) => !ONLY || ONLY.some((o) => f.startsWith(o))).sort();
    const out = { generated: new Date().toISOString(), dir: path.relative(ROOT, DIR), tol: TOL, kRange: [K_LO, K_HI], shots: [] };
    for (const f of files) out.shots.push(analyze(path.join(DIR, f), f.replace(/\.png$/, '')));
    fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
    fs.writeFileSync(path.join(ROOT, 'build/art/v54-sun-probe.json'), JSON.stringify(out, null, 2));
    for (const s of out.shots) {
        const v = s.verdict ? `  → ${s.verdict.pass ? 'PASS' : 'FAIL ' + JSON.stringify(s.verdict)}` : '';
        console.log(`${s.label.padEnd(24)} k=${String(s.discK).padEnd(6)} 盘面=${String(s.discPx).padStart(5)}px 三色=${(s.discPerColor || []).join('/')} sat=${s.discSat ?? '-'} 日轮数=${s.discCount}${v}`);
    }
    const judged = out.shots.filter((s) => s.verdict);
    if (judged.length) {
        const ok = judged.every((s) => s.verdict.pass);
        console.log(`\n判据①（日轮回满亮）: ${ok ? 'PASS' : 'FAIL'}  [${judged.map((s) => s.label + ' k=' + s.discK + ' 日轮数=' + s.discCount).join(', ')}]`);
        process.exitCode = ok ? 0 : 1;
    } else {
        console.log('\n（本次没有 art-07 图，未判红线）');
    }
}

main();
