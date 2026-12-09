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
 * 服务端 → 客户端同步的「溯往（斩过去）」多帧历史残影链快照包。
 *
 * <p>「万业有日涅槃无枝」代表无法越过的此【日】——只斩现在与过去，绝无明日未来。
 * 每条过去虚影携带最多 4 帧递减残影轨迹点与因果标记，用于渲染电影级水墨青影长链与「溯往蜃楼」锁定阵！</p>
 */
public record TemporalEchoPayload(
        boolean pastModeEnabled,
        List<PastEchoEntry> entries
) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 64;
    private static final int MAX_TRAIL = 8;

    public record TrailNode(double x, double y, double z, float yaw) {
    }

    public record PastEchoEntry(
            int entityId,
            UUID entityUuid,
            String entityTypeId,
            double echoX, double echoY, double echoZ,
            double curX, double curY, double curZ,
            float yaw, float headYaw, float xRot,
            float width,
            float height,
            float lingerRatio,
            boolean hasUndoableActions,
            List<TrailNode> trail
    ) {
    }

    public static final Type<TemporalEchoPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "temporal_echo"));

    public static final StreamCodec<FriendlyByteBuf, TemporalEchoPayload> STREAM_CODEC =
            StreamCodec.of(TemporalEchoPayload::encode, TemporalEchoPayload::decode);

    private static void encode(FriendlyByteBuf buf, TemporalEchoPayload p) {
        buf.writeBoolean(p.pastModeEnabled);
        List<PastEchoEntry> entries = p.entries.subList(0, Math.min(p.entries.size(), MAX_ENTRIES));
        buf.writeVarInt(entries.size());
        for (PastEchoEntry e : entries) {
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
            buf.writeFloat(e.headYaw);
            buf.writeFloat(e.xRot);
            buf.writeFloat(e.width);
            buf.writeFloat(e.height);
            buf.writeFloat(e.lingerRatio);
            buf.writeBoolean(e.hasUndoableActions);
            List<TrailNode> trail = e.trail.subList(0, Math.min(e.trail.size(), MAX_TRAIL));
            buf.writeVarInt(trail.size());
            for (TrailNode n : trail) {
                buf.writeDouble(n.x);
                buf.writeDouble(n.y);
                buf.writeDouble(n.z);
                buf.writeFloat(n.yaw);
            }
        }
    }

    private static TemporalEchoPayload decode(FriendlyByteBuf buf) {
        boolean enabled = buf.readBoolean();
        int count = readLength(buf, MAX_ENTRIES, "echo entries");
        List<PastEchoEntry> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int entityId = buf.readVarInt();
            UUID uuid = buf.readUUID();
            String typeId = buf.readUtf(128);
            double ex = buf.readDouble(), ey = buf.readDouble(), ez = buf.readDouble();
            double cx = buf.readDouble(), cy = buf.readDouble(), cz = buf.readDouble();
            float yaw = buf.readFloat();
            float headYaw = buf.readFloat();
            float xRot = buf.readFloat();
            float w = buf.readFloat();
            float h = buf.readFloat();
            float linger = buf.readFloat();
            boolean hasActions = buf.readBoolean();
            int tLen = readLength(buf, MAX_TRAIL, "trail nodes");
            List<TrailNode> trail = new ArrayList<>(tLen);
            for (int k = 0; k < tLen; k++) {
                trail.add(new TrailNode(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()));
            }
            list.add(new PastEchoEntry(entityId, uuid, typeId, ex, ey, ez, cx, cy, cz,
                    yaw, headYaw, xRot, w, h, linger, hasActions, trail));
        }
        return new TemporalEchoPayload(enabled, list);
    }

    private static int readLength(FriendlyByteBuf buf, int max, String field) {
        int length = buf.readVarInt();
        if (length < 0 || length > max) {
            throw new IllegalArgumentException("Invalid " + field + " length: " + length);
        }
        return length;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
