package com.wanyeyouri.causal;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.HashSet;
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

    private static final SavedData.Factory<CausalExistenceSavedData> FACTORY =
            new SavedData.Factory<>(CausalExistenceSavedData::new, CausalExistenceSavedData::load);

    private final Set<UUID> erasedUuids = new HashSet<>();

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
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        ListTag list = new ListTag();
        for (UUID id : erasedUuids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        tag.put(KEY_ERASED, list);
        return tag;
    }

    public boolean isErased(UUID uuid) {
        return erasedUuids.contains(uuid);
    }

    public void markErased(UUID uuid) {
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
