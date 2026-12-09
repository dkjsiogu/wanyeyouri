package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.wanyeyouri.item.PoMiBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 「破迷除信剑」第一人称凌厉细剑身法与蓄力延展刺击控制器。
 *
 * <ul>
 *   <li><b>静持剑势</b>：镂空双轨钢柄与赤红三曲护手清晰稳锚于右下角，炽金烈焰剑锋凌厉斜向前方，绝不挡准心；</li>
 *   <li><b>敏捷三段连斩（7-tick）</b>：斜斩 → 逆撩 → 破迷直刺，节奏轻快爽利；</li>
 *   <li><b>右键蓄力「破迷 · 贯界长锋」</b>：沉腕对准准心平端，剑锋随蓄力实机拉长 2.35 倍并伴炽热共鸣震颤！</li>
 * </ul>
 */
public final class PoMiFirstPersonAnimator {
    private static Level lastLevel;
    private static int comboIndex = 0;
    private static boolean prevSwinging = false;
    private static int prevSwingTime = 99;
    private static long lastSwingGameTime = -1000L;
    private static float animStartTime = -1000.0F;
    private static final float SWING_DURATION_TICKS = 7.0F;

    private static boolean wasCharging = false;
    private static float releaseRecoil = 0.0F;
    private static long lastRecoilUpdateTime = -1L;

    private PoMiFirstPersonAnimator() {
    }

