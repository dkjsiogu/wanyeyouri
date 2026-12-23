package com.wanyeyouri.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 「三真明子剑（常世明子剑）」v2.4 水墨重彩精修 3D 实模与多层景深手绘青绿流云构建器：
 * <ul>
 *   <li>竖向枯笔飞白浓墨石塔剑柄（{@code mingzi_pagoda_hilt.png}，1:1 还原原漫第 131 回楼阁剑柄石雕笔触）；</li>
 *   <li>单通道视空间精确景深排序（Back-to-Front Eye-Z Painter's Sort）手绘四形态青绿重彩祥云图集（{@code mingzi_cyan_cloud_atlas.png}）：
 *       彻底摒弃多边形球与柱状触手角，以饱满瓷白顶光团云、多峰翻浪青云、外扬如意水汽云翼与漩涡卷云层层包裹剑口，
 *       360° 任意仰视/平视/第一人称皆如原漫手绘重彩画卷般立体翻涌，零黑雾脏边、零交叉纸片黑线；</li>
 *   <li>连续焊接 Catmull-Rom 曲铁盘龙古梅虬枝网格（带树节鼓包与逐顶点焦墨×洒金×青火圆柱体立体光照）。</li>
 * </ul>
 */
public final class SanZhenMingZiSwordMesh {
    public static final ResourceLocation TEX_PAGODA_HILT = mingziTex("mingzi_pagoda_hilt.png");
    public static final ResourceLocation TEX_CYAN_CLOUD_ATLAS = mingziTex("mingzi_cyan_cloud_atlas.png");
    public static final ResourceLocation TEX_CLOUD_WISP = mingziTex("mingzi_cloud_wisp.png");
    public static final ResourceLocation TEX_CLOUD_RIBBON = mingziTex("mingzi_cloud_ribbon.png");
    public static final ResourceLocation TEX_AIR_RIPPLE = mingziTex("mingzi_air_ripple.png");
    public static final ResourceLocation TEX_SEAL_ARRAY = mingziTex("sanzhen_seal_array.png");
    public static final ResourceLocation TEX_COLOSSAL_BLADE = mingziTex("mingzi_colossal_blade.png");
    private static final ResourceLocation TEX_OUTLINE = bladeTex("outline.png");
    private static final ResourceLocation TEX_SOFT_GLOW = bladeTex("soft_glow.png");

    private SanZhenMingZiSwordMesh() {
    }

