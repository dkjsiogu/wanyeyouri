package com.wanyeyouri.falseworld;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalLawEngine;
import com.wanyeyouri.falseworld.FalseWorldSavedData.FlightRecovery;
import com.wanyeyouri.item.NirvanaCausalEngine;
import com.wanyeyouri.item.NirvanaDomainHandler;
import com.wanyeyouri.item.PoMiBladeItem;
import com.wanyeyouri.network.FalseWorldSyncPayload;
import com.wanyeyouri.network.FalseWorldSyncPayload.FutureEchoEntry;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.registry.WanYeSounds;
import com.wanyeyouri.temporal.TemporalEchoEngine;
import com.wanyeyouri.trirealm.TriRealmEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.WindChargeItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 假世中的因果隔绝、原地留影和延迟兑现。 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class FalseWorldEngine {
    public static final int MAX_DURATION_TICKS = 300;
    public static final int EMERGENCY_DURATION_TICKS = 60;
    private static final int MANUAL_REENTRY_COOLDOWN_TICKS = 100;
    public static final int INSTANT_PREFETCH_COOLDOWN_TICKS = 8;
    public static final int CONDEMNED_DELAY_TICKS = 50;
    private static final int CONDEMNED_PULSE_TICKS = 10;
    private static final int CONDEMNED_TICKET_RADIUS = 2;
    private static final int CONDEMNED_MAX_AGE_TICKS = 6000;
    private static final long CHEAT_DEATH_COOLDOWN_TICKS = 600L;
    private static final int ACTION_MIN_GAP_TICKS = 2;
    private static final double SHELL_NOTICE_RADIUS = 40.0;
    private static final double ECHO_SYNC_RADIUS = 44.0;
    private static final double MIN_CLIENT_AIM_DOT = Math.cos(Math.toRadians(35.0));

    private static final ResourceLocation SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "false_world_speed");
    /** 与玩家 abilities 同文件原子落盘的临时飞行基线 NBT 键（杜绝 player.dat 与 SavedData 落盘时序窗口）。 */
    private static final String NBT_FLIGHT_RECOVERY = "wanyeyouri_fw_flight_recovery";

    public enum ExitReason {
        COMMIT_EXTRACT,
        ABORT_CLEAN
    }

    private record CondemnedKey(int sessionId, UUID target) {
    }

    private static final TicketType<CondemnedKey> CONDEMNED_TICKET =
            TicketType.create("wanyeyouri_condemned", Comparator.comparingInt(CondemnedKey::sessionId)
                    .thenComparing(CondemnedKey::target));

    private static final class PrefetchedVerdict {
        final CondemnedKey key;
        final int targetDeathGen;
        LivingEntity target;
        ServerLevel ticketLevel;
        ChunkPos ticketChunk;

        PrefetchedVerdict(int sessionId, LivingEntity target) {
            this.key = new CondemnedKey(sessionId, target.getUUID());
            this.targetDeathGen = target instanceof ServerPlayer ? deathGen(target.getUUID()) : 0;
            keepTargetLoaded(target);
        }

        void keepTargetLoaded(LivingEntity living) {
            target = living;
            if (living instanceof ServerPlayer) return;
            ServerLevel level = (ServerLevel) living.level();
            ChunkPos chunk = living.chunkPosition();
            level.resetEmptyTime();
            if (level == ticketLevel && chunk.equals(ticketChunk)) return;
            level.getChunkSource().addRegionTicket(CONDEMNED_TICKET, chunk, CONDEMNED_TICKET_RADIUS, key);
            releaseTicket();
            ticketLevel = level;
            ticketChunk = chunk;
        }

        void releaseTicket() {
            if (ticketLevel == null) return;
            ticketLevel.getChunkSource().removeRegionTicket(CONDEMNED_TICKET, ticketChunk,
                    CONDEMNED_TICKET_RADIUS, key);
            ticketLevel = null;
            ticketChunk = null;
        }
    }

    private static final class FalseWorldSession {
        final int sessionId;
        final ResourceKey<Level> anchorDim;
        final Vec3 anchorPos;
        final float anchorYaw;
        final boolean hadMayFly;
        final boolean hadFlying;
        final GameType activatedGameMode;
        final int maxTicks;
        int remainingTicks;
        int revision = 1;
        int tickAge = 0;
        boolean syncDirty = false;
        final Map<UUID, PrefetchedVerdict> verdicts = new LinkedHashMap<>();
        final Set<UUID> shellObservers = new HashSet<>();

        FalseWorldSession(int sessionId, ResourceKey<Level> anchorDim, Vec3 anchorPos,
                          float anchorYaw,
                          boolean hadMayFly, boolean hadFlying, GameType activatedGameMode, int maxTicks) {
            this.sessionId = sessionId;
            this.anchorDim = anchorDim;
            this.anchorPos = anchorPos;
            this.anchorYaw = anchorYaw;
            this.hadMayFly = hadMayFly;
            this.hadFlying = hadFlying;
            this.activatedGameMode = activatedGameMode;
            this.maxTicks = maxTicks;
            this.remainingTicks = maxTicks;
        }

        int totalBlades() {
            return verdicts.size();
        }
    }

    private record PendingCondemned(UUID caster, PrefetchedVerdict verdict, int dueTick, int queuedTick) {
    }

    private static final Map<UUID, FalseWorldSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> REENTRY_READY_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> INSTANT_PREFETCH_READY_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAST_ACTION_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PLAYER_DEATH_GEN = new ConcurrentHashMap<>();
    private static final List<PendingCondemned> PENDING_CONDEMNED = new ArrayList<>();
    private static final Set<UUID> CONDEMNED_EXECUTION_SET = ConcurrentHashMap.newKeySet();
    private static int nextSessionId = 1;

    private FalseWorldEngine() {
    }

    public static void clearAll() {
        for (FalseWorldSession session : SESSIONS.values()) {
            session.verdicts.values().forEach(PrefetchedVerdict::releaseTicket);
        }
        for (PendingCondemned pending : PENDING_CONDEMNED) pending.verdict().releaseTicket();
        PENDING_CONDEMNED.clear();
        SESSIONS.clear();
        REENTRY_READY_TICK.clear();
        INSTANT_PREFETCH_READY_TICK.clear();
        LAST_ACTION_TICK.clear();
        PLAYER_DEATH_GEN.clear();
        CONDEMNED_EXECUTION_SET.clear();
    }

    public static void resetCooldowns(UUID id) {
        REENTRY_READY_TICK.remove(id);
        INSTANT_PREFETCH_READY_TICK.remove(id);
        LAST_ACTION_TICK.remove(id);
    }

    private static int deathGen(UUID id) {
        return PLAYER_DEATH_GEN.getOrDefault(id, 0);
    }

    public static boolean isActive(UUID playerUuid) {
        return SESSIONS.containsKey(playerUuid);
    }

    public static boolean isActive(@Nullable ServerPlayer sp) {
        return sp != null && SESSIONS.containsKey(sp.getUUID());
    }

    public static int getActiveSessionId(UUID playerUuid) {
        FalseWorldSession s = SESSIONS.get(playerUuid);
        return s == null ? 0 : s.sessionId;
    }

    public static int getMarkedBladeCount(UUID playerUuid) {
        FalseWorldSession s = SESSIONS.get(playerUuid);
        return s == null ? 0 : s.totalBlades();
    }

    public static int getPendingCondemnedCount(UUID caster) {
        return (int) PENDING_CONDEMNED.stream().filter(pending -> pending.caster().equals(caster)).count();
    }

    /** 玩家是否处于假世因果隔绝中（绝对服从因果律即死执行）。 */
    public static boolean isIsolatedFrom(ServerPlayer victim, @Nullable Entity attacker) {
        UUID id = victim.getUUID();
        if (!SESSIONS.containsKey(id)) return false;
        return !CausalLawEngine.isUnderCausalExecution(id);
    }

    /** 破迷除信剑须手持生效；假世真界预取身法印置身物品栏任意格即可生效（解放双手）。 */
    public static boolean hasFalseWorldEligibility(ServerPlayer sp) {
        if (isHoldingPoMiBlade(sp)) return true;
        return hasSealInInventory(sp);
    }

    public static boolean isHoldingPoMiBlade(Player player) {
        return player.getMainHandItem().is(WanYeItems.poMiBlade())
                || player.getOffhandItem().is(WanYeItems.poMiBlade());
    }

    public static boolean hasSealInInventory(ServerPlayer sp) {
        if (sp.getMainHandItem().is(WanYeItems.falseWorldSeal())
                || sp.getOffhandItem().is(WanYeItems.falseWorldSeal())) {
            return true;
        }
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            if (sp.getInventory().getItem(i).is(WanYeItems.falseWorldSeal())) {
                return true;
            }
        }
        return false;
    }

    /** 供三界同观 / 溯往模式开启前主动干净退出假世。 */
    public static void abortIfActive(ServerPlayer sp) {
        if (SESSIONS.containsKey(sp.getUUID())) {
            exitSession(sp, ExitReason.ABORT_CLEAN);
        }
    }

    /** C2S 动作总入口（协议 v7：action 6..9）。 */
    public static void handleActionPacket(ServerPlayer sp, NirvanaActionPayload p) {
        if (!sp.isAlive() || sp.isSpectator() || !p.hasFiniteVectors()) return;
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        UUID id = sp.getUUID();
        int now = server.getTickCount();

        byte type = p.actionType();
        if (type == NirvanaActionPayload.ACTION_TOGGLE_FALSE_WORLD) {
            Integer last = LAST_ACTION_TICK.get(id);
            if (last != null && now - last >= 0 && now - last < ACTION_MIN_GAP_TICKS) return;
            LAST_ACTION_TICK.put(id, now);
            handleToggleFalseWorld(sp, p.targetEntityId());
            return;
        }
        if (type == NirvanaActionPayload.ACTION_PREFETCH_EXTRACT) {
            Integer last = LAST_ACTION_TICK.get(id);
            if (last != null && now - last >= 0 && now - last < ACTION_MIN_GAP_TICKS) return;
            LAST_ACTION_TICK.put(id, now);
            Vec3 eye = sp.getEyePosition();
            Vec3 look = sanitizeLook(sp, p.lx(), p.ly(), p.lz());
            handlePrefetchOrCancel(sp, eye, look, p.targetEntityId());
            return;
        }
        if (type != NirvanaActionPayload.ACTION_POMI_SLASH
                && type != NirvanaActionPayload.ACTION_POMI_RIGHT_SLASH) return;
        int currentSid = getActiveSessionId(id);
        if (!isHoldingPoMiBlade(sp) || p.targetEntityId() != currentSid) return;
        Vec3 eye = sp.getEyePosition();
        Vec3 look = sanitizeLook(sp, p.lx(), p.ly(), p.lz());
        if (type == NirvanaActionPayload.ACTION_POMI_RIGHT_SLASH) {
            PoMiBladeItem.handleRightSlashAction(sp, eye, look, currentSid > 0);
        } else {
            PoMiBladeItem.handleSlashAction(sp, eye, look, currentSid > 0);
        }
    }

    private static Vec3 sanitizeLook(ServerPlayer sp, double lx, double ly, double lz) {
        Vec3 serverLook = sp.getLookAngle().normalize();
        Vec3 clientLook = new Vec3(lx, ly, lz);
        if (!Double.isFinite(clientLook.x) || !Double.isFinite(clientLook.y) || !Double.isFinite(clientLook.z)
                || clientLook.lengthSqr() < 1e-6) {
            return serverLook;
        }
        clientLook = clientLook.normalize();
        return clientLook.dot(serverLook) >= MIN_CLIENT_AIM_DOT ? clientLook : serverLook;
    }

    /** H 键 / 法印右键：严格校验 sessionId 精确匹配（0=未激活，>0=激活会话号），彻底杜绝过期连击误触发！ */
    public static boolean handleToggleFalseWorld(ServerPlayer sp, int expectedSessionId) {
        UUID id = sp.getUUID();
        FalseWorldSession active = SESSIONS.get(id);
        int currentSid = active == null ? 0 : active.sessionId;
        if (expectedSessionId != currentSid) {
            return false;
        }
        if (active != null) {
            // 若在同 tick 丢弃最后一件资格道具后按 H，立即退出但走 ABORT_CLEAN（与 tick 失格中止语义严格一致！）
            exitSession(sp, hasFalseWorldEligibility(sp) ? ExitReason.COMMIT_EXTRACT : ExitReason.ABORT_CLEAN);
            return false;
        }
        if (!hasFalseWorldEligibility(sp)) return false;
        MinecraftServer server = sp.getServer();
        if (server == null) return false;
        int now = server.getTickCount();
        Integer readyAt = REENTRY_READY_TICK.get(id);
        if (readyAt != null && now < readyAt) {
            int remSec = Math.max(1, (readyAt - now + 19) / 20);
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.false_world_cooldown", remSec)
                            .withStyle(ChatFormatting.GRAY),
                    true);
            return false;
        }
        return enterSession(sp, MAX_DURATION_TICKS, false);
    }

    /** J 键和法印潜行右键共用真界预取入口。 */
    public static boolean handlePrefetchOrCancel(ServerPlayer sp, Vec3 eye, Vec3 look, int expectedSessionId) {
        if (expectedSessionId != 0 || isActive(sp) || !hasFalseWorldEligibility(sp)) return false;
        MinecraftServer server = sp.getServer();
        if (server == null || !sp.isAlive() || sp.isSpectator()) return false;
        UUID id = sp.getUUID();
        int now = server.getTickCount();
        Integer readyAt = INSTANT_PREFETCH_READY_TICK.get(id);
        if (readyAt != null && now - readyAt < 0) return false;
        INSTANT_PREFETCH_READY_TICK.put(id, now + INSTANT_PREFETCH_COOLDOWN_TICKS);
        return FuturePrefetchEngine.prefetch(sp, eye, look);
    }

    public static boolean enterSession(ServerPlayer sp, int durationTicks, boolean isEmergency) {
        MinecraftServer server = sp.getServer();
        if (server == null || !sp.isAlive() || sp.isSpectator()) return false;
        UUID id = sp.getUUID();
        if (SESSIONS.containsKey(id)) return true;

        // 严格双向互斥：先干净收尾三界同观、溯往模式与大日领域，再记录原始飞行基线！
        com.wanyeyouri.mingzi.ChangShiMingZiEngine.deactivateSession(sp, false);
        TriRealmEngine.forceDeactivate(sp);
        if (TemporalEchoEngine.isPastModeEnabled(id)) {
            TemporalEchoEngine.setPastMode(sp, false);
        }
        NirvanaDomainHandler.deactivateDomain(sp);
        if (sp.isUsingItem()) {
            sp.stopUsingItem();
        }
        PoMiBladeItem.invalidatePlayerCasts(id);

        boolean hadMayFly = sp.getAbilities().mayfly;
        boolean hadFlying = sp.getAbilities().flying;
        GameType activatedGameMode = sp.gameMode.getGameModeForPlayer();

        int sid = nextSessionId++;
        if (nextSessionId <= 0) nextSessionId = 1;
        FalseWorldSession session = new FalseWorldSession(
                sid,
                sp.serverLevel().dimension(),
                sp.position(),
                sp.getYRot(),
                hadMayFly,
                hadFlying,
                activatedGameMode,
                Math.max(20, durationTicks));
        SESSIONS.put(id, session);

        // 与玩家 abilities.mayfly 原子写入同一份 player.dat（杜绝 saveEverything 玩家先于世界落盘导致的飞行泄漏！）
        writePlayerFlightRecovery(sp, hadMayFly, hadFlying, activatedGameMode);
        FalseWorldSavedData.get(server).saveFlightRecovery(id,
                new FlightRecovery(hadMayFly, hadFlying, activatedGameMode));

        sp.getAbilities().mayfly = true;
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();
        applySpeedModifier(sp);
        redirectNearbyAggro(sp, session);

        // 全屏横向水墨切片降临 + 绿焰灵躯广播
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.FALSE_WORLD_ENTER.get(), SoundSource.PLAYERS, 0.96F, isEmergency ? 1.15F : 1.0F);
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_FALSE_WORLD_STATE, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(),
                session.anchorPos.x, session.anchorPos.y, session.anchorPos.z,
                1.0F, session.maxTicks));
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_INK_SLICE_REWRITE, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                0.0F, 16.0F)); // param1=0 -> ENTER ("假世真界预取身")
        sp.displayClientMessage(
                Component.translatable(isEmergency
                        ? "message.wanyeyouri.false_world_cheat_death"
                        : "message.wanyeyouri.false_world_enter")
                        .withStyle(ChatFormatting.GREEN),
                true);
        syncSessionToOwner(sp, session);
        return true;
    }

    /** 接触与剑斩对每个生命只记录一次因果。 */
    public static int recordPrefetchedHit(ServerPlayer attacker, ServerLevel level, Entity rawTarget,
                                          float damage, int addBlades) {
        FalseWorldSession session = SESSIONS.get(attacker.getUUID());
        Entity root = NirvanaCausalEngine.resolveRoot(rawTarget);
        if (session == null || !(root instanceof LivingEntity living) || living.level() != level
                || !isValidCombatTarget(attacker, living)) return 0;

        UUID id = living.getUUID();
        PrefetchedVerdict old = session.verdicts.get(id);
        if (old != null) {
            if (!(living instanceof ServerPlayer) || old.targetDeathGen == deathGen(id)) return session.totalBlades();
            old.releaseTicket();
        }
        session.verdicts.put(id, new PrefetchedVerdict(session.sessionId, living));
        session.revision++;
        session.syncDirty = true;
        level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                living.getX(), living.getY() + living.getBbHeight() * 0.55, living.getZ(),
                8, 0.35, 0.45, 0.35, 0.06);
        return session.totalBlades();
    }

    public static void exitSession(ServerPlayer sp, ExitReason reason) {
        UUID id = sp.getUUID();
        FalseWorldSession session = SESSIONS.remove(id);
        if (session == null) return;

        MinecraftServer server = sp.getServer();
        PoMiBladeItem.invalidatePlayerCasts(id);
        clearPlayerFlightRecovery(sp);
        if (server != null) {
            FalseWorldSavedData.get(server).consumeFlightRecovery(id);
            REENTRY_READY_TICK.put(id, server.getTickCount() + MANUAL_REENTRY_COOLDOWN_TICKS);
        }
        removeSpeedModifier(sp);
        reconcileFlightOnExit(sp, session.hadMayFly, session.hadFlying, session.activatedGameMode);
        sp.resetFallDistance();

        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_FALSE_WORLD_STATE, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 0.0F, 0.0F));
        WanYeNetworking.sendToPlayer(sp, FalseWorldSyncPayload.inactive(session.sessionId, session.revision + 1));

        int targets = session.verdicts.size();
        if (reason == ExitReason.COMMIT_EXTRACT && server != null && targets > 0) {
            int dueTick = server.getTickCount() + CONDEMNED_DELAY_TICKS;
            for (PrefetchedVerdict verdict : session.verdicts.values()) {
                PENDING_CONDEMNED.add(new PendingCondemned(id, verdict, dueTick, server.getTickCount()));
                LivingEntity target = findCondemnedTarget(server, verdict);
                if (target != null) {
                    broadcastCondemned(target, NirvanaEffectPayload.TYPE_CONDEMNED_MARK_PULSE, 0, CONDEMNED_PULSE_TICKS);
                }
            }
            WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_INK_SLICE_REWRITE, sp.getId(),
                    sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 1.0F, 18.0F));
            sp.displayClientMessage(Component.translatable(
                    "message.wanyeyouri.false_world_extract", targets).withStyle(ChatFormatting.GREEN), true);
        } else {
            session.verdicts.values().forEach(PrefetchedVerdict::releaseTicket);
            if (reason == ExitReason.COMMIT_EXTRACT) {
                sp.displayClientMessage(Component.translatable("message.wanyeyouri.false_world_exit_clean")
                        .withStyle(ChatFormatting.GRAY), true);
            }
        }
        session.verdicts.clear();
    }

    /** 假世因果隔绝期间禁止一切直接近战普攻绕过预取隔离（破迷除信剑走 ACTION_POMI_SLASH 无副作用烙印）。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerAttackInFalseWorld(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && SESSIONS.containsKey(sp.getUUID())) {
            event.setCanceled(true);
        }
    }

    /** 假世因果隔绝期间在物品使用前拦截原版弓弩/三叉戟/投掷药水等投射道具（杜绝生存模式投掷三叉戟扣道具吞实体！）。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickItemInFalseWorld(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || !SESSIONS.containsKey(sp.getUUID())) return;
        Item item = event.getItemStack().getItem();
        if (isBlockedFalseWorldProjectileItem(item)) {
            event.setCanceled(true);
        }
    }

    /** 拦截对着方块右键的烟花火箭/火焰弹等 Item.useOn 消耗（含 TNTBlock.useItemOn 火焰弹引爆路径，同时保留开门/拉杆等常规方块交互！）。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRightClickBlockInFalseWorld(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || !SESSIONS.containsKey(sp.getUUID())) return;
        Item item = event.getItemStack().getItem();
        if (isBlockedFalseWorldProjectileItem(item)) {
            event.setUseItem(TriState.FALSE);
            if (item instanceof FireChargeItem && event.getLevel().getBlockState(event.getPos()).is(Blocks.TNT)) {
                event.setUseBlock(TriState.FALSE);
            }
        }
    }

    private static boolean isBlockedFalseWorldProjectileItem(Item item) {
        return item instanceof ProjectileWeaponItem
                || item instanceof TridentItem
                || item instanceof ThrowablePotionItem
                || item instanceof EnderpearlItem
                || item instanceof SnowballItem
                || item instanceof EggItem
                || item instanceof WindChargeItem
                || item instanceof FireChargeItem
                || item instanceof ExperienceBottleItem
                || item instanceof FishingRodItem
                || item instanceof FireworkRocketItem;
    }

    /** 拦截假世玩家新发射的非三叉戟投射物（跳过区块重载 loadedFromDisk() 且绝不吞噬生存三叉戟实体）。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) return;
        if (event.getEntity() instanceof Projectile proj
                && !(proj instanceof ThrownTrident)
                && proj.getOwner() instanceof ServerPlayer sp
                && SESSIONS.containsKey(sp.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        // 1) 假世中玩家发出的任何常规/投射物/药水活伤一律拦截，保证真假世界双向因果隔绝！
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof ServerPlayer attackerSp
                && SESSIONS.containsKey(attackerSp.getUUID())
                && event.getEntity() != attackerSp) {
            event.setCanceled(true);
            return;
        }
        // 2) 假世中玩家自身免疫常规伤害（绝对服从因果律即死执行与深层虚空！）
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        if (!SESSIONS.containsKey(id)) return;
        if (CausalLawEngine.isUnderCausalExecution(id)) return;
        if (isDeepVoidDamage(event.getSource(), sp)) return;
        event.setCanceled(true);
        sp.serverLevel().sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                sp.getX(), sp.getY() + 1.0, sp.getZ(), 4, 0.35, 0.45, 0.35, 0.04);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMobChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getNewAboutToBeSetTarget() instanceof ServerPlayer sp)) return;
        FalseWorldSession session = SESSIONS.get(sp.getUUID());
        if (session == null) return;
        event.setCanceled(true);
        if (event.getEntity() instanceof Mob mob && mob.level() == sp.level()) {
            clearMobAggro(mob, sp);
            watchShell(mob, session);
        }
    }

    /** 记录玩家真实死亡代数，防止死亡重生后被前世预取标记误伤。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerActualDeath(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer sp) {
            PLAYER_DEATH_GEN.merge(sp.getUUID(), 1, Integer::sum);
        }
    }

    /** 「假世替死 · 预取生机」：致命伤刹那欺骗因果律（绝不覆盖因果律即死裁决、创造/旁观与深层虚空）。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPlayerFatalDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        if (CONDEMNED_EXECUTION_SET.contains(id)) return;
        if (SESSIONS.containsKey(id)) {
            exitSession(sp, ExitReason.ABORT_CLEAN);
            return;
        }
        if (CausalLawEngine.isUnderCausalExecution(id)) return;
        if (sp.isCreative() || sp.isSpectator() || isDeepVoidDamage(event.getSource(), sp)) return;
        if (!hasFalseWorldEligibility(sp)) return;

        MinecraftServer server = sp.getServer();
        if (server == null) return;
        FalseWorldSavedData saved = FalseWorldSavedData.get(server);
        long owTime = server.overworld().getGameTime();
        if (owTime < saved.getCheatDeathReady(id)) return;

        saved.setCheatDeathReady(id, owTime + CHEAT_DEATH_COOLDOWN_TICKS);
        event.setCanceled(true);
        sp.setHealth(Math.min(sp.getMaxHealth(), Math.max(1.0F, sp.getMaxHealth() * 0.40F)));
        sp.clearFire();
        sp.removeAllEffects();
        sp.invulnerableTime = 20;
        enterSession(sp, EMERGENCY_DURATION_TICKS, true);
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        reconcileSavedRecovery(sp);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        if (!event.isEndConquered()) PLAYER_DEATH_GEN.merge(id, 1, Integer::sum);
        PoMiBladeItem.invalidatePlayerCasts(id);
        if (SESSIONS.containsKey(id)) {
            exitSession(sp, ExitReason.ABORT_CLEAN);
        }
        reconcileSavedRecovery(sp);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        exitSession(sp, ExitReason.ABORT_CLEAN);
        PoMiBladeItem.invalidatePlayerCasts(id);
        LAST_ACTION_TICK.remove(id);
        // 刻意保留 REENTRY_READY_TICK 与 INSTANT_PREFETCH_READY_TICK，杜绝通过秒退重登绕过回气冷却！
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        PoMiBladeItem.invalidatePlayerCasts(sp.getUUID());
        if (SESSIONS.containsKey(sp.getUUID())) {
            exitSession(sp, ExitReason.ABORT_CLEAN);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer observer
                && event.getTarget() instanceof ServerPlayer target) {
            FalseWorldSession s = SESSIONS.get(target.getUUID());
            if (s != null) {
                WanYeNetworking.sendToPlayer(observer, new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_FALSE_WORLD_STATE, target.getId(),
                        target.getX(), target.getY(), target.getZ(),
                        s.anchorPos.x, s.anchorPos.y, s.anchorPos.z,
                        1.0F, s.remainingTicks));
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (ServerPlayer sp : event.getServer().getPlayerList().getPlayers()) {
            if (SESSIONS.containsKey(sp.getUUID())) {
                exitSession(sp, ExitReason.ABORT_CLEAN);
            }
        }
        clearAll();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        tickCondemned(server);
        if (SESSIONS.isEmpty()) return;

        List<ServerPlayer> toCommit = new ArrayList<>();
        List<ServerPlayer> toAbort = new ArrayList<>();
        for (Map.Entry<UUID, FalseWorldSession> entry : SESSIONS.entrySet()) {
            UUID id = entry.getKey();
            FalseWorldSession s = entry.getValue();
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) {
                if (SESSIONS.remove(id, s)) s.verdicts.values().forEach(PrefetchedVerdict::releaseTicket);
                continue;
            }
            if (!sp.isAlive() || sp.isSpectator()
                    || !sp.serverLevel().dimension().equals(s.anchorDim)
                    || !hasFalseWorldEligibility(sp)) {
                toAbort.add(sp);
                continue;
            }
            s.tickAge++;
            s.remainingTicks--;
            sp.resetFallDistance();
            if (!sp.getAbilities().mayfly) {
                sp.getAbilities().mayfly = true;
                sp.onUpdateAbilities();
            }

            ServerLevel sl = sp.serverLevel();
            for (LivingEntity living : sl.getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(1.35),
                    target -> isValidCombatTarget(sp, target))) {
                recordPrefetchedHit(sp, sl, living, Float.MAX_VALUE, 1);
            }
            for (PrefetchedVerdict verdict : s.verdicts.values()) {
                LivingEntity living = findCondemnedTarget(server, verdict);
                if (living != null) verdict.keepTargetLoaded(living);
                else verdict.releaseTicket();
            }
            tickShellObservers(sp, s);
            if (s.remainingTicks <= 0) {
                toCommit.add(sp);
                continue;
            }

            if (s.syncDirty || s.tickAge % 2 == 0) {
                s.syncDirty = false;
                syncSessionToOwner(sp, s);
            }
        }

        for (ServerPlayer sp : toAbort) {
            exitSession(sp, ExitReason.ABORT_CLEAN);
        }
        for (ServerPlayer sp : toCommit) {
            exitSession(sp, ExitReason.COMMIT_EXTRACT);
        }
    }

    private static void tickCondemned(MinecraftServer server) {
        if (PENDING_CONDEMNED.isEmpty()) return;
        List<PendingCondemned> due = new ArrayList<>();
        int now = server.getTickCount();
        Iterator<PendingCondemned> iterator = PENDING_CONDEMNED.iterator();
        while (iterator.hasNext()) {
            PendingCondemned pending = iterator.next();
            PrefetchedVerdict verdict = pending.verdict();
            LivingEntity target = findCondemnedTarget(server, verdict);
            int remaining = pending.dueTick() - now;
            if (remaining <= 0) {
                if (target == null && !isCondemnedObsolete(server, verdict)
                        && now - pending.queuedTick() < CONDEMNED_MAX_AGE_TICKS) {
                    verdict.releaseTicket();
                    continue;
                }
                iterator.remove();
                due.add(pending);
            } else if (target == null) {
                verdict.releaseTicket();
            } else {
                verdict.keepTargetLoaded(target);
                if (remaining % CONDEMNED_PULSE_TICKS == 0) {
                    broadcastCondemned(target, NirvanaEffectPayload.TYPE_CONDEMNED_MARK_PULSE,
                            1.0F - remaining / (float) CONDEMNED_DELAY_TICKS, CONDEMNED_PULSE_TICKS);
                }
            }
        }
        for (PendingCondemned pending : due) {
            PrefetchedVerdict verdict = pending.verdict();
            try {
                LivingEntity target = findCondemnedTarget(server, verdict);
                if (target == null) {
                    if (!isCondemnedObsolete(server, verdict)
                            && server.getTickCount() - pending.queuedTick() < CONDEMNED_MAX_AGE_TICKS) {
                        PENDING_CONDEMNED.add(pending);
                    }
                    continue;
                }
                ServerPlayer caster = server.getPlayerList().getPlayer(pending.caster());
                if (target instanceof ServerPlayer player && (player.isCreative() || player.isSpectator()
                        || isIsolatedFrom(player, caster) || (caster != null && !caster.canHarmPlayer(player)))) continue;

                ServerLevel level = (ServerLevel) target.level();
                broadcastCondemned(target, NirvanaEffectPayload.TYPE_PREFETCH_EXTRACT_BURST, 1.0F, 26.0F);
                CONDEMNED_EXECUTION_SET.add(target.getUUID());
                try {
                    NirvanaCausalEngine.dealCausalStrike(level, isActive(caster) ? null : caster,
                            target, Float.MAX_VALUE);
                    if (target.isAlive() || target.getHealth() > 0.0F) {
                        target.setHealth(0.0F);
                        target.die(NirvanaCausalEngine.causalSource(level, caster));
                    }
                } finally {
                    CONDEMNED_EXECUTION_SET.remove(target.getUUID());
                }
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        WanYeSounds.PREFETCH_EXTRACT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            } finally {
                verdict.releaseTicket();
            }
        }
    }

    private static boolean isCondemnedObsolete(MinecraftServer server, PrefetchedVerdict verdict) {
        if (verdict.target instanceof ServerPlayer player) {
            return deathGen(player.getUUID()) > verdict.targetDeathGen;
        }
        LivingEntity target = verdict.target;
        if (target.isAlive()) return false;
        if (target.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(verdict.key.target()) instanceof LivingEntity moved && moved.isAlive()) {
                    return false;
                }
            }
            return true;
        }
        return true;
    }

    @Nullable
    private static LivingEntity findCondemnedTarget(MinecraftServer server, PrefetchedVerdict verdict) {
        LivingEntity living = verdict.target;
        if (living instanceof ServerPlayer) {
            ServerPlayer player = server.getPlayerList().getPlayer(verdict.key.target());
            return player != null && player.isAlive() && deathGen(player.getUUID()) == verdict.targetDeathGen
                    ? player : null;
        }
        if (living.isAlive()) return living;
        if (living.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(verdict.key.target()) instanceof LivingEntity moved && moved.isAlive()) return moved;
            }
        }
        return null;
    }

    private static void broadcastCondemned(LivingEntity target, byte type, float strength, float length) {
        ServerLevel level = (ServerLevel) target.level();
        Vec3 pos = target.position();
        WanYeNetworking.broadcastNear(level, pos.x, pos.y, pos.z, 84.0, new NirvanaEffectPayload(
                type, target.getId(), pos.x, pos.y + target.getBbHeight() * 0.5, pos.z,
                pos.x, pos.y + target.getBbHeight() + 3.2, pos.z, strength, length));
    }

    private static void clearMobAggro(Mob mob, ServerPlayer caster) {
        if (mob.getTarget() == caster) {
            mob.setTarget(null);
            mob.setLastHurtByMob(null);
        }
        var brain = mob.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
            brain.getMemory(MemoryModuleType.ATTACK_TARGET).ifPresent(t -> {
                if (t == caster) brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            });
        }
        if (brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)) {
            brain.getMemory(MemoryModuleType.ANGRY_AT).ifPresent(uid -> {
                if (uid.equals(caster.getUUID())) brain.eraseMemory(MemoryModuleType.ANGRY_AT);
            });
        }
    }

    private static void redirectNearbyAggro(ServerPlayer sp, FalseWorldSession session) {
        AABB box = sp.getBoundingBox().inflate(SHELL_NOTICE_RADIUS);
        for (Mob mob : sp.serverLevel().getEntitiesOfClass(Mob.class, box, Mob::isAlive)) {
            var brain = mob.getBrain();
            boolean pursuing = mob.getTarget() == sp
                    || (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                    && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == sp)
                    || (brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)
                    && brain.getMemory(MemoryModuleType.ANGRY_AT).filter(sp.getUUID()::equals).isPresent());
            if (pursuing) {
                clearMobAggro(mob, sp);
                watchShell(mob, session);
            }
        }
    }

    private static void watchShell(Mob mob, FalseWorldSession session) {
        if (mob.distanceToSqr(session.anchorPos) <= SHELL_NOTICE_RADIUS * SHELL_NOTICE_RADIUS) {
            session.shellObservers.add(mob.getUUID());
            mob.getLookControl().setLookAt(session.anchorPos.add(0, 1.4, 0));
        }
    }

    private static void tickShellObservers(ServerPlayer sp, FalseWorldSession session) {
        ServerLevel level = sp.serverLevel();
        session.shellObservers.removeIf(id -> {
            if (!(level.getEntity(id) instanceof Mob mob) || !mob.isAlive()
                    || mob.distanceToSqr(session.anchorPos) > SHELL_NOTICE_RADIUS * SHELL_NOTICE_RADIUS
                    || (mob.getTarget() != null && mob.getTarget() != sp)) return true;
            clearMobAggro(mob, sp);
            mob.getLookControl().setLookAt(session.anchorPos.add(0, 1.4, 0));
            BlockPos anchor = BlockPos.containing(session.anchorPos);
            if (mob instanceof Enemy && session.tickAge % 10 == 0 && mob.getNavigation().isDone()
                    && mob.distanceToSqr(session.anchorPos) > 9.0 && level.hasChunkAt(anchor)) {
                mob.getNavigation().moveTo(session.anchorPos.x, session.anchorPos.y, session.anchorPos.z, 1.0);
            }
            return false;
        });
    }

    private static void syncSessionToOwner(ServerPlayer sp, FalseWorldSession session) {
        ServerLevel sl = sp.serverLevel();
        AABB box = sp.getBoundingBox().inflate(ECHO_SYNC_RADIUS);
        List<FutureEchoEntry> echoes = new ArrayList<>();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                ent -> ent != sp && ent.isAlive() && !(ent instanceof ArmorStand))) {
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            Vec3 cur = e.position();
            Vec3 fut = predictFuturePos(e);
            PrefetchedVerdict v = session.verdicts.get(e.getUUID());
            echoes.add(new FutureEchoEntry(
                    e.getId(),
                    e.getUUID(),
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(),
                    cur.x, cur.y, cur.z,
                    fut.x, fut.y, fut.z,
                    e.getYRot(),
                    Math.max(0.45F, e.getBbWidth()),
                    Math.max(0.75F, e.getBbHeight()),
                    v == null ? 0 : 1,
                    v == null ? 0.0F : Float.MAX_VALUE));
            if (echoes.size() >= FalseWorldSyncPayload.MAX_ECHOES) break;
        }
        WanYeNetworking.sendToPlayer(sp, new FalseWorldSyncPayload(
                true,
                session.sessionId,
                session.revision,
                session.remainingTicks,
                session.maxTicks,
                session.anchorPos.x,
                session.anchorPos.y,
                session.anchorPos.z,
                session.anchorYaw,
                session.totalBlades(),
                echoes));
    }

    /** 基于寻路目标与当前速度推演实体 1.5~2.0 秒后的未来落点（供假世预知残影渲染）。 */
    public static Vec3 predictFuturePos(LivingEntity entity) {
        Vec3 cur = entity.position();
        if (entity instanceof Mob mob) {
            Path path = mob.getNavigation().getPath();
            if (path != null && !path.isDone()) {
                int idx = Math.min(path.getNodeCount() - 1, path.getNextNodeIndex() + 3);
                if (idx >= 0) {
                    Node node = path.getNode(idx);
                    Vec3 dest = new Vec3(node.x + 0.5, node.y, node.z + 0.5);
                    if (dest.distanceToSqr(cur) <= 144.0) {
                        return dest;
                    }
                }
            }
        }
        Vec3 vel = entity.getDeltaMovement();
        Vec3 horiz = new Vec3(vel.x, 0.0, vel.z);
        if (horiz.lengthSqr() > 0.0025) {
            Vec3 ext = horiz.scale(24.0);
            if (ext.lengthSqr() > 49.0) ext = ext.normalize().scale(7.0);
            return cur.add(ext);
        }
        // 静止生物沿其朝向前推 2.2 格呈现清晰的未来虚影与偏移，避免与真身完全重叠
        float yawRad = (float) Math.toRadians(entity.getYRot());
        return cur.add(-Mth.sin(yawRad) * 2.2, 0.0, Mth.cos(yawRad) * 2.2);
    }

    public static boolean isValidCombatTarget(ServerPlayer attacker, Entity raw) {
        Entity root = NirvanaCausalEngine.resolveRoot(raw);
        if (!(root instanceof LivingEntity living) || root == attacker || !living.isAlive()) return false;
        if (living instanceof ArmorStand) return false;
        if (living instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        if (living instanceof ServerPlayer targetSp) {
            return attacker.canHarmPlayer(targetSp) && !isIsolatedFrom(targetSp, attacker);
        }
        return true;
    }

    @Nullable
    public static LivingEntity findAimedLiving(ServerLevel level, ServerPlayer attacker,
                                               Vec3 eye, Vec3 look, double range, double coneDeg) {
        double minDot = Math.cos(Math.toRadians(coneDeg));
        AABB box = new AABB(eye.x - range, eye.y - range, eye.z - range,
                eye.x + range, eye.y + range, eye.z + range);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                ent -> isValidCombatTarget(attacker, ent))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist < 0.8 || dist > range) continue;
            double dot = to.scale(1.0 / dist).dot(look);
            if (dot < minDot) continue;
            double score = (1.0 - dot) * 80.0 + dist * 0.04;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static boolean isDeepVoidDamage(DamageSource source, ServerPlayer sp) {
        return source.is(DamageTypes.FELL_OUT_OF_WORLD) && sp.getY() < sp.serverLevel().getMinBuildHeight() - 32.0;
    }

    private static void applySpeedModifier(ServerPlayer sp) {
        AttributeInstance attr = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null && attr.getModifier(SPEED_MODIFIER_ID) == null) {
            attr.addTransientModifier(new AttributeModifier(
                    SPEED_MODIFIER_ID, 0.35, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void removeSpeedModifier(ServerPlayer sp) {
        AttributeInstance attr = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null) {
            attr.removeModifier(SPEED_MODIFIER_ID);
        }
    }

    private static void writePlayerFlightRecovery(ServerPlayer sp, boolean hadMayFly, boolean hadFlying, GameType mode) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("mayfly", hadMayFly);
        tag.putBoolean("flying", hadFlying);
        tag.putString("mode", mode.getName());
        sp.getPersistentData().put(NBT_FLIGHT_RECOVERY, tag);
    }

    private static void clearPlayerFlightRecovery(ServerPlayer sp) {
        sp.getPersistentData().remove(NBT_FLIGHT_RECOVERY);
    }

    @Nullable
    private static FlightRecovery consumePlayerFlightRecovery(ServerPlayer sp) {
        CompoundTag pd = sp.getPersistentData();
        if (!pd.contains(NBT_FLIGHT_RECOVERY, 10)) return null;
        CompoundTag tag = pd.getCompound(NBT_FLIGHT_RECOVERY);
        pd.remove(NBT_FLIGHT_RECOVERY);
        GameType mode = GameType.byName(tag.getString("mode"), GameType.SURVIVAL);
        return new FlightRecovery(tag.getBoolean("mayfly"), tag.getBoolean("flying"), mode);
    }

    private static void reconcileSavedRecovery(ServerPlayer sp) {
        removeSpeedModifier(sp);
        FlightRecovery rec = consumePlayerFlightRecovery(sp);
        MinecraftServer server = sp.getServer();
        if (server != null) {
            FlightRecovery legacy = FalseWorldSavedData.get(server).consumeFlightRecovery(sp.getUUID());
            if (rec == null) rec = legacy;
        }
        if (rec != null && !TriRealmEngine.isActive(sp)) {
            reconcileFlightOnExit(sp, rec.hadMayFly(), rec.hadFlying(), rec.activatedGameMode());
        }
    }

    private static void reconcileFlightOnExit(ServerPlayer sp, boolean hadMayFly, boolean hadFlying, GameType activatedGameMode) {
        if (TriRealmEngine.isActive(sp)) return;
        if (sp.gameMode.getGameModeForPlayer() == activatedGameMode) {
            sp.getAbilities().mayfly = hadMayFly;
            sp.getAbilities().flying = hadMayFly && hadFlying;
            sp.onUpdateAbilities();
        } else if (!sp.isCreative() && !sp.isSpectator()) {
            sp.getAbilities().mayfly = false;
            sp.getAbilities().flying = false;
            sp.onUpdateAbilities();
        }
    }

}
