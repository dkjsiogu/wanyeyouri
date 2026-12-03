package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务端 → 客户端流式同步的「三界同观」沉浸式传送门级维度快照包（RLE 压缩，49×29×49 深邃视景！）。
 *
 * <p>携带精确锚点偏移 {@code (camOffsetX, camOffsetY, camOffsetZ)}，让下界开阔熔岩洞窟与
 * 末地传送门主岛（含黑曜石柱、末影水晶、末影龙）与玩家当前移动/转头 1:1 丝滑联动，
 * 且鼠标点击对应分屏即可直接跃迁至画面所见的真实维度坐标！</p>
 */
public record TriRealmSyncPayload(
        byte realm,
        double camOffsetX, double camOffsetY, double camOffsetZ,
        int originX, int originY, int originZ,
        int sizeX, int sizeY, int sizeZ,
        int[] palette,
        int[] rleRuns,
        List<RealmEntitySnap> entities
) implements CustomPacketPayload {

    public static final byte REALM_DISABLE = -1;
    public static final byte REALM_NETHER = 0;
    public static final byte REALM_OVERWORLD = 1;
    public static final byte REALM_END = 2;

    public record RealmEntitySnap(
            String entityTypeId,
            double x, double y, double z,
            float yaw,
            float width,
            float height
    ) {
    }

    public static final Type<TriRealmSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "trirealm_sync"));

    public static final StreamCodec<FriendlyByteBuf, TriRealmSyncPayload> STREAM_CODEC =
            StreamCodec.of(TriRealmSyncPayload::encode, TriRealmSyncPayload::decode);

    private static void encode(FriendlyByteBuf buf, TriRealmSyncPayload p) {
        buf.writeByte(p.realm);
        if (p.realm == REALM_DISABLE) return;
        buf.writeDouble(p.camOffsetX);
        buf.writeDouble(p.camOffsetY);
        buf.writeDouble(p.camOffsetZ);
        buf.writeVarInt(p.originX);
        buf.writeVarInt(p.originY);
        buf.writeVarInt(p.originZ);
        buf.writeVarInt(p.sizeX);
        buf.writeVarInt(p.sizeY);
        buf.writeVarInt(p.sizeZ);

        buf.writeVarInt(p.palette.length);
        for (int stateId : p.palette) {
            buf.writeVarInt(stateId);
        }
        buf.writeVarInt(p.rleRuns.length);
        for (int run : p.rleRuns) {
            buf.writeVarInt(run);
        }
        buf.writeVarInt(p.entities.size());
        for (RealmEntitySnap e : p.entities) {
            buf.writeUtf(e.entityTypeId, 128);
            buf.writeDouble(e.x);
            buf.writeDouble(e.y);
            buf.writeDouble(e.z);
            buf.writeFloat(e.yaw);
            buf.writeFloat(e.width);
            buf.writeFloat(e.height);
        }
    }

    private static TriRealmSyncPayload decode(FriendlyByteBuf buf) {
        byte realm = buf.readByte();
        if (realm == REALM_DISABLE) {
            return new TriRealmSyncPayload(REALM_DISABLE, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    new int[0], new int[0], List.of());
        }
        double offX = buf.readDouble();
        double offY = buf.readDouble();
        double offZ = buf.readDouble();
        int ox = buf.readVarInt();
        int oy = buf.readVarInt();
        int oz = buf.readVarInt();
        int sx = Math.min(64, buf.readVarInt());
        int sy = Math.min(44, buf.readVarInt());
        int sz = Math.min(64, buf.readVarInt());

        int pLen = Math.min(2048, buf.readVarInt());
        int[] palette = new int[pLen];
        for (int i = 0; i < pLen; i++) {
            palette[i] = buf.readVarInt();
        }
        int rLen = Math.min(262144, buf.readVarInt());
        int[] rle = new int[rLen];
        for (int i = 0; i < rLen; i++) {
            rle[i] = buf.readVarInt();
        }
        int eLen = Math.min(128, buf.readVarInt());
        List<RealmEntitySnap> entities = new ArrayList<>(eLen);
        for (int i = 0; i < eLen; i++) {
            entities.add(new RealmEntitySnap(
                    buf.readUtf(128),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat()
            ));
        }
        return new TriRealmSyncPayload(realm, offX, offY, offZ, ox, oy, oz, sx, sy, sz, palette, rle, entities);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
