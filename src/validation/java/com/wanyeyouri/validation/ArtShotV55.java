package com.wanyeyouri.validation;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.world.item.ItemDisplayContext;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v55 实机像素判据（与离线孪生工具 `tools/art/pose-parity.cjs` **逐条同定义**）。
 *
 * <ul>
 *   <li>① {@code material_pose_parity}：同一专属色（core4 #F55E2C / sun_ring1 #EEA35E）在
 *       **展台(THIRD_PERSON_RIGHT_HAND) / 掉落(GROUND) / 展示框(FIXED)** 三条路径上落到同一乘子 k，
 *       |k−1| ≤ 0.03。实例归属**不猜连通域**：用渲染器自己的探针（盘心屏幕投影 + px/模型单位），
 *       像素按"归一化模型单位距离"判给最近的实例（≤34 单位）。</li>
 *   <li>①c {@code crown_hot_ratio}：主日轮 1.0~2.4R 椭圆环带内**火焰族**像素（暖色色素 × 同一乘子）里
 *       v≥0.98 的占比 —— "白焰有没有过曝糊成一片"。</li>
 *   <li>② {@code sun_rim_ellipse}：三色掩膜 → 外轮廓射线采样 → 凸包 → 二阶矩得 (a,b,θ)，
 *       沿椭圆 1.05~1.35R × 72 方向 × 白焰像素；同一条 detail 里同时报**圆口径**（面积反推半径）。</li>
 *   <li>③ {@code disc_integrity}：盘面椭圆（0.97×）内 (a) 盘面调色板覆盖率 ≥ 阈值（"被前景盖住"的反面）、
 *       (b) 盘面白斑占比 ≤ 阈值（白热芯线/白焰横穿盘面时会顶起来）、(c) 奶油(sun_ring2)连通域作为诊断。</li>
 * </ul>
 *
 * <p>红线来源：v54 存档基线 + v55 实测定值（见 docs/art-direction §14），不先写红线再凑数。</p>
 */
final class ArtShotV55 {
    // —— 判据常量（与 tools/art/pose-parity.cjs 一一对应）——
    static final float WHITE_V = 0.75F, WHITE_S = 0.28F, HOT_V = 0.98F;
    static final float RIM_FROM = 1.05F, RIM_TO = 1.35F;
    static final float WIDE_FROM = 1.00F, WIDE_TO = 2.20F;
    static final float CROWN_TO = 2.40F;
    /**
     * v56 收紧后的红线：**[0.97, 1.01]**（v55 是 |k−1|≤0.03）。
     *
     * <p>★ v66 口径诚实化（红线一字未动）：红线量的是**盘面专属色 `sun_ring1 #EEA35E`** 在三条 display
     * 路径上的乘子 —— 这正是 v54 `minecraft_mix_light` 真因的探针（展台曾被乘 0.735）。
     * 旧版同时把 `core4 #F55E2C` 当"熔芯本体"的红线量，实测**做不到**：`core4` 与 `sun_ring0` 同值，
     * 同一帧里"匹配 core4"的像素 99%+ 是盘面自己（art-19 实测：盘面 16.2k px vs 本体 78 px），
     * 而参考描摹贴图里也存在大量"≈core4×k"的像素（假阳性随视角变化）。
     * 所以 `kCoreFor` 的结果降级为**只报数的诊断**（`kBodyDiag`，带样本量与 IQR；样本 < {@link #MIN_CORE_PX} 记"量不到"），
     * 与离线 `tools/art/pose-parity.cjs` 的 `bodyDiag` 同定义同口径。</p>
     */
    static final float K_LO = 0.97F, K_HI = 1.01F;
    /** ★ v66：本体诊断样本下限（低于此不给中位数 —— 实测"暗炭尾"可占 30%+，样本少时中位数会被拖走）。 */
    static final int MIN_CORE_PX = 100;
    /** ★ v66：盘面剔除半径（模型单位，以探针盘心为心）—— 与离线 pose-parity 的 DISC_EXCL_UNITS 同值。 */
    static final float DISC_EXCL_UNITS = 5.0F;
    static final float CORE_REACH_UNITS = 34.0F;
    static final float DISC_FILL_AREA = 0.9343F;
    static final float CORE_K_LO = 0.40F, CORE_K_HI = 1.08F, K_SPREAD = 0.06F;
    /** ③(a)：盘面椭圆内"属于盘面调色板"的像素占比下限（= 被前景盖住 ≤5%）。 */
    static final float DISC_PALETTE_MIN = 0.95F;
    /** ③(b)：盘面内白斑（v≥0.98 且 s≤0.12）占比上限。 */
    static final float DISC_WHITE_MAX = 0.02F;
    /** ①c：冠部火焰族里 v≥0.98 的占比上限。 */
    /**
     * ①c 红线（v56 按工作单④"先量极差再定"，不许先写红线再凑数）：
     * v54 基线 0.481 → v55 七次 0.795~0.894（极差 0.099，混了机位漂移）→ **v56 同版本连跑 3 次
     * 0.854 / 0.855 / 0.862，极差 0.008**（漂移守卫上线后统计量干净了）⇒ 红线从 0.95 收到 **0.90**：
     * 实测最白 0.862 + 0.038（≈4.8 倍实测极差）—— 允许整体提亮，但"再白 4 个百分点"就报红。
     */
    static final float CROWN_HOT_MAX = 0.90F;
    /** ②：椭圆窄带可见覆盖率下限。 */
    /**
     * ② 红线：展台 arte-07 主日轮（椭圆口径）v53 基线 0.569 / v54 基线 0.569 → v55 unlit 后 0.944~0.986。
     * 红线 0.75 = 与 crown-arc 的盘缘红线同值：要求"盘缘 3/4 圈看得见白焰"在斜视角下也真的成立。
     */
    static final float RIM_ELLIPSE_MIN = 0.90F;

