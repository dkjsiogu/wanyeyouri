package com.wanyeyouri.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 「假世真界预取身」国漫真假世界分裂视界滤镜 & 横向墨片错位剪切转场渲染器。
 *
 * <h3>1:1 复刻漫画图 3 / 图 4 / 图 5 / 图 6 的压迫感视觉语言：</h3>
 * <ol>
 *   <li><b>左假右真 · 撕裂墨缝分裂视界</b>：左侧 ~63% 呈现暖赭绯红「假世」黄昏氛围（边缘浓郁、中景通透保证激战视野）
 *       并伴飘散赤红墨屑；右侧 ~37% 呈现冷灰青蓝「真界」并覆精细洁白碎裂玻璃蛛网（{@code false_world_crack.png}）；
 *       中界以手绘锯齿状漆黑撕裂墨缝 + 荧光绿气边精准割裂两界！</li>
 *   <li><b>横向墨片错位剪切转场</b>：步入假世或「预取未来。」因果兑现瞬间，14 道重墨灰黑长条（{@code ink_slice_strip.png}）
 *       沿屏幕左右剧烈错位拉扯，呈现「本命神通 · 假世真界预取身」与漫画白底黑框「预取未来。」牌匾！</li>
 * </ol>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class FalseWorldOverlayRenderer {
    private static final ResourceLocation TEX_CRACK = ResourceLocation.fromNamespaceAndPath(
            WanYeYouRi.MOD_ID, "textures/item/pomi/false_world_crack.png");
    private static final ResourceLocation TEX_INK_SLICE = ResourceLocation.fromNamespaceAndPath(
            WanYeYouRi.MOD_ID, "textures/item/pomi/ink_slice_strip.png");

    private static int sliceTicksLeft = 0;
    private static int sliceTotalTicks = 1;
    private static boolean sliceIsExtract = false;

    private FalseWorldOverlayRenderer() {
    }

    public static void triggerInkSlice(boolean isExtract, int durationTicks) {
        sliceIsExtract = isExtract;
        sliceTotalTicks = Math.max(10, durationTicks);
        sliceTicksLeft = sliceTotalTicks;
    }

    public static void clearAll() {
        sliceTicksLeft = 0;
        sliceTotalTicks = 1;
        sliceIsExtract = false;
    }

    public static boolean isSliceTransitionActive() {
        return sliceTicksLeft > 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clearAll();
            return;
        }
        if (mc.isPaused()) return;
        if (sliceTicksLeft > 0) {
            sliceTicksLeft--;
        }
    }

    /** 底层世界滤镜绘制在 HUD 快捷栏与聊天之下，确保血条/武器图标与假世氛围融为一体！ */
    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) return;
        if (!PrefetchBodyRenderer.isLocalActive()) return;

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;

        renderSplitRealityBackdrop(gg, w, h, time);
    }

    /** 顶层状态铭牌 + 横向水墨错位剪切大字演出绘制在最前景！ */
    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) return;

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;

        // 入世大字墨片转场（0.7秒）期间暂时让出顶角小铭牌，保持画面极致纯净无重叠！
        if (PrefetchBodyRenderer.isLocalActive() && !(sliceTicksLeft > 0 && !sliceIsExtract)) {
            renderFalseWorldHudBadges(gg, mc, w, h);
        }

        if (sliceTicksLeft > 0) {
            float progress = 1.0F - Mth.clamp((sliceTicksLeft - partial) / (float) Math.max(1, sliceTotalTicks), 0.0F, 1.0F);
            renderInkSliceTransition(gg, mc, w, h, progress, sliceIsExtract, time);
        }
    }

    /**
     * 左 63% 暖赭绯红「假世」 | 锯齿漆黑手绘撕裂墨缝 | 右 37% 冷灰蓝碎裂玻璃「真界」。
     */
    private static void renderSplitRealityBackdrop(GuiGraphics gg, int w, int h, float time) {
        int baseSeamX = Math.round(w * 0.63F);
        int stripH = Math.max(3, h / 64);

        // 1) 右侧「真界」精细白色碎裂玻璃蛛网（用 scissor 精确裁切在撕裂缝以右，绝不溢入左侧假世！）
        gg.enableScissor(Math.max(0, baseSeamX - 10), 0, w, h);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(0.86F, 0.94F, 1.0F, 0.42F);
        int crackSize = 256;
        int rightW = Math.max(1, w - (baseSeamX - 10));
        gg.blit(TEX_CRACK, Math.max(0, baseSeamX - 10), 0, 0, 0, rightW, h, crackSize, crackSize);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        gg.disableScissor();

        // 2) 按行扫描渲染左右双色大气洗色与锯齿状手绘黑墨撕裂缝！
        int prevX = seamXAt(0, baseSeamX, h, time);
        for (int y = 0; y < h; y += stripH) {
            int y2 = Math.min(h, y + stripH);
            int sx = seamXAt(y, baseSeamX, h, time);
            int midY = (y + y2) >> 1;
            float ny = midY / (float) Math.max(1, h);
            float vertEdge = Math.max(0.0F, Math.abs(ny - 0.5F) * 2.0F - 0.32F) / 0.68F;

            // 左侧「假世」暖赭绯红通透氛围（顶底边缘浓重暗赭赤红，中央轻透清晰不遮视线！）
            int leftA = (int) (34 + 62 * vertEdge * vertEdge);
            gg.fill(0, y, Math.max(0, sx - 2), y2, (leftA << 24) | 0x9E261C);

            // 左侧贴边深红压边暗角（仿漫画图 3/6 暗赭岩壁边框纵深）
            int marginW = Math.max(18, w / 11);
            gg.fill(0, y, marginW, y2, 0x3A58100C);

            // 右侧「真界」冷峻钢灰青蓝滤镜
            int rightA = (int) (54 + 34 * vertEdge);
            gg.fill(Math.min(w, sx + 2), y, w, y2, (rightA << 24) | 0x263445);

            // 撕裂墨缝左侧一缕荧光翡翠绿气边（假世灵能渗出感）
            gg.fill(Math.max(0, sx - 7), y, Math.max(0, sx - 2), y2, 0x4876FF42);
            // 撕裂墨缝右侧一缕冰白玻璃裂光边
            gg.fill(Math.min(w, sx + 2), y, Math.min(w, sx + 5), y2, 0x7AE4F0FA);
            // 中央漆黑手绘粗墨撕裂缝（连贯桥接上一行锯齿，绝不断裂！）
            int inkL = Math.min(sx, prevX) - 2;
            int inkR = Math.max(sx, prevX) + 2;
            gg.fill(Math.max(0, inkL), y, Math.min(w, inkR), y2, 0xF00A070A);
            prevX = sx;
        }

        // 3) 左侧假世底部与左上飘散赤红灰烬碎屑（1:1 呼应漫画图 6 左侧飘扬的赤红风尘！）
        for (int i = 0; i < 16; i++) {
            int hash = (i * 0x9E3779B1) >>> 16;
            float speed = 0.85F + (hash & 7) * 0.28F;
            float fy = ((hash % Math.max(1, h)) + time * speed * 1.4F) % h;
            float fx = ((hash * 37) % Math.max(1, baseSeamX - 24)) + Mth.sin(time * 0.08F + i) * 8.0F;
            int ix = Mth.clamp((int) fx, 4, Math.max(5, baseSeamX - 18));
            int iy = Mth.clamp((int) fy, 4, h - 6);
            int sw = 6 + (hash & 7);
            int sh = 2 + ((hash >>> 3) & 1);
            int ashCol = (i % 3 == 0) ? 0x6678FF4A : 0x7A4B110E;
            gg.fill(ix, iy, ix + sw, iy + sh, ashCol);
        }
    }

    /** 确定性有机锯齿墨缝曲线：多频叠加制造手撕纸张/空间裂痕的锋利折角！ */
    private static int seamXAt(int y, int baseX, int h, float time) {
        float ny = y / (float) Math.max(1, h);
        float slow = Mth.sin(ny * 7.8F + 0.6F) * 6.5F + Mth.cos(ny * 19.3F) * 3.8F;
        float jag = Mth.sin(ny * 61.0F + 1.4F) * 2.8F + Mth.sin(ny * 113.0F) * 1.6F;
        float breathe = Mth.sin(time * 0.09F + ny * 4.5F) * 1.5F;
        return baseX + Math.round(slow + jag + breathe);
    }

    /** 顶角极简国漫双界铭牌、倒计时条、预取因果计数与快捷键提示。 */
    private static void renderFalseWorldHudBadges(GuiGraphics gg, Minecraft mc, int w, int h) {
        int rem = PrefetchBodyRenderer.getRemainingTicks();
        int max = PrefetchBodyRenderer.getMaxTicks();
        float frac = Mth.clamp(rem / (float) max, 0.0F, 1.0F);
        int marked = PrefetchBodyRenderer.getTotalMarkedBlades();

        // 1) 左上「假世 · 预取身」翡翠黑墨铭牌 + 倒计时槽
        Component leftTitle = Component.translatable("hud.wanyeyouri.false_world_left");
        Component leftSub = Component.translatable("hud.wanyeyouri.false_world_marks", marked);
        int lw = Math.max(134, Math.max(mc.font.width(leftTitle), mc.font.width(leftSub)) + 18);
        int lx0 = 10, ly0 = 10, lx1 = lx0 + lw, ly1 = ly0 + 34;

        gg.fill(lx0, ly0, lx1, ly1, 0xB8090F0A);
        gg.fill(lx0, ly0, lx0 + 3, ly1, 0xFF7EFF44);
        gg.fill(lx0, ly1 - 1, lx1, ly1, 0x8858CC3A);
        gg.drawString(mc.font, leftTitle, lx0 + 8, ly0 + 4, 0xFFA2FF66, true);
        gg.drawString(mc.font, leftSub, lx0 + 8, ly0 + 15, marked > 0 ? 0xFFFFD868 : 0xCC9BB89E, false);

        // 假世剩余时间条
        int barX0 = lx0 + 8, barX1 = lx1 - 8, barY = ly1 - 6;
        gg.fill(barX0, barY, barX1, barY + 3, 0x66162618);
        int fillW = Math.round((barX1 - barX0) * frac);
        if (fillW > 0) {
            int barCol = frac > 0.25F ? 0xEE84FF48 : 0xEEFF6B3E;
            gg.fill(barX0, barY, barX0 + fillW, barY + 3, barCol);
        }

        // 2) 右上「真界 · 现世」冷灰玻璃铭牌
        Component rightTitle = Component.translatable("hud.wanyeyouri.false_world_right");
        int rw = mc.font.width(rightTitle) + 16;
        int rx1 = w - 10, rx0 = rx1 - rw, ry0 = 10, ry1 = ry0 + 18;
        gg.fill(rx0, ry0, rx1, ry1, 0xA80E1620);
        gg.fill(rx1 - 2, ry0, rx1, ry1, 0xCCD8ECFA);
        gg.drawString(mc.font, rightTitle, rx0 + 7, ry0 + 5, 0xFFD8EAF8, true);

        // 3) 底部居中紧凑操作提示（贴近热键栏上方，绝不遮挡准心与血条）
        Component hint = Component.translatable("hud.wanyeyouri.false_world_hint");
        int hw = mc.font.width(hint) + 14;
        int hx0 = (w - hw) / 2;
        int hy0 = Math.max(48, h - 54);
        gg.fill(hx0, hy0, hx0 + hw, hy0 + 14, 0x990A0D0A);
        gg.fill(hx0, hy0 + 13, hx0 + hw, hy0 + 14, 0xAA7EFF44);
        gg.drawString(mc.font, hint, hx0 + 7, hy0 + 3, 0xFFE6F4E2, false);
    }

    /**
     * 1:1 漫画图 4 & 图 5「横向墨片错位剪切」爆发转场！
     * 通透暗红/墨灰瞬闪 + 14 道急速横向错位水墨长条 + 漫画大字牌匾（「本命神通 · 假世真界预取身」/「预取未来。」）。
     */
    private static void renderInkSliceTransition(GuiGraphics gg, Minecraft mc, int w, int h,
                                                 float p, boolean isExtract, float time) {
        // 快进缓出包络：前 20% 剧烈冲击、中段稳稳定格漫画构图、后 45% 干脆消散
        float env = p < 0.18F
                ? (p / 0.18F)
                : (p < 0.55F ? 1.0F : 1.0F - ((p - 0.55F) / 0.45F));
        env = Mth.clamp(env, 0.0F, 1.0F);
        if (env <= 0.02F) return;

        // 1) 通透绯红赭石底色瞬闪（保持 <= 38% 透明度，绝不糊白！）
        int washA = (int) ((isExtract ? 92 : 76) * env);
        int washRgb = isExtract ? 0x3A1614 : 0x6E1E16;
        gg.fill(0, 0, w, h, (washA << 24) | washRgb);

        // 2) 12 道有机不对称横向重墨切片（无平铺接缝，留出画面中央清晰展现灵躯与目标爆炸！）
        int bands = 12;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (int i = 0; i < bands; i++) {
            int hash = ((i + 5) * 0x9E3779B1) >>> 16;
            // 避开屏幕最中央 34%~62% 视觉主焦点区，把厚重墨片压在上下与左右边缘制造剧烈撕扯感！
            float yFrac = (i + 0.10F) / (float) bands;
            int by = Math.round(yFrac * h);
            int bh = Math.max(10, (h / bands) - 1 + (hash & 5));
            boolean centerBand = yFrac > 0.32F && yFrac < 0.62F;
            boolean toRight = (i & 1) == 0;
            float slide = (toRight ? 1.0F : -1.0F) * (1.0F - env) * (w * 0.28F);

            int slabW = centerBand
                    ? (int) (w * (0.24F + ((hash >>> 3) & 3) * 0.05F))
                    : (int) (w * (0.44F + ((hash >>> 3) & 7) * 0.065F));
            int bx = toRight
                    ? Math.round(-w * 0.04F + slide)
                    : Math.round(w - slabW + w * 0.04F + slide);

            // 使用 1:1 完整拉伸（u=0, texW=slabW, texH=bh），彻底杜绝纹理平铺竖缝！
            RenderSystem.setShaderColor(0.92F, 0.96F, 0.92F, (centerBand ? 0.72F : 0.84F) * env);
            gg.blit(TEX_INK_SLICE, bx, by, 0, 0, slabW, bh, Math.max(1, slabW), Math.max(1, bh));

            // 仅沿墨片前端勾出锋锐剪切线（不再画呆板全屏网格线！）
            int lineA = (int) (195 * env);
            int lineCol = (i % 3 == 0) ? ((lineA << 24) | 0x86FF4A) : ((lineA << 24) | 0x0A0A0E);
            int lx0 = Math.max(0, bx);
            int lx1 = Math.min(w, bx + slabW);
            if (lx1 > lx0) {
                gg.fill(lx0, by, lx1, by + 1, lineCol);
            }
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // 3) 漫画原味书法/方框牌匾！
        if (isExtract) {
            // 1:1 漫画图 5 右下角标志性黑框白底漫画牌匾：「预取未来。」（位于动作条上方 y1 = h - 78，零遮挡！）
            Component text = Component.translatable("hud.wanyeyouri.ink_extract");
            int tw = mc.font.width(text);
            int boxW = tw * 2 + 28;
            int boxH = 30;
            int x1 = w - 20;
            int x0 = x1 - boxW;
            int y1 = Math.max(54, h - 78);
            int y0 = y1 - boxH;

            int bgA = (int) (245 * env);
            int borderA = (int) (255 * env);
            gg.fill(x0 - 2, y0 - 2, x1 + 2, y1 + 2, (borderA << 24) | 0x08080A);
            gg.fill(x0, y0, x1, y1, (bgA << 24) | 0xF8F8F4);
            gg.pose().pushPose();
            gg.pose().translate(x0 + 14.0F, y0 + 7.0F, 0.0F);
            gg.pose().scale(2.0F, 2.0F, 1.0F);
            gg.drawString(mc.font, text, 0, 0, (borderA << 24) | 0x0C0C10, false);
            gg.pose().popPose();
        } else {
            // 1:1 漫画图 5 左上标题：「本命神通」 / 「假世真界预取身」
            Component top = Component.translatable("hud.wanyeyouri.ink_enter_sub");
            Component main = Component.translatable("hud.wanyeyouri.ink_enter");
            int mainW = mc.font.width(main) * 2;
            int boxW = Math.max(mc.font.width(top) + 20, mainW + 26);
            int x0 = 18;
            int y0 = 18;
            int bgA = (int) (208 * env);
            int rimA = (int) (240 * env);

            gg.fill(x0, y0, x0 + boxW, y0 + 42, (bgA << 24) | 0x0B080A);
            gg.fill(x0, y0, x0 + 4, y0 + 42, (rimA << 24) | 0x86FF4A);
            gg.fill(x0, y0 + 40, x0 + boxW, y0 + 42, (rimA << 24) | 0xD83A2E);
            gg.drawString(mc.font, top, x0 + 12, y0 + 5, (rimA << 24) | 0xB8FF78, true);

            gg.pose().pushPose();
            gg.pose().translate(x0 + 12.0F, y0 + 18.0F, 0.0F);
            gg.pose().scale(2.0F, 2.0F, 1.0F);
            gg.drawString(mc.font, main, 0, 0, (rimA << 24) | 0xF8FFF0, true);
            gg.pose().popPose();
        }
    }
}