    private static ResourceLocation mingziTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/mingzi/" + name);
    }

    private static ResourceLocation bladeTex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private static final class CloudLayerSprite {
        final float cx, cy, cz;
        final float eyeX, eyeZ;
        final float halfW, halfH;
        final int variant; // 0=cluster, 1=tendril_wing, 2=wave, 3=scroll
        final int forceFlip; // -1=auto by eyeX, 0=no flip, 1=flip
        final float rollRad;
        final float waveAmp;
        final float phase;
        final int alpha;
        final float shade; // 0.72 (deep pine back layer) .. 1.0 (bright sunlit foreground crest)

        CloudLayerSprite(float cx, float cy, float cz, float eyeX, float eyeZ,
                         float halfW, float halfH, int variant, int forceFlip,
                         float rollRad, float waveAmp, float phase, int alpha, float shade) {
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.eyeX = eyeX;
            this.eyeZ = eyeZ;
            this.halfW = halfW;
            this.halfH = halfH;
            this.variant = variant;
            this.forceFlip = forceFlip;
            this.rollRad = rollRad;
            this.waveAmp = waveAmp;
            this.phase = phase;
            this.alpha = alpha;
            this.shade = shade;
        }
    }

    /**
     * 渲染手持 / 背后悬浮 / 高空悬停的「三真明子剑 · 竖向枯笔飞白石塔剑柄 + 多层景深动态手绘青绿祥云海」。
     */
    public static void renderPagodaHilt(PoseStack pose, MultiBufferSource buffer,
                                        float time, float charge, boolean showAirVortex, float stubGlowLen) {
        pose.pushPose();
        try {
            pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            Matrix4f m = pose.last().pose();
            float speed = 1.0F + 0.80F * charge;
            float t = time * speed;
            float cScale = 1.0F + 0.34F * charge;

            // Pass 1: 竖向枯笔飞白浓墨石塔剑柄实体（圆顶宝刹 + 飞檐挑台 + 透空圆窗四立柱 + 城阙护手）
            VertexConsumer hiltVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_PAGODA_HILT));
            emitArchitecturalPagodaHilt(hiltVc, m, false);

            // Pass 2: 国漫浓墨外翻轮廓壳（Inverted Hull）
            VertexConsumer outVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
            emitArchitecturalPagodaHilt(outVc, m, true);

            // Pass 3: 护手石座正反面暗金三真三勾玉浮雕徽记（参考图 10）
            VertexConsumer crestVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_crest", TEX_SEAL_ARRAY));
            int crestCol = FastColor.ARGB32.color(235, 245, 215, 135);
            emitZQuad(crestVc, m, 0.0F, -5.75F,  1.83F, 1.48F, 1.48F, crestCol);
            emitZQuad(crestVc, m, 0.0F, -5.75F, -1.83F, 1.48F, 1.48F, crestCol);

            // Pass 4: 悬空剑柄背后的水墨破风气旋涟漪（参考图 8）
            if (showAirVortex || charge > 0.02F) {
                VertexConsumer airVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_air_ripple", TEX_AIR_RIPPLE));
                float airR = (showAirVortex ? 13.0F : 8.2F) + 6.0F * charge;
                int airAlpha = showAirVortex ? 195 : (int) (180 * Mth.clamp(charge * 1.5F, 0.25F, 1.0F));
                emitRotatedZDisc(airVc, m, 2.0F, 0.9F, -2.2F, airR, -time * 0.055F,
                        FastColor.ARGB32.color(airAlpha, 238, 252, 252));
                emitRotatedZDisc(airVc, m, 2.0F, 0.9F, -2.4F, airR * 0.72F, time * 0.082F + 1.1F,
                        FastColor.ARGB32.color((int) (airAlpha * 0.78F), 214, 248, 242));
            }

            // Pass 5: 青云断口下方探出的半截冰白青钢剑根寒芒
            if (stubGlowLen > 0.2F) {
                VertexConsumer bladeVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_stub_blade", TEX_COLOSSAL_BLADE));
                float len = stubGlowLen * (1.0F + 0.42F * charge);
                float hw = 3.1F + 0.55F * charge;
                int stubCol = FastColor.ARGB32.color(244, 240, 255, 255);
                emitVerticalCrossBlade(bladeVc, m, -8.2F, -8.2F - len, hw, stubCol, 0.0F, 0.56F);
            }

            // Pass 6: 视空间精确景深排序（Back-to-Front）的多层手绘水墨青绿祥云海（18 层立体沸腾团云 + 左右翻卷如意水汽云翼 + 翻浪青云！）
            emitDepthSortedHiltClouds(m, buffer, t, cScale);

            // Pass 7: 7 朵围绕楼阁圆窗持续飘升消散的手绘螺旋小青云（TEX_CLOUD_WISP）
            emitViewAlignedHiltWisps(m, buffer, t, cScale);

            // Pass 8: 清冽克制的翡翠灵辉光
            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_hilt_glow", TEX_SOFT_GLOW));
            int cyanGlow = FastColor.ARGB32.color((int) (68 + 65 * charge), 76, 242, 184);
            emitCrossedGlow(glowVc, m, 0.0F, -8.8F, 0.0F,
                    6.8F + 3.0F * charge, 3.2F + 1.5F * charge, cyanGlow);
            if (stubGlowLen > 4.0F) {
                int whiteCyan = FastColor.ARGB32.color(125, 205, 255, 246);
                emitCrossedGlow(glowVc, m, 0.0F, -11.6F, 0.0F,
                        4.8F, stubGlowLen * 0.54F, whiteCyan);
            }
        } finally {
            pose.popPose();
        }
    }

    /**
     * 护手底部 18 层三维分布、按相机视空间深度严格由远及近绘制的手绘青绿重彩云簇（1:1 还原 ref_08 / ref_09 / ref_10！）。
     */
    private static void emitDepthSortedHiltClouds(Matrix4f m, MultiBufferSource buffer, float t, float scale) {
        Matrix4f viewMat = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(m);
        Vector3f axisRight = new Vector3f();
        Vector3f axisUp = new Vector3f();
        Vector3f axisFwd = new Vector3f();
        computeLocalBillboardBasis(viewMat, 0.25F, axisRight, axisUp, axisFwd);

        List<CloudLayerSprite> layers = new ArrayList<>(20);

        float[][] coreOffsets = {
                { 0.0F, -8.55F, -2.15F, 6.2F, 4.1F, 0.84F},
                {-1.8F, -8.75F,  0.25F, 5.6F, 3.8F, 0.94F},
                { 1.8F, -8.70F,  0.35F, 5.6F, 3.8F, 0.95F},
                { 0.0F, -8.85F,  2.10F, 5.9F, 3.9F, 1.00F},
        };
        for (int i = 0; i < coreOffsets.length; i++) {
            float[] c = coreOffsets[i];
            float pulse = 0.94F + 0.09F * Mth.sin(t * 0.15F + i * 1.3F);
            float cx = c[0] * scale + 0.35F * Mth.sin(t * 0.11F + i);
            float cy = c[1] + 0.32F * Mth.cos(t * 0.14F + i * 0.9F);
            float cz = c[2] * scale;
            Vector3f ep = viewMat.transformPosition(new Vector3f(cx, cy, cz));
            layers.add(new CloudLayerSprite(cx, cy, cz, ep.x, ep.z,
                    c[3] * pulse * scale, c[4] * pulse * scale,
                    0, i % 2, 0.05F * Mth.sin(t * 0.10F + i), 0.34F * scale, i * 1.2F, 250, c[5]));
        }

        for (int i = 0; i < 8; i++) {
            float life = fract(t * 0.022F + i / 8.0F);
            float env = Mth.sin(life * Mth.PI);
            float ang = i * (Mth.TWO_PI / 8.0F) + t * 0.024F;
            float rad = Mth.lerp(life, 1.8F, 6.2F) * scale;
            float cx = Mth.cos(ang) * rad;
            float cz = Mth.sin(ang) * rad * 0.75F;
            float cy = -9.15F + 1.55F * life + 0.35F * Mth.sin(t * 0.17F + i);
            float hw = (3.4F + 2.2F * env) * scale;
            float hh = hw * 0.72F;
            int variant = (i % 3 == 0) ? 2 : ((i % 3 == 1) ? 0 : 3);
            int alpha = Mth.clamp((int) (248 * Math.pow(env, 0.65)), 0, 250);
            Vector3f ep = viewMat.transformPosition(new Vector3f(cx, cy, cz));
            layers.add(new CloudLayerSprite(cx, cy, cz, ep.x, ep.z,
                    hw, hh, variant, -1, 0.09F * Mth.sin(t * 0.13F + i),
                    0.42F * scale, i * 0.95F, alpha, 0.88F + 0.12F * env));
        }

        for (int w = 0; w < 4; w++) {
            float side = (w < 2) ? (w == 0 ? -1.0F : 1.0F) : (w == 2 ? -0.78F : 0.78F);
            float zOff = (w < 2) ? 0.65F : -1.55F;
            float cx = (side * 6.4F + 0.45F * Mth.sin(t * 0.12F + w)) * scale;
            float cy = -7.35F + (w < 2 ? 0.45F : 0.15F) + 0.42F * Mth.sin(t * 0.15F + w * 1.4F);
            float cz = zOff * scale;
            float hw = (w < 2 ? 5.6F : 4.6F) * scale;
            float hh = (w < 2 ? 4.4F : 3.7F) * scale;
            Vector3f ep = viewMat.transformPosition(new Vector3f(cx, cy, cz));
            int flip = (side < 0.0F) ? 1 : 0;
            layers.add(new CloudLayerSprite(cx, cy, cz, ep.x, ep.z,
                    hw, hh, 1, flip, side * 0.08F * Mth.sin(t * 0.11F + w),
                    0.58F * scale, w * 1.57F, 250, w < 2 ? 1.0F : 0.88F));
        }

        layers.sort(Comparator.comparingDouble(s -> s.eyeZ));

        VertexConsumer atlasVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_hilt_cloud_atlas", TEX_CYAN_CLOUD_ATLAS));
        for (CloudLayerSprite sp : layers) {
            emitCurvedAtlasCloudSprite(atlasVc, m, sp, axisRight, axisUp, axisFwd, t);
        }
    }

    private static void emitViewAlignedHiltWisps(Matrix4f m, MultiBufferSource buffer, float t, float scale) {
        Matrix4f viewMat = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(m);
        Vector3f axisRight = new Vector3f();
        Vector3f axisUp = new Vector3f();
        Vector3f axisFwd = new Vector3f();
        computeLocalBillboardBasis(viewMat, 0.20F, axisRight, axisUp, axisFwd);

        VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_hilt_wisp", TEX_CLOUD_WISP));
        for (int i = 0; i < 7; i++) {
            float life = fract(t * 0.019F + i / 7.0F);
            float fade = life < 0.18F ? (life / 0.18F) : (1.0F - (life - 0.18F) / 0.82F);
            float ang = i * (Mth.TWO_PI / 7.0F) + life * 1.15F + t * 0.018F;
            float rad = (5.2F + 5.6F * life) * scale;
            float cx = Mth.cos(ang) * rad;
            float cy = -8.0F + 13.5F * life;
            float cz = Mth.sin(ang) * rad * 0.72F;
            float wr = (1.50F + 0.90F * Mth.sin(life * Mth.PI)) * scale;
            int alpha = Mth.clamp((int) (244 * fade), 0, 248);
            emitSingleViewAlignedSprite(wispVc, m, cx, cy, cz, wr * 1.25F, wr,
                    axisRight, axisUp, axisFwd, t, i * 0.9F, 0.22F * scale, (i % 2 == 1), alpha);
        }

        VertexConsumer ribVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_hilt_ribbon", TEX_CLOUD_RIBBON));
        for (int i = 0; i < 3; i++) {
            float life = fract(t * 0.014F + i / 3.0F + 0.19F);
            float env = Mth.sin(life * Mth.PI);
            float ang = i * (Mth.TWO_PI / 3.0F) - t * 0.022F;
            float rad = (6.0F + 3.8F * life) * scale;
            float cx = Mth.cos(ang) * rad;
            float cy = -6.5F + 11.5F * life;
            float cz = Mth.sin(ang) * rad * 0.74F;
            float rr = (2.05F + 0.85F * env) * scale;
            int alpha = Mth.clamp((int) (235 * env), 0, 244);
            emitSingleViewAlignedSprite(ribVc, m, cx, cy, cz, rr, rr,
                    axisRight, axisUp, axisFwd, t, i * 1.4F, 0.28F * scale, (i % 2 == 0), alpha);
        }
    }

    // =========================================================================
    // 跨三千年天降 92 格通天「万业尸仙的门钉」巨刃 + 64 格宽幅多层景深手绘青绿祥云冠！（1:1 还原 ref_01！）
    // =========================================================================
    public static void renderColossalDoorNailBlade(PoseStack pose, MultiBufferSource buffer,
                                                   Vec3 impactWorldPos,
                                                   float age, float maxAge, float worldTime) {
        float dropProgress = Mth.clamp(age / 5.5F, 0.0F, 1.0F);
        float easeDrop = 1.0F - (1.0F - dropProgress) * (1.0F - dropProgress) * (1.0F - dropProgress);
        float tipY = Mth.lerp(easeDrop, 46.0F, -2.5F);
        float bladeHeight = 92.0F;
        float cloudY = tipY + bladeHeight * 0.90F;

        float fadeOut = age > maxAge - 22.0F ? Mth.clamp((maxAge - age) / 22.0F, 0.0F, 1.0F) : 1.0F;
        if (fadeOut <= 0.01F) return;

        pose.pushPose();
        try {
            Matrix4f m = pose.last().pose();
            int aSolid = Mth.clamp((int) (255 * fadeOut), 12, 255);
            boolean opaquePhase = fadeOut > 0.86F;

            VertexConsumer solidBlade = buffer.getBuffer(
                    opaquePhase ? BladeRenderTypes.solidUnlit(TEX_COLOSSAL_BLADE)
                            : BladeRenderTypes.translucentLayer("mingzi_doornail_body", TEX_COLOSSAL_BLADE));
            emitMonumental3DDoorNailCore(solidBlade, m, tipY, bladeHeight, 7.6F, 3.10F, aSolid, false);

            if (opaquePhase) {
                VertexConsumer outVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
                emitMonumental3DDoorNailCore(outVc, m, tipY, bladeHeight, 7.6F, 3.10F, 255, true);
            }

            VertexConsumer artBlade = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_doornail_art", TEX_COLOSSAL_BLADE));
            int artCol = FastColor.ARGB32.color(Mth.clamp((int) (238 * fadeOut), 0, 245), 245, 255, 255);
            emitVerticalCrossBlade(artBlade, m, cloudY, tipY, 8.4F, artCol, 0.0F, 1.0F);

            Matrix4f viewMat = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(m);
            Vector3f axisRight = new Vector3f();
            Vector3f axisUp = new Vector3f();
            Vector3f axisFwd = new Vector3f();
            computeLocalBillboardBasis(viewMat, 0.42F, axisRight, axisUp, axisFwd);

            emitDepthSortedSkyAndGroundClouds(m, viewMat, buffer, cloudY, dropProgress, age, worldTime, fadeOut,
                    axisRight, axisUp, axisFwd);

            VertexConsumer ribVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sky_ribbon", TEX_CLOUD_RIBBON));
            for (int i = 0; i < 10; i++) {
                float life = fract(worldTime * 0.014F + i / 10.0F);
                float env = Mth.sin(life * Mth.PI);
                float ang = i * 2.39996F - worldTime * 0.015F;
                float rad = 11.2F + 9.5F * ((i % 4) / 3.0F) + 2.2F * Mth.sin(worldTime * 0.09F + i);
                float wy = Mth.lerp(life, cloudY - 4.0F, Math.max(4.0F, tipY + 8.0F));
                float sz = 3.5F + 2.1F * env;
                int rAlpha = Mth.clamp((int) (236 * env * fadeOut), 0, 245);
                emitSingleViewAlignedSprite(ribVc, m,
                        Mth.cos(ang) * rad, wy, Mth.sin(ang) * rad, sz, sz,
                        axisRight, axisUp, axisFwd, worldTime, i * 0.9F, 0.42F, (i % 2 == 1), rAlpha);
            }

            VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sky_wisp", TEX_CLOUD_WISP));
            for (int i = 0; i < 24; i++) {
                float life = fract(worldTime * 0.019F + i / 24.0F);
                float env = Mth.sin(life * Mth.PI);
                float ang = i * 2.39996F + worldTime * 0.018F;
                float rad = 9.4F + 15.5F * ((i % 5) / 4.0F) + 2.5F * Mth.sin(worldTime * 0.11F + i);
                float wy = Mth.lerp(life, cloudY - 2.0F, Math.max(1.8F, tipY + 3.5F));
                float wr = 1.75F + 2.3F * ((i % 3) * 0.5F) * env;
                int wAlpha = Mth.clamp((int) (242 * env * fadeOut), 0, 248);
                emitSingleViewAlignedSprite(wispVc, m,
                        Mth.cos(ang) * rad, wy, Mth.sin(ang) * rad, wr * 1.25F, wr,
                        axisRight, axisUp, axisFwd, worldTime * 1.2F, i * 0.7F, 0.25F, (i % 2 == 0), wAlpha);
            }

            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_doornail_glow", TEX_SOFT_GLOW));
            float flash = age < 14.0F ? (1.0F - age / 14.0F) : 0.0F;
            int pillarGlow = FastColor.ARGB32.color(
                    Mth.clamp((int) ((88 + 100 * flash) * fadeOut), 0, 220), 145, 255, 232);
            emitCrossedGlow(glowVc, m, 0.0F, tipY + bladeHeight * 0.45F, 0.0F,
                    10.2F + 4.8F * flash, bladeHeight * 0.48F, pillarGlow);
            int tipStarCol = FastColor.ARGB32.color(
                    Mth.clamp((int) ((148 + 85 * flash) * fadeOut), 0, 246), 230, 255, 250);
            emitCrossedGlow(glowVc, m, 0.0F, Math.max(1.2F, tipY + 6.5F), 0.0F,
                    9.2F + 6.5F * flash, 8.2F + 4.8F * flash, tipStarCol);
        } finally {
            pose.popPose();
        }
    }

    private static void emitDepthSortedSkyAndGroundClouds(Matrix4f m, Matrix4f viewMat, MultiBufferSource buffer,
                                                          float cloudY, float dropProgress, float age,
                                                          float worldTime, float fadeOut,
                                                          Vector3f axisRight, Vector3f axisUp, Vector3f axisFwd) {
        List<CloudLayerSprite> layers = new ArrayList<>(44);
        int maxAlpha = Mth.clamp((int) (252 * fadeOut), 0, 252);

        for (int i = 0; i < 6; i++) {
            float ang = i * (Mth.TWO_PI / 6.0F) + worldTime * 0.008F;
            float rad = 6.8F + 1.4F * Mth.sin(worldTime * 0.10F + i * 1.3F);
            float cx = Mth.cos(ang) * rad;
            float cz = Mth.sin(ang) * rad;
            float cy = cloudY + 0.8F + 1.2F * Mth.sin(worldTime * 0.12F + i);
            float pulse = 0.94F + 0.09F * Mth.cos(worldTime * 0.13F + i);
            Vector3f ep = viewMat.transformPosition(new Vector3f(cx, cy, cz));
            float shade = (i % 2 == 0) ? 1.0F : 0.92F;
            layers.add(new CloudLayerSprite(cx, cy, cz, ep.x, ep.z,
                    15.5F * pulse, 10.2F * pulse, 0, i % 2,
                    0.04F * Mth.sin(worldTime * 0.09F + i), 0.85F, i * 1.1F, maxAlpha, shade));
        }

        for (int i = 0; i < 8; i++) {
            float life = fract(worldTime * 0.015F + i / 8.0F);
            float env = Mth.sin(life * Mth.PI);
            float ang = i * (Mth.TWO_PI / 8.0F) - worldTime * 0.012F;
            float rad = Mth.lerp(life, 5.5F, 17.5F);
            float cx = Mth.cos(ang) * rad;
            float cz = Mth.sin(ang) * rad;
            float cy = cloudY - 3.6F + 2.4F * life + 0.9F * Mth.sin(worldTime * 0.14F + i);
            float hw = 9.5F + 4.8F * env;
            float hh = hw * 0.72F;
            int variant = (i % 2 == 0) ? 2 : 3;
            int alpha = Mth.clamp((int) (246 * Math.pow(env, 0.55) * fadeOut), 0, 250);
            Vector3f ep = viewMat.transformPosition(new Vector3f(cx, cy, cz));
            layers.add(new CloudLayerSprite(cx, cy, cz, ep.x, ep.z,
                    hw, hh, variant, -1, 0.07F * Mth.sin(worldTime * 0.11F + i),
                    0.95F, i * 0.85F, alpha, 0.82F + 0.16F * env));
        }

        for (int i = 0; i < 8; i++) {
            float ang = i * (Mth.TWO_PI / 8.0F) + 0.22F + worldTime * 0.006F;
            float rad = (i % 2 == 0) ? 21.5F : 16.2F;
            float cx = Mth.cos(ang) * rad;
            float cz = Mth.sin(ang) * rad;
            float cy = cloudY + ((i % 2 == 0) ? 2.8F : 0.6F) + 1.3F * Mth.sin(worldTime * 0.11F + i * 1.2F);
            int variant = (i % 2 == 0) ? 1 : 0;
            float hw = (i % 2 == 0) ? 14.2F : 13.0F;
            float hh = (i % 2 == 0) ? 10.4F : 8.8F;
            Vector3f ep = viewMat.transformPosition(new Vector3f(cx, cy, cz));
            layers.add(new CloudLayerSprite(cx, cy, cz, ep.x, ep.z,
                    hw, hh, variant, -1, 0.06F * Mth.cos(worldTime * 0.10F + i),
                    1.18F, i * 1.35F, maxAlpha, 0.96F));
        }

        if (dropProgress >= 0.85F) {
            float groundShock = Mth.clamp((age - 4.5F) / 16.0F, 0.0F, 1.0F);
            float ringR = Mth.lerp(groundShock, 6.0F, 16.5F);
            int gAlpha = Mth.clamp((int) (238 * (1.0F - 0.24F * groundShock) * fadeOut), 0, 244);
            for (int i = 0; i < 10; i++) {
                float ang = i * (Mth.TWO_PI / 10.0F) - worldTime * 0.024F;
                float r = ringR * (0.86F + 0.22F * (i % 2));
                float cx = Mth.cos(ang) * r;
                float cz = Mth.sin(ang) * r;
                float cy = 2.35F + 0.45F * Mth.sin(worldTime * 0.18F + i);
                int variant = (i % 3 == 0) ? 1 : ((i % 3 == 1) ? 2 : 0);
                Vector3f ep = viewMat.transformPosition(new Vector3f(cx, cy, cz));
                layers.add(new CloudLayerSprite(cx, cy, cz, ep.x, ep.z,
                        4.8F, 3.4F, variant, -1, 0.05F * Mth.sin(worldTime * 0.16F + i),
                        0.42F, i * 0.9F, gAlpha, 0.95F));
            }
        }

        layers.sort(Comparator.comparingDouble(s -> s.eyeZ));

        VertexConsumer atlasVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sky_cloud_atlas", TEX_CYAN_CLOUD_ATLAS));
        for (CloudLayerSprite sp : layers) {
            emitCurvedAtlasCloudSprite(atlasVc, m, sp, axisRight, axisUp, axisFwd, worldTime);
        }
    }

    private static void computeLocalBillboardBasis(Matrix4f viewMat, float screenUpBlend,
                                                   Vector3f outRight, Vector3f outUp, Vector3f outFwd) {
        Vector3f col0 = new Vector3f(viewMat.m00(), viewMat.m01(), viewMat.m02());
        Vector3f col1 = new Vector3f(viewMat.m10(), viewMat.m11(), viewMat.m12());
        Vector3f col2 = new Vector3f(viewMat.m20(), viewMat.m21(), viewMat.m22());
        float s0 = Math.max(1e-6F, col0.lengthSquared());
        float s1 = Math.max(1e-6F, col1.lengthSquared());
        float s2 = Math.max(1e-6F, col2.lengthSquared());

        Vector3f screenRight = new Vector3f(viewMat.m00() / s0, viewMat.m10() / s1, viewMat.m20() / s2);
        Vector3f screenUp = new Vector3f(viewMat.m01() / s0, viewMat.m11() / s1, viewMat.m21() / s2);
        Vector3f screenFwd = new Vector3f(viewMat.m02() / s0, viewMat.m12() / s1, viewMat.m22() / s2);

        if (screenRight.lengthSquared() < 1e-6F) screenRight.set(1, 0, 0);
        else screenRight.normalize();
        if (screenUp.lengthSquared() < 1e-6F) screenUp.set(0, 1, 0);
        else screenUp.normalize();
        if (screenFwd.lengthSquared() < 1e-6F) screenFwd.set(0, 0, 1);
        else screenFwd.normalize();

        Vector3f blendedUp = new Vector3f(
                screenUp.x * screenUpBlend,
                (1.0F - screenUpBlend) + screenUp.y * screenUpBlend,
                screenUp.z * screenUpBlend);
        float dot = blendedUp.dot(screenRight);
        blendedUp.sub(screenRight.x * dot, screenRight.y * dot, screenRight.z * dot);
        if (blendedUp.lengthSquared() < 1e-5F) blendedUp.set(screenUp);
        else blendedUp.normalize();

        outRight.set(screenRight);
        outUp.set(blendedUp);
        outFwd.set(screenFwd);
    }

    private static void emitCurvedAtlasCloudSprite(VertexConsumer vc, Matrix4f m,
                                                   CloudLayerSprite sp,
                                                   Vector3f baseRight, Vector3f baseUp, Vector3f baseFwd,
                                                   float time) {
        if (sp.alpha <= 2) return;
        boolean flipU = (sp.forceFlip == -1) ? (sp.eyeX < 0.0F) : (sp.forceFlip == 1);

        float uMin = ((sp.variant & 1) == 0 ? 0.005F : 0.505F);
        float uMax = ((sp.variant & 1) == 0 ? 0.495F : 0.995F);
        float vMin = ((sp.variant >> 1) == 0 ? 0.005F : 0.505F);
        float vMax = ((sp.variant >> 1) == 0 ? 0.495F : 0.995F);

        float cosR = Mth.cos(sp.rollRad);
        float sinR = Mth.sin(sp.rollRad);
        float rx = baseRight.x * cosR + baseUp.x * sinR;
        float ry = baseRight.y * cosR + baseUp.y * sinR;
        float rz = baseRight.z * cosR + baseUp.z * sinR;
        float ux = -baseRight.x * sinR + baseUp.x * cosR;
        float uy = -baseRight.y * sinR + baseUp.y * cosR;
        float uz = -baseRight.z * sinR + baseUp.z * cosR;

        int rCol = Mth.clamp((int) (255 * (0.68F + 0.32F * sp.shade)), 150, 255);
        int gCol = Mth.clamp((int) (255 * (0.85F + 0.15F * sp.shade)), 200, 255);
        int bCol = Mth.clamp((int) (255 * (0.80F + 0.20F * sp.shade)), 185, 255);
        int col = FastColor.ARGB32.color(sp.alpha, rCol, gCol, bCol);

        int segs = 5;
        float bulgeAmp = sp.halfW * 0.18F;
        for (int s = 0; s < segs; s++) {
            float f0 = s / (float) segs;
            float f1 = (s + 1) / (float) segs;
            float x0 = Mth.lerp(f0, -sp.halfW, sp.halfW);
            float x1 = Mth.lerp(f1, -sp.halfW, sp.halfW);

            float wy0 = sp.waveAmp * Mth.sin(f0 * 3.8F - time * 0.17F + sp.phase);
            float wy1 = sp.waveAmp * Mth.sin(f1 * 3.8F - time * 0.17F + sp.phase);

            float b0 = bulgeAmp * Mth.sin(f0 * Mth.PI);
            float b1 = bulgeAmp * Mth.sin(f1 * Mth.PI);

            float tu0 = flipU ? Mth.lerp(f0, uMax, uMin) : Mth.lerp(f0, uMin, uMax);
            float tu1 = flipU ? Mth.lerp(f1, uMax, uMin) : Mth.lerp(f1, uMin, uMax);

            float c0x = sp.cx + rx * x0 + ux * wy0 + baseFwd.x * b0;
            float c0y = sp.cy + ry * x0 + uy * wy0 + baseFwd.y * b0;
            float c0z = sp.cz + rz * x0 + uz * wy0 + baseFwd.z * b0;

            float c1x = sp.cx + rx * x1 + ux * wy1 + baseFwd.x * b1;
            float c1y = sp.cy + ry * x1 + uy * wy1 + baseFwd.y * b1;
            float c1z = sp.cz + rz * x1 + uz * wy1 + baseFwd.z * b1;

            float hUx = ux * sp.halfH;
            float hUy = uy * sp.halfH;
            float hUz = uz * sp.halfH;

            emitRawQuad(vc, m,
                    c0x - hUx, c0y - hUy, c0z - hUz, tu0, vMax,
                    c1x - hUx, c1y - hUy, c1z - hUz, tu1, vMax,
                    c1x + hUx, c1y + hUy, c1z + hUz, tu1, vMin,
                    c0x + hUx, c0y + hUy, c0z + hUz, tu0, vMin,
                    col);
        }
    }

    private static void emitSingleViewAlignedSprite(VertexConsumer vc, Matrix4f m,
                                                    float cx, float cy, float cz,
                                                    float halfW, float halfH,
                                                    Vector3f axisRight, Vector3f axisUp, Vector3f axisFwd,
                                                    float time, float phase, float waveAmp,
                                                    boolean flipU, int alpha) {
        if (alpha <= 2) return;
        int col = FastColor.ARGB32.color(alpha, 255, 255, 255);
        int segs = 4;
        float bulge = halfW * 0.14F;
        for (int s = 0; s < segs; s++) {
            float f0 = s / (float) segs;
            float f1 = (s + 1) / (float) segs;
            float x0 = Mth.lerp(f0, -halfW, halfW);
            float x1 = Mth.lerp(f1, -halfW, halfW);
            float wy0 = waveAmp * Mth.sin(f0 * 3.6F - time * 0.18F + phase);
            float wy1 = waveAmp * Mth.sin(f1 * 3.6F - time * 0.18F + phase);
            float b0 = bulge * Mth.sin(f0 * Mth.PI);
            float b1 = bulge * Mth.sin(f1 * Mth.PI);
            float u0 = flipU ? (1.0F - f0) : f0;
            float u1 = flipU ? (1.0F - f1) : f1;

            float c0x = cx + axisRight.x * x0 + axisUp.x * wy0 + axisFwd.x * b0;
            float c0y = cy + axisRight.y * x0 + axisUp.y * wy0 + axisFwd.y * b0;
            float c0z = cz + axisRight.z * x0 + axisUp.z * wy0 + axisFwd.z * b0;

            float c1x = cx + axisRight.x * x1 + axisUp.x * wy1 + axisFwd.x * b1;
            float c1y = cy + axisRight.y * x1 + axisUp.y * wy1 + axisFwd.y * b1;
            float c1z = cz + axisRight.z * x1 + axisUp.z * wy1 + axisFwd.z * b1;

            float hUx = axisUp.x * halfH;
            float hUy = axisUp.y * halfH;
            float hUz = axisUp.z * halfH;

            emitRawQuad(vc, m,
                    c0x - hUx, c0y - hUy, c0z - hUz, u0, 1.0F,
                    c1x - hUx, c1y - hUy, c1z - hUz, u1, 1.0F,
                    c1x + hUx, c1y + hUy, c1z + hUz, u1, 0.0F,
                    c0x + hUx, c0y + hUy, c0z + hUz, u0, 0.0F,
                    col);
        }
    }

    public static void emitCameraFacingWaveSprite(VertexConsumer vc, Matrix4f m,
                                                  float cx, float cy, float cz,
                                                  float camX, float camY, float camZ,
                                                  float halfW, float halfH,
                                                  float time, float phase, float waveAmp,
                                                  boolean flipU, int alpha) {
        float dx = camX - cx;
        float dz = camZ - cz;
        float horizLen = Mth.sqrt(dx * dx + dz * dz);
        float rx = horizLen < 1e-3F ? 1.0F : (-dz / horizLen);
        float rz = horizLen < 1e-3F ? 0.0F : (dx / horizLen);

        int segs = 4;
        int col = FastColor.ARGB32.color(alpha, 255, 255, 255);
        for (int s = 0; s < segs; s++) {
            float f0 = s / (float) segs;
            float f1 = (s + 1) / (float) segs;
            float xOff0 = Mth.lerp(f0, -halfW, halfW);
            float xOff1 = Mth.lerp(f1, -halfW, halfW);
            float wy0 = waveAmp * Mth.sin(f0 * 3.8F - time * 0.18F + phase);
            float wy1 = waveAmp * Mth.sin(f1 * 3.8F - time * 0.18F + phase);
            float u0 = flipU ? (1.0F - f0) : f0;
            float u1 = flipU ? (1.0F - f1) : f1;

            emitRawQuad(vc, m,
                    cx + rx * xOff0, cy - halfH + wy0, cz + rz * xOff0, u0, 1.0F,
                    cx + rx * xOff1, cy - halfH + wy1, cz + rz * xOff1, u1, 1.0F,
                    cx + rx * xOff1, cy + halfH + wy1, cz + rz * xOff1, u1, 0.0F,
                    cx + rx * xOff0, cy + halfH + wy0, cz + rz * xOff0, u0, 0.0F,
                    col);
        }
    }

    public static void emitGnarledBoughSpline(VertexConsumer vc, Matrix4f m,
                                              float[][] ctrlPts, float zOffset,
                                              float baseR, float tipR,
                                              int subdivPerSeg, float knotSwell,
                                              boolean sharpTip, boolean rimPass) {
        int nCtrl = ctrlPts.length;
        if (nCtrl < 2) return;
        int totalSteps = (nCtrl - 1) * Math.max(1, subdivPerSeg);
        Vector3f[] centers = new Vector3f[totalSteps + 1];
        float[] radii = new float[totalSteps + 1];

        for (int step = 0; step <= totalSteps; step++) {
            float globalT = step / (float) totalSteps;
            float scaled = globalT * (nCtrl - 1);
            int seg = Math.min(nCtrl - 2, (int) Math.floor(scaled));
            float localT = scaled - seg;

            float[] p0 = ctrlPts[Math.max(0, seg - 1)];
            float[] p1 = ctrlPts[seg];
            float[] p2 = ctrlPts[seg + 1];
            float[] p3 = ctrlPts[Math.min(nCtrl - 1, seg + 2)];

            float x = catmullRom(p0[0], p1[0], p2[0], p3[0], localT);
            float y = catmullRom(p0[1], p1[1], p2[1], p3[1], localT);
            float z = zOffset - catmullRom(p0[2], p1[2], p2[2], p3[2], localT);
            centers[step] = new Vector3f(x, y, z);

            float r = Mth.lerp((float) Math.pow(globalT, 0.85), baseR, tipR);
            float jointDist = Math.abs(localT - Math.round(localT));
            if (globalT > 0.06F && globalT < 0.88F) {
                float knot = (float) Math.exp(-(jointDist / 0.16F) * (jointDist / 0.16F));
                r *= (1.0F + knotSwell * knot + 0.07F * Mth.sin(globalT * 15.0F + p1[0] * 2.0F));
            }
            if (sharpTip && globalT > 0.82F) {
                float kt = (globalT - 0.82F) / 0.18F;
                r *= (1.0F - 0.68F * kt * kt);
            }
            radii[step] = Math.max(0.007F, r);
        }

        int sides = baseR >= 0.14F ? 10 : 8;
        int inkSilhouette = FastColor.ARGB32.color(255, 8, 13, 12);
        emitWeldedBarkTube(vc, m, centers, radii, sides, rimPass, inkSilhouette);
    }

    private static void emitWeldedBarkTube(VertexConsumer vc, Matrix4f m,
                                           Vector3f[] centers, float[] radii,
                                           int sides, boolean outline, int outlineCol) {
        int n = centers.length;
        float[][][] rings = new float[n][sides + 1][3];
        int[][] ringCols = new int[n][sides + 1];
        float[] vCoords = new float[n];

        Vector3f right = new Vector3f();
        Vector3f up = new Vector3f();
        float arcLen = 0.0F;

        for (int i = 0; i < n; i++) {
            if (i > 0) {
                arcLen += centers[i].distance(centers[i - 1]);
            }
            vCoords[i] = arcLen * 0.52F;

            Vector3f tan = new Vector3f();
            if (i == 0) {
                centers[1].sub(centers[0], tan);
            } else if (i == n - 1) {
                centers[n - 1].sub(centers[n - 2], tan);
            } else {
                centers[i + 1].sub(centers[i - 1], tan);
            }
            if (tan.lengthSquared() < 1e-8F) tan.set(0, 1, 0);
            else tan.normalize();

            if (i == 0) {
                Vector3f ref = Math.abs(tan.y) < 0.92F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
                ref.cross(tan, right).normalize();
                tan.cross(right, up).normalize();
            } else {
                float dot = right.dot(tan);
                right.sub(tan.x * dot, tan.y * dot, tan.z * dot);
                if (right.lengthSquared() < 1e-6F) {
                    Vector3f ref = Math.abs(tan.y) < 0.92F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
                    ref.cross(tan, right);
                }
                right.normalize();
                tan.cross(right, up).normalize();
            }

            float rBase = radii[i];
            float pad = outline ? Math.max(0.011F, rBase * 0.135F) : 0.0F;
            float r = rBase + pad;
            Vector3f c = centers[i];

            for (int j = 0; j <= sides; j++) {
                float ang = (j / (float) sides) * Mth.TWO_PI;
                float ca = Mth.cos(ang);
                float sa = Mth.sin(ang);
                float asym = 1.0F + 0.07F * Mth.cos(ang * 2.0F + i * 0.35F);
                float nx = right.x * ca + up.x * sa;
                float ny = right.y * ca + up.y * sa;
                float nz = right.z * ca + up.z * sa;

                rings[i][j][0] = c.x + nx * r * asym;
                rings[i][j][1] = c.y + ny * r * asym;
                rings[i][j][2] = c.z + nz * r * asym;

                ringCols[i][j] = outline ? outlineCol : computeInkBarkVertexColor(c.x, c.y, nx, ny, nz);
            }
        }

        for (int i = 0; i < n - 1; i++) {
            float v0 = vCoords[i];
            float v1 = vCoords[i + 1];
            for (int j = 0; j < sides; j++) {
                float u0 = j / (float) sides;
                float u1 = (j + 1) / (float) sides;
                float[] p00 = rings[i][j];
                float[] p01 = rings[i][j + 1];
                float[] p11 = rings[i + 1][j + 1];
                float[] p10 = rings[i + 1][j];

                emitOrientedQuad(vc, m,
                        p00[0], p00[1], p00[2], u0, v0, ringCols[i][j],
                        p01[0], p01[1], p01[2], u1, v0, ringCols[i][j + 1],
                        p11[0], p11[1], p11[2], u1, v1, ringCols[i + 1][j + 1],
                        p10[0], p10[1], p10[2], u0, v1, ringCols[i + 1][j],
                        outline);
            }
        }
    }

    private static int computeInkBarkVertexColor(float px, float py, float nx, float ny, float nz) {
        float inward = px < -0.05F ? nx : (px > 0.05F ? -nx : 0.0F);
        float cyanRim = Mth.clamp(0.42F * ny + 0.36F * inward + 0.32F * nz, 0.0F, 1.0F);
        float warmSun = Mth.clamp((1.0F - Mth.clamp(py / 4.8F, 0.0F, 1.0F)) * (0.45F + 0.45F * nz), 0.0F, 1.0F);
        float baseShade = 0.56F + 0.44F * Mth.clamp(0.5F + 0.35F * ny + 0.35F * nz, 0.0F, 1.0F);

        float r = 235.0F * baseShade + 38.0F * warmSun - 18.0F * cyanRim;
        float g = 232.0F * baseShade + 22.0F * warmSun + 42.0F * cyanRim;
        float b = 228.0F * baseShade - 12.0F * warmSun + 34.0F * cyanRim;

        return FastColor.ARGB32.color(255,
                Mth.clamp((int) r, 95, 255),
                Mth.clamp((int) g, 102, 255),
                Mth.clamp((int) b, 98, 255));
    }

    private static float catmullRom(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t;
        float t3 = t2 * t;
        return 0.5F * ((2.0F * p1)
                + (-p0 + p2) * t
                + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * t2
                + (-p0 + 3.0F * p1 - 3.0F * p2 + p3) * t3);
    }

    private static void emitArchitecturalPagodaHilt(VertexConsumer vc, Matrix4f m, boolean outline) {
        float p = outline ? 0.28F : 0.0F;
        int col = outline ? FastColor.ARGB32.color(255, 8, 11, 13) : FastColor.ARGB32.color(255, 255, 255, 255);
        int darkCol = outline ? col : FastColor.ARGB32.color(255, 195, 210, 220);

        emitOctPrism(vc, m, 0.0F, 9.4F - p * 0.3F, 0.0F, 0.0F, 12.2F, 0.0F,
                2.55F + p, 2.55F + p, 2.35F + p, 2.35F + p, col, outline);
        emitOctPrism(vc, m, 0.0F, 12.2F, 0.0F, 0.0F, 13.9F + p, 0.0F,
                2.35F + p, 2.35F + p, 0.95F + p, 0.95F + p, col, outline);
        emitTaperedBox(vc, m, 7.4F - p, 3.35F + p, 2.25F + p, 9.4F + p, 3.85F + p, 2.55F + p, col, outline);
        emitBox(vc, m, -2.15F - p, 2.2F - p, -1.55F - p, 2.15F + p, 7.4F + p, 1.55F + p, col, outline);
        emitBox(vc, m, -2.55F - p, 4.5F - p, -1.78F - p, 2.55F + p, 5.25F + p, 1.78F + p, darkCol, outline);
        emitBox(vc, m, -2.45F - p, -3.4F - p, -1.65F - p, -1.05F + p * 0.35F, 2.2F + p, 1.65F + p, col, outline);
        emitBox(vc, m,  1.05F - p * 0.35F, -3.4F - p, -1.65F - p,  2.45F + p, 2.2F + p, 1.65F + p, col, outline);
        emitOctPrism(vc, m, 0.0F, -2.1F - p, 0.0F, 0.0F, -0.5F + p, 0.0F,
                0.78F + p * 0.7F, 0.78F + p * 0.7F, 0.72F + p * 0.7F, 0.72F + p * 0.7F, darkCol, outline);
        emitTaperedBox(vc, m, -4.3F - p, 3.30F + p, 1.95F + p, -3.4F + p, 2.75F + p, 1.75F + p, darkCol, outline);
        emitBox(vc, m, -6.85F - p, -7.25F - p, -1.76F - p, 6.85F + p, -4.30F + p, 1.76F + p, col, outline);
        emitBox(vc, m, -6.95F - p, -4.30F - p, -1.62F - p, -4.85F + p, -2.85F + p, 1.62F + p, darkCol, outline);
        emitBox(vc, m,  4.85F - p, -4.30F - p, -1.62F - p,  6.95F + p, -2.85F + p, 1.62F + p, darkCol, outline);
        emitTaperedBox(vc, m, -9.0F - p, 2.85F + p, 1.32F + p, -7.25F + p, 3.55F + p, 1.58F + p, col, outline);
    }

    private static float fract(float v) {
        return v - Mth.floor(v);
    }

    private static void emitMonumental3DDoorNailCore(VertexConsumer vc, Matrix4f m,
                                                     float tipY, float totalH, float halfW, float halfZ,
                                                     int alpha, boolean outline) {
        float pad = outline ? 0.22F : 0.0F;
        int segs = 10;
        for (int i = 0; i < segs; i++) {
            float t0 = i / (float) segs;
            float t1 = (i + 1) / (float) segs;
            float y0 = tipY + totalH * (1.0F - t0);
            float y1 = tipY + totalH * (1.0F - t1);

            float prof0 = t0 < 0.82F ? (1.0F - 0.20F * (t0 / 0.82F)) : Math.max(0.02F, 0.80F * (1.0F - (t0 - 0.82F) / 0.18F));
            float prof1 = t1 < 0.82F ? (1.0F - 0.20F * (t1 / 0.82F)) : Math.max(0.02F, 0.80F * (1.0F - (t1 - 0.82F) / 0.18F));

            float w0 = halfW * prof0 + pad;
            float w1 = halfW * prof1 + pad;
            float z0 = halfZ * prof0 + pad;
            float z1 = halfZ * prof1 + pad;

            int c0 = outline ? FastColor.ARGB32.color(255, 8, 14, 18)
                    : FastColor.ARGB32.color(alpha, (int) Mth.lerp(t0, 210, 250), 252, 255);
            int c1 = outline ? FastColor.ARGB32.color(255, 8, 14, 18)
                    : FastColor.ARGB32.color(alpha, (int) Mth.lerp(t1, 210, 250), 252, 255);

            float[][] ring0 = {{0.0F, z0}, {w0, 0.0F}, {0.0F, -z0}, {-w0, 0.0F}};
            float[][] ring1 = {{0.0F, z1}, {w1, 0.0F}, {0.0F, -z1}, {-w1, 0.0F}};
            for (int f = 0; f < 4; f++) {
                int fn = (f + 1) & 3;
                float u0 = f * 0.25F + 0.15F;
                float u1 = (f + 1) * 0.25F + 0.15F;
                emitOrientedQuad(vc, m,
                        ring1[f][0],  y1, ring1[f][1],  u0, t1, c1,
                        ring1[fn][0], y1, ring1[fn][1], u1, t1, c1,
                        ring0[fn][0], y0, ring0[fn][1], u1, t0, c0,
                        ring0[f][0],  y0, ring0[f][1],  u0, t0, c0,
                        outline);
            }
        }
    }

    private static void emitVerticalCrossBlade(VertexConsumer vc, Matrix4f m,
                                               float topY, float botY, float halfW,
                                               int col, float vTop, float vBot) {
        emitRawQuad(vc, m,
                -halfW, botY, 0.0F, 0.0F, vBot,
                 halfW, botY, 0.0F, 1.0F, vBot,
                 halfW, topY, 0.0F, 1.0F, vTop,
                -halfW, topY, 0.0F, 0.0F, vTop, col);
        float sideW = halfW * 0.58F;
        emitRawQuad(vc, m,
                0.0F, botY, -sideW, 0.0F, vBot,
                0.0F, botY,  sideW, 1.0F, vBot,
                0.0F, topY,  sideW, 1.0F, vTop,
                0.0F, topY, -sideW, 0.0F, vTop, col);
    }

    public static void emitRotatedZDisc(VertexConsumer vc, Matrix4f m,
                                        float cx, float cy, float cz, float r, float angleRad, int argb) {
        float c = Mth.cos(angleRad) * r;
        float s = Mth.sin(angleRad) * r;
        emitRawQuad(vc, m,
                cx - c + s, cy - s - c, cz, 0.0F, 0.0F,
                cx + c + s, cy + s - c, cz, 1.0F, 0.0F,
                cx + c - s, cy + s + c, cz, 1.0F, 1.0F,
                cx - c - s, cy - s + c, cz, 0.0F, 1.0F, argb);
    }

    public static void emitZQuad(VertexConsumer vc, Matrix4f m,
                                 float cx, float cy, float cz, float rx, float ry, int argb) {
        emitRawQuad(vc, m,
                cx - rx, cy - ry, cz, 0.0F, 1.0F,
                cx + rx, cy - ry, cz, 1.0F, 1.0F,
                cx + rx, cy + ry, cz, 1.0F, 0.0F,
                cx - rx, cy + ry, cz, 0.0F, 0.0F, argb);
    }

    public static void emitXQuad(VertexConsumer vc, Matrix4f m,
                                 float cx, float cy, float cz, float rz, float ry, int argb) {
        emitRawQuad(vc, m,
                cx, cy - ry, cz - rz, 0.0F, 1.0F,
                cx, cy - ry, cz + rz, 1.0F, 1.0F,
                cx, cy + ry, cz + rz, 1.0F, 0.0F,
                cx, cy + ry, cz - rz, 0.0F, 0.0F, argb);
    }

    public static void emitCrossedGlow(VertexConsumer vc, Matrix4f m,
                                       float cx, float cy, float cz, float rx, float ry, int argb) {
        emitZQuad(vc, m, cx, cy, cz, rx, ry, argb);
        emitXQuad(vc, m, cx, cy, cz, rx, ry, argb);
    }

    private static void emitBox(VertexConsumer vc, Matrix4f m,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                int col, boolean invert) {
        emitOrientedQuad(vc, m, x0, y0, z1, 0, 1, col, x1, y0, z1, 1, 1, col, x1, y1, z1, 1, 0, col, x0, y1, z1, 0, 0, col, invert);
        emitOrientedQuad(vc, m, x1, y0, z0, 0, 1, col, x0, y0, z0, 1, 1, col, x0, y1, z0, 1, 0, col, x1, y1, z0, 0, 0, col, invert);
        emitOrientedQuad(vc, m, x1, y0, z1, 0, 1, col, x1, y0, z0, 1, 1, col, x1, y1, z0, 1, 0, col, x1, y1, z1, 0, 0, col, invert);
        emitOrientedQuad(vc, m, x0, y0, z0, 0, 1, col, x0, y0, z1, 1, 1, col, x0, y1, z1, 1, 0, col, x0, y1, z0, 0, 0, col, invert);
        emitOrientedQuad(vc, m, x0, y1, z1, 0, 1, col, x1, y1, z1, 1, 1, col, x1, y1, z0, 1, 0, col, x0, y1, z0, 0, 0, col, invert);
        emitOrientedQuad(vc, m, x0, y0, z0, 0, 1, col, x1, y0, z0, 1, 1, col, x1, y0, z1, 1, 0, col, x0, y0, z1, 0, 0, col, invert);
    }

    private static void emitTaperedBox(VertexConsumer vc, Matrix4f m,
                                       float y0, float wx0, float wz0,
                                       float y1, float wx1, float wz1,
                                       int col, boolean invert) {
        emitOrientedQuad(vc, m, -wx0, y0,  wz0, 0, 1, col,  wx0, y0,  wz0, 1, 1, col,  wx1, y1,  wz1, 1, 0, col, -wx1, y1,  wz1, 0, 0, col, invert);
        emitOrientedQuad(vc, m,  wx0, y0, -wz0, 0, 1, col, -wx0, y0, -wz0, 1, 1, col, -wx1, y1, -wz1, 1, 0, col,  wx1, y1, -wz1, 0, 0, col, invert);
        emitOrientedQuad(vc, m,  wx0, y0,  wz0, 0, 1, col,  wx0, y0, -wz0, 1, 1, col,  wx1, y1, -wz1, 1, 0, col,  wx1, y1,  wz1, 0, 0, col, invert);
        emitOrientedQuad(vc, m, -wx0, y0, -wz0, 0, 1, col, -wx0, y0,  wz0, 1, 1, col, -wx1, y1,  wz1, 1, 0, col, -wx1, y1, -wz1, 0, 0, col, invert);
        emitOrientedQuad(vc, m, -wx1, y1,  wz1, 0, 1, col,  wx1, y1,  wz1, 1, 1, col,  wx1, y1, -wz1, 1, 0, col, -wx1, y1, -wz1, 0, 0, col, invert);
        emitOrientedQuad(vc, m, -wx0, y0, -wz0, 0, 1, col,  wx0, y0, -wz0, 1, 1, col,  wx0, y0,  wz0, 1, 0, col, -wx0, y0,  wz0, 0, 0, col, invert);
    }

    public static void emitOctPrism(VertexConsumer vc, Matrix4f m,
                                    float x0, float y0, float z0,
                                    float x1, float y1, float z1,
                                    float rx0, float rz0, float rx1, float rz1,
                                    int col, boolean invert) {
        Vector3f axis = new Vector3f(x1 - x0, y1 - y0, z1 - z0);
        float len = axis.length();
        if (len < 1e-5F) return;
        axis.div(len);
        Vector3f ref = Math.abs(axis.y) < 0.92F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = new Vector3f(ref).cross(axis).normalize();
        Vector3f v = new Vector3f(axis).cross(u).normalize();

        int sides = 8;
        for (int i = 0; i < sides; i++) {
            float a0 = (i / (float) sides) * Mth.TWO_PI;
            float a1 = ((i + 1) / (float) sides) * Mth.TWO_PI;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            float px00 = x0 + u.x * c0 * rx0 + v.x * s0 * rz0;
            float py00 = y0 + u.y * c0 * rx0 + v.y * s0 * rz0;
            float pz00 = z0 + u.z * c0 * rx0 + v.z * s0 * rz0;

            float px01 = x0 + u.x * c1 * rx0 + v.x * s1 * rz0;
            float py01 = y0 + u.y * c1 * rx0 + v.y * s1 * rz0;
            float pz01 = z0 + u.z * c1 * rx0 + v.z * s1 * rz0;

            float px11 = x1 + u.x * c1 * rx1 + v.x * s1 * rz1;
            float py11 = y1 + u.y * c1 * rx1 + v.y * s1 * rz1;
            float pz11 = z1 + u.z * c1 * rx1 + v.z * s1 * rz1;

            float px10 = x1 + u.x * c0 * rx1 + v.x * s0 * rz1;
            float py10 = y1 + u.y * c0 * rx1 + v.y * s0 * rz1;
            float pz10 = z1 + u.z * c0 * rx1 + v.z * s0 * rz1;

            float tu0 = i / (float) sides;
            float tu1 = (i + 1) / (float) sides;
            emitOrientedQuad(vc, m,
                    px00, py00, pz00, tu0, 1.0F, col,
                    px01, py01, pz01, tu1, 1.0F, col,
                    px11, py11, pz11, tu1, 0.0F, col,
                    px10, py10, pz10, tu0, 0.0F, col, invert);
        }
    }

    private static void emitOrientedQuad(VertexConsumer vc, Matrix4f m,
                                         float x0, float y0, float z0, float u0, float v0, int c0,
                                         float x1, float y1, float z1, float u1, float v1, int c1,
                                         float x2, float y2, float z2, float u2, float v2, int c2,
                                         float x3, float y3, float z3, float u3, float v3, int c3,
                                         boolean invert) {
        if (invert) {
            addV(vc, m, x0, y0, z0, u0, v0, c0);
            addV(vc, m, x3, y3, z3, u3, v3, c3);
            addV(vc, m, x2, y2, z2, u2, v2, c2);
            addV(vc, m, x1, y1, z1, u1, v1, c1);
        } else {
            addV(vc, m, x0, y0, z0, u0, v0, c0);
            addV(vc, m, x1, y1, z1, u1, v1, c1);
            addV(vc, m, x2, y2, z2, u2, v2, c2);
            addV(vc, m, x3, y3, z3, u3, v3, c3);
        }
    }

    public static void emitRawQuad(VertexConsumer vc, Matrix4f m,
                                   float x0, float y0, float z0, float u0, float v0,
                                   float x1, float y1, float z1, float u1, float v1,
                                   float x2, float y2, float z2, float u2, float v2,
                                   float x3, float y3, float z3, float u3, float v3,
                                   int argb) {
        addV(vc, m, x0, y0, z0, u0, v0, argb);
        addV(vc, m, x1, y1, z1, u1, v1, argb);
        addV(vc, m, x2, y2, z2, u2, v2, argb);
        addV(vc, m, x3, y3, z3, u3, v3, argb);
    }

    private static void addV(VertexConsumer vc, Matrix4f m,
                             float x, float y, float z, float u, float v, int argb) {
        int a = FastColor.ARGB32.alpha(argb);
        int r = FastColor.ARGB32.red(argb);
        int g = FastColor.ARGB32.green(argb);
        int b = FastColor.ARGB32.blue(argb);
        vc.addVertex(m, x, y, z).setColor(r, g, b, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
    }

    public static void emitVerticalCrossLightning(VertexConsumer vc, Matrix4f m,
                                                  float cx, float botY, float cz,
                                                  float height, float halfW, int col) {
        emitRawQuad(vc, m,
                cx - halfW, botY, cz, 0.0F, 1.0F,
                cx + halfW, botY, cz, 1.0F, 1.0F,
                cx + halfW, botY + height, cz, 1.0F, 0.0F,
                cx - halfW, botY + height, cz, 0.0F, 0.0F, col);
        emitRawQuad(vc, m,
                cx, botY, cz - halfW, 0.0F, 1.0F,
                cx, botY, cz + halfW, 1.0F, 1.0F,
                cx, botY + height, cz + halfW, 1.0F, 0.0F,
                cx, botY + height, cz - halfW, 0.0F, 0.0F, col);
    }
}
