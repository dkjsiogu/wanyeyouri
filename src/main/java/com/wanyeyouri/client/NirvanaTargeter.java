package com.wanyeyouri.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaSkillProfile;
import com.wanyeyouri.item.PoMiBladeItem;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.TemporalEchoPayload.PastEchoEntry;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

/**
 * 「万业蜃楼」现世/过去精准双态索敌器 + 零延迟直觉快捷键总控器（V 地形 · G 斩过去 · N 三界 · Alt/中键秒传）。
 *
 * <p>在「斩过去（G）」模式下：屏蔽对现世方块的破坏与对现世生灵的误伤，
 * 左键与右键轻点均直接携带精准锁定的 {@code lockedPastEcho.entityUuid()}，做到指哪斩哪、零误伤大片！</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaTargeter {
    public static final double LOCK_RANGE = NirvanaSkillProfile.MIRAGE_LOCK_RANGE;
    private static final double MIN_DOT = Math.cos(Math.toRadians(13.5D));
    private static final double PAST_MIN_DOT = Math.cos(Math.toRadians(18.0D));

    @Nullable
    private static Entity lockedTarget = null;
    private static int lockedTargetId = -1;
    private static float lockProgress = 0.0F;

    @Nullable
    private static PastEchoEntry lockedPastEcho = null;
    @Nullable
    private static UUID lockedPastUuid = null;
    private static float pastLockProgress = 0.0F;

    private static long lastLeftPacketTick = -100L;
    private static long lastPoMiLeftTick = -100L;
    private static long lastPoMiRightTick = -100L;
    private static int localPoMiRightStep = 0;
    private static boolean awaitCursorKeyRelease;

    private NirvanaTargeter() {
    }

    @Nullable
    public static Entity getLockedTarget() {
        return lockedTarget;
    }

    public static int getLockedTargetId() {
        return lockedTarget != null && lockedTarget.isAlive() ? lockedTarget.getId() : -1;
    }

    public static float getLockProgress() {
        return lockProgress;
    }

    @Nullable
    public static PastEchoEntry getLockedPastEcho() {
        return lockedPastEcho;
    }

    public static float getPastLockProgress() {
        return pastLockProgress;
    }

    public static void forcePreviewLock(@Nullable Entity entity, float progress) {
        lockedTarget = entity;
        lockedTargetId = entity != null ? entity.getId() : -1;
        lockProgress = progress;
    }

    public static void forcePreviewPastLock(@Nullable PastEchoEntry entry, float progress) {
        lockedPastEcho = entry;
        lockedPastUuid = entry != null ? entry.entityUuid() : null;
        pastLockProgress = progress;
    }

    /** 客户端短按右键松手时触发「万业蜃楼」（斩过去模式下精准携带锁定残影 UUID！）。 */
    public static void dispatchMirageStrike(LocalPlayer player) {
        if (player == null) return;
        updateLocks(player);
        boolean pastMode = TemporalEchoRenderer.isPastModeEnabled();
        int tid = pastMode ? -1 : getLockedTargetId();
        UUID echoId = (pastMode && lockedPastEcho != null) ? lockedPastEcho.entityUuid() : null;
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        if (pastMode && lockedPastEcho != null) {
            Vec3 center = new Vec3(lockedPastEcho.echoX(), lockedPastEcho.echoY() + lockedPastEcho.height() * 0.52, lockedPastEcho.echoZ());
            Vec3 to = center.subtract(eye);
            if (to.lengthSqr() > 0.04) look = to.normalize();
        }
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                NirvanaActionPayload.ACTION_MIRAGE_STRIKE, tid,
                eye.x, eye.y, eye.z, look.x, look.y, look.z, echoId));
    }

    /** 客户端右键「破迷除信剑」触发独立「右键挥砍动作」（双段广域挥砍，零蓄力延迟！）。 */
    public static void dispatchPoMiRightSlash(LocalPlayer player) {
        if (player == null || player.level() == null) return;
        long now = player.level().getGameTime();
        long delta = now - lastPoMiRightTick;
        if (delta >= 0L && delta < PoMiBladeItem.RIGHT_SLASH_COOLDOWN_TICKS) return;
        lastPoMiRightTick = now;
        int step = (delta < 0L || delta > 34L) ? 0 : (localPoMiRightStep ^ 1);
        localPoMiRightStep = step;
        PoMiFirstPersonAnimator.triggerRightSlash(step, now);
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                NirvanaActionPayload.ACTION_POMI_RIGHT_SLASH, PrefetchBodyRenderer.getLocalSessionId(),
                eye.x, eye.y, eye.z, look.x, look.y, look.z));
    }

    /** 客户端右键/潜行右键「假世真界预取身」法印时携带当前观测 sessionId 统一走 H/J 会话绑定通道。 */
    public static void dispatchSealUse(LocalPlayer player, boolean sneaking) {
        if (player == null) return;
        sendSimpleAction(player,
                sneaking ? NirvanaActionPayload.ACTION_PREFETCH_EXTRACT : NirvanaActionPayload.ACTION_TOGGLE_FALSE_WORLD,
                PrefetchBodyRenderer.getLocalSessionId());
    }

    public static void dispatchMingZiSealUse(LocalPlayer player, boolean sneaking) {
        if (player == null) return;
        sendSimpleAction(player, sneaking
                ? NirvanaActionPayload.ACTION_MINGZI_PROJECT_TREASURE
                : NirvanaActionPayload.ACTION_TOGGLE_CHANG_SHI_MING_ZI);
    }

    public static void dispatchMingZiProject(LocalPlayer player) {
        if (player == null) return;
        sendSimpleAction(player, NirvanaActionPayload.ACTION_MINGZI_PROJECT_TREASURE);
    }

    public static void dispatchMingZiDeterrence(LocalPlayer player) {
        if (player == null) return;
        sendSimpleAction(player, NirvanaActionPayload.ACTION_MINGZI_SWORD_DETERRENCE);
    }

    public static void dispatchMingZiDoorNail(LocalPlayer player) {
        if (player == null) return;
        updatePresentEntityLock(player);
        sendSimpleAction(player, NirvanaActionPayload.ACTION_MINGZI_DOORNAIL_STRIKE, getLockedTargetId());
    }

    @SubscribeEvent
    public static void onLeftClickEmpty(PlayerInteractEvent.LeftClickEmpty event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getItemStack().is(WanYeItems.blade())) {
            fireLeftSlashPacket();
        } else if (event.getItemStack().is(WanYeItems.poMiBlade())) {
            firePoMiSlashPacket();
        }
    }

    /** Intercept Past & False-World attacks before the multiplayer game mode sends a live melee/mining packet. */
    @SubscribeEvent
    public static void onAttackInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        boolean holdingPoMi = player.getMainHandItem().is(WanYeItems.poMiBlade())
                || player.getOffhandItem().is(WanYeItems.poMiBlade());
        if (holdingPoMi) {
            if (PrefetchBodyRenderer.isLocalActive()) {
                event.setCanceled(true);
                event.setSwingHand(true);
                firePoMiSlashPacket();
                return;
            }
            if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) {
                firePoMiSlashPacket();
            }
            return;
        }

        if (PrefetchBodyRenderer.isLocalActive()) {
            // 假世因果隔绝中禁止用普通武器或万业有日直接造成现世接触伤害
            if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) {
                event.setCanceled(true);
            }
            return;
        }

        if (!TemporalEchoRenderer.isPastModeEnabled()) return;
        if (!(player.getMainHandItem().is(WanYeItems.blade())
                || player.getOffhandItem().is(WanYeItems.blade()))) return;
        event.setCanceled(true);
        event.setSwingHand(true);
        fireLeftSlashPacket();
    }

    private static void firePoMiSlashPacket() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        long now = mc.level.getGameTime();
        long delta = now - lastPoMiLeftTick;
        if (delta >= 0L && delta <= 2L) return;
        lastPoMiLeftTick = now;
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        // 携带当前假世 sessionId（0=真界，>0=假世），服务端严格核验防假世斩击超时后误转为真界活伤！
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                NirvanaActionPayload.ACTION_POMI_SLASH, PrefetchBodyRenderer.getLocalSessionId(),
                eye.x, eye.y, eye.z, look.x, look.y, look.z));
    }

    private static void fireLeftSlashPacket() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        long now = mc.level.getGameTime();
        long delta = now - lastLeftPacketTick;
        if (delta >= 0L && delta <= 2L) return;
        lastLeftPacketTick = now;

        boolean pastMode = TemporalEchoRenderer.isPastModeEnabled();
        UUID echoId = (pastMode && lockedPastEcho != null) ? lockedPastEcho.entityUuid() : null;
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        if (pastMode && lockedPastEcho != null) {
            Vec3 center = new Vec3(lockedPastEcho.echoX(), lockedPastEcho.echoY() + lockedPastEcho.height() * 0.52, lockedPastEcho.echoZ());
            Vec3 to = center.subtract(eye);
            if (to.lengthSqr() > 0.04) look = to.normalize();
        }
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                NirvanaActionPayload.ACTION_LEFT_SLASH, pastMode ? -1 : getLockedTargetId(),
                eye.x, eye.y, eye.z, look.x, look.y, look.z, echoId));
    }

    /** 三界同观开启时，鼠标中键一键释放光标点选左右世界无延迟秒传！ */
    @SubscribeEvent
    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_MIDDLE || event.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (!TriRealmViewportRenderer.isActive()) return;
        event.setCanceled(true);
        boolean middleBound = WanYeClient.TRIREALM_CURSOR_KEY.matchesMouse(event.getButton()) && isCursorKeyDown(mc);
        mc.setScreen(new TriRealmLeapScreen(middleBound));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = 0.0F;
            lockedPastEcho = null;
            lockedPastUuid = null;
            pastLockProgress = 0.0F;
            lastLeftPacketTick = -100L;
            lastPoMiLeftTick = -100L;
            awaitCursorKeyRelease = false;
            BladeFirstPersonAnimator.resetState();
            PoMiFirstPersonAnimator.resetState();
            return;
        }
        if (mc.isPaused()) {
            return;
        }

        boolean cursorDown = isCursorKeyDown(mc);
        if (!cursorDown) awaitCursorKeyRelease = false;
        if (TriRealmViewportRenderer.isActive() && mc.screen == null && cursorDown && !awaitCursorKeyRelease) {
            mc.setScreen(new TriRealmLeapScreen(true));
            return;
        }

        // H / J「假世真界预取身」快捷键：手持破迷除信剑、或背包携带假世真界预取身法印、或正处于假世中随时可按！
        boolean fwEligible = PrefetchBodyRenderer.isLocalActive() || hasFalseWorldEligibility(player);
        while (WanYeClient.TOGGLE_FALSE_WORLD_KEY.consumeClick()) {
            if (fwEligible) {
                sendSimpleAction(player, NirvanaActionPayload.ACTION_TOGGLE_FALSE_WORLD,
                        PrefetchBodyRenderer.getLocalSessionId());
            }
        }
        while (WanYeClient.PREFETCH_EXTRACT_KEY.consumeClick()) {
            if (fwEligible) {
                sendSimpleAction(player, NirvanaActionPayload.ACTION_PREFETCH_EXTRACT,
                        PrefetchBodyRenderer.getLocalSessionId());
            }
        }

        boolean mzEligible = ChangShiMingZiRenderer.isLocalActive() || hasMingZiEligibility(player);
        while (WanYeClient.TOGGLE_MINGZI_KEY.consumeClick()) {
            if (mzEligible) {
                sendSimpleAction(player, NirvanaActionPayload.ACTION_TOGGLE_CHANG_SHI_MING_ZI);
            }
        }
        while (WanYeClient.MINGZI_PROJECT_KEY.consumeClick()) {
            if (mzEligible) {
                sendSimpleAction(player, NirvanaActionPayload.ACTION_MINGZI_PROJECT_TREASURE);
            }
        }

        boolean holding = player.getMainHandItem().is(WanYeItems.blade())
                || player.getOffhandItem().is(WanYeItems.blade());
        boolean holdingPoMi = player.getMainHandItem().is(WanYeItems.poMiBlade())
                || player.getOffhandItem().is(WanYeItems.poMiBlade());

        if (!holding) {
            while (WanYeClient.TOGGLE_TERRAIN_KEY.consumeClick()) {}
            while (WanYeClient.CYCLE_POWER_SCALE_KEY.consumeClick()) {}
            while (WanYeClient.TOGGLE_PAST_KEY.consumeClick()) {
                if (TemporalEchoRenderer.isPastModeEnabled()) {
                    sendSimpleAction(player, NirvanaActionPayload.ACTION_TOGGLE_PAST_MODE);
                }
            }
            while (WanYeClient.TOGGLE_TRIREALM_KEY.consumeClick()) {
                if (TriRealmViewportRenderer.isActive()) {
                    sendSimpleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TRIREALM);
                }
            }
            boolean holdingMingZiSword = player.getMainHandItem().is(WanYeItems.sanZhenMingZiJian())
                    || player.getOffhandItem().is(WanYeItems.sanZhenMingZiJian());
            if (holdingPoMi || holdingMingZiSword) {
                lockedPastEcho = null;
                lockedPastUuid = null;
                pastLockProgress = Math.max(0.0F, pastLockProgress - 0.25F);
                updatePresentEntityLock(player);
                return;
            }
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = Math.max(0.0F, lockProgress - 0.25F);
            lockedPastEcho = null;
            lockedPastUuid = null;
            pastLockProgress = Math.max(0.0F, pastLockProgress - 0.25F);
            return;
        }

        // 干脆直觉快捷键：V（地形开关）/ G（斩过去视界）/ N（三界同观）/ B（3 阶全威力巨剑形态）
        while (WanYeClient.TOGGLE_TERRAIN_KEY.consumeClick()) {
            sendSimpleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TERRAIN);
        }
        while (WanYeClient.TOGGLE_PAST_KEY.consumeClick()) {
            sendSimpleAction(player, NirvanaActionPayload.ACTION_TOGGLE_PAST_MODE);
        }
        while (WanYeClient.TOGGLE_TRIREALM_KEY.consumeClick()) {
            sendSimpleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TRIREALM);
        }
        while (WanYeClient.CYCLE_POWER_SCALE_KEY.consumeClick()) {
            sendSimpleAction(player, NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE);
        }
        updateLocks(player);
    }

    private static void sendSimpleAction(LocalPlayer player, byte actionType) {
        sendSimpleAction(player, actionType, -1);
    }

    private static void sendSimpleAction(LocalPlayer player, byte actionType, int targetOrSessionId) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                actionType, targetOrSessionId, eye.x, eye.y, eye.z, look.x, look.y, look.z));
    }

    private static boolean hasMingZiEligibility(LocalPlayer player) {
        if (player.getMainHandItem().is(WanYeItems.changShiMingZi())
                || player.getOffhandItem().is(WanYeItems.changShiMingZi())
                || player.getMainHandItem().is(WanYeItems.sanZhenMingZiJian())
                || player.getOffhandItem().is(WanYeItems.sanZhenMingZiJian())) {
            return true;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var st = player.getInventory().getItem(i);
            if (st.is(WanYeItems.changShiMingZi()) || st.is(WanYeItems.sanZhenMingZiJian())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasFalseWorldEligibility(LocalPlayer player) {
        if (player.getMainHandItem().is(WanYeItems.poMiBlade())
                || player.getOffhandItem().is(WanYeItems.poMiBlade())
                || player.getMainHandItem().is(WanYeItems.falseWorldSeal())
                || player.getOffhandItem().is(WanYeItems.falseWorldSeal())) {
            return true;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(WanYeItems.falseWorldSeal())) {
                return true;
            }
        }
        return false;
    }

    static void latchCursorKeyOnClose(Minecraft mc) {
        awaitCursorKeyRelease = isCursorKeyDown(mc);
    }

    static boolean isCursorKeyDown(Minecraft mc) {
        var binding = WanYeClient.TRIREALM_CURSOR_KEY;
        if (binding.isUnbound() || !binding.getKeyModifier().isActive(KeyConflictContext.UNIVERSAL)) return false;
        long win = mc.getWindow().getWindow();
        InputConstants.Key key = binding.getKey();
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return InputConstants.isKeyDown(win, key.getValue());
        }
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(win, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return false;
    }

    private static void updateLocks(LocalPlayer player) {
        if (TemporalEchoRenderer.isPastModeEnabled()) {
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = Math.max(0.0F, lockProgress - 0.25F);
            updatePastEchoLock(player);
        } else {
            lockedPastEcho = null;
            lockedPastUuid = null;
            pastLockProgress = Math.max(0.0F, pastLockProgress - 0.25F);
            updatePresentEntityLock(player);
        }
    }

    private static void updatePastEchoLock(LocalPlayer player) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();

        PastEchoEntry best = null;
        double bestScore = Double.MAX_VALUE;
        for (PastEchoEntry e : TemporalEchoRenderer.getCurrentEchoes()) {
            Vec3 center = new Vec3(e.echoX(), e.echoY() + e.height() * 0.52, e.echoZ());
            Vec3 to = center.subtract(eye);
            double dist = to.length();
            if (dist < 1.0 || dist > 72.0) continue;
            double dot = to.scale(1.0 / dist).dot(look);
            if (dot < PAST_MIN_DOT) continue;
            double causalBonus = e.hasUndoableActions() ? -1.8 : 0.0;
            double score = (1.0 - dot) * 85.0 + dist * 0.025 + causalBonus;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }

        if (best != null) {
            if (!best.entityUuid().equals(lockedPastUuid)) {
                lockedPastUuid = best.entityUuid();
                pastLockProgress = 0.32F;
            } else {
                pastLockProgress = Math.min(1.0F, pastLockProgress + 0.18F);
            }
            lockedPastEcho = best;
        } else {
            lockedPastEcho = null;
            lockedPastUuid = null;
            pastLockProgress = Math.max(0.0F, pastLockProgress - 0.24F);
        }
    }

    private static void updatePresentEntityLock(LocalPlayer player) {
        ClientLevel level = player.clientLevel;
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();

        Entity best = null;
        double bestScore = Double.MAX_VALUE;

        for (Entity raw : level.entitiesForRendering()) {
            if (!isLockableCandidate(raw, player)) continue;
            Entity cand = raw;
            if (raw instanceof PartEntity<?> part && part.getParent() != null) {
                cand = part.getParent();
            }
            Vec3 center = cand.getBoundingBox().getCenter();
            Vec3 to = center.subtract(eye);
            double dist = to.length();
            if (dist < 1.2D || dist > LOCK_RANGE) continue;

            double dot = to.scale(1.0D / dist).dot(look);
            if (dot < MIN_DOT) continue;

            double anglePenalty = (1.0D - dot) * 90.0D;
            double score = anglePenalty + dist * 0.032D;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }

        if (best != null) {
            if (best.getId() != lockedTargetId) {
                lockedTargetId = best.getId();
                lockProgress = 0.28F;
            } else {
                lockProgress = Math.min(1.0F, lockProgress + 0.16F);
            }
            lockedTarget = best;
        } else {
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = Math.max(0.0F, lockProgress - 0.22F);
        }
    }

    private static boolean isLockableCandidate(@Nullable Entity e, LocalPlayer self) {
        if (e == null || e == self || !e.isAlive() || e.isRemoved() || e.isSpectator()) {
            return false;
        }
        if (e instanceof ItemEntity || e instanceof ItemFrame || e instanceof ArmorStand) {
            return false;
        }
        return (e instanceof LivingEntity) || (e instanceof PartEntity<?>);
    }
}
