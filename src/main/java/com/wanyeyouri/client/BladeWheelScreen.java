package com.wanyeyouri.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * 「万业有日涅槃无枝」单键水墨×业火轮盘（长按 {@code R} 呼出，松手或点击即选，零杂乱快捷键！）。
 *
 * <ul>
 *   <li><b>上 · 现世（斩现在）</b>：炽金业火态，万业蜃楼锁定现世生灵；</li>
 *   <li><b>右 · 溯往（斩过去）</b>：冰青水墨态，显现多帧过去残影并以「溯往蜃楼」锁定斩断过去与回溯爆炸；</li>
 *   <li><b>左 · 三界同观</b>：开启/关闭下界|主世界|末地沉浸式三分屏（已开启时亦提供「点选跃迁」快捷入口）；</li>
 *   <li><b>下 · 地形破坏</b>：一键切换地形破坏开/关。</li>
 * </ul>
 */
public final class BladeWheelScreen extends Screen {
    private static final int SLOT_PRESENT = 0;  // 上
    private static final int SLOT_PAST = 1;     // 右
    private static final int SLOT_TERRAIN = 2;  // 下
    private static final int SLOT_TRIREALM = 3; // 左

    private final boolean closeOnKeyRelease;
    private int selectedSlot = -1;
    private boolean hoveringLeapPill = false;

    public BladeWheelScreen(boolean closeOnKeyRelease) {
        super(Component.translatable("hud.wanyeyouri.wheel_title"));
        this.closeOnKeyRelease = closeOnKeyRelease;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        // 不加灰暗遮罩，保持实机 3D 世界丝滑呈现！
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            onClose();
            return;
        }

        int cx = this.width / 2;
        int cy = this.height / 2;
        float rInner = 34.0F;
        float rOuter = 94.0F;

        double dx = mouseX - cx;
        double dy = mouseY - cy;
        double dist = Math.hypot(dx, dy);

        // 检查是否悬停在三界开启时的下方「鼠标点选跃迁」快捷条上
        boolean triActive = TriRealmViewportRenderer.isActive();
        int pillY0 = cy + (int) rOuter + 14;
        int pillY1 = pillY0 + 20;
        hoveringLeapPill = triActive && mouseX >= cx - 72 && mouseX <= cx + 72 && mouseY >= pillY0 && mouseY <= pillY1;

        if (hoveringLeapPill) {
            selectedSlot = -1;
        } else if (dist >= rInner * 0.72) {
            // 计算象限（-45°..45°=右, 45°..135°=下, 135°..-135°=左, -135°..-45°=上）
            double deg = Math.toDegrees(Math.atan2(dy, dx));
            if (deg >= -135.0 && deg < -45.0) selectedSlot = SLOT_PRESENT;
            else if (deg >= -45.0 && deg < 45.0) selectedSlot = SLOT_PAST;
            else if (deg >= 45.0 && deg < 135.0) selectedSlot = SLOT_TERRAIN;
            else selectedSlot = SLOT_TRIREALM;
        } else {
            selectedSlot = -1;
        }

        if (closeOnKeyRelease && !isWheelKeyHeld()) {
            commitSelectionAndClose();
            return;
        }

        boolean pastOn = TemporalEchoRenderer.isPastModeEnabled();
        ItemStack held = mc.player.getMainHandItem().is(WanYeItems.blade())
                ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        boolean terrainOn = NirvanaBladeItem.isTerrainDamageEnabled(held);

        // 1. 绘制 4 片国漫黑墨×炽金/冰青弧形扇区
        Matrix4f mat = gg.pose().last().pose();
        drawSector(mat, cx, cy, rInner, rOuter, -132.0F, -48.0F,
                selectedSlot == SLOT_PRESENT, !pastOn, 0xFF9832);
        drawSector(mat, cx, cy, rInner, rOuter, -42.0F, 42.0F,
                selectedSlot == SLOT_PAST, pastOn, 0x6AE4FF);
        drawSector(mat, cx, cy, rInner, rOuter, 48.0F, 132.0F,
                selectedSlot == SLOT_TERRAIN, terrainOn, 0xFF6428);
        drawSector(mat, cx, cy, rInner, rOuter, 138.0F, 222.0F,
                selectedSlot == SLOT_TRIREALM, triActive, 0xFF7C22);

