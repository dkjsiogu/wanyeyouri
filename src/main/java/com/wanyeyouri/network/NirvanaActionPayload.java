package com.wanyeyouri.network;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 客户端 → 服务端发送的「万业有日涅槃无枝」战斗与快捷指令包。
 *
 * <p>携带精确锁定的过去虚影 {@code targetEchoUuid}，确保「斩过去（G 键）」模式下
 * 每一击皆如外科手术般精准斩断选中的单一过去残影，绝不波及现世或误劈大片地形！</p>
 */
public record NirvanaActionPayload(
        byte actionType,
        int targetEntityId,
        double ex, double ey, double ez,
        double lx, double ly, double lz,
        @Nullable UUID targetEchoUuid
) implements CustomPacketPayload {

    public static final byte ACTION_LEFT_SLASH = 0;
    public static final byte ACTION_MIRAGE_STRIKE = 1;
    public static final byte ACTION_TOGGLE_TERRAIN = 2;
    public static final byte ACTION_TOGGLE_PAST_MODE = 3;
    public static final byte ACTION_TOGGLE_TRIREALM = 4;
    public static final byte ACTION_TRIREALM_LEAP = 5;
    public static final byte ACTION_POMI_SLASH = 6;
    /** 破迷除信剑右键独立挥砍式（彻底告别照抄蓄力）。 */
    public static final byte ACTION_POMI_RIGHT_SLASH = 7;
    public static final byte ACTION_TOGGLE_FALSE_WORLD = 8;
    public static final byte ACTION_PREFETCH_EXTRACT = 9;
    public static final byte ACTION_CYCLE_POWER_SCALE = 11;
    /** 常世万法仙君 · 展开/收拢「本命神通 · 常世明子」（K 键或常世明子法印右键）。 */
    public static final byte ACTION_TOGGLE_CHANG_SHI_MING_ZI = 12;
    /** 常世万法仙君 · 「燃枝借法 · 跨六千年时间线投射」（M 键或潜行右键：把手里/快捷栏的法宝挂上燃烧青焰枝桠，投射化凡为仙！）。 */
    public static final byte ACTION_MINGZI_PROJECT_TREASURE = 13;
    /** 三真明子剑 · 短按切换背后三真法符阵半显剑柄威慑态。 */
    public static final byte ACTION_MINGZI_SWORD_DETERRENCE = 14;
    /** 三真明子剑 · 蓄力释放跨三千年天降 92 格「万业尸仙的门钉」因果镇压巨刃！ */
    public static final byte ACTION_MINGZI_DOORNAIL_STRIKE = 15;

    /** 兼容无过去虚影 UUID 的便捷构造器。 */
    public NirvanaActionPayload(byte actionType, int targetEntityId,
                                double ex, double ey, double ez,
                                double lx, double ly, double lz) {
        this(actionType, targetEntityId, ex, ey, ez, lx, ly, lz, null);
    }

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
        buf.writeBoolean(p.targetEchoUuid != null);
        if (p.targetEchoUuid != null) {
            buf.writeUUID(p.targetEchoUuid);
        }
    }

    private static NirvanaActionPayload decode(FriendlyByteBuf buf) {
        byte type = buf.readByte();
        int tid = buf.readVarInt();
        double ex = buf.readDouble(), ey = buf.readDouble(), ez = buf.readDouble();
        double lx = buf.readDouble(), ly = buf.readDouble(), lz = buf.readDouble();
        UUID echoId = buf.readBoolean() ? buf.readUUID() : null;
        return new NirvanaActionPayload(type, tid, ex, ey, ez, lx, ly, lz, echoId);
    }

    public boolean hasFiniteVectors() {
        return Double.isFinite(ex) && Double.isFinite(ey) && Double.isFinite(ez)
                && Double.isFinite(lx) && Double.isFinite(ly) && Double.isFinite(lz);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
