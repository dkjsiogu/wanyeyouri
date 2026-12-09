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
 * 「假世真界预取身」国漫真假世界分裂视界滤镜 & 水墨板层剪切转场渲染器（v2 工笔重制版）。
 *
 * <h3>1:1 复刻《日月同错》原画图 3 / 图 5 / 图 6 质感（彻底告别像素锯齿与条形码横条）：</h3>
 * <ol>
 *   <li><b>左假右真 · 亚像素手撕墨缝分裂视界</b>：左侧 65% 以 1024px 水彩绯赭画框（{@code false_world_left_frame.png}）
 *       呈现暖赭薄暮氛围与四角浮空手绘碎石赤尘，中央极致通透；右侧 35% 以冷灰青蓝薄纱叠加 1px 级冰晶碎裂玻璃纹
 *       （{@code false_world_crack.png}）；中界以 256×1024 抗锯齿手撕墨缝（{@code false_world_seam.png}）一笔割裂两界！</li>
 *   <li><b>板层水墨剪切转场</b>：入世与「预取未来。」兑现瞬间，双层视差错位滑行的 1024px 手绘斜切墨灰板层
 *       （{@code ink_slice_strata.png}）挟干笔飞白高速掠过上下与两侧，正中敞开极具张力的漫画主舞台！</li>
 * </ol>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class FalseWorldOverlayRenderer {
    private static final ResourceLocation TEX_SEAM = pomiTex("false_world_seam.png");
    private static final ResourceLocation TEX_LEFT_FRAME = pomiTex("false_world_left_frame.png");
    private static final ResourceLocation TEX_CRACK = pomiTex("false_world_crack.png");
    private static final ResourceLocation TEX_INK_STRATA = pomiTex("ink_slice_strata.png");

    private static int sliceTicksLeft = 0;
    private static int sliceTotalTicks = 1;
    private static boolean sliceIsExtract = false;

    private FalseWorldOverlayRenderer() {
    }

    private static ResourceLocation pomiTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/pomi/" + name);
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

    /** 底层分裂视界画框绘制在快捷栏之下，保证武器图标、血条与世界氛围自然融合！ */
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

    /** 顶层极简双界铭牌 + 1024px 手绘斜切水墨板层大字演出！ */
    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) return;

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;

        // 入世水墨板层演出瞬间暂让左上小铭牌，保持画面零重叠
        if (PrefetchBodyRenderer.isLocalActive() && !(sliceTicksLeft > 0 && !sliceIsExtract)) {
            renderFalseWorldHudBadges(gg, mc, w, h);
        }

        if (sliceTicksLeft > 0) {
            float progress = 1.0F - Mth.clamp((sliceTicksLeft - partial) / (float) Math.max(1, sliceTotalTicks), 0.0F, 1.0F);
            renderInkSliceTransition(gg, mc, w, h, progress, sliceIsExtract, time);
        }
    }

    /**
     * 左 65% 水彩绯赭「假世」与浮空碎岩 | 256×1024 抗锯齿手撕漆黑墨缝 | 右 35% 冷灰蓝 1px 冰裂玻璃「真界」。
     */
    private static void renderSplitRealityBackdrop(GuiGraphics gg, int w, int h, float time) {
        int breathe = Math.round(Mth.sin(time * 0.075F) * 1.2F);
        int seamX = Mth.clamp(Math.round(w * 0.65F) + breathe, 32, Math.max(33, w - 32));
        int leftW = Math.min(w, seamX + 10);
        int rightX = Math.max(0, seamX - 2);
        int rightW = Math.max(1, w - rightX);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // 1) 左侧「假世」：1024px 暖赭绯红水彩晕边（右缘已平滑羽化至 0，绝无垂直硬切线！）
        gg.enableScissor(0, 0, leftW, h);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 0.78F);
        gg.blit(TEX_LEFT_FRAME, 0, 0, 0, 0, leftW, h, Math.max(1, leftW), Math.max(1, h));
        gg.disableScissor();

        // 2) 右侧「真界」：羽化过渡的冷峻钢蓝灰滤镜 + 1px 冰晶碎裂玻璃细网
        gg.enableScissor(rightX, 0, w, h);
        int rampW = Math.min(18, rightW);
        for (int dx = 0; dx < rampW; dx += 3) {
            int a = Math.round(0x42 * ((dx + 1.5F) / rampW));
            gg.fill(rightX + dx, 0, Math.min(w, rightX + dx + 3), h, (a << 24) | 0x243242);
        }
        if (rightX + rampW < w) {
            gg.fill(rightX + rampW, 0, w, h, 0x42243242);
        }
        RenderSystem.setShaderColor(0.92F, 0.96F, 1.0F, 0.44F);
        gg.blit(TEX_CRACK, rightX, 0, 0, 0, rightW, h, Math.max(1, rightW), Math.max(1, h));
        gg.disableScissor();

        // 3) 锐利窄幅 256×1024 抗锯齿手撕墨缝（1:1 漫画图 3 & 6 干脆漆黑撕纸边，杜绝粗绿光带！）
        int seamW = Math.max(26, w / 26);
        int seamDrawX = seamX - seamW / 2;
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 0.98F);
        gg.blit(TEX_SEAM, seamDrawX, 0, 0, 0, seamW, h, Math.max(1, seamW), Math.max(1, h));

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 顶角极简国漫双界铭牌、倒计时条、预取因果计数与紧凑快捷键提示（柔和柠黄×苍绿统一色系）。 */
    private static void renderFalseWorldHudBadges(GuiGraphics gg, Minecraft mc, int w, int h) {
        int rem = PrefetchBodyRenderer.getRemainingTicks();
        int max = PrefetchBodyRenderer.getMaxTicks();
        float frac = Mth.clamp(rem / (float) max, 0.0F, 1.0F);
        int marked = PrefetchBodyRenderer.getTotalMarkedBlades();

        // 1) 左上「假世 · 预取身」墨底苍翠铭牌 + 倒计时槽
        Component leftTitle = Component.translatable("hud.wanyeyouri.false_world_left");
        Component leftSub = Component.translatable("hud.wanyeyouri.false_world_marks", marked);
        int lw = Math.max(134, Math.max(mc.font.width(leftTitle), mc.font.width(leftSub)) + 18);
        int lx0 = 10, ly0 = 10, lx1 = lx0 + lw, ly1 = ly0 + 34;

        gg.fill(lx0, ly0, lx1, ly1, 0xB80B100D);
        gg.fill(lx0, ly0, lx0 + 3, ly1, 0xFFC8F878);
        gg.fill(lx0, ly1 - 1, lx1, ly1, 0x885C9868);
        gg.drawString(mc.font, leftTitle, lx0 + 8, ly0 + 4, 0xFFE2FFA0, true);
        gg.drawString(mc.font, leftSub, lx0 + 8, ly0 + 15, marked > 0 ? 0xFFFFDC7A : 0xCCA8C0AC, false);

        // 假世剩余时间条
        int barX0 = lx0 + 8, barX1 = lx1 - 8, barY = ly1 - 6;
        gg.fill(barX0, barY, barX1, barY + 3, 0x6616221A);
        int fillW = Math.round((barX1 - barX0) * frac);
        if (fillW > 0) {
            int barCol = frac > 0.25F ? 0xEEC4F676 : 0xEEEC6844;
            gg.fill(barX0, barY, barX0 + fillW, barY + 3, barCol);
        }

        // 2) 右上「真界 · 现世」冷灰玻璃铭牌
        Component rightTitle = Component.translatable("hud.wanyeyouri.false_world_right");
        int rw = mc.font.width(rightTitle) + 16;
        int rx1 = w - 10, rx0 = rx1 - rw, ry0 = 10, ry1 = ry0 + 18;
        gg.fill(rx0, ry0, rx1, ry1, 0xA8101822);
        gg.fill(rx1 - 2, ry0, rx1, ry1, 0xCCD8ECFA);
        gg.drawString(mc.font, rightTitle, rx0 + 7, ry0 + 5, 0xFFDCECF8, true);

        // 3) 紧凑快捷键提示贴放于右上角真界铭牌正下方，彻底避开底部动作条与物品名提示，零文字重叠！
        Component hint = Component.translatable("hud.wanyeyouri.false_world_hint");
        int hw = mc.font.width(hint) + 12;
        int hx1 = w - 10;
        int hx0 = Math.max(10, hx1 - hw);
        int hy0 = ry1 + 4;
        gg.fill(hx0, hy0, hx1, hy0 + 14, 0x990B0E0C);
        gg.fill(hx1 - 2, hy0, hx1, hy0 + 14, 0xAA9ED876);
        gg.drawString(mc.font, hint, hx0 + 6, hy0 + 3, 0xFFEAF4E6, false);
    }

    /**
     * 1:1 漫画图 5「板层水墨剪切转场」：
     * 通透赭石暗红底雾 + 双层视差错位滑行的 1024px 手绘斜切墨灰板层 + 原味国漫牌匾！
     */
    private static void renderInkSliceTransition(GuiGraphics gg, Minecraft mc, int w, int h,
                                                 float p, boolean isExtract, float time) {
        // 快进缓出包络：前 16% 迅猛切入、中段稳稳定格漫画构图、后 44% 干脆消散
        float env = p < 0.16F
                ? (p / 0.16F)
                : (p < 0.56F ? 1.0F : 1.0F - ((p - 0.56F) / 0.44F));
        env = Mth.clamp(env, 0.0F, 1.0F);
        if (env <= 0.02F) return;

        // 平滑滑入阻尼曲线
        float slideFactor = (1.0F - env) * (1.0F - env);

        // 1) 克制通透暗赭赤红底雾（<= 30% 透明，画面中心灵躯与战场清晰锐利！）
        int washA = (int) ((isExtract ? 74 : 66) * env);
        int washRgb = isExtract ? 0x361614 : 0x621E18;
        gg.fill(0, 0, w, h, (washA << 24) | washRgb);

        // 2) 双层视差反向滑行的 1024px 手绘斜切墨灰板层（彻底告别重复矩形条形码与绿激光！）
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        int overscan = Math.max(24, w / 10);
        int drawW = w + overscan * 2;
        int shiftA = Math.round(-overscan - slideFactor * (w * 0.24F));
        int shiftB = Math.round(-overscan + slideFactor * (w * 0.28F));

        // 远景残影板层（低透明度反向微移，拉出空间剪切层次）
        RenderSystem.setShaderColor(0.84F, 0.90F, 0.88F, 0.34F * env);
        gg.blit(TEX_INK_STRATA, shiftB, -Math.max(8, h / 28), 0, 0, drawW, h + Math.max(16, h / 14),
                Math.max(1, drawW), Math.max(1, h + Math.max(16, h / 14)));

        // 主前景水墨斜切板层（1:1 复刻漫画图 5 干笔飞白、下三分之一厚重断层与敞开中央主舞台！）
        RenderSystem.setShaderColor(0.96F, 0.98F, 0.96F, 0.90F * env);
        gg.blit(TEX_INK_STRATA, shiftA, 0, 0, 0, drawW, h, Math.max(1, drawW), Math.max(1, h));

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // 3) 漫画原味方框/书法牌匾
        if (isExtract) {
            // 1:1 漫画图 5 右下角经典白底粗黑框牌匾：「预取未来。」（热键栏上方 y1 = h - 78，零遮挡！）
            Component text = Component.translatable("hud.wanyeyouri.ink_extract");
            int tw = mc.font.width(text);
            int boxW = tw * 2 + 28;
            int boxH = 30;
            int x1 = w - 20;
            int x0 = x1 - boxW;
            int y1 = Math.max(54, h - 78);
            int y0 = y1 - boxH;

            int bgA = (int) (246 * env);
            int borderA = (int) (255 * env);
            gg.fill(x0 - 2, y0 - 2, x1 + 2, y1 + 2, (borderA << 24) | 0x0A0B0D);
            gg.fill(x0, y0, x1, y1, (bgA << 24) | 0xFAF9F4);
            gg.pose().pushPose();
            gg.pose().translate(x0 + 14.0F, y0 + 7.0F, 0.0F);
            gg.pose().scale(2.0F, 2.0F, 1.0F);
            gg.drawString(mc.font, text, 0, 0, (borderA << 24) | 0x0E0F12, false);
            gg.pose().popPose();
        } else {
            // 1:1 漫画图 5 左上标题：「本命神通」 / 「假世真界预取身」
            Component top = Component.translatable("hud.wanyeyouri.ink_enter_sub");
            Component main = Component.translatable("hud.wanyeyouri.ink_enter");
            int mainW = mc.font.width(main) * 2;
            int boxW = Math.max(mc.font.width(top) + 20, mainW + 26);
            int x0 = 18;
            int y0 = 18;
            int bgA = (int) (210 * env);
            int rimA = (int) (242 * env);

            gg.fill(x0, y0, x0 + boxW, y0 + 42, (bgA << 24) | 0x0C0A0C);
            gg.fill(x0, y0, x0 + 4, y0 + 42, (rimA << 24) | 0xC8F878);
            gg.fill(x0, y0 + 40, x0 + boxW, y0 + 42, (rimA << 24) | 0xC83E30);
            gg.drawString(mc.font, top, x0 + 12, y0 + 5, (rimA << 24) | 0xDCF89C, true);

            gg.pose().pushPose();
            gg.pose().translate(x0 + 12.0F, y0 + 18.0F, 0.0F);
            gg.pose().scale(2.0F, 2.0F, 1.0F);
            gg.drawString(mc.font, main, 0, 0, (rimA << 24) | 0xFAFCF4, true);
            gg.pose().popPose();
        }
    }
}
