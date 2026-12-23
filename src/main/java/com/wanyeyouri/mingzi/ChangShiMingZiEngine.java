package com.wanyeyouri.mingzi;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalLawEngine;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.item.NirvanaCausalEngine;
import com.wanyeyouri.item.NirvanaDomainHandler;
import com.wanyeyouri.network.ChangShiMingZiSyncPayload;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeSounds;
import com.wanyeyouri.temporal.TemporalEchoEngine;
import com.wanyeyouri.trirealm.TriRealmEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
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
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 常世万法仙君 · 姜明子核心神通与时间线引擎。
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class ChangShiMingZiEngine {
    public static final int DEFAULT_TREE_DURATION_TICKS = 1200;
    public static final int MAX_BRANCH_RELICS = 12;
    public static final double DOORNAIL_MAX_RANGE = 160.0;
    public static final double DOORNAIL_IMPACT_RADIUS = 13.5;
    public static final int DOORNAIL_PIN_TICKS = 200;

    public static final String NBT_PROJECTED_TAG = "wanyeyouri_mingzi_projected";
    public static final String NBT_SOURCE_TREASURE = "source_treasure";
    public static final String NBT_ERA_YEAR = "era_year";
    public static final String NBT_POWER_BONUS = "power_bonus";
    public static final String NBT_CASTER_NAME = "caster_name";

    public static final float[][] BRANCH_SOCKETS = {
            {-2.35F, 2.55F, -0.45F},
            { 2.35F, 2.55F, -0.45F},
            {-3.45F, 3.85F,  0.25F},
            { 3.45F, 3.85F,  0.25F},
            {-1.85F, 4.75F, -1.05F},
            { 1.85F, 4.75F, -1.05F},
            {-3.90F, 5.55F, -0.30F},
            { 3.90F, 5.55F, -0.30F},
            {-2.55F, 6.65F,  0.55F},
            { 2.55F, 6.65F,  0.55F},
            {-1.25F, 7.45F, -0.35F},
            { 1.25F, 7.45F, -0.35F},
    };

    private static final int[] TIMELINE_ERAS = {-1046, -221, 390, 397, 500, 530, 1279, 2025, 2680, 3530};

    public static final class MingZiSession {
        public final int sessionId;
        public final UUID casterId;
        public Vec3 treeOrigin;
        public float treeYaw;
        public final int maxTicks;
        public int remainingTicks;
        public int ageTicks = 0;
        public int causalPenaltiesTanked = 0;
        public final List<ItemStack> branchRelics = new ArrayList<>();
        public ItemStack lastProjectedVessel = ItemStack.EMPTY;
        public int lastProjectedEraYear = 530;
        public boolean syncDirty = true;

        MingZiSession(int sessionId, ServerPlayer caster, int maxTicks) {
            this.sessionId = sessionId;
            this.casterId = caster.getUUID();
            this.treeOrigin = caster.position();
            this.treeYaw = caster.getYRot();
            this.maxTicks = Math.max(60, maxTicks);
            this.remainingTicks = this.maxTicks;
        }
    }

    private static final class DoorNailSuppressionZone {
        final ServerLevel level;
        final UUID casterId;
        final Vec3 center;
        int remainingTicks;

        DoorNailSuppressionZone(ServerLevel level, UUID casterId, Vec3 center, int ticks) {
            this.level = level;
            this.casterId = casterId;
            this.center = center;
            this.remainingTicks = ticks;
        }
    }

    private static final Map<UUID, MingZiSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> DETERRENCE_ACTIVE = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_PROJECT_USE_TICK = new ConcurrentHashMap<>();
    private static final List<DoorNailSuppressionZone> DOORNAIL_ZONES = new ArrayList<>();
    private static int nextSessionId = 1;

    private ChangShiMingZiEngine() {
    }

    public static void clearAll() {
        SESSIONS.clear();
        DETERRENCE_ACTIVE.clear();
        LAST_PROJECT_USE_TICK.clear();
        DOORNAIL_ZONES.clear();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        SESSIONS.remove(id);
        DETERRENCE_ACTIVE.remove(id);
        LAST_PROJECT_USE_TICK.remove(id);
    }

    public static boolean isActive(@Nullable ServerPlayer sp) {
        return sp != null && SESSIONS.containsKey(sp.getUUID());
    }

    public static boolean isActive(UUID id) {
        return SESSIONS.containsKey(id);
    }

    public static boolean isDeterrenceActive(UUID id) {
        return Boolean.TRUE.equals(DETERRENCE_ACTIVE.get(id));
    }

    @Nullable
    public static MingZiSession getSession(UUID id) {
        return SESSIONS.get(id);
    }

    public static int getBranchRelicCount(UUID id) {
        MingZiSession s = SESSIONS.get(id);
        return s == null ? 0 : s.branchRelics.size();
    }

    public static boolean hasMingZiEligibility(Player player) {
        if (player.getMainHandItem().is(WanYeItems.changShiMingZi())
                || player.getOffhandItem().is(WanYeItems.changShiMingZi())
                || player.getMainHandItem().is(WanYeItems.sanZhenMingZiJian())
                || player.getOffhandItem().is(WanYeItems.sanZhenMingZiJian())) {
            return true;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (st.is(WanYeItems.changShiMingZi()) || st.is(WanYeItems.sanZhenMingZiJian())) {
                return true;
            }
        }
        return false;
    }

    public static void handleActionPacket(ServerPlayer sp, NirvanaActionPayload payload) {
        if (!sp.isAlive() || sp.isSpectator() || !payload.hasFiniteVectors()) return;
        Vec3 eye = new Vec3(payload.ex(), payload.ey(), payload.ez());
        Vec3 look = new Vec3(payload.lx(), payload.ly(), payload.lz());
        if (eye.distanceToSqr(sp.getEyePosition()) > 36.0) {
            eye = sp.getEyePosition();
        }
        if (look.lengthSqr() < 1e-6) {
            look = sp.getLookAngle();
        } else {
            look = look.normalize();
        }

        switch (payload.actionType()) {
            case NirvanaActionPayload.ACTION_TOGGLE_CHANG_SHI_MING_ZI -> toggleSession(sp);
            case NirvanaActionPayload.ACTION_MINGZI_PROJECT_TREASURE -> projectTreasureOntoTimeline(sp);
            case NirvanaActionPayload.ACTION_MINGZI_SWORD_DETERRENCE -> toggleSwordDeterrence(sp);
            case NirvanaActionPayload.ACTION_MINGZI_DOORNAIL_STRIKE ->
                    executeDoorNailStrike(sp, payload.targetEntityId(), eye, look);
            default -> {
            }
        }
    }

    public static boolean toggleSession(ServerPlayer sp) {
        if (SESSIONS.containsKey(sp.getUUID())) {
            deactivateSession(sp, true);
            return false;
        }
        return activateSession(sp, DEFAULT_TREE_DURATION_TICKS);
    }

    public static boolean activateSession(ServerPlayer sp, int durationTicks) {
        if (!sp.isAlive() || sp.isSpectator()) return false;
        if (!hasMingZiEligibility(sp)) return false;

        FalseWorldEngine.abortIfActive(sp);
        TriRealmEngine.forceDeactivate(sp);
        if (TemporalEchoEngine.isPastModeEnabled(sp.getUUID())) {
            TemporalEchoEngine.setPastMode(sp, false);
        }
        NirvanaDomainHandler.deactivateDomain(sp);

        int sid = nextSessionId++;
        if (nextSessionId <= 0) nextSessionId = 1;
        MingZiSession session = new MingZiSession(sid, sp, durationTicks);

        seedInitialBranchRelics(sp, session);
        SESSIONS.put(sp.getUUID(), session);

        ServerLevel level = sp.serverLevel();
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.MINGZI_MANIFEST.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_MINGZI_TITLE_BANNER, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 0.0F, 26.0F));
        broadcastSync(sp, session);
        sp.displayClientMessage(Component.translatable("message.wanyeyouri.mingzi_enter",
                session.branchRelics.size()).withStyle(ChatFormatting.AQUA), true);
        return true;
    }

    public static void deactivateSession(ServerPlayer sp, boolean notify) {
        MingZiSession removed = SESSIONS.remove(sp.getUUID());
        if (removed == null) return;
        broadcastInactive(sp);
        if (notify) {
            sp.displayClientMessage(Component.translatable("message.wanyeyouri.mingzi_exit")
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }

    private static void seedInitialBranchRelics(ServerPlayer sp, MingZiSession session) {
        if (isWorthyTreasureForBranch(sp.getMainHandItem())) {
            addBranchRelicIfUnique(session, sp.getMainHandItem());
        }
        if (isWorthyTreasureForBranch(sp.getOffhandItem())) {
            addBranchRelicIfUnique(session, sp.getOffhandItem());
        }
        for (int i = 0; i < sp.getInventory().getContainerSize() && session.branchRelics.size() < 6; i++) {
            ItemStack st = sp.getInventory().getItem(i);
            if (isWorthyTreasureForBranch(st)) {
                addBranchRelicIfUnique(session, st);
            }
        }
        ItemStack[] canonical = {
                new ItemStack(WanYeItems.sanZhenMingZiJian()),
                new ItemStack(WanYeItems.poMiBlade()),
                new ItemStack(Items.TOTEM_OF_UNDYING),
                new ItemStack(Items.ENCHANTED_BOOK),
                new ItemStack(Items.ENDER_EYE),
                new ItemStack(Items.GOLDEN_SWORD)
        };
        for (ItemStack c : canonical) {
            if (session.branchRelics.size() >= 6) break;
            addBranchRelicIfUnique(session, c);
        }
    }

    private static boolean isWorthyTreasureForBranch(ItemStack stack) {
        if (stack.isEmpty() || isProjectedTreasure(stack)) return false;
        if (stack.is(WanYeItems.changShiMingZi()) || stack.is(WanYeItems.falseWorldSeal())
                || stack.is(Items.BOWL)) {
            return false;
        }
        if (stack.is(WanYeItems.sanZhenMingZiJian())
                || stack.is(WanYeItems.blade())
                || stack.is(WanYeItems.poMiBlade())) {
            return true;
        }
        return stack.getMaxStackSize() == 1 && !(stack.getItem() instanceof ArmorItem);
    }

    private static void addBranchRelicIfUnique(MingZiSession session, ItemStack candidate) {
        if (candidate == null || candidate.isEmpty()) return;
        for (ItemStack existing : session.branchRelics) {
            if (ItemStack.isSameItem(existing, candidate)) {
                return;
            }
        }
        ItemStack copy = candidate.copyWithCount(1);
        if (session.branchRelics.size() >= MAX_BRANCH_RELICS) {
            session.branchRelics.removeFirst();
        }
        session.branchRelics.add(copy);
    }

    public static boolean projectTreasureOntoTimeline(ServerPlayer sp) {
        if (!hasMingZiEligibility(sp)) return false;
        MingZiSession session = SESSIONS.get(sp.getUUID());
        if (session == null) {
            if (!activateSession(sp, DEFAULT_TREE_DURATION_TICKS)) {
                return false;
            }
            session = SESSIONS.get(sp.getUUID());
            if (session == null) return false;
        }

        ItemStack sourceTreasure = selectSourceTreasureForBranch(sp, session);
        addBranchRelicIfUnique(session, sourceTreasure);
        ItemStack[] twelvePool = {
                new ItemStack(WanYeItems.sanZhenMingZiJian()),
                new ItemStack(WanYeItems.poMiBlade()),
                new ItemStack(WanYeItems.blade()),
                new ItemStack(Items.TRIDENT),
                new ItemStack(Items.MACE),
                new ItemStack(Items.TOTEM_OF_UNDYING),
                new ItemStack(Items.ENCHANTED_BOOK),
                new ItemStack(Items.AMETHYST_SHARD),
                new ItemStack(Items.BELL),
                new ItemStack(Items.HEART_OF_THE_SEA),
                new ItemStack(Items.BLAZE_ROD),
                new ItemStack(Items.NETHER_STAR),
        };
        int added = 0;
        for (ItemStack extra : twelvePool) {
            if (session.branchRelics.size() >= MAX_BRANCH_RELICS || added >= 2) break;
            int before = session.branchRelics.size();
            addBranchRelicIfUnique(session, extra);
            if (session.branchRelics.size() > before) added++;
        }

        ServerLevel level = sp.serverLevel();
        int eraIndex = Math.floorMod(session.ageTicks + session.branchRelics.size() * 3, TIMELINE_ERAS.length);
        int targetEraYear = TIMELINE_ERAS[eraIndex];
        int slotIdx = Math.max(0, session.branchRelics.size() - 1);
        Vec3 branchPos = worldBranchSocketPos(session, slotIdx);

        Vec3 vesselWorldPos = sp.position().add(0.0, 1.0, 0.0);
        ItemStack projectedSample = ItemStack.EMPTY;

        ItemStack off = sp.getOffhandItem();
        if (isHumbleVesselCandidate(off)) {
            imprintTimelineProjection(off, sourceTreasure, targetEraYear, sp.getScoreboardName());
            projectedSample = off.copyWithCount(1);
            vesselWorldPos = sp.position().add(sp.getLookAngle().scale(0.8)).add(0.0, 1.1, 0.0);
        }

        if (projectedSample.isEmpty()) {
            int bestSlot = findBestHumbleVesselSlot(sp);
            if (bestSlot >= 0) {
                ItemStack invStack = sp.getInventory().getItem(bestSlot);
                if (invStack.getCount() > 1) {
                    ItemStack single = invStack.split(1);
                    imprintTimelineProjection(single, sourceTreasure, targetEraYear, sp.getScoreboardName());
                    projectedSample = single.copyWithCount(1);
                    if (!sp.getInventory().add(single)) {
                        sp.drop(single, false);
                    }
                } else {
                    imprintTimelineProjection(invStack, sourceTreasure, targetEraYear, sp.getScoreboardName());
                    projectedSample = invStack.copyWithCount(1);
                }
                vesselWorldPos = sp.position().add(0.0, 1.15, 0.0);
            }
        }

        if (projectedSample.isEmpty()) {
            List<ItemEntity> groundItems = level.getEntitiesOfClass(ItemEntity.class,
                    sp.getBoundingBox().inflate(22.0),
                    ie -> ie.isAlive() && !ie.getItem().isEmpty() && !isProjectedTreasure(ie.getItem()));
            groundItems.sort(Comparator.comparingInt((ItemEntity ie) -> ie.getItem().is(Items.BOWL) ? 0 : 1)
                    .thenComparingDouble(ie -> ie.distanceToSqr(sp)));
            if (!groundItems.isEmpty()) {
                ItemEntity targetIe = groundItems.getFirst();
                ItemStack groundStack = targetIe.getItem();
                ItemStack empowered = groundStack.split(1);
                imprintTimelineProjection(empowered, sourceTreasure, targetEraYear, sp.getScoreboardName());
                if (groundStack.isEmpty()) {
                    targetIe.setItem(empowered);
                } else {
                    targetIe.setItem(groundStack);
                    ItemEntity spawned = new ItemEntity(level, targetIe.getX(), targetIe.getY() + 0.25, targetIe.getZ(), empowered);
                    spawned.setGlowingTag(true);
                    level.addFreshEntity(spawned);
                }
                targetIe.setGlowingTag(true);
                projectedSample = empowered.copyWithCount(1);
                vesselWorldPos = targetIe.position().add(0.0, 0.35, 0.0);
            }
        }

        List<LivingEntity> timelineMortals = level.getEntitiesOfClass(LivingEntity.class,
                sp.getBoundingBox().inflate(24.0),
                e -> e.isAlive() && e != sp && (e instanceof AbstractVillager || (e instanceof Mob m && !(e instanceof Enemy))));
        if (!timelineMortals.isEmpty()) {
            LivingEntity mortal = timelineMortals.getFirst();
            mortal.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 3, false, true));
            mortal.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 600, 4, false, true));
            mortal.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200, 0, false, false));
            if (projectedSample.isEmpty()) {
                ItemStack beggarBowl = new ItemStack(Items.BOWL);
                imprintTimelineProjection(beggarBowl, sourceTreasure, targetEraYear, sp.getScoreboardName());
                mortal.setItemSlot(EquipmentSlot.MAINHAND, beggarBowl.copy());
                if (sp.getOffhandItem().isEmpty()) {
                    sp.setItemInHand(InteractionHand.OFF_HAND, beggarBowl);
                } else if (!sp.getInventory().add(beggarBowl)) {
                    sp.drop(beggarBowl, false);
                }
                projectedSample = beggarBowl.copyWithCount(1);
                vesselWorldPos = mortal.position().add(0.0, mortal.getBbHeight() * 0.6, 0.0);
            }
        }

        if (projectedSample.isEmpty()) {
            ItemStack materializedBowl = new ItemStack(Items.BOWL);
            imprintTimelineProjection(materializedBowl, sourceTreasure, targetEraYear, sp.getScoreboardName());
            projectedSample = materializedBowl.copyWithCount(1);
            if (sp.getOffhandItem().isEmpty()) {
                sp.setItemInHand(InteractionHand.OFF_HAND, materializedBowl);
            } else if (!sp.getInventory().add(materializedBowl)) {
                sp.drop(materializedBowl, false);
            }
            vesselWorldPos = sp.position().add(sp.getLookAngle().scale(1.2)).add(0.0, 1.1, 0.0);
        }

        sp.inventoryMenu.broadcastChanges();

        session.causalPenaltiesTanked++;
        session.lastProjectedVessel = projectedSample;
        session.lastProjectedEraYear = targetEraYear;
        session.syncDirty = true;

        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.MINGZI_PROJECT.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_MINGZI_BRANCH_PROJECTION, sp.getId(),
                branchPos.x, branchPos.y, branchPos.z,
                vesselWorldPos.x, vesselWorldPos.y, vesselWorldPos.z,
                targetEraYear, slotIdx));
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_MINGZI_TITLE_BANNER, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 2.0F, 22.0F));
        broadcastSync(sp, session);

        String eraLabel = targetEraYear < 0 ? ("公元前 " + Math.abs(targetEraYear) + " 年") : ("公元 " + targetEraYear + " 年");
        sp.displayClientMessage(Component.translatable("message.wanyeyouri.mingzi_projected",
                sourceTreasure.getHoverName(), eraLabel, projectedSample.getHoverName())
                .withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    private static ItemStack selectSourceTreasureForBranch(ServerPlayer sp, MingZiSession session) {
        ItemStack main = sp.getMainHandItem();
        if (!main.isEmpty() && !isProjectedTreasure(main) && !main.is(Items.BOWL)
                && !main.is(WanYeItems.changShiMingZi())) {
            return main.copyWithCount(1);
        }
        ItemStack off = sp.getOffhandItem();
        if (!off.isEmpty() && !isProjectedTreasure(off) && !off.is(Items.BOWL)
                && isWorthyTreasureForBranch(off)) {
            return off.copyWithCount(1);
        }
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            ItemStack st = sp.getInventory().getItem(i);
            if (st.is(WanYeItems.sanZhenMingZiJian()) || st.is(WanYeItems.blade()) || st.is(WanYeItems.poMiBlade())) {
                return st.copyWithCount(1);
            }
        }
        if (!session.branchRelics.isEmpty()) {
            return session.branchRelics.getFirst().copyWithCount(1);
        }
        return new ItemStack(WanYeItems.sanZhenMingZiJian());
    }

    private static int findBestHumbleVesselSlot(ServerPlayer sp) {
        int fallbackSlot = -1;
        for (int i = 0; i < sp.getInventory().items.size(); i++) {
            ItemStack st = sp.getInventory().items.get(i);
            if (!isHumbleVesselCandidate(st)) continue;
            if (st.is(Items.BOWL)) {
                return i;
            }
            if (fallbackSlot < 0) {
                fallbackSlot = i;
            }
        }
        return fallbackSlot;
    }

    private static boolean isHumbleVesselCandidate(ItemStack stack) {
        if (stack.isEmpty() || isProjectedTreasure(stack)) return false;
        if (stack.is(WanYeItems.sanZhenMingZiJian())
                || stack.is(WanYeItems.blade())
                || stack.is(WanYeItems.poMiBlade())
                || stack.is(WanYeItems.changShiMingZi())
                || stack.is(WanYeItems.falseWorldSeal())) {
            return false;
        }
        if (stack.getItem() instanceof ArmorItem) return false;
        return stack.is(Items.BOWL)
                || stack.is(Items.STICK)
                || stack.is(Items.WOODEN_SWORD)
                || stack.is(Items.WOODEN_HOE)
                || stack.is(Items.WOODEN_SHOVEL)
                || stack.is(Items.WOODEN_PICKAXE)
                || stack.is(Items.WOODEN_AXE)
                || stack.is(Items.FLOWER_POT)
                || stack.is(Items.BRICK)
                || stack.is(Items.BOOK)
                || stack.is(Items.PAPER)
                || stack.is(Items.BREAD)
                || stack.is(Items.ROTTEN_FLESH)
                || stack.getMaxStackSize() > 1;
    }

    public static void imprintTimelineProjection(ItemStack vessel, ItemStack sourceTreasure,
                                                 int eraYear, String casterName) {
        if (vessel.isEmpty()) return;
        String baseName = vessel.getItem().getName(vessel).getString();
        String srcName = sourceTreasure.getHoverName().getString();
        String eraText = eraYear < 0 ? ("前" + Math.abs(eraYear) + "年") : ("公元" + eraYear + "年");

        CompoundTag custom = vessel.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag proj = new CompoundTag();
        proj.putString(NBT_SOURCE_TREASURE, BuiltInRegistries.ITEM.getKey(sourceTreasure.getItem()).toString());
        proj.putString("source_label", srcName);
        proj.putInt(NBT_ERA_YEAR, eraYear);
        proj.putFloat(NBT_POWER_BONUS, 280.0F);
        proj.putString(NBT_CASTER_NAME, casterName);
        custom.put(NBT_PROJECTED_TAG, proj);
        vessel.set(DataComponents.CUSTOM_DATA, CustomData.of(custom));
        vessel.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        vessel.set(DataComponents.CUSTOM_NAME, Component.literal("「常世投射 · " + baseName + "」")
                .withStyle(st -> st.withColor(ChatFormatting.GOLD).withItalic(false)));
        vessel.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("燃枝本源：" + srcName + "（跨世投射至 " + eraText + "）").withStyle(ChatFormatting.AQUA),
                Component.literal("凡器得仙君青焰枝头借法，纵乞丐破碗亦具万法仙威").withStyle(ChatFormatting.GRAY),
                Component.literal("左键：280 因果真伤 · 右键：唤落常世青焰十二仙兵").withStyle(ChatFormatting.YELLOW)
        )));
    }

    public static boolean isProjectedTreasure(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        return cd != null && cd.contains(NBT_PROJECTED_TAG);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttackWithProjectedVessel(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || sp.level().isClientSide()) return;
        ItemStack held = sp.getMainHandItem();
        if (!isProjectedTreasure(held)) return;
        Entity target = event.getTarget();
        if (!target.isAlive() || target == sp) return;

        ServerLevel level = sp.serverLevel();
        boolean hit = NirvanaCausalEngine.tryDealCausalStrike(level, sp, target, 280.0F);
        if (hit) {
            Vec3 center = target.getBoundingBox().getCenter();
            for (LivingEntity nearby : level.getEntitiesOfClass(LivingEntity.class,
                    target.getBoundingBox().inflate(6.5),
                    e -> FalseWorldEngine.isValidCombatTarget(sp, e) && e != target)) {
                NirvanaCausalEngine.tryDealCausalStrike(level, sp, nearby, 160.0F);
            }
            level.playSound(null, center.x, center.y, center.z,
                    WanYeSounds.MINGZI_PROJECT.get(), SoundSource.PLAYERS, 0.90F, 1.18F);
            WanYeNetworking.broadcastNear(level, center.x, center.y, center.z, 64.0,
                    new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_MINGZI_RELIC_BURST, sp.getId(),
                            sp.getX(), sp.getEyeY() - 0.2, sp.getZ(),
                            center.x, center.y, center.z, 1.0F, 1.6F));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickProjectedVessel(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        ItemStack stack = event.getItemStack();
        if (!isProjectedTreasure(stack)) return;
        if (event.getLevel().isClientSide()) return;

        ServerLevel level = sp.serverLevel();
        long now = level.getGameTime();
        Long last = LAST_PROJECT_USE_TICK.get(sp.getUUID());
        if (last != null && now - last >= 0L && now - last < 8L) {
            event.setCanceled(true);
            return;
        }
        LAST_PROJECT_USE_TICK.put(sp.getUUID(), now);

        sp.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 400, 3, false, true));
        sp.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 160, 2, false, true));

        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle().normalize();
        Vec3 focus = eye.add(look.scale(10.0));
        BlockHitResult clip = level.clip(new ClipContext(eye, eye.add(look.scale(26.0)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp));
        if (clip.getType() != BlockHitResult.Type.MISS) {
            focus = clip.getLocation();
        }

        int struck = 0;
        AABB area = new AABB(eye, focus).inflate(9.0);
        for (LivingEntity enemy : level.getEntitiesOfClass(LivingEntity.class, area,
                e -> FalseWorldEngine.isValidCombatTarget(sp, e))) {
            if (NirvanaCausalEngine.tryDealCausalStrike(level, sp, enemy, 320.0F)) {
                struck++;
                Vec3 ec = enemy.getBoundingBox().getCenter();
                WanYeNetworking.broadcastNear(level, ec.x, ec.y, ec.z, 64.0,
                        new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_MINGZI_RELIC_BURST, sp.getId(),
                                sp.getX(), sp.getEyeY(), sp.getZ(),
                                ec.x, ec.y, ec.z, 2.0F, 2.0F));
            }
        }
        if (struck == 0) {
            WanYeNetworking.broadcastNear(level, focus.x, focus.y, focus.z, 64.0,
                    new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_MINGZI_RELIC_BURST, sp.getId(),
                            sp.getX(), sp.getEyeY(), sp.getZ(),
                            focus.x, focus.y, focus.z, 2.0F, 1.8F));
        }
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.MINGZI_PROJECT.get(), SoundSource.PLAYERS, 0.92F, 1.06F);
        sp.swing(event.getHand(), true);
        event.setCanceled(true);
    }

    public static void onMingZiSwordMelee(ServerPlayer sp, LivingEntity target) {
        ServerLevel level = sp.serverLevel();
        NirvanaCausalEngine.tryDealCausalStrike(level, sp, target, 95.0F);
        Vec3 tc = target.getBoundingBox().getCenter();
        WanYeNetworking.broadcastNear(level, tc.x, tc.y, tc.z, 64.0,
                new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_MINGZI_RELIC_BURST, sp.getId(),
                        sp.getX(), sp.getEyeY(), sp.getZ(), tc.x, tc.y, tc.z, 0.0F, 1.25F));
    }

    public static boolean toggleSwordDeterrence(ServerPlayer sp) {
        UUID id = sp.getUUID();
        boolean next = !isDeterrenceActive(id);
        if (next) {
            DETERRENCE_ACTIVE.put(id, true);
            sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    WanYeSounds.MINGZI_MANIFEST.get(), SoundSource.PLAYERS, 0.85F, 1.16F);
            sp.displayClientMessage(Component.translatable("message.wanyeyouri.mingzi_deterrence_on")
                    .withStyle(ChatFormatting.GOLD), true);
        } else {
            DETERRENCE_ACTIVE.remove(id);
            sp.displayClientMessage(Component.translatable("message.wanyeyouri.mingzi_deterrence_off")
                    .withStyle(ChatFormatting.GRAY), true);
        }
        MingZiSession s = SESSIONS.get(id);
        if (s != null) {
            broadcastSync(sp, s);
        } else {
            broadcastDeterrenceOnly(sp, next);
        }
        return next;
    }

    public static Vec3 executeDoorNailStrike(ServerPlayer sp, int lockedTargetId, Vec3 eye, Vec3 look) {
        ServerLevel level = sp.serverLevel();
        DETERRENCE_ACTIVE.put(sp.getUUID(), true);

        Vec3 impactPos = null;
        Entity directTarget = lockedTargetId >= 0 ? level.getEntity(lockedTargetId) : null;
        if (directTarget instanceof LivingEntity le && le.isAlive() && le != sp) {
            impactPos = le.position();
        }
        if (impactPos == null) {
            LivingEntity bestAimed = findAimedEnemy(level, sp, eye, look, DOORNAIL_MAX_RANGE);
            if (bestAimed != null) {
                impactPos = bestAimed.position();
            }
        }
        if (impactPos == null) {
            BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(DOORNAIL_MAX_RANGE)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp));
            if (hit.getType() != BlockHitResult.Type.MISS) {
                impactPos = hit.getLocation();
            } else {
                Vec3 fwd = eye.add(look.scale(34.0));
                impactPos = new Vec3(fwd.x, sp.getY(), fwd.z);
            }
        }

        int witnesses = level.getEntitiesOfClass(LivingEntity.class,
                sp.getBoundingBox().inflate(48.0),
                e -> e.isAlive() && (e instanceof Player || e instanceof AbstractVillager || e instanceof Enemy)).size();
        int lightningBolts = Mth.clamp(1 + witnesses / 2, 2, 6);

        boolean astralProtected = isActive(sp);
        MingZiSession session = SESSIONS.get(sp.getUUID());
        if (session != null) {
            session.causalPenaltiesTanked += lightningBolts;
            session.syncDirty = true;
            broadcastSync(sp, session);
        } else {
            broadcastDeterrenceOnly(sp, true);
            if (!sp.isCreative() && !sp.isSpectator()) {
                float backlash = Math.min(sp.getHealth() - 2.0F, lightningBolts * 2.5F);
                if (backlash > 0.5F) {
                    sp.setHealth(sp.getHealth() - backlash);
                }
            }
        }

        if (!astralProtected) {
            WanYeNetworking.broadcastNear(level, sp.getX(), sp.getY(), sp.getZ(), 192.0,
                    new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_CAUSAL_LIGHTNING, sp.getId(),
                            sp.getX(), sp.getY(), sp.getZ(),
                            sp.getX(), sp.getY(), sp.getZ(),
                            1.0F, 24.0F));
        }

        AABB impactBox = new AABB(impactPos, impactPos).inflate(DOORNAIL_IMPACT_RADIUS, 28.0, DOORNAIL_IMPACT_RADIUS);
        int defeatedOrPinned = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, impactBox,
                e -> FalseWorldEngine.isValidCombatTarget(sp, e))) {
            stripTotemsIfMob(target);
            target.setDeltaMovement(0.0, -2.5, 0.0);
            if (NirvanaCausalEngine.tryDealCausalStrike(level, sp, target, 9999.0F)) {
                defeatedOrPinned++;
            }
        }

        ItemStack nirvana = findNirvanaStack(sp);
        if (!nirvana.isEmpty() && com.wanyeyouri.item.NirvanaBladeItem.isTerrainDamageEnabled(nirvana)) {
            carveDoorNailPinSocket(level, BlockPos.containing(impactPos));
        }

        synchronized (DOORNAIL_ZONES) {
            if (DOORNAIL_ZONES.size() >= 16) {
                DOORNAIL_ZONES.removeFirst();
            }
            DOORNAIL_ZONES.add(new DoorNailSuppressionZone(level, sp.getUUID(), impactPos, DOORNAIL_PIN_TICKS));
        }

        Vec3 hiltPos = sp.position().add(0.0, 5.5, 0.0);
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.MINGZI_DOORNAIL.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        if (impactPos.distanceToSqr(sp.position()) > 64.0) {
            level.playSound(null, impactPos.x, impactPos.y, impactPos.z,
                    WanYeSounds.MINGZI_DOORNAIL.get(), SoundSource.PLAYERS, 1.0F, 0.96F);
        }
        NirvanaEffectPayload descentPayload = new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_MINGZI_DOORNAIL_DESCENT, sp.getId(),
                hiltPos.x, hiltPos.y, hiltPos.z,
                impactPos.x, impactPos.y, impactPos.z,
                lightningBolts, 130.0F);
        WanYeNetworking.broadcastNear(level, sp.getX(), sp.getY(), sp.getZ(), 256.0, descentPayload);
        if (impactPos.distanceToSqr(sp.position()) > 100.0 * 100.0) {
            WanYeNetworking.broadcastNear(level, impactPos.x, impactPos.y, impactPos.z, 256.0, descentPayload);
        }
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_MINGZI_TITLE_BANNER, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 1.0F, 26.0F));

        sp.displayClientMessage(Component.translatable(
                astralProtected ? "message.wanyeyouri.mingzi_doornail_astral" : "message.wanyeyouri.mingzi_doornail_mortal",
                lightningBolts, defeatedOrPinned).withStyle(ChatFormatting.AQUA), true);
        return impactPos;
    }

    private static void stripTotemsIfMob(LivingEntity target) {
        if (target instanceof Player) return;
        if (target.getMainHandItem().is(Items.TOTEM_OF_UNDYING)) {
            target.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        if (target.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            target.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }
    }

    private static ItemStack findNirvanaStack(ServerPlayer sp) {
        if (sp.getMainHandItem().is(WanYeItems.blade())) return sp.getMainHandItem();
        if (sp.getOffhandItem().is(WanYeItems.blade())) return sp.getOffhandItem();
        return ItemStack.EMPTY;
    }

    private static void carveDoorNailPinSocket(ServerLevel level, BlockPos center) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                int r2 = dx * dx + dz * dz;
                if (r2 > 18) continue;
                int depth = r2 <= 4 ? 3 : (r2 <= 10 ? 2 : 1);
                for (int dy = 0; dy >= -depth; dy--) {
                    mp.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!level.hasChunk(mp.getX() >> 4, mp.getZ() >> 4)) continue;
                    BlockState st = level.getBlockState(mp);
                    if (st.isAir() || st.getDestroySpeed(level, mp) < 0) continue;
                    com.wanyeyouri.causal.CausalJournal.recordBlockBeforeChange(level, mp, st);
                    level.setBlock(mp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    @Nullable
    private static LivingEntity findAimedEnemy(ServerLevel level, ServerPlayer sp, Vec3 eye, Vec3 look, double range) {
        Vec3 end = eye.add(look.scale(range));
        AABB search = new AABB(eye, end).inflate(6.0);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity cand : level.getEntitiesOfClass(LivingEntity.class, search,
                e -> FalseWorldEngine.isValidCombatTarget(sp, e))) {
            Vec3 to = cand.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist < 0.5 || dist > range) continue;
            double dot = to.scale(1.0 / dist).dot(look);
            if (dot < Math.cos(Math.toRadians(16.0))) continue;
            double perp = dist * Math.sqrt(Math.max(0.0, 1.0 - dot * dot));
            double score = perp * 4.0 + dist * 0.15;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        return best;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMortalBodyIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        MingZiSession session = SESSIONS.get(id);
        if (session == null) return;
        if (CausalLawEngine.isUnderCausalExecution(id)) return;
        if (sp.getY() < sp.level().getMinBuildHeight() - 48) return;

        event.setCanceled(true);
        sp.serverLevel().sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                sp.getX(), sp.getY() + 1.1, sp.getZ(), 5, 0.35, 0.45, 0.35, 0.02);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMortalBodyFatalGuard(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        if (!SESSIONS.containsKey(id) || CausalLawEngine.isUnderCausalExecution(id)) return;
        if (sp.getY() < sp.level().getMinBuildHeight() - 48) return;

        event.setCanceled(true);
        sp.setHealth(sp.getMaxHealth());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();

        Iterator<Map.Entry<UUID, MingZiSession>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, MingZiSession> entry = it.next();
            ServerPlayer sp = server.getPlayerList().getPlayer(entry.getKey());
            MingZiSession s = entry.getValue();
            if (sp == null || !sp.isAlive() || sp.isSpectator()) {
                it.remove();
                continue;
            }
            s.ageTicks++;
            s.remainingTicks--;
            if (sp.position().distanceToSqr(s.treeOrigin) > 0.04 || Math.abs(Mth.wrapDegrees(sp.getYRot() - s.treeYaw)) > 4.0F) {
                s.treeOrigin = sp.position();
                s.treeYaw = sp.getYRot();
                s.syncDirty = true;
            }

            if (s.remainingTicks <= 0) {
                it.remove();
                broadcastInactive(sp);
                sp.displayClientMessage(Component.translatable("message.wanyeyouri.mingzi_exit")
                        .withStyle(ChatFormatting.GRAY), true);
                continue;
            }

            if (s.ageTicks % 12 == 0 && !s.branchRelics.isEmpty()) {
                ServerLevel level = sp.serverLevel();
                List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class,
                        sp.getBoundingBox().inflate(22.0, 14.0, 22.0),
                        e -> FalseWorldEngine.isValidCombatTarget(sp, e) && e instanceof Enemy);
                if (!enemies.isEmpty()) {
                    int maxStrikes = Math.min(3, enemies.size());
                    for (int k = 0; k < maxStrikes; k++) {
                        LivingEntity victim = enemies.get(k);
                        int relicIdx = (s.ageTicks / 12 + k) % s.branchRelics.size();
                        Vec3 from = worldBranchSocketPos(s, relicIdx);
                        Vec3 to = victim.getBoundingBox().getCenter();
                        if (NirvanaCausalEngine.tryDealCausalStrike(level, sp, victim, 65.0F + s.branchRelics.size() * 8.0F)) {
                            WanYeNetworking.broadcastNear(level, to.x, to.y, to.z, 64.0,
                                    new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_MINGZI_RELIC_BURST, sp.getId(),
                                            from.x, from.y, from.z, to.x, to.y, to.z, relicIdx, 1.0F));
                        }
                    }
                }
            }

            if (s.syncDirty || s.ageTicks % 10 == 0) {
                s.syncDirty = false;
                broadcastSync(sp, s);
            }
        }

        Iterator<Map.Entry<UUID, Boolean>> detIt = DETERRENCE_ACTIVE.entrySet().iterator();
        while (detIt.hasNext()) {
            Map.Entry<UUID, Boolean> det = detIt.next();
            ServerPlayer sp = server.getPlayerList().getPlayer(det.getKey());
            if (sp == null || !sp.isAlive() || !hasMingZiEligibility(sp)) {
                detIt.remove();
                if (sp != null && !SESSIONS.containsKey(sp.getUUID())) {
                    broadcastInactive(sp);
                }
                continue;
            }
            if (server.getTickCount() % 20 == 0) {
                for (LivingEntity e : sp.serverLevel().getEntitiesOfClass(LivingEntity.class,
                        sp.getBoundingBox().inflate(18.0),
                        ent -> FalseWorldEngine.isValidCombatTarget(sp, ent) && (ent instanceof Enemy || ent.isInvisible()))) {
                    e.setInvisible(false);
                    e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 45, 0, false, false));
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 45, 2, false, false));
                }
            }
        }

        synchronized (DOORNAIL_ZONES) {
            Iterator<DoorNailSuppressionZone> zit = DOORNAIL_ZONES.iterator();
            while (zit.hasNext()) {
                DoorNailSuppressionZone z = zit.next();
                z.remainingTicks--;
                if (z.remainingTicks <= 0) {
                    zit.remove();
                    continue;
                }
                if (z.remainingTicks % 10 == 0) {
                    ServerPlayer caster = server.getPlayerList().getPlayer(z.casterId);
                    AABB box = new AABB(z.center, z.center).inflate(DOORNAIL_IMPACT_RADIUS * 0.85, 10.0, DOORNAIL_IMPACT_RADIUS * 0.85);
                    for (LivingEntity pinned : z.level.getEntitiesOfClass(LivingEntity.class, box,
                            e -> e.isAlive() && !(e instanceof ArmorStand) && !e.getUUID().equals(z.casterId))) {
                        if (caster != null && !FalseWorldEngine.isValidCombatTarget(caster, pinned)) continue;
                        pinned.setDeltaMovement(pinned.getDeltaMovement().multiply(0.08, 0.2, 0.08));
                        pinned.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 25, 5, false, false));
                        stripTotemsIfMob(pinned);
                        if (pinned instanceof Enemy && caster != null) {
                            NirvanaCausalEngine.tryDealCausalStrike(z.level, caster, pinned, 120.0F);
                        }
                    }
                }
            }
        }
    }

    public static Vec3 worldBranchSocketPos(MingZiSession session, int index) {
        float[] local = BRANCH_SOCKETS[Math.floorMod(index, BRANCH_SOCKETS.length)];
        float lx = local[0];
        float lz = -1.35F - local[2];
        float yawRad = -session.treeYaw * Mth.DEG_TO_RAD;
        float cos = Mth.cos(yawRad);
        float sin = Mth.sin(yawRad);
        double wx = lx * cos + lz * sin;
        double wz = -lx * sin + lz * cos;
        return session.treeOrigin.add(wx, local[1] + 0.35, wz);
    }

    private static void broadcastSync(ServerPlayer sp, MingZiSession s) {
        ChangShiMingZiSyncPayload payload = new ChangShiMingZiSyncPayload(
                sp.getId(), true, s.sessionId, s.remainingTicks, s.maxTicks,
                isDeterrenceActive(sp.getUUID()),
                s.treeOrigin.x, s.treeOrigin.y, s.treeOrigin.z, s.treeYaw,
                List.copyOf(s.branchRelics),
                s.lastProjectedVessel,
                s.lastProjectedEraYear);
        WanYeNetworking.broadcastPayload(sp, payload);
    }

    private static void broadcastDeterrenceOnly(ServerPlayer sp, boolean det) {
        ChangShiMingZiSyncPayload payload = new ChangShiMingZiSyncPayload(
                sp.getId(), false, 0, 0, DEFAULT_TREE_DURATION_TICKS,
                det, sp.getX(), sp.getY(), sp.getZ(), sp.getYRot(),
                List.of(), ItemStack.EMPTY, 530);
        WanYeNetworking.broadcastPayload(sp, payload);
    }

    private static void broadcastInactive(ServerPlayer sp) {
        ChangShiMingZiSyncPayload payload = new ChangShiMingZiSyncPayload(
                sp.getId(), false, 0, 0, DEFAULT_TREE_DURATION_TICKS,
                isDeterrenceActive(sp.getUUID()),
                sp.getX(), sp.getY(), sp.getZ(), sp.getYRot(),
                List.of(), ItemStack.EMPTY, 530);
        WanYeNetworking.broadcastPayload(sp, payload);
    }
}
