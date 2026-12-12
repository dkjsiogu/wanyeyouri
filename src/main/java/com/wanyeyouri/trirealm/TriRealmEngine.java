package com.wanyeyouri.trirealm;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalJournal;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.item.NirvanaTerrainSculptor;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.TriRealmSyncPayload;
import com.wanyeyouri.network.TriRealmSyncPayload.RealmEntitySnap;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** 三界锚点、持刃预加载、视野同步与跨界跃迁。 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class TriRealmEngine {
    /** 沉浸式传送门级视野半径：下界 45×27×45，末地扩大至 53×33×53 一网打尽传送门与三座黑曜石巨柱！ */
    private static final int RADIUS_XZ = 22;
    private static final int RADIUS_Y = 13;
    private static final int END_RADIUS_XZ = 26;
    private static final int END_RADIUS_Y = 16;
    private static final int FAST_CARVE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** 全部三个真实维度槽位：由服务器全局每 tick 最多同步 1 帧单维度侧屏快照共享轮转。 */
    private static final byte[] ALL_REALMS = {
            TriRealmSyncPayload.REALM_NETHER,
            TriRealmSyncPayload.REALM_OVERWORLD,
            TriRealmSyncPayload.REALM_END
    };
    private static final int[] ARRIVAL_Y_OFFSETS = {0, 1, 2, -1, 3, 4};
    private static final int[][] ARRIVAL_XZ_OFFSETS = {
            {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    /** 固定锚定在末地传送门主岛核心视野点 (18.5, 72.0, 14.5)：53×33×53 范围同时囊括终末传送门与三座黑曜石巨柱！ */
    public static final Vec3 END_PORTAL_VISTA_ANCHOR = new Vec3(18.5, 72.0, 14.5);

    public static final TicketType<UUID> MIRROR_TICKET =
            TicketType.create("wanyeyouri_trirealm_mirror", Comparator.comparing(UUID::toString));
    private static final int MIRROR_TICKET_RADIUS = 3;

    private record ActiveState(boolean hadMayFly, boolean hadFlying, GameType activatedGameMode) {
    }

    private record MirrorTicket(ServerLevel level, ChunkPos chunk) {
    }

    private static final class PreloadMirrorState {
        Vec3 overworldAnchor;
        Vec3 netherAnchor;
        Vec3 endAnchor;
        boolean overworldVistaPending;
        boolean netherVistaPending;
        int lastHeldTick;
        byte currentRealm = -1;
        final MirrorTicket[] tickets = new MirrorTicket[ALL_REALMS.length];
        final TriRealmSyncPayload[] snapshots = new TriRealmSyncPayload[ALL_REALMS.length];
        final Vec3[] lastRealmSyncPos = {Vec3.ZERO, Vec3.ZERO, Vec3.ZERO};
        final int[] lastRealmSyncTick = new int[ALL_REALMS.length];
        final boolean[] realmDirty = {true, true, true};

        PreloadMirrorState(ServerPlayer sp, int now) {
            ResourceKey<Level> dim = sp.serverLevel().dimension();
            Vec3 pos = sp.position();
            overworldVistaPending = !dim.equals(Level.OVERWORLD);
            netherVistaPending = !dim.equals(Level.NETHER);
            overworldAnchor = !overworldVistaPending ? pos : dim.equals(Level.NETHER)
                    ? new Vec3(Mth.floor(pos.x * 8) + 0.5, 78, Mth.floor(pos.z * 8) + 0.5)
                    : new Vec3(0.5, 78, 0.5);
            netherAnchor = !netherVistaPending ? pos
                    : new Vec3(Mth.floor(overworldAnchor.x / 8) + 0.5, 56,
                            Mth.floor(overworldAnchor.z / 8) + 0.5);
            endAnchor = dim.equals(Level.END) ? pos : END_PORTAL_VISTA_ANCHOR;
            lastHeldTick = now;
            Arrays.fill(lastRealmSyncTick, now - 30);
        }

        void markAllDirty() {
            Arrays.fill(realmDirty, true);
        }

        Vec3 anchorFor(ResourceKey<Level> dim) {
            if (dim.equals(Level.NETHER)) return netherAnchor;
            if (dim.equals(Level.END)) return endAnchor;
            return overworldAnchor;
        }

        void setAnchor(ResourceKey<Level> dim, Vec3 anchor) {
            if (dim.equals(Level.NETHER)) {
                netherAnchor = anchor;
            } else if (dim.equals(Level.END)) {
                endAnchor = anchor;
            } else {
                overworldAnchor = anchor;
            }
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

    private record Arrival(Vec3 pos, boolean carve) {
    }

    private record FlightState(boolean mayFly, boolean flying, GameType gameMode) {
    }

    private static final Map<UUID, ActiveState> ACTIVE = new ConcurrentHashMap<>();
    private static final Map<UUID, PreloadMirrorState> PRELOADS = new ConcurrentHashMap<>();
    private static final Map<UUID, FlightState> RESPAWN_FLIGHT = new HashMap<>();
    private static final Set<UUID> IN_LEAP = ConcurrentHashMap.newKeySet();

    private TriRealmEngine() {
    }

    public static void clearAll() {
        PRELOADS.keySet().forEach(TriRealmEngine::releasePreload);
        ACTIVE.clear();
        RESPAWN_FLIGHT.clear();
        IN_LEAP.clear();
    }

    public static boolean isActive(UUID playerUuid) {
        return ACTIVE.containsKey(playerUuid);
    }

    public static boolean isActive(ServerPlayer sp) {
        return sp != null && ACTIVE.containsKey(sp.getUUID());
    }

    public static boolean isPreloading(UUID uuid) {
        return PRELOADS.containsKey(uuid);
    }

    @Nullable
    public static ChunkPos getMirrorChunkPos(UUID uuid, ResourceKey<Level> dim) {
        PreloadMirrorState state = PRELOADS.get(uuid);
        if (state == null) return null;
        MirrorTicket ticket = state.tickets[realmForDimension(dim)];
        return ticket != null && ticket.level().dimension().equals(dim) ? ticket.chunk() : null;
    }

    public static void markDirty(ServerPlayer sp) {
        PreloadMirrorState state = PRELOADS.get(sp.getUUID());
        if (state != null) state.markAllDirty();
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
            // 与假世真界预取身严格双向互斥：先干净收尾假世并复原原始飞行基线，再记录三界飞行基线！
            FalseWorldEngine.abortIfActive(sp);
            boolean newlyActivated = !ACTIVE.containsKey(sp.getUUID());
            if (newlyActivated) {
                boolean hadMayFly = sp.getAbilities().mayfly;
                boolean hadFlying = sp.getAbilities().flying;
                GameType gameMode = sp.gameMode.getGameModeForPlayer();
                // 在锁定三界 1:1 相对偏移前先同步当前维度锚点，确保打开瞬间正对下界开阔洞窟与末地主岛！
                PreloadMirrorState pre = updatePreload(sp, server.getTickCount());
                pre.setAnchor(sp.serverLevel().dimension(), sp.position());
                pre.markAllDirty();
                ACTIVE.put(sp.getUUID(), new ActiveState(hadMayFly, hadFlying, gameMode));
                sp.getAbilities().mayfly = true;
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
            }
            sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    WanYeSounds.TRIREALM_OPEN.get(), SoundSource.PLAYERS, 0.92F, 1.0F);
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.trirealm_on").withStyle(ChatFormatting.GOLD),
                    true);
            updatePreload(sp, server.getTickCount());
            WanYeNetworking.broadcast(sp, realmStatePayload(sp, true));
            syncOtherRealmsToPlayer(sp);
        } else {
            deactivate(sp, true);
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.trirealm_off").withStyle(ChatFormatting.GRAY),
                    true);
        }
    }

    /** 供假世真界预取身开启前静默关闭三界同观并归还飞行基线。 */
    public static void forceDeactivate(ServerPlayer player) {
        deactivate(player, false);
    }

    private static void deactivate(ServerPlayer player, boolean sendIfInactive) {
        ActiveState previous = ACTIVE.remove(player.getUUID());
        if (previous == null && !sendIfInactive) return;
        if (previous != null) {
            if (player.gameMode.getGameModeForPlayer() == previous.activatedGameMode) {
                restoreFlight(player, previous.hadMayFly, previous.hadFlying);
            } else if (!player.isCreative() && !player.isSpectator()) {
                restoreFlight(player, false, false);
            }
        }
        WanYeNetworking.broadcast(player, realmStatePayload(player, false));
        if (!isPreloading(player.getUUID())) clearClientPreload(player);
    }

    private static void clearClientPreload(ServerPlayer player) {
        WanYeNetworking.sendToPlayer(player, new TriRealmSyncPayload(
                TriRealmSyncPayload.REALM_DISABLE, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                new int[0], new int[0], List.of()));
    }

    private static void restoreFlight(ServerPlayer player, boolean mayFly, boolean flying) {
        player.getAbilities().mayfly = mayFly;
        player.getAbilities().flying = flying;
        player.onUpdateAbilities();
    }

    private static NirvanaEffectPayload realmStatePayload(ServerPlayer player, boolean active) {
        return new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_TRIREALM_STATE, player.getId(),
                player.getX(), player.getY(), player.getZ(), 0, 0, 0, active ? 1.0F : 0.0F, 0.0F);
    }

    /**
     * 响应鼠标点击三界分屏：瞬间把玩家真正传送到所点击的真实维度（保持所见坐标、视角、飞行与橙黑立场！）。
     */
    public static boolean leapToRealm(ServerPlayer sp, byte targetRealm) {
        MinecraftServer server = sp.getServer();
        if (server == null || !isActive(sp) || !sp.isAlive()) return false;
        PreloadMirrorState st = updatePreload(sp, server.getTickCount());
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

        Vec3 dest = st.mappedPosition(sp, targetKey);
        Arrival arrival = findArrival(targetLevel, sp, dest);
        if (arrival == null) return false;
        IN_LEAP.add(sp.getUUID());
        try {
            sp.teleportTo(targetLevel, arrival.pos.x, arrival.pos.y, arrival.pos.z, sp.getYRot(), sp.getXRot());
        } finally {
            IN_LEAP.remove(sp.getUUID());
        }
        if (sp.serverLevel() != targetLevel) return false;
        if (arrival.carve) {
            BlockPos feet = BlockPos.containing(arrival.pos);
            carveArrivalBlock(targetLevel, feet);
            carveArrivalBlock(targetLevel, feet.above());
        }
        sp.resetFallDistance();
        sp.getAbilities().mayfly = true;
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();

        st.setAnchor(targetKey, st.anchorFor(targetKey).add(sp.position().subtract(dest)));
        if (targetKey.equals(Level.NETHER)) st.netherVistaPending = false;
        if (targetKey.equals(Level.OVERWORLD)) st.overworldVistaPending = false;
        updateMirrorTickets(sp, st);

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

        WanYeNetworking.broadcast(sp, realmStatePayload(sp, true));
        syncOtherRealmsToPlayer(sp);
        return true;
    }

    @Nullable
    private static Arrival findArrival(ServerLevel level, ServerPlayer player, Vec3 dest) {
        WorldBorder border = level.getWorldBorder();
        double borderWidth = Math.min(border.getMaxX() - border.getMinX(), border.getMaxZ() - border.getMinZ());
        double margin = Mth.clamp((borderWidth - 2.0) / 2.0, 0.0, 8.0);
        double minX = border.getMinX() + margin;
        double maxX = border.getMaxX() - margin;
        double minZ = border.getMinZ() + margin;
        double maxZ = border.getMaxZ() - margin;
        double minY = level.getMinBuildHeight() + 6.0;
        double maxY = level.getMaxBuildHeight() - 6.0;
        if (level.dimension().equals(Level.NETHER) && player.getY() < 126.0) {
            maxY = Math.min(maxY, 122.0);
        }
        Vec3 center = new Vec3(Mth.clamp(dest.x, minX, maxX), Mth.clamp(dest.y, minY, maxY),
                Mth.clamp(dest.z, minZ, maxZ));
        if (hasArrivalRoom(level, player, center, false)) return new Arrival(center, false);

        BlockPos centerBlock = BlockPos.containing(center);
        for (int pass = 0; pass < 2; pass++) {
            boolean carve = pass == 1;
            for (int dy : ARRIVAL_Y_OFFSETS) {
                double y = centerBlock.getY() + dy;
                if (y < minY || y > maxY) continue;
                for (int[] offset : ARRIVAL_XZ_OFFSETS) {
                    Vec3 candidate = new Vec3(centerBlock.getX() + 0.5 + offset[0], y,
                            centerBlock.getZ() + 0.5 + offset[1]);
                    if (candidate.x < minX || candidate.x > maxX || candidate.z < minZ || candidate.z > maxZ) continue;
                    if (hasArrivalRoom(level, player, candidate, carve)) return new Arrival(candidate, carve);
                }
            }
        }
        return null;
    }

    private static boolean hasArrivalRoom(ServerLevel level, ServerPlayer player, Vec3 pos, boolean carve) {
        AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(pos);
        if (!level.getWorldBorder().isWithinBounds(box)
                || !level.isPositionEntityTicking(BlockPos.containing(pos))
                || !hasLoadedChunks(level, Mth.floor(box.minX - 1), Mth.floor(box.minZ - 1),
                        Mth.floor(box.maxX + 1), Mth.floor(box.maxZ + 1))) return false;
        for (BlockPos block : BlockPos.betweenClosed(
                BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(Math.nextDown(box.maxX), Math.nextDown(box.maxY), Math.nextDown(box.maxZ)))) {
            if (level.getFluidState(block).is(FluidTags.LAVA)) return false;
        }
        BlockPos feet = BlockPos.containing(pos);
        BlockPos head = feet.above();
        BlockState footState = level.getBlockState(feet);
        BlockState headState = level.getBlockState(head);
        if (!carve) {
            return !isProtectedBlock(footState) && !isProtectedBlock(headState)
                    && !footState.isSuffocating(level, feet) && !headState.isSuffocating(level, head)
                    && level.noBlockCollision(player, box);
        }
        if (isProtectedBlock(footState) || isProtectedBlock(headState)
                || footState.hasBlockEntity() || headState.hasBlockEntity()) return false;
        // Check the full standing hitbox while ignoring the two blocks that will be cleared on arrival.
        var collisions = new BlockCollisions<>(level, player, box, false, (block, shape) -> block.immutable());
        while (collisions.hasNext()) {
            BlockPos block = collisions.next();
            if (!block.equals(feet) && !block.equals(head)) return false;
        }
        return true;
    }

    private static void carveArrivalBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || isProtectedBlock(state) || state.hasBlockEntity()) return;
        CausalJournal.recordBlockBeforeChange(level, pos, state);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), FAST_CARVE_FLAGS);
    }

    /** Mapped feet in the other active realms. Reading the anchors never requests chunks. */
    public static Map<ServerLevel, Vec3> getMirroredOrigins(ServerPlayer sp) {
        PreloadMirrorState state = PRELOADS.get(sp.getUUID());
        if (state == null || !isActive(sp)) return Map.of();
        Map<ServerLevel, Vec3> origins = new HashMap<>();
        for (var key : List.of(Level.NETHER, Level.OVERWORLD, Level.END)) {
            if (key.equals(sp.serverLevel().dimension())) continue;
            ServerLevel level = sp.serverLevel().getServer().getLevel(key);
            if (level != null) origins.put(level, state.mappedPosition(sp, key));
        }
        return origins;
    }

    /**
     * 对所有非玩家当前所在的其他两界真实 {@link ServerLevel} 同步执行同一招式回调，
     * 传入 `(otherLevel, mappedEyeOffset)` 让剑气/日炎柱精确落在另两界同视觉坐标处！
     */
    public static void forEachMirroredRealm(ServerPlayer sp, BiConsumer<ServerLevel, Vec3> action) {
        PreloadMirrorState st = PRELOADS.get(sp.getUUID());
        if (st == null || !isActive(sp)) return;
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
            BlockPos center = BlockPos.containing(mappedPos);
            if (other.getChunkSource().getChunkNow(center.getX() >> 4, center.getZ() >> 4) == null) continue;
            action.accept(other, offset);
        }
        st.markAllDirty();
    }

    private static boolean isHoldingBlade(ServerPlayer sp) {
        return sp.getMainHandItem().is(WanYeItems.blade()) || sp.getOffhandItem().is(WanYeItems.blade());
    }

    private static PreloadMirrorState updatePreload(ServerPlayer sp, int now) {
        PreloadMirrorState state = PRELOADS.computeIfAbsent(sp.getUUID(), id -> new PreloadMirrorState(sp, now));
        if (!isActive(sp)) {
            ResourceKey<Level> dim = sp.serverLevel().dimension();
            Vec3 pos = sp.position();
            state.setAnchor(dim, pos);
            if (dim.equals(Level.OVERWORLD)) {
                double nx = Mth.floor(pos.x / 8.0) + 0.5;
                double nz = Mth.floor(pos.z / 8.0) + 0.5;
                if (Math.hypot(nx - state.netherAnchor.x, nz - state.netherAnchor.z) > 24.0) {
                    state.netherAnchor = new Vec3(nx, 56.0, nz);
                    state.netherVistaPending = true;
                    state.snapshots[TriRealmSyncPayload.REALM_NETHER] = null;
                    state.realmDirty[TriRealmSyncPayload.REALM_NETHER] = true;
                }
            } else if (dim.equals(Level.NETHER)) {
                double ox = Mth.floor(pos.x * 8.0) + 0.5;
                double oz = Mth.floor(pos.z * 8.0) + 0.5;
                if (Math.hypot(ox - state.overworldAnchor.x, oz - state.overworldAnchor.z) > 48.0) {
                    state.overworldAnchor = new Vec3(ox, 78.0, oz);
                    state.overworldVistaPending = true;
                    state.snapshots[TriRealmSyncPayload.REALM_OVERWORLD] = null;
                    state.realmDirty[TriRealmSyncPayload.REALM_OVERWORLD] = true;
                }
            }
        }
        updateMirrorTickets(sp, state);
        return state;
    }

    private static void updateMirrorTickets(ServerPlayer sp, PreloadMirrorState state) {
        ResourceKey<Level> current = sp.serverLevel().dimension();
        byte currentRealm = realmForDimension(current);
        if (currentRealm != state.currentRealm) {
            if (state.currentRealm >= 0) {
                state.snapshots[state.currentRealm] = null;
                state.realmDirty[state.currentRealm] = true;
            }
            state.currentRealm = currentRealm;
        }
        for (byte realm : ALL_REALMS) {
            ResourceKey<Level> dim = dimensionForRealm(realm);
            ServerLevel level = realm == currentRealm ? null : sp.serverLevel().getServer().getLevel(dim);
            MirrorTicket old = state.tickets[realm];
            ChunkPos next = level == null ? null : new ChunkPos(BlockPos.containing(state.mappedPosition(sp, dim)));
            if (level != null) level.resetEmptyTime();
            if (old != null && old.level() == level && old.chunk().equals(next)) continue;
            if (level != null) {
                level.getChunkSource().addRegionTicket(MIRROR_TICKET, next, MIRROR_TICKET_RADIUS, sp.getUUID());
            }
            if (old != null) removeMirrorTicket(sp.getUUID(), old);
            state.tickets[realm] = level == null ? null : new MirrorTicket(level, next);
        }
    }

    private static void removeMirrorTicket(UUID id, MirrorTicket ticket) {
        ticket.level().getChunkSource().removeRegionTicket(MIRROR_TICKET, ticket.chunk(), MIRROR_TICKET_RADIUS, id);
    }

    private static boolean releasePreload(UUID id) {
        PreloadMirrorState state = PRELOADS.remove(id);
        if (state == null) return false;
        for (MirrorTicket ticket : state.tickets) {
            if (ticket != null) removeMirrorTicket(id, ticket);
        }
        return true;
    }

    /** Resolve each vista once its ticket has made the terrain available. */
    private static void resolvePreloadVistas(ServerPlayer sp, PreloadMirrorState state) {
        if (state.overworldVistaPending) {
            MirrorTicket ticket = state.tickets[TriRealmSyncPayload.REALM_OVERWORLD];
            if (ticket != null) {
                Vec3 mapped = state.mappedPosition(sp, Level.OVERWORLD);
                BlockPos pos = BlockPos.containing(mapped);
                var chunk = ticket.level().getChunkSource().getChunkNow(ticket.chunk().x, ticket.chunk().z);
                if (chunk != null) {
                    double y = Math.max(66, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            pos.getX() & 15, pos.getZ() & 15) + 7);
                    state.overworldAnchor = state.overworldAnchor.add(0, y - mapped.y, 0);
                    state.overworldVistaPending = false;
                    state.realmDirty[TriRealmSyncPayload.REALM_OVERWORLD] = true;
                    state.snapshots[TriRealmSyncPayload.REALM_OVERWORLD] = null;
                }
            }
        }
        if (state.netherVistaPending) {
            MirrorTicket ticket = state.tickets[TriRealmSyncPayload.REALM_NETHER];
            if (ticket != null) {
                Vec3 mapped = state.mappedPosition(sp, Level.NETHER);
                BlockPos pos = BlockPos.containing(mapped);
                if (hasLoadedChunks(ticket.level(), pos.getX() - 32, pos.getZ() - 32,
                        pos.getX() + 32, pos.getZ() + 32)) {
                    Vec3 facing = Vec3.directionFromRotation(0, sp.getYRot());
                    Vec3 vista = findOpenNetherVista(ticket.level(), pos.getX(), pos.getZ(), facing.x, facing.z);
                    state.netherAnchor = state.netherAnchor.add(vista.subtract(mapped));
                    state.netherVistaPending = false;
                    state.realmDirty[TriRealmSyncPayload.REALM_NETHER] = true;
                    state.snapshots[TriRealmSyncPayload.REALM_NETHER] = null;
                    updateMirrorTickets(sp, state);
                }
            }
        }
    }

    private static boolean hasLoadedChunks(ServerLevel level, int minX, int minZ, int maxX, int maxZ) {
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
            }
        }
        return true;
    }

    /** 在下界真实区块中快速扫描开阔熔岩洞窟（找有大段连续空气且临近熔岩/地表的绝佳观景点！）。 */
    private static Vec3 findOpenNetherVista(ServerLevel nether, int baseX, int baseZ, double lookX, double lookZ) {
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
            if (nether.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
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
                        int score = scoreNetherVista(nether, x, midY, z, airRun, lookX, lookZ);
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
                int score = scoreNetherVista(nether, x, midY, z, airRun, lookX, lookZ);
                if (score > bestScore) {
                    bestScore = score;
                    bestPos = new Vec3(x + 0.5, midY, z + 0.5);
                }
            }
            if (bestScore >= 160) break;
        }
        return bestPos;
    }

    private static int scoreNetherVista(ServerLevel nether, int x, int y, int z, int vertAir,
                                       double lookX, double lookZ) {
        int score = Math.min(20, vertAir);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // Favor deep, continuous clearance from eye level in the player's viewing direction.
        for (int distance = 1; distance <= 16; distance++) {
            int lx = Mth.floor(x + 0.5 + lookX * distance);
            int lz = Mth.floor(z + 0.5 + lookZ * distance);
            if (nether.getChunkSource().getChunkNow(lx >> 4, lz >> 4) == null) break;
            p.set(lx, y + 1, lz);
            if (!nether.getBlockState(p).isAir()) break;
            score += distance >= 6 ? 10 : 2;
        }
        for (int side : new int[]{-6, 6}) {
            for (int ahead = 0; ahead <= 12; ahead += 6) {
                int lx = Mth.floor(x + 0.5 + lookX * ahead - lookZ * side);
                int lz = Mth.floor(z + 0.5 + lookZ * ahead + lookX * side);
                if (nether.getChunkSource().getChunkNow(lx >> 4, lz >> 4) == null) continue;
                p.set(lx, y + 1, lz);
                if (nether.getBlockState(p).isAir()) score += 4;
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
        if (event.getEntity() instanceof ServerPlayer player) {
            RESPAWN_FLIGHT.remove(player.getUUID());
            deactivate(player, false);
            releasePreload(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || IN_LEAP.contains(player.getUUID())) return;
        releasePreload(player.getUUID());
        clearClientPreload(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer player) deactivateForDeath(player);
    }

    private static void deactivateForDeath(ServerPlayer player) {
        releasePreload(player.getUUID());
        ActiveState state = ACTIVE.get(player.getUUID());
        if (state == null) return;
        GameType gameMode = player.gameMode.getGameModeForPlayer();
        if (!player.isCreative() && !player.isSpectator() && gameMode == state.activatedGameMode) {
            RESPAWN_FLIGHT.put(player.getUUID(), new FlightState(state.hadMayFly, state.hadFlying, gameMode));
        }
        deactivate(player, false);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            FlightState previous = RESPAWN_FLIGHT.remove(player.getUUID());
            deactivate(player, true);
            if (previous != null && player.gameMode.getGameModeForPlayer() == previous.gameMode) {
                restoreFlight(player, previous.mayFly, previous.flying);
            }
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer
                && event.getTarget() instanceof ServerPlayer target && isActive(target)) {
            WanYeNetworking.sendToPlayer(observer, realmStatePayload(target, true));
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            deactivate(player, false);
        }
        clearAll();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        ServerPlayer bestSyncPlayer = null;
        PreloadMirrorState bestSyncState = null;
        byte bestSyncRealm = -1;
        int bestSyncPriority = Integer.MIN_VALUE;

        for (UUID id : PRELOADS.keySet()) {
            if (server.getPlayerList().getPlayer(id) == null) {
                releasePreload(id);
                ACTIVE.remove(id);
            }
        }
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            UUID id = sp.getUUID();
            if (!sp.isAlive()) {
                deactivateForDeath(sp);
                continue;
            }
            boolean holding = isHoldingBlade(sp);
            boolean active = isActive(sp);
            if (!holding) {
                if (active) deactivate(sp, true);
                if (releasePreload(id)) {
                    clearClientPreload(sp);
                }
                continue;
            }
            PreloadMirrorState st = updatePreload(sp, now);
            st.lastHeldTick = now;
            resolvePreloadVistas(sp, st);
            if (active) {
                sp.resetFallDistance();
                if (!sp.getAbilities().mayfly) {
                    sp.getAbilities().mayfly = true;
                    sp.onUpdateAbilities();
                }
                if (now % 2 == 0) carveTriRealmAuraAroundPlayer(sp);
            }
            if (!active && !holding) continue;

            for (byte realm : ALL_REALMS) {
                MirrorTicket ticket = st.tickets[realm];
                if (ticket == null) continue;
                if ((realm == TriRealmSyncPayload.REALM_NETHER && st.netherVistaPending)
                        || (realm == TriRealmSyncPayload.REALM_OVERWORLD && st.overworldVistaPending)) continue;
                int ticksSinceSync = now - st.lastRealmSyncTick[realm];
                Vec3 mapped = st.mappedPosition(sp, dimensionForRealm(realm));
                boolean moved = mapped.distanceToSqr(st.lastRealmSyncPos[realm]) > (active ? 2.25 : 36);
                boolean due = st.snapshots[realm] == null || st.realmDirty[realm]
                        || (moved && ticksSinceSync >= 4) || ticksSinceSync >= (active ? 15 : 30);
                if (!due || ticksSinceSync <= bestSyncPriority) continue;
                BlockPos center = BlockPos.containing(mapped);
                int radius = realm == TriRealmSyncPayload.REALM_END ? END_RADIUS_XZ : RADIUS_XZ;
                if (!hasLoadedChunks(ticket.level(), center.getX() - radius, center.getZ() - radius,
                        center.getX() + radius, center.getZ() + radius)) continue;
                bestSyncPriority = ticksSinceSync;
                bestSyncPlayer = sp;
                bestSyncState = st;
                bestSyncRealm = realm;
            }
        }

        if (bestSyncPlayer != null) {
            syncSingleRealmToPlayer(bestSyncPlayer, bestSyncState, bestSyncRealm,
                    !isActive(bestSyncPlayer), false);
        }
    }

    private static void carveTriRealmAuraAroundPlayer(ServerPlayer sp) {
        PreloadMirrorState st = PRELOADS.get(sp.getUUID());
        MinecraftServer server = sp.getServer();
        if (st == null || server == null || !isActive(sp)) return;
        if (com.wanyeyouri.temporal.TemporalEchoEngine.isPastModeEnabled(sp.getUUID())) return;
        net.minecraft.world.item.ItemStack blade = sp.getMainHandItem().is(com.wanyeyouri.registry.WanYeItems.blade())
                ? sp.getMainHandItem()
                : (sp.getOffhandItem().is(com.wanyeyouri.registry.WanYeItems.blade()) ? sp.getOffhandItem() : net.minecraft.world.item.ItemStack.EMPTY);
        if (blade.isEmpty() || !com.wanyeyouri.item.NirvanaBladeItem.isTerrainDamageEnabled(blade)) return;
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
                    if (lvl.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                    double dz = (z + 0.5) - carveCenter.z;
                    for (int y = minY; y <= maxY; y++) {
                        double dy = (y + 0.5) - carveCenter.y;
                        if (dx * dx + dy * dy + dz * dz > r2) continue;
                        mPos.set(x, y, z);
                        BlockState bs = lvl.getBlockState(mPos);
                        if (bs.isAir() || bs.hasBlockEntity() || isProtectedBlock(bs)) continue;
                        NirvanaTerrainSculptor.clearBlockWithEscrow(lvl, mPos, bs, FAST_CARVE_FLAGS);
                    }
                }
            }
        }
    }

    private static boolean isProtectedBlock(BlockState state) {
        return state.is(Blocks.BEDROCK) || state.is(Blocks.NETHER_PORTAL)
                || state.is(Blocks.END_GATEWAY) || state.is(Blocks.STRUCTURE_BLOCK)
                || state.is(Blocks.JIGSAW) || state.is(Blocks.BARRIER)
                || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_PORTAL_FRAME)
                || state.is(Blocks.COMMAND_BLOCK) || state.is(Blocks.CHAIN_COMMAND_BLOCK)
                || state.is(Blocks.REPEATING_COMMAND_BLOCK);
    }

    private static byte realmForDimension(ResourceKey<Level> dim) {
        if (dim.equals(Level.NETHER)) return TriRealmSyncPayload.REALM_NETHER;
        if (dim.equals(Level.END)) return TriRealmSyncPayload.REALM_END;
        return TriRealmSyncPayload.REALM_OVERWORLD;
    }

    private static ResourceKey<Level> dimensionForRealm(byte realm) {
        if (realm == TriRealmSyncPayload.REALM_NETHER) return Level.NETHER;
        if (realm == TriRealmSyncPayload.REALM_END) return Level.END;
        return Level.OVERWORLD;
    }

    public static void syncOtherRealmsToPlayer(ServerPlayer sp) {
        PreloadMirrorState st = PRELOADS.get(sp.getUUID());
        if (st == null || !isActive(sp)) return;
        for (byte realm : ALL_REALMS) {
            if (st.tickets[realm] != null) {
                syncSingleRealmToPlayer(sp, st, realm, false, true);
            }
        }
    }

    private static void syncSingleRealmToPlayer(ServerPlayer sp, PreloadMirrorState st, byte realm,
                                                boolean preloadOnly, boolean allowCached) {
        MirrorTicket ticket = st.tickets[realm];
        if (ticket == null) return;
        if ((realm == TriRealmSyncPayload.REALM_NETHER && st.netherVistaPending)
                || (realm == TriRealmSyncPayload.REALM_OVERWORLD && st.overworldVistaPending)) return;
        ServerLevel targetLevel = ticket.level();
        Vec3 offset = st.offsetFromCurrent(sp, targetLevel.dimension());
        Vec3 mapped = sp.position().add(offset);
        BlockPos center = BlockPos.containing(mapped);
        var mirror = new RealmEntitySnap("minecraft:player", mapped.x, mapped.y, mapped.z,
                sp.getYRot(), sp.getBbWidth(), sp.getBbHeight());
        TriRealmSyncPayload terrain = st.snapshots[realm];
        int sentTick = targetLevel.getServer().getTickCount();
        int radius = realm == TriRealmSyncPayload.REALM_END ? END_RADIUS_XZ : RADIUS_XZ;
        boolean complete = hasLoadedChunks(targetLevel, center.getX() - radius, center.getZ() - radius,
                center.getX() + radius, center.getZ() + radius);
        if (!complete) {
            st.snapshots[realm] = null;
            st.realmDirty[realm] = true;
            return;
        }
        if (!allowCached || terrain == null || mapped.distanceToSqr(st.lastRealmSyncPos[realm]) > 36) {
            terrain = scanRealmTerrain(targetLevel, realm, offset, center);
            st.snapshots[realm] = terrain;
            st.lastRealmSyncPos[realm] = mapped;
            st.realmDirty[realm] = false;
        }
        st.lastRealmSyncTick[realm] = sentTick;
        WanYeNetworking.sendToPlayer(sp, withRealmEntities(targetLevel, terrain, offset, center, preloadOnly, mirror));
    }

    @Nullable
    public static TriRealmSyncPayload buildRealmSnapshot(ServerLevel level, byte realm, Vec3 camOffset, BlockPos center) {
        int radius = realm == TriRealmSyncPayload.REALM_END ? END_RADIUS_XZ : RADIUS_XZ;
        if (!hasLoadedChunks(level, center.getX() - radius, center.getZ() - radius,
                center.getX() + radius, center.getZ() + radius)) return null;
        return withRealmEntities(level, scanRealmTerrain(level, realm, camOffset, center),
                camOffset, center, false, null);
    }

    private static TriRealmSyncPayload scanRealmTerrain(ServerLevel level, byte realm, Vec3 camOffset, BlockPos center) {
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
        int cw = cx1 - cx0 + 1;
        int ch = cz1 - cz0 + 1;
        LevelChunk[] chunks = new LevelChunk[cw * ch];
        for (int cz = cz0; cz <= cz1; cz++) {
            int row = (cz - cz0) * cw;
            for (int cx = cx0; cx <= cx1; cx++) {
                chunks[row + (cx - cx0)] = level.getChunkSource().getChunkNow(cx, cz);
            }
        }

        List<Integer> paletteList = new ArrayList<>(48);
        Map<Integer, Integer> stateToIdx = new HashMap<>(64);
        int airId = Block.getId(Blocks.AIR.defaultBlockState());
        paletteList.add(airId);
        stateToIdx.put(airId, 0);

        List<Integer> runs = new ArrayList<>(2048);
        int curPal = -1;
        int curCount = 0;

        scan:
        for (int dy = 0; dy < sy; dy++) {
            int y = oy + dy;
            int localY = y & 15;
            for (int dz = 0; dz < sz; dz++) {
                int z = oz + dz;
                int localZ = z & 15;
                int chunkRow = ((z >> 4) - cz0) * cw;
                for (int dx = 0; dx < sx; dx++) {
                    int x = ox + dx;
                    LevelChunk chunk = chunks[chunkRow + ((x >> 4) - cx0)];
                    int palIdx;
                    if (chunk == null) {
                        palIdx = 0;
                    } else {
                        int secIdx = chunk.getSectionIndex(y);
                        LevelChunkSection[] secs = chunk.getSections();
                        LevelChunkSection sec = (secIdx >= 0 && secIdx < secs.length) ? secs[secIdx] : null;
                        if (sec == null || sec.hasOnlyAir()) {
                            palIdx = 0;
                        } else {
                            BlockState bs = sec.getBlockState(x & 15, localY, localZ);
                            if (bs.isAir()) {
                                palIdx = 0;
                            } else {
                                int rawId = Block.getId(bs);
                                Integer existing = stateToIdx.get(rawId);
                                if (existing != null) {
                                    palIdx = existing;
                                } else if (paletteList.size() < TriRealmSyncPayload.MAX_PALETTE) {
                                    palIdx = paletteList.size();
                                    paletteList.add(rawId);
                                    stateToIdx.put(rawId, palIdx);
                                } else {
                                    palIdx = 0;
                                }
                            }
                        }
                    }
                    if (palIdx == curPal) {
                        curCount++;
                    } else {
                        if (curCount > 0) {
                            if (runs.size() == TriRealmSyncPayload.MAX_RUNS - 2) {
                                // Use the final pair for air through the end of the snapshot.
                                int visited = (dy * sz + dz) * sx + dx;
                                curPal = 0;
                                curCount += sx * sy * sz - visited;
                                break scan;
                            }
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

        return new TriRealmSyncPayload(realm, camOffset.x, camOffset.y, camOffset.z,
                ox, oy, oz, sx, sy, sz, paletteArr, rleArr, List.of());
    }

    private static TriRealmSyncPayload withRealmEntities(ServerLevel level, TriRealmSyncPayload terrain,
                                                        Vec3 offset, BlockPos center, boolean preloadOnly,
                                                        @Nullable RealmEntitySnap mirror) {
        // 抓取同视域内的真实生灵 + 末影水晶（让末地黑曜石柱顶端的末影水晶熠熠生辉！）
        AABB entBox = new AABB(
                center.getX() - 40, center.getY() - 28, center.getZ() - 40,
                center.getX() + 40, center.getY() + 28, center.getZ() + 40);
        List<RealmEntitySnap> entities = new ArrayList<>();
        if (mirror != null) entities.add(mirror);
        for (Entity e : level.getEntities((Entity) null, entBox,
                ent -> ent.isAlive() && !(ent instanceof Player) && (ent instanceof LivingEntity || ent instanceof EndCrystal))) {
            entities.add(new RealmEntitySnap(
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(),
                    e.getX(), e.getY(), e.getZ(),
                    e.getYRot(), e.getBbWidth(), e.getBbHeight()));
            if (entities.size() >= TriRealmSyncPayload.MAX_ENTITIES) break;
        }

        return new TriRealmSyncPayload(terrain.realm(), preloadOnly, offset.x, offset.y, offset.z,
                terrain.originX(), terrain.originY(), terrain.originZ(), terrain.sizeX(), terrain.sizeY(), terrain.sizeZ(),
                terrain.palette(), terrain.rleRuns(), entities);
    }
}
