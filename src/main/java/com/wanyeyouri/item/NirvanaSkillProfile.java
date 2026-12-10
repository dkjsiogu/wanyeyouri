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

    /** 3 阶巨剑形态：0=常态（~5格）、1=巨刃解封（~15格）、2=全威力·天日真形（~36格通天巨剑！）。 */
    public static final int POWER_STAGE_NORMAL = 0;
    public static final int POWER_STAGE_GIANT = 1;
    public static final int POWER_STAGE_TITAN = 2;
    public static final int POWER_STAGE_COUNT = 3;

    /** 第三人称宽度/厚度缩放（sx=sz）与修长高度缩放（sy），确保 36 格通天巨剑依然修长锋锐。 */
    public static final float[] BLADE_WORLD_SCALE_XZ = {1.00F, 2.65F, 5.60F};
    public static final float[] BLADE_WORLD_SCALE_Y = {1.00F, 3.10F, 7.20F};
    /** 第一人称巨剑放大倍率（配合微推远透视，在屏幕上真实呈现 2.3× 巨刃压迫感且不遮挡准心）。 */
    public static final float[] BLADE_FP_SCALE_XZ = {1.00F, 1.55F, 2.35F};
    public static final float[] BLADE_FP_SCALE_Y = {1.00F, 1.85F, 3.05F};
    /** 第三人称 F5 自动拉远机位距离（格），让玩家一眼尽览 15~36 格擎天巨剑。 */
    public static final float[] THIRD_PERSON_CAMERA_DIST = {4.0F, 13.0F, 32.0F};
    /** 全威力解封形态下技能切割宽度、范围与视觉增幅倍率。 */
    public static final double[] POWER_COMBAT_MULT = {1.00, 1.40, 1.90};
    public static final double[] POWER_SCAR_WIDTH_MULT = {1.00, 1.50, 2.10};

    private NirvanaSkillProfile() {}
}
