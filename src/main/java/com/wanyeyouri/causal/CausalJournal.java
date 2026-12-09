package com.wanyeyouri.causal;

import com.wanyeyouri.item.NirvanaTerrainSculptor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 因果律历史账本：记录拿起「万业有日涅槃无枝」后发生的一切方块变动、整区块视距涤空快照与死亡生灵，
 * 供 8 分 20 秒后的「因果律修正」按时间倒序分帧回放复原！
 *
 * <p>针对百万方块「涤空」采用 {@link PalettedContainer#copy()} 轻量区块节快照（单区块约 15KB），
 * 即使清空整片视距也能 100% 逆向回放重现整片大陆与山脉且绝不爆内存！</p>
 */
public final class CausalJournal {
    private static final int FAST_RESTORE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int MAX_BLOCK_DELTAS = 260_000;
    private static final int MAX_CHUNK_SNAPSHOTS = 420;
    private static final int MAX_DEAD_ENTITIES = 256;
    private static final int MAX_RESURRECTED_MEMORY = 1024;

    private record DimBlockKey(ResourceKey<Level> dim, long posLong) {
    }

    public record DimChunkKey(ResourceKey<Level> dim, long chunkLong) {
    }

    public record BlockDelta(ResourceKey<Level> dim, long posLong, BlockState originalState,
                             @Nullable CompoundTag blockEntityTag) {
    }

    public record ChunkSnapshot(DimChunkKey key, List<SectionCopy> sections,
                                Map<BlockPos, CompoundTag> blockEntities, BitSet changedBlocks) {
    }

    public record SectionCopy(int sectionIndex, PalettedContainer<BlockState> states) {
    }

    public record DeadEntityRecord(ResourceKey<Level> dim, CompoundTag nbt, Vec3 pos, @Nullable UUID originalUuid) {
        public DeadEntityRecord(ResourceKey<Level> dim, CompoundTag nbt, Vec3 pos) {
            this(dim, nbt, pos, nbt.hasUUID("UUID") ? nbt.getUUID("UUID") : null);
        }
    }

    private record SequencedEntry(long seq, long epoch, Object payload) {
    }

    private static volatile boolean recordingActive = false;
    private static volatile boolean applyingRewindWrite = false;

    /** 按单调递增序号记录事件；当某位玩家进入修正阶段时仅摘出其 startSeq 之后的区段独占回放。 */
    private static final Deque<SequencedEntry> TIMELINE = new ArrayDeque<>();
    /** 当前独占回放持有者的倒序队列（队首为最新记录，保证逐帧逆向回放且不阻塞其他玩家继续记录）。 */
    private static final Deque<SequencedEntry> ACTIVE_REWIND_QUEUE = new ArrayDeque<>();
    private static final Map<DimBlockKey, Long> SEEN_BLOCK_FIRST_STATE = new HashMap<>();
    private static final Map<DimChunkKey, BitSet> SEEN_CHUNK_FIRST_STATE = new HashMap<>();
    /** 跨溯往与因果修正双向复生去重表（不随单次修正重置，防止 14 秒残影窗口内重复复活同一生灵）。 */
    private static final Map<UUID, Boolean> RESURRECTED_VICTIMS = new LinkedHashMap<>(128, 0.75F, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
            return size() > MAX_RESURRECTED_MEMORY;
        }
    };
    private static long generation = 0L;
    private static long currentEpoch = 1L;
    private static long nextSeq = 1L;
    private static long lastTruncationSeq = 0L;
    private static @Nullable UUID activeRewindOwner = null;
    private static int activeRewindChunkEstimate = 0;
    private static boolean activeRewindIncomplete = false;
    private static long activeRewindMaxSkippedSeq = 0L;
    private static int blockCount = 0;
    private static int chunkCount = 0;
    private static int entityCount = 0;
    private static int lastRewindTick = -1;

    private CausalJournal() {
    }

    public static void beginRecording() {
        recordingActive = true;
    }

    public static boolean isRecording() {
        return recordingActive && !applyingRewindWrite;
    }

    public static boolean isRewinding() {
        return activeRewindOwner != null || !ACTIVE_REWIND_QUEUE.isEmpty();
    }

    public static boolean hasActiveRewind() {
        return activeRewindOwner != null;
    }

    @Nullable
    public static UUID getActiveRewindOwner() {
        return activeRewindOwner;
    }

    public static long getGeneration() {
        return generation;
    }

    public static long currentSeq() {
        return nextSeq;
    }

    /**
     * 当新玩家开启一段因果律句子时开启新纪元并清空去重表，
     * 保证此后触碰的任何方块（即便已被更早的在线/离线玩家改过）都会记录新句子起点的真实基线，
     * 避免后启动玩家先回放时遗漏自己造成的改动。
     */
    public static void beginSentenceEpoch() {
        if (!TIMELINE.isEmpty() || !ACTIVE_REWIND_QUEUE.isEmpty()) {
            currentEpoch++;
            SEEN_BLOCK_FIRST_STATE.clear();
            SEEN_CHUNK_FIRST_STATE.clear();
        }
    }

    public static boolean wasTruncatedSince(long startSeq) {
        return lastTruncationSeq >= startSeq;
    }

    private static void markTruncated() {
        lastTruncationSeq = nextSeq++;
    }

    static void startSession(long savedGeneration) {
        generation = Math.max(generation, savedGeneration);
        clearAll();
    }

    public static void clearAll() {
        generation++;
        recordingActive = false;
        applyingRewindWrite = false;
        activeRewindOwner = null;
        activeRewindChunkEstimate = 0;
        activeRewindIncomplete = false;
        activeRewindMaxSkippedSeq = 0L;
        lastRewindTick = -1;
        currentEpoch = 1L;
        nextSeq = 1L;
        lastTruncationSeq = 0L;
        TIMELINE.clear();
        ACTIVE_REWIND_QUEUE.clear();
        RESURRECTED_VICTIMS.clear();
        resetCaptureTracking();
    }

    private static void resetCaptureTracking() {
        SEEN_BLOCK_FIRST_STATE.clear();
        SEEN_CHUNK_FIRST_STATE.clear();
        blockCount = 0;
        chunkCount = 0;
        entityCount = 0;
    }

    public static int pendingRecordCount() {
        return TIMELINE.size() + ACTIVE_REWIND_QUEUE.size();
    }

    public static boolean isChunkCellRecorded(DimChunkKey key, int index) {
        BitSet seen = SEEN_CHUNK_FIRST_STATE.get(key);
        return seen != null && seen.get(index);
    }

    private static boolean isChunkBlockRecorded(ServerLevel level, BlockPos pos) {
        DimChunkKey chunkKey = new DimChunkKey(level.dimension(), ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        BitSet seen = SEEN_CHUNK_FIRST_STATE.get(chunkKey);
        if (seen == null) return false;
        int sectionIndex = level.getSectionIndex(pos.getY());
        if (sectionIndex < 0) return false;
        int index = (sectionIndex << 12) | ((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
        return seen.get(index);
    }

    /**
     * 在方块被武器、爆炸或玩家修改前记录其最初原始状态。
     *
     * @return 当且仅当本次待破坏的原始状态（含方块实体完整 NBT）已被账本首次可靠托管时返回 {@code true}；
     *         未记录、超上限或该格此前已记录其他状态时对容器返回 {@code false}，避免静默清空物品导致丢物。
     */
    public static boolean recordBlockBeforeChange(ServerLevel level, BlockPos pos, BlockState oldState) {
        if (!isRecording() || oldState == null) return false;
        DimBlockKey key = new DimBlockKey(level.dimension(), pos.asLong());
        if (SEEN_BLOCK_FIRST_STATE.containsKey(key) || isChunkBlockRecorded(level, pos)) {
            return !oldState.hasBlockEntity();
        }
        if (blockCount >= MAX_BLOCK_DELTAS) {
            markTruncated();
            return false;
        }
        BlockEntity be = oldState.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        return recordBlockBeforeChange(level, pos, oldState, be == null ? null : be.saveWithFullMetadata(level.registryAccess()));
    }

    static boolean recordBlockBeforeChange(ServerLevel level, BlockPos pos, BlockState oldState,
                                           @Nullable CompoundTag blockEntityTag) {
        if (!isRecording() || oldState == null) return false;
        long posLong = pos.asLong();
        DimBlockKey key = new DimBlockKey(level.dimension(), posLong);
        if (SEEN_BLOCK_FIRST_STATE.containsKey(key) || isChunkBlockRecorded(level, pos)) {
            return !oldState.hasBlockEntity();
        }
        if (blockCount >= MAX_BLOCK_DELTAS) {
            markTruncated();
            return false;
        }
        long seq = nextSeq++;
        SEEN_BLOCK_FIRST_STATE.put(key, seq);
        TIMELINE.addLast(new SequencedEntry(seq, currentEpoch, new BlockDelta(level.dimension(), posLong, oldState,
                blockEntityTag == null ? null : blockEntityTag.copy())));
        blockCount++;
        return !oldState.hasBlockEntity() || blockEntityTag != null;
    }

    /** 在超级大蓄「涤空」直写整区块前，轻量拷贝其全部非空气 LevelChunkSection。 */
    public static void recordChunkBeforeWipe(ServerLevel level, LevelChunk chunk) {
        ChunkSnapshot snapshot = recordChunkBeforeWipe(level, chunk, null,
                level.getMinBuildHeight(), level.getMaxBuildHeight() - 1);
        if (snapshot == null) return;
        for (SectionCopy copy : snapshot.sections()) {
            int start = copy.sectionIndex() << 12;
            snapshot.changedBlocks().set(start, start + 4096);
        }
        finishChunkWipe(snapshot);
    }

    /** Capture the original sections and NBT before the caller starts writing to them. */
    @Nullable
    public static ChunkSnapshot recordChunkBeforeWipe(ServerLevel level, LevelChunk chunk,
                                                      @Nullable byte[][] mask, int minY, int maxY) {
        if (!isRecording()) return null;
        if (chunkCount >= MAX_CHUNK_SNAPSHOTS) {
            markTruncated();
            return null;
        }
        LevelChunkSection[] sections = chunk.getSections();
        List<SectionCopy> copies = new ArrayList<>();
        for (int i = 0; i < sections.length; i++) {
            int sectionY = chunk.getSectionYFromSectionIndex(i) << 4;
            if (sectionY > maxY || sectionY + 15 < minY) continue;
            LevelChunkSection sec = sections[i];
            if (sec != null && !sec.hasOnlyAir()) {
                copies.add(new SectionCopy(i, sec.getStates().copy()));
            }
        }
        if (copies.isEmpty()) return null;

        Map<BlockPos, CompoundTag> blockEntities = new HashMap<>();
        for (BlockPos pos : chunk.getBlockEntitiesPos()) {
            if (pos.getY() < minY || pos.getY() > maxY || mask != null && mask[pos.getX() & 15][pos.getZ() & 15] != 1) {
                continue;
            }
            CompoundTag nbt = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
            if (nbt != null) blockEntities.put(pos.immutable(), nbt);
        }
        return new ChunkSnapshot(new DimChunkKey(level.dimension(), chunk.getPos().toLong()),
                copies, blockEntities, new BitSet());
    }

    /** Keep the first horizon change at each position, including newly affected cells on subsequent wipes. */
    public static void finishChunkWipe(@Nullable ChunkSnapshot snapshot) {
        if (snapshot == null || snapshot.changedBlocks().isEmpty()) return;
        BitSet changed = snapshot.changedBlocks();
        BitSet seen = SEEN_CHUNK_FIRST_STATE.computeIfAbsent(snapshot.key(), key -> new BitSet());
        changed.andNot(seen);
        if (changed.isEmpty()) return;
        if (chunkCount >= MAX_CHUNK_SNAPSHOTS) {
            markTruncated();
            return;
        }
        seen.or(changed);
        TIMELINE.addLast(new SequencedEntry(nextSeq++, currentEpoch, snapshot));
        chunkCount++;
    }

    /** 记录在拿起神兵后被斩杀的生灵，修正时复生回原位。 */
    public static void recordEntityDeath(ServerLevel level, LivingEntity entity) {
        if (!isRecording() || entity instanceof ServerPlayer) return;
        if (entityCount >= MAX_DEAD_ENTITIES) {
            markTruncated();
            return;
        }
        try {
            String id = entity.getEncodeId();
            if (id == null) return;
            CompoundTag nbt = entity.saveWithoutId(new CompoundTag());
            nbt.putString("id", id);
            nbt.remove("UUID");
            nbt.remove("Motion");
            nbt.remove("Passengers");
            nbt.putFloat("FallDistance", 0.0F);
            nbt.putFloat("Health", entity.getMaxHealth());
            nbt.putShort("DeathTime", (short) 0);
            nbt.putShort("HurtTime", (short) 0);
            nbt.putShort("Fire", (short) 0);
            TIMELINE.addLast(new SequencedEntry(nextSeq++, currentEpoch,
                    new DeadEntityRecord(level.dimension(), nbt, entity.position(), entity.getUUID())));
            entityCount++;
        } catch (Throwable ignored) {
        }
    }

    public static boolean isVictimResurrected(@Nullable UUID originalVictimUuid) {
        return originalVictimUuid != null && RESURRECTED_VICTIMS.containsKey(originalVictimUuid);
    }

    public static void markVictimResurrected(@Nullable UUID originalVictimUuid) {
        if (originalVictimUuid != null) {
            RESURRECTED_VICTIMS.put(originalVictimUuid, Boolean.TRUE);
        }
    }

    public static void consumeDeadEntity(@Nullable UUID originalVictimUuid) {
        markVictimResurrected(originalVictimUuid);
    }

    public record RewindCompletion(UUID owner, boolean incomplete, long maxSkippedSeq) {
    }

    /** 为指定玩家独占开启其 startSeq 之后历史区段的倒序回放（返回本次摘取的条目数；若已有活跃回放返回 -1）。 */
    public static int tryStartRewind(UUID owner, long startSeq) {
        if (activeRewindOwner != null) {
            return -1;
        }
        activeRewindOwner = owner;
        activeRewindIncomplete = false;
        activeRewindMaxSkippedSeq = 0L;
        int chunks = 0;
        int extracted = 0;
        while (!TIMELINE.isEmpty() && TIMELINE.peekLast().seq() >= startSeq) {
            SequencedEntry se = TIMELINE.pollLast();
            ACTIVE_REWIND_QUEUE.addLast(se);
            if (se.payload() instanceof ChunkSnapshot) chunks++;
            extracted++;
        }
        activeRewindChunkEstimate = chunks;
        return extracted;
    }

    /**
     * 每 tick 推进一帧当前持有者的逆向修正回放；
     * 当且仅当该持有者的回放区段全部复原完毕时返回其 {@link RewindCompletion}，否则返回 {@code null}。
     */
    @Nullable
    public static RewindCompletion stepRewind(MinecraftServer server) {
        if (activeRewindOwner == null) return null;
        int now = server.getTickCount();
        if (lastRewindTick == now) return null;
        lastRewindTick = now;

        int pending = ACTIVE_REWIND_QUEUE.size();
        int blockBudget = pending <= 1200 ? Math.max(10, (pending + 34) / 35)
                : Math.max(800, Math.min(12000, pending / 42));
        int chunkBudget = Math.max(6, Math.min(16, activeRewindChunkEstimate / 30 + 6));
        int entityBudget = 4;
        int unloadedChunkBudget = 1;
        int sparkBudget = 16;
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();

        applyingRewindWrite = true;
        try {
            while (!ACTIVE_REWIND_QUEUE.isEmpty() && blockBudget > 0 && chunkBudget > 0) {
                SequencedEntry se = ACTIVE_REWIND_QUEUE.pollFirst();
                Object entry = se.payload();
                if (entry instanceof BlockDelta bd) {
                    ServerLevel lvl = server.getLevel(bd.dim());
                    if (lvl != null) {
                        mPos.set(bd.posLong());
                        if (lvl.getChunkSource().getChunkNow(mPos.getX() >> 4, mPos.getZ() >> 4) == null) {
                            if (unloadedChunkBudget == 0) {
                                ACTIVE_REWIND_QUEUE.addFirst(se);
                                break;
                            }
                            lvl.getChunkAt(mPos);
                            unloadedChunkBudget--;
                        }
                        lvl.setBlock(mPos, bd.originalState(), FAST_RESTORE_FLAGS);
                        if (bd.blockEntityTag() != null) {
                            restoreBlockEntity(lvl, mPos, bd.blockEntityTag());
                            lvl.getChunkSource().blockChanged(mPos);
                        }
                        if (sparkBudget > 0 && (blockBudget & 127) == 0 && !bd.originalState().isAir()) {
                            lvl.sendParticles(ParticleTypes.END_ROD,
                                    mPos.getX() + 0.5, mPos.getY() + 0.8, mPos.getZ() + 0.5,
                                    1, 0.2, 0.2, 0.2, 0.02);
                            sparkBudget--;
                        }
                    }
                    SEEN_BLOCK_FIRST_STATE.remove(new DimBlockKey(bd.dim(), bd.posLong()), se.seq());
                    blockCount = Math.max(0, blockCount - 1);
                    blockBudget--;
                } else if (entry instanceof ChunkSnapshot cs) {
                    ServerLevel lvl = server.getLevel(cs.key().dim());
                    if (lvl != null) {
                        ChunkPos pos = new ChunkPos(cs.key().chunkLong());
                        LevelChunk chunk = lvl.getChunkSource().getChunkNow(pos.x, pos.z);
                        if (chunk == null) {
                            if (unloadedChunkBudget == 0) {
                                ACTIVE_REWIND_QUEUE.addFirst(se);
                                break;
                            }
                            chunk = lvl.getChunk(pos.x, pos.z);
                            unloadedChunkBudget--;
                        }
                        if (restoreChunkSnapshot(lvl, chunk, cs)) {
                            activeRewindIncomplete = true;
                            activeRewindMaxSkippedSeq = Math.max(activeRewindMaxSkippedSeq, se.seq());
                        }
                    }
                    if (se.epoch() == currentEpoch) {
                        BitSet seen = SEEN_CHUNK_FIRST_STATE.get(cs.key());
                        if (seen != null) {
                            seen.andNot(cs.changedBlocks());
                            if (seen.isEmpty()) SEEN_CHUNK_FIRST_STATE.remove(cs.key());
                        }
                    }
                    chunkCount = Math.max(0, chunkCount - 1);
                    chunkBudget--;
                } else if (entry instanceof DeadEntityRecord de) {
                    if (isVictimResurrected(de.originalUuid())) {
                        entityCount = Math.max(0, entityCount - 1);
                        continue;
                    }
                    if (entityBudget > 0) {
                        ServerLevel lvl = server.getLevel(de.dim());
                        if (lvl != null) {
                            int cx = Mth.floor(de.pos().x) >> 4;
                            int cz = Mth.floor(de.pos().z) >> 4;
                            if (lvl.getChunkSource().getChunkNow(cx, cz) == null) {
                                if (unloadedChunkBudget == 0) {
                                    ACTIVE_REWIND_QUEUE.addFirst(se);
                                    break;
                                }
                                lvl.getChunk(cx, cz);
                                unloadedChunkBudget--;
                            }
                            resurrectEntity(lvl, de);
                        }
                        entityCount = Math.max(0, entityCount - 1);
                        entityBudget--;
                    } else {
                        ACTIVE_REWIND_QUEUE.addFirst(se);
                        break;
                    }
                }
            }
        } finally {
            applyingRewindWrite = false;
        }

        if (ACTIVE_REWIND_QUEUE.isEmpty()) {
            UUID finished = activeRewindOwner;
            boolean incomplete = activeRewindIncomplete;
            long maxSkippedSeq = activeRewindMaxSkippedSeq;
            activeRewindOwner = null;
            activeRewindChunkEstimate = 0;
            activeRewindIncomplete = false;
            activeRewindMaxSkippedSeq = 0L;
            return new RewindCompletion(finished, incomplete, maxSkippedSeq);
        }
        return null;
    }

    static void syncRecordingState(boolean hasOnlineUsers, boolean hasAnyUsers) {
        if (!hasAnyUsers && activeRewindOwner == null && ACTIVE_REWIND_QUEUE.isEmpty()) {
            recordingActive = false;
            TIMELINE.clear();
            resetCaptureTracking();
            currentEpoch = 1L;
            lastTruncationSeq = 0L;
        } else {
            recordingActive = hasOnlineUsers;
        }
    }

    /** @return {@code true} 若为保护玩家后置的方块实体（讲台/箱子/模组存储等）而跳过了至少一格复原。 */
    private static boolean restoreChunkSnapshot(ServerLevel level, LevelChunk chunk, ChunkSnapshot snap) {
        LevelChunkSection[] sections = chunk.getSections();
        ThreadedLevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
        ChunkPos cp = chunk.getPos();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] changedColumnYs = new int[256];
        BitSet removedLights = new BitSet();
        boolean skippedProtectedBlock = false;

        for (SectionCopy copy : snap.sections()) {
            if (copy.sectionIndex() < 0 || copy.sectionIndex() >= sections.length) continue;
            LevelChunkSection sec = sections[copy.sectionIndex()];
            if (sec == null) continue;
            PalettedContainer<BlockState> saved = copy.states();
            int secY = level.getSectionYFromSectionIndex(copy.sectionIndex());
            int start = copy.sectionIndex() << 12;
            int end = start + 4096;
            boolean wasEmpty = sec.hasOnlyAir();
            for (int index = snap.changedBlocks().nextSetBit(start); index >= 0 && index < end;
                 index = snap.changedBlocks().nextSetBit(index + 1)) {
                int x = index & 15;
                int z = (index >> 4) & 15;
                int y = (index >> 8) & 15;
                BlockState current = sec.getBlockState(x, y, z);
                BlockState target = saved.get(x, y, z);
                pos.set(cp.getMinBlockX() + x, (secY << 4) + y, cp.getMinBlockZ() + z);
                if (current != target) {
                    if (current.hasBlockEntity()) {
                        // Preserve any block entity (lecterns with books, chests, modded capability storage) placed
                        // after a horizon wipe rather than bypassing BlockBehaviour#onRemove; mark rewind incomplete.
                        skippedProtectedBlock = true;
                        continue;
                    }
                    if (current.getLightEmission(level, pos) > 0) removedLights.set(index);
                    sec.setBlockState(x, y, z, target, false);
                    changedColumnYs[index & 255] = (index >> 8) + 1;
                }
                if (target.hasBlockEntity()) restoreBlockEntity(level, pos, snap.blockEntities().get(pos));
            }
            if (wasEmpty != sec.hasOnlyAir()) {
                lightEngine.updateSectionStatus(SectionPos.of(cp, secY), sec.hasOnlyAir());
            }
        }

        NirvanaTerrainSculptor.refreshHorizonChunk(level, chunk, changedColumnYs, removedLights);
        return skippedProtectedBlock;
    }

    private static void restoreBlockEntity(ServerLevel level, BlockPos pos, @Nullable CompoundTag tag) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null && tag != null) {
            be.loadWithComponents(tag, level.registryAccess());
            be.setChanged();
        }
    }

    private static void resurrectEntity(ServerLevel level, DeadEntityRecord rec) {
        if (isVictimResurrected(rec.originalUuid())) return;
        try {
            Entity loaded = EntityType.loadEntityRecursive(rec.nbt(), level, e -> {
                e.moveTo(rec.pos().x, rec.pos().y, rec.pos().z, e.getYRot(), e.getXRot());
                return e;
            });
            if (loaded != null) {
                if (loaded instanceof LivingEntity living) {
                    living.setHealth(living.getMaxHealth());
                    living.clearFire();
                }
                if (level.addFreshEntity(loaded)) {
                    markVictimResurrected(rec.originalUuid());
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
