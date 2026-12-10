package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * 「万业有日涅槃无枝」地震级 3D 镜头震屏引擎（Trauma² 谐波阻尼）。
 *
 * <p>为左键裂地重斩、万业蜃楼音爆、日炎贯峡、大日领域与「涤空 · 无穷尽」提供极具重量感的物理冲击反馈，
 * 并在退出世界或审图静镜模式时干净归零。</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class NirvanaCameraShake {
    private static float trauma = 0.0F;
    private static float decayPerTick = 0.06F;
    private static float phaseSeed = 0.0F;
    private static boolean suppressed = false;

    private NirvanaCameraShake() {
    }

    /** 注入震屏冲击能量（0.0 ~ 1.0），自动与当前残余震动取最大值并刷新衰减速率。 */
    public static void trigger(float amount, int durationTicks) {
        if (suppressed) return;
        float clamped = Mth.clamp(amount, 0.0F, 1.0F);
        if (clamped <= 0.01F) return;
        int dur = Math.max(4, durationTicks);
        if (clamped >= trauma) {
            trauma = clamped;
            decayPerTick = Math.max(0.012F, clamped / (float) dur);
            phaseSeed = (phaseSeed + 1.618034F) % 62.8318F;
        } else {
            trauma = Math.min(1.0F, trauma + clamped * 0.35F);
        }
    }

    public static void setSuppressed(boolean value) {
        suppressed = value;
        if (value) clearAll();
    }

    public static void clearAll() {
        trauma = 0.0F;
    }

    public static float getTrauma() {
        return trauma;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clearAll();
            return;
        }
        if (mc.isPaused()) return;
        if (trauma > 0.0F) {
            trauma = Math.max(0.0F, trauma - decayPerTick);
        }
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (suppressed || trauma <= 0.004F) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;

        float partial = (float) event.getPartialTick();
        float t = mc.level.getGameTime() + partial;
        float shake = trauma * trauma; // 平方阻尼：爆发瞬间狠烈干脆，尾韵丝滑回稳

        float yawOff = (Mth.sin(t * 2.75F + phaseSeed) * 0.65F
                + Mth.cos(t * 4.90F + phaseSeed * 1.7F) * 0.35F) * 4.4F * shake;
        float pitchOff = (Mth.cos(t * 3.15F + phaseSeed * 0.8F) * 0.68F
                + Mth.sin(t * 5.60F + phaseSeed * 2.1F) * 0.32F) * 3.8F * shake;
        float rollOff = (Mth.sin(t * 2.35F + phaseSeed * 1.3F) * 0.72F
                + Mth.cos(t * 4.20F - phaseSeed) * 0.28F) * 5.2F * shake;

        event.setYaw(event.getYaw() + yawOff);
        event.setPitch(event.getPitch() + pitchOff);
        event.setRoll(event.getRoll() + rollOff);
    }
}
