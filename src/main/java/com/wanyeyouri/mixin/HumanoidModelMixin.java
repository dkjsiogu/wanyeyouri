package com.wanyeyouri.mixin;

import com.wanyeyouri.client.PlayerBladeAnimator;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 人物全身持刃、左键三段连斩、右键蓄力/万业蜃楼突刺与唤日动作注入点。
 *
 * <p>注入于 {@code HumanoidModel.setupAnim} 尾部、{@code PlayerModel} 复制袖套/外套之前，
 * 因此玩家皮肤外层与盔甲均会自动丝滑跟随人物躯干与双臂动作！</p>
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin<T extends LivingEntity> {

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void wanyeyouri$applyHeavyBladeBodyAnim(T entity, float limbSwing, float limbSwingAmount,
                                                    float ageInTicks, float netHeadYaw, float headPitch,
                                                    CallbackInfo ci) {
        PlayerBladeAnimator.applyPose((HumanoidModel<?>) (Object) this, entity,
                limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
    }
}
