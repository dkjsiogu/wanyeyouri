package com.wanyeyouri.item;

import com.wanyeyouri.network.NirvanaActionPayload;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「万业有日涅槃无枝」《日月同错》终极杀器本体与四大神通（v3.1 跨区块爆山 + 定制国漫音效）：
 * <ul>
 *   <li><b>左键「涅槃三连裂地斩」</b>：真人三段重刃身法 + 狂草水墨斩痕 + 36 格（2.25 区块）因果剑气横扫 + 裂地焦岩大剑沟；</li>
 *   <li><b>右键轻点「万业蜃楼 · 极速枭首」</b>：96 格（6 区块）万业蜃楼墨枝裂隙锁定目标，极速炽橙剑尖撕裂超音速音爆环瞬间枭首并爆穿后方 24 格山体；</li>
 *   <li><b>右键长按蓄力「涅槃日炎柱 · 爆山倒海」</b>：展开背后大日，轰出 72 格（4.5 区块）水墨咆哮业火洪流，近 19 格宽波浪式劈裂整座山峰；</li>
 *   <li><b>潜行 + 右键「此【日】」领域</b>：显化 12 秒遮天血红分形苍白雷枝大日，古刹金钟共鸣、震裂周身 10 格焦岩大地并焚灭逼近敌怪。</li>
 * </ul>
 */
public class NirvanaBladeItem extends SwordItem {
    /** 基础攻击力 20 + 下界合金档 4 = 24（配合因果破法重斩 38 真伤），攻速 1.25 重刃霸气手感。 */
    public static final float ATTACK_DAMAGE = 20.0F;
    public static final float ATTACK_SPEED = -2.75F;

    public static final int FULL_CHARGE_TICKS = 22;
    public static final int MIN_BEAM_TICKS = 9;

    /** 服务端三段连斩节奏记录（{comboStep, lastSlashTick}），保证动作、斩痕、剑气严丝合缝且不重复触发。 */
    private static final Map<UUID, long[]> COMBO_STATE = new ConcurrentHashMap<>();

    public NirvanaBladeItem(Item.Properties properties) {
        super(Tiers.NETHERITE, properties);
    }

