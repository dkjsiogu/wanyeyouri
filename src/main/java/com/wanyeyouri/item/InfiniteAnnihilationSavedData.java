package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.IOUtilities;

import java.io.File;
import java.io.IOException;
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
    private boolean lastSaveSucceeded = true;

    public static InfiniteAnnihilationSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "wanyeyouri_annihilation_scars");
    }

    public List<AnnihilationScar> activeScars() { return view; }

    public boolean hasCapacity() { return scars.size() < MAX_ACTIVE_SCARS && nextSeq < Long.MAX_VALUE; }

    /** Registers a scar and returns its assigned monotonic sequence (> 0), or 0 if rejected. */
    long register(AnnihilationScar scar) {
        if (!hasCapacity() || !scar.active()) return 0L;
        long assigned = nextSeq++;
        scars.add(scar.withSequence(assigned));
        setDirty();
        return assigned;
    }

    /** Rolls back a newly registered scar if durable disk flush failed before any chunk was watermarked. */
    void rollback(long seq) {
        if (scars.removeIf(s -> s.seq() == seq)) {
            setDirty();
        }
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

    /** Synchronously drains prior async SavedData writes and fsyncs this scar registry via atomic rename. */
    boolean flushDurably(ServerLevel level) {
        lastSaveSucceeded = true;
        level.getDataStorage().save();
        return lastSaveSucceeded;
    }

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (!isDirty()) {
            lastSaveSucceeded = true;
            return;
        }
        CompoundTag root = new CompoundTag();
        root.put("data", save(new CompoundTag(), registries));
        NbtUtils.addCurrentDataVersion(root);
        // Drain any pending async SavedData worker writes first so older async flushes cannot overwrite this file.
        IOUtilities.waitUntilIOWorkerComplete();
        try {
            IOUtilities.writeNbtCompressed(root, file.toPath());
            setDirty(false);
            lastSaveSucceeded = true;
        } catch (IOException e) {
            WanYeYouRi.LOGGER.error("Failed to durably persist infinite annihilation scars to {}", file, e);
            lastSaveSucceeded = false;
        }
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
