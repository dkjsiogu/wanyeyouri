package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 「破迷除信剑」的敏捷三连斩与独立的两式重斩。 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public class PoMiBladeItem extends SwordItem implements GeoItem {
    public static final String GEO_CTRL = "pomi_combat";
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    public static final float ATTACK_DAMAGE = 18.0F;
    public static final float ATTACK_SPEED = -2.25F;
    public static final int RIGHT_SLASH_COOLDOWN_TICKS = 6;
    private static final double RIGHT_RANGE = 14.0;
    private static final double RIGHT_ARC_DOT = Math.cos(Math.toRadians(70.0));

    private record RightSlashState(int tick, int step) {
    }

    private static final Map<UUID, long[]> COMBO_STATE = new ConcurrentHashMap<>();
    private static final Map<UUID, RightSlashState> RIGHT_SLASH_STATE = new ConcurrentHashMap<>();

    public PoMiBladeItem(Item.Properties properties) {
        super(Tiers.NETHERITE, properties);
        GeoItem.registerSyncedAnimatable(this);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, GEO_CTRL, 2, state -> PlayState.STOP)
                .triggerableAnim("left_0", RawAnimation.begin().thenPlay("pomi_left_0"))
                .triggerableAnim("left_1", RawAnimation.begin().thenPlay("pomi_left_1"))
                .triggerableAnim("left_2", RawAnimation.begin().thenPlay("pomi_left_2"))
                .triggerableAnim("right_0", RawAnimation.begin().thenPlay("pomi_right_slash_0"))
                .triggerableAnim("right_1", RawAnimation.begin().thenPlay("pomi_right_slash_1")));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    private static void triggerGeoAnim(ServerLevel level, ServerPlayer sp, String animName) {
        ItemStack stack = sp.getMainHandItem().getItem() instanceof PoMiBladeItem
                ? sp.getMainHandItem()
                : (sp.getOffhandItem().getItem() instanceof PoMiBladeItem ? sp.getOffhandItem() : ItemStack.EMPTY);
        if (stack.getItem() instanceof PoMiBladeItem item) {
            item.triggerAnim(sp, GeoItem.getOrAssignId(stack, level), GEO_CTRL, animName);
        }
    }

    public static net.minecraft.world.item.component.ItemAttributeModifiers createBladeAttributes() {
        return SwordItem.createAttributes(Tiers.NETHERITE, ATTACK_DAMAGE, ATTACK_SPEED);
    }

    public static void clearRuntimeState() {
        COMBO_STATE.clear();
        RIGHT_SLASH_STATE.clear();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearRuntimeState();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        invalidatePlayerCasts(id);
        RIGHT_SLASH_STATE.remove(id);
    }

    public static void invalidatePlayerCasts(UUID id) {
        COMBO_STATE.remove(id);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 0;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator()) return InteractionResultHolder.fail(stack);
        if (level.isClientSide && player.isLocalPlayer()) {
            WanYeNetworking.triggerClientPoMiRightSlash();
        }
        // 客户端 SUCCESS 由原版播放挥手。服务端伤害统一由动作包裁决。
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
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
                    markedTotal = Math.max(markedTotal,
                            FalseWorldEngine.recordPrefetchedHit(sp, level, e, Float.MAX_VALUE, 1));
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
        triggerGeoAnim(level, sp, "left_" + combo);
    }

    /** 第一式横扫，第二式反身挑斩。冷却与左键连段独立。 */
    public static void handleRightSlashAction(ServerPlayer sp, Vec3 eye, Vec3 look, boolean brandOnly) {
        ServerLevel level = sp.serverLevel();
        UUID id = sp.getUUID();
        int now = level.getServer().getTickCount();
        RightSlashState previous = RIGHT_SLASH_STATE.get(id);
        if (previous != null && now - previous.tick() < RIGHT_SLASH_COOLDOWN_TICKS) return;
        int step = previous == null || now - previous.tick() > 34 ? 0 : 1 - previous.step();
        RIGHT_SLASH_STATE.put(id, new RightSlashState(now, step));

        Vec3 origin = eye.add(0, -0.3, 0);
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        if (forward.lengthSqr() < 1e-6) {
            forward = Vec3.directionFromRotation(0, sp.getYRot());
        }
        Vec3 lateral = new Vec3(-forward.z, 0, forward.x).scale(step == 0 ? 1.1 : -1.3);
        AABB bounds = new AABB(origin, origin).inflate(RIGHT_RANGE, step == 0 ? 4.0 : 8.0, RIGHT_RANGE);
        int markedTotal = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> FalseWorldEngine.isValidCombatTarget(sp, entity))) {
            Vec3 to = target.getBoundingBox().getCenter().subtract(origin);
            if (to.lengthSqr() > RIGHT_RANGE * RIGHT_RANGE) continue;
            double horizontal = to.horizontalDistance();
            if (horizontal > 0.01 && to.dot(forward) < horizontal * RIGHT_ARC_DOT) continue;
            double sweepHeight = step == 0 ? 0.0 : horizontal * 0.30;
            if (Math.abs(to.y - sweepHeight) > (step == 0 ? 3.0 : 4.0)) continue;
            if (brandOnly) {
                markedTotal = Math.max(markedTotal,
                        FalseWorldEngine.recordPrefetchedHit(sp, level, target, Float.MAX_VALUE, 1));
            } else if (NirvanaCausalEngine.tryDealCausalStrike(level, sp, target, step == 0 ? 62.0F : 78.0F)) {
                Vec3 impulse = lateral.add(forward.scale(0.42)).add(0, step == 0 ? 0.25 : 0.72, 0);
                target.push(impulse.x, impulse.y, impulse.z);
                target.hurtMarked = true;
            }
        }
        if (brandOnly && markedTotal > 0) {
            sp.displayClientMessage(
                    Component.translatable("message.wanyeyouri.prefetch_marked", markedTotal).withStyle(ChatFormatting.GREEN),
                    true);
        }
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.POMI_SLASH.get(), SoundSource.PLAYERS, 1.0F, step == 0 ? 0.74F : 0.83F);
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_POMI_RIGHT_SLASH, sp.getId(),
                origin.x, origin.y, origin.z, look.x, look.y, look.z, step, brandOnly ? 1.35F : 1.10F));
        triggerGeoAnim(level, sp, "right_" + step);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.0").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.2").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("item.wanyeyouri.po_mi_chu_xin.desc.3").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
