package com.wanyeyouri.item;

import com.wanyeyouri.network.WanYeNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 「本命神通 · 常世明子」法印（常世万法仙君 · 姜明子）。
 *
 * <p>置身物品栏任意格即可解锁 K（展开/收拢常世明子青焰法树与元神剥离）与
 * M（燃枝借法 · 将法宝置于燃烧青焰枝桠上，向前后 6000 年时间线上的凡器投射神通威能，化乞丐破碗为绝世仙宝！）；
 * 手持右键直接展开/收拢常世明子，潜行右键直接触发燃枝时间线法宝投射。</p>
 */
public class ChangShiMingZiSealItem extends Item {
    public ChangShiMingZiSealItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator()) {
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide && player.isLocalPlayer()) {
            WanYeNetworking.triggerClientMingZiSealUse(player.isShiftKeyDown());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.chang_shi_ming_zi.desc.0").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.wanyeyouri.chang_shi_ming_zi.desc.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.chang_shi_ming_zi.desc.2").withStyle(ChatFormatting.GOLD));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
