package com.wanyeyouri.temporal;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalJournal;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.item.NirvanaCausalEngine;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.TemporalEchoPayload;
import com.wanyeyouri.network.TemporalEchoPayload.PastEchoEntry;
import com.wanyeyouri.network.TemporalEchoPayload.TrailNode;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「溯往 · 斩过去」服务端因果时间线引擎（无未来，唯余此日与过去！）。
 *
 * <p>「万业有日涅槃无枝」代表无法越过的今天（此【日】），因此唯有「现世（斩现在）」与「溯往（斩过去）」两种剑境：</p>
 * <ul>
 *   <li>平时静默追踪持刃者周围 52 格内所有生灵的近 12 秒历史轨迹与因果行为（含苦力怕爆炸、攻击伤害）；</li>
 *   <li>切换至<b>「溯往」模式</b>后，向玩家推送每个生灵的 4 帧历史残影长链；即便苦力怕已自爆消失，其过去残影仍滞留 14 秒；</li>
 *   <li>配合客户端「溯往蜃楼」青黑墨枝锁定阵，一刀或一记蜃楼斩断其过去虚影：
 *       活体瞬间回拉死于过去落点，后续活动不复存在；其后造成的一切爆炸坑洞将以<b>逐层逆向回放动画（~0.8 秒由下至上缝合）</b>
 *       伴随业火余烬与金色星尘彻底复原！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class TemporalEchoEngine {
    public static final int PAST_LOOKBACK_TICKS = 60;
    public static final int DEAD_GHOST_LINGER_TICKS = 280; // 死后/爆炸后滞留 14 秒，从容斩杀回溯！
    private static final int MAX_SAMPLES_PER_ENTITY = 90;
    private static final int MAX_TIMELINES = 256;
    private static final int MAX_ACTIONS = 32;
    private static final int MAX_KILLED_VICTIMS = 24;
    private static final long HISTORY_TICKS = 420L;
    private static final double TRACK_RADIUS = 52.0;
    private static final double CAPTURE_RADIUS = 96.0;

    private record PosSample(long tick, Vec3 pos, float yaw, float headYaw, float xRot) {
    }

    private record SavedBlock(BlockPos pos, BlockState state, @Nullable CompoundTag blockEntityTag) {
    }

    private record KilledVictim(long tick, UUID victimUuid, ResourceKey<Level> dim, CompoundTag nbt, Vec3 pos,
                                float yaw, Map<UUID, ItemStack> dropUuids) {
    }

    private record LiftedVictim(UUID entityUuid, Vec3 safePos) {
    }

    private record CausalAction(long tick, ResourceKey<Level> dim,
                                List<SavedBlock> destroyedBlocks, Map<UUID, Float> victimDamage) {
    }

    /** 电影级逐层弹坑倒带回放任务：由底向上、由外向内逐帧把被炸毁的草地/山石缝合复原，同时托举刚复活的生灵防卡方块窒息！ */
    private static final class CraterRewindJob {
        final ResourceKey<Level> dim;
        final List<SavedBlock> blocks;
        final List<LiftedVictim> liftedVictims;
        int cursor = 0;
        final int blocksPerTick;

        CraterRewindJob(ResourceKey<Level> dim, List<SavedBlock> blocks, List<LiftedVictim> liftedVictims) {
            this.dim = dim;
            this.blocks = new ArrayList<>(blocks);
            this.liftedVictims = liftedVictims;
            // 从下往上排序，让泥土先填平、草方块最后铺满表面，视觉观感极其丝滑震撼！
            this.blocks.sort(Comparator.comparingInt(b -> b.pos().getY()));
            this.blocksPerTick = Math.max(4, (this.blocks.size() + 13) / 14);
        }

        boolean step(MinecraftServer server) {
            ServerLevel lvl = server.getLevel(dim);
            if (lvl == null) return true;
            int end = Math.min(blocks.size(), cursor + blocksPerTick);
            for (int i = cursor; i < end; i++) {
                SavedBlock sb = blocks.get(i);
                if (lvl.hasChunk(sb.pos().getX() >> 4, sb.pos().getZ() >> 4)) {
                    lvl.setBlock(sb.pos(), sb.state(), Block.UPDATE_ALL);
                    if (sb.blockEntityTag() != null) {
                        BlockEntity be = lvl.getBlockEntity(sb.pos());
                        if (be != null) {
                            be.loadWithComponents(sb.blockEntityTag(), lvl.registryAccess());
                            be.setChanged();
                            lvl.sendBlockUpdated(sb.pos(), sb.state(), sb.state(), Block.UPDATE_CLIENTS);
                        }
                    }
                    if ((i & 1) == 0) {
                        lvl.sendParticles(ParticleTypes.END_ROD,
                                sb.pos().getX() + 0.5, sb.pos().getY() + 0.9, sb.pos().getZ() + 0.5,
                                1, 0.16, 0.16, 0.16, 0.03);
                    }
                    if ((i & 7) == 0) {
                        lvl.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                                sb.pos().getX() + 0.5, sb.pos().getY() + 0.9, sb.pos().getZ() + 0.5,
                                2, 0.25, 0.20, 0.25, 0.05);
                    }
                }
            }
            cursor = end;
            boolean done = cursor >= blocks.size();
            // 托举被因果回溯救活的生灵，避免在弹坑尚未封顶前坠入坑底或被复原的泥土活埋窒息！
            for (LiftedVictim lv : liftedVictims) {
                Entity ent = lvl.getEntity(lv.entityUuid());
                if (ent != null && ent.isAlive()) {
                    double safeY = done ? lv.safePos().y + 0.05 : lv.safePos().y + 0.18;
                    BlockPos footPos = BlockPos.containing(lv.safePos().x, safeY, lv.safePos().z);
                    while (footPos.getY() <= lvl.getMaxBuildHeight()
                            && !hasRoom(lvl, ent, lv.safePos(), safeY, footPos)) {
                        safeY = footPos.getY() + 1.05;
                        footPos = footPos.above();
                    }
                    if (footPos.getY() > lvl.getMaxBuildHeight()
                            && !hasRoom(lvl, ent, lv.safePos(), safeY, footPos)) continue;
                    ent.teleportTo(lv.safePos().x, safeY, lv.safePos().z);
                    ent.setDeltaMovement(Vec3.ZERO);
                    ent.fallDistance = 0.0F;
                    if (!done) {
                        lvl.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                                lv.safePos().x, safeY + 0.3, lv.safePos().z, 2, 0.25, 0.2, 0.25, 0.03);
                    }
                }
            }
            return done;
        }

        private static boolean hasRoom(ServerLevel level, Entity entity, Vec3 pos, double y, BlockPos footPos) {
            BlockPos headPos = footPos.above();
            return !level.getBlockState(footPos).isSuffocating(level, footPos)
                    && !level.getBlockState(headPos).isSuffocating(level, headPos)
                    && level.noBlockCollision(entity, entity.getBoundingBox().move(pos.x - entity.getX(),
                    y - entity.getY(), pos.z - entity.getZ()));
        }
    }

    private static final class EntityTimeline {
        final UUID uuid;
        final ResourceKey<Level> dim;
        final String entityTypeId;
        final float width, height;
        final Deque<PosSample> samples = new ArrayDeque<>();
        final List<CausalAction> actions = new ArrayList<>();
        final List<KilledVictim> killedVictims = new ArrayList<>();
        Vec3 lastKnownPos;
        float lastYaw;
        long lastSeenTick;
        long deadSinceTick = -1L;

        EntityTimeline(LivingEntity e, long tick) {
            this.uuid = e.getUUID();
            this.dim = e.level().dimension();
            this.entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
            this.width = Math.max(0.5F, e.getBbWidth());
            this.height = Math.max(0.8F, e.getBbHeight());
            recordSample(e, tick);
        }

        void recordSample(LivingEntity e, long tick) {
            this.lastKnownPos = e.position();
            this.lastYaw = e.getYRot();
            this.lastSeenTick = tick;
            this.deadSinceTick = -1L;
            PosSample latest = samples.peekLast();
            if (latest != null && latest.tick == tick) {
                samples.removeLast();
            }
            samples.addLast(new PosSample(tick, lastKnownPos, lastYaw, e.getYHeadRot(), e.getXRot()));
            while (samples.size() > MAX_SAMPLES_PER_ENTITY) {
                samples.removeFirst();
            }
        }

        void pruneHistory(long now) {
            long cutoff = now - HISTORY_TICKS;
            actions.removeIf(action -> action.tick < cutoff);
            killedVictims.removeIf(victim -> victim.tick < cutoff);
        }

        boolean hasUndoableActions() {
            return !actions.isEmpty() || !killedVictims.isEmpty();
        }

        void addAction(CausalAction action) {
            if (actions.size() >= MAX_ACTIONS) actions.removeFirst();
            actions.add(action);
        }

        void addKilledVictim(KilledVictim victim) {
            if (killedVictims.size() >= MAX_KILLED_VICTIMS) killedVictims.removeFirst();
            killedVictims.add(victim);
        }

        PosSample pickPastSample(long nowTick) {
            long targetTick = nowTick - PAST_LOOKBACK_TICKS;
            PosSample best = samples.peekFirst();
            for (PosSample s : samples) {
                if (s.tick <= targetTick) {
                    best = s;
                } else {
                    break;
                }
            }
            return best;
        }

        /** 抽取从「过去锚点 → 真身」之间均匀分布的 4 帧历史轨迹节点，供客户端渲染流动残影长链！ */
        List<TrailNode> buildTrailNodes(PosSample pastAnchor, Vec3 curPos, float curYaw) {
            List<PosSample> slice = new ArrayList<>();
            for (PosSample s : samples) {
                if (s.tick >= pastAnchor.tick) {
                    slice.add(s);
                }
            }
            List<TrailNode> out = new ArrayList<>(4);
            if (slice.size() >= 4 && pastAnchor.pos.distanceToSqr(curPos) >= 0.45) {
                for (int i = 0; i < 4; i++) {
                    int idx = Math.min(slice.size() - 1, (int) Math.round(i * (slice.size() - 1) / 3.0));
                    PosSample s = slice.get(idx);
                    out.add(new TrailNode(s.pos.x, s.pos.y, s.pos.z, s.yaw));
                }
            } else {
                // 实体运动幅度不大时，沿过去锚点到当前点平滑插值 4 帧优美弧线残影
                for (int i = 0; i < 4; i++) {
                    double t = i / 3.0;
                    Vec3 p = pastAnchor.pos.lerp(curPos, t);
                    float y = Mth.rotLerp((float) t, pastAnchor.yaw, curYaw);
                    out.add(new TrailNode(p.x, p.y, p.z, y));
                }
            }
            return out;
        }
    }

    private static final Set<UUID> PAST_MODE_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, EntityTimeline> TIMELINES = new ConcurrentHashMap<>();
    private static final List<CraterRewindJob> REWIND_JOBS = new ArrayList<>();
    private static int tickCounter = 0;

    private TemporalEchoEngine() {
    }

    public static void clearAll() {
        PAST_MODE_PLAYERS.clear();
        TIMELINES.clear();
        REWIND_JOBS.clear();
        tickCounter = 0;
    }

    public static boolean isPastModeEnabled(UUID playerUuid) {
        return PAST_MODE_PLAYERS.contains(playerUuid);
    }

    public static boolean togglePastMode(ServerPlayer sp) {
        boolean next = !PAST_MODE_PLAYERS.contains(sp.getUUID());
        setPastMode(sp, next);
        return next;
    }

    public static void setPastMode(ServerPlayer sp, boolean enabled) {
        if (enabled) {
            FalseWorldEngine.abortIfActive(sp);
            PAST_MODE_PLAYERS.add(sp.getUUID());
            // 立刻推送一帧过去虚影，做到零延迟切镜！
            syncPastEchoesForPlayer(sp);
        } else {
            PAST_MODE_PLAYERS.remove(sp.getUUID());
            WanYeNetworking.sendToPlayer(sp, new TemporalEchoPayload(false, List.of()));
        }
    }

    /** 供自动化测试或即时场景冲刷当前所有弹坑回放队列。 */
    public static void flushRewindsNow(MinecraftServer server) {
        while (!REWIND_JOBS.isEmpty()) {
            REWIND_JOBS.removeIf(job -> job.step(server));
        }
    }

    public static int pendingRewindJobCount() {
        return REWIND_JOBS.size();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PAST_MODE_PLAYERS.remove(event.getEntity().getUUID());
    }

    /** 捕获爆炸（如苦力怕自爆）前的完整方块状态并归因给爆炸主体，供斩杀其过去虚影时逐帧回放复原弹坑！ */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        Explosion explosion = event.getExplosion();
        if (!hasNearbyViewer(sl, explosion.center())) return;
        Entity directSource = explosion.getDirectSourceEntity();
        Entity causer = directSource instanceof LivingEntity ? directSource : explosion.getIndirectSourceEntity();
        if (!(causer instanceof LivingEntity living) || living instanceof Player) return;

        long now = sl.getGameTime();
        boolean selfDestruct = living == directSource && living instanceof Creeper;
        List<BlockPos> affectedBlocks = explosion.interactsWithBlocks() ? event.getAffectedBlocks() : List.of();
        if (affectedBlocks.isEmpty() && !selfDestruct) return;
        EntityTimeline tl = getOrCreateTimeline(living, now);
        if (tl == null) return;
        List<SavedBlock> saved = new ArrayList<>(affectedBlocks.size());
        for (BlockPos pos : affectedBlocks) {
            BlockState st = sl.getBlockState(pos);
            if (!st.isAir()) {
                BlockEntity be = sl.getBlockEntity(pos);
                CompoundTag tag = be == null ? null : be.saveWithFullMetadata(sl.registryAccess());
                saved.add(new SavedBlock(pos.immutable(), st, tag));
            }
        }
        if (!saved.isEmpty()) {
            tl.addAction(new CausalAction(now, sl.dimension(), saved, Map.of()));
        }
        if (selfDestruct && tl.deadSinceTick < 0L) {
            tl.deadSinceTick = now;
        }
    }

    /** 记录怪物对其他生灵/玩家造成的伤害，斩杀其过去虚影时一并撤销伤害！ */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof LivingEntity living) || living instanceof Player) return;
        if (!hasNearbyViewer(sl, event.getEntity().position())) return;
        long now = sl.getGameTime();
        EntityTimeline tl = getOrCreateTimeline(living, now);
        if (tl == null) return;
        tl.addAction(new CausalAction(now, sl.dimension(), List.of(),
                Map.of(event.getEntity().getUUID(), event.getNewDamage())));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        LivingEntity victim = event.getEntity();
        if (!hasNearbyViewer(sl, victim.position())) return;
        long now = sl.getGameTime();

        // 1) 若某生灵被怪物（例如苦力怕自爆、僵尸、骷髅等）杀害，立刻将其完整 NBT 归因记入凶手的时间线！
        //    只要稍后在 14 秒内斩断凶手的过去残影，被炸死/杀死的猪、村民或宠物就会当场复活归位！
        if (!(victim instanceof Player) && !(victim instanceof ArmorStand)) {
            Entity killer = deathCauser(event.getSource());
            if (killer instanceof LivingEntity kLiving && !(kLiving instanceof Player) && kLiving != victim) {
                EntityTimeline killerTl = getOrCreateTimeline(kLiving, now);
                if (killerTl != null) {
                    try {
                        String encodeId = victim.getEncodeId();
                        if (encodeId != null) {
                            CompoundTag nbt = new CompoundTag();
                            nbt.putString("id", encodeId);
                            victim.saveWithoutId(nbt);
                            nbt.remove("UUID");
                            nbt.remove("Motion");
                            nbt.remove("Passengers");
                            nbt.putFloat("Health", victim.getMaxHealth());
                            nbt.putFloat("FallDistance", 0.0F);
                            nbt.putShort("DeathTime", (short) 0);
                            nbt.putShort("HurtTime", (short) 0);
                            nbt.putShort("Fire", (short) 0);
                            killerTl.addKilledVictim(new KilledVictim(
                                    now, victim.getUUID(), sl.dimension(), nbt, victim.position(), victim.getYRot(),
                                    new HashMap<>()));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        // 2) 若死亡者本身在追踪账本中，标记死亡时间使其过去残影滞留 14 秒供玩家斩杀回溯
        EntityTimeline tl = TIMELINES.get(victim.getUUID());
        if (tl != null && tl.dim.equals(sl.dimension()) && tl.deadSinceTick < 0L) {
            tl.deadSinceTick = now;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDrops(LivingDropsEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim instanceof Player || !(victim.level() instanceof ServerLevel level)) return;
        Entity killer = deathCauser(event.getSource());
        if (killer == null) return;
        EntityTimeline timeline = TIMELINES.get(killer.getUUID());
        if (timeline == null) return;
        for (KilledVictim killed : timeline.killedVictims.reversed()) {
            if (killed.dim.equals(level.dimension()) && killed.victimUuid.equals(victim.getUUID())) {
                for (ItemEntity drop : event.getDrops()) killed.dropUuids.put(drop.getUUID(), drop.getItem());
                return;
            }
        }
    }

    @Nullable
    private static Entity deathCauser(DamageSource source) {
        Entity killer = source.getEntity();
        return killer != null ? killer : source.getDirectEntity();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        tickCounter++;

        // 1) 推进逐层弹坑因果倒带回放动画！
        if (!REWIND_JOBS.isEmpty()) {
            REWIND_JOBS.removeIf(job -> job.step(server));
        }

        // 2) 每 2 tick 静默记录所有持刃者（或处于溯往模式玩家）周围生灵的时间线轨迹
        if (tickCounter % 2 == 0) {
            sampleNearbyTimelines(server);
        }

        // 3) 每 2 tick 向处于「溯往」模式的玩家同步多帧历史残影长链，实现 10 FPS+ 丝滑流动拖影
        if (tickCounter % 2 == 0 && !PAST_MODE_PLAYERS.isEmpty()) {
            for (UUID viewerId : PAST_MODE_PLAYERS) {
                ServerPlayer sp = server.getPlayerList().getPlayer(viewerId);
                if (sp != null) {
                    syncPastEchoesForPlayer(sp);
                }
            }
        }
    }

    private static void sampleNearbyTimelines(MinecraftServer server) {
        Set<UUID> sampledThisTick = new HashSet<>();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (!PAST_MODE_PLAYERS.contains(sp.getUUID()) && !holdsBlade(sp)) continue;
            ServerLevel sl = sp.serverLevel();
            long now = sl.getGameTime();
            AABB box = sp.getBoundingBox().inflate(TRACK_RADIUS);
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent != sp && ent.isAlive() && !(ent instanceof Player) && !(ent instanceof ArmorStand))) {
                if (!sampledThisTick.add(e.getUUID())) continue;
                EntityTimeline tl = getOrCreateTimeline(e, now);
                if (tl != null && tl.lastSeenTick != now) {
                    tl.recordSample(e, now);
                }
            }
        }

        Iterator<Map.Entry<UUID, EntityTimeline>> it = TIMELINES.entrySet().iterator();
        while (it.hasNext()) {
            EntityTimeline tl = it.next().getValue();
            ServerLevel sl = server.getLevel(tl.dim);
            if (sl == null) {
                it.remove();
                continue;
            }
            long now = sl.getGameTime();
            tl.pruneHistory(now);
            if (sampledThisTick.contains(tl.uuid)) continue;

            BlockPos lastPos = BlockPos.containing(tl.lastKnownPos);
            if (tl.deadSinceTick < 0L && sl.hasChunk(lastPos.getX() >> 4, lastPos.getZ() >> 4)
                    && sl.getEntity(tl.uuid) == null) {
                tl.deadSinceTick = now;
            }
            if (tl.deadSinceTick >= 0L) {
                if (now - tl.deadSinceTick > DEAD_GHOST_LINGER_TICKS || now < tl.deadSinceTick) {
                    it.remove();
                }
            } else if (now - tl.lastSeenTick > 220L && !tl.hasUndoableActions()) {
                it.remove();
            }
        }
    }

    @Nullable
    private static EntityTimeline getOrCreateTimeline(LivingEntity entity, long now) {
        UUID uuid = entity.getUUID();
        EntityTimeline existing = TIMELINES.get(uuid);
        if (existing != null && existing.dim.equals(entity.level().dimension())) return existing;
        if (existing == null && TIMELINES.size() >= MAX_TIMELINES) {
            EntityTimeline oldest = null;
            for (EntityTimeline candidate : TIMELINES.values()) {
                if (!candidate.hasUndoableActions()
                        && (oldest == null || candidate.lastSeenTick < oldest.lastSeenTick)) {
                    oldest = candidate;
                }
            }
            if (oldest == null) return null;
            TIMELINES.remove(oldest.uuid);
        }
        EntityTimeline timeline = new EntityTimeline(entity, now);
        TIMELINES.put(uuid, timeline);
        return timeline;
    }

    private static boolean hasNearbyViewer(ServerLevel level, Vec3 pos) {
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(pos) <= CAPTURE_RADIUS * CAPTURE_RADIUS
                    && (isPastModeEnabled(player.getUUID()) || holdsBlade(player))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 在「斩过去（G 键）」模式下精确斩断单一选中的过去虚影（优先按客户端精准锁定的 UUID 命中！）。
     */
    public static boolean tryStrikePastEcho(ServerLevel level, ServerPlayer attacker,
                                            @Nullable UUID exactEchoUuid,
                                            Vec3 eye, Vec3 look, double maxRange, boolean isMirage) {
        long now = level.getGameTime();
        Vec3 dir = look.normalize();
        boolean allowLiveEcho = isPastModeEnabled(attacker.getUUID());
        if (exactEchoUuid != null) {
            EntityTimeline exact = TIMELINES.get(exactEchoUuid);
            if (exact == null || !exact.dim.equals(level.dimension())) return false;
            PosSample past = exact.pickPastSample(now);
            Entity live = level.getEntity(exact.uuid);
            if (past == null || !isStrikeable(exact, live, allowLiveEcho)) return false;
            Vec3 toEcho = effectivePastPos(exact, past, live).add(0, exact.height * 0.52, 0).subtract(eye);
            double reach = maxRange + 4.0;
            if (!(toEcho.lengthSqr() <= reach * reach)) return false;
            if (look.lengthSqr() != 0.0 && !(toEcho.normalize().dot(dir) >= Math.cos(Math.toRadians(28.0)))) {
                return false;
            }
            executePastSeverance(level, attacker, exact, past.tick, past.pos, isMirage);
            return true;
        }

        double minDot = Math.cos(Math.toRadians(isMirage ? 18.0 : 16.0));

        EntityTimeline bestPastTl = null;
        PosSample bestPastSample = null;
        double bestScore = Double.MAX_VALUE;

        for (EntityTimeline tl : TIMELINES.values()) {
            if (!tl.dim.equals(level.dimension())) continue;
            PosSample past = tl.pickPastSample(now);
            if (past == null) continue;
            Entity live = level.getEntity(tl.uuid);
            if (!isStrikeable(tl, live, allowLiveEcho)) continue;
            Vec3 pastPos = effectivePastPos(tl, past, live);
            Vec3 pastCenter = pastPos.add(0, tl.height * 0.52, 0);
            double score = rayConeScore(eye, dir, pastCenter, maxRange, minDot);
            if (score < bestScore) {
                bestScore = score;
                bestPastTl = tl;
                bestPastSample = past;
            }
        }

        if (bestPastTl == null || bestPastSample == null) {
            return false;
        }
        executePastSeverance(level, attacker, bestPastTl, bestPastSample.tick, bestPastSample.pos, isMirage);
        return true;
    }

    private static boolean isStrikeable(EntityTimeline timeline, @Nullable Entity live, boolean allowLiveEcho) {
        return timeline.deadSinceTick >= 0L || (allowLiveEcho && live != null && live.isAlive());
    }

    /** 兼容旧 6 参调用的便捷重载。 */
    public static boolean tryStrikePastEcho(ServerLevel level, ServerPlayer attacker,
                                            Vec3 eye, Vec3 look, double maxRange, boolean isMirage) {
        return tryStrikePastEcho(level, attacker, null, eye, look, maxRange, isMirage);
    }

    /**
     * 斩断「过去虚影」：活体瞬间拉回死于过去落点；其后一切爆炸弹坑开启逐帧因果回放动画彻底缝合！
     */
    private static void executePastSeverance(ServerLevel level, ServerPlayer attacker,
                                             EntityTimeline tl, long pastTick, Vec3 realPastPos, boolean isMirage) {
        Vec3 fromPos = tl.lastKnownPos;

        // 1) 若实体仍在世，强行拉回过去落点并施以因果斩杀——他后续的一切移动不复存在！
        Entity live = level.getEntity(tl.uuid);
        if (live instanceof LivingEntity living && living.isAlive()) {
            fromPos = living.position();
            living.teleportTo(realPastPos.x, realPastPos.y, realPastPos.z);
            NirvanaCausalEngine.executeMirageDecapitation(level, attacker, living);
        }

        // 2) 收集该实体在过去锚点之后破坏的全部方块与伤害：排入逐层因果回放队列！
        Map<ResourceKey<Level>, List<SavedBlock>> destroyedByDimension = new HashMap<>();
        int destroyedBlockCount = 0;
        MinecraftServer server = level.getServer();
        for (int i = tl.actions.size() - 1; i >= 0; i--) {
            CausalAction act = tl.actions.get(i);
            if (act.tick < pastTick - 40L) continue;
            if (!act.destroyedBlocks.isEmpty()) {
                destroyedByDimension.computeIfAbsent(act.dim, dim -> new ArrayList<>()).addAll(act.destroyedBlocks);
                destroyedBlockCount += act.destroyedBlocks.size();
            }
            ServerLevel actLvl = server.getLevel(act.dim);
            if (actLvl != null) {
                for (Map.Entry<UUID, Float> vd : act.victimDamage.entrySet()) {
                    Entity v = actLvl.getEntity(vd.getKey());
                    if (v instanceof LivingEntity lv && lv.isAlive()) {
                        lv.heal(vd.getValue());
                    }
                }
            }
        }

        // 2B) 逆转生死因果：复活所有在过去锚点之后被该目标（如苦力怕自爆）炸死/杀害的猪、村民与宠物！
        int rescuedCount = 0;
        Map<ResourceKey<Level>, List<LiftedVictim>> liftedByDimension = new HashMap<>();
        for (KilledVictim kv : tl.killedVictims) {
            if (kv.tick < pastTick - 40L) continue;
            if (CausalJournal.isVictimResurrected(kv.victimUuid)) continue;
            ServerLevel vLvl = server.getLevel(kv.dim);
            if (vLvl == null) continue;
            Entity oldCorpse = vLvl.getEntity(kv.victimUuid);
            if (oldCorpse != null && oldCorpse.isAlive()) continue;
            try {
                Entity reborn = EntityType.loadEntityRecursive(kv.nbt.copy(), vLvl, ent -> {
                    ent.moveTo(kv.pos.x, kv.pos.y + 0.25, kv.pos.z, kv.yaw, 0.0F);
                    return ent;
                });
                if (reborn != null) {
                    if (reborn instanceof LivingEntity lv) {
                        lv.setHealth(lv.getMaxHealth());
                        lv.clearFire();
                        lv.setDeltaMovement(Vec3.ZERO);
                        lv.fallDistance = 0.0F;
                    }
                    if (vLvl.addFreshEntity(reborn)) {
                        rescuedCount++;
                        CausalJournal.markVictimResurrected(kv.victimUuid);
                        if (oldCorpse != null) oldCorpse.discard();
                        TIMELINES.computeIfPresent(kv.victimUuid,
                                (uuid, victimTl) -> victimTl.dim.equals(kv.dim) ? null : victimTl);
                        kv.dropUuids.forEach((uuid, originalStack) -> {
                            // A vanilla merge replaces the stack, even when the receiving entity keeps its UUID.
                            if (vLvl.getEntity(uuid) instanceof ItemEntity drop && drop.getItem() == originalStack) {
                                drop.discard();
                            }
                        });
                        if (destroyedByDimension.containsKey(kv.dim)) {
                            liftedByDimension.computeIfAbsent(kv.dim, dim -> new ArrayList<>())
                                    .add(new LiftedVictim(reborn.getUUID(), kv.pos));
                        }
                        vLvl.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                                kv.pos.x, kv.pos.y + 0.6, kv.pos.z, 18, 0.45, 0.55, 0.45, 0.08);
                        vLvl.sendParticles(ParticleTypes.END_ROD,
                                kv.pos.x, kv.pos.y + 0.8, kv.pos.z, 14, 0.4, 0.5, 0.4, 0.06);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        destroyedByDimension.forEach((dim, blocks) ->
                REWIND_JOBS.add(new CraterRewindJob(dim, blocks, liftedByDimension.getOrDefault(dim, List.of()))));

        // 3) 统一水墨×业火风格「斩过去」精准单点瞬杀演出（绯红炽金黑墨裂隙 + 因果回拉！）
        level.playSound(null, realPastPos.x, realPastPos.y, realPastPos.z,
                WanYeSounds.MIRAGE_DECAPITATE.get(), SoundSource.PLAYERS, 0.92F, 1.04F);
        level.playSound(null, realPastPos.x, realPastPos.y, realPastPos.z,
                WanYeSounds.TEMPORAL_SLASH.get(), SoundSource.PLAYERS, 0.95F, isMirage ? 1.02F : 0.92F);
        level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                realPastPos.x, realPastPos.y + tl.height * 0.5, realPastPos.z, 26, 0.65, 0.75, 0.65, 0.14);

        WanYeNetworking.broadcast(attacker, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_TEMPORAL_SNAP, attacker.getId(),
                fromPos.x, fromPos.y + tl.height * 0.55, fromPos.z,
                realPastPos.x, realPastPos.y + tl.height * 0.55, realPastPos.z,
                isMirage ? 1.0F : 0.0F, 28.0F));

        if (destroyedBlockCount > 0 || rescuedCount > 0) {
            if (rescuedCount > 0 && destroyedBlockCount > 0) {
                attacker.displayClientMessage(
                        Component.translatable("message.wanyeyouri.temporal_past_undone_and_saved", destroyedBlockCount, rescuedCount)
                                .withStyle(ChatFormatting.GOLD),
                        true);
            } else if (rescuedCount > 0) {
                attacker.displayClientMessage(
                        Component.translatable("message.wanyeyouri.temporal_past_saved_only", rescuedCount)
                                .withStyle(ChatFormatting.GOLD),
                        true);
            } else {
                attacker.displayClientMessage(
                        Component.translatable("message.wanyeyouri.temporal_past_undone", destroyedBlockCount)
                                .withStyle(ChatFormatting.GOLD),
                        true);
            }
        } else {
            attacker.displayClientMessage(
                    Component.translatable("message.wanyeyouri.temporal_past_severed")
                            .withStyle(ChatFormatting.GOLD),
                    true);
        }

        TIMELINES.remove(tl.uuid);
        // 立刻刷新一次客户端虚影列表，让被斩断的过去虚影即刻崩散消失
        if (isPastModeEnabled(attacker.getUUID())) {
            syncPastEchoesForPlayer(attacker);
        }
    }

    private static void syncPastEchoesForPlayer(ServerPlayer sp) {
        ServerLevel sl = sp.serverLevel();
        long now = sl.getGameTime();
        List<PastEchoEntry> entries = new ArrayList<>();

        for (EntityTimeline tl : TIMELINES.values()) {
            if (!tl.dim.equals(sl.dimension())) continue;
            if (tl.lastKnownPos.distanceToSqr(sp.position()) > TRACK_RADIUS * TRACK_RADIUS) continue;

            PosSample past = tl.pickPastSample(now);
            if (past == null) continue;
            boolean dead = tl.deadSinceTick >= 0L;
            float linger = dead
                    ? Mth.clamp(1.0F - (now - tl.deadSinceTick) / (float) DEAD_GHOST_LINGER_TICKS, 0.08F, 1.0F)
                    : 1.0F;
            Entity live = sl.getEntity(tl.uuid);
            if (!isStrikeable(tl, live, true)) continue;
            int eid = (live != null && live.isAlive()) ? live.getId() : -1;
            Vec3 cur = (live != null && live.isAlive()) ? live.position() : tl.lastKnownPos;
            float curYaw = (live != null && live.isAlive()) ? live.getYRot() : tl.lastYaw;
            Vec3 pastDrawPos = effectivePastPos(tl, past, live);
            PosSample effectiveAnchor = new PosSample(past.tick, pastDrawPos, past.yaw, past.headYaw, past.xRot);
            List<TrailNode> trail = tl.buildTrailNodes(effectiveAnchor, cur, curYaw);

            entries.add(new PastEchoEntry(
                    eid, tl.uuid, tl.entityTypeId,
                    pastDrawPos.x, pastDrawPos.y, pastDrawPos.z,
                    cur.x, cur.y, cur.z,
                    past.yaw, past.headYaw, past.xRot, tl.width, tl.height,
                    linger, tl.hasUndoableActions(), trail));
            if (entries.size() >= TemporalEchoPayload.MAX_ENTRIES) break;
        }
        WanYeNetworking.sendToPlayer(sp, new TemporalEchoPayload(true, entries));
    }

    private static Vec3 effectivePastPos(EntityTimeline tl, PosSample past, Entity live) {
        if (tl.deadSinceTick < 0L && live != null && live.isAlive()) {
            Vec3 cur = live.position();
            if (past.pos.distanceToSqr(cur) < 0.45) {
                float yawRad = (float) Math.toRadians(past.yaw);
                return cur.add(Mth.sin(yawRad) * 2.1, 0.0, -Mth.cos(yawRad) * 2.1);
            }
        }
        return past.pos;
    }

    private static double rayConeScore(Vec3 eye, Vec3 dir, Vec3 point, double maxRange, double minDot) {
        Vec3 to = point.subtract(eye);
        double dist = to.length();
        if (dist < 0.8 || dist > maxRange) return Double.MAX_VALUE;
        double dot = to.scale(1.0 / dist).dot(dir);
        if (dot < minDot) return Double.MAX_VALUE;
        return (1.0 - dot) * 80.0 + dist * 0.02;
    }

    private static boolean holdsBlade(ServerPlayer sp) {
        return sp.getMainHandItem().is(WanYeItems.blade()) || sp.getOffhandItem().is(WanYeItems.blade());
    }
}