        // 2. 中心实心黑墨圆盘（干净遮蔽原版白十字准心）与当前剑境铭文
        drawRing(mat, cx, cy, 0.0F, rInner - 2.0F, 0xCC0C070A);
        drawRing(mat, cx, cy, rInner - 2.0F, rInner + 1.5F, 0xEE10080C);
        drawRing(mat, cx, cy, rInner - 3.0F, rInner - 1.5F, pastOn ? 0xEE74E6FF : 0xEEFF962E);
        Component centerLabel = Component.translatable(pastOn ? "hud.wanyeyouri.mode_past_short" : "hud.wanyeyouri.mode_present_short");
        gg.drawCenteredString(mc.font, centerLabel, cx, cy - 4, pastOn ? 0xFF88ECFF : 0xFFFFB24A);

        // 3. 四向清晰文字标签
        int labelR = (int) ((rInner + rOuter) * 0.52F);
        drawSlotLabel(gg, mc, cx, cy - labelR,
                Component.translatable("hud.wanyeyouri.wheel_present"),
                !pastOn ? Component.translatable("hud.wanyeyouri.state_active") : null,
                selectedSlot == SLOT_PRESENT ? 0xFFFFD88A : 0xFFE8CEB0);

        drawSlotLabel(gg, mc, cx + labelR + 6, cy,
                Component.translatable("hud.wanyeyouri.wheel_past"),
                pastOn ? Component.translatable("hud.wanyeyouri.state_active") : null,
                selectedSlot == SLOT_PAST ? 0xFFA8F4FF : 0xFF9CD4E6);

        drawSlotLabel(gg, mc, cx, cy + labelR,
                Component.translatable("hud.wanyeyouri.wheel_terrain"),
                Component.translatable(terrainOn ? "hud.wanyeyouri.state_on" : "hud.wanyeyouri.state_off"),
                selectedSlot == SLOT_TERRAIN ? 0xFFFFB478 : (terrainOn ? 0xFFE6B682 : 0xFF999999));

        drawSlotLabel(gg, mc, cx - labelR - 6, cy,
                Component.translatable("hud.wanyeyouri.wheel_trirealm"),
                Component.translatable(triActive ? "hud.wanyeyouri.state_on" : "hud.wanyeyouri.state_off"),
                selectedSlot == SLOT_TRIREALM ? 0xFFFFB25E : (triActive ? 0xFFFF9842 : 0xFF999999));

        // 4. 三界开启时附带「鼠标点选跃迁」便捷入口
        if (triActive) {
            int bg = hoveringLeapPill ? 0xDD28120A : 0xBB0B0508;
            int bd = hoveringLeapPill ? 0xFFFFA038 : 0xAAFF7A24;
            gg.fill(cx - 72, pillY0, cx + 72, pillY1, bg);
            gg.fill(cx - 72, pillY0, cx + 72, pillY0 + 1, bd);
            gg.fill(cx - 72, pillY1 - 1, cx + 72, pillY1, bd);
            gg.drawCenteredString(mc.font, Component.translatable("hud.wanyeyouri.wheel_leap_now"),
                    cx, pillY0 + 6, hoveringLeapPill ? 0xFFFFDC96 : 0xFFFFA84C);
        }

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private void drawSlotLabel(GuiGraphics gg, Minecraft mc, int cx, int cy, Component title, Component sub, int col) {
        if (sub != null) {
            gg.drawCenteredString(mc.font, title, cx, cy - 8, col);
            gg.drawCenteredString(mc.font, sub, cx, cy + 2, 0xDDCCCCCC);
        } else {
            gg.drawCenteredString(mc.font, title, cx, cy - 4, col);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            onClose();
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            commitSelectionAndClose();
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

    private void commitSelectionAndClose() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            onClose();
            return;
        }
        if (hoveringLeapPill && TriRealmViewportRenderer.isActive()) {
            mc.setScreen(new TriRealmLeapScreen(false));
            return;
        }
        var eye = mc.player.getEyePosition(1.0F);
        var look = mc.player.getLookAngle().normalize();
        switch (selectedSlot) {
            case SLOT_PRESENT -> WanYeNetworking.sendToServer(new NirvanaActionPayload(
                    NirvanaActionPayload.ACTION_SET_PAST_MODE, 0,
                    eye.x, eye.y, eye.z, look.x, look.y, look.z));
            case SLOT_PAST -> WanYeNetworking.sendToServer(new NirvanaActionPayload(
                    NirvanaActionPayload.ACTION_SET_PAST_MODE, 1,
                    eye.x, eye.y, eye.z, look.x, look.y, look.z));
            case SLOT_TERRAIN -> WanYeNetworking.sendToServer(new NirvanaActionPayload(
                    NirvanaActionPayload.ACTION_TOGGLE_TERRAIN, -1,
                    eye.x, eye.y, eye.z, look.x, look.y, look.z));
            case SLOT_TRIREALM -> WanYeNetworking.sendToServer(new NirvanaActionPayload(
                    NirvanaActionPayload.ACTION_TOGGLE_TRIREALM, -1,
                    eye.x, eye.y, eye.z, look.x, look.y, look.z));
            default -> {}
        }
        onClose();
    }

