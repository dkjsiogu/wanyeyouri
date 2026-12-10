package com.wanyeyouri;

import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeAttachments;
import com.wanyeyouri.registry.WanYeParticles;
import com.wanyeyouri.registry.WanYeSounds;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 万业有日涅槃无枝 (Wan Ye You Ri · Nirvana Branchless)
 *
 * <p>复刻国漫《日月同错》中万业所持神兵：焦黑枯枝护手、炽红纵裂燃木巨刃、
 * 3D 立体纯白捧日枯枝笼、悬空旋转金色螺旋【日】，以及「万业蜃楼」、「涅槃日炎柱」与「此【日】」领域。</p>
 */
@Mod(WanYeYouRi.MOD_ID)
public final class WanYeYouRi {
    public static final String MOD_ID = "wanyeyouri";
    public static final Logger LOGGER = LoggerFactory.getLogger("wanyeyouri");

    public WanYeYouRi(IEventBus modEventBus, ModContainer modContainer) {
        WanYeItems.register(modEventBus);
        WanYeAttachments.TYPES.register(modEventBus);
        WanYeParticles.register(modEventBus);
        WanYeSounds.register(modEventBus);
        WanYeNetworking.register(modEventBus);
    }
}
