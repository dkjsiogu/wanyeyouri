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
 * 「万业有日涅槃无枝」国漫作画全屏冲击速度线与炽金热浪震荡 HUD 渲染器。
 *
 * <p>在释放高阶「日炎」、裂地重斩爆发与「涤空 · 无穷尽」瞬间，沿屏幕外缘绽放 1024px 漆黑毛笔速度线与熔金热浪晕边，
 * 中央视野 100% 敞开清晰，绝不糊白！</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class ApocalypseOverlayRenderer {
    private static final ResourceLocation TEX_IMPACT_RING = ResourceLocation.fromNamespaceAndPath(
            WanYeYouRi.MOD_ID, "textures/item/blade/apocalypse_impact_ring.png");

    private static int ticksLeft = 0;
    private static int totalTicks = 1;
    private static float peakStrength = 0.0F;
    private static boolean cataclysmMode = false;

    private ApocalypseOverlayRenderer() {
    }

    public static void triggerImpact(float strength, int durationTicks, boolean cataclysm) {
        float s = Mth.clamp(strength, 0.15F, 1.0F);
        if (s >= peakStrength || ticksLeft <= 2) {
            peakStrength = s;
            totalTicks = Math.max(6, durationTicks);
            ticksLeft = totalTicks;
            cataclysmMode = cataclysm;
        }
    }

    public static void clearAll() {
        ticksLeft = 0;
        totalTicks = 1;
        peakStrength = 0.0F;
        cataclysmMode = false;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clearAll();
            return;
        }
        if (mc.isPaused()) return;
        if (ticksLeft > 0) {
            ticksLeft--;
            if (ticksLeft == 0) {
                peakStrength = 0.0F;
                cataclysmMode = false;
            }
        }
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (ticksLeft <= 0 || peakStrength <= 0.02F) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float p = 1.0F - Mth.clamp((ticksLeft - partial) / (float) Math.max(1, totalTicks), 0.0F, 1.0F);

        // 爆发瞬闪 + 平滑消退包络
        float env = p < 0.14F ? (p / 0.14F) : (1.0F - ((p - 0.14F) / 0.86F) * ((p - 0.14F) / 0.86F));
        float alpha = Mth.clamp(env * peakStrength, 0.0F, 0.96F);
        if (alpha <= 0.02F) return;

        // 1) 首 3 tick 极短炽金赤红热浪瞬闪（绝不超过 22% 透明，保持画面锐利高对比！）
        if (p < 0.16F) {
            float flash = (1.0F - p / 0.16F) * peakStrength;
            int flashA = (int) ((cataclysmMode ? 56 : 34) * flash);
            if (flashA > 2) {
                gg.fill(0, 0, w, h, (flashA << 24) | 0xFF6B1E);
            }
        }

        // 2) 1024px 手绘国漫速度线与绯红热浪边框（伴向外冲击缩放动画）
        float zoom = 1.0F + (cataclysmMode ? 0.16F : 0.09F) * (1.0F - Mth.sqrt(p));
        int drawW = Math.max(1, Math.round(w * zoom));
        int drawH = Math.max(1, Math.round(h * zoom));
        int dx = (w - drawW) / 2;
        int dy = (h - drawH) / 2;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, cataclysmMode ? 0.96F : 0.92F, 0.90F, alpha * (cataclysmMode ? 0.92F : 0.68F));
        gg.blit(TEX_IMPACT_RING, dx, dy, 0, 0, drawW, drawH, drawW, drawH);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
