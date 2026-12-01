'use strict';
/**
 * v59 ①-a：**绝对比例**判据 —— 武器 ÷ 人物（同图 / 同帧）。
 *
 * 为什么必须有它（用户 2026-09-26 指正）：
 *   v58 的 `envelope-profile`（同高归一化 12 段包络、单行最宽÷高）与 v59 原计划的
 *   `crownFillShare`（窗口定义在武器自己的模型单位里）**按构造对整体缩放不变** ——
 *   把整把武器放大 3 倍，这些量逐值不动。所以它们永远量不到"太小"。
 *   复盘 `docs/retrospective-failures.md` §2 早就写明：缺的那张比例表第一条是「总长 / 人身高比」。
 *   本工具就是这一条，也是**"大小"的裁决量**；形状类判据（包络/填充/弧段）只管"像不像"。
 *
 * 参考侧的"人"怎么量（都是可复算的，不是目测）：
 *   · 人物本体 = 人物窗内**暗轮廓（v<0.34）的最大连通域**（漫画把角色画成近黑剪影 + 黑描边）
 *   · 头发     = 冷白发团（b>r+3 且低饱和高亮）里**横向落在人物本体上、且贴在它上方**的那个分量
 *                （93CE 实测：本体 x[185,281] y[757,909]，发团 x[204,257] y[699,790] ⇒ 发顶 699）
 *   · 为什么不用"亮且低饱和"：93CE 的背景是**亮天空/粉雾**（255,255,255 / 254,165,187），
 *     亮度和饱和度都跟头发重叠 ⇒ 只有"冷偏色 b>r"+"分量贴在本体上方"才分得开（实测过 3 版规则）
 *   · 人物窗**避开武器干**（x 上限截到干右侧），否则武器的黑枝会并进人物分量
 *
 * 两个读数：
 *   A `visibleRatio`     同幅可见比 = 武器可见高 ÷ 人物可见高（**实测**；双方都可能被画框裁 ⇒ 报 cut 标记）
 *   B `estimatedTrue`    估算真实比 = 武器可见高 ÷ **估算的人物完整身高**（用 `HAIR_TO_BODY` 把被裁人物补全）
 *                        —— **是估算**，来源与假设写在常量旁边，不当实测用
 *
 * 我方孪生 `ours`：inWorld = 模型几何高(单位)/16 × display scale（逐上下文），÷1.8 格玩家身高 = 倍数。
 *
 * 用法：
 *   node tools/art/ref-scale.cjs --selftest      # 合成自检（真值）
 *   node tools/art/ref-scale.cjs [--json]
 * 输出：build/art/ref-scale.json、build/art/ref-scale.png（分割框叠在参考幅上，供 read_image 复核）
 */
const fs = require('fs');
const path = require('path');
const L = require('./criteria-lib.cjs');
const { getPixel, newImage, setPixel, savePNG, decodePNG } = require('../png.cjs');

const ROOT = L.ROOT;
const args = {};
for (const a of process.argv.slice(2)) { const i = a.indexOf('='); if (i > 0) args[a.slice(0, i)] = a.slice(i + 1); }

/** 玩家（参考里"人类"的对照物）身高，格。 */
const PLAYER_H = 1.8;

/**
 * 「发团高 ÷ 人物全高」——估算被裁人物的完整身高的唯一外部输入。
 * 来源：EA7A 幅（人物完整可见）audited 实测：人物全高 660px（暗轮廓 y146..805）、
 *       同幅发团高 ≈156px（x[200,430] y[148,304] 的亮发团）⇒ 0.2364。
 * 复核方式：`build/art/ref-scale.png` 里 EA7A 的人物框 + 发团框；改动此常量必须重看那张图。
 */
const HAIR_TO_BODY = 0.2364;

/* ------------------------------------------------------------------ 掩膜原语 */

