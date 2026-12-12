package com.wanyeyouri.causal;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.IOUtilities;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 存档级持久「因果律存在抹除」名册。
 *
 * <p>当玩家在 8 分 20 秒后的末击「因果律之罚」中彻底灰飞烟灭后，
 * 其 UUID 会被永久写入当前存档的 {@code data/wanyeyouri_causal_exile.dat}，
 * 再次尝试进入本存档时会被因果律直接拦截拒绝进入。</p>
 */
public final class CausalExistenceSavedData extends SavedData {
    private static final String DATA_NAME = "wanyeyouri_causal_exile";
    private static final String KEY_ERASED = "erased_uuids";
    private static final String KEY_PENDING_DELETE = "pending_delete_uuids";
    private static final String KEY_PENDING_ARTIFACTS = "pending_artifact_uuids";
    private static final String KEY_TIMERS = "active_timers";
    private static final String KEY_GENERATION = "journal_generation";

    public record SavedCausalTimer(String phaseName, int ticksRemaining, @Nullable ResourceKey<Level> spectatorDim,
                                   double sx, double sy, double sz, float syaw, int stageTimer,
                                   int aliveAfterStrike1Ticks, boolean rewindFinished,
                                   double impactX, double impactY, double impactZ, long journalGeneration, long runId) {
        public SavedCausalTimer(String phaseName, int ticksRemaining, @Nullable ResourceKey<Level> spectatorDim,
                                double sx, double sy, double sz, float syaw, int stageTimer, int aliveAfterStrike1Ticks,
                                boolean rewindFinished, double impactX, double impactY, double impactZ, long journalGeneration) {
            this(phaseName, ticksRemaining, spectatorDim, sx, sy, sz, syaw, stageTimer, aliveAfterStrike1Ticks,
                    rewindFinished, impactX, impactY, impactZ, journalGeneration, 0L);
        }

        public SavedCausalTimer(String phaseName, int ticksRemaining, @Nullable ResourceKey<Level> spectatorDim,
                                double sx, double sy, double sz, float syaw, int stageTimer,
                                int aliveAfterStrike1Ticks, boolean rewindFinished) {
            this(phaseName, ticksRemaining, spectatorDim, sx, sy, sz, syaw, stageTimer,
                    aliveAfterStrike1Ticks, rewindFinished, sx, sy, sz, 0L);
        }
    }

    private static final SavedData.Factory<CausalExistenceSavedData> FACTORY =
            new SavedData.Factory<>(CausalExistenceSavedData::new, CausalExistenceSavedData::load);

    private final Set<UUID> erasedUuids = new HashSet<>();
    private final Set<UUID> pendingDeleteUuids = new HashSet<>();
    // An unloaded artifact must still be rejected when its entity region is read, even after a restart.
    private final Set<UUID> pendingArtifacts = new HashSet<>();
    private final Map<UUID, SavedCausalTimer> activeTimers = new HashMap<>();
    private long journalGeneration = 0L;
    private long lastRunId;

    long allocateRunId() {
        lastRunId = Math.incrementExact(lastRunId);
        setDirty();
        return lastRunId;
    }

    public CausalExistenceSavedData() {
    }

    public static CausalExistenceSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private static CausalExistenceSavedData load(CompoundTag tag, HolderLookup.Provider lookup) {
        CausalExistenceSavedData data = new CausalExistenceSavedData();
        readUuids(tag.getList(KEY_ERASED, Tag.TAG_STRING), data.erasedUuids);
        readUuids(tag.getList(KEY_PENDING_DELETE, Tag.TAG_STRING), data.pendingDeleteUuids);
        readUuids(tag.getList(KEY_PENDING_ARTIFACTS, Tag.TAG_STRING), data.pendingArtifacts);
        data.pendingDeleteUuids.retainAll(data.erasedUuids);
        data.journalGeneration = tag.getLong(KEY_GENERATION);
        data.lastRunId = tag.getLong("lastRunId");
        ListTag timers = tag.getList(KEY_TIMERS, Tag.TAG_COMPOUND);
        for (int i = 0; i < timers.size(); i++) {
            CompoundTag entry = timers.getCompound(i);
            if (!entry.hasUUID("uuid")) continue;
            UUID id = entry.getUUID("uuid");
            if (data.isErased(id)) continue;
            String dimensionName = entry.getString("spectatorDim");
            ResourceLocation dimension = dimensionName.isEmpty() ? null : ResourceLocation.tryParse(dimensionName);
            double x = entry.getDouble("sx");
            double y = entry.getDouble("sy");
            double z = entry.getDouble("sz");
            float yaw = entry.getFloat("syaw");
            double impactX = entry.getDouble("impactX");
            double impactY = entry.getDouble("impactY");
            double impactZ = entry.getDouble("impactZ");
            boolean validAnchor = dimension != null && Double.isFinite(x) && Double.isFinite(y)
                    && Double.isFinite(z) && Float.isFinite(yaw)
                    && Double.isFinite(impactX) && Double.isFinite(impactY) && Double.isFinite(impactZ);
            data.activeTimers.put(id, new SavedCausalTimer(entry.getString("phaseName"), entry.getInt("ticksRemaining"),
                    validAnchor ? ResourceKey.create(Registries.DIMENSION, dimension) : null,
                    validAnchor ? x : 0.0, validAnchor ? y : 0.0, validAnchor ? z : 0.0,
                    validAnchor ? yaw : 0.0F, entry.getInt("stageTimer"), entry.getInt("aliveAfterStrike1Ticks"),
                    entry.getBoolean("rewindFinished"), validAnchor ? impactX : 0.0, validAnchor ? impactY : 0.0,
                    validAnchor ? impactZ : 0.0, entry.getLong(KEY_GENERATION), entry.getLong("runId")));
            data.lastRunId = Math.max(data.lastRunId, entry.getLong("runId"));
        }
        return data;
    }

