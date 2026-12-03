package com.wanyeyouri.causal;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaCausalEngine;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「因果律之罚」与「因果律修正」核心调度引擎（v4.0 — 8 分 20 秒光速延迟致敬《日月同错》！）。
 *
 * <h3>完整三幕演出流程：</h3>
 * <ol>
 *   <li><b>潜伏计数（8 分 20 秒 = 10,000 ticks）</b>：自玩家第一次拿起「万业有日涅槃无枝」起，
 *       静默开启 {@link CausalJournal} 记录此后一切地形毁灭与生灵死亡；</li>
 *   <li><b>第一击（8:20 到达 → 劈死回生存模式）</b>：悄无声息的漫天惨白青蓝分形雷网当头劈落，
 *       最高规格无视创造/无敌/图腾/免死逻辑，强制切为生存模式并即死；</li>
 *   <li><b>第二击（复活后 4 秒 / 80 ticks → 劈入旁观者并展开「因果律修正」）</b>：第二道遮天惨白闪电劈落，
 *       强制打入旁观者模式浮空俯瞰大地，全屏浮现水平银白扫描线，亲眼见证此前一切毁灭的山河与死去生灵按时间倒序回放复原！</li>
 *   <li><b>第三击（一切修正完毕后 2.5 秒 → 存在抹除！）</b>：最后一道静谧苍白雷瀑吞噬旁观者，
 *       清空物品与数据、删除 {@code playerdata/<uuid>.dat}、将该 UUID 永久写入存档黑名单并断开连接——此身彻底从该存档抹除！</li>
 * </ol>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class CausalLawEngine {
    /** 8 分 20 秒 = 500 秒 = 10,000 ticks（太阳光抵达地球的时间）。 */
    public static final int DEFAULT_DURATION_TICKS = 10_000;

    public enum Phase {
        COUNTDOWN,       // 正在累积 8 分 20 秒因果延迟
        WAIT_STRIKE_2,   // 第一击已劈死回生存，等待复活/推进第二击
        REWINDING,       // 第二击已打入旁观者，正在回放「因果律修正」
        WAIT_STRIKE_3,   // 世界已全部修正，等待最后一击彻底抹除存在
        ERASED           // 已彻底抹除
    }

    public static final class PlayerCausalState {
        public Phase phase = Phase.COUNTDOWN;
        public int ticksRemaining = DEFAULT_DURATION_TICKS;
        public int stageTimer = 0;
        public int aliveAfterStrike1Ticks = 0;
        public boolean dryRunNoKick = false; // 仅供无头自动化验收场景校验状态机，不真正锁死测试世界
        public Vec3 spectatorAnchor = Vec3.ZERO;
        public float spectatorYaw = 0.0F;
    }

    private static final Map<UUID, PlayerCausalState> STATES = new ConcurrentHashMap<>();
    /** 正在接受最高规格因果律即死裁决的目标：任何模组的免死/取消死亡事件一律失效！ */
    private static final Set<UUID> CAUSAL_EXECUTION_SET = ConcurrentHashMap.newKeySet();

    private CausalLawEngine() {
    }

    public static void clearAll() {
        STATES.clear();
        CAUSAL_EXECUTION_SET.clear();
        CausalJournal.clearAll();
    }

    public static PlayerCausalState getOrStartState(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> {
            CausalJournal.beginRecording();
            return new PlayerCausalState();
        });
    }

    public static PlayerCausalState getState(UUID uuid) {
        return STATES.get(uuid);
    }

    /** 供指令或演示随时修改剩余倒计时（秒）。 */
    public static void setTimerSeconds(ServerPlayer player, int seconds) {
        PlayerCausalState st = getOrStartState(player);
        st.phase = Phase.COUNTDOWN;
        st.ticksRemaining = Math.max(1, seconds * 20);
        st.stageTimer = 0;
    }

    /** 供指令或演示立刻触发 8 分 20 秒因果律之罚与修正全流程！ */
    public static void triggerNow(ServerPlayer player, boolean dryRunNoKick) {
        PlayerCausalState st = getOrStartState(player);
        st.phase = Phase.COUNTDOWN;
        st.ticksRemaining = 1;
        st.stageTimer = 0;
        st.dryRunNoKick = dryRunNoKick;
    }

    public static void resetPlayer(UUID uuid) {
        STATES.remove(uuid);
    }

    // ---- 存在抹除入口拦截：被抹除 UUID 永远无法再进入该存档！ ----
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        CausalExistenceSavedData data = CausalExistenceSavedData.get(server);
        if (data.isErased(sp.getUUID())) {
            sp.connection.disconnect(Component.translatable("message.wanyeyouri.causal_erased"));
        }
    }

    // ---- 记录玩家拿起神兵后的常规方块与爆炸、死亡事件 ----
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel sl && CausalJournal.isRecording()) {
            CausalJournal.recordBlockBeforeChange(sl, event.getPos(), event.getState());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel sl && CausalJournal.isRecording()) {
            CausalJournal.recordBlockBeforeChange(sl, event.getPos(), event.getBlockSnapshot().getState());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel sl && CausalJournal.isRecording()) {
            for (BlockPos pos : event.getAffectedBlocks()) {
                BlockState st = sl.getBlockState(pos);
                if (!st.isAir()) {
                    CausalJournal.recordBlockBeforeChange(sl, pos, st);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onCausalIncomingDamageGuard(LivingIncomingDamageEvent event) {
        if (CAUSAL_EXECUTION_SET.contains(event.getEntity().getUUID())) {
            event.setCanceled(false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onCausalDamageAmountGuard(LivingDamageEvent.Pre event) {
        if (CAUSAL_EXECUTION_SET.contains(event.getEntity().getUUID())) {
            event.setNewDamage(Float.MAX_VALUE);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (CAUSAL_EXECUTION_SET.contains(event.getEntity().getUUID())) {
            event.setCanceled(false);
            return;
        }
        if (event.getEntity().level() instanceof ServerLevel sl && CausalJournal.isRecording()) {
            CausalJournal.recordEntityDeath(sl, event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        CausalExistenceSavedData exileData = CausalExistenceSavedData.get(server);

        // 1) 侦测任何新拿起「万业有日涅槃无枝」的玩家，启动 8 分 20 秒因果计时与历史记录
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (exileData.isErased(sp.getUUID())) {
                sp.connection.disconnect(Component.translatable("message.wanyeyouri.causal_erased"));
                continue;
            }
            if (!STATES.containsKey(sp.getUUID()) && hasBladeInInventory(sp)) {
                getOrStartState(sp);
            }
        }

        if (STATES.isEmpty()) return;

        // 2) 推进每位背负因果债的玩家状态机
        Iterator<Map.Entry<UUID, PlayerCausalState>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PlayerCausalState> e = it.next();
            UUID uuid = e.getKey();
            PlayerCausalState st = e.getValue();
            ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
            if (sp == null) continue;

            switch (st.phase) {
                case COUNTDOWN -> {
                    st.ticksRemaining--;
                    // 仅在最后 10 秒给出极简冷峻征兆
                    if (st.ticksRemaining == 200) {
                        sp.displayClientMessage(
                                Component.translatable("message.wanyeyouri.causal_warning")
                                        .withStyle(ChatFormatting.AQUA),
                                true);
                    }
                    if (st.ticksRemaining <= 0) {
                        executeStrikeOne(sp, st);
                    }
                }
                case WAIT_STRIKE_2 -> {
                    st.stageTimer++;
                    if (sp.isAlive()) {
                        st.aliveAfterStrike1Ticks++;
                    }
                    // 复活后停留 2.5 秒（50 tick），或死后超时 7 秒，第二击因果律之罚降临！
                    if (st.aliveAfterStrike1Ticks >= 50 || st.stageTimer >= 140) {
                        executeStrikeTwoAndBeginRewind(sp, st);
                    }
                }
                case REWINDING -> {
                    st.stageTimer++;
                    // 确保玩家维持旁观者，持续推送水平扫描线与轻柔倒带声
                    if (sp.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                        sp.setGameMode(GameType.SPECTATOR);
                    }
                    if (st.stageTimer % 25 == 1) {
                        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                                NirvanaEffectPayload.TYPE_CAUSAL_CORRECTION_HUD, sp.getId(),
                                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                                1.0F, 36.0F));
                    }
                    if (st.stageTimer % 52 == 1) {
                        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                                WanYeSounds.CAUSAL_REWIND.get(), SoundSource.PLAYERS, 0.78F, 1.0F);
                    }
                    boolean finished = CausalJournal.stepRewind(server);
                    // 至少给旁观者 65 tick（~3.2 秒）完整观赏水平扫描线与世界修复演出
                    if (finished && st.stageTimer >= 65) {
                        st.phase = Phase.WAIT_STRIKE_3;
                        st.stageTimer = 0;
                        sp.displayClientMessage(
                                Component.translatable("message.wanyeyouri.causal_restored")
                                        .withStyle(ChatFormatting.WHITE),
                                true);
                    }
                }
                case WAIT_STRIKE_3 -> {
                    st.stageTimer++;
                    if (st.stageTimer >= 45) {
                        executeStrikeThreeEraseExistence(server, sp, st);
                        it.remove();
                    }
                }
                case ERASED -> it.remove();
            }
        }
    }

    /**
     * 第一击「因果律之罚」：漫天惨白青蓝分形闪电静谧劈落，最高规格即死，强制打回生存模式！
     */
    private static void executeStrikeOne(ServerPlayer sp, PlayerCausalState st) {
        ServerLevel level = sp.serverLevel();
        Vec3 lookH = new Vec3(sp.getLookAngle().x, 0.0, sp.getLookAngle().z);
        lookH = lookH.lengthSqr() < 1e-4 ? new Vec3(0, 0, -1) : lookH.normalize();
        st.spectatorAnchor = sp.position().subtract(lookH.scale(6.5)).add(0.0, 7.5, 0.0);
        st.spectatorYaw = sp.getYRot();
        spawnSilentCausalLightning(sp, 1.0F, 34.0F);

        sp.displayClientMessage(
                Component.translatable("message.wanyeyouri.causal_strike_1").withStyle(ChatFormatting.AQUA),
                true);
        // 强制切为生存模式 + 最高规格必杀即死（穿透创造/无敌/不死图腾/抗性）
        sp.setGameMode(GameType.SURVIVAL);
        executeAbsoluteInstantKill(level, sp);

        st.phase = Phase.WAIT_STRIKE_2;
        st.stageTimer = 0;
        st.aliveAfterStrike1Ticks = 0;
    }

    /**
     * 第二击「因果律之罚」：将玩家劈入旁观者模式俯瞰大地，同时展开「因果律修正」水平扫描线倒带回放！
     */
    private static void executeStrikeTwoAndBeginRewind(ServerPlayer sp, PlayerCausalState st) {
        if (!sp.isAlive()) {
            // 若仍停在死亡界面，先直接切旁观并抬升视点见证修正
            sp.setHealth(sp.getMaxHealth());
        }
        spawnSilentCausalLightning(sp, 2.0F, 44.0F);

        // 第二击象征性清空防护并强行剥夺现世干涉，打入旁观者模式！
        stripAllProtections(sp);
        sp.setGameMode(GameType.SPECTATOR);
        Vec3 view = st.spectatorAnchor.lengthSqr() > 1.0 ? st.spectatorAnchor : sp.position().add(0, 10, 0);
        sp.teleportTo(sp.serverLevel(), view.x, view.y, view.z, st.spectatorYaw, 28.0F);

        sp.displayClientMessage(
                Component.translatable("message.wanyeyouri.causal_strike_2").withStyle(ChatFormatting.AQUA),
                true);

        // 启动因果律修正：水平扫描线全屏覆盖 + 倒序恢复所有方块/区块/生灵！
        CausalJournal.startRewind();
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_CAUSAL_CORRECTION_HUD, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                1.0F, 60.0F));
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.CAUSAL_REWIND.get(), SoundSource.PLAYERS, 0.85F, 1.0F);

        st.phase = Phase.REWINDING;
        st.stageTimer = 0;
    }

    /**
     * 第三击「因果律之罚 · 存在抹除」：彻底灰飞烟灭——清空玩家数据、删除 playerdata/<uuid>.dat、永久禁止该 UUID 进入此存档！
     */
    private static void executeStrikeThreeEraseExistence(MinecraftServer server, ServerPlayer sp, PlayerCausalState st) {
        spawnSilentCausalLightning(sp, 3.0F, 52.0F);
        st.phase = Phase.ERASED;

        if (st.dryRunNoKick) {
            // 自动化测试模式：仅验证状态机抵达第三阶段而不踢出测试客户端
            sp.displayClientMessage(Component.translatable("message.wanyeyouri.causal_erased"), true);
            return;
        }

        UUID uuid = sp.getUUID();
        // 1) 永久登记进本存档因果律抹除黑名单
        CausalExistenceSavedData.get(server).markErased(uuid);

        // 2) 清空背包、末影箱、经验、状态并断开连接
        sp.getInventory().clearContent();
        sp.getEnderChestInventory().clearContent();
        sp.setExperienceLevels(0);
        sp.setExperiencePoints(0);
        sp.removeAllEffects();
        sp.connection.disconnect(Component.translatable("message.wanyeyouri.causal_erased"));

        // 3) 下一 tick 删除磁盘上的 playerdata/<uuid>.dat 及 .dat_old（防止退出保存时重新落盘！）
        server.execute(() -> deletePlayerDataFiles(server, uuid));
    }

    private static void deletePlayerDataFiles(MinecraftServer server, UUID uuid) {
        try {
            Path dir = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
            Files.deleteIfExists(dir.resolve(uuid + ".dat"));
            Files.deleteIfExists(dir.resolve(uuid + ".dat_old"));
        } catch (Throwable t) {
            WanYeYouRi.LOGGER.warn("Failed to remove erased player data for {}", uuid, t);
        }
    }

    /**
     * 最高规格绝对即死：无视创造/无敌/不死图腾/吸收盾/免死事件取消，逐层击穿并强制结算死亡。
     */
    public static void executeAbsoluteInstantKill(ServerLevel level, ServerPlayer target) {
        UUID id = target.getUUID();
        CAUSAL_EXECUTION_SET.add(id);
        try {
            stripAllProtections(target);
            var src = NirvanaCausalEngine.causalSource(level, null);
            target.hurt(src, Float.MAX_VALUE);
            if (target.isAlive() || target.getHealth() > 0.0F) {
                target.setHealth(0.0F);
                target.die(src);
            }
            if (target.isAlive() || target.getHealth() > 0.0F) {
                target.kill();
                target.setHealth(0.0F);
            }
        } finally {
            CAUSAL_EXECUTION_SET.remove(id);
        }
    }

    private static void stripAllProtections(ServerPlayer target) {
        target.getAbilities().invulnerable = false;
        target.getAbilities().mayfly = false;
        target.getAbilities().flying = false;
        target.onUpdateAbilities();
        target.setInvulnerable(false);
        target.invulnerableTime = 0;
        target.setAbsorptionAmount(0.0F);
        target.removeAllEffects();
        // 剥夺副手/主手不死图腾防止触发假死免疫
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = target.getItemInHand(hand);
            if (s.is(Items.TOTEM_OF_UNDYING)) {
                target.setItemInHand(hand, ItemStack.EMPTY);
            }
        }
    }

    private static void spawnSilentCausalLightning(ServerPlayer sp, float stage, float durationTicks) {
        ServerLevel level = sp.serverLevel();
        // 悄无声息、冷冽霸道的因果雷音效（非喧闹雷声）
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.CAUSAL_STRIKE.get(), SoundSource.PLAYERS, 0.90F, 1.0F - (stage - 1.0F) * 0.06F);
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_CAUSAL_LIGHTNING, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(),
                sp.getX(), sp.getY() + 34.0, sp.getZ(),
                stage, durationTicks));
    }

    private static boolean hasBladeInInventory(ServerPlayer sp) {
        if (sp.getMainHandItem().is(WanYeItems.blade()) || sp.getOffhandItem().is(WanYeItems.blade())) {
            return true;
        }
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            if (sp.getInventory().getItem(i).is(WanYeItems.blade())) {
                return true;
            }
        }
        return false;
    }
}
