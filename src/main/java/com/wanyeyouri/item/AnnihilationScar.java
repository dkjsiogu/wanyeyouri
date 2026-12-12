package com.wanyeyouri.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

import static com.wanyeyouri.item.NirvanaSkillProfile.*;

public record AnnihilationScar(long seq, UUID castId, UUID ownerUuid, long runId, double ox, double oz,
                               double fx, double fz, double rx, double rz, boolean verticalMode, double startDist,
                               double baseHalfW, double fanSlope, double vertRadius, int yCutMin, int yCutMax,
                               long edgeSeed, boolean active) {
    public static AnnihilationScar create(ServerLevel level, UUID cast, UUID owner, long run, Vec3 feet, Vec3 direction) {
        return create(level, cast, owner, run, feet, direction, 1.0);
    }

    public static AnnihilationScar create(ServerLevel level, UUID cast, UUID owner, long run, Vec3 feet, Vec3 direction, double widthMult) {
        Vec3 look = direction.normalize();
        boolean vertical = Math.abs(look.y) >= 0.78;
        double length = Math.hypot(look.x, look.z);
        double fx = vertical || length == 0 ? 0 : look.x / length;
        double fz = vertical || length == 0 ? 1 : look.z / length;
        double mult = Math.max(1.0, Math.min(2.5, widthMult));
        return new AnnihilationScar(0, cast, owner, run, feet.x, feet.z, fx, fz, -fz, fx, vertical,
                HORIZON_START_DIST, HORIZON_BASE_HALF_W * mult, HORIZON_FAN_SLOPE, HORIZON_VERTICAL_RADIUS * mult,
                NirvanaTerrainSculptor.horizonMinY(level, feet, look), NirvanaTerrainSculptor.horizonMaxY(level, feet, look),
                cast.getLeastSignificantBits(), true);
    }

    AnnihilationScar withSequence(long sequence) {
        return new AnnihilationScar(sequence, castId, ownerUuid, runId, ox, oz, fx, fz, rx, rz, verticalMode,
                startDist, baseHalfW, fanSlope, vertRadius, yCutMin, yCutMax, edgeSeed, active);
    }

    /** Project the chunk AABB onto the cap and both sloping edges. All arithmetic is in world-space doubles. */
    public boolean intersectsChunk(int cx, int cz) {
        if (!active || yCutMin > yCutMax) return false;
        return overlapsFootprint(cx * 16.0 + 8.0 - ox, cz * 16.0 + 8.0 - oz,
                8, 8, HORIZON_CLIFF_MARGIN, Double.POSITIVE_INFINITY);
    }

    /** 0 = untouched, 1 = clear, 2 = char. Sample at column centers, including the mouth of the fan. */
    byte columnMode(double x, double z, double length) {
        double dx = x - ox, dz = z - oz;
        if (verticalMode) {
            double distanceSq = dx * dx + dz * dz;
            double outer = vertRadius + HORIZON_CLIFF_MARGIN;
            if (distanceSq <= vertRadius * vertRadius) return 1;
            return (byte) (distanceSq <= outer * outer ? 2 : 0);
        }
        double along = dx * fx + dz * fz;
        if (along < startDist - HORIZON_CLIFF_MARGIN || along > length) return 0;
        double lat = Math.abs(dx * rx + dz * rz);
        double width = baseHalfW + Math.max(0, along - startDist) * fanSlope;
        if (along >= startDist && lat <= width) return 1;
        return (byte) (lat <= width + HORIZON_CLIFF_MARGIN ? 2 : 0);
    }

    boolean intersectsEntity(AABB box, double length) {
        if (box.maxY < yCutMin || box.minY > yCutMax + 1.0) return false;
        return overlapsFootprint((box.minX + box.maxX) * 0.5 - ox, (box.minZ + box.maxZ) * 0.5 - oz,
                box.getXsize() * 0.5, box.getZsize() * 0.5, 0, length);
    }

    private boolean overlapsFootprint(double x, double z, double hx, double hz, double margin, double length) {
        if (verticalMode) {
            double dx = Math.max(0, Math.abs(x) - hx), dz = Math.max(0, Math.abs(z) - hz);
            return dx * dx + dz * dz <= (vertRadius + margin) * (vertRadius + margin);
        }
        double along = x * fx + z * fz;
        double forwardExtent = hx * Math.abs(fx) + hz * Math.abs(fz);
        if (along + forwardExtent < startDist - margin || along - forwardExtent > length) return false;

        double lat = x * rx + z * rz;
        double width = baseHalfW + margin;
        // The cliff at the mouth is a short rectangle, followed by the expanding fan.
        double halfDepth = margin * 0.5, capCenter = startDist - halfDepth;
        if (margin > 0 && Math.abs(along - capCenter) <= halfDepth + forwardExtent
                && Math.abs(lat) <= width + hx * Math.abs(rx) + hz * Math.abs(rz)
                && Math.abs(x - capCenter * fx) <= hx + Math.abs(fx) * halfDepth + Math.abs(rx) * width
                && Math.abs(z - capCenter * fz) <= hz + Math.abs(fz) * halfDepth + Math.abs(rz) * width) return true;
        if (along + forwardExtent < startDist) return false;
        double w = width + (along - startDist) * fanSlope;
        return lat <= w + hx * Math.abs(rx - fanSlope * fx) + hz * Math.abs(rz - fanSlope * fz)
                && -lat <= w + hx * Math.abs(rx + fanSlope * fx) + hz * Math.abs(rz + fanSlope * fz)
                && overlapsAxis(x, hx, fx, rx, width, length) && overlapsAxis(z, hz, fz, rz, width, length);
    }

    private boolean overlapsAxis(double center, double extent, double forward, double right, double width, double length) {
        double spread = Math.abs(right);
        double min = startDist * forward - spread * width, max = startDist * forward + spread * width;
        // Only extend an outward ray, so axial shots never evaluate zero times infinity.
        double left = forward - spread * fanSlope, rightward = forward + spread * fanSlope;
        if (left < 0) min += left * (length - startDist);
        if (rightward > 0) max += rightward * (length - startDist);
        return center + extent >= min && center - extent <= max;
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("seq", seq);
        t.putUUID("cast", castId);
        t.putUUID("owner", ownerUuid);
        t.putLong("run", runId);
        t.putDouble("ox", ox);
        t.putDouble("oz", oz);
        t.putDouble("fx", fx);
        t.putDouble("fz", fz);
        t.putDouble("rx", rx);
        t.putDouble("rz", rz);
        t.putBoolean("vertical", verticalMode);
        t.putDouble("start", startDist);
        t.putDouble("width", baseHalfW);
        t.putDouble("slope", fanSlope);
        t.putDouble("radius", vertRadius);
        t.putInt("minY", yCutMin);
        t.putInt("maxY", yCutMax);
        t.putLong("seed", edgeSeed);
        t.putBoolean("active", active);
        return t;
    }

    static AnnihilationScar load(CompoundTag t) {
        return new AnnihilationScar(t.getLong("seq"), t.getUUID("cast"), t.getUUID("owner"), t.getLong("run"),
                t.getDouble("ox"), t.getDouble("oz"), t.getDouble("fx"), t.getDouble("fz"), t.getDouble("rx"),
                t.getDouble("rz"), t.getBoolean("vertical"), t.getDouble("start"), t.getDouble("width"),
                t.getDouble("slope"), t.getDouble("radius"), t.getInt("minY"), t.getInt("maxY"), t.getLong("seed"),
                t.getBoolean("active"));
    }
}