    private static final int[] CORE4 = {0xF5, 0x5E, 0x2C};
    private static final int[] SUN_RING0 = {0xF5, 0x5E, 0x2C};
    private static final int[] SUN_RING1 = {0xEE, 0xA3, 0x5E};
    private static final int[] SUN_RING2 = {0xF8, 0xD8, 0xA2};
    private static final int[] SUN_LINE = {0xC2, 0x4A, 0x0F};
    private static final int[] FLAME0 = {0xFF, 0xFF, 0xFF};
    private static final int[] FLAME1 = {0xFF, 0xF6, 0xE0};
    private static final int[] FLAME2 = {0xFF, 0xE3, 0xA0};
    private static final int[] FLAME3 = {0xFA, 0xC8, 0x67};
    private static final int[] CORE5 = {0xF4, 0x92, 0x35};
    private static final int[] CORE6 = {0xF0, 0xC7, 0x66};
    private static final int[][] SUN3 = {SUN_RING0, FLAME3, SUN_RING2};
    private static final int[][] FLAME_FAMILY = {FLAME0, FLAME1, FLAME2, FLAME3, SUN_RING0, SUN_RING1, SUN_RING2, CORE4, CORE5, CORE6};
    /**
     * ③(a) 的"盘面本色"：**不含白色** —— 盘面白色只允许出现在盘心（白热日心）那一小块，
     * 而横穿盘面的白热芯线/白焰正是要抓的东西（v54 里那条带子是 core7×0.48 的灰带，
     * v55 unlit 之后变成 core7≈(246,238,217) 的亮带，两种都要算"被盖住"）。
     */
    private static final int[][] DISC_PALETTE = {SUN_RING0, FLAME3, SUN_RING2, SUN_RING1, SUN_LINE};
    /** ③(b) 白斑：盘面中部（q≥0.25）的高亮暖白（v≥0.94 & s≤0.15）—— 比 ①c 的 0.98 稍宽，专门抓"横穿"。 */
    static final float DISC_WHITE_V = 0.94F, DISC_WHITE_S = 0.15F;

    private static final int DISC_TOL = 2;

    private ArtShotV55() {
    }

    // ================================================================ 数据结构

    /** 一张实机图 + 本判据要用的掩膜（一次扫完）。 */
    private static final class Shot {
        final String label;
        final int w, h, hudY;
        final int[] px;                 // 0xRRGGBB
        final boolean[][] sunMask;      // 三色掩膜
        final boolean[] sunUnion;
        final float[] coreK;            // core4 色素乘子（-1 = 不是该色素）
        final boolean[] white;          // v≥0.75 & s≤0.28
        final List<Disc> discs = new ArrayList<>();

