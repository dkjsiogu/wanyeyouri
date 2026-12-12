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
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 因果律历史账本：记录拿起「万业有日涅槃无枝」后发生的一切方块变动、整区块视距涤空快照与死亡生灵，
 * 供 8 分 20 秒后的「因果律修正」按时间倒序分帧回放复原！
 *
 * <p>涤空使用区块节调色板副本和变更位图，避免为每个方块分配单独的记录。</p>
 */
public final class CausalJournal {
    private static final int FAST_RESTORE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int MAX_BLOCK_DELTAS = 2_000_000;
    private static final int MAX_CHUNK_SNAPSHOTS = 6_144;
    private static final int MAX_DEAD_ENTITIES = 2_048;
    private static final int MAX_SPAWNED_CLEANUP = 16_384;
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
    private record SpawnedArtifact(ResourceKey<Level> dimension, long seq) {}
    private static final Map<UUID, SpawnedArtifact> SPAWNED = new HashMap<>();
    private static final Set<DimChunkKey> RESTORED_CHUNKS = new HashSet<>();
    private static final Set<DimChunkKey> AWAITING_ENTITIES = new HashSet<>();
    private static long rewindStartSeq;
    private static boolean initialPurge;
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
        RESTORED_CHUNKS.clear();
        AWAITING_ENTITIES.clear();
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
        SPAWNED.clear();
        blockCount = 0;
        chunkCount = 0;
        entityCount = 0;
    }

    public static int pendingRecordCount() {
        return TIMELINE.size() + ACTIVE_REWIND_QUEUE.size() + SPAWNED.size();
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

    /** Record a normal break without restoring inventory items that were eligible to drop. */
    static boolean recordBlockBeforeChangeWithoutContainerItems(ServerLevel level, BlockPos pos,
                                                                BlockState oldState) {
        if (!isRecording() || oldState == null) return false;
        BlockEntity be = oldState.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        CompoundTag tag = be == null ? null : be.saveWithFullMetadata(level.registryAccess());
        if (tag != null) tag.remove("Items");
        return recordBlockBeforeChange(level, pos, oldState, tag);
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

    static boolean isDrop(Entity entity) {
        return entity instanceof ItemEntity || entity instanceof ExperienceOrb;
    }

    static boolean isArtifact(Entity entity) {
        return isDrop(entity)
                || entity instanceof FallingBlockEntity || entity instanceof Projectile;
    }

    public static void recordSpawnedArtifact(ServerLevel level, Entity entity) {
        if (!isRecording() || !isArtifact(entity) || SPAWNED.containsKey(entity.getUUID())) return;
        if (SPAWNED.size() >= MAX_SPAWNED_CLEANUP) {
            markTruncated();
            return;
        }
        SPAWNED.put(entity.getUUID(), new SpawnedArtifact(level.dimension(), nextSeq++));
    }

    static void forgetDestroyedArtifact(UUID id) {
        SPAWNED.remove(id);
    }

    static boolean shouldSuppressArtifact(ServerLevel level, Entity entity, boolean fromDisk) {
        // Never load a chunk in EntityJoinLevelEvent. Entity regions can arrive after terrain restoration.
        if (fromDisk && CausalExistenceSavedData.get(level.getServer()).consumeArtifactRemoval(entity.getUUID())) {
            return true;
        }
        if (isArtifact(entity)) {
            if (!fromDisk && applyingRewindWrite) return true;
            if (fromDisk && !AWAITING_ENTITIES.isEmpty()
                    && AWAITING_ENTITIES.contains(new DimChunkKey(level.dimension(), entity.chunkPosition().toLong()))) {
                SPAWNED.remove(entity.getUUID());
                return true;
            }
        }
        return false;
    }

    private static void purgeArtifacts(MinecraftServer server) {
        // Detach before discard: EntityLeaveLevelEvent may synchronously remove the same UUID.
        Map<UUID, SpawnedArtifact> selected = new HashMap<>();
        SPAWNED.entrySet().removeIf(entry -> {
            if (entry.getValue().seq() < rewindStartSeq) return false;
            selected.put(entry.getKey(), entry.getValue());
            return true;
        });
        selected.forEach((id, artifact) -> {
            ServerLevel origin = server.getLevel(artifact.dimension());
            Entity entity = origin == null ? null : origin.getEntity(id);
            if (entity == null) {
                for (ServerLevel other : server.getAllLevels()) {
                    if (other != origin && (entity = other.getEntity(id)) != null) break;
                }
            }
            if (entity == null) CausalExistenceSavedData.get(server).deferArtifactRemoval(id);
            else if (isArtifact(entity)) entity.discard();
        });
    }

    static void discardTrackedArtifacts(ServerLevel level, AABB bounds) {
        List<UUID> ids = new ArrayList<>();
        for (Map.Entry<UUID, SpawnedArtifact> entry : SPAWNED.entrySet()) {
            if (!entry.getValue().dimension().equals(level.dimension())) continue;
            Entity entity = level.getEntity(entry.getKey());
            if (entity != null && isArtifact(entity) && bounds.intersects(entity.getBoundingBox())) {
                ids.add(entry.getKey());
            }
        }
        for (UUID id : ids) {
            Entity entity = level.getEntity(id);
            if (entity != null && isArtifact(entity)) entity.discard();
            SPAWNED.remove(id);
        }
    }

    private static void sweepChunk(ServerLevel level, DimChunkKey key) {
        ChunkPos cp = new ChunkPos(key.chunkLong());
        AABB bounds = new AABB(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                cp.getMinBlockX() + 16, level.getMaxBuildHeight(), cp.getMinBlockZ() + 16);
        for (Entity entity : level.getEntities((Entity) null, bounds, CausalJournal::isArtifact)) {
            entity.discard();
        }
        if (!level.areEntitiesLoaded(key.chunkLong()) && level.getChunkSource().getChunkNow(cp.x, cp.z) != null) {
            AWAITING_ENTITIES.add(key);
        }
    }

    private static void restored(ServerLevel level, DimChunkKey key) {
        if (RESTORED_CHUNKS.add(key)) sweepChunk(level, key);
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
        rewindStartSeq = startSeq;
        initialPurge = true;
        int extracted = 0;
        while (!TIMELINE.isEmpty() && TIMELINE.peekLast().seq() >= startSeq) {
            SequencedEntry se = TIMELINE.pollLast();
            ACTIVE_REWIND_QUEUE.addLast(se);
            extracted++;
        }
        return extracted;
    }

    /**
     * 每 tick 推进一帧当前持有者的逆向修正回放；
     * 当且仅当该持有者的回放区段全部复原完毕时返回其 {@link RewindCompletion}，否则返回 {@code null}。
     */
    @Nullable
    public static RewindCompletion stepRewind(MinecraftServer server) {
        long deadline = System.nanoTime() + 8_000_000L;
        if (!AWAITING_ENTITIES.isEmpty()) {
            var awaiting = AWAITING_ENTITIES.iterator();
            while (awaiting.hasNext() && System.nanoTime() < deadline) {
                DimChunkKey key = awaiting.next();
                ServerLevel level = server.getLevel(key.dim());
                if (level == null || level.areEntitiesLoaded(key.chunkLong())) awaiting.remove();
            }
        }
        if (activeRewindOwner == null) return null;
        int now = server.getTickCount();
        if (lastRewindTick == now) return null;
        lastRewindTick = now;

        int blockBudget = 24_000;
        int chunkBudget = 24;
        int entityBudget = 12;
        int unloadedChunkBudget = 4;
        int sparkBudget = 16;
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();

        applyingRewindWrite = true;
        try {
            if (initialPurge && System.nanoTime() < deadline) {
                purgeArtifacts(server);
                initialPurge = false;
            }
            while (!ACTIVE_REWIND_QUEUE.isEmpty() && blockBudget > 0 && chunkBudget > 0
                    && System.nanoTime() < deadline) {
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
                        if (lvl.getBlockState(mPos).hasBlockEntity()) {
                            LevelChunk chunk = lvl.getChunkAt(mPos);
                            chunk.getBlockEntity(mPos);
                            chunk.removeBlockEntity(mPos);
                        }
                        lvl.setBlock(mPos, bd.originalState(), FAST_RESTORE_FLAGS);
                        restored(lvl, new DimChunkKey(bd.dim(), ChunkPos.asLong(mPos)));
                        if (bd.originalState().hasBlockEntity()) {
                            restoreBlockEntity(lvl, mPos, bd.blockEntityTag());
                            lvl.getChunkSource().blockChanged(mPos);
                        }
                        if (sparkBudget > 0 && (blockBudget & 127) == 0 && !bd.originalState().isAir()) {
                            lvl.sendParticles(ParticleTypes.END_ROD,
                                    mPos.getX() + 0.5, mPos.getY() + 0.8, mPos.getZ() + 0.5,
                                    1, 0.2, 0.2, 0.2, 0.02);
                            sparkBudget--;
                        }
                    } else {
                        markSkipped(se);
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
                        restoreChunkSnapshot(lvl, chunk, cs);
                        restored(lvl, cs.key());
                    } else {
                        markSkipped(se);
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
                            if (!isVictimResurrected(de.originalUuid())) markSkipped(se);
                        } else {
                            markSkipped(se);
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
            purgeArtifacts(server);
            for (DimChunkKey key : RESTORED_CHUNKS) {
                ServerLevel level = server.getLevel(key.dim());
                if (level != null) sweepChunk(level, key);
            }
            RESTORED_CHUNKS.clear();
            activeRewindIncomplete = false;
            activeRewindMaxSkippedSeq = 0L;
            return new RewindCompletion(finished, incomplete, maxSkippedSeq);
        }
        return null;
    }

    private static void markSkipped(SequencedEntry entry) {
        activeRewindIncomplete = true;
        activeRewindMaxSkippedSeq = Math.max(activeRewindMaxSkippedSeq, entry.seq());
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

    private static void restoreChunkSnapshot(ServerLevel level, LevelChunk chunk, ChunkSnapshot snap) {
        LevelChunkSection[] sections = chunk.getSections();
        ThreadedLevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
        ChunkPos cp = chunk.getPos();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] changedColumnYs = new int[256];
        BitSet removedLights = new BitSet();

        for (SectionCopy copy : snap.sections()) {
            if (copy.sectionIndex() < 0 || copy.sectionIndex() >= sections.length) continue;
            LevelChunkSection sec = sections[copy.sectionIndex()];
            if (sec == null) continue;
            PalettedContainer<BlockState> saved = copy.states();
            int secY = level.getSectionYFromSectionIndex(copy.sectionIndex());
            int start = copy.sectionIndex() << 12;
            int end = start + 4096;
            boolean wasEmpty = sec.hasOnlyAir();
            if (wasEmpty && snap.changedBlocks().nextClearBit(start) >= end
                    && !saved.maybeHas(state -> state.hasBlockEntity() || PoiTypes.hasPoi(state)
                            || state.hasDynamicLightEmission() || state.getLightEmission() != 0)) {
                // The snapshot has been detached from the queue. Transfer the palette, preserving biomes.
                sections[copy.sectionIndex()] = new LevelChunkSection(saved, sec.getBiomes());
                Arrays.fill(changedColumnYs, (copy.sectionIndex() + 1) << 4);
                lightEngine.updateSectionStatus(SectionPos.of(cp, secY), false);
                continue;
            }
            boolean changedFluid = false;
            boolean currentHasLight = sec.maybeHas(s -> s.getLightEmission() != 0 || s.hasDynamicLightEmission());
            boolean hasPoi = sec.maybeHas(PoiTypes::hasPoi) || saved.maybeHas(PoiTypes::hasPoi);
            for (int index = snap.changedBlocks().nextSetBit(start); index >= 0 && index < end;
                 index = snap.changedBlocks().nextSetBit(index + 1)) {
                int x = index & 15;
                int z = (index >> 4) & 15;
                int y = (index >> 8) & 15;
                BlockState current = sec.getBlockState(x, y, z);
                BlockState target = saved.get(x, y, z);
                pos.set(cp.getMinBlockX() + x, (secY << 4) + y, cp.getMinBlockZ() + z);
                if (current != target) {
                    if (currentHasLight && current.getLightEmission(level, pos) > 0) removedLights.set(index);
                    if (current.hasBlockEntity()) {
                        chunk.getBlockEntity(pos); // Promote pending NBT before unregistering its ticker.
                        chunk.removeBlockEntity(pos);
                    }
                    sec.setBlockState(x, y, z, target, false);
                    changedFluid |= !current.getFluidState().isEmpty() || !target.getFluidState().isEmpty();
                    if (hasPoi && (PoiTypes.hasPoi(current) || PoiTypes.hasPoi(target))) {
                        level.onBlockStateChange(pos, current, target);
                    }
                    changedColumnYs[index & 255] = (index >> 8) + 1;
                }
                if (target.hasBlockEntity()) restoreBlockEntity(level, pos, snap.blockEntities().get(pos));
            }
            if (changedFluid) sec.recalcBlockCounts();
            if (wasEmpty != sec.hasOnlyAir()) {
                lightEngine.updateSectionStatus(SectionPos.of(cp, secY), sec.hasOnlyAir());
            }
        }

        NirvanaTerrainSculptor.refreshHorizonChunk(level, chunk, changedColumnYs, removedLights);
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
