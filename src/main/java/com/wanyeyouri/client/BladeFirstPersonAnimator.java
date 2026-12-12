package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 「万业有日涅槃无枝」GeckoLib 关键帧驱动第一人称身法控制器（v3.0 — 右键刺剑式 + 全威力巨刃）。
 *
 * <ul>
 *   <li><b>静持持刀势</b>：握把稳锚右下缘，巨剑/全威力天日真形随手部独立缩放并斜刺苍穹、准心绝对通透；</li>
 *   <li><b>左键三段重刃连斩</b>：实时采样 GeckoLib {@code nirvana_slash_0/1/2} 关键帧曲线；</li>
 *   <li><b>右键蓄势刺剑式</b>：实时采样 GeckoLib {@code nirvana_thrust_charge}，刃锋沉腰拉平直指准心，高频炽热震颤；</li>
 *   <li><b>右键松手破空刺剑式</b>：实时采样 GeckoLib {@code nirvana_thrust_lunge}，爆发直线贯刺 + 旋刃钻刺顿帧回架！</li>
 * </ul>
 */
public final class BladeFirstPersonAnimator {
    private static Level lastLevel;
    private static int comboIndex = 0;
    private static boolean prevSwinging = false;
    private static int prevSwingTime = 99;
    private static long lastSwingGameTime = -1000L;
    private static float animStartTime = -1000.0F;

    private static boolean wasCharging = false;
    private static float thrustStartTime = -1000.0F;
    private static float thrustPower = 1.0F;
    private static float greatSunStartTime = -1000.0F;

    private BladeFirstPersonAnimator() {
    }

    static void updateLevel(Level level) {
        if (level != lastLevel) {
            resetState();
            lastLevel = level;
        }
    }

    public static void resetState() {
        comboIndex = 0;
        prevSwinging = false;
        prevSwingTime = 99;
        lastSwingGameTime = -1000L;
        animStartTime = -1000.0F;
        wasCharging = false;
        thrustStartTime = -1000.0F;
        thrustPower = 1.0F;
        greatSunStartTime = -1000.0F;
    }

    /** 触发右键「刺剑式」直线贯刺动画（若本地已在 4 tick 内预测启动则仅抬高力道不重置进度防双播！）。 */
    public static void triggerThrust(float gameTime, float power) {
        float clampedPower = Mth.clamp(power, 0.85F, 1.55F);
        if (gameTime - thrustStartTime >= 0.0F && gameTime - thrustStartTime < 4.5F) {
            thrustPower = Math.max(thrustPower, clampedPower);
            return;
        }
        thrustStartTime = gameTime;
        thrustPower = clampedPower;
    }

    /** 触发潜行+右键「此【日】」举剑唤日动画。 */
    public static void triggerGreatSun(float gameTime) {
        greatSunStartTime = gameTime;
    }

    public static void setComboForShot(int combo) {
        comboIndex = Math.floorMod(combo, 3);
        prevSwinging = false;
        prevSwingTime = 99;
        animStartTime = -1000.0F;
        lastSwingGameTime = -1000L;
        thrustStartTime = -1000.0F;
    }

