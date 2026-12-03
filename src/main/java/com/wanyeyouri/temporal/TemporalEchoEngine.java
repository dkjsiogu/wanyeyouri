package com.wanyeyouri.temporal;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaCausalEngine;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.TemporalEchoPayload;
import com.wanyeyouri.network.TemporalEchoPayload.EchoEntry;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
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
 * 「斩三世」（过去 · 现在 · 未来）服务端时间线引擎。
 *
 * <ul>
 *   <li><b>过去虚影（冷靛青）</b>：记录持刃玩家周围生灵近 12 秒轨迹与因果行为（含苦力怕爆炸、攻击伤害）；
 *       即便目标已经爆炸身亡，其过去虚影仍会滞留 12 秒——一刀斩断其过去虚影，目标死于过去那一刻，
 *       此后一切行动与爆炸坑洞统统回溯抹除！</li>
 *   <li><b>未来虚影（琥珀鎏金）</b>：读取生物真实 AI 寻路节点或运动矢量预测约 2.5 秒后的落点；
 *       一刀斩中未来虚影即刻「命运锁定」，牵引生物步入那一点，抵达或倒计时终了瞬间在未来时空爆发必杀一斩！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class TemporalEchoEngine {
    /** 过去虚影默认回溯 ~3 秒（60 tick），死后仍滞留 12 秒（240 tick）可供斩杀回溯！ */
    public static final int PAST_LOOKBACK_TICKS = 60;
    public static final int DEAD_GHOST_LINGER_TICKS = 240;
    public static final int FATE_LOCK_DURATION_TICKS = 52;
    private static final int MAX_SAMPLES_PER_ENTITY = 80;
    private static final double TRACK_RADIUS = 46.0;

    private record PosSample(long tick, Vec3 pos, float yaw) {
    }

    private record SavedBlock(BlockPos pos, BlockState state) {
    }

    private record CausalAction(long tick, ResourceKey<Level> dim, Vec3 origin,
                                List<SavedBlock> destroyedBlocks, Map<UUID, Float> victimDamage) {
    }

    private static final class EntityTimeline {
        final UUID uuid;
        int lastEntityId;
        final ResourceKey<Level> dim;
        final String entityTypeId;
        final float width, height;
        final Deque<PosSample> samples = new ArrayDeque<>();
        final List<CausalAction> actions = new ArrayList<>();
        Vec3 lastKnownPos;
        float lastYaw;
        long lastSeenTick;
        long deadSinceTick = -1L;

        EntityTimeline(LivingEntity e, long tick) {
            this.uuid = e.getUUID();
            this.lastEntityId = e.getId();
            this.dim = e.level().dimension();
            this.entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
            this.width = Math.max(0.5F, e.getBbWidth());
            this.height = Math.max(0.8F, e.getBbHeight());
            this.lastKnownPos = e.position();
            this.lastYaw = e.getYRot();
            this.lastSeenTick = tick;
            samples.addLast(new PosSample(tick, e.position(), e.getYRot()));
        }

        void recordSample(LivingEntity e, long tick) {
            this.lastEntityId = e.getId();
            this.lastKnownPos = e.position();
            this.lastYaw = e.getYRot();
            this.lastSeenTick = tick;
            this.deadSinceTick = -1L;
            samples.addLast(new PosSample(tick, e.position(), e.getYRot()));
            while (samples.size() > MAX_SAMPLES_PER_ENTITY) {
                samples.removeFirst();
            }
        }

        /** 取回约 ~3 秒前（或最早可用）的过去位置采样。 */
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
    }

    private static final class FateLock {
        final UUID entityUuid;
        final int entityId;
        final ResourceKey<Level> dim;
        final String entityTypeId;
        final Vec3 futurePos;
        final float yaw, width, height;
        final UUID casterUuid;
        int ticksLeft;
        final int totalTicks;

        FateLock(LivingEntity target, Vec3 futurePos, float yaw, UUID casterUuid, int durationTicks) {
            this.entityUuid = target.getUUID();
            this.entityId = target.getId();
            this.dim = target.level().dimension();
            this.entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString();
            this.futurePos = futurePos;
            this.yaw = yaw;
            this.width = Math.max(0.5F, target.getBbWidth());
            this.height = Math.max(0.8F, target.getBbHeight());
            this.casterUuid = casterUuid;
            this.ticksLeft = durationTicks;
            this.totalTicks = Math.max(10, durationTicks);
        }
    }

    private static final Set<UUID> SIGHT_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, EntityTimeline> TIMELINES = new ConcurrentHashMap<>();
    private static final Map<UUID, FateLock> FATE_LOCKS = new ConcurrentHashMap<>();
    private static int tickCounter = 0;

    private TemporalEchoEngine() {
    }

    public static void clearAll() {
        SIGHT_PLAYERS.clear();
        TIMELINES.clear();
        FATE_LOCKS.clear();
        tickCounter = 0;
    }

    public static boolean isTemporalSightEnabled(UUID playerUuid) {
        return SIGHT_PLAYERS.contains(playerUuid);
    }

    public static boolean toggleTemporalSight(ServerPlayer sp) {
        boolean next = !SIGHT_PLAYERS.contains(sp.getUUID());
        setTemporalSight(sp, next);
        return next;
    }

    public static void setTemporalSight(ServerPlayer sp, boolean enabled) {
        if (enabled) {
            SIGHT_PLAYERS.add(sp.getUUID());
        } else {
            SIGHT_PLAYERS.remove(sp.getUUID());
            WanYeNetworking.sendToPlayer(sp, new TemporalEchoPayload(false, List.of()));
        }
    }

    public static int activeFateLockCount() {
        return FATE_LOCKS.size();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
    }

    /** 捕获爆炸（如苦力怕自爆）前的完整方块状态并归因给爆炸主体，供斩杀其过去虚影时彻底复原坑洞！ */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        Entity causer = event.getExplosion().getDirectSourceEntity();
        if (causer == null) {
            causer = event.getExplosion().getIndirectSourceEntity();
        }
        if (!(causer instanceof LivingEntity living) || living instanceof Player) return;

        long now = sl.getGameTime();
        EntityTimeline tl = TIMELINES.computeIfAbsent(living.getUUID(), id -> new EntityTimeline(living, now));
        List<SavedBlock> saved = new ArrayList<>(event.getAffectedBlocks().size());
        for (BlockPos pos : event.getAffectedBlocks()) {
            BlockState st = sl.getBlockState(pos);
            if (!st.isAir()) {
                saved.add(new SavedBlock(pos.immutable(), st));
            }
        }
        if (!saved.isEmpty()) {
            tl.actions.add(new CausalAction(now, sl.dimension(), living.position(), saved, new HashMap<>()));
            // 若该苦力怕随之自爆消亡，立即标记为滞留过去残影（12 秒内可随时斩杀撤回爆炸！）
            if (tl.deadSinceTick < 0L) {
                tl.deadSinceTick = now;
            }
        }
    }

    /** 记录怪物对其他生灵/玩家造成的伤害，斩杀其过去虚影时一并撤销伤害！ */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof LivingEntity living) || living instanceof Player) return;
        EntityTimeline tl = TIMELINES.get(living.getUUID());
        if (tl == null) return;
        Map<UUID, Float> dmg = new HashMap<>();
        dmg.put(event.getEntity().getUUID(), event.getNewDamage());
        tl.actions.add(new CausalAction(sl.getGameTime(), sl.dimension(), living.position(), List.of(), dmg));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        EntityTimeline tl = TIMELINES.get(event.getEntity().getUUID());
        if (tl != null && tl.deadSinceTick < 0L) {
            tl.deadSinceTick = sl.getGameTime();
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        tickCounter++;

        // 1) 每 2 tick 静默记录所有持有神兵（或开启三世视界）玩家周围生灵的时间线轨迹
        if (tickCounter % 2 == 0) {
            sampleNearbyTimelines(server);
        }

        // 2) 每 tick 推进「未来命运锁定」：牵引生物步入未来落点，抵达或倒计时归零瞬间引爆未来斩！
        if (!FATE_LOCKS.isEmpty()) {
            stepFateLocks(server);
        }

        // 3) 每 3 tick 向开启「三世视界」的玩家推送周围所有过去虚影、未来虚影与命运锁定坐标
        if (tickCounter % 3 == 0 && !SIGHT_PLAYERS.isEmpty()) {
            syncEchoesToViewers(server);
        }
    }

    private static void sampleNearbyTimelines(MinecraftServer server) {
        Set<UUID> seenAlive = new HashSet<>();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (!SIGHT_PLAYERS.contains(sp.getUUID()) && !holdsBlade(sp)) continue;
            ServerLevel sl = sp.serverLevel();
            long now = sl.getGameTime();
            AABB box = sp.getBoundingBox().inflate(TRACK_RADIUS);
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent != sp && ent.isAlive() && !(ent instanceof Player) && !(ent instanceof ArmorStand))) {
                seenAlive.add(e.getUUID());
                EntityTimeline tl = TIMELINES.get(e.getUUID());
                if (tl == null) {
                    TIMELINES.put(e.getUUID(), new EntityTimeline(e, now));
                } else {
                    tl.recordSample(e, now);
                }
            }
        }

        // 清理超期失联且无残留因果的时间线；对已死亡/爆炸的实体保留 12 秒过去虚影！
        Iterator<Map.Entry<UUID, EntityTimeline>> it = TIMELINES.entrySet().iterator();
        while (it.hasNext()) {
            EntityTimeline tl = it.next().getValue();
            ServerLevel sl = server.getLevel(tl.dim);
            if (sl == null) {
                it.remove();
                continue;
            }
            long now = sl.getGameTime();
            if (!seenAlive.contains(tl.uuid)) {
                Entity ent = sl.getEntity(tl.uuid);
                if (ent == null || !ent.isAlive()) {
                    if (tl.deadSinceTick < 0L) {
                        tl.deadSinceTick = now;
                    }
                    if (now - tl.deadSinceTick > DEAD_GHOST_LINGER_TICKS || now < tl.deadSinceTick) {
                        it.remove();
                    }
                } else if (now - tl.lastSeenTick > 200L) {
                    it.remove();
                }
            }
        }
    }

    private static void stepFateLocks(MinecraftServer server) {
        Iterator<Map.Entry<UUID, FateLock>> it = FATE_LOCKS.entrySet().iterator();
        while (it.hasNext()) {
            FateLock lock = it.next().getValue();
            ServerLevel sl = server.getLevel(lock.dim);
            if (sl == null) {
                it.remove();
                continue;
            }
            Entity raw = sl.getEntity(lock.entityUuid);
            if (!(raw instanceof LivingEntity target) || !target.isAlive()) {
                it.remove();
                continue;
            }

            lock.ticksLeft--;
            Vec3 cur = target.position();
            Vec3 toDest = lock.futurePos.subtract(cur);
            double hDist = Math.hypot(toDest.x, toDest.z);

            // 命运牵引：强制生物 AI 朝被锁定的未来坐标行进，若卡住则施加温和命运引力牵引！
            if (target instanceof Mob mob && hDist > 0.6) {
                if (lock.ticksLeft % 6 == 0) {
                    mob.getNavigation().moveTo(lock.futurePos.x, lock.futurePos.y, lock.futurePos.z, 1.38);
                }
            }
            if (hDist > 0.75) {
                Vec3 step = new Vec3(toDest.x, 0, toDest.z).normalize().scale(0.14);
                Vec3 vel = target.getDeltaMovement();
                target.setDeltaMovement(Mth.lerp(0.35, vel.x, step.x), vel.y, Mth.lerp(0.35, vel.z, step.z));
                target.hurtMarked = true;
            }

            // 抵达未来坐标或倒计时归零：延迟的未来一刀在此刻轰然爆发！
            if (hDist <= 1.15 || lock.ticksLeft <= 0) {
                detonateFutureSlash(sl, server, target, lock);
                it.remove();
            }
        }
    }

    private static void detonateFutureSlash(ServerLevel sl, MinecraftServer server, LivingEntity target, FateLock lock) {
        ServerPlayer caster = server.getPlayerList().getPlayer(lock.casterUuid);
        target.teleportTo(lock.futurePos.x, lock.futurePos.y, lock.futurePos.z);

        Vec3 center = lock.futurePos.add(0, target.getBbHeight() * 0.55, 0);
        sl.playSound(null, center.x, center.y, center.z,
                WanYeSounds.TEMPORAL_SLASH.get(), SoundSource.PLAYERS, 1.05F, 1.18F);
        sl.playSound(null, center.x, center.y, center.z,
                WanYeSounds.BLADE_SLASH.get(), SoundSource.PLAYERS, 0.88F, 1.05F);
        sl.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                center.x, center.y, center.z, 26, 0.85, 0.9, 0.85, 0.16);

        if (caster != null) {
            Vec3 slashDir = caster.getLookAngle().normalize();
            WanYeNetworking.broadcast(caster, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_TEMPORAL_SNAP, caster.getId(),
                    target.position().x, target.position().y + 1.0, target.position().z,
                    center.x, center.y, center.z,
                    1.0F, 26.0F));
            WanYeNetworking.broadcast(caster, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_SLASH, caster.getId(),
                    center.x - slashDir.x * 2.2, center.y, center.z - slashDir.z * 2.2,
                    slashDir.x, slashDir.y, slashDir.z,
                    -28.0F, 1.35F));
            NirvanaCausalEngine.executeMirageDecapitation(sl, caster, target);
            caster.displayClientMessage(
                    Component.translatable("message.wanyeyouri.temporal_future_detonated").withStyle(ChatFormatting.GOLD),
                    true);
        } else {
            target.hurt(NirvanaCausalEngine.causalSource(sl, null), Float.MAX_VALUE);
            if (target.isAlive()) {
                target.setHealth(0.0F);
                target.die(NirvanaCausalEngine.causalSource(sl, null));
            }
        }
    }

    /**
     * 当玩家挥斩或释放「万业蜃楼」时调用：检测准心是否斩中任一「过去虚影」或「未来虚影」！
     *
     * @return {@code true} 若成功斩中三世虚影并触发过去回溯或未来命运锁定
     */
    public static boolean tryStrikeTemporalEcho(ServerLevel level, ServerPlayer attacker,
                                                Vec3 eye, Vec3 look, double maxRange) {
        long now = level.getGameTime();
        Vec3 dir = look.normalize();
        double minDot = Math.cos(Math.toRadians(14.5));

        EntityTimeline bestPastTl = null;
        PosSample bestPastSample = null;
        double bestPastScore = Double.MAX_VALUE;

        LivingEntity bestFutureEnt = null;
        Vec3 bestFuturePos = null;
        float bestFutureYaw = 0.0F;
        double bestFutureScore = Double.MAX_VALUE;

        for (EntityTimeline tl : TIMELINES.values()) {
            if (!tl.dim.equals(level.dimension())) continue;
            PosSample past = tl.pickPastSample(now);
            if (past == null) continue;
            boolean isDead = tl.deadSinceTick >= 0L;
            Entity live = level.getEntity(tl.uuid);
            Vec3 pastPosEffective = effectivePastPos(tl, past, live);
            Vec3 pastCenter = pastPosEffective.add(0, tl.height * 0.5, 0);
            double score = rayConeScore(eye, dir, pastCenter, maxRange, minDot);
            if (score < bestPastScore) {
                boolean closerToPastThanLive = true;
                if (live != null && live.isAlive()) {
                    double liveScore = rayConeScore(eye, dir, live.getBoundingBox().getCenter(), maxRange, minDot);
                    if (liveScore < score * 0.85) {
                        closerToPastThanLive = false;
                    }
                }
                if (closerToPastThanLive) {
                    bestPastScore = score;
                    bestPastTl = tl;
                    bestPastSample = new PosSample(past.tick, pastPosEffective, past.yaw);
                }
            }

            // 检测未来虚影（仅活体）
            if (!isDead && !FATE_LOCKS.containsKey(tl.uuid)) {
                Entity raw = level.getEntity(tl.uuid);
                if (raw instanceof LivingEntity liveFuture && liveFuture.isAlive()) {
                    Vec3 fPos = predictFuturePos(level, liveFuture);
                    if (fPos != null) {
                        Vec3 fCenter = fPos.add(0, liveFuture.getBbHeight() * 0.5, 0);
                        double fScore = rayConeScore(eye, dir, fCenter, maxRange, minDot);
                        double liveScore = rayConeScore(eye, dir, liveFuture.getBoundingBox().getCenter(), maxRange, minDot);
                        if (fScore < bestFutureScore && fScore <= liveScore * 1.15) {
                            bestFutureScore = fScore;
                            bestFutureEnt = liveFuture;
                            bestFuturePos = fPos;
                            bestFutureYaw = liveFuture.getYRot();
                        }
                    }
                }
            }
        }

        if (bestPastTl == null && bestFutureEnt == null) {
            return false;
        }

        // 在过去虚影与未来虚影之间，择更靠近准心者生效
        if (bestPastTl != null && bestPastScore <= bestFutureScore) {
            executePastSeverance(level, attacker, bestPastTl, bestPastSample);
            return true;
        } else if (bestFutureEnt != null && bestFuturePos != null) {
            lockFutureFate(level, attacker, bestFutureEnt, bestFuturePos, bestFutureYaw);
            return true;
        }
        return false;
    }

    /**
     * 斩断「过去虚影」：目标死在过去那个地点，其后续一切移动、爆炸坑洞与伤害彻底消弭！
     */
    private static void executePastSeverance(ServerLevel level, ServerPlayer attacker,
                                             EntityTimeline tl, PosSample pastSample) {
        Vec3 pastPos = pastSample.pos;
        Vec3 fromPos = tl.lastKnownPos;

        // 1) 若实体仍在世，瞬间回拉至过去那一刻的坐标并因果枭首——他后续的活动彻底不复存在！
        Entity live = level.getEntity(tl.uuid);
        if (live instanceof LivingEntity living && living.isAlive()) {
            fromPos = living.position();
            living.teleportTo(pastPos.x, pastPos.y, pastPos.z);
            NirvanaCausalEngine.executeMirageDecapitation(level, attacker, living);
        }

        // 2) 回溯撤销该实体自 pastSample.tick 之后造成的一切爆炸坑洞与伤害！
        int restoredBlocks = 0;
        MinecraftServer server = level.getServer();
        for (int i = tl.actions.size() - 1; i >= 0; i--) {
            CausalAction act = tl.actions.get(i);
            if (act.tick < pastSample.tick - 40L) continue;
            ServerLevel actLvl = server.getLevel(act.dim);
            if (actLvl != null) {
                for (SavedBlock sb : act.destroyedBlocks) {
                    if (actLvl.hasChunk(sb.pos.getX() >> 4, sb.pos.getZ() >> 4)) {
                        actLvl.setBlock(sb.pos, sb.state, Block.UPDATE_ALL);
                        restoredBlocks++;
                    }
                }
                for (Map.Entry<UUID, Float> vd : act.victimDamage.entrySet()) {
                    Entity v = actLvl.getEntity(vd.getKey());
                    if (v instanceof LivingEntity lv && lv.isAlive()) {
                        lv.heal(vd.getValue());
                    }
                }
            }
        }

        // 3) 播放斩三世回溯音效、冷青时间断裂特效 + 若回溯了爆炸坑洞则闪现水平扫描线！
        level.playSound(null, pastPos.x, pastPos.y, pastPos.z,
                WanYeSounds.TEMPORAL_SLASH.get(), SoundSource.PLAYERS, 1.05F, 0.90F);
        WanYeNetworking.broadcast(attacker, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_TEMPORAL_SNAP, attacker.getId(),
                fromPos.x, fromPos.y + 0.9, fromPos.z,
                pastPos.x, pastPos.y + 0.9, pastPos.z,
                0.0F, 28.0F));
        if (restoredBlocks > 0) {
            WanYeNetworking.broadcast(attacker, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_CAUSAL_CORRECTION_HUD, attacker.getId(),
                    pastPos.x, pastPos.y, pastPos.z, 0, 0, 0,
                    0.85F, 26.0F));
            level.playSound(null, pastPos.x, pastPos.y, pastPos.z,
                    WanYeSounds.CAUSAL_REWIND.get(), SoundSource.PLAYERS, 0.72F, 1.15F);
            attacker.displayClientMessage(
                    Component.translatable("message.wanyeyouri.temporal_past_undone", restoredBlocks)
                            .withStyle(ChatFormatting.AQUA),
                    true);
        } else {
            attacker.displayClientMessage(
                    Component.translatable("message.wanyeyouri.temporal_past_severed")
                            .withStyle(ChatFormatting.AQUA),
                    true);
        }

        TIMELINES.remove(tl.uuid);
        FATE_LOCKS.remove(tl.uuid);
    }

    /**
     * 斩中「未来虚影」：将生物命运钉死在预测的未来落点，抵达或倒计时终了即刻在未来爆发必杀一刀！
     */
    private static void lockFutureFate(ServerLevel level, ServerPlayer attacker,
                                       LivingEntity target, Vec3 futurePos, float yaw) {
        FateLock lock = new FateLock(target, futurePos, yaw, attacker.getUUID(), FATE_LOCK_DURATION_TICKS);
        FATE_LOCKS.put(target.getUUID(), lock);
        if (target instanceof Mob mob) {
            mob.getNavigation().moveTo(futurePos.x, futurePos.y, futurePos.z, 1.38);
        }
        level.playSound(null, futurePos.x, futurePos.y, futurePos.z,
                WanYeSounds.TEMPORAL_SLASH.get(), SoundSource.PLAYERS, 0.92F, 1.32F);
        WanYeNetworking.broadcast(attacker, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_TEMPORAL_SNAP, attacker.getId(),
                target.getX(), target.getY() + 0.9, target.getZ(),
                futurePos.x, futurePos.y + 0.9, futurePos.z,
                1.0F, 22.0F));
        attacker.displayClientMessage(
                Component.translatable("message.wanyeyouri.temporal_future_locked")
                        .withStyle(ChatFormatting.GOLD),
                true);
    }

    /** 基于生物真实 AI 寻路路径或运动矢量预测约 2.5 秒后的未来坐标。 */
    public static Vec3 predictFuturePos(ServerLevel level, LivingEntity entity) {
        if (entity instanceof Mob mob) {
            Path path = mob.getNavigation().getPath();
            if (path != null && !path.isDone() && path.getNodeCount() > 0) {
                int idx = Math.min(path.getNodeCount() - 1, path.getNextNodeIndex() + 4);
                Node node = path.getNode(idx);
                Vec3 p = new Vec3(node.x + 0.5, node.y, node.z + 0.5);
                if (p.distanceToSqr(entity.position()) >= 1.5) {
                    return p;
                }
            }
        }
        Vec3 vel = entity.getDeltaMovement();
        Vec3 horiz = new Vec3(vel.x, 0.0, vel.z);
        Vec3 dir;
        double dist;
        if (horiz.lengthSqr() > 0.0025) {
            dir = horiz.normalize();
            dist = Mth.clamp(horiz.length() * 24.0, 2.8, 5.8);
        } else {
            float yawRad = (float) Math.toRadians(entity.getYRot());
            dir = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
            dist = 3.6;
        }
        Vec3 raw = entity.position().add(dir.scale(dist));
        // 温和贴地吸附（上下 3 格寻找站立面）
        BlockPos base = BlockPos.containing(raw.x, raw.y, raw.z);
        if (level.hasChunk(base.getX() >> 4, base.getZ() >> 4)) {
            for (int dy = 2; dy >= -3; dy--) {
                BlockPos feet = base.offset(0, dy, 0);
                if (level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                        && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) {
                    return new Vec3(raw.x, feet.getY(), raw.z);
                }
            }
        }
        return raw;
    }

    private static void syncEchoesToViewers(MinecraftServer server) {
        for (UUID viewerId : SIGHT_PLAYERS) {
            ServerPlayer sp = server.getPlayerList().getPlayer(viewerId);
            if (sp == null) continue;
            ServerLevel sl = sp.serverLevel();
            long now = sl.getGameTime();
            List<EchoEntry> entries = new ArrayList<>();

            for (EntityTimeline tl : TIMELINES.values()) {
                if (!tl.dim.equals(sl.dimension())) continue;
                if (tl.lastKnownPos.distanceToSqr(sp.position()) > TRACK_RADIUS * TRACK_RADIUS) continue;

                // 1) 过去虚影
                PosSample past = tl.pickPastSample(now);
                if (past != null) {
                    boolean dead = tl.deadSinceTick >= 0L;
                    float prog = dead
                            ? Mth.clamp(1.0F - (now - tl.deadSinceTick) / (float) DEAD_GHOST_LINGER_TICKS, 0.05F, 1.0F)
                            : 1.0F;
                    Entity live = sl.getEntity(tl.uuid);
                    int eid = (live != null && live.isAlive()) ? live.getId() : -1;
                    Vec3 cur = (live != null && live.isAlive()) ? live.position() : tl.lastKnownPos;
                    Vec3 pastDrawPos = effectivePastPos(tl, past, live);
                    entries.add(new EchoEntry(
                            TemporalEchoPayload.KIND_PAST, eid, tl.uuid, tl.entityTypeId,
                            pastDrawPos.x, pastDrawPos.y, pastDrawPos.z,
                            cur.x, cur.y, cur.z,
                            past.yaw, tl.width, tl.height, prog));

                    // 2) 未来虚影或已命运锁定虚影（仅活体）
                    if (live instanceof LivingEntity living && living.isAlive()) {
                        FateLock lock = FATE_LOCKS.get(tl.uuid);
                        if (lock != null) {
                            float lockProg = 1.0F - (lock.ticksLeft / (float) lock.totalTicks);
                            entries.add(new EchoEntry(
                                    TemporalEchoPayload.KIND_FATE_LOCKED, living.getId(), tl.uuid, tl.entityTypeId,
                                    lock.futurePos.x, lock.futurePos.y, lock.futurePos.z,
                                    cur.x, cur.y, cur.z,
                                    lock.yaw, lock.width, lock.height, lockProg));
                        } else {
                            Vec3 futurePos = predictFuturePos(sl, living);
                            if (futurePos != null) {
                                entries.add(new EchoEntry(
                                        TemporalEchoPayload.KIND_FUTURE, living.getId(), tl.uuid, tl.entityTypeId,
                                        futurePos.x, futurePos.y, futurePos.z,
                                        cur.x, cur.y, cur.z,
                                        living.getYRot(), tl.width, tl.height, 1.0F));
                            }
                        }
                    }
                }
                if (entries.size() >= 96) break;
            }
            WanYeNetworking.sendToPlayer(sp, new TemporalEchoPayload(true, entries));
        }
    }

    private static Vec3 effectivePastPos(EntityTimeline tl, PosSample past, Entity live) {
        if (tl.deadSinceTick < 0L && live != null && live.isAlive()) {
            Vec3 cur = live.position();
            if (past.pos.distanceToSqr(cur) < 0.35) {
                float yawRad = (float) Math.toRadians(past.yaw);
                return cur.add(Mth.sin(yawRad) * 1.65, 0.0, -Mth.cos(yawRad) * 1.65);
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