/** 武器"火/热材料"：赤 / 品红 / 金橙。**不含墨黑**（背景云、人物黑衣都会命中）。 */
function isHot(r, g, b) {
    const { h, s, v } = L.hsv(r, g, b);
    const red = (h >= 330 || h < 22) && s > 0.45 && v > 0.30;
    const mag = h >= 290 && h < 345 && s > 0.28 && v > 0.45;
    const gold = h >= 22 && h < 70 && s > 0.45 && v > 0.55;
    return red || mag || gold;
}
/** 冷白（白发团）：b 比 r 高 dv 以上 + 低饱和 + 够亮。 */
function isCoolWhite(r, g, b, { dv = 3, vmin = 0.62, smax = 0.28 } = {}) {
    const { s, v } = L.hsv(r, g, b);
    return b > r + dv && v > vmin && s < smax;
}
const isDark = (r, g, b) => L.hsv(r, g, b).v < 0.34;

/* ------------------------------------------------------------------ 参考幅表 */

const PANELS = [
    {
        id: 'crop93-vertical',
        file: 'reference/derived/93CE62C86D53BF9F3016901BAE5A9ED6.png',
        label: '93CE 竖持整幅（主参考：武器顶天立地 + 持剑者被画框裁到大腿）',
        role: 'primary',
        weaponWin: [40, 230], hotMin: 5,          // 武器柱区
        humanWin: [185, 295], humanY0: 600,       // 人物窗（x 上限 = 干右侧，避开黑枝）
        hair: { minSize: 300, maxAbove: 120 },    // 发团分量：≥300px、贴在人物本体上方 ≤120px
    },
    {
        id: 'ea7a-swing',
        file: 'reference/derived/EA7AF2D8421EE652121A15B0B43CEE8A.png',
        label: 'EA7A 横挥幅（人物完整可见 ⇒ 只用来复核「发团÷全高」；武器斜置、透视缩短，不做长度比）',
        role: 'hairScale',
        weaponWin: [740, 1160], hotMin: 5,
        humanWin: [190, 470], humanY0: 80,
        hair: null,
    },
];

/* ------------------------------------------------------------------ 量一幅 */

function bboxOfLabel(cc, label, W, H) {
    let x0 = 1e9, y0 = 1e9, x1 = -1, y1 = -1, n = 0;
    for (let i = 0; i < cc.labels.length; i++) {
        if (cc.labels[i] !== label) continue;
        const x = i % W, y = (i - x) / W;
        n++; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
    }
    return { n, x0, y0, x1, y1, w: x1 - x0 + 1, h: y1 - y0 + 1 };
}

/** 武器可见高：武器柱区里"热材料"行的最上/最下。 */
function weaponOf(img, cfg) {
    const W = img.width, H = img.height;
    const [wx0, wx1] = cfg.weaponWin;
    let top = -1, bot = -1;
    for (let y = 0; y < H; y++) {
        let n = 0;
        for (let x = wx0; x < Math.min(W, wx1); x++) {
            const p = getPixel(img, x, y);
            if (p[3] >= 128 && isHot(p[0], p[1], p[2])) n++;
        }
        if (n >= cfg.hotMin) { if (top < 0) top = y; bot = y; }
    }
    return { top, bottom: bot, px: top < 0 ? 0 : bot - top + 1, cutTop: top <= 2, cutBottom: bot >= H - 3 };
}

