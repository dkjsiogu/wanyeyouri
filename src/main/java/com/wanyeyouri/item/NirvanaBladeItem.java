package com.wanyeyouri.item;

import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeParticles;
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
 * 「万业有日涅槃无枝」神兵本体与《日月同错》标志性战斗技能：
 * <ul>
 *   <li><b>普攻斩击</b>：重刃高伤 + 涅槃业火灼烧 + 3D 月牙炽焰斩痕；</li>
 *   <li><b>右键蓄力释放</b>：蓄力展开背后螺旋大日虚影，蓄满松开轰出 22 格「涅槃日炎柱」；</li>
 *   <li><b>潜行 + 右键</b>：显化 10 秒巨大血红苍白螺旋「此【日】」领域，灼烧逼近敌怪。</li>
 * </ul>
 */
public class NirvanaBladeItem extends SwordItem {
    /** 基础攻击力 9 + 下界合金档 4 = 13，攻速 4 - 2.85 = 1.15（沉重霸气重刃手感）。 */
    public static final float ATTACK_DAMAGE = 9.0F;
    public static final float ATTACK_SPEED = -2.85F;

    public static final int FULL_CHARGE_TICKS = 24;
    public static final int MIN_BEAM_TICKS = 8;

    /** 服务端三段连斩节奏记录（{comboStep, lastSlashTick}），确保 3D 斩痕与第一人称三段动作严丝合缝，且同 tick 不重复刷出两道斩痕！ */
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
        return UseAnim.BOW;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            // 潜行 + 右键：显化「此【日】」领域（10 秒巨大血红苍白螺旋大日悬于身后）
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                int duration = 200; // 10 秒
                NirvanaDomainHandler.activateDomain(sp, duration);
                sp.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration, 0, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 0, false, false));
                sp.displayClientMessage(
                        Component.translatable("message.wanyeyouri.great_sun")
                                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                        true);
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.3F, 0.72F);
                level.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.1F, 0.65F);
                WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                        NirvanaEffectPayload.TYPE_GREAT_SUN, sp.getId(),
                        sp.getX(), sp.getY(), sp.getZ(), 0, 0, 0,
                        duration, 1.0F));
                if (!sp.isCreative()) {
                    sp.getCooldowns().addCooldown(this, 200);
                }
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        // 右键按住：蓄力展开大日、松手释「涅槃日炎柱」
        player.startUsingItem(hand);
        if (!level.isClientSide) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.75F, 0.75F);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        int used = getUseDuration(stack, entity) - remainingUseDuration;
        if (!level.isClientSide && used == FULL_CHARGE_TICKS) {
            // 蓄满瞬间提示音
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.85F, 0.55F);
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 0.9F, 1.25F);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (!(entity instanceof Player player)) {
            return;
        }
        int used = getUseDuration(stack, entity) - timeLeft;
        if (used < MIN_BEAM_TICKS) {
            return;
        }
        float power = Mth.clamp((float) used / (float) FULL_CHARGE_TICKS, 0.35F, 1.0F);
        if (!level.isClientSide && player instanceof ServerPlayer sp && level instanceof ServerLevel sLevel) {
            fireSolarBeam(sLevel, sp, power);
            if (!sp.isCreative()) {
                sp.getCooldowns().addCooldown(this, 55);
            }
        }
    }

    /** 发射 22 格贯穿天际的「涅槃日炎柱」并广播 3D 烈焰光柱特效！ */
    private void fireSolarBeam(ServerLevel level, ServerPlayer player, float power) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = new Vec3(-look.z, 0.0, look.x);
        right = right.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : right.normalize();

        double maxDist = 14.0 + 10.0 * power; // 最多 24 格
        Vec3 start = eye.add(look.scale(1.15)).add(right.scale(0.32)).add(0.0, -0.18, 0.0);
        Vec3 rawEnd = eye.add(look.scale(maxDist));

        HitResult hit = level.clip(new ClipContext(eye, rawEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? rawEnd : hit.getLocation();

        // 沿光柱路径做圆柱穿透伤害判定 + 灼烧 + 击退
        double beamLen = start.distanceTo(end);
        double radius = 1.6 + 0.9 * power;
        float dmg = 12.0F + 14.0F * power;
        Set<LivingEntity> hitSet = new HashSet<>();

        int samples = Math.max(4, (int) Math.ceil(beamLen * 1.5));
        for (int i = 1; i <= samples; i++) {
            double t = i / (double) samples;
            Vec3 p = start.lerp(end, t);
            AABB box = new AABB(p.x - radius, p.y - radius, p.z - radius, p.x + radius, p.y + radius, p.z + radius);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                    ent -> ent != player && ent.isAlive())) {
                if (hitSet.add(target)) {
                    target.igniteForSeconds(8);
                    target.hurt(level.damageSources().playerAttack(player), dmg);
                    Vec3 kb = look.scale(0.95 + 0.65 * power).add(0.0, 0.35, 0.0);
                    target.push(kb.x, kb.y, kb.z);
                    target.hurtMarked = true;
                }
            }
            if (i % 2 == 0) {
                level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                        p.x, p.y, p.z, 3, 0.45, 0.45, 0.45, 0.08);
            }
        }
        // 末端业火爆发粒子
        level.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                end.x, end.y, end.z, 26, 0.9, 0.9, 0.9, 0.16);

        // 震撼复合音效
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.95F, 1.15F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.4F, 0.58F);

        // 广播 3D「涅槃日炎柱」世界渲染特效
        WanYeNetworking.broadcast(player, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SOLAR_BEAM, player.getId(),
                start.x, start.y, start.z,
                end.x, end.y, end.z,
                power, 16.0F));
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        target.igniteForSeconds(6);
        if (attacker instanceof ServerPlayer sp && attacker.level() instanceof ServerLevel sLevel) {
            // 附加涅槃业火灼伤与精炼星火爆发
            target.hurt(sLevel.damageSources().inFire(), 3.0F);
            sLevel.sendParticles(WanYeParticles.NIRVANA_EMBER.get(),
                    target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                    10, 0.35, 0.40, 0.35, 0.12);
            sLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.BLAZE_HURT, SoundSource.PLAYERS, 0.8F, 0.9F);
            broadcastComboSlash(sp, 1.15F);
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity, InteractionHand hand) {
        if (entity instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND) {
            if (broadcastComboSlash(sp, 1.0F)) {
                sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.72F, 0.75F);
                sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.38F, 1.32F);
            }
        }
        return false;
    }

    /** 与第一人称三段身法同步：0=右上斜劈(-26°)，1=左下逆撩(+24°反向扫)，2=裂日纵斩(-82°)。 */
    private static boolean broadcastComboSlash(ServerPlayer sp, float scale) {
        long now = sp.level().getGameTime();
        long[] st = COMBO_STATE.computeIfAbsent(sp.getUUID(), k -> new long[]{-1L, -1000L});
        if (now - st[1] <= 3L) {
            return false; // 避免 onEntitySwing 与 hurtEnemy 同 tick 叠画双斩痕
        }
        int combo = (now - st[1] > 42L) ? 0 : (int) ((st[0] + 1L) % 3L);
        st[0] = combo;
        st[1] = now;

        float tilt = switch (combo) {
            case 1 -> 24.0F;   // 正倾角：左下→右上逆撩
            case 2 -> -82.0F;  // 近垂直：裂日纵斩
            default -> -26.0F; // 负倾角：右上→左下斜劈
        };
        Vec3 eye = sp.getEyePosition().add(0, -0.18, 0);
        Vec3 look = sp.getLookAngle().normalize();
        WanYeNetworking.broadcast(sp, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_SLASH, sp.getId(),
                eye.x, eye.y, eye.z,
                look.x, look.y, look.z,
                tilt, scale));
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.0")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.1")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.wanyeyouri.wan_ye_you_ri.desc.2")
                .withStyle(ChatFormatting.RED));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
