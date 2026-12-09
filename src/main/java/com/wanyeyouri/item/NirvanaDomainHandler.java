package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.temporal.TemporalEchoEngine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端「此【日】」领域管理：显化巨大螺旋大日后持续灼烧逼近周围的敌对生物。
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class NirvanaDomainHandler {
    private static final Map<UUID, Integer> ACTIVE_DOMAINS = new ConcurrentHashMap<>();

    private NirvanaDomainHandler() {
    }

    public static void activateDomain(ServerPlayer player, int durationTicks) {
        if (TemporalEchoEngine.isPastModeEnabled(player.getUUID())) return;
        ACTIVE_DOMAINS.put(player.getUUID(), durationTicks);
    }

    public static void deactivateDomain(ServerPlayer player) {
        ACTIVE_DOMAINS.remove(player.getUUID());
    }

    /** 退出世界/关服时统一清空服务端所有静态运行时状态，绝不污染下一次新存档！ */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE_DOMAINS.clear();
        NirvanaBladeItem.clearRuntimeState();
        NirvanaTerrainSculptor.clearAll();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE_DOMAINS.isEmpty()) {
            return;
        }
        var server = event.getServer();
        Iterator<Map.Entry<UUID, Integer>> it = ACTIVE_DOMAINS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> e = it.next();
            int left = e.getValue() - 1;
            if (left <= 0) {
                it.remove();
                continue;
            }
            e.setValue(left);
            ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()
                    || TemporalEchoEngine.isPastModeEnabled(player.getUUID())) {
                it.remove();
                continue;
            }
            // 每 15 ticks 灼烧 7.5 格内敌对生物并撒落涅槃星火
            if (left % 15 == 0 && player.level() instanceof ServerLevel level) {
                AABB area = player.getBoundingBox().inflate(7.5, 4.0, 7.5);
                var source = level.damageSources().inFire();
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                        ent -> ent != player && ent.isAlive() && (ent instanceof Enemy || ent.getLastHurtByMob() == player))) {
                    if (NirvanaCausalEngine.isProtected(target, source)) continue;
                    target.igniteForSeconds(5);
                    target.hurt(source, 3.0F);
                    level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                            target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                            6, 0.35, 0.45, 0.35, 0.04);
                }
            }
        }
    }
}
