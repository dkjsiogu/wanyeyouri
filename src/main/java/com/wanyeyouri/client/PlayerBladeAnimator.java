package com.wanyeyouri.client;

import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GeckoLib 4.x 关键帧驱动人物第三人称全身骨骼动作控制器（躯干、双臂、双腿全联动！）。
 *
 * <ul>
 *   <li><b>万业有日右键 · 刺剑式</b>：蓄势时侧身拉剑平端 + 左手剑指瞄准；松手时弓步爆发直刺、后腿蹬地、左臂后甩平衡！</li>
 *   <li><b>破迷除信剑右键 · 挥砍动作</b>：150° 大幅腰身扭转横挥与回旋逆斩，与万业刺剑式泾渭分明！</li>
 *   <li><b>左键连斩 / 唤日 / 巨剑傲立</b>：全套由 GeckoLib 烘焙动画曲线驱动，走路时与步伐丝滑融合不打架。</li>
 * </ul>
 */
public final class PlayerBladeAnimator {
    public static final int ACT_NONE = 0;
    public static final int ACT_SLASH_0 = 1;
    public static final int ACT_SLASH_1 = 2;
    public static final int ACT_SLASH_2 = 3;
    public static final int ACT_MIRAGE_THRUST = 4;     // 万业右键：刺剑式瞬刺
    public static final int ACT_BEAM_FIRE = 5;         // 万业右键蓄满：刺剑式爆发贯日
    public static final int ACT_GREAT_SUN = 6;         // 万业潜行右键：举剑唤大日
    public static final int ACT_POMI_RIGHT_SLASH_0 = 7;// 破迷右键 1 式：广域断因横挥
    public static final int ACT_POMI_RIGHT_SLASH_1 = 8;// 破迷右键 2 式：回旋上撩逆斩

    private record ActionState(int action, boolean poMi, float startTick, float duration) {
    }

    private static final Map<Integer, ActionState> ACTIONS = new ConcurrentHashMap<>();
    private static ClientLevel lastLevel;

    private PlayerBladeAnimator() {
    }

    public static void clearAll() {
        ACTIONS.clear();
    }

    static void updateLevel(@Nullable ClientLevel level) {
        if (level == lastLevel) return;
        clearAll();
        BladeFirstPersonAnimator.updateLevel(level);
        PoMiFirstPersonAnimator.updateLevel(level);
        lastLevel = level;
    }

    public static void triggerAction(int entityId, int action, float gameTime, float durationTicks) {
        triggerAction(entityId, action, action == ACT_POMI_RIGHT_SLASH_0 || action == ACT_POMI_RIGHT_SLASH_1,
                gameTime, durationTicks);
    }

    public static void triggerAction(int entityId, int action, boolean poMi, float gameTime, float durationTicks) {
        updateLevel(Minecraft.getInstance().level);
        ACTIONS.put(entityId, new ActionState(action, poMi, gameTime, Math.max(6.0F, durationTicks)));
    }

    /**
     * 返回实体当前万业右键「刺剑式」平端/突刺融合权重（0..1），
     * 供 {@link BladeItemRenderer} 在第三人称手部空间将剑尖水平压平直指正前方！
     */
    public static float getThrustBlend(int entityId, float time, float charge01) {
        float blend = charge01 > 0.001F ? Mth.clamp(charge01 * 1.15F, 0.0F, 0.92F) : 0.0F;
        ActionState st = ACTIONS.get(entityId);
        if (st != null && (st.action == ACT_MIRAGE_THRUST || st.action == ACT_BEAM_FIRE)) {
            float p = (time - st.startTick) / st.duration;
            if (p >= 0.0F && p < 1.0F) {
                float lunge = p < 0.16F ? (p / 0.16F)
                        : (p < 0.62F ? 1.0F : 1.0F - (p - 0.62F) / 0.38F);
                blend = Math.max(blend, Mth.clamp(lunge, 0.0F, 1.0F));
            }
        }
        return blend;
    }

