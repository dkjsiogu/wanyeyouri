package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「破迷除信剑」（高皓光 · 三真万法剑）。
 *
 * <ul>
 *   <li><b>左键三连斩</b>：敏捷炽金赤炎剑气连斩（假世中自动转为无副作用预取因果烙印）；</li>
 *   <li><b>右键轻点「借宝 · 万法剑阵」</b>：凭空衍生 5 柄烈焰破迷剑气齐发索敌（假世中群烙预取刃）；</li>
 *   <li><b>右键蓄力「破迷 · 贯界长锋」</b>：借宝剑刃随蓄力实机拉长 2.35 倍，松手贯穿前方 68 格一切目标；</li>
 *   <li><b>潜行 + 右键「退！」</b>：留剑钉敌，身化绿焰螺旋于剑柄瞬间撤离，12 tick 后留剑爆裂！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public class PoMiBladeItem extends SwordItem {
    public static final float ATTACK_DAMAGE = 18.0F;
    public static final float ATTACK_SPEED = -2.25F;
    public static final int MIN_LANCE_TICKS = 9;
    public static final int FULL_LANCE_TICKS = 22;

    private static final int VOLLEY_COOLDOWN = 6;
    private static final int VOLLEY_RELEASE_WINDOW = 5;
    private static final int VOLLEY_FALLBACK_DELAY = 3;

    private record UseStart(int startTick, InteractionHand hand, int sessionId,
                            ResourceKey<Level> dim, ItemStack stackRef) {
    }

    private record PendingShortRelease(int releaseTick, InteractionHand hand, int sessionId,
                                       ResourceKey<Level> dim, ItemStack stackRef, Vec3 eye, Vec3 look) {
    }

    private static final Map<UUID, long[]> COMBO_STATE = new ConcurrentHashMap<>();
    private static final Map<UUID, UseStart> USE_START = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingShortRelease> PENDING_SHORT_RELEASE = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> VOLLEY_COOLDOWN_TICK = new ConcurrentHashMap<>();

    public PoMiBladeItem(Item.Properties properties) {
        super(Tiers.NETHERITE, properties);
    }

    public static net.minecraft.world.item.component.ItemAttributeModifiers createBladeAttributes() {
        return SwordItem.createAttributes(Tiers.NETHERITE, ATTACK_DAMAGE, ATTACK_SPEED);
    }

    public static void clearRuntimeState() {
        COMBO_STATE.clear();
        USE_START.clear();
        PENDING_SHORT_RELEASE.clear();
        VOLLEY_COOLDOWN_TICK.clear();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearRuntimeState();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        COMBO_STATE.remove(id);
        USE_START.remove(id);
        PENDING_SHORT_RELEASE.remove(id);
        VOLLEY_COOLDOWN_TICK.remove(id);
    }

    /** 在假世入退、切维、死亡重生或登出边界显式失效在途蓄力与待发剑阵，杜绝假世出招蜕变为真界活伤！ */
    public static void invalidatePlayerCasts(UUID id) {
        USE_START.remove(id);
        PENDING_SHORT_RELEASE.remove(id);
    }

    /** 兜底结算：若客户端目标提示包丢失或延后 ≥ 3 tick，由服务端在同会话/同维度/同剑约束下自动执行一次剑阵，恒为单次出手。 */
    public static void tickPendingVolleys(MinecraftServer server) {
        if (PENDING_SHORT_RELEASE.isEmpty()) return;
        int now = server.getTickCount();
        for (Map.Entry<UUID, PendingShortRelease> entry : List.copyOf(PENDING_SHORT_RELEASE.entrySet())) {
            UUID id = entry.getKey();
            PendingShortRelease pending = entry.getValue();
            int age = now - pending.releaseTick();
            if (age < 0 || age > VOLLEY_RELEASE_WINDOW) {
                PENDING_SHORT_RELEASE.remove(id, pending);
                continue;
            }
            if (age >= VOLLEY_FALLBACK_DELAY && PENDING_SHORT_RELEASE.remove(id, pending)) {
                ServerPlayer sp = server.getPlayerList().getPlayer(id);
                if (isPendingValidFor(sp, pending)) {
                    executeVolley(sp, -1, pending.eye(), pending.look(), now, pending.sessionId() > 0);
                }
            }
        }
    }

    private static boolean isPendingValidFor(ServerPlayer sp, PendingShortRelease pending) {
        if (sp == null || !sp.isAlive() || sp.isSpectator() || sp.isUsingItem()) return false;
        if (FalseWorldEngine.getActiveSessionId(sp.getUUID()) != pending.sessionId()) return false;
        if (!sp.serverLevel().dimension().equals(pending.dim())) return false;
        ItemStack current = sp.getItemInHand(pending.hand());
        return current == pending.stackRef() && current.is(WanYeItems.poMiBlade());
    }

    /** 假世中禁止原版近战接触伤，统一走无副作用预取烙印路径。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp
                && FalseWorldEngine.isHoldingPoMiBlade(sp)
                && FalseWorldEngine.isActive(sp)) {
            event.setCanceled(true);
        }
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp && (!sp.isAlive() || sp.isSpectator())) {
            return InteractionResultHolder.fail(stack);
        }
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                FalseWorldEngine.executeRetreatVortex(sp, sp.getEyePosition(), sp.getLookAngle().normalize());
                if (!sp.isCreative()) sp.getCooldowns().addCooldown(this, 24);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (player.isUsingItem()) return InteractionResultHolder.consume(stack);
        // 若上一记短按剑阵尚在等待客户端提示包，连点新一轮使用前先结算上一记，杜绝吞刀零出手！
        if (player instanceof ServerPlayer sp) {
            PendingShortRelease prev = PENDING_SHORT_RELEASE.remove(sp.getUUID());
            if (prev != null && isPendingValidFor(sp, prev)) {
                executeVolley(sp, -1, prev.eye(), prev.look(),
                        sp.serverLevel().getServer().getTickCount(), prev.sessionId() > 0);
            }
        }
        player.startUsingItem(hand);
        if (player instanceof ServerPlayer sp && sp.isUsingItem()) {
            USE_START.put(sp.getUUID(), new UseStart(
                    sp.serverLevel().getServer().getTickCount(),
                    hand,
                    FalseWorldEngine.getActiveSessionId(sp.getUUID()),
                    sp.serverLevel().dimension(),
                    stack));
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        if (level.isClientSide) return;
        int used = getUseDuration(stack, entity) - remainingUseDuration;
        if (used == FULL_LANCE_TICKS && level instanceof ServerLevel sl) {
            sl.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                    entity.getX(), entity.getY() + 1.4, entity.getZ(), 14, 0.7, 0.7, 0.7, 0.09);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (level.isClientSide) {
            if (entity instanceof Player player && player.isLocalPlayer()) {
                WanYeNetworking.triggerClientPoMiVolley();
            }
            return;
        }
        if (!(entity instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        UseStart start = USE_START.remove(id);
        PENDING_SHORT_RELEASE.remove(id);
        if (start == null || !sp.isAlive() || sp.isSpectator()) return;
        if (FalseWorldEngine.getActiveSessionId(id) != start.sessionId()) return;
        if (!sp.serverLevel().dimension().equals(start.dim())) return;
        ItemStack held = sp.getItemInHand(start.hand());
        if (held != start.stackRef() || !held.is(WanYeItems.poMiBlade())) return;

        int now = sp.serverLevel().getServer().getTickCount();
        int used = now - start.startTick();
        if (used < MIN_LANCE_TICKS) {
            PENDING_SHORT_RELEASE.put(id, new PendingShortRelease(
                    now, start.hand(), start.sessionId(), start.dim(), start.stackRef(),
                    sp.getEyePosition(), sp.getLookAngle().normalize()));
            return;
        }
        float power = Mth.clamp((float) used / (float) FULL_LANCE_TICKS, 0.55F, 1.0F);
        firePiercingLance(sp, power, start.sessionId() > 0);
        if (!sp.isCreative()) sp.getCooldowns().addCooldown(this, 26);
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int remainingTicks) {
        if (entity instanceof ServerPlayer sp) {
            USE_START.remove(sp.getUUID());
        }
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker instanceof ServerPlayer sp && FalseWorldEngine.isActive(sp)) {
            return false;
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    /** 权威左键三连斩（brandOnly 绑定于出招会话，假世斩击绝不转为真界活伤）。 */
    public static void handleSlashAction(ServerPlayer sp, Vec3 eye, Vec3 look, boolean brandOnly) {
        ServerLevel level = sp.serverLevel();
        int now = level.getServer().getTickCount();
        long[] st = COMBO_STATE.computeIfAbsent(sp.getUUID(), k -> new long[]{-1L, -1000L});
        long delta = now - st[1];
        if (delta >= 0L && delta <= 3L) return;
        int combo = (delta < 0L || delta > 38L) ? 0 : (int) ((st[0] + 1L) % 3L);
        st[0] = combo;
        st[1] = now;

        float tilt = switch (combo) {
            case 1 -> 28.0F;
            case 2 -> -78.0F;
            default -> -24.0F;
        };
        Vec3 origin = eye.add(0.0, -0.14, 0.0);
        boolean inFalseWorld = brandOnly;
        float dmg = combo == 2 ? 58.0F : 40.0F;
        int blades = combo == 2 ? 2 : 1;

        Set<LivingEntity> hitSet = new HashSet<>();
        int markedTotal = 0;
        for (int s = 1; s <= 12; s++) {
            double d = 1.8 + s * 2.85;
            Vec3 p = origin.add(look.scale(d));
            double r = 2.6 + s * 0.24;
            AABB box = new AABB(p.x - r, p.y - r, p.z - r, p.x + r, p.y + r, p.z + r);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> FalseWorldEngine.isValidCombatTarget(sp, ent))) {
                if (!hitSet.add(e)) continue;
                if (inFalseWorld) {
                    markedTotal = FalseWorldEngine.recordPrefetchedHit(sp, level, e, dmg, blades);
                } else {
                    if (NirvanaCausalEngine.tryDealCausalStrike(level, sp, e, dmg)) {
                        Vec3 kb = look.scale(0.95).add(0.0, 0.36, 0.0);
                        e.push(kb.x, kb.y, kb.z);
                        e.hurtMarked = true;
                    }
                }
            }
        }
        if (inFalseWorld && markedTotal > 0) {
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.prefetch_marked", markedTotal).withStyle(ChatFormatting.GREEN),
                    true);
        }

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.POMI_SLASH.get(), SoundSource.PLAYERS, 0.86F,
                combo == 2 ? 0.90F : (combo == 1 ? 1.08F : 1.0F));
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_POMI_SLASH, sp.getId(),
                origin.x, origin.y, origin.z,
                look.x, look.y, look.z,
                tilt, inFalseWorld ? 1.25F : 1.0F));
    }

    /** 权威右键轻点「借宝 · 万法剑阵」：凭空凝化 5 柄破迷剑锋飞射索敌！ */
    public static void handleVolleyAction(ServerPlayer sp, int hintEntityId, Vec3 eye, Vec3 look) {
        ServerLevel level = sp.serverLevel();
        UUID id = sp.getUUID();
        int now = level.getServer().getTickCount();
        PendingShortRelease pending = PENDING_SHORT_RELEASE.remove(id);
        if (pending == null || now - pending.releaseTick() < 0
                || now - pending.releaseTick() > VOLLEY_RELEASE_WINDOW) return;
        if (!isPendingValidFor(sp, pending)) return;
        executeVolley(sp, hintEntityId, eye, look, now, pending.sessionId() > 0);
    }

    private static void executeVolley(ServerPlayer sp, int hintEntityId, Vec3 eye, Vec3 look,
                                      int now, boolean brandOnly) {
        ServerLevel level = sp.serverLevel();
        UUID id = sp.getUUID();
        Integer lastCast = VOLLEY_COOLDOWN_TICK.get(id);
        if (lastCast != null && now - lastCast >= 0 && now - lastCast < VOLLEY_COOLDOWN) return;
        VOLLEY_COOLDOWN_TICK.put(id, now);

        boolean inFalseWorld = brandOnly;
        List<LivingEntity> targets = collectConeTargets(level, sp, hintEntityId, eye, look, 48.0, 24.0, 5);
        Vec3 fallbackEnd;
        if (targets.isEmpty()) {
            HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(42.0)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp));
            fallbackEnd = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(34.0)) : hit.getLocation();
        } else {
            fallbackEnd = targets.get(0).getBoundingBox().getCenter();
        }

        int markedTotal = 0;
        for (int i = 0; i < 5; i++) {
            LivingEntity t = targets.isEmpty() ? null : targets.get(i % targets.size());
            Vec3 end = t != null ? t.getBoundingBox().getCenter() : fallbackEnd;
            // 5 把浮空剑从玩家身后扇形位置发射
            Vec3 right = new Vec3(-look.z, 0.0, look.x);
            right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
            float fan = (i - 2) * 0.85F;
            float lift = 0.55F + (2 - Math.abs(i - 2)) * 0.35F;
            Vec3 launch = eye.subtract(look.scale(0.8)).add(right.scale(fan)).add(0.0, lift, 0.0);

            WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_POMI_BLADE_VOLLEY, sp.getId(),
                    launch.x, launch.y, launch.z,
                    end.x, end.y, end.z,
                    (float) i, 18.0F));
            if (t != null) {
                if (inFalseWorld) {
                    markedTotal = FalseWorldEngine.recordPrefetchedHit(sp, level, t, 26.0F, 1);
                } else {
                    NirvanaCausalEngine.tryDealCausalStrike(level, sp, t, 26.0F);
                }
            }
        }
        if (inFalseWorld && markedTotal > 0) {
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.prefetch_marked", markedTotal).withStyle(ChatFormatting.GREEN),
                    true);
        }
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.POMI_VOLLEY.get(), SoundSource.PLAYERS, 0.90F, 1.0F);
    }

    /** 权威右键蓄力「破迷 · 贯界长锋」：超长烈焰长剑突刺贯穿前方 68 格！ */
    private static void firePiercingLance(ServerPlayer sp, float power, boolean brandOnly) {
        ServerLevel level = sp.serverLevel();
        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle().normalize();
        double maxDist = 38.0 + 30.0 * power;
        Vec3 start = eye.add(look.scale(1.2)).add(0.0, -0.14, 0.0);
        Vec3 end = eye.add(look.scale(maxDist));

        boolean inFalseWorld = brandOnly;
        float dmg = 65.0F + 60.0F * power;
        int blades = power >= 0.95F ? 3 : 2;
        Set<LivingEntity> hitSet = new HashSet<>();
        int markedTotal = 0;

        int steps = Math.max(12, (int) Math.ceil(maxDist / 2.5));
        double rad = 2.6 + 1.4 * power;
        for (int i = 1; i <= steps; i++) {
            Vec3 p = start.lerp(end, i / (double) steps);
            AABB box = new AABB(p.x - rad, p.y - rad, p.z - rad, p.x + rad, p.y + rad, p.z + rad);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> FalseWorldEngine.isValidCombatTarget(sp, ent))) {
                if (!hitSet.add(e)) continue;
                if (inFalseWorld) {
                    markedTotal = FalseWorldEngine.recordPrefetchedHit(sp, level, e, dmg, blades);
                } else if (NirvanaCausalEngine.tryDealCausalStrike(level, sp, e, dmg)) {
                    Vec3 kb = look.scale(1.6).add(0.0, 0.45, 0.0);
                    e.push(kb.x, kb.y, kb.z);
                    e.hurtMarked = true;
                }
            }
        }
        if (inFalseWorld && markedTotal > 0) {
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.prefetch_marked", markedTotal).withStyle(ChatFormatting.GREEN),
                    true);
        }
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.POMI_LANCE.get(), SoundSource.PLAYERS, 1.05F, 0.96F + 0.08F * power);
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_POMI_LANCE_BEAM, sp.getId(),
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                power, 22.0F));
    }

    private static List<LivingEntity> collectConeTargets(ServerLevel level, ServerPlayer attacker, int hintId,
                                                         Vec3 eye, Vec3 look, double range, double coneDeg, int limit) {
        double minDot = Math.cos(Math.toRadians(coneDeg));
        AABB box = new AABB(eye.x - range, eye.y - range, eye.z - range,
                eye.x + range, eye.y + range, eye.z + range);
        List<LivingEntity> candidates = new ArrayList<>();
        LivingEntity hinted = null;
        if (hintId >= 0) {
            Entity raw = NirvanaCausalEngine.resolveRoot(level.getEntity(hintId));
            if (raw instanceof LivingEntity le && FalseWorldEngine.isValidCombatTarget(attacker, le)) {
                Vec3 to = le.getBoundingBox().getCenter().subtract(eye);
                double d = to.length();
                if (d >= 0.8 && d <= range && to.scale(1.0 / d).dot(look) >= minDot) {
                    hinted = le;
                }
            }
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                ent -> FalseWorldEngine.isValidCombatTarget(attacker, ent))) {
            if (e == hinted) continue;
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double d = to.length();
            if (d < 0.8 || d > range) continue;
            if (to.scale(1.0 / d).dot(look) >= minDot) {
                candidates.add(e);
            }
        }
        candidates.sort(Comparator.comparingDouble(e -> {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double d = Math.max(0.1, to.length());
            double dot = to.scale(1.0 / d).dot(look);
            return (1.0 - dot) * 85.0 + d * 0.035;
        }));
        List<LivingEntity> out = new ArrayList<>(limit);
        if (hinted != null) out.add(hinted);
        for (LivingEntity c : candidates) {
            if (out.size() >= limit) break;
            out.add(c);
        }
        return out;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.0").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.3").withStyle(ChatFormatting.GREEN));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
