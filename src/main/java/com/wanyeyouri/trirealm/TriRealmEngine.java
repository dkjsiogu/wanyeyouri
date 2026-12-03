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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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
import java.util.function.Consumer;

/**
 * 「三界同观 · 三界同斩」服务端引擎（下界 | 主世界 | 末地 同步坐标、同步飞行破障、同步三界出招！）。
 *
 * <ul>
 *   <li>开启后自动赋予飞行并展开周身「橙黑万业蜃楼」风格破障立场，移动时同步粉碎主世界、下界与末地同坐标处周身 3.2 格障碍方块；</li>
 *   <li>实时向客户端流式同步下界与末地同坐标的真实方块体素与维度生灵，支撑左（下界）· 中（主世界）· 右（末地）三分屏同步视界；</li>
 *   <li>玩家释放的任何斩击、蜃楼、日炎柱、涤空与显日领域，都会在同一时刻降临下界、主世界、末地三个真实维度！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class TriRealmEngine {
    private static final int RADIUS_XZ = 14; // 29×21×29 真实体素视野（仅需 2×2~3×3 区块，秒开不卡顿！）
    private static final int RADIUS_Y = 10;
    private static final int FAST_CARVE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final class ActiveState {
        final boolean hadMayFly;
        Vec3 lastSyncPos = Vec3.ZERO;
        boolean dirty = true;
        int ticks = 0;

        ActiveState(boolean hadMayFly) {
            this.hadMayFly = hadMayFly;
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
        if (enable) {
            if (!ACTIVE.containsKey(sp.getUUID())) {
                boolean hadMayFly = sp.getAbilities().mayfly;
                ACTIVE.put(sp.getUUID(), new ActiveState(hadMayFly));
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
            // 立刻执行一次三界周身破障并推送首帧下界/末地实时快照！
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
                    TriRealmSyncPayload.REALM_DISABLE, 0, 0, 0, 0, 0, 0,
                    new int[0], new int[0], List.of()));
        }
    }

    /**
     * 对所有非玩家当前所在的其他两界真实 {@link ServerLevel} 同步执行同一招式回调！
     * 调用后立刻标记三界视口脏数据，让左右两屏在下一帧直接呈现出被劈开的炽热裂谷！
     */
    public static void forEachMirroredRealm(ServerPlayer sp, Consumer<ServerLevel> action) {
        if (!isActive(sp)) return;
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        ResourceKey<Level> currentDim = sp.serverLevel().dimension();
        List<ResourceKey<Level>> allDims = List.of(Level.NETHER, Level.OVERWORLD, Level.END);
        int pcx = Mth.floor(sp.getX()) >> 4;
        int pcz = Mth.floor(sp.getZ()) >> 4;
        for (ResourceKey<Level> key : allDims) {
            if (key.equals(currentDim)) continue;
            ServerLevel other = server.getLevel(key);
            if (other == null) continue;
            // 确保该维度同坐标周围 3×3 区块已就绪，让斩击/日炎柱/实体击杀真实发生！
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    other.getChunk(pcx + dx, pcz + dz);
                }
            }
            action.accept(other);
        }
        markDirty(sp);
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

            // 每 2 tick 展开橙黑立场自动粉碎三界同坐标周围障碍物（飞行穿山破壁如入无人之境！）
            if (st.ticks % 2 == 0) {
                carveTriRealmAuraAroundPlayer(sp);
            }

            // 每 4 tick 或大幅位移/攻击后刷新下界/末地实时 3D 快照
            boolean moved = sp.position().distanceToSqr(st.lastSyncPos) > 1.8;
            if (st.dirty || moved || st.ticks % 5 == 0) {
                st.dirty = false;
                st.lastSyncPos = sp.position();
                syncOtherRealmsToPlayer(sp);
            }
        }
    }

    private static void carveTriRealmAuraAroundPlayer(ServerPlayer sp) {
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        Vec3 center = sp.position().add(0.0, 1.15, 0.0);
        Vec3 look = sp.getLookAngle().normalize();
        boolean flying = sp.getAbilities().flying;

        List<ResourceKey<Level>> allDims = List.of(Level.NETHER, Level.OVERWORLD, Level.END);
        for (ResourceKey<Level> key : allDims) {
            ServerLevel lvl = server.getLevel(key);
            if (lvl == null) continue;
            boolean isSelfDim = key.equals(sp.serverLevel().dimension());
            // 在另两界（下界/末地）稍微向前偏置开凿半径，确保即便在实心下界岩中左右分屏视野始终通透壮观！
            double rad = isSelfDim ? 3.1 : 3.8;
            Vec3 carveCenter = isSelfDim ? center : center.add(look.scale(1.8));
            int minY = isSelfDim && !flying
                    ? Mth.floor(sp.getY()) // 步行站在地面时不掏空脚底，飞行时上下全破！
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
                        BlockState st = lvl.getBlockState(mPos);
                        if (st.isAir()) continue;
                        if (st.getDestroySpeed(lvl, mPos) < 0.0F || st.hasBlockEntity()) continue;
                        if (st.is(Blocks.END_PORTAL) || st.is(Blocks.END_PORTAL_FRAME) || st.is(Blocks.NETHER_PORTAL)) {
                            continue;
                        }
                        CausalJournal.recordBlockBeforeChange(lvl, mPos, st);
                        lvl.setBlock(mPos, Blocks.AIR.defaultBlockState(), FAST_CARVE_FLAGS);
                    }
                }
            }
        }
    }

    public static void syncOtherRealmsToPlayer(ServerPlayer sp) {
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        ResourceKey<Level> cur = sp.serverLevel().dimension();
        BlockPos center = sp.blockPosition();

        if (!cur.equals(Level.NETHER)) {
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null) {
                WanYeNetworking.sendToPlayer(sp, buildRealmSnapshot(nether, TriRealmSyncPayload.REALM_NETHER, center));
            }
        }
        if (!cur.equals(Level.OVERWORLD)) {
            ServerLevel overworld = server.getLevel(Level.OVERWORLD);
            if (overworld != null) {
                WanYeNetworking.sendToPlayer(sp, buildRealmSnapshot(overworld, TriRealmSyncPayload.REALM_OVERWORLD, center));
            }
        }
        if (!cur.equals(Level.END)) {
            ServerLevel end = server.getLevel(Level.END);
            if (end != null) {
                WanYeNetworking.sendToPlayer(sp, buildRealmSnapshot(end, TriRealmSyncPayload.REALM_END, center));
            }
        }
    }

    public static TriRealmSyncPayload buildRealmSnapshot(ServerLevel level, byte realm, BlockPos center) {
        int ox = center.getX() - RADIUS_XZ;
        int oy = Mth.clamp(center.getY() - RADIUS_Y, level.getMinBuildHeight(), level.getMaxBuildHeight() - (RADIUS_Y * 2 + 1));
        int oz = center.getZ() - RADIUS_XZ;
        int sx = RADIUS_XZ * 2 + 1;
        int sy = RADIUS_Y * 2 + 1;
        int sz = RADIUS_XZ * 2 + 1;

        // 预加载中心附近 ±2 区块，确保下界/末地体素完整真实！
        int cx0 = ox >> 4;
        int cx1 = (ox + sx - 1) >> 4;
        int cz0 = oz >> 4;
        int cz1 = (oz + sz - 1) >> 4;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                level.getChunk(cx, cz);
            }
        }

        List<Integer> paletteList = new ArrayList<>(32);
        Map<Integer, Integer> stateToIdx = new HashMap<>(64);
        int airId = Block.getId(Blocks.AIR.defaultBlockState());
        paletteList.add(airId);
        stateToIdx.put(airId, 0);

        // RLE 压缩扫描顺序：Y → Z → X（横向同质岩层极长，压缩比高达 15~40 倍！）
        List<Integer> runs = new ArrayList<>(1024);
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
                    BlockState st = level.getBlockState(mPos);
                    int palIdx;
                    if (st.isAir()) {
                        palIdx = 0;
                    } else {
                        int rawId = Block.getId(st);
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

        // 抓取同坐标附近 32 格内的真实维度生物（下界猪灵/恶魂/烈焰人，末地末影人/末影龙等！）
        AABB entBox = new AABB(
                center.getX() - 32, center.getY() - 24, center.getZ() - 32,
                center.getX() + 32, center.getY() + 24, center.getZ() + 32);
        List<RealmEntitySnap> entities = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, entBox,
                ent -> ent.isAlive() && !(ent instanceof Player))) {
            entities.add(new RealmEntitySnap(
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(),
                    e.getX(), e.getY(), e.getZ(),
                    e.getYRot(), e.getBbWidth(), e.getBbHeight()));
            if (entities.size() >= 48) break;
        }

        return new TriRealmSyncPayload(realm, ox, oy, oz, sx, sy, sz, paletteArr, rleArr, entities);
    }
}
