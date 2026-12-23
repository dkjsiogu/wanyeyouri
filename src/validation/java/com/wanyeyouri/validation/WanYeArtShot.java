package com.wanyeyouri.validation;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.causal.CausalJournal;
import com.wanyeyouri.causal.CausalLawEngine;
import com.wanyeyouri.client.ApocalypseOverlayRenderer;
import com.wanyeyouri.client.BladeFirstPersonAnimator;
import com.wanyeyouri.client.BladeItemRenderer;
import com.wanyeyouri.client.BladeScaleController;
import com.wanyeyouri.client.CausalOverlayRenderer;
import com.wanyeyouri.client.FalseWorldOverlayRenderer;
import com.wanyeyouri.client.NirvanaCameraShake;
import com.wanyeyouri.client.NirvanaTargeter;
import com.wanyeyouri.client.NirvanaWorldEffects;
import com.wanyeyouri.client.PlayerBladeAnimator;
import com.wanyeyouri.client.PrefetchBodyRenderer;
import com.wanyeyouri.client.TemporalEchoRenderer;
import com.wanyeyouri.client.TriRealmViewportRenderer;
import com.wanyeyouri.client.WanYeGeckoAnimations;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.falseworld.FalseWorldSavedData;
import com.wanyeyouri.item.AnnihilationScarScheduler;
import com.wanyeyouri.item.InfiniteAnnihilationSavedData;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.item.NirvanaDomainHandler;
import com.wanyeyouri.item.NirvanaTerrainSculptor;
import com.wanyeyouri.item.PoMiBladeItem;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.TriRealmSyncPayload;
import com.wanyeyouri.registry.WanYeAttachments;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.temporal.TemporalEchoEngine;
import com.wanyeyouri.trirealm.TriRealmEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全新专业无头实机多角度审图驱动（WanYeArtShot）。
 *
 * <p>构建无遮挡高空暗灰摄影棚，拍摄 15 张 1600×900 高清实机视角（正/侧/背/3-4/冠部日轮微距/
 * 刃身黑枝微距/握把根须微距/俯视/第一人称/挥砍/第三人称/展示框/掉落物/物品栏图标/深夜发光），
 * 并检查所有核心资源存在、无渲染错误、全部截图落盘非空。</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class WanYeArtShot {
    private static final String SCENARIO = "wanYeArtShot";
    private static final boolean ENABLED = Boolean.getBoolean("wanyeyouri.artShot")
            || Boolean.getBoolean("wanyeyouri.wanYeArtShot")
            || SCENARIO.equalsIgnoreCase(System.getProperty("wanyeyouri.scenario", ""));
    private static final String WORLD = System.getProperty(
            "wanyeyouri.artWorld", "wanyey-art-" + Long.toHexString(System.currentTimeMillis()));
    private static final long SEED = Long.getLong("wanyeyouri.artSeed", 20240924L);

    /** 兼容旧辅助类的命令位姿记录。 */
    static final Map<String, float[]> COMMANDED_POSES = new LinkedHashMap<>();

    private static final double CX = 0.5, CY = 100.0, CZ = 0.5;
    private static final int DEFAULT_FOV = 70;

    private enum Stage { BOOT, WORLD, SETUP, SETTLE, SHOTS, HAND_AND_UI, NIGHT, SKILLS, V4_SHOWCASE, FALSE_WORLD, INFINITE_APOCALYPSE, CHANG_SHI_MING_ZI, VERIFY, DONE }

    private record Shot(String name, double x, double y, double z, float yaw, float pitch,
                        boolean hold, int fov, boolean hideGui) {
    }

    private static Stage stage = Stage.BOOT;
    private static int stageTicks;
    private static int timeoutTicks;
    private static int shotIndex;
    private static boolean standVerified;
    private static boolean frameVerified;
    private static boolean leftClickVerified;
    private static boolean terrainToggleVerified;
    private static boolean superVoidVerified;
    private static boolean causalStrike1Verified;
    private static boolean causalRewindPhaseObserved;
    private static boolean causalRewindVerified;
    private static boolean causalErasedVerified;
    private static boolean noBladeGateVerified;
    private static boolean pastCreeperUndoVerified;
    private static boolean pastSurgicalNoCollateralVerified;
    private static boolean pastResurrectVictimVerified;
    private static boolean triRealmSyncVerified;
    private static boolean triRealmLeapVerified;
    private static boolean pomiStudioVerified;
    private static boolean fwIsolationAndExtractVerified;
    private static boolean fwCheatDeathVerified;
    private static boolean fwMutexVerified;
    private static boolean apocalypse5SkillsPowerVerified;
    private static boolean infiniteScarHorizonVerified;
    private static boolean titanBladeScaleVerified;
    private static boolean futurePrefetchVerified;
    private static boolean geckoAndPreloadVerified;
    private static boolean mingZiAstralDetachmentVerified;
    private static boolean mingZiBeggarBowlProjectionVerified;
    private static boolean mingZiDoorNailColossalVerified;
    private static java.util.UUID mingZiBowlGolemUuid;
    private static java.util.UUID mingZiDoorNailTargetUuid;
    private static boolean fwWorldPrefetchOk;
    private static boolean fwSelfPrefetchOk;
    private static boolean titanStageCycleOk;
    private static int titanShotReadyTick;
    private static java.util.UUID apocWitherUuid;
    private static java.util.UUID apocArrowUuid;
    private static boolean apocSlashObsidianOk;
    private static boolean apocBehindIntactOk;
    private static volatile int apocChargeStartServerTick = -1;
    private static volatile long apocNewScarSeq = 0L;
    private static volatile boolean apocSuperFired;
    private static volatile boolean apocRemoteReady;
    private static boolean apocRemoteVerifiedDone;
    private static int apocRemoteStageTick;
    private static int apocVerifyStageTick;
    private static java.util.UUID fwGolem1Uuid;
    private static java.util.UUID fwGolem2Uuid;
    private static int creeperCraterBefore;
    private static boolean victimPigKilledByBlast;
    private static java.util.UUID bystanderPigUuid;
    private static java.util.UUID doomedPigUuid;
    private static java.util.UUID testCreeperUuid;
    private static final java.util.concurrent.atomic.AtomicInteger SERVER_PENDING = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile boolean shot25Grabbed;
    private static final List<Shot> SHOTS = new ArrayList<>();

    private WanYeArtShot() {
    }

    private static void markServerFence(Minecraft mc) {
        var srv = mc.getSingleplayerServer();
        if (srv != null) {
            SERVER_PENDING.incrementAndGet();
            srv.execute(SERVER_PENDING::decrementAndGet);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            tick(mc);
        } catch (Throwable t) {
            ArtShotSupport.LOG.error("[{}] 驱动异常", SCENARIO, t);
            ArtShotSupport.fail(mc, SCENARIO, "驱动异常: " + t);
            finish(mc);
        }
    }

    private static void tick(Minecraft mc) {
        if (stage == Stage.DONE) {
            return;
        }
        timeoutTicks++;
        if (timeoutTicks > 7200) {
            ArtShotSupport.fail(mc, SCENARIO, "总时长超时");
            finish(mc);
            return;
        }
        if (SERVER_PENDING.get() > 0) {
            return;
        }
        stageTicks++;

        switch (stage) {
            case BOOT -> {
                if (mc.level != null && mc.player != null) {
                    var srv = mc.getSingleplayerServer();
                    String lvlName = srv != null ? srv.getWorldData().getLevelName() : "";
                    if (!lvlName.startsWith("wanyey-art")) {
                        ArtShotSupport.fail(mc, SCENARIO, "拒绝在非测试专用存档上运行破坏性验收: " + lvlName);
                        finish(mc);
                        return;
                    }
                    next(Stage.WORLD);
                } else if (stageTicks % 20 == 0) {
                    if (mc.screen instanceof TitleScreen || mc.screen == null) {
                        if (mc.getLevelSource().levelExists(WORLD)) {
                            mc.createWorldOpenFlows().openWorld(WORLD, () -> {});
                        } else {
                            ArtShotSupport.createFreshWorld(mc, WORLD, SEED);
                        }
                    } else {
                        ArtShotSupport.confirmProceedButton(mc);
                    }
                }
            }
            case WORLD -> {
                if (mc.level != null && mc.player != null && mc.getSingleplayerServer() != null) {
                    mc.options.bobView().set(false);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    NirvanaCameraShake.setSuppressed(true);
                    next(Stage.SETUP);
                }
            }
            case SETUP -> {
                if (stageTicks == 1) {
                    buildStudio(mc);
                    markServerFence(mc);
                }
                if (stageTicks > 45) {
                    next(Stage.SETTLE);
                }
            }
            case SETTLE -> {
                boolean wallReady = mc.level != null
                        && mc.level.getBlockState(new BlockPos(0, 105, -9)).is(Blocks.GRAY_CONCRETE)
                        && mc.level.getBlockState(new BlockPos(0, 99, 0)).is(Blocks.POLISHED_DEEPSLATE);
                if (stageTicks >= 55 && (wallReady || stageTicks >= 120)) {
                    verifyResources(mc);
                    prepareShots();
                    next(Stage.SHOTS);
                }
            }
            case SHOTS -> {
                if (shotIndex < SHOTS.size()) {
                    Shot s = SHOTS.get(shotIndex);
                    if (stageTicks == 1) {
                        mc.options.hideGui = s.hideGui();
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                        setFov(mc, s.fov());
                        if (s.hold()) {
                            equipBlade(mc);
                        } else {
                            clearHands(mc);
                        }
                        ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f",
                                s.x(), s.y(), s.z(), s.yaw(), s.pitch()));
                        markServerFence(mc);
                    } else if (stageTicks == 10) {
                        ArtShotSupport.grab(mc, s.name());
                    } else if (stageTicks >= 16 && ArtShotSupport.pendingShots() == 0) {
                        shotIndex++;
                        stageTicks = 0;
                    }
                } else if (ArtShotSupport.pendingShots() == 0) {
                    next(Stage.HAND_AND_UI);
                }
            }
            case HAND_AND_UI -> {
                if (stageTicks == 1) {
                    NirvanaWorldEffects.clearAll();
                    mc.options.hideGui = false;
                    setFov(mc, 72);
                    equipBlade(mc);
                    BladeFirstPersonAnimator.setComboForShot(2);
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f 35.0 6.0", CX + 6.0, CY, CZ + 6.0));
                } else if (stageTicks == 18) {
                    // 等 equipProcess 彻底归零后拍真正的静持重刃第一人称构图！
                    ArtShotSupport.grab(mc, "shot-09-first-person");
                } else if (stageTicks == 24) {
                    // 触发 0 段：右上→左下满屏斜劈 + 同步狂草水墨斩痕
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    var eye = mc.player.getEyePosition().add(0, -0.18, 0);
                    var look = mc.player.getLookAngle().normalize();
                    NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_SLASH, mc.player.getId(),
                            eye.x, eye.y, eye.z, look.x, look.y, look.z, -26.0F, 1.0F));
                } else if (stageTicks == 27) {
                    // 精准抓拍 0 段斜劈横贯屏幕中心高潮帧（customSwingP ≈ 0.33）
                    ArtShotSupport.grab(mc, "shot-10-first-person-swing");
                } else if (stageTicks == 38) {
                    // 触发 1 段：左下→右上逆撩斩 + 同步反向水墨斩痕
                    NirvanaWorldEffects.clearAll();
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    var eye = mc.player.getEyePosition().add(0, -0.18, 0);
                    var look = mc.player.getLookAngle().normalize();
                    NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_SLASH, mc.player.getId(),
                            eye.x, eye.y, eye.z, look.x, look.y, look.z, 24.0F, 1.0F));
                } else if (stageTicks == 41) {
                    ArtShotSupport.grab(mc, "shot-10b-first-person-combo2");
                } else if (stageTicks == 52) {
                    // 展示右键蓄力沉腕前指身法
                    NirvanaWorldEffects.clearAll();
                    mc.player.startUsingItem(InteractionHand.MAIN_HAND);
                } else if (stageTicks == 72) {
                    ArtShotSupport.grab(mc, "shot-10c-first-person-charge");
                } else if (stageTicks == 78) {
                    // 仅展示蓄力持刃手势，直接重置避免在摄影棚地板轰出真实焦沟
                    mc.player.stopUsingItem();
                    ArtShotSupport.serverCommand(mc, "fill -18 99 -18 18 99 18 minecraft:polished_deepslate");
                    ArtShotSupport.serverCommand(mc, "fill -18 100 6 18 102 18 minecraft:air");
                    // 第三人称斜后方，直视人物与巨刃全身比例
                    setFov(mc, 70);
                    mc.options.hideGui = true;
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f 165.0 4.0", CX + 4.0, CY, CZ + 3.0));
                } else if (stageTicks == 88) {
                    ArtShotSupport.grab(mc, "shot-11-third-person-back");
                } else if (stageTicks == 96) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f 180.0 0.0", CX + 4.0, CY, CZ + 3.0));
                } else if (stageTicks == 104) {
                    ArtShotSupport.grab(mc, "shot-12-third-person-front");
                } else if (stageTicks == 108) {
                    // 第三人称展示玩家真人左键重劈全身骨骼动作（扭腰挥臂横扫巨刃！）
                    float now = mc.level.getGameTime();
                    PlayerBladeAnimator.triggerAction(mc.player.getId(), PlayerBladeAnimator.ACT_SLASH_0, now, 12.0F);
                } else if (stageTicks == 113) {
                    ArtShotSupport.grab(mc, "shot-12b-body-slash");
                } else if (stageTicks == 118) {
                    // 第三人称展示玩家真人右键突刺/前指蓄力动作
                    float now = mc.level.getGameTime();
                    PlayerBladeAnimator.triggerAction(mc.player.getId(), PlayerBladeAnimator.ACT_MIRAGE_THRUST, now, 12.0F);
                } else if (stageTicks == 121) {
                    ArtShotSupport.grab(mc, "shot-12c-body-thrust");
                } else if (stageTicks == 126) {
                    // 物品栏与快捷栏图标
                    PlayerBladeAnimator.clearAll();
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.hideGui = false;
                    setFov(mc, 70);
                    ArtShotSupport.serverCommand(mc, "item replace entity @a hotbar.0 with wanyeyouri:wan_ye_you_ri");
                    mc.setScreen(new InventoryScreen(mc.player));
                } else if (stageTicks == 136) {
                    ArtShotSupport.grab(mc, "shot-13-inventory-icon");
                } else if (stageTicks >= 144 && ArtShotSupport.pendingShots() == 0) {
                    mc.setScreen(null);
                    next(Stage.NIGHT);
                }
            }
            case NIGHT -> {
                if (stageTicks == 1) {
                    mc.options.hideGui = true;
                    clearHands(mc);
                    setFov(mc, 60);
                    ArtShotSupport.serverCommand(mc, "time set midnight");
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f 180.0 -14.0", CX, CY, CZ + 6.5));
                    markServerFence(mc);
                } else if (stageTicks == 14) {
                    ArtShotSupport.grab(mc, "shot-14-night-front");
                } else if (stageTicks == 22) {
                    setFov(mc, 42);
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f 180.0 -26.0", CX, CY, CZ + 5.0));
                } else if (stageTicks == 32) {
                    ArtShotSupport.grab(mc, "shot-15-night-crown");
                } else if (stageTicks >= 40 && ArtShotSupport.pendingShots() == 0) {
                    next(Stage.SKILLS);
                }
            }
            case SKILLS -> {
                // 展示三大漫画演出：背后巨大【大日】领域 + 贯穿长空「涅槃日炎柱」（侧视斜拍全长！）+ 立体 3D 月牙炽焰斩痕！
                if (stageTicks == 1) {
                    NirvanaWorldEffects.clearAll();
                    mc.options.hideGui = true;
                    setFov(mc, 75);
                    equipBlade(mc);
                    ArtShotSupport.serverCommand(mc, "time set 13000");
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f 180.0 -6.0", CX + 6.0, CY, CZ + 4.0));
                } else if (stageTicks == 12) {
                    NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_GREAT_SUN, mc.player.getId(),
                            mc.player.getX(), mc.player.getY(), mc.player.getZ(), 0, 0, 0,
                            180.0F, 1.0F));
                } else if (stageTicks == 24) {
                    ArtShotSupport.grab(mc, "shot-16-great-sun-domain");
                } else if (stageTicks == 32) {
                    // 相机退后到侧前方，略压俯仰角避开云层，直拍长达 22 格贯穿长空「涅槃日炎柱」完整侧景！
                    NirvanaWorldEffects.clearAll();
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    clearHands(mc);
                    setFov(mc, 72);
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f -148.0 -8.0", CX + 4.8, CY, CZ + 11.8));
                    markServerFence(mc);
                } else if (stageTicks == 42) {
                    // 从展示台盔甲架手部向低空斜上方轰出跨区块「涅槃日炎柱」（避开云层切穿枪尖）
                    NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_SOLAR_BEAM, mc.player.getId(),
                            CX + 0.2, CY + 2.2, CZ + 0.2,
                            CX + 26.5, CY + 12.2, CZ - 14.5, 1.0F, 30.0F));
                } else if (stageTicks == 47) {
                    ArtShotSupport.grab(mc, "shot-17-solar-beam");
                } else if (stageTicks == 56) {
                    // 第三人称斜 3/4 视角展示立体 3D 月牙炽焰斩痕与前推墨焰锋面
                    NirvanaWorldEffects.clearAll();
                    equipBlade(mc);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f 132.0 -4.0", CX + 6.5, CY + 0.8, CZ + 5.0));
                    markServerFence(mc);
                } else if (stageTicks == 64) {
                    var eye = mc.player.getEyePosition().add(0, -0.15, 0);
                    var look = mc.player.getLookAngle().normalize();
                    NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_SLASH, mc.player.getId(),
                            eye.x, eye.y, eye.z, look.x, look.y, look.z, -24.0F, 1.28F));
                } else if (stageTicks == 67) {
                    ArtShotSupport.grab(mc, "shot-18-slash-arc");
                } else if (stageTicks == 74) {
                    // 4. 展示「万业蜃楼」64格实时索敌锁定效果（召唤铁傀儡 + 侧前方墨枝裂隙探出炽橙剑尖！）
                    NirvanaWorldEffects.clearAll();
                    NirvanaTargeter.forcePreviewLock(null, 0.0F);
                    ArtShotSupport.serverCommand(mc, "time set noon");
                    ArtShotSupport.serverCommand(mc, "summon minecraft:iron_golem 10.5 100.0 -2.5 {NoAI:1b,Rotation:[45f,0f]}");
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    equipBlade(mc);
                    setFov(mc, 72);
                    ArtShotSupport.serverCommand(mc, "tp @a 3.0 100.0 5.5 -135.0 -6.0");
                } else if (stageTicks == 84) {
                    for (Entity e : mc.level.entitiesForRendering()) {
                        if (e instanceof IronGolem g) {
                            NirvanaTargeter.forcePreviewLock(g, 1.0F);
                            break;
                        }
                    }
                } else if (stageTicks == 88) {
                    ArtShotSupport.grab(mc, "shot-19-mirage-lock");
                } else if (stageTicks == 94) {
                    // 5. 展示「万业蜃楼 · 极速枭首」：极速橙金剑尖撕裂三道超音速水墨音爆激波环（无敌方多余法宝）！
                    NirvanaTargeter.forcePreviewLock(null, 0.0F);
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    clearHands(mc);
                    setFov(mc, 68);
                    ArtShotSupport.serverCommand(mc, "tp @a 11.5 101.0 7.5 162.0 -8.0");
                } else if (stageTicks == 102) {
                    NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_MIRAGE_DECAPITATION, mc.player.getId(),
                            15.5, 102.6, -2.5,
                            4.2, 101.5, -2.5,
                            2.7F, 28.0F));
                } else if (stageTicks == 106) {
                    ArtShotSupport.grab(mc, "shot-20-mirage-decapitate");
                } else if (stageTicks == 114) {
                    // 6. 展示跨区块爆山级地形雕刻：在 +Z 侧筑起跨 3 区块的雪顶巨峰（35宽×25高×37深），一记日炎柱直接爆山劈峡！
                    NirvanaWorldEffects.clearAll();
                    setFov(mc, 74);
                    ArtShotSupport.serverCommand(mc, "fill -34 100 16 4 114 58 minecraft:air");
                    ArtShotSupport.serverCommand(mc, "fill -34 115 16 4 128 58 minecraft:air");
                    ArtShotSupport.serverCommand(mc, "fill -32 99 18 2 99 54 minecraft:deepslate");
                    ArtShotSupport.serverCommand(mc, "fill -32 100 18 2 108 54 minecraft:stone");
                    ArtShotSupport.serverCommand(mc, "fill -28 109 21 -2 116 51 minecraft:stone");
                    ArtShotSupport.serverCommand(mc, "fill -24 117 25 -6 122 47 minecraft:stone");
                    ArtShotSupport.serverCommand(mc, "fill -32 109 18 2 109 20 minecraft:grass_block");
                    ArtShotSupport.serverCommand(mc, "fill -28 117 21 -2 117 24 minecraft:grass_block");
                    ArtShotSupport.serverCommand(mc, "fill -24 123 25 -6 123 47 minecraft:grass_block");
                    ArtShotSupport.serverCommand(mc, "fill -20 124 29 -10 124 43 minecraft:snow_block");
                    ArtShotSupport.serverCommand(mc, "fill -16 114 -7 -14 114 -5 minecraft:barrier");
                    ArtShotSupport.serverCommand(mc, "tp @a -15.0 115.0 -5.5 0.0 14.0");
                } else if (stageTicks == 120) {
                    var server = mc.getSingleplayerServer();
                    if (server != null) {
                        server.execute(() -> {
                            NirvanaTerrainSculptor.carveSolarCanyon(
                                    server.overworld(),
                                    new Vec3(-15.0, 109.0, 18.0),
                                    new Vec3(-15.0, 110.5, 68.0),
                                    1.0F);
                            NirvanaTerrainSculptor.flushAllNow();
                        });
                    }
                } else if (stageTicks == 134) {
                    ArtShotSupport.grab(mc, "shot-21-terrain-canyon");
                } else if (stageTicks == 140) {
                    // 7. 展示「超级大蓄 · 涤空」遮天双层日炎洪流 + 3 道巨型马赫音爆环（侧视远景拍全！）
                    NirvanaWorldEffects.clearAll();
                    setFov(mc, 76);
                    ArtShotSupport.serverCommand(mc, "time set 13000");
                    ArtShotSupport.serverCommand(mc, "fill -16 114 -7 -14 114 -5 minecraft:air");
                    ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f -145.0 -14.0", CX + 8.0, CY, CZ + 18.0));
                } else if (stageTicks == 146) {
                    NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                            NirvanaEffectPayload.TYPE_SOLAR_BEAM, mc.player.getId(),
                            CX + 0.2, CY + 2.2, CZ + 0.2,
                            CX + 86.0, CY + 42.0, CZ - 44.0, 3.2F, 46.0F));
                } else if (stageTicks == 152) {
                    ArtShotSupport.grab(mc, "shot-22-super-overcharge-beam");
                } else if (stageTicks == 158) {
                    // 8. 实机验证左键新世界恢复 + 超级大蓄「涤空」视距级清空（面向方向一眼望去彻底无物！）
                    NirvanaWorldEffects.clearAll();
                    ArtShotSupport.serverCommand(mc, "time set noon");
                    setFov(mc, 76);
                    ArtShotSupport.serverCommand(mc, "fill -34 100 16 4 114 58 minecraft:air");
                    ArtShotSupport.serverCommand(mc, "fill -34 115 16 4 128 58 minecraft:air");
                    ArtShotSupport.serverCommand(mc, "fill -32 99 18 2 99 54 minecraft:deepslate");
                    ArtShotSupport.serverCommand(mc, "fill -32 100 18 2 108 54 minecraft:stone");
                    ArtShotSupport.serverCommand(mc, "fill -28 109 21 -2 116 51 minecraft:stone");
                    ArtShotSupport.serverCommand(mc, "fill -24 117 25 -6 122 47 minecraft:stone");
                    ArtShotSupport.serverCommand(mc, "fill -24 123 25 -6 123 47 minecraft:grass_block");
                    ArtShotSupport.serverCommand(mc, "fill -16 114 -7 -14 114 -5 minecraft:barrier");
                    equipBlade(mc);
                    ArtShotSupport.serverCommand(mc, "tp @a -15.0 115.0 -5.5 0.0 10.0");
                } else if (stageTicks == 165) {
                    var server = mc.getSingleplayerServer();
                    if (server != null) {
                        server.execute(() -> {
                            var sp = server.getPlayerList().getPlayers().isEmpty()
                                    ? null : server.getPlayerList().getPlayers().get(0);
                            var level = server.overworld();
                            if (sp != null) {
                                // 先测地形破坏开关切换：默认开 → 切关后挥砍零破坏 → 切回开后正常劈山！
                                boolean startOn = NirvanaBladeItem.isTerrainDamageEnabled(sp.getMainHandItem());
                                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                                        NirvanaActionPayload.ACTION_TOGGLE_TERRAIN, -1, 0, 0, 0, 0, 0, 1));
                                boolean turnedOff = !NirvanaBladeItem.isTerrainDamageEnabled(sp.getMainHandItem());
                                NirvanaBladeItem.clearRuntimeState();
                                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                                        NirvanaActionPayload.ACTION_LEFT_SLASH, -1,
                                        -15.0, 116.6, -5.5, 0.0, -0.22, 0.975));
                                NirvanaTerrainSculptor.flushAllNow();
                                int carvedWhenOff = 0;
                                for (int z = 19; z <= 35; z++) {
                                    if (level.getBlockState(new net.minecraft.core.BlockPos(-15, 108, z)).isAir()) {
                                        carvedWhenOff++;
                                    }
                                }
                                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                                        NirvanaActionPayload.ACTION_TOGGLE_TERRAIN, -1, 0, 0, 0, 0, 0, 1));
                                boolean turnedBackOn = NirvanaBladeItem.isTerrainDamageEnabled(sp.getMainHandItem());
                                terrainToggleVerified = startOn && turnedOff && carvedWhenOff == 0 && turnedBackOn;

                                NirvanaBladeItem.clearRuntimeState();
                                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                                        NirvanaActionPayload.ACTION_LEFT_SLASH, -1,
                                        -15.0, 116.6, -5.5, 0.0, -0.22, 0.975));
                                NirvanaTerrainSculptor.flushAllNow();
                                int carvedByLeft = 0;
                                for (int z = 19; z <= 35; z++) {
                                    if (level.getBlockState(new net.minecraft.core.BlockPos(-15, 108, z)).isAir()) {
                                        carvedByLeft++;
                                    }
                                }
                                leftClickVerified = carvedByLeft >= 12;
                            }
                            for (int tz : new int[]{32, 64, 96, 128}) {
                                level.getChunk(-15 >> 4, tz >> 4);
                            }
                            // 释放视距级超级大蓄「涤空」：直接清空面向 +Z 方向所有已加载区块（底穿基岩、顶清天际）！
                            long t0 = System.nanoTime();
                            NirvanaTerrainSculptor.carveHorizonAnnihilation(
                                    level,
                                    new Vec3(-15.0, 115.0, -5.5),
                                    new Vec3(0.0, 0.0, 1.0));
                            NirvanaTerrainSculptor.flushAllNow();
                            for (var fb : level.getEntitiesOfClass(
                                    net.minecraft.world.entity.item.FallingBlockEntity.class,
                                    new AABB(-120, -64, -20, 120, 260, 220))) {
                                fb.discard();
                            }
                            long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
                            ArtShotSupport.LOG.info("[{}] Horizon annihilation completed in {} ms", SCENARIO, elapsedMs);

                            // 核验近(z=32)、中(z=96)、远(z=144)及基岩层(y=-64)全部彻底清空！
                            int emptyChecks = 0;
                            int totalChecks = 0;
                            int[] testZs = {32, 64, 96, 128};
                            int[] testYs = {-64, 0, 64, 108};
                            for (int tz : testZs) {
                                if (!level.hasChunk(-15 >> 4, tz >> 4)) continue;
                                for (int ty : testYs) {
                                    totalChecks++;
                                    if (level.getBlockState(new net.minecraft.core.BlockPos(-15, ty, tz)).isAir()) {
                                        emptyChecks++;
                                    }
                                }
                            }
                            superVoidVerified = totalChecks >= 12 && emptyChecks == totalChecks;
                        });
                        markServerFence(mc);
                    }
                } else if (stageTicks == 180) {
                    clearHands(mc);
                    ArtShotSupport.grab(mc, "shot-23-super-overcharge-void");
                } else if (stageTicks >= 188 && ArtShotSupport.pendingShots() == 0) {
                    NirvanaWorldEffects.clearAll();
                    NirvanaTargeter.forcePreviewLock(null, 0.0F);
                    next(Stage.V4_SHOWCASE);
                }
            }
            case V4_SHOWCASE -> {
                tickV4Showcase(mc);
            }
            case FALSE_WORLD -> {
                tickFalseWorldShowcase(mc);
            }
            case INFINITE_APOCALYPSE -> {
                tickInfiniteApocalypseShowcase(mc);
            }
            case CHANG_SHI_MING_ZI -> {
                tickChangShiMingZiShowcase(mc);
            }
            case VERIFY -> {
                runFinalChecks(mc);
                ArtShotSupport.complete(mc, SCENARIO, "Redesigned Nirvana Blade multi-angle studio capture");
                finish(mc);
            }
            case DONE -> {}
        }
    }

    private static void buildStudio(Minecraft mc) {
        // 清理验收世界里的教程气泡与指令刷屏，保证 HUD 与三界铭文无遮挡
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        ArtShotSupport.serverCommand(mc, "gamerule announceAdvancements false");
        mc.getTutorial().stop();
        ArtShotSupport.serverCommand(mc, "gamerule sendCommandFeedback false");
        ArtShotSupport.serverCommand(mc, "gamerule doDaylightCycle false");
        ArtShotSupport.serverCommand(mc, "gamerule doWeatherCycle false");
        ArtShotSupport.serverCommand(mc, "gamerule doMobSpawning false");
        ArtShotSupport.serverCommand(mc, "time set noon");
        ArtShotSupport.serverCommand(mc, "weather clear");
        ArtShotSupport.serverCommand(mc, "gamemode creative @a");
        ArtShotSupport.serverCommand(mc, "kill @e[type=!player]");

        // 分两批彻底清空旧存档高空残留方块（每条 < 32768 上限）+ 搭深板岩地板与暗灰背墙
        ArtShotSupport.serverCommand(mc, "fill -18 100 -18 18 112 18 minecraft:air");
        ArtShotSupport.serverCommand(mc, "fill -18 113 -18 18 124 18 minecraft:air");
        ArtShotSupport.serverCommand(mc, "fill -18 99 -18 18 99 18 minecraft:polished_deepslate");
        ArtShotSupport.serverCommand(mc, "fill -10 100 -9 10 116 -9 minecraft:gray_concrete");

        // 展示框紧贴 z=-9 灰墙前表面（即方块 z=-8 的背面 z=-7.96875），朝南 (+Z)
        ArtShotSupport.serverCommand(mc,
                "summon minecraft:item_frame 0.5 102.5 -7.96875 {Facing:3b,"
                        + "Item:{id:\"wanyeyouri:wan_ye_you_ri\",count:1}}");
        ArtShotSupport.serverCommand(mc,
                "data modify entity @e[type=minecraft:item_frame,limit=1] Item set value {id:\"wanyeyouri:wan_ye_you_ri\",count:1}");

        // 主展示盔甲架：Rotation:[-90f,0f] + RightArm:[-72f,0f,0f] 配合模型 z=-18° => 巨刃笔直冲天、正脸螺旋日轮正对 +Z 相机！
        ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT,
                "summon minecraft:armor_stand %.2f %.2f %.2f {Rotation:[-90f,0f],ShowArms:1b,NoGravity:1b,Invulnerable:1b,"
                        + "Pose:{RightArm:[-72f,0f,0f]},HandItems:[{id:\"wanyeyouri:wan_ye_you_ri\",count:1},{}]}",
                CX, CY, CZ));

        // 悬浮掉落物展示（放在左侧偏后 x=-4.5, z=-1.5，绝不干扰主武器正/侧/背特写）
        ArtShotSupport.serverCommand(mc, String.format(java.util.Locale.ROOT,
                "summon minecraft:item %.2f %.2f %.2f {Item:{id:\"wanyeyouri:wan_ye_you_ri\",count:1},"
                        + "PickupDelay:32767s,Age:-32768s,NoGravity:1b,Motion:[0.0d,0.0d,0.0d]}",
                CX - 5.5, CY + 0.6, CZ - 2.0));

        // 服务端核验实体
        var server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> {
                for (Entity e : server.overworld().getEntities(null, new AABB(-20, 95, -20, 20, 125, 20))) {
                    if (e instanceof ArmorStand stand) {
                        for (ItemStack s : stand.getHandSlots()) {
                            if (s.is(WanYeItems.blade())) standVerified = true;
                        }
                    }
                    if (e instanceof ItemFrame frame && frame.getItem().is(WanYeItems.blade())) {
                        frameVerified = true;
                    }
                }
            });
        }
    }

    private static void prepareShots() {
        SHOTS.clear();
        // 盔甲架在 (0.5, 100, 0.5)，加大加长至 5 格巨刃后机位略退，完整取景头尾！
        SHOTS.add(new Shot("shot-01-front", CX, CY, CZ + 8.6, 180.0F, -18.0F, false, 60, true));
        SHOTS.add(new Shot("shot-02-side", CX + 8.6, CY, CZ, 90.0F, -18.0F, false, 60, true));
        SHOTS.add(new Shot("shot-03-quarter", CX + 6.4, CY, CZ + 6.4, 135.0F, -18.0F, false, 60, true));
        SHOTS.add(new Shot("shot-04-back", CX, CY, CZ - 7.8, 0.0F, -18.0F, false, 60, true));
        SHOTS.add(new Shot("shot-05-crown-close", CX, CY, CZ + 6.2, 180.0F, -30.0F, false, 40, true));
        SHOTS.add(new Shot("shot-05b-crown-motion", CX, CY, CZ + 6.2, 180.0F, -30.0F, false, 40, true));
        // 6. 刃身中段与护手枯枝特写（FOV 40，检视直刃纵裂红木纹与狂草黑枝！）
        SHOTS.add(new Shot("shot-06-trunk-close", CX, CY, CZ + 4.2, 180.0F, -6.0F, false, 40, true));
        // 7. 握把与垂落根须微距（检验无缝连接、绝不断节！）
        SHOTS.add(new Shot("shot-07-grip-roots", CX + 1.8, CY, CZ + 2.8, 148.0F, 6.0F, false, 42, true));
        // 8. 展示框特写（正对墙面展示框 z=-8.03）
        SHOTS.add(new Shot("shot-08-item-frame", CX, CY, CZ - 5.2, 180.0F, -18.0F, false, 50, true));
        // 额外：掉落物悬浮特写
        SHOTS.add(new Shot("shot-08b-dropped", CX - 5.5, CY, CZ + 2.5, 180.0F, -10.0F, false, 48, true));
    }

    private static void verifyResources(Minecraft mc) {
        String[] requiredTextures = {
                "textures/item/wan_ye_you_ri.png",
                "textures/item/blade/blade_trunk_molten.png",
                "textures/item/blade/molten_flow_overlay.png",
                "textures/item/blade/charred_bark.png",
                "textures/item/blade/white_branch_glow.png",
                "textures/item/blade/sun_spiral_core.png",
                "textures/item/blade/great_sun_sky.png",
                "textures/item/blade/soft_glow.png",
                "textures/item/blade/flame_wisp.png",
                "textures/item/blade/ink_fleck.png",
                "textures/item/blade/slash_arc.png",
                "textures/item/blade/beam_flame_sheet.png",
                "textures/item/blade/mirage_rift.png",
                "textures/item/blade/mirage_sword_tip.png",
                "textures/item/blade/causal_lightning.png",
                "textures/item/blade/causal_scanlines.png",
                "textures/item/blade/trirealm_aura.png",
                "textures/item/blade/temporal_ring.png",
                "textures/item/blade/apocalypse_impact_ring.png",
                "textures/item/po_mi_chu_xin.png",
                "textures/item/false_world_body.png",
                "textures/item/pomi/pomi_steel_rail.png",
                "textures/item/pomi/pomi_crimson_emblem.png",
                "textures/item/pomi/pomi_flame_blade.png",
                "textures/item/pomi/pomi_slash_arc.png",
                "textures/item/pomi/emerald_spirit_flame.png",
                "textures/item/pomi/emerald_spiral_vortex.png",
                "textures/item/pomi/false_world_crack.png",
                "textures/item/pomi/ink_slice_strip.png",
                "textures/item/pomi/spirit_body_skin.png",
                "textures/item/pomi/jade_coat_ribbon.png",
                "textures/item/pomi/flame_tuft.png",
                "textures/item/pomi/false_world_seam.png",
                "textures/item/pomi/false_world_left_frame.png",
                "textures/item/pomi/ink_slice_strata.png",
                "textures/item/pomi/spirit_spark.png",
                "textures/item/chang_shi_ming_zi.png",
                "textures/item/san_zhen_ming_zi_jian.png",
                "textures/item/mingzi/mingzi_ink_bark.png",
                "textures/item/mingzi/mingzi_cyan_flame_leaf.png",
                "textures/item/mingzi/mingzi_black_eclipse.png",
                "textures/item/mingzi/mingzi_crimson_sun.png",
                "textures/item/mingzi/mingzi_astral_skin.png",
                "textures/item/mingzi/mingzi_robe_ribbon.png",
                "textures/item/mingzi/sanzhen_seal_array.png",
                "textures/item/mingzi/mingzi_pagoda_hilt.png",
                "textures/item/mingzi/mingzi_colossal_blade.png",
                "textures/item/mingzi/mingzi_cyan_cloud.png",
                "textures/item/mingzi/mingzi_cloud_tendril.png",
                "textures/item/mingzi/mingzi_cloud_wisp.png",
                "textures/item/mingzi/mingzi_air_ripple.png",
                "textures/item/mingzi/mingzi_cyan_flame_atlas.png",
                "textures/item/mingzi/mingzi_cyan_cloud_atlas.png",
                "textures/item/mingzi/mingzi_cloud_wave.png",
                "textures/item/mingzi/mingzi_cloud_scroll.png",
                "textures/item/mingzi/mingzi_cloud_ribbon.png",
        };
        int missing = 0;
        List<String> missList = new ArrayList<>();
        for (String p : requiredTextures) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, p);
            if (mc.getResourceManager().getResource(id).isEmpty()) {
                missing++;
                missList.add(p);
            }
        }
        ArtShotSupport.check(SCENARIO, "textures_present", missing == 0,
                missing == 0 ? "all " + requiredTextures.length + " redesigned textures loaded" : "missing=" + missList);

        String[] requiredSounds = {
                "sounds.json",
                "sounds/blade_slash_1.ogg",
                "sounds/blade_slash_2.ogg",
                "sounds/mirage_lock.ogg",
                "sounds/mirage_decapitate.ogg",
                "sounds/solar_charge.ogg",
                "sounds/solar_ready.ogg",
                "sounds/solar_beam.ogg",
                "sounds/solar_overcharge.ogg",
                "sounds/great_sun_domain.ogg",
                "sounds/causal_strike.ogg",
                "sounds/causal_rewind.ogg",
                "sounds/temporal_slash.ogg",
                "sounds/trirealm_open.ogg",
                "sounds/pomi_slash.ogg",
                "sounds/pomi_volley.ogg",
                "sounds/pomi_lance.ogg",
                "sounds/pomi_retreat.ogg",
                "sounds/false_world_enter.ogg",
                "sounds/prefetch_extract.ogg",
        };
        int missSfx = 0;
        List<String> missSfxList = new ArrayList<>();
        for (String s : requiredSounds) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, s);
            if (mc.getResourceManager().getResource(id).isEmpty()) {
                missSfx++;
                missSfxList.add(s);
            }
        }
        ArtShotSupport.check(SCENARIO, "sounds_present", missSfx == 0,
                missSfx == 0 ? "all " + requiredSounds.length + " custom sound resources loaded" : "missing=" + missSfxList);
    }

    private static void runFinalChecks(Minecraft mc) {
        ArtShotSupport.check(SCENARIO, "stand_equipped", standVerified, "armor stand holds blade=" + standVerified);
        ArtShotSupport.check(SCENARIO, "frame_equipped", frameVerified, "item frame holds blade=" + frameVerified);
        ArtShotSupport.check(SCENARIO, "left_click_new_world_ok", leftClickVerified, "left-click slash carved mountain after reset=" + leftClickVerified);
        ArtShotSupport.check(SCENARIO, "terrain_toggle_mode_ok", terrainToggleVerified, "toggle OFF blocked terrain damage then ON restored=" + terrainToggleVerified);
        ArtShotSupport.check(SCENARIO, "super_overcharge_void_ok", superVoidVerified, "super overcharge wiped mountain empty=" + superVoidVerified);
        ArtShotSupport.check(SCENARIO, "causal_law_3stage_ok",
                causalStrike1Verified && causalRewindPhaseObserved && causalRewindVerified && causalErasedVerified,
                "strike1=" + causalStrike1Verified + " rewindPhase=" + causalRewindPhaseObserved
                        + " rewind=" + causalRewindVerified + " erased=" + causalErasedVerified);
        ArtShotSupport.check(SCENARIO, "no_blade_action_gate_ok", noBladeGateVerified,
                "spoofed G/N/leap packets without holding blade rejected=" + noBladeGateVerified);
        ArtShotSupport.check(SCENARIO, "past_creeper_undo_ok", pastCreeperUndoVerified,
                "slashing locked creeper past echo progressively rewound blast crater=" + pastCreeperUndoVerified);
        ArtShotSupport.check(SCENARIO, "past_surgical_no_collateral_ok", pastSurgicalNoCollateralVerified,
                "past mode slash only severed creeper past without killing bystander pig or carving terrain=" + pastSurgicalNoCollateralVerified);
        ArtShotSupport.check(SCENARIO, "past_resurrect_victim_ok", pastResurrectVictimVerified,
                "slashing creeper past echo resurrected the pig killed by its explosion=" + pastResurrectVictimVerified);
        ArtShotSupport.check(SCENARIO, "trirealm_sync_ok", triRealmSyncVerified,
                "trirealm immersive split view loaded Nether & End Main Island snapshots=" + triRealmSyncVerified);
        ArtShotSupport.check(SCENARIO, "trirealm_leap_ok", triRealmLeapVerified,
                "click-to-leap crossed Overworld -> Nether -> End -> Overworld=" + triRealmLeapVerified);
        ArtShotSupport.check(SCENARIO, "pomi_studio_ok", pomiStudioVerified,
                "Po Mi Chu Xin Sword equipped on armor stand & item frame=" + pomiStudioVerified);
        ArtShotSupport.check(SCENARIO, "false_world_isolation_and_extract_ok", fwIsolationAndExtractVerified,
                "False World blocked live damage, branded targets with 0 live HP loss, then extracted atomically=" + fwIsolationAndExtractVerified);
        ArtShotSupport.check(SCENARIO, "false_world_cheat_death_ok", fwCheatDeathVerified,
                "Fatal damage in Survival triggered 40% HP emergency False World with cooldown=" + fwCheatDeathVerified);
        ArtShotSupport.check(SCENARIO, "false_world_mutex_ok", fwMutexVerified,
                "Bidirectional mutual exclusion between False World, Tri-Realm, and Past Mode=" + fwMutexVerified);
        ArtShotSupport.check(SCENARIO, "apocalypse_5skills_power_ok", apocalypse5SkillsPowerVerified,
                "Left-click slash shattered obsidian at 112 blocks & Great Sun Domain melted distant hostile mob + vaporized projectile=" + apocalypse5SkillsPowerVerified);
        ArtShotSupport.check(SCENARIO, "infinite_scar_horizon_ok", infiniteScarHorizonVerified,
                "Real Super Overcharge created persistent AnnihilationScar and automatically voided brand-new chunks 1,280 blocks away=" + infiniteScarHorizonVerified);
        ArtShotSupport.check(SCENARIO, "titan_blade_scale_ok", titanBladeScaleVerified,
                "B-key cycled 3-tier Giant/Titan scale with anti-spoof gate and Stage 2 slash shattered wide obsidian flank=" + titanBladeScaleVerified);
        ArtShotSupport.check(SCENARIO, "future_prefetch_ok", futurePrefetchVerified,
                "Future Prefetch matured wheat->bread, ate food to full, deducted regen ticks to full HP, and cleansed poison/fire=" + futurePrefetchVerified);
        ArtShotSupport.check(SCENARIO, "mingzi_astral_tree_and_detachment_ok", mingZiAstralDetachmentVerified,
                "Armored Steve manifested 3D Cyan-Flame Ink Tree + Astral Immortal Steve and detached mortal body from lethal damage=" + mingZiAstralDetachmentVerified);
        ArtShotSupport.check(SCENARIO, "mingzi_beggar_bowl_timeline_projection_ok", mingZiBeggarBowlProjectionVerified,
                "Placed treasure onto burning cyan branch, projected across 6,000-year timeline into humble wooden bowl, and one-shot Iron Golem=" + mingZiBeggarBowlProjectionVerified);
        ArtShotSupport.check(SCENARIO, "mingzi_68m_doornail_colossal_sword_ok", mingZiDoorNailColossalVerified,
                "San Zhen Ming Zi Pagoda Hilt tanked Causal Retribution bolts and dropped 68-block Door-Nail Greatsword killing totem-protected foe=" + mingZiDoorNailColossalVerified);
        ArtShotSupport.check(SCENARIO, "geckolib_and_trirealm_preload_ok", geckoAndPreloadVerified,
                "GeckoLib 4.9.6 animations loaded, Nirvana thrust & PoMi right-slash verified, and Tri-Realm mirror tickets preloaded on hold=" + geckoAndPreloadVerified);
        ArtShotSupport.check(SCENARIO, "render_no_errors", BladeItemRenderer.INSTANCE_ERRORS.isEmpty(),
                "errors=" + BladeItemRenderer.INSTANCE_ERRORS);

        Path dir = mc.gameDirectory.toPath().resolve("screenshots");
        int ok = 0;
        List<String> bad = new ArrayList<>();
        for (String name : ArtShotSupport.shotNames()) {
            Path f = dir.resolve(name + ".png");
            try {
                if (Files.exists(f) && Files.size(f) > 8192) {
                    ok++;
                } else {
                    bad.add(name);
                }
            } catch (Exception e) {
                bad.add(name);
            }
        }
        ArtShotSupport.check(SCENARIO, "screenshots_written",
                bad.isEmpty() && ok >= 14, "ok=" + ok + " bad=" + bad);
    }

    private static void equipBlade(Minecraft mc) {
        if (mc.player == null) return;
        mc.player.getInventory().setItem(0, new ItemStack(WanYeItems.blade()));
        mc.player.getInventory().selected = 0;
        mc.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
    }

    private static void clearHands(Minecraft mc) {
        if (mc.player == null) return;
        for (int i = 0; i < 9; i++) {
            mc.player.getInventory().setItem(i, ItemStack.EMPTY);
        }
        mc.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        mc.player.getInventory().selected = 0;
    }

    private static void setFov(Minecraft mc, int fov) {
        int target = fov > 0 ? fov : DEFAULT_FOV;
        if (mc.options.fov().get() != target) {
            mc.options.fov().set(target);
        }
    }

    private static void next(Stage s) {
        stage = s;
        stageTicks = 0;
    }

    private static void finish(Minecraft mc) {
        stage = Stage.DONE;
        mc.options.hideGui = false;
        var server = mc.getSingleplayerServer();
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(20_000L);
            } catch (InterruptedException ignored) {
                return;
            }
            ArtShotSupport.LOG.error("[{}] SHUTDOWN WATCHDOG: JVM still alive 20s after mc.stop()!", SCENARIO);
            if (server != null) {
                for (var lvl : server.getAllLevels()) {
                    var cm = lvl.getChunkSource().chunkMap;
                    var le = lvl.getChunkSource().getLightEngine();
                    ArtShotSupport.LOG.error("[{}]   dim={} hasWork={} lightWork={} loadedChunks={} tickets={}",
                            SCENARIO, lvl.dimension().location(), cm.hasWork(), le.hasLightWork(),
                            cm.size(), cm.getDistanceManager().hasTickets());
                }
            }
            for (var entry : Thread.getAllStackTraces().entrySet()) {
                String n = entry.getKey().getName();
                if (n.contains("Server") || n.contains("Render") || n.contains("Worker")) {
                    StringBuilder sb = new StringBuilder();
                    int lim = Math.min(10, entry.getValue().length);
                    for (int i = 0; i < lim; i++) sb.append("\n    at ").append(entry.getValue()[i]);
                    ArtShotSupport.LOG.error("[{}]   thread {} [{}]:{}", SCENARIO, n, entry.getKey().getState(), sb);
                }
            }
        }, "wanyeyouri-shutdown-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        mc.execute(mc::stop);
    }

    /**
     * v4.0 四大核心实机验收与多角度摄制：
     * <ol>
     *   <li>{@code shot-24-causal-retribution}：漫天惨白青蓝分形雷网「因果律之罚」；</li>
     *   <li>{@code shot-25-causal-correction}：三阶段因果律实机演练（即死回生存 → 旁观者水平扫描线倒带复原山石 → 第三击存在抹除状态机）；</li>
     *   <li>{@code shot-26-temporal-echoes}：「斩三世」过去/现在/未来 3D 幽影、苦力怕自爆后斩过去恢复弹坑、斩未来命运锁定延迟击败；</li>
     *   <li>{@code shot-27-trirealm-split} & {@code shot-27b-trirealm-aura}：「三界同观」下界|主世界|末地三分屏同步视角、橙黑破障飞行立场与三界同步挥斩！</li>
     * </ol>
     */
    private static void tickV4Showcase(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return;

        // ---- 1) shot-24: 因果律之罚（静谧苍白青蓝分形雷瀑） ----
        if (stageTicks == 1) {
            NirvanaWorldEffects.clearAll();
            CausalOverlayRenderer.clearAll();
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            clearHands(mc);
            setFov(mc, 76);
            ArtShotSupport.serverCommand(mc, "time set 13500");
            ArtShotSupport.serverCommand(mc, "fill -18 99 -18 18 99 18 minecraft:polished_deepslate");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 101.5 15.5 180.0 -16.0");
            markServerFence(mc);
        } else if (stageTicks == 10) {
            NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_CAUSAL_LIGHTNING, mc.player.getId(),
                    0.5, 100.0, 0.5, 0.5, 144.0, 0.5, 2.0F, 44.0F));
        } else if (stageTicks == 14) {
            ArtShotSupport.grab(mc, "shot-24-causal-retribution");

        // ---- 2) shot-25: 真实 3 阶段因果律之罚 & 因果律修正全屏水平扫描线回放 ----
        } else if (stageTicks == 24) {
            NirvanaWorldEffects.clearAll();
            CausalOverlayRenderer.clearAll();
            mc.options.hideGui = false;
            setFov(mc, 72);
            ArtShotSupport.serverCommand(mc, "time set noon");
            ArtShotSupport.serverCommand(mc, "fill -6 100 -6 6 107 -1 minecraft:stone");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 104.0 10.5 180.0 8.0");
            shot25Grabbed = false;
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                CausalLawEngine.clearAll();
                CausalJournal.beginRecording();
                // 放入道具与掉落物，验证首击直接劈入旁观者（零掉落！），因果回放恢复石碑并清除全部掉落物！
                sp.setGameMode(GameType.SURVIVAL);
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.blade()));
                sp.getInventory().setItem(1, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 4));
                var strayDrop = new net.minecraft.world.entity.item.ItemEntity(
                        server.overworld(), 0.5, 101.0, 2.0, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 3));
                server.overworld().addFreshEntity(strayDrop);
                // 雕刻石碑（记入 CausalJournal）然后立即触发因果律之罚（dryRun=true 不踢出测试客户端）
                NirvanaTerrainSculptor.carveSlashTrench(server.overworld(),
                        new Vec3(0.5, 104.5, 8.0), new Vec3(0.0, -0.1, -1.0), -20.0F);
                NirvanaTerrainSculptor.flushAllNow();
                CausalLawEngine.triggerNow(sp, true);
            });
            markServerFence(mc);
        } else if (stageTicks == 32) {
            // 第一击终极已劈落：直接进入旁观者模式观看修正，且无任何玩家死亡掉落物！
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var st = CausalLawEngine.getState(sp.getUUID());
                boolean invEmpty = sp.getInventory().isEmpty();
                int diamondDrops = server.overworld().getEntitiesOfClass(
                        net.minecraft.world.entity.item.ItemEntity.class,
                        new AABB(-24, 90, -24, 24, 125, 24),
                        ie -> ie.getItem().is(net.minecraft.world.item.Items.DIAMOND)
                                || ie.getItem().is(WanYeItems.blade())).size();
                causalStrike1Verified = (sp.gameMode.getGameModeForPlayer() == GameType.SPECTATOR)
                        && sp.isAlive()
                        && invEmpty
                        && diamondDrops == 0
                        && st != null && (st.phase == CausalLawEngine.Phase.REWINDING
                        || st.phase == CausalLawEngine.Phase.WAIT_STRIKE_3);
                ArtShotSupport.LOG.info("[{}] Causal Strike 1 -> immediate Spectator check: mode={} alive={} invEmpty={} deathDrops={} phase={} ok={}",
                        SCENARIO, sp.gameMode.getGameModeForPlayer(), sp.isAlive(), invEmpty, diamondDrops,
                        st != null ? st.phase : "null", causalStrike1Verified);
            });
        } else if (stageTicks >= 34 && stageTicks <= 165 && !shot25Grabbed) {
            // 复活后立刻监听服务端进入 REWINDING，在 16-tick 地面雷瀑退散后（stageTimer >= 20）抓拍清晰的石碑倒带画面！
            var st = CausalLawEngine.getState(mc.player.getUUID());
            if (st != null && st.phase == CausalLawEngine.Phase.REWINDING && st.stageTimer >= 20) {
                causalRewindPhaseObserved = true;
                shot25Grabbed = true;
                ArtShotSupport.grab(mc, "shot-25-causal-correction");
            } else if (st != null && st.phase == CausalLawEngine.Phase.WAIT_STRIKE_3) {
                causalRewindPhaseObserved = true;
                shot25Grabbed = true;
                ArtShotSupport.grab(mc, "shot-25-causal-correction");
            } else if (stageTicks == 150) {
                causalRewindPhaseObserved = st != null
                        && (st.phase == CausalLawEngine.Phase.REWINDING || st.phase == CausalLawEngine.Phase.WAIT_STRIKE_3);
                shot25Grabbed = true;
                ArtShotSupport.grab(mc, "shot-25-causal-correction");
            }
        } else if (stageTicks == 180) {
            // 核验石碑已被因果律修正 100% 复原，并等待进入第三阶段 ERASED
            server.execute(() -> {
                var lvl = server.overworld();
                int restored = 0;
                for (int x = -3; x <= 3; x++) {
                    if (lvl.getBlockState(new BlockPos(x, 103, -3)).is(Blocks.STONE)) {
                        restored++;
                    }
                }
                int remainingDrops = lvl.getEntitiesOfClass(
                        net.minecraft.world.entity.item.ItemEntity.class,
                        new AABB(-24, 90, -24, 24, 125, 24)).size();
                causalRewindVerified = restored >= 5 && remainingDrops == 0;
                ArtShotSupport.LOG.info("[{}] Causal rewind monument & drop purge check: restored={}/7 remainingDrops={} ok={}",
                        SCENARIO, restored, remainingDrops, causalRewindVerified);
            });
        } else if (stageTicks == 240) {
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var st = CausalLawEngine.getState(sp.getUUID());
                var exile = com.wanyeyouri.causal.CausalExistenceSavedData.get(server);
                java.util.UUID dummyExile = java.util.UUID.randomUUID();
                exile.markErased(dummyExile);
                boolean exilePersisted = exile.isErased(dummyExile);
                exile.restore(dummyExile);
                boolean exileRestored = !exile.isErased(dummyExile);
                causalErasedVerified = (st != null && st.phase == CausalLawEngine.Phase.ERASED)
                        && sp.getInventory().isEmpty() && exilePersisted && exileRestored;
                ArtShotSupport.LOG.info("[{}] Causal final erasure state check: phase={} invEmpty={} exileOk={} ok={}",
                        SCENARIO, st != null ? st.phase : "null", sp.getInventory().isEmpty(),
                        exilePersisted && exileRestored, causalErasedVerified);
                // 恢复创造模式以便继续后续验收
                CausalLawEngine.clearAll();
                sp.setGameMode(GameType.CREATIVE);
            });

        // ---- 3) shot-26 & shot-26b: 「溯往（斩过去）」多帧青影长链 + 「溯往蜃楼」锁定 + 断时斩裂与渐进弹坑复原 ----
        } else if (stageTicks == 250) {
            NirvanaWorldEffects.clearAll();
            CausalOverlayRenderer.clearAll();
            NirvanaTargeter.forcePreviewLock(null, 0.0F);
            NirvanaTargeter.forcePreviewPastLock(null, 0.0F);
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            equipBlade(mc);
            setFov(mc, 68);
            ArtShotSupport.serverCommand(mc, "difficulty normal");
            ArtShotSupport.serverCommand(mc, "time set 12650");
            ArtShotSupport.serverCommand(mc, "kill @e[type=!player]");
            ArtShotSupport.serverCommand(mc, "fill -18 99 -18 18 99 18 minecraft:polished_deepslate");
            ArtShotSupport.serverCommand(mc, "fill -18 100 -18 18 112 18 minecraft:air");
            ArtShotSupport.serverCommand(mc, "fill -7 97 -7 7 98 7 minecraft:dirt");
            ArtShotSupport.serverCommand(mc, "fill -7 99 -7 7 99 7 minecraft:grass_block");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 104.2 10.2 180.0 24.0");
        } else if (stageTicks == 258) {
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WanYeItems.blade()));
                TemporalEchoEngine.clearAll();
                TemporalEchoEngine.setPastMode(sp, true);

                // A) 一只旁观猪：验证在 G 键斩过去模式下斩苦力怕过去残影时，绝不会误伤旁边的现世猪或劈毁地形！
                Pig pig = EntityType.PIG.create(lvl);
                if (pig != null) {
                    pig.moveTo(-4.5, 100.0, 2.2, -90.0F, 0.0F);
                    pig.setNoAi(true);
                    lvl.addFreshEntity(pig);
                    bystanderPigUuid = pig.getUUID();
                }
                // B) 一只苦力怕：过去点 (-3.6, 100, -2.5) → 移动至 (+0.5, 100, -2.5) 炸出草地弹坑并炸死旁边的倒霉小猪！
                Creeper creeper = EntityType.CREEPER.create(lvl);
                if (creeper != null) {
                    creeper.moveTo(-3.6, 100.0, -2.5, -90.0F, 0.0F);
                    creeper.setNoAi(true);
                    lvl.addFreshEntity(creeper);
                    testCreeperUuid = creeper.getUUID();
                }
                // C) 站在苦力怕爆心 (+0.8, 100, -2.5) 的倒霉小猪（会被苦力怕炸死 → 斩过去后活生生救回来！）
                Pig doomedPig = EntityType.PIG.create(lvl);
                if (doomedPig != null) {
                    doomedPig.moveTo(0.8, 100.0, -2.5, 0.0F, 0.0F);
                    doomedPig.setNoAi(true);
                    doomedPig.setCustomName(net.minecraft.network.chat.Component.literal("SavedPig"));
                    lvl.addFreshEntity(doomedPig);
                    doomedPigUuid = doomedPig.getUUID();
                }
            });
        } else if (stageTicks == 262 || stageTicks == 265) {
            // 推动猪走过中间帧，生成丝滑多帧历史残影长链！
            double nextX = stageTicks == 262 ? -2.6 : -0.6;
            server.execute(() -> {
                var lvl = server.overworld();
                for (Pig pig : lvl.getEntitiesOfClass(Pig.class, new AABB(-10, 96, -10, 10, 106, 10))) {
                    if (pig.getUUID().equals(bystanderPigUuid)) {
                        pig.teleportTo(nextX, 100.0, 2.2);
                        pig.setYRot(-90.0F);
                    }
                }
            });
        } else if (stageTicks == 269) {
            // 猪到达最终现世位 + 苦力怕爆破真实草地弹坑！
            server.execute(() -> {
                var lvl = server.overworld();
                for (Pig pig : lvl.getEntitiesOfClass(Pig.class, new AABB(-10, 96, -10, 10, 106, 10))) {
                    if (pig.getUUID().equals(bystanderPigUuid)) {
                        pig.teleportTo(1.6, 100.0, 2.2);
                        pig.setYRot(-90.0F);
                    }
                }
                for (Creeper cr : lvl.getEntitiesOfClass(Creeper.class, new AABB(-10, 96, -10, 10, 106, 10))) {
                    cr.teleportTo(0.5, 100.0, -2.5);
                    lvl.explode(cr, cr.getX(), cr.getY() + 0.5, cr.getZ(), 3.0F, Level.ExplosionInteraction.MOB);
                    cr.discard();
                }
                Entity doomed = doomedPigUuid != null ? lvl.getEntity(doomedPigUuid) : null;
                victimPigKilledByBlast = (doomed == null || !doomed.isAlive());
            });
        } else if (stageTicks == 280) {
            // 待苦力怕爆炸烟雾散去后再将「万业蜃楼」锁定到苦力怕过去残影，清晰呈现炽金双环与墨枝裂隙！
            for (var e : TemporalEchoRenderer.getCurrentEchoes()) {
                if (e.entityTypeId().contains("creeper")) {
                    NirvanaTargeter.forcePreviewPastLock(e, 1.0F);
                    break;
                }
            }
        } else if (stageTicks == 285) {
            ArtShotSupport.grab(mc, "shot-26-past-lock");
        } else if (stageTicks == 289) {
            // 实机走真正的左键 ACTION_LEFT_SLASH 包 + 精确锁定苦力怕 UUID：核验精准击败过去、弹坑复原且旁边现世猪安然无恙！
            NirvanaTargeter.forcePreviewPastLock(null, 0.0F);
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                int before = 0;
                for (int x = -3; x <= 3; x++) {
                    for (int z = -5; z <= 0; z++) {
                        if (lvl.getBlockState(new BlockPos(x, 99, z)).isAir()) before++;
                    }
                }
                creeperCraterBefore = before;
                Vec3 eye = sp.getEyePosition();
                Vec3 aimPast = new Vec3(-3.6, 100.8, -2.5).subtract(eye).normalize();
                NirvanaBladeItem.clearRuntimeState();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_LEFT_SLASH, -1,
                        eye.x, eye.y, eye.z, aimPast.x, aimPast.y, aimPast.z, testCreeperUuid));
                NirvanaTerrainSculptor.flushAllNow();
            });
        } else if (stageTicks == 293) {
            // 抓拍统一水墨黑×绯红熔金「斩过去」单点击败瞬间（无冰青扫描线混色）！
            ArtShotSupport.grab(mc, "shot-26b-past-sever");
        } else if (stageTicks == 314) {
            // 等待 14-tick 逐帧回放完成，核验弹坑 100% 复原 + 旁边现世猪安然存活且地面无 72 格误劈沟壑！
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                TemporalEchoEngine.flushRewindsNow(server);
                int after = 0;
                for (int x = -3; x <= 3; x++) {
                    for (int z = -5; z <= 0; z++) {
                        if (lvl.getBlockState(new BlockPos(x, 99, z)).isAir()) after++;
                    }
                }
                Entity pig = bystanderPigUuid != null ? lvl.getEntity(bystanderPigUuid) : null;
                boolean pigAlive = pig != null && pig.isAlive();
                boolean groundIntact = !lvl.getBlockState(new BlockPos(-4, 99, 2)).isAir();
                // 核验被苦力怕炸死的 "SavedPig" 已通过击败苦力怕过去残影成功救活重现，且安然立于复原草地之上无窒息掉血！
                boolean savedPigBackAlive = false;
                double savedPigY = -1.0;
                float savedPigHp = -1.0F;
                for (Pig p : lvl.getEntitiesOfClass(Pig.class, new AABB(-6, 98, -6, 6, 106, 6))) {
                    if (p.isAlive() && p.hasCustomName() && "SavedPig".equals(p.getCustomName().getString())) {
                        savedPigY = p.getY();
                        savedPigHp = p.getHealth();
                        if (savedPigY >= 99.8 && savedPigHp >= p.getMaxHealth() - 0.5F) {
                            savedPigBackAlive = true;
                        }
                        break;
                    }
                }
                pastCreeperUndoVerified = creeperCraterBefore >= 3 && after == 0;
                pastSurgicalNoCollateralVerified = pigAlive && groundIntact;
                pastResurrectVictimVerified = victimPigKilledByBlast && savedPigBackAlive;
                ArtShotSupport.LOG.info("[{}] Past Creeper rewind & rescue check: before={} after={} pigAlive={} groundIntact={} killedByBlast={} rescuedBack={} savedY={} savedHp={}",
                        SCENARIO, creeperCraterBefore, after, pigAlive, groundIntact, victimPigKilledByBlast, savedPigBackAlive,
                        String.format(java.util.Locale.ROOT, "%.2f", savedPigY), String.format(java.util.Locale.ROOT, "%.1f", savedPigHp));
                TemporalEchoEngine.setPastMode(sp, false);
            });

        // ---- 4) shot-27 & shot-27b: 「三界同观」沉浸式传送门级三分屏（开阔下界 | 主世界 | 末地主岛黑曜石柱）+ 鼠标悬停跃迁 ----
        } else if (stageTicks == 324) {
            NirvanaWorldEffects.clearAll();
            CausalOverlayRenderer.clearAll();
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            equipBlade(mc);
            setFov(mc, 76);
            ArtShotSupport.serverCommand(mc, "difficulty peaceful");
            ArtShotSupport.serverCommand(mc, "time set noon");
            // 朝向 -52°（东南方向）：让右屏末地锚点 (18.5, 72, 14.5) 正望高耸黑曜石巨柱 (35, y, 25) 与末影水晶，左屏尽览绯红下界大洞窟！
            ArtShotSupport.serverCommand(mc, "tp @a 18.5 72.0 -18.5 -52.0 6.0");
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                // 验证拿起万业无枝后（未按 N 开启三界前！）服务端已自动在另两界建立随身零延迟区块预加载票据！
                boolean preloaded = TriRealmEngine.isPreloading(sp.getUUID())
                        && TriRealmEngine.getMirrorChunkPos(sp.getUUID(), Level.NETHER) != null
                        && TriRealmEngine.getMirrorChunkPos(sp.getUUID(), Level.END) != null;
                boolean geckoLoaded = WanYeGeckoAnimations.areAnimationsLoaded();
                ItemStack poMiTest = new ItemStack(WanYeItems.poMiBlade());
                boolean poMiNoHoldCopy = poMiTest.getUseDuration(sp) == 0
                        && poMiTest.getUseAnimation() == net.minecraft.world.item.UseAnim.NONE;
                geckoAndPreloadVerified = preloaded && geckoLoaded && poMiNoHoldCopy;
                ArtShotSupport.LOG.info("[{}] Preload & GeckoLib check: preloaded={} geckoLoaded={} poMiInstantRight={} ok={}",
                        SCENARIO, preloaded, geckoLoaded, poMiNoHoldCopy, geckoAndPreloadVerified);
                TriRealmEngine.setActive(sp, true);
            });
        } else if (stageTicks >= 332 && stageTicks < 510) {
            int nFaces = TriRealmViewportRenderer.getLoadedFaceCount(TriRealmSyncPayload.REALM_NETHER);
            int eFaces = TriRealmViewportRenderer.getLoadedFaceCount(TriRealmSyncPayload.REALM_END);
            if (nFaces > 0 && eFaces > 0) {
                stageTicks = 510;
            }
        } else if (stageTicks == 514) {
            // 模拟鼠标移至左屏（下界）展示「点击跃迁 · 下界」高亮交互帧！
            TriRealmViewportRenderer.setHoveredPanel(0);
        } else if (stageTicks == 518) {
            ArtShotSupport.grab(mc, "shot-27-trirealm-split");
        } else if (stageTicks == 526) {
            TriRealmViewportRenderer.setHoveredPanel(-1);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            ArtShotSupport.serverCommand(mc, "tp @a 18.5 76.0 -18.5 -52.0 14.0");
        } else if (stageTicks == 536) {
            int nFaces = TriRealmViewportRenderer.getLoadedFaceCount(TriRealmSyncPayload.REALM_NETHER);
            int eFaces = TriRealmViewportRenderer.getLoadedFaceCount(TriRealmSyncPayload.REALM_END);
            triRealmSyncVerified = TriRealmViewportRenderer.isActive() && nFaces > 0 && eFaces > 0;
            ArtShotSupport.LOG.info("[{}] Tri-Realm immersive check: active={} netherFaces={} endFaces={} ok={}",
                    SCENARIO, TriRealmViewportRenderer.isActive(), nFaces, eFaces, triRealmSyncVerified);
            ArtShotSupport.grab(mc, "shot-27b-trirealm-aura");
        } else if (stageTicks == 544) {
            // 实机核验：先验无剑安全门禁（空手发 G/N/秒传包全部拒绝），再持剑走真实 packet 闭环秒传（主世界 → 下界 → 末地 → 主世界）！
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WanYeItems.blade()));
                long t0 = System.nanoTime();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TRIREALM_LEAP, TriRealmSyncPayload.REALM_NETHER,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 1));
                boolean toNether = sp.serverLevel().dimension().equals(Level.NETHER);
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TRIREALM_LEAP, TriRealmSyncPayload.REALM_END,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 1));
                boolean toEnd = sp.serverLevel().dimension().equals(Level.END);
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TRIREALM_LEAP, TriRealmSyncPayload.REALM_OVERWORLD,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 1));
                boolean backOw = sp.serverLevel().dimension().equals(Level.OVERWORLD);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                triRealmLeapVerified = toNether && toEnd && backOw;
                ArtShotSupport.LOG.info("[{}] Tri-Realm instant leap check ({} ms for 3 leaps): nether={} end={} backOw={} ok={}",
                        SCENARIO, ms, toNether, toEnd, backOw, triRealmLeapVerified);
                TriRealmEngine.setActive(sp, false);
                TemporalEchoEngine.setPastMode(sp, false);

                // 空手发包门禁核验：不能无剑开启三界、无剑秒传、无剑开溯往、或传入 NaN 向量
                sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                sp.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TOGGLE_TRIREALM, -1,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 1));
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TRIREALM_LEAP, TriRealmSyncPayload.REALM_NETHER,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 1));
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TOGGLE_PAST_MODE, -1,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 1));
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_MIRAGE_STRIKE, -1,
                        Double.NaN, sp.getY(), sp.getZ(), Double.POSITIVE_INFINITY, 0, 1));
                noBladeGateVerified = !TriRealmEngine.isActive(sp)
                        && !TemporalEchoEngine.isPastModeEnabled(sp.getUUID())
                        && sp.serverLevel().dimension().equals(Level.OVERWORLD);
                ArtShotSupport.LOG.info("[{}] No-blade & NaN gate check: ok={}", SCENARIO, noBladeGateVerified);
            });
        } else if (stageTicks == 550) {
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                boolean unequipCleared = !TriRealmEngine.isPreloading(sp.getUUID())
                        && TriRealmEngine.getMirrorChunkPos(sp.getUUID(), Level.NETHER) == null
                        && TriRealmEngine.getMirrorChunkPos(sp.getUUID(), Level.END) == null;
                geckoAndPreloadVerified = geckoAndPreloadVerified && unequipCleared;
                ArtShotSupport.LOG.info("[{}] Tri-Realm unequip preload cleanup check: cleared={} ok={}",
                        SCENARIO, unequipCleared, geckoAndPreloadVerified);
            });
        } else if (stageTicks >= 556 && ArtShotSupport.pendingShots() == 0) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            NirvanaWorldEffects.clearAll();
            CausalOverlayRenderer.clearAll();
            next(Stage.FALSE_WORLD);
        }
    }

    /**
     * v5.0 「假世真界预取身」与「破迷除信剑」实机多镜摄制与核心不变量验收：
     * <ul>
     *   <li>{@code shot-28-pomi-studio}：破迷除信剑 3D 实模（双轨寒铁柄 + 梯形赤红符护手 + 向上飞掠烈焰锋）摄影棚特写；</li>
     *   <li>{@code shot-29-pomi-first-person}：破迷除信剑第一人称持剑 + 两件新道具 128×128 快捷栏图标 + 状态铭牌；</li>
     *   <li>{@code shot-30-pomi-skills}：破迷除信剑借宝万法剑阵 5 剑齐发 + 右键独立挥砍重斩（非蓄力光矛）；</li>
     *   <li>{@code shot-31-false-world-body}：第三人称荧光翡翠绿焰灵躯 + 左绯红假世/撕裂墨缝/右冷蓝碎裂真界视界 + 未来预知残影与环绕预取剑刃；</li>
     *   <li>{@code shot-32-prefetch-extract}：「预取未来。」横向墨片错位剪切转场 + 降临 3D 破迷灵刃因果大爆！</li>
     * </ul>
     */
    private static void tickFalseWorldShowcase(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return;

        // ---- 1) shot-28-pomi-studio: 破迷除信剑 3D 实模摄影棚特写（盔甲架正面+3/4侧影+展示框） ----
        // 先等待三界跃迁后的 ReceivingLevelScreen（"Loading terrain..."）彻底关闭，再开始摄制！
        if (stageTicks == 1 && mc.screen != null) {
            stageTicks = 0;
            return;
        }
        if (stageTicks == 1) {
            NirvanaWorldEffects.clearAll();
            CausalOverlayRenderer.clearAll();
            PrefetchBodyRenderer.clearAll();
            FalseWorldOverlayRenderer.clearAll();
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            clearHands(mc);
            setFov(mc, 46);
            ArtShotSupport.serverCommand(mc, "difficulty peaceful");
            ArtShotSupport.serverCommand(mc, "time set 14000");
            ArtShotSupport.serverCommand(mc, "fill -14 99 -14 14 99 14 minecraft:polished_deepslate");
            ArtShotSupport.serverCommand(mc, "fill -14 100 -14 14 114 14 minecraft:air");
            ArtShotSupport.serverCommand(mc, "fill -14 100 -9 14 114 -9 minecraft:gray_concrete");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.7 6.8 180.0 -3.5");
            server.execute(() -> {
                var lvl = server.overworld();
                // 静默 discard 旧实体，避免 /kill 在摄影棚地面留下发红死亡倒地动画！
                for (Entity old : lvl.getEntities(null, new AABB(-32, 80, -32, 32, 140, 32))) {
                    if (!(old instanceof net.minecraft.world.entity.player.Player)) old.discard();
                }
                // 1) 正面展示盔甲架（直对 +Z 镜头，完美展现镂空双轨钢柄 + 梯形赤红三曲符护手 + 向上飞掠烈焰锋！）
                ArmorStand stand = new ArmorStand(lvl, -0.55, 100.0, 0.5);
                stand.setNoGravity(true);
                stand.setShowArms(true);
                stand.setNoBasePlate(true);
                stand.setYRot(-90.0F);
                stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WanYeItems.poMiBlade()));
                stand.setRightArmPose(new net.minecraft.core.Rotations(-72.0F, 0.0F, 0.0F));
                lvl.addFreshEntity(stand);

                // 2) 侧面 3/4 展示盔甲架（展现立体菱形剑脊与 4 面立体交叉焰片绝非纸片！）
                ArmorStand standSide = new ArmorStand(lvl, 1.55, 100.0, 0.8);
                standSide.setNoGravity(true);
                standSide.setShowArms(true);
                standSide.setNoBasePlate(true);
                standSide.setYRot(-32.0F);
                standSide.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WanYeItems.poMiBlade()));
                standSide.setRightArmPose(new net.minecraft.core.Rotations(-72.0F, 0.0F, 0.0F));
                lvl.addFreshEntity(standSide);

                ItemFrame frame = new ItemFrame(lvl, new BlockPos(-2, 102, -8), net.minecraft.core.Direction.SOUTH);
                frame.setItem(new ItemStack(WanYeItems.poMiBlade()), false);
                lvl.addFreshEntity(frame);
                pomiStudioVerified = stand.getMainHandItem().is(WanYeItems.poMiBlade())
                        && frame.getItem().is(WanYeItems.poMiBlade());
            });
            markServerFence(mc);
        } else if (stageTicks == 18) {
            ArtShotSupport.grab(mc, "shot-28-pomi-studio");

        // ---- 2) shot-29-pomi-first-person: 第一人称持破迷除信剑 + 双新道具热键栏图标 ----
        } else if (stageTicks == 24) {
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            setFov(mc, 70);
            ArtShotSupport.serverCommand(mc, "time set noon");
            ArtShotSupport.serverCommand(mc, "tp @a 5.5 100.0 5.5 140.0 4.0");
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.poMiBlade()));
                sp.getInventory().setItem(1, new ItemStack(WanYeItems.falseWorldSeal()));
                sp.getInventory().setItem(2, new ItemStack(WanYeItems.blade()));
                sp.getInventory().selected = 0;
                sp.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                sp.inventoryMenu.broadcastChanges();
            });
            mc.player.getInventory().selected = 0;
            markServerFence(mc);
        } else if (stageTicks == 38) {
            ArtShotSupport.grab(mc, "shot-29-pomi-first-person");

        // ---- 3) shot-30-pomi-skills: 万法剑阵 + 贯界长锋 +「退！」绿焰螺旋漩涡（3/4 侧仰电影构图，全长尽览！） ----
        } else if (stageTicks == 44) {
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            clearHands(mc);
            setFov(mc, 72);
            ArtShotSupport.serverCommand(mc, "time set 13500");
            ArtShotSupport.serverCommand(mc, "kill @e[type=!player]");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 103.4 13.8 180.0 9.0");
            markServerFence(mc);
        } else if (stageTicks == 52) {
            int pid = mc.player.getId();
            // 展示破迷除信剑全新的独立双段「右键大挥砍」+ 预取未来时间涟漪 + 终极因果倒计时脉动！
            PrefetchBodyRenderer.onEffectPayload(new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_POMI_RIGHT_SLASH, pid,
                    -2.5, 102.2, 6.0, 0.25, 0.0, -0.97, 0.0F, 1.35F));
            PrefetchBodyRenderer.onEffectPayload(new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_POMI_RIGHT_SLASH, pid,
                    2.5, 102.6, 5.2, -0.22, 0.12, -0.97, 1.0F, 1.35F));
            PrefetchBodyRenderer.onEffectPayload(new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_PREFETCH_WORLD_RIPPLE, pid,
                    0.5, 100.2, 1.5, 0.5, 100.2, 1.5, 3.8F, 24.0F));
            PrefetchBodyRenderer.onEffectPayload(new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_CONDEMNED_MARK_PULSE, pid,
                    -3.5, 101.0, 1.0, -3.5, 101.0, 1.0, 0.85F, 14.0F));
        } else if (stageTicks == 58) {
            ArtShotSupport.grab(mc, "shot-30-pomi-skills");

        // ---- 4) shot-31-false-world-body & shot-32-prefetch-extract + 真实服务端隔离/预取/兑现验收 ----
        } else if (stageTicks == 68) {
            NirvanaWorldEffects.clearAll();
            PrefetchBodyRenderer.clearAll();
            mc.options.hideGui = false;
            setFov(mc, 72);
            ArtShotSupport.serverCommand(mc, "difficulty normal");
            ArtShotSupport.serverCommand(mc, "time set 12800");
            ArtShotSupport.serverCommand(mc, "kill @e[type=!player]");
            ArtShotSupport.serverCommand(mc, "fill -16 99 -16 16 99 16 minecraft:polished_deepslate");
            ArtShotSupport.serverCommand(mc, "fill -16 100 -16 16 116 16 minecraft:air");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 6.5 180.0 6.0");
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                FalseWorldEngine.clearAll();
                PoMiBladeItem.clearRuntimeState();
                sp.setGameMode(GameType.SURVIVAL);
                sp.setHealth(sp.getMaxHealth());
                sp.getInventory().clearContent();
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.poMiBlade()));
                sp.getInventory().setItem(1, new ItemStack(WanYeItems.falseWorldSeal()));
                sp.getInventory().selected = 0;
                sp.inventoryMenu.broadcastChanges();
                sp.inventoryMenu.sendAllDataToRemote();
                for (Entity old : lvl.getEntities(null, new AABB(-32, 80, -32, 32, 140, 32))) {
                    if (!(old instanceof net.minecraft.world.entity.player.Player)) old.discard();
                }

                IronGolem g1 = EntityType.IRON_GOLEM.create(lvl);
                if (g1 != null) {
                    g1.moveTo(-2.4, 100.0, -0.8, 25.0F, 0.0F);
                    g1.setNoAi(true);
                    lvl.addFreshEntity(g1);
                    fwGolem1Uuid = g1.getUUID();
                }
                IronGolem g2 = EntityType.IRON_GOLEM.create(lvl);
                if (g2 != null) {
                    g2.moveTo(2.8, 100.0, -1.6, -25.0F, 0.0F);
                    g2.setNoAi(true);
                    lvl.addFreshEntity(g2);
                    fwGolem2Uuid = g2.getUUID();
                }
            });
            ArtShotSupport.serverCommand(mc, "item replace entity @a hotbar.0 with wanyeyouri:po_mi_chu_xin");
            ArtShotSupport.serverCommand(mc, "item replace entity @a hotbar.1 with wanyeyouri:false_world_seal");
            mc.player.getInventory().setItem(0, new ItemStack(WanYeItems.poMiBlade()));
            mc.player.getInventory().setItem(1, new ItemStack(WanYeItems.falseWorldSeal()));
            mc.player.getInventory().selected = 0;
            markServerFence(mc);
        } else if (stageTicks == 78) {
            // 步入假世 → 真实 C2S 包路径检验：伤害隔离 + 投射物生成隔离 + ACTION_POMI_SLASH 烙印（两只铁傀儡现世血量 100% 不掉！）
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TOGGLE_FALSE_WORLD, 0,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, -1));
                int sid = FalseWorldEngine.getActiveSessionId(sp.getUUID());
                float hpBefore = sp.getHealth();
                sp.hurt(lvl.damageSources().generic(), 10.0F);
                boolean blockedDamage = sp.getHealth() >= hpBefore - 0.01F && FalseWorldEngine.isActive(sp);

                // 检验投射物双向隔绝：假世中玩家发射原版箭矢必须被拦截，且火焰弹右键 TNT 不得引爆或消耗火焰弹！
                var arrow = EntityType.ARROW.create(lvl);
                boolean arrowBlocked = false;
                if (arrow != null) {
                    arrow.setOwner(sp);
                    arrow.moveTo(sp.getX(), sp.getEyeY(), sp.getZ(), sp.getYRot(), sp.getXRot());
                    arrowBlocked = !lvl.addFreshEntity(arrow);
                }
                BlockPos tntPos = new BlockPos(4, 100, 6);
                lvl.setBlock(tntPos, Blocks.TNT.defaultBlockState(), 3);
                ItemStack fireCharges = new ItemStack(net.minecraft.world.item.Items.FIRE_CHARGE, 2);
                sp.setItemInHand(InteractionHand.OFF_HAND, fireCharges);
                sp.gameMode.useItemOn(sp, lvl, fireCharges, InteractionHand.OFF_HAND,
                        new net.minecraft.world.phys.BlockHitResult(
                                Vec3.atCenterOf(tntPos), net.minecraft.core.Direction.UP, tntPos, false));
                boolean tntProtected = lvl.getBlockState(tntPos).is(Blocks.TNT) && fireCharges.getCount() == 2;
                sp.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                lvl.setBlock(tntPos, Blocks.AIR.defaultBlockState(), 3);
                arrowBlocked = arrowBlocked && tntProtected;

                // 走真实 ACTION_POMI_RIGHT_SLASH（新右键挥砍）与 ACTION_POMI_SLASH 向两只铁傀儡种下终极因果（零时停减速！）
                Entity e1 = fwGolem1Uuid == null ? null : lvl.getEntity(fwGolem1Uuid);
                Entity e2 = fwGolem2Uuid == null ? null : lvl.getEntity(fwGolem2Uuid);
                Vec3 eye = sp.getEyePosition();
                boolean notTimeStop = true;
                if (e1 instanceof IronGolem g1) {
                    notTimeStop &= (g1.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN) == null);
                    Vec3 aim1 = g1.getBoundingBox().getCenter().subtract(eye).normalize();
                    FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                            NirvanaActionPayload.ACTION_POMI_RIGHT_SLASH, sid,
                            eye.x, eye.y, eye.z, aim1.x, aim1.y, aim1.z));
                }
                if (e2 instanceof IronGolem g2) {
                    notTimeStop &= (g2.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN) == null);
                    PoMiBladeItem.clearRuntimeState();
                    Vec3 aim2 = g2.getBoundingBox().getCenter().subtract(eye).normalize();
                    FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                            NirvanaActionPayload.ACTION_POMI_SLASH, sid,
                            eye.x, eye.y, eye.z, aim2.x, aim2.y, aim2.z));
                }
                boolean zeroLiveLoss = (e1 instanceof IronGolem g1 && g1.isAlive() && g1.getHealth() >= g1.getMaxHealth() - 0.1F)
                        && (e2 instanceof IronGolem g2 && g2.isAlive() && g2.getHealth() >= g2.getMaxHealth() - 0.1F);
                boolean markedOk = FalseWorldEngine.getMarkedBladeCount(sp.getUUID()) >= 2;
                fwIsolationAndExtractVerified = blockedDamage && arrowBlocked && notTimeStop && zeroLiveLoss && markedOk;
                ArtShotSupport.LOG.info("[{}] False World isolation & brand check: blocked={} arrowBlocked={} notTimeStop={} zeroLiveLoss={} marked={}",
                        SCENARIO, blockedDamage, arrowBlocked, notTimeStop, zeroLiveLoss, FalseWorldEngine.getMarkedBladeCount(sp.getUUID()));
            });
            // 切至第三人称俯瞰荧光翡翠绿焰灵躯 + 左右红蓝碎裂真假视界 + 铁傀儡未来残影与环绕破迷灵剑！
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.8 5.2 180.0 12.0");
            markServerFence(mc);
        } else if (stageTicks == 84) {
            // 抓拍入世瞬间「本命神通 · 假世真界预取身」手绘斜切水墨板层 + 颈部疾旋风环（1:1 漫画图 5！）
            ArtShotSupport.grab(mc, "shot-31b-ink-enter");
        } else if (stageTicks == 98) {
            // 待入世板层转场（16 tick）与颈环（18 tick）散去，清晰拍下第三人称手绘灵躯 + 亚像素手撕墨缝分裂视界 + 手持破迷除信剑 + 未来残影与环绕剑刃！
            ArtShotSupport.grab(mc, "shot-31-false-world-body");
        } else if (stageTicks == 104) {
            // 切换正面 3/4 英雄近景特写（微移 2 格远离锚柱，无杂物穿插！）：完整检视手绘灵躯、双瞳、雕塑炎冠与手中炽焰破迷除信剑！
            mc.options.hideGui = true;
            setFov(mc, 52);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.2 3.2 152.0 4.0");
            markServerFence(mc);
        } else if (stageTicks == 112) {
            ArtShotSupport.grab(mc, "shot-31c-spirit-body-hero");
        } else if (stageTicks == 116) {
            mc.options.hideGui = false;
            setFov(mc, 72);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.8 5.2 180.0 12.0");
            markServerFence(mc);
        } else if (stageTicks == 120) {
            // 再次按 H 回归真界：验证两只铁傀儡【非时停击败】——出界瞬间仍存活并进入 50-tick 终极因果倒计时，同时过期旧包全被拒绝！
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                int sid = FalseWorldEngine.getActiveSessionId(sp.getUUID());
                FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TOGGLE_FALSE_WORLD, sid,
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, -1));
                Entity e1 = fwGolem1Uuid == null ? null : lvl.getEntity(fwGolem1Uuid);
                Entity e2 = fwGolem2Uuid == null ? null : lvl.getEntity(fwGolem2Uuid);
                boolean aliveRightAfterExit = (e1 != null && e1.isAlive()) && (e2 != null && e2.isAlive());
                boolean condemnedQueued = FalseWorldEngine.getPendingCondemnedCount(sp.getUUID()) >= 2;
                boolean flightCleaned = !FalseWorldEngine.isActive(sp) && !sp.getAbilities().mayfly;

                // 严格验证过期 sessionId 守卫：退出假世后旧 sid 的 J 与左/右斩包均必须拒绝！
                Pig guardPig = EntityType.PIG.create(lvl);
                boolean staleRejected = false;
                if (guardPig != null) {
                    Vec3 eye = sp.getEyePosition();
                    Vec3 look = sp.getLookAngle().normalize();
                    Vec3 pPos = eye.add(look.scale(4.0));
                    guardPig.moveTo(pPos.x, 100.0, pPos.z, 0.0F, 0.0F);
                    guardPig.setNoAi(true);
                    lvl.addFreshEntity(guardPig);
                    FalseWorldEngine.resetCooldowns(sp.getUUID());
                    PoMiBladeItem.clearRuntimeState();
                    FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                            NirvanaActionPayload.ACTION_PREFETCH_EXTRACT, sid,
                            eye.x, eye.y, eye.z, look.x, look.y, look.z));
                    FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                            NirvanaActionPayload.ACTION_POMI_SLASH, sid,
                            eye.x, eye.y, eye.z, look.x, look.y, look.z));
                    FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                            NirvanaActionPayload.ACTION_POMI_RIGHT_SLASH, sid,
                            eye.x, eye.y, eye.z, look.x, look.y, look.z));
                    staleRejected = guardPig.isAlive() && guardPig.getHealth() >= guardPig.getMaxHealth() - 0.1F;
                    guardPig.discard();
                }

                fwIsolationAndExtractVerified = fwIsolationAndExtractVerified
                        && aliveRightAfterExit && condemnedQueued && flightCleaned && staleRejected;
                ArtShotSupport.LOG.info("[{}] False World exit -> delayed certain-death queue check: aliveAtExit={} queued={} flightCleaned={} staleRejected={} ok={}",
                        SCENARIO, aliveRightAfterExit, condemnedQueued, flightCleaned, staleRejected, fwIsolationAndExtractVerified);
            });
            markServerFence(mc);
        } else if (stageTicks == 126) {
            // 抓拍出界瞬间水墨转场与终极因果倒计时脉动
            ArtShotSupport.grab(mc, "shot-32-prefetch-extract");
        } else if (stageTicks == 180) {
            // 等待 60 tick（超过 CONDEMNED_DELAY_TICKS=50）：核验两只铁傀儡均已被终极因果精准清除！
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                Entity e1 = fwGolem1Uuid == null ? null : lvl.getEntity(fwGolem1Uuid);
                Entity e2 = fwGolem2Uuid == null ? null : lvl.getEntity(fwGolem2Uuid);
                boolean bothCondemnedDead = (e1 == null || !e1.isAlive()) && (e2 == null || !e2.isAlive());
                fwIsolationAndExtractVerified = fwIsolationAndExtractVerified && bothCondemnedDead;
                ArtShotSupport.LOG.info("[{}] False World delayed certain-death settlement (t+60): bothDead={} finalOk={}",
                        SCENARIO, bothCondemnedDead, fwIsolationAndExtractVerified);

                // ---- 4B) 真·预取未来实机验收（世界结果：小麦种子→成熟小麦→面包；自身结果：消毒/熄火+吃肉补饱食+扣回血时长回满血！） ----
                BlockPos farmPos = new BlockPos(0, 99, 2);
                BlockPos wheatPos = new BlockPos(0, 100, 2);
                lvl.setBlock(farmPos, Blocks.FARMLAND.defaultBlockState(), 3);
                lvl.setBlock(wheatPos, Blocks.WHEAT.defaultBlockState(), 3);
                sp.teleportTo(lvl, 0.5, 100.0, 4.5, 180.0F, 26.0F);
                sp.setShiftKeyDown(false);
                FalseWorldEngine.resetCooldowns(sp.getUUID());
                Vec3 eye = sp.getEyePosition();
                // 零龄小麦碰撞盒高度 2/16 格，瞄准底面中心 +0.0625 格确保精确命中幼苗轮廓！
                Vec3 toWheat = Vec3.atBottomCenterOf(wheatPos).add(0.0, 0.0625, 0.0).subtract(eye).normalize();
                // 预取 #1：未熟小麦 → 100% 成熟！
                FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_PREFETCH_EXTRACT, 0,
                        eye.x, eye.y, eye.z, toWheat.x, toWheat.y, toWheat.z));
                boolean matured = lvl.getBlockState(wheatPos).is(Blocks.WHEAT)
                        && ((net.minecraft.world.level.block.CropBlock) Blocks.WHEAT).isMaxAge(lvl.getBlockState(wheatPos));
                // 预取 #2：成熟小麦 → 直接预取成面包进背包！
                FalseWorldEngine.resetCooldowns(sp.getUUID());
                FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_PREFETCH_EXTRACT, 0,
                        eye.x, eye.y, eye.z, toWheat.x, toWheat.y, toWheat.z));
                int breadCount = sp.getInventory().countItem(net.minecraft.world.item.Items.BREAD);
                fwWorldPrefetchOk = matured && breadCount >= 1;

                // 自身预取（潜行 + J）：中毒+着火+半血+饥饿+生命恢复+熟牛排 → 一次性越过负面、吃肉补满饱食、扣回血时长回满血！
                sp.setGameMode(GameType.SURVIVAL);
                sp.getFoodData().setFoodLevel(10);
                sp.getFoodData().setSaturation(0.0F);
                sp.setHealth(8.0F);
                sp.igniteForTicks(80);
                sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 200, 0));
                sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 300, 1));
                sp.getInventory().setItem(3, new ItemStack(net.minecraft.world.item.Items.COOKED_BEEF, 5));
                sp.setShiftKeyDown(true);
                FalseWorldEngine.resetCooldowns(sp.getUUID());
                FalseWorldEngine.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_PREFETCH_EXTRACT, 0,
                        eye.x, eye.y, eye.z, 0.0, 0.0, -1.0));
                sp.setShiftKeyDown(false);
                boolean debuffGone = !sp.hasEffect(net.minecraft.world.effect.MobEffects.POISON) && !sp.isOnFire();
                boolean foodConsumedAndFull = sp.getInventory().countItem(net.minecraft.world.item.Items.COOKED_BEEF) < 5
                        && sp.getFoodData().getFoodLevel() >= 19;
                var regenLeft = sp.getEffect(net.minecraft.world.effect.MobEffects.REGENERATION);
                boolean regenDeducted = regenLeft == null || regenLeft.getDuration() < 300;
                boolean hpFull = sp.getHealth() >= sp.getMaxHealth() - 0.5F;
                fwSelfPrefetchOk = debuffGone && foodConsumedAndFull && regenDeducted && hpFull;
                futurePrefetchVerified = fwWorldPrefetchOk && fwSelfPrefetchOk;
                ArtShotSupport.LOG.info("[{}] Future Prefetch check: matured={} bread={} debuffGone={} foodFull={} regenDeducted={} hp={} ok={}",
                        SCENARIO, matured, breadCount, debuffGone, foodConsumedAndFull, regenDeducted, sp.getHealth(), futurePrefetchVerified);
                lvl.setBlock(wheatPos, Blocks.AIR.defaultBlockState(), 3);
                lvl.setBlock(farmPos, Blocks.SMOOTH_SANDSTONE.defaultBlockState(), 3);
            });
            markServerFence(mc);

        // ---- 5) 假世替死（生存致死 → 40% HP 假世 + 600t 持久冷却）& 三界/溯往双向互斥验收 ----
        } else if (stageTicks == 192) {
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                FalseWorldSavedData.get(server).setCheatDeathReady(sp.getUUID(), 0L);
                sp.setGameMode(GameType.SURVIVAL);
                sp.setHealth(sp.getMaxHealth());
                sp.invulnerableTime = 0;

                // 致命一击：检验假世替死发动（留 40% HP + 切入紧急假世）
                sp.hurt(lvl.damageSources().generic(), 500.0F);
                boolean survivedInFalseWorld = sp.isAlive()
                        && sp.getHealth() >= sp.getMaxHealth() * 0.35F
                        && FalseWorldEngine.isActive(sp);
                long readyTick = FalseWorldSavedData.get(server).getCheatDeathReady(sp.getUUID());
                boolean cooldownPersisted = readyTick > server.overworld().getGameTime();
                fwCheatDeathVerified = survivedInFalseWorld && cooldownPersisted;

                // 检验与三界同观 / 溯往模式的严格双向互斥！
                TriRealmEngine.setActive(sp, true);
                boolean triAbortedFw = !FalseWorldEngine.isActive(sp) && TriRealmEngine.isActive(sp);
                FalseWorldEngine.enterSession(sp, FalseWorldEngine.MAX_DURATION_TICKS, false);
                boolean fwAbortedTri = FalseWorldEngine.isActive(sp) && !TriRealmEngine.isActive(sp);
                TemporalEchoEngine.setPastMode(sp, true);
                boolean pastAbortedFw = !FalseWorldEngine.isActive(sp) && TemporalEchoEngine.isPastModeEnabled(sp.getUUID());
                TemporalEchoEngine.setPastMode(sp, false);
                fwMutexVerified = triAbortedFw && fwAbortedTri && pastAbortedFw && !sp.getAbilities().mayfly;

                ArtShotSupport.LOG.info("[{}] Cheat-death & mutex check: cheatDeath={} (hp={} cdOk={}) mutex={} (tri={} fw={} past={})",
                        SCENARIO, fwCheatDeathVerified, sp.getHealth(), cooldownPersisted,
                        fwMutexVerified, triAbortedFw, fwAbortedTri, pastAbortedFw);

                sp.setGameMode(GameType.CREATIVE);
                FalseWorldEngine.clearAll();
            });
            markServerFence(mc);
        } else if (stageTicks >= 202 && ArtShotSupport.pendingShots() == 0) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            NirvanaWorldEffects.clearAll();
            PrefetchBodyRenderer.clearAll();
            FalseWorldOverlayRenderer.clearAll();
            next(Stage.INFINITE_APOCALYPSE);
        }
    }

    /**
     * v6.0 「暴力与毁灭 · 无穷远」终极实机验收与末日棚拍：
     * <ul>
     *   <li>{@code shot-34-apocalypse-horizon-slash}：左键裂地双浪斩波（160~220 格，实测击碎 112 格处黑曜石壁）；</li>
     *   <li>{@code shot-35-great-sun-caldera}：6.4 格血日天穹 + 48 格脉冲大日焚天阵（实测 36 格因果焚杀凋灵骷髅 + 凌空气化敌方箭矢）；</li>
     *   <li>{@code shot-33-infinite-abyss-1280}：真实长蓄释放「涤空 · 无穷尽」，瞬移 1,280 格至全新未加载区块并验证自动涤空穿底至基岩虚空！</li>
     * </ul>
     */
    private static void tickInfiniteApocalypseShowcase(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return;

        // ---- 1) 左键 160~220 格裂地碎黑曜石重斩 + shot-34 ----
        if (stageTicks == 1) {
            NirvanaWorldEffects.clearAll();
            NirvanaCameraShake.setSuppressed(true);
            ApocalypseOverlayRenderer.clearAll();
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            setFov(mc, 76);
            ArtShotSupport.serverCommand(mc, "difficulty normal");
            ArtShotSupport.serverCommand(mc, "time set 13200");
            ArtShotSupport.serverCommand(mc, "gamemode creative @a");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 102.0 0.5 0.0 4.0");
            equipBlade(mc);
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                AnnihilationScarScheduler.clearAllScars(server);
                sp.getAbilities().mayfly = true;
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.blade()));
                sp.getInventory().selected = 0;
                sp.inventoryMenu.sendAllDataToRemote();
                // 在前方 112 格处筑起厚重黑曜石墙（验证左键 160~220 格裂地斩真正击穿百格外黑曜石！）
                for (int x = -3; x <= 3; x++) {
                    for (int y = 94; y <= 106; y++) {
                        lvl.setBlock(new BlockPos(x, y, 112), Blocks.OBSIDIAN.defaultBlockState(), 3);
                    }
                }
            });
            markServerFence(mc);
        } else if (stageTicks == 14) {
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                NirvanaBladeItem.clearRuntimeState();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_LEFT_SLASH, -1,
                        sp.getX(), sp.getEyeY(), sp.getZ(), 0.0, -0.02, 1.0));
                NirvanaTerrainSculptor.flushAllNow();
                var lvl = server.overworld();
                int broken = 0;
                for (int x = -3; x <= 3; x++) {
                    for (int y = 94; y <= 106; y++) {
                        if (lvl.getBlockState(new BlockPos(x, y, 112)).isAir()) broken++;
                    }
                }
                apocSlashObsidianOk = broken >= 24;
                ArtShotSupport.LOG.info("[{}] Apocalypse left-slash 112m obsidian shatter: broken={}/91 ok={}",
                        SCENARIO, broken, apocSlashObsidianOk);
            });
            markServerFence(mc);
        } else if (stageTicks == 18) {
            ArtShotSupport.grab(mc, "shot-34-apocalypse-horizon-slash");

        // ---- 2) 潜行+右键「此【日】」48 格焚天大日领域 + 敌对投射物凌空气化 + shot-35 ----
        } else if (stageTicks == 28) {
            NirvanaWorldEffects.clearAll();
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            setFov(mc, 86);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 -40.0 180.0 -10.0");
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                // 铺一块深板岩测试广场供 28 格熔岩焦岩圈灼烧展示
                for (int x = -28; x <= 28; x++) {
                    for (int z = -68; z <= -12; z++) {
                        lvl.setBlock(new BlockPos(x, 99, z), Blocks.STONE.defaultBlockState(), 2);
                    }
                }
                var ws = EntityType.WITHER_SKELETON.create(lvl);
                if (ws != null) {
                    ws.moveTo(0.5, 100.0, -76.0, 0.0F, 0.0F); // 距玩家 36 格！
                    ws.setNoAi(true);
                    lvl.addFreshEntity(ws);
                    apocWitherUuid = ws.getUUID();
                }
                var arrow = EntityType.ARROW.create(lvl);
                if (arrow != null) {
                    arrow.moveTo(0.5, 102.0, -56.0, 0.0F, 0.0F); // 距玩家 16 格的无主/敌对箭矢！
                    arrow.setNoGravity(true);
                    lvl.addFreshEntity(arrow);
                    apocArrowUuid = arrow.getUUID();
                }
                NirvanaDomainHandler.activateDomain(sp, 240, true);
                com.wanyeyouri.network.WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_GREAT_SUN, sp.getId(),
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0, 240.0F, 1.0F));
            });
            markServerFence(mc);
        } else if (stageTicks == 44) {
            ArtShotSupport.grab(mc, "shot-35-great-sun-caldera");
            server.execute(() -> {
                var lvl = server.overworld();
                Entity ws = apocWitherUuid == null ? null : lvl.getEntity(apocWitherUuid);
                Entity ar = apocArrowUuid == null ? null : lvl.getEntity(apocArrowUuid);
                boolean mobMelted = ws == null || !ws.isAlive();
                boolean projVaporized = ar == null || !ar.isAlive();
                apocalypse5SkillsPowerVerified = apocSlashObsidianOk && mobMelted && projVaporized;
                ArtShotSupport.LOG.info("[{}] Great Sun Domain 48m check: slashObsidian={} mobMelted36m={} projVaporized={} ok={}",
                        SCENARIO, apocSlashObsidianOk, mobMelted, projVaporized, apocalypse5SkillsPowerVerified);
                var sp = server.getPlayerList().getPlayers().get(0);
                NirvanaDomainHandler.deactivateDomain(sp);
            });
            markServerFence(mc);

        // ---- 3) 真实长蓄释放「涤空 · 无穷尽」→ 瞬移 1,280 格悬崖边验证全新未加载区块自动穿底虚空 + 水印/重建防重放 + shot-33 ----
        } else if (stageTicks == 52) {
            NirvanaWorldEffects.clearAll();
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            setFov(mc, 80);
            apocChargeStartServerTick = -1;
            apocNewScarSeq = 0L;
            apocSuperFired = false;
            apocRemoteReady = false;
            apocRemoteVerifiedDone = false;
            apocRemoteStageTick = 0;
            apocVerifyStageTick = 0;
            ArtShotSupport.serverCommand(mc, "time set noon");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 118.0 200.0 0.0 0.0");
            equipBlade(mc);
            markServerFence(mc);
        } else if (stageTicks == 58) {
            // 同步按住客户端右键 keyUse，防止原版客户端在同步 isUsingItem 后提前发包取消蓄力！
            mc.options.keyUse.setDown(true);
            mc.player.startUsingItem(InteractionHand.MAIN_HAND);
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                AnnihilationScarScheduler.clearAllScars(server);
                sp.getAbilities().mayfly = true;
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.blade()));
                sp.getInventory().selected = 0;
                sp.setShiftKeyDown(false);
                sp.setYRot(0.0F);
                sp.setXRot(0.0F);
                lvl.setBlock(new BlockPos(0, 117, 190), Blocks.STONE.defaultBlockState(), 3);
                WanYeItems.blade().use(lvl, sp, InteractionHand.MAIN_HAND);
                apocChargeStartServerTick = server.getTickCount();
                ArtShotSupport.LOG.info("[{}] Infinite scar charge started at serverTick={} isUsing={}",
                        SCENARIO, apocChargeStartServerTick, sp.isUsingItem());
            });
            markServerFence(mc);
        } else if (!apocSuperFired && stageTicks > 58 && apocChargeStartServerTick >= 0) {
            mc.options.keyUse.setDown(true);
            if (server.getTickCount() - apocChargeStartServerTick >= NirvanaBladeItem.SUPER_CHARGE_TICKS + 4) {
                apocSuperFired = true;
                apocRemoteStageTick = stageTicks;
                mc.options.keyUse.setDown(false);
                mc.player.stopUsingItem();
                server.execute(() -> {
                    var sp = server.getPlayerList().getPlayers().get(0);
                    var lvl = server.overworld();
                    int elapsed = server.getTickCount() - apocChargeStartServerTick;
                    boolean wasUsing = sp.isUsingItem();
                    sp.setYRot(0.0F);
                    sp.setXRot(0.0F);
                    sp.releaseUsingItem();
                    AnnihilationScarScheduler.flushAllNow(server);
                    var scars = InfiniteAnnihilationSavedData.get(lvl).activeScars();
                    apocNewScarSeq = scars.isEmpty() ? 0L : scars.getLast().seq();
                    apocBehindIntactOk = !lvl.getBlockState(new BlockPos(0, 117, 190)).isAir() && apocNewScarSeq > 0L;
                    ArtShotSupport.LOG.info("[{}] Infinite scar cast (serverElapsed={} wasUsing={}): activeScars={} seq={} behindIntact={}",
                            SCENARIO, elapsed, wasUsing, scars.size(), apocNewScarSeq, apocBehindIntactOk);
                });
                markServerFence(mc);
            }
        } else if (apocSuperFired && stageTicks == apocRemoteStageTick + 8) {
            // 瞬移至距施法原点 1,280 格（直线距离 > 2,500 格！）的裂痕焦岩悬崖边缘 (2194, 86, 1480)
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                sp.getAbilities().mayfly = true;
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                // 临时为 9 个内测区块与 1 个外侧参照区块施加加载票，确保云端低算力环境也能稳定晋升 FULL
                int[] testXs = {2136, 2152, 2168};
                int[] testZs = {1480, 1496, 1512};
                for (int tx : testXs) {
                    for (int tz : testZs) {
                        lvl.setChunkForced(tx >> 4, tz >> 4, true);
                    }
                }
                lvl.setChunkForced(2204 >> 4, 1480 >> 4, true);
            });
            ArtShotSupport.serverCommand(mc, "tp @a 2194.0 86.0 1480.0 -46.0 22.0");
            clearHands(mc);
            markServerFence(mc);
        } else if (apocSuperFired && !apocRemoteVerifiedDone && stageTicks >= apocRemoteStageTick + 14) {
            boolean timedOut = stageTicks >= apocRemoteStageTick + 260;
            if (!apocRemoteReady && !timedOut && stageTicks % 2 == 0) {
                server.execute(() -> {
                    var lvl = server.overworld();
                    AnnihilationScarScheduler.flushAllNow(server);
                    int[] testXs = {2136, 2152, 2168};
                    int[] testZs = {1480, 1496, 1512};
                    var att = WanYeAttachments.SCAR_CHUNK_STATE.get();
                    boolean allReady = resolveFullChunk(lvl, 2204 >> 4, 1480 >> 4) != null;
                    for (int tx : testXs) {
                        for (int tz : testZs) {
                            var c = resolveFullChunk(lvl, tx >> 4, tz >> 4);
                            if (c == null || apocNewScarSeq <= 0L || c.getData(att).appliedThroughSeq() < apocNewScarSeq) {
                                allReady = false;
                                break;
                            }
                        }
                        if (!allReady) break;
                    }
                    if (allReady) apocRemoteReady = true;
                });
            } else if (apocRemoteReady || timedOut) {
                apocRemoteVerifiedDone = true;
                apocVerifyStageTick = stageTicks;
                server.execute(() -> {
                    var lvl = server.overworld();
                    AnnihilationScarScheduler.flushAllNow(server);
                    int total = 0, empty = 0, watermarkedChunks = 0;
                    int[] testXs = {2136, 2152, 2168};
                    int[] testZs = {1480, 1496, 1512};
                    int[] testYs = {-64, 0, 48};
                    var att = WanYeAttachments.SCAR_CHUNK_STATE.get();
                    StringBuilder diag = new StringBuilder();
                    for (int tx : testXs) {
                        for (int tz : testZs) {
                            var c = resolveFullChunk(lvl, tx >> 4, tz >> 4);
                            if (c == null) {
                                diag.append('(').append(tx >> 4).append(',').append(tz >> 4).append("=NOT_FULL) ");
                                continue;
                            }
                            long cw = c.getData(att).appliedThroughSeq();
                            if (apocNewScarSeq > 0L && cw >= apocNewScarSeq) {
                                watermarkedChunks++;
                            } else {
                                diag.append('(').append(tx >> 4).append(',').append(tz >> 4).append("=WM:").append(cw).append(") ");
                            }
                            for (int ty : testYs) {
                                total++;
                                if (c.getBlockState(new BlockPos(tx, ty, tz)).isAir()) empty++;
                            }
                        }
                    }
                    var outsideChunk = resolveFullChunk(lvl, 2204 >> 4, 1480 >> 4);
                    boolean outsideIntact = outsideChunk != null
                            && !outsideChunk.getBlockState(new BlockPos(2204, -64, 1480)).isAir();
                    // 仅当地表高于初始机位时抬升机位，避免二次瞬移打断客户端区块网格重建
                    if (outsideChunk != null) {
                        int surfaceY = outsideChunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                                2194 & 15, 1480 & 15);
                        if (surfaceY + 14 > 86) {
                            var sp = server.getPlayerList().getPlayers().get(0);
                            sp.teleportTo(lvl, 2194.0, surfaceY + 14.0, 1480.0, -46.0F, 22.0F);
                        }
                    }
                    var sampleChunk = resolveFullChunk(lvl, 2152 >> 4, 1496 >> 4);
                    long watermark = sampleChunk == null ? 0L : sampleChunk.getData(att).appliedThroughSeq();
                    boolean allWatermarksOk = apocNewScarSeq > 0L && watermarkedChunks == 9;
                    boolean rebuildSafe = false;
                    if (sampleChunk != null) {
                        BlockPos sentinel = new BlockPos(2152, 100, 1496);
                        lvl.setBlock(sentinel, Blocks.COBBLESTONE.defaultBlockState(), 3);
                        AnnihilationScarScheduler.onLoad(new net.neoforged.neoforge.event.level.ChunkEvent.Load(sampleChunk, false));
                        AnnihilationScarScheduler.flushAllNow(server);
                        rebuildSafe = sampleChunk.getBlockState(sentinel).is(Blocks.COBBLESTONE);
                        lvl.setBlock(sentinel, Blocks.AIR.defaultBlockState(), 3);
                    }
                    int activeBeforeClear = InfiniteAnnihilationSavedData.get(lvl).activeScars().size();
                    infiniteScarHorizonVerified = !timedOut && apocRemoteReady && apocBehindIntactOk && activeBeforeClear >= 1
                            && total == 27 && empty == total && outsideIntact && allWatermarksOk && rebuildSafe;
                    ArtShotSupport.LOG.info("[{}] Infinite scar 1,280m cliff-edge check (ready={} timedOut={}): empty={}/{} outsideIntact={} watermarks={}/9(center={}/{}) rebuildSafe={} activeScars={} diag=[{}] ok={}",
                            SCENARIO, apocRemoteReady, timedOut, empty, total, outsideIntact, watermarkedChunks, watermark, apocNewScarSeq, rebuildSafe, activeBeforeClear, diag.toString().trim(), infiniteScarHorizonVerified);
                    // 清理所有临时测试强加载票
                    for (int tx : testXs) {
                        for (int tz : testZs) {
                            lvl.setChunkForced(tx >> 4, tz >> 4, false);
                        }
                    }
                    lvl.setChunkForced(2204 >> 4, 1480 >> 4, false);
                });
                markServerFence(mc);
            }
        } else if (apocRemoteVerifiedDone && stageTicks == apocVerifyStageTick + 28) {
            ArtShotSupport.grab(mc, "shot-33-infinite-abyss-1280");
        } else if (apocRemoteVerifiedDone && stageTicks == apocVerifyStageTick + 34) {
            server.execute(() -> {
                int cleared = AnnihilationScarScheduler.clearAllScars(server);
                boolean cleanAfter = InfiniteAnnihilationSavedData.get(server.overworld()).activeScars().isEmpty();
                infiniteScarHorizonVerified = infiniteScarHorizonVerified && cleared >= 1 && cleanAfter;
                ArtShotSupport.LOG.info("[{}] Infinite scar clear check: cleared={} cleanAfter={} finalOk={}",
                        SCENARIO, cleared, cleanAfter, infiniteScarHorizonVerified);
            });
            markServerFence(mc);

        // ---- 4) v6.1 「全威力 · 36 格通天巨剑」3 阶解封状态机 + 广域黑曜石验证 + shot-36/37 ----
        } else if (apocRemoteVerifiedDone && stageTicks == apocVerifyStageTick + 42) {
            NirvanaWorldEffects.clearAll();
            ApocalypseOverlayRenderer.clearAll();
            titanShotReadyTick = 0;
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            setFov(mc, 100);
            ArtShotSupport.serverCommand(mc, "time set 12800");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 0.5 180.0 -3.0");
            equipBlade(mc);
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                sp.getAbilities().mayfly = true;
                sp.getAbilities().flying = false;
                sp.onUpdateAbilities();
                // 铺一块开阔深板岩高台（无顶部遮挡，供 F5 32 格史诗机位尽览 36 格通天巨剑）
                for (int x = -24; x <= 24; x++) {
                    for (int z = -24; z <= 24; z++) {
                        lvl.setBlock(new BlockPos(x, 99, z), Blocks.SMOOTH_SANDSTONE.defaultBlockState(), 3);
                        lvl.setBlock(new BlockPos(x, 100, z), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
                // 1) 空手发包防伪拦截：空手发送循环包绝不能触发状态变更或异常
                sp.getInventory().setItem(0, ItemStack.EMPTY);
                sp.getInventory().selected = 0;
                NirvanaBladeItem.clearRuntimeState();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE, -1, 0, 100, 0, 0, 0, 1));
                boolean emptyHandSafe = sp.getMainHandItem().isEmpty();
                // 2) 重新装备并验证 0 -> 1 -> 2 -> 0 循环与防刷冷却拦截
                ItemStack blade = new ItemStack(WanYeItems.blade());
                sp.getInventory().setItem(0, blade);
                sp.getInventory().selected = 0;
                int s0 = NirvanaBladeItem.getPowerStage(blade);
                NirvanaBladeItem.clearRuntimeState();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE, -1, 0, 100, 0, 0, 0, 1));
                int s1 = NirvanaBladeItem.getPowerStage(sp.getMainHandItem());
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE, -1, 0, 100, 0, 0, 0, 1));
                boolean rateLimitOk = NirvanaBladeItem.getPowerStage(sp.getMainHandItem()) == 1;
                NirvanaBladeItem.clearRuntimeState();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE, -1, 0, 100, 0, 0, 0, 1));
                int s2 = NirvanaBladeItem.getPowerStage(sp.getMainHandItem());
                NirvanaBladeItem.clearRuntimeState();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE, -1, 0, 100, 0, 0, 0, 1));
                int sWrap = NirvanaBladeItem.getPowerStage(sp.getMainHandItem());
                // 切至 1 阶并清空速率冷却，交由下方真实 C2S 网络包推进至 2 阶（全威力 36 格通天巨剑）
                NirvanaBladeItem.setPowerStage(sp.getMainHandItem(), 1);
                NirvanaBladeItem.clearRuntimeState();
                sp.inventoryMenu.sendAllDataToRemote();
                titanStageCycleOk = emptyHandSafe && rateLimitOk && s0 == 0 && s1 == 1 && s2 == 2 && sWrap == 0;
                ArtShotSupport.LOG.info("[{}] Titan blade 3-stage cycle check: emptySafe={} rateLimit={} s0={} s1={} s2={} wrap={} ok={}",
                        SCENARIO, emptyHandSafe, rateLimitOk, s0, s1, s2, sWrap, titanStageCycleOk);
            });
            markServerFence(mc);
        } else if (apocRemoteVerifiedDone && titanShotReadyTick == 0 && stageTicks >= apocVerifyStageTick + 54) {
            // 必须等待 LevelRenderer 真正完成 (0,99,0) 与 (0,100,0) 所在区块节网格编译（isSectionCompiled）后才触发拍摄，
            // 否则 MC 1.21.1 LevelRenderer 会跳过渲染尚未编译区块节内的玩家本体与 36 格巨剑！
            boolean clientChunkReady = mc.level != null
                    && mc.level.getBlockState(new BlockPos(0, 99, 0)).is(Blocks.POLISHED_DEEPSLATE)
                    && mc.levelRenderer.isSectionCompiled(new BlockPos(0, 99, 0))
                    && mc.levelRenderer.isSectionCompiled(new BlockPos(0, 100, 0))
                    && mc.levelRenderer.isSectionCompiled(new BlockPos(16, 99, 16))
                    && mc.levelRenderer.isSectionCompiled(new BlockPos(-16, 99, -16));
            if (clientChunkReady || stageTicks >= apocVerifyStageTick + 180) {
                titanShotReadyTick = stageTicks;
                NirvanaWorldEffects.clearAll();
                ApocalypseOverlayRenderer.clearAll();
                ArtShotSupport.LOG.info("[{}] Titan arena sections compiled: ready={} waitTicks={}",
                        SCENARIO, clientChunkReady, stageTicks - (apocVerifyStageTick + 42));
                // 通过真实 C2S 网络通道从 1 阶推进到 2 阶（全威力 · 天日真形）！
                com.wanyeyouri.network.WanYeNetworking.sendToServer(new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE, -1, 0, 100, 0, 0, 0, 1));
                BladeScaleController.setInstantStageForShot(2.0F);
            }
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 10) {
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                boolean netPacketOk = NirvanaBladeItem.getPowerStage(sp.getMainHandItem()) == 2;
                titanStageCycleOk = titanStageCycleOk && netPacketOk;
                ArtShotSupport.LOG.info("[{}] Titan C2S network routing check (1 -> 2): stage={} ok={}",
                        SCENARIO, NirvanaBladeItem.getPowerStage(sp.getMainHandItem()), netPacketOk);
            });
            markServerFence(mc);
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 18) {
            // 在开阔深板岩高台与玩家本体完全渲染且挥举动画收势回傲立斜擎巨剑后，抓拍 32 格史诗机位下的 36 格通天巨剑！
            ArtShotSupport.grab(mc, "shot-36-titan-blade-third-person");
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 24) {
            // 切换至第一人称（保留 HUD 徽章核验 B剑形:全威力）+ 实测全威力 2 阶左键横斩击碎 75 格外 46 格宽的超广黑曜石侧翼
            NirvanaWorldEffects.clearAll();
            ApocalypseOverlayRenderer.clearAll();
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            setFov(mc, 76);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 102.0 0.5 0.0 -4.0");
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                for (int y = 101; y <= 104; y++) {
                    lvl.setBlock(new BlockPos(-23, y, 75), Blocks.OBSIDIAN.defaultBlockState(), 3);
                    lvl.setBlock(new BlockPos(23, y, 75), Blocks.OBSIDIAN.defaultBlockState(), 3);
                }
                NirvanaBladeItem.clearRuntimeState();
                NirvanaBladeItem.handleActionPacket(sp, new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_LEFT_SLASH, -1,
                        sp.getX(), sp.getEyeY(), sp.getZ(), 0.0, 0.0, 1.0));
                NirvanaTerrainSculptor.flushAllNow();
                int brokenLeft = 0, brokenRight = 0;
                for (int y = 101; y <= 104; y++) {
                    if (lvl.getBlockState(new BlockPos(-23, y, 75)).isAir()) brokenLeft++;
                    if (lvl.getBlockState(new BlockPos(23, y, 75)).isAir()) brokenRight++;
                }
                titanBladeScaleVerified = titanStageCycleOk && brokenLeft == 4 && brokenRight == 4;
                ArtShotSupport.LOG.info("[{}] Titan Stage-2 ultra-wide flank obsidian shatter (x=±23, z=75): left={}/4 right={}/4 cycleOk={} finalOk={}",
                        SCENARIO, brokenLeft, brokenRight, titanStageCycleOk, titanBladeScaleVerified);
            });
            markServerFence(mc);
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 32) {
            ArtShotSupport.grab(mc, "shot-37-titan-blade-first-person");
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 38) {
            // 抓拍万业右键「刺剑式」GeckoLib 全身弓步水平直刺姿态 + 刺剑爆裂环纹 (shot-38)！
            BladeScaleController.clearShotOverride();
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            setFov(mc, 60);
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                if (sp.getMainHandItem().is(WanYeItems.blade())) {
                    NirvanaBladeItem.setPowerStage(sp.getMainHandItem(), 0);
                    sp.inventoryMenu.broadcastChanges();
                }
            });
            if (mc.player.getMainHandItem().is(WanYeItems.blade())) {
                NirvanaBladeItem.setPowerStage(mc.player.getMainHandItem(), 0);
            }
            BladeScaleController.setInstantStageForShot(0.0F);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 0.5 135.0 0.0");
            PlayerBladeAnimator.triggerAction(mc.player.getId(), PlayerBladeAnimator.ACT_MIRAGE_THRUST, false,
                    mc.level.getGameTime(), 20.0F);
            // 朝 yaw=135°（-0.707, 0, -0.707）前方叠加真实刺剑式突刺环纹与赤金枪芒！
            NirvanaWorldEffects.onPayload(new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_NIRVANA_THRUST, mc.player.getId(),
                    0.5, 101.28, 0.5, -0.707, 0.0, -0.707, 1.35F, 1.0F));
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 43) {
            ArtShotSupport.grab(mc, "shot-38-nirvana-thrust-stance");
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 47) {
            // 抓拍破迷除信剑「右键广域挥砍」GeckoLib 全身旋斩 + 双重赤金弯月弧 (shot-39)！
            BladeScaleController.clearShotOverride();
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.poMiBlade()));
                sp.getInventory().selected = 0;
                sp.inventoryMenu.broadcastChanges();
            });
            mc.player.getInventory().setItem(0, new ItemStack(WanYeItems.poMiBlade()));
            mc.player.getInventory().selected = 0;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            setFov(mc, 72);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 0.5 180.0 4.0");
            PrefetchBodyRenderer.onEffectPayload(new NirvanaEffectPayload(
                    NirvanaEffectPayload.TYPE_POMI_RIGHT_SLASH, mc.player.getId(),
                    0.5, 101.2, 0.5, 0.0, 0.0, -1.0, 0.0F, 1.35F));
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks == titanShotReadyTick + 51) {
            ArtShotSupport.grab(mc, "shot-39-pomi-right-slash");
        } else if (apocRemoteVerifiedDone && titanShotReadyTick > 0 && stageTicks >= titanShotReadyTick + 57 && ArtShotSupport.pendingShots() == 0) {
            mc.options.keyUse.setDown(false);
            BladeScaleController.clearShotOverride();
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                if (sp.getMainHandItem().is(WanYeItems.blade())) {
                    NirvanaBladeItem.setPowerStage(sp.getMainHandItem(), 0);
                }
            });
            NirvanaWorldEffects.clearAll();
            next(Stage.CHANG_SHI_MING_ZI);
        }
    }

    /**
     * 常世万法仙君 · 「常世明子」&「三真明子剑（68 格门钉巨刃）」全流程实机摄制与机制验收：
     * <ul>
     *   <li>{@code shot-40-mingzi-sacred-tree-armored-steve}：穿戴全套下界合金/钻石盔甲的史蒂夫展开 9.2 格高青焰洒金黑墨神树、树底绯红日轮、盔甲燃烧仙袍、树冠黑蚀金环与白青金瞳元神史蒂夫！</li>
     *   <li>{@code shot-41-mingzi-branch-beggar-bowl}：燃枝借法——将三真明子剑挂上燃烧青焰枝桠，金青因果光弧跨世投射点化副手乞丐破木碗，并用破木碗一击击败铁傀儡！</li>
     *   <li>{@code shot-42-mingzi-sword-first-person}：第一人称手持「三真明子剑」巍峨水墨宝塔剑柄与青云因果切面 + 仙君 HUD 铭牌！</li>
     *   <li>{@code shot-43-mingzi-68m-doornail-colossal}：跨三千年天降 68 格通天「万业尸仙的门钉」巨刃 + 48 格墨边青云漩涡 + 施法者当世悬柄 + 因果律分形雷罚同框史诗全景！</li>
     * </ul>
     */
    private static void tickChangShiMingZiShowcase(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) return;

        if (stageTicks == 1) {
            NirvanaWorldEffects.clearAll();
            com.wanyeyouri.client.ChangShiMingZiRenderer.clearAll();
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            setFov(mc, 74);
            ArtShotSupport.serverCommand(mc, "gamerule announceAdvancements false");
            ArtShotSupport.serverCommand(mc, "time set 12820");
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 0.5 180.0 -12.0");
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                com.wanyeyouri.mingzi.ChangShiMingZiEngine.clearAll();
                // 清空周围残留测试实体，铺设深板岩仙君论道台
                for (Entity old : lvl.getEntities(null, new AABB(-48, 80, -48, 64, 180, 96))) {
                    if (!(old instanceof net.minecraft.world.entity.player.Player)) old.discard();
                }
                for (int x = -46; x <= 46; x++) {
                    for (int z = -46; z <= 56; z++) {
                        lvl.setBlock(new BlockPos(x, 99, z), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
                        lvl.setBlock(new BlockPos(x, 100, z), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
                // 给史蒂夫穿上全套钻石胸甲/护腿/靴子（头部保留史蒂夫脸庞与道冠呼应，检验盔甲上的燃烧青焰枝桠与素白鎏金仙袍覆层！）
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.GOLDEN_HELMET));
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new ItemStack(net.minecraft.world.item.Items.DIAMOND_LEGGINGS));
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));

                // 主手拿三真明子剑，副手拿一只最普通的「乞丐破木碗 (minecraft:bowl)」，快捷栏放常世明子法印与破迷剑
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.sanZhenMingZiJian()));
                sp.getInventory().setItem(1, new ItemStack(WanYeItems.changShiMingZi()));
                sp.getInventory().setItem(2, new ItemStack(WanYeItems.poMiBlade()));
                sp.getInventory().setItem(3, new ItemStack(WanYeItems.blade()));
                sp.getInventory().selected = 0;
                sp.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(net.minecraft.world.item.Items.BOWL));

                // 开启本命神通「常世明子」并开启背后三真法符阵半显剑柄威慑态！
                boolean entered = com.wanyeyouri.mingzi.ChangShiMingZiEngine.activateSession(sp, 1200);
                com.wanyeyouri.mingzi.ChangShiMingZiEngine.toggleSwordDeterrence(sp);

                // 切生存模式实测「元神依附 · 肉身因果剥离」：对肉身施加 500 点致命重击（模拟岁远传首术重击补刀），必须毫发无损！
                sp.setGameMode(GameType.SURVIVAL);
                sp.setHealth(sp.getMaxHealth());
                float hpBefore = sp.getHealth();
                sp.hurt(lvl.damageSources().generic(), 500.0F);
                boolean survivedBeheading = sp.isAlive() && sp.getHealth() >= hpBefore - 0.01F;
                sp.setGameMode(GameType.CREATIVE);

                mingZiAstralDetachmentVerified = entered && survivedBeheading
                        && com.wanyeyouri.mingzi.ChangShiMingZiEngine.getBranchRelicCount(sp.getUUID()) >= 4;
                sp.inventoryMenu.sendAllDataToRemote();
                ArtShotSupport.LOG.info("[{}] ChangShiMingZi astral detachment check: entered={} survived500Dmg={} branchRelics={} ok={}",
                        SCENARIO, entered, survivedBeheading,
                        com.wanyeyouri.mingzi.ChangShiMingZiEngine.getBranchRelicCount(sp.getUUID()),
                        mingZiAstralDetachmentVerified);
            });
            markServerFence(mc);
        } else if (stageTicks == 18) {
            // 抓拍正面全景：穿钻石金盔甲的史蒂夫立于绯红日轮与青焰莲座前，身后 9.2 格洒金黑墨青焰神树怒放，
            // 枝头悬浮流光法宝，树冠黑蚀金环前悬浮白青金瞳元神史蒂夫！
            ArtShotSupport.grab(mc, "shot-40-mingzi-sacred-tree-armored-steve");
        } else if (stageTicks == 24) {
            // 实测「燃枝借法 · 跨六千年时间线法宝投射」：把法宝挂上燃烧青焰枝桠 -> 点化副手乞丐破木碗 -> 破木碗一击击败满血铁傀儡！
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            setFov(mc, 74);
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 0.5 156.0 -10.0");
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                IronGolem golem = EntityType.IRON_GOLEM.create(lvl);
                if (golem != null) {
                    golem.moveTo(0.5, 100.0, 4.2, 180.0F, 0.0F);
                    golem.setNoAi(true);
                    lvl.addFreshEntity(golem);
                    mingZiBowlGolemUuid = golem.getUUID();
                }
                boolean projected = com.wanyeyouri.mingzi.ChangShiMingZiEngine.projectTreasureOntoTimeline(sp);
                ItemStack offBowl = sp.getOffhandItem();
                boolean bowlTransformed = offBowl.is(net.minecraft.world.item.Items.BOWL)
                        && com.wanyeyouri.mingzi.ChangShiMingZiEngine.isProjectedTreasure(offBowl);
                // 将点化后的「常世投射 · 碗」换到主手，直接平 A 满血 100 HP 铁傀儡！
                sp.setItemInHand(InteractionHand.MAIN_HAND, offBowl.copy());
                sp.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(WanYeItems.sanZhenMingZiJian()));
                Entity gEnt = mingZiBowlGolemUuid == null ? null : lvl.getEntity(mingZiBowlGolemUuid);
                boolean golemOneShot = false;
                if (gEnt instanceof IronGolem ig) {
                    sp.attack(ig);
                    golemOneShot = !ig.isAlive() || ig.getHealth() <= 0.01F;
                }
                mingZiBeggarBowlProjectionVerified = projected && bowlTransformed && golemOneShot;
                sp.inventoryMenu.sendAllDataToRemote();
                ArtShotSupport.LOG.info("[{}] ChangShiMingZi beggar bowl projection check: projected={} bowlTransformed={} golemOneShot={} ok={}",
                        SCENARIO, projected, bowlTransformed, golemOneShot, mingZiBeggarBowlProjectionVerified);
            });
            markServerFence(mc);
        } else if (stageTicks >= 26 && stageTicks <= 30) {
            mc.getToasts().clear();
        } else if (stageTicks == 31) {
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            ArtShotSupport.grab(mc, "shot-41-mingzi-branch-beggar-bowl");
        } else if (stageTicks == 37) {
            // 切换第一人称静持「三真明子剑」宝塔悬柄 + 青云切面 + 仙君快捷栏双新图标特写！
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            setFov(mc, 72);
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                ItemStack bowl = sp.getMainHandItem().copy();
                sp.getInventory().setItem(0, new ItemStack(WanYeItems.sanZhenMingZiJian()));
                sp.getInventory().setItem(1, new ItemStack(WanYeItems.changShiMingZi()));
                sp.getInventory().setItem(2, bowl);
                sp.getInventory().selected = 0;
                sp.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                sp.inventoryMenu.sendAllDataToRemote();
            });
            ArtShotSupport.serverCommand(mc, "tp @a 0.5 100.0 0.5 0.0 -6.0");
            markServerFence(mc);
        } else if (stageTicks == 52) {
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            ArtShotSupport.grab(mc, "shot-42-mingzi-sword-first-person");
        } else if (stageTicks == 58) {
            // 终极重头戏：三真明子剑 · 跨三千年天降 68 格「万业尸仙的门钉」巨刃！
            // 在前方 z=30 处召唤一只手持不死图腾的强化铁傀儡模拟具有免死复原能力的宿敌，直接发动跨时空落剑一击镇伏！
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            setFov(mc, 86);
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                var lvl = server.overworld();
                IronGolem boss = EntityType.IRON_GOLEM.create(lvl);
                if (boss != null) {
                    boss.moveTo(0.5, 100.0, 30.5, 180.0F, 0.0F);
                    boss.setNoAi(true);
                    boss.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
                    boss.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
                    lvl.addFreshEntity(boss);
                    mingZiDoorNailTargetUuid = boss.getUUID();
                }
                sp.teleportTo(lvl, 0.5, 100.0, -8.5, 0.0F, -18.0F);
                Vec3 impact = com.wanyeyouri.mingzi.ChangShiMingZiEngine.executeDoorNailStrike(
                        sp, -1, new Vec3(0.5, 101.6, -8.5), new Vec3(0.0, -0.25, 0.968).normalize());
                Entity after = mingZiDoorNailTargetUuid == null ? null : lvl.getEntity(mingZiDoorNailTargetUuid);
                boolean totemBypassedAndSlain = (after instanceof net.minecraft.world.entity.LivingEntity le) && (!le.isAlive() || le.getHealth() <= 0.01F);
                var sess = com.wanyeyouri.mingzi.ChangShiMingZiEngine.getSession(sp.getUUID());
                boolean tankedPenalty = sess != null && sess.causalPenaltiesTanked >= 2 && sp.isAlive();
                mingZiDoorNailColossalVerified = totemBypassedAndSlain && tankedPenalty && impact.z > 20.0;
                ArtShotSupport.LOG.info("[{}] SanZhenMingZi 68m Door-Nail check: slainWithTotems={} tankedPenalty={} impact={} ok={}",
                        SCENARIO, totemBypassedAndSlain, tankedPenalty, impact, mingZiDoorNailColossalVerified);
            });
            // 将镜头拉到侧后方仰视广角机位 (-14.5, 103.5, -16.5)，把施法者悬柄、青焰神树与远处 68 格通天门钉巨刃+48格青云漩涡+雷罚同框尽收眼底！
            CausalOverlayRenderer.clearAll();
            ApocalypseOverlayRenderer.clearAll();
            ArtShotSupport.serverCommand(mc, "tp @a -22.5 106.0 -26.5 -24.0 -26.0");
            markServerFence(mc);
        } else if (stageTicks == 68) {
            ArtShotSupport.grab(mc, "shot-43-mingzi-68m-doornail-colossal");
        } else if (stageTicks >= 76 && ArtShotSupport.pendingShots() == 0) {
            server.execute(() -> {
                var sp = server.getPlayerList().getPlayers().get(0);
                com.wanyeyouri.mingzi.ChangShiMingZiEngine.clearAll();
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, ItemStack.EMPTY);
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, ItemStack.EMPTY);
                sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, ItemStack.EMPTY);
            });
            com.wanyeyouri.client.ChangShiMingZiRenderer.clearAll();
            NirvanaCameraShake.setSuppressed(false);
            next(Stage.VERIFY);
        }
    }

    private static net.minecraft.world.level.chunk.LevelChunk resolveFullChunk(net.minecraft.server.level.ServerLevel lvl, int cx, int cz) {
        var holder = lvl.getChunkSource().chunkMap.getVisibleChunkIfPresent(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
        if (holder == null || holder.currentlyLoading != null
                || !holder.getFullStatus().isOrAfter(net.minecraft.server.level.FullChunkStatus.FULL)) {
            return null;
        }
        return holder.getChunkIfPresent(net.minecraft.world.level.chunk.status.ChunkStatus.FULL) instanceof net.minecraft.world.level.chunk.LevelChunk lc ? lc : null;
    }
}
