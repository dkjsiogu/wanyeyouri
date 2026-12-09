package com.wanyeyouri.causal;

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
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 存档级持久「因果律存在抹除」名册。
 *
 * <p>当玩家在 8 分 20 秒后的第三击「因果律之罚」中彻底灰飞烟灭后，
 * 其 UUID 会被永久写入当前存档的 {@code data/wanyeyouri_causal_exile.dat}，
 * 再次尝试进入本存档时会被因果律直接拦截拒绝进入。</p>
 */
public final class CausalExistenceSavedData extends SavedData {
    private static final String DATA_NAME = "wanyeyouri_causal_exile";
    private static final String KEY_ERASED = "erased_uuids";
    private static final String KEY_TIMERS = "active_timers";

    public record SavedCausalTimer(String phaseName, int ticksRemaining, @Nullable ResourceKey<Level> spectatorDim,
                                   double sx, double sy, double sz, float syaw, int stageTimer,
                                   int aliveAfterStrike1Ticks, boolean rewindFinished) {
    }

    private static final SavedData.Factory<CausalExistenceSavedData> FACTORY =
            new SavedData.Factory<>(CausalExistenceSavedData::new, CausalExistenceSavedData::load);

    private final Set<UUID> erasedUuids = new HashSet<>();
    private final Map<UUID, SavedCausalTimer> activeTimers = new HashMap<>();

    public CausalExistenceSavedData() {
    }

    public static CausalExistenceSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private static CausalExistenceSavedData load(CompoundTag tag, HolderLookup.Provider lookup) {
        CausalExistenceSavedData data = new CausalExistenceSavedData();
        ListTag list = tag.getList(KEY_ERASED, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            try {
                data.erasedUuids.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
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
            boolean validAnchor = dimension != null && Double.isFinite(x) && Double.isFinite(y)
                    && Double.isFinite(z) && Float.isFinite(yaw);
            data.activeTimers.put(id, new SavedCausalTimer(entry.getString("phaseName"), entry.getInt("ticksRemaining"),
                    validAnchor ? ResourceKey.create(Registries.DIMENSION, dimension) : null,
                    validAnchor ? x : 0.0, validAnchor ? y : 0.0, validAnchor ? z : 0.0,
                    validAnchor ? yaw : 0.0F, entry.getInt("stageTimer"), entry.getInt("aliveAfterStrike1Ticks"),
                    entry.getBoolean("rewindFinished")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        ListTag list = new ListTag();
        for (UUID id : erasedUuids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        tag.put(KEY_ERASED, list);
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

    public boolean restore(UUID uuid) {
        if (erasedUuids.remove(uuid)) {
            setDirty();
            return true;
        }
        return false;
    }

    public Set<UUID> getErasedUuids() {
        return Collections.unmodifiableSet(erasedUuids);
    }
}
