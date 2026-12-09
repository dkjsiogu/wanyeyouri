package com.wanyeyouri.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * 涅槃余烬粒子：白热 → 橙 → 暗琥珀，缓慢上浮并轻微左右飘。
 */
public class NirvanaEmberParticle extends TextureSheetParticle {
    private final float spin;
    private final SpriteSet sprites;

    protected NirvanaEmberParticle(ClientLevel level, double x, double y, double z,
                                   double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.setSpriteFromAge(sprites);
        this.lifetime = 10 + this.random.nextInt(8);
        // 细腻锐利的火星针尺寸（彻底杜绝低质糊块光点！）
        this.quadSize = 0.016F + this.random.nextFloat() * 0.014F;
        this.gravity = -0.010F;          // 余烬轻盈上浮
        this.friction = 0.94F;
        this.hasPhysics = false;
        this.xd = vx + (this.random.nextDouble() - 0.5) * 0.02;
        this.yd = vy;
        this.zd = vz + (this.random.nextDouble() - 0.5) * 0.02;
        this.spin = (this.random.nextFloat() - 0.5F) * 6.0F;
        this.roll = this.random.nextFloat() * 6.283F;
        this.oRoll = this.roll;
        this.rCol = 1.0F;
        this.gCol = 0.92F;
        this.bCol = 0.78F;
    }

    @Override
    public void tick() {
        this.oRoll = this.roll;
        this.roll += this.spin * 0.02F;
        super.tick();
        this.setSpriteFromAge(this.sprites);
        float life = (float) this.age / (float) this.lifetime;
        // ★ v61 ④（用户："清边缘噪点：实机特写里柱体两侧的品红虚线/碎点"）：**白热 → 橙 → 暗琥珀**。
        //   改前是「白热 → 品红 → 淡出」（g 0.95→0.30 而 b 只从 0.80→0.62）—— 粒子中后段
        //   色相跑进 330~345°（实测屏幕像素 (248,124,160)，正是"品红碎点"），而且余烬是**边缘飘散**的，
        //   在特写里就是柱体两侧那串会动的品红虚线。参考图的火星是暖橙/暗红，从不发紫。
        //   现在 b 一路收到 0.10 ⇒ 色相始终 <35°（橙→暗琥珀），与"无枝炭木 + 白热日轮"同一色系。
        this.rCol = 1.0F;
        this.gCol = Mth.lerp(life, 0.95F, 0.42F);
        this.bCol = Mth.lerp(life, 0.78F, 0.10F);
        this.alpha = life < 0.75F ? 1.0F : 1.0F - (life - 0.75F) / 0.25F;
        this.quadSize *= 0.97F;
    }

    @Override
    public int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    /** 粒子工厂。 */
    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public @Nullable net.minecraft.client.particle.Particle createParticle(SimpleParticleType type, ClientLevel level,
                                                                              double x, double y, double z,
                                                                              double vx, double vy, double vz) {
            return new NirvanaEmberParticle(level, x, y, z, vx, vy, vz, this.sprites);
        }
    }
}
