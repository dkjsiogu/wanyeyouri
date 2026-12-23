package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wanyeyouri.WanYeYouRi;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 「三真明子剑（常世明子剑）」双体跨时空 3D 实模网格构建器（宝塔剑柄 + 92 格跨世门钉巨刃）。
 */
public final class SanZhenMingZiSwordMesh {
    public static final ResourceLocation TEX_PAGODA_HILT = mingziTex("mingzi_pagoda_hilt.png");
    public static final ResourceLocation TEX_CYAN_CLOUD = mingziTex("mingzi_cyan_cloud.png");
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

    public static void renderPagodaHilt(PoseStack pose, MultiBufferSource buffer,
                                        float time, float charge, boolean showSeal, float stubGlowLen) {
        pose.pushPose();
        try {
            pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            Matrix4f m = pose.last().pose();

            VertexConsumer hiltVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_PAGODA_HILT));
            emitArchitecturalPagodaHilt(hiltVc, m, false);

            VertexConsumer outVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
            emitArchitecturalPagodaHilt(outVc, m, true);

            VertexConsumer sealVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_seal", TEX_SEAL_ARRAY));
            float pulse = 0.92F + 0.08F * Mth.sin(time * 0.16F) + 0.18F * charge;
            int goldCol = FastColor.ARGB32.color(248, 255, Mth.clamp((int) (238 * pulse), 200, 255), 188);
            emitZQuad(sealVc, m, 0.0F, -5.6F,  1.88F, 2.35F, 2.35F, goldCol);
            emitZQuad(sealVc, m, 0.0F, -5.6F, -1.88F, 2.35F, 2.35F, goldCol);
            if (showSeal || charge > 0.02F) {
                float sealR = (showSeal ? 18.5F : 11.0F) + 8.5F * charge;
                float spin = time * 0.025F + charge * 0.9F;
                emitRotatedZDisc(sealVc, m, 0.0F, -2.0F, -2.4F, sealR, spin,
                        FastColor.ARGB32.color(showSeal ? 236 : (int) (220 * Mth.clamp(charge * 1.5F, 0.25F, 1.0F)), 255, 242, 185));
            }

            if (stubGlowLen > 0.2F) {
                VertexConsumer bladeVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_stub_blade", TEX_COLOSSAL_BLADE));
                float len = stubGlowLen * (1.0F + 0.45F * charge);
                float hw = 3.2F + 0.6F * charge;
                int stubCol = FastColor.ARGB32.color(242, 236, 255, 255);
                emitVerticalCrossBlade(bladeVc, m, -8.2F, -8.2F - len, hw, stubCol, 0.0F, 0.58F);
            }

