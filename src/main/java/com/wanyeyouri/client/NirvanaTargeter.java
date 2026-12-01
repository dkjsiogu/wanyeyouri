package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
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
 * 「万业蜃楼」64 格因果索敌锁定器与零延迟动作派发器（借鉴 AxiomZero 索敌架构，视觉完全走《日月同错》万业蜃楼！）。
 *
 * <p>手持「万业有日涅槃无枝」瞄准 64 格内任何敌对/生灵目标时，自动在目标身侧撕开「万业蜃楼」焦黑墨枝裂隙、
 * 露出蓄势待发的极速炽橙剑尖；轻点右键即触发「万业蜃楼 · 破法枭首」瞬杀，左键空挥也能同步派发裂地剑气斩！</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaTargeter {
    /** 跨 6 个区块（96 格）超远距「万业蜃楼」因果锁定！ */
    public static final double LOCK_RANGE = 96.0D;
    private static final double MIN_DOT = Math.cos(Math.toRadians(13.0D));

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

    /** 客户端短按右键松手时触发「万业蜃楼 · 破法枭首」（将精确锁定目标 ID 发送给服务端）。 */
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
        if (now - lastLeftPacketTick <= 2L) return;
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
        if (player == null || mc.level == null || mc.isPaused()) {
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = 0.0F;
            return;
        }
        boolean holding = player.getMainHandItem().is(WanYeItems.blade())
                || player.getOffhandItem().is(WanYeItems.blade());
        if (!holding) {
            lockedTarget = null;
            lockedTargetId = -1;
            lockProgress = Math.max(0.0F, lockProgress - 0.25F);
            return;
        }
        updateLock(player);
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

            // 角度偏差权重为主、距离权重为辅，准心附近敌怪瞬间丝滑锁死！
            double anglePenalty = (1.0D - dot) * 90.0D;
            double score = anglePenalty + dist * 0.035D;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }

        if (best != null) {
            if (best.getId() != lockedTargetId) {
                lockedTargetId = best.getId();
                lockProgress = 0.28F;
                // 锁定瞬间播放「万业蜃楼」墨响暗钟提示音
                player.clientLevel.playLocalSound(player.getX(), player.getY(), player.getZ(),
                        WanYeSounds.MIRAGE_LOCK.get(), SoundSource.PLAYERS, 0.55F, 0.96F + player.getRandom().nextFloat() * 0.12F, false);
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
