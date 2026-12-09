package com.wanyeyouri.item;

import com.wanyeyouri.falseworld.FalseWorldEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
 * 亦支持直接手持右键切换假世、潜行右键执行现世预取或撤回真界。</p>
 */
public class FalseWorldSealItem extends Item {
    public FalseWorldSealItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            if (!sp.isAlive() || sp.isSpectator()) return InteractionResultHolder.fail(stack);
            int sid = FalseWorldEngine.getActiveSessionId(sp.getUUID());
            if (sp.isShiftKeyDown()) {
                FalseWorldEngine.handlePrefetchOrCancel(sp, sp.getEyePosition(), sp.getLookAngle().normalize(), sid);
            } else {
                FalseWorldEngine.handleToggleFalseWorld(sp, sid);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.false_world_body.desc.0").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("item.wanyeyouri.false_world_body.desc.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.false_world_body.desc.2").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
