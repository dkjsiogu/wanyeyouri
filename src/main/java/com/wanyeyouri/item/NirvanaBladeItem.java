package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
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
import net.minecraft.world.entity.decoration.ItemFrame;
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
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「万业有日涅槃无枝」（v3.2 跨存档修复 + 温润火焰音效 + 超级大蓄涤空 + 低调简约文风）：
 * <ul>
 *   <li><b>左键「斩」</b>：72 格（4.5 区块）爆山裂地三连斩（达到原右键蓄力级规模）；</li>
 *   <li><b>右键轻点「蜃楼」</b>：112 格（7 区块）静默索敌，极速火锋贯穿目标并击穿后方 40 格山体；</li>
 *   <li><b>右键蓄力「日炎」</b>：加长加粗至 112 格（7 区块）× 27 格宽烈焰巨峡；</li>
 *   <li><b>右键长蓄 ≥ 52 tick「涤空」</b>：148 格（9.25 区块）× 48 格宽遮天日炎，直接将前方彻底打空；</li>
 *   <li><b>潜行 + 右键「显日」</b>：背后显化 12 秒大日领域。</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public class NirvanaBladeItem extends SwordItem {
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
    private static final int MIRAGE_RELEASE_WINDOW = 5;
    private static final double MIN_CLIENT_AIM_DOT = Math.cos(Math.toRadians(35.0));
    private static final Map<UUID, Integer> MIRAGE_COOLDOWN_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> USE_START_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> SHORT_RELEASE_TICK = new ConcurrentHashMap<>();
    private static final String TAG_NO_TERRAIN = "wanyeyouri_no_terrain";

    public NirvanaBladeItem(Item.Properties properties) {
        super(Tiers.NETHERITE, properties);
    }

    /** 查询该剑当前是否开启地形破坏（默认开启，写入物品 CustomData 跨存档持久保存）。 */
    public static boolean isTerrainDamageEnabled(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return true;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.copyTag().getBoolean(TAG_NO_TERRAIN);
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
        USE_START_TICK.clear();
        SHORT_RELEASE_TICK.clear();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        COMBO_STATE.remove(id);
        MIRAGE_COOLDOWN_TICK.remove(id);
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
        return UseAnim.SPEAR;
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
                int duration = 240;
                NirvanaDomainHandler.activateDomain(sp, duration);
                if (isTerrainDamageEnabled(stack)) {
                    NirvanaTerrainSculptor.scorchDomainGround(sLevel, sp.position());
                }
                TriRealmEngine.forEachMirroredRealm(sp, (other, offset) -> {
                    Vec3 mappedPos = sp.position().add(offset);
                    if (isTerrainDamageEnabled(stack)) {
                        NirvanaTerrainSculptor.scorchDomainGround(other, mappedPos);
                    }
                    AABB area = new AABB(
                            mappedPos.x - 10.0, mappedPos.y - 6.0, mappedPos.z - 10.0,
                            mappedPos.x + 10.0, mappedPos.y + 6.0, mappedPos.z + 10.0);
                    for (LivingEntity e : other.getEntitiesOfClass(LivingEntity.class, area,
                            ent -> ent != sp && ent.isAlive())) {
                        NirvanaCausalEngine.dealCausalStrike(other, sp, e, 48.0F);
                    }
                });
                sp.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration, 0, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 2, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, duration, 1, false, false));
                sp.displayClientMessage(
                        Component.translatable("message.wanyeyouri.great_sun")
                                .withStyle(ChatFormatting.GOLD),
                        true);
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        WanYeSounds.GREAT_SUN_DOMAIN.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
                WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_GREAT_SUN, sp.getId(),
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                        duration, 1.0F));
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
        if (used >= SUPER_CHARGE_TICKS) {
            fireSuperOverchargeBeam(serverLevel, sp, terrain);
            if (!sp.isCreative()) sp.getCooldowns().addCooldown(this, 85);
        } else {
            float power = Mth.clamp((float) used / FULL_CHARGE_TICKS, 0.50F, 1.15F);
            fireSolarBeam(serverLevel, sp, power, terrain);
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
        if (p.actionType() == NirvanaActionPayload.ACTION_TOGGLE_TERRAIN) {
            boolean enabled = toggleTerrainDamage(blade);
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

        if (p.actionType() == NirvanaActionPayload.ACTION_LEFT_SLASH) {
            if (FalseWorldEngine.isActive(sp)) return;
            performHeavyComboSlash(level, sp, eye, look, 1.45F, terrain, p.targetEchoUuid());
        } else if (p.actionType() == NirvanaActionPayload.ACTION_MIRAGE_STRIKE) {
            if (FalseWorldEngine.isActive(sp)) return;
            int now = level.getServer().getTickCount();
            Integer released = SHORT_RELEASE_TICK.remove(id);
            if (released == null || now - released > MIRAGE_RELEASE_WINDOW || sp.isUsingItem()) return;
            Integer lastCast = MIRAGE_COOLDOWN_TICK.get(id);
            if (lastCast != null && now - lastCast < MIRAGE_COOLDOWN) return;
            MIRAGE_COOLDOWN_TICK.put(id, now);
            performMirageStrike(level, sp, p.targetEntityId(), eye, look, terrain, p.targetEchoUuid());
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
                                            Vec3 eye, Vec3 look, boolean terrain, java.util.UUID targetEchoUuid) {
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
        boolean triAll = TriRealmEngine.isActive(player);
        boolean doCarve = terrain || triAll;
        executeMirageInLevel(level, player, hintId, eye, look, doCarve, triAll);
        TriRealmEngine.forEachMirroredRealm(player, (other, offset) ->
                executeMirageInLevel(other, player, -1, eye.add(offset), look, true, true));
    }

    private static void executeMirageInLevel(ServerLevel level, ServerPlayer player, int hintId,
                                             Vec3 eye, Vec3 look, boolean terrain, boolean destroyAll) {
        boolean isPrimary = level == player.serverLevel();
        Entity target = null;
        if (hintId >= 0 && isPrimary) {
            Entity found = NirvanaCausalEngine.resolveRoot(level.getEntity(hintId));
            if (isMirageTarget(found, player)) {
                Vec3 to = found.getBoundingBox().getCenter().subtract(eye);
                if (to.lengthSqr() <= 120.0 * 120.0 && to.normalize().dot(look) >= Math.cos(Math.toRadians(20.0))) {
                    target = found;
                }
            }
        }
        if (target == null) {
            target = findFallbackRayTarget(level, player, eye, look, 112.0);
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
            HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(48.0)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            targetCenter = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(26.0)) : hit.getLocation();
            thrustDir = look;
        }

        Vec3 right = new Vec3(-thrustDir.z, 0.0, thrustDir.x);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 riftPos = targetCenter.subtract(thrustDir.scale(5.4)).add(right.scale(1.1)).add(0.0, 0.65, 0.0);
        Vec3 pierceDir = targetCenter.subtract(riftPos).normalize();
        Vec3 exitPos = targetCenter.add(pierceDir.scale(14.5));

        if (target != null) {
            NirvanaCausalEngine.executeMirageDecapitation(level, player, target);
        }
        for (int s = 1; s <= 18; s++) {
            Vec3 p = riftPos.lerp(exitPos.add(pierceDir.scale(14.0)), s / 18.0);
            AABB box = new AABB(p.x - 2.6, p.y - 2.6, p.z - 2.6, p.x + 2.6, p.y + 2.6, p.z + 2.6);
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> isMirageTarget(e, player))) {
                NirvanaCausalEngine.executeMirageDecapitation(level, player, other);
            }
        }

        if (terrain) {
            NirvanaTerrainSculptor.carveMiragePierce(level, riftPos, targetCenter, pierceDir, destroyAll);
        }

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
        }
    }

    /** 普通蓄力「日炎」（加长加粗至 112 格 / 7 区块 × 宽达 27 格！）。 */
    private void fireSolarBeam(ServerLevel level, ServerPlayer player, float power, boolean terrain) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        if (!isFinite(eye) || !isUsableDirection(look)) return;
        Vec3 right = new Vec3(-look.z, 0.0, look.x);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();

        double maxDist = 66.0 + 44.0 * power; // 最多 ~116 格（横跨 7 区块！）
        Vec3 start = eye.add(look.scale(1.55)).add(right.scale(0.35)).add(0.0, -0.18, 0.0);
        Vec3 end = eye.add(look.scale(maxDist));

        boolean triAll = TriRealmEngine.isActive(player);
        if (terrain || triAll) {
            NirvanaTerrainSculptor.carveSolarCanyon(level, start, end, power, triAll);
        }

        double beamLen = start.distanceTo(end);
        double radius = 8.0 + 5.5 * power;
        float dmg = 130.0F + 170.0F * power;
        sweepBeamDamage(level, player, start, end, look, beamLen, radius, dmg, 2.2, 4);

        TriRealmEngine.forEachMirroredRealm(player, (other, offset) -> {
            Vec3 mStart = start.add(offset);
            Vec3 mEnd = end.add(offset);
            NirvanaTerrainSculptor.carveSolarCanyon(other, mStart, mEnd, power, true);
            sweepBeamDamage(other, player, mStart, mEnd, look, beamLen, radius, dmg, 2.2, 8);
        });

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                WanYeSounds.SOLAR_BEAM.get(), SoundSource.PLAYERS, 1.25F, 0.96F);

        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SOLAR_BEAM, player.getId(),
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                power * 1.25F, 28.0F));
    }

    /** 超级大蓄「涤空」：按服务器视距直扫至天际（开启地形破坏时一眼望去彻底无物；关闭时仅歼灭实体保留地形）。 */
    private void fireSuperOverchargeBeam(ServerLevel level, ServerPlayer player, boolean terrain) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        if (!isFinite(eye) || !isUsableDirection(look)) return;
        Vec3 right = new Vec3(-look.z, 0.0, look.x);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();

        boolean triAll = TriRealmEngine.isActive(player);
        double maxDist = (terrain || triAll)
                ? NirvanaTerrainSculptor.carveHorizonAnnihilation(level, player.position(), look)
                : 240.0;
        Vec3 start = eye.add(look.scale(1.95)).add(right.scale(0.20)).add(0.0, -0.12, 0.0);
        Vec3 end = eye.add(look.scale(Math.min(maxDist, 240.0)));

        // 清空整个前向视距扇面内的全部敌对/普通生物与掉落物，不留半点浮空杂物
        wipeHorizonEntities(level, player, player.position(), look, maxDist);

        TriRealmEngine.forEachMirroredRealm(player, (other, offset) -> {
            Vec3 mappedFeet = player.position().add(offset);
            double otherDist = NirvanaTerrainSculptor.carveHorizonAnnihilation(other, mappedFeet, look);
            wipeHorizonEntities(other, player, mappedFeet, look, otherDist);
        });

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                WanYeSounds.SOLAR_OVERCHARGE.get(), SoundSource.PLAYERS, 1.45F, 0.92F);

        // power = 3.2F 触发客户端「视距涤空」五环遮天洪流特效！
        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SOLAR_BEAM, player.getId(),
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                3.2F, 46.0F));
    }

    private static void wipeHorizonEntities(ServerLevel level, ServerPlayer caster, Vec3 feet, Vec3 look, double maxDist) {
        boolean verticalMode = Math.abs(look.y) >= 0.78;
        double hLen = Math.hypot(look.x, look.z);
        double fx = verticalMode ? 0.0 : look.x / Math.max(1e-5, hLen);
        double fz = verticalMode ? 1.0 : look.z / Math.max(1e-5, hLen);
        double rx = -fz, rz = fx;

        int yCutMin = NirvanaTerrainSculptor.horizonMinY(level, feet, look);
        int yCutMax = NirvanaTerrainSculptor.horizonMaxY(level, feet, look);
        if (yCutMin > yCutMax) return;
        double bound = Math.min(maxDist, 260.0);
        AABB bigBox = new AABB(
                feet.x - bound, yCutMin, feet.z - bound,
                feet.x + bound, yCutMax + 1.0, feet.z + bound);
        for (Entity e : level.getEntities(caster, bigBox, ent -> ent != caster && ent.isAlive())) {
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            double vx = e.getX() - feet.x;
            double vz = e.getZ() - feet.z;
            boolean inside;
            if (verticalMode) {
                inside = e.getY() >= yCutMin && e.getY() < yCutMax + 1.0
                        && Math.hypot(vx, vz) <= NirvanaTerrainSculptor.VERTICAL_HORIZON_RADIUS;
            } else {
                double along = vx * fx + vz * fz;
                double lat = Math.abs(vx * rx + vz * rz);
                inside = along >= 5.0 && along <= maxDist && lat <= (36.0 + along * 1.68);
            }
            if (!inside) continue;
            if (e instanceof LivingEntity living) {
                NirvanaCausalEngine.executeMirageDecapitation(level, caster, living);
            } else if (e instanceof ItemEntity
                    || e instanceof net.minecraft.world.entity.item.FallingBlockEntity) {
                e.discard();
            }
        }
    }

    private static void sweepBeamDamage(ServerLevel level, ServerPlayer player, Vec3 start, Vec3 end,
                                        Vec3 look, double beamLen, double radius, float dmg,
                                        double kbScale, int particleStride) {
        Set<LivingEntity> hitSet = new HashSet<>();
        int samples = Math.max(14, (int) Math.ceil(beamLen / 3.0));
        for (int i = 1; i <= samples; i++) {
            double t = i / (double) samples;
            Vec3 p = start.lerp(end, t);
            AABB box = new AABB(p.x - radius, p.y - radius, p.z - radius, p.x + radius, p.y + radius, p.z + radius);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent != player && ent.isAlive())) {
                if (hitSet.add(target) && NirvanaCausalEngine.tryDealCausalStrike(level, player, target, dmg)) {
                    Vec3 kb = look.scale(kbScale).add(0.0, 0.9, 0.0);
                    target.push(kb.x, kb.y, kb.z);
                    target.hurtMarked = true;
                }
            }
            if (i % particleStride == 0) {
                level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                        p.x, p.y, p.z, 5, 1.8, 1.8, 1.8, 0.16);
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
            NirvanaCausalEngine.dealCausalStrike(sLevel, sp, target, 32.0F);
            sLevel.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                    target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                    10, 0.35, 0.40, 0.35, 0.12);
            performHeavyComboSlash(sLevel, sp, sp.getEyePosition(), sp.getLookAngle().normalize(), 1.50F, isTerrainDamageEnabled(stack), null);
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
            performHeavyComboSlash(sLevel, sp, sp.getEyePosition(), sp.getLookAngle().normalize(), 1.45F, isTerrainDamageEnabled(stack), null);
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
                                               float scale, boolean terrain, java.util.UUID targetEchoUuid) {
        if (!isFinite(eye) || !isUsableDirection(look)) return;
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

        // 2) 现世模式：72 格广域剑气横扫（开启三界同观时三界同步破坏一切！）
        boolean triAll = TriRealmEngine.isActive(sp);
        Vec3 slashOrigin = eye.add(0, -0.18, 0);
        executeSlashInLevel(level, sp, slashOrigin, look, combo, tilt, terrain || triAll, triAll);
        TriRealmEngine.forEachMirroredRealm(sp, (other, offset) ->
                executeSlashInLevel(other, sp, slashOrigin.add(offset), look, combo, tilt, true, true));

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.BLADE_SLASH.get(), SoundSource.PLAYERS, 0.82F,
                combo == 2 ? 0.86F : (combo == 1 ? 1.05F : 0.96F));

        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SLASH, sp.getId(),
                slashOrigin.x, slashOrigin.y, slashOrigin.z,
                look.x, look.y, look.z,
                tilt, scale));
    }

    private static void executeSlashInLevel(ServerLevel level, ServerPlayer sp, Vec3 slashOrigin,
                                            Vec3 look, int combo, float tilt, boolean terrain, boolean destroyAll) {
        Set<LivingEntity> hitSet = new HashSet<>();
        for (int s = 1; s <= 18; s++) {
            double d = 2.4 + s * 3.85;
            Vec3 p = slashOrigin.add(look.scale(d));
            double r = 4.2 + s * 0.42;
            AABB box = new AABB(p.x - r, p.y - r, p.z - r, p.x + r, p.y + r, p.z + r);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent != sp && ent.isAlive())) {
                if (hitSet.add(e) && NirvanaCausalEngine.tryDealCausalStrike(level, sp, e, combo == 2 ? 96.0F : 68.0F)) {
                    Vec3 kb = look.scale(1.45).add(0, combo == 1 ? 0.72 : 0.42, 0);
                    e.push(kb.x, kb.y, kb.z);
                    e.hurtMarked = true;
                }
            }
        }
        if (terrain) {
            NirvanaTerrainSculptor.carveSlashTrench(level, slashOrigin, look, tilt, destroyAll);
        }
    }

    private static Entity findFallbackRayTarget(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look, double range) {
        AABB search = new AABB(eye.x - range, eye.y - range, eye.z - range,
                eye.x + range, eye.y + range, eye.z + range);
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
        return target != null && target != player && target.isAlive()
                && !(target instanceof ArmorStand || target instanceof ItemFrame || target instanceof ItemEntity)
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
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
