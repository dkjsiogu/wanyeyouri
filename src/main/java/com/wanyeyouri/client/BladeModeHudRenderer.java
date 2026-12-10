package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 极简右下角「万业有日」状态铭牌（统一水墨黑×绯红炽金画风，直观提示 V/G/N 状态）。
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class BladeModeHudRenderer {
    private BladeModeHudRenderer() {
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;

        ItemStack held = mc.player.getMainHandItem().is(WanYeItems.blade())
                ? mc.player.getMainHandItem()
                : (mc.player.getOffhandItem().is(WanYeItems.blade()) ? mc.player.getOffhandItem() : ItemStack.EMPTY);
        if (held.isEmpty()) {
            // 若手持「破迷除信剑」或「假世真界预取身」法印且在真界非转场期，显示简洁的赤金苍翠状态铭牌！
            if (!PrefetchBodyRenderer.isLocalActive() && !FalseWorldOverlayRenderer.isSliceTransitionActive()) {
                boolean holdingPoMiOrSeal = mc.player.getMainHandItem().is(WanYeItems.poMiBlade())
                        || mc.player.getOffhandItem().is(WanYeItems.poMiBlade())
                        || mc.player.getMainHandItem().is(WanYeItems.falseWorldSeal())
                        || mc.player.getOffhandItem().is(WanYeItems.falseWorldSeal());
                if (holdingPoMiOrSeal) {
                    renderPoMiBadge(event.getGuiGraphics(), mc);
                }
            }
            return;
        }

        boolean pastOn = TemporalEchoRenderer.isPastModeEnabled();
        boolean terrainOn = NirvanaBladeItem.isTerrainDamageEnabled(held);
        boolean triOn = TriRealmViewportRenderer.isActive();
        int powerStage = NirvanaBladeItem.getPowerStage(held);

        GuiGraphics gg = event.getGuiGraphics();
        int w = gg.guiWidth();
        int h = gg.guiHeight();

        Component title = Component.translatable(pastOn ? "hud.wanyeyouri.badge_past" : "hud.wanyeyouri.badge_present");
        Component sub = Component.translatable("hud.wanyeyouri.badge_status",
                Component.translatable(terrainOn ? "hud.wanyeyouri.state_on" : "hud.wanyeyouri.state_off"),
                Component.translatable(triOn ? "hud.wanyeyouri.state_on" : "hud.wanyeyouri.state_off"),
                Component.translatable("hud.wanyeyouri.power_" + powerStage));

        int boxW = Math.max(mc.font.width(title), mc.font.width(sub)) + 16;
        int x1 = w - 10;
        int x0 = x1 - boxW;
        int y1 = h - 10;
        int y0 = y1 - 26;

        // 统一炽红×熔金×漆黑水墨视觉语言（全威力真形/斩过去=炽烈血红，巨刃/现世=熔金橙！）
        int accent = (pastOn || powerStage >= 2) ? 0xFFF03424 : 0xEEFF9A34;
        gg.fill(x0, y0, x1, y1, 0xA60A0407);
        gg.fill(x0, y0, x0 + 2, y1, accent);
        gg.fill(x0, y1 - 1, x1, y1, (accent & 0x00FFFFFF) | 0x88000000);

        gg.drawString(mc.font, title, x0 + 8, y0 + 4, (pastOn || powerStage >= 2) ? 0xFFFF6E4E : 0xFFFFBE58, true);
        gg.drawString(mc.font, sub, x0 + 8, y0 + 15, powerStage >= 2 ? 0xEEFFCA7A : 0xCCBEB4A8, false);
    }

    private static void renderPoMiBadge(GuiGraphics gg, Minecraft mc) {
        int w = gg.guiWidth();
        int h = gg.guiHeight();
        Component title = Component.translatable("hud.wanyeyouri.pomi_badge");
        Component sub = Component.translatable("hud.wanyeyouri.pomi_badge_sub");
        int boxW = Math.max(mc.font.width(title), mc.font.width(sub)) + 16;
        int x1 = w - 10;
        int x0 = x1 - boxW;
        // 若高 GUI 缩放下右下角会碰到快捷栏或饥饿值（w/2 + 98），自动挪至右上角清爽区域，绝不遮挡血条/饥饿栏！
        int hotbarRight = (w / 2) + 98;
        int y1 = x0 < hotbarRight ? 36 : (h - 10);
        int y0 = y1 - 26;

        gg.fill(x0, y0, x1, y1, 0xAC0B0F0D);
        gg.fill(x0, y0, x0 + 2, y1, 0xEEC8F878);
        gg.fill(x0, y1 - 1, x1, y1, 0x99DC4E38);
        gg.drawString(mc.font, title, x0 + 8, y0 + 4, 0xFFFFBA54, true);
        gg.drawString(mc.font, sub, x0 + 8, y0 + 15, 0xCCB6CCA8, false);
    }
}
