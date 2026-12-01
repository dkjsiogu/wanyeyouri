package com.wanyeyouri.item;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * 「万业有日涅槃无枝」艺术化地形破坏雕刻引擎（摧山倒海，但保留壮阔山河构图、绝不清空视野变丑！）。
 *
 * <ul>
 *   <li><b>左键「裂地三连斩」</b>：沿挥砍倾角在前方山岩/大地犁出一道 1~2 格宽的锋利焦岩熔纹剑痕 + 少量飞石；</li>
 *   <li><b>右键「万业蜃楼 · 破法枭首」</b>：极速剑尖穿透目标后在掩体/山壁轰出一个利落的 2.1 格半径冒烟焦黑穿洞；</li>
 *   <li><b>右键蓄力「涅槃日炎柱 · 摧山倒海」</b>：沿 34 格业火洪流贯穿轰出一条 3.5~4.0 格半径的焦黑玄武岩熔脉隧道/峡谷 + 飞岩；</li>
 *   <li><b>潜行+右键「此【日】」领域</b>：脚下震裂一圈克制的玄武岩与微红岩浆裂纹，彰显威压而不毁家园。</li>
 * </ul>
 */
public final class NirvanaTerrainSculptor {
    private NirvanaTerrainSculptor() {
    }

    /** 左键重斩：沿挥砍平面向前 13 格切出一道锋利剑沟，边缘焦黑熔脉化并掀起少量飞石。 */
    public static void carveSlashTrench(ServerLevel level, Vec3 origin, Vec3 look, float tiltDeg) {
        Vec3 fwd = look.normalize();
        Vec3 worldUp = Math.abs(fwd.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right0 = worldUp.cross(fwd).normalize();
        Vec3 up0 = fwd.cross(right0).normalize();
        float tiltRad = (float) Math.toRadians(tiltDeg);
        Vec3 planeX = right0.scale(Mth.cos(tiltRad)).add(up0.scale(Mth.sin(tiltRad)));
        Vec3 planeN = up0.scale(Mth.cos(tiltRad)).subtract(right0.scale(Mth.sin(tiltRad)));

        RandomSource rng = level.random;
        Set<BlockPos> carved = new HashSet<>();
        Set<BlockPos> rimCandidates = new HashSet<>();
        int debrisSpawned = 0;

        // 沿前方扇形剑气扫掠（距离 2.2 → 13.0 格，宽 ±42°）
        for (int distStep = 0; distStep <= 20; distStep++) {
            double dist = 2.2 + distStep * 0.54;
            float span = 0.72F + (float) (dist * 0.16);
            for (int w = -3; w <= 3; w++) {
                double lat = (w / 3.0) * span;
                for (int thick = -1; thick <= 0; thick++) {
                    Vec3 p = origin.add(fwd.scale(dist)).add(planeX.scale(lat)).add(planeN.scale(thick * 0.75));
                    BlockPos pos = BlockPos.containing(p);
                    if (carved.size() >= 110) break;
                    if (carved.add(pos)) {
                        BlockState state = level.getBlockState(pos);
                        if (isCarvable(level, pos, state)) {
                            if (debrisSpawned < 5 && rng.nextFloat() < 0.08F && isSolidBlock(level, pos, state)) {
                                launchDebris(level, pos, state, fwd.scale(0.32).add(planeN.scale(0.38)).add(0, 0.35, 0));
                                debrisSpawned++;
                            }
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                            rimCandidates.add(pos.below());
                            rimCandidates.add(pos.north());
                            rimCandidates.add(pos.south());
                            rimCandidates.add(pos.east());
                            rimCandidates.add(pos.west());
                        }
                    }
                }
            }
        }
        scorchRim(level, rimCandidates, 0.28F, 0.10F, 0.12F);
    }

    /** 「万业蜃楼 · 破法枭首」：在极速剑尖穿透目标后方的山体/墙体轰出一个干净利落的焦黑穿孔！ */
    public static void carveMiragePierce(ServerLevel level, Vec3 riftPos, Vec3 impactPos, Vec3 dir) {
        Vec3 fwd = dir.normalize();
        double totalLen = Math.min(18.0, riftPos.distanceTo(impactPos) + 7.5);
        RandomSource rng = level.random;
        Set<BlockPos> rimCandidates = new HashSet<>();
        int debrisSpawned = 0;

        int steps = Math.max(8, (int) (totalLen * 1.6));
        for (int i = 2; i <= steps; i++) {
            Vec3 center = riftPos.add(fwd.scale(totalLen * (i / (double) steps)));
            double radius = 1.85 + 0.35 * (i / (double) steps);
            int rCeil = Mth.ceil(radius);
            BlockPos cPos = BlockPos.containing(center);
            for (int dx = -rCeil; dx <= rCeil; dx++) {
                for (int dy = -rCeil; dy <= rCeil; dy++) {
                    for (int dz = -rCeil; dz <= rCeil; dz++) {
                        double d2 = dx * dx + dy * dy + dz * dz;
                        if (d2 > radius * radius) continue;
                        BlockPos pos = cPos.offset(dx, dy, dz);
                        BlockState state = level.getBlockState(pos);
                        if (!isCarvable(level, pos, state)) continue;
                        if (d2 > (radius - 0.85) * (radius - 0.85)) {
                            rimCandidates.add(pos);
                        } else {
                            if (debrisSpawned < 7 && rng.nextFloat() < 0.05F && isSolidBlock(level, pos, state)) {
                                Vec3 out = Vec3.atCenterOf(pos).subtract(center).normalize().scale(0.35).add(fwd.scale(0.45)).add(0, 0.32, 0);
                                launchDebris(level, pos, state, out);
                                debrisSpawned++;
                            }
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                }
            }
        }
        scorchRim(level, rimCandidates, 0.45F, 0.16F, 0.15F);
    }

    /** 右键蓄力「涅槃日炎柱 · 摧山倒海」：轰穿 36 格山体、雕出焦黑玄武岩熔脉峡谷隧道 + 飞岩四溅！ */
    public static void carveSolarCanyon(ServerLevel level, Vec3 start, Vec3 end, float power) {
        Vec3 delta = end.subtract(start);
        double len = Math.min(38.0, delta.length());
        if (len < 1.5) return;
        Vec3 fwd = delta.normalize();
        RandomSource rng = level.random;
        Set<BlockPos> rimCandidates = new HashSet<>();
        int debrisSpawned = 0;

        int steps = Math.max(10, (int) (len * 1.15));
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            Vec3 center = start.add(fwd.scale(len * t));
            // 隧道半径克制在 2.4 → 3.9 格：一炮穿山倒海极其震撼，同时两侧巍峨山壁依然屹立成景！
            double radius = (2.15 + 1.55 * Math.sqrt(t)) * (0.80 + 0.25 * power);
            int rCeil = Mth.ceil(radius + 0.8);
            BlockPos cPos = BlockPos.containing(center);

            for (int dx = -rCeil; dx <= rCeil; dx++) {
                for (int dy = -rCeil; dy <= rCeil; dy++) {
                    for (int dz = -rCeil; dz <= rCeil; dz++) {
                        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (dist > radius + 0.85) continue;
                        BlockPos pos = cPos.offset(dx, dy, dz);
                        BlockState state = level.getBlockState(pos);
                        if (!isCarvable(level, pos, state)) continue;

                        if (dist <= radius - 0.15 + (rng.nextFloat() - 0.5F) * 0.45) {
                            if (debrisSpawned < 16 && rng.nextFloat() < 0.025F && isSolidBlock(level, pos, state)) {
                                Vec3 out = Vec3.atCenterOf(pos).subtract(center);
                                if (out.lengthSqr() < 1e-3) out = new Vec3(0, 1, 0);
                                out = out.normalize().scale(0.45 + rng.nextDouble() * 0.35).add(fwd.scale(0.35)).add(0, 0.45, 0);
                                launchDebris(level, pos, state, out);
                                debrisSpawned++;
                            }
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        } else {
                            rimCandidates.add(pos);
                        }
                    }
                }
            }
        }
        scorchRim(level, rimCandidates, 0.52F, 0.22F, 0.18F);
    }

    /** 潜行+右键「此【日】」领域降临：脚下震裂一圈玄武岩与隐现岩浆脉纹。 */
    public static void scorchDomainGround(ServerLevel level, Vec3 center) {
        BlockPos base = BlockPos.containing(center.x, center.y - 0.5, center.z);
        Set<BlockPos> rim = new HashSet<>();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                double d = Math.hypot(dx, dz);
                if (d < 1.8 || d > 5.2) continue;
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos p = base.offset(dx, dy, dz);
                    BlockState st = level.getBlockState(p);
                    if (isCarvable(level, p, st) && isSolidBlock(level, p, st) && level.getBlockState(p.above()).isAir()) {
                        rim.add(p);
                        break;
                    }
                }
            }
        }
        scorchRim(level, rim, 0.36F, 0.14F, 0.08F);
    }

    private static void scorchRim(ServerLevel level, Set<BlockPos> candidates,
                                  float charChance, float magmaChance, float fireChance) {
        RandomSource rng = level.random;
        for (BlockPos pos : candidates) {
            BlockState st = level.getBlockState(pos);
            if (!isCarvable(level, pos, st) || !isSolidBlock(level, pos, st)) continue;
            float roll = rng.nextFloat();
            if (roll < magmaChance) {
                level.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
            } else if (roll < charChance) {
                level.setBlock(pos, (rng.nextBoolean() ? Blocks.BLACKSTONE : Blocks.BASALT).defaultBlockState(), 3);
            }
            if (rng.nextFloat() < fireChance) {
                BlockPos above = pos.above();
                if (level.getBlockState(above).isAir()) {
                    level.setBlock(above, Blocks.FIRE.defaultBlockState(), 3);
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