/** 人物可见：暗轮廓大分量（本体）+ 其上方的冷白发团（发顶决定人物可见顶）。 */
function humanOf(img, cfg) {
    const W = img.width, H = img.height;
    const [hx0, hx1] = cfg.humanWin;
    const dark = new Uint8Array(W * H);
    let n = 0;
    for (let y = cfg.humanY0; y < H; y++) for (let x = hx0; x < Math.min(W, hx1); x++) {
        const p = getPixel(img, x, y);
        if (p[3] >= 128 && isDark(p[0], p[1], p[2])) { dark[y * W + x] = 1; n++; }
    }
    if (!n) return { ok: false, why: '人物窗内没有暗轮廓像素' };
    const cc = L.components({ m: dark, w: W, h: H });
    let best = 0;
    for (let i = 1; i < cc.count; i++) if (cc.sizes[i] > cc.sizes[best]) best = i;
    const body = bboxOfLabel(cc, best, W, H);
    let hair = null;
    if (cfg.hair) {
        const cw = new Uint8Array(W * H);
        let cn = 0;
        for (let y = cfg.humanY0; y < H; y++) for (let x = hx0; x < Math.min(W, hx1); x++) {
            const p = getPixel(img, x, y);
            if (p[3] >= 128 && isCoolWhite(p[0], p[1], p[2])) { cw[y * W + x] = 1; cn++; }
        }
        if (cn) {
            const hc = L.components({ m: cw, w: W, h: H });
            let hb = -1;
            for (let i = 0; i < hc.count; i++) {
                if (hc.sizes[i] < cfg.hair.minSize) continue;
                const b = bboxOfLabel(hc, i, W, H);
                // 必须在人物本体横向范围内、顶在本体顶之上、且下沿够到本体顶附近（头发压在肩上，允许重叠）
                if (b.x1 < body.x0 + 2 || b.x0 > body.x1 - 2) continue;
                if (b.y0 >= body.y0) continue;
                if (b.y1 < body.y0 - 40) continue;
                if (hb < 0 || hc.sizes[i] > hc.sizes[hb]) hb = i;
            }
            if (hb >= 0) hair = bboxOfLabel(hc, hb, W, H);
        }
    }
    const top = hair ? hair.y0 : body.y0;
    return {
        ok: true,
        body: { x0: body.x0, x1: body.x1, top: body.y0, bottom: body.y1, px: body.h },
        hair: hair ? { x0: hair.x0, x1: hair.x1, top: hair.y0, bottom: hair.y1, px: hair.h, n: hair.n } : null,
        top, bottom: body.y1, px: body.y1 - top + 1,
        cutBottom: body.y1 >= H - 3,
    };
}

function measurePanel(cfg) {
    const file = path.join(ROOT, cfg.file);
    if (!fs.existsSync(file)) return { id: cfg.id, ok: false, why: '缺图 ' + cfg.file };
    const img = decodePNG(file);
    const w = weaponOf(img, cfg);
    const h = humanOf(img, cfg);
    const ok = w.px > 0 && h.ok;
    return {
        id: cfg.id, ok, role: cfg.role, label: cfg.label, size: { w: img.width, h: img.height },
        weapon: w, human: h.ok ? h : { ok: false, why: h.why },
        visibleRatio: ok && h.px > 0 ? +(w.px / h.px).toFixed(3) : null,
        img, cfg,
    };
}

/* ------------------------------------------------------------------ 我方孪生 */

function proceduralTop() {
    const src = fs.readFileSync(path.join(ROOT, 'src/main/java/com/wanyeyouri/client/BladeFlameEffect.java'), 'utf8');
    const body = src.slice(src.indexOf('TONGUES = {'), src.indexOf('};', src.indexOf('TONGUES = {')));
    // ★ v62：行解析 = "≥5 个有限数" + 外倾角（外倾后竖直分量 = len·cos(lean)）；与 selfcheck 同源。
    const rows = [...body.matchAll(/\{([^{}]*)\}/g)]
        .map((m) => m[1].split(',').map((s) => Number(s.trim().replace(/[fF]$/, ''))).filter((v) => Number.isFinite(v)))
        .filter((r) => r.length >= 5);
    let top = 0;
    for (const r of rows) {
        const lean = r.length > 5 ? r[5] : 0;
        top = Math.max(top, r[1] + r[2] * Math.cos((lean * Math.PI) / 180));
    }
    return { top: +top.toFixed(2), count: rows.length };
}

