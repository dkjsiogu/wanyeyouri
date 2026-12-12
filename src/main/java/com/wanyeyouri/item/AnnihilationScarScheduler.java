package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalExistenceSavedData;
import com.wanyeyouri.causal.CausalLawEngine;
import com.wanyeyouri.registry.WanYeAttachments;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class AnnihilationScarScheduler {
    public static final int MAX_SCAR_CHUNKS_PER_TICK = 48;
    private record Key(ResourceKey<Level> dimension, long pos) {}
    // Only server-thread chunk lifecycle events mutate these. Never hold a chunk or a ticket.
    private static final Map<ResourceKey<Level>, Set<Long>> LOADED = new HashMap<>();
    private static final LinkedHashSet<Key> PENDING = new LinkedHashSet<>();

    private AnnihilationScarScheduler() {}

    @SubscribeEvent
    public static void onLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk)) return;
        ChunkPos pos = event.getChunk().getPos();
        LOADED.computeIfAbsent(level.dimension(), k -> new HashSet<>()).add(pos.toLong());
        for (var scar : InfiniteAnnihilationSavedData.get(level).activeScars()) {
            if (scar.intersectsChunk(pos.x, pos.z)) {
                PENDING.addFirst(new Key(level.dimension(), pos.toLong()));
                break;
            }
        }
    }

    @SubscribeEvent
    public static void onUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long pos = event.getChunk().getPos().toLong();
        var loaded = LOADED.get(level.dimension());
        if (loaded != null) loaded.remove(pos);
        PENDING.remove(new Key(level.dimension(), pos));
    }

    public static boolean registerScarAndQueueLoaded(ServerLevel level, AnnihilationScar scar, Vec3 priorityOrigin) {
        var data = InfiniteAnnihilationSavedData.get(level);
        long assignedSeq = data.register(scar);
        if (assignedSeq <= 0L) {
            var caster = level.getServer().getPlayerList().getPlayer(scar.ownerUuid());
            if (caster != null) caster.displayClientMessage(Component.translatable("message.wanyeyouri.scars_full",
                    level.dimension().location().toString()), true);
            return false;
        }
        // 在任何区块写入本次裂痕水印前同步 fsync + 原子重命名落盘；若落盘失败则回滚，彻底杜绝崩溃后裂痕编号冲突！
        if (!data.flushDurably(level)) {
            data.rollback(assignedSeq);
            return false;
        }
        var nearest = LOADED.getOrDefault(level.dimension(), Set.of()).stream().map(ChunkPos::new)
                .filter(p -> scar.intersectsChunk(p.x, p.z))
                .sorted(Comparator.comparingDouble(p -> {
                    double dx = p.getMiddleBlockX() - priorityOrigin.x;
                    double dz = p.getMiddleBlockZ() - priorityOrigin.z;
                    return dx * dx + dz * dz;
                })).toList();
        for (var p : nearest.reversed()) PENDING.addFirst(new Key(level.dimension(), p.toLong()));
        return true;
    }

    public static void revoke(MinecraftServer server, UUID owner, long runId) {
        var state = CausalLawEngine.getState(owner);
        boolean sentence = state != null && state.runId == runId && state.phase == CausalLawEngine.Phase.REWINDING;
        for (var level : server.getAllLevels()) {
            var data = InfiniteAnnihilationSavedData.get(level);
            boolean removed = data.revoke(owner, runId);
            // Also retire legacy casts that predate run IDs, without changing scoped administrative resets.
            if (sentence) {
                long[] staleRuns = data.activeScars().stream().filter(s -> s.ownerUuid().equals(owner))
                        .mapToLong(AnnihilationScar::runId).distinct().toArray();
                for (long stale : staleRuns) removed |= data.revoke(owner, stale);
            }
            if (removed) {
                boolean durable = data.flushDurably(level);
                if (!durable) {
                    WanYeYouRi.LOGGER.error("Failed to durably persist scar revocation for owner {} in {}. Keeping registry dirty for retry",
                            owner, level.dimension().location());
                }
                if (durable && data.activeScars().isEmpty()) {
                    PENDING.removeIf(key -> key.dimension().equals(level.dimension()));
                }
            }
        }
    }

    public static int clearAllScars(MinecraftServer server) {
        int count = 0;
        for (var level : server.getAllLevels()) {
            var data = InfiniteAnnihilationSavedData.get(level);
            int removed = data.clear();
            if (removed > 0) {
                data.flushDurably(level);
                count += removed;
            }
        }
        PENDING.clear();
        return count;
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) return;
        MinecraftServer server = event.getServer();
        long average = server.getAverageTickTimeNanos();
        int chunks = average < 32_000_000L ? MAX_SCAR_CHUNKS_PER_TICK : average <= 45_000_000L ? 24 : 12;
        long nanos = average < 32_000_000L ? 14_000_000L : average <= 45_000_000L ? 8_000_000L : 4_000_000L;
        drain(server, chunks, System.nanoTime() + nanos);
    }

    public static void flushAllNow(MinecraftServer server) {
        // A load event can precede FULL promotion. Leave such entries for the next tick.
        drain(server, PENDING.size(), Long.MAX_VALUE);
    }

    private static void drain(MinecraftServer server, int budget, long deadline) {
        int attempts = Math.min(budget, PENDING.size());
        for (int i = 0; i < attempts && System.nanoTime() < deadline; i++) {
            Key key = PENDING.removeFirst();
            ServerLevel level = server.getLevel(key.dimension());
            if (level == null) continue;
            int cx = ChunkPos.getX(key.pos()), cz = ChunkPos.getZ(key.pos());
            var scars = InfiniteAnnihilationSavedData.get(level).activeScars().stream()
                    .filter(scar -> !CausalExistenceSavedData.get(server).isErased(scar.ownerUuid()))
                    .toList();
            if (scars.isEmpty()) continue;
            ChunkHolder holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(key.pos());
            if (holder == null) {
                if (LOADED.getOrDefault(key.dimension(), Set.of()).contains(key.pos())) PENDING.add(key);
                continue;
            }
            if (holder.currentlyLoading != null || !holder.getFullStatus().isOrAfter(FullChunkStatus.FULL)) {
                PENDING.add(key);
                continue;
            }
            if (!(holder.getChunkIfPresent(ChunkStatus.FULL) instanceof LevelChunk chunk)) {
                PENDING.add(key);
                continue;
            }
            var attachment = WanYeAttachments.SCAR_CHUNK_STATE.get();
            long through = chunk.getData(attachment).appliedThroughSeq();
            long maxSeq = scars.getLast().seq();
            if (through >= maxSeq) continue;
            long lastMatch = through;
            for (var scar : scars.reversed()) {
                if (scar.seq() <= through) break;
                if (scar.intersectsChunk(cx, cz)) {
                    lastMatch = scar.seq();
                    break;
                }
            }
            if (lastMatch == through) continue;
            boolean deferredForOfflineJournal = false;
            for (var scar : scars) {
                if (scar.seq() <= through || !scar.intersectsChunk(cx, cz)) continue;
                if (scar.runId() > 0L
                        && CausalLawEngine.isOwnerOfflineWithActiveSentence(server, scar.ownerUuid(), scar.runId())) {
                    deferredForOfflineJournal = true;
                    break;
                }
                NirvanaTerrainSculptor.applyHorizonScarToChunk(level, chunk, scar);
                through = scar.seq() == lastMatch ? maxSeq : scar.seq();
                chunk.setData(attachment, new ScarChunkState(through));
                chunk.setUnsaved(true);
                if (through == maxSeq) break;
                if (System.nanoTime() >= deadline) {
                    PENDING.add(key);
                    break;
                }
            }
            if (deferredForOfflineJournal) {
                PENDING.add(key);
            }
        }
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        PENDING.clear();
        LOADED.clear();
    }
}
