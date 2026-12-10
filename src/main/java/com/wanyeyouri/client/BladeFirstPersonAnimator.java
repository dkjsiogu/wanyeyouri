package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 「万业有日涅槃无枝」第一人称重刃身法与三段连斩动画控制器（v2.2）。
 *
 * <p>核心原则：第一人称下握把始终稳稳锚定在画面右下缘之外（如同真实右手紧握），绝不出现"刀柄根须悬空漂浮"的穿帮感！</p>
 * <ul>
 *   <li><b>静持持刀势</b>：焦黑护手自右下缘探出，绯红流火木干斜向前探 26°，纯白捧日枝笼与万业【日】优雅落在右侧黄金三分位；</li>
 *   <li><b>三段重刃连斩</b>：独立 9-tick 丝滑时钟驱动——0 段右上→左下满屏斜劈、1 段左下→右上爆发逆撩、2 段举顶裂日纵斩；</li>
 *   <li><b>右键蓄力势</b>：刀身沉腕前指 56°，纯白日轮直指准心方向并带炽热高频共鸣震颤，松手带利落后坐反馈。</li>
 * </ul>
 */
public final class BladeFirstPersonAnimator {
    private static Level lastLevel;
    private static int comboIndex = 0;
    private static boolean prevSwinging = false;
    private static int prevSwingTime = 99;
    private static long lastSwingGameTime = -1000L;
    private static float animStartTime = -1000.0F;
    private static final float SWING_DURATION_TICKS = 9.0F;

    private static boolean wasCharging = false;
    private static float releaseRecoil = 0.0F;
    private static long lastRecoilUpdateTime = -1L;

    private BladeFirstPersonAnimator() {
    }

    static void updateLevel(Level level) {
        if (level != lastLevel) {
            resetState();
            lastLevel = level;
        }
    }

    /** 切换存档或退出世界时彻底清零客户端动画时钟，防止跨世界时间回退错乱。 */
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

    /** 允许审图驱动指定下一击连斩序号并清零动画时钟。 */
    public static void setComboForShot(int combo) {
        comboIndex = Math.floorMod(combo, 3);
        prevSwinging = false;
        prevSwingTime = 99;
        animStartTime = -1000.0F;
        lastSwingGameTime = -1000L;
    }

