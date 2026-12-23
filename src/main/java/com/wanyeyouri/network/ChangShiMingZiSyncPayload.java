package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务端 → 客户端广播的「本命神通 · 常世明子」3D 神树、元神分身、挂枝十二法宝与背后半显三真明子剑同步包。
 */
public record ChangShiMingZiSyncPayload(
        int casterEntityId,
        boolean active,
        int sessionId,
        int remainingTicks,
        int maxTicks,
        boolean deterrenceActive,
        double treeX,
        double treeY,
        double treeZ,
        float treeYaw,
        List<ItemStack> branchRelics,
        ItemStack projectedVesselSample,
        int projectedEraYear
) implements CustomPacketPayload {

    public static final Type<ChangShiMingZiSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "chang_shi_ming_zi_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChangShiMingZiSyncPayload> STREAM_CODEC =
            StreamCodec.of(ChangShiMingZiSyncPayload::encode, ChangShiMingZiSyncPayload::decode);

    private static void encode(RegistryFriendlyByteBuf buf, ChangShiMingZiSyncPayload p) {
        buf.writeVarInt(p.casterEntityId);
        buf.writeBoolean(p.active);
        buf.writeVarInt(p.sessionId);
        buf.writeVarInt(p.remainingTicks);
        buf.writeVarInt(p.maxTicks);
        buf.writeBoolean(p.deterrenceActive);
        buf.writeDouble(p.treeX);
        buf.writeDouble(p.treeY);
        buf.writeDouble(p.treeZ);
        buf.writeFloat(p.treeYaw);
        int count = p.branchRelics == null ? 0 : Math.min(12, p.branchRelics.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.branchRelics.get(i));
        }
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf,
                p.projectedVesselSample == null ? ItemStack.EMPTY : p.projectedVesselSample);
        buf.writeVarInt(p.projectedEraYear);
    }

    private static ChangShiMingZiSyncPayload decode(RegistryFriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        boolean active = buf.readBoolean();
        int sid = buf.readVarInt();
        int rem = buf.readVarInt();
        int max = buf.readVarInt();
        boolean det = buf.readBoolean();
        double tx = buf.readDouble(), ty = buf.readDouble(), tz = buf.readDouble();
        float tyaw = buf.readFloat();
        int count = Math.clamp(buf.readVarInt(), 0, 12);
        List<ItemStack> relics = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            relics.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
        }
        ItemStack sample = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        int era = buf.readVarInt();
        return new ChangShiMingZiSyncPayload(entityId, active, sid, rem, max, det,
                tx, ty, tz, tyaw, relics, sample, era);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
