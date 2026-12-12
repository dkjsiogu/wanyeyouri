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
        boolean preloadOnly,
        double camOffsetX, double camOffsetY, double camOffsetZ,
        int originX, int originY, int originZ,
        int sizeX, int sizeY, int sizeZ,
        int[] palette,
        int[] rleRuns,
        List<RealmEntitySnap> entities
) implements CustomPacketPayload {

    public TriRealmSyncPayload(byte realm,
                               double camOffsetX, double camOffsetY, double camOffsetZ,
                               int originX, int originY, int originZ,
                               int sizeX, int sizeY, int sizeZ,
                               int[] palette, int[] rleRuns, List<RealmEntitySnap> entities) {
        this(realm, false, camOffsetX, camOffsetY, camOffsetZ, originX, originY, originZ,
                sizeX, sizeY, sizeZ, palette, rleRuns, entities);
    }

    public static final byte REALM_DISABLE = -1;
    public static final byte REALM_NETHER = 0;
    public static final byte REALM_OVERWORLD = 1;
    public static final byte REALM_END = 2;
    public static final int MAX_PALETTE = 2048;
    public static final int MAX_RUNS = 131072;
    public static final int MAX_ENTITIES = 64;
    private static final int MAX_DIM_SIZE = 64;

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
        if (p.realm != REALM_DISABLE) {
            checkLength(p.sizeX, MAX_DIM_SIZE, "sizeX");
            checkLength(p.sizeY, MAX_DIM_SIZE, "sizeY");
            checkLength(p.sizeZ, MAX_DIM_SIZE, "sizeZ");
            checkLength(p.palette.length, MAX_PALETTE, "palette");
            checkLength(p.rleRuns.length, MAX_RUNS, "RLE runs");
            checkLength(p.entities.size(), MAX_ENTITIES, "entities");
        }
        buf.writeByte(p.realm);
        if (p.realm == REALM_DISABLE) return;
        buf.writeBoolean(p.preloadOnly);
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
            return new TriRealmSyncPayload(REALM_DISABLE, false, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                    new int[0], new int[0], List.of());
        }
        boolean preloadOnly = buf.readBoolean();
        double offX = buf.readDouble();
        double offY = buf.readDouble();
        double offZ = buf.readDouble();
        int ox = buf.readVarInt();
        int oy = buf.readVarInt();
        int oz = buf.readVarInt();
        int sx = checkLength(buf.readVarInt(), MAX_DIM_SIZE, "sizeX");
        int sy = checkLength(buf.readVarInt(), MAX_DIM_SIZE, "sizeY");
        int sz = checkLength(buf.readVarInt(), MAX_DIM_SIZE, "sizeZ");

        int pLen = checkLength(buf.readVarInt(), MAX_PALETTE, "palette");
        int[] palette = new int[pLen];
        for (int i = 0; i < pLen; i++) {
            palette[i] = buf.readVarInt();
        }
        int rLen = checkLength(buf.readVarInt(), MAX_RUNS, "RLE runs");
        int[] rle = new int[rLen];
        for (int i = 0; i < rLen; i++) {
            rle[i] = buf.readVarInt();
        }
        int eLen = checkLength(buf.readVarInt(), MAX_ENTITIES, "entities");
        List<RealmEntitySnap> entities = new ArrayList<>(eLen);
        for (int i = 0; i < eLen; i++) {
            entities.add(new RealmEntitySnap(
                    buf.readUtf(128),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat()
            ));
        }
        return new TriRealmSyncPayload(realm, preloadOnly, offX, offY, offZ, ox, oy, oz, sx, sy, sz, palette, rle, entities);
    }

    private static int checkLength(int length, int max, String field) {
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
