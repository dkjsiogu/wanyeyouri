package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalJournal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static com.wanyeyouri.item.NirvanaSkillProfile.*;

/** Server-thread, chunk-batched terrain edits and their causal journal snapshots. */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class NirvanaTerrainSculptor {
    private static final int FAST_AIR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final EnumSet<Heightmap.Types> ALL_HEIGHTMAPS = EnumSet.allOf(Heightmap.Types.class);
    private static final int MAX_ACTIVE_JOBS = 18;
    // Only active on the server thread, while an individual chunk is being mutated.
    private static LevelChunk carvingChunk;
    private static final String VISUAL_DEBRIS = "wanyeyouri_visual_debris";

    private interface CarveJob {
        boolean step();
    }

    private record PendingCarve(UUID owner, CarveJob job) {}

    private static final Deque<PendingCarve> ACTIVE_JOBS = new ArrayDeque<>();

    private NirvanaTerrainSculptor() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE_JOBS.isEmpty()) return;
        boolean busy = event.getServer().getAverageTickTimeNanos() > 38_000_000L;
        long deadline = System.nanoTime() + (busy ? 4_000_000L : 11_000_000L);
        for (int i = 0; i < 36 && !ACTIVE_JOBS.isEmpty() && System.nanoTime() < deadline; i++) stepJob();
    }

    private static void stepJob() {
        PendingCarve pending = ACTIVE_JOBS.removeFirst();
        if (!pending.job().step()) ACTIVE_JOBS.addLast(pending);
    }

    private static boolean queueFull() { return ACTIVE_JOBS.size() >= MAX_ACTIVE_JOBS; }

    public static void cancelPending(UUID owner) {
        ACTIVE_JOBS.removeIf(p -> owner.equals(p.owner()));
    }

    public static void clearAll() { ACTIVE_JOBS.clear(); }

    public static void flushAllNow() {
        while (!ACTIVE_JOBS.isEmpty()) stepJob();
    }

    /**
     * 统一受因果账本保护的方块替换：
     * 永远保留含方块实体的容器/功能方块（箱子、潜影盒、熔炉及模组存储方块等），
     * 避免因服务端重启清空内存态因果账本导致物品永久丢失，亦彻底杜绝复原刷物。
     */
    public static void replaceBlockWithEscrow(ServerLevel level, BlockPos pos, BlockState oldState,
                                              BlockState replacement, int flags) {
        if (oldState.hasBlockEntity()) return;
        CausalJournal.recordBlockBeforeChange(level, pos, oldState);
        level.setBlock(pos, replacement, flags);
    }

    public static void clearBlockWithEscrow(ServerLevel level, BlockPos pos, BlockState oldState, int flags) {
        replaceBlockWithEscrow(level, pos, oldState, Blocks.AIR.defaultBlockState(), flags);
    }

    public static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tilt) {
        carveSlashTrench(level, origin, look, tilt, false);
    }

    public static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tilt, boolean destroyAll) {
        int combo = tilt == 24.0F ? 1 : tilt == -82.0F ? 2 : 0;
        carveSlashTrench(level, origin, look, tilt, SLASH_DIST[combo], null);
    }

    static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tilt, double length, UUID owner) {
        carveSlashTrench(level, origin, look, tilt, length, 1.0, owner);
    }

    static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tilt, double length, double scaleMult, UUID owner) {
        double m = Mth.clamp(scaleMult, 1.0, 2.2);
        scheduleRift(level, owner, origin, look, tilt, 2.2, length, 8.5 * m, 22.0 * m, 5.5 * m, 10.5 * m);
    }

    public static void carveMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 impactPos, Vec3 dir) {
        carveMiragePierce(level, riftPos, impactPos, dir, false);
    }

    public static void carveMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 impactPos, Vec3 dir, boolean destroyAll) {
        scheduleMiragePierce(level, riftPos, dir, 1.0, null);
    }

    static void scheduleMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 dir, UUID owner) {
        scheduleMiragePierce(level, riftPos, dir, 1.0, owner);
    }

    static void scheduleMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 dir, double scaleMult, UUID owner) {
        double m = Mth.clamp(scaleMult, 1.0, 2.0);
        scheduleRift(level, owner, riftPos, dir, 0, 0, MIRAGE_PIERCE_LEN, 4.5 * m, MIRAGE_CORRIDOR_RADIUS * m,
                4.5 * m, MIRAGE_CORRIDOR_RADIUS * m);
    }

    public static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power) {
        carveSolarCanyon(level, start, end, power, false);
    }

    public static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power, boolean destroyAll) {
        carveSolarCanyon(level, start, end, power, 1.0, null);
    }

    static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power, UUID owner) {
        carveSolarCanyon(level, start, end, power, 1.0, owner);
    }

    static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power, double scaleMult, UUID owner) {
        Vec3 delta = end.subtract(start);
        double m = Mth.clamp(scaleMult, 1.0, 2.0);
        double radius = Mth.lerp(Mth.clamp(power, 0, 1), SOLAR_BEAM_MIN_RADIUS, SOLAR_BEAM_MAX_RADIUS) * m;
        scheduleRift(level, owner, start, delta, 0, 0, Math.min(SOLAR_BEAM_MAX_LEN * m, delta.length()),
                radius, radius, radius, radius);
    }

    /** Visit each loaded chunk once per cast, including on diagonal and vertical shots. */
    private static void scheduleRift(ServerLevel level, UUID owner, Vec3 origin, Vec3 direction, float tilt, double start,
                                     double end, double w0, double w1, double h0, double h1) {
        if (queueFull() || end <= start || direction.lengthSqr() < 1e-8) return;
        Vec3 fwd = direction.normalize();
        Vec3 axis = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right = axis.cross(fwd).normalize();
        Vec3 up = fwd.cross(right);
        double angle = Math.toRadians(tilt);
        Vec3 lateral = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
        Vec3 normal = up.scale(Math.cos(angle)).subtract(right.scale(Math.sin(angle)));
        double pad = Math.max(w1, h1) + 1.5;
        Vec3 a = origin.add(fwd.scale(start)), b = origin.add(fwd.scale(end));
        List<ChunkTarget> targets = new ArrayList<>();
        for (int cx = Mth.floor(Math.min(a.x, b.x) - pad) >> 4; cx <= Mth.floor(Math.max(a.x, b.x) + pad) >> 4; cx++) {
            for (int cz = Mth.floor(Math.min(a.z, b.z) - pad) >> 4; cz <= Mth.floor(Math.max(a.z, b.z) + pad) >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) continue;
                double x = cx * 16.0 + 8.0 - origin.x, z = cz * 16.0 + 8.0 - origin.z;
                double horizontalSq = fwd.x * fwd.x + fwd.z * fwd.z;
                double t = horizontalSq < 1e-12 ? start : Mth.clamp((x * fwd.x + z * fwd.z) / horizontalSq, start, end);
                if (Math.hypot(x - t * fwd.x, z - t * fwd.z) <= pad + 12) targets.add(new ChunkTarget(cx, cz, t));
            }
        }
        targets.sort(Comparator.comparingDouble(ChunkTarget::sortDist));
        var chunks = targets.iterator();
        if (chunks.hasNext()) ACTIVE_JOBS.addLast(new PendingCarve(owner, () -> {
            var pos = chunks.next();
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.cx(), pos.cz());
            if (chunk != null) duringCarve(chunk, () -> carveRiftChunk(level, chunk, origin, fwd, lateral, normal,
                    start, end, w0, w1, h0, h1));
            return !chunks.hasNext();
        }));
    }

    private static void duringCarve(LevelChunk chunk, Runnable edit) {
        LevelChunk previous = carvingChunk;
        carvingChunk = chunk;
        try {
            edit.run();
        } finally {
            carvingChunk = previous;
        }
    }

    private static boolean insideRift(int baseX, int baseY, int baseZ, Vec3 origin, Vec3 fwd, Vec3 lateral,
                                      Vec3 normal, double start, double end, double w0, double w1, double h0, double h1) {
        for (int corner = 0; corner < 8; corner++) {
            double dx = baseX + ((corner & 1) << 4) - origin.x;
            double dy = baseY + ((corner & 2) << 3) - origin.y;
            double dz = baseZ + ((corner & 4) << 2) - origin.z;
            double t = dx * fwd.x + dy * fwd.y + dz * fwd.z;
            if (t <= start || t >= end) return false;
            double growth = Math.sqrt((t - start) / (end - start));
            double u = (dx * lateral.x + dy * lateral.y + dz * lateral.z) / Mth.lerp(growth, w0, w1);
            double v = (dx * normal.x + dy * normal.y + dz * normal.z) / Mth.lerp(growth, h0, h1);
            if (u * u + v * v >= 1.0) return false;
        }
        return true;
    }

    private static void clearSection(ServerLevel level, LevelChunk chunk, int si, CausalJournal.ChunkSnapshot snapshot,
                                     int[] columns) {
        if (snapshot != null) snapshot.changedBlocks().set(si << 12, (si + 1) << 12);
        LevelChunkSection[] sections = chunk.getSections();
        var empty = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(),
                PalettedContainer.Strategy.SECTION_STATES);
        sections[si] = new LevelChunkSection(empty, sections[si].getBiomes());
        Arrays.fill(columns, (si + 1) << 4);
        level.getChunkSource().getLightEngine().updateSectionStatus(
                SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(si)), true);
    }

    private static void carveRiftChunk(ServerLevel level, LevelChunk chunk, Vec3 origin, Vec3 fwd, Vec3 lateral,
                                       Vec3 normal, double start, double end, double w0, double w1, double h0, double h1) {
        int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        // Clip the centerline against this chunk expanded by the largest cross section.
        double lo = start, hi = end, pad = Math.max(w1, h1) + 1.5;
        if (Math.abs(fwd.x) > 1e-8) {
            double a = (baseX - pad - origin.x) / fwd.x, b = (baseX + 16 + pad - origin.x) / fwd.x;
            lo = Math.max(lo, Math.min(a, b));
            hi = Math.min(hi, Math.max(a, b));
        }
        if (Math.abs(fwd.z) > 1e-8) {
            double a = (baseZ - pad - origin.z) / fwd.z, b = (baseZ + 16 + pad - origin.z) / fwd.z;
            lo = Math.max(lo, Math.min(a, b));
            hi = Math.min(hi, Math.max(a, b));
        }
        if (lo > hi) return;
        int minY = Math.max(level.getMinBuildHeight(), Mth.floor(origin.y + Math.min(lo * fwd.y, hi * fwd.y) - pad));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.ceil(origin.y + Math.max(lo * fwd.y, hi * fwd.y) + pad));
        if (minY > maxY) return;
        boolean chunkHasBE = !chunk.getBlockEntitiesPos().isEmpty();
        CausalJournal.ChunkSnapshot snapshot = null;
        int[] columns = new int[256];
        BitSet lights = new BitSet();
        var pos = new BlockPos.MutableBlockPos();
        boolean changed = false;
        for (int si = chunk.getSectionIndex(minY); si <= chunk.getSectionIndex(maxY); si++) {
            var section = chunk.getSections()[si];
            if (section.hasOnlyAir()) continue;
            boolean secHasLight = section.maybeHas(s -> s.getLightEmission() != 0 || s.hasDynamicLightEmission());
            boolean secHasPoi = section.maybeHas(PoiTypes::hasPoi);
            boolean secHasProtected = section.maybeHas(NirvanaTerrainSculptor::isProtectedForever);
            boolean secHasFluid = section.maybeHas(s -> !s.getFluidState().isEmpty());
            boolean secHasBedrock = section.maybeHas(s -> s.is(Blocks.BEDROCK));
            boolean removedFluid = false;
            int sy = chunk.getSectionYFromSectionIndex(si) << 4;
            if (!chunkHasBE && !secHasLight && !secHasPoi && !secHasProtected && !secHasBedrock
                    && insideRift(baseX, sy, baseZ, origin, fwd, lateral, normal, start, end, w0, w1, h0, h1)) {
                if (!changed) snapshot = CausalJournal.recordChunkBeforeWipe(level, chunk, null, minY, maxY);
                clearSection(level, chunk, si, snapshot, columns);
                changed = true;
                continue;
            }
            for (int y = Math.max(sy, minY); y <= Math.min(sy + 15, maxY); y++) {
                double dy = y + 0.5 - origin.y;
                for (int z = 0; z < 16; z++) {
                    double dz = baseZ + z + 0.5 - origin.z;
                    for (int x = 0; x < 16; x++) {
                        BlockState old = section.getBlockState(x, y & 15, z);
                        if (old.isAir() || (chunkHasBE && old.hasBlockEntity()) || (secHasBedrock && old.is(Blocks.BEDROCK))
                                || (secHasProtected && isProtectedForever(old))) continue;
                        double dx = baseX + x + 0.5 - origin.x;
                        double t = dx * fwd.x + dy * fwd.y + dz * fwd.z;
                        if (t < start || t > end) continue;
                        double growth = Math.sqrt((t - start) / (end - start));
                        double u = dx * lateral.x + dy * lateral.y + dz * lateral.z;
                        double v = dx * normal.x + dy * normal.y + dz * normal.z;
                        double w = Mth.lerp(growth, w0, w1), h = Mth.lerp(growth, h0, h1);
                        double outerW = w + 1.5, outerH = h + 1.5;
                        if (u * u / (outerW * outerW) + v * v / (outerH * outerH) > 1) continue;
                        BlockState replacement = Blocks.AIR.defaultBlockState();
                        if (u * u / (w * w) + v * v / (h * h) > 1) {
                            if (secHasFluid && !old.getFluidState().isEmpty()) continue;
                            replacement = (level.random.nextFloat() < 0.28F ? Blocks.MAGMA_BLOCK : Blocks.BASALT).defaultBlockState();
                        }
                        if (replacement == old) continue;
                        if (!changed) snapshot = CausalJournal.recordChunkBeforeWipe(level, chunk, null, minY, maxY);
                        changed = true;
                        if (secHasFluid && !removedFluid) removedFluid = !old.getFluidState().isEmpty();
                        replaceHorizonBlock(level, section, si, x, y & 15, z, old, replacement,
                                snapshot == null ? null : snapshot.changedBlocks(), columns, lights, secHasLight, secHasPoi,
                                pos.set(baseX + x, y, baseZ + z));
                    }
                }
            }
            if (removedFluid) section.recalcBlockCounts();
            if (section.hasOnlyAir()) level.getChunkSource().getLightEngine()
                    .updateSectionStatus(SectionPos.of(chunk.getPos(), sy >> 4), true);
        }
        CausalJournal.finishChunkWipe(snapshot);
        if (changed) refreshHorizonChunk(level, chunk, columns, lights);
    }

    private record ChunkTarget(int cx, int cz, double sortDist) {
    }

    static int horizonMinY(ServerLevel level, Vec3 feet, Vec3 look) {
        int bottom = level.getMinBuildHeight();
        return look.y >= 0.78 ? Math.max(bottom, Mth.floor(feet.y + 4.0)) : bottom;
    }

    static int horizonMaxY(ServerLevel level, Vec3 feet, Vec3 look) {
        int top = level.getMaxBuildHeight() - 1;
        return look.y <= -0.78 ? Math.min(top, Mth.floor(feet.y - 3.0)) : top;
    }

    /** Immediate, bounded, transient preview used by AutoShot. */
    public static double carveHorizonAnnihilation(ServerLevel level, Vec3 feet, Vec3 look) {
        double length = Mth.clamp((level.getServer().getPlayerList().getViewDistance() + 3) * 16.0, 224.0, 304.0);
        var id = java.util.UUID.randomUUID();
        var scar = AnnihilationScar.create(level, id, id, 0, feet, look);
        int range = Mth.ceil((scar.verticalMode() ? scar.vertRadius() + HORIZON_CLIFF_MARGIN : length) / 16) + 2;
        int cx = Mth.floor(feet.x) >> 4, cz = Mth.floor(feet.z) >> 4;
        for (int x = cx - range; x <= cx + range; x++) {
            for (int z = cz - range; z <= cz + range; z++) {
                if (!scar.intersectsChunk(x, z)) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk != null) duringCarve(chunk, () -> wipeChunkForHorizon(level, chunk, scar, length));
            }
        }
        return length;
    }

    public static void applyHorizonScarToChunk(ServerLevel level, LevelChunk chunk, AnnihilationScar scar) {
        duringCarve(chunk, () -> wipeChunkForHorizon(level, chunk, scar, Double.POSITIVE_INFINITY));
    }

    private static void wipeChunkForHorizon(ServerLevel level, LevelChunk chunk, AnnihilationScar scar, double maxDist) {
        int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        int yCutMin = scar.yCutMin(), yCutMax = scar.yCutMax();
        // 预计算本区块 16×16 列的清理掩码：0=不动, 1=彻底清空, 2=焦岩悬崖边界
        byte[][] mask = new byte[16][16];
        int wipeCols = 0;
        int borderCols = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                byte mode = scar.columnMode(baseX + lx + 0.5, baseZ + lz + 0.5, maxDist);
                mask[lx][lz] = mode;
                if (mode == 1) wipeCols++;
                else if (mode == 2) borderCols++;
            }
        }
        if (wipeCols == 0 && borderCols == 0) {
            return;
        }
        // 在整区块被视距「涤空」直写前留存轻量 PalettedContainer 快照，供 8:20 因果律修正完整回放复原！
        boolean chunkHasBE = !chunk.getBlockEntitiesPos().isEmpty();
        CausalJournal.ChunkSnapshot snapshot = CausalJournal.recordChunkBeforeWipe(level, chunk, mask, yCutMin, yCutMax);
        BitSet journalChanges = snapshot == null ? null : snapshot.changedBlocks();

        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState basalt = Blocks.BASALT.defaultBlockState();
        BlockState blackstone = Blocks.BLACKSTONE.defaultBlockState();
        BlockState magma = Blocks.MAGMA_BLOCK.defaultBlockState();
        RandomSource rng = RandomSource.create(scar.edgeSeed() ^ chunk.getPos().toLong());

        // 直接改写非空气 LevelChunkSection。
        LevelChunkSection[] sections = chunk.getSections();
        ThreadedLevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
        ChunkPos chunkPos = chunk.getPos();
        boolean changed = false;
        BlockPos.MutableBlockPos lightPos = new BlockPos.MutableBlockPos();
        int[] changedColumnYs = new int[256];
        BitSet removedLights = new BitSet();

        for (int sIdx = 0; sIdx < sections.length; sIdx++) {
            LevelChunkSection sec = sections[sIdx];
            if (sec == null || sec.hasOnlyAir()) continue;

            int secY = level.getSectionYFromSectionIndex(sIdx);
            int secMinY = secY << 4;
            int secMaxY = secMinY + 15;
            if (secMaxY < yCutMin || secMinY > yCutMax) continue;

            int lyStart = Math.max(0, yCutMin - secMinY);
            int lyEnd = Math.min(15, yCutMax - secMinY);
            boolean secChanged = false;
            boolean removedFluid = false;

            boolean secHasLight = sec.maybeHas(s -> s.getLightEmission() != 0 || s.hasDynamicLightEmission());
            boolean secHasPoi = sec.maybeHas(PoiTypes::hasPoi);
            boolean secHasProtected = sec.maybeHas(NirvanaTerrainSculptor::isProtectedForever);
            boolean secHasFluid = sec.maybeHas(s -> !s.getFluidState().isEmpty());
            if (wipeCols == 256 && lyStart == 0 && lyEnd == 15 && !chunkHasBE
                    && !secHasLight && !secHasPoi && !secHasProtected) {
                clearSection(level, chunk, sIdx, snapshot, changedColumnYs);
                changed = true;
                continue;
            }
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    byte mode = mask[lx][lz];
                    if (mode == 0) continue;
                    if (mode == 1) {
                        for (int ly = lyStart; ly <= lyEnd; ly++) {
                            BlockState st = sec.getBlockState(lx, ly, lz);
                            if (st.isAir() || (chunkHasBE && st.hasBlockEntity()) || (secHasProtected && isProtectedForever(st))) continue;
                            if (secHasFluid && !removedFluid) removedFluid = !st.getFluidState().isEmpty();
                            replaceHorizonBlock(level, sec, sIdx, lx, ly, lz, st, air, journalChanges,
                                    changedColumnYs, removedLights, secHasLight, secHasPoi,
                                    lightPos.set(baseX + lx, secMinY + ly, baseZ + lz));
                            secChanged = true;
                        }
                    } else {
                        // 焦岩峭壁边缘（只焦化非液体实体块，保留原水体静止不引发瀑布卡顿）
                        for (int ly = lyStart; ly <= lyEnd; ly++) {
                            BlockState st = sec.getBlockState(lx, ly, lz);
                            if (st.isAir() || (secHasFluid && !st.getFluidState().isEmpty())
                                    || (secHasProtected && isProtectedForever(st)) || (chunkHasBE && st.hasBlockEntity())) {
                                continue;
                            }
                            float roll = rng.nextFloat();
                            if (roll >= 0.48F) continue;
                            BlockState replacement = roll < 0.16F ? magma : rng.nextBoolean() ? blackstone : basalt;
                            if (st == replacement) continue;
                            replaceHorizonBlock(level, sec, sIdx, lx, ly, lz, st, replacement, journalChanges,
                                    changedColumnYs, removedLights, secHasLight, secHasPoi,
                                    lightPos.set(baseX + lx, secMinY + ly, baseZ + lz));
                            secChanged = true;
                        }
                    }
                }
            }

            if (secChanged) {
                if (removedFluid) sec.recalcBlockCounts();
                changed = true;
                if (sec.hasOnlyAir()) {
                    lightEngine.updateSectionStatus(SectionPos.of(chunkPos, secY), true);
                }
            }
        }
        CausalJournal.finishChunkWipe(snapshot);

        if (!changed) {
            return;
        }

        refreshHorizonChunk(level, chunk, changedColumnYs, removedLights);
    }

    private static void replaceHorizonBlock(ServerLevel level, LevelChunkSection section, int sectionIndex,
                                            int x, int y, int z, BlockState oldState, BlockState replacement,
                                            BitSet journalChanges, int[] changedColumnYs, BitSet removedLights,
                                            boolean secHasLight, boolean secHasPoi, BlockPos pos) {
        int column = (z << 4) | x;
        int index = (sectionIndex << 12) | (y << 8) | column;
        if (secHasLight && oldState.getLightEmission(level, pos) > 0) removedLights.set(index);
        section.setBlockState(x, y, z, replacement, false);
        if (secHasPoi && PoiTypes.hasPoi(oldState)) level.onBlockStateChange(pos, oldState, replacement);
        if (journalChanges != null) journalChanges.set(index);
        changedColumnYs[column] = (index >> 8) + 1;
    }

    /** Rebuild derived data after a direct section edit and resend the chunk to its viewers. */
    public static void refreshHorizonChunk(ServerLevel level, LevelChunk chunk, int[] changedColumnYs, BitSet removedLights) {
        ThreadedLevelLightEngine lightEngine = level.getChunkSource().getLightEngine();
        ChunkPos chunkPos = chunk.getPos();
        // In 1.21.1 priming only writes columns that contain a matching block.
        for (Heightmap.Types type : ALL_HEIGHTMAPS) {
            Arrays.fill(chunk.getOrCreateHeightmapUnprimed(type).getRawData(), 0L);
        }
        Heightmap.primeHeightmaps(chunk, ALL_HEIGHTMAPS);
        // Preserve pre-edit skylight heights for partial edits (e.g. a single hole between grid samples).
        int[] previousSky = null;
        if (level.dimensionType().hasSkyLight() && chunk.getHighestFilledSectionIndex() >= 0) {
            previousSky = new int[256];
            for (int i = 0; i < changedColumnYs.length; i++) {
                if (changedColumnYs[i] != 0) previousSky[i] = chunk.getSkyLightSources().getLowestSourceY(i & 15, i >> 4);
            }
        }
        chunk.initializeLightSources();
        chunk.setUnsaved(true);

        int minY = chunk.getMinBuildHeight();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // Queue new sources as a batch (including magma walls), never one check per new emitter.
        for (LevelChunkSection section : chunk.getSections()) {
            if (!section.hasOnlyAir() && section.maybeHas(s -> s.getLightEmission() != 0 || s.hasDynamicLightEmission())) {
                lightEngine.propagateLightSources(chunkPos);
                break;
            }
        }
        // Empty sections already have a status update. Always cover seams, plus a sparse interior grid.
        for (int column = 0; column < changedColumnYs.length; column++) {
            int relativeY = changedColumnYs[column] - 1;
            if (relativeY < 0 || removedLights.get((relativeY << 8) | column)) continue;
            int lx = column & 15, lz = column >> 4;
            boolean boundary = lx == 0 || lx == 15 || lz == 0 || lz == 15;
            if (!boundary) {
                boolean skyChanged = previousSky != null
                        && previousSky[column] != chunk.getSkyLightSources().getLowestSourceY(lx, lz);
                if (!skyChanged && ((lx | lz) & 3) != 0) continue;
            }
            lightEngine.checkBlock(pos.set(chunkPos.getMinBlockX() + lx, minY + relativeY, chunkPos.getMinBlockZ() + lz));
        }
        for (int index = removedLights.nextSetBit(0); index >= 0; index = removedLights.nextSetBit(index + 1)) {
            lightEngine.checkBlock(pos.set(chunkPos.getMinBlockX() + (index & 15), minY + (index >> 8),
                    chunkPos.getMinBlockZ() + ((index >> 4) & 15)));
        }

        // 3) 立即下发区块几何包；同时在已排队的增量 checkBlock 完成后（绝不调用创世专用 lightChunk(false)！）向追踪范围内所有玩家补发精确光照包，
        // 避免玩家站立在改动区块内时因原版 ChunkHolder.broadcastChanges 的 boundaryOnly=true 遗漏光源清除更新。
        List<ServerPlayer> watchers = level.getChunkSource().chunkMap.getPlayers(chunkPos, false);
        if (watchers.isEmpty()) {
            lightEngine.tryScheduleUpdate();
            return;
        }
        ClientboundLevelChunkWithLightPacket chunkPacket =
                new ClientboundLevelChunkWithLightPacket(chunk, lightEngine, null, null);
        for (ServerPlayer sp : watchers) {
            sp.connection.send(chunkPacket);
        }
        lightEngine.waitForPendingTasks(chunkPos.x, chunkPos.z).thenRun(() -> {
            var server = level.getServer();
            if (server == null || !server.isRunning()) return;
            server.execute(() -> {
                if (!server.isRunning()) return;
                var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(chunkPos.toLong());
                if (holder == null || holder.getChunkIfPresent(ChunkStatus.FULL) != chunk) return;
                List<ServerPlayer> nowWatchers = level.getChunkSource().chunkMap.getPlayers(chunkPos, false);
                if (!nowWatchers.isEmpty()) {
                    ClientboundLightUpdatePacket lightPacket =
                            new ClientboundLightUpdatePacket(chunkPos, lightEngine, null, null);
                    for (ServerPlayer sp : nowWatchers) {
                        if (sp.connection.isAcceptingMessages()) {
                            sp.connection.send(lightPacket);
                        }
                    }
                }
            });
        });
        lightEngine.tryScheduleUpdate();
    }

    /** 超级大蓄永不破坏的特殊系统/传送门方块（基岩本身会被涤空蒸发，确保超平坦与主世界一眼望去彻底无物！）。 */
    private static boolean isProtectedForever(BlockState state) {
        return state.is(Blocks.BARRIER)
                || state.is(Blocks.NETHER_PORTAL)
                || state.is(Blocks.END_PORTAL_FRAME)
                || state.is(Blocks.END_PORTAL)
                || state.is(Blocks.END_GATEWAY)
                || state.is(Blocks.COMMAND_BLOCK)
                || state.is(Blocks.CHAIN_COMMAND_BLOCK)
                || state.is(Blocks.REPEATING_COMMAND_BLOCK)
                || state.is(Blocks.STRUCTURE_BLOCK)
                || state.is(Blocks.JIGSAW);
    }

    public static void scorchDomainGround(ServerLevel level, Vec3 center) {
        if (queueFull()) return;
        ACTIVE_JOBS.addLast(new PendingCarve(null, new CarveJob() {
            int inner = 3;
            public boolean step() {
                int outer = Math.min(DOMAIN_SCORCH_RADIUS + 1, inner + 2);
                scorchDomainRing(level, center, inner, outer);
                inner = outer;
                return inner > DOMAIN_SCORCH_RADIUS;
            }
        }));
    }

    static void scorchDomainRing(ServerLevel level, Vec3 center, int inner, int outer) {
        BlockPos base = BlockPos.containing(center.x, center.y - 0.5, center.z);
        var pos = new BlockPos.MutableBlockPos();
        var above = new BlockPos.MutableBlockPos();
        for (int dx = -outer; dx <= outer; dx++) {
            for (int dz = -outer; dz <= outer; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 < inner * inner || d2 >= outer * outer || d2 > DOMAIN_SCORCH_RADIUS * DOMAIN_SCORCH_RADIUS) continue;
                int x = base.getX() + dx, z = base.getZ() + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                for (int dy = 3; dy >= -4; dy--) {
                    pos.set(x, base.getY() + dy, z);
                    BlockState state = level.getBlockState(pos);
                    if (isCarvable(level, pos, state) && isSolidBlock(level, pos, state)
                            && level.getBlockState(above.set(x, pos.getY() + 1, z)).isAir()) {
                        scorchSingleBlock(level, pos, above, state, level.random, 0.85F, 0.32F, 0.08F);
                        break;
                    }
                }
            }
        }
    }

    private static void scorchSingleBlock(ServerLevel level, BlockPos.MutableBlockPos pos,
                                          BlockPos.MutableBlockPos abovePos, BlockState oldState, RandomSource rng,
                                          float charChance, float magmaChance, float fireChance) {
        float roll = rng.nextFloat();
        if (roll < magmaChance) {
            CausalJournal.recordBlockBeforeChange(level, pos, oldState);
            level.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), FAST_AIR_FLAGS);
        } else if (roll < charChance) {
            CausalJournal.recordBlockBeforeChange(level, pos, oldState);
            level.setBlock(pos, (rng.nextBoolean() ? Blocks.BLACKSTONE : Blocks.BASALT).defaultBlockState(), FAST_AIR_FLAGS);
        }
        if (rng.nextFloat() < fireChance) {
            abovePos.set(pos.getX(), pos.getY() + 1, pos.getZ());
            if (level.getBlockState(abovePos).isAir()) {
                CausalJournal.recordBlockBeforeChange(level, abovePos, Blocks.AIR.defaultBlockState());
                level.setBlock(abovePos, Blocks.FIRE.defaultBlockState(), FAST_AIR_FLAGS);
            }
        }
    }

    private static boolean isSolidBlock(ServerLevel level, BlockPos pos, BlockState state) {
        return !state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isCarvable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.is(Blocks.BEDROCK) || state.hasBlockEntity() || isProtectedForever(state)) return false;
        if (state.getDestroySpeed(level, pos) < 0.0F) return false;
        return !state.is(Blocks.OBSIDIAN) && !state.is(Blocks.CRYING_OBSIDIAN);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDebrisJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var entity = event.getEntity();
        if (!event.loadedFromDisk() && carvingChunk != null && carvingChunk.getLevel() == level
                && carvingChunk.getPos().equals(entity.chunkPosition())
                && (entity instanceof ItemEntity || entity instanceof FallingBlockEntity)) {
            event.setCanceled(true);
            return;
        }
        if (entity instanceof FallingBlockEntity debris
                && debris.getPersistentData().getBoolean(VISUAL_DEBRIS)) {
            makeVisualDebris(debris);
        }
    }

    private static void makeVisualDebris(FallingBlockEntity debris) {
        debris.disableDrop();
        debris.dropItem = false;
    }
}