    private static void readUuids(ListTag list, Set<UUID> uuids) {
        for (int i = 0; i < list.size(); i++) {
            try {
                uuids.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private static ListTag writeUuids(Set<UUID> uuids) {
        ListTag list = new ListTag();
        for (UUID id : uuids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        return list;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        tag.put(KEY_ERASED, writeUuids(erasedUuids));
        tag.put(KEY_PENDING_DELETE, writeUuids(pendingDeleteUuids));
        tag.put(KEY_PENDING_ARTIFACTS, writeUuids(pendingArtifacts));
        tag.putLong(KEY_GENERATION, journalGeneration);
        tag.putLong("lastRunId", lastRunId);
        ListTag timers = new ListTag();
        activeTimers.forEach((id, timer) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("uuid", id);
            entry.putString("phaseName", timer.phaseName());
            entry.putInt("ticksRemaining", timer.ticksRemaining());
            if (timer.spectatorDim() != null) entry.putString("spectatorDim", timer.spectatorDim().location().toString());
            entry.putDouble("sx", timer.sx());
            entry.putDouble("sy", timer.sy());
            entry.putDouble("sz", timer.sz());
            entry.putFloat("syaw", timer.syaw());
            entry.putInt("stageTimer", timer.stageTimer());
            entry.putInt("aliveAfterStrike1Ticks", timer.aliveAfterStrike1Ticks());
            entry.putBoolean("rewindFinished", timer.rewindFinished());
            entry.putDouble("impactX", timer.impactX());
            entry.putDouble("impactY", timer.impactY());
            entry.putDouble("impactZ", timer.impactZ());
            entry.putLong(KEY_GENERATION, timer.journalGeneration());
            entry.putLong("runId", timer.runId());
            timers.add(entry);
        });
        tag.put(KEY_TIMERS, timers);
        return tag;
    }

    @Nullable
    public SavedCausalTimer getTimer(UUID uuid) {
        return activeTimers.get(uuid);
    }

    public void saveTimer(UUID uuid, SavedCausalTimer timer) {
        if (!isErased(uuid) && !timer.equals(activeTimers.put(uuid, timer))) setDirty();
    }

    public void removeTimer(UUID uuid) {
        if (activeTimers.remove(uuid) != null) setDirty();
    }

    public boolean isErased(UUID uuid) {
        return erasedUuids.contains(uuid);
    }

    public void markErased(UUID uuid) {
        removeTimer(uuid);
        if (erasedUuids.add(uuid)) {
            setDirty();
        }
    }

    void deferArtifactRemoval(UUID id) {
        if (pendingArtifacts.add(id)) setDirty();
    }

    boolean consumeArtifactRemoval(UUID id) {
        if (!pendingArtifacts.remove(id)) return false;
        setDirty();
        return true;
    }

    public void markPendingDelete(UUID uuid) {
        if (erasedUuids.contains(uuid) && pendingDeleteUuids.add(uuid)) setDirty();
    }

    public void clearPendingDelete(UUID uuid) {
        if (pendingDeleteUuids.remove(uuid)) setDirty();
    }

    public Set<UUID> getPendingDeleteUuids() {
        return Collections.unmodifiableSet(pendingDeleteUuids);
    }

    long getJournalGeneration() {
        return journalGeneration;
    }

    void setJournalGeneration(long generation) {
        if (generation > journalGeneration) {
            journalGeneration = generation;
            setDirty();
        }
    }

    boolean flushPendingDelete(MinecraftServer server, UUID uuid) {
        var storage = server.overworld().getDataStorage();
        if (!isErased(uuid) || !pendingDeleteUuids.contains(uuid)) return false;
        try {
            storage.save();
            IOUtilities.waitUntilIOWorkerComplete();
            // NeoForge logs asynchronous write failures. Verify both markers before deleting files.
            CompoundTag written = storage.readTagFromDisk(DATA_NAME, null,
                    SharedConstants.getCurrentVersion().getDataVersion().getVersion()).getCompound("data");
            StringTag id = StringTag.valueOf(uuid.toString());
            if (written.getList(KEY_ERASED, Tag.TAG_STRING).contains(id)
                    && written.getList(KEY_PENDING_DELETE, Tag.TAG_STRING).contains(id)) return true;
            WanYeYouRi.LOGGER.warn("Could not verify the saved causal exile for {}", uuid);
        } catch (IOException | RuntimeException e) {
            WanYeYouRi.LOGGER.warn("Could not read the saved causal exile for {}", uuid, e);
        }
        setDirty();
        return false;
    }

    public boolean restore(UUID uuid) {
        if (erasedUuids.remove(uuid)) {
            clearPendingDelete(uuid);
            setDirty();
            return true;
        }
        return false;
    }

    public Set<UUID> getErasedUuids() {
        return Collections.unmodifiableSet(erasedUuids);
    }
}