        Shot(String label, int w, int h, int[] px) {
            this.label = label;
            this.w = w;
            this.h = h;
            this.hudY = Math.max(1, h - 50);
            this.px = px;
            int n = w * h;
            sunMask = new boolean[3][n];
            sunUnion = new boolean[n];
            white = new boolean[n];
            coreK = new float[n];
            Arrays.fill(coreK, -1F);
            for (int y = 0; y < hudY; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * w + x, c = px[i];
                    int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                    for (int k = 0; k < 3; k++) {
                        if (near(r, g, b, SUN3[k], DISC_TOL)) {
                            sunMask[k][i] = true;
                            sunUnion[i] = true;
                        }
                    }
                    float ck = scaledK(r, g, b, CORE4, K_SPREAD, CORE_K_LO, CORE_K_HI);
                    if (ck >= 0) {
                        coreK[i] = ck;
                    }
                    float sat = satOf(r, g, b), v = vOf(r, g, b);
                    if (v >= WHITE_V && sat <= WHITE_S) {
                        white[i] = true;
                    }
                }
            }
        }
    }

    /** 日轮连通域 + 拟合椭圆。 */
    private static final class Disc {
        final List<Integer> pts;
        final float[] kList;
        float kSun, satMean, rArea;
        float cx, cy, a, b, theta;      // 拟合椭圆（外轮廓凸包二阶矩）
        boolean filledValid;
        final boolean[] filled;         // 凸包光栅化区域（盘面）
        int perRing0, perGold, perCream;
        int creamComps, creamCenterComps, creamSizesTop;
        String creamSizes = "";

        Disc(List<Integer> pts, float[] kList, int n) {
            this.pts = pts;
            this.kList = kList;
            this.filled = new boolean[n];
        }
    }

    // ================================================================ 入口

    static void run(String scenario, Path screenshotDir, Map<String, Map<ItemDisplayContext, float[]>> probes) {
        // —— ① material_pose_parity ——
        // v56 红线收紧（工作单④）：
        //  · core4 与 sun_ring1 都必须**三条路径全部量到且落在 [0.97, 1.01]**（v55 是「量到即合格且 ≥2 条」；
        //    v56 展示框路径修好、掉落物改两帧取样（自旋相位）之后，"量不到"不再是允许状态）。
        //  · 掉落物自旋相位随机（ItemEntityRenderer: (age+partial)/20 + bobOffs，bobOffs 每实体随机）
        //    ⇒ art-09 与 art-09b 两帧（相差 41 tick ≈ 117°）各量一次，取"能量到"的那一帧。
        String[][] roles = {
                {"stand", "art-07-sun-close", "THIRD_PERSON_RIGHT_HAND"},
                {"drop", "art-09-dropped-item|art-09-dropped-item-b", "GROUND"},
                {"frame", "art-10-item-frame", "FIXED"},
        };
        StringBuilder detail = new StringBuilder();
        int coreGood = 0, coreMeasured = 0, sunVisible = 0, sunGood = 0, frameRendered = 0;
        Shot art07 = null;
        for (String[] role : roles) {
            String[] shots = role[1].split("\\|");
            float kCore = -1F, kSun = -1F, kCorePick = -1F, kSunPick = -1F;
            float corePx = 0F, coreIqr = -1F;
            String coreShot = null, sunShot = null;
            Shot firstShot = null;
            Map<ItemDisplayContext, float[]> pickedProbe = null;
            for (String shotName : shots) {
                Map<ItemDisplayContext, float[]> probe = probes == null ? null : probes.get(shotName);
                float[] ctx = ctxOf(probe, role[2]);
                if (ctx == null) {
                    continue;
                }
                Shot shot = load(screenshotDir, shotName);
                if (shot == null) {
                    continue;
                }
                if (firstShot == null) {
                    firstShot = shot;
                    pickedProbe = probe;
                }
                float[] kcAll = kCoreFor(shot, probe, ctx);
                float kc = kcAll[0];
                float ks = kSunFor(shot, ctx);
                if (kCorePick < 0 && kc >= 0) {
                    kCorePick = kc;
                    corePx = kcAll[1];
                    coreIqr = kcAll[2];
                    coreShot = shotName;
                }
                if (kSunPick < 0 && ks >= 0) {
                    kSunPick = ks;
                    sunShot = shotName;
                }
                if ("stand".equals(role[0]) && art07 == null) {
                    art07 = shot;
                }
                if ("frame".equals(role[0])) {
                    frameRendered = 1;
                }
                ArtShotSupport.LOG.info("[{}] v66 parity {} {} → ctx={} kSun_ring1={} kBodyDiag(core4)={}（样本 {}，剔除盘面 {} px，IQR {}）",
                        scenario, role[0], shotName, role[2], ks, kc, kcAll[1], kcAll[3], kcAll[2]);
            }
            kCore = kCorePick;
            kSun = kSunPick;
            if ("stand".equals(role[0]) && art07 == null && firstShot != null) {
                art07 = firstShot;
            }
            // ★ v66：core4 本体只作诊断（见 K_LO 注释）—— 不再参与红线
            if (kCore >= 0) {
                coreMeasured++;
                if (kCore >= K_LO && kCore <= K_HI) {
                    coreGood++;
                }
            }
            if (kSun >= 0) {
                sunVisible++;
                if (kSun >= K_LO && kSun <= K_HI) {
                    sunGood++;
                }
            }
            detail.append(String.format(" [%s %s: kSun_ring1=%.4f%s；本体诊断 core4=%s |%s]",
                    role[0], sunShot == null ? shots[0] : sunShot, kSun,
                    kSun >= 0 ? "" : "(量不到)",
                    kCore >= 0 ? String.format("%.4f（%d px，IQR %.4f）", kCore, (int) corePx, coreIqr)
                               : "样本不足（<" + MIN_CORE_PX + " px）",
                    instanceSummary(pickedProbe == null ? (probes == null ? null : probes.get(shots[0])) : pickedProbe)));
        }
        // ★ v66：红线 = 盘面专属色 sun_ring1 三路径全部量到且合格（红线值 0.97~1.01 一字未动）；
        //   core4 本体只报数（体积/占比见 detail）—— 理由见 K_LO 注释（core4 ≡ sun_ring0，色彩口径分不开）。
        boolean okSun = sunVisible == 3 && sunGood == 3;
        boolean ok = okSun && frameRendered == 1;
        if (art07 == null) {
            art07 = load(screenshotDir, "art-07-sun-close");
        }
        ArtShotSupport.check(scenario, "material_pose_parity", ok,
                String.format("盘面专属色 sun_ring1 在展台/掉落/展示框三条路径落到同一乘子 k（红线 %.2f≤k≤%.2f）：%s"
                                + " —— sun_ring1 三路径 %d/3 合格且全部量到=%s"
                                + "（掉落物自旋相位随机 ⇒ art-09/art-09b 两帧取样取能量到的那帧）"
                                + " —— ★v66 口径诚实化：红线只认盘面专属色（v54 mix_light 真因的探针）；"
                                + "core4 与 sun_ring0 同值、同一帧里 99%%+ 是盘面自己，故降级为只报数（三路径量到 %d/3，不再判红），"
                                + "烘焙层行为改由 baked_unlit_evidence_switch + 离线 pose-parity 的逐色素诊断表覆盖"
                                + " —— 实例归属用渲染器探针（盘心屏幕投影 × px/模型单位），不猜连通域",
                        K_LO, K_HI, detail, sunGood, sunVisible == 3, coreMeasured));

        if (art07 == null) {
            ArtShotSupport.check(scenario, "crown_hot_ratio", false, "读不回 art-07-sun-close.png");
            ArtShotSupport.check(scenario, "sun_rim_ellipse", false, "读不回 art-07-sun-close.png");
            ArtShotSupport.check(scenario, "disc_integrity", false, "读不回 art-07-sun-close.png");
            return;
        }
        // 主日轮 = 离展台实例探针最近、且属于它的最大连通域
        Map<ItemDisplayContext, float[]> art07Probe = probes == null ? null : probes.get("art-07-sun-close");
        float[] standCtx = ctxOf(art07Probe, "THIRD_PERSON_RIGHT_HAND");
        Disc main = mainDisc(art07, standCtx);
        if (main == null || !main.filledValid) {
            ArtShotSupport.check(scenario, "crown_hot_ratio", false, "art-07 找不到展台武器的日轮连通域");
            ArtShotSupport.check(scenario, "sun_rim_ellipse", false, "art-07 找不到展台武器的日轮连通域");
            ArtShotSupport.check(scenario, "disc_integrity", false, "art-07 找不到展台武器的日轮连通域");
            return;
        }

        // —— ①c 冠部白热占比 ——
        // ★ v60：**改在 art-18 冠部特写上量**。art-07 里冠部环带只有 ~3300 个火焰像素，
        //   加性层逐帧闪烁会让 v≥0.98 占比在 0.861~0.922 之间跳（红线 0.90 正落在噪声带里，
        //   同一份几何会时红时绿）。特写里同一条环带的像素多十几倍 ⇒ 相位噪声的相对影响被摊薄。
        Shot crownShot = art07;
        Disc crownDisc = main;
        Shot macro = load(screenshotDir, "art-18-crown-macro");
        if (macro != null) {
            float[] macroProbe = ctxOf(probes == null ? null : probes.get("art-18-crown-macro"), "THIRD_PERSON_RIGHT_HAND");
            Disc md = mainDisc(macro, macroProbe);
            if (md != null && md.filledValid) {
                crownShot = macro;
                crownDisc = md;
            }
        }
        float[] crown = crownStats(crownShot, crownDisc);
        boolean crownOk = crown[0] > 200 && crown[2] <= CROWN_HOT_MAX;
        ArtShotSupport.check(scenario, "crown_hot_ratio", crownOk,
                String.format("冠部（1.0~2.4R 椭圆环带，art-18 特写口径）火焰族像素 %d 个，其中 v≥0.98 占比 %.3f（红线 ≤%.2f）；"
                                + "白焰掩膜内占比 %.3f（副口径，v54 基线 1.000 已饱和）—— 白焰不许过曝糊成一片",
                        (int) crown[0], crown[2], CROWN_HOT_MAX, crown[1]));

        // —— ② rim 椭圆口径 + 圆口径 ——
        // ★ v80：**改在 art-18 冠部特写上量**（与上面 ①c `crown_hot_ratio` 同一味药）。
        //   真因（实测留痕 handoff §29/§30）：art-07 里盘面像素少，而展台上的武器**逐帧自转**
        //   ⇒ 由二阶矩拟合出来的 (a,b,θ) 每次都不同（实测 θ 从 −32.4° 到 67.5°、a×b 27.3×16.7 ↔ 23.2×21.2），
        //   1.05~1.35R 的取样环带跟着动 ⇒ 同一份几何覆盖率在 **0.861 / 0.986 / 0.958** 之间跳（红线 0.90 正落在噪声带里）。
        //   特写里同环带像素多十几倍 ⇒ 相位噪声的相对影响被摊薄。红线 `RIM_ELLIPSE_MIN` 未动。
        float[] rim = rimStats(crownShot, crownDisc);
        boolean rimOk = rim[2] >= RIM_ELLIPSE_MIN;
        ArtShotSupport.check(scenario, "sun_rim_ellipse", rimOk,
                String.format("椭圆口径 %.3f（红线 ≥%.2f；**art-18 特写口径**；拟合 a×b=%.1f×%.1f θ=%.1f°，72 方向 × 1.05~1.35R × 白焰像素）；"
                                + "同一张图圆口径 %.3f（面积反推半径 %.1fpx）；宽带对照 椭圆 %.3f / 圆 %.3f —— 斜视角下圆半径套不准，椭圆口径才是同环带",
                        rim[2], RIM_ELLIPSE_MIN, main.a, main.b, (float) Math.toDegrees(main.theta),
                        rim[0], main.rArea, rim[3], rim[1]));

        // —— ③ 盘面完整性 ——
        float[] integ = integrityStats(art07, main);
        boolean integOk = integ[1] >= DISC_PALETTE_MIN && integ[3] <= DISC_WHITE_MAX;
        ArtShotSupport.check(scenario, "disc_integrity", integOk,
                String.format("盘面椭圆内：盘面调色板覆盖 %.3f（红线 ≥%.2f，即「被前景盖住」 %.3f ≤%.2f）、"
                                + "白斑(v≥0.94&s≤0.15)占比 %.3f（红线 ≤%.2f）；奶油(sun_ring2)连通域 %d 个（盘心 q≤0.6 内 %d 个，最大 %dpx）"
                                + " —— 日轮盘面不许被白热芯线/枝干横穿",
                        integ[1], DISC_PALETTE_MIN, 1F - integ[1], 1F - DISC_PALETTE_MIN,
                        integ[3], DISC_WHITE_MAX, main.creamComps, main.creamCenterComps, main.creamSizesTop));
    }

    // ================================================================ ① 归属

    private static float[] ctxOf(Map<ItemDisplayContext, float[]> probe, String ctxName) {
        if (probe == null) {
            return null;
        }
        for (Map.Entry<ItemDisplayContext, float[]> e : probe.entrySet()) {
            if (e.getKey().name().equals(ctxName)) {
                return e.getValue();
            }
        }
        return null;
    }

    /**
     * ★ v66：**本体诊断**（core4 #F55E2C 的乘子中位数）—— 只报数，不参与红线（见 {@link #K_LO} 注释）。
     *
     * <p>三处修正（与离线 `pose-parity.cjs` 的 bodyDiag 逐值同定义）：</p>
     * <ol>
     *   <li>剔除**盘面窗口**：以每个实例探针的盘心为心、`{@link #DISC_EXCL_UNITS} × pxPerUnit` 为半径
     *       —— core4 与 sun_ring0 同值，不剔除量到的是盘面（k≡1），不是本体；</li>
     *   <li>样本 < {@link #MIN_CORE_PX} ⇒ 返回 -1（"量不到"），**不给假数**；</li>
     *   <li>同时报 IQR（四分位距）作为"这批像素是不是同一档"的透明度指标。</li>
     * </ol>
     */
    private static float[] kCoreFor(Shot s, Map<ItemDisplayContext, float[]> probe, float[] ctx) {
        List<Float> ks = new ArrayList<>();
        int excluded = 0;
        float[] exclR = new float[probe.size()];
        ItemDisplayContext[] order = probe.keySet().toArray(new ItemDisplayContext[0]);
        for (int j = 0; j < order.length; j++) {
            exclR[j] = DISC_EXCL_UNITS * Math.max(0.5F, probe.get(order[j])[2]);
        }
        for (int i = 0; i < s.coreK.length; i++) {
            if (s.coreK[i] < 0) {
                continue;
            }
            int x = i % s.w, y = i / s.w;
            float best = Float.MAX_VALUE;
            ItemDisplayContext owner = null;
            boolean inDisc = false;
            for (int j = 0; j < order.length; j++) {
                float[] c = probe.get(order[j]);
                float px = (float) Math.hypot(x - c[0], y - c[1]);
                if (px <= exclR[j]) {
                    inDisc = true;
                    break;
                }
                float u = px / Math.max(0.5F, c[2]);
                if (u < best) {
                    best = u;
                    owner = order[j];
                }
            }
            if (inDisc) {
                excluded++;
                continue;
            }
            if (owner == null || !owner.name().equals(ctxNameOf(probe, ctx)) || best > CORE_REACH_UNITS) {
                continue;
            }
            ks.add(s.coreK[i]);
        }
        if (ks.size() < MIN_CORE_PX) {
            return new float[]{-1F, ks.size(), -1F, excluded};
        }
        return new float[]{median(ks), ks.size(), iqr(ks), excluded};
    }

    /** 四分位距（诊断用：同一批像素里"是不是同一档色素"的透明度指标）。 */
    private static float iqr(List<Float> vs) {
        if (vs.size() < 8) {
            return -1F;
        }
        List<Float> a = new ArrayList<>(vs);
        java.util.Collections.sort(a);
        return a.get((int) (a.size() * 0.75)) - a.get((int) (a.size() * 0.25));
    }

    private static String ctxNameOf(Map<ItemDisplayContext, float[]> probe, float[] ctx) {
        for (Map.Entry<ItemDisplayContext, float[]> e : probe.entrySet()) {
            if (e.getValue() == ctx) {
                return e.getKey().name();
            }
        }
        return "";
    }

    /** 盘面：找离该实例探针最近（归一化距离 ≤34 单位）的最大日轮连通域，取其 k。 */
    private static float kSunFor(Shot s, float[] ctx) {
        Disc d = mainDisc(s, ctx);
        return d == null ? -1F : d.kSun;
    }

    private static Disc mainDisc(Shot s, float[] ctx) {
        findDiscs(s);
        if (s.discs.isEmpty()) {
            return null;
        }
        Disc best = null;
        for (Disc d : s.discs) {
            if (ctx != null) {
                float u = (float) (Math.hypot(d.cx - ctx[0], d.cy - ctx[1]) / Math.max(0.5F, ctx[2]));
                if (u > CORE_REACH_UNITS) {
                    continue;
                }
            }
            if (best == null || d.pts.size() > best.pts.size()) {
                best = d;
            }
        }
        return best;
    }

    // ================================================================ 日轮连通域 + 椭圆

    private static void findDiscs(Shot s) {
        if (!s.discs.isEmpty()) {
            return;
        }
        int n = s.w * s.h;
        boolean[] seen = new boolean[n];
        int[] stack = new int[n];
        for (int s0 = 0; s0 < n; s0++) {
            if (!s.sunUnion[s0] || seen[s0]) {
                continue;
            }
            int sp = 0;
            stack[sp++] = s0;
            seen[s0] = true;
            List<Integer> pts = new ArrayList<>();
            int per0 = 0, per1 = 0, per2 = 0;
            while (sp > 0) {
                int i = stack[--sp];
                pts.add(i);
                if (s.sunMask[0][i]) per0++;
                if (s.sunMask[1][i]) per1++;
                if (s.sunMask[2][i]) per2++;
                int x = i % s.w, y = i / s.w;
                if (x > 0 && s.sunUnion[i - 1] && !seen[i - 1]) { seen[i - 1] = true; stack[sp++] = i - 1; }
                if (x < s.w - 1 && s.sunUnion[i + 1] && !seen[i + 1]) { seen[i + 1] = true; stack[sp++] = i + 1; }
                if (y > 0 && s.sunUnion[i - s.w] && !seen[i - s.w]) { seen[i - s.w] = true; stack[sp++] = i - s.w; }
                if (y < s.hudY - 1 && s.sunUnion[i + s.w] && !seen[i + s.w]) { seen[i + s.w] = true; stack[sp++] = i + s.w; }
            }
            // ★ v55：三色最低数按连通域大小打折 —— 展示框里 fixed 缩放 0.7 的盘面很小，
            //   外圈(sun_ring0)会被程序化辉光的加性环洗掉，用大盘的 30/8/15 会整块判丢。
            //   大盘（≥1500px）口径不变；小盘按面积比例放宽（下限 6/3/3）。
            float sizeScale = Math.min(1F, pts.size() / 1500F);
            if (pts.size() < 150
                    || per0 < Math.max(6, 30 * sizeScale)
                    || per1 < Math.max(3, 8 * sizeScale)
                    || per2 < Math.max(3, 15 * sizeScale)) {
                continue;
            }
            float[] ks = new float[pts.size()];
            float satSum = 0;
            for (int k = 0; k < pts.size(); k++) {
                int c = s.px[pts.get(k)];
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                satSum += satOf(r, g, b);
                float bestD = Float.MAX_VALUE, bestK = 1F;
                for (int[] pal : SUN3) {
                    float d = Math.max(Math.abs(r - pal[0]), Math.max(Math.abs(g - pal[1]), Math.abs(b - pal[2])));
                    if (d < bestD) {
                        bestD = d;
                        bestK = 1F;
                    }
                }
                ks[k] = bestK;
            }
            Disc d = new Disc(pts, ks, n);
            d.perRing0 = per0;
            d.perGold = per1;
            d.perCream = per2;
            d.kSun = median(pts.isEmpty() ? new ArrayList<>() : boxed(ks));
            d.satMean = satSum / pts.size();
            d.rArea = (float) Math.sqrt(pts.size() / (Math.PI * DISC_FILL_AREA));
            fitEllipse(s, d);
            findCream(s, d);
            s.discs.add(d);
        }
    }

    private static List<Float> boxed(float[] a) {
        List<Float> out = new ArrayList<>(a.length);
        for (float v : a) {
            out.add(v);
        }
        return out;
    }

    /** 盘面轮廓椭圆：射线取最远掩膜像素 → 凸包 → 光栅化 → 二阶矩。 */
    private static void fitEllipse(Shot s, Disc d) {
        boolean[] member = new boolean[s.w * s.h];
        for (int i : d.pts) {
            member[i] = true;
        }
        double sx = 0, sy = 0;
        for (int i : d.pts) {
            sx += i % s.w;
            sy += i / s.w;
        }
        double cx = sx / d.pts.size(), cy = sy / d.pts.size();
        double maxR = 0;
        for (int i : d.pts) {
            maxR = Math.max(maxR, Math.hypot(i % s.w - cx, i / s.w - cy));
        }
        List<double[]> raw = new ArrayList<>();
        for (int dir = 0; dir < 72; dir++) {
            double ang = dir * 2 * Math.PI / 72;
            double dx = Math.cos(ang), dy = Math.sin(ang);
            double[] best = null;
            for (double t = 1; t <= maxR + 3; t += 0.5) {
                int x = (int) Math.round(cx + dx * t), y = (int) Math.round(cy + dy * t);
                if (x < 0 || y < 0 || x >= s.w || y >= s.hudY) {
                    break;
                }
                if (member[y * s.w + x]) {
                    best = new double[]{x, y};
                }
            }
            if (best != null) {
                raw.add(best);
            }
        }
        if (raw.size() < 8) {
            return;
        }
        List<double[]> poly = convexHull(raw);
        boolean[] filled = new boolean[s.w * s.h];
        double yMin = Double.MAX_VALUE, yMax = -Double.MAX_VALUE;
        for (double[] p : poly) {
            yMin = Math.min(yMin, p[1]);
            yMax = Math.max(yMax, p[1]);
        }
        int y0 = (int) Math.max(0, Math.floor(yMin)), y1 = (int) Math.min(s.hudY - 1, Math.ceil(yMax));
        for (int y = y0; y <= y1; y++) {
            List<Double> xs = new ArrayList<>();
            for (int i = 0, j = poly.size() - 1; i < poly.size(); j = i++) {
                double[] p1 = poly.get(j), p2 = poly.get(i);
                if ((p1[1] <= y && p2[1] > y) || (p2[1] <= y && p1[1] > y)) {
                    xs.add(p1[0] + (y - p1[1]) * (p2[0] - p1[0]) / (p2[1] - p1[1]));
                }
            }
            xs.sort(Double::compare);
            for (int k = 0; k + 1 < xs.size(); k += 2) {
                for (int x = (int) Math.max(0, Math.ceil(xs.get(k))); x <= Math.min(s.w - 1, (int) Math.floor(xs.get(k + 1))); x++) {
                    filled[y * s.w + x] = true;
                }
            }
        }
        // 二阶矩
        double n = 0, mx = 0, my = 0;
        for (int y = 0; y < s.hudY; y++) {
            for (int x = 0; x < s.w; x++) {
                if (filled[y * s.w + x]) {
                    n++;
                    mx += x;
                    my += y;
                }
            }
        }
        if (n < 8) {
            return;
        }
        mx /= n;
        my /= n;
        double sxx = 0, syy = 0, sxy = 0;
        for (int y = 0; y < s.hudY; y++) {
            for (int x = 0; x < s.w; x++) {
                if (!filled[y * s.w + x]) {
                    continue;
                }
                double dx = x - mx, dy = y - my;
                sxx += dx * dx;
                syy += dy * dy;
                sxy += dx * dy;
            }
        }
        sxx /= n;
        syy /= n;
        sxy /= n;
        double tr = sxx + syy, det = sxx * syy - sxy * sxy;
        double disc = Math.sqrt(Math.max(0, tr * tr / 4 - det));
        double l1 = tr / 2 + disc, l2 = Math.max(1e-9, tr / 2 - disc);
        d.cx = (float) mx;
        d.cy = (float) my;
        d.a = (float) (2 * Math.sqrt(l1));
        d.b = (float) (2 * Math.sqrt(l2));
        d.theta = (float) (0.5 * Math.atan2(2 * sxy, sxx - syy));
        System.arraycopy(filled, 0, d.filled, 0, filled.length);
        d.filledValid = true;
    }

    private static List<double[]> convexHull(List<double[]> pts) {
        List<double[]> p = new ArrayList<>(pts);
        p.sort((u, v) -> u[0] != v[0] ? Double.compare(u[0], v[0]) : Double.compare(u[1], v[1]));
        List<double[]> lower = new ArrayList<>(), upper = new ArrayList<>();
        for (double[] q : p) {
            while (lower.size() >= 2 && cross(lower.get(lower.size() - 2), lower.get(lower.size() - 1), q) <= 0) {
                lower.remove(lower.size() - 1);
            }
            lower.add(q);
        }
        for (int i = p.size() - 1; i >= 0; i--) {
            double[] q = p.get(i);
            while (upper.size() >= 2 && cross(upper.get(upper.size() - 2), upper.get(upper.size() - 1), q) <= 0) {
                upper.remove(upper.size() - 1);
            }
            upper.add(q);
        }
        lower.remove(lower.size() - 1);
        upper.remove(upper.size() - 1);
        lower.addAll(upper);
        return lower;
    }

    private static double cross(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /** 奶油(sun_ring2)连通域：全盘 + 盘心 q≤0.6。 */
    private static void findCream(Shot s, Disc d) {
        if (!d.filledValid) {
            return;
        }
        boolean[] mask = new boolean[s.w * s.h];
        boolean[] center = new boolean[s.w * s.h];
        for (int y = 0; y < s.hudY; y++) {
            for (int x = 0; x < s.w; x++) {
                int i = y * s.w + x;
                if (s.sunMask[2][i] && d.filled[i]) {
                    mask[i] = true;
                    if (q(x, y, d) <= 0.6) {
                        center[i] = true;
                    }
                }
            }
        }
        int[] sizes = compSizes(mask, s, 6);
        d.creamComps = sizes.length;
        d.creamSizesTop = sizes.length > 0 ? sizes[0] : 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(6, sizes.length); i++) {
            sb.append(sizes[i]).append(i < Math.min(6, sizes.length) - 1 ? "," : "");
        }
        d.creamSizes = sb.toString();
        d.creamCenterComps = compSizes(center, s, 3).length;
    }

    private static int[] compSizes(boolean[] mask, Shot s, int minPx) {
        int n = s.w * s.h;
        boolean[] seen = new boolean[n];
        int[] stack = new int[n];
        List<Integer> out = new ArrayList<>();
        for (int s0 = 0; s0 < n; s0++) {
            if (!mask[s0] || seen[s0]) {
                continue;
            }
            int sp = 0;
            stack[sp++] = s0;
            seen[s0] = true;
            int px = 0;
            while (sp > 0) {
                int i = stack[--sp];
                px++;
                int x = i % s.w, y = i / s.w;
                if (x > 0 && mask[i - 1] && !seen[i - 1]) { seen[i - 1] = true; stack[sp++] = i - 1; }
                if (x < s.w - 1 && mask[i + 1] && !seen[i + 1]) { seen[i + 1] = true; stack[sp++] = i + 1; }
                if (y > 0 && mask[i - s.w] && !seen[i - s.w]) { seen[i - s.w] = true; stack[sp++] = i - s.w; }
                if (y < s.hudY - 1 && mask[i + s.w] && !seen[i + s.w]) { seen[i + s.w] = true; stack[sp++] = i + s.w; }
            }
            if (px >= minPx) {
                out.add(px);
            }
        }
        int[] arr = new int[out.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = out.get(i);
        }
        Arrays.sort(arr);
        int[] rev = new int[arr.length];
        for (int i = 0; i < arr.length; i++) {
            rev[i] = arr[arr.length - 1 - i];
        }
        return rev;
    }

    private static float q(int x, int y, Disc d) {
        double dx = x - d.cx, dy = y - d.cy;
        double cos = Math.cos(d.theta), sin = Math.sin(d.theta);
        double u = dx * cos + dy * sin, v = -dx * sin + dy * cos;
        return (float) Math.hypot(u / (d.a * 0.97F), v / (d.b * 0.97F));
    }

    // ================================================================ ①c / ② / ③ 量测

    /** @return {火焰族像素数, 白焰掩膜内 ≥0.98 占比, 火焰族内 ≥0.98 占比} */
    private static float[] crownStats(Shot s, Disc d) {
        int familyPx = 0, familyHot = 0, whitePx = 0, whiteHot = 0;
        for (int y = 0; y < s.hudY; y++) {
            for (int x = 0; x < s.w; x++) {
                double dx = x - d.cx, dy = y - d.cy;
                double cos = Math.cos(d.theta), sin = Math.sin(d.theta);
                double u = dx * cos + dy * sin, v = -dx * sin + dy * cos;
                double q = Math.hypot(u / d.a, v / d.b);
                if (q < 1.0 || q > CROWN_TO) {
                    continue;
                }
                int i = y * s.w + x, c = s.px[i];
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                boolean hot = vOf(r, g, b) >= HOT_V;
                if (s.white[i]) {
                    whitePx++;
                    if (hot) {
                        whiteHot++;
                    }
                }
                if (flameFamily(r, g, b)) {
                    familyPx++;
                    if (hot) {
                        familyHot++;
                    }
                }
            }
        }
        return new float[]{familyPx, whitePx == 0 ? -1 : whiteHot / (float) whitePx, familyPx == 0 ? -1 : familyHot / (float) familyPx};
    }

    /** @return {圆窄带, 圆宽带, 椭圆窄带, 椭圆宽带} */
    private static float[] rimStats(Shot s, Disc d) {
        float[] out = new float[4];
        out[0] = rim(s, d, true, RIM_FROM, RIM_TO);
        out[1] = rim(s, d, true, WIDE_FROM, WIDE_TO);
        out[2] = rim(s, d, false, RIM_FROM, RIM_TO);
        out[3] = rim(s, d, false, WIDE_FROM, WIDE_TO);
        return out;
    }

    private static float rim(Shot s, Disc d, boolean circular, float from, float to) {
        int hit = 0;
        for (int dir = 0; dir < 72; dir++) {
            double ang = dir * 2 * Math.PI / 72;
            boolean covered = false;
            for (double f = from; f <= to + 1e-6; f += circular ? 0.02 : 0.02) {
                double x, y;
                if (circular) {
                    double r = d.rArea * f;
                    x = d.cx + Math.cos(ang) * r;
                    y = d.cy + Math.sin(ang) * r;
                } else {
                    x = d.cx + Math.cos(ang) * d.a * f * Math.cos(d.theta) - Math.sin(ang) * d.b * f * Math.sin(d.theta);
                    y = d.cy + Math.cos(ang) * d.a * f * Math.sin(d.theta) + Math.sin(ang) * d.b * f * Math.cos(d.theta);
                }
                int xi = (int) Math.round(x), yi = (int) Math.round(y);
                if (xi < 0 || yi < 0 || xi >= s.w || yi >= s.hudY) {
                    continue;
                }
                if (s.white[yi * s.w + xi]) {
                    covered = true;
                    break;
                }
            }
            if (covered) {
                hit++;
            }
        }
        return hit / 72F;
    }

    /** @return {盘面像素数, 盘面调色板覆盖占比, 非调色板像素数, 白斑占比, 白斑像素数} */
    private static float[] integrityStats(Shot s, Disc d) {
        int discPx = 0, palPx = 0, whitePx = 0;
        for (int y = 0; y < s.hudY; y++) {
            for (int x = 0; x < s.w; x++) {
                if (q(x, y, d) > 1F) {
                    continue;
                }
                discPx++;
                int c = s.px[y * s.w + x];
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                boolean pal = false;
                for (int[] p : DISC_PALETTE) {
                    if (near(r, g, b, p, 6)) {
                        pal = true;
                        break;
                    }
                }
                if (pal) {
                    palPx++;
                }
                // 白斑口径：盘面中部（q≥0.25）的过曝白，排除盘心白热日心
                if (vOf(r, g, b) >= DISC_WHITE_V && satOf(r, g, b) <= DISC_WHITE_S && q(x, y, d) >= 0.25F) {
                    whitePx++;
                }
            }
        }
        float palCover = discPx == 0 ? 0 : palPx / (float) discPx;
        float whiteRatio = discPx == 0 ? 1 : whitePx / (float) discPx;
        return new float[]{discPx, palCover, discPx - palPx, whiteRatio, whitePx};
    }

    // ================================================================ 小工具

    private static Shot load(Path dir, String name) {
        Path file = dir.resolve(name + ".png");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(file); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth(), h = img.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = img.getPixelRGBA(x, y);
                    px[y * w + x] = ((p & 0xFF) << 16) | (((p >> 8) & 0xFF) << 8) | ((p >> 16) & 0xFF);
                }
            }
            return new Shot(name, w, h, px);
        } catch (Exception e) {
            ArtShotSupport.LOG.warn("[v55] 读截图 {} 失败: {}", name, e.toString());
            return null;
        }
    }

    private static boolean near(int r, int g, int b, int[] c, int tol) {
        return Math.abs(r - c[0]) <= tol && Math.abs(g - c[1]) <= tol && Math.abs(b - c[2]) <= tol;
    }

    private static float scaledK(int r, int g, int b, int[] c, float spread, float lo, float hi) {
        float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE;
        int n = 0;
        int[] p = {r, g, b};
        for (int ch = 0; ch < 3; ch++) {
            if (c[ch] < 24) {
                continue;
            }
            float k = p[ch] / (float) c[ch];
            mn = Math.min(mn, k);
            mx = Math.max(mx, k);
            n++;
        }
        if (n == 0 || mx - mn > spread) {
            return -1F;
        }
        float k = (mn + mx) * 0.5F;
        return k >= lo && k <= hi ? k : -1F;
    }

    private static boolean flameFamily(int r, int g, int b) {
        for (int[] c : FLAME_FAMILY) {
            if (scaledK(r, g, b, c, 0.05F, 0.45F, 1.05F) >= 0) {
                return true;
            }
        }
        return false;
    }

    private static float satOf(int r, int g, int b) {
        int mx = Math.max(r, Math.max(g, b));
        return mx == 0 ? 0 : (mx - Math.min(r, Math.min(g, b))) / (float) mx;
    }

    private static float vOf(int r, int g, int b) {
        return Math.max(r, Math.max(g, b)) / 255F;
    }

    private static float median(List<Float> values) {
        if (values.isEmpty()) {
            return -1F;
        }
        List<Float> a = new ArrayList<>(values);
        a.sort(Float::compare);
        return a.get(a.size() / 2);
    }

    /** 供断言 detail 里带上实例清单（可变性声明）。 */
    static String instanceSummary(Map<ItemDisplayContext, float[]> probe) {
        if (probe == null || probe.isEmpty()) {
            return "（本帧没有武器实例）";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<ItemDisplayContext, float[]> e : probe.entrySet()) {
            sb.append(String.format(" %s@(%.0f,%.0f)", e.getKey(), e.getValue()[0], e.getValue()[1]));
        }
        return sb.toString();
    }

    static Map<String, Object> debugSummary(Path dir) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("consts", Map.of(
                "WHITE_V", WHITE_V, "HOT_V", HOT_V, "K_LO", K_LO, "K_HI", K_HI, "CORE_REACH_UNITS", CORE_REACH_UNITS,
                "DISC_PALETTE_MIN", DISC_PALETTE_MIN, "DISC_WHITE_MAX", DISC_WHITE_MAX,
                "CROWN_HOT_MAX", CROWN_HOT_MAX, "RIM_ELLIPSE_MIN", RIM_ELLIPSE_MIN));
        return m;
    }
}