    public static void applyPose(HumanoidModel<?> model, LivingEntity entity,
                                 float limbSwing, float limbSwingAmount, float ageInTicks,
                                 float netHeadYaw, float headPitch) {
        // P1-21: 原版 HumanoidModel.setupAnim 不会清零 body.zRot，先归零避免共享模型把躯干侧倾泄漏给普通玩家！
        model.body.zRot = 0.0F;
        if (entity instanceof ArmorStand) return;
        boolean mainNirvana = entity.getMainHandItem().is(WanYeItems.blade());
        boolean mainPoMi = entity.getMainHandItem().is(WanYeItems.poMiBlade());
        boolean offNirvana = !mainNirvana && !mainPoMi && entity.getOffhandItem().is(WanYeItems.blade());
        boolean offPoMi = !mainNirvana && !mainPoMi && !offNirvana && entity.getOffhandItem().is(WanYeItems.poMiBlade());
        boolean holdingNirvana = mainNirvana || offNirvana;
        boolean holdingPoMi = mainPoMi || offPoMi;
        if (!holdingNirvana && !holdingPoMi) return;
        updateLevel(Minecraft.getInstance().level);

        InteractionHand activeHand = (mainNirvana || mainPoMi) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        boolean weaponRight = (activeHand == InteractionHand.MAIN_HAND)
                ? (entity.getMainArm() == HumanoidArm.RIGHT)
                : (entity.getMainArm() != HumanoidArm.RIGHT);
        float s = weaponRight ? 1.0F : -1.0F;
        ModelPart mainArm = weaponRight ? model.rightArm : model.leftArm;
        ModelPart offArm = weaponRight ? model.leftArm : model.rightArm;
        ModelPart frontLeg = weaponRight ? model.rightLeg : model.leftLeg;
        ModelPart backLeg = weaponRight ? model.leftLeg : model.rightLeg;
        boolean holdingOff = activeHand == InteractionHand.MAIN_HAND
                && (entity.getOffhandItem().is(WanYeItems.blade()) || entity.getOffhandItem().is(WanYeItems.poMiBlade()));
        float headPitchRad = headPitch * Mth.DEG_TO_RAD;
        float walkWeight = Mth.clamp(limbSwingAmount, 0.0F, 1.0F);
        float now = entity.level() != null ? entity.level().getGameTime() + (ageInTicks - entity.tickCount) : ageInTicks;

        // 1. 瞬发动作 / 刺剑式 / 破迷右键挥砍 / 三段连斩（优先采样 GeckoLib 全身骨骼曲线！）
        ActionState st = ACTIONS.get(entity.getId());
        if (st != null && st.action != ACT_NONE) {
            float p = (now - st.startTick) / st.duration;
            if (p >= 0.0F && p < 1.0F) {
                applyGeckoActionPose(model, mainArm, offArm, frontLeg, backLeg, s, st.action,
                        st.poMi || holdingPoMi, p, headPitchRad, walkWeight);
                return;
            }
            ACTIONS.remove(entity.getId(), st);
        }

        // 2. 万业有日右键按住蓄势「刺剑式」（兼容主/副手：侧身沉腰、持刃平端蓄势、副手剑指前指瞄准！）
        if (holdingNirvana && entity.isUsingItem()
                && entity.getUsedItemHand() == activeHand
                && entity.getUseItem().is(WanYeItems.blade())) {
            float charge = Mth.clamp(entity.getTicksUsingItem() / 12.0F, 0.0F, 1.0F);
            float tremor = entity.getTicksUsingItem() > 10 ? 0.032F * Mth.sin(ageInTicks * 2.8F) : 0.0F;
            boolean applied = applyGeckoPoseDirect(
                    WanYeGeckoAnimations.NIRVANA_ANIM_FILE, WanYeGeckoAnimations.NIRVANA_THRUST_CHARGE,
                    charge, model, mainArm, offArm, frontLeg, backLeg, s, headPitchRad * 0.72F, walkWeight);
            if (!applied) {
                model.body.yRot = 0.78F * charge * s;
                model.body.xRot = 0.14F * charge;
                mainArm.xRot = Mth.lerp(charge, -0.34F, -1.24F + headPitchRad * 0.72F);
                mainArm.yRot = -0.68F * charge * s;
                mainArm.zRot = 0.48F * charge * s;
                offArm.xRot = Mth.lerp(charge, -0.22F, -1.60F + headPitchRad * 0.6F);
                offArm.yRot = 0.52F * charge * s;
            }
            mainArm.xRot += tremor;
            return;
        }

        // 3. 本地轻挥兜底
        if (entity.attackAnim > 0.001F && entity.swingingArm == activeHand) {
            applyGeckoActionPose(model, mainArm, offArm, frontLeg, backLeg, s,
                    ACT_SLASH_0, holdingPoMi, entity.attackAnim, headPitchRad, walkWeight);
            return;
        }

        // 4. 默认持剑傲立势（区分万业重刃/巨剑 与 破迷轻灵细剑姿态）
        int powerStage = holdingNirvana ? NirvanaBladeItem.getPowerStage(entity.getItemInHand(activeHand)) : 0;
        float breath = Mth.sin(ageInTicks * 0.075F);
        float walkSwing = Mth.cos(limbSwing * 0.6662F) * 0.22F * walkWeight * (powerStage >= 2 ? 0.42F : 1.0F);

        if (holdingPoMi) {
            model.body.yRot = 0.18F * s * (1.0F - 0.4F * walkWeight);
            mainArm.xRot = -0.28F + walkSwing + 0.035F * breath;
            mainArm.yRot = -0.16F * s;
            mainArm.zRot = (0.20F + 0.025F * breath) * s;
            if (!holdingOff) {
                offArm.xRot = -0.24F - walkSwing * 0.9F + 0.025F * breath;
                offArm.yRot = 0.14F * s;
                offArm.zRot = -0.22F * s;
            }
            return;
        }

        float liftX = powerStage >= 2 ? -0.18F : (powerStage == 1 ? -0.10F : 0.0F);
        float heroBody = powerStage >= 2 ? 0.34F : (powerStage == 1 ? 0.28F : 0.22F);
        float heroZ = powerStage >= 2 ? 0.36F : (powerStage == 1 ? 0.32F : 0.28F);

        model.body.yRot = heroBody * s * (1.0F - 0.35F * walkWeight);
        mainArm.xRot = -0.34F + liftX + walkSwing + 0.03F * breath;
        mainArm.yRot = (-0.20F - 0.08F * powerStage) * s;
        mainArm.zRot = (heroZ + 0.025F * breath) * s;

        if (holdingOff) {
            offArm.xRot = -0.18F - walkSwing * 1.15F;
            offArm.yRot = 0.08F * s;
            offArm.zRot = -0.24F * s;
        } else if (powerStage >= 1) {
            offArm.xRot = -0.52F - 0.16F * powerStage + 0.03F * breath;
            offArm.yRot = (0.38F + 0.12F * powerStage) * s;
            offArm.zRot = -0.32F * s;
        }
    }

