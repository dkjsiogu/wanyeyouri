package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.SanZhenMingZiSwordItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * 「三真明子剑（常世明子剑）」自定义物品渲染器（BEWLR）与第一人称悬柄驭剑身法。
 */
public class SanZhenMingZiSwordRenderer extends BlockEntityWithoutLevelRenderer {
    public static final SanZhenMingZiSwordRenderer INSTANCE = new SanZhenMingZiSwordRenderer();

    private static final ResourceLocation ICON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/san_zhen_ming_zi_jian.png");

    public SanZhenMingZiSwordRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffer,
                             int light, int overlay) {
        pose.pushPose();
        try {
            if (context == ItemDisplayContext.GUI) {
                renderGuiIcon(pose, buffer, overlay);
            } else {
                renderHiltInWorld(stack, context, pose, buffer);
            }
        } catch (Throwable t) {
            BladeItemRenderer.INSTANCE_ERRORS.putIfAbsent(context, "MingZiSword:" + t);
            throw t;
        } finally {
            pose.popPose();
        }
    }

    private void renderHiltInWorld(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffer) {
        Minecraft mc = Minecraft.getInstance();
        float ticks = mc.level != null ? mc.level.getGameTime() : 0.0F;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float time = ticks + partial;

        float charge = 0.0F;
        if (mc.player != null && mc.player.isUsingItem() && mc.player.getUseItem() == stack) {
            charge = Mth.clamp((mc.player.getTicksUsingItem() + partial)
                    / (float) SanZhenMingZiSwordItem.DOORNAIL_CHARGE_TICKS, 0.0F, 1.0F);
        }

        if (context == ItemDisplayContext.FIXED) {
            pose.translate(0.5F, 0.52F, 0.50F);
            pose.scale(0.68F, 0.68F, 0.68F);
        } else if (context == ItemDisplayContext.GROUND) {
            pose.translate(0.5F, 0.55F, 0.5F);
            pose.scale(0.82F, 0.82F, 0.82F);
        } else if (context.firstPerson()) {
            pose.translate(0.5F, 0.46F, 0.5F);
            pose.scale(0.88F, 0.88F, 0.88F);
        } else {
            pose.translate(0.5F, 0.48F, 0.5F);
            pose.scale(0.95F, 0.95F, 0.95F);
        }

        float stubLen = 3.2F + 8.5F * charge;
        SanZhenMingZiSwordMesh.renderPagodaHilt(pose, buffer, time, charge, charge > 0.05F, stubLen);
    }

    private void renderGuiIcon(PoseStack pose, MultiBufferSource buffer, int overlay) {
        pose.translate(0.5F, 0.5F, 0.5F);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sword_gui", ICON_TEXTURE));
        vc.addVertex(m, -0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, 0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, 0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, -0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
    }

    public static boolean applyFirstPersonTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                                    ItemStack stack, float partialTick,
                                                    float equipProcess, float swingProcess) {
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float time = (player.level() != null ? player.level().getGameTime() : player.tickCount) + partialTick;
        float floatBob = 0.022F * Mth.sin(time * 0.11F);

        float charge = 0.0F;
        if (player.isUsingItem() && player.getUseItem() == stack) {
            charge = Mth.clamp((player.getTicksUsingItem() + partialTick)
                    / (float) SanZhenMingZiSwordItem.DOORNAIL_CHARGE_TICKS, 0.0F, 1.0F);
        }

        pose.translate(side * Mth.lerp(charge, 0.48F, 0.30F),
                Mth.lerp(charge, -0.34F, -0.18F) + floatBob - equipProcess * 0.35F,
                Mth.lerp(charge, -0.78F, -0.92F));

        if (swingProcess > 0.001F) {
            float s = Mth.sin(swingProcess * Mth.PI);
            pose.translate(-side * 0.22F * s, 0.08F * s, -0.18F * s);
            pose.mulPose(Axis.ZP.rotationDegrees(side * 38.0F * s));
            pose.mulPose(Axis.XP.rotationDegrees(-44.0F * s));
        } else {
            pose.mulPose(Axis.YP.rotationDegrees(side * Mth.lerp(charge, -12.0F, -4.0F)));
            pose.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(charge, -8.0F, 0.0F)));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(charge, 6.0F, -4.0F)));
        }
        return true;
    }
}
