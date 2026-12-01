package com.wanyeyouri.registry;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 自定义粒子：涅槃余烬（粉紫→白的自发光小火点）。 */
public final class WanYeParticles {
    private WanYeParticles() {
    }

    public static final DeferredRegister<ParticleType<?>> TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, WanYeYouRi.MOD_ID);

    /** 余烬：从刃尖升起，颜色从白热过渡到品红，最后熄灭。 */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NIRVANA_EMBER =
            TYPES.register("nirvana_ember", () -> new SimpleParticleType(false));

    public static void register(IEventBus modEventBus) {
        TYPES.register(modEventBus);
    }
}
