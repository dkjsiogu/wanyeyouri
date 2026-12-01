package com.wanyeyouri.validation;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.world.item.ItemDisplayContext;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v56 新增实机判据（与工具链同定义；工作单①③⑤②）。
 *
 * <ul>
 *   <li>① {@code item_frame_shows_blade}：art-10 里 FIXED 实例的盘心探针 3R 以内必须能找到
 *       ≥150px 的日轮三色连通域，**或** ≥120px 的 core4 像素 —— "展示框里真的看得见武器"的像素判据。
 *       （v55 红线只到"框里装着武器 / 渲染器被调用"，而框里一个武器像素都没有 ⇒ 断言过、图是错的。）</li>
 *   <li>⑤ {@code gui_icon_slot_pixel}：art-15 快捷栏 0 号位（矩形取自实机 GUI 槽位真值，不猜布局）里
 *       必须出现武器特征的像素簇（暖色 + 暗墨 + 白），且亮度/暗占比与离线 {@code icon_brightness} 同量级。</li>
 *   <li>② {@code shot_pose_stable}：三个 pin 住的机位（art-07 展台盘心 / art-09 GROUND / art-10 FIXED）
 *       的探针投影必须与记录基线相差 ≤8px、pxPerUnit 相差 ≤5%（基线 JSON 随证据包走）。
 *       GROUND 的盘心投影会随掉落物自旋相位绕轴移动（已声明为随机量），所以它的位置守卫钉在
 *       **掉落物实体锚点**（自旋轴，相无关）上，盘心投影只作诊断报出。</li>
 * </ul>
 */
final class ArtShotV56 {
    /** 判据①：搜索半径 = 3R（R = 日轮半径的屏幕像素）。 */
    static final float FRAME_SEARCH_R = 3.0F;
    static final int FRAME_SUN_MIN_PX = 150;
    static final int FRAME_CORE_MIN_PX = 120;
    /** 判据②：位置/比例尺容差。 */
    static final float POSE_TOL_PX = 8.0F;
    static final float POSE_TOL_SCALE = 0.05F;
    /** ② tp 跟随容差（格 / 度）。 */
    static final float POSE_TP_TOL_BLOCKS = 0.12F, POSE_TP_TOL_DEG = 1.5F;
    /** 判据⑤：与离线 icon_brightness 的一致带（离线口径 lum=134.1 / dark=21.1%，见 color-probe.cjs）。 */
    static final float ICON_LUM_LO = 105F, ICON_LUM_HI = 190F;
    static final float ICON_DARK_LO = 8F, ICON_DARK_HI = 40F;
    static final int ICON_MIN_PX = 120, ICON_MIN_WARM = 60, ICON_MIN_WHITE = 12;

    private static final int[] CORE4 = {0xF5, 0x5E, 0x2C};
    private static final int[][] SUN3 = {{0xF5, 0x5E, 0x2C}, {0xFA, 0xC8, 0x67}, {0xF8, 0xD8, 0xA2}};
    private static final int SUN_TOL = 4;

    private ArtShotV56() {
    }

    static void run(String scenario, Path screenshotDir,
                    Map<String, Map<ItemDisplayContext, float[]>> probes,
                    Map<String, Map<String, Object>> diag,
                    Path baselinePath, Path projectDir) {
        checkItemFrameShowsBlade(scenario, screenshotDir, probes);
        checkShotPoseFollowsTp(scenario, diag);
        checkShotPoseStable(scenario, probes, diag, baselinePath);
        checkGuiIconPixel(scenario, screenshotDir, diag, projectDir);
    }

    // ================================================================ ① 展示框里看得见武器

