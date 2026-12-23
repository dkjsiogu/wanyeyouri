package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 客户端广播的「万业有日涅槃无枝」3D 战斗特效同步包。
 */
public record NirvanaEffectPayload(
        byte effectType,
        int entityId,
        double sx, double sy, double sz,
        double ex, double ey, double ez,
        float param1,
        float param2
) implements CustomPacketPayload {

    public static final byte TYPE_SLASH = 0;
    public static final byte TYPE_SOLAR_BEAM = 1;
    public static final byte TYPE_GREAT_SUN = 2;
    public static final byte TYPE_MIRAGE_DECAPITATION = 3;
    public static final byte TYPE_CAUSAL_LIGHTNING = 4;
    public static final byte TYPE_CAUSAL_CORRECTION_HUD = 5;
    public static final byte TYPE_TEMPORAL_SNAP = 6;
    public static final byte TYPE_TRIREALM_STATE = 7;
    public static final byte TYPE_FALSE_WORLD_STATE = 8;
    public static final byte TYPE_INK_SLICE_REWRITE = 9;
    public static final byte TYPE_POMI_SLASH = 10;
    public static final byte TYPE_POMI_BLADE_VOLLEY = 11;
    public static final byte TYPE_POMI_LANCE_BEAM = 12;
    public static final byte TYPE_POMI_RETREAT_VORTEX = 13;
    public static final byte TYPE_PREFETCH_EXTRACT_BURST = 14;
    public static final byte TYPE_POWER_UNLEASH = 15;
    public static final byte TYPE_POMI_RIGHT_SLASH = 16;
    public static final byte TYPE_PREFETCH_WORLD_RIPPLE = 17;
    public static final byte TYPE_CONDEMNED_MARK_PULSE = 18;
    public static final byte TYPE_NIRVANA_THRUST = 19;
    /** 常世明子 · 跨时空 68 格「三真明子剑 · 门钉巨刃」天降贯杀演出（sx/sy/sz=施法者悬柄坐标, ex/ey/ez=跨时空落剑点, param1=雷罚道数, param2=持续tick）。 */
    public static final byte TYPE_MINGZI_DOORNAIL_DESCENT = 20;
    /** 常世明子 · 燃枝借法时间线投射流光弧（sx/sy/sz=燃烧枝桠法宝坐标, ex/ey/ez=受赐凡器/生灵坐标, param1=时代跨度归一化, param2=法宝槽序号）。 */
    public static final byte TYPE_MINGZI_BRANCH_PROJECTION = 21;
    /** 常世明子 · 十二法宝流光斩击/乞丐破碗神通金青大爆（sx/sy/sz=起点, ex/ey/ez=命中点, param1=槽位/类型, param2=威力倍率）。 */
    public static final byte TYPE_MINGZI_RELIC_BURST = 22;
    /** 常世明子 · 原漫水墨横幅演出（param1=0「本命神通 · 常世明子」, param1=1「三真明子剑 · 跨世门钉」, param1=2「燃枝借法 · 万法同流」）。 */
    public static final byte TYPE_MINGZI_TITLE_BANNER = 23;

    public static final Type<NirvanaEffectPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "nirvana_effect"));

    public static final StreamCodec<FriendlyByteBuf, NirvanaEffectPayload> STREAM_CODEC =
            StreamCodec.of(NirvanaEffectPayload::encode, NirvanaEffectPayload::decode);

    private static void encode(FriendlyByteBuf buf, NirvanaEffectPayload p) {
        buf.writeByte(p.effectType);
        buf.writeVarInt(p.entityId);
        buf.writeDouble(p.sx);
        buf.writeDouble(p.sy);
        buf.writeDouble(p.sz);
        buf.writeDouble(p.ex);
        buf.writeDouble(p.ey);
        buf.writeDouble(p.ez);
        buf.writeFloat(p.param1);
        buf.writeFloat(p.param2);
    }

    private static NirvanaEffectPayload decode(FriendlyByteBuf buf) {
        return new NirvanaEffectPayload(
                buf.readByte(),
                buf.readVarInt(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
