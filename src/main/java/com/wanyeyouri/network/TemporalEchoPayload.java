package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 服务端 → 客户端同步的「斩三世」过去/未来虚影与命运锁定快照包。
 */
public record TemporalEchoPayload(
        boolean sightEnabled,
        List<EchoEntry> entries
) implements CustomPacketPayload {

    public static final byte KIND_PAST = 0;
    public static final byte KIND_FUTURE = 1;
    public static final byte KIND_FATE_LOCKED = 2;

    public record EchoEntry(
            byte kind,
            int entityId,
            UUID entityUuid,
            String entityTypeId,
            double echoX, double echoY, double echoZ,
            double curX, double curY, double curZ,
            float yaw,
            float width,
            float height,
            float progress
    ) {
    }

    public static final Type<TemporalEchoPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "temporal_echo"));

    public static final StreamCodec<FriendlyByteBuf, TemporalEchoPayload> STREAM_CODEC =
            StreamCodec.of(TemporalEchoPayload::encode, TemporalEchoPayload::decode);

    private static void encode(FriendlyByteBuf buf, TemporalEchoPayload p) {
        buf.writeBoolean(p.sightEnabled);
        buf.writeVarInt(p.entries.size());
        for (EchoEntry e : p.entries) {
            buf.writeByte(e.kind);
            buf.writeVarInt(e.entityId);
            buf.writeUUID(e.entityUuid);
            buf.writeUtf(e.entityTypeId, 128);
            buf.writeDouble(e.echoX);
            buf.writeDouble(e.echoY);
            buf.writeDouble(e.echoZ);
            buf.writeDouble(e.curX);
            buf.writeDouble(e.curY);
            buf.writeDouble(e.curZ);
            buf.writeFloat(e.yaw);
            buf.writeFloat(e.width);
            buf.writeFloat(e.height);
            buf.writeFloat(e.progress);
        }
    }

    private static TemporalEchoPayload decode(FriendlyByteBuf buf) {
        boolean enabled = buf.readBoolean();
        int count = Math.min(256, buf.readVarInt());
        List<EchoEntry> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(new EchoEntry(
                    buf.readByte(),
                    buf.readVarInt(),
                    buf.readUUID(),
                    buf.readUtf(128),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat()
            ));
        }
        return new TemporalEchoPayload(enabled, list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
