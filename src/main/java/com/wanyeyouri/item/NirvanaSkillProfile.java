package com.wanyeyouri.item;

/** Shared world-space dimensions, damage and timing for the Nirvana blade. */
public final class NirvanaSkillProfile {
    public static final double[] SLASH_DIST = {160.0, 190.0, 220.0};
    public static final float[] SLASH_DAMAGE = {420.0F, 540.0F, 780.0F};
    public static final double MIRAGE_LOCK_RANGE = 320.0;
    public static final double MIRAGE_PIERCE_LEN = 128.0;
    public static final double MIRAGE_CORRIDOR_RADIUS = 7.5;
    public static final double SOLAR_BEAM_MIN_LEN = 160.0;
    public static final double SOLAR_BEAM_MAX_LEN = 240.0;
    public static final double SOLAR_BEAM_MIN_RADIUS = 14.0;
    public static final double SOLAR_BEAM_MAX_RADIUS = 24.0;
    public static final float SOLAR_BEAM_BASE_DAMAGE = 1600.0F;
    public static final float SOLAR_BEAM_MAX_DAMAGE = 3200.0F;
    public static final double HORIZON_START_DIST = 6.5;
    public static final double HORIZON_BASE_HALF_W = 36.0;
    public static final double HORIZON_FAN_SLOPE = 1.68;
    public static final double HORIZON_CLIFF_MARGIN = 2.2;
    public static final double HORIZON_VERTICAL_RADIUS = 56.0;
    public static final double HORIZON_VISUAL_BEAM_LEN = 480.0;
    public static final int DOMAIN_DURATION_TICKS = 240;
    public static final int DOMAIN_SCORCH_RADIUS = 28;
    public static final double DOMAIN_AURA_RADIUS = 48.0;
    public static final int DOMAIN_PULSE_INTERVAL = 5;
    public static final float DOMAIN_PULSE_DAMAGE = 140.0F;

    private NirvanaSkillProfile() {}
}
