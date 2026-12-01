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
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 「万业有日涅槃无枝」跨区块爆山级地形雕刻引擎（分帧推进零卡顿，摧山倒海且留存壮阔焦岩山崖构图！）。
 *
 * <ul>
 *   <li><b>左键「裂地三连斩」</b>：横贯 <b>36 格（2.25 区块）</b>，沿挥砍平面切出 3~4 格宽、4~6 格深的焦黑玄武岩熔脉大剑沟；</li>
 *   <li><b>右键轻点「万业蜃楼 · 瞬杀枭首」</b>：极速炽橙剑尖洞穿目标后继续贯透后方山体 <b>24 格（1.5 区块）</b>，半径 3.4 格冒烟焦黑穿山隧道；</li>
 *   <li><b>右键蓄力「涅槃日炎柱 · 爆山倒海」</b>：纵深 <b>72 格（4.5 区块）</b>、半径 <b>4.8 → 9.2 格（近 19 格宽！）</b>，分 7 tick 随业火洪流向前波浪式爆裂整座山峰，留下一条冒烟熔岩玄武岩巨型峡谷！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class NirvanaTerrainSculptor {
    /** 快速无邻居级联更新标记：保证单次爆山万级方块雕刻依然 60 FPS 丝滑不卡服！ */
    private static final int FAST_AIR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private interface CarveJob {
        /** 推进一个 tick；返回 true 表示全部雕刻完成。 */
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

    /** 供审图场景或测试一次性立即执行完当前所有排队的爆山任务。 */
    public static void flushAllNow() {
        while (!ACTIVE_JOBS.isEmpty()) {
            ACTIVE_JOBS.removeIf(CarveJob::step);
        }
    }

    /**
     * 左键「裂地三连斩」：跨 2+ 区块（36 格）的大范围裂地焦岩剑沟（分 3 tick 随剑气向前切开！）。
     */
    public static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tiltDeg) {
        Vec3 fwd = look.normalize();
        Vec3 worldUp = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right0 = worldUp.cross(fwd).normalize();
        Vec3 up0 = fwd.cross(right0).normalize();
        float tiltRad = (float) Math.toRadians(tiltDeg);
        Vec3 planeX = right0.scale(Mth.cos(tiltRad)).add(up0.scale(Mth.sin(tiltRad)));
        Vec3 planeN = up0.scale(Mth.cos(tiltRad)).subtract(right0.scale(Mth.sin(tiltRad)));

        final int totalSlices = 3;
        final double totalDist = 36.0;
        ACTIVE_JOBS.add(new CarveJob() {
            int slice = 0;

            @Override
            public boolean step() {
                double dStart = 2.4 + (totalDist - 2.4) * (slice / (double) totalSlices);
                double dEnd = 2.4 + (totalDist - 2.4) * ((slice + 1) / (double) totalSlices);
                carveSlashSegment(level, origin, fwd, planeX, planeN, dStart, dEnd);
                slice++;
                return slice >= totalSlices;
            }
        });
    }

    private static void carveSlashSegment(ServerLevel level, Vec3 origin, Vec3 fwd, Vec3 planeX, Vec3 planeN,
                                          double dStart, double dEnd) {
        RandomSource rng = level.random;
        Set<BlockPos> carved = new HashSet<>();
        Set<BlockPos> rimCandidates = new HashSet<>();
        int debrisSpawned = 0;

        int steps = Math.max(8, (int) ((dEnd - dStart) * 1.4));
        for (int i = 0; i <= steps; i++) {
            double dist = Mth.lerp(i / (double) steps, dStart, dEnd);
            double span = 1.6 + dist * 0.22; // 远端扇形剑气展开至 9 格宽！
            int latSamples = Math.min(12, Math.max(5, (int) (span * 1.4)));
            for (int w = -latSamples; w <= latSamples; w++) {
                double lat = (w / (double) latSamples) * span;
                for (int thick = -2; thick <= 1; thick++) {
                    Vec3 p = origin.add(fwd.scale(dist)).add(planeX.scale(lat)).add(planeN.scale(thick * 0.85));
                    BlockPos pos = BlockPos.containing(p);
                    if (!carved.add(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (!isCarvable(level, pos, state)) continue;

                    if (debrisSpawned < 6 && rng.nextFloat() < 0.03F && isSolidBlock(level, pos, state)) {
                        launchDebris(level, pos, state, fwd.scale(0.38).add(planeN.scale(0.45)).add(0, 0.42, 0));
                        debrisSpawned++;
                    } else {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), FAST_AIR_FLAGS);
                    }
                    if (thick == -2 || thick == 1 || Math.abs(w) == latSamples) {
                        rimCandidates.add(pos.below());
                        rimCandidates.add(pos.above());
                        rimCandidates.add(pos.north());
                        rimCandidates.add(pos.south());
                        rimCandidates.add(pos.east());
                        rimCandidates.add(pos.west());
                    }
                }
            }
        }
        scorchRim(level, rimCandidates, 0.36F, 0.14F, 0.14F);
    }

    /**
     * 「万业蜃楼 · 瞬杀枭首」：极速剑尖洞穿目标后继续爆穿后方 24 格（1.5 区块）山体，半径 3.0 → 4.0 格！
     */
    public static void carveMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 impactPos, Vec3 dir) {
        Vec3 fwd = dir.normalize();
        double totalLen = Math.min(34.0, riftPos.distanceTo(impactPos) + 22.0);
        final int totalSlices = 4;
        ACTIVE_JOBS.add(new CarveJob() {
            int slice = 0;

            @Override
            public boolean step() {
                double t0 = slice / (double) totalSlices;
                double t1 = (slice + 1) / (double) totalSlices;
                carveTunnelSlice(level, riftPos, fwd, totalLen, t0, t1, 2.8, 4.1, 8, 0.48F, 0.18F, 0.15F);
                slice++;
                return slice >= totalSlices;
            }
        });
    }

    /**
     * 右键蓄力「涅槃日炎柱 · 爆山倒海」：纵深 72 格（4.5 区块）、半径 4.8 → 9.2 格（近 19 格宽！），
     * 分 7 tick 随业火洪流波浪式劈开整座山峰，留下焦黑玄武岩与熔岩脉纹巨峡！
     */
    public static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power) {
        Vec3 delta = end.subtract(start);
        double totalLen = Math.min(76.0, delta.length());
        if (totalLen < 2.0) return;
        Vec3 fwd = delta.normalize();
        double rStart = 4.6 * (0.82 + 0.22 * power);
        double rEnd = 9.2 * (0.82 + 0.22 * power);

        final int totalSlices = 7;
        ACTIVE_JOBS.add(new CarveJob() {
            int slice = 0;

            @Override
            public boolean step() {
                double t0 = slice / (double) totalSlices;
                double t1 = (slice + 1) / (double) totalSlices;
                carveTunnelSlice(level, start, fwd, totalLen, t0, t1, rStart, rEnd, 10, 0.56F, 0.24F, 0.16F);
                slice++;
                return slice >= totalSlices;
            }
        });
    }

    private static void carveTunnelSlice(ServerLevel level, Vec3 origin, Vec3 fwd, double totalLen,
                                         double tStart, double tEnd, double rStart, double rEnd,
                                         int maxDebris, float charChance, float magmaChance, float fireChance) {
        RandomSource rng = level.random;
        Set<BlockPos> rimCandidates = new HashSet<>();
        int debrisSpawned = 0;

        double segLen = totalLen * (tEnd - tStart);
        // 步距与半径匹配，确保零漏块且性能极快
        int steps = Math.max(4, (int) Math.ceil(segLen / 1.45));
        for (int i = 0; i <= steps; i++) {
            double frac = Mth.lerp(i / (double) steps, tStart, tEnd);
            Vec3 center = origin.add(fwd.scale(totalLen * frac));
            double radius = Mth.lerp(Math.sqrt(frac), rStart, rEnd);
            double rInnerSq = (radius - 0.35) * (radius - 0.35);
            double rOuterSq = (radius + 1.15) * (radius + 1.15);
            int rCeil = Mth.ceil(radius + 1.15);
            BlockPos cPos = BlockPos.containing(center);
            if (!level.isLoaded(cPos)) continue;

            for (int dx = -rCeil; dx <= rCeil; dx++) {
                for (int dy = -rCeil; dy <= rCeil; dy++) {
                    // 略微压扁上下、拉宽横向，劈山峡谷更有气势且不轻易挖穿基岩
                    double yScale = dy < 0 ? 1.12 : 0.94;
                    for (int dz = -rCeil; dz <= rCeil; dz++) {
                        double d2 = dx * dx + (dy * yScale) * (dy * yScale) + dz * dz;
                        if (d2 > rOuterSq) continue;
                        BlockPos pos = cPos.offset(dx, dy, dz);
                        BlockState state = level.getBlockState(pos);
                        if (!isCarvable(level, pos, state)) continue;

                        if (d2 <= rInnerSq) {
                            if (debrisSpawned < maxDebris && rng.nextFloat() < 0.008F && isSolidBlock(level, pos, state)) {
                                Vec3 out = Vec3.atCenterOf(pos).subtract(center);
                                if (out.lengthSqr() < 1e-3) out = new Vec3(0, 1, 0);
                                out = out.normalize().scale(0.55 + rng.nextDouble() * 0.45).add(fwd.scale(0.40)).add(0, 0.55, 0);
                                launchDebris(level, pos, state, out);
                                debrisSpawned++;
                            } else {
                                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FAST_AIR_FLAGS);
                            }
                        } else {
                            rimCandidates.add(pos);
                        }
                    }
                }
            }
        }
        scorchRim(level, rimCandidates, charChance, magmaChance, fireChance);
    }

    /** 潜行+右键「此【日】」领域降临：脚下震裂 10 格焦黑玄武岩与隐现岩浆脉纹。 */
    public static void scorchDomainGround(ServerLevel level, Vec3 center) {
        BlockPos base = BlockPos.containing(center.x, center.y - 0.5, center.z);
        Set<BlockPos> rim = new HashSet<>();
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                double d = Math.hypot(dx, dz);
                if (d < 2.2 || d > 10.0) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos p = base.offset(dx, dy, dz);
                    BlockState st = level.getBlockState(p);
                    if (isCarvable(level, p, st) && isSolidBlock(level, p, st) && level.getBlockState(p.above()).isAir()) {
                        rim.add(p);
                        break;
                    }
                }
            }
        }
        scorchRim(level, rim, 0.34F, 0.13F, 0.07F);
    }

    private static void scorchRim(ServerLevel level, Set<BlockPos> candidates,
                                  float charChance, float magmaChance, float fireChance) {
        RandomSource rng = level.random;
        for (BlockPos pos : candidates) {
            BlockState st = level.getBlockState(pos);
            if (!isCarvable(level, pos, st) || !isSolidBlock(level, pos, st)) continue;
            float roll = rng.nextFloat();
            if (roll < magmaChance) {
                level.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            } else if (roll < charChance) {
                level.setBlock(pos, (rng.nextBoolean() ? Blocks.BLACKSTONE : Blocks.BASALT).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            if (rng.nextFloat() < fireChance) {
                BlockPos above = pos.above();
                if (level.getBlockState(above).isAir()) {
                    level.setBlock(above, Blocks.FIRE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static boolean isSolidBlock(ServerLevel level, BlockPos pos, BlockState state) {
        return !state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isCarvable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir()) return false;
        if (state.getDestroySpeed(level, pos) < 0.0F) return false; // 绝不破坏基岩/传送门/命令方块
        if (state.hasBlockEntity()) return false; // 保护箱子/容器，防止玩家误毁储物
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
