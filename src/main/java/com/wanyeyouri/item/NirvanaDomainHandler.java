package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.temporal.TemporalEchoEngine;
import com.wanyeyouri.trirealm.TriRealmEngine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.wanyeyouri.item.NirvanaSkillProfile.*;

@EventBusSubscriber(modid = WanYeYouRi.MOD_ID)
public final class NirvanaDomainHandler {
    private record Domain(int startTick, int duration, Map<ServerLevel, Vec3> scorchOrigins) {}
    private static final Map<UUID, Domain> ACTIVE_DOMAINS = new HashMap<>();

    private NirvanaDomainHandler() {}

    public static void activateDomain(ServerPlayer player, int durationTicks) {
        activateDomain(player, durationTicks, NirvanaBladeItem.isTerrainDamageEnabled(player.getMainHandItem()));
    }

    public static void activateDomain(ServerPlayer player, int durationTicks, boolean terrain) {
        if (TemporalEchoEngine.isPastModeEnabled(player.getUUID()) || FalseWorldEngine.isActive(player)) return;
        var level = player.serverLevel();
        var origins = new HashMap<>(TriRealmEngine.getMirroredOrigins(player));
        origins.put(level, player.position());
        origins.forEach((realm, center) -> {
            var area = new AABB(center, center).inflate(24);
            for (LivingEntity target : realm.getEntitiesOfClass(LivingEntity.class, area,
                    e -> e != player && e.isAlive() && e.getBoundingBox().distanceToSqr(center) <= 24 * 24)) {
                NirvanaCausalEngine.tryDealCausalStrike(realm, player, target, 320.0F);
            }
        });
        if (!terrain) origins.clear();
        ACTIVE_DOMAINS.put(player.getUUID(), new Domain(level.getServer().getTickCount(), durationTicks, origins));
    }

    static void stopScorch(ServerPlayer player) {
        var domain = ACTIVE_DOMAINS.get(player.getUUID());
        if (domain != null) domain.scorchOrigins().clear();
    }

    public static void deactivateDomain(ServerPlayer player) {
        NirvanaTerrainSculptor.cancelPending(player.getUUID());
        ACTIVE_DOMAINS.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE_DOMAINS.clear();
        NirvanaBladeItem.clearRuntimeState();
        NirvanaTerrainSculptor.clearAll();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var it = ACTIVE_DOMAINS.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Domain domain = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            int age = server.getTickCount() - domain.startTick();
            if (player == null || !player.isAlive() || player.isSpectator() || age > domain.duration()
                    || TemporalEchoEngine.isPastModeEnabled(entry.getKey()) || FalseWorldEngine.isActive(player)) {
                it.remove();
                continue;
            }
            int inner = 3 + (age - 1) * 2;
            if (age > 0 && inner <= DOMAIN_SCORCH_RADIUS) {
                domain.scorchOrigins().forEach((realm, center) ->
                        NirvanaTerrainSculptor.scorchDomainRing(realm, center, inner, inner + 2));
            }
            if (age > 0 && age % DOMAIN_PULSE_INTERVAL == 0) {
                pulse(player.serverLevel(), player, player.position());
                TriRealmEngine.getMirroredOrigins(player).forEach((realm, center) -> pulse(realm, player, center));
            }
        }
    }

    private static void pulse(ServerLevel level, ServerPlayer player, Vec3 center) {
        AABB area = new AABB(center, center).inflate(DOMAIN_AURA_RADIUS);
        for (Entity e : level.getEntities(player, area)) {
            if (e.getBoundingBox().distanceToSqr(center) > DOMAIN_AURA_RADIUS * DOMAIN_AURA_RADIUS) continue;
            if (e instanceof Projectile p && p.getOwner() != player) {
                p.discard();
            } else if (e instanceof Mob mob && (mob instanceof Enemy || mob.getTarget() == player)) {
                if (!NirvanaCausalEngine.tryDealCausalStrike(level, player, mob, DOMAIN_PULSE_DAMAGE)) continue;
            } else continue;
            level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(), e.getX(), e.getY() + e.getBbHeight() * 0.5,
                    e.getZ(), 6, 0.35, 0.45, 0.35, 0.04);
        }
    }
}
