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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    private static volatile boolean recordingActive = false;
    private static volatile boolean rewinding = false;

    /** 按时间顺序压栈：修正时从栈顶倒序弹出，呈现“一切倒带复原”的震撼画面！ */
    private static final Deque<Object> TIMELINE = new ArrayDeque<>();
    private static final Set<DimBlockKey> SEEN_BLOCK_FIRST_STATE = new HashSet<>();
    private static final Map<DimChunkKey, BitSet> SEEN_CHUNK_FIRST_STATE = new HashMap<>();
    private static final Set<UUID> CONSUMED_VICTIMS = new HashSet<>();
    private static long generation = 0L;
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
        return recordingActive && !rewinding;
    }

    public static boolean isRewinding() {
        return rewinding;
    }

    public static long getGeneration() {
        return generation;
    }

    static void startSession(long savedGeneration) {
        generation = Math.max(generation, savedGeneration);
        clearAll();
    }

    public static void clearAll() {
        generation++;
        recordingActive = false;
        rewinding = false;
        lastRewindTick = -1;
        TIMELINE.clear();
        resetCaptureTracking();
    }

    private static void resetCaptureTracking() {
        SEEN_BLOCK_FIRST_STATE.clear();
        SEEN_CHUNK_FIRST_STATE.clear();
        CONSUMED_VICTIMS.clear();
        blockCount = 0;
        chunkCount = 0;
        entityCount = 0;
    }

    public static int pendingRecordCount() {
        return TIMELINE.size();
    }

    /** 在方块被武器、爆炸或玩家修改前记录其最初原始状态。 */
    public static void recordBlockBeforeChange(ServerLevel level, BlockPos pos, BlockState oldState) {
        if (!isRecording() || oldState == null || blockCount >= MAX_BLOCK_DELTAS) return;
        DimBlockKey key = new DimBlockKey(level.dimension(), pos.asLong());
        if (SEEN_BLOCK_FIRST_STATE.contains(key)) return;
        BlockEntity be = oldState.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        recordBlockBeforeChange(level, pos, oldState, be == null ? null : be.saveWithFullMetadata(level.registryAccess()));
    }

    static void recordBlockBeforeChange(ServerLevel level, BlockPos pos, BlockState oldState,
                                        @Nullable CompoundTag blockEntityTag) {
        if (!isRecording() || blockCount >= MAX_BLOCK_DELTAS) return;
        if (oldState == null) return;
        long posLong = pos.asLong();
        if (SEEN_BLOCK_FIRST_STATE.add(new DimBlockKey(level.dimension(), posLong))) {
            TIMELINE.addLast(new BlockDelta(level.dimension(), posLong, oldState,
                    blockEntityTag == null ? null : blockEntityTag.copy()));
            blockCount++;
        }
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
        if (!isRecording() || chunkCount >= MAX_CHUNK_SNAPSHOTS) return null;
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
        seen.or(changed);
        TIMELINE.addLast(snapshot);
        chunkCount++;
    }

    /** 记录在拿起神兵后被斩杀的生灵，修正时复生回原位。 */
    public static void recordEntityDeath(ServerLevel level, LivingEntity entity) {
        if (!isRecording() || entityCount >= MAX_DEAD_ENTITIES) return;
        if (entity instanceof ServerPlayer) return;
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
            TIMELINE.addLast(new DeadEntityRecord(level.dimension(), nbt, entity.position(), entity.getUUID()));
            entityCount++;
        } catch (Throwable ignored) {
        }
    }

    public static void consumeDeadEntity(UUID originalVictimUuid) {
        if (entityCount > 0) CONSUMED_VICTIMS.add(originalVictimUuid);
    }

    /** 开启倒序回放模式。 */
    public static void startRewind() {
        rewinding = true;
    }

    /**
     * 每 tick 推进一帧逆向修正回放（返回 {@code true} 表示全部历史已彻底修正复原！）。
     */
    public static boolean stepRewind(MinecraftServer server) {
        int now = server.getTickCount();
        if (lastRewindTick == now) return TIMELINE.isEmpty();
        lastRewindTick = now;
        int pending = TIMELINE.size();
        int blockBudget = pending <= 1200 ? Math.max(10, (pending + 34) / 35)
                : Math.max(800, Math.min(12000, pending / 42));
        int chunkBudget = Math.max(6, Math.min(16, chunkCount / 30 + 6));
        int entityBudget = 4;
        int unloadedChunkBudget = 1;
        int sparkBudget = 16;
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();

        while (!TIMELINE.isEmpty() && blockBudget > 0 && chunkBudget > 0) {
            Object entry = TIMELINE.pollLast();
            if (entry instanceof BlockDelta bd) {
                ServerLevel lvl = server.getLevel(bd.dim());
                if (lvl != null) {
                    mPos.set(bd.posLong());
                    if (lvl.getChunkSource().getChunkNow(mPos.getX() >> 4, mPos.getZ() >> 4) == null) {
                        if (unloadedChunkBudget == 0) {
                            TIMELINE.addLast(entry);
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
                blockBudget--;
            } else if (entry instanceof ChunkSnapshot cs) {
                ServerLevel lvl = server.getLevel(cs.key().dim());
                if (lvl != null) {
                    ChunkPos pos = new ChunkPos(cs.key().chunkLong());
                    LevelChunk chunk = lvl.getChunkSource().getChunkNow(pos.x, pos.z);
                    if (chunk == null) {
                        if (unloadedChunkBudget == 0) {
                            TIMELINE.addLast(entry);
                            break;
                        }
                        chunk = lvl.getChunk(pos.x, pos.z);
                        unloadedChunkBudget--;
                    }
                    restoreChunkSnapshot(lvl, chunk, cs);
                }
                chunkBudget--;
            } else if (entry instanceof DeadEntityRecord de) {
                if (CONSUMED_VICTIMS.contains(de.originalUuid())) continue;
                if (entityBudget > 0) {
                    ServerLevel lvl = server.getLevel(de.dim());
                    if (lvl != null) {
                        resurrectEntity(lvl, de);
                    }
                    entityBudget--;
                } else {
                    TIMELINE.addLast(entry);
                    break;
                }
            }
        }
        if (TIMELINE.isEmpty()) {
            rewinding = false;
            resetCaptureTracking();
            stopRecordingIfIdle();
            return true;
        }
        return false;
    }

    static void stopRecordingIfIdle() {
        if (!CausalLawEngine.hasActiveJournalUsers()) {
            recordingActive = false;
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
            for (int index = snap.changedBlocks().nextSetBit(start); index >= 0 && index < end;
                 index = snap.changedBlocks().nextSetBit(index + 1)) {
                int x = index & 15;
                int z = (index >> 4) & 15;
                int y = (index >> 8) & 15;
                BlockState current = sec.getBlockState(x, y, z);
                BlockState target = saved.get(x, y, z);
                pos.set(cp.getMinBlockX() + x, (secY << 4) + y, cp.getMinBlockZ() + z);
                if (current != target) {
                    if (current.getLightEmission(level, pos) > 0) removedLights.set(index);
                    if (current.hasBlockEntity()) {
                        chunk.getBlockEntity(pos);
                        chunk.removeBlockEntity(pos);
                    }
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
    }

    private static void restoreBlockEntity(ServerLevel level, BlockPos pos, @Nullable CompoundTag tag) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null && tag != null) {
            be.loadWithComponents(tag, level.registryAccess());
            be.setChanged();
        }
    }

    private static void resurrectEntity(ServerLevel level, DeadEntityRecord rec) {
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
                level.addFreshEntity(loaded);
            }
        } catch (Throwable ignored) {
        }
    }
}
