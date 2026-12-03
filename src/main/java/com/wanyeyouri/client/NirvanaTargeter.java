package com.wanyeyouri.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wanyeyouri.WanYeYouRi;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.UUID;

/**
 * 「万业蜃楼」与「溯往蜃楼」双态索敌锁定器 + 单键轮盘（R）/ 三界鼠标跃迁（Alt/中键）总控器。
 *
 * <ul>
 *   <li><b>现世模式</b>：112 格静默锁定现世生灵，渲染炽橙黑墨「万业蜃楼」裂隙；</li>
 *   <li><b>溯往模式</b>：72 格精准锁定过去残影（含已自爆苦力怕滞留残影），渲染冰青黑墨「溯往蜃楼」裂隙；</li>
 *   <li><b>单键 R</b>：短按（&lt; 4 tick）秒切 现世⇄溯往；长按呼出水墨轮盘切换全部功能；</li>
 *   <li><b>三界鼠标跃迁</b>：三界同观开启时，按住 Left Alt 或鼠标中键释放光标，移至左/右屏单击直接传送！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaTargeter {
    public static final double LOCK_RANGE = 112.0D;
    private static final double MIN_DOT = Math.cos(Math.toRadians(13.5D));
    private static final double PAST_MIN_DOT = Math.cos(Math.toRadians(17.5D));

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
    private static int wheelHoldTicks = 0;
    private static boolean wheelOpenedThisPress = false;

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

    /** 客户端短按右键松手时触发「万业蜃楼」（溯往模式下自动精确狙杀当前锁定的过去虚影！）。 */
    public static void dispatchMirageStrike(LocalPlayer player) {
        if (player == null) return;
        updateLocks(player);
        int tid = TemporalEchoRenderer.isPastModeEnabled() ? -1 : getLockedTargetId();
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        // 若溯往模式下锁定了过去虚影，把瞄准向量微调对准锁定残影心口，保证百发百中！
        if (TemporalEchoRenderer.isPastModeEnabled() && lockedPastEcho != null) {
            Vec3 center = new Vec3(lockedPastEcho.echoX(), lockedPastEcho.echoY() + lockedPastEcho.height() * 0.52, lockedPastEcho.echoZ());
            Vec3 to = center.subtract(eye);
            if (to.lengthSqr() > 0.04) {
                look = to.normalize();
            }
        }
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                NirvanaActionPayload.ACTION_MIRAGE_STRIKE, tid,
                eye.x, eye.y, eye.z, look.x, look.y, look.z));
    }

    @SubscribeEvent
    public static void onLeftClickEmpty(PlayerInteractEvent.LeftClickEmpty event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!event.getItemStack().is(WanYeItems.blade())) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        long now = mc.level.getGameTime();
        long delta = now - lastLeftPacketTick;
        if (delta >= 0L && delta <= 2L) return;
        lastLeftPacketTick = now;

        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        if (TemporalEchoRenderer.isPastModeEnabled() && lockedPastEcho != null) {
            Vec3 center = new Vec3(lockedPastEcho.echoX(), lockedPastEcho.echoY() + lockedPastEcho.height() * 0.52, lockedPastEcho.echoZ());
            Vec3 to = center.subtract(eye);
            if (to.lengthSqr() > 0.04) {
                look = to.normalize();
            }
        }
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                NirvanaActionPayload.ACTION_LEFT_SLASH, getLockedTargetId(),
                eye.x, eye.y, eye.z, look.x, look.y, look.z));
    }

    /** 三界同观开启时，鼠标中键一键释放光标点选左右世界跃迁！ */
    @SubscribeEvent
    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_MIDDLE || event.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (!TriRealmViewportRenderer.isActive()) return;
        event.setCanceled(true);
        mc.setScreen(new TriRealmLeapScreen(false));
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
            wheelHoldTicks = 0;
            wheelOpenedThisPress = false;
            BladeFirstPersonAnimator.resetState();
            return;
        }
        if (mc.isPaused()) {
            return;
        }

        // 三界同观开启时：按住 Left Alt 即刻进入全透明鼠标选界跃迁态！
        if (TriRealmViewportRenderer.isActive() && mc.screen == null && isCursorKeyDown(mc)) {
            mc.setScreen(new TriRealmLeapScreen(true));
            return;
        }

        boolean holding = player.getMainHandItem().is(WanYeItems.blade())
                || player.getOffhandItem().is(WanYeItems.blade());

        // 单键 R：短按秒切 现世⇄溯往；长按 ≥ 4 tick 呼出水墨轮盘！
        handleWheelKey(mc, player, holding);

        if (!holding) {
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = Math.max(0.0F, lockProgress - 0.25F);
            lockedPastEcho = null;
            lockedPastUuid = null;
            pastLockProgress = Math.max(0.0F, pastLockProgress - 0.25F);
            return;
        }
        updateLocks(player);
    }

    private static void handleWheelKey(Minecraft mc, LocalPlayer player, boolean holding) {
        boolean canUse = holding || TriRealmViewportRenderer.isActive() || TemporalEchoRenderer.isPastModeEnabled();
        if (!canUse) {
            wheelHoldTicks = 0;
            wheelOpenedThisPress = false;
            while (WanYeClient.BLADE_WHEEL_KEY.consumeClick()) {}
            return;
        }
        if (mc.screen != null) {
            // 轮盘自身管理松手逻辑
            return;
        }
        // 消费点击事件避免堆积
        while (WanYeClient.BLADE_WHEEL_KEY.consumeClick()) {}
        boolean down = isKeyDown(mc, WanYeClient.BLADE_WHEEL_KEY.getKey());
        if (down) {
            wheelHoldTicks++;
            if (wheelHoldTicks >= 4 && !wheelOpenedThisPress) {
                wheelOpenedThisPress = true;
                mc.setScreen(new BladeWheelScreen(true));
            }
        } else {
            if (wheelHoldTicks > 0 && wheelHoldTicks < 4 && !wheelOpenedThisPress) {
                // 短按 R：瞬切 现世 ⇄ 溯往！
                Vec3 eye = player.getEyePosition(1.0F);
                Vec3 look = player.getLookAngle().normalize();
                WanYeNetworking.sendToServer(new NirvanaActionPayload(
                        NirvanaActionPayload.ACTION_TOGGLE_PAST_MODE, -1,
                        eye.x, eye.y, eye.z, look.x, look.y, look.z));
            }
            wheelHoldTicks = 0;
            wheelOpenedThisPress = false;
        }
    }

    private static boolean isCursorKeyDown(Minecraft mc) {
        return isKeyDown(mc, WanYeClient.TRIREALM_CURSOR_KEY.getKey());
    }

    private static boolean isKeyDown(Minecraft mc, InputConstants.Key key) {
        long win = mc.getWindow().getWindow();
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
            // 溯往模式：专注以「溯往蜃楼」锁定过去残影，隐藏现世炽橙锁避免视觉重叠！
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
            // 带有爆炸/伤害可回溯因果的过去虚影（如自爆苦力怕）获得轻微吸附优先级！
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
                pastLockProgress = 0.30F;
            } else {
                pastLockProgress = Math.min(1.0F, pastLockProgress + 0.16F);
            }
            lockedPastEcho = best;
        } else {
            lockedPastEcho = null;
            lockedPastUuid = null;
            pastLockProgress = Math.max(0.0F, pastLockProgress - 0.22F);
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
