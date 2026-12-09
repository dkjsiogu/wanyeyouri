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
 * 服务端 → 客户端单播的「假世真界预取身」会话状态与未来预测同步包（协议 v7，全字段定界校验）。
 */
public record FalseWorldSyncPayload(
        boolean active,
        int sessionId,
        int revision,
        int remainingTicks,
        int maxTicks,
        double anchorX, double anchorY, double anchorZ,
        float anchorYaw,
        int totalMarkedBlades,
        List<FutureEchoEntry> echoes
) implements CustomPacketPayload {

    public static final int MAX_ECHOES = 32;
    public static final int MAX_TYPE_ID_LEN = 128;

    public record FutureEchoEntry(
            int entityId,
            UUID entityUuid,
            String entityTypeId,
            double curX, double curY, double curZ,
            double futureX, double futureY, double futureZ,
            float yaw,
            float width, float height,
            int markedBlades,
            float storedDamage
    ) {
    }

    public static final Type<FalseWorldSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "false_world_sync"));

    public static final StreamCodec<FriendlyByteBuf, FalseWorldSyncPayload> STREAM_CODEC =
            StreamCodec.of(FalseWorldSyncPayload::encode, FalseWorldSyncPayload::decode);

    private static double finite(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }

    private static float finite(float v) {
        return Float.isFinite(v) ? v : 0.0F;
    }

    private static void encode(FriendlyByteBuf buf, FalseWorldSyncPayload p) {
        buf.writeBoolean(p.active);
        buf.writeVarInt(p.sessionId);
        buf.writeVarInt(p.revision);
        buf.writeVarInt(Math.max(0, p.remainingTicks));
        buf.writeVarInt(Math.max(1, p.maxTicks));
        buf.writeDouble(finite(p.anchorX));
        buf.writeDouble(finite(p.anchorY));
        buf.writeDouble(finite(p.anchorZ));
        buf.writeFloat(finite(p.anchorYaw));
        buf.writeVarInt(Math.max(0, p.totalMarkedBlades));

        int count = Math.min(MAX_ECHOES, p.echoes == null ? 0 : p.echoes.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            FutureEchoEntry e = p.echoes.get(i);
            buf.writeVarInt(e.entityId);
            buf.writeUUID(e.entityUuid);
            String typeId = e.entityTypeId == null ? "" : e.entityTypeId;
            if (typeId.length() > MAX_TYPE_ID_LEN) typeId = typeId.substring(0, MAX_TYPE_ID_LEN);
            buf.writeUtf(typeId, MAX_TYPE_ID_LEN);
            buf.writeDouble(finite(e.curX));
            buf.writeDouble(finite(e.curY));
            buf.writeDouble(finite(e.curZ));
            buf.writeDouble(finite(e.futureX));
            buf.writeDouble(finite(e.futureY));
            buf.writeDouble(finite(e.futureZ));
            buf.writeFloat(finite(e.yaw));
            buf.writeFloat(Math.max(0.2F, Math.min(12.0F, finite(e.width))));
            buf.writeFloat(Math.max(0.2F, Math.min(16.0F, finite(e.height))));
            buf.writeVarInt(Math.max(0, Math.min(12, e.markedBlades)));
            buf.writeFloat(Math.max(0.0F, Math.min(10000.0F, finite(e.storedDamage))));
        }
    }

    private static FalseWorldSyncPayload decode(FriendlyByteBuf buf) {
        boolean active = buf.readBoolean();
        int sessionId = buf.readVarInt();
        int revision = buf.readVarInt();
        int remaining = Math.max(0, buf.readVarInt());
        int maxTicks = Math.max(1, buf.readVarInt());
        double ax = finite(buf.readDouble());
        double ay = finite(buf.readDouble());
        double az = finite(buf.readDouble());
        float ayaw = finite(buf.readFloat());
        int totalMarked = Math.max(0, buf.readVarInt());

        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ECHOES) {
            throw new IllegalArgumentException("Invalid FalseWorldSyncPayload echo count: " + count);
        }
        List<FutureEchoEntry> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int eid = buf.readVarInt();
            UUID uuid = buf.readUUID();
            String typeId = buf.readUtf(MAX_TYPE_ID_LEN);
            double cx = finite(buf.readDouble()), cy = finite(buf.readDouble()), cz = finite(buf.readDouble());
            double fx = finite(buf.readDouble()), fy = finite(buf.readDouble()), fz = finite(buf.readDouble());
            float yaw = finite(buf.readFloat());
            float w = Math.max(0.2F, Math.min(12.0F, finite(buf.readFloat())));
            float h = Math.max(0.2F, Math.min(16.0F, finite(buf.readFloat())));
            int marked = Math.max(0, Math.min(12, buf.readVarInt()));
            float dmg = Math.max(0.0F, Math.min(10000.0F, finite(buf.readFloat())));
            list.add(new FutureEchoEntry(eid, uuid, typeId, cx, cy, cz, fx, fy, fz, yaw, w, h, marked, dmg));
        }
        return new FalseWorldSyncPayload(active, sessionId, revision, remaining, maxTicks, ax, ay, az, ayaw, totalMarked, list);
    }

    public static FalseWorldSyncPayload inactive(int sessionId, int revision) {
        return new FalseWorldSyncPayload(false, sessionId, revision, 0, 1, 0, 0, 0, 0, 0, List.of());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