    private static void applyGeckoActionPose(HumanoidModel<?> model,
                                             ModelPart mainArm, ModelPart offArm,
                                             ModelPart frontLeg, ModelPart backLeg,
                                             float s, int action, boolean poMi, float p,
                                             float headPitchRad, float walkWeight) {
        ResourceLocation file = poMi ? WanYeGeckoAnimations.POMI_ANIM_FILE : WanYeGeckoAnimations.NIRVANA_ANIM_FILE;
        String anim = switch (action) {
            case ACT_SLASH_0 -> poMi ? WanYeGeckoAnimations.POMI_LEFT_0 : WanYeGeckoAnimations.NIRVANA_SLASH_0;
            case ACT_SLASH_1 -> poMi ? WanYeGeckoAnimations.POMI_LEFT_1 : WanYeGeckoAnimations.NIRVANA_SLASH_1;
            case ACT_SLASH_2 -> poMi ? WanYeGeckoAnimations.POMI_LEFT_2 : WanYeGeckoAnimations.NIRVANA_SLASH_2;
            case ACT_MIRAGE_THRUST, ACT_BEAM_FIRE -> {
                file = WanYeGeckoAnimations.NIRVANA_ANIM_FILE;
                yield WanYeGeckoAnimations.NIRVANA_THRUST_LUNGE;
            }
            case ACT_GREAT_SUN -> {
                file = WanYeGeckoAnimations.NIRVANA_ANIM_FILE;
                yield WanYeGeckoAnimations.NIRVANA_GREAT_SUN;
            }
            case ACT_POMI_RIGHT_SLASH_0 -> {
                file = WanYeGeckoAnimations.POMI_ANIM_FILE;
                yield WanYeGeckoAnimations.POMI_RIGHT_SLASH_0;
            }
            case ACT_POMI_RIGHT_SLASH_1 -> {
                file = WanYeGeckoAnimations.POMI_ANIM_FILE;
                yield WanYeGeckoAnimations.POMI_RIGHT_SLASH_1;
            }
            default -> WanYeGeckoAnimations.NIRVANA_SLASH_0;
        };

        float pitchFollow = (action == ACT_MIRAGE_THRUST || action == ACT_BEAM_FIRE) ? headPitchRad * 0.72F : 0.0F;
        if (applyGeckoPoseDirect(file, anim, p, model, mainArm, offArm, frontLeg, backLeg, s, pitchFollow, walkWeight)) {
            return;
        }
        // 安全兜底（资源尚未加载前保持基础动作不空帧）
        float env = p < 0.25F ? (p / 0.25F) : (1.0F - (p - 0.25F) / 0.75F);
        model.body.yRot = Mth.lerp(env, 0.22F, -0.68F) * s;
        mainArm.xRot = Mth.lerp(env, -0.34F, -1.62F + pitchFollow);
    }

