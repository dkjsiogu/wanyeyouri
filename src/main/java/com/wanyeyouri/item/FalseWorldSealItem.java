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
 * 「本命神通 · 假世真界预取身」法印物品。
 *
 * <p>置身物品栏任意格即可解锁 H/J 快捷键与危难自动「假世替死」；
 * 手持右键切换假世，真界中潜行右键预取自身未来。</p>
 */
public class FalseWorldSealItem extends Item {
    public FalseWorldSealItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator()) return InteractionResultHolder.fail(stack);
        if (level.isClientSide && player.isLocalPlayer()) {
            WanYeNetworking.triggerClientSealUse(player.isShiftKeyDown());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.false_world_body.desc.0").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("item.wanyeyouri.false_world_body.desc.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("item.wanyeyouri.false_world_body.use",
                "右键：切换假世 · 潜行右键：在真界预取自身未来").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
