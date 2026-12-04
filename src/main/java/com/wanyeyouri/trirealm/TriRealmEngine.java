package com.wanyeyouri.trirealm;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalJournal;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.TriRealmSyncPayload;
import com.wanyeyouri.network.TriRealmSyncPayload.RealmEntitySnap;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * 「三界同观 · 三界同斩 · 鼠标点击跃迁」沉浸式服务端引擎。
 *
 * <ul>
 *   <li><b>固定锚定末地传送门主岛环带</b>：末地视口锚定在主岛核心环带 {@code (24, 70, 18)}，
 *       直接映出末地石岛崖、黑曜石巨柱、末影水晶与终末传送门——告别空荡虚空，宛若沉浸式传送门！</li>
 *   <li><b>智能锚定下界开阔熔岩洞窟</b>：自动寻觅实景开阔的下界熔岩海/绯红大洞窟，彻底告别憋屈下界岩盒！</li>
 *   <li><b>1:1 相对位移同步 + 点击跨界跃迁</b>：三界随玩家飞行与视角丝滑联动；
 *       在三界分屏中移动鼠标点击左/右任一世界，立刻真正跨维度传送至所见坐标并保持飞行与橙黑立场！</li>
 *   <li><b>三界同步出招</b>：每一次左键斩、蜃楼、日炎、涤空与显日，均按精确锚点偏移在三个真实维度同时爆发！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class TriRealmEngine {
    /** 沉浸式传送门级视野半径：下界 45×27×45，末地扩大至 53×33×53 一网打尽传送门与三座黑曜石巨柱！ */
    private static final int RADIUS_XZ = 22;
    private static final int RADIUS_Y = 13;
    private static final int END_RADIUS_XZ = 26;
    private static final int END_RADIUS_Y = 16;
    private static final int FAST_CARVE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** 固定锚定在末地传送门主岛核心视野点 (18.5, 72.0, 14.5)：53×33×53 范围同时囊括终末传送门与三座黑曜石巨柱！ */
    public static final Vec3 END_PORTAL_VISTA_ANCHOR = new Vec3(18.5, 72.0, 14.5);

    private static final class ActiveState {
        final boolean hadMayFly;
        Vec3 overworldAnchor;
        Vec3 netherAnchor;
        Vec3 endAnchor;
        Vec3 lastSyncPos = Vec3.ZERO;
        boolean dirty = true;
        int ticks = 0;
        /** 跃迁刚完成时的静默延后帧数：确保跨维度传包零阻塞秒到，2 tick 后再后台刷新另两界画面！ */
        int postLeapSyncDelay = 0;

        ActiveState(boolean hadMayFly, Vec3 owAnchor, Vec3 netherAnchor, Vec3 endAnchor) {
            this.hadMayFly = hadMayFly;
            this.overworldAnchor = owAnchor;
            this.netherAnchor = netherAnchor;
            this.endAnchor = endAnchor;
        }

        Vec3 anchorFor(ResourceKey<Level> dim) {
            if (dim.equals(Level.NETHER)) return netherAnchor;
            if (dim.equals(Level.END)) return endAnchor;
            return overworldAnchor;
        }

        /** 计算玩家当前在任意目标维度中的 1:1 实时同步坐标！ */
        Vec3 mappedPosition(ServerPlayer sp, ResourceKey<Level> targetDim) {
            Vec3 curAnchor = anchorFor(sp.serverLevel().dimension());
            Vec3 delta = sp.position().subtract(curAnchor);
            return anchorFor(targetDim).add(delta);
        }

        Vec3 offsetFromCurrent(ServerPlayer sp, ResourceKey<Level> targetDim) {
            return anchorFor(targetDim).subtract(anchorFor(sp.serverLevel().dimension()));
        }
    }

    private static final Map<UUID, ActiveState> ACTIVE = new ConcurrentHashMap<>();

    private TriRealmEngine() {
    }

    public static void clearAll() {
        ACTIVE.clear();
    }

    public static boolean isActive(UUID playerUuid) {
        return ACTIVE.containsKey(playerUuid);
    }

    public static boolean isActive(ServerPlayer sp) {
        return sp != null && ACTIVE.containsKey(sp.getUUID());
    }

    public static void markDirty(ServerPlayer sp) {
        ActiveState st = ACTIVE.get(sp.getUUID());
        if (st != null) {
            st.dirty = true;
        }
    }

    public static boolean toggle(ServerPlayer sp) {
        boolean next = !isActive(sp);
        setActive(sp, next);
        return next;
    }

    public static void setActive(ServerPlayer sp, boolean enable) {
        MinecraftServer server = sp.getServer();
        if (server == null) return;

        if (enable) {
            if (!ACTIVE.containsKey(sp.getUUID())) {
                boolean hadMayFly = sp.getAbilities().mayfly;
                Vec3[] anchors = computeInitialAnchors(server, sp);
                ACTIVE.put(sp.getUUID(), new ActiveState(hadMayFly, anchors[0], anchors[1], anchors[2]));
                sp.getAbilities().mayfly = true;
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
            }
            sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    WanYeSounds.TRIREALM_OPEN.get(), SoundSource.PLAYERS, 0.92F, 1.0F);
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.trirealm_on").withStyle(ChatFormatting.GOLD),
                    true);
            WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_TRIREALM_STATE, sp.getId(),
                    sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 1.0F, 0.0F));
            carveTriRealmAuraAroundPlayer(sp);
            syncOtherRealmsToPlayer(sp);
        } else {
            ActiveState prev = ACTIVE.remove(sp.getUUID());
            if (prev != null && !sp.isCreative() && !sp.isSpectator()) {
                sp.getAbilities().mayfly = prev.hadMayFly;
                if (!prev.hadMayFly) {
                    sp.getAbilities().flying = false;
                }
                sp.onUpdateAbilities();
            }
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.trirealm_off").withStyle(ChatFormatting.GRAY),
                    true);
            WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_TRIREALM_STATE, sp.getId(),
                    sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 0.0F, 0.0F));
            WanYeNetworking.sendToPlayer(sp, new TriRealmSyncPayload(
                    TriRealmSyncPayload.REALM_DISABLE, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    new int[0], new int[0], List.of()));
        }
    }

    /**
     * 响应鼠标点击三界分屏：瞬间把玩家真正传送到所点击的真实维度（保持所见坐标、视角、飞行与橙黑立场！）。
     */
    public static boolean leapToRealm(ServerPlayer sp, byte targetRealm) {
        MinecraftServer server = sp.getServer();
        if (server == null) return false;
        ResourceKey<Level> targetKey = switch (targetRealm) {
            case TriRealmSyncPayload.REALM_NETHER -> Level.NETHER;
            case TriRealmSyncPayload.REALM_END -> Level.END;
            case TriRealmSyncPayload.REALM_OVERWORLD -> Level.OVERWORLD;
            default -> null;
        };
        if (targetKey == null) return false;
        if (sp.serverLevel().dimension().equals(targetKey)) {
            return true;
        }
        ServerLevel targetLevel = server.getLevel(targetKey);
        if (targetLevel == null) return false;

        ActiveState st = ACTIVE.get(sp.getUUID());
        if (st == null) {
            setActive(sp, true);
            st = ACTIVE.get(sp.getUUID());
            if (st == null) return false;
        }

        Vec3 dest = st.mappedPosition(sp, targetKey);
        double clampedY = Mth.clamp(dest.y, targetLevel.getMinBuildHeight() + 8.0, targetLevel.getMaxBuildHeight() - 8.0);
        // 确保落点区块就绪且不被方盒卡住
        int cx = Mth.floor(dest.x) >> 4;
        int cz = Mth.floor(dest.z) >> 4;
        targetLevel.getChunk(cx, cz);

        // 真正无延迟秒传：落点区块已在三界视口预载入内存，零阻塞直接传送！
        sp.teleportTo(targetLevel, dest.x, clampedY, dest.z, sp.getYRot(), sp.getXRot());
        sp.resetFallDistance();
        sp.getAbilities().mayfly = true;
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();

        // 若 y 被世界高度夹紧，同步微调锚点保持三界丝滑无缝衔接
        Vec3 newDelta = sp.position().subtract(st.anchorFor(targetKey));
        if (Math.abs(newDelta.y - (dest.y - st.anchorFor(targetKey).y)) > 0.5) {
            if (targetKey.equals(Level.NETHER)) {
                st.netherAnchor = new Vec3(st.netherAnchor.x, sp.getY(), st.netherAnchor.z);
            } else if (targetKey.equals(Level.END)) {
                st.endAnchor = new Vec3(st.endAnchor.x, sp.getY(), st.endAnchor.z);
            } else {
                st.overworldAnchor = new Vec3(st.overworldAnchor.x, sp.getY(), st.overworldAnchor.z);
            }
        }

        targetLevel.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.TRIREALM_OPEN.get(), SoundSource.PLAYERS, 0.95F, 1.16F);
        String realmKey = switch (targetRealm) {
            case TriRealmSyncPayload.REALM_NETHER -> "hud.wanyeyouri.realm_nether";
            case TriRealmSyncPayload.REALM_END -> "hud.wanyeyouri.realm_end";
            default -> "hud.wanyeyouri.realm_overworld";
        };
        sp.displayClientMessage(
                Component.translatable("message.wanyeyouri.trirealm_leaped", Component.translatable(realmKey))
                        .withStyle(ChatFormatting.GOLD),
                true);

        // 零阻塞！不在传送当帧扫 9 万方块卡顿，而是立刻发包把玩家送进新维度，2 tick 后后台静默刷新侧屏！
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_TRIREALM_STATE, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 1.0F, 0.0F));
        st.dirty = true;
        st.postLeapSyncDelay = 2;
        st.lastSyncPos = sp.position();
        return true;
    }

    /**
     * 对所有非玩家当前所在的其他两界真实 {@link ServerLevel} 同步执行同一招式回调，
     * 传入 `(otherLevel, mappedEyeOffset)` 让剑气/日炎柱精确落在另两界同视觉坐标处！
     */
    public static void forEachMirroredRealm(ServerPlayer sp, BiConsumer<ServerLevel, Vec3> action) {
        ActiveState st = ACTIVE.get(sp.getUUID());
        if (st == null) return;
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        ResourceKey<Level> currentDim = sp.serverLevel().dimension();
        List<ResourceKey<Level>> allDims = List.of(Level.NETHER, Level.OVERWORLD, Level.END);
        for (ResourceKey<Level> key : allDims) {
            if (key.equals(currentDim)) continue;
            ServerLevel other = server.getLevel(key);
            if (other == null) continue;
            Vec3 offset = st.offsetFromCurrent(sp, key);
            Vec3 mappedPos = sp.position().add(offset);
            int pcx = Mth.floor(mappedPos.x) >> 4;
            int pcz = Mth.floor(mappedPos.z) >> 4;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    other.getChunk(pcx + dx, pcz + dz);
                }
            }
            action.accept(other, offset);
        }
        st.dirty = true;
    }

    private static Vec3[] computeInitialAnchors(MinecraftServer server, ServerPlayer sp) {
        ResourceKey<Level> curDim = sp.serverLevel().dimension();
        Vec3 curPos = sp.position();

        // 1. 主世界锚点
        Vec3 owAnchor;
        if (curDim.equals(Level.OVERWORLD)) {
            owAnchor = curPos;
        } else {
            ServerLevel ow = server.getLevel(Level.OVERWORLD);
            int tx = curDim.equals(Level.NETHER) ? Mth.floor(curPos.x * 8.0) : 0;
            int tz = curDim.equals(Level.NETHER) ? Mth.floor(curPos.z * 8.0) : 0;
            double ty = 78.0;
            if (ow != null) {
                ow.getChunk(tx >> 4, tz >> 4);
                ty = Math.max(66.0, ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz) + 6.0);
            }
            owAnchor = new Vec3(tx + 0.5, ty, tz + 0.5);
        }

        // 2. 下界锚点：优先找开阔的真实熔岩大洞窟，绝不把玩家塞进实心下界岩盒子！
        Vec3 netherAnchor;
        if (curDim.equals(Level.NETHER)) {
            netherAnchor = curPos;
        } else {
            ServerLevel nether = server.getLevel(Level.NETHER);
            int nx = Mth.floor(owAnchor.x / 8.0);
            int nz = Mth.floor(owAnchor.z / 8.0);
            netherAnchor = nether != null ? findOpenNetherVista(nether, nx, nz) : new Vec3(nx + 0.5, 58.0, nz + 0.5);
        }

        // 3. 末地锚点：固定在「末地传送门主岛黑曜石柱环带」，一眼尽览末地石悬崖、黑曜石巨柱与末影水晶！
        Vec3 endAnchor = curDim.equals(Level.END) ? curPos : END_PORTAL_VISTA_ANCHOR;
        ServerLevel end = server.getLevel(Level.END);
        if (end != null) {
            int ecx = Mth.floor(endAnchor.x) >> 4;
            int ecz = Mth.floor(endAnchor.z) >> 4;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    end.getChunk(ecx + dx, ecz + dz);
                }
            }
        }

        return new Vec3[]{owAnchor, netherAnchor, endAnchor};
    }

    /** 在下界真实区块中快速扫描开阔熔岩洞窟（找有大段连续空气且临近熔岩/地表的绝佳观景点！）。 */
    private static Vec3 findOpenNetherVista(ServerLevel nether, int baseX, int baseZ) {
        int bestScore = -1;
        Vec3 bestPos = new Vec3(baseX + 0.5, 56.0, baseZ + 0.5);
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();

        int[][] offsets = {
                {0, 0}, {16, 0}, {-16, 0}, {0, 16}, {0, -16},
                {24, 24}, {-24, 24}, {24, -24}, {-24, -24},
                {32, 0}, {-32, 0}, {0, 32}, {0, -32}
        };
        for (int[] off : offsets) {
            int x = baseX + off[0];
            int z = baseZ + off[1];
            nether.getChunk(x >> 4, z >> 4);
            // 从熔岩海面 y=34 向上扫至 y=88，寻找最大连续垂直开阔洞窟段
            int airRun = 0;
            int runStart = 34;
            for (int y = 34; y <= 92; y++) {
                mPos.set(x, y, z);
                if (nether.getBlockState(mPos).isAir()) {
                    if (airRun == 0) runStart = y;
                    airRun++;
                } else {
                    if (airRun >= 7) {
                        int midY = runStart + Math.min(airRun / 2, 10);
                        int score = scoreNetherVista(nether, x, midY, z, airRun);
                        if (score > bestScore) {
                            bestScore = score;
                            bestPos = new Vec3(x + 0.5, midY, z + 0.5);
                        }
                    }
                    airRun = 0;
                }
            }
            if (airRun >= 7) {
                int midY = runStart + Math.min(airRun / 2, 10);
                int score = scoreNetherVista(nether, x, midY, z, airRun);
                if (score > bestScore) {
                    bestScore = score;
                    bestPos = new Vec3(x + 0.5, midY, z + 0.5);
                }
            }
            if (bestScore >= 38) break;
        }
        return bestPos;
    }

    private static int scoreNetherVista(ServerLevel nether, int x, int y, int z, int vertAir) {
        int score = Math.min(20, vertAir);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // 周围 6 格水平方向越通透分越高（保证不是狭窄竖井！）
        int[][] dirs = {{6, 0}, {-6, 0}, {0, 6}, {0, -6}, {10, 10}, {-10, -10}};
        for (int[] d : dirs) {
            p.set(x + d[0], y, z + d[1]);
            if (nether.hasChunk(p.getX() >> 4, p.getZ() >> 4) && nether.getBlockState(p).isAir()) {
                score += 4;
            }
        }
        // 下方若有熔岩海再加氛围分
        p.set(x, 31, z);
        if (nether.getBlockState(p).is(Blocks.LAVA)) {
            score += 6;
        }
        return score;
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        MinecraftServer server = event.getServer();
        Iterator<Map.Entry<UUID, ActiveState>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveState> e = it.next();
            ServerPlayer sp = server.getPlayerList().getPlayer(e.getKey());
            if (sp == null || !sp.isAlive()) {
                it.remove();
                continue;
            }
            ActiveState st = e.getValue();
            st.ticks++;
            sp.resetFallDistance();
            if (!sp.getAbilities().mayfly) {
                sp.getAbilities().mayfly = true;
                sp.onUpdateAbilities();
            }

            if (st.postLeapSyncDelay > 0) {
                st.postLeapSyncDelay--;
                continue;
            }
            if (st.ticks % 2 == 0) {
                carveTriRealmAuraAroundPlayer(sp);
            }

            boolean moved = sp.position().distanceToSqr(st.lastSyncPos) > 2.25;
            if (st.dirty || moved || st.ticks % 5 == 0) {
                st.dirty = false;
                st.lastSyncPos = sp.position();
                syncOtherRealmsToPlayer(sp);
            }
        }
    }

    private static void carveTriRealmAuraAroundPlayer(ServerPlayer sp) {
        ActiveState st = ACTIVE.get(sp.getUUID());
        MinecraftServer server = sp.getServer();
        if (st == null || server == null) return;
        boolean flying = sp.getAbilities().flying;
        Vec3 look = sp.getLookAngle().normalize();

        List<ResourceKey<Level>> allDims = List.of(Level.NETHER, Level.OVERWORLD, Level.END);
        for (ResourceKey<Level> key : allDims) {
            ServerLevel lvl = server.getLevel(key);
            if (lvl == null) continue;
            boolean isSelfDim = key.equals(sp.serverLevel().dimension());
            Vec3 mappedFeet = st.mappedPosition(sp, key);
            Vec3 center = mappedFeet.add(0.0, 1.25, 0.0);
            // 开启三界同观后：周身 4.2 格橙黑立场在三界同步粉碎一切障碍（含黑曜石、熔岩、水体、山石、树木！）
            double rad = 4.2;
            Vec3 carveCenter = isSelfDim ? center : center.add(look.scale(1.0));
            int minY = isSelfDim && !flying
                    ? Mth.floor(mappedFeet.y)
                    : Math.max(lvl.getMinBuildHeight() + 2, Mth.floor(carveCenter.y - rad));
            int maxY = Math.min(lvl.getMaxBuildHeight() - 2, Mth.ceil(carveCenter.y + rad));
            int minX = Mth.floor(carveCenter.x - rad);
            int maxX = Mth.ceil(carveCenter.x + rad);
            int minZ = Mth.floor(carveCenter.z - rad);
            int maxZ = Mth.ceil(carveCenter.z + rad);

            BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();
            double r2 = rad * rad;
            for (int x = minX; x <= maxX; x++) {
                double dx = (x + 0.5) - carveCenter.x;
                for (int z = minZ; z <= maxZ; z++) {
                    if (!lvl.hasChunk(x >> 4, z >> 4)) continue;
                    double dz = (z + 0.5) - carveCenter.z;
                    for (int y = minY; y <= maxY; y++) {
                        double dy = (y + 0.5) - carveCenter.y;
                        if (dx * dx + dy * dy + dz * dz > r2) continue;
                        mPos.set(x, y, z);
                        BlockState bs = lvl.getBlockState(mPos);
                        if (bs.isAir()) continue;
                        if (bs.is(Blocks.BARRIER) || bs.is(Blocks.END_PORTAL) || bs.is(Blocks.END_PORTAL_FRAME)
                                || bs.is(Blocks.COMMAND_BLOCK) || bs.is(Blocks.CHAIN_COMMAND_BLOCK)
                                || bs.is(Blocks.REPEATING_COMMAND_BLOCK)) {
                            continue;
                        }
                        CausalJournal.recordBlockBeforeChange(lvl, mPos, bs);
                        lvl.setBlock(mPos, Blocks.AIR.defaultBlockState(), FAST_CARVE_FLAGS);
                    }
                }
            }
        }
    }

    public static void syncOtherRealmsToPlayer(ServerPlayer sp) {
        ActiveState st = ACTIVE.get(sp.getUUID());
        MinecraftServer server = sp.getServer();
        if (st == null || server == null) return;
        ResourceKey<Level> cur = sp.serverLevel().dimension();

        if (!cur.equals(Level.NETHER)) {
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null) {
                Vec3 off = st.offsetFromCurrent(sp, Level.NETHER);
                BlockPos center = BlockPos.containing(sp.position().add(off));
                WanYeNetworking.sendToPlayer(sp, buildRealmSnapshot(nether, TriRealmSyncPayload.REALM_NETHER, off, center));
            }
        }
        if (!cur.equals(Level.OVERWORLD)) {
            ServerLevel ow = server.getLevel(Level.OVERWORLD);
            if (ow != null) {
                Vec3 off = st.offsetFromCurrent(sp, Level.OVERWORLD);
                BlockPos center = BlockPos.containing(sp.position().add(off));
                WanYeNetworking.sendToPlayer(sp, buildRealmSnapshot(ow, TriRealmSyncPayload.REALM_OVERWORLD, off, center));
            }
        }
        if (!cur.equals(Level.END)) {
            ServerLevel end = server.getLevel(Level.END);
            if (end != null) {
                Vec3 off = st.offsetFromCurrent(sp, Level.END);
                BlockPos center = BlockPos.containing(sp.position().add(off));
                WanYeNetworking.sendToPlayer(sp, buildRealmSnapshot(end, TriRealmSyncPayload.REALM_END, off, center));
            }
        }
    }

    public static TriRealmSyncPayload buildRealmSnapshot(ServerLevel level, byte realm, Vec3 camOffset, BlockPos center) {
        int radXZ = realm == TriRealmSyncPayload.REALM_END ? END_RADIUS_XZ : RADIUS_XZ;
        int radY = realm == TriRealmSyncPayload.REALM_END ? END_RADIUS_Y : RADIUS_Y;
        int ox = center.getX() - radXZ;
        int oy = Mth.clamp(center.getY() - radY, level.getMinBuildHeight(), level.getMaxBuildHeight() - (radY * 2 + 1));
        int oz = center.getZ() - radXZ;
        int sx = radXZ * 2 + 1;
        int sy = radY * 2 + 1;
        int sz = radXZ * 2 + 1;

        int cx0 = ox >> 4;
        int cx1 = (ox + sx - 1) >> 4;
        int cz0 = oz >> 4;
        int cz1 = (oz + sz - 1) >> 4;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                level.getChunk(cx, cz);
            }
        }

        List<Integer> paletteList = new ArrayList<>(48);
        Map<Integer, Integer> stateToIdx = new HashMap<>(64);
        int airId = Block.getId(Blocks.AIR.defaultBlockState());
        paletteList.add(airId);
        stateToIdx.put(airId, 0);

        List<Integer> runs = new ArrayList<>(2048);
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();
        int curPal = -1;
        int curCount = 0;

        for (int dy = 0; dy < sy; dy++) {
            int y = oy + dy;
            for (int dz = 0; dz < sz; dz++) {
                int z = oz + dz;
                for (int dx = 0; dx < sx; dx++) {
                    int x = ox + dx;
                    mPos.set(x, y, z);
                    BlockState bs = level.getBlockState(mPos);
                    int palIdx;
                    if (bs.isAir()) {
                        palIdx = 0;
                    } else {
                        int rawId = Block.getId(bs);
                        Integer existing = stateToIdx.get(rawId);
                        if (existing != null) {
                            palIdx = existing;
                        } else {
                            palIdx = paletteList.size();
                            paletteList.add(rawId);
                            stateToIdx.put(rawId, palIdx);
                        }
                    }
                    if (palIdx == curPal) {
                        curCount++;
                    } else {
                        if (curCount > 0) {
                            runs.add(curPal);
                            runs.add(curCount);
                        }
                        curPal = palIdx;
                        curCount = 1;
                    }
                }
            }
        }
        if (curCount > 0) {
            runs.add(curPal);
            runs.add(curCount);
        }

        int[] paletteArr = new int[paletteList.size()];
        for (int i = 0; i < paletteArr.length; i++) paletteArr[i] = paletteList.get(i);
        int[] rleArr = new int[runs.size()];
        for (int i = 0; i < rleArr.length; i++) rleArr[i] = runs.get(i);

        // 抓取同视域内的真实生灵 + 末影水晶（让末地黑曜石柱顶端的末影水晶熠熠生辉！）
        AABB entBox = new AABB(
                center.getX() - 40, center.getY() - 28, center.getZ() - 40,
                center.getX() + 40, center.getY() + 28, center.getZ() + 40);
        List<RealmEntitySnap> entities = new ArrayList<>();
        for (Entity e : level.getEntities((Entity) null, entBox,
                ent -> ent.isAlive() && !(ent instanceof Player) && (ent instanceof LivingEntity || ent instanceof EndCrystal))) {
            entities.add(new RealmEntitySnap(
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(),
                    e.getX(), e.getY(), e.getZ(),
                    e.getYRot(), e.getBbWidth(), e.getBbHeight()));
            if (entities.size() >= 64) break;
        }

        return new TriRealmSyncPayload(realm, camOffset.x, camOffset.y, camOffset.z,
                ox, oy, oz, sx, sy, sz, paletteArr, rleArr, entities);
    }
}
