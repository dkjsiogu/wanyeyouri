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
import com.wanyeyouri.registry.WanYeParticles;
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
import net.minecraft.resources.ResourceLocation;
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
 * 常世万法仙君 · 姜明子核心神通与时间线引擎：
 *
 * <ol>
 *   <li><b>本命神通 · 常世明子（青焰水墨神树 & 元神剥离）</b>：
 *       展开燃烧青绿灵焰的漆黑墨金神树、树根绯红日轮与树冠黑蚀金环，元神剥离肉身依附于白青金瞳灵体；
 *       期间肉身所受一切常规/致命攻击（哪怕被重击级重击）均被元神剥离无伤免疫，且可硬抗多次因果律雷罚！</li>
 *   <li><b>燃枝借法 · 跨六千年时间线法宝投射（化乞丐破碗为绝世法宝）</b>：
 *       将自身法宝挂在燃烧的青焰枝桠上（最多同时演化 12 件流光法宝环绕青焰树冠自动追猎敌群），
 *       同时顺着生前 3000 年至身后 3000 年（公元前 2470 年 — 公元 3530 年）的时间长河，把神通威能投射到任意凡俗器物
 *       （背包/副手里的木碗、木棍、腐肉、锄头，地上掉落的破木碗，或村民/友军手中的凡物）之上，
 *       令一只乞丐破木碗瞬间蜕变为<b>「常世投射法宝」</b>（左键挥击 280 点因果真伤 + 金青飞剑齐射，右键唤落青焰法阵镇杀强敌）！</li>
 *   <li><b>三真明子剑（常世明子剑） · 本代悬剑柄 & 跨三千年 68 格「门钉」天降巨刃</b>：
 *       短按展开背后巨型三真法符印与半截三真明子剑威慑强光（破隐、压制并持续震慑敌群）；
 *       蓄力松手则跨越三千年时间轴，无视距离直接在锁定目标（或准心远方至 160 格）头顶撕开遮天青云漩涡，
 *       贯落 <b>68 格通天「万业尸仙的门钉」巨剑</b>，穿透一切护甲/无敌/图腾并留下镇压领域；
 *       同时按周围见证智慧生灵数量降下正面硬抗的因果律天罚雷霆！</li>
 * </ol>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class ChangShiMingZiEngine {
    public static final int DEFAULT_TREE_DURATION_TICKS = 1200; // 60 秒常驻神通霸主阵地
    public static final int MAX_BRANCH_RELICS = 12;
    public static final double DOORNAIL_MAX_RANGE = 160.0;
    public static final double DOORNAIL_IMPACT_RADIUS = 13.5;
    public static final int DOORNAIL_PIN_TICKS = 200; // 10 秒门钉镇压封锁领域

    public static final String NBT_PROJECTED_TAG = "wanyeyouri_mingzi_projected";
    public static final String NBT_SOURCE_TREASURE = "source_treasure";
    public static final String NBT_ERA_YEAR = "era_year";
    public static final String NBT_POWER_BONUS = "power_bonus";
    public static final String NBT_CASTER_NAME = "caster_name";

    /** 燃烧青焰树冠上的 12 处枝桠法宝挂点（局部坐标，与客户端 3D 分形黑墨青焰神树枝头 1:1 严丝合缝对齐！）。 */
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

    /** 预设历史时间线纪年锚点（公元前 1046 封神因果战 -> 公元 390 姜家庄 -> 公元 530 仙君全盛 -> 公元 2025 现代 -> 公元 3530 身后三千年）。 */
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

    /** 落地镇压万业尸仙的「门钉」封锁领域：禁绝瞬移、再生、复活并持续降下锁魂压制。 */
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

    /** 统一处理客户端发来的常世明子与三真明子剑动作包。 */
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

    // =========================================================================
    // 1. 展开 / 收拢「本命神通 · 常世明子」青焰神树与元神剥离
    // =========================================================================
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

        // 与假世真界、三界同观安全解耦互斥
        FalseWorldEngine.abortIfActive(sp);
        TriRealmEngine.forceDeactivate(sp);
        if (TemporalEchoEngine.isPastModeEnabled(sp.getUUID())) {
            TemporalEchoEngine.setPastMode(sp, false);
        }
        NirvanaDomainHandler.deactivateDomain(sp);

        int sid = nextSessionId++;
        if (nextSessionId <= 0) nextSessionId = 1;
        MingZiSession session = new MingZiSession(sid, sp, durationTicks);

        // 初始自动采集玩家身上最具代表性的法宝挂上燃烧青焰枝桠（至少预挂主/副手武器与镇派信物）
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
        // 若背包里法宝不足，补齐三真仙君法宝虚影（三真明子剑、破迷万法剑、金印、古卷、灵珠、琉璃鼎意象）使青焰枝头熠熠生辉！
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

    // =========================================================================
    // 2. 「燃枝借法 · 跨六千年时间线法宝投射」（把法宝挂上燃烧枝桠 -> 让乞丐破碗化作超级法宝！）
    // =========================================================================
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

        // 1) 选取要放到燃烧青焰枝桠上的「本源法宝」（优先主手神兵 -> 副手神兵 -> 枝头首席法宝 -> 三真明子剑）
        ItemStack sourceTreasure = selectSourceTreasureForBranch(sp, session);
        addBranchRelicIfUnique(session, sourceTreasure);
        // 每次投射额外在树冠演化 2 件明子法宝，最高铺满原漫第 261 话「常世明子化十二件法宝」！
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

        // 2) 顺着前后 6000 年时间线寻找可承载神通投射的「凡俗器物（如乞丐的破木碗！）」：
        //    优先级 A：副手凡物（如副手拿着木碗/木棍/木锄）
        //    优先级 B：物品栏里的破木碗 (minecraft:bowl) 或任意凡物（木碗、木器、陶片、纸、面包等）
        //    优先级 C：周围 20 格内地上掉落的破碗 / 凡物 ItemEntity
        //    优先级 D：周围 24 格内村民 / 生物（直接将时间线投射的「仙君赐法 · 乞丐破碗」赐入尘世并武装友军！）
        //    优先级 E：若玩家全身仅持神兵无凡物，则直接从公元 397 年时间线凝出一只受仙君枝头法宝投射的「常世投射 · 破木碗」置入背包/副手！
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

        // 同时检索周围时间线上的落魄凡人（村民 / 铁傀儡 / 副手空缺），若有村民则令其亦获仙君跨时空护道金钟庇护！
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

        // 硬顶一次温和因果波动（元神剥离下毫发无损，天穹劈落一道澄澈因果雷光烘托跨数千年投射排面！）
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
                return i; // 优先点化乞丐破木碗！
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

    /** 将常世明子燃烧枝桠上的法宝本源跨越时间线烙印进凡俗器物（如破木碗），化腐朽为仙器！ */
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

    // =========================================================================
    // 3. 受赐「乞丐破碗 / 投射法宝」实战威能：左键 280 因果真伤 & 右键青焰万法天降！
    // =========================================================================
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
            // 连带周围 6.5 格敌对生物一并遭受青焰术魂震击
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

        // 乞丐破碗右键爆发：化出青焰三真阵，对前方 26 格内敌对目标倾泻 12 道仙君投射兵刃轰击，并为持碗者赋予仙君金钟护盾！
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

    // =========================================================================
    // 4. 三真明子剑（常世明子剑） · 背后半显威慑态 & 跨三千年 68 格「门钉」天降巨刃
    // =========================================================================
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

    /**
     * 执行「三真明子剑 · 跨三千年天降门钉」终极裁决：
     * <ul>
     *   <li>施法者当世头顶悬停巍峨水墨宝塔剑柄与三真法符大阵；</li>
     *   <li>跨越时间长河在目标坐标天穹展开半径 22 格的墨边青云漩涡，贯落 <b>68 格通天「万业尸仙的门钉」巨刃</b>；</li>
     *   <li>穿透一切护甲、盾牌、无敌帧、不死图腾与高抗性，一击封镇范围内敌酋并留下 10 秒门钉因果镇压领域；</li>
     *   <li>严格还原原漫「无骗罚硬顶因果律雷罚」法则：按周围见证智慧生灵数量劈落苍白青蓝因果雷罚——
     *       开启「常世明子」元神剥离时零伤硬顶，未开神通时扣血但绝不自损倒地（保底留 2 点生命体现仙君顶尖人类法身！）。</li>
     * </ul>
     */
    public static Vec3 executeDoorNailStrike(ServerPlayer sp, int lockedTargetId, Vec3 eye, Vec3 look) {
        ServerLevel level = sp.serverLevel();
        DETERRENCE_ACTIVE.put(sp.getUUID(), true);

        // 1) 确定跨时空落剑坐标（优先锁定目标 -> 射线检测生物 -> 方块落点 -> 前方 32 格地面）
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

        // 2) 计算见证此次跨时空干预的智慧生灵数 -> 因果律雷罚道数（1 ~ 6 道）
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

        // 未开常世明子时肉身硬吃天雷；开启常世明子后雷罚随巨刃跨时空劈向落剑天穹！
        if (!astralProtected) {
            WanYeNetworking.broadcastNear(level, sp.getX(), sp.getY(), sp.getZ(), 192.0,
                    new NirvanaEffectPayload(NirvanaEffectPayload.TYPE_CAUSAL_LIGHTNING, sp.getId(),
                            sp.getX(), sp.getY(), sp.getZ(),
                            sp.getX(), sp.getY(), sp.getZ(),
                            1.0F, 24.0F));
        }

        // 3) 门钉巨刃天降因果裁决：穿透一切防御与图腾，一剑钉死！
        AABB killBox = new AABB(impactPos, impactPos).inflate(DOORNAIL_IMPACT_RADIUS, 28.0, DOORNAIL_IMPACT_RADIUS);
        int slainOrPinned = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, killBox,
                e -> FalseWorldEngine.isValidCombatTarget(sp, e))) {
            // 剥夺副手/主手不死图腾复原能力（克制多命转生与免死！）
            stripTotemsIfMob(target);
            target.setDeltaMovement(0.0, -2.5, 0.0);
            if (NirvanaCausalEngine.tryDealCausalStrike(level, sp, target, 9999.0F)) {
                slainOrPinned++;
            }
        }

        // 若持有万业有日且开启了地形破坏，或默认在落剑心刻下浅层门钉镇压裂坑（可由 V 键地形开关控制，绝不乱毁建筑）
        ItemStack nirvana = findNirvanaStack(sp);
        if (!nirvana.isEmpty() && com.wanyeyouri.item.NirvanaBladeItem.isTerrainDamageEnabled(nirvana)) {
            carveDoorNailPinSocket(level, BlockPos.containing(impactPos));
        }

        // 注册 10 秒门钉因果镇压领域
        synchronized (DOORNAIL_ZONES) {
            if (DOORNAIL_ZONES.size() >= 16) {
                DOORNAIL_ZONES.removeFirst();
            }
            DOORNAIL_ZONES.add(new DoorNailSuppressionZone(level, sp.getUUID(), impactPos, DOORNAIL_PIN_TICKS));
        }

        // 4) 广播全视距 68 格通天「三真明子剑 · 门钉巨刃」天降史诗特效与震天巨响！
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
                lightningBolts, 130.0F); // 滞留 6.5 秒如远古万业古墓门钉般矗立大地！
        WanYeNetworking.broadcastNear(level, sp.getX(), sp.getY(), sp.getZ(), 256.0, descentPayload);
        if (impactPos.distanceToSqr(sp.position()) > 100.0 * 100.0) {
            WanYeNetworking.broadcastNear(level, impactPos.x, impactPos.y, impactPos.z, 256.0, descentPayload);
        }
        WanYeNetworking.sendToPlayer(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_MINGZI_TITLE_BANNER, sp.getId(),
                sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 1.0F, 26.0F));

        sp.displayClientMessage(Component.translatable(
                astralProtected ? "message.wanyeyouri.mingzi_doornail_astral" : "message.wanyeyouri.mingzi_doornail_mortal",
                lightningBolts, slainOrPinned).withStyle(ChatFormatting.AQUA), true);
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

    // =========================================================================
    // 5. 元神依附与肉身因果剥离（岁远重击亦毫发无损，硬抗天罚锁血霸主！）
    // =========================================================================
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMortalBodyIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        UUID id = sp.getUUID();
        MingZiSession session = SESSIONS.get(id);
        if (session == null) return;
        // 绝对尊重模组 8 分 20 秒终极抹除剧本与深层虚空边界
        if (CausalLawEngine.isUnderCausalExecution(id)) return;
        if (sp.getY() < sp.level().getMinBuildHeight() - 48) return;

        // 元神已剥离肉身依附于树冠黑蚀金环中的「常世明子」——肉身法身所受一切伤害不反馈给元神！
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

    // =========================================================================
    // 6. 服务端每 Tick 驱动：神树锚点跟随、十二法宝自动索敌轰杀、威慑压制与门钉领域
    // =========================================================================
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();

        // A) 驱动所有开启「常世明子」的仙君会话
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
            // 青焰神树稳稳扎根于施法者脚下（玩家移动超过 1.2 格时平滑随行，犹如步步生青焰黑墨莲树）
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

            // 每 12 tick：燃烧枝桠上的 12 件流光法宝自动巡弋 22 格内敌对法尸/怪物，降下流光镇伏！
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

        // B) 驱动背后半显「三真明子剑」忘川威慑光环（破隐 + 迟缓震慑）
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

        // C) 驱动天降「万业尸仙的门钉」镇压封锁领域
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
                        // 禁止瞬移逃逸与回血复原，死死钉在门钉镇压点！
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
