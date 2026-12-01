package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * 涅槃余烬微光粒子系统（全面使用细腻自定义星火粒子，去除违和的原版粗糙大火团）。
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class BladeParticles {
    private static final RandomSource RANDOM = RandomSource.create();
    private static int tick;
    private static int lastSwing;

    public static final java.util.List<float[]> ART_EMISSIONS = new java.util.ArrayList<>();

    public static void clearArtEmissions() {
        ART_EMISSIONS.clear();
    }

    private BladeParticles() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) {
            return;
        }
        tick++;

        boolean holding = !player.getMainHandItem().isEmpty()
                && player.getMainHandItem().getItem() == WanYeItems.blade();
        if (holding) {
            Vec3 look = player.getLookAngle();
            Vec3 right = new Vec3(-look.z, 0.0, look.x);
            if (right.lengthSqr() < 1e-4) {
                right = new Vec3(1.0, 0.0, 0.0);
            } else {
                right = right.normalize();
            }

            boolean charging = player.isUsingItem() && player.getUseItem().is(WanYeItems.blade());
            boolean thirdPerson = !mc.options.getCameraType().isFirstPerson();

            // 第一人称静持时刀身自带 3D 细腻火星与黑墨屑，绝不在眼前天空凭空刷散乱大光点！
            if (thirdPerson && tick % (charging ? 2 : 5) == 0) {
                Vec3 bladeTip = player.position()
                        .add(0.0, 2.0, 0.0)
                        .add(right.scale(0.65))
                        .add(look.scale(0.55));
                emit(mc, bladeTip, WanYeParticles.NIRVANA_EMBER.get(), charging ? 2 : 1, charging ? 0.022 : 0.012);
            }
            if (charging && tick % 2 == 0) {
                // 蓄力时从周身向刀身聚拢的极细炽火星针
                double ang = RANDOM.nextDouble() * Math.PI * 2.0;
                double rad = 1.4 + RANDOM.nextDouble() * 1.4;
                Vec3 around = player.position().add(Math.cos(ang) * rad, 0.4 + RANDOM.nextDouble() * 2.0, Math.sin(ang) * rad);
                mc.level.addParticle(WanYeParticles.NIRVANA_EMBER.get(),
                        around.x, around.y, around.z,
                        (player.getX() - around.x) * 0.07, 0.035, (player.getZ() - around.z) * 0.07);
            }
            if (player.swingTime == 1 && lastSwing != 1) {
                swingBurst(mc, player, look, right);
            }
        }
        lastSwing = player.swingTime;

        if (tick % 4 == 0) {
            burnEntities(mc, player);
        }
    }

    private static void swingBurst(Minecraft mc, LocalPlayer player, Vec3 look, Vec3 right) {
        Vec3 origin = player.getEyePosition().add(look.scale(1.8)).add(right.scale(0.45)).add(0.0, -0.15, 0.0);
        for (int i = 0; i < 18; i++) {
            double spread = (RANDOM.nextDouble() - 0.5) * 1.6;
            Vec3 push = look.scale(0.18 + RANDOM.nextDouble() * 0.22)
                    .add(right.scale(spread * 0.26))
                    .add(0.0, (RANDOM.nextDouble() - 0.35) * 0.14, 0.0);
            mc.level.addParticle(WanYeParticles.NIRVANA_EMBER.get(),
                    origin.x + right.x * spread * 0.35,
                    origin.y + (RANDOM.nextDouble() - 0.5) * 0.35,
                    origin.z + right.z * spread * 0.35,
                    push.x, push.y + 0.02, push.z);
        }
    }

    private static void burnEntities(Minecraft mc, LocalPlayer player) {
        AABB area = player.getBoundingBox().inflate(24.0);
        int emitted = 0;
        for (Entity entity : mc.level.getEntities(player, area)) {
            if (emitted >= 6) {
                break;
            }
            boolean burning = false;
            Vec3 base = entity.position().add(0.0, 1.4, 0.0);
            if (entity instanceof ItemEntity item && item.getItem().getItem() == WanYeItems.blade()) {
                burning = true;
                base = entity.position().add(0.0, 2.2, 0.0);
            } else if (entity instanceof ArmorStand stand) {
                for (ItemStack stack : stand.getHandSlots()) {
                    if (!stack.isEmpty() && stack.getItem() == WanYeItems.blade()) {
                        burning = true;
                        base = stand.position().add(0.0, 3.6, 0.0);
                    }
                }
            }
            if (burning) {
                emitted++;
                double ex = base.x + (RANDOM.nextDouble() - 0.5) * 0.55;
                double ey = base.y + (RANDOM.nextDouble() - 0.4) * 0.9;
                double ez = base.z + (RANDOM.nextDouble() - 0.5) * 0.55;
                mc.level.addParticle(WanYeParticles.NIRVANA_EMBER.get(), ex, ey, ez, 0.0, 0.015, 0.0);
            }
        }
    }

    private static void emit(Minecraft mc, Vec3 pos, ParticleOptions particle, int count, double speed) {
        for (int i = 0; i < count; i++) {
            double dx = (RANDOM.nextDouble() - 0.5) * 0.28;
            double dy = (RANDOM.nextDouble() - 0.3) * 0.25;
            double dz = (RANDOM.nextDouble() - 0.5) * 0.28;
            mc.level.addParticle(particle,
                    pos.x + dx, pos.y + dy, pos.z + dz,
                    dx * 0.25, speed + Mth.abs((float) dy) * 0.3, dz * 0.25);
        }
    }
}
