package com.wanyeyouri.falseworld;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 「假世真界预取身」持久存档数据：
 * <ul>
 *   <li>持久化「假世替死」冷却截止时刻（绑定主世界 {@code gameTime}，防止重登/重启刷新冷却）；</li>
 *   <li>记录进入假世前的原始飞行基线，若服务器异常中断或重启，下次登录/复活自动安全回收临时飞行与移速加成。</li>
 * </ul>
 */
public final class FalseWorldSavedData extends SavedData {
    private static final String DATA_NAME = "wanyeyouri_false_world";
    private static final String KEY_CHEAT_DEATH = "cheat_death_ready";
    private static final String KEY_RECOVERY = "flight_recovery";

    public record FlightRecovery(boolean hadMayFly, boolean hadFlying, GameType activatedGameMode) {
    }

    private static final Factory<FalseWorldSavedData> FACTORY =
            new Factory<>(FalseWorldSavedData::new, FalseWorldSavedData::load);

    private final Map<UUID, Long> cheatDeathReadyTime = new HashMap<>();
    private final Map<UUID, FlightRecovery> pendingRecovery = new HashMap<>();

    public FalseWorldSavedData() {
    }

    public static FalseWorldSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private static FalseWorldSavedData load(CompoundTag tag, HolderLookup.Provider lookup) {
        FalseWorldSavedData data = new FalseWorldSavedData();
        ListTag cds = tag.getList(KEY_CHEAT_DEATH, Tag.TAG_COMPOUND);
        for (int i = 0; i < cds.size(); i++) {
            CompoundTag e = cds.getCompound(i);
            if (e.hasUUID("uuid")) {
                data.cheatDeathReadyTime.put(e.getUUID("uuid"), e.getLong("readyAt"));
            }
        }
        ListTag recs = tag.getList(KEY_RECOVERY, Tag.TAG_COMPOUND);
        for (int i = 0; i < recs.size(); i++) {
            CompoundTag e = recs.getCompound(i);
            if (!e.hasUUID("uuid")) continue;
            GameType gm = GameType.byName(e.getString("gameMode"), GameType.SURVIVAL);
            data.pendingRecovery.put(e.getUUID("uuid"),
                    new FlightRecovery(e.getBoolean("hadMayFly"), e.getBoolean("hadFlying"), gm));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        ListTag cds = new ListTag();
        cheatDeathReadyTime.forEach((id, readyAt) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("uuid", id);
            e.putLong("readyAt", readyAt);
            cds.add(e);
        });
        tag.put(KEY_CHEAT_DEATH, cds);

        ListTag recs = new ListTag();
        pendingRecovery.forEach((id, rec) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("uuid", id);
            e.putBoolean("hadMayFly", rec.hadMayFly());
            e.putBoolean("hadFlying", rec.hadFlying());
            e.putString("gameMode", rec.activatedGameMode().getName());
            recs.add(e);
        });
        tag.put(KEY_RECOVERY, recs);
        return tag;
    }

    public long getCheatDeathReady(UUID id) {
        return cheatDeathReadyTime.getOrDefault(id, 0L);
    }

    public void setCheatDeathReady(UUID id, long readyAtGameTime) {
        Long prev = cheatDeathReadyTime.put(id, readyAtGameTime);
        if (prev == null || prev != readyAtGameTime) {
            setDirty();
        }
    }

    public void saveFlightRecovery(UUID id, FlightRecovery recovery) {
        if (!recovery.equals(pendingRecovery.put(id, recovery))) {
            setDirty();
        }
    }

    @Nullable
    public FlightRecovery consumeFlightRecovery(UUID id) {
        FlightRecovery prev = pendingRecovery.remove(id);
        if (prev != null) {
            setDirty();
        }
        return prev;
    }
}
