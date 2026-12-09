package com.wanyeyouri.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 「因果律修正」全屏水平银白扫描线回放滤镜 & 「因果律之罚」静谧苍白电光闪屏。
 *
 * <p>复刻漫画中世界经历因果律修正时，全画面被密密麻麻水平银白×冰青扫描线刷过、
 * 万物在冷冽无声的条纹中逆向重组复原的震撼观感。</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class CausalOverlayRenderer {
    private static final ResourceLocation TEX_SCANLINES = ResourceLocation.fromNamespaceAndPath(
            WanYeYouRi.MOD_ID, "textures/item/blade/causal_scanlines.png");

    private static int correctionTicksLeft = 0;
    private static int correctionTotalTicks = 1;
    private static float correctionIntensity = 0.0F;

    private static int lightningFlashTicks = 0;
    private static int lightningFlashMax = 1;
    private static float lightningStage = 1.0F;

    private CausalOverlayRenderer() {
    }

    public static void triggerCorrection(float intensity, int durationTicks) {
        correctionIntensity = Mth.clamp(intensity, 0.2F, 1.5F);
        correctionTicksLeft = Math.max(correctionTicksLeft, Math.max(10, durationTicks));
        correctionTotalTicks = Math.max(correctionTotalTicks, correctionTicksLeft);
    }

    public static void triggerLightningFlash(float stage) {
        lightningStage = Mth.clamp(stage, 1.0F, 3.0F);
        lightningFlashMax = stage >= 2.5F ? 22 : 16;
        lightningFlashTicks = lightningFlashMax;
    }

    public static void clearAll() {
        correctionTicksLeft = 0;
        correctionTotalTicks = 1;
        correctionIntensity = 0.0F;
        lightningFlashTicks = 0;
        lightningFlashMax = 1;
        lightningStage = 1.0F;
    }

    public static boolean isCorrectionActive() {
        return correctionTicksLeft > 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clearAll();
            return;
        }
        if (mc.isPaused()) return;
        if (correctionTicksLeft > 0) {
            correctionTicksLeft--;
            if (correctionTicksLeft == 0) {
                correctionTotalTicks = 1;
            }
        }
        if (lightningFlashTicks > 0) {
            lightningFlashTicks--;
        }
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (correctionTicksLeft <= 0 && lightningFlashTicks <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;

        if (correctionTicksLeft > 0) {
            float fadeOut = Mth.clamp((correctionTicksLeft - partial) / 14.0F, 0.0F, 1.0F);
            float strength = Mth.clamp(correctionIntensity * fadeOut, 0.0F, 1.0F);
            renderCausalScanlines(gg, w, h, time, strength);
        }

        if (lightningFlashTicks > 0) {
            float t = (lightningFlashTicks - partial) / (float) Math.max(1, lightningFlashMax);
            float flash = Mth.clamp(t * t * t, 0.0F, 1.0F);
            int whiteA = (int) ((lightningStage >= 2.5F ? 140 : 92) * flash);
            if (whiteA > 2) {
                // 静谧惨白青蓝因果雷瞬闪（无生硬矩形边框，纯粹干净的苍白电光）
                int argb = (whiteA << 24) | 0xDCF6FF;
                gg.fill(0, 0, w, h, argb);
            }
        }
    }

    private static void renderCausalScanlines(GuiGraphics gg, int w, int h, float time, float strength) {
        // 1. 极轻冰青冷雾底色（保持后方正在倒带复原的山河建筑清晰可辨，复刻参考图3~图4！）
        int washA = (int) (20 * strength);
        if (washA > 1) {
            gg.fill(0, 0, w, h, (washA << 24) | 0xB8DCED);
        }

        // 2. 平铺滚动的手绘银白水平扫描线贴图（轻盈通透，绝不糊白背景）
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(0.95F, 0.99F, 1.0F, 0.34F * strength);
        int scrollX1 = (int) ((time * 9.5F) % 256.0F);
        int scrollY1 = (int) ((time * 1.4F) % 256.0F);
        gg.blit(TEX_SCANLINES, 0, 0, scrollX1, scrollY1, w, h, 256, 256);

        RenderSystem.setShaderColor(0.84F, 0.96F, 1.0F, 0.20F * strength);
        int scrollX2 = (int) ((-time * 14.0F) % 256.0F);
        int scrollY2 = (int) ((time * 0.6F + 91.0F) % 256.0F);
        gg.blit(TEX_SCANLINES, 0, 0, scrollX2, scrollY2, w, h, 256, 256);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // 3. 锐利 1px~2px 漫画感水平银白拉丝条纹（高对比清晰锐利，透出下方正在重组的地形！）
        int step = Math.max(5, h / 56);
        int phase = (int) (time * 3.0F);
        for (int row = 0; row < h; row += step) {
            int hash = (row * 1103515245 + phase * 12345) >>> 16;
            float wave = 0.5F + 0.5F * Mth.sin(row * 0.14F + time * 0.45F);
            int thick = ((hash & 7) == 0) ? 2 : 1;
            int alpha = (int) ((52 + 128 * wave) * strength);
            if (alpha < 6) continue;
            int col = ((hash & 3) == 0)
                    ? ((alpha << 24) | 0xFFFFFF)
                    : ((alpha << 24) | 0xBEE8FF);
            if ((hash & 3) != 0) {
                gg.fill(0, row, w, row + thick, col);
            } else {
                int segW = w / 3 + (hash % Math.max(1, w / 2));
                int x0 = (int) (((hash * 17.0F + time * (18.0F + (hash & 15) * 2.5F)) % (w + segW)) - segW);
                int clamped0 = Math.max(0, x0);
                int clamped1 = Math.min(w, x0 + segW);
                if (clamped1 > clamped0) {
                    gg.fill(clamped0, row, clamped1, row + thick, col);
                }
            }
        }

        // 4. 两条自上而下缓慢扫过的银白修正主光带
        for (int b = 0; b < 2; b++) {
            float sweep = ((time * (0.011F + b * 0.005F) + b * 0.47F) % 1.2F) - 0.1F;
            int cy = (int) (sweep * h);
            int bandH = Math.max(4, h / 42);
            int ba = (int) (46 * strength);
            if (cy + bandH > 0 && cy - bandH < h && ba > 2) {
                gg.fill(0, Math.max(0, cy - bandH), w, Math.min(h, cy + bandH), (ba << 24) | 0xE6F8FF);
                gg.fill(0, Math.max(0, cy - 1), w, Math.min(h, cy + 1), ((int) (185 * strength) << 24) | 0xFFFFFF);
            }
        }
    }
}
