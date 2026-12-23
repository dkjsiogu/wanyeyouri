package com.wanyeyouri.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalExistenceSavedData;
import com.wanyeyouri.causal.CausalJournal;
import com.wanyeyouri.causal.CausalLawEngine;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.falseworld.FalseWorldSavedData;
import com.wanyeyouri.item.AnnihilationScarScheduler;
import com.wanyeyouri.item.InfiniteAnnihilationSavedData;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.UUID;

/**
 * 「万业有日涅槃无枝」管理与演示指令：
 * <ul>
 *   <li>{@code /wanyeyouri causal status} — 查看距因果律察觉（8 分 20 秒）的剩余时间与已记录历史数；</li>
 *   <li>{@code /wanyeyouri causal timer <seconds>} — 调整因果律倒计时（方便录屏与演示）；</li>
 *   <li>{@code /wanyeyouri causal trigger} — 立刻触发 8 分 20 秒因果律之罚与因果修正全流程；</li>
 *   <li>{@code /wanyeyouri causal reset} — 重置自身因果倒计时；</li>
 *   <li>{@code /wanyeyouri causal restore <uuid>} — 管理员解禁已被抹除存在的 UUID。</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class WanYeCommands {
    private WanYeCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("wanyeyouri")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("scars")
                        .then(Commands.literal("status").executes(ctx -> {
                            for (var level : ctx.getSource().getServer().getAllLevels()) {
                                int count = InfiniteAnnihilationSavedData.get(level).activeScars().size();
                                ctx.getSource().sendSuccess(() -> Component.translatable("message.wanyeyouri.scars_status",
                                        level.dimension().location().toString(), count, InfiniteAnnihilationSavedData.MAX_ACTIVE_SCARS), false);
                            }
                            return 1;
                        }))
                        .then(Commands.literal("clear").executes(ctx -> {
                            int count = AnnihilationScarScheduler.clearAllScars(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.translatable("message.wanyeyouri.scars_cleared", count), true);
                            return count;
                        })))
                .then(Commands.literal("scale")
                        .then(Commands.argument("stage", IntegerArgumentType.integer(0, 2))
                                .executes(ctx -> {
                                    ServerPlayer sp = ctx.getSource().getPlayerOrException();
                                    var blade = sp.getMainHandItem().is(WanYeItems.blade())
                                            ? sp.getMainHandItem()
                                            : (sp.getOffhandItem().is(WanYeItems.blade()) ? sp.getOffhandItem() : net.minecraft.world.item.ItemStack.EMPTY);
                                    if (blade.isEmpty()) {
                                        ctx.getSource().sendFailure(Component.literal("请先手持「万业有日涅槃无枝」。"));
                                        return 0;
                                    }
                                    int next = NirvanaBladeItem.applyPowerStage(sp, blade, IntegerArgumentType.getInteger(ctx, "stage"));
                                    return next + 1;
                                })))
                .then(Commands.literal("causal")
                        .then(Commands.literal("status").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            CausalLawEngine.PlayerCausalState st = CausalLawEngine.getState(sp.getUUID());
                            if (st == null) {
                                ctx.getSource().sendSuccess(() -> Component.literal("因果律尚未计时（拿起武器后开始 8 分 20 秒）。").withStyle(ChatFormatting.GRAY), false);
                            } else {
                                int sec = Math.max(0, st.ticksRemaining / 20);
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        String.format("阶段=%s · 剩余=%d分%02d秒 · 历史记录=%d条",
                                                st.phase.name(), sec / 60, sec % 60, CausalJournal.pendingRecordCount()))
                                        .withStyle(ChatFormatting.AQUA), false);
                            }
                            return 1;
                        }))
                        .then(Commands.literal("trigger").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            CausalLawEngine.triggerNow(sp, false);
                            ctx.getSource().sendSuccess(() -> Component.literal("因果律之罚已降临。").withStyle(ChatFormatting.AQUA), true);
                            return 1;
                        }))
                        .then(Commands.literal("timer")
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                        .executes(ctx -> {
                                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                                            int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                            CausalLawEngine.setTimerSeconds(sp, sec);
                                            ctx.getSource().sendSuccess(() -> Component.literal("因果律剩余时间已设为 " + sec + " 秒。").withStyle(ChatFormatting.GOLD), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("reset").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            CausalLawEngine.resetPlayer(sp);
                            if (sp.isSpectator() && !sp.isCreative()) sp.setGameMode(GameType.SURVIVAL);
                            ctx.getSource().sendSuccess(() -> Component.literal("因果律计时已重置。").withStyle(ChatFormatting.GRAY), true);
                            return 1;
                        }))
                        .then(Commands.literal("restore")
                                .then(Commands.argument("uuid", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String raw = StringArgumentType.getString(ctx, "uuid");
                                            try {
                                                UUID id = UUID.fromString(raw);
                                                boolean ok = CausalExistenceSavedData.get(ctx.getSource().getServer()).restore(id);
                                                ctx.getSource().sendSuccess(() -> Component.literal(
                                                        ok ? "已解除存在抹除：" + id : "该 UUID 不在抹除名册中：" + id), true);
                                                return ok ? 1 : 0;
                                            } catch (IllegalArgumentException ex) {
                                                ctx.getSource().sendFailure(Component.literal("无效 UUID：" + raw));
                                                return 0;
                                            }
                                        }))))
                .then(Commands.literal("falseworld")
                        .then(Commands.literal("toggle").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            if (FalseWorldEngine.isActive(sp)) {
                                FalseWorldEngine.exitSession(sp, FalseWorldEngine.ExitReason.COMMIT_EXTRACT);
                                ctx.getSource().sendSuccess(() -> Component.literal("已兑现预取未来并回归真界。").withStyle(ChatFormatting.GREEN), true);
                            } else {
                                FalseWorldEngine.enterSession(sp, FalseWorldEngine.MAX_DURATION_TICKS, false);
                                ctx.getSource().sendSuccess(() -> Component.literal("已步入「假世真界预取身」。").withStyle(ChatFormatting.GREEN), true);
                            }
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            boolean active = FalseWorldEngine.isActive(sp);
                            int blades = FalseWorldEngine.getMarkedBladeCount(sp.getUUID());
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    active ? ("假世激活中 · 已预取因果：" + blades + " 刃") : "当前处于真界（现世）")
                                    .withStyle(active ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
                            return 1;
                        }))
                        .then(Commands.literal("clear").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            FalseWorldEngine.abortIfActive(sp);
                            FalseWorldEngine.resetCooldowns(sp.getUUID());
                            FalseWorldSavedData.get(ctx.getSource().getServer()).setCheatDeathReady(sp.getUUID(), 0L);
                            ctx.getSource().sendSuccess(() -> Component.literal("已重置假世与替死冷却。").withStyle(ChatFormatting.GRAY), true);
                            return 1;
                        })))
                .then(Commands.literal("mingzi")
                        .then(Commands.literal("toggle").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            boolean on = com.wanyeyouri.mingzi.ChangShiMingZiEngine.toggleSession(sp);
                            ctx.getSource().sendSuccess(() -> Component.literal(on ? "已展开「本命神通 · 常世明子」青焰神树！" : "已收拢「常世明子」。")
                                    .withStyle(on ? ChatFormatting.AQUA : ChatFormatting.GRAY), true);
                            return 1;
                        }))
                        .then(Commands.literal("project").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            boolean ok = com.wanyeyouri.mingzi.ChangShiMingZiEngine.projectTreasureOntoTimeline(sp);
                            return ok ? 1 : 0;
                        }))
                        .then(Commands.literal("doornail").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            com.wanyeyouri.mingzi.ChangShiMingZiEngine.executeDoorNailStrike(sp, -1, sp.getEyePosition(), sp.getLookAngle());
                            return 1;
                        }))
                        .then(Commands.literal("clear").executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            com.wanyeyouri.mingzi.ChangShiMingZiEngine.deactivateSession(sp, false);
                            ctx.getSource().sendSuccess(() -> Component.literal("已清空常世明子状态。").withStyle(ChatFormatting.GRAY), true);
                            return 1;
                        }))));
    }
}
