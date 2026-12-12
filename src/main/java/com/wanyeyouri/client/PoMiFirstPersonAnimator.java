package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 「破迷除信剑」GeckoLib 关键帧第一人称身法控制器（v3.0 — 彻底去公式化，独立右键双段大挥砍！）。
 *
 * <ul>
 *   <li><b>左键三段轻快连斩</b>：采样 GeckoLib {@code pomi_left_0/1/2}，轻灵凌厉；</li>
 *   <li><b>右键独立大挥砍动作</b>：采样 GeckoLib {@code pomi_right_slash_0}（150° 广域横扫）与
 *       {@code pomi_right_slash_1}（回旋上撩逆斩），与万业刺剑式截然不同、手感畅爽！</li>
 * </ul>
 */
public final class PoMiFirstPersonAnimator {
    private static Level lastLevel;
    private static int comboIndex = 0;
    private static boolean prevSwinging = false;
    private static int prevSwingTime = 99;
    private static long lastSwingGameTime = -1000L;
    private static float animStartTime = -1000.0F;

    private static int rightSlashStep = 0;
    private static float rightSlashStartTime = -1000.0F;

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
        rightSlashStep = 0;
        rightSlashStartTime = -1000.0F;
    }

    /** 触发破迷除信剑独立「右键挥砍动作」（交替 0=断因横挥 / 1=回旋逆斩）。 */
    public static void triggerRightSlash(int step, float gameTime) {
        rightSlashStep = Math.floorMod(step, 2);
        rightSlashStartTime = gameTime;
    }

    /** 服务端回包确认：若本地刚在 4 tick 内预测启动了同一式，仅校准序号绝不重置起点防双播卡顿！ */
    public static void triggerRightSlashFromServer(int step, float gameTime) {
        int nextStep = Math.floorMod(step, 2);
        if (gameTime - rightSlashStartTime >= 0.0F && gameTime - rightSlashStartTime < 4.5F) {
            rightSlashStep = nextStep;
            return;
        }
        triggerRightSlash(nextStep, gameTime);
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
        if (time < rightSlashStartTime) {
            rightSlashStartTime = -1000.0F;
        }

        // 右键挥砍优先于普攻摆臂
        String rightAnim = rightSlashStep == 1
                ? WanYeGeckoAnimations.POMI_RIGHT_SLASH_1
                : WanYeGeckoAnimations.POMI_RIGHT_SLASH_0;
        float rightLen = WanYeGeckoAnimations.getLengthTicks(WanYeGeckoAnimations.POMI_ANIM_FILE, rightAnim, 9.2F);
        float rightP = (time - rightSlashStartTime) / rightLen;
        boolean inRightSlash = rightP >= 0.0F && rightP < 1.0F;

        boolean curSwinging = player.swinging;
        int curSwingTime = player.swingTime;
        boolean newSwing = !inRightSlash && ((curSwinging && (!prevSwinging || curSwingTime < prevSwingTime))
                || (swingProcess > 0.001F && !prevSwinging));
        if (newSwing) {
            long diff = gameTime - lastSwingGameTime;
            comboIndex = (diff < 0L || diff > 36L) ? 0 : (comboIndex + 1) % 3;
            lastSwingGameTime = gameTime;
            animStartTime = time;
        }
        prevSwinging = curSwinging;
        prevSwingTime = curSwingTime;

        String leftAnim = switch (comboIndex) {
            case 1 -> WanYeGeckoAnimations.POMI_LEFT_1;
            case 2 -> WanYeGeckoAnimations.POMI_LEFT_2;
            default -> WanYeGeckoAnimations.POMI_LEFT_0;
        };
        float leftLen = WanYeGeckoAnimations.getLengthTicks(WanYeGeckoAnimations.POMI_ANIM_FILE, leftAnim, 7.2F);
        float customP = (time - animStartTime) / leftLen;
        boolean inSwing = !inRightSlash && customP >= 0.0F && customP < 1.0F;

        // 基础静持剑势
        float tx = 0.54F * s;
        float ty = -0.66F;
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

        if (inRightSlash) {
            WanYeGeckoAnimations.BoneSample sample = WanYeGeckoAnimations.sampleBoneNormalized(
                    WanYeGeckoAnimations.POMI_ANIM_FILE, rightAnim, "fp_blade", rightP);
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
                    WanYeGeckoAnimations.POMI_ANIM_FILE, leftAnim, "fp_blade", customP);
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
}
