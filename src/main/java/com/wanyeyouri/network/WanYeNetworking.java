package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

/** 网络包注册与服务端广播工具（端侧安全解耦，专服零客户端类依赖）。 */
public final class WanYeNetworking {
    private static volatile Consumer<NirvanaEffectPayload> clientHandler = p -> {};

    private WanYeNetworking() {
    }

    public static void setClientHandler(Consumer<NirvanaEffectPayload> handler) {
        clientHandler = handler;
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(WanYeNetworking::onRegisterPayloads);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(WanYeYouRi.MOD_ID)
                .versioned("1")
                .playToClient(NirvanaEffectPayload.TYPE, NirvanaEffectPayload.STREAM_CODEC, WanYeNetworking::handleClient);
    }

    private static void handleClient(NirvanaEffectPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> clientHandler.accept(payload));
    }

    public static void broadcast(ServerPlayer source, NirvanaEffectPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source, payload);
    }
}
