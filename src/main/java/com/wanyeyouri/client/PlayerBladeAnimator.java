package com.wanyeyouri.client;

import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.item.PoMiBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「万业有日涅槃无枝」人物第三人称全身骨骼动作控制器（左键三段连斩 + 右键蓄力/突刺 + 潜行唤日 + 持剑傲立势！）。
 *
 * <p>同时驱动躯干扭转（{@code body.yRot / xRot}）、持剑臂与副手平衡臂的完整武打重剑动势，
 * 还原《日月同错》中万业横剑傲立、劈山断海、万业蜃楼瞬刺的压迫身姿！</p>
 */
public final class PlayerBladeAnimator {
    public static final int ACT_NONE = 0;
    public static final int ACT_SLASH_0 = 1;      // 左键 1 段：右上→左下重劈
    public static final int ACT_SLASH_1 = 2;      // 左键 2 段：左下→右上逆撩
    public static final int ACT_SLASH_2 = 3;      // 左键 3 段：双手举顶裂日纵斩
    public static final int ACT_MIRAGE_THRUST = 4;// 右键轻点：万业蜃楼极速突刺
    public static final int ACT_BEAM_FIRE = 5;    // 右键蓄满释放：日炎柱前冲爆发
    public static final int ACT_GREAT_SUN = 6;    // 潜行+右键：举剑指天唤大日

