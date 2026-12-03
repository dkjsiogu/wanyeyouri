package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.NirvanaActionPayload;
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
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 「万业蜃楼」跨 7 区块（112 格）静默索敌器与零延迟动作派发器。
 *
 * <p>v3.2 修复：彻底修正切存档后 {@code gameTime} 归零导致左键失效的跨世界时间戳残留问题，
 * 并移除平时移动准心锁敌时的所有叮当提示音，保持静谧克制。</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaTargeter {
    /** 跨 7 个区块（112 格）远距「万业蜃楼」索敌范围。 */
    public static final double LOCK_RANGE = 112.0D;
    private static final double MIN_DOT = Math.cos(Math.toRadians(13.5D));

    @Nullable
    private static Entity lockedTarget = null;
    private static int lockedTargetId = -1;
    private static float lockProgress = 0.0F;
    private static long lastLeftPacketTick = -100L;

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

    /** 供审图场景临时注入锁定预览目标。 */
    public static void forcePreviewLock(@Nullable Entity entity, float progress) {
        lockedTarget = entity;
        lockedTargetId = entity != null ? entity.getId() : -1;
        lockProgress = progress;
    }

    /** 客户端短按右键松手时触发「万业蜃楼」（携带精确目标 ID 发送给服务端）。 */
    public static void dispatchMirageStrike(LocalPlayer player) {
        if (player == null) return;
        updateLock(player);
        int tid = getLockedTargetId();
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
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
        // 关键修复：delta < 0 说明切换了新存档/世界，绝不能误判为节流拦截！
        if (delta >= 0L && delta <= 2L) return;
        lastLeftPacketTick = now;

        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                NirvanaActionPayload.ACTION_LEFT_SLASH, getLockedTargetId(),
                eye.x, eye.y, eye.z, look.x, look.y, look.z));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = 0.0F;
            lastLeftPacketTick = -100L;
            BladeFirstPersonAnimator.resetState();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        boolean holding = player.getMainHandItem().is(WanYeItems.blade())
                || player.getOffhandItem().is(WanYeItems.blade());
        // 即便临时切走武器，也允许按 B / N 关闭已开启的三世视界或三界同观，防止被锁在分屏中！
        if (!holding) {
            while (WanYeClient.TOGGLE_TERRAIN_KEY.consumeClick()) {
                // 未持刃时消耗按键队列，避免切回武器后误触发
            }
            while (WanYeClient.TOGGLE_TEMPORAL_KEY.consumeClick()) {
                if (TemporalEchoRenderer.isSightEnabled()) {
                    sendToggleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TEMPORAL);
                }
            }
            while (WanYeClient.TOGGLE_TRIREALM_KEY.consumeClick()) {
                if (TriRealmViewportRenderer.isActive()) {
                    sendToggleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TRIREALM);
                }
            }
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = Math.max(0.0F, lockProgress - 0.25F);
            return;
        }
        while (WanYeClient.TOGGLE_TERRAIN_KEY.consumeClick()) {
            sendToggleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TERRAIN);
        }
        while (WanYeClient.TOGGLE_TEMPORAL_KEY.consumeClick()) {
            sendToggleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TEMPORAL);
        }
        while (WanYeClient.TOGGLE_TRIREALM_KEY.consumeClick()) {
            sendToggleAction(player, NirvanaActionPayload.ACTION_TOGGLE_TRIREALM);
        }
        updateLock(player);
    }

    private static void sendToggleAction(LocalPlayer player, byte actionType) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle().normalize();
        WanYeNetworking.sendToServer(new NirvanaActionPayload(
                actionType, -1,
                eye.x, eye.y, eye.z, look.x, look.y, look.z));
    }

    private static void updateLock(LocalPlayer player) {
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
                // 静默锁定：绝不播放叮当铃声，平时持刃安静克制！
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
