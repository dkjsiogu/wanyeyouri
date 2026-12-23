package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.mingzi.ChangShiMingZiEngine;
import com.wanyeyouri.network.WanYeNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 「三真明子剑（常世明子剑）」—— 姜明子看家跨时空因果封镇巨剑。
 *
 * <ul>
 *   <li><b>本代悬剑柄，远古落门钉</b>：平时与手持时仅显化巍峨漆黑水墨宝塔剑柄与翻涌青云（剑刃跨越三千年锚定于因果长河）；</li>
 *   <li><b>右键短按（&lt; 12 tick）</b>：切换背后展开巨型鎏金三真法符阵与半截三真明子剑强光的「忘川威慑态」；</li>
 *   <li><b>右键蓄力（&ge; 12 tick）松手</b>：正面硬顶因果律雷罚，跨越三千年时间轴在锁定目标或百格远空直接贯落
 *       <b>68 格通天「万业尸仙的门钉」巨刃</b>，穿透一切护甲/无敌/图腾并生成门钉因果镇压领域！</li>
 *   <li><b>潜行 + 右键</b>：若本命神通「常世明子」已开启，直接将三真明子剑/副手器物挂上燃烧青焰枝桠投射至时间线凡器！</li>
 * </ul>
 */
public class SanZhenMingZiSwordItem extends SwordItem {
    public static final float ATTACK_DAMAGE = 24.0F;
    public static final float ATTACK_SPEED = -2.35F;
    public static final int DOORNAIL_CHARGE_TICKS = 12;

    public SanZhenMingZiSwordItem(Item.Properties properties) {
        super(Tiers.NETHERITE, properties);
    }

    public static ItemAttributeModifiers createBladeAttributes() {
        return SwordItem.createAttributes(Tiers.NETHERITE, ATTACK_DAMAGE, ATTACK_SPEED);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator()) {
            return InteractionResultHolder.fail(stack);
        }
        if (player.isShiftKeyDown()) {
            if (level.isClientSide && player.isLocalPlayer()) {
                WanYeNetworking.triggerClientMingZiProject();
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (!(entity instanceof Player player) || !player.isAlive()) return;
        int used = getUseDuration(stack, entity) - timeLeft;
        if (level.isClientSide && player.isLocalPlayer()) {
            if (used >= DOORNAIL_CHARGE_TICKS) {
                WanYeNetworking.triggerClientMingZiDoorNail(used);
            } else {
                WanYeNetworking.triggerClientMingZiDeterrence();
            }
        }
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker instanceof ServerPlayer sp) {
            ChangShiMingZiEngine.onMingZiSwordMelee(sp, target);
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.san_zhen_ming_zi_jian.desc.0").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.wanyeyouri.san_zhen_ming_zi_jian.desc.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.san_zhen_ming_zi_jian.desc.2").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.wanyeyouri.san_zhen_ming_zi_jian.desc.3").withStyle(ChatFormatting.DARK_AQUA));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