    public static boolean apply(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                ItemStack stack, float partialTick, float equipProcess,
                                float swingProcess) {
        updateLevel(player.level());
        float s = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        long gameTime = player.level().getGameTime();
        float time = gameTime + partialTick;

        if (gameTime < lastSwingGameTime || time < animStartTime) {
            lastSwingGameTime = -1000L;
            animStartTime = -1000.0F;
        }
        if (time < thrustStartTime) thrustStartTime = -1000.0F;
        if (time < greatSunStartTime) greatSunStartTime = -1000.0F;

        InteractionHand renderHand = (arm == player.getMainArm())
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;

        // 1. 零延迟侦测左键三连斩
        boolean curSwinging = player.swinging;
        int curSwingTime = player.swingTime;
        boolean newSwing = (curSwinging && (!prevSwinging || curSwingTime < prevSwingTime))
                || (swingProcess > 0.001F && !prevSwinging);
        if (newSwing) {
            long diff = gameTime - lastSwingGameTime;
            comboIndex = (diff < 0L || diff > 42L) ? 0 : (comboIndex + 1) % 3;
            lastSwingGameTime = gameTime;
            animStartTime = time;
        }
        prevSwinging = curSwinging;
        prevSwingTime = curSwingTime;

        String slashAnim = switch (comboIndex) {
            case 1 -> WanYeGeckoAnimations.NIRVANA_SLASH_1;
            case 2 -> WanYeGeckoAnimations.NIRVANA_SLASH_2;
            default -> WanYeGeckoAnimations.NIRVANA_SLASH_0;
        };
        float slashLen = WanYeGeckoAnimations.getLengthTicks(WanYeGeckoAnimations.NIRVANA_ANIM_FILE, slashAnim, 10.0F);
        float customSwingP = (time - animStartTime) / slashLen;
        boolean inSwing = customSwingP >= 0.0F && customSwingP < 1.0F;

        // 2. 右键蓄势刺剑式 + 松手瞬发破空刺剑式
        boolean charging = player.isUsingItem()
                && player.getUseItem().is(WanYeItems.blade())
                && player.getUsedItemHand() == renderHand;
        float charge = 0.0F;
        float superCharge = 0.0F;
        if (charging) {
            float used = player.getTicksUsingItem() + partialTick;
            charge = Mth.clamp(used / (float) NirvanaBladeItem.FULL_CHARGE_TICKS, 0.0F, 1.0F);
            superCharge = Mth.clamp((used - NirvanaBladeItem.FULL_CHARGE_TICKS)
                    / (float) (NirvanaBladeItem.SUPER_CHARGE_TICKS - NirvanaBladeItem.FULL_CHARGE_TICKS), 0.0F, 1.0F);
            wasCharging = true;
        } else if (wasCharging) {
            wasCharging = false;
            // 本地松手瞬间零延迟启动刺剑式突刺（不等待网络往返！）
            if (time - thrustStartTime > 3.0F) {
                triggerThrust(time, 1.0F);
            }
        }

        float thrustLen = WanYeGeckoAnimations.getLengthTicks(
                WanYeGeckoAnimations.NIRVANA_ANIM_FILE, WanYeGeckoAnimations.NIRVANA_THRUST_LUNGE, 10.0F);
        float thrustP = (time - thrustStartTime) / thrustLen;
        boolean inThrust = thrustP >= 0.0F && thrustP < 1.0F;

        float sunLen = WanYeGeckoAnimations.getLengthTicks(
                WanYeGeckoAnimations.NIRVANA_ANIM_FILE, WanYeGeckoAnimations.NIRVANA_GREAT_SUN, 14.4F);
        float sunP = (time - greatSunStartTime) / sunLen;
        boolean inGreatSun = sunP >= 0.0F && sunP < 1.0F;

        // 3. 全威力巨剑独立手部缩放基底构图
        float visStage = BladeScaleController.localHandVisualStage(renderHand, partialTick);
        float p1 = Mth.clamp(visStage, 0.0F, 1.0F);
        float p2 = Mth.clamp(visStage - 1.0F, 0.0F, 1.4F);

        float tx = (0.66F + 0.20F * p1 + 0.24F * p2) * s;
        float ty = -0.88F - 0.28F * p1 - 0.38F * p2;
        float tz = -1.10F - 0.16F * p1 - 0.16F * p2;
        float rx = -34.0F - 3.0F * p1 - 3.5F * p2;
        float ry = (-26.0F + 2.0F * p1 + 2.5F * p2) * s;
        float rz = (18.0F + 1.5F * p1 + 1.5F * p2) * s;

        if (visStage > 0.2F) {
            float hum = Mth.clamp((visStage - 0.2F) / 1.8F, 0.0F, 1.0F);
            tx += 0.0045F * hum * Mth.sin(time * 2.1F) * s;
            ty += 0.0035F * hum * Mth.cos(time * 2.4F);
        }

        float equipDrop = equipProcess * equipProcess;
        ty -= 0.42F * equipDrop;
        rx += 20.0F * equipDrop;

        float breath = Mth.sin(time * 0.075F);
        float walkSpeed = Mth.lerp(partialTick, player.walkDistO, player.walkDist);
        float moveAmt = Mth.clamp((float) player.getDeltaMovement().horizontalDistance() * 4.5F, 0.0F, 1.0F);
        ty += 0.008F * breath - 0.014F * Math.abs(Mth.sin(walkSpeed * (float) Math.PI)) * moveAmt;
        tx += 0.012F * Mth.cos(walkSpeed * (float) Math.PI) * moveAmt * s;
        rx += 0.85F * breath;
        rz += 0.65F * Mth.cos(time * 0.06F) * s;

        // 4. 优先级：右键刺剑式蓄势 > 右键刺剑式突刺 > 唤日 > 左键三连斩（全套由 GeckoLib 关键帧驱动！）
        if (charging) {
            float chargeProg = Mth.clamp((player.getTicksUsingItem() + partialTick) / 12.0F, 0.0F, 1.0F);
            WanYeGeckoAnimations.BoneSample sample = WanYeGeckoAnimations.sampleBoneNormalized(
                    WanYeGeckoAnimations.NIRVANA_ANIM_FILE, WanYeGeckoAnimations.NIRVANA_THRUST_CHARGE,
                    "fp_blade", chargeProg);
            if (sample != null) {
                tx += sample.px() * s;
                ty += sample.py();
                tz += sample.pz() + 0.06F * superCharge;
                rx += sample.rxDeg() - 6.0F * superCharge;
                ry += sample.ryDeg() * s;
                rz += sample.rzDeg() * s;
            } else {
                float c = easeOutCubic(charge);
                tx += -0.28F * c * s;
                ty += 0.15F * c;
                tz += 0.28F * c;
                rx += -54.0F * c;
                ry += 24.0F * c * s;
                rz += -16.0F * c * s;
            }
            if (charge > 0.25F) {
                float vib = (charge - 0.25F) / 0.75F + superCharge * 1.25F;
                tx += 0.0085F * vib * Mth.sin(time * 3.1F);
                ty += 0.0065F * vib * Mth.cos(time * 3.6F);
            }
        } else if (inThrust) {
            WanYeGeckoAnimations.BoneSample sample = WanYeGeckoAnimations.sampleBoneNormalized(
                    WanYeGeckoAnimations.NIRVANA_ANIM_FILE, WanYeGeckoAnimations.NIRVANA_THRUST_LUNGE,
                    "fp_blade", thrustP);
            float amp = Mth.clamp(thrustPower, 0.9F, 1.35F);
            if (sample != null) {
                tx += sample.px() * s;
                ty += sample.py();
                tz += sample.pz() * amp;
                rx += sample.rxDeg();
                ry += sample.ryDeg() * s;
                rz += sample.rzDeg() * s;
            } else {
                float env = thrustP < 0.28F ? easeOutCubic(thrustP / 0.28F) : (1.0F - easeOutCubic((thrustP - 0.28F) / 0.72F));
                tx += -0.34F * env * s;
                ty += 0.16F * env;
                tz += -0.58F * env * amp;
                rx += -60.0F * env;
                ry += 26.0F * env * s;
                rz += 22.0F * env * s;
            }
        } else if (inGreatSun) {
            WanYeGeckoAnimations.BoneSample sample = WanYeGeckoAnimations.sampleBoneNormalized(
                    WanYeGeckoAnimations.NIRVANA_ANIM_FILE, WanYeGeckoAnimations.NIRVANA_GREAT_SUN,
                    "fp_blade", sunP);
            if (sample != null) {
                tx += sample.px() * s;
                ty += sample.py();
                tz += sample.pz();
                rx += sample.rxDeg();
                ry += sample.ryDeg() * s;
                rz += sample.rzDeg() * s;
            }
        } else if (inSwing) {
            WanYeGeckoAnimations.BoneSample sample = WanYeGeckoAnimations.sampleBoneNormalized(
                    WanYeGeckoAnimations.NIRVANA_ANIM_FILE, slashAnim, "fp_blade", customSwingP);
            if (sample != null) {
                tx += sample.px() * s;
                ty += sample.py();
                tz += sample.pz();
                rx += sample.rxDeg();
                ry += sample.ryDeg() * s;
                rz += sample.rzDeg() * s;
            }
        }

        pose.translate(tx, ty, tz);
        pose.mulPose(Axis.YP.rotationDegrees(ry));
        pose.mulPose(Axis.XP.rotationDegrees(rx));
        pose.mulPose(Axis.ZP.rotationDegrees(rz));
        return true;
    }

    private static float easeOutCubic(float t) {
        float x = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - x * x * x;
    }
}