function ours() {
    const metrics = JSON.parse(fs.readFileSync(path.join(ROOT, 'build/art/model-metrics.json'), 'utf8'));
    const proc = proceduralTop();
    const bottom = metrics.landmarks.bottomY;
    const top = Math.max(metrics.landmarks.topY, proc.top);
    const units = top - bottom;
    const model = JSON.parse(fs.readFileSync(path.join(ROOT, 'src/main/resources/assets/wanyeyouri/models/item/wan_ye_you_ri.json'), 'utf8'));
    const ctx = {};
    for (const [k, v] of Object.entries(model.display || {})) {
        const s = Array.isArray(v.scale) ? v.scale[0] : 1;
        const blocks = (units / 16) * s;
        ctx[k] = { displayScale: s, worldBlocks: +blocks.toFixed(3), overPlayer: +(blocks / PLAYER_H).toFixed(3) };
    }
    return { units: +units.toFixed(2), modelBlocks: +(units / 16).toFixed(3), top, bottom, procTop: proc.top, contexts: ctx };
}

/* ------------------------------------------------------------------ 估算 */

/** 估算真实比：被裁人物按「发团÷全高」补全。**是估算**，不当实测用。 */
function estimateTrue(cut, hairToBody = HAIR_TO_BODY) {
    if (!cut || !cut.ok || !cut.human.hair || !cut.human.hair.px) return { ratio: null, why: '主参考幅没量到发团 ⇒ 只报可见比' };
    const fullH = Math.round(cut.human.hair.px / hairToBody);
    return {
        ratio: +(cut.weapon.px / fullH).toFixed(3),
        hairToBody, hairPx: cut.human.hair.px, fullHumanPx: fullH, visibleHumanPx: cut.human.px,
        assumption: `假设该角色「发团高 ÷ 全高」= ${hairToBody}（由 EA7A 完整人物幅 audited：660px 全高 / 156px 发团）`,
        note: '**估算**：人物被画框裁到大腿，用同一角色的发团比例补全；量不到的就是量不到',
    };
}

/* ------------------------------------------------------------------ 合成自检 */

function makeImage(w, h, fn) {
    const img = newImage(w, h, [0, 0, 0, 0]);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const c = fn(x, y); if (c) setPixel(img, x, y, c); }
    return img;
}
const HOT = [230, 30, 40, 255];       // 武器：强赤
const COOL = [215, 218, 232, 255];    // 头发：冷白
const DARK = [0, 0, 0, 255];          // 身体：墨黑
const BG = [236, 206, 198, 255];      // 背景：暖灰（既不是冷白、也不是暗）

/** 合成幅：武器（热）在左，人物（发 + 身）在右，背景暖灰。 */
function synPanel({ wTop, wBot, wx = [40, 60], hTop, bodyBot, hx = [185, 215], hairPx, extendBody = false }) {
    return makeImage(300, 600, (x, y) => {
        if (x >= wx[0] && x < wx[1] && y >= wTop && y <= wBot) return HOT;
        if (x >= hx[0] && x < hx[1]) {
            if (y >= hTop && y < hTop + hairPx) return COOL;
            if (y >= hTop + hairPx && y <= (extendBody ? 599 : bodyBot)) return DARK;   // extendBody = 人物被画框裁
        }
        return BG;
    });
}
const SYN_CFG = { id: 'syn', weaponWin: [40, 60], hotMin: 5, humanWin: [150, 300], humanY0: 0, hair: { minSize: 200, maxAbove: 60 } };

function measureInMemory(img, cfg) {
    const w = weaponOf(img, { weaponWin: cfg.weaponWin, hotMin: cfg.hotMin });
    const h = humanOf(img, cfg);
    const ok = w.px > 0 && h.ok;
    return { id: cfg.id, ok, weapon: w, human: h.ok ? h : { ok: false }, visibleRatio: ok ? +(w.px / h.px).toFixed(3) : null };
}

