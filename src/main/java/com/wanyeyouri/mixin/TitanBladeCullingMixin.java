package com.wanyeyouri.mixin;

import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 防止 15~36 格巨剑/天日真形在仰视剑冠日轮时因持剑者本体 AABB 离开视锥而被错误裁剪消失。
 */
@Mixin(EntityRenderer.class)
public abstract class TitanBladeCullingMixin<T extends Entity> {
    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    private void wanyeyouri$expandTitanBladeFrustum(T entity, Frustum frustum,
                                                    double camX, double camY, double camZ,
                                                    CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() || !(entity instanceof LivingEntity living)) {
            return;
        }
        int stage = 0;
        ItemStack main = living.getMainHandItem();
        if (main.is(WanYeItems.blade())) {
            stage = Math.max(stage, NirvanaBladeItem.getPowerStage(main));
        }
        ItemStack off = living.getOffhandItem();
        if (off.is(WanYeItems.blade())) {
            stage = Math.max(stage, NirvanaBladeItem.getPowerStage(off));
        }
        if (com.wanyeyouri.client.ChangShiMingZiRenderer.isLocalActive()
                || (entity instanceof net.minecraft.world.entity.player.Player
                && com.wanyeyouri.client.ChangShiMingZiRenderer.getActiveDoorNailCount() > 0)) {
            stage = Math.max(stage, 2);
        }
        if (stage <= 0) {
            return;
        }
        double pad = stage >= 2 ? 44.0 : 20.0;
        if (frustum.isVisible(living.getBoundingBoxForCulling().inflate(pad))) {
            cir.setReturnValue(true);
        }
    }
}
