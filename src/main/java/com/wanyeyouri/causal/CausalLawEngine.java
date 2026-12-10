package com.wanyeyouri.causal;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.AnnihilationScarScheduler;
import com.wanyeyouri.item.InfiniteAnnihilationSavedData;
import com.wanyeyouri.causal.CausalExistenceSavedData.SavedCausalTimer;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.item.NirvanaCausalEngine;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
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
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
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
 *   <li><b>第二击（复活后 50 ticks，或死亡后 140 ticks → 劈入旁观者并展开「因果律修正」）</b>：第二道遮天惨白闪电劈落，
 *       强制打入旁观者模式浮空俯瞰大地，全屏浮现水平银白扫描线，亲眼见证此前一切毁灭的山河与死去生灵按时间倒序回放复原！</li>
 *   <li><b>第三击（一切修正完毕后 45 ticks → 存在抹除！）</b>：最后一道静谧苍白雷瀑吞噬旁观者，
 *       清空物品与数据、删除 {@code playerdata/<uuid>.dat}、将该 UUID 永久写入存档黑名单并断开连接——此身彻底从该存档抹除！</li>
 * </ol>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class CausalLawEngine {
    /** 8 分 20 秒 = 500 秒 = 10,000 ticks（太阳光抵达地球的时间）。 */
    public static final int DEFAULT_DURATION_TICKS = 10_000;

    public enum Phase {
        COUNTDOWN,           // 正在累积 8 分 20 秒因果延迟
        WAIT_STRIKE_2,       // 第一击已劈死回生存，等待复活/推进第二击
        REWINDING,           // 第二击已打入旁观者，正在回放「因果律修正」
        WAIT_STRIKE_3,       // 世界已全部修正，等待最后一击彻底抹除存在
        ERASED,              // 已彻底抹除
        ERASING,             // 第三击已降临，等待旁观者看完雷光
        SAFE_RETURN_PENDING  // 中止抹除后等待找到经校验的实心安全立足点再切回生存
    }

    public static final class PlayerCausalState {
        public Phase phase = Phase.COUNTDOWN;
        public int ticksRemaining = DEFAULT_DURATION_TICKS;
        public int stageTimer = 0;
        public int aliveAfterStrike1Ticks = 0;
        public boolean dryRunNoKick = false; // 仅供无头自动化验收场景校验状态机，不真正锁死测试世界
        public @Nullable ResourceKey<Level> spectatorDim;
        public Vec3 spectatorAnchor = Vec3.ZERO;
        public Vec3 impactPos = Vec3.ZERO;
        public float spectatorYaw = 0.0F;
        public long journalGeneration = 0L;
        public long runId;
        public long startSeq = 1L;
        private boolean rewindFinished;
        private boolean rewindIncomplete;
    }

    private static final Map<UUID, PlayerCausalState> STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PENDING_DATA_DELETE = new ConcurrentHashMap<>();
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
            boolean adoptPreRecorded = CausalJournal.isRecording() && STATES.isEmpty();
            if (!adoptPreRecorded) {
                CausalJournal.beginSentenceEpoch();
            }
            long startSeq = adoptPreRecorded ? 1L : CausalJournal.currentSeq();
            CausalJournal.beginRecording();
            PlayerCausalState state = new PlayerCausalState();
            state.journalGeneration = CausalJournal.getGeneration();
            var data = CausalExistenceSavedData.get(player.serverLevel().getServer());
            state.runId = data.allocateRunId();
            state.startSeq = startSeq;
            if (!adoptPreRecorded && CausalJournal.isRewinding()) {
                // Another player's multi-tick rewind is writing uncaptured restorations right now,
                // so this new sentence's baseline cannot be guaranteed complete for Strike 3.
                state.rewindIncomplete = true;
            }
            saveState(data, id, state);
            return state;
        });
    }

    public static PlayerCausalState getState(UUID uuid) {
        return STATES.get(uuid);
    }

    /** 玩家是否正处于最高规格因果律即死执行期（绝不允许假世隔绝或替死拦截）。 */
    public static boolean isUnderCausalExecution(UUID uuid) {
        return CAUSAL_EXECUTION_SET.contains(uuid);
    }

    /** 供指令或演示随时修改剩余倒计时（秒）。 */
    public static void setTimerSeconds(ServerPlayer player, int seconds) {
        PlayerCausalState st = getOrStartState(player);
        if (st.phase != Phase.COUNTDOWN && st.phase != Phase.WAIT_STRIKE_2) {
            st.rewindIncomplete = true;
        }
        st.phase = Phase.COUNTDOWN;
        st.ticksRemaining = Math.max(1, seconds * 20);
        st.stageTimer = 0;
        st.dryRunNoKick = false;
        st.rewindFinished = false;
        st.journalGeneration = CausalJournal.getGeneration();
        CausalJournal.beginRecording();
        saveState(CausalExistenceSavedData.get(player.serverLevel().getServer()), player.getUUID(), st);
    }

    /** 供指令或演示立刻触发 8 分 20 秒因果律之罚与修正全流程！ */
    public static void triggerNow(ServerPlayer player, boolean dryRunNoKick) {
        PlayerCausalState st = getOrStartState(player);
        if (st.phase != Phase.COUNTDOWN && st.phase != Phase.WAIT_STRIKE_2) {
            st.rewindIncomplete = true;
        }
        st.phase = Phase.COUNTDOWN;
        st.ticksRemaining = 1;
        st.stageTimer = 0;
        st.dryRunNoKick = dryRunNoKick;
        st.rewindFinished = false;
        st.journalGeneration = CausalJournal.getGeneration();
        CausalJournal.beginRecording();
        saveState(CausalExistenceSavedData.get(player.serverLevel().getServer()), player.getUUID(), st);
    }

    public static void resetPlayer(ServerPlayer player) {
        MinecraftServer server = player.serverLevel().getServer();
        UUID id = player.getUUID();
        var data = CausalExistenceSavedData.get(server);
        var state = STATES.get(id);
        var timer = data.getTimer(id);
        if (state != null) AnnihilationScarScheduler.revoke(server, id, state.runId);
        else if (timer != null) AnnihilationScarScheduler.revoke(server, id, timer.runId());
        resetPlayer(id);
        data.removeTimer(id);
    }

    public static void resetPlayer(UUID uuid) {
        STATES.remove(uuid);
        if (!hasActiveJournalUsers()) {
            CausalJournal.syncRecordingState(false, false);
        }
    }

    static boolean hasActiveJournalUsers() {
        return STATES.values().stream().anyMatch(CausalLawEngine::needsJournal);
    }

    private static void syncJournalRecording(MinecraftServer server) {
        boolean hasAny = false;
        boolean hasOnline = false;
        for (Map.Entry<UUID, PlayerCausalState> entry : STATES.entrySet()) {
            PlayerCausalState st = entry.getValue();
            if (!needsJournal(st)) continue;
            hasAny = true;
            if (st.phase == Phase.WAIT_STRIKE_2 || st.phase == Phase.REWINDING
                    || server.getPlayerList().getPlayer(entry.getKey()) != null) {
                hasOnline = true;
                break;
            }
        }
        CausalJournal.syncRecordingState(hasOnline, hasAny);
    }

    public static boolean isOwnerOfflineWithActiveSentence(MinecraftServer server, UUID owner, long runId) {
        if (runId <= 0L) return false;
        if (server.getPlayerList().getPlayer(owner) != null) return false;
        PlayerCausalState st = STATES.get(owner);
        if (st != null) {
            return st.runId == runId && needsJournal(st);
        }
        SavedCausalTimer saved = CausalExistenceSavedData.get(server).getTimer(owner);
        if (saved == null || saved.runId() != runId || saved.rewindFinished()) return false;
        try {
            return usesJournal(Phase.valueOf(saved.phaseName()));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean needsJournal(PlayerCausalState state) {
        return state.phase == Phase.COUNTDOWN || state.phase == Phase.WAIT_STRIKE_2
                || (state.phase == Phase.REWINDING && !state.rewindFinished);
    }

    private static boolean usesJournal(Phase phase) {
        return phase == Phase.COUNTDOWN || phase == Phase.WAIT_STRIKE_2 || phase == Phase.REWINDING;
    }

    private static void saveState(CausalExistenceSavedData data, UUID id, PlayerCausalState state) {
        data.setJournalGeneration(CausalJournal.getGeneration());
        if (state.dryRunNoKick || state.phase == Phase.ERASED) {
            data.removeTimer(id);
            return;
        }
        Vec3 anchor = state.spectatorAnchor;
        Vec3 impact = state.impactPos;
        data.saveTimer(id, new SavedCausalTimer(state.phase.name(), state.ticksRemaining, state.spectatorDim,
                anchor.x, anchor.y, anchor.z, state.spectatorYaw, state.stageTimer, state.aliveAfterStrike1Ticks,
                state.rewindFinished, impact.x, impact.y, impact.z, state.journalGeneration, state.runId));
    }

    // ---- 存在抹除入口拦截：被抹除 UUID 永远无法再进入该存档！ ----
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        CausalExistenceSavedData data = CausalExistenceSavedData.get(server);
        UUID id = sp.getUUID();
        if (data.isErased(id)) {
            sp.connection.disconnect(Component.translatable("message.wanyeyouri.causal_erased"));
            return;
        }
        PlayerCausalState active = STATES.get(id);
        if (active != null) {
            if (needsJournal(active)) CausalJournal.beginRecording();
            return;
        }
        SavedCausalTimer timer = data.getTimer(id);
        if (timer == null) return;
        PlayerCausalState state = new PlayerCausalState();
        try {
            state.phase = Phase.valueOf(timer.phaseName());
        } catch (IllegalArgumentException ignored) {
            data.removeTimer(id);
            return;
        }
        if (state.phase == Phase.ERASED) {
            data.removeTimer(id);
            return;
        }
        state.runId = timer.runId() == 0 ? data.allocateRunId() : timer.runId();
        state.ticksRemaining = Math.max(0, timer.ticksRemaining());
        state.stageTimer = Math.max(0, timer.stageTimer());
        state.aliveAfterStrike1Ticks = Math.max(0, timer.aliveAfterStrike1Ticks());
        state.spectatorDim = timer.spectatorDim();
        state.spectatorAnchor = new Vec3(timer.sx(), timer.sy(), timer.sz());
        state.impactPos = new Vec3(timer.impactX(), timer.impactY(), timer.impactZ());
        state.spectatorYaw = timer.syaw();
        state.journalGeneration = timer.journalGeneration();
        state.rewindFinished = timer.rewindFinished();
        long generation = CausalJournal.getGeneration();
        // Keep a live scar bound to its countdown across restarts. The lost in-memory
        // history must still prevent Strike 3 from treating a partial rewind as complete.
        if (state.journalGeneration != generation && state.phase == Phase.COUNTDOWN) {
            for (ServerLevel level : server.getAllLevels()) {
                if (InfiniteAnnihilationSavedData.get(level).activeScars().stream()
                        .anyMatch(s -> s.ownerUuid().equals(id) && s.runId() == state.runId)) {
                    state.rewindIncomplete = true;
                    state.journalGeneration = generation;
                    break;
                }
            }
        }
        if (state.journalGeneration != generation) {
            // Across a server restart the in-memory rewind journal is gone; abort any uncompleted journal-backed sentence
            // rather than allowing eventual Strike 3 erasure without full world recovery.
            if (usesJournal(state.phase)) {
                AnnihilationScarScheduler.revoke(server, id, state.runId);
                WanYeYouRi.LOGGER.warn("Clearing interrupted causal sentence ({}) for {} after server restart cleared its journal",
                        state.phase, id);
                if (state.phase == Phase.REWINDING && sp.isSpectator()) {
                    if (!tryRestoreFromSpectatorSafely(server, sp, state, 0)) {
                        state.phase = Phase.SAFE_RETURN_PENDING;
                        state.stageTimer = 0;
                        state.journalGeneration = generation;
                        STATES.put(id, state);
                        saveState(data, id, state);
                        return;
                    }
                }
                data.removeTimer(id);
                return;
            }
            state.journalGeneration = generation;
            saveState(data, id, state);
        }
        state.startSeq = CausalJournal.currentSeq();
        STATES.put(id, state);
        if (needsJournal(state)) CausalJournal.beginRecording();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        MinecraftServer server = sp.serverLevel().getServer();
        UUID id = sp.getUUID();
        CausalExistenceSavedData data = CausalExistenceSavedData.get(server);
        PlayerCausalState state = STATES.get(id);
        if (state != null && state.phase == Phase.ERASING) {
            // Leaving during the lightning ends the viewing interval and still commits the erasure.
            if (markErased(server, id, state, data)) STATES.remove(id);
        } else if (data.isErased(id)) {
            data.markPendingDelete(id);
            PENDING_DATA_DELETE.put(id, server.getTickCount() + 3);
            STATES.remove(id);
        } else if (state != null) {
            saveState(data, id, state);
        }
        syncJournalRecording(server);
    }

    // ---- 记录玩家拿起神兵后的常规方块与爆炸、死亡事件 ----
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel sl && CausalJournal.isRecording()) {
            CausalJournal.recordBlockBeforeChange(sl, event.getPos(), event.getState());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel sl && CausalJournal.isRecording()) {
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
                for (var snapshot : multi.getReplacedBlockSnapshots()) {
                    CausalJournal.recordBlockBeforeChange(sl, snapshot.getPos(), snapshot.getState(), snapshot.getTag());
                }
            } else {
                var snapshot = event.getBlockSnapshot();
                CausalJournal.recordBlockBeforeChange(sl, snapshot.getPos(), snapshot.getState(), snapshot.getTag());
            }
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
        if (!event.isCanceled() && event.getEntity().level() instanceof ServerLevel sl && CausalJournal.isRecording()) {
            CausalJournal.recordEntityDeath(sl, event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        CausalExistenceSavedData data = CausalExistenceSavedData.get(server);
        CausalJournal.startSession(data.getJournalGeneration());
        data.setJournalGeneration(CausalJournal.getGeneration());
        int now = server.getTickCount();
        for (UUID id : data.getPendingDeleteUuids()) PENDING_DATA_DELETE.put(id, now);
        processPendingDataDeletes(server, data, now);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        if (!STATES.isEmpty()) {
            CausalExistenceSavedData data = CausalExistenceSavedData.get(event.getServer());
            STATES.forEach((id, state) -> saveState(data, id, state));
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING_DATA_DELETE.clear();
        clearAll();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        CausalExistenceSavedData exileData = CausalExistenceSavedData.get(server);
        int now = server.getTickCount();
        processPendingDataDeletes(server, exileData, now);
        CausalJournal.RewindCompletion completion = CausalJournal.stepRewind(server);
        if (completion != null) {
            if (completion.incomplete() && completion.maxSkippedSeq() > 0L) {
                // Any earlier unfinished sentence whose interval covered the skipped horizon snapshot
                // also cannot achieve complete world recovery and must not authorize Strike 3.
                for (PlayerCausalState other : STATES.values()) {
                    if (needsJournal(other) && other.startSeq <= completion.maxSkippedSeq()) {
                        other.rewindIncomplete = true;
                    }
                }
            }
            PlayerCausalState finishedState = STATES.get(completion.owner());
            if (finishedState != null && finishedState.phase == Phase.REWINDING) {
                if (completion.incomplete()) finishedState.rewindIncomplete = true;
                finishedState.rewindFinished = true;
                saveState(exileData, completion.owner(), finishedState);
            }
        }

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

        // 2) 推进每位背负因果债的玩家状态机
        for (Map.Entry<UUID, PlayerCausalState> e : STATES.entrySet()) {
            UUID uuid = e.getKey();
            PlayerCausalState st = e.getValue();
            ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
            if (sp == null) continue;

            Phase previousPhase = st.phase;
            switch (st.phase) {
                case COUNTDOWN -> {
                    // 假世因果隔绝可暂停 8:20 潜伏倒计时，但不阻塞强制 dryRun 或最后一 tick 裁决
                    boolean pausedByFalseWorld = FalseWorldEngine.isActive(uuid)
                            && !st.dryRunNoKick && st.ticksRemaining > 1;
                    if (!pausedByFalseWorld) {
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
                }
                case WAIT_STRIKE_2 -> {
                    st.stageTimer++;
                    if (sp.isAlive()) {
                        st.aliveAfterStrike1Ticks++;
                    }
                    // 复活后停留 2.5 秒（50 tick），或死后超时 7 秒，第二击因果律之罚降临！
                    if (st.aliveAfterStrike1Ticks >= 50 || st.stageTimer >= 140) {
                        executeStrikeTwoAndBeginRewind(server, sp, st);
                    }
                }
                case REWINDING -> {
                    st.stageTimer++;
                    // 确保玩家维持旁观者，持续推送水平扫描线与轻柔倒带声
                    if (sp.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                        sp.setGameMode(GameType.SPECTATOR);
                    }
                    if (!st.rewindFinished && !CausalJournal.hasActiveRewind()) {
                        claimRewindForPlayer(uuid, st);
                    }
                    if (st.stageTimer % 25 == 1) {
                        sendCorrectionHud(sp, 36.0F);
                    }
                    if (st.stageTimer % 52 == 1) {
                        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                                WanYeSounds.CAUSAL_REWIND.get(), SoundSource.PLAYERS, 0.78F, 1.0F);
                    }
                    // 正常流程至少给旁观者 65 tick 观赏倒带演出。
                    if (st.rewindFinished && (st.dryRunNoKick || st.stageTimer >= 65)) {
                        if (st.rewindIncomplete) {
                            WanYeYouRi.LOGGER.warn("Skipping irreversible causal erasure for {} because full rewind recovery was incomplete",
                                    uuid);
                            sp.displayClientMessage(
                                    Component.translatable("message.wanyeyouri.causal_incomplete")
                                            .withStyle(ChatFormatting.GOLD),
                                    true);
                            if (tryRestoreFromSpectatorSafely(server, sp, st, 0)) {
                                STATES.remove(uuid);
                                exileData.removeTimer(uuid);
                            } else {
                                st.phase = Phase.SAFE_RETURN_PENDING;
                                st.stageTimer = 0;
                                saveState(exileData, uuid, st);
                            }
                            continue;
                        }
                        st.phase = Phase.WAIT_STRIKE_3;
                        st.stageTimer = 0;
                        sp.displayClientMessage(
                                Component.translatable("message.wanyeyouri.causal_restored")
                                        .withStyle(ChatFormatting.WHITE),
                                true);
                    }
                }
                case SAFE_RETURN_PENDING -> {
                    if (sp.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                        sp.setGameMode(GameType.SPECTATOR);
                    }
                    if (st.stageTimer % 5 == 0) {
                        int ringIndex = st.stageTimer / 5;
                        int ringRadius = Math.min(512, 16 * (1 + (ringIndex % 32)));
                        if (tryRestoreFromSpectatorSafely(server, sp, st, ringRadius)) {
                            STATES.remove(uuid);
                            exileData.removeTimer(uuid);
                            continue;
                        }
                    }
                    st.stageTimer++;
                }
                case WAIT_STRIKE_3 -> {
                    st.stageTimer++;
                    if (st.dryRunNoKick && st.stageTimer == 25) sendCorrectionHud(sp, 36.0F);
                    if (st.stageTimer >= 45) {
                        executeStrikeThree(sp, st);
                    }
                }
                case ERASING -> {
                    if (++st.stageTimer == 18 || (st.stageTimer > 18 && now % 40 == 0)) {
                        eraseExistence(server, sp, st, exileData);
                    }
                }
                case ERASED -> {
                }
            }
            if (previousPhase != st.phase || now % 40 == 0) saveState(exileData, uuid, st);
        }
        syncJournalRecording(server);
    }

    private static void claimRewindForPlayer(UUID owner, PlayerCausalState ownerState) {
        ownerState.rewindIncomplete |= CausalJournal.wasTruncatedSince(ownerState.startSeq);
        int extracted = CausalJournal.tryStartRewind(owner, ownerState.startSeq);
        if (extracted > 0) {
            // If an earlier sentence rewinds past a later sentence's startSeq, it consumes/alters the later
            // player's baseline; mark those overlapping later sentences incomplete so they cannot authorize Strike 3.
            for (Map.Entry<UUID, PlayerCausalState> otherEntry : STATES.entrySet()) {
                if (otherEntry.getKey().equals(owner)) continue;
                PlayerCausalState other = otherEntry.getValue();
                if (needsJournal(other) && ownerState.startSeq <= other.startSeq) {
                    other.rewindIncomplete = true;
                }
            }
        }
    }

    private static final int[][] SAFE_RETURN_XZ = {
            {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private static final int[][] SAFE_RING_DIRS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    /**
     * 仅在实测校验出无碰撞、无岩浆/火焰且脚下为实心方块的合法立足点后才切回生存模式；
     * 若原落点与主世界出生点附近均被涤空无地基，则保持旁观者返回 {@code false} 由后续 tick 逐环扩大搜寻。
     */
    private static boolean tryRestoreFromSpectatorSafely(MinecraftServer server, ServerPlayer sp,
                                                         PlayerCausalState st, int ringRadius) {
        ServerLevel targetLevel = st.spectatorDim == null ? sp.serverLevel() : server.getLevel(st.spectatorDim);
        if (targetLevel == null) targetLevel = server.overworld();
        if (ringRadius == 0) {
            Vec3 anchor = st.impactPos.lengthSqr() > 0.0 ? st.impactPos : sp.position();
            Vec3 safe = findSafeStandingPos(targetLevel, sp, anchor);
            if (safe != null && finishSafeReturn(sp, targetLevel, safe, st.spectatorYaw)) {
                return true;
            }
            ServerLevel overworld = server.overworld();
            BlockPos spawn = overworld.getSharedSpawnPos();
            overworld.getChunk(spawn.getX() >> 4, spawn.getZ() >> 4);
            int spawnY = Math.max(overworld.getMinBuildHeight() + 2,
                    overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ()));
            Vec3 safeSpawn = findSafeStandingPos(overworld, sp, new Vec3(spawn.getX() + 0.5, spawnY, spawn.getZ() + 0.5));
            return safeSpawn != null && finishSafeReturn(sp, overworld, safeSpawn, st.spectatorYaw);
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        int minY = overworld.getMinBuildHeight() + 1;
        int maxY = overworld.getMaxBuildHeight() - 2;
        for (int[] dir : SAFE_RING_DIRS) {
            int x = spawn.getX() + dir[0] * ringRadius;
            int z = spawn.getZ() + dir[1] * ringRadius;
            overworld.getChunk(x >> 4, z >> 4);
            int surfaceY = Mth.clamp(overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), minY, maxY);
            Vec3 safe = findSafeStandingPos(overworld, sp, new Vec3(x + 0.5, surfaceY, z + 0.5));
            if (safe != null && finishSafeReturn(sp, overworld, safe, st.spectatorYaw)) {
                return true;
            }
        }
        return false;
    }

    private static boolean finishSafeReturn(ServerPlayer sp, ServerLevel level, Vec3 safePos, float yaw) {
        sp.teleportTo(level, safePos.x, safePos.y, safePos.z, yaw, 0.0F);
        // ServerPlayer#teleportTo returns void and can be vetoed by dimension-travel or teleport hooks.
        if (sp.serverLevel() != level || sp.position().distanceToSqr(safePos) > 1.0) {
            return false;
        }
        if (!isSafeStandingSpot(level, sp, sp.position())) {
            return false;
        }
        sp.setDeltaMovement(Vec3.ZERO);
        sp.resetFallDistance();
        sp.setGameMode(GameType.SURVIVAL);
        return sp.gameMode.getGameModeForPlayer() == GameType.SURVIVAL;
    }

    @Nullable
    private static Vec3 findSafeStandingPos(ServerLevel level, ServerPlayer player, Vec3 origin) {
        int baseX = Mth.floor(origin.x);
        int baseZ = Mth.floor(origin.z);
        int minY = level.getMinBuildHeight() + 1;
        int maxY = level.getMaxBuildHeight() - 2;
        if (level.dimension().equals(Level.NETHER) && origin.y < 126.0) {
            maxY = Math.min(maxY, 124);
        }
        int startY = Mth.clamp(Mth.floor(origin.y), minY, maxY);
        int searchTop = Math.min(maxY, startY + 32);

        for (int[] off : SAFE_RETURN_XZ) {
            int x = baseX + off[0];
            int z = baseZ + off[1];
            level.getChunk(x >> 4, z >> 4);
            // 先沿复原后的地形由原落点向上寻找最近的安全站位，避免卡死在被倒带填满的岩体中
            for (int y = startY; y <= searchTop; y++) {
                Vec3 candidate = new Vec3(x + 0.5, y, z + 0.5);
                if (isSafeStandingSpot(level, player, candidate)) return candidate;
            }
            for (int y = startY - 1; y >= Math.max(minY, startY - 8); y--) {
                Vec3 candidate = new Vec3(x + 0.5, y, z + 0.5);
                if (isSafeStandingSpot(level, player, candidate)) return candidate;
            }
            int surfaceY = Mth.clamp(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), minY, maxY);
            Vec3 surface = new Vec3(x + 0.5, surfaceY, z + 0.5);
            if (isSafeStandingSpot(level, player, surface)) return surface;
        }
        return null;
    }

    private static boolean isSafeStandingSpot(ServerLevel level, ServerPlayer player, Vec3 pos) {
        AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(pos);
        if (!level.getWorldBorder().isWithinBounds(box)) return false;
        BlockPos feet = BlockPos.containing(pos);
        BlockPos head = feet.above();
        BlockPos below = feet.below();
        BlockState belowState = level.getBlockState(below);
        if (belowState.getCollisionShape(level, below).isEmpty()) return false;
        if (belowState.is(Blocks.MAGMA_BLOCK) || belowState.is(Blocks.FIRE) || belowState.is(Blocks.SOUL_FIRE)
                || level.getFluidState(below).is(FluidTags.LAVA)) {
            return false;
        }
        BlockState feetState = level.getBlockState(feet);
        BlockState headState = level.getBlockState(head);
        if (feetState.isSuffocating(level, feet) || headState.isSuffocating(level, head)) return false;
        if (feetState.is(Blocks.FIRE) || feetState.is(Blocks.SOUL_FIRE)
                || headState.is(Blocks.FIRE) || headState.is(Blocks.SOUL_FIRE)
                || level.getFluidState(feet).is(FluidTags.LAVA)
                || level.getFluidState(head).is(FluidTags.LAVA)) {
            return false;
        }
        return level.noBlockCollision(player, box);
    }

    /**
     * 第一击「因果律之罚」：漫天惨白青蓝分形闪电静谧劈落，最高规格即死，强制打回生存模式！
     */
    private static void executeStrikeOne(ServerPlayer sp, PlayerCausalState st) {
        FalseWorldEngine.abortIfActive(sp);
        ServerLevel level = sp.serverLevel();
        setStrikeImpact(sp, st);
        spawnSilentCausalLightning(sp, st.impactPos, 1.0F, 34.0F);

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

    private static void setStrikeImpact(ServerPlayer sp, PlayerCausalState st) {
        st.impactPos = sp.position();
        st.spectatorDim = sp.serverLevel().dimension();
        st.spectatorYaw = sp.getYRot();
        Vec3 forward = Vec3.directionFromRotation(0.0F, st.spectatorYaw);
        st.spectatorAnchor = st.impactPos.subtract(forward.scale(8.0)).add(0.0, 7.5, 0.0);
    }

    /**
     * 第二击「因果律之罚」：将玩家劈入旁观者模式俯瞰大地，同时展开「因果律修正」水平扫描线倒带回放！
     */
    private static void executeStrikeTwoAndBeginRewind(MinecraftServer server, ServerPlayer sp, PlayerCausalState st) {
        if (!sp.isAlive()) {
            sp = server.getPlayerList().respawn(sp, false, Entity.RemovalReason.DISCARDED);
            sp.connection.player = sp;
        }

        // 第二击象征性清空防护并强行剥夺现世干涉，打入旁观者模式！
        stripAllProtections(sp);
        sp.setGameMode(GameType.SPECTATOR);
        ServerLevel anchorLevel = st.spectatorDim == null ? null : server.getLevel(st.spectatorDim);
        if (anchorLevel == null) {
            setStrikeImpact(sp, st);
            anchorLevel = sp.serverLevel();
        }
        Vec3 view = st.spectatorAnchor;
        // Frame the lower bolt and keep the impact site in the lower part of the view.
        sp.teleportTo(anchorLevel, view.x, view.y, view.z, st.spectatorYaw, 24.0F);
        spawnSilentCausalLightning(sp, st.impactPos, 2.0F, 16.0F);

        sp.displayClientMessage(
                Component.translatable("message.wanyeyouri.causal_strike_2").withStyle(ChatFormatting.AQUA),
                true);

        // 启动因果律修正：立即取消施法者所有未完成的地形作业与大日领域，撤销无穷裂痕，并开启倒序复原！
        com.wanyeyouri.item.NirvanaTerrainSculptor.cancelPending(sp.getUUID());
        com.wanyeyouri.item.NirvanaDomainHandler.deactivateDomain(sp);
        AnnihilationScarScheduler.revoke(server, sp.getUUID(), st.runId);
        st.phase = Phase.REWINDING;
        st.journalGeneration = CausalJournal.getGeneration();
        st.stageTimer = 0;
        st.rewindFinished = false;
        claimRewindForPlayer(sp.getUUID(), st);
        sendCorrectionHud(sp, 60.0F);
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.CAUSAL_REWIND.get(), SoundSource.PLAYERS, 0.85F, 1.0F);
    }

    /**
     * 第三击「因果律之罚 · 存在抹除」：彻底灰飞烟灭——清空玩家数据、删除 playerdata/<uuid>.dat、永久禁止该 UUID 进入此存档！
     */
    private static void executeStrikeThree(ServerPlayer sp, PlayerCausalState st) {
        spawnSilentCausalLightning(sp, sp.position(), 3.0F, 52.0F);
        st.phase = st.dryRunNoKick ? Phase.ERASED : Phase.ERASING;
        st.stageTimer = 0;
        if (st.dryRunNoKick) sp.displayClientMessage(Component.translatable("message.wanyeyouri.causal_erased"), true);
    }

    private static void eraseExistence(MinecraftServer server, ServerPlayer sp, PlayerCausalState st,
                                       CausalExistenceSavedData data) {
        if (!markErased(server, sp.getUUID(), st, data)) return;
        sp.getInventory().clearContent();
        sp.getEnderChestInventory().clearContent();
        sp.setExperienceLevels(0);
        sp.setExperiencePoints(0);
        sp.totalExperience = 0;
        sp.removeAllEffects();
        sp.connection.disconnect(Component.translatable("message.wanyeyouri.causal_erased"));
    }

    private static boolean markErased(MinecraftServer server, UUID id, PlayerCausalState state,
                                      CausalExistenceSavedData data) {
        data.markErased(id);
        data.markPendingDelete(id);
        if (!data.flushPendingDelete(server, id)) {
            data.restore(id);
            saveState(data, id, state);
            return false;
        }
        state.phase = Phase.ERASED;
        PENDING_DATA_DELETE.put(id, server.getTickCount() + 3);
        return true;
    }

    private static void processPendingDataDeletes(MinecraftServer server, CausalExistenceSavedData data, int now) {
        boolean deleted = false;
        Iterator<Map.Entry<UUID, Integer>> it = PENDING_DATA_DELETE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            UUID uuid = entry.getKey();
            if (!data.isErased(uuid) || !data.getPendingDeleteUuids().contains(uuid)) {
                it.remove();
            } else if (now - entry.getValue() >= 0 && server.getPlayerList().getPlayer(uuid) == null) {
                if (data.flushPendingDelete(server, uuid) && deletePlayerDataFiles(server, uuid)) {
                    data.clearPendingDelete(uuid);
                    deleted = true;
                    it.remove();
                } else {
                    entry.setValue(now + 40);
                }
            }
        }
        if (deleted) server.overworld().getDataStorage().save();
    }

    private static boolean deletePlayerDataFiles(MinecraftServer server, UUID uuid) {
        try {
            Path dir = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
            Files.deleteIfExists(dir.resolve(uuid + ".dat"));
            Files.deleteIfExists(dir.resolve(uuid + ".dat_old"));
            return true;
        } catch (IOException | SecurityException t) {
            WanYeYouRi.LOGGER.warn("Failed to remove erased player data for {}", uuid, t);
            return false;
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

    private static void sendCorrectionHud(ServerPlayer sp, float durationTicks) {
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_CAUSAL_CORRECTION_HUD, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                1.0F, durationTicks));
    }

    private static void spawnSilentCausalLightning(ServerPlayer sp, Vec3 impact, float stage, float durationTicks) {
        ServerLevel level = sp.serverLevel();
        // 悄无声息、冷冽霸道的因果雷音效（非喧闹雷声）
        level.playSound(null, impact.x, impact.y, impact.z,
                WanYeSounds.CAUSAL_STRIKE.get(), SoundSource.PLAYERS, 0.90F, 1.0F - (stage - 1.0F) * 0.06F);
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_CAUSAL_LIGHTNING, sp.getId(),
                impact.x, impact.y, impact.z,
                impact.x, impact.y + 34.0, impact.z,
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
