package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端发送的「万业有日涅槃无枝」战斗与剑境指令包。
 */
public record NirvanaActionPayload(
        byte actionType,
        int targetEntityId,
        double ex, double ey, double ez,
        double lx, double ly, double lz
) implements CustomPacketPayload {

    public static final byte ACTION_LEFT_SLASH = 0;
    public static final byte ACTION_MIRAGE_STRIKE = 1;
    public static final byte ACTION_TOGGLE_TERRAIN = 2;
    /** 切换剑境：现世（斩现在）⇄ 溯往（斩过去）。 */
    public static final byte ACTION_TOGGLE_PAST_MODE = 3;
    /** 开关「三界同观 · 三界同斩」三分屏。 */
    public static final byte ACTION_TOGGLE_TRIREALM = 4;
    /** 鼠标点击三界分屏中的某一界，直接跃迁至该真实维度（targetEntityId = REALM_NETHER / OVERWORLD / END）。 */
    public static final byte ACTION_TRIREALM_LEAP = 5;
    /** 显式设置剑境模式（targetEntityId: 0=现世, 1=溯往）。 */
    public static final byte ACTION_SET_PAST_MODE = 6;

    public static final Type<NirvanaActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "nirvana_action"));

    public static final StreamCodec<FriendlyByteBuf, NirvanaActionPayload> STREAM_CODEC =
            StreamCodec.of(NirvanaActionPayload::encode, NirvanaActionPayload::decode);

    private static void encode(FriendlyByteBuf buf, NirvanaActionPayload p) {
        buf.writeByte(p.actionType);
        buf.writeVarInt(p.targetEntityId);
        buf.writeDouble(p.ex);
        buf.writeDouble(p.ey);
        buf.writeDouble(p.ez);
        buf.writeDouble(p.lx);
        buf.writeDouble(p.ly);
        buf.writeDouble(p.lz);
    }

    private static NirvanaActionPayload decode(FriendlyByteBuf buf) {
        return new NirvanaActionPayload(
                buf.readByte(),
                buf.readVarInt(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