function selfTests() {
    const out = [];
    const t = (name, ok, detail) => out.push({ name, ok: !!ok, detail });

    // 1) 真值比：武器 400px、人物（发 20 + 身 80）= 100px ⇒ 4.000
    {
        const img = synPanel({ wTop: 100, wBot: 499, hTop: 300, bodyBot: 399, hairPx: 20 });
        const m = measureInMemory(img, SYN_CFG);
        t('visible_ratio_truth', m.visibleRatio === 4, `真值 4.000，实得 ${m.visibleRatio}（武器 ${m.weapon.px} / 人物 ${m.human.px}；发团 ${m.human.hair ? m.human.hair.px : '-'}）`);
    }
    // 2) 贴边 ⇒ 必须报 cut
    {
        const img = synPanel({ wTop: 0, wBot: 399, hTop: 200, bodyBot: 560, hairPx: 20, extendBody: true });
        const m = measureInMemory(img, SYN_CFG);
        t('cut_flags', m.weapon.cutTop === true && m.human.cutBottom === true, `武器 cutTop=${m.weapon.cutTop} 人物 cutBottom=${m.human.cutBottom}`);
    }
    // 3) 空图 ⇒ 报 null，不许冒充量到
    {
        const img = makeImage(300, 600, () => BG);
        const m = measureInMemory(img, SYN_CFG);
        t('empty_image', m.visibleRatio === null && m.ok === false, `空图 visibleRatio=${m.visibleRatio} ok=${m.ok}`);
    }
    // 4) 暖色背景不许算成头发（否则人物顶会被背景拉高）
    {
        const img = synPanel({ wTop: 100, wBot: 499, hTop: 300, bodyBot: 399, hairPx: 20 });
        const m = measureInMemory(img, SYN_CFG);
        t('warm_background_not_hair', m.human.hair !== null && m.human.hair.top === 300 && m.human.top === 300,
            `发团顶 ${m.human.hair && m.human.hair.top}（真值 300）、人物顶 ${m.human.top}`);
    }
    // 5) 估算真实比：发团 20px ÷ 0.2 ⇒ 估全高 100px；武器 400 ⇒ 4.0
    {
        const img = synPanel({ wTop: 100, wBot: 499, hTop: 300, bodyBot: 399, hairPx: 20 });
        const m = measureInMemory(img, SYN_CFG);
        const est = estimateTrue(m, 0.2);
        t('estimated_true_ratio', Math.abs(est.ratio - 4) < 0.05, `真值 4.00，实得 ${est.ratio}（发团 ${est.hairPx} ÷ 0.2 ⇒ 全高 ${est.fullHumanPx}）`);
    }
    return out;
}

/* ------------------------------------------------------------------ 判读板 */

function board(panels) {
    const targets = panels.filter((p) => p.img);
    const { drawText } = require('../render-model.cjs');
    const pad = 8;
    const totalW = targets.reduce((n, p) => n + p.img.width, 0) + pad * (targets.length + 1);
    const H = Math.max(...targets.map((p) => p.img.height)) + 34;
    const out = newImage(totalW, H, [18, 18, 22, 255]);
    let x0 = pad;
    for (const p of targets) {
        for (let y = 0; y < p.img.height; y++) for (let x = 0; x < p.img.width; x++) setPixel(out, x0 + x, 8 + y, getPixel(p.img, x, y));
        const box = (bx0, by0, bx1, by1, c) => {
            for (let x = bx0; x <= bx1; x++) { setPixel(out, x0 + x, 8 + by0, c); setPixel(out, x0 + x, 8 + by1, c); }
            for (let y = by0; y <= by1; y++) { setPixel(out, x0 + bx0, 8 + y, c); setPixel(out, x0 + bx1, 8 + y, c); }
        };
        if (p.ok) {
            box(p.cfg.weaponWin[0], p.weapon.top, p.cfg.weaponWin[1] - 1, p.weapon.bottom, [255, 60, 60, 255]);
            box(p.human.body.x0, p.human.body.top, p.human.body.x1, p.human.body.bottom, [60, 220, 255, 255]);
            if (p.human.hair) box(p.human.hair.x0, p.human.hair.top, p.human.hair.x1, p.human.hair.bottom, [255, 220, 60, 255]);
        }
        drawText(out, p.id, x0, 0, [230, 230, 230, 255], 1);
        drawText(out, p.ok ? `w/h=${p.visibleRatio}` : 'n/a', x0, p.img.height + 12, [255, 160, 160, 255], 1);
        x0 += p.img.width + pad;
    }
    return out;
}

