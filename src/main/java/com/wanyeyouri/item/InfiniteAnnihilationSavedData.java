package com.wanyeyouri.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class InfiniteAnnihilationSavedData extends SavedData {
    public static final int MAX_ACTIVE_SCARS = 32;
    /** 崩溃恢复防重号跨度：每次重启抬升 nextSeq，杜绝区块先于 SavedData 落盘导致重启后裂痕编号冲突。 */
    private static final long CRASH_RECOVERY_STRIDE = 1024L;
    private static final Factory<InfiniteAnnihilationSavedData> FACTORY =
            new Factory<>(InfiniteAnnihilationSavedData::new, InfiniteAnnihilationSavedData::load);
    private final List<AnnihilationScar> scars = new ArrayList<>();
    private final List<AnnihilationScar> view = Collections.unmodifiableList(scars);
    private long nextSeq = 1;

    public static InfiniteAnnihilationSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "wanyeyouri_annihilation_scars");
    }

    public List<AnnihilationScar> activeScars() { return view; }

    public boolean hasCapacity() { return scars.size() < MAX_ACTIVE_SCARS && nextSeq < Long.MAX_VALUE; }

    boolean register(AnnihilationScar scar) {
        if (!hasCapacity() || !scar.active()) return false;
        scars.add(scar.withSequence(nextSeq++));
        setDirty();
        return true;
    }

    boolean revoke(UUID owner, long run) {
        boolean removed = scars.removeIf(s -> s.ownerUuid().equals(owner) && s.runId() == run);
        if (removed) setDirty();
        return removed;
    }

    int clear() {
        int count = scars.size();
        if (count > 0) {
            scars.clear();
            setDirty();
        }
        return count;
    }

    public static InfiniteAnnihilationSavedData load(CompoundTag tag, HolderLookup.Provider lookup) {
        var data = new InfiniteAnnihilationSavedData();
        long persisted = Math.max(1L, tag.getLong("nextSeq"));
        ListTag entries = tag.getList("scars", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            AnnihilationScar scar = AnnihilationScar.load(entries.getCompound(i));
            persisted = Math.max(persisted, scar.seq() == Long.MAX_VALUE ? Long.MAX_VALUE : scar.seq() + 1L);
            if (scar.active()) data.scars.add(scar);
        }
        data.scars.sort(Comparator.comparingLong(AnnihilationScar::seq));
        data.nextSeq = persisted > Long.MAX_VALUE - CRASH_RECOVERY_STRIDE
                ? Long.MAX_VALUE
                : persisted + CRASH_RECOVERY_STRIDE;
        data.setDirty();
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        tag.putLong("nextSeq", nextSeq);
        ListTag entries = new ListTag();
        for (var scar : scars) entries.add(scar.save());
        tag.put("scars", entries);
        return tag;
    }
}