    public static void updateLevel(Level level) {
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
        releaseRecoil = 0.0F;
        lastRecoilUpdateTime = -1L;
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
        if (gameTime < lastRecoilUpdateTime) {
            lastRecoilUpdateTime = -1L;
            releaseRecoil = 0.0F;
        }

        boolean curSwinging = player.swinging;
        int curSwingTime = player.swingTime;
        boolean newSwing = (curSwinging && (!prevSwinging || curSwingTime < prevSwingTime))
                || (swingProcess > 0.001F && !prevSwinging);
        if (newSwing) {
            long diff = gameTime - lastSwingGameTime;
            comboIndex = (diff < 0L || diff > 36L) ? 0 : (comboIndex + 1) % 3;
            lastSwingGameTime = gameTime;
            animStartTime = time;
        }
        prevSwinging = curSwinging;
        prevSwingTime = curSwingTime;

        float customP = (time - animStartTime) / SWING_DURATION_TICKS;
        boolean inSwing = customP >= 0.0F && customP < 1.0F;

        boolean charging = player.isUsingItem()
                && player.getUseItem().is(WanYeItems.poMiBlade())
                && player.getUsedItemHand() == (arm == player.getMainArm()
                        ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        float charge = 0.0F;
        if (charging) {
            float used = player.getTicksUsingItem() + partialTick;
            charge = Mth.clamp(used / (float) PoMiBladeItem.FULL_LANCE_TICKS, 0.0F, 1.0F);
            wasCharging = true;
        } else if (wasCharging) {
            releaseRecoil = 1.0F;
            wasCharging = false;
        }
        if (lastRecoilUpdateTime != gameTime) {
            releaseRecoil = Math.max(0.0F, releaseRecoil - 0.18F);
            lastRecoilUpdateTime = gameTime;
        }

        // 右下角优雅展示双轨寒铁柄 + 梯形赤红符护手 + 向上飞掠炽炎剑锋
        float tx = 0.56F * s;
        float ty = -0.74F;
        float tz = -0.96F;
        float rx = -28.0F;
        float ry = -22.0F * s;
        float rz = 14.0F * s;

        float equipDrop = equipProcess * equipProcess;
        ty -= 0.36F * equipDrop;
        rx += 18.0F * equipDrop;

        float breath = Mth.sin(time * 0.095F);
        float walkSpeed = Mth.lerp(partialTick, player.walkDistO, player.walkDist);
        float moveAmt = Mth.clamp((float) player.getDeltaMovement().horizontalDistance() * 4.2F, 0.0F, 1.0F);
        ty += 0.007F * breath - 0.012F * Math.abs(Mth.sin(walkSpeed * Mth.PI)) * moveAmt;
        tx += 0.010F * Mth.cos(walkSpeed * Mth.PI) * moveAmt * s;
        rx += 0.7F * breath;
        rz += 0.5F * Mth.cos(time * 0.08F) * s;

        if (inSwing) {
            float[] d = evalCombo(comboIndex, customP);
            tx += d[0] * s;
            ty += d[1];
            tz += d[2];
            rx += d[3];
            ry += d[4] * s;
            rz += d[5] * s;
        }

        if (charge > 0.001F) {
            float c = easeOutCubic(charge);
            tx += -0.18F * c * s;
            ty += 0.08F * c;
            tz += -0.14F * c;
            rx += -46.0F * c;
            ry += 16.0F * c * s;
            rz += -6.0F * c * s;
            if (charge > 0.3F) {
                float vib = (charge - 0.3F) / 0.7F;
                tx += 0.008F * vib * Mth.sin(time * 3.4F);
                ty += 0.006F * vib * Mth.cos(time * 3.9F);
            }
        }

        if (releaseRecoil > 0.001F) {
            float rec = releaseRecoil * releaseRecoil;
            tz -= 0.24F * rec; // 前刺爆发突进感
            rx -= 12.0F * rec;
        }

        pose.translate(tx, ty, tz);
        pose.mulPose(Axis.YP.rotationDegrees(ry));
        pose.mulPose(Axis.XP.rotationDegrees(rx));
        pose.mulPose(Axis.ZP.rotationDegrees(rz));
        return true;
    }

    private static float[] evalCombo(int combo, float p) {
        return switch (combo) {
            case 1 -> evalRising(p);
            case 2 -> evalThrust(p);
            default -> evalDiagonal(p);
        };
    }

    private static float[] evalDiagonal(float p) {
        if (p < 0.14F) {
            float t = easeOutCubic(p / 0.14F);
            return new float[]{0.14F * t, 0.10F * t, 0.06F * t, 14.0F * t, -14.0F * t, -24.0F * t};
        } else if (p < 0.46F) {
            float t = easeOutQuart((p - 0.14F) / 0.32F);
            return new float[]{
                    Mth.lerp(t, 0.14F, -0.56F), Mth.lerp(t, 0.10F, -0.10F), Mth.lerp(t, 0.06F, -0.16F),
                    Mth.lerp(t, 14.0F, -42.0F), Mth.lerp(t, -14.0F, 44.0F), Mth.lerp(t, -24.0F, 52.0F)
            };
        } else {
            float t = easeInOutCubic((p - 0.46F) / 0.54F);
            return new float[]{
                    Mth.lerp(t, -0.56F, 0.0F), Mth.lerp(t, -0.10F, 0.0F), Mth.lerp(t, -0.16F, 0.0F),
                    Mth.lerp(t, -42.0F, 0.0F), Mth.lerp(t, 44.0F, 0.0F), Mth.lerp(t, 52.0F, 0.0F)
            };
        }
    }

    private static float[] evalRising(float p) {
        if (p < 0.14F) {
            float t = easeOutCubic(p / 0.14F);
            return new float[]{-0.58F * t, -0.14F * t, -0.10F * t, -34.0F * t, 46.0F * t, 56.0F * t};
        } else if (p < 0.46F) {
            float t = easeOutQuart((p - 0.14F) / 0.32F);
            return new float[]{
                    Mth.lerp(t, -0.58F, 0.18F), Mth.lerp(t, -0.14F, 0.08F), Mth.lerp(t, -0.10F, -0.12F),
                    Mth.lerp(t, -34.0F, -6.0F), Mth.lerp(t, 46.0F, -24.0F), Mth.lerp(t, 56.0F, -34.0F)
            };
        } else {
            float t = easeInOutCubic((p - 0.46F) / 0.54F);
            return new float[]{
                    Mth.lerp(t, 0.18F, 0.0F), Mth.lerp(t, 0.08F, 0.0F), Mth.lerp(t, -0.12F, 0.0F),
                    Mth.lerp(t, -6.0F, 0.0F), Mth.lerp(t, -24.0F, 0.0F), Mth.lerp(t, -34.0F, 0.0F)
            };
        }
    }

    private static float[] evalThrust(float p) {
        if (p < 0.18F) {
            float t = easeOutCubic(p / 0.18F);
            return new float[]{-0.16F * t, 0.05F * t, 0.12F * t, -48.0F * t, 18.0F * t, -8.0F * t};
        } else if (p < 0.48F) {
            float t = easeOutQuart((p - 0.18F) / 0.30F);
            return new float[]{
                    Mth.lerp(t, -0.16F, -0.26F), Mth.lerp(t, 0.05F, 0.10F), Mth.lerp(t, 0.12F, -0.44F),
                    Mth.lerp(t, -48.0F, -64.0F), Mth.lerp(t, 18.0F, 22.0F), Mth.lerp(t, -8.0F, -12.0F)
            };
        } else {
            float t = easeInOutCubic((p - 0.48F) / 0.52F);
            return new float[]{
                    Mth.lerp(t, -0.26F, 0.0F), Mth.lerp(t, 0.10F, 0.0F), Mth.lerp(t, -0.44F, 0.0F),
                    Mth.lerp(t, -64.0F, 0.0F), Mth.lerp(t, 22.0F, 0.0F), Mth.lerp(t, -12.0F, 0.0F)
            };
        }
    }

    private static float easeOutCubic(float t) {
        float x = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - x * x * x;
    }

    private static float easeOutQuart(float t) {
        float x = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - x * x * x * x;
    }

    private static float easeInOutCubic(float t) {
        float x = Mth.clamp(t, 0.0F, 1.0F);
        return x < 0.5F ? 4.0F * x * x * x : 1.0F - (float) Math.pow(-2.0F * x + 2.0F, 3.0) * 0.5F;
    }
}