    private record ActionState(int action, float startTick, float duration) {}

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
        lastLevel = level;
    }

    /** 由网络特效包或审图场景触发人物全身动作。 */
    public static void triggerAction(int entityId, int action, float gameTime, float durationTicks) {
        updateLevel(Minecraft.getInstance().level);
        ACTIONS.put(entityId, new ActionState(action, gameTime, Math.max(6.0F, durationTicks)));
    }

    public static void applyPose(HumanoidModel<?> model, LivingEntity entity,
                                 float limbSwing, float limbSwingAmount, float ageInTicks,
                                 float netHeadYaw, float headPitch) {
        // 摄影棚展示盔甲架保留其精确设定姿态，仅对真人玩家/人形生物应用武打身法
        if (entity instanceof ArmorStand) {
            return;
        }
        boolean mainRight = entity.getMainArm() == HumanoidArm.RIGHT;
        boolean holdingNirvana = entity.getMainHandItem().is(WanYeItems.blade());
        boolean holdingPoMi = entity.getMainHandItem().is(WanYeItems.poMiBlade());
        if (!holdingNirvana && !holdingPoMi) {
            return;
        }
        updateLevel(Minecraft.getInstance().level);

        float s = mainRight ? 1.0F : -1.0F;
        var mainArm = mainRight ? model.rightArm : model.leftArm;
        var offArm = mainRight ? model.leftArm : model.rightArm;
        boolean holdingOff = entity.getOffhandItem().is(WanYeItems.blade())
                || entity.getOffhandItem().is(WanYeItems.poMiBlade());
        float headPitchRad = headPitch * ((float) Math.PI / 180.0F);
        float now = entity.level() != null ? entity.level().getGameTime() + (ageInTicks - entity.tickCount) : ageInTicks;

        // 1. 先检查是否处于瞬发技能/三段挥砍骨骼动作中（p < 0 说明切换了新世界，直接清理！）
        ActionState st = ACTIONS.get(entity.getId());
        if (st != null && st.action != ACT_NONE) {
            float p = (now - st.startTick) / st.duration;
            if (p >= 0.0F && p < 1.0F) {
                applyTriggeredAction(model, mainArm, holdingOff || st.action == ACT_SLASH_2 ? offArm : null,
                        s, st.action, p, headPitchRad);
                return;
            }
            ACTIONS.remove(entity.getId(), st);
        }

        // 2. 右键按住蓄力姿态（侧身蓄势、持剑臂前指瞄准、左手胸前结印护胸！）
        if (entity.isUsingItem() && entity.getUsedItemHand() == InteractionHand.MAIN_HAND
                && (entity.getUseItem().is(WanYeItems.blade()) || entity.getUseItem().is(WanYeItems.poMiBlade()))) {
            float fullTicks = entity.getUseItem().is(WanYeItems.poMiBlade())
                    ? (float) PoMiBladeItem.FULL_LANCE_TICKS
                    : (float) NirvanaBladeItem.FULL_CHARGE_TICKS;
            float charge = Mth.clamp(entity.getTicksUsingItem() / fullTicks, 0.0F, 1.0F);
            float c = easeOutCubic(charge);
            float tremor = charge > 0.4F ? 0.035F * (charge - 0.4F) * Mth.sin(ageInTicks * 2.6F) : 0.0F;

            model.body.yRot = 0.50F * c * s;
            model.body.xRot = -0.08F * c;

            mainArm.xRot = Mth.lerp(c, -0.35F, -1.48F + headPitchRad * 0.75F) + tremor;
            mainArm.yRot = Mth.lerp(c, -0.22F, -0.10F) * s;
            mainArm.zRot = Mth.lerp(c, 0.24F, 0.14F) * s;

            if (holdingOff) {
                offArm.xRot = Mth.lerp(c, -0.18F, -1.22F);
                offArm.yRot = Mth.lerp(c, 0.12F, 0.62F) * s;
                offArm.zRot = Mth.lerp(c, -0.22F, 0.18F) * s;
            }
            return;
        }

        // 3. 若客户端未收到 S2C 包但 entity.attackAnim > 0（纯本地轻挥兜底）
        if (entity.attackAnim > 0.001F && entity.swingingArm == InteractionHand.MAIN_HAND) {
            applyTriggeredAction(model, mainArm, holdingOff ? offArm : null,
                    s, ACT_SLASH_0, entity.attackAnim, headPitchRad);
            return;
        }

        // 4. 默认持剑傲立势（巨刃/全威力形态下自动昂剑指天、拓宽身架，让 15~36 格擎天巨剑傲然斜指苍穹而不拖地！）
        int powerStage = holdingNirvana ? NirvanaBladeItem.getPowerStage(entity.getMainHandItem()) : 0;
        float breath = Mth.sin(ageInTicks * 0.07F);
        float walkWeight = Mth.clamp(limbSwingAmount, 0.0F, 1.0F);
        float walkSwing = Mth.cos(limbSwing * 0.6662F) * 0.22F * walkWeight * (powerStage >= 2 ? 0.42F : 1.0F);

        float liftX = powerStage >= 2 ? -0.44F : (powerStage == 1 ? -0.24F : 0.0F);
        float heroBody = powerStage >= 2 ? 0.44F : (powerStage == 1 ? 0.34F : 0.22F);
        float heroZ = powerStage >= 2 ? 0.46F : (powerStage == 1 ? 0.36F : 0.28F);

        model.body.yRot = heroBody * s * (1.0F - 0.35F * walkWeight);
        mainArm.xRot = -0.34F + liftX + walkSwing + 0.03F * breath;
        mainArm.yRot = (-0.20F - 0.08F * powerStage) * s;
        mainArm.zRot = (heroZ + 0.025F * breath) * s;

        if (holdingOff) {
            offArm.xRot = -0.18F - walkSwing * 1.15F;
            offArm.yRot = 0.08F * s;
            offArm.zRot = -0.24F * s;
        } else if (powerStage >= 1) {
            // 非双持巨剑时左手沉稳护胸/蓄势平衡，强化扛起通天神兵的压迫剪影
            offArm.xRot = -0.52F - 0.16F * powerStage + 0.03F * breath;
            offArm.yRot = (0.38F + 0.12F * powerStage) * s;
            offArm.zRot = -0.32F * s;
        }
    }

    private static void applyTriggeredAction(HumanoidModel<?> model,
                                             ModelPart mainArm, @Nullable ModelPart offArm,
                                             float s, int action, float p, float headPitchRad) {
        switch (action) {
            case ACT_SLASH_0 -> {
                // 0 段：右上蓄势 → 扭腰破空斜劈至左下 → 沉稳回架
                float k;
                if (p < 0.16F) {
                    k = easeOutCubic(p / 0.16F);
                    model.body.yRot = 0.62F * k * s;
                    model.body.xRot = -0.06F * k;
                    mainArm.xRot = Mth.lerp(k, -0.34F, -2.32F);
                    mainArm.yRot = Mth.lerp(k, -0.20F, -0.45F) * s;
                    mainArm.zRot = Mth.lerp(k, 0.28F, 0.56F) * s;
                    if (offArm != null) {
                        offArm.xRot = Mth.lerp(k, -0.18F, -0.85F);
                        offArm.yRot = 0.35F * k * s;
                    }
                } else if (p < 0.48F) {
                    k = easeOutQuart((p - 0.16F) / 0.32F);
                    model.body.yRot = Mth.lerp(k, 0.62F, -0.82F) * s;
                    model.body.xRot = Mth.lerp(k, -0.06F, 0.22F);
                    mainArm.xRot = Mth.lerp(k, -2.32F, -0.18F);
                    mainArm.yRot = Mth.lerp(k, -0.45F, 0.92F) * s;
                    mainArm.zRot = Mth.lerp(k, 0.56F, -0.62F) * s;
                    if (offArm != null) {
                        offArm.xRot = Mth.lerp(k, -0.85F, 0.58F);
                        offArm.zRot = Mth.lerp(k, -0.20F, -0.68F) * s;
                    }
                } else {
                    k = easeInOutCubic((p - 0.48F) / 0.52F);
                    model.body.yRot = Mth.lerp(k, -0.82F, 0.22F) * s;
                    model.body.xRot = Mth.lerp(k, 0.22F, 0.0F);
                    mainArm.xRot = Mth.lerp(k, -0.18F, -0.34F);
                    mainArm.yRot = Mth.lerp(k, 0.92F, -0.20F) * s;
                    mainArm.zRot = Mth.lerp(k, -0.62F, 0.28F) * s;
                    if (offArm != null) {
                        offArm.xRot = Mth.lerp(k, 0.58F, -0.18F);
                        offArm.zRot = Mth.lerp(k, -0.68F, -0.24F) * s;
                    }
                }
            }
            case ACT_SLASH_1 -> {
                // 1 段：沉肩左下 → 爆发扭身逆撩高挑右上 → 回正
                float k;
                if (p < 0.15F) {
                    k = easeOutCubic(p / 0.15F);
                    model.body.yRot = -0.72F * k * s;
                    model.body.xRot = 0.14F * k;
                    mainArm.xRot = Mth.lerp(k, -0.34F, -0.22F);
                    mainArm.yRot = Mth.lerp(k, -0.20F, 0.82F) * s;
                    mainArm.zRot = Mth.lerp(k, 0.28F, -0.52F) * s;
                    if (offArm != null) {
                        offArm.xRot = 0.42F * k;
                    }
                } else if (p < 0.48F) {
                    k = easeOutQuart((p - 0.15F) / 0.33F);
                    model.body.yRot = Mth.lerp(k, -0.72F, 0.72F) * s;
                    model.body.xRot = Mth.lerp(k, 0.14F, -0.10F);
                    mainArm.xRot = Mth.lerp(k, -0.22F, -2.42F);
                    mainArm.yRot = Mth.lerp(k, 0.82F, -0.32F) * s;
                    mainArm.zRot = Mth.lerp(k, -0.52F, 0.54F) * s;
                    if (offArm != null) {
                        offArm.xRot = Mth.lerp(k, 0.42F, -0.92F);
                        offArm.zRot = Mth.lerp(k, -0.50F, -0.25F) * s;
                    }
                } else {
                    k = easeInOutCubic((p - 0.48F) / 0.52F);
                    model.body.yRot = Mth.lerp(k, 0.72F, 0.22F) * s;
                    model.body.xRot = Mth.lerp(k, -0.10F, 0.0F);
                    mainArm.xRot = Mth.lerp(k, -2.42F, -0.34F);
                    mainArm.yRot = Mth.lerp(k, -0.32F, -0.20F) * s;
                    mainArm.zRot = Mth.lerp(k, 0.54F, 0.28F) * s;
                    if (offArm != null) {
                        offArm.xRot = Mth.lerp(k, -0.92F, -0.18F);
                        offArm.zRot = Mth.lerp(k, -0.25F, -0.24F) * s;
                    }
                }
            }
            case ACT_SLASH_2 -> {
                // 2 段：双手高举巨剑过顶 → 全身前倾裂日纵劈 → 沉重回提
                float k;
                if (p < 0.20F) {
                    k = easeOutCubic(p / 0.20F);
                    model.body.xRot = -0.16F * k;
                    model.body.yRot = 0.10F * k * s;
                    mainArm.xRot = Mth.lerp(k, -0.34F, -2.86F);
                    mainArm.yRot = Mth.lerp(k, -0.20F, -0.30F) * s;
                    mainArm.zRot = Mth.lerp(k, 0.28F, 0.06F) * s;
                    offArm.xRot = Mth.lerp(k, -0.18F, -2.68F);
                    offArm.yRot = Mth.lerp(k, 0.08F, 0.52F) * s;
                    offArm.zRot = Mth.lerp(k, -0.24F, 0.12F) * s;
                } else if (p < 0.50F) {
                    k = easeOutQuart((p - 0.20F) / 0.30F);
                    model.body.xRot = Mth.lerp(k, -0.16F, 0.28F);
                    model.body.yRot = Mth.lerp(k, 0.10F, -0.18F) * s;
                    mainArm.xRot = Mth.lerp(k, -2.86F, -0.14F);
                    mainArm.yRot = Mth.lerp(k, -0.30F, 0.20F) * s;
                    offArm.xRot = Mth.lerp(k, -2.68F, -0.28F);
                    offArm.yRot = Mth.lerp(k, 0.52F, 0.42F) * s;
                } else {
                    k = easeInOutCubic((p - 0.50F) / 0.50F);
                    model.body.xRot = Mth.lerp(k, 0.28F, 0.0F);
                    model.body.yRot = Mth.lerp(k, -0.18F, 0.22F) * s;
                    mainArm.xRot = Mth.lerp(k, -0.14F, -0.34F);
                    mainArm.yRot = Mth.lerp(k, 0.20F, -0.20F) * s;
                    offArm.xRot = Mth.lerp(k, -0.28F, -0.18F);
                    offArm.yRot = Mth.lerp(k, 0.42F, 0.08F) * s;
                }
            }
            case ACT_MIRAGE_THRUST, ACT_BEAM_FIRE -> {
                // 右键「万业蜃楼突刺 / 日炎柱轰出」：爆发前踏直刺 + 左臂后甩平衡 + 干脆收势
                float env = p < 0.22F ? easeOutQuart(p / 0.22F) : (1.0F - easeInOutCubic((p - 0.22F) / 0.78F));
                model.body.xRot = 0.24F * env;
                model.body.yRot = Mth.lerp(env, 0.22F, -0.58F) * s;
                mainArm.xRot = Mth.lerp(env, -0.34F, -1.62F + headPitchRad * 0.7F);
                mainArm.yRot = Mth.lerp(env, -0.20F, 0.22F) * s;
                mainArm.zRot = Mth.lerp(env, 0.28F, 0.06F) * s;
                if (offArm != null) {
                    offArm.xRot = Mth.lerp(env, -0.18F, 0.72F);
                    offArm.zRot = Mth.lerp(env, -0.24F, -0.62F) * s;
                }
            }
            case ACT_GREAT_SUN -> {
                // 潜行+右键「此【日】」领域：巨刃直插苍穹、双臂大张傲视天地！
                float env = p < 0.28F ? easeOutCubic(p / 0.28F) : (1.0F - easeInOutCubic((p - 0.28F) / 0.72F));
                model.body.xRot = -0.14F * env;
                model.body.yRot = 0.28F * env * s;
                mainArm.xRot = Mth.lerp(env, -0.34F, -2.92F);
                mainArm.zRot = Mth.lerp(env, 0.28F, 0.22F) * s;
                if (offArm != null) {
                    offArm.xRot = Mth.lerp(env, -0.18F, -1.05F);
                    offArm.zRot = Mth.lerp(env, -0.24F, -0.78F) * s;
                }
            }
            default -> {}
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