            VertexConsumer cloudVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_hilt_cloud", TEX_CYAN_CLOUD));
            emitHiltPortalClouds(cloudVc, m, time, charge);

            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_hilt_glow", TEX_SOFT_GLOW));
            int cyanGlow = FastColor.ARGB32.color((int) (120 + 90 * charge), 120, 255, 224);
            emitCrossedGlow(glowVc, m, 0.0F, -8.8F, 0.0F, 7.5F + 3.5F * charge, 4.2F + 2.0F * charge, cyanGlow);
            if (stubGlowLen > 2.0F) {
                int blindingWhite = FastColor.ARGB32.color(165, 220, 255, 250);
                emitCrossedGlow(glowVc, m, 0.0F, -11.5F, 0.0F, 6.2F, stubGlowLen * 0.65F, blindingWhite);
            }
        } finally {
            pose.popPose();
        }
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

    private static void emitHiltPortalClouds(VertexConsumer vc, Matrix4f m, float time, float charge) {
        float scale = 1.0F + 0.35F * charge;
        int colMain = FastColor.ARGB32.color(246, 255, 255, 255);
        int colSub = FastColor.ARGB32.color(230, 224, 255, 245);

        emitRotatedYDisc(vc, m, 0.0F, -8.5F, 0.0F, 7.8F * scale, time * 0.035F, colMain);
        emitRotatedYDisc(vc, m, 0.0F, -9.3F, 0.0F, 6.2F * scale, -time * 0.050F + 1.2F, colSub);

        float bob = 0.35F * Mth.sin(time * 0.14F);
        emitZQuad(vc, m,  0.0F, -8.8F + bob,  1.45F, 8.6F * scale, 3.6F * scale, colMain);
        emitZQuad(vc, m,  0.0F, -8.8F - bob, -1.45F, 8.6F * scale, 3.6F * scale, colMain);
        emitXQuad(vc, m,  1.15F, -8.9F, 0.0F, 5.6F * scale, 3.3F * scale, colSub);
        emitXQuad(vc, m, -1.15F, -8.9F, 0.0F, 5.6F * scale, 3.3F * scale, colSub);
    }

    public static void renderColossalDoorNailBlade(PoseStack pose, MultiBufferSource buffer,
                                                   float age, float maxAge, float worldTime) {
        float dropProgress = Mth.clamp(age / 5.5F, 0.0F, 1.0F);
        float easeDrop = 1.0F - (1.0F - dropProgress) * (1.0F - dropProgress) * (1.0F - dropProgress);
        float tipY = Mth.lerp(easeDrop, 46.0F, -2.5F);
        float bladeHeight = 92.0F;
        float cloudY = tipY + bladeHeight * 0.92F;

        float fadeOut = age > maxAge - 22.0F ? Mth.clamp((maxAge - age) / 22.0F, 0.0F, 1.0F) : 1.0F;
        if (fadeOut <= 0.01F) return;

        pose.pushPose();
        try {
            Matrix4f m = pose.last().pose();
            int aSolid = Mth.clamp((int) (255 * fadeOut), 12, 255);

            VertexConsumer solidBlade = buffer.getBuffer(
                    fadeOut > 0.92F ? BladeRenderTypes.solidUnlit(TEX_COLOSSAL_BLADE)
                            : BladeRenderTypes.translucentLayer("mingzi_doornail_body", TEX_COLOSSAL_BLADE));
            emitMonumental3DDoorNailCore(solidBlade, m, tipY, bladeHeight, 7.6F, 3.10F, aSolid, false);

            if (fadeOut > 0.85F) {
                VertexConsumer outVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
                emitMonumental3DDoorNailCore(outVc, m, tipY, bladeHeight, 7.6F, 3.10F, 255, true);
            }

            VertexConsumer artBlade = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_doornail_art", TEX_COLOSSAL_BLADE));
            int artCol = FastColor.ARGB32.color(Mth.clamp((int) (238 * fadeOut), 0, 245), 245, 255, 255);
            emitVerticalCrossBlade(artBlade, m, cloudY, tipY, 8.4F, artCol, 0.0F, 1.0F);

            VertexConsumer cloudVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sky_cloud", TEX_CYAN_CLOUD));
            int skyCloudCol = FastColor.ARGB32.color(Mth.clamp((int) (248 * fadeOut), 0, 252), 255, 255, 255);
            int subCloudCol = FastColor.ARGB32.color(Mth.clamp((int) (226 * fadeOut), 0, 235), 215, 255, 242);
            emitRotatedYDisc(cloudVc, m, 0.0F, cloudY + 1.5F, 0.0F, 32.0F, worldTime * 0.018F, skyCloudCol);
            emitRotatedYDisc(cloudVc, m, 0.0F, cloudY - 1.2F, 0.0F, 25.5F, -worldTime * 0.026F + 0.8F, subCloudCol);
            emitRotatedYDisc(cloudVc, m, 0.0F, cloudY - 3.6F, 0.0F, 18.5F, worldTime * 0.034F + 2.1F, skyCloudCol);
            for (int k = 0; k < 4; k++) {
                pose.pushPose();
                pose.translate(0.0F, cloudY - 2.2F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(k * 45.0F + worldTime * 0.35F));
                emitZQuad(cloudVc, pose.last().pose(), 0.0F, 0.0F, 0.0F, 26.0F, 9.2F, skyCloudCol);
                pose.popPose();
            }
            if (dropProgress >= 0.85F) {
                float groundShock = Mth.clamp((age - 4.5F) / 14.0F, 0.0F, 1.0F);
                float ringR = Mth.lerp(groundShock, 5.5F, 16.5F);
                int groundCloudCol = FastColor.ARGB32.color(
                        Mth.clamp((int) (215 * (1.0F - 0.35F * groundShock) * fadeOut), 0, 225), 235, 255, 246);
                emitRotatedYDisc(cloudVc, m, 0.0F, 0.18F, 0.0F, ringR, -worldTime * 0.022F, groundCloudCol);
            }

            VertexConsumer sealVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_doornail_seal", TEX_SEAL_ARRAY));
            int sealCol = FastColor.ARGB32.color(Mth.clamp((int) (235 * fadeOut), 0, 242), 255, 238, 168);
            emitRotatedYDisc(sealVc, m, 0.0F, 0.12F, 0.0F, 18.5F, worldTime * 0.015F, sealCol);
            emitRotatedYDisc(sealVc, m, 0.0F, cloudY + 2.2F, 0.0F, 34.0F, -worldTime * 0.012F, sealCol);

            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_doornail_glow", TEX_SOFT_GLOW));
            float flash = age < 14.0F ? (1.0F - age / 14.0F) : 0.0F;
            int pillarGlow = FastColor.ARGB32.color(
                    Mth.clamp((int) ((115 + 120 * flash) * fadeOut), 0, 245), 165, 255, 240);
            emitCrossedGlow(glowVc, m, 0.0F, tipY + bladeHeight * 0.45F, 0.0F,
                    11.5F + 6.0F * flash, bladeHeight * 0.52F, pillarGlow);
            int tipStarCol = FastColor.ARGB32.color(
                    Mth.clamp((int) ((160 + 90 * flash) * fadeOut), 0, 255), 235, 255, 252);
            emitCrossedGlow(glowVc, m, 0.0F, Math.max(1.2F, tipY + 6.5F), 0.0F,
                    10.5F + 8.0F * flash, 9.5F + 6.0F * flash, tipStarCol);
        } finally {
            pose.popPose();
        }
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

    public static void emitRotatedYDisc(VertexConsumer vc, Matrix4f m,
                                        float cx, float cy, float cz, float r, float angleRad, int argb) {
        float c = Mth.cos(angleRad) * r;
        float s = Mth.sin(angleRad) * r;
        emitRawQuad(vc, m,
                cx - c + s, cy, cz - s - c, 0.0F, 0.0F,
                cx + c + s, cy, cz + s - c, 1.0F, 0.0F,
                cx + c - s, cy, cz + s + c, 1.0F, 1.0F,
                cx - c - s, cy, cz - s + c, 0.0F, 1.0F, argb);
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
