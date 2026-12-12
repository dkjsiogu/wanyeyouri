package com.wanyeyouri.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaBladeItem;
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
import org.joml.Vector4f;

import java.util.EnumMap;
import java.util.Map;

/**
 * 「万业有日涅槃无枝」自定义物品渲染器（BEWLR）。
 *
 * <p>GUI 中使用 64×64 高清国漫图标；世界与手持中调用 {@link NirvanaBladeMesh}
 * 渲染完整的一体化 3D 武器（焦黑枯枝护手 + 笔直炽红木干 + 3D 白热捧日枯枝笼 + 悬空旋转螺旋日轮）。</p>
 */
public class BladeItemRenderer extends BlockEntityWithoutLevelRenderer {
    public static final BladeItemRenderer INSTANCE = new BladeItemRenderer();

    public static final ResourceLocation ICON_MODEL =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "item/blade/icon");

    private static final ResourceLocation ICON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/wan_ye_you_ri.png");

    // ---- 保留诊断探针结构，供审图驱动记录每帧屏幕位置与渲染状态 ----
    public static final Map<ItemDisplayContext, float[]> INSTANCE_PROBES = new EnumMap<>(ItemDisplayContext.class);
    public static final Map<ItemDisplayContext, float[]> INSTANCE_MATRICES = new EnumMap<>(ItemDisplayContext.class);
    public static final Map<ItemDisplayContext, String> INSTANCE_CALLERS = new EnumMap<>(ItemDisplayContext.class);
    public static final Map<ItemDisplayContext, float[]> INSTANCE_SUBMIT = new EnumMap<>(ItemDisplayContext.class);
    public static final Map<ItemDisplayContext, String> INSTANCE_ERRORS = new EnumMap<>(ItemDisplayContext.class);
    private static final boolean ART_DIAG = Boolean.getBoolean("wanyeyouri.artShot");

    public BladeItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static void clearFrameProbes() {
        INSTANCE_PROBES.clear();
        INSTANCE_MATRICES.clear();
        INSTANCE_CALLERS.clear();
        INSTANCE_SUBMIT.clear();
    }

    public static void clearAllErrors() {
        INSTANCE_ERRORS.clear();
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
            INSTANCE_ERRORS.putIfAbsent(context, t.toString());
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

        // 计算当前手持蓄力进度（0..1）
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
                    && player.getUseItem().is(WanYeItems.WAN_YE_YOU_RI.get())) {
                charge = Mth.clamp((player.getTicksUsingItem() + partial) / NirvanaBladeItem.FULL_CHARGE_TICKS, 0.0F, 1.0F);
            }
        }

        float visStage = BladeScaleController.visualStageFor(stack, context, partial);

        // ItemRenderer 在调用 BEWLR 前 translate(-0.5,-0.5,-0.5)；把模型原点 (0,0,0) 移回方块中心 (0.5,0.5,0.5)
        // 并针对不同展示情境做精致定位，确保手握 y=0 精准落在手掌中、展示框居正中、掉落物自然立浮！
        if (context == ItemDisplayContext.FIXED) {
            pose.translate(0.5F, 0.08F, 0.50F);
            pose.scale(0.52F, 0.52F, 0.52F);
        } else if (context == ItemDisplayContext.GROUND) {
            float gScale = 0.85F * (1.0F + 0.35F * visStage);
            pose.translate(0.5F, 0.35F + 0.14F * visStage, 0.5F);
            pose.scale(gScale, gScale, gScale);
        } else if (context.firstPerson()) {
            // 第一人称精确定位与三段挥砍/蓄力身法已由 BladeFirstPersonAnimator 全权接管，这里叠加透视协调的巨剑放大！
            pose.translate(0.5F, 0.5F, 0.5F);
            if (visStage > 0.001F) {
                float fpXZ = BladeScaleController.firstPersonScaleXZ(visStage);
                float fpY = BladeScaleController.firstPersonScaleY(visStage);
                pose.scale(fpXZ, fpY, fpXZ);
            }
        } else {
            // THIRD_PERSON_RIGHT_HAND / LEFT_HAND / HEAD / NONE
            pose.translate(0.5F, 0.5F, 0.5F);
            if (thirdPersonHand && player != null) {
                boolean rightContext = context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
                InteractionHand matchedHand = (rightContext == (player.getMainArm() == HumanoidArm.RIGHT))
                        ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
                if (stack == player.getItemInHand(matchedHand)) {
                    float thrustBlend = PlayerBladeAnimator.getThrustBlend(player.getId(), time, charge);
                    if (thrustBlend > 0.001F) {
                        // 刺剑式：将竖立剑身绕本地 Z 轴顺时针压平 +110°（左手 -110°），使剑尖沿手臂水平直刺正前方！
                        pose.mulPose(Axis.ZP.rotationDegrees((rightContext ? 110.0F : -110.0F) * thrustBlend));
                        pose.translate(0.0F, 0.24F * thrustBlend, 0.0F);
                    }
                }
            }
            if (charge > 0.0F && thirdPersonHand) {
                float shake = 0.014F * charge * (1.0F + 0.35F * visStage) * Mth.sin(time * 2.5F);
                pose.translate(shake, 0.06F * charge, -0.05F * charge);
            }
            if (visStage > 0.001F && thirdPersonHand) {
                float sx = BladeScaleController.worldScaleXZ(visStage);
                float sy = BladeScaleController.worldScaleY(visStage);
                // 将缩放支点锚定在握柄下段（-0.22 格），使手掌牢牢握在焦木握柄上，同时 36 格巨剑直冲云霄且柄尾不深扎地面！
                pose.translate(0.0F, -0.22F * (1.0F - sy), 0.0F);
                pose.scale(sx, sy, sx);
            }
        }

        if (ART_DIAG) {
            probeInstance(context, pose);
        }

        NirvanaBladeMesh.render(pose, buffer, time, charge, visStage * 0.5F);
        if (ART_DIAG) {
            INSTANCE_SUBMIT.put(context, new float[]{4.0F, 1.0F, 1.0F});
        }
    }

    /** 高清 64×64 国漫 GUI 图标（纯色自发光半透明，柔光晕完美呈现）。 */
    private void renderGuiIcon(PoseStack pose, MultiBufferSource buffer, int overlay) {
        pose.translate(0.5F, 0.5F, 0.5F);
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffer.getBuffer(BladeRenderTypes.translucentLayer("gui_icon", ICON_TEXTURE));
        vc.addVertex(m, -0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 0.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, 0.5F, 0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 0.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, 0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(1.0F, 1.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(m, -0.5F, -0.5F, 0.0F).setColor(255, 255, 255, 255).setUv(0.0F, 1.0F)
                .setOverlay(overlay).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
    }

    private static void probeInstance(ItemDisplayContext context, PoseStack pose) {
        try {
            Minecraft mc = Minecraft.getInstance();
            Matrix4f mvp = new Matrix4f(RenderSystem.getProjectionMatrix());
            mvp.mul(RenderSystem.getModelViewMatrix());
            mvp.mul(pose.last().pose());
            float[] disc = projectToScreen(mvp, NirvanaBladeMesh.SUN_CX / 16.0F,
                    NirvanaBladeMesh.SUN_CY / 16.0F, NirvanaBladeMesh.SUN_CZ / 16.0F, mc);
            float[] below = projectToScreen(mvp, NirvanaBladeMesh.SUN_CX / 16.0F,
                    (NirvanaBladeMesh.SUN_CY - 8.0F) / 16.0F, 0.0F, mc);
            if (disc == null || below == null) {
                INSTANCE_PROBES.remove(context);
                return;
            }
            float pxPerUnit = (float) (Math.hypot(disc[0] - below[0], disc[1] - below[1]) / 8.0F);
            INSTANCE_PROBES.put(context, new float[]{disc[0], disc[1], pxPerUnit, disc[2]});
        } catch (Throwable ignored) {
        }
    }

    private static float[] projectToScreen(Matrix4f mvp, float x, float y, float z, Minecraft mc) {
        Vector4f v = new Vector4f(x, y, z, 1.0F);
        mvp.transform(v);
        if (v.w <= 1.0E-4F) {
            return null;
        }
        float ndcX = v.x / v.w, ndcY = v.y / v.w, ndcZ = v.z / v.w;
        return new float[]{
                (ndcX * 0.5F + 0.5F) * mc.getWindow().getWidth(),
                (0.5F - ndcY * 0.5F) * mc.getWindow().getHeight(),
                ndcZ,
        };
    }
}