    /**
     * 执行完整的第一人称持刃、三段连斩与蓄力变换（返回 {@code true} 完全接管原版手部变换）。
     */
    public static boolean apply(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                ItemStack stack, float partialTick, float equipProcess,
                                float swingProcess) {
        updateLevel(player.level());
        float s = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        long gameTime = player.level().getGameTime();
        float time = gameTime + partialTick;

        // 切存档保护：若新世界 gameTime 小于旧时间戳，立刻归零时钟
        if (gameTime < lastSwingGameTime || time < animStartTime) {
            lastSwingGameTime = -1000L;
            animStartTime = -1000.0F;
        }
        if (gameTime < lastRecoilUpdateTime) {
            lastRecoilUpdateTime = -1L;
            releaseRecoil = 0.0F;
        }

        // 1. 零延迟侦测新一次挥砍（player.swinging 置 true 或 swingTime 重置回 <=0 瞬间立即启动！）
        boolean curSwinging = player.swinging;
        int curSwingTime = player.swingTime;
        boolean newSwing = (curSwinging && (!prevSwinging || curSwingTime < prevSwingTime))
                || (swingProcess > 0.001F && !prevSwinging);
        if (newSwing) {
            long diff = gameTime - lastSwingGameTime;
            if (diff < 0L || diff > 42L) {
                comboIndex = 0;
            } else {
                comboIndex = (comboIndex + 1) % 3;
            }
            lastSwingGameTime = gameTime;
            animStartTime = time;
        }
        prevSwinging = curSwinging;
        prevSwingTime = curSwingTime;

        float customSwingP = (time - animStartTime) / SWING_DURATION_TICKS;
        boolean inSwing = customSwingP >= 0.0F && customSwingP < 1.0F;

        // 2. 侦测右键蓄力（含超级大蓄二段共鸣）与释放后坐力
        boolean charging = player.isUsingItem()
                && player.getUseItem().is(WanYeItems.blade())
                && player.getUsedItemHand() == (arm == player.getMainArm()
                        ? net.minecraft.world.InteractionHand.MAIN_HAND
                        : net.minecraft.world.InteractionHand.OFF_HAND);
        float charge = 0.0F;
        float superCharge = 0.0F;
        if (charging) {
            float used = player.getTicksUsingItem() + partialTick;
            charge = Mth.clamp(used / (float) NirvanaBladeItem.FULL_CHARGE_TICKS, 0.0F, 1.0F);
            superCharge = Mth.clamp((used - NirvanaBladeItem.FULL_CHARGE_TICKS)
                    / (float) (NirvanaBladeItem.SUPER_CHARGE_TICKS - NirvanaBladeItem.FULL_CHARGE_TICKS), 0.0F, 1.0F);
            wasCharging = true;
        } else if (wasCharging) {
            releaseRecoil = 1.0F;
            wasCharging = false;
        }
        if (lastRecoilUpdateTime != gameTime) {
            releaseRecoil = Math.max(0.0F, releaseRecoil - 0.14F);
            lastRecoilUpdateTime = gameTime;
        }

        // 3. 加大加长后的终极巨刃构图（scale=[0.42,0.50,0.42]）：握把稳锚底缘之外，
        // 巨剑/全威力形态下按当前渲染手部独立读取平滑阶位并向前下方宏伟推远，让 36 格擎天巨剑斜刺苍穹的同时保持准心绝对通透！
        net.minecraft.world.InteractionHand renderHand = (arm == player.getMainArm())
                ? net.minecraft.world.InteractionHand.MAIN_HAND
                : net.minecraft.world.InteractionHand.OFF_HAND;
        float visStage = BladeScaleController.localHandVisualStage(renderHand, partialTick);
        float p1 = Mth.clamp(visStage, 0.0F, 1.0F);
        float p2 = Mth.clamp(visStage - 1.0F, 0.0F, 1.4F);

        float tx = (0.66F + 0.20F * p1 + 0.24F * p2) * s;
        float ty = -0.88F - 0.28F * p1 - 0.38F * p2;
        float tz = -1.10F - 0.16F * p1 - 0.16F * p2;
        float rx = -34.0F - 3.0F * p1 - 3.5F * p2;        // 仅微推远 29% 而缩放 3.05×，让第一人称巨剑压迫感暴涨 2.3× 却绝不遮挡准心！
        float ry = (-26.0F + 2.0F * p1 + 2.5F * p2) * s;  // 3/4 转向镜头，立体枝笼与巨大旋转【日】轮极具冲击力
        float rz = (18.0F + 1.5F * p1 + 1.5F * p2) * s;

        // 全威力巨剑自带沉重炽热嗡鸣微震
        if (visStage > 0.2F) {
            float hum = Mth.clamp((visStage - 0.2F) / 1.8F, 0.0F, 1.0F);
            tx += 0.0045F * hum * Mth.sin(time * 2.1F) * s;
            ty += 0.0035F * hum * Mth.cos(time * 2.4F);
        }

        // 切刀取出缓入（从下方沉稳提起）
        float equipDrop = equipProcess * equipProcess;
        ty -= 0.42F * equipDrop;
        rx += 20.0F * equipDrop;

        // 沉重呼吸与行走步伐惯性
        float breath = Mth.sin(time * 0.075F);
        float walkSpeed = Mth.lerp(partialTick, player.walkDistO, player.walkDist);
        float moveAmt = Mth.clamp((float) player.getDeltaMovement().horizontalDistance() * 4.5F, 0.0F, 1.0F);
        ty += 0.008F * breath - 0.014F * Math.abs(Mth.sin(walkSpeed * (float) Math.PI)) * moveAmt;
        tx += 0.012F * Mth.cos(walkSpeed * (float) Math.PI) * moveAmt * s;
        rx += 0.85F * breath;
        rz += 0.65F * Mth.cos(time * 0.06F) * s;

        // 4. 三段重刃连斩（握把绕肩下弧线挥动，刀锋满屏破空横扫！）
        if (inSwing) {
            float[] d = evalComboSwing(comboIndex, customSwingP);
            tx += d[0] * s;
            ty += d[1];
            tz += d[2];
            rx += d[3];
            ry += d[4] * s;
            rz += d[5] * s;
        }

        // 5. 右键蓄力「日炎 / 超级大蓄」：沉腕前指，进入超级大蓄后震颤加剧、刃势拉满！
        if (charge > 0.001F) {
            float c = easeOutCubic(charge);
            float sc = easeOutCubic(superCharge);
            tx += (-0.22F * c - 0.06F * sc) * s;
            ty += 0.02F * c + 0.03F * sc;
            tz += -0.06F * c - 0.08F * sc;
            rx += -34.0F * c - 8.0F * sc;
            ry += (16.0F * c + 5.0F * sc) * s;
            rz += (8.0F * c + 4.0F * sc) * s;

            if (charge > 0.35F) {
                float vib = (charge - 0.35F) / 0.65F + superCharge * 1.15F;
                tx += 0.009F * vib * Mth.sin(time * 2.9F);
                ty += 0.007F * vib * Mth.cos(time * 3.4F);
            }
        }

        // 6. 释放光柱瞬间后坐回弹
        if (releaseRecoil > 0.001F) {
            float rec = releaseRecoil * releaseRecoil;
            tz += 0.22F * rec;
            ty += 0.04F * rec;
            rx += 24.0F * rec;
        }

        pose.translate(tx, ty, tz);
        pose.mulPose(Axis.YP.rotationDegrees(ry));
        pose.mulPose(Axis.XP.rotationDegrees(rx));
        pose.mulPose(Axis.ZP.rotationDegrees(rz));
        return true;
    }

