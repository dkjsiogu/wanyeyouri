package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalLawEngine;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.TriRealmSyncPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.registry.WanYeSounds;
import com.wanyeyouri.temporal.TemporalEchoEngine;
import com.wanyeyouri.trirealm.TriRealmEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import static com.wanyeyouri.item.NirvanaSkillProfile.*;

import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-authoritative casts for the Nirvana blade. */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public class NirvanaBladeItem extends SwordItem implements GeoItem {
    public static final String GEO_CTRL = "combat";
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    public static final float ATTACK_DAMAGE = 20.0F;
    public static final float ATTACK_SPEED = -2.75F;

    /** 普通蓄力触发与满蓄阈值（ticks）。 */
    public static final int MIN_BEAM_TICKS = 9;
    public static final int FULL_CHARGE_TICKS = 22;
    /** 超级大蓄「涤空」就绪阈值（约 2.6 秒长按）。 */
    public static final int SUPER_CHARGE_TICKS = 52;

    /** 服务端三段连斩节奏记录（{comboStep, lastSlashTick}），退出世界自动清理且兼容新存档 gameTime 归零。 */
    private static final Map<UUID, long[]> COMBO_STATE = new ConcurrentHashMap<>();
    private static final int MIRAGE_COOLDOWN = 5;
    private static final int SCALE_CYCLE_COOLDOWN = 6;
    private static final int MIRAGE_RELEASE_WINDOW = 5;
    private static final double MIN_CLIENT_AIM_DOT = Math.cos(Math.toRadians(35.0));
    private static final Map<UUID, Integer> MIRAGE_COOLDOWN_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> SCALE_COOLDOWN_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> USE_START_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> SHORT_RELEASE_TICK = new ConcurrentHashMap<>();
    private static final String TAG_NO_TERRAIN = "wanyeyouri_no_terrain";
    private static final String TAG_POWER_STAGE = "wanyeyouri_power_stage";

    public NirvanaBladeItem(Item.Properties properties) {
        super(Tiers.NETHERITE, properties);
        GeoItem.registerSyncedAnimatable(this);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, GEO_CTRL, 2, state -> PlayState.STOP)
                .triggerableAnim("slash_0", RawAnimation.begin().thenPlay("nirvana_slash_0"))
                .triggerableAnim("slash_1", RawAnimation.begin().thenPlay("nirvana_slash_1"))
                .triggerableAnim("slash_2", RawAnimation.begin().thenPlay("nirvana_slash_2"))
                .triggerableAnim("thrust_lunge", RawAnimation.begin().thenPlay("nirvana_thrust_lunge"))
                .triggerableAnim("great_sun", RawAnimation.begin().thenPlay("nirvana_great_sun")));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    private static void triggerGeoAnim(ServerLevel level, ServerPlayer player, ItemStack stack, String animName) {
        if (stack.getItem() instanceof NirvanaBladeItem item) {
            item.triggerAnim(player, GeoItem.getOrAssignId(stack, level), GEO_CTRL, animName);
        }
    }

    /** 查询该剑当前是否开启地形破坏（默认开启，写入物品 CustomData 跨存档持久保存）。 */
    public static boolean isTerrainDamageEnabled(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return true;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.copyTag().getBoolean(TAG_NO_TERRAIN);
    }

    /** 查询该剑当前的巨剑解封阶位（0=常态，1=巨刃解封 15格，2=全威力·天日真形 36格）。 */
    public static int getPowerStage(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return POWER_STAGE_NORMAL;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return POWER_STAGE_NORMAL;
        return Mth.clamp(data.copyTag().getInt(TAG_POWER_STAGE), POWER_STAGE_NORMAL, POWER_STAGE_TITAN);
    }

    /** 设置该剑的巨剑解封阶位（写入 ItemStack CustomData，原版自动向全服同步并跨存档保存）。 */
    public static int setPowerStage(ItemStack stack, int stage) {
        int clamped = Mth.clamp(stage, POWER_STAGE_NORMAL, POWER_STAGE_TITAN);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (clamped == POWER_STAGE_NORMAL) {
                tag.remove(TAG_POWER_STAGE);
            } else {
                tag.putInt(TAG_POWER_STAGE, clamped);
            }
        });
        return clamped;
    }

    /** 循环切换巨剑解封阶位：0(常态) → 1(巨刃解封) → 2(全威力·天日真形) → 0。 */
    public static int cyclePowerStage(ItemStack stack) {
        return setPowerStage(stack, (getPowerStage(stack) + 1) % POWER_STAGE_COUNT);
    }

    /** 服务端统一应用巨剑形态切换并下发震撼音画反馈（支持 B 键与 /wanyeyouri scale 指令）。 */
    public static int applyPowerStage(ServerPlayer sp, ItemStack blade, int targetStage) {
        int next = setPowerStage(blade, targetStage);
        sp.inventoryMenu.broadcastChanges();
        String msgKey = switch (next) {
            case POWER_STAGE_GIANT -> "message.wanyeyouri.power_giant";
            case POWER_STAGE_TITAN -> "message.wanyeyouri.power_titan";
            default -> "message.wanyeyouri.power_normal";
        };
        ChatFormatting color = switch (next) {
            case POWER_STAGE_GIANT -> ChatFormatting.GOLD;
            case POWER_STAGE_TITAN -> ChatFormatting.RED;
            default -> ChatFormatting.GRAY;
        };
        sp.displayClientMessage(Component.translatable(msgKey).withStyle(color), true);
        ServerLevel level = sp.serverLevel();
        if (next == POWER_STAGE_NORMAL) {
            level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.55F, 0.88F);
        } else {
            level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    next == POWER_STAGE_TITAN ? WanYeSounds.SOLAR_OVERCHARGE.get() : WanYeSounds.SOLAR_READY.get(),
                    SoundSource.PLAYERS, next == POWER_STAGE_TITAN ? 1.25F : 0.92F,
                    next == POWER_STAGE_TITAN ? 0.78F : 0.94F);
            level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                    sp.getX(), sp.getY() + 1.5, sp.getZ(),
                    next == POWER_STAGE_TITAN ? 72 : 34,
                    next == POWER_STAGE_TITAN ? 3.2 : 1.8,
                    next == POWER_STAGE_TITAN ? 2.6 : 1.5,
                    next == POWER_STAGE_TITAN ? 3.2 : 1.8,
                    next == POWER_STAGE_TITAN ? 0.24 : 0.14);
            WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_POWER_UNLEASH, sp.getId(),
                    sp.getX(), sp.getY(), sp.getZ(),
                    0.0, 0.0, 0.0,
                    (float) next, next == POWER_STAGE_TITAN ? 26.0F : 18.0F));
        }
        return next;
    }

    /** 切换该剑的地形破坏开关，返回切换后的最新状态（true=破坏地形，false=不破坏地形）。 */
    public static boolean toggleTerrainDamage(ItemStack stack) {
        boolean nextEnabled = !isTerrainDamageEnabled(stack);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (nextEnabled) {
                tag.remove(TAG_NO_TERRAIN);
            } else {
                tag.putBoolean(TAG_NO_TERRAIN, true);
            }
        });
        return nextEnabled;
    }

    private static ItemStack heldBlade(Player player) {
        if (player.getMainHandItem().is(WanYeItems.blade())) return player.getMainHandItem();
        if (player.getOffhandItem().is(WanYeItems.blade())) return player.getOffhandItem();
        return ItemStack.EMPTY;
    }

    /** 退出世界/关服时清空服务端静态状态，杜绝旧存档时间戳污染新存档。 */
    public static void clearRuntimeState() {
        COMBO_STATE.clear();
        MIRAGE_COOLDOWN_TICK.clear();
        SCALE_COOLDOWN_TICK.clear();
        USE_START_TICK.clear();
        SHORT_RELEASE_TICK.clear();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        COMBO_STATE.remove(id);
        MIRAGE_COOLDOWN_TICK.remove(id);
        SCALE_COOLDOWN_TICK.remove(id);
        USE_START_TICK.remove(id);
        SHORT_RELEASE_TICK.remove(id);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackEntity(AttackEntityEvent event) {
        if (isHoldingBladeInPastMode(event.getEntity())) event.setCanceled(true);
        else if (event.getEntity() instanceof ServerPlayer sp && !heldBlade(sp).isEmpty() && FalseWorldEngine.isActive(sp)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBreakBlock(BlockEvent.BreakEvent event) {
        if (isHoldingBladeInPastMode(event.getPlayer())) event.setCanceled(true);
    }

    private static boolean isHoldingBladeInPastMode(Player player) {
        return player instanceof ServerPlayer sp && !heldBlade(sp).isEmpty()
                && TemporalEchoEngine.isPastModeEnabled(sp.getUUID());
    }

    public static ItemAttributeModifiers createBladeAttributes() {
        return SwordItem.createAttributes(Tiers.NETHERITE, ATTACK_DAMAGE, ATTACK_SPEED);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    /** 平时持刃仅偶尔响起微弱温暖的木心炭火燃烧声，绝无嘈杂叮当。 */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (level.isClientSide && isSelected && entity instanceof Player player && !player.isUsingItem()) {
            if (level.getGameTime() % 95L == 0L && level.random.nextFloat() < 0.72F) {
                level.playLocalSound(player.getX(), player.getY() + 1.1, player.getZ(),
                        SoundEvents.CAMPFIRE_CRACKLE, SoundSource.PLAYERS, 0.22F,
                        0.82F + level.random.nextFloat() * 0.16F, false);
            }
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp && (!sp.isAlive() || sp.isSpectator() || FalseWorldEngine.isActive(sp))) {
            return InteractionResultHolder.fail(stack);
        }
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && player instanceof ServerPlayer sp && level instanceof ServerLevel sLevel) {
                if (TemporalEchoEngine.isPastModeEnabled(sp.getUUID())) return InteractionResultHolder.fail(stack);
                int duration = DOMAIN_DURATION_TICKS;
                NirvanaDomainHandler.activateDomain(sp, duration, isTerrainDamageEnabled(stack));
                sp.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration, 0, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 2, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, duration, 1, false, false));
                sp.displayClientMessage(
                        Component.translatable("message.wanyeyouri.great_sun")
                                .withStyle(ChatFormatting.GOLD),
                        true);
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        WanYeSounds.GREAT_SUN_DOMAIN.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
                int powerStage = getPowerStage(stack);
                float sunIntensity = powerStage == POWER_STAGE_TITAN ? 1.65F : (powerStage == POWER_STAGE_GIANT ? 1.30F : 1.0F);
                WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_GREAT_SUN, sp.getId(),
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                        duration, sunIntensity));
                triggerGeoAnim(sLevel, sp, stack, "great_sun");
                if (!sp.isCreative()) {
                    sp.getCooldowns().addCooldown(this, 160);
                }
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        if (player.isUsingItem()) return InteractionResultHolder.consume(stack);
        player.startUsingItem(hand);
        if (player instanceof ServerPlayer sp && sp.isUsingItem()) {
            USE_START_TICK.put(sp.getUUID(), sp.serverLevel().getServer().getTickCount());
            SHORT_RELEASE_TICK.remove(sp.getUUID());
        }
        if (!level.isClientSide) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    WanYeSounds.SOLAR_CHARGE.get(), SoundSource.PLAYERS, 0.62F, 1.0F);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        int used = getUseDuration(stack, entity) - remainingUseDuration;
        if (level.isClientSide) {
            return;
        }
        if (entity instanceof ServerPlayer sp
                && (TemporalEchoEngine.isPastModeEnabled(sp.getUUID()) || FalseWorldEngine.isActive(sp))) return;
        // 蓄力过程纯火焰燃烧呼吸，无叮当提示音
        if (used > 8 && used % 12 == 0) {
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.CAMPFIRE_CRACKLE, SoundSource.PLAYERS, 0.55F, 0.85F);
            if (level instanceof ServerLevel sLevel) {
                int cnt = used >= SUPER_CHARGE_TICKS ? 12 : 5;
                sLevel.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                        entity.getX(), entity.getY() + 1.4, entity.getZ(), cnt, 0.85, 0.9, 0.85, 0.08);
            }
        }
        if (used == FULL_CHARGE_TICKS) {
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.45F, 0.72F);
        } else if (used == SUPER_CHARGE_TICKS) {
            // 超级大蓄就绪：深沉烈火涌动 + 极简提示
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    WanYeSounds.SOLAR_READY.get(), SoundSource.PLAYERS, 0.95F, 0.96F);
            if (entity instanceof ServerPlayer sp) {
                sp.displayClientMessage(
                        Component.translatable("message.wanyeyouri.super_ready").withStyle(ChatFormatting.GOLD),
                        true);
            }
            if (level instanceof ServerLevel sLevel) {
                sLevel.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                        entity.getX(), entity.getY() + 1.6, entity.getZ(), 28, 1.4, 1.2, 1.4, 0.16);
            }
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (level.isClientSide) {
            // Always send the Mirage target hint on local release; the server classifies once against its own tick counter.
            if (entity instanceof Player player && player.isLocalPlayer()) {
                WanYeNetworking.triggerClientMirageStrike();
            }
            return;
        }
        if (!(entity instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        Integer started = USE_START_TICK.remove(id);
        SHORT_RELEASE_TICK.remove(id);
        if (started == null || !sp.isAlive() || sp.isSpectator() || heldBlade(sp).isEmpty()
                || FalseWorldEngine.isActive(sp)) return;

        ServerLevel serverLevel = sp.serverLevel();
        int now = serverLevel.getServer().getTickCount();
        int used = now - started;
        if (used < MIN_BEAM_TICKS) {
            // The client sends its Mirage target after the vanilla release packet.
            SHORT_RELEASE_TICK.put(id, now);
            return;
        }
        if (TemporalEchoEngine.isPastModeEnabled(id)) return;

        boolean terrain = isTerrainDamageEnabled(stack);
        int powerStage = getPowerStage(stack);
        if (used >= SUPER_CHARGE_TICKS) {
            fireSuperOverchargeBeam(serverLevel, sp, terrain, powerStage);
            if (!sp.isCreative()) sp.getCooldowns().addCooldown(this, 85);
        } else {
            float power = Mth.clamp((float) (used - MIN_BEAM_TICKS) / (FULL_CHARGE_TICKS - MIN_BEAM_TICKS), 0.0F, 1.0F);
            fireSolarBeam(serverLevel, sp, power, terrain, powerStage);
            if (!sp.isCreative()) sp.getCooldowns().addCooldown(this, 45);
        }
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int remainingTicks) {
        if (entity instanceof ServerPlayer sp) USE_START_TICK.remove(sp.getUUID());
    }

    /** 处理客户端发来的左键空挥重斩 / 万业蜃楼 / V 地形 / G 斩过去 / N 三界同观 / 点击秒传指令。 */
    public static void handleActionPacket(ServerPlayer sp, NirvanaActionPayload p) {
        if (!sp.isAlive() || sp.isSpectator() || !p.hasFiniteVectors()) return;
        ItemStack blade = heldBlade(sp);
        UUID id = sp.getUUID();
        if (p.actionType() == NirvanaActionPayload.ACTION_TOGGLE_PAST_MODE) {
            if (blade.isEmpty() && !TemporalEchoEngine.isPastModeEnabled(id)) return;
            boolean pastOn = TemporalEchoEngine.togglePastMode(sp);
            if (pastOn) {
                NirvanaDomainHandler.deactivateDomain(sp);
                SHORT_RELEASE_TICK.remove(id);
                if (sp.getUseItem().is(WanYeItems.blade())) sp.stopUsingItem();
            }
            notifyPastModeSwitch(sp, pastOn);
            return;
        }
        if (p.actionType() == NirvanaActionPayload.ACTION_TOGGLE_TRIREALM) {
            if (blade.isEmpty() && !TriRealmEngine.isActive(sp)) return;
            TriRealmEngine.toggle(sp);
            return;
        }
        if (p.actionType() == NirvanaActionPayload.ACTION_TRIREALM_LEAP) {
            int realm = p.targetEntityId();
            if (!blade.isEmpty() && TriRealmEngine.isActive(sp)
                    && (realm == TriRealmSyncPayload.REALM_NETHER || realm == TriRealmSyncPayload.REALM_OVERWORLD
                    || realm == TriRealmSyncPayload.REALM_END)) {
                TriRealmEngine.leapToRealm(sp, (byte) realm);
            }
            return;
        }

        if (blade.isEmpty()) {
            return;
        }
        ServerLevel level = sp.serverLevel();
        if (p.actionType() == NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE) {
            int now = level.getServer().getTickCount();
            Integer last = SCALE_COOLDOWN_TICK.get(id);
            if (last != null && now - last < SCALE_CYCLE_COOLDOWN) return;
            SCALE_COOLDOWN_TICK.put(id, now);
            int nextStage = (getPowerStage(blade) + 1) % POWER_STAGE_COUNT;
            applyPowerStage(sp, blade, nextStage);
            return;
        }
        if (p.actionType() == NirvanaActionPayload.ACTION_TOGGLE_TERRAIN) {
            boolean enabled = toggleTerrainDamage(blade);
            if (!enabled) {
                NirvanaTerrainSculptor.cancelPending(id);
                NirvanaDomainHandler.stopScorch(sp);
            }
            sp.inventoryMenu.broadcastChanges();
            sp.displayClientMessage(
                    Component.translatable(enabled ? "message.wanyeyouri.terrain_on" : "message.wanyeyouri.terrain_off")
                            .withStyle(enabled ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                    true);
            level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    enabled ? SoundEvents.FIRECHARGE_USE : SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS, 0.28F, enabled ? 1.35F : 1.15F);
            return;
        }

        Vec3 eye = sp.getEyePosition();
        Vec3 serverLook = sp.getLookAngle().normalize();
        Vec3 look = new Vec3(p.lx(), p.ly(), p.lz()).normalize();
        if (!isUsableDirection(look) || look.dot(serverLook) < MIN_CLIENT_AIM_DOT) look = serverLook;
        if (!isFinite(eye) || !isUsableDirection(look)) return;
        boolean terrain = isTerrainDamageEnabled(blade);
        int powerStage = getPowerStage(blade);

        if (p.actionType() == NirvanaActionPayload.ACTION_LEFT_SLASH) {
            if (FalseWorldEngine.isActive(sp)) return;
            float slashVisualScale = 1.45F * (float) POWER_COMBAT_MULT[powerStage];
            performHeavyComboSlash(level, sp, eye, look, slashVisualScale, terrain, powerStage, p.targetEchoUuid());
        } else if (p.actionType() == NirvanaActionPayload.ACTION_MIRAGE_STRIKE) {
            if (FalseWorldEngine.isActive(sp)) return;
            int now = level.getServer().getTickCount();
            Integer released = SHORT_RELEASE_TICK.remove(id);
            if (released == null || now - released > MIRAGE_RELEASE_WINDOW || sp.isUsingItem()) return;
            Integer lastCast = MIRAGE_COOLDOWN_TICK.get(id);
            if (lastCast != null && now - lastCast < MIRAGE_COOLDOWN) return;
            MIRAGE_COOLDOWN_TICK.put(id, now);
            performMirageStrike(level, sp, p.targetEntityId(), eye, look, terrain, powerStage, p.targetEchoUuid());
        }
    }

    private static boolean isUsableDirection(Vec3 look) {
        return isFinite(look) && look.lengthSqr() > 0.0;
    }

    private static boolean isFinite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static void notifyPastModeSwitch(ServerPlayer sp, boolean pastOn) {
        sp.displayClientMessage(
                Component.translatable(pastOn ? "message.wanyeyouri.mode_past" : "message.wanyeyouri.mode_present")
                        .withStyle(pastOn ? ChatFormatting.RED : ChatFormatting.GOLD),
                true);
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.TEMPORAL_SLASH.get(), SoundSource.PLAYERS, 0.42F, pastOn ? 1.12F : 0.90F);
    }

    /** 「万业蜃楼」：G 斩过去模式下仅精准点杀单一锁定的过去残影（绝不误伤现世或炸地形！）；现世/三界模式下破坏一切！ */
    private static void performMirageStrike(ServerLevel level, ServerPlayer player, int hintId,
                                            Vec3 eye, Vec3 look, boolean terrain, int powerStage, java.util.UUID targetEchoUuid) {
        CausalLawEngine.ensureRecordingFor(player);
        if (TemporalEchoEngine.isPastModeEnabled(player.getUUID())) {
            if (!TemporalEchoEngine.tryStrikePastEcho(level, player, targetEchoUuid, eye, look, 72.0, true)) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        WanYeSounds.BLADE_SLASH.get(), SoundSource.PLAYERS, 0.45F, 1.18F);
            }
            return;
        }
        // 现世模式下若瞄准已亡爆炸残影亦可顺手斩过去
        if (TemporalEchoEngine.tryStrikePastEcho(level, player, targetEchoUuid, eye, look, 72.0, true)) {
            return;
        }
        executeMirageInLevel(level, player, hintId, eye, look, terrain, powerStage);
        TriRealmEngine.forEachMirroredRealm(player, (other, offset) ->
                executeMirageInLevel(other, player, -1, eye.add(offset), look, terrain, powerStage));
    }

    private static void executeMirageInLevel(ServerLevel level, ServerPlayer player, int hintId,
                                             Vec3 eye, Vec3 look, boolean terrain, int powerStage) {
        boolean isPrimary = level == player.serverLevel();
        Entity target = null;
        if (hintId >= 0 && isPrimary) {
            Entity found = NirvanaCausalEngine.resolveRoot(level.getEntity(hintId));
            if (isMirageTarget(found, player)) {
                Vec3 to = found.getBoundingBox().getCenter().subtract(eye);
                if (to.lengthSqr() <= 330.0 * 330.0 && to.normalize().dot(look) >= Math.cos(Math.toRadians(20.0))) {
                    target = found;
                }
            }
        }
        if (target == null) {
            target = findFallbackRayTarget(level, player, eye, look, MIRAGE_LOCK_RANGE);
        }

        Vec3 targetCenter;
        Vec3 thrustDir;
        float targetHeight = 1.8F;
        if (target != null) {
            targetCenter = target.getBoundingBox().getCenter().add(0.0, target.getBbHeight() * 0.22, 0.0);
            targetHeight = Math.max(1.2F, target.getBbHeight());
            Vec3 toTarget = targetCenter.subtract(eye);
            thrustDir = toTarget.lengthSqr() < 1e-4 ? look : toTarget.normalize();
        } else {
            Vec3 end = eye.add(look.scale(96));
            ClipContext aim = new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
            targetCenter = BlockGetter.traverseBlocks(eye, end, aim, (context, pos) -> {
                var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null) return null;
                var state = chunk.getBlockState(pos);
                var hit = context.getBlockShape(state, level, pos).clip(eye, end, pos);
                return hit == null ? null : hit.getLocation();
            }, context -> end);
            thrustDir = look;
        }

        Vec3 right = new Vec3(-thrustDir.z, 0.0, thrustDir.x);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 riftPos = targetCenter.subtract(thrustDir.scale(5.4)).add(right.scale(1.1)).add(0.0, 0.65, 0.0);
        Vec3 pierceDir = targetCenter.subtract(riftPos).normalize();
        Vec3 exitPos = riftPos.add(pierceDir.scale(MIRAGE_PIERCE_LEN));
        double scaleMult = POWER_COMBAT_MULT[Mth.clamp(powerStage, 0, POWER_STAGE_TITAN)];
        double corridorRadius = MIRAGE_CORRIDOR_RADIUS * scaleMult;
        Set<Entity> severed = new HashSet<>();
        if (target != null && NirvanaCausalEngine.executeMirageDecapitation(level, player, target)) severed.add(target);
        AABB corridor = new AABB(riftPos, exitPos).inflate(corridorRadius);
        for (Entity raw : level.getEntities(player, corridor)) {
            Entity root = NirvanaCausalEngine.resolveRoot(raw);
            if (!(root instanceof LivingEntity) || !isMirageTarget(root, player) || severed.contains(root)) continue;
            if (intersectsBeam(raw.getBoundingBox(), riftPos, pierceDir, MIRAGE_PIERCE_LEN, corridorRadius)) {
                NirvanaCausalEngine.executeMirageDecapitation(level, player, root);
                severed.add(root);
            }
        }
        if (terrain) NirvanaTerrainSculptor.scheduleMiragePierce(level, riftPos, pierceDir, scaleMult, player.getUUID());

        if (isPrimary) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    WanYeSounds.MIRAGE_DECAPITATE.get(), SoundSource.PLAYERS, 0.88F, 0.98F);
            level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                    targetCenter.x, targetCenter.y, targetCenter.z, 18, 0.7, 0.7, 0.7, 0.16);
            WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_MIRAGE_DECAPITATION, player.getId(),
                    riftPos.x, riftPos.y, riftPos.z,
                    exitPos.x, exitPos.y, exitPos.z,
                    targetHeight, 22.0F));
            WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_NIRVANA_THRUST, player.getId(),
                    eye.x, eye.y, eye.z, look.x, look.y, look.z,
                    1.0F, 10.5F));
            triggerGeoAnim(level, player, heldBlade(player), "thrust_lunge");
        }
    }

    private void fireSolarBeam(ServerLevel level, ServerPlayer player, float power, boolean terrain, int powerStage) {
        CausalLawEngine.ensureRecordingFor(player);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        if (!isFinite(eye) || !isUsableDirection(look)) return;
        double scaleMult = POWER_COMBAT_MULT[Mth.clamp(powerStage, 0, POWER_STAGE_TITAN)];
        double length = Mth.lerp(power, SOLAR_BEAM_MIN_LEN, SOLAR_BEAM_MAX_LEN) * Math.min(1.5, scaleMult);
        double radius = Mth.lerp(power, SOLAR_BEAM_MIN_RADIUS, SOLAR_BEAM_MAX_RADIUS) * scaleMult;
        float damage = Mth.lerp(power, SOLAR_BEAM_BASE_DAMAGE, SOLAR_BEAM_MAX_DAMAGE) * (float) scaleMult;
        Vec3 start = eye.add(look.scale(1.55));
        Vec3 end = start.add(look.scale(length));
        if (terrain) NirvanaTerrainSculptor.carveSolarCanyon(level, start, end, power, scaleMult, player.getUUID());
        sweepBeamDamage(level, player, start, end, look, length, radius, damage, 2.2 * scaleMult);
        TriRealmEngine.forEachMirroredRealm(player, (other, offset) -> {
            Vec3 from = start.add(offset), to = end.add(offset);
            if (terrain) NirvanaTerrainSculptor.carveSolarCanyon(other, from, to, power, scaleMult, player.getUUID());
            sweepBeamDamage(other, player, from, to, look, length, radius, damage, 2.2 * scaleMult);
        });

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                WanYeSounds.SOLAR_BEAM.get(), SoundSource.PLAYERS, 1.25F, 0.96F);

        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SOLAR_BEAM, player.getId(),
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                Mth.lerp(power, 0.75F, 1.45F) * (float) Math.min(1.6, scaleMult), 28.0F));
        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_NIRVANA_THRUST, player.getId(),
                start.x, start.y, start.z, look.x, look.y, look.z,
                1.25F, 12.0F));
        triggerGeoAnim(level, player, heldBlade(player), "thrust_lunge");
    }

    /** 超级大蓄「涤空 · 无穷尽」：按服务器视距并持久化延伸至世界边界；全威力巨剑形态下张口再扩张至 2.1×！ */
    private void fireSuperOverchargeBeam(ServerLevel level, ServerPlayer player, boolean terrain, int powerStage) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        if (!isFinite(eye) || !isUsableDirection(look)) return;
        int stage = Mth.clamp(powerStage, 0, POWER_STAGE_TITAN);
        double scarWidthMult = POWER_SCAR_WIDTH_MULT[stage];
        var origins = new LinkedHashMap<>(TriRealmEngine.getMirroredOrigins(player));
        origins.put(level, player.position());
        // Preflight all dimensions on the server thread so a full mirror cannot leave a partial cast.
        boolean createScars = terrain;
        if (terrain) {
            for (var realm : origins.keySet()) {
                if (!InfiniteAnnihilationSavedData.get(realm).hasCapacity()) {
                    player.displayClientMessage(Component.translatable("message.wanyeyouri.scars_full",
                            realm.dimension().location().toString()), true);
                    createScars = false;
                    break;
                }
            }
        }
        long run = createScars ? CausalLawEngine.getOrStartState(player).runId : 0L;
        UUID cast = UUID.randomUUID();
        double bound = Math.max(320.0, level.getServer().getPlayerList().getViewDistance() * 16.0 + 32.0);
        for (var entry : origins.entrySet()) {
            ServerLevel realm = entry.getKey();
            Vec3 feet = entry.getValue();
            var scar = AnnihilationScar.create(realm, cast, player.getUUID(), run, feet, look, scarWidthMult);
            if (createScars) AnnihilationScarScheduler.registerScarAndQueueLoaded(realm, scar, feet);
            wipeHorizonEntities(realm, player, scar, bound);
        }
        Vec3 start = eye.add(look.scale(1.95));
        Vec3 end = eye.add(look.scale(HORIZON_VISUAL_BEAM_LEN));

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                WanYeSounds.SOLAR_OVERCHARGE.get(), SoundSource.PLAYERS, 1.45F, 0.92F);

        float beamPower = stage == POWER_STAGE_TITAN ? 4.8F : (stage == POWER_STAGE_GIANT ? 4.1F : 3.5F);
        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SOLAR_BEAM, player.getId(),
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                beamPower, 56.0F));
        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_NIRVANA_THRUST, player.getId(),
                start.x, start.y, start.z, look.x, look.y, look.z,
                1.65F, 14.0F));
        triggerGeoAnim(level, player, heldBlade(player), "thrust_lunge");
    }

    private static void wipeHorizonEntities(ServerLevel level, ServerPlayer caster, AnnihilationScar scar, double bound) {
        if (scar.yCutMin() > scar.yCutMax()) return;
        double width = scar.baseHalfW() + (bound - scar.startDist()) * scar.fanSlope();
        double extent = scar.verticalMode() ? scar.vertRadius() : Math.hypot(bound, width);
        AABB area = new AABB(scar.ox() - extent, scar.yCutMin(), scar.oz() - extent,
                scar.ox() + extent, scar.yCutMax() + 1.0, scar.oz() + extent);
        Set<Entity> hit = new HashSet<>();
        for (Entity raw : level.getEntities(caster, area)) {
            if (!scar.intersectsEntity(raw.getBoundingBox(), bound)) continue;
            Entity root = NirvanaCausalEngine.resolveRoot(raw);
            if (!hit.add(root)) continue;
            if (root instanceof LivingEntity) NirvanaCausalEngine.tryDealCausalStrike(level, caster, root, Float.MAX_VALUE);
            else if (root instanceof ItemEntity || root instanceof FallingBlockEntity || root instanceof Projectile) root.discard();
        }
    }

    /** Squared distance to an AABB is convex along a segment. Clamp the closest point to the finite beam. */
    private static boolean intersectsBeam(AABB box, Vec3 start, Vec3 dir, double length, double radius) {
        double lo = 0, hi = length;
        for (int i = 0; i < 24; i++) {
            double t = (lo + hi) * 0.5;
            double x = start.x + t * dir.x, y = start.y + t * dir.y, z = start.z + t * dir.z;
            double dx = x - Mth.clamp(x, box.minX, box.maxX);
            double dy = y - Mth.clamp(y, box.minY, box.maxY);
            double dz = z - Mth.clamp(z, box.minZ, box.maxZ);
            if (dx * dx + dy * dy + dz * dz <= radius * radius) return true;
            if (dx * dir.x + dy * dir.y + dz * dir.z < 0) lo = t;
            else hi = t;
        }
        return box.distanceToSqr(start.add(dir.scale((lo + hi) * 0.5))) <= radius * radius + 1e-8;
    }

    private static void sweepBeamDamage(ServerLevel level, ServerPlayer player, Vec3 start, Vec3 end,
                                        Vec3 look, double length, double radius, float damage, double knockback) {
        Set<Entity> hit = new HashSet<>();
        for (Entity raw : level.getEntities(player, new AABB(start, end).inflate(radius))) {
            Entity target = NirvanaCausalEngine.resolveRoot(raw);
            if (!(target instanceof LivingEntity) || hit.contains(target)
                    || !intersectsBeam(raw.getBoundingBox(), start, look, length, radius)) continue;
            hit.add(target);
            if (NirvanaCausalEngine.tryDealCausalStrike(level, player, target, damage)) {
                target.push(look.x * knockback, look.y * knockback + 0.9, look.z * knockback);
                target.hurtMarked = true;
            }
        }
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker instanceof ServerPlayer sp
                && (TemporalEchoEngine.isPastModeEnabled(sp.getUUID()) || FalseWorldEngine.isActive(sp))) {
            // 斩过去或假世隔绝模式下绝不直接伤害现世生灵！
            return false;
        }
        if (attacker instanceof ServerPlayer sp && attacker.level() instanceof ServerLevel sLevel) {
            int powerStage = getPowerStage(stack);
            float mult = (float) POWER_COMBAT_MULT[powerStage];
            NirvanaCausalEngine.dealCausalStrike(sLevel, sp, target, 32.0F * mult);
            sLevel.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                    target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                    10, 0.35, 0.40, 0.35, 0.12);
            performHeavyComboSlash(sLevel, sp, sp.getEyePosition(), sp.getLookAngle().normalize(),
                    1.50F * mult, isTerrainDamageEnabled(stack), powerStage, null);
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity, InteractionHand hand) {
        if (entity instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && sp.level() instanceof ServerLevel sLevel) {
            if (TemporalEchoEngine.isPastModeEnabled(sp.getUUID()) || FalseWorldEngine.isActive(sp)) {
                // 斩过去或假世隔绝模式禁止触发现世 72 格大片横扫与劈山！
                return false;
            }
            int powerStage = getPowerStage(stack);
            float mult = (float) POWER_COMBAT_MULT[powerStage];
            performHeavyComboSlash(sLevel, sp, sp.getEyePosition(), sp.getLookAngle().normalize(),
                    1.45F * mult, isTerrainDamageEnabled(stack), powerStage, null);
        }
        return false;
    }

    /**
     * 左键三连斩：
     * <ul>
     *   <li><b>G 键斩过去模式</b>：纯外科手术级单点斩过去——绝不波及现世生灵、绝不劈出 72 格大峡谷！</li>
     *   <li><b>现世 / N 键三界同观模式</b>：三连爆山裂地重斩；开启三界同观时三界同步破坏一切！</li>
     * </ul>
     */
    private static void performHeavyComboSlash(ServerLevel level, ServerPlayer sp, Vec3 eye, Vec3 look,
                                               float scale, boolean terrain, int powerStage, java.util.UUID targetEchoUuid) {
        if (!isFinite(eye) || !isUsableDirection(look)) return;
        CausalLawEngine.ensureRecordingFor(sp);
        long now = level.getGameTime();
        long[] st = COMBO_STATE.computeIfAbsent(sp.getUUID(), k -> new long[]{-1L, -1000L});
        long delta = now - st[1];
        if (delta >= 0L && delta <= 3L) {
            return;
        }
        int combo = (delta < 0L || delta > 42L) ? 0 : (int) ((st[0] + 1L) % 3L);
        st[0] = combo;
        st[1] = now;

        // 1) 斩过去模式（G 键）：只精准斩断单一锁定的过去残影，绝不触发 72 格大片横扫与地形破坏！
        if (TemporalEchoEngine.isPastModeEnabled(sp.getUUID())) {
            boolean hit = TemporalEchoEngine.tryStrikePastEcho(level, sp, targetEchoUuid, eye, look, 72.0, false);
            if (!hit) {
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        WanYeSounds.BLADE_SLASH.get(), SoundSource.PLAYERS, 0.50F, 1.15F);
            }
            return;
        }

        float tilt = switch (combo) {
            case 1 -> 24.0F;
            case 2 -> -82.0F;
            default -> -26.0F;
        };

        // The terrain toggle & power stage follow the cast into every mirrored realm.
        Vec3 slashOrigin = eye.add(0, -0.18, 0);
        executeSlashInLevel(level, sp, slashOrigin, look, combo, tilt, terrain, powerStage);
        TriRealmEngine.forEachMirroredRealm(sp, (other, offset) ->
                executeSlashInLevel(other, sp, slashOrigin.add(offset), look, combo, tilt, terrain, powerStage));

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.BLADE_SLASH.get(), SoundSource.PLAYERS, powerStage == POWER_STAGE_TITAN ? 1.15F : 0.82F,
                (combo == 2 ? 0.86F : (combo == 1 ? 1.05F : 0.96F)) - powerStage * 0.08F);

        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SLASH, sp.getId(),
                slashOrigin.x, slashOrigin.y, slashOrigin.z,
                look.x, look.y, look.z,
                tilt, scale));
        triggerGeoAnim(level, sp, heldBlade(sp), "slash_" + combo);
    }

    private static void executeSlashInLevel(ServerLevel level, ServerPlayer sp, Vec3 slashOrigin,
                                            Vec3 look, int combo, float tilt, boolean terrain, int powerStage) {
        double scaleMult = POWER_COMBAT_MULT[Mth.clamp(powerStage, 0, POWER_STAGE_TITAN)];
        double length = SLASH_DIST[combo] * (powerStage == POWER_STAGE_TITAN ? 1.35 : (powerStage == POWER_STAGE_GIANT ? 1.18 : 1.0));
        Vec3 end = slashOrigin.add(look.scale(length));
        sweepBeamDamage(level, sp, slashOrigin, end, look, length, 12.0 * scaleMult, SLASH_DAMAGE[combo] * (float) scaleMult, (3.5 + combo) * scaleMult);
        if (terrain) NirvanaTerrainSculptor.carveSlashTrench(level, slashOrigin, look, tilt, length, scaleMult, sp.getUUID());
    }

    private static Entity findFallbackRayTarget(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look, double range) {
        AABB search = new AABB(eye, eye.add(look.scale(range))).inflate(range * Math.sin(Math.toRadians(13.5)));
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        double minDot = Math.cos(Math.toRadians(13.5));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, search,
                ent -> isMirageTarget(ent, player))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist < 1.2 || dist > range) continue;
            double dot = to.scale(1.0 / dist).dot(look);
            if (dot < minDot) continue;
            double score = (1.0 - dot) * 90.0 + dist * 0.032;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static boolean isMirageTarget(Entity target, ServerPlayer player) {
        return target instanceof LivingEntity && target != player && target.isAlive()
                && !(target instanceof ServerPlayer sp && (!player.canHarmPlayer(sp) || FalseWorldEngine.isIsolatedFrom(sp, player)))
                && !(target instanceof ArmorStand)
                && !(target instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.0")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.1")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.2")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.3")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.4")
                .withStyle(ChatFormatting.DARK_AQUA));
        boolean terrain = isTerrainDamageEnabled(stack);
        tooltip.add(Component.translatable(terrain
                        ? "item.wanyeyouri.wan_ye_you_ri.terrain_on"
                        : "item.wanyeyouri.wan_ye_you_ri.terrain_off")
                .withStyle(terrain ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY));
        int stage = getPowerStage(stack);
        String powerKey = switch (stage) {
            case POWER_STAGE_GIANT -> "item.wanyeyouri.wan_ye_you_ri.power_giant";
            case POWER_STAGE_TITAN -> "item.wanyeyouri.wan_ye_you_ri.power_titan";
            default -> "item.wanyeyouri.wan_ye_you_ri.power_normal";
        };
        tooltip.add(Component.translatable(powerKey)
                .withStyle(stage == POWER_STAGE_TITAN ? ChatFormatting.RED
                        : (stage == POWER_STAGE_GIANT ? ChatFormatting.GOLD : ChatFormatting.GRAY)));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
