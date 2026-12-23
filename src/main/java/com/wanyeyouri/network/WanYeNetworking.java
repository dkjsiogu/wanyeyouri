package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.falseworld.FalseWorldEngine;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.mingzi.ChangShiMingZiEngine;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** 网络包注册与双向收发工具（端侧安全解耦，专服零客户端类依赖）。 */
public final class WanYeNetworking {
    private static volatile Consumer<NirvanaEffectPayload> clientHandler = p -> {};
    private static volatile Consumer<TemporalEchoPayload> temporalHandler = p -> {};
    private static volatile Consumer<TriRealmSyncPayload> triRealmHandler = p -> {};
    private static volatile Consumer<FalseWorldSyncPayload> falseWorldHandler = p -> {};
    private static volatile Consumer<ChangShiMingZiSyncPayload> mingZiSyncHandler = p -> {};
    private static volatile Runnable mirageStrikeDispatcher = () -> {};
    private static volatile Runnable poMiRightSlashDispatcher = () -> {};
    private static volatile Consumer<Boolean> sealUseDispatcher = s -> {};
    private static volatile Consumer<Boolean> mingZiSealUseDispatcher = s -> {};
    private static volatile Runnable mingZiProjectDispatcher = () -> {};
    private static volatile Runnable mingZiDeterrenceDispatcher = () -> {};
    private static volatile IntConsumer mingZiDoorNailDispatcher = u -> {};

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

    public static void setFalseWorldHandler(Consumer<FalseWorldSyncPayload> handler) {
        falseWorldHandler = handler;
    }

    public static void setMingZiSyncHandler(Consumer<ChangShiMingZiSyncPayload> handler) {
        mingZiSyncHandler = handler;
    }

    public static void setMirageStrikeDispatcher(Runnable dispatcher) {
        mirageStrikeDispatcher = dispatcher;
    }

    public static void triggerClientMirageStrike() {
        mirageStrikeDispatcher.run();
    }

    public static void setPoMiRightSlashDispatcher(Runnable dispatcher) {
        poMiRightSlashDispatcher = dispatcher;
    }

    public static void triggerClientPoMiRightSlash() {
        poMiRightSlashDispatcher.run();
    }

    public static void setSealUseDispatcher(Consumer<Boolean> dispatcher) {
        sealUseDispatcher = dispatcher;
    }

    public static void triggerClientSealUse(boolean sneaking) {
        sealUseDispatcher.accept(sneaking);
    }

    public static void setMingZiSealUseDispatcher(Consumer<Boolean> dispatcher) {
        mingZiSealUseDispatcher = dispatcher;
    }

    public static void triggerClientMingZiSealUse(boolean sneaking) {
        mingZiSealUseDispatcher.accept(sneaking);
    }

    public static void setMingZiProjectDispatcher(Runnable dispatcher) {
        mingZiProjectDispatcher = dispatcher;
    }

    public static void triggerClientMingZiProject() {
        mingZiProjectDispatcher.run();
    }

    public static void setMingZiDeterrenceDispatcher(Runnable dispatcher) {
        mingZiDeterrenceDispatcher = dispatcher;
    }

    public static void triggerClientMingZiDeterrence() {
        mingZiDeterrenceDispatcher.run();
    }

    public static void setMingZiDoorNailDispatcher(IntConsumer dispatcher) {
        mingZiDoorNailDispatcher = dispatcher;
    }

    public static void triggerClientMingZiDoorNail(int usedTicks) {
        mingZiDoorNailDispatcher.accept(usedTicks);
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(WanYeNetworking::onRegisterPayloads);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(WanYeYouRi.MOD_ID)
                .versioned("9")
                .playToClient(NirvanaEffectPayload.TYPE, NirvanaEffectPayload.STREAM_CODEC, WanYeNetworking::handleClient)
                .playToClient(TemporalEchoPayload.TYPE, TemporalEchoPayload.STREAM_CODEC, WanYeNetworking::handleTemporal)
                .playToClient(TriRealmSyncPayload.TYPE, TriRealmSyncPayload.STREAM_CODEC, WanYeNetworking::handleTriRealm)
                .playToClient(FalseWorldSyncPayload.TYPE, FalseWorldSyncPayload.STREAM_CODEC, WanYeNetworking::handleFalseWorld)
                .playToClient(ChangShiMingZiSyncPayload.TYPE, ChangShiMingZiSyncPayload.STREAM_CODEC, WanYeNetworking::handleMingZiSync)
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

    private static void handleFalseWorld(FalseWorldSyncPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> falseWorldHandler.accept(payload));
    }

    private static void handleMingZiSync(ChangShiMingZiSyncPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> mingZiSyncHandler.accept(payload));
    }

    private static void handleServer(NirvanaActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) {
                byte type = payload.actionType();
                if ((type >= NirvanaActionPayload.ACTION_LEFT_SLASH && type <= NirvanaActionPayload.ACTION_TRIREALM_LEAP)
                        || type == NirvanaActionPayload.ACTION_CYCLE_POWER_SCALE) {
                    NirvanaBladeItem.handleActionPacket(sp, payload);
                } else if (type >= NirvanaActionPayload.ACTION_POMI_SLASH
                        && type <= NirvanaActionPayload.ACTION_PREFETCH_EXTRACT) {
                    FalseWorldEngine.handleActionPacket(sp, payload);
                } else if (type >= NirvanaActionPayload.ACTION_TOGGLE_CHANG_SHI_MING_ZI
                        && type <= NirvanaActionPayload.ACTION_MINGZI_DOORNAIL_STRIKE) {
                    ChangShiMingZiEngine.handleActionPacket(sp, payload);
                }
            }
        });
    }

    public static void broadcast(ServerPlayer source, NirvanaEffectPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source, payload);
    }

    public static void broadcastPayload(ServerPlayer source, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source, payload);
    }

    public static void broadcastNear(ServerLevel level, double x, double y, double z, double radius,
                                     NirvanaEffectPayload payload) {
        PacketDistributor.sendToPlayersNear(level, null, x, y, z, radius, payload);
    }

    public static void sendToPlayer(ServerPlayer target, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(target, payload);
    }

    public static void sendToServer(NirvanaActionPayload payload) {
        PacketDistributor.sendToServer(payload);
    }
}