    private boolean isWheelKeyHeld() {
        long win = Minecraft.getInstance().getWindow().getWindow();
        InputConstants.Key k = WanYeClient.BLADE_WHEEL_KEY.getKey();
        if (k.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(win, k.getValue());
        }
        return false;
    }

    private static void drawSector(Matrix4f mat, float cx, float cy, float r0, float r1,
                                   float degStart, float degEnd, boolean hovered, boolean active, int accentRgb) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        int ar = (accentRgb >> 16) & 0xFF;
        int ag = (accentRgb >> 8) & 0xFF;
        int ab = accentRgb & 0xFF;

        int bgR = hovered ? (ar / 3 + 18) : (active ? (ar / 5 + 12) : 12);
        int bgG = hovered ? (ag / 3 + 12) : (active ? (ag / 5 + 8) : 8);
        int bgB = hovered ? (ab / 3 + 14) : (active ? (ab / 5 + 10) : 12);
        int bgA = hovered ? 215 : (active ? 185 : 155);

        float outerR = hovered ? r1 + 6.0F : r1;
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int segs = 18;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) Math.toRadians(Mth.lerp(i / (float) segs, degStart, degEnd));
            float a1 = (float) Math.toRadians(Mth.lerp((i + 1) / (float) segs, degStart, degEnd));
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            // 主墨色扇体
            bb.addVertex(mat, cx + c0 * r0, cy + s0 * r0, 0).setColor(bgR, bgG, bgB, bgA);
            bb.addVertex(mat, cx + c1 * r0, cy + s1 * r0, 0).setColor(bgR, bgG, bgB, bgA);
            bb.addVertex(mat, cx + c1 * outerR, cy + s1 * outerR, 0).setColor(bgR, bgG, bgB, bgA);
            bb.addVertex(mat, cx + c0 * outerR, cy + s0 * outerR, 0).setColor(bgR, bgG, bgB, bgA);
            // 外缘高光焰/冰边
            int rimA = hovered ? 245 : (active ? 195 : 85);
            float rimIn = outerR - (hovered ? 3.5F : 2.0F);
            bb.addVertex(mat, cx + c0 * rimIn, cy + s0 * rimIn, 0).setColor(ar, ag, ab, rimA);
            bb.addVertex(mat, cx + c1 * rimIn, cy + s1 * rimIn, 0).setColor(ar, ag, ab, rimA);
            bb.addVertex(mat, cx + c1 * outerR, cy + s1 * outerR, 0).setColor(ar, ag, ab, rimA);
            bb.addVertex(mat, cx + c0 * outerR, cy + s0 * outerR, 0).setColor(ar, ag, ab, rimA);
        }
        MeshData mesh = bb.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    private static void drawRing(Matrix4f mat, float cx, float cy, float r0, float r1, int argb) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int segs = 32;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (2.0 * Math.PI * i / segs);
            float a1 = (float) (2.0 * Math.PI * (i + 1) / segs);
            bb.addVertex(mat, cx + Mth.cos(a0) * r0, cy + Mth.sin(a0) * r0, 0).setColor(r, g, b, a);
            bb.addVertex(mat, cx + Mth.cos(a1) * r0, cy + Mth.sin(a1) * r0, 0).setColor(r, g, b, a);
            bb.addVertex(mat, cx + Mth.cos(a1) * r1, cy + Mth.sin(a1) * r1, 0).setColor(r, g, b, a);
            bb.addVertex(mat, cx + Mth.cos(a0) * r1, cy + Mth.sin(a0) * r1, 0).setColor(r, g, b, a);
        }
        MeshData mesh = bb.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }
}
