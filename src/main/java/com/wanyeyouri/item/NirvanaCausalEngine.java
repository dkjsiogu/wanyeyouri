package com.wanyeyouri.item;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.entity.PartEntity;

import org.jetbrains.annotations.Nullable;

/**
 * 「万业有日涅槃无枝」因果破法斩杀核心。
 *
 * <p>使用自定义因果伤害类型 {@code wanyeyouri:nirvana_causal}（穿透护甲、盾牌、附魔、抗性、无敌帧），
 * 还原漫画中「万业蜃楼」一剑破尽层层防御法宝并将敌酋瞬杀枭首的终极杀器威能。</p>
 */
public final class NirvanaCausalEngine {
    public static final ResourceKey<DamageType> CAUSAL_DAMAGE_KEY = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "nirvana_causal"));

    private NirvanaCausalEngine() {
    }

    public static DamageSource causalSource(ServerLevel level, @Nullable ServerPlayer attacker) {
        Holder<DamageType> holder = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolder(CAUSAL_DAMAGE_KEY)
                .orElse(null);
        if (holder != null) {
            return attacker != null ? new DamageSource(holder, attacker) : new DamageSource(holder);
        }
        return attacker != null
                ? level.damageSources().playerAttack(attacker)
                : level.damageSources().fellOutOfWorld();
    }

    /** 解析多部件实体（如末影龙）的根实体。 */
    public static Entity resolveRoot(Entity raw) {
        if (raw instanceof PartEntity<?> part && part.getParent() != null) {
            return part.getParent();
        }
        return raw;
    }

    /**
     * 常规因果重斩/日炎柱伤害：无视防御、附带持久业火灼烧与击飞。
     */
    public static void dealCausalStrike(ServerLevel level, ServerPlayer attacker, Entity rawTarget, float damage) {
        tryDealCausalStrike(level, attacker, rawTarget, damage);
    }

    public static boolean tryDealCausalStrike(ServerLevel level, ServerPlayer attacker, Entity rawTarget, float damage) {
        Entity target = resolveRoot(rawTarget);
        if (target == null || !canHarmTarget(attacker, target) || target == attacker || !target.isAlive()) return false;
        if (target instanceof ServerPlayer targetSp && FalseWorldEngine.isIsolatedFrom(targetSp, attacker)) return false;
        DamageSource src = causalSource(level, attacker);
        if (isProtected(target, src)) return false;
        target.igniteForSeconds(10);
        target.invulnerableTime = 0;
        if (target instanceof LivingEntity living) {
            living.setAbsorptionAmount(0);
            float amount = damage >= 400 ? Math.max(damage, living.getMaxHealth() * 0.35F) : damage;
            boolean hit = living.hurt(src, amount);
            if (damage >= 2000 && !(living instanceof Player) && living.isAlive()) {
                living.setHealth(0);
                living.die(src);
                return true;
            }
            return hit;
        }
        return target.hurt(src, damage);
    }

    static boolean isProtected(Entity target, DamageSource src) {
        return target.isInvulnerableTo(src) || target instanceof Player p && (p.isCreative() || p.isSpectator());
    }

    private static boolean canHarmTarget(@Nullable ServerPlayer attacker, Entity target) {
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        return attacker == null || !(target instanceof ServerPlayer targetSp) || attacker.canHarmPlayer(targetSp);
    }

    /**
     * 「万业蜃楼 · 破法枭首」：极速橙金剑尖穿透一切防御法宝，瞬杀枭首！
     */
    public static boolean executeMirageDecapitation(ServerLevel level, ServerPlayer attacker, Entity rawTarget) {
        Entity target = resolveRoot(rawTarget);
        if (target == null || !canHarmTarget(attacker, target) || target == attacker || !target.isAlive()) return false;
        if (target instanceof ServerPlayer targetSp && FalseWorldEngine.isIsolatedFrom(targetSp, attacker)) return false;
        DamageSource src = causalSource(level, attacker);
        if (isProtected(target, src)) return false;
        target.igniteForSeconds(12);
        target.invulnerableTime = 0;

        if (target instanceof LivingEntity living) {
            // 击碎一切护盾、吸收值与无敌帧
            living.setAbsorptionAmount(0.0F);
            if (living instanceof Player) return living.hurt(src, 80.0F);

            float lethal = Math.max(666.0F, living.getMaxHealth() * 2.5F);
            living.hurt(src, lethal);
            // 若有强抗伤机制残留未亡，直接因果斩灭
            if (living.isAlive()) {
                living.setHealth(0.0F);
                living.die(src);
            }
            // 枭首演出彩蛋：对具备头颅模型的敌怪必定爆落一颗头颅！
            if (!living.isAlive()) {
                ItemStack skull = severedHeadFor(living);
                if (!skull.isEmpty()) {
                    living.spawnAtLocation(skull);
                }
            }
            return true;
        }
        return target.hurt(src, 666.0F);
    }

    private static ItemStack severedHeadFor(LivingEntity entity) {
        if (entity instanceof WitherSkeleton) return new ItemStack(Items.WITHER_SKELETON_SKULL);
        if (entity instanceof Skeleton) return new ItemStack(Items.SKELETON_SKULL);
        if (entity instanceof Zombie) return new ItemStack(Items.ZOMBIE_HEAD);
        if (entity instanceof Creeper) return new ItemStack(Items.CREEPER_HEAD);
        if (entity instanceof Piglin) return new ItemStack(Items.PIGLIN_HEAD);
        return ItemStack.EMPTY;
    }
}
