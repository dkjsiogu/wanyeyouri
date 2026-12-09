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
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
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
import java.util.Iterator;
import java.util.List;

/**
 * 「万业有日涅槃无枝」v3.3 高性能跨区块地形雕刻与视距级「涤空」引擎。
 *
 * <ul>
 *   <li><b>左键「斩」</b>：72 格（4.5 区块）× 宽 11~22 格 × 厚 7~10 格，爆山级斜切焦岩剑峡；</li>
 *   <li><b>右键轻点「蜃楼」</b>：40 格（2.5 区块）× 半径 3.4~5.0 格穿山焦道；</li>
 *   <li><b>右键普通蓄力「日炎」</b>：112 格（7 区块）× 半径 6.4~13.5 格（宽达 27 格）烈焰巨峡；</li>
 *   <li><b>右键超级大蓄「涤空」</b>：直写 {@link LevelChunkSection} + 单包 {@link ClientboundLevelChunkWithLightPacket} 同步 +
 *       按视距纵深（最远 304 格 / 19 区块）× 112° 全屏视场扇面（底穿基岩至虚空、顶清至世界最高处），
 *       同一服务器每 tick 最多处理 14 个涤空区块。</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class NirvanaTerrainSculptor {
    private static final int FAST_AIR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final EnumSet<Heightmap.Types> ALL_HEIGHTMAPS = EnumSet.allOf(Heightmap.Types.class);
    private static final int MAX_ACTIVE_JOBS = 18;
    private static final int HORIZON_CHUNKS_PER_TICK = 14;
    private static final String VISUAL_DEBRIS = "wanyeyouri_visual_debris";
    static final double VERTICAL_HORIZON_RADIUS = 56.0;

    private interface CarveJob {
        boolean step();
    }

    private static final List<CarveJob> ACTIVE_JOBS = new ArrayList<>();
    private static final Deque<CarveJob> HORIZON_JOBS = new ArrayDeque<>();

    private NirvanaTerrainSculptor() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        Iterator<CarveJob> it = ACTIVE_JOBS.iterator();
        while (it.hasNext()) {
            if (it.next().step()) {
                it.remove();
            }
        }
        stepHorizonJobs(HORIZON_CHUNKS_PER_TICK);
    }

    private static void stepHorizonJobs(int budget) {
        for (int i = 0; i < budget && !HORIZON_JOBS.isEmpty(); i++) {
            CarveJob job = HORIZON_JOBS.removeFirst();
            if (!job.step()) HORIZON_JOBS.addLast(job);
        }
    }

    private static boolean queueFull() {
        return ACTIVE_JOBS.size() + HORIZON_JOBS.size() >= MAX_ACTIVE_JOBS;
    }

    /** 退出世界/关服时清空队列，防止残留跨世界引用。 */
    public static void clearAll() {
        ACTIVE_JOBS.clear();
        HORIZON_JOBS.clear();
    }

    /** 供审图或测试立即推进完当前所有地形雕刻队列。 */
    public static void flushAllNow() {
        while (!ACTIVE_JOBS.isEmpty()) {
            ACTIVE_JOBS.removeIf(CarveJob::step);
        }
        while (!HORIZON_JOBS.isEmpty()) {
            stepHorizonJobs(HORIZON_CHUNKS_PER_TICK);
        }
    }

    /**
     * 统一受因果账本托管的方块替换：仅当该位置的方块实体完整 NBT 已被 {@link CausalJournal}
     * 首次可靠托管时才静默清空容器防止复原刷物；未记录、达到上限或此前已记录其他方块时不清空容器，
     * 交由原版破坏流程正常掉落物品，杜绝吞物与刷物。
     */
    public static void replaceBlockWithEscrow(ServerLevel level, BlockPos pos, BlockState oldState,
                                              BlockState replacement, int flags) {
        boolean escrowed = CausalJournal.recordBlockBeforeChange(level, pos, oldState);
        if (oldState.hasBlockEntity() && escrowed) {
            Clearable.tryClear(level.getBlockEntity(pos));
        }
        level.setBlock(pos, replacement, flags);
    }

    public static void clearBlockWithEscrow(ServerLevel level, BlockPos pos, BlockState oldState, int flags) {
        replaceBlockWithEscrow(level, pos, oldState, Blocks.AIR.defaultBlockState(), flags);
    }

    /** 左键「三连斩」：默认雕刻常规方块；三界同观时传入 {@code destroyAll=true} 粉碎包括黑曜石与液体在内的一切方块！ */
    public static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tiltDeg) {
        carveSlashTrench(level, origin, look, tiltDeg, false);
    }

    public static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tiltDeg, boolean destroyAll) {
        if (queueFull()) return;
        Vec3 fwd = look.normalize();
        Vec3 worldUp = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right0 = worldUp.cross(fwd).normalize();
        Vec3 up0 = fwd.cross(right0).normalize();
        float tiltRad = (float) Math.toRadians(tiltDeg);
        Vec3 planeX = right0.scale(Mth.cos(tiltRad)).add(up0.scale(Mth.sin(tiltRad)));
        Vec3 planeN = up0.scale(Mth.cos(tiltRad)).subtract(right0.scale(Mth.sin(tiltRad)));

        final int totalSlices = 6;
        final double startDist = 2.2;
        final double totalDist = 72.0;
        ACTIVE_JOBS.add(new CarveJob() {
            int slice = 0;

            @Override
            public boolean step() {
                double d0 = Mth.lerp(slice / (double) totalSlices, startDist, totalDist);
                double d1 = Mth.lerp((slice + 1) / (double) totalSlices, startDist, totalDist);
                carveSlashSlice(level, origin, fwd, planeX, planeN, startDist, totalDist, d0, d1, destroyAll);
                slice++;
                return slice >= totalSlices;
            }
        });
    }

    private static void carveSlashSlice(ServerLevel level, Vec3 origin, Vec3 fwd, Vec3 planeX, Vec3 planeN,
                                        double startDist, double totalDist, double d0, double d1, boolean destroyAll) {
        RandomSource rng = level.random;
        double fracEnd = Mth.clamp((d1 - startDist) / Math.max(1.0, totalDist - startDist), 0.0, 1.0);
        double latMax = Mth.lerp(Math.sqrt(fracEnd), 5.5, 11.4) + 1.5;
        double normMax = Mth.lerp(Math.sqrt(fracEnd), 3.6, 5.2) + 1.5;

        double rx = latMax * Math.abs(planeX.x) + normMax * Math.abs(planeN.x) + 1.0;
        double ry = latMax * Math.abs(planeX.y) + normMax * Math.abs(planeN.y) + 1.0;
        double rz = latMax * Math.abs(planeX.z) + normMax * Math.abs(planeN.z) + 1.0;

        Vec3 c0 = origin.add(fwd.scale(d0));
        Vec3 c1 = origin.add(fwd.scale(d1));
        int minX = Mth.floor(Math.min(c0.x, c1.x) - rx);
        int maxX = Mth.ceil(Math.max(c0.x, c1.x) + rx);
        int minY = Math.max(level.getMinBuildHeight() + 2, Mth.floor(Math.min(c0.y, c1.y) - ry));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.ceil(Math.max(c0.y, c1.y) + ry));
        int minZ = Mth.floor(Math.min(c0.z, c1.z) - rz);
        int maxZ = Mth.ceil(Math.max(c0.z, c1.z) + rz);

        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        int debris = 0;

        for (int x = minX; x <= maxX; x++) {
            double vx0 = (x + 0.5) - origin.x;
            for (int z = minZ; z <= maxZ; z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                double vz0 = (z + 0.5) - origin.z;
                for (int y = minY; y <= maxY; y++) {
                    double vy0 = (y + 0.5) - origin.y;
                    double along = vx0 * fwd.x + vy0 * fwd.y + vz0 * fwd.z;
                    if (along < d0 || along >= d1) continue;

                    double frac = Mth.clamp((along - startDist) / Math.max(1.0, totalDist - startDist), 0.0, 1.0);
                    double latHalf = Mth.lerp(Math.sqrt(frac), 5.4, 11.2);
                    double normHalf = Mth.lerp(Math.sqrt(frac), 3.6, 5.2);

                    double lat = vx0 * planeX.x + vy0 * planeX.y + vz0 * planeX.z;
                    double norm = vx0 * planeN.x + vy0 * planeN.y + vz0 * planeN.z;
                    double aLat = lat / latHalf;
                    double aNorm = norm / normHalf;
                    double ell = aLat * aLat + aNorm * aNorm;
                    if (ell > 1.32) continue;

                    mPos.set(x, y, z);
                    BlockState state = level.getBlockState(mPos);
                    if (!isCarvable(level, mPos, state, destroyAll)) continue;

                    if (ell <= 1.0) {
                        if (debris < 5 && !state.hasBlockEntity() && rng.nextFloat() < 0.004F && isSolidBlock(level, mPos, state)) {
                            CausalJournal.recordBlockBeforeChange(level, mPos, state);
                            launchDebris(level, mPos.immutable(), state, fwd.scale(0.45).add(planeN.scale(0.35)).add(0, 0.48, 0));
                            debris++;
                        } else {
                            clearBlockWithEscrow(level, mPos, state, FAST_AIR_FLAGS);
                        }
                    } else if (!state.hasBlockEntity() && isSolidBlock(level, mPos, state)) {
                        scorchSingleBlock(level, mPos, abovePos, state, rng, 0.44F, 0.18F, 0.12F);
                    }
                }
            }
        }
    }

    public static void carveMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 impactPos, Vec3 dir) {
        carveMiragePierce(level, riftPos, impactPos, dir, false);
    }

    public static void carveMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 impactPos, Vec3 dir, boolean destroyAll) {
        Vec3 fwd = dir.normalize();
        double totalLen = Math.min(48.0, riftPos.distanceTo(impactPos) + 34.0);
        scheduleTunnel(level, riftPos, fwd, totalLen, 5, 3.4, 5.0, 0.92, 1.08, 6, 0.50F, 0.20F, 0.14F, destroyAll);
    }

    public static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power) {
        carveSolarCanyon(level, start, end, power, false);
    }

    public static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power, boolean destroyAll) {
        Vec3 delta = end.subtract(start);
        double totalLen = Math.min(116.0, delta.length());
        if (totalLen < 2.0) return;
        Vec3 fwd = delta.normalize();
        double scale = 0.85 + 0.22 * power;
        scheduleTunnel(level, start, fwd, totalLen, 10, 6.2 * scale, 13.2 * scale, 0.80, 1.12, 8, 0.54F, 0.24F, 0.14F, destroyAll);
    }

    // =========================================================================
    // 超级大蓄「涤空」：视距级全视野直写区块清屏（面向方向一眼望去彻底无物！）
    // =========================================================================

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

    /**
     * 超级大蓄「涤空」：自动匹配服务器当前渲染视距（最远 304 格 / 19 区块），
     * 沿面向方向展开 112° 宽屏全视场扇面（覆盖 16:9 屏幕左右尽头），
     * 自脚前 6.5 格起直穿基岩至世界顶棚彻底蒸发一切地形与水体；
     * 采用 {@link LevelChunkSection} 区块直写 + 单包 {@link ClientboundLevelChunkWithLightPacket} 同步，
     * 所有涤空任务轮流使用每 tick 的区块额度。
     */
    public static double carveHorizonAnnihilation(ServerLevel level, Vec3 playerFeet, Vec3 lookDir) {
        Vec3 look = lookDir.normalize();
        int viewChunks = level.getServer() != null
                ? Math.max(12, level.getServer().getPlayerList().getViewDistance() + 3)
                : 15;
        final double maxDist = Mth.clamp(viewChunks * 16.0, 224.0, 304.0);
        if (queueFull()) return maxDist;
        final double startDist = 6.5;
        final boolean verticalMode = Math.abs(look.y) >= 0.78;

        // 水平扇面基准向量（±56° => tan = 1.48，覆盖 16:9 显示器左右全视野！）
        final double fx, fz, rx, rz;
        if (verticalMode) {
            fx = 0.0;
            fz = 1.0;
            rx = -1.0;
            rz = 0.0;
        } else {
            double hLen = Math.hypot(look.x, look.z);
            fx = look.x / Math.max(1e-5, hLen);
            fz = look.z / Math.max(1e-5, hLen);
            rx = -fz;
            rz = fx;
        }

        final double ox = playerFeet.x;
        final double oz = playerFeet.z;
        final int yCutMin = horizonMinY(level, playerFeet, look);
        final int yCutMax = horizonMaxY(level, playerFeet, look);
        if (yCutMin > yCutMax) return maxDist;
        final double fanSlope = 1.68;
        final double baseHalfW = 36.0;
        final double vertRadius = VERTICAL_HORIZON_RADIUS;

        // 收集所有位于扇面内的已加载区块（跳过未加载区块，绝不触发同步区块生成卡顿！）
        int searchRadChunks = verticalMode
                ? Mth.ceil((vertRadius + 4.0) / 16.0)
                : Mth.ceil((maxDist * Math.hypot(1.0, fanSlope) + baseHalfW + 16.0) / 16.0);
        // 视距外无需扫过头，按实际 maxDist + 2 区块做外包圆裁剪
        int boundChunks = Math.min(searchRadChunks, Mth.ceil(maxDist / 16.0) + 2);
        int pCx = Mth.floor(ox) >> 4;
        int pCz = Mth.floor(oz) >> 4;

        List<ChunkTarget> targets = new ArrayList<>(256);
        for (int cx = pCx - boundChunks; cx <= pCx + boundChunks; cx++) {
            for (int cz = pCz - boundChunks; cz <= pCz + boundChunks; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                double midX = cx * 16.0 + 8.0 - ox;
                double midZ = cz * 16.0 + 8.0 - oz;
                if (verticalMode) {
                    double d = Math.hypot(midX, midZ);
                    if (d <= vertRadius + 14.0) {
                        targets.add(new ChunkTarget(cx, cz, d));
                    }
                } else {
                    double along = midX * fx + midZ * fz;
                    double lat = Math.abs(midX * rx + midZ * rz);
                    // 宽松 14 格包络确保斜交边界区块一个不漏
                    if (along >= startDist - 14.0 && along <= maxDist + 14.0) {
                        double maxLat = baseHalfW + Math.max(0.0, along + 12.0) * fanSlope + 14.0;
                        if (lat <= maxLat) {
                            targets.add(new ChunkTarget(cx, cz, Math.max(0.0, along)));
                        }
                    }
                }
            }
        }
        // 按由近及远排序：让毁灭波浪肉眼可见地从脚前奔涌冲向天际尽头！
        targets.sort(Comparator.comparingDouble(ChunkTarget::sortDist));

        if (targets.isEmpty()) return maxDist;
        HORIZON_JOBS.addLast(new CarveJob() {
            int cursor = 0;

            @Override
            public boolean step() {
                ChunkTarget t = targets.get(cursor++);
                if (level.hasChunk(t.cx(), t.cz())) {
                    wipeChunkForHorizon(level, t.cx(), t.cz(), ox, oz, fx, fz, rx, rz,
                            startDist, maxDist, baseHalfW, fanSlope, verticalMode, vertRadius, yCutMin, yCutMax);
                }
                return cursor >= targets.size();
            }
        });
        return maxDist;
    }

    private static void wipeChunkForHorizon(ServerLevel level, int cx, int cz,
                                            double ox, double oz, double fx, double fz, double rx, double rz,
                                            double startDist, double maxDist, double baseHalfW, double fanSlope,
                                            boolean verticalMode, double vertRadius, int yCutMin, int yCutMax) {
        LevelChunk chunk = level.getChunk(cx, cz);
        int baseX = cx << 4;
        int baseZ = cz << 4;

        // 预计算本区块 16×16 列的清理掩码：0=不动, 1=彻底清空, 2=焦岩悬崖边界
        byte[][] mask = new byte[16][16];
        int wipeCols = 0;
        int borderCols = 0;
        for (int lx = 0; lx < 16; lx++) {
            double vx = (baseX + lx + 0.5) - ox;
            for (int lz = 0; lz < 16; lz++) {
                double vz = (baseZ + lz + 0.5) - oz;
                byte mode = 0;
                if (verticalMode) {
                    double d = Math.hypot(vx, vz);
                    if (d <= vertRadius) mode = 1;
                    else if (d <= vertRadius + 2.2) mode = 2;
                } else {
                    double along = vx * fx + vz * fz;
                    double lat = Math.abs(vx * rx + vz * rz);
                    if (along >= startDist && along <= maxDist) {
                        double hw = baseHalfW + (along - startDist) * fanSlope;
                        if (lat <= hw) {
                            mode = 1;
                        } else if (lat <= hw + 2.2) {
                            mode = 2;
                        }
                    } else if (along >= startDist - 2.2 && along < startDist) {
                        // 脚前 6.5 格近端悬崖边：灼烧成焦黑玄武岩与熔脉峭壁！
                        if (lat <= baseHalfW + 2.2) {
                            mode = 2;
                        }
                    }
                }
                mask[lx][lz] = mode;
                if (mode == 1) wipeCols++;
                else if (mode == 2) borderCols++;
            }
        }
        if (wipeCols == 0 && borderCols == 0) {
            return;
        }
        // 在整区块被视距「涤空」直写前留存轻量 PalettedContainer 快照，供 8:20 因果律修正完整回放复原！
        CausalJournal.ChunkSnapshot snapshot = CausalJournal.recordChunkBeforeWipe(level, chunk, mask, yCutMin, yCutMax);
        BitSet journalChanges = snapshot == null ? null : snapshot.changedBlocks();

        boolean fullWipe = (wipeCols == 256) && (yCutMin <= level.getMinBuildHeight()) && (yCutMax >= level.getMaxBuildHeight() - 1);
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState basalt = Blocks.BASALT.defaultBlockState();
        BlockState blackstone = Blocks.BLACKSTONE.defaultBlockState();
        BlockState magma = Blocks.MAGMA_BLOCK.defaultBlockState();
        RandomSource rng = level.random;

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

            if (fullWipe) {
                for (int ly = 0; ly < 16; ly++) {
                    for (int lz = 0; lz < 16; lz++) {
                        for (int lx = 0; lx < 16; lx++) {
                            BlockState st = sec.getBlockState(lx, ly, lz);
                            if (st.isAir() || isProtectedForever(st)) continue;
                            replaceHorizonBlock(level, chunk, sec, sIdx, lx, ly, lz, st, air, snapshot, journalChanges,
                                    changedColumnYs, removedLights, lightPos.set(baseX + lx, secMinY + ly, baseZ + lz));
                            secChanged = true;
                        }
                    }
                }
            } else {
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        byte mode = mask[lx][lz];
                        if (mode == 0) continue;
                        if (mode == 1) {
                            for (int ly = lyStart; ly <= lyEnd; ly++) {
                                BlockState st = sec.getBlockState(lx, ly, lz);
                                if (st.isAir() || isProtectedForever(st)) continue;
                                replaceHorizonBlock(level, chunk, sec, sIdx, lx, ly, lz, st, air, snapshot, journalChanges,
                                        changedColumnYs, removedLights, lightPos.set(baseX + lx, secMinY + ly, baseZ + lz));
                                secChanged = true;
                            }
                        } else {
                            // 焦岩峭壁边缘（只焦化非液体实体块，保留原水体静止不引发瀑布卡顿）
                            for (int ly = lyStart; ly <= lyEnd; ly++) {
                                BlockState st = sec.getBlockState(lx, ly, lz);
                                if (st.isAir() || !st.getFluidState().isEmpty() || isProtectedForever(st) || st.hasBlockEntity()) {
                                    continue;
                                }
                                float roll = rng.nextFloat();
                                if (roll >= 0.48F) continue;
                                BlockState replacement = roll < 0.16F ? magma : rng.nextBoolean() ? blackstone : basalt;
                                if (st == replacement) continue;
                                replaceHorizonBlock(level, chunk, sec, sIdx, lx, ly, lz, st, replacement, snapshot, journalChanges,
                                        changedColumnYs, removedLights, lightPos.set(baseX + lx, secMinY + ly, baseZ + lz));
                                secChanged = true;
                            }
                        }
                    }
                }
            }

            if (secChanged) {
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

    private static void replaceHorizonBlock(ServerLevel level, LevelChunk chunk, LevelChunkSection section, int sectionIndex,
                                            int x, int y, int z, BlockState oldState, BlockState replacement,
                                            CausalJournal.ChunkSnapshot snapshot, BitSet journalChanges,
                                            int[] changedColumnYs, BitSet removedLights, BlockPos pos) {
        int column = (z << 4) | x;
        int index = (sectionIndex << 12) | (y << 8) | column;
        int oldLight = oldState.getLightEmission(level, pos);
        if (oldState.hasBlockEntity()) {
            // Promote pending BE data; only discard container items silently if this exact BE NBT is escrowed in the snapshot.
            BlockEntity be = chunk.getBlockEntity(pos);
            boolean escrowed = snapshot != null && snapshot.blockEntities().containsKey(pos)
                    && !CausalJournal.isChunkCellRecorded(snapshot.key(), index);
            if (!escrowed && be instanceof Container container) {
                Containers.dropContents(level, pos, container);
            }
            chunk.removeBlockEntity(pos);
        }
        section.setBlockState(x, y, z, replacement, false);
        if (journalChanges != null) journalChanges.set(index);
        changedColumnYs[column] = (index >> 8) + 1;
        if (oldLight > 0) removedLights.set(index);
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
        chunk.initializeLightSources();
        chunk.setUnsaved(true);

        int minY = chunk.getMinBuildHeight();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // Recheck the skylight source for each edited column and propagate decreases from removed emitters.
        for (int column = 0; column < changedColumnYs.length; column++) {
            int relativeY = changedColumnYs[column] - 1;
            if (relativeY < 0 || removedLights.get((relativeY << 8) | column)) continue;
            lightEngine.checkBlock(pos.set(chunkPos.getMinBlockX() + (column & 15), minY + relativeY,
                    chunkPos.getMinBlockZ() + (column >> 4)));
        }
        for (int index = removedLights.nextSetBit(0); index >= 0; index = removedLights.nextSetBit(index + 1)) {
            lightEngine.checkBlock(pos.set(chunkPos.getMinBlockX() + (index & 15), minY + (index >> 8),
                    chunkPos.getMinBlockZ() + ((index >> 4) & 15)));
        }

        List<ServerPlayer> watchers = level.getChunkSource().chunkMap.getPlayers(chunkPos, false);
        if (!watchers.isEmpty()) {
            ClientboundLevelChunkWithLightPacket chunkPacket =
                    new ClientboundLevelChunkWithLightPacket(chunk, lightEngine, null, null);
            for (ServerPlayer sp : watchers) {
                sp.connection.send(chunkPacket);
            }
        }

        // 4) 异步重算精确天光，完成后补发单次光照更新包消除悬崖边缘暗影
        lightEngine.lightChunk(chunk, false).thenRun(() -> {
            var server = level.getServer();
            if (server == null || !server.isRunning()) return;
            server.execute(() -> {
                if (level.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z) != chunk) return;
                List<ServerPlayer> nowWatchers = level.getChunkSource().chunkMap.getPlayers(chunkPos, false);
                if (!nowWatchers.isEmpty()) {
                    ClientboundLightUpdatePacket lightPacket =
                            new ClientboundLightUpdatePacket(chunkPos, lightEngine, null, null);
                    for (ServerPlayer sp : nowWatchers) {
                        sp.connection.send(lightPacket);
                    }
                }
            });
        });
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

    private static void scheduleTunnel(ServerLevel level, Vec3 origin, Vec3 fwd, double totalLen, int totalSlices,
                                       double rStart, double rEnd, double yScaleUp, double yScaleDown,
                                       int maxDebrisPerSlice, float charChance, float magmaChance, float fireChance,
                                       boolean destroyAll) {
        if (queueFull()) return;
        ACTIVE_JOBS.add(new CarveJob() {
            int slice = 0;

            @Override
            public boolean step() {
                double d0 = totalLen * (slice / (double) totalSlices);
                double d1 = totalLen * ((slice + 1) / (double) totalSlices);
                carveTunnelSliceFast(level, origin, fwd, totalLen, d0, d1,
                        rStart, rEnd, yScaleUp, yScaleDown, maxDebrisPerSlice, charChance, magmaChance, fireChance, destroyAll);
                slice++;
                return slice >= totalSlices;
            }
        });
    }

    private static void carveTunnelSliceFast(ServerLevel level, Vec3 origin, Vec3 fwd, double totalLen,
                                             double d0, double d1, double rStart, double rEnd,
                                             double yScaleUp, double yScaleDown, int maxDebris,
                                             float charChance, float magmaChance, float fireChance,
                                             boolean destroyAll) {
        RandomSource rng = level.random;
        double fracEnd = Mth.clamp(d1 / Math.max(1.0, totalLen), 0.0, 1.0);
        double rMax = Mth.lerp(Math.sqrt(fracEnd), rStart, rEnd) + 1.5;
        double rUp = rMax / yScaleUp;
        double rDn = rMax / yScaleDown;

        Vec3 c0 = origin.add(fwd.scale(d0));
        Vec3 c1 = origin.add(fwd.scale(d1));
        int minX = Mth.floor(Math.min(c0.x, c1.x) - rMax);
        int maxX = Mth.ceil(Math.max(c0.x, c1.x) + rMax);
        int minY = Math.max(level.getMinBuildHeight() + 2, Mth.floor(Math.min(c0.y, c1.y) - rDn));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.ceil(Math.max(c0.y, c1.y) + rUp));
        int minZ = Mth.floor(Math.min(c0.z, c1.z) - rMax);
        int maxZ = Mth.ceil(Math.max(c0.z, c1.z) + rMax);

        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        int debris = 0;

        for (int x = minX; x <= maxX; x++) {
            double vx = (x + 0.5) - origin.x;
            for (int z = minZ; z <= maxZ; z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                double vz = (z + 0.5) - origin.z;
                for (int y = minY; y <= maxY; y++) {
                    double vy = (y + 0.5) - origin.y;
                    double along = vx * fwd.x + vy * fwd.y + vz * fwd.z;
                    if (along < d0 || along >= d1) continue;

                    double frac = Mth.clamp(along / Math.max(1.0, totalLen), 0.0, 1.0);
                    double radius = Mth.lerp(Math.sqrt(frac), rStart, rEnd);
                    double dx = vx - fwd.x * along;
                    double dy = vy - fwd.y * along;
                    double dz = vz - fwd.z * along;
                    double ys = dy >= 0.0 ? yScaleUp : yScaleDown;
                    double d2 = dx * dx + (dy * ys) * (dy * ys) + dz * dz;

                    double rOut = radius + 1.35;
                    if (d2 > rOut * rOut) continue;

                    mPos.set(x, y, z);
                    BlockState state = level.getBlockState(mPos);
                    if (!isCarvable(level, mPos, state, destroyAll)) continue;

                    if (d2 <= radius * radius) {
                        if (debris < maxDebris && !state.hasBlockEntity() && rng.nextFloat() < 0.0022F && isSolidBlock(level, mPos, state)) {
                            CausalJournal.recordBlockBeforeChange(level, mPos, state);
                            Vec3 out = new Vec3(dx, Math.max(0.25, dy), dz);
                            if (out.lengthSqr() < 1e-3) out = new Vec3(0, 1, 0);
                            out = out.normalize().scale(0.65 + rng.nextDouble() * 0.45).add(fwd.scale(0.42)).add(0, 0.58, 0);
                            launchDebris(level, mPos.immutable(), state, out);
                            debris++;
                        } else {
                            clearBlockWithEscrow(level, mPos, state, FAST_AIR_FLAGS);
                        }
                    } else if (!state.hasBlockEntity() && isSolidBlock(level, mPos, state)) {
                        scorchSingleBlock(level, mPos, abovePos, state, rng, charChance, magmaChance, fireChance);
                    }
                }
            }
        }
    }

    /** 潜行+右键「此【日】」领域显化：脚下焦化 10 格玄武岩与熔脉地面。 */
    public static void scorchDomainGround(ServerLevel level, Vec3 center) {
        BlockPos base = BlockPos.containing(center.x, center.y - 0.5, center.z);
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        RandomSource rng = level.random;
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                double d = Math.hypot(dx, dz);
                if (d < 2.2 || d > 10.0) continue;
                int x = base.getX() + dx;
                int z = base.getZ() + dz;
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    mPos.set(x, base.getY() + dy, z);
                    BlockState st = level.getBlockState(mPos);
                    if (isCarvable(level, mPos, st) && isSolidBlock(level, mPos, st)
                            && level.getBlockState(abovePos.set(x, mPos.getY() + 1, z)).isAir()) {
                        scorchSingleBlock(level, mPos, abovePos, st, rng, 0.34F, 0.13F, 0.06F);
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
        return isCarvable(level, pos, state, false);
    }

    private static boolean isCarvable(ServerLevel level, BlockPos pos, BlockState state, boolean destroyAll) {
        if (state.isAir() || state.is(Blocks.BEDROCK) || isProtectedForever(state)) return false;
        if (destroyAll) {
            // 三界同观破坏一切模式：黑曜石、哭泣黑曜石、熔岩、水体、一切地形全部粉碎，仅留世界最底基岩与传送门！
            return pos.getY() > level.getMinBuildHeight() + 1;
        }
        if (state.getDestroySpeed(level, pos) < 0.0F) return false;
        if (state.hasBlockEntity()) return false;
        return !state.is(Blocks.OBSIDIAN) && !state.is(Blocks.CRYING_OBSIDIAN);
    }

    private static void launchDebris(ServerLevel level, BlockPos pos, BlockState state, Vec3 vel) {
        try {
            BlockState debrisState = state.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState()
                    : (state.is(Blocks.STONE) ? Blocks.COBBLESTONE.defaultBlockState() : state);
            FallingBlockEntity fbe = FallingBlockEntity.fall(level, pos, debrisState);
            fbe.getPersistentData().putBoolean(VISUAL_DEBRIS, true);
            makeVisualDebris(fbe);
            fbe.setDeltaMovement(vel);
            fbe.hurtMarked = true;
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent
    public static void onDebrisJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof FallingBlockEntity debris
                && debris.getPersistentData().getBoolean(VISUAL_DEBRIS)) {
            makeVisualDebris(debris);
        }
    }

    private static void makeVisualDebris(FallingBlockEntity debris) {
        debris.disableDrop();
        debris.dropItem = false;
    }
}