    public static ItemAttributeModifiers createBladeAttributes() {
        return SwordItem.createAttributes(Tiers.NETHERITE, ATTACK_DAMAGE, ATTACK_SPEED);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            // 潜行 + 右键：显化「此【日】」领域（12 秒遮天血红苍白雷枝大日 + 震裂脚下焦土）
            if (!level.isClientSide && player instanceof ServerPlayer sp && level instanceof ServerLevel sLevel) {
                int duration = 240;
                NirvanaDomainHandler.activateDomain(sp, duration);
                NirvanaTerrainSculptor.scorchDomainGround(sLevel, sp.position());
                sp.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration, 0, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 2, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, duration, 1, false, false));
                sp.displayClientMessage(
                        Component.translatable("message.wanyeyouri.great_sun")
                                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                        true);
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        WanYeSounds.GREAT_SUN_DOMAIN.get(), SoundSource.PLAYERS, 1.45F, 1.0F);
                WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_GREAT_SUN, sp.getId(),
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                        duration, 1.0F));
                if (!sp.isCreative()) {
                    sp.getCooldowns().addCooldown(this, 160);
                }
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        // 右键按下进入蓄势：短按松手触发「万业蜃楼 · 瞬杀枭首」，长按 ≥ 9 tick 松手轰出「涅槃日炎柱 · 爆山倒海」！
        player.startUsingItem(hand);
        if (!level.isClientSide) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    WanYeSounds.SOLAR_CHARGE.get(), SoundSource.PLAYERS, 0.95F, 1.0F);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        int used = getUseDuration(stack, entity) - remainingUseDuration;
        if (!level.isClientSide && used == FULL_CHARGE_TICKS) {
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.9F, 0.52F);
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 1.0F, 1.25F);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (!(entity instanceof Player player)) {
            return;
        }
        int used = getUseDuration(stack, entity) - timeLeft;
        if (used < MIN_BEAM_TICKS) {
            // 短按松手：经端侧安全桥接由客户端携带精确锁定的目标 ID 派发「万业蜃楼 · 破法枭首」！
            if (level.isClientSide) {
                WanYeNetworking.triggerClientMirageStrike();
            }
            return;
        }

        float power = Mth.clamp((float) used / (float) FULL_CHARGE_TICKS, 0.45F, 1.0F);
        if (!level.isClientSide && player instanceof ServerPlayer sp && level instanceof ServerLevel sLevel) {
            fireSolarBeam(sLevel, sp, power);
            if (!sp.isCreative()) {
                sp.getCooldowns().addCooldown(this, 45);
            }
        }
    }

    /** 处理客户端发来的空挥重斩 / 万业蜃楼破法枭首指令。 */
    public static void handleActionPacket(ServerPlayer sp, NirvanaActionPayload p) {
        if (!sp.getMainHandItem().is(WanYeItems.blade()) && !sp.getOffhandItem().is(WanYeItems.blade())) {
            return;
        }
        ServerLevel level = sp.serverLevel();
        Vec3 eye = sp.getEyePosition();
        Vec3 look = new Vec3(p.lx(), p.ly(), p.lz());
        look = look.lengthSqr() < 1e-4 ? sp.getLookAngle().normalize() : look.normalize();

        if (p.actionType() == NirvanaActionPayload.ACTION_LEFT_SLASH) {
            performHeavyComboSlash(level, sp, eye, look, 1.15F);
        } else if (p.actionType() == NirvanaActionPayload.ACTION_MIRAGE_STRIKE) {
            performMirageDecapitation(level, sp, p.targetEntityId(), eye, look);
        }
    }

    /**
     * 「万业蜃楼 · 瞬杀枭首」：96 格（6 区块）索敌，目标身侧撕开万业蜃楼墨枝裂隙，极速炽橙剑尖拉出黑墨音爆环瞬杀枭首并轰穿后方山体！
     */
    private static void performMirageDecapitation(ServerLevel level, ServerPlayer player, int hintId,
                                                  Vec3 eye, Vec3 look) {
        Entity target = null;
        if (hintId >= 0) {
            Entity found = level.getEntity(hintId);
            if (found != null && found != player && found.isAlive() && found.distanceToSqr(player) <= 104.0 * 104.0) {
                target = NirvanaCausalEngine.resolveRoot(found);
            }
        }
        if (target == null) {
            target = findFallbackRayTarget(level, player, eye, look, 96.0);
        }

        Vec3 targetCenter;
        Vec3 thrustDir;
        float targetHeight = 1.8F;
        if (target != null) {
            targetCenter = target.getBoundingBox().getCenter().add(0.0, target.getBbHeight() * 0.22, 0.0);
            targetHeight = Math.max(1.2F, target.getBbHeight());
            Vec3 toTarget = targetCenter.subtract(eye);
            thrustDir = toTarget.lengthSqr() < 1e-4 ? look : toTarget.normalize();
        } else {
            HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(36.0)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            targetCenter = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(22.0)) : hit.getLocation();
            thrustDir = look;
        }

        Vec3 right = new Vec3(-thrustDir.z, 0.0, thrustDir.x);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 riftPos = targetCenter.subtract(thrustDir.scale(5.4)).add(right.scale(1.1)).add(0.0, 0.65, 0.0);
        Vec3 pierceDir = targetCenter.subtract(riftPos).normalize();
        Vec3 exitPos = targetCenter.add(pierceDir.scale(12.5));

        // 1) 执行因果瞬杀枭首（主目标 + 穿刺路径上一切敌对实体）
        if (target != null) {
            String name = target.getDisplayName().getString();
            NirvanaCausalEngine.executeMirageDecapitation(level, player, target);
            player.displayClientMessage(
                    Component.translatable("message.wanyeyouri.mirage_decapitate", name)
                            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                    true);
        }
        for (int s = 1; s <= 16; s++) {
            Vec3 p = riftPos.lerp(exitPos.add(pierceDir.scale(10.0)), s / 16.0);
            AABB box = new AABB(p.x - 2.2, p.y - 2.2, p.z - 2.2, p.x + 2.2, p.y + 2.2, p.z + 2.2);
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != player && e.isAlive())) {
                NirvanaCausalEngine.executeMirageDecapitation(level, player, other);
            }
        }

        // 2) 轰穿后方 24 格（1.5 区块）山体，留下冒烟焦黑穿山隧道
        NirvanaTerrainSculptor.carveMiragePierce(level, riftPos, targetCenter, pierceDir);

        // 3) 专属电影级「万业蜃楼 · 超音速枭首」定制音效（在玩家与落点双点共鸣，远距也震撼！）
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                WanYeSounds.MIRAGE_DECAPITATE.get(), SoundSource.PLAYERS, 1.35F, 1.0F);
        level.playSound(null, targetCenter.x, targetCenter.y, targetCenter.z,
                WanYeSounds.MIRAGE_DECAPITATE.get(), SoundSource.PLAYERS, 1.65F, 0.94F);

        level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                targetCenter.x, targetCenter.y, targetCenter.z, 22, 0.7, 0.7, 0.7, 0.18);

        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_MIRAGE_DECAPITATION, player.getId(),
                riftPos.x, riftPos.y, riftPos.z,
                exitPos.x, exitPos.y, exitPos.z,
                targetHeight, 22.0F));
    }

    /** 发射 72 格（4.5 区块）爆山倒海的「涅槃日炎柱」：波浪式劈裂整座山峰，沿途生灵尽数因果歼灭！ */
    private void fireSolarBeam(ServerLevel level, ServerPlayer player, float power) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = new Vec3(-look.z, 0.0, look.x);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();

        double maxDist = 42.0 + 32.0 * power; // 最多 74 格（横跨 4.6 个区块，直穿整座高山！）
        Vec3 start = eye.add(look.scale(1.45)).add(right.scale(0.35)).add(0.0, -0.18, 0.0);
        Vec3 end = eye.add(look.scale(maxDist));

        // 1) 跨区块爆山雕刻：半径 4.8 → 9.2 格（近 19 格宽！），分 7 tick 波浪式炸开山体！
        NirvanaTerrainSculptor.carveSolarCanyon(level, start, end, power);

        // 2) 巨幅穿透因果伤害判定
        double beamLen = start.distanceTo(end);
        double radius = 5.5 + 3.8 * power;
        float dmg = 95.0F + 145.0F * power;
        Set<LivingEntity> hitSet = new HashSet<>();

        int samples = Math.max(12, (int) Math.ceil(beamLen / 2.2));
        for (int i = 1; i <= samples; i++) {
            double t = i / (double) samples;
            Vec3 p = start.lerp(end, t);
            AABB box = new AABB(p.x - radius, p.y - radius, p.z - radius, p.x + radius, p.y + radius, p.z + radius);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent != player && ent.isAlive())) {
                if (hitSet.add(target)) {
                    NirvanaCausalEngine.dealCausalStrike(level, player, target, dmg);
                    Vec3 kb = look.scale(1.8 + 1.2 * power).add(0.0, 0.75, 0.0);
                    target.push(kb.x, kb.y, kb.z);
                    target.hurtMarked = true;
                }
            }
            if (i % 3 == 0) {
                level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                        p.x, p.y, p.z, 4, 1.2, 1.2, 1.2, 0.16);
            }
        }

        // 专属「涅槃日炎柱 · 爆山轰鸣」地震级定制音效！
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                WanYeSounds.SOLAR_BEAM.get(), SoundSource.PLAYERS, 1.65F, 0.96F);

        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SOLAR_BEAM, player.getId(),
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                power, 24.0F));
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        target.igniteForSeconds(8);
        if (attacker instanceof ServerPlayer sp && attacker.level() instanceof ServerLevel sLevel) {
            NirvanaCausalEngine.dealCausalStrike(sLevel, sp, target, 24.0F);
            sLevel.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                    target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                    10, 0.35, 0.40, 0.35, 0.12);
            sLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.BLAZE_HURT, SoundSource.PLAYERS, 0.85F, 0.85F);
            performHeavyComboSlash(sLevel, sp, sp.getEyePosition(), sp.getLookAngle().normalize(), 1.25F);
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity, InteractionHand hand) {
        if (entity instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && sp.level() instanceof ServerLevel sLevel) {
            performHeavyComboSlash(sLevel, sp, sp.getEyePosition(), sp.getLookAngle().normalize(), 1.15F);
        }
        return false;
    }

    /** 左键三段「裂地重斩」：统一节流（3 tick 内不重复）+ 14 格因果剑气横扫 + 裂地焦岩剑沟 + 真人三段动作同步！ */
    private static void performHeavyComboSlash(ServerLevel level, ServerPlayer sp, Vec3 eye, Vec3 look, float scale) {
        long now = level.getGameTime();
        long[] st = COMBO_STATE.computeIfAbsent(sp.getUUID(), k -> new long[]{-1L, -1000L});
        if (now - st[1] <= 3L) {
            return;
        }
        int combo = (now - st[1] > 42L) ? 0 : (int) ((st[0] + 1L) % 3L);
        st[0] = combo;
        st[1] = now;

        float tilt = switch (combo) {
            case 1 -> 24.0F;
            case 2 -> -82.0F;
            default -> -26.0F;
        };

        // 1) 前方 36 格（跨 2+ 区块）大范围因果剑气横扫（摧枯拉朽！）
        Vec3 slashOrigin = eye.add(0, -0.18, 0);
        Set<LivingEntity> hitSet = new HashSet<>();
        for (int s = 1; s <= 12; s++) {
            double d = 2.0 + s * 2.85;
            Vec3 p = slashOrigin.add(look.scale(d));
            double r = 2.2 + s * 0.36;
            AABB box = new AABB(p.x - r, p.y - r, p.z - r, p.x + r, p.y + r, p.z + r);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent != sp && ent.isAlive())) {
                if (hitSet.add(e)) {
                    NirvanaCausalEngine.dealCausalStrike(level, sp, e, combo == 2 ? 68.0F : 46.0F);
                    Vec3 kb = look.scale(1.15).add(0, combo == 1 ? 0.65 : 0.35, 0);
                    e.push(kb.x, kb.y, kb.z);
                    e.hurtMarked = true;
                }
            }
        }

        // 2) 跨区块艺术化裂地剑沟（36 格纵深焦岩熔脉剑痕！）
        NirvanaTerrainSculptor.carveSlashTrench(level, slashOrigin, look, tilt);

        // 3) 专属重刃破空定制音效 + 广播 3D 水墨斩痕与真人三段挥砍动作
        level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                WanYeSounds.BLADE_SLASH.get(), SoundSource.PLAYERS, 1.25F, combo == 2 ? 0.84F : (combo == 1 ? 1.08F : 0.96F));

        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SLASH, sp.getId(),
                slashOrigin.x, slashOrigin.y, slashOrigin.z,
                look.x, look.y, look.z,
                tilt, scale));
    }

    private static Entity findFallbackRayTarget(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look, double range) {
        AABB search = player.getBoundingBox().inflate(range);
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        double minDot = Math.cos(Math.toRadians(13.0));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, search,
                ent -> ent != player && ent.isAlive())) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist < 1.2 || dist > range) continue;
            double dot = to.scale(1.0 / dist).dot(look);
            if (dot < minDot) continue;
            double score = (1.0 - dot) * 90.0 + dist * 0.035;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.0")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.1")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.2")
                .withStyle(ChatFormatting.RED));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.3")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
