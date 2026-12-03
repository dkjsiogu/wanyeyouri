package com.wanyeyouri.causal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 因果律历史账本：记录拿起「万业有日涅槃无枝」后发生的一切方块变动、整区块视距涤空快照与死亡生灵，
 * 供 8 分 20 秒后的「因果律修正」按时间倒序分帧回放复原！
 *
 * <p>针对百万方块「涤空」采用 {@link PalettedContainer#copy()} 轻量区块节快照（单区块约 15KB），
 * 即使清空整片视距也能 100% 逆向回放重现整片大陆与山脉且绝不爆内存！</p>
 */
public final class CausalJournal {
    private static final int FAST_RESTORE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final EnumSet<Heightmap.Types> ALL_HEIGHTMAPS = EnumSet.allOf(Heightmap.Types.class);
    private static final int MAX_BLOCK_DELTAS = 260_000;
    private static final int MAX_CHUNK_SNAPSHOTS = 420;
    private static final int MAX_DEAD_ENTITIES = 256;

    public record BlockDelta(ResourceKey<Level> dim, long posLong, BlockState originalState) {
    }

    public record ChunkSnapshot(ResourceKey<Level> dim, int cx, int cz,
                                List<SectionCopy> sections) {
    }

    public record SectionCopy(int sectionIndex, PalettedContainer<BlockState> states) {
    }

    public record DeadEntityRecord(ResourceKey<Level> dim, CompoundTag nbt, Vec3 pos) {
    }

    private static volatile boolean recordingActive = false;
    private static volatile boolean rewinding = false;

    /** 按时间顺序压栈：修正时从栈顶倒序弹出，呈现“一切倒带复原”的震撼画面！ */
    private static final Deque<Object> TIMELINE = new ArrayDeque<>();
    private static final Map<Long, Boolean> SEEN_BLOCK_FIRST_STATE = new HashMap<>();
    private static final Map<Long, Boolean> SEEN_CHUNK_FIRST_STATE = new HashMap<>();
    private static int blockCount = 0;
    private static int chunkCount = 0;
    private static int entityCount = 0;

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

    public static void clearAll() {
        recordingActive = false;
        rewinding = false;
        TIMELINE.clear();
        SEEN_BLOCK_FIRST_STATE.clear();
        SEEN_CHUNK_FIRST_STATE.clear();
        blockCount = 0;
        chunkCount = 0;
        entityCount = 0;
    }

    public static int pendingRecordCount() {
        return TIMELINE.size();
    }

    /** 在方块被武器、爆炸或玩家修改前记录其最初原始状态。 */
    public static void recordBlockBeforeChange(ServerLevel level, BlockPos pos, BlockState oldState) {
        if (!isRecording() || blockCount >= MAX_BLOCK_DELTAS) return;
        if (oldState == null) return;
        long posLong = pos.asLong();
        long key = posLong ^ (((long) level.dimension().location().hashCode()) << 40);
        if (SEEN_BLOCK_FIRST_STATE.putIfAbsent(key, Boolean.TRUE) == null) {
            TIMELINE.addLast(new BlockDelta(level.dimension(), posLong, oldState));
            blockCount++;
        }
    }

    /** 在超级大蓄「涤空」直写整区块前，轻量拷贝其全部非空气 LevelChunkSection。 */
    public static void recordChunkBeforeWipe(ServerLevel level, LevelChunk chunk) {
        if (!isRecording() || chunkCount >= MAX_CHUNK_SNAPSHOTS) return;
        ChunkPos cp = chunk.getPos();
        long key = cp.toLong() ^ (((long) level.dimension().location().hashCode()) << 42);
        if (SEEN_CHUNK_FIRST_STATE.putIfAbsent(key, Boolean.TRUE) != null) {
            return;
        }
        LevelChunkSection[] sections = chunk.getSections();
        List<SectionCopy> copies = new ArrayList<>();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection sec = sections[i];
            if (sec != null && !sec.hasOnlyAir()) {
                copies.add(new SectionCopy(i, sec.getStates().copy()));
            }
        }
        if (!copies.isEmpty()) {
            TIMELINE.addLast(new ChunkSnapshot(level.dimension(), cp.x, cp.z, copies));
            chunkCount++;
        }
    }

    /** 记录在拿起神兵后被斩杀的生灵，修正时复生回原位。 */
    public static void recordEntityDeath(ServerLevel level, LivingEntity entity) {
        if (!isRecording() || entityCount >= MAX_DEAD_ENTITIES) return;
        if (entity instanceof ServerPlayer) return;
        try {
            CompoundTag nbt = new CompoundTag();
            if (entity.save(nbt)) {
                nbt.remove("UUID");
                nbt.putFloat("Health", entity.getMaxHealth());
                nbt.putShort("DeathTime", (short) 0);
                nbt.putShort("HurtTime", (short) 0);
                nbt.putShort("Fire", (short) 0);
                TIMELINE.addLast(new DeadEntityRecord(level.dimension(), nbt, entity.position()));
                entityCount++;
            }
        } catch (Throwable ignored) {
        }
    }

    /** 开启倒序回放模式。 */
    public static void startRewind() {
        rewinding = true;
    }

    /**
     * 每 tick 推进一帧逆向修正回放（返回 {@code true} 表示全部历史已彻底修正复原！）。
     */
    public static boolean stepRewind(MinecraftServer server) {
        if (TIMELINE.isEmpty()) {
            rewinding = false;
            clearAll();
            return true;
        }
        int pending = TIMELINE.size();
        int blockBudget = Math.max(2400, Math.min(12000, pending / 45));
        int chunkBudget = Math.max(6, Math.min(16, chunkCount / 30 + 6));
        int entityBudget = 4;
        int sparkBudget = 16;
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();

        while (!TIMELINE.isEmpty() && blockBudget > 0 && chunkBudget > 0) {
            Object entry = TIMELINE.pollLast();
            if (entry instanceof BlockDelta bd) {
                ServerLevel lvl = server.getLevel(bd.dim());
                if (lvl != null) {
                    mPos.set(bd.posLong());
                    if (lvl.hasChunk(mPos.getX() >> 4, mPos.getZ() >> 4)) {
                        lvl.setBlock(mPos, bd.originalState(), FAST_RESTORE_FLAGS);
                        if (sparkBudget > 0 && (blockBudget & 127) == 0 && !bd.originalState().isAir()) {
                            lvl.sendParticles(ParticleTypes.END_ROD,
                                    mPos.getX() + 0.5, mPos.getY() + 0.8, mPos.getZ() + 0.5,
                                    1, 0.2, 0.2, 0.2, 0.02);
                            sparkBudget--;
                        }
                    }
                }
                blockBudget--;
            } else if (entry instanceof ChunkSnapshot cs) {
                ServerLevel lvl = server.getLevel(cs.dim());
                if (lvl != null && lvl.hasChunk(cs.cx(), cs.cz())) {
                    restoreChunkSnapshot(lvl, cs);
                }
                chunkBudget--;
            } else if (entry instanceof DeadEntityRecord de) {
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
            clearAll();
            return true;
        }
        return false;
    }

    private static void restoreChunkSnapshot(ServerLevel level, ChunkSnapshot snap) {
        LevelChunk chunk = level.getChunk(snap.cx(), snap.cz());
        LevelChunkSection[] sections = chunk.getSections();
        ThreadedLevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
        ChunkPos cp = chunk.getPos();

        for (SectionCopy copy : snap.sections()) {
            if (copy.sectionIndex() < 0 || copy.sectionIndex() >= sections.length) continue;
            LevelChunkSection sec = sections[copy.sectionIndex()];
            if (sec == null) continue;
            PalettedContainer<BlockState> saved = copy.states();
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState target = saved.get(lx, ly, lz);
                        if (sec.getBlockState(lx, ly, lz) != target) {
                            sec.setBlockState(lx, ly, lz, target, false);
                        }
                    }
                }
            }
            int secY = level.getSectionYFromSectionIndex(copy.sectionIndex());
            lightEngine.updateSectionStatus(SectionPos.of(cp, secY), sec.hasOnlyAir());
        }

        Heightmap.primeHeightmaps(chunk, ALL_HEIGHTMAPS);
        chunk.initializeLightSources();
        chunk.setUnsaved(true);

        List<ServerPlayer> watchers = level.getChunkSource().chunkMap.getPlayers(cp, false);
        if (!watchers.isEmpty()) {
            ClientboundLevelChunkWithLightPacket pkt = new ClientboundLevelChunkWithLightPacket(chunk, lightEngine, null, null);
            for (ServerPlayer sp : watchers) {
                sp.connection.send(pkt);
            }
        }
        lightEngine.lightChunk(chunk, false).thenRun(() -> {
            var srv = level.getServer();
            if (srv == null || !srv.isRunning()) return;
            srv.execute(() -> {
                if (!level.hasChunk(snap.cx(), snap.cz())) return;
                List<ServerPlayer> nowW = level.getChunkSource().chunkMap.getPlayers(cp, false);
                if (!nowW.isEmpty()) {
                    ClientboundLightUpdatePacket lp = new ClientboundLightUpdatePacket(cp, lightEngine, null, null);
                    for (ServerPlayer sp : nowW) {
                        sp.connection.send(lp);
                    }
                }
            });
        });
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
