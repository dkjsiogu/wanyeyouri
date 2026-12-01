package com.wanyeyouri.registry;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 「万业有日涅槃无枝」定制国漫电影级音效注册表。
 */
public final class WanYeSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, WanYeYouRi.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> BLADE_SLASH = reg("blade_slash");
    public static final DeferredHolder<SoundEvent, SoundEvent> MIRAGE_LOCK = reg("mirage_lock");
    public static final DeferredHolder<SoundEvent, SoundEvent> MIRAGE_DECAPITATE = reg("mirage_decapitate");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_CHARGE = reg("solar_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_BEAM = reg("solar_beam");
    public static final DeferredHolder<SoundEvent, SoundEvent> GREAT_SUN_DOMAIN = reg("great_sun_domain");

    private WanYeSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> reg(String id) {
        ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, id);
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(loc));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
