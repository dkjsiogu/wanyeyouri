package com.wanyeyouri.causal;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.AnnihilationScarScheduler;
import com.wanyeyouri.causal.CausalExistenceSavedData.SavedCausalTimer;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.item.NirvanaCausalEngine;
import com.wanyeyouri.item.NirvanaDomainHandler;
import com.wanyeyouri.item.NirvanaTerrainSculptor;
import com.wanyeyouri.trirealm.TriRealmEngine;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 首击即死并立即转入旁观回放，末击在回放结束后永久抹除。 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class CausalLawEngine {
    /** 8 分 20 秒 = 500 秒 = 10,000 ticks（太阳光抵达地球的时间）。 */
    public static final int DEFAULT_DURATION_TICKS = 10_000;

    public enum Phase {
        COUNTDOWN, REWINDING, WAIT_STRIKE_3, ERASING, ERASED
    }

    // Older saves may be between the old first and second strikes.
    private static Phase savedPhase(String name) {
        return switch (name) {
            case "WAIT_STRIKE_2" -> Phase.REWINDING;
            default -> Phase.valueOf(name);
        };
    }

    private static boolean spectatorLocked(PlayerCausalState state) {
        return state != null && (state.phase == Phase.REWINDING || state.phase == Phase.WAIT_STRIKE_3
                || state.phase == Phase.ERASING);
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
        return getOrStartState(player, false);
    }

    /** Start the sentence before a weapon's first world mutation on the pickup/attack tick. */
    public static void ensureRecordingFor(ServerPlayer sp) {
        MinecraftServer server = sp.getServer();
        if (server == null || CausalExistenceSavedData.get(server).isErased(sp.getUUID())) return;
        PlayerCausalState state = STATES.get(sp.getUUID());
        if (state == null) {
            getOrStartState(sp);
        } else if (needsJournal(state)) {
            CausalJournal.beginRecording();
        }
    }

    private static PlayerCausalState getOrStartState(ServerPlayer player, boolean dryRun) {
        return STATES.computeIfAbsent(player.getUUID(), id -> {
            boolean adoptPreRecorded = CausalJournal.isRecording() && STATES.isEmpty();
            if (!adoptPreRecorded) {
                CausalJournal.beginSentenceEpoch();
            }
            long startSeq = adoptPreRecorded ? 1L : CausalJournal.currentSeq();
            CausalJournal.beginRecording();
            PlayerCausalState state = new PlayerCausalState();
            state.journalGeneration = CausalJournal.getGeneration();
            state.startSeq = startSeq;
            state.dryRunNoKick = dryRun;
            if (!dryRun) {
                var data = CausalExistenceSavedData.get(player.serverLevel().getServer());
                state.runId = data.allocateRunId();
                saveState(data, id, state);
            }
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
        if (st.phase != Phase.COUNTDOWN) return;
        st.ticksRemaining = (int) Math.clamp(seconds * 20L, 1L, Integer.MAX_VALUE);
        st.stageTimer = 0;
        st.dryRunNoKick = false;
        st.rewindFinished = false;
        st.journalGeneration = CausalJournal.getGeneration();
        CausalJournal.beginRecording();
        saveState(CausalExistenceSavedData.get(player.serverLevel().getServer()), player.getUUID(), st);
    }

    /** 供指令或演示立刻触发 8 分 20 秒因果律之罚与修正全流程！ */
    public static void triggerNow(ServerPlayer player, boolean dryRunNoKick) {
        PlayerCausalState st = getOrStartState(player, dryRunNoKick);
        if (st.phase != Phase.COUNTDOWN) return;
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
            if (st.phase == Phase.REWINDING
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
            return usesJournal(savedPhase(saved.phaseName()));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean needsJournal(PlayerCausalState state) {
        return state.phase == Phase.COUNTDOWN
                || (state.phase == Phase.REWINDING && !state.rewindFinished);
    }

    private static boolean usesJournal(Phase phase) {
        return phase == Phase.COUNTDOWN || phase == Phase.REWINDING;
    }

    private static void saveState(CausalExistenceSavedData data, UUID id, PlayerCausalState state) {
        if (state.dryRunNoKick) return;
        data.setJournalGeneration(CausalJournal.getGeneration());
        if (state.phase == Phase.ERASED) {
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
            disconnectErased(sp, data);
            return;
        }
        PlayerCausalState active = STATES.get(id);
        if (active != null) {
            if (needsJournal(active)) CausalJournal.beginRecording();
            if (spectatorLocked(active)) resumeSpectator(server, sp, active);
            return;
        }
        SavedCausalTimer timer = data.getTimer(id);
        if (timer == null) return;
        if ("SAFE_RETURN_PENDING".equals(timer.phaseName())) {
            data.removeTimer(id);
            if (sp.isSpectator()) sp.setGameMode(GameType.SURVIVAL);
            return;
        }
        PlayerCausalState state = new PlayerCausalState();
        try {
            state.phase = savedPhase(timer.phaseName());
        } catch (IllegalArgumentException ignored) {
            data.removeTimer(id);
            return;
        }
        if (state.phase == Phase.ERASED) {
            data.markErased(id);
            queueDataDelete(server, data, id);
            data.flushPendingDelete(server, id);
            disconnectErased(sp, data);
            return;
        }
        state.runId = timer.runId() == 0 ? data.allocateRunId() : timer.runId();
        state.ticksRemaining = Math.max(0, timer.ticksRemaining());
        state.stageTimer = "WAIT_STRIKE_2".equals(timer.phaseName()) ? 0 : Math.max(0, timer.stageTimer());
        state.aliveAfterStrike1Ticks = Math.max(0, timer.aliveAfterStrike1Ticks());
        state.spectatorDim = timer.spectatorDim();
        state.spectatorAnchor = new Vec3(timer.sx(), timer.sy(), timer.sz());
        state.impactPos = new Vec3(timer.impactX(), timer.impactY(), timer.impactZ());
        state.spectatorYaw = timer.syaw();
        state.journalGeneration = timer.journalGeneration();
        state.rewindFinished = timer.rewindFinished();
        if (state.journalGeneration != CausalJournal.getGeneration()) {
            // The journal lives in memory. Resume the sentence even when a restart lost earlier entries.
            if (needsJournal(state)) {
                WanYeYouRi.LOGGER.warn("Resuming causal sentence {} for {} with a new journal after restart", state.phase, id);
            }
            state.journalGeneration = CausalJournal.getGeneration();
        }
        state.startSeq = CausalJournal.currentSeq();
        STATES.put(id, state);
        if (needsJournal(state)) {
            CausalJournal.beginSentenceEpoch();
            CausalJournal.beginRecording();
        }
        if (spectatorLocked(state)) {
            stopDestruction(server, sp, state);
            resumeSpectator(server, sp, state);
        }
        saveState(data, id, state);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onChangeGameMode(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && spectatorLocked(STATES.get(sp.getUUID()))) {
            event.setCanceled(event.getNewGameMode() != GameType.SPECTATOR);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRespawnPosition(PlayerRespawnPositionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        PlayerCausalState st = STATES.get(sp.getUUID());
        if (!spectatorLocked(st) || st.spectatorDim == null) return;
        ServerLevel level = sp.serverLevel().getServer().getLevel(st.spectatorDim);
        if (level != null) {
            event.setDimensionTransition(new DimensionTransition(level, st.spectatorAnchor, Vec3.ZERO,
                    st.spectatorYaw, 26.0F, DimensionTransition.DO_NOTHING));
        }
    }

    // Clone is fired before the vanilla respawn packet is constructed.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer sp && spectatorLocked(STATES.get(sp.getUUID()))) {
            forceSpectator(sp);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        var data = CausalExistenceSavedData.get(sp.serverLevel().getServer());
        if (data.isErased(sp.getUUID())) {
            sp.connection.player = sp;
            disconnectErased(sp, data);
        } else if (spectatorLocked(STATES.get(sp.getUUID()))) {
            forceSpectator(sp);
            clearPossessions(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        MinecraftServer server = sp.serverLevel().getServer();
        UUID id = sp.getUUID();
        CausalExistenceSavedData data = CausalExistenceSavedData.get(server);
        PlayerCausalState state = STATES.get(id);
        if (state != null && state.phase == Phase.ERASING && !state.dryRunNoKick) {
            // Closing the connection during the last flash cannot evade the sentence.
            commitErasure(server, sp, state, data);
        }
        if (data.isErased(id)) {
            queueDataDelete(server, data, id);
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
            CausalJournal.recordBlockBeforeChangeWithoutContainerItems(sl, event.getPos(), event.getState());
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
                    CausalJournal.recordBlockBeforeChangeWithoutContainerItems(sl, pos, st);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onLivingDrops(LivingDropsEvent event) {
        if (isUnderCausalExecution(event.getEntity().getUUID())) {
            event.getDrops().clear();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onExperienceDrop(LivingExperienceDropEvent event) {
        if (isUnderCausalExecution(event.getEntity().getUUID())) {
            event.setDroppedExperience(0);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onArtifactJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        Entity entity = event.getEntity();
        if (!CausalJournal.isArtifact(entity)) return;
        if (!event.loadedFromDisk() && !CAUSAL_EXECUTION_SET.isEmpty() && CausalJournal.isDrop(entity)) {
            for (UUID id : CAUSAL_EXECUTION_SET) {
                ServerPlayer target = sl.getServer().getPlayerList().getPlayer(id);
                if (target != null && target.level() == sl && entity.distanceToSqr(target) <= 24.0 * 24.0) {
                    event.setCanceled(true);
                    return;
                }
            }
        }
        if (CausalJournal.shouldSuppressArtifact(sl, entity, event.loadedFromDisk())) {
            event.setCanceled(true);
        } else if (!event.loadedFromDisk() && CausalJournal.isRecording()) {
            CausalJournal.recordSpawnedArtifact(sl, entity);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        Entity entity = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (entity instanceof ServerPlayer sp && sp.getRemovalReason() == Entity.RemovalReason.UNLOADED_WITH_PLAYER
                && PENDING_DATA_DELETE.containsKey(sp.getUUID())) {
            // PlayerList.remove has written all four files. Integrated servers may stop before another tick.
            MinecraftServer server = level.getServer();
            var data = CausalExistenceSavedData.get(server);
            if (data.isErased(sp.getUUID()) && data.flushPendingDelete(server, sp.getUUID())
                    && deletePlayerDataFiles(server, sp.getUUID())) {
                data.clearPendingDelete(sp.getUUID());
                PENDING_DATA_DELETE.remove(sp.getUUID());
            }
        } else if (entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()
                && CausalJournal.isArtifact(entity)) {
            CausalJournal.forgetDestroyedArtifact(entity.getUUID());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onCausalEffectRemoval(MobEffectEvent.Remove event) {
        if (event.getEntity() instanceof ServerPlayer sp && (isUnderCausalExecution(sp.getUUID())
                || spectatorLocked(STATES.get(sp.getUUID())))) event.setCanceled(false);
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

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        CausalExistenceSavedData exileData = CausalExistenceSavedData.get(server);
        int now = server.getTickCount();
        processPendingDataDeletes(server, exileData, now);
        CausalJournal.RewindCompletion completion = CausalJournal.stepRewind(server);
        if (completion != null) {
            PlayerCausalState finished = STATES.get(completion.owner());
            if (finished != null && finished.phase == Phase.REWINDING) {
                if (completion.incomplete() || CausalJournal.wasTruncatedSince(finished.startSeq)) {
                    WanYeYouRi.LOGGER.warn("Incomplete causal journal for {} (last skipped entry {})",
                            completion.owner(), completion.maxSkippedSeq());
                }
                finished.rewindFinished = true;
                saveState(exileData, completion.owner(), finished);
            }
        }

        // 1) 侦测任何新拿起「万业有日涅槃无枝」的玩家，启动 8 分 20 秒因果计时与历史记录
        for (ServerPlayer sp : List.copyOf(server.getPlayerList().getPlayers())) {
            if (exileData.isErased(sp.getUUID())) {
                disconnectErased(sp, exileData);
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
            if (exileData.isErased(uuid)) continue;
            if (sp == null && st.phase == Phase.COUNTDOWN) continue;
            if (sp != null && spectatorLocked(st)) {
                if (!sp.isAlive()) sp = resumeSpectator(server, sp, st);
                else forceSpectator(sp);
            }

            Phase previousPhase = st.phase;
            switch (st.phase) {
                case COUNTDOWN -> {
                    if (--st.ticksRemaining == 200) {
                        sp.displayClientMessage(Component.translatable("message.wanyeyouri.causal_warning")
                                .withStyle(ChatFormatting.AQUA), true);
                    }
                    if (st.ticksRemaining <= 0) executeStrikeOneAndBeginRewind(server, sp, st);
                }
                case REWINDING -> {
                    st.stageTimer++;
                    if (!st.rewindFinished && !CausalJournal.hasActiveRewind()) {
                        CausalJournal.tryStartRewind(uuid, st.startSeq);
                    }
                    if (sp != null && st.stageTimer % 25 == 1) {
                        sendCorrectionHud(sp, 36.0F);
                    }
                    if (sp != null && st.stageTimer % 52 == 1) {
                        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                                WanYeSounds.CAUSAL_REWIND.get(), SoundSource.PLAYERS, 0.78F, 1.0F);
                    }
                    if (st.rewindFinished && st.stageTimer >= 65) {
                        st.phase = Phase.WAIT_STRIKE_3;
                        st.stageTimer = 0;
                        if (sp != null) {
                            sp.displayClientMessage(
                                    Component.translatable("message.wanyeyouri.causal_restored")
                                            .withStyle(ChatFormatting.WHITE),
                                    true);
                        }
                    }
                }
                case WAIT_STRIKE_3 -> {
                    st.stageTimer++;
                    if (sp != null && st.dryRunNoKick && st.stageTimer == 25) sendCorrectionHud(sp, 36.0F);
                    if (st.stageTimer >= 45) {
                        if (sp != null) executeFinalErasure(sp, st);
                        else {
                            st.phase = Phase.ERASING;
                            st.stageTimer = 0;
                        }
                    }
                }
                case ERASING -> {
                    if (++st.stageTimer >= 18) {
                        if (sp != null) eraseExistence(server, sp, st, exileData);
                        else eraseOfflineExistence(server, uuid, st, exileData);
                    }
                }
                case ERASED -> {
                }
            }
            if (previousPhase != st.phase || now % 40 == 0) saveState(exileData, uuid, st);
        }
        syncJournalRecording(server);
    }

    private static void stopDestruction(MinecraftServer server, ServerPlayer sp, PlayerCausalState st) {
        com.wanyeyouri.mingzi.ChangShiMingZiEngine.deactivateSession(sp, false);
        FalseWorldEngine.abortIfActive(sp);
        TriRealmEngine.forceDeactivate(sp);
        NirvanaDomainHandler.deactivateDomain(sp);
        NirvanaTerrainSculptor.cancelPending(sp.getUUID());
        AnnihilationScarScheduler.revoke(server, sp.getUUID(), st.runId);
    }

    private static void executeStrikeOneAndBeginRewind(MinecraftServer server, ServerPlayer sp, PlayerCausalState st) {
        st.phase = Phase.REWINDING;
        stopDestruction(server, sp, st);
        setStrikeImpact(sp, st);
        st.journalGeneration = CausalJournal.getGeneration();
        st.stageTimer = 0;
        st.rewindFinished = false;
        sp.displayClientMessage(Component.translatable("message.wanyeyouri.causal_strike_1")
                .withStyle(ChatFormatting.AQUA), true);
        spawnSilentCausalLightning(sp, st.impactPos, 3.0F, 34.0F);

        // Suppress DeathScreen only on this connection. A late PERFORM_RESPAWN is ignored for a live player.
        sp.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.IMMEDIATE_RESPAWN, 1.0F));
        executeAbsoluteInstantKill(sp.serverLevel(), sp);
        sp = resumeSpectator(server, sp, st);
        sp.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.IMMEDIATE_RESPAWN,
                sp.serverLevel().getGameRules().getBoolean(GameRules.RULE_DO_IMMEDIATE_RESPAWN) ? 1.0F : 0.0F));

        CausalJournal.tryStartRewind(sp.getUUID(), st.startSeq);
        sendCorrectionHud(sp, 60.0F);
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.CAUSAL_REWIND.get(), SoundSource.PLAYERS, 0.85F, 1.0F);
    }

    private static void setStrikeImpact(ServerPlayer sp, PlayerCausalState st) {
        st.impactPos = sp.position();
        st.spectatorDim = sp.serverLevel().dimension();
        st.spectatorYaw = sp.getYRot();
        Vec3 forward = Vec3.directionFromRotation(0.0F, st.spectatorYaw);
        double distance = (7.5 + sp.getEyeHeight()) / Math.tan(Math.toRadians(26.0));
        st.spectatorAnchor = st.impactPos.subtract(forward.scale(distance)).add(0.0, 7.5, 0.0);
    }

    private static void forceSpectator(ServerPlayer sp) {
        if (!sp.isSpectator()) sp.setGameMode(GameType.SPECTATOR);
        if (!sp.isSpectator() && sp.gameMode.changeGameModeForPlayer(GameType.SPECTATOR)) {
            sp.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE,
                    GameType.SPECTATOR.getId()));
        }
    }

    private static ServerPlayer resumeSpectator(MinecraftServer server, ServerPlayer sp, PlayerCausalState st) {
        if (!sp.isAlive()) {
            BlockPos respawnPos = sp.getRespawnPosition();
            ResourceKey<Level> respawnDim = sp.getRespawnDimension();
            ServerLevel respawnLevel = respawnDim == null ? null : server.getLevel(respawnDim);
            BlockState respawnAnchor = respawnLevel == null || respawnPos == null
                    ? null : respawnLevel.getBlockState(respawnPos);
            Integer anchorCharges = respawnAnchor != null && respawnAnchor.getBlock() instanceof RespawnAnchorBlock
                    ? respawnAnchor.getValue(RespawnAnchorBlock.CHARGE) : null;
            sp = server.getPlayerList().respawn(sp, false, Entity.RemovalReason.DISCARDED);
            sp.connection.player = sp;
            if (respawnLevel != null && respawnPos != null && anchorCharges != null
                    && respawnLevel.getBlockState(respawnPos).getBlock() instanceof RespawnAnchorBlock) {
                BlockState current = respawnLevel.getBlockState(respawnPos);
                if (current.getValue(RespawnAnchorBlock.CHARGE) != anchorCharges) {
                    respawnLevel.setBlock(respawnPos, current.setValue(RespawnAnchorBlock.CHARGE, anchorCharges),
                            Block.UPDATE_ALL);
                }
            }
        }
        forceSpectator(sp);
        clearPossessions(sp);
        ServerLevel level = st.spectatorDim == null ? null : server.getLevel(st.spectatorDim);
        if (level == null) {
            setStrikeImpact(sp, st);
            level = sp.serverLevel();
        }
        Vec3 view = st.spectatorAnchor;
        sp.teleportTo(level, view.x, view.y, view.z, st.spectatorYaw, 26.0F);
        sp.setDeltaMovement(Vec3.ZERO);
        sp.resetFallDistance();
        return sp;
    }

    private static void executeFinalErasure(ServerPlayer sp, PlayerCausalState st) {
        sp.setCamera(sp);
        spawnSilentCausalLightning(sp, sp.position(), 3.0F, 52.0F);
        st.phase = Phase.ERASING;
        st.stageTimer = 0;
    }

    private static void eraseExistence(MinecraftServer server, ServerPlayer sp, PlayerCausalState st,
                                       CausalExistenceSavedData data) {
        commitErasure(server, sp, st, data);
        if (st.dryRunNoKick) {
            sp.displayClientMessage(Component.translatable("message.wanyeyouri.causal_erased"), true);
        } else {
            disconnectErased(sp, data);
        }
    }

    private static void eraseOfflineExistence(MinecraftServer server, UUID uuid, PlayerCausalState st,
                                              CausalExistenceSavedData data) {
        st.phase = Phase.ERASED;
        if (st.dryRunNoKick) return;
        data.markErased(uuid);
        queueDataDelete(server, data, uuid);
        if (!data.flushPendingDelete(server, uuid)) {
            WanYeYouRi.LOGGER.error("Offline causal exile for {} awaits durable storage, retrying before file deletion", uuid);
        }
    }

    private static void commitErasure(MinecraftServer server, ServerPlayer sp, PlayerCausalState st,
                                       CausalExistenceSavedData data) {
        clearPossessions(sp);
        CausalJournal.discardTrackedArtifacts(sp.serverLevel(), sp.getBoundingBox().inflate(24.0));
        st.phase = Phase.ERASED;
        if (st.dryRunNoKick) return;
        UUID id = sp.getUUID();
        data.markErased(id);
        queueDataDelete(server, data, id);
        // Keep the in-memory lock even on I/O failure. Retry persistence before deleting any files.
        if (!data.flushPendingDelete(server, id)) {
            WanYeYouRi.LOGGER.error("Causal exile for {} awaits durable storage, retrying before file deletion", id);
        }
    }

    private static void queueDataDelete(MinecraftServer server, CausalExistenceSavedData data, UUID id) {
        data.markPendingDelete(id);
        PENDING_DATA_DELETE.putIfAbsent(id, server.getTickCount() + 3);
    }

    private static void disconnectErased(ServerPlayer sp, CausalExistenceSavedData data) {
        queueDataDelete(sp.serverLevel().getServer(), data, sp.getUUID());
        sp.connection.disconnect(Component.translatable("message.wanyeyouri.causal_erased"));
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
            Files.deleteIfExists(server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(uuid + ".json"));
            Files.deleteIfExists(server.getWorldPath(LevelResource.PLAYER_STATS_DIR).resolve(uuid + ".json"));
            if (server.isSingleplayer() && server.getWorldData() instanceof PrimaryLevelData pld) {
                try {
                    CompoundTag loadedPlayerTag = pld.getLoadedPlayerTag();
                    if (loadedPlayerTag != null) {
                        for (String key : List.copyOf(loadedPlayerTag.getAllKeys())) loadedPlayerTag.remove(key);
                    }
                } catch (Throwable t) {
                    WanYeYouRi.LOGGER.warn("Failed to clear the singleplayer loaded player cache for {}", uuid, t);
                }
            }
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
        if (!CAUSAL_EXECUTION_SET.add(id)) return;
        boolean silent = target.isSilent();
        try {
            target.setSilent(true);
            clearPossessions(target);
            stripAllProtections(target);
            if (!target.isAlive()) return;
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
            target.setSilent(silent);
            CAUSAL_EXECUTION_SET.remove(id);
        }
    }

    private static void clearPossessions(ServerPlayer sp) {
        sp.containerMenu.setCarried(ItemStack.EMPTY);
        sp.inventoryMenu.setCarried(ItemStack.EMPTY);
        sp.inventoryMenu.clearCraftingContent();
        sp.getInventory().clearContent();
        if (sp.containerMenu != sp.inventoryMenu) {
            sp.closeContainer();
            sp.getInventory().clearContent();
        }
        sp.getEnderChestInventory().clearContent();
        sp.setExperienceLevels(0);
        sp.setExperiencePoints(0);
        sp.totalExperience = 0;
        sp.removeAllEffects();
        sp.inventoryMenu.broadcastChanges();
    }

    private static void stripAllProtections(ServerPlayer target) {
        target.getAbilities().invulnerable = false;
        target.onUpdateAbilities();
        target.setInvulnerable(false);
        target.invulnerableTime = 0;
        target.setAbsorptionAmount(0.0F);
    }

    private static void sendCorrectionHud(ServerPlayer sp, float durationTicks) {
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_CAUSAL_CORRECTION_HUD, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                1.0F, durationTicks));
    }

    private static void spawnSilentCausalLightning(ServerPlayer sp, Vec3 impact, float stage, float durationTicks) {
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
