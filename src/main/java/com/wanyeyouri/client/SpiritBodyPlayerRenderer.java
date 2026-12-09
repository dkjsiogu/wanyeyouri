package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 「假世真界预取身」国漫厚涂手绘灵躯玩家实模替换渲染器。
 *
 * <p>彻底接管并替换原版灰暗 Steve 皮肤与厚重盔甲（{@link RenderPlayerEvent.Pre}），以与「万业有日涅槃无枝」
 * 同源的 7 Pass 国漫工笔工艺雕琢《日月同错》原画级预取灵躯：</p>
 * <ol>
 *   <li><b>Pass 1 · 无缝水密 3D Inverted-Hull 黑墨轮廓壳</b>：对全身四肢、躯干、头颅每个立方体面沿外法线与边切线同步外扩并反绕序，
 *       实现零接缝、等宽的炭黑手绘国漫描边；</li>
 *   <li><b>Pass 2 · 关节全联动高明度炎躯（512×512 手绘 UV）</b>：炽白柠黄头胸 → 春芽嫩黄双臂 → 苍雅灰绿翡翠衣摆 + 凌厉荧光翡翠漫画双瞳；</li>
 *   <li><b>Pass 3 · 3D 立体燃烧发冠与肩肘炎丝</b>：挂接于头部与双肩骨骼的多段弯曲上扬炎簇（{@code flame_tuft.png}）；</li>
 *   <li><b>Pass 4 · 7 缕多段曲面逆风猎猎飘飞翡翠残袍</b>：沿腰背与双胯平滑延展的 7 段柔性曲面彩带（{@code jade_coat_ribbon.png}）
 *       + 仅在入世首 18 tick 疾旋消散的颈部灵气风环；</li>
 *   <li><b>Pass 5 · 黑边手绘火星碎屑</b>：14 枚锋利黑墨描边柠黄菱形火星（{@code spirit_spark.png}）随风剥离；</li>
 *   <li><b>Pass 6 · 克制暖柠黄背光柔晕</b>：极淡高光背衬，杜绝廉价荧光绿雾；</li>
 *   <li><b>Pass 7 · 精准复刻原版手持武器挂接</b>：完整呈现手中烈焰「破迷除信剑」，达成冷翠灵躯 × 炽金炎刃的极致漫画视觉对撞！</li>
 * </ol>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class SpiritBodyPlayerRenderer {
    private static final ResourceLocation TEX_SPIRIT_SKIN = pomiTex("spirit_body_skin.png");
    private static final ResourceLocation TEX_JADE_COAT = pomiTex("jade_coat_ribbon.png");
    private static final ResourceLocation TEX_FLAME_TUFT = pomiTex("flame_tuft.png");
    private static final ResourceLocation TEX_SPIRIT_SPARK = pomiTex("spirit_spark.png");
    private static final ResourceLocation TEX_OUTLINE = bladeTex("outline.png");
    private static final ResourceLocation TEX_SOFT_GLOW = bladeTex("soft_glow.png");

    private static boolean rendering = false;

    private SpiritBodyPlayerRenderer() {
    }

    private static ResourceLocation pomiTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/pomi/" + name);
    }

    private static ResourceLocation bladeTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        if (rendering) return;
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) return;
        if (player.isSpectator() || player.isInvisible()) return;

        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc.player != null && player.getId() == mc.player.getId();
        boolean active = PrefetchBodyRenderer.isEntityInFalseWorld(player.getId())
                || (isLocal && PrefetchBodyRenderer.isLocalActive());
        if (!active) return;

        event.setCanceled(true);
        rendering = true;
        try {
            renderSpiritPlayer(player, event.getRenderer(), event.getPartialTick(),
                    event.getPoseStack(), event.getMultiBufferSource());
        } finally {
            rendering = false;
        }
    }

    private static void renderSpiritPlayer(AbstractClientPlayer player,
                                           PlayerRenderer renderer,
                                           float partial,
                                           PoseStack pose,
                                           MultiBufferSource buffer) {
        PlayerModel<AbstractClientPlayer> model = renderer.getModel();

        // 保存原外层显隐并在 finally 完整恢复，确保退出假世后玩家皮肤外层零异常
        boolean prevHat = model.hat.visible;
        boolean prevJacket = model.jacket.visible;
        boolean prevLSleeve = model.leftSleeve.visible;
        boolean prevRSleeve = model.rightSleeve.visible;
        boolean prevLPants = model.leftPants.visible;
        boolean prevRPants = model.rightPants.visible;

        pose.pushPose();
        try {
            model.head.visible = true;
            model.body.visible = true;
            model.leftArm.visible = true;
            model.rightArm.visible = true;
            model.leftLeg.visible = true;
            model.rightLeg.visible = true;
            model.hat.visible = false;
            model.jacket.visible = false;
            model.leftSleeve.visible = false;
            model.rightSleeve.visible = false;
            model.leftPants.visible = false;
            model.rightPants.visible = false;

            model.attackTime = player.getAttackAnim(partial);
            boolean sitting = player.isPassenger() && player.getVehicle() != null && player.getVehicle().shouldRiderSit();
            model.riding = sitting;
            model.young = player.isBaby();

            float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
            float headYaw = Mth.rotLerp(partial, player.yHeadRotO, player.yHeadRot);
            float netHeadYaw = headYaw - bodyYaw;
            if (sitting && player.getVehicle() instanceof LivingEntity mount) {
                bodyYaw = Mth.rotLerp(partial, mount.yBodyRotO, mount.yBodyRot);
                netHeadYaw = Mth.wrapDegrees(headYaw - bodyYaw);
                float clamped = Mth.clamp(netHeadYaw, -85.0F, 85.0F);
                bodyYaw = headYaw - clamped;
                if (clamped * clamped > 2500.0F) {
                    bodyYaw += clamped * 0.2F;
                }
                netHeadYaw = headYaw - bodyYaw;
            }
            float xRot = Mth.lerp(partial, player.xRotO, player.getXRot());
            float ageInTicks = player.tickCount + partial;

            // 应用与 PlayerRenderer / LivingEntityRenderer 完全一致的朝向与体态变换
            setupPlayerRotations(player, pose, bodyYaw, partial);
            float scale = 0.9375F * player.getScale();
            pose.scale(scale, scale, scale);
            pose.scale(-1.0F, -1.0F, 1.0F);
            pose.translate(0.0F, -1.501F, 0.0F);

            float walkSpeed = 0.0F;
            float walkPos = 0.0F;
            if (!sitting && player.isAlive()) {
                walkSpeed = Math.min(1.0F, player.walkAnimation.speed(partial));
                walkPos = player.walkAnimation.position(partial);
                if (player.isBaby()) {
                    walkPos *= 3.0F;
                }
            }

            model.prepareMobModel(player, walkPos, walkSpeed, partial);
            model.setupAnim(player, walkPos, walkSpeed, ageInTicks, netHeadYaw, xRot);

            // =================================================================
            // Pass 1: 无缝水密 3D Inverted-Hull 炭黑手绘国漫轮廓壳（必须先于 Pass 2 完整提交！）
            // =================================================================
            VertexConsumer outlineRaw = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
            ExpandedInvertedHullConsumer hullVc = new ExpandedInvertedHullConsumer(outlineRaw, 0.026F);
            model.renderToBuffer(pose, hullVc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);

            // =================================================================
            // Pass 2: 高明度手绘炎躯主体（512×512 柠黄炽心→苍绿翡翠+漫画荧光绿双瞳）
            // =================================================================
            VertexConsumer skinVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_SPIRIT_SKIN));
            model.renderToBuffer(pose, skinVc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);

            // 计算水平移动速度在角色局部坐标系下的投影，驱动炎发与翡翠残袍真实迎风摆动！
            Vec3 vel = player.getDeltaMovement();
            float yawRad = bodyYaw * Mth.DEG_TO_RAD;
            float fwdX = -Mth.sin(yawRad);
            float fwdZ = Mth.cos(yawRad);
            float speedFwd = (float) (vel.x * fwdX + vel.z * fwdZ);
            float windStrength = Mth.clamp(0.42F + Math.max(0.0F, speedFwd) * 2.4F + walkSpeed * 0.35F, 0.35F, 1.35F);

            // =================================================================
            // Pass 3: 3D 立体火焰发冠（挂接头部骨骼）+ 双肩与双臂炎丝（Translucent flame_tuft.png）
            // =================================================================
            VertexConsumer tuftVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_spirit_tufts", TEX_FLAME_TUFT));
            renderFlameHairCrown(pose, tuftVc, model, ageInTicks, windStrength);
            renderShoulderAndArmWisps(pose, tuftVc, model, ageInTicks, windStrength);

            // =================================================================
            // Pass 4: 7 缕多段曲面逆风猎猎飘飞的翡翠暗青炎袍 + 入世首 18t 颈部疾旋风环（jade_coat_ribbon.png）
            // =================================================================
            VertexConsumer coatVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_spirit_coat", TEX_JADE_COAT));
            renderFlowingJadeCoat(pose, coatVc, model, ageInTicks, windStrength);
            int bodyAge = PrefetchBodyRenderer.getBodyAgeTicks(player.getId());
            if (bodyAge >= 0 && bodyAge < 18) {
                renderActivationNeckCollar(pose, coatVc, model, bodyAge + partial, ageInTicks);
            }

            // =================================================================
            // Pass 5: 14 枚锋利黑墨描边菱形火焰火星（随风从发冠、肩部与披风末端剥离）
            // =================================================================
            VertexConsumer sparkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("fw_spirit_sparks", TEX_SPIRIT_SPARK));
            renderDetachedSparks(pose, sparkVc, model, ageInTicks, windStrength);

            // =================================================================
            // Pass 6: 极克制暖柠黄背光柔晕（仅衬托头胸炽亮核心，绝不泛绿雾）
            // =================================================================
            VertexConsumer auraVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("fw_spirit_aura", TEX_SOFT_GLOW));
            renderSubtleRimAura(pose, auraVc, model, ageInTicks);

            // =================================================================
            // Pass 7: 精准复刻原版 ItemInHandLayer 手持物品渲染（手中烈焰「破迷除信剑」！）
            // =================================================================
            renderHeldWeapons(player, model, pose, buffer);
        } finally {
            model.hat.visible = prevHat;
            model.jacket.visible = prevJacket;
            model.leftSleeve.visible = prevLSleeve;
            model.rightSleeve.visible = prevRSleeve;
            model.leftPants.visible = prevLPants;
            model.rightPants.visible = prevRPants;
            pose.popPose();
        }
    }

    private static void setupPlayerRotations(AbstractClientPlayer player, PoseStack pose, float bodyYaw, float partial) {
        if (!player.hasPose(Pose.SLEEPING)) {
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        }
        float swim = player.getSwimAmount(partial);
        float viewPitch = player.getViewXRot(partial);
        if (player.isFallFlying()) {
            float ticks = player.getFallFlyingTicks() + partial;
            float frac = Mth.clamp(ticks * ticks / 100.0F, 0.0F, 1.0F);
            if (!player.isAutoSpinAttack()) {
                pose.mulPose(Axis.XP.rotationDegrees(frac * (-90.0F - viewPitch)));
            }
            Vec3 view = player.getViewVector(partial);
            Vec3 move = player.getDeltaMovementLerped(partial);
            double moveSq = move.horizontalDistanceSqr();
            double viewSq = view.horizontalDistanceSqr();
            if (moveSq > 0.0 && viewSq > 0.0) {
                double cos = (move.x * view.x + move.z * view.z) / Math.sqrt(moveSq * viewSq);
                double cross = move.x * view.z - move.z * view.x;
                pose.mulPose(Axis.YP.rotation((float) (Math.signum(cross) * Math.acos(Math.min(1.0, Math.max(-1.0, cos))))));
            }
        } else if (swim > 0.0F) {
            float targetPitch = player.isInWater() ? -90.0F - viewPitch : -90.0F;
            float pitch = Mth.lerp(swim, 0.0F, targetPitch);
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            if (player.isVisuallySwimming()) {
                pose.translate(0.0F, -1.0F, 0.3F);
            }
        }
    }

    // =========================================================================
    // Pass 3A: 挂接于头部骨骼的 3D 弯曲立体炎发头冠（1:1 漫画图 0/3/6 柠白火焰头冠！）
    //   注意：PlayerModel 骨骼空间中 -Y 向上、+Y 向下、-Z 朝前（面部）、+Z 朝后（后脑）
    // =========================================================================
    private static void renderFlameHairCrown(PoseStack pose, VertexConsumer vc,
                                             PlayerModel<AbstractClientPlayer> model,
                                             float time, float wind) {
        pose.pushPose();
        model.head.translateAndRotate(pose);

        // 10 缕错落排布于头顶、前额两侧与后脑的弯曲炎发（3 段立体折面，正侧面皆立体锋利！）
        // {rx, ry, rz, yawDeg, height, width, sweepBack, phase}
        float[][] tufts = {
                { 0.00F, -0.45F, -0.02F,   0.0F, 0.56F, 0.23F, 0.24F, 0.0F},
                {-0.14F, -0.44F, -0.08F, -28.0F, 0.48F, 0.20F, 0.19F, 1.1F},
                { 0.14F, -0.44F, -0.08F,  28.0F, 0.48F, 0.20F, 0.19F, 2.2F},
                {-0.22F, -0.38F,  0.04F, -62.0F, 0.46F, 0.20F, 0.26F, 0.7F},
                { 0.22F, -0.38F,  0.04F,  62.0F, 0.46F, 0.20F, 0.26F, 3.1F},
                {-0.12F, -0.43F,  0.14F, -18.0F, 0.54F, 0.22F, 0.36F, 1.8F},
                { 0.12F, -0.43F,  0.14F,  18.0F, 0.54F, 0.22F, 0.36F, 4.0F},
                { 0.00F, -0.38F,  0.22F,  90.0F, 0.58F, 0.24F, 0.40F, 2.6F},
                {-0.18F, -0.26F,  0.22F, -45.0F, 0.40F, 0.18F, 0.32F, 5.1F},
                { 0.18F, -0.26F,  0.22F,  45.0F, 0.40F, 0.18F, 0.32F, 0.4F},
        };
        int crownCol = FastColor.ARGB32.color(246, 255, 255, 238);
        for (float[] t : tufts) {
            emitCurvedTuft(pose, vc,
                    t[0], t[1], t[2],
                    t[3], t[4] * (0.94F + 0.10F * Mth.sin(time * 0.26F + t[7])),
                    t[5], t[6] * (0.72F + 0.42F * wind),
                    time, t[7], crownCol);
        }
        pose.popPose();
    }

    // =========================================================================
    // Pass 3B: 双肩与双肘轻盈上扬炎丝（还原图 3/6 肩头与大臂边缘手绘火焰锯齿轮廓！）
    // =========================================================================
    private static void renderShoulderAndArmWisps(PoseStack pose, VertexConsumer vc,
                                                  PlayerModel<AbstractClientPlayer> model,
                                                  float time, float wind) {
        int wispCol = FastColor.ARGB32.color(238, 244, 255, 212);

        pose.pushPose();
        model.body.translateAndRotate(pose);
        float[][] shoulderWisps = {
                {-0.27F, 0.04F,  0.04F, -52.0F, 0.44F, 0.18F, 0.24F, 0.6F},
                { 0.27F, 0.04F,  0.04F,  52.0F, 0.44F, 0.18F, 0.24F, 2.5F},
                {-0.23F, 0.18F,  0.12F, -32.0F, 0.42F, 0.19F, 0.32F, 1.4F},
                { 0.23F, 0.18F,  0.12F,  32.0F, 0.42F, 0.19F, 0.32F, 3.8F},
                {-0.10F, 0.14F,  0.14F, -14.0F, 0.40F, 0.18F, 0.34F, 4.9F},
                { 0.10F, 0.14F,  0.14F,  14.0F, 0.40F, 0.18F, 0.34F, 2.0F},
        };
        for (float[] w : shoulderWisps) {
            emitCurvedTuft(pose, vc,
                    w[0], w[1], w[2],
                    w[3], w[4], w[5], w[6] * (0.75F + 0.45F * wind),
                    time, w[7], wispCol);
        }
        pose.popPose();

        // 双臂外肘轻巧小炎舌
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            if (side < 0) model.rightArm.translateAndRotate(pose);
            else model.leftArm.translateAndRotate(pose);
            emitCurvedTuft(pose, vc,
                    side * 0.10F, 0.30F, 0.08F,
                    side * 42.0F, 0.34F, 0.15F, 0.22F * (0.75F + 0.35F * wind),
                    time, side < 0 ? 1.7F : 4.3F, wispCol);
            pose.popPose();
        }
    }

    /** 发射一缕 3 段立体弯曲上扬炎簇（-Y 向上，向 +Z 顺风优雅弯曲，绝非呆板直片）。 */
    private static void emitCurvedTuft(PoseStack pose, VertexConsumer vc,
                                       float rx, float ry, float rz,
                                       float yawDeg, float height, float width, float sweepBack,
                                       float time, float phase, int argb) {
        pose.pushPose();
        pose.translate(rx, ry, rz);
        pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        Matrix4f m = pose.last().pose();

        int segs = 3;
        float hw = width * 0.5F;
        float swayAmp = 0.055F;
        for (int s = 0; s < segs; s++) {
            float t0 = s / (float) segs;
            float t1 = (s + 1) / (float) segs;
            float y0 = -height * t0;
            float y1 = -height * t1;
            float z0 = sweepBack * t0 * t0;
            float z1 = sweepBack * t1 * t1;
            float x0 = swayAmp * t0 * Mth.sin(time * 0.24F + phase - t0 * 2.2F);
            float x1 = swayAmp * t1 * Mth.sin(time * 0.24F + phase - t1 * 2.2F);
            // v=1.0 根部, v=0.0 尖端（匹配 gen_flame_tuft() 中 v=1-yy/(H-1)）
            float v0 = 1.0F - t0;
            float v1 = 1.0F - t1;
            emitRawQuad(vc, m,
                    x0 - hw, y0, z0, 0.0F, v0,
                    x0 + hw, y0, z0, 1.0F, v0,
                    x1 + hw, y1, z1, 1.0F, v1,
                    x1 - hw, y1, z1, 0.0F, v1,
                    argb);
        }
        pose.popPose();
    }

    // =========================================================================
    // Pass 4A: 7 缕多段曲面逆风猎猎飘飞的翡翠暗青残袍（1:1 漫画图 0 & 图 3 灵魂剪影！）
    // =========================================================================
    private static void renderFlowingJadeCoat(PoseStack pose, VertexConsumer vc,
                                              PlayerModel<AbstractClientPlayer> model,
                                              float time, float wind) {
        pose.pushPose();
        model.body.translateAndRotate(pose);

        // {anchorX, anchorY, anchorZ, length, halfHeight, fanX, dropY, rollDeg, phase, color}
        // 在模型空间中 +Y 向下，+Z 向背后飘飞！
        float[][] ribbons = {
                // 中脊主长袍尾（最高飘、最修长，向右后方微卷呼应图 3 强风！）
                { 0.00F, 0.58F, 0.12F, 1.48F, 0.34F,  0.28F, 0.14F,   0.0F, 0.0F},
                // 上左/上右两翼披风（张开双翅般的猎猎残帛！）
                {-0.16F, 0.44F, 0.12F, 1.28F, 0.28F, -0.34F, 0.06F, -20.0F, 1.1F},
                { 0.16F, 0.44F, 0.12F, 1.32F, 0.28F,  0.52F, 0.08F,  22.0F, 2.3F},
                // 下腰左右下摆长尾（垂掠小腿后方，营造图 3 宽阔破败绿焰长衣感！）
                {-0.19F, 0.72F, 0.10F, 1.18F, 0.26F, -0.22F, 0.34F, -14.0F, 3.4F},
                { 0.19F, 0.72F, 0.10F, 1.24F, 0.26F,  0.42F, 0.32F,  16.0F, 4.6F},
                // 左右腰侧包裹前缘飘带（从躯干两侧自然向后拂出，正面 3/4 视角绝不穿帮！）
                {-0.25F, 0.62F, 0.02F, 0.92F, 0.22F, -0.38F, 0.26F, -34.0F, 0.8F},
                { 0.25F, 0.62F, 0.02F, 0.96F, 0.22F,  0.48F, 0.24F,  34.0F, 2.9F},
        };

        int segs = 7;
        for (int i = 0; i < ribbons.length; i++) {
            float[] r = ribbons[i];
            float ax = r[0], ay = r[1], az = r[2];
            float len = r[3] * (0.86F + 0.28F * wind);
            float hh = r[4];
            float fanX = r[5];
            float dropY = r[6];
            float rollRad = r[7] * Mth.DEG_TO_RAD;
            float phase = r[8];

            // 轻微层次明度差异，使 7 缕重叠残帛自带手绘前后纵深！
            int col = (i == 0)
                    ? FastColor.ARGB32.color(246, 255, 255, 245)
                    : (i <= 2 ? FastColor.ARGB32.color(238, 242, 255, 232)
                    : FastColor.ARGB32.color(232, 224, 246, 222));

            Matrix4f m = pose.last().pose();
            float nx = Mth.sin(rollRad);
            float ny = Mth.cos(rollRad);

            for (int s = 0; s < segs; s++) {
                float u0 = s / (float) segs;
                float u1 = (s + 1) / (float) segs;

                float wave0 = Mth.sin(time * 0.22F - u0 * 4.4F + phase) * 0.14F * u0;
                float wave1 = Mth.sin(time * 0.22F - u1 * 4.4F + phase) * 0.14F * u1;
                float lift0 = -0.14F * u0 * u0 + Mth.cos(time * 0.18F - u0 * 3.1F + phase) * 0.07F * u0;
                float lift1 = -0.14F * u1 * u1 + Mth.cos(time * 0.18F - u1 * 3.1F + phase) * 0.07F * u1;

                float cx0 = ax + fanX * (u0 * 0.85F + 0.15F * u0 * u0) + wave0;
                float cy0 = ay + dropY * u0 + lift0;
                float cz0 = az + len * u0;

                float cx1 = ax + fanX * (u1 * 0.85F + 0.15F * u1 * u1) + wave1;
                float cy1 = ay + dropY * u1 + lift1;
                float cz1 = az + len * u1;

                // 垂向展开面略微随风倾斜，立体饱满不纸片
                float h0 = hh * (0.86F + 0.26F * u0);
                float h1 = hh * (0.86F + 0.26F * u1);

                emitRawQuad(vc, m,
                        cx0 - nx * h0, cy0 - ny * h0, cz0, u0, 0.0F,
                        cx1 - nx * h1, cy1 - ny * h1, cz1, u1, 0.0F,
                        cx1 + nx * h1, cy1 + ny * h1, cz1, u1, 1.0F,
                        cx0 + nx * h0, cy0 + ny * h0, cz0, u0, 1.0F,
                        col);
            }
        }
        pose.popPose();
    }

    // =========================================================================
    // Pass 4B: 仅在入世首 18 tick 疾旋消散的颈部灵气风环（1:1 漫画图 5 变身瞬间，绝不常驻成绿碟！）
    // =========================================================================
    private static void renderActivationNeckCollar(PoseStack pose, VertexConsumer vc,
                                                   PlayerModel<AbstractClientPlayer> model,
                                                   float age, float time) {
        float p = Mth.clamp(age / 18.0F, 0.0F, 1.0F);
        float alpha = (p < 0.25F ? (p / 0.25F) : (1.0F - (p - 0.25F) / 0.75F));
        if (alpha <= 0.02F) return;

        pose.pushPose();
        model.body.translateAndRotate(pose);
        Matrix4f m = pose.last().pose();

        int segs = 20;
        float rIn = 0.28F + 0.14F * (1.0F - p);
        float rOut = rIn + 0.20F * (1.0F - 0.35F * p);
        float baseY = -0.02F;
        float spin = time * 0.55F + p * 6.5F;
        int col = FastColor.ARGB32.color(Mth.clamp((int) (225.0F * alpha), 0, 235), 245, 255, 215);

        for (int i = 0; i < segs; i++) {
            float u0 = i / (float) segs;
            float u1 = (i + 1) / (float) segs;
            float a0 = spin + u0 * Mth.TWO_PI;
            float a1 = spin + u1 * Mth.TWO_PI;
            float y0 = baseY + 0.045F * Mth.sin(a0 * 2.0F + time * 0.5F);
            float y1 = baseY + 0.045F * Mth.sin(a1 * 2.0F + time * 0.5F);
            emitRawQuad(vc, m,
                    Mth.cos(a0) * rIn, y0 + 0.04F, Mth.sin(a0) * rIn, u0 * 0.55F, 0.22F,
                    Mth.cos(a1) * rIn, y1 + 0.04F, Mth.sin(a1) * rIn, u1 * 0.55F, 0.22F,
                    Mth.cos(a1) * rOut, y1 - 0.04F, Mth.sin(a1) * rOut, u1 * 0.55F, 0.78F,
                    Mth.cos(a0) * rOut, y0 - 0.04F, Mth.sin(a0) * rOut, u0 * 0.55F, 0.78F,
                    col);
        }
        pose.popPose();
    }

    // =========================================================================
    // Pass 5: 14 枚锋利黑墨描边菱形火星（1:1 漫画图 0 & 图 3 随风剥离的墨边碎火！）
    // =========================================================================
    private static void renderDetachedSparks(PoseStack pose, VertexConsumer vc,
                                             PlayerModel<AbstractClientPlayer> model,
                                             float time, float wind) {
        pose.pushPose();
        model.body.translateAndRotate(pose);
        Matrix4f m = pose.last().pose();

        for (int i = 0; i < 14; i++) {
            float speed = 0.022F + 0.008F * (i % 4);
            float cyc = (time * speed + i * 0.173F) % 1.0F;
            float fade = Mth.sin(cyc * Mth.PI);
            if (fade <= 0.05F) continue;

            float side = ((i & 1) == 0 ? 1.0F : -1.0F) * (0.18F + 0.28F * ((i % 5) / 4.0F));
            float sx = side + 0.24F * cyc * ((i % 3) - 0.6F) + 0.07F * Mth.sin(time * 0.2F + i);
            // 从肩颈/头冠/衣摆处向后上方飘离（-Y 向上，+Z 向后）
            float baseY = (i < 5) ? -0.45F : (i < 10 ? 0.15F : 0.75F);
            float sy = baseY - 0.48F * cyc;
            float sz = 0.16F + (0.55F + 0.75F * wind) * cyc;

            float szW = (0.045F + 0.032F * (i % 3)) * (0.65F + 0.55F * fade);
            float szH = szW * 1.95F;
            int a = Mth.clamp((int) (242.0F * fade), 0, 248);
            int col = FastColor.ARGB32.color(a, 255, 255, 244);

            // 双交叉锋锐星片保证任何角度皆锐利可见
            emitRawQuad(vc, m,
                    sx - szW, sy + szH, sz, 0.0F, 1.0F,
                    sx + szW, sy + szH, sz, 1.0F, 1.0F,
                    sx + szW, sy - szH, sz + 0.04F, 1.0F, 0.0F,
                    sx - szW, sy - szH, sz + 0.04F, 0.0F, 0.0F,
                    col);
            emitRawQuad(vc, m,
                    sx, sy + szH, sz - szW, 0.0F, 1.0F,
                    sx, sy + szH, sz + szW, 1.0F, 1.0F,
                    sx, sy - szH, sz + szW + 0.04F, 1.0F, 0.0F,
                    sx, sy - szH, sz - szW + 0.04F, 0.0F, 0.0F,
                    col);
        }
        pose.popPose();
    }

    // =========================================================================
    // Pass 6: 极克制暖柠黄背光柔晕（绝不泛绿雾！）
    // =========================================================================
    private static void renderSubtleRimAura(PoseStack pose, VertexConsumer vc,
                                            PlayerModel<AbstractClientPlayer> model,
                                            float time) {
        pose.pushPose();
        model.body.translateAndRotate(pose);
        Matrix4f m = pose.last().pose();
        float pulse = 0.92F + 0.08F * Mth.sin(time * 0.22F);

        // 头冠后方柔和暖奶油光晕
        int headCol = FastColor.ARGB32.color((int) (58 * pulse), 255, 255, 198);
        emitCrossedGlow(vc, m, 0.0F, -0.32F, 0.06F, 0.56F, 0.62F, headCol);
        // 胸肩轻微高光
        int chestCol = FastColor.ARGB32.color((int) (44 * pulse), 228, 255, 152);
        emitCrossedGlow(vc, m, 0.0F, 0.28F, 0.04F, 0.62F, 0.72F, chestCol);
        pose.popPose();
    }

    // =========================================================================
    // Pass 7: 精准复刻原版 ItemInHandLayer 手持物品渲染（让灵躯紧握烈焰「破迷除信剑」！）
    // =========================================================================
    private static void renderHeldWeapons(AbstractClientPlayer player,
                                          PlayerModel<AbstractClientPlayer> model,
                                          PoseStack pose,
                                          MultiBufferSource buffer) {
        boolean rightMain = player.getMainArm() == HumanoidArm.RIGHT;
        ItemStack rightItem = rightMain ? player.getMainHandItem() : player.getOffhandItem();
        ItemStack leftItem = rightMain ? player.getOffhandItem() : player.getMainHandItem();
        if (rightItem.isEmpty() && leftItem.isEmpty()) return;

        pose.pushPose();
        if (model.young) {
            pose.translate(0.0F, 0.75F, 0.0F);
            pose.scale(0.5F, 0.5F, 0.5F);
        }
        renderArmItem(player, model, rightItem, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, HumanoidArm.RIGHT, pose, buffer);
        renderArmItem(player, model, leftItem, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, HumanoidArm.LEFT, pose, buffer);
        pose.popPose();
    }

    private static void renderArmItem(AbstractClientPlayer player,
                                      PlayerModel<AbstractClientPlayer> model,
                                      ItemStack stack,
                                      ItemDisplayContext ctx,
                                      HumanoidArm arm,
                                      PoseStack pose,
                                      MultiBufferSource buffer) {
        if (stack.isEmpty()) return;
        pose.pushPose();
        model.translateToHand(arm, pose);
        pose.mulPose(Axis.XP.rotationDegrees(-90.0F));
        pose.mulPose(Axis.YP.rotationDegrees(180.0F));
        boolean isLeft = (arm == HumanoidArm.LEFT);
        pose.translate((isLeft ? -1.0F : 1.0F) / 16.0F, 0.125F, -0.625F);
        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(
                player, stack, ctx, isLeft, pose, buffer, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private static void emitCrossedGlow(VertexConsumer vc, Matrix4f m,
                                        float cx, float cy, float cz, float rx, float ry, int argb) {
        emitRawQuad(vc, m,
                cx - rx, cy + ry, cz, 0.0F, 1.0F,
                cx + rx, cy + ry, cz, 1.0F, 1.0F,
                cx + rx, cy - ry, cz, 1.0F, 0.0F,
                cx - rx, cy - ry, cz, 0.0F, 0.0F,
                argb);
        emitRawQuad(vc, m,
                cx, cy + ry, cz - rx, 0.0F, 1.0F,
                cx, cy + ry, cz + rx, 1.0F, 1.0F,
                cx, cy - ry, cz + rx, 1.0F, 0.0F,
                cx, cy - ry, cz - rx, 0.0F, 0.0F,
                argb);
    }

    private static void emitRawQuad(VertexConsumer vc, Matrix4f m,
                                    float x0, float y0, float z0, float u0, float v0,
                                    float x1, float y1, float z1, float u1, float v1,
                                    float x2, float y2, float z2, float u2, float v2,
                                    float x3, float y3, float z3, float u3, float v3,
                                    int argb) {
        int a = FastColor.ARGB32.alpha(argb);
        int r = FastColor.ARGB32.red(argb);
        int g = FastColor.ARGB32.green(argb);
        int b = FastColor.ARGB32.blue(argb);
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
    }

    /**
     * 水密等宽 3D Inverted-Hull 轮廓顶点拦截器：
     * 收集 {@code ModelPart.Cube} 发射的每个 4 顶点四边形，沿几何外法线与面内双切线精确外扩 {@code expand}，
     * 使所有立方体棱角严丝合缝交汇，随后以反绕序 {@code (v0, v3, v2, v1)} 写入背面剔除墨线缓冲！
     */
    private static final class ExpandedInvertedHullConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float expand;
        private final float[] vx = new float[4];
        private final float[] vy = new float[4];
        private final float[] vz = new float[4];
        private int count = 0;

        ExpandedInvertedHullConsumer(VertexConsumer delegate, float expand) {
            this.delegate = delegate;
            this.expand = expand;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vx[count] = x;
            vy[count] = y;
            vz[count] = z;
            if (++count == 4) {
                flushQuad();
                count = 0;
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float nx, float ny, float nz) {
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v,
                              int overlay, int light, float nx, float ny, float nz) {
            addVertex(x, y, z);
        }

        private void flushQuad() {
            // 边向量 u01 = p1 - p0, v03 = p3 - p0，外法线 n = normalize((p1 - p0) × (p2 - p0))
            Vector3f uEdge = new Vector3f(vx[1] - vx[0], vy[1] - vy[0], vz[1] - vz[0]);
            Vector3f vEdge = new Vector3f(vx[3] - vx[0], vy[3] - vy[0], vz[3] - vz[0]);
            Vector3f diag = new Vector3f(vx[2] - vx[0], vy[2] - vy[0], vz[2] - vz[0]);
            Vector3f n = new Vector3f(uEdge).cross(diag);
            float nLen = n.length();
            float uLen = uEdge.length();
            float vLen = vEdge.length();
            if (nLen < 1e-6F || uLen < 1e-6F || vLen < 1e-6F) {
                return;
            }
            n.mul(expand / nLen);
            uEdge.mul(expand / uLen);
            vEdge.mul(expand / vLen);

            // 4 个外扩后的水密交汇顶点
            float x0 = vx[0] + n.x - uEdge.x - vEdge.x;
            float y0 = vy[0] + n.y - uEdge.y - vEdge.y;
            float z0 = vz[0] + n.z - uEdge.z - vEdge.z;

            float x1 = vx[1] + n.x + uEdge.x - vEdge.x;
            float y1 = vy[1] + n.y + uEdge.y - vEdge.y;
            float z1 = vz[1] + n.z + uEdge.z - vEdge.z;

            float x2 = vx[2] + n.x + uEdge.x + vEdge.x;
            float y2 = vy[2] + n.y + uEdge.y + vEdge.y;
            float z2 = vz[2] + n.z + uEdge.z + vEdge.z;

            float x3 = vx[3] + n.x - uEdge.x + vEdge.x;
            float y3 = vy[3] + n.y - uEdge.y + vEdge.y;
            float z3 = vz[3] + n.z - uEdge.z + vEdge.z;

            // 反绕序 (v0, v3, v2, v1) 发射：正面自动剔除，背面化作锋锐无死角黑墨轮廓！
            emitHullVertex(x0, y0, z0, 0.0F, 0.0F, -n.x, -n.y, -n.z);
            emitHullVertex(x3, y3, z3, 0.0F, 1.0F, -n.x, -n.y, -n.z);
            emitHullVertex(x2, y2, z2, 1.0F, 1.0F, -n.x, -n.y, -n.z);
            emitHullVertex(x1, y1, z1, 1.0F, 0.0F, -n.x, -n.y, -n.z);
        }

        private void emitHullVertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
            delegate.addVertex(x, y, z)
                    .setColor(255, 255, 255, 255)
                    .setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(nx, ny, nz);
        }
    }
}
