package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.PoMiBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * 「破迷除信剑」自定义物品渲染器（BEWLR）。
 *
 * <p>GUI 中使用 128×128 高清国漫图标；世界与手持中调用 {@link PoMiBladeMesh}
 * 渲染完整 3D 机械双轨寒铁柄 + 赤红符纹梯形护手 + 蓄力实时延展烈焰长锋！</p>
 */
public class PoMiBladeRenderer extends BlockEntityWithoutLevelRenderer {
    public static final PoMiBladeRenderer INSTANCE = new PoMiBladeRenderer();

    private static final ResourceLocation ICON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/po_mi_chu_xin.png");

    public PoMiBladeRenderer() {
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
                renderBlade(stack, context, pose, buffer);
            }
        } catch (Throwable t) {
            BladeItemRenderer.INSTANCE_ERRORS.putIfAbsent(context, "PoMi:" + t);
            throw t;
        } finally {
            pose.popPose();
        }
    }

    private void renderBlade(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffer) {
        Minecraft mc = Minecraft.getInstance();
        float ticks = mc.level != null ? mc.level.getGameTime() : 0.0F;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float time = ticks + partial;

        float charge = 0.0F;
        LocalPlayer player = mc.player;
        boolean thirdPersonHand = context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        if (player != null && (context.firstPerson() || thirdPersonHand) && player.isUsingItem()) {
            InteractionHand usedHand = player.getUsedItemHand();
            HumanoidArm usedArm = usedHand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
            boolean rightContext = context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                    || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            if (rightContext == (usedArm == HumanoidArm.RIGHT)
                    && (context.firstPerson() || stack == player.getItemInHand(usedHand))
                    && player.getUseItem().is(WanYeItems.poMiBlade())) {
                charge = Mth.clamp((player.getTicksUsingItem() + partial) / (float) PoMiBladeItem.FULL_LANCE_TICKS, 0.0F, 1.0F);
            }
        }

        if (context == ItemDisplayContext.FIXED) {
            pose.translate(0.5F, 0.14F, 0.50F);
            pose.scale(0.56F, 0.56F, 0.56F);
        } else if (context == ItemDisplayContext.GROUND) {
            pose.translate(0.5F, 0.34F, 0.5F);
            pose.scale(0.84F, 0.84F, 0.84F);
        } else if (context.firstPerson()) {
            pose.translate(0.5F, 0.5F, 0.5F);
        } else {
            pose.translate(0.5F, 0.5F, 0.5F);
            if (thirdPersonHand) {
                pose.scale(0.92F, 0.96F, 0.92F);
                if (charge > 0.0F) {
                    float shake = 0.012F * charge * Mth.sin(time * 2.9F);
                    pose.translate(shake, 0.05F * charge, -0.04F * charge);
                }
            } else if (context == ItemDisplayContext.HEAD) {
                pose.mulPose(Axis.ZP.rotationDegrees(45.0F));
            }
        }

        PoMiBladeMesh.render(pose, buffer, time, charge);
    }

    private void renderGuiIcon(PoseStack pose, MultiBufferSource buffer, int overlay) {
        pose.translate(0.5F, 0.5F, 0.5F);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.translucentLayer("pomi_gui_icon", ICON_TEXTURE));
        vc.addVertex(m, -0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, 0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, 0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, -0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
    }
}
