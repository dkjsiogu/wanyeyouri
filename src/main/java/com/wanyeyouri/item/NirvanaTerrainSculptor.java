package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 「万业有日涅槃无枝」v3.2 零重叠高性能跨区块地形雕刻引擎。
 *
 * <p>采用严格非重叠纵向分片 {@code [d0, d1)} + {@link BlockPos.MutableBlockPos} 零分配扫描 +
 * {@code UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE} 无级联更新，即便单次清空十几万方块依然 60 FPS 丝滑不卡服：</p>
 * <ul>
 *   <li><b>左键「三连斩」</b>：72 格（4.5 区块）× 宽 11~22 格 × 厚 7~10 格，达到原先右键蓄力爆山级威能；</li>
 *   <li><b>右键轻点「万业蜃楼」</b>：40 格（2.5 区块）× 半径 3.4~5.0 格穿山焦道；</li>
 *   <li><b>右键普通蓄力「日炎」</b>：加长加粗至 112 格（7 区块）× 半径 6.4~13.5 格（宽达 27 格！）；</li>
 *   <li><b>右键超级大蓄「涤空」</b>：148 格（9.25 区块）× 宽达 48 格（顶高延伸至 +41 格清空山巅无浮空残顶），直接将前方山峦彻底打空！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class NirvanaTerrainSculptor {
    private static final int FAST_AIR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private interface CarveJob {
        boolean step();
    }

    private static final List<CarveJob> ACTIVE_JOBS = new ArrayList<>();

    private NirvanaTerrainSculptor() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE_JOBS.isEmpty()) return;
        Iterator<CarveJob> it = ACTIVE_JOBS.iterator();
        while (it.hasNext()) {
            if (it.next().step()) {
                it.remove();
            }
        }
    }

    /** 退出世界/关服时清空队列，防止残留跨世界引用。 */
    public static void clearAll() {
        ACTIVE_JOBS.clear();
    }

    /** 供审图或测试立即推进完当前所有地形雕刻队列。 */
    public static void flushAllNow() {
        while (!ACTIVE_JOBS.isEmpty()) {
            ACTIVE_JOBS.removeIf(CarveJob::step);
        }
    }

    /**
     * 左键「三连斩」：72 格（4.5 区块）爆山级斜切焦岩剑峡（宽 11→22 格，厚 7→10 格，分 6 tick 波浪推进）。
     */
    public static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tiltDeg) {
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
                carveSlashSlice(level, origin, fwd, planeX, planeN, startDist, totalDist, d0, d1);
                slice++;
                return slice >= totalSlices;
            }
        });
    }

    private static void carveSlashSlice(ServerLevel level, Vec3 origin, Vec3 fwd, Vec3 planeX, Vec3 planeN,
                                        double startDist, double totalDist, double d0, double d1) {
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
                    if (!isCarvable(level, mPos, state)) continue;

                    if (ell <= 1.0) {
                        if (debris < 5 && rng.nextFloat() < 0.004F && isSolidBlock(level, mPos, state)) {
                            launchDebris(level, mPos.immutable(), state, fwd.scale(0.45).add(planeN.scale(0.35)).add(0, 0.48, 0));
                            debris++;
                        } else {
                            level.setBlock(mPos, Blocks.AIR.defaultBlockState(), FAST_AIR_FLAGS);
                        }
                    } else if (isSolidBlock(level, mPos, state)) {
                        scorchSingleBlock(level, mPos, abovePos, rng, 0.44F, 0.18F, 0.12F);
                    }
                }
            }
        }
    }

    /**
     * 「万业蜃楼」：极速火锋贯穿目标后继续爆穿后方 40 格（2.5 区块）山体（半径 3.4 → 5.0 格）。
     */
    public static void carveMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 impactPos, Vec3 dir) {
        Vec3 fwd = dir.normalize();
        double totalLen = Math.min(48.0, riftPos.distanceTo(impactPos) + 34.0);
        scheduleTunnel(level, riftPos, fwd, totalLen, 5, 3.4, 5.0, 0.92, 1.08, 6, 0.50F, 0.20F, 0.14F);
    }

    /**
     * 右键普通蓄力「日炎」（加长加粗！）：纵深 112 格（7 区块）、半径 6.4 → 13.5 格（宽达 27 格！），分 10 tick 劈开连绵山脉。
     */
    public static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power) {
        Vec3 delta = end.subtract(start);
        double totalLen = Math.min(116.0, delta.length());
        if (totalLen < 2.0) return;
        Vec3 fwd = delta.normalize();
        double scale = 0.85 + 0.22 * power;
        scheduleTunnel(level, start, fwd, totalLen, 10, 6.2 * scale, 13.2 * scale, 0.80, 1.12, 8, 0.54F, 0.24F, 0.14F);
    }

    /**
     * 右键超级大蓄「涤空」：纵深 148 格（9.25 区块）、横宽达 48 格（半径 14 → 24 格）、顶高向上延伸至 +41 格清空山巅，
     * 分 16 tick 零重叠波浪式彻底把前方打空，留下一片冒烟焦岩与熔岩脉纹残床！
     */
    public static void carveAnnihilationVoid(ServerLevel level, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        double totalLen = Math.min(152.0, delta.length());
        if (totalLen < 4.0) return;
        Vec3 fwd = delta.normalize();
        scheduleTunnel(level, start, fwd, totalLen, 16, 14.0, 24.0, 0.58, 1.18, 6, 0.52F, 0.22F, 0.08F);
    }

    private static void scheduleTunnel(ServerLevel level, Vec3 origin, Vec3 fwd, double totalLen, int totalSlices,
                                       double rStart, double rEnd, double yScaleUp, double yScaleDown,
                                       int maxDebrisPerSlice, float charChance, float magmaChance, float fireChance) {
        ACTIVE_JOBS.add(new CarveJob() {
            int slice = 0;

            @Override
            public boolean step() {
                double d0 = totalLen * (slice / (double) totalSlices);
                double d1 = totalLen * ((slice + 1) / (double) totalSlices);
                carveTunnelSliceFast(level, origin, fwd, totalLen, d0, d1,
                        rStart, rEnd, yScaleUp, yScaleDown, maxDebrisPerSlice, charChance, magmaChance, fireChance);
                slice++;
                return slice >= totalSlices;
            }
        });
    }

    private static void carveTunnelSliceFast(ServerLevel level, Vec3 origin, Vec3 fwd, double totalLen,
                                             double d0, double d1, double rStart, double rEnd,
                                             double yScaleUp, double yScaleDown, int maxDebris,
                                             float charChance, float magmaChance, float fireChance) {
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
                    if (!isCarvable(level, mPos, state)) continue;

                    if (d2 <= radius * radius) {
                        if (debris < maxDebris && rng.nextFloat() < 0.0022F && isSolidBlock(level, mPos, state)) {
                            Vec3 out = new Vec3(dx, Math.max(0.25, dy), dz);
                            if (out.lengthSqr() < 1e-3) out = new Vec3(0, 1, 0);
                            out = out.normalize().scale(0.65 + rng.nextDouble() * 0.45).add(fwd.scale(0.42)).add(0, 0.58, 0);
                            launchDebris(level, mPos.immutable(), state, out);
                            debris++;
                        } else {
                            level.setBlock(mPos, Blocks.AIR.defaultBlockState(), FAST_AIR_FLAGS);
                        }
                    } else if (isSolidBlock(level, mPos, state)) {
                        scorchSingleBlock(level, mPos, abovePos, rng, charChance, magmaChance, fireChance);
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
                        scorchSingleBlock(level, mPos, abovePos, rng, 0.34F, 0.13F, 0.06F);
                        break;
                    }
                }
            }
        }
    }

    private static void scorchSingleBlock(ServerLevel level, BlockPos.MutableBlockPos pos,
                                          BlockPos.MutableBlockPos abovePos, RandomSource rng,
                                          float charChance, float magmaChance, float fireChance) {
        float roll = rng.nextFloat();
        if (roll < magmaChance) {
            level.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), FAST_AIR_FLAGS);
        } else if (roll < charChance) {
            level.setBlock(pos, (rng.nextBoolean() ? Blocks.BLACKSTONE : Blocks.BASALT).defaultBlockState(), FAST_AIR_FLAGS);
        }
        if (rng.nextFloat() < fireChance) {
            abovePos.set(pos.getX(), pos.getY() + 1, pos.getZ());
            if (level.getBlockState(abovePos).isAir()) {
                level.setBlock(abovePos, Blocks.FIRE.defaultBlockState(), FAST_AIR_FLAGS);
            }
        }
    }

    private static boolean isSolidBlock(ServerLevel level, BlockPos pos, BlockState state) {
        return !state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isCarvable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir()) return false;
        if (state.getDestroySpeed(level, pos) < 0.0F) return false;
        if (state.hasBlockEntity()) return false;
        return !state.is(Blocks.OBSIDIAN) && !state.is(Blocks.CRYING_OBSIDIAN);
    }

    private static void launchDebris(ServerLevel level, BlockPos pos, BlockState state, Vec3 vel) {
        try {
            BlockState debrisState = state.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState()
                    : (state.is(Blocks.STONE) ? Blocks.COBBLESTONE.defaultBlockState() : state);
            FallingBlockEntity fbe = FallingBlockEntity.fall(level, pos, debrisState);
            fbe.dropItem = false;
            fbe.setDeltaMovement(vel);
            fbe.hurtMarked = true;
        } catch (Throwable ignored) {
        }
    }
}
