package com.wanyeyouri.registry;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 「万业有日涅槃无枝」定制业火、假世与常世万法仙君音效注册表。
 */
public final class WanYeSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, WanYeYouRi.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> BLADE_SLASH = register("blade_slash");
    public static final DeferredHolder<SoundEvent, SoundEvent> MIRAGE_LOCK = register("mirage_lock");
    public static final DeferredHolder<SoundEvent, SoundEvent> MIRAGE_DECAPITATE = register("mirage_decapitate");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_CHARGE = register("solar_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_READY = register("solar_ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_BEAM = register("solar_beam");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOLAR_OVERCHARGE = register("solar_overcharge");
    public static final DeferredHolder<SoundEvent, SoundEvent> GREAT_SUN_DOMAIN = register("great_sun_domain");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAUSAL_STRIKE = register("causal_strike");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAUSAL_REWIND = register("causal_rewind");
    public static final DeferredHolder<SoundEvent, SoundEvent> TEMPORAL_SLASH = register("temporal_slash");
    public static final DeferredHolder<SoundEvent, SoundEvent> TRIREALM_OPEN = register("trirealm_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> POMI_SLASH = register("pomi_slash");
    public static final DeferredHolder<SoundEvent, SoundEvent> POMI_VOLLEY = register("pomi_volley");
    public static final DeferredHolder<SoundEvent, SoundEvent> POMI_LANCE = register("pomi_lance");
    public static final DeferredHolder<SoundEvent, SoundEvent> POMI_RETREAT = register("pomi_retreat");
    public static final DeferredHolder<SoundEvent, SoundEvent> FALSE_WORLD_ENTER = register("false_world_enter");
    public static final DeferredHolder<SoundEvent, SoundEvent> PREFETCH_EXTRACT = register("prefetch_extract");
    public static final DeferredHolder<SoundEvent, SoundEvent> MINGZI_MANIFEST = register("mingzi_manifest");
    public static final DeferredHolder<SoundEvent, SoundEvent> MINGZI_PROJECT = register("mingzi_project");
    public static final DeferredHolder<SoundEvent, SoundEvent> MINGZI_DOORNAIL = register("mingzi_doornail");

    private WanYeSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, name);
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }
}