    private static boolean applyGeckoPoseDirect(ResourceLocation file, String animName, float progress,
                                                HumanoidModel<?> model,
                                                ModelPart mainArm, ModelPart offArm,
                                                ModelPart frontLeg, ModelPart backLeg,
                                                float s, float armPitchOffset, float walkWeight) {
        WanYeGeckoAnimations.BoneSample torso = WanYeGeckoAnimations.sampleBoneNormalized(file, animName, "torso", progress);
        WanYeGeckoAnimations.BoneSample rArm = WanYeGeckoAnimations.sampleBoneNormalized(file, animName, "right_arm", progress);
        if (torso == null && rArm == null) return false;

        if (torso != null) {
            model.body.xRot = torso.rxRad();
            model.body.yRot = torso.ryRad() * s;
            model.body.zRot = torso.rzRad() * s;
        }
        if (rArm != null) {
            mainArm.xRot = rArm.rxRad() + armPitchOffset;
            mainArm.yRot = rArm.ryRad() * s;
            mainArm.zRot = rArm.rzRad() * s;
        }
        WanYeGeckoAnimations.BoneSample lArm = WanYeGeckoAnimations.sampleBoneNormalized(file, animName, "left_arm", progress);
        if (lArm != null) {
            offArm.xRot = lArm.rxRad();
            offArm.yRot = lArm.ryRad() * s;
            offArm.zRot = lArm.rzRad() * s;
        }
        // 腿部武打弓步：静止/慢行时完全展现弓步蹬地，奔跑时与原版步伐平滑混合
        float stanceBlend = 1.0F - 0.55F * walkWeight;
        WanYeGeckoAnimations.BoneSample rLeg = WanYeGeckoAnimations.sampleBoneNormalized(file, animName, "right_leg", progress);
        if (rLeg != null) {
            frontLeg.xRot = Mth.lerp(stanceBlend, frontLeg.xRot, rLeg.rxRad());
            frontLeg.yRot = Mth.lerp(stanceBlend, frontLeg.yRot, rLeg.ryRad() * s);
            frontLeg.zRot = Mth.lerp(stanceBlend, frontLeg.zRot, rLeg.rzRad() * s);
        }
        WanYeGeckoAnimations.BoneSample lLeg = WanYeGeckoAnimations.sampleBoneNormalized(file, animName, "left_leg", progress);
        if (lLeg != null) {
            backLeg.xRot = Mth.lerp(stanceBlend, backLeg.xRot, lLeg.rxRad());
            backLeg.yRot = Mth.lerp(stanceBlend, backLeg.yRot, lLeg.ryRad() * s);
            backLeg.zRot = Mth.lerp(stanceBlend, backLeg.zRot, lLeg.rzRad() * s);
        }
        return true;
    }
}
