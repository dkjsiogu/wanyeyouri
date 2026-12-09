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
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Fireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「假世真界预取身」服务端因果本命神通核心引擎。
 *
 * <h3>核心不变量（前后端解耦、多人安全）：</h3>
 * <ul>
 *   <li><b>因果隔绝</b>：步入假世后与现世隔绝因果——真界生物失目标并陷入时间迟缓（每 tick 去重限额），
 *       常规伤害免疫且暂停「万业有日」8 分 20 秒潜伏倒计时，但绝不凌驾已发动的因果律即死执行与深层虚空；</li>
 *   <li><b>互斥洁净</b>：与「三界同观」、「溯往斩过去」及「此【日】领域」严格双向互斥，切换前先干净收尾并回收飞行基线；</li>
 *   <li><b>无副作用预取与原子兑现</b>：假世中所有「破迷除信剑」招式仅烙印未来因果裁决，
 *       退出兑现时先原子剥离账本退出假世再在单 tick 内同步爆发所有预取未来；</li>
 *   <li><b>持久冷却与崩服恢复</b>：「假世替死」600 tick 冷却与临时飞行基线写入 {@link FalseWorldSavedData}，
 *       且所有撤退/回锚瞬移仅校验已加载区块（零阻塞区块加载）。</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class FalseWorldEngine {
    public static final int MAX_DURATION_TICKS = 300;
    public static final int EMERGENCY_DURATION_TICKS = 60;
    private static final int MANUAL_REENTRY_COOLDOWN_TICKS = 100;
    private static final int INSTANT_PREFETCH_COOLDOWN_TICKS = 40;
    private static final long CHEAT_DEATH_COOLDOWN_TICKS = 600L;
    private static final int ACTION_MIN_GAP_TICKS = 2;
    private static final double DILATION_RADIUS = 32.0;
    private static final double ECHO_SYNC_RADIUS = 44.0;
    private static final int MAX_DILATED_PER_LEVEL = 64;
    private static final int MAX_VERDICTS_PER_PLAYER = 32;
    private static final int MAX_BLADES_PER_TARGET = 12;
    private static final float MAX_DAMAGE_PER_TARGET = 480.0F;
    private static final int MAX_DELAYED_PINS = 32;
    private static final double MIN_CLIENT_AIM_DOT = Math.cos(Math.toRadians(35.0));

    private static final ResourceLocation SPEED_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "false_world_speed");
    /** 与玩家 abilities 同文件原子落盘的临时飞行基线 NBT 键（杜绝 player.dat 与 SavedData 落盘时序窗口）。 */
    private static final String NBT_FLIGHT_RECOVERY = "wanyeyouri_fw_flight_recovery";

    public enum ExitReason {
        COMMIT_EXTRACT,
        CANCEL_RETURN_ANCHOR,
        ABORT_CLEAN
    }

    private record TargetKey(ResourceKey<Level> dim, UUID rootUuid) {
    }

    private static final class PrefetchedVerdict {
        final ResourceKey<Level> dim;
        final UUID rootUuid;
        final int targetDeathGen;
        float damage;
        int blades;
        Vec3 lastPos;

        PrefetchedVerdict(ResourceKey<Level> dim, UUID rootUuid, int targetDeathGen,
                          float damage, int blades, Vec3 lastPos) {
            this.dim = dim;
            this.rootUuid = rootUuid;
            this.targetDeathGen = targetDeathGen;
            this.damage = damage;
            this.blades = blades;
            this.lastPos = lastPos;
        }
    }

    private static final class FalseWorldSession {
        final int sessionId;
        final ResourceKey<Level> anchorDim;
        final Vec3 anchorPos;
        final float anchorYaw;
        final float anchorPitch;
        final boolean hadMayFly;
        final boolean hadFlying;
        final GameType activatedGameMode;
        final int maxTicks;
        int remainingTicks;
        int revision = 1;
        int tickAge = 0;
        boolean syncDirty = false;
        final Map<TargetKey, PrefetchedVerdict> verdicts = new LinkedHashMap<>();

        FalseWorldSession(int sessionId, ResourceKey<Level> anchorDim, Vec3 anchorPos,
                          float anchorYaw, float anchorPitch,
                          boolean hadMayFly, boolean hadFlying, GameType activatedGameMode, int maxTicks) {
            this.sessionId = sessionId;
            this.anchorDim = anchorDim;
            this.anchorPos = anchorPos;
            this.anchorYaw = anchorYaw;
            this.anchorPitch = anchorPitch;
            this.hadMayFly = hadMayFly;
            this.hadFlying = hadFlying;
            this.activatedGameMode = activatedGameMode;
            this.maxTicks = maxTicks;
            this.remainingTicks = maxTicks;
        }

        int totalBlades() {
            int sum = 0;
            for (PrefetchedVerdict v : verdicts.values()) sum += v.blades;
            return sum;
        }
    }

    private static final class DelayedRetreatPin {
        final UUID casterUuid;
        final int casterDeathGen;
        final ResourceKey<Level> dim;
        final @Nullable UUID targetRootUuid;
        final int targetDeathGen;
        final Vec3 impactPos;
        final boolean brandOnly;
        final float damage;
        final int triggerTick;

        DelayedRetreatPin(UUID casterUuid, int casterDeathGen, ResourceKey<Level> dim, @Nullable UUID targetRootUuid,
                          int targetDeathGen, Vec3 impactPos, boolean brandOnly, float damage, int triggerTick) {
            this.casterUuid = casterUuid;
            this.casterDeathGen = casterDeathGen;
            this.dim = dim;
            this.targetRootUuid = targetRootUuid;
            this.targetDeathGen = targetDeathGen;
            this.impactPos = impactPos;
            this.brandOnly = brandOnly;
            this.damage = damage;
            this.triggerTick = triggerTick;
        }
    }

    private static final Map<UUID, FalseWorldSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> REENTRY_READY_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> INSTANT_PREFETCH_READY_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> RETREAT_READY_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAST_ACTION_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PLAYER_DEATH_GEN = new ConcurrentHashMap<>();
    private static final List<DelayedRetreatPin> DELAYED_PINS = new ArrayList<>();
    private static int nextSessionId = 1;
    private static int tickCounter = 0;

    private FalseWorldEngine() {
    }

    public static void clearAll() {
        SESSIONS.clear();
        REENTRY_READY_TICK.clear();
        INSTANT_PREFETCH_READY_TICK.clear();
        RETREAT_READY_TICK.clear();
        LAST_ACTION_TICK.clear();
        PLAYER_DEATH_GEN.clear();
        DELAYED_PINS.clear();
        tickCounter = 0;
    }

    public static void resetCooldowns(UUID id) {
        REENTRY_READY_TICK.remove(id);
        INSTANT_PREFETCH_READY_TICK.remove(id);
        RETREAT_READY_TICK.remove(id);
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
        if (type == NirvanaActionPayload.ACTION_POMI_SLASH) {
            if (!isHoldingPoMiBlade(sp)) return;
            // 严格核验 sessionId 精确一致：假世中发出的斩击绝不因退出/超时而在真界转为活伤！
            int currentSid = getActiveSessionId(id);
            if (p.targetEntityId() != currentSid) return;
            Vec3 eye = sp.getEyePosition();
            Vec3 look = sanitizeLook(sp, p.lx(), p.ly(), p.lz());
            PoMiBladeItem.handleSlashAction(sp, eye, look, currentSid > 0);
        } else if (type == NirvanaActionPayload.ACTION_POMI_VOLLEY) {
            if (!isHoldingPoMiBlade(sp)) return;
            Vec3 eye = sp.getEyePosition();
            Vec3 look = sanitizeLook(sp, p.lx(), p.ly(), p.lz());
            PoMiBladeItem.handleVolleyAction(sp, p.targetEntityId(), eye, look);
        } else if (type == NirvanaActionPayload.ACTION_POMI_RETREAT) {
            if (!isHoldingPoMiBlade(sp) || !sp.isShiftKeyDown()) return;
            if (sp.getCooldowns().isOnCooldown(WanYeItems.poMiBlade())) return;
            Integer retreatReady = RETREAT_READY_TICK.get(id);
            if (retreatReady != null && now < retreatReady) return;
            int currentSid = getActiveSessionId(id);
            if (p.targetEntityId() != currentSid) return;
            RETREAT_READY_TICK.put(id, now + 24);
            Vec3 eye = sp.getEyePosition();
            Vec3 look = sanitizeLook(sp, p.lx(), p.ly(), p.lz());
            executeRetreatVortex(sp, eye, look, currentSid > 0);
            if (!sp.isCreative()) {
                sp.getCooldowns().addCooldown(WanYeItems.poMiBlade(), 24);
            }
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

    /** J 键 / 法印潜行右键：严格校验 sessionId 精确匹配（超时前的旧撤回包绝不会误转为真界 64 伤斩击！）。 */
    public static boolean handlePrefetchOrCancel(ServerPlayer sp, Vec3 eye, Vec3 look, int expectedSessionId) {
        UUID id = sp.getUUID();
        FalseWorldSession active = SESSIONS.get(id);
        int currentSid = active == null ? 0 : active.sessionId;
        if (expectedSessionId != currentSid) {
            return false;
        }
        if (active != null) {
            exitSession(sp, ExitReason.CANCEL_RETURN_ANCHOR);
            return true;
        }
        if (!hasFalseWorldEligibility(sp)) return false;
        MinecraftServer server = sp.getServer();
        if (server == null) return false;
        int now = server.getTickCount();
        Integer readyAt = INSTANT_PREFETCH_READY_TICK.get(id);
        if (readyAt != null && now < readyAt) {
            return false;
        }
        INSTANT_PREFETCH_READY_TICK.put(id, now + INSTANT_PREFETCH_COOLDOWN_TICKS);
        executeInstantTrueWorldPrefetch(sp, eye, look);
        return true;
    }

    public static boolean enterSession(ServerPlayer sp, int durationTicks, boolean isEmergency) {
        MinecraftServer server = sp.getServer();
        if (server == null || !sp.isAlive() || sp.isSpectator()) return false;
        UUID id = sp.getUUID();
        if (SESSIONS.containsKey(id)) return true;

        // 严格双向互斥：先干净收尾三界同观、溯往模式与大日领域，再记录原始飞行基线！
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
                sp.getXRot(),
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
        clearNearbyAggro(sp);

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

    /** 假世中对目标无副作用烙印未来因果裁决（单目标与总目标均有上限）。 */
    public static int recordPrefetchedHit(ServerPlayer attacker, ServerLevel level, Entity rawTarget,
                                          float damage, int addBlades) {
        FalseWorldSession session = SESSIONS.get(attacker.getUUID());
        if (session == null) return 0;
        Entity root = NirvanaCausalEngine.resolveRoot(rawTarget);
        if (!(root instanceof LivingEntity living) || root == attacker || !living.isAlive()) return 0;
        if (living instanceof ArmorStand) return 0;
        if (living instanceof Player p && (p.isCreative() || p.isSpectator())) return 0;
        if (living instanceof ServerPlayer targetSp && (!attacker.canHarmPlayer(targetSp) || isIsolatedFrom(targetSp, attacker))) {
            return 0;
        }
        TargetKey key = new TargetKey(level.dimension(), living.getUUID());
        int targetDeathGen = living instanceof ServerPlayer tp ? deathGen(tp.getUUID()) : 0;
        PrefetchedVerdict verdict = session.verdicts.get(key);
        if (verdict == null || verdict.targetDeathGen != targetDeathGen) {
            if (verdict == null && session.verdicts.size() >= MAX_VERDICTS_PER_PLAYER) return 0;
            verdict = new PrefetchedVerdict(level.dimension(), living.getUUID(), targetDeathGen, 0.0F, 0, living.position());
            session.verdicts.put(key, verdict);
        }
        verdict.damage = Math.min(MAX_DAMAGE_PER_TARGET, verdict.damage + Math.max(0.0F, damage));
        verdict.blades = Math.min(MAX_BLADES_PER_TARGET, verdict.blades + Math.max(1, addBlades));
        verdict.lastPos = living.position();
        session.revision++;
        // 合并同步：本 tick 统一推送 1 份完整快照，避免 32 目标群斩触发 32 次周边扫描与发包风暴！
        session.syncDirty = true;

        // 假世中仅给目标视觉绿焰火星回馈，不触发真界实体伤害或受击击退
        level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                living.getX(), living.getY() + living.getBbHeight() * 0.55, living.getZ(),
                8, 0.35, 0.45, 0.35, 0.06);
        return session.totalBlades();
    }

    /** 唯一统一退出通道：按 ExitReason 执行兑现、撤回真界锚点或静默中止。 */
    public static void exitSession(ServerPlayer sp, ExitReason reason) {
        UUID id = sp.getUUID();
        FalseWorldSession session = SESSIONS.remove(id);
        if (session == null) return;

        MinecraftServer server = sp.getServer();
        // 先剥离待兑现账本并彻底恢复状态，再执行任何伤害回调（防递归与重入）
        List<PrefetchedVerdict> detached = reason == ExitReason.COMMIT_EXTRACT
                ? new ArrayList<>(session.verdicts.values())
                : List.of();
        session.verdicts.clear();

        PoMiBladeItem.invalidatePlayerCasts(id);
        if (sp.getUseItem().is(WanYeItems.poMiBlade())) {
            sp.stopUsingItem();
        }
        clearPlayerFlightRecovery(sp);
        if (server != null) {
            FalseWorldSavedData.get(server).consumeFlightRecovery(id);
            REENTRY_READY_TICK.put(id, server.getTickCount() + MANUAL_REENTRY_COOLDOWN_TICKS);
        }
        removeSpeedModifier(sp);
        reconcileFlightOnExit(sp, session.hadMayFly, session.hadFlying, session.activatedGameMode);
        sp.resetFallDistance();

        // 通知观测者收起绿焰灵躯，向本人发明确终止清空包
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_FALSE_WORLD_STATE, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                0.0F, 0.0F));
        WanYeNetworking.sendToPlayer(sp, FalseWorldSyncPayload.inactive(session.sessionId, session.revision + 1));

        if (reason == ExitReason.CANCEL_RETURN_ANCHOR && server != null) {
            ServerLevel anchorLevel = server.getLevel(session.anchorDim);
            if (anchorLevel != null && sp.isAlive() && !sp.isSpectator()) {
                Vec3 safe = findLoadedSafeLanding(anchorLevel, sp, session.anchorPos);
                if (safe != null) {
                    sp.teleportTo(anchorLevel, safe.x, safe.y, safe.z, session.anchorYaw, session.anchorPitch);
                    if (sp.serverLevel() == anchorLevel) {
                        sp.setDeltaMovement(Vec3.ZERO);
                        sp.resetFallDistance();
                    }
                }
            }
            sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    WanYeSounds.POMI_RETREAT.get(), SoundSource.PLAYERS, 0.92F, 1.05F);
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.false_world_cancel").withStyle(ChatFormatting.GREEN),
                    true);
            return;
        }

        if (reason == ExitReason.COMMIT_EXTRACT && server != null) {
            int settledTargets = 0;
            int settledBlades = 0;
            for (PrefetchedVerdict v : detached) {
                ServerLevel targetLevel = server.getLevel(v.dim);
                if (targetLevel == null) continue;
                // 直接从已加载实体索引解析（O(1) 且绝不触发同步区块加载），目标移动至相邻已加载区块仍可精准兑现！
                Entity ent = targetLevel.getEntity(v.rootUuid);
                if (!(ent instanceof LivingEntity living) || !living.isAlive()) continue;
                if (living instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                if (living instanceof ServerPlayer targetSp) {
                    if (deathGen(targetSp.getUUID()) != v.targetDeathGen) continue;
                    if (!sp.canHarmPlayer(targetSp) || isIsolatedFrom(targetSp, sp)) continue;
                }
                Vec3 pos = living.position();
                // 广播到目标点周边观测者（即使施法者已远离，目标周边玩家仍能完整看到预取剑刃爆发！）
                WanYeNetworking.broadcastNear(targetLevel, pos.x, pos.y + living.getBbHeight() * 0.5, pos.z, 84.0,
                        new NirvanaEffectPayload(
                                NirvanaEffectPayload.TYPE_PREFETCH_EXTRACT_BURST, sp.getId(),
                                pos.x, pos.y + living.getBbHeight() * 0.5, pos.z,
                                pos.x, pos.y + living.getBbHeight() + 3.2, pos.z,
                                (float) v.blades, 26.0F));
                NirvanaCausalEngine.dealCausalStrike(targetLevel, sp, living, v.damage);
                settledTargets++;
                settledBlades += v.blades;
            }

            if (settledTargets > 0) {
                WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_INK_SLICE_REWRITE, sp.getId(),
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                        1.0F, 18.0F)); // param1=1 -> EXTRACT ("预取未来。")
                sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        WanYeSounds.PREFETCH_EXTRACT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
                sp.displayClientMessage(
                        Component.translatable("message.wanyeyouri.false_world_extract", settledTargets, settledBlades)
                                .withStyle(ChatFormatting.GREEN),
                        true);
            } else {
                sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        WanYeSounds.POMI_RETREAT.get(), SoundSource.PLAYERS, 0.72F, 0.92F);
                sp.displayClientMessage(
                        Component.translatable("message.wanyeyouri.false_world_exit_clean").withStyle(ChatFormatting.GRAY),
                        true);
            }
        }
    }

    /** 真界中的「预取未来 · 现世提取」（J 键）：瞄准目标未来落点撕开短暂红绿裂隙降下预取剑雨！ */
    private static void executeInstantTrueWorldPrefetch(ServerPlayer sp, Vec3 eye, Vec3 look) {
        ServerLevel level = sp.serverLevel();
        LivingEntity best = findAimedLiving(level, sp, eye, look, 44.0, 22.0);
        Vec3 strikePos;
        if (best != null) {
            strikePos = predictFuturePos(best);
            NirvanaCausalEngine.dealCausalStrike(level, sp, best, 64.0F);
            Vec3 cur = best.position();
            WanYeNetworking.broadcastNear(level, cur.x, cur.y + best.getBbHeight() * 0.5, cur.z, 84.0,
                    new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_PREFETCH_EXTRACT_BURST, sp.getId(),
                            cur.x, cur.y + best.getBbHeight() * 0.5, cur.z,
                            strikePos.x, strikePos.y + best.getBbHeight() * 0.5, strikePos.z,
                            5.0F, 24.0F));
        } else {
            HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(32.0)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp));
            strikePos = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(20.0)) : hit.getLocation();
            AABB box = new AABB(strikePos.x - 4.5, strikePos.y - 3.0, strikePos.z - 4.5,
                    strikePos.x + 4.5, strikePos.y + 4.5, strikePos.z + 4.5);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> isValidCombatTarget(sp, ent))) {
                NirvanaCausalEngine.dealCausalStrike(level, sp, e, 52.0F);
            }
            WanYeNetworking.broadcastNear(level, strikePos.x, strikePos.y + 1.0, strikePos.z, 84.0,
                    new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_PREFETCH_EXTRACT_BURST, sp.getId(),
                            strikePos.x, strikePos.y + 1.0, strikePos.z,
                            strikePos.x, strikePos.y + 4.2, strikePos.z,
                            4.0F, 24.0F));
        }
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_INK_SLICE_REWRITE, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                1.0F, 12.0F));
        level.playSound(null, strikePos.x, strikePos.y, strikePos.z,
                WanYeSounds.PREFETCH_EXTRACT.get(), SoundSource.PLAYERS, 0.95F, 1.08F);
        sp.displayClientMessage(
                Component.translatable("message.wanyeyouri.prefetch_instant").withStyle(ChatFormatting.GREEN),
                true);
    }

    /** 「退！」绿焰螺旋撤离：将破迷除信剑钉入敌阵，身躯在剑柄处化作翡翠绿焰漩涡瞬间后撤，12 tick 后留剑爆裂！ */
    public static void executeRetreatVortex(ServerPlayer sp, Vec3 eye, Vec3 look, boolean inFalseWorld) {
        ServerLevel level = sp.serverLevel();
        MinecraftServer server = level.getServer();

        LivingEntity target = findAimedLiving(level, sp, eye, look, 28.0, 20.0);
        Vec3 pinPos;
        UUID targetUuid = null;
        int targetDeathGen = 0;
        if (target != null) {
            pinPos = target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);
            targetUuid = target.getUUID();
            targetDeathGen = target instanceof ServerPlayer tp ? deathGen(tp.getUUID()) : 0;
        } else {
            HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(16.0)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp));
            pinPos = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(10.0)) : hit.getLocation();
        }

        Vec3 hiltPos = sp.position().add(0.0, 1.15, 0.0).add(look.scale(1.1));
        WanYeNetworking.broadcastNear(level, hiltPos.x, hiltPos.y, hiltPos.z, 72.0,
                new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_POMI_RETREAT_VORTEX, sp.getId(),
                        hiltPos.x, hiltPos.y, hiltPos.z,
                        pinPos.x, pinPos.y, pinPos.z,
                        1.0F, 22.0F));

        if (inFalseWorld) {
            if (target != null) {
                recordPrefetchedHit(sp, level, target, 46.0F, 2);
            }
            // 留剑标记（假世栽剑永不转为真界活伤）
            if (DELAYED_PINS.size() < MAX_DELAYED_PINS) {
                DELAYED_PINS.add(new DelayedRetreatPin(sp.getUUID(), deathGen(sp.getUUID()),
                        level.dimension(), targetUuid, targetDeathGen, pinPos, true, 0.0F, server.getTickCount() + 12));
            }
            // 假世中按「退！」：化作绿焰漩涡瞬移回真界锚点，同时兑现已预取因果！
            FalseWorldSession curSession = SESSIONS.get(sp.getUUID());
            if (curSession == null) return;
            Vec3 anchorPos = curSession.anchorPos;
            ResourceKey<Level> anchorDim = curSession.anchorDim;
            exitSession(sp, hasFalseWorldEligibility(sp) ? ExitReason.COMMIT_EXTRACT : ExitReason.ABORT_CLEAN);
            ServerLevel anchorLevel = server.getLevel(anchorDim);
            if (anchorLevel != null && sp.isAlive() && !sp.isSpectator()) {
                Vec3 safe = findLoadedSafeLanding(anchorLevel, sp, anchorPos);
                if (safe != null) {
                    sp.teleportTo(anchorLevel, safe.x, safe.y, safe.z, sp.getYRot(), sp.getXRot());
                    if (sp.serverLevel() == anchorLevel) {
                        sp.setDeltaMovement(Vec3.ZERO);
                        sp.resetFallDistance();
                    }
                }
            }
            return;
        }

        // 真界中按「退！」：留剑 12 tick 后爆裂，自身沿视线反方向后撤至最多 14 格处的已加载安全立足点！
        if (DELAYED_PINS.size() < MAX_DELAYED_PINS) {
            DELAYED_PINS.add(new DelayedRetreatPin(sp.getUUID(), deathGen(sp.getUUID()),
                    level.dimension(), targetUuid, targetDeathGen, pinPos, false, 48.0F, server.getTickCount() + 12));
        }
        Vec3 horizBack = new Vec3(-look.x, 0.0, -look.z);
        if (horizBack.lengthSqr() < 1e-4) horizBack = new Vec3(0.0, 0.0, -1.0);
        else horizBack = horizBack.normalize();

        Vec3 safeRetreat = null;
        for (int dist = 14; dist >= 4; dist -= 2) {
            Vec3 cand = sp.position().add(horizBack.scale(dist));
            safeRetreat = findLoadedSafeLanding(level, sp, cand);
            if (safeRetreat != null) break;
        }
        if (safeRetreat != null) {
            sp.teleportTo(level, safeRetreat.x, safeRetreat.y, safeRetreat.z, sp.getYRot(), sp.getXRot());
            sp.setDeltaMovement(Vec3.ZERO);
            sp.resetFallDistance();
        }
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.POMI_RETREAT.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
        sp.displayClientMessage(Component.translatable("message.wanyeyouri.pomi_retreat").withStyle(ChatFormatting.GREEN), true);
    }

    // =========================================================================
    // 事件监听：因果隔绝、目标清除、假世替死、登录恢复、全局去重时间迟缓
    // =========================================================================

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
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer sp && SESSIONS.containsKey(sp.getUUID())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof Mob mob) {
                clearMobAggro(mob, sp);
            }
        }
    }

    /** 记录玩家真实死亡代数，防止死亡重生后被前世预取标记或留剑误伤。 */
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
        PLAYER_DEATH_GEN.merge(id, 1, Integer::sum);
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
        tickCounter++;
        int now = server.getTickCount();

        // 0) 结算「破迷除信剑」右键轻点剑阵的缺失提示兜底（确保恒为单次释放）
        PoMiBladeItem.tickPendingVolleys(server);

        // 1) 结算「退！」12-tick 留剑延迟爆裂
        if (!DELAYED_PINS.isEmpty()) {
            Iterator<DelayedRetreatPin> pinIt = DELAYED_PINS.iterator();
            while (pinIt.hasNext()) {
                DelayedRetreatPin pin = pinIt.next();
                if (now - pin.triggerTick < 0) continue;
                pinIt.remove();
                settleDelayedPin(server, pin);
            }
        }

        if (SESSIONS.isEmpty()) return;

        // 2) 推进每位假世玩家会话 + 按维度去重施加真界时间迟缓
        Map<ResourceKey<Level>, Set<Integer>> dilatedByLevel = new HashMap<>();
        List<ServerPlayer> toCommit = new ArrayList<>();
        List<ServerPlayer> toAbort = new ArrayList<>();

        for (Map.Entry<UUID, FalseWorldSession> entry : SESSIONS.entrySet()) {
            UUID id = entry.getKey();
            FalseWorldSession s = entry.getValue();
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) {
                SESSIONS.remove(id);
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

            if (s.remainingTicks <= 0) {
                toCommit.add(sp);
                continue;
            }

            // 按维度去重施加时间迟缓，避免多施法者重叠重复减速
            ServerLevel sl = sp.serverLevel();
            Set<Integer> dilated = dilatedByLevel.computeIfAbsent(sl.dimension(), k -> new HashSet<>());
            applyTimeDilationAround(sl, sp, dilated);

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

    private static void settleDelayedPin(MinecraftServer server, DelayedRetreatPin pin) {
        ServerLevel level = server.getLevel(pin.dim);
        if (level == null) return;
        if (level.getChunkSource().getChunkNow(Mth.floor(pin.impactPos.x) >> 4, Mth.floor(pin.impactPos.z) >> 4) == null) {
            return;
        }
        ServerPlayer caster = server.getPlayerList().getPlayer(pin.casterUuid);
        Vec3 blastPos = pin.impactPos;
        boolean casterValid = caster != null && caster.isAlive() && !isActive(caster)
                && caster.serverLevel().dimension().equals(pin.dim)
                && deathGen(caster.getUUID()) == pin.casterDeathGen;
        if (!pin.brandOnly && casterValid) {
            Entity pinned = pin.targetRootUuid == null ? null : level.getEntity(pin.targetRootUuid);
            boolean sameTargetLife = !(pinned instanceof ServerPlayer tp) || deathGen(tp.getUUID()) == pin.targetDeathGen;
            if (sameTargetLife && pinned instanceof LivingEntity living && living.isAlive() && isValidCombatTarget(caster, living)) {
                blastPos = living.position().add(0.0, living.getBbHeight() * 0.5, 0.0);
                NirvanaCausalEngine.dealCausalStrike(level, caster, living, pin.damage);
            }
            AABB splash = new AABB(blastPos.x - 3.6, blastPos.y - 2.6, blastPos.z - 3.6,
                    blastPos.x + 3.6, blastPos.y + 2.6, blastPos.z + 3.6);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, splash,
                    ent -> isValidCombatTarget(caster, ent)
                            && !(sameTargetLife && ent.getUUID().equals(pin.targetRootUuid)))) {
                NirvanaCausalEngine.dealCausalStrike(level, caster, e, pin.damage * 0.65F);
            }
        }
        WanYeNetworking.broadcastNear(level, blastPos.x, blastPos.y, blastPos.z, 72.0,
                new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_PREFETCH_EXTRACT_BURST,
                        caster != null ? caster.getId() : -1,
                        blastPos.x, blastPos.y, blastPos.z,
                        blastPos.x, blastPos.y + 2.8, blastPos.z,
                        2.0F, 18.0F));
        level.playSound(null, blastPos.x, blastPos.y, blastPos.z,
                WanYeSounds.PREFETCH_EXTRACT.get(), SoundSource.PLAYERS, 0.72F, 1.24F);
    }

    private static boolean isDilatableEntity(Entity e) {
        if (e instanceof LivingEntity && !(e instanceof Player) && !(e instanceof ArmorStand)) {
            return true;
        }
        return e instanceof AbstractArrow || e instanceof ThrowableProjectile || e instanceof Fireball;
    }

    private static void applyTimeDilationAround(ServerLevel level, ServerPlayer caster, Set<Integer> seenIds) {
        int budget = MAX_DILATED_PER_LEVEL - seenIds.size();
        if (budget <= 0) return;
        AABB box = caster.getBoundingBox().inflate(DILATION_RADIUS);
        // 先过滤合格生物/投射物并限额收集，彻底防止掉落物或经验球吞噬 64 实体预算！
        List<Entity> batch = new ArrayList<>(Math.min(budget, 32));
        level.getEntities(EntityTypeTest.forClass(Entity.class), box,
                ent -> ent != caster && ent.isAlive() && !seenIds.contains(ent.getId()) && isDilatableEntity(ent),
                batch, budget);
        for (Entity e : batch) {
            if (!seenIds.add(e.getId())) continue;
            if (e instanceof LivingEntity living) {
                if (living instanceof Mob mob) {
                    clearMobAggro(mob, caster);
                }
                MobEffectInstance curSlow = living.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                if (curSlow == null || curSlow.getAmplifier() < 4 || curSlow.getDuration() < 6) {
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 4, true, false, false));
                }
                Vec3 vel = living.getDeltaMovement();
                if (vel.horizontalDistanceSqr() > 0.004) {
                    living.setDeltaMovement(vel.x * 0.45, vel.y, vel.z * 0.45);
                }
            } else if (e instanceof Projectile proj) {
                Vec3 vel = proj.getDeltaMovement();
                // 下界限幅阻尼：仅在高速时缓速，退出假世后不至于永久悬停死锁
                if (vel.lengthSqr() > 0.018) {
                    proj.setDeltaMovement(vel.scale(0.55));
                }
            }
        }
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

    private static void clearNearbyAggro(ServerPlayer sp) {
        AABB box = sp.getBoundingBox().inflate(DILATION_RADIUS + 8.0);
        for (Mob mob : sp.serverLevel().getEntitiesOfClass(Mob.class, box, Mob::isAlive)) {
            clearMobAggro(mob, sp);
        }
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
            PrefetchedVerdict v = session.verdicts.get(new TargetKey(sl.dimension(), e.getUUID()));
            echoes.add(new FutureEchoEntry(
                    e.getId(),
                    e.getUUID(),
                    BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(),
                    cur.x, cur.y, cur.z,
                    fut.x, fut.y, fut.z,
                    e.getYRot(),
                    Math.max(0.45F, e.getBbWidth()),
                    Math.max(0.75F, e.getBbHeight()),
                    v == null ? 0 : v.blades,
                    v == null ? 0.0F : v.damage));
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

    /** 仅在已加载区块内校验无碰撞、非危险的安全立足点（绝不触发同步区块加载）。 */
    @Nullable
    private static Vec3 findLoadedSafeLanding(ServerLevel level, ServerPlayer player, Vec3 target) {
        int baseX = Mth.floor(target.x);
        int baseZ = Mth.floor(target.z);
        int minY = level.getMinBuildHeight() + 1;
        int maxY = level.getMaxBuildHeight() - 2;
        if (level.dimension().equals(Level.NETHER) && target.y < 126.0) {
            maxY = Math.min(maxY, 124);
        }
        int startY = Mth.clamp(Mth.floor(target.y), minY, maxY);
        int[][] xzOffsets = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int[] yOffsets = {0, 1, -1, 2, -2, 3, -3, 4};

        for (int[] xz : xzOffsets) {
            int x = baseX + xz[0];
            int z = baseZ + xz[1];
            if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            for (int dy : yOffsets) {
                int y = startY + dy;
                if (y < minY || y > maxY) continue;
                Vec3 cand = new Vec3(x + 0.5, y, z + 0.5);
                if (isSafeLandingSpot(level, player, cand)) {
                    return cand;
                }
            }
        }
        return null;
    }

    private static boolean areFootprintChunksLoaded(ServerLevel level, AABB box) {
        AABB expanded = box.inflate(1.0);
        int minCx = Mth.floor(expanded.minX) >> 4;
        int maxCx = Mth.floor(expanded.maxX) >> 4;
        int minCz = Mth.floor(expanded.minZ) >> 4;
        int maxCz = Mth.floor(expanded.maxZ) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
            }
        }
        return true;
    }

    private static boolean isSafeLandingSpot(ServerLevel level, ServerPlayer player, Vec3 pos) {
        AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(pos);
        if (!level.getWorldBorder().isWithinBounds(box)) return false;
        // 预检 AABB ±1 格全部邻接区块是否均已加载，彻底杜绝 noBlockCollision 触发同步区块加载！
        if (!areFootprintChunksLoaded(level, box)) return false;
        BlockPos feet = BlockPos.containing(pos);
        BlockPos head = feet.above();
        BlockPos below = feet.below();
        BlockState belowSt = level.getBlockState(below);
        if (belowSt.getCollisionShape(level, below).isEmpty()) return false;
        if (belowSt.is(Blocks.MAGMA_BLOCK) || belowSt.is(Blocks.FIRE) || belowSt.is(Blocks.SOUL_FIRE)
                || level.getFluidState(below).is(FluidTags.LAVA)) {
            return false;
        }
        BlockState feetSt = level.getBlockState(feet);
        BlockState headSt = level.getBlockState(head);
        if (feetSt.isSuffocating(level, feet) || headSt.isSuffocating(level, head)) return false;
        if (feetSt.is(Blocks.FIRE) || feetSt.is(Blocks.SOUL_FIRE)
                || headSt.is(Blocks.FIRE) || headSt.is(Blocks.SOUL_FIRE)
                || level.getFluidState(feet).is(FluidTags.LAVA)
                || level.getFluidState(head).is(FluidTags.LAVA)) {
            return false;
        }
        return level.noBlockCollision(player, box);
    }
}
