package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.NirvanaBladeItem;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;

/** 网络包注册与双向收发工具（端侧安全解耦，专服零客户端类依赖）。 */
public final class WanYeNetworking {
    private static volatile Consumer<NirvanaEffectPayload> clientHandler = p -> {};
    private static volatile Consumer<TemporalEchoPayload> temporalHandler = p -> {};
    private static volatile Consumer<TriRealmSyncPayload> triRealmHandler = p -> {};
    private static volatile Runnable mirageStrikeDispatcher = () -> {};

    private WanYeNetworking() {
    }

    public static void setClientHandler(Consumer<NirvanaEffectPayload> handler) {
        clientHandler = handler;
    }

    public static void setTemporalHandler(Consumer<TemporalEchoPayload> handler) {
        temporalHandler = handler;
    }

    public static void setTriRealmHandler(Consumer<TriRealmSyncPayload> handler) {
        triRealmHandler = handler;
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
                .versioned("5")
                .playToClient(NirvanaEffectPayload.TYPE, NirvanaEffectPayload.STREAM_CODEC, WanYeNetworking::handleClient)
                .playToClient(TemporalEchoPayload.TYPE, TemporalEchoPayload.STREAM_CODEC, WanYeNetworking::handleTemporal)
                .playToClient(TriRealmSyncPayload.TYPE, TriRealmSyncPayload.STREAM_CODEC, WanYeNetworking::handleTriRealm)
                .playToServer(NirvanaActionPayload.TYPE, NirvanaActionPayload.STREAM_CODEC, WanYeNetworking::handleServer);
    }

    private static void handleClient(NirvanaEffectPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> clientHandler.accept(payload));
    }

    private static void handleTemporal(TemporalEchoPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> temporalHandler.accept(payload));
    }

    private static void handleTriRealm(TriRealmSyncPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> triRealmHandler.accept(payload));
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

    public static void sendToPlayer(ServerPlayer target, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(target, payload);
    }

    public static void sendToServer(NirvanaActionPayload payload) {
        PacketDistributor.sendToServer(payload);
    }
}
