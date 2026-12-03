package com.wanyeyouri.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.WanYeNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * 「三界同观 · 鼠标点选跃迁」全透明无暂停交互层：
 *
 * <p>在三界三分屏开启时按住 {@code Left Alt} 或鼠标中键释放光标，直接移动鼠标至
 * 左屏（下界）/ 中屏（主世界）/ 右屏（末地）——单击左键立刻跨维度跃迁进入该真实世界！</p>
 */
public final class TriRealmLeapScreen extends Screen {
    private final boolean closeOnAltRelease;

    public TriRealmLeapScreen(boolean closeOnAltRelease) {
        super(Component.translatable("hud.wanyeyouri.trirealm_leap_title"));
        this.closeOnAltRelease = closeOnAltRelease;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        // 保持 100% 透明，让底层实时 3D 三界三分屏清晰流动！
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        if (!TriRealmViewportRenderer.isActive()) {
            onClose();
            return;
        }
        int panel = panelAt(mouseX);
        TriRealmViewportRenderer.setHoveredPanel(panel);

        if (closeOnAltRelease && !isAltDown()) {
            onClose();
            return;
        }
        super.render(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Minecraft mc = Minecraft.getInstance();
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            onClose();
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && mc.level != null && mc.player != null) {
            int panel = panelAt((int) mouseX);
            byte[] realms = TriRealmViewportRenderer.currentPanelRealms(mc.level);
            if (panel >= 0 && panel < realms.length) {
                byte targetRealm = realms[panel];
                var eye = mc.player.getEyePosition(1.0F);
                var look = mc.player.getLookAngle().normalize();
                WanYeNetworking.sendToServer(new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TRIREALM_LEAP, targetRealm,
                        eye.x, eye.y, eye.z, look.x, look.y, look.z));
            }
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        TriRealmViewportRenderer.setHoveredPanel(-1);
        super.onClose();
    }

    private int panelAt(int mouseX) {
        int third = Math.max(1, this.width / 3);
        if (mouseX < third) return 0;
        if (mouseX >= this.width - third) return 2;
        return 1;
    }

    private boolean isAltDown() {
        long win = Minecraft.getInstance().getWindow().getWindow();
        return InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_ALT)
                || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT_ALT);
    }
}
