package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.loading.object.BakedAnimations;

import java.util.List;

/**
 * GeckoLib 4.x 关键帧骨骼动画采样桥梁。
 *
 * <p>直接读取 {@link GeckoLibCache#getBakedAnimations()} 烘焙的 {@code *.animation.json} 关键帧曲线
 * （含 {@link EasingType#EASE_OUT_EXPO}、{@link EasingType#EASE_OUT_BACK} 等全套缓动），
 * 同步驱动第一人称持刃变换与第三人称全身骨骼（躯干、双臂、双腿）的丝滑武打身法，
 * 同时 100% 保留万业/破迷自研 3D 发光着色器与 36 格擎天巨剑网格。</p>
 */
public final class WanYeGeckoAnimations {
    public static final ResourceLocation NIRVANA_ANIM_FILE =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "animations/item/wan_ye_you_ri.animation.json");
    public static final ResourceLocation POMI_ANIM_FILE =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "animations/item/po_mi_chu_xin.animation.json");

    public static final String NIRVANA_SLASH_0 = "nirvana_slash_0";
    public static final String NIRVANA_SLASH_1 = "nirvana_slash_1";
    public static final String NIRVANA_SLASH_2 = "nirvana_slash_2";
    public static final String NIRVANA_THRUST_CHARGE = "nirvana_thrust_charge";
    public static final String NIRVANA_THRUST_LUNGE = "nirvana_thrust_lunge";
    public static final String NIRVANA_GREAT_SUN = "nirvana_great_sun";

    public static final String POMI_LEFT_0 = "pomi_left_0";
    public static final String POMI_LEFT_1 = "pomi_left_1";
    public static final String POMI_LEFT_2 = "pomi_left_2";
    public static final String POMI_RIGHT_SLASH_0 = "pomi_right_slash_0";
    public static final String POMI_RIGHT_SLASH_1 = "pomi_right_slash_1";

    /** 单骨骼采样结果：位移为原始单位，旋转为 Minecraft 惯例弧度（已消除 GeckoLib Bedrock X/Y 取反）。 */
    public record BoneSample(float px, float py, float pz, float rxRad, float ryRad, float rzRad) {
        public static final BoneSample ZERO = new BoneSample(0, 0, 0, 0, 0, 0);

        public float rxDeg() {
            return rxRad * Mth.RAD_TO_DEG;
        }

        public float ryDeg() {
            return ryRad * Mth.RAD_TO_DEG;
        }

        public float rzDeg() {
            return rzRad * Mth.RAD_TO_DEG;
        }
    }

    private WanYeGeckoAnimations() {
    }

    /** 检查两套核心 GeckoLib 动画资产是否均已由 GeckoLibCache 成功加载烘焙。 */
    public static boolean areAnimationsLoaded() {
        var map = GeckoLibCache.getBakedAnimations();
        if (map == null) return false;
        BakedAnimations n = map.get(NIRVANA_ANIM_FILE);
        BakedAnimations p = map.get(POMI_ANIM_FILE);
        return n != null && n.getAnimation(NIRVANA_THRUST_LUNGE) != null
                && p != null && p.getAnimation(POMI_RIGHT_SLASH_0) != null;
    }

    @Nullable
    public static Animation getAnimation(ResourceLocation animFile, String animName) {
        var map = GeckoLibCache.getBakedAnimations();
        if (map == null) return null;
        BakedAnimations baked = map.get(animFile);
        return baked == null ? null : baked.getAnimation(animName);
    }

    /** 返回动画总长度（单位：tick，若未就绪返回默认回退长度）。 */
    public static float getLengthTicks(ResourceLocation animFile, String animName, float fallbackTicks) {
        Animation anim = getAnimation(animFile, animName);
        return (anim != null && anim.length() > 0.01) ? (float) anim.length() : fallbackTicks;
    }

    /**
     * 在指定归一化进度 {@code progress01}（0..1）采样某骨骼的位移与旋转。
     * 若资源尚未重载完成或不含该骨骼，返回 {@code null} 以便调用方安全兜底。
     */
    @Nullable
    public static BoneSample sampleBoneNormalized(ResourceLocation animFile, String animName,
                                                  String boneName, float progress01) {
        Animation anim = getAnimation(animFile, animName);
        if (anim == null || anim.length() <= 0.001) return null;
        double tick = Mth.clamp(progress01, 0.0F, 1.0F) * anim.length();
        return sampleBoneAtTick(anim, boneName, tick);
    }

    @Nullable
    public static BoneSample sampleBoneAtTick(ResourceLocation animFile, String animName,
                                              String boneName, double tick) {
        Animation anim = getAnimation(animFile, animName);
        if (anim == null) return null;
        double clamped = Math.max(0.0, Math.min(tick, anim.length()));
        return sampleBoneAtTick(anim, boneName, clamped);
    }

    @Nullable
    private static BoneSample sampleBoneAtTick(Animation anim, String boneName, double tick) {
        BoneAnimation[] bones = anim.boneAnimations();
        if (bones == null) return null;
        for (BoneAnimation ba : bones) {
            if (!boneName.equals(ba.boneName())) continue;
            float px = 0, py = 0, pz = 0;
            float rx = 0, ry = 0, rz = 0;
            KeyframeStack<Keyframe<MathValue>> pos = ba.positionKeyFrames();
            if (pos != null) {
                px = evalTrack(pos.xKeyframes(), tick);
                py = evalTrack(pos.yKeyframes(), tick);
                pz = evalTrack(pos.zKeyframes(), tick);
            }
            KeyframeStack<Keyframe<MathValue>> rot = ba.rotationKeyFrames();
            if (rot != null) {
                // GeckoLib BakedAnimationsAdapter 对 X/Y 旋转执行了 Bedrock 惯例取反 + toRadians，这里还原为直观正号弧度
                rx = -evalTrack(rot.xKeyframes(), tick);
                ry = -evalTrack(rot.yKeyframes(), tick);
                rz = evalTrack(rot.zKeyframes(), tick);
            }
            return new BoneSample(px, py, pz, rx, ry, rz);
        }
        return null;
    }

    private static float evalTrack(List<Keyframe<MathValue>> frames, double tick) {
        if (frames == null || frames.isEmpty()) return 0.0F;
        double elapsed = 0.0;
        for (int i = 0; i < frames.size(); i++) {
            Keyframe<MathValue> kf = frames.get(i);
            double len = kf.length();
            if (tick <= elapsed + len || i == frames.size() - 1) {
                double start = kf.startValue().get();
                double end = kf.endValue().get();
                if (len <= 1e-6) return (float) end;
                double localTick = Math.max(0.0, Math.min(tick - elapsed, len));
                EasingType easing = kf.easingType() != null ? kf.easingType() : EasingType.LINEAR;
                AnimationPoint point = new AnimationPoint(kf, localTick, len, start, end);
                return (float) easing.apply(point);
            }
            elapsed += len;
        }
        return (float) frames.get(frames.size() - 1).endValue().get();
    }
}
