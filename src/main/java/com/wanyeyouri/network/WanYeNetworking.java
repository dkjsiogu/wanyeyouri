package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaBladeItem;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

/** 网络包注册与双向收发工具（端侧安全解耦，专服零客户端类依赖）。 */
public final class WanYeNetworking {
    private static volatile Consumer<NirvanaEffectPayload> clientHandler = p -> {};
    private static volatile Runnable mirageStrikeDispatcher = () -> {};

    private WanYeNetworking() {
    }

    public static void setClientHandler(Consumer<NirvanaEffectPayload> handler) {
        clientHandler = handler;
    }

    public static void setMirageStrikeDispatcher(Runnable dispatcher) {
        mirageStrikeDispatcher = dispatcher;
    }

    public static void triggerClientMirageStrike() {
        mirageStrikeDispatcher.run();
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(WanYeNetworking::onRegisterPayloads);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(WanYeYouRi.MOD_ID)
                .versioned("2")
                .playToClient(NirvanaEffectPayload.TYPE, NirvanaEffectPayload.STREAM_CODEC, WanYeNetworking::handleClient)
                .playToServer(NirvanaActionPayload.TYPE, NirvanaActionPayload.STREAM_CODEC, WanYeNetworking::handleServer);
    }

    private static void handleClient(NirvanaEffectPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> clientHandler.accept(payload));
    }

    private static void handleServer(NirvanaActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) {
                NirvanaBladeItem.handleActionPacket(sp, payload);
            }
        });
    }

    public static void broadcast(ServerPlayer source, NirvanaEffectPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source, payload);
    }

    public static void sendToServer(NirvanaActionPayload payload) {
        PacketDistributor.sendToServer(payload);
    }
}
