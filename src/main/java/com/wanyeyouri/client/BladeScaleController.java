package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import static com.wanyeyouri.item.NirvanaSkillProfile.*;

/**
 * 「万业有日涅槃无枝」主/副手独立 3 阶巨剑形变弹簧插值器 + F5 第三人称史诗机位自动拉远控制器。
 *
 * <ul>
 *   <li>阶位 0（常态）：1.0×（~5 格巨刃），标准第三人称机位 4.0 格；</li>
 *   <li>阶位 1（巨刃解封）：2.65× 宽 / 3.10× 高（~15 格巨剑），平滑拉远至 12.5 格；</li>
 *   <li>阶位 2（全威力 · 天日真形）：5.50× 宽 / 7.20× 高（~36 格通天擎日巨剑！），平滑拉远至 28.0 格。</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class BladeScaleController {
    private static ClientLevel lastLevel;
    private static float prevMainStage = 0.0F, curMainStage = 0.0F, velMainStage = 0.0F;
    private static float prevOffStage = 0.0F, curOffStage = 0.0F, velOffStage = 0.0F;

    private static float prevCamDist = THIRD_PERSON_CAMERA_DIST[0];
    private static float curCamDist = THIRD_PERSON_CAMERA_DIST[0];

    /** 审图驱动瞬时锁阶（NaN 表示正常平滑模式）。 */
    private static float shotStageOverride = Float.NaN;

    private BladeScaleController() {
    }

    public static void resetState() {
        lastLevel = null;
        prevMainStage = curMainStage = velMainStage = 0.0F;
        prevOffStage = curOffStage = velOffStage = 0.0F;
        prevCamDist = curCamDist = THIRD_PERSON_CAMERA_DIST[0];
        shotStageOverride = Float.NaN;
    }

    /** 供 AutoShot 审图立即锁定至指定阶位（避免等待弹簧过渡）。 */
    public static void setInstantStageForShot(float stage) {
        shotStageOverride = stage;
        prevMainStage = curMainStage = stage;
        prevOffStage = curOffStage = stage;
        velMainStage = velOffStage = 0.0F;
        float dist = evalCameraDist(stage);
        prevCamDist = curCamDist = dist;
    }

    public static void clearShotOverride() {
        shotStageOverride = Float.NaN;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            resetState();
            return;
        }
        if (mc.level != lastLevel) {
            float keepShot = shotStageOverride;
            resetState();
            lastLevel = mc.level;
            shotStageOverride = keepShot;
        }
        if (mc.isPaused()) {
            return;
        }
        prevMainStage = curMainStage;
        prevOffStage = curOffStage;
        prevCamDist = curCamDist;

        if (!Float.isNaN(shotStageOverride)) {
            curMainStage = curOffStage = shotStageOverride;
            velMainStage = velOffStage = 0.0F;
            curCamDist = evalCameraDist(shotStageOverride);
            return;
        }

        float mainTarget = computeTargetStage(player, InteractionHand.MAIN_HAND);
        float offTarget = computeTargetStage(player, InteractionHand.OFF_HAND);
        float[] mainNext = stepSpring(curMainStage, velMainStage, mainTarget);
        curMainStage = mainNext[0];
        velMainStage = mainNext[1];
        float[] offNext = stepSpring(curOffStage, velOffStage, offTarget);
        curOffStage = offNext[0];
        velOffStage = offNext[1];

        // 仅在阶位 >= 1 的巨剑解封形态下拉远 F5 机位（常态蓄力不强行拉远影响瞄准手感）
        float camStage = Math.max(
                player.getMainHandItem().is(WanYeItems.blade()) && NirvanaBladeItem.getPowerStage(player.getMainHandItem()) > 0 ? curMainStage : 0.0F,
                player.getOffhandItem().is(WanYeItems.blade()) && NirvanaBladeItem.getPowerStage(player.getOffhandItem()) > 0 ? curOffStage : 0.0F);
        float targetCamDist = evalCameraDist(camStage);
        curCamDist = Mth.lerp(0.22F, curCamDist, targetCamDist);
        if (Math.abs(targetCamDist - curCamDist) < 0.02F) {
            curCamDist = targetCamDist;
        }
    }

    private static float computeTargetStage(LocalPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(WanYeItems.blade())) return 0.0F;
        float target = NirvanaBladeItem.getPowerStage(stack);
        if (player.isUsingItem() && player.getUsedItemHand() == hand && player.getUseItem().is(WanYeItems.blade())) {
            int used = player.getTicksUsingItem();
            if (used > NirvanaBladeItem.FULL_CHARGE_TICKS) {
                float over = Mth.clamp((used - NirvanaBladeItem.FULL_CHARGE_TICKS)
                        / (float) (NirvanaBladeItem.SUPER_CHARGE_TICKS - NirvanaBladeItem.FULL_CHARGE_TICKS), 0.0F, 1.0F);
                target += 0.36F * over * over;
            }
        }
        return target;
    }

    private static float[] stepSpring(float cur, float vel, float target) {
        float stiffness = target >= cur ? 0.24F : 0.30F;
        float damping = target >= cur ? 0.58F : 0.50F;
        vel = (vel + (target - cur) * stiffness) * damping;
        cur = Mth.clamp(cur + vel, 0.0F, 2.45F);
        if (Math.abs(target - cur) < 0.002F && Math.abs(vel) < 0.002F) {
            cur = target;
            vel = 0.0F;
        }
        return new float[]{cur, vel};
    }

    /** 第三人称 F5 机位自动拉远，确保巨刃解封 / 36 格通天巨剑完整尽收眼底！ */
    @SubscribeEvent
    public static void onCalculateCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        float smoothDist = Mth.lerp(partial, prevCamDist, curCamDist);
        if (smoothDist > event.getDistance()) {
            event.setDistance(smoothDist);
        }
    }

    /** 获取本地玩家指定手部平滑插值后的视觉阶位（支持双持不同阶位独立表现！）。 */
    public static float localHandVisualStage(InteractionHand hand, float partialTick) {
        if (!Float.isNaN(shotStageOverride)) return shotStageOverride;
        float val = hand == InteractionHand.MAIN_HAND
                ? Mth.lerp(partialTick, prevMainStage, curMainStage)
                : Mth.lerp(partialTick, prevOffStage, curOffStage);
        return Mth.clamp(val, 0.0F, 2.45F);
    }

    /**
     * 获取任意待渲染物品实例的有效视觉阶位：
     * <ul>
     *   <li>本地玩家主/副手：返回对应手部带弹簧回弹与超蓄膨胀的独立平滑阶位；</li>
     *   <li>其他玩家 / 盔甲架 / 掉落物：直接读取 ItemStack 持久化阶位。</li>
     * </ul>
     */
    public static float visualStageFor(ItemStack stack, ItemDisplayContext context, float partialTick) {
        if (context == ItemDisplayContext.GUI || context == ItemDisplayContext.FIXED) {
            return 0.0F;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean handCtx = context.firstPerson()
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        if (player != null && handCtx) {
            boolean rightCtx = context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                    || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            HumanoidArm mainArm = player.getMainArm();
            InteractionHand expectedHand = (rightCtx == (mainArm == HumanoidArm.RIGHT))
                    ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            if (context.firstPerson() || stack == player.getItemInHand(expectedHand)) {
                return localHandVisualStage(expectedHand, partialTick);
            }
        }
        return NirvanaBladeItem.getPowerStage(stack);
    }

    public static float worldScaleXZ(float stage) {
        return evalCurve(stage, BLADE_WORLD_SCALE_XZ, 1.35F);
    }

    public static float worldScaleY(float stage) {
        return evalCurve(stage, BLADE_WORLD_SCALE_Y, 1.85F);
    }

    public static float firstPersonScaleXZ(float stage) {
        return evalCurve(stage, BLADE_FP_SCALE_XZ, 0.26F);
    }

    public static float firstPersonScaleY(float stage) {
        return evalCurve(stage, BLADE_FP_SCALE_Y, 0.34F);
    }

    private static float evalCameraDist(float stage) {
        return evalCurve(Math.min(stage, 2.15F), THIRD_PERSON_CAMERA_DIST, 2.5F);
    }

    private static float evalCurve(float stage, float[] table, float overSlope) {
        float s = Math.max(0.0F, stage);
        if (s <= 1.0F) {
            return Mth.lerp(s, table[0], table[1]);
        }
        if (s <= 2.0F) {
            return Mth.lerp(s - 1.0F, table[1], table[2]);
        }
        return table[2] + (s - 2.0F) * overSlope;
    }
}