    private static void checkItemFrameShowsBlade(String scenario, Path screenshotDir,
                                                 Map<String, Map<ItemDisplayContext, float[]>> probes) {
        int[] px = loadRgb(screenshotDir.resolve("art-10-item-frame.png"));
        if (px == null) {
            ArtShotSupport.check(scenario, "item_frame_shows_blade", false, "读不回 art-10-item-frame.png");
            return;
        }
        int w = IMG_W, h = IMG_H;
        Map<ItemDisplayContext, float[]> probe = probes.get("art-10-item-frame");
        float[] fixed = probe == null ? null : probe.get(ItemDisplayContext.FIXED);
        if (fixed == null) {
            ArtShotSupport.check(scenario, "item_frame_shows_blade", false,
                    "art-10 里 FIXED 实例本帧没有被渲染（探针缺失）—— 展示框路径无像素可量");
            return;
        }
        float cx = fixed[0], cy = fixed[1], pxPerUnit = fixed[2];
        float r = 3.20F * pxPerUnit;              // 新日轮 SUN_R = 3.2 模型单位
        float reach = FRAME_SEARCH_R * r;

        // ★ v111：不再找旧 32×32 sun.png 的三纯色。新日轮是 256×256 对数螺旋，
        //   在展示框（display 0.55）里只有 ~17px 半径；改用宽色相：
        //   白热/奶油（bright）+ 橙/金（warm）。旧 core4 纯色计数一并退休。
        int warm = 0, bright = 0;
        int x0 = (int) Math.max(0, cx - reach), x1 = (int) Math.min(w - 1, cx + reach);
        int y0 = (int) Math.max(0, cy - reach), y1 = (int) Math.min(h - 1, cy + reach);
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (Math.hypot(x - cx, y - cy) > reach) {
                    continue;
                }
                int c = px[y * w + x];
                int rr = (c >> 16) & 0xFF, gg = (c >> 8) & 0xFF, bb = c & 0xFF;
                if (rr > 232 && gg > 220 && bb > 185) {
                    bright++;
                }
                if (rr > 150 && rr > gg * 1.12F && satu(rr, gg, bb) > 0.32F) {
                    warm++;
                }
            }
        }
        boolean ok = warm >= 40 && (warm + bright) >= 80;
        ArtShotSupport.check(scenario, "item_frame_shows_blade", ok,
                String.format("art-10 展示框（FIXED@(%.0f,%.0f) scale=%.2fpx/u，R=%.0fpx，搜索 3R=%.0fpx）："
                                + "盘心窗口内白热 %d + 暖色 %d = %d（红线：暖 ≥40 且白+暖 ≥80）"
                                + " —— 展示框里必须真的看得见新日轮/焰冠",
                        cx, cy, pxPerUnit, r, reach, bright, warm, bright + warm));
    }

    /** HSV 饱和度的轻量版（不需要 hue）。 */
    private static float satu(int r, int g, int b) {
        int mx = Math.max(r, Math.max(g, b));
        return mx == 0 ? 0.0F : (mx - Math.min(r, Math.min(g, b))) / (float) mx;
    }

    /**
     * ② 机位跟随 tp 命令：每个机位抓拍时的玩家位置/朝向必须 = 命令值。
     *
     * <p>v55 的教训：art-03 的机体落在 art-10 落脚平台方块里，被挤出 0.63 格且变成游泳姿态，
     * 没有任何断言变红 —— 直到逐张审图才发现构图不对。</p>
     */
    private static void checkShotPoseFollowsTp(String scenario, Map<String, Map<String, Object>> diag) {
        StringBuilder detail = new StringBuilder();
        boolean ok = true;
        int checked = 0;
        for (Map.Entry<String, float[]> e : WanYeArtShot.COMMANDED_POSES.entrySet()) {
            Map<String, Object> d = diag.get(e.getKey());
            if (d == null || !(d.get("playerPos") instanceof List<?> pos) || pos.size() < 3) {
                continue;
            }
            checked++;
            float[] want = e.getValue();
            double dx = ((Number) pos.get(0)).doubleValue() - want[0];
            double dy = ((Number) pos.get(1)).doubleValue() - want[1];
            double dz = ((Number) pos.get(2)).doubleValue() - want[2];
            double dPos = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double dYaw = Math.abs(wrapDeg(((Number) d.getOrDefault("playerYRot", 0F)).doubleValue() - want[3]));
            double dPitch = Math.abs(wrapDeg(((Number) d.getOrDefault("playerXRot", 0F)).doubleValue() - want[4]));
            boolean pinOk = dPos <= POSE_TP_TOL_BLOCKS && dYaw <= POSE_TP_TOL_DEG && dPitch <= POSE_TP_TOL_DEG;
            if (!pinOk) {
                ok = false;
                detail.append(String.format(" [%s Δpos=%.3f格 Δyaw=%.2f° Δpitch=%.2f°]",
                        e.getKey(), dPos, dYaw, dPitch));
            }
        }
        ArtShotSupport.check(scenario, "shot_pose_follows_tp", ok && checked >= 10,
                ok ? String.format("%d 个机位抓拍位姿 = tp 命令值（位置 ≤%.2f 格、朝向 ≤%.1f°）—— "
                                + "悬空/被方块挤出的机位会被这条抓出来（v55 的 art-03 就是这样漏掉的）",
                        checked, POSE_TP_TOL_BLOCKS, POSE_TP_TOL_DEG)
                        : String.format("有 %d 个机位被抓拍时的位姿偏离 tp 命令值：%s", checked, detail));
    }

    private static double wrapDeg(double deg) {
        double d = deg % 360.0;
        if (d > 180) {
            d -= 360;
        }
        if (d < -180) {
            d += 360;
        }
        return d;
    }

    // ================================================================ ② 机位守卫

    private static void checkShotPoseStable(String scenario,
                                            Map<String, Map<ItemDisplayContext, float[]>> probes,
                                            Map<String, Map<String, Object>> diag,
                                            Path baselinePath) {
        // 第三个元素 = 位置守卫用的"锚点实体类型"：GROUND 的盘心会随掉落物自旋绕轴转（随机量），
        // 所以它的位置守卫钉在掉落物**实体**投影（自旋轴）上，盘心投影只作诊断。
        String[][] pins = {
                {"art-07-sun-close", "THIRD_PERSON_RIGHT_HAND", ""},
                {"art-09-dropped-item", "GROUND", "item"},
                {"art-10-item-frame", "FIXED", ""},
        };
        if (baselinePath == null || !Files.isRegularFile(baselinePath)) {
            ArtShotSupport.check(scenario, "shot_pose_stable", false,
                    "基线文件缺失：" + baselinePath + "（先跑一次 tools/art/shot-pose-baseline.cjs 记录基线）");
            return;
        }
        Map<String, Map<String, Double>> base = new LinkedHashMap<>();
        try (var reader = Files.newBufferedReader(baselinePath, java.nio.charset.StandardCharsets.UTF_8)) {
            var root = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            for (var e : root.getAsJsonArray("pins")) {
                var o = e.getAsJsonObject();
                Map<String, Double> v = new LinkedHashMap<>();
                v.put("x", o.get("x").getAsDouble());
                v.put("y", o.get("y").getAsDouble());
                v.put("pxPerUnit", o.get("pxPerUnit").getAsDouble());
                if (o.has("anchorX")) {
                    v.put("anchorX", o.get("anchorX").getAsDouble());
                    v.put("anchorY", o.get("anchorY").getAsDouble());
                }
                if (o.has("anchorPxPerUnit")) {
                    v.put("anchorPxPerUnit", o.get("anchorPxPerUnit").getAsDouble());
                }
                base.put(o.get("shot").getAsString() + "/" + o.get("ctx").getAsString(), v);
            }
        } catch (Exception ex) {
            ArtShotSupport.check(scenario, "shot_pose_stable", false, "基线 JSON 读取失败：" + ex);
            return;
        }

        StringBuilder detail = new StringBuilder();
        boolean ok = true;
        for (String[] pin : pins) {
            String key = pin[0] + "/" + pin[1];
            Map<String, Double> b = base.get(key);
            if (b == null) {
                ok = false;
                detail.append(String.format(" [%s 基线缺失]", key));
                continue;
            }
            Map<ItemDisplayContext, float[]> shot = probes.get(pin[0]);
            float[] live = shot == null ? null : shot.get(ItemDisplayContext.valueOf(pin[1]));
            if (live == null) {
                ok = false;
                detail.append(String.format(" [%s 本帧没渲染（探针缺失）]", key));
                continue;
            }
            double lx = live[0], ly = live[1], lScale = live[2];
            String tag = "盘心";
            if (!pin[2].isEmpty()) {
                float[] anchor = anchorPx(diag.get(pin[0]), pin[2]);
                if (anchor != null) {
                    lx = anchor[0];
                    ly = anchor[1];
                    tag = "锚点";
                }
                Double anchorScale = anchorPxPerUnit(diag.get(pin[0]), pin[2]);
                if (anchorScale != null) {
                    lScale = anchorScale;
                }
            }
            double dx = lx - b.get("x");
            double dy = ly - b.get("y");
            double dPos = Math.hypot(dx, dy);
            double dScale = Math.abs(lScale / b.get("pxPerUnit") - 1.0);
            boolean pinOk = dPos <= POSE_TOL_PX && dScale <= POSE_TOL_SCALE;
            ok &= pinOk;
            detail.append(String.format(" [%s(%s) Δ=(%.1f,%.1f)|%.1fpx ≤%.0f 比例尺%.3f%%≤%.1f%% 盘心@(%.0f,%.0f)%s]",
                    key, tag, dx, dy, dPos, POSE_TOL_PX, dScale * 100, POSE_TOL_SCALE * 100,
                    live[0], live[1], pinOk ? "" : " ✗"));
        }
        ArtShotSupport.check(scenario, "shot_pose_stable", ok,
                "pin 住的机位探针 vs 基线（" + baselinePath.getFileName() + "）：" + detail
                        + " —— 跨 run 漂移守卫（v55 的 art-07 盘心曾从 (582,215) 漂到 (608,243) 而没有任何断言变红）");
    }

    // ================================================================ ⑤ 背包图标像素

    private static void checkGuiIconPixel(String scenario, Path screenshotDir,
                                          Map<String, Map<String, Object>> diag, Path projectDir) {
        int[] px = loadRgb(screenshotDir.resolve("art-15-inventory-icon.png"));
        if (px == null) {
            ArtShotSupport.check(scenario, "gui_icon_slot_pixel", false, "读不回 art-15-inventory-icon.png");
            return;
        }
        Map<String, Object> shot = diag.get("art-15-inventory-icon");
        Object guiObj = shot == null ? null : shot.get("gui");
        if (!(guiObj instanceof Map<?, ?> gui)) {
            ArtShotSupport.check(scenario, "gui_icon_slot_pixel", false, "art-15 没有 GUI 槽位诊断（没开界面？）");
            return;
        }
        Object hb = gui.get("hotbar0");
        if (!(hb instanceof List<?> list) || list.isEmpty()) {
            ArtShotSupport.check(scenario, "gui_icon_slot_pixel", false, "找不到快捷栏 0 号位槽位矩形");
            return;
        }
        Map<?, ?> slot = (Map<?, ?>) list.get(0);
        List<?> rectList = (List<?>) slot.get("px");
        int rx0 = (int) Math.round(((Number) rectList.get(0)).doubleValue());
        int ry0 = (int) Math.round(((Number) rectList.get(1)).doubleValue());
        int rx1 = (int) Math.round(((Number) rectList.get(2)).doubleValue());
        int ry1 = (int) Math.round(((Number) rectList.get(3)).doubleValue());
        String slotItem = String.valueOf(slot.get("item"));

        // 图判口径：用**物品图标贴图本身**做模板，在槽位矩形 ±8px 内滑窗匹配。
        // 这样"图"和"程序判"(slot.getItem())指的是同一个东西；亮度/暗占比与离线 icon_brightness
        // 读的就是同一张贴图（tools/art/color-probe.cjs 读的也是它）。
        Path texture = projectDir == null ? null
                : projectDir.resolve("src/main/resources/assets/wanyeyouri/textures/item/wan_ye_you_ri.png");
        if (texture == null || !Files.isRegularFile(texture)) {
            ArtShotSupport.check(scenario, "gui_icon_slot_pixel", false, "找不到图标贴图：" + texture);
            return;
        }
        int[] tex = loadRgbAny(texture);
        int tw = texW, th = texH;
        int[] rgba = texRgba;
        if (tex == null) {
            ArtShotSupport.check(scenario, "gui_icon_slot_pixel", false, "图标贴图解码失败：" + texture);
            return;
        }
        int bestScore = -1, bestOx = 0, bestOy = 0;
        double bestLum = 0, bestDarkPct = 0;
        double texLum = 0, texDarkPct = 0;
        int opaque = 0;
        for (int y = 0; y < th; y++) {
            for (int x = 0; x < tw; x++) {
                int a = (rgba[(y * tw + x)] >>> 24) & 0xFF;
                if (a < 128) {
                    continue;
                }
                opaque++;
                int c = rgba[y * tw + x] & 0xFFFFFF;
                texLum += (0.299 * ((c >> 16) & 0xFF) + 0.587 * ((c >> 8) & 0xFF) + 0.114 * (c & 0xFF));
                if ((0.299 * ((c >> 16) & 0xFF) + 0.587 * ((c >> 8) & 0xFF) + 0.114 * (c & 0xFF)) < 60) {
                    texDarkPct++;
                }
            }
        }
        texLum = opaque == 0 ? 0 : texLum / opaque;
        texDarkPct = opaque == 0 ? 0 : texDarkPct * 100.0 / opaque;

        int margin = 8;
        for (int oy = ry0 - margin; oy <= ry1 - th + margin; oy++) {
            if (oy < 0 || oy + th > IMG_H) {
                continue;
            }
            for (int ox = rx0 - margin; ox <= rx1 - tw + margin; ox++) {
                if (ox < 0 || ox + tw > IMG_W) {
                    continue;
                }
                int score = 0;
                double sumL = 0, dark = 0;
                for (int y = 0; y < th; y++) {
                    for (int x = 0; x < tw; x++) {
                        int c = rgba[y * tw + x];
                        if (((c >>> 24) & 0xFF) < 128) {
                            continue;
                        }
                        int q = px[(oy + y) * IMG_W + ox + x];
                        int d = Math.abs(((q >> 16) & 0xFF) - ((c >> 16) & 0xFF))
                                + Math.abs(((q >> 8) & 0xFF) - ((c >> 8) & 0xFF))
                                + Math.abs((q & 0xFF) - (c & 0xFF));
                        if (d <= 144) {
                            score++;
                            double l = 0.299 * ((q >> 16) & 0xFF) + 0.587 * ((q >> 8) & 0xFF) + 0.114 * (q & 0xFF);
                            sumL += l;
                            if (l < 60) {
                                dark++;
                            }
                        }
                    }
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestOx = ox;
                    bestOy = oy;
                    bestLum = score == 0 ? 0 : sumL / score;
                    bestDarkPct = score == 0 ? 0 : dark * 100.0 / score;
                }
            }
        }
        int need = (int) Math.round(opaque * 0.68);
        boolean inSlot = bestOx >= rx0 - 2 && bestOy >= ry0 - 2 && bestOx + tw <= rx1 + 2 && bestOy + th <= ry1 + 2;
        boolean lumOk = Math.abs(bestLum - texLum) <= 30;
        boolean darkOk = Math.abs(bestDarkPct - texDarkPct) <= 12;
        boolean ok = bestScore >= need && inSlot && lumOk && darkOk;
        ArtShotSupport.check(scenario, "gui_icon_slot_pixel", ok,
                String.format("art-15 快捷栏 0 号位（槽位矩形[%d,%d..%d,%d]，程序读到的物品=%s）：图标贴图模板匹配 "
                                + "%d/%d 像素（红线 ≥%d，容差±48/通道）、落点(%d,%d) 是否在槽内=%s；"
                                + "匹配像素均值亮度 %.1f vs 贴图 %.1f（Δ≤30）、暗占比 %.1f%% vs 贴图 %.1f%%（Δ≤12）"
                                + " —— 与离线 icon_brightness 同源贴图，判据与图必须指同一个东西",
                        rx0, ry0, rx1, ry1, slotItem, Math.max(0, bestScore), opaque, need, bestOx, bestOy, inSlot,
                        bestLum, texLum, bestDarkPct, texDarkPct));
    }

    /** 从诊断里取某个实体的"竖直 1 模型单位"比例尺（与自转相位无关）。 */
    @SuppressWarnings("unchecked")
    private static Double anchorPxPerUnit(Map<String, Object> shotDiag, String type) {
        if (shotDiag == null) {
            return null;
        }
        Object ents = shotDiag.get("sceneEntities");
        if (!(ents instanceof List<?> list)) {
            return null;
        }
        for (Object o : list) {
            Map<String, Object> e = (Map<String, Object>) o;
            if (type.equals(e.get("type")) && e.get("pxPerUnit") instanceof Number n) {
                return n.doubleValue();
            }
        }
        return null;
    }

    /** 从诊断里取某个实体的屏幕投影（位置守卫的锚点）。 */
    @SuppressWarnings("unchecked")
    private static float[] anchorPx(Map<String, Object> shotDiag, String type) {
        if (shotDiag == null) {
            return null;
        }
        Object ents = shotDiag.get("sceneEntities");
        if (!(ents instanceof List<?> list)) {
            return null;
        }
        for (Object o : list) {
            Map<String, Object> e = (Map<String, Object>) o;
            if (type.equals(e.get("type")) && e.get("px") instanceof List<?> px && px.size() >= 2) {
                return new float[]{((Number) px.get(0)).floatValue(), ((Number) px.get(1)).floatValue()};
            }
        }
        return null;
    }

    // ================================================================ 工具

    private static final int IMG_W = 1600, IMG_H = 900;
    private static int texW, texH;

    /** 读任意尺寸 PNG（图标贴图 32x32），返回 0xRRGGBB；同时把尺寸记进 texW/texH。 */
    private static int[] texRgba;

    private static int[] loadRgbAny(Path file) {
        try (InputStream in = Files.newInputStream(file); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth(), h = img.getHeight();
            texW = w;
            texH = h;
            int[] out = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    out[y * w + x] = img.getPixelRGBA(x, y);   // ABGR 打包（getPixelRGBA 返回 0xAABBGGRR）
                }
            }
            // NativeImage 内部 ABGR 小端：低字节 = R。统一打包成 ARGB 便于判据使用。
            texRgba = new int[w * h];
            for (int i = 0; i < out.length; i++) {
                int v = out[i];
                int r = v & 0xFF, g = (v >> 8) & 0xFF, b = (v >> 16) & 0xFF, a = (v >>> 24) & 0xFF;
                texRgba[i] = (a << 24) | (r << 16) | (g << 8) | b;
            }
            return texRgba;
        } catch (Exception ex) {
            return null;
        }
    }

    private static int[] loadRgb(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(file); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth(), h = img.getHeight();
            if (w != IMG_W || h != IMG_H) {
                return null;
            }
            int[] out = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int v = img.getPixelRGBA(x, y);   // ABGR 小端：低字节 = R
                    int r = v & 0xFF, g = (v >> 8) & 0xFF, b = (v >> 16) & 0xFF;
                    out[y * w + x] = (r << 16) | (g << 8) | b;
                }
            }
            return out;
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean near(int r, int g, int b, int[] ref, int tol) {
        return Math.abs(r - ref[0]) <= tol && Math.abs(g - ref[1]) <= tol && Math.abs(b - ref[2]) <= tol;
    }

    /** 与 ArtShotV55.scaledK 同口径：像素 = 原色 × k（三通道比例一致，k∈[lo,hi]）时返回 k，否则 -1。 */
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

    private static int largestComponent(boolean[] mask, int w, int h, int x0, int y0, int x1, int y1) {
        boolean[] seen = new boolean[w * h];
        int[] stack = new int[w * h];
        int best = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int s0 = y * w + x;
                if (!mask[s0] || seen[s0]) {
                    continue;
                }
                int sp = 0, size = 0;
                stack[sp++] = s0;
                seen[s0] = true;
                while (sp > 0) {
                    int i = stack[--sp];
                    size++;
                    int ix = i % w, iy = i / w;
                    if (ix > x0 && mask[i - 1] && !seen[i - 1]) { seen[i - 1] = true; stack[sp++] = i - 1; }
                    if (ix < x1 && mask[i + 1] && !seen[i + 1]) { seen[i + 1] = true; stack[sp++] = i + 1; }
                    if (iy > y0 && mask[i - w] && !seen[i - w]) { seen[i - w] = true; stack[sp++] = i - w; }
                    if (iy < y1 && mask[i + w] && !seen[i + w]) { seen[i + w] = true; stack[sp++] = i + w; }
                }
                best = Math.max(best, size);
            }
        }
        return best;
    }
}