    private static float[] evalComboSwing(int combo, float p) {
        return switch (combo) {
            case 1 -> evalRisingSlash(p);
            case 2 -> evalOverheadSlam(p);
            default -> evalDiagonalCleave(p);
        };
    }

    /** 0 段「涅槃斜劈」：右上沉肩蓄势 → 刀锋爆发横扫全屏至左下 → 沉稳回架。 */
    private static float[] evalDiagonalCleave(float p) {
        if (p < 0.10F) {
            float t = easeOutCubic(p / 0.10F);
            return new float[]{
                    0.18F * t, 0.08F * t, 0.08F * t,
                    16.0F * t, -18.0F * t, -28.0F * t
            };
        } else if (p < 0.42F) {
            float t = easeOutQuart((p - 0.10F) / 0.32F);
            return new float[]{
                    Mth.lerp(t, 0.18F, -0.66F),
                    Mth.lerp(t, 0.08F, -0.10F),
                    Mth.lerp(t, 0.08F, -0.14F),
                    Mth.lerp(t, 16.0F, -38.0F),
                    Mth.lerp(t, -18.0F, 48.0F),
                    Mth.lerp(t, -28.0F, 56.0F)
            };
        } else {
            float t = easeInOutCubic((p - 0.42F) / 0.58F);
            float dip = Mth.sin(Math.min(1.0F, t * 2.5F) * (float) Math.PI) * 0.05F;
            return new float[]{
                    Mth.lerp(t, -0.66F, 0.0F),
                    Mth.lerp(t, -0.10F, 0.0F) - dip,
                    Mth.lerp(t, -0.14F, 0.0F),
                    Mth.lerp(t, -38.0F, 0.0F),
                    Mth.lerp(t, 48.0F, 0.0F),
                    Mth.lerp(t, 56.0F, 0.0F)
            };
        }
    }

    /** 1 段「焚枝逆撩」：左下潜锋 → 斜向爆发逆撩穿屏至右上 → 优雅收势。 */
    private static float[] evalRisingSlash(float p) {
        if (p < 0.10F) {
            float t = easeOutCubic(p / 0.10F);
            return new float[]{
                    -0.72F * t, -0.16F * t, -0.12F * t,
                    -38.0F * t, 52.0F * t, 64.0F * t
            };
        } else if (p < 0.42F) {
            float t = easeOutQuart((p - 0.10F) / 0.32F);
            return new float[]{
                    Mth.lerp(t, -0.72F, 0.22F),
                    Mth.lerp(t, -0.16F, 0.04F),
                    Mth.lerp(t, -0.12F, -0.12F),
                    Mth.lerp(t, -38.0F, -4.0F),
                    Mth.lerp(t, 52.0F, -26.0F),
                    Mth.lerp(t, 64.0F, -38.0F)
            };
        } else {
            float t = easeInOutCubic((p - 0.42F) / 0.58F);
            return new float[]{
                    Mth.lerp(t, 0.22F, 0.0F),
                    Mth.lerp(t, 0.04F, 0.0F),
                    Mth.lerp(t, -0.12F, 0.0F),
                    Mth.lerp(t, -4.0F, 0.0F),
                    Mth.lerp(t, -26.0F, 0.0F),
                    Mth.lerp(t, -38.0F, 0.0F)
            };
        }
    }

    /** 2 段「裂日纵斩」：举刀蓄势 → 中轴直劈压碎准心 → 沉重回拉。 */
    private static float[] evalOverheadSlam(float p) {
        if (p < 0.14F) {
            float t = easeOutCubic(p / 0.14F);
            return new float[]{
                    -0.30F * t, 0.16F * t, 0.06F * t,
                    28.0F * t, 18.0F * t, 14.0F * t
            };
        } else if (p < 0.44F) {
            float t = easeOutQuart((p - 0.14F) / 0.30F);
            return new float[]{
                    Mth.lerp(t, -0.30F, -0.44F),
                    Mth.lerp(t, 0.16F, -0.26F),
                    Mth.lerp(t, 0.06F, -0.22F),
                    Mth.lerp(t, 28.0F, -72.0F),
                    Mth.lerp(t, 18.0F, 22.0F),
                    Mth.lerp(t, 14.0F, 12.0F)
            };
        } else {
            float t = easeInOutCubic((p - 0.44F) / 0.56F);
            float bounce = Mth.sin(Math.min(1.0F, t * 3.0F) * (float) Math.PI) * 5.0F;
            return new float[]{
                    Mth.lerp(t, -0.44F, 0.0F),
                    Mth.lerp(t, -0.26F, 0.0F),
                    Mth.lerp(t, -0.22F, 0.0F),
                    Mth.lerp(t, -72.0F, 0.0F) + bounce,
                    Mth.lerp(t, 22.0F, 0.0F),
                    Mth.lerp(t, 12.0F, 0.0F)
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