/* ------------------------------------------------------------------ 主流程 */

function main() {
    if (process.argv.includes('--selftest')) {
        const res = selfTests();
        for (const r of res) console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name} — ${r.detail}`);
        const bad = res.filter((r) => !r.ok);
        console.log(`ref-scale selftest: ${res.length - bad.length}/${res.length} PASS`);
        process.exit(bad.length ? 1 : 0);
    }
    const panels = PANELS.map(measurePanel);
    const byId = Object.fromEntries(panels.map((p) => [p.id, p]));
    const primary = byId['crop93-vertical'];
    const est = estimateTrue(primary);
    const our = ours();
    const tp = our.contexts['thirdperson_righthand'];

    const checks = [];
    const add = (id, ok, got, red, detail) => checks.push({ id, ok: !!ok, got, red, detail });
    add('ref_visible_ratio_measured', primary.visibleRatio !== null, primary.visibleRatio, '报数（实测，带裁切标记）',
        primary.ok ? `${primary.id}：武器 ${primary.weapon.px}px（y${primary.weapon.top}..${primary.weapon.bottom}${primary.weapon.cutTop ? ' 顶裁' : ''}${primary.weapon.cutBottom ? ' 底裁' : ''}）÷ 人物 ${primary.human.px}px（发顶 y${primary.human.top}${primary.human.hair ? `（发团 ${primary.human.hair.px}px）` : ''} → y${primary.human.bottom}${primary.human.cutBottom ? ' 底裁' : ''}）` : primary.why);
    add('ref_estimated_true_ratio', est.ratio !== null, est.ratio, '报数（**估算**）', est.ratio !== null ? `人物完整身高估 ${est.fullHumanPx}px（可见 ${est.visibleHumanPx}px）⇒ 真实比 ${est.ratio}；${est.assumption}` : est.why);
    // 目标带（用户 2026-09-26 拍板）：按 **估算真实比 2.239×** ⇒ 世界显示长 4.0 格（band 3.8~4.4）
    // ★ 2026-09-26 二次拍板：用户看到 4.00 格（2.22×）后明确"还是不够大 再打" ⇒ 目标改用
    //   **同幅可见比 4.0~5.0×**（参考竖持幅里"人只有武器的 1/4~1/5"，也是用户原话"四到五倍"）。
    //   设计点 4.44× = **8.0 格**；band 7.2~9.0 格。估算真实比（2.239）降为参照信息，不再当靶。
    const TARGET = {
        blocks: 8.0, lo: 7.2, hi: 9.0,
        basedOn: `ref.visibleRatio = ${primary.visibleRatio}（同幅可见比 × 玩家 ${PLAYER_H} 格 = ${(primary.visibleRatio * PLAYER_H).toFixed(2)} 格；设计点取 4.44× = 8.0 格）`,
        decided: '2026-09-26 二次拍板：否掉 (a) 2.22×，按参考可见比 4~5× 定档',
        refTrue: `（参照：估算真实比 ${est.ratio} ⇒ ${(est.ratio * PLAYER_H).toFixed(2)} 格，仅报告）`,
    };
    // 世界上下文（真·世界尺寸，红线在这里）；其余是展示上下文（容器/视图模型，另有构图口径）
    const WORLD_CTX = ['thirdperson_righthand', 'thirdperson_lefthand', 'ground'];
    for (const [k, v] of Object.entries(our.contexts)) {
        const isWorld = WORLD_CTX.includes(k);
        const inBand = v.worldBlocks >= TARGET.lo && v.worldBlocks <= TARGET.hi;
        const ok = isWorld ? inBand : true;
        add(isWorld ? `world_size_${k}` : `presentation_${k}`, ok, v.worldBlocks,
            isWorld ? `世界上下文：${TARGET.lo}~${TARGET.hi} 格（目标 ${TARGET.blocks}；依据 ${TARGET.basedOn}）` : '展示上下文：只报数（容器/视图模型，构图另行）',
            `${k}：模型 ${our.modelBlocks} 格 × display ${v.displayScale} = ${v.worldBlocks} 格 = ${v.overPlayer}× 玩家`);
    }
    const failed = checks.filter((c) => !c.ok).map((c) => c.id);
    const status = failed.length ? 'FAIL' : 'PASS';

    const out = {
        generated: new Date().toISOString(),
        schema: 'v59-ref-scale/1',
        口径: {
            visible: '同幅可见比 = 武器柱区热材料可见高 ÷ 人物可见高（人物顶 = 发团顶；底 = 暗轮廓最低行）',
            estimatedTrue: '**估算**真实比 = 武器可见高 ÷ 估算的人物完整身高（发团高 ÷ ' + HAIR_TO_BODY + '）',
            ours: `模型几何高÷16 × display scale = 世界显示长（格）；÷${PLAYER_H} 格玩家 = 倍数`,
            scaleInvariance: '同高归一化包络 / 单行最宽÷高 / 同窗口填充率 **对整体缩放不变** ⇒ 不作大小裁决量',
        },
        refPanels: panels.map((p) => ({ ...p, img: undefined, cfg: undefined })),
        estimatedTrue: est,
        ours: our,
        target: TARGET,
        verdict: { status, failed, checks },
        note: '目标带由用户 2026-09-26 拍板（(a) 真实比）；世界上下文 thirdserson/ground 参与裁决，其余上下文只报数。',
    };
    fs.mkdirSync(path.join(ROOT, 'build/art'), { recursive: true });
    fs.writeFileSync(path.join(ROOT, args.out || 'build/art/ref-scale.json'), JSON.stringify(out, null, 2));
    savePNG(path.join(ROOT, 'build/art/ref-scale.png'), board(panels));

    if (process.argv.includes('--json')) { console.log(JSON.stringify(out, null, 2)); return; }
    for (const p of panels) {
        console.log(p.ok
            ? `PASS ${p.id}: 武器 ${p.weapon.px}px(y${p.weapon.top}..${p.weapon.bottom}${p.weapon.cutTop ? ' 顶裁' : ''}${p.weapon.cutBottom ? ' 底裁' : ''}) / 人物 ${p.human.px}px(发顶 y${p.human.top}${p.human.hair ? ` 发团${p.human.hair.px}px` : ''}→y${p.human.bottom}${p.human.cutBottom ? ' 底裁' : ''}) = **${p.visibleRatio}×**`
            : `FAIL ${p.id}: ${p.why || (p.human && p.human.why) || '量不到'}`);
    }
    if (est.ratio !== null) console.log(`估算真实比 ${est.ratio}×（可见人物 ${est.visibleHumanPx}px → 估完整 ${est.fullHumanPx}px；${est.assumption}）`);
    console.log(`我方：模型 ${our.modelBlocks} 格（${our.units} 单位）`);
    for (const [k, v] of Object.entries(our.contexts)) console.log(`  ${k.padEnd(24)} display ${v.displayScale} ⇒ ${v.worldBlocks} 格 = ${v.overPlayer}× 玩家`);
    for (const c of checks) console.log(`${c.ok ? 'PASS' : 'FAIL'}  ${c.id} — ${c.detail}`);
    console.log(`status: ${out.verdict.status}  failed=${out.verdict.failed.join(',')}`);
}

if (require.main === module) main();
module.exports = { isHot, isCoolWhite, weaponOf, humanOf, measurePanel, measureInMemory, estimateTrue, ours, proceduralTop, selfTests, PANELS, PLAYER_H, HAIR_TO_BODY };
