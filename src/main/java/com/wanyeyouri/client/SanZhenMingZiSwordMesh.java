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
 * 「三真明子剑（常世明子剑）」v2.3 原漫级双体跨时空 3D 实模与动态翻涌墨边青绿流云构建器：
 * <ul>
 *   <li>彻底剔除一切非原漫的黄色圆圈法阵；</li>
 *   <li>当世悬宝塔剑柄底部与九天 92 格门钉巨刃顶端均采用多层 3D 涌动卷云团 + 逐顶点波浪翻卷祥云翼 + 循环飘升游离墨边绿云朵！</li>
 * </ul>
 */
public final class SanZhenMingZiSwordMesh {
    public static final ResourceLocation TEX_PAGODA_HILT = mingziTex("mingzi_pagoda_hilt.png");
    public static final ResourceLocation TEX_CYAN_CLOUD = mingziTex("mingzi_cyan_cloud.png");
    public static final ResourceLocation TEX_CLOUD_TENDRIL = mingziTex("mingzi_cloud_tendril.png");
    public static final ResourceLocation TEX_CLOUD_WISP = mingziTex("mingzi_cloud_wisp.png");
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

    /**
     * 渲染手持 / 背后悬浮的「三真明子剑 · 宝塔剑柄 + 动态翻涌青绿流云切面」（无任何黄色圆圈法阵！）。
     */
    public static void renderPagodaHilt(PoseStack pose, MultiBufferSource buffer,
                                        float time, float charge, boolean showAirVortex, float stubGlowLen) {
        pose.pushPose();
        try {
            pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            Matrix4f m = pose.last().pose();

            // Pass 1: 巍峨黑墨飞白宝塔剑柄（圆顶宝刹 + 飞檐挑台 + 透空圆窗四立柱 + 十字城阙护手）
            VertexConsumer hiltVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_PAGODA_HILT));
            emitArchitecturalPagodaHilt(hiltVc, m, false);

            // Pass 2: 国漫粗黑墨外翻轮廓壳（Inverted Hull）
            VertexConsumer outVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
            emitArchitecturalPagodaHilt(outVc, m, true);

            // Pass 3: 仅在十字护手正反石面上镶嵌小巧古朴的三真三勾玉徽纹（参考图 8 / 图 10，绝不画黄色大法阵圆圈！）
            VertexConsumer crestVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_crest", TEX_SEAL_ARRAY));
            int crestCol = FastColor.ARGB32.color(235, 245, 215, 135);
            emitZQuad(crestVc, m, 0.0F, -5.75F,  1.82F, 1.55F, 1.55F, crestCol);
            emitZQuad(crestVc, m, 0.0F, -5.75F, -1.82F, 1.55F, 1.55F, crestCol);

            // Pass 4: 参考图 8 悬柄背后的水墨气旋涟漪（无黄色法阵，纯黑白青气浪涡流！）
            if (showAirVortex || charge > 0.02F) {
                VertexConsumer airVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_air_ripple", TEX_AIR_RIPPLE));
                float airR = (showAirVortex ? 13.5F : 8.5F) + 6.5F * charge;
                int airAlpha = showAirVortex ? 205 : (int) (190 * Mth.clamp(charge * 1.5F, 0.25F, 1.0F));
                emitRotatedZDisc(airVc, m, 2.2F, 0.8F, -2.1F, airR, -time * 0.055F,
                        FastColor.ARGB32.color(airAlpha, 235, 250, 252));
                emitRotatedZDisc(airVc, m, 2.2F, 0.8F, -2.3F, airR * 0.74F, time * 0.085F + 1.1F,
                        FastColor.ARGB32.color((int) (airAlpha * 0.8F), 210, 248, 240));
            }

            // Pass 5: 青云切面下方探出的半截冰白青金剑根（常态微露吞口，威慑态/蓄力态探出半截寒芒）
            if (stubGlowLen > 0.2F) {
                VertexConsumer bladeVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_stub_blade", TEX_COLOSSAL_BLADE));
                float len = stubGlowLen * (1.0F + 0.45F * charge);
                float hw = 3.2F + 0.6F * charge;
                int stubCol = FastColor.ARGB32.color(242, 236, 255, 255);
                emitVerticalCrossBlade(bladeVc, m, -8.2F, -8.2F - len, hw, stubCol, 0.0F, 0.58F);
            }

            // Pass 6: 剧烈翻涌、波浪卷曲、持续飘散游离云朵的动态墨边青绿流云切面（1:1 参考图 8 / 图 9 / 图 10！）
            emitDynamicHiltClouds(pose, buffer, time, charge);

            // Pass 7: 清冽克制的翡翠青灵辉光（绝无黄光污染）
            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_hilt_glow", TEX_SOFT_GLOW));
            int cyanGlow = FastColor.ARGB32.color((int) (95 + 85 * charge), 72, 245, 186);
            emitCrossedGlow(glowVc, pose.last().pose(), 0.0F, -9.0F, 0.0F,
                    7.2F + 3.5F * charge, 3.8F + 1.8F * charge, cyanGlow);
            if (stubGlowLen > 4.0F) {
                int whiteCyan = FastColor.ARGB32.color(145, 200, 255, 245);
                emitCrossedGlow(glowVc, pose.last().pose(), 0.0F, -11.8F, 0.0F,
                        5.4F, stubGlowLen * 0.58F, whiteCyan);
            }
        } finally {
            pose.popPose();
        }
    }

    /** 1:1 复刻参考图 8 & 图 9 的黑墨飞白宝塔巨型剑柄拓扑（总高约 23 单位）。 */
    private static void emitArchitecturalPagodaHilt(VertexConsumer vc, Matrix4f m, boolean outline) {
        float p = outline ? 0.28F : 0.0F;
        int col = outline ? FastColor.ARGB32.color(255, 8, 11, 13) : FastColor.ARGB32.color(255, 255, 255, 255);
        int darkCol = outline ? col : FastColor.ARGB32.color(255, 195, 210, 220);

        // 1) 顶部宝珠穹顶剑首
        emitOctPrism(vc, m, 0.0F, 9.4F - p * 0.3F, 0.0F, 0.0F, 12.2F, 0.0F,
                2.55F + p, 2.55F + p, 2.35F + p, 2.35F + p, col, outline);
        emitOctPrism(vc, m, 0.0F, 12.2F, 0.0F, 0.0F, 13.9F + p, 0.0F,
                2.35F + p, 2.35F + p, 0.95F + p, 0.95F + p, col, outline);

        // 2) 宽挑檐宝塔台座
        emitTaperedBox(vc, m, 7.4F - p, 3.35F + p, 2.25F + p, 9.4F + p, 3.85F + p, 2.55F + p, col, outline);

        // 3) 上段握柱与雕花节箍
        emitBox(vc, m, -2.15F - p, 2.2F - p, -1.55F - p, 2.15F + p, 7.4F + p, 1.55F + p, col, outline);
        emitBox(vc, m, -2.55F - p, 4.5F - p, -1.78F - p, 2.55F + p, 5.25F + p, 1.78F + p, darkCol, outline);

        // 4) 中下段透空圆窗宝塔阁 + 悬浮墨珠（参考图 9 标志性结构！）
        emitBox(vc, m, -2.45F - p, -3.4F - p, -1.65F - p, -1.05F + p * 0.35F, 2.2F + p, 1.65F + p, col, outline);
        emitBox(vc, m,  1.05F - p * 0.35F, -3.4F - p, -1.65F - p,  2.45F + p, 2.2F + p, 1.65F + p, col, outline);
        emitOctPrism(vc, m, 0.0F, -2.1F - p, 0.0F, 0.0F, -0.5F + p, 0.0F,
                0.78F + p * 0.7F, 0.78F + p * 0.7F, 0.72F + p * 0.7F, 0.72F + p * 0.7F, darkCol, outline);

        // 5) 宝塔基座叠涩阶
        emitTaperedBox(vc, m, -4.3F - p, 3.30F + p, 1.95F + p, -3.4F + p, 2.75F + p, 1.75F + p, darkCol, outline);

        // 6) 城阙十字重剑格与城垛双耳
        emitBox(vc, m, -6.85F - p, -7.25F - p, -1.76F - p, 6.85F + p, -4.30F + p, 1.76F + p, col, outline);
        emitBox(vc, m, -6.95F - p, -4.30F - p, -1.62F - p, -4.85F + p, -2.85F + p, 1.62F + p, darkCol, outline);
        emitBox(vc, m,  4.85F - p, -4.30F - p, -1.62F - p,  6.95F + p, -2.85F + p, 1.62F + p, darkCol, outline);
        emitTaperedBox(vc, m, -9.0F - p, 2.85F + p, 1.32F + p, -7.25F + p, 3.55F + p, 1.58F + p, col, outline);
    }

    /**
     * 护手底部动态翻涌的三层墨边青绿流云系统：
     * 1) 8 团由剑口向外沸腾涌出、呼吸缩放的 3D 墨边绿云团；
     * 2) 4 翼逐顶点正弦波浪翻卷的向上弯钩祥云翼（参考图 8 / 图 9 两侧翻卷云浪！）；
     * 3) 8 朵从主云海剥离、盘旋上升消散的游离小墨边绿云朵！
     */
    private static void emitDynamicHiltClouds(PoseStack pose, MultiBufferSource buffer, float time, float charge) {
        float speed = 1.0F + 0.85F * charge;
        float t = time * speed;
        float scale = 1.0F + 0.38F * charge;

        // A) 核心沸腾涌动云海（多层起伏 + 8 团径向翻滚沸腾云包）
        VertexConsumer cloudVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_hilt_cloud", TEX_CYAN_CLOUD));
        emitUndulatingCloudCanopy(cloudVc, pose.last().pose(), -8.55F, 8.2F * scale, 0.85F * scale, t * 0.18F, 248);
        emitUndulatingCloudCanopy(cloudVc, pose.last().pose(), -9.45F, 6.4F * scale, 0.70F * scale, -t * 0.24F + 1.4F, 232);

        for (int i = 0; i < 8; i++) {
            float life = fract(t * 0.026F + i * 0.125F);
            float env = Mth.sin(life * Mth.PI);
            float ang = i * (Mth.TWO_PI / 8.0F) + t * 0.032F;
            float rad = Mth.lerp(life, 1.2F, 6.6F) * scale;
            float py = -9.1F + 1.65F * life + 0.45F * Mth.sin(t * 0.19F + i * 1.3F);
            float puffR = (2.8F + 2.4F * env) * scale;
            int col = FastColor.ARGB32.color(Mth.clamp((int) (245 * env), 0, 250), 255, 255, 255);

            pose.pushPose();
            pose.translate(Mth.cos(ang) * rad, py, Mth.sin(ang) * rad * 0.68F);
            pose.mulPose(Axis.YP.rotationDegrees(-ang * Mth.RAD_TO_DEG + 90.0F));
            pose.mulPose(Axis.ZP.rotationDegrees(18.0F * Mth.sin(t * 0.15F + i)));
            emitZQuad(cloudVc, pose.last().pose(), 0.0F, 0.0F, 0.0F, puffR, puffR * 0.74F, col);
            pose.popPose();
        }

        // B) 4 翼逐顶点动态波浪翻卷的墨边青绿祥云卷翼（左右主云角高高上扬翻卷，1:1 参考图 8 & 图 9！）
        VertexConsumer wingVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_hilt_tendril", TEX_CLOUD_TENDRIL));
        float[] wingYaws = {0.0F, 180.0F, 52.0F, -128.0F};
        float[] wingLengths = {11.2F, 11.2F, 8.2F, 8.2F};
        for (int w = 0; w < 4; w++) {
            boolean mirror = (w == 1 || w == 3);
            pose.pushPose();
            pose.translate(0.0F, -9.1F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(wingYaws[w] + 6.0F * Mth.sin(t * 0.10F + w)));
            emitWaveAnimatedCloudWing(wingVc, pose.last().pose(),
                    1.6F * scale, wingLengths[w] * scale, 6.8F * scale,
                    t, w * 1.57F, 0.95F * scale, mirror, 250);
            pose.popPose();
        }

        // C) 8 朵向上飘散游离的墨边小绿云朵（参考图 9 / 图 10 剑柄四周飘飞的墨线小青云！）
        VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_hilt_wisp", TEX_CLOUD_WISP));
        for (int i = 0; i < 8; i++) {
            float life = fract(t * 0.022F + i * 0.125F);
            float fade = life < 0.2F ? (life / 0.2F) : (1.0F - (life - 0.2F) / 0.8F);
            float ang = i * (Mth.TWO_PI / 8.0F) + life * 1.4F + t * 0.02F;
            float rad = (3.4F + 6.8F * life) * scale;
            float wy = -8.6F + 12.5F * life;
            float wr = (1.15F + 1.10F * Mth.sin(life * Mth.PI)) * scale;
            int wCol = FastColor.ARGB32.color(Mth.clamp((int) (242 * fade), 0, 248), 255, 255, 255);

            pose.pushPose();
            pose.translate(Mth.cos(ang) * rad, wy, Mth.sin(ang) * rad * 0.65F);
            pose.mulPose(Axis.YP.rotationDegrees(-ang * Mth.RAD_TO_DEG));
            pose.mulPose(Axis.ZP.rotationDegrees(life * 42.0F * (i % 2 == 0 ? 1 : -1)));
            emitZQuad(wispVc, pose.last().pose(), 0.0F, 0.0F, 0.0F, wr * 1.25F, wr, wCol);
            pose.popPose();
        }
    }

    // =========================================================================
    // 跨三千年天降 92 格通天「万业尸仙的门钉」巨刃 + 68 格动态翻涌青绿云海！（零黄色法阵！）
    // =========================================================================
    public static void renderColossalDoorNailBlade(PoseStack pose, MultiBufferSource buffer,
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

            // Pass 1: 92 格立体四斜面冰白×青钢巨型实体门钉剑体
            VertexConsumer solidBlade = buffer.getBuffer(
                    fadeOut > 0.92F ? BladeRenderTypes.solidUnlit(TEX_COLOSSAL_BLADE)
                            : BladeRenderTypes.translucentLayer("mingzi_doornail_body", TEX_COLOSSAL_BLADE));
            emitMonumental3DDoorNailCore(solidBlade, m, tipY, bladeHeight, 7.6F, 3.10F, aSolid, false);

            // Pass 2: 92 格巨剑粗犷国漫黑墨外翻轮廓壳
            if (fadeOut > 0.85F) {
                VertexConsumer outVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
                emitMonumental3DDoorNailCore(outVc, m, tipY, bladeHeight, 7.6F, 3.10F, 255, true);
            }

            // Pass 3: 剑尖十字星芒折射宽幅画片
            VertexConsumer artBlade = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_doornail_art", TEX_COLOSSAL_BLADE));
            int artCol = FastColor.ARGB32.color(Mth.clamp((int) (238 * fadeOut), 0, 245), 245, 255, 255);
            emitVerticalCrossBlade(artBlade, m, cloudY, tipY, 8.4F, artCol, 0.0F, 1.0F);

            // Pass 4: 九天之上直径 68 格的 3D 波浪翻滚墨边青绿云海漩涡（1:1 参考图 1，彻底无黄色圆圈法阵！）
            VertexConsumer cloudVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sky_cloud", TEX_CYAN_CLOUD));
            int skyAlpha = Mth.clamp((int) (250 * fadeOut), 0, 252);
            emitUndulatingCloudCanopy(cloudVc, m, cloudY + 1.8F, 34.0F, 3.4F, worldTime * 0.16F, skyAlpha);
            emitUndulatingCloudCanopy(cloudVc, m, cloudY - 1.6F, 26.5F, 2.8F, -worldTime * 0.22F + 1.3F, (int) (skyAlpha * 0.92F));
            emitUndulatingCloudCanopy(cloudVc, m, cloudY - 4.4F, 18.5F, 2.2F, worldTime * 0.28F + 2.5F, skyAlpha);

            // 12 团围绕巨刃出云口剧烈沸腾翻滚的 3D 立体青绿云团（从地面平视/仰视饱满立体！）
            for (int i = 0; i < 12; i++) {
                float life = fract(worldTime * 0.018F + i / 12.0F);
                float env = Mth.sin(life * Mth.PI);
                float ang = i * (Mth.TWO_PI / 12.0F) + worldTime * 0.014F;
                float rad = Mth.lerp(life, 5.5F, 26.0F);
                float py = cloudY - 3.5F + 4.8F * Mth.sin(life * Mth.PI + i);
                float pr = 8.5F + 6.5F * env;
                int pCol = FastColor.ARGB32.color(Mth.clamp((int) (242 * env * fadeOut), 0, 248), 255, 255, 255);

                pose.pushPose();
                pose.translate(Mth.cos(ang) * rad, py, Mth.sin(ang) * rad);
                pose.mulPose(Axis.YP.rotationDegrees(-ang * Mth.RAD_TO_DEG + 90.0F));
                pose.mulPose(Axis.ZP.rotationDegrees(15.0F * Mth.sin(worldTime * 0.12F + i)));
                emitZQuad(cloudVc, pose.last().pose(), 0.0F, 0.0F, 0.0F, pr, pr * 0.68F, pCol);
                pose.popPose();
            }

            if (dropProgress >= 0.85F) {
                float groundShock = Mth.clamp((age - 4.5F) / 16.0F, 0.0F, 1.0F);
                float ringR = Mth.lerp(groundShock, 6.5F, 19.5F);
                int gAlpha = Mth.clamp((int) (225 * (1.0F - 0.30F * groundShock) * fadeOut), 0, 235);
                emitUndulatingCloudCanopy(cloudVc, m, 0.45F, ringR, 1.35F, -worldTime * 0.25F, gAlpha);
            }

            // Pass 5: 6 翼高空巨型波浪翻卷墨边青绿祥云角 + 地面翻卷青云浪（同一 wingVc 连续写入！）
            VertexConsumer wingVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sky_tendril", TEX_CLOUD_TENDRIL));
            for (int w = 0; w < 6; w++) {
                pose.pushPose();
                pose.translate(0.0F, cloudY - 2.5F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(w * 60.0F + worldTime * 0.28F));
                emitWaveAnimatedCloudWing(wingVc, pose.last().pose(),
                        8.0F, 28.0F, 16.5F, worldTime, w * 1.05F, 2.8F, (w % 2 == 1), skyAlpha);
                pose.popPose();
            }
            if (dropProgress >= 0.85F) {
                float groundShock = Mth.clamp((age - 4.5F) / 16.0F, 0.0F, 1.0F);
                float ringR = Mth.lerp(groundShock, 6.5F, 19.5F);
                int gAlpha = Mth.clamp((int) (225 * (1.0F - 0.30F * groundShock) * fadeOut), 0, 235);
                for (int w = 0; w < 6; w++) {
                    pose.pushPose();
                    pose.translate(0.0F, 0.25F, 0.0F);
                    pose.mulPose(Axis.YP.rotationDegrees(w * 60.0F - worldTime * 0.45F));
                    emitWaveAnimatedCloudWing(wingVc, pose.last().pose(),
                            ringR * 0.45F, ringR * 0.65F, 4.2F, worldTime * 1.3F, w * 1.1F, 0.75F, (w % 2 == 0), gAlpha);
                    pose.popPose();
                }
            }

            // Pass 6: 沿 92 格巨剑两侧飘散倾泻的 24 朵游离青绿墨云与飞散青墨灵尘（1:1 参考图 1 剑身两侧漫天青绿飞散微粒！）
            VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("mingzi_sky_wisp", TEX_CLOUD_WISP));
            for (int i = 0; i < 24; i++) {
                float life = fract(worldTime * 0.020F + i / 24.0F);
                float env = Mth.sin(life * Mth.PI);
                float ang = i * 2.39996F + worldTime * 0.022F;
                float rad = 9.2F + 14.5F * ((i % 5) / 4.0F) + 3.0F * Mth.sin(worldTime * 0.11F + i);
                float wy = Mth.lerp(life, cloudY - 2.0F, Math.max(1.5F, tipY + 4.0F));
                float wr = 1.6F + 2.2F * ((i % 3) * 0.5F) * env;
                int wCol = FastColor.ARGB32.color(Mth.clamp((int) (235 * env * fadeOut), 0, 245), 255, 255, 255);

                pose.pushPose();
                pose.translate(Mth.cos(ang) * rad, wy, Mth.sin(ang) * rad);
                pose.mulPose(Axis.YP.rotationDegrees(-ang * Mth.RAD_TO_DEG + worldTime * 1.2F));
                emitZQuad(wispVc, pose.last().pose(), 0.0F, 0.0F, 0.0F, wr * 1.3F, wr, wCol);
                pose.popPose();
            }

            // Pass 7: 清冽冰青白通天剑罡辉光（Additive soft_glow.png）
            VertexConsumer glowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("mingzi_doornail_glow", TEX_SOFT_GLOW));
            float flash = age < 14.0F ? (1.0F - age / 14.0F) : 0.0F;
            int pillarGlow = FastColor.ARGB32.color(
                    Mth.clamp((int) ((105 + 115 * flash) * fadeOut), 0, 240), 145, 255, 232);
            emitCrossedGlow(glowVc, m, 0.0F, tipY + bladeHeight * 0.45F, 0.0F,
                    11.0F + 5.5F * flash, bladeHeight * 0.50F, pillarGlow);
            int tipStarCol = FastColor.ARGB32.color(
                    Mth.clamp((int) ((160 + 90 * flash) * fadeOut), 0, 255), 230, 255, 250);
            emitCrossedGlow(glowVc, m, 0.0F, Math.max(1.2F, tipY + 6.5F), 0.0F,
                    10.0F + 7.5F * flash, 9.0F + 5.5F * flash, tipStarCol);
        } finally {
            pose.popPose();
        }
    }

    /**
     * 3D 波浪起伏青云华盖网格（16 扇区 × 2 径向环，每个顶点实时随行波上下起伏翻涌，彻底告别死板平面圆盘！）。
     */
    private static void emitUndulatingCloudCanopy(VertexConsumer vc, Matrix4f m,
                                                  float baseY, float radius, float waveAmp,
                                                  float phaseTime, int alpha) {
        int sectors = 16;
        int colCenter = FastColor.ARGB32.color(alpha, 255, 255, 255);
        int colMid = FastColor.ARGB32.color(alpha, 245, 255, 250);
        int colRim = FastColor.ARGB32.color(alpha, 235, 255, 246);

        float cy0 = baseY + waveAmp * 0.35F * Mth.sin(phaseTime * 1.1F);
        float rMid = radius * 0.54F;

        for (int i = 0; i < sectors; i++) {
            float a0 = (i / (float) sectors) * Mth.TWO_PI + phaseTime * 0.08F;
            float a1 = ((i + 1) / (float) sectors) * Mth.TWO_PI + phaseTime * 0.08F;

            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            // UV coordinates rotate gently inside [0..1] disk
            float ua0 = (i / (float) sectors) * Mth.TWO_PI;
            float ua1 = ((i + 1) / (float) sectors) * Mth.TWO_PI;
            float uc0 = Mth.cos(ua0), us0 = Mth.sin(ua0);
            float uc1 = Mth.cos(ua1), us1 = Mth.sin(ua1);

            float ym0 = baseY + waveAmp * Mth.sin(a0 * 3.0F - phaseTime * 1.35F);
            float ym1 = baseY + waveAmp * Mth.sin(a1 * 3.0F - phaseTime * 1.35F);
            float yr0 = baseY + waveAmp * 1.35F * Mth.sin(a0 * 4.0F - phaseTime * 1.75F + 0.9F);
            float yr1 = baseY + waveAmp * 1.35F * Mth.sin(a1 * 4.0F - phaseTime * 1.75F + 0.9F);

            // Inner ring quad (degenerate triangle fan via center repeated)
            addV(vc, m, 0.0F, cy0, 0.0F, 0.5F, 0.5F, colCenter);
            addV(vc, m, c0 * rMid, ym0, s0 * rMid, 0.5F + uc0 * 0.27F, 0.5F + us0 * 0.27F, colMid);
            addV(vc, m, c1 * rMid, ym1, s1 * rMid, 0.5F + uc1 * 0.27F, 0.5F + us1 * 0.27F, colMid);
            addV(vc, m, 0.0F, cy0, 0.0F, 0.5F, 0.5F, colCenter);

            // Outer billowing ring quad
            addV(vc, m, c0 * rMid, ym0, s0 * rMid, 0.5F + uc0 * 0.27F, 0.5F + us0 * 0.27F, colMid);
            addV(vc, m, c0 * radius, yr0, s0 * radius, 0.5F + uc0 * 0.50F, 0.5F + us0 * 0.50F, colRim);
            addV(vc, m, c1 * radius, yr1, s1 * radius, 0.5F + uc1 * 0.50F, 0.5F + us1 * 0.50F, colRim);
            addV(vc, m, c1 * rMid, ym1, s1 * rMid, 0.5F + uc1 * 0.27F, 0.5F + us1 * 0.27F, colMid);
        }
    }

    /**
     * 6 段逐顶点正弦行波变形的动态卷云翼：让向上弯卷的墨边青绿祥云角在空中如活物般翻涌舒展！
     */
    public static void emitWaveAnimatedCloudWing(VertexConsumer vc, Matrix4f m,
                                                 float startX, float spanX, float heightY,
                                                 float time, float phase, float waveAmp,
                                                 boolean flipU, int alpha) {
        int segs = 6;
        int col = FastColor.ARGB32.color(alpha, 255, 255, 255);
        for (int s = 0; s < segs; s++) {
            float t0 = s / (float) segs;
            float t1 = (s + 1) / (float) segs;

            float x0 = startX + spanX * t0;
            float x1 = startX + spanX * t1;

            float wy0 = waveAmp * t0 * Mth.sin(t0 * 4.2F - time * 0.22F + phase);
            float wy1 = waveAmp * t1 * Mth.sin(t1 * 4.2F - time * 0.22F + phase);
            float wz0 = waveAmp * 0.75F * t0 * Mth.cos(t0 * 3.4F - time * 0.18F + phase);
            float wz1 = waveAmp * 0.75F * t1 * Mth.cos(t1 * 3.4F - time * 0.18F + phase);

            float u0 = flipU ? (1.0F - t0) : t0;
            float u1 = flipU ? (1.0F - t1) : t1;
            float dir = flipU ? -1.0F : 1.0F;

            emitRawQuad(vc, m,
                    dir * x0, -heightY * 0.22F + wy0, wz0, flipU ? (1.0F - u0) : t0, 1.0F,
                    dir * x1, -heightY * 0.22F + wy1, wz1, flipU ? (1.0F - u1) : t1, 1.0F,
                    dir * x1,  heightY * 0.78F + wy1, wz1, flipU ? (1.0F - u1) : t1, 0.0F,
                    dir * x0,  heightY * 0.78F + wy0, wz0, flipU ? (1.0F - u0) : t0, 0.0F,
                    col);
        }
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

    /**
     * 高辨识度国漫洒金青辉树枝段：主树皮八棱柱 + 外翻暖金/青火受光轮廓边（确保黑夜或任意天色下苍劲分叉枝桠皆清晰锐利！）。
     */
    public static void emitBranchSegment(VertexConsumer vc, Matrix4f m,
                                         float x0, float y0, float z0,
                                         float x1, float y1, float z1,
                                         float r0, float r1, int col, boolean rimPass) {
        if (!rimPass) {
            emitOctPrism(vc, m, x0, y0, z0, x1, y1, z1, r0, r0, r1, r1, col, false);
        } else {
            float pad0 = Math.max(0.015F, r0 * 0.15F);
            float pad1 = Math.max(0.011F, r1 * 0.19F);
            emitOctPrism(vc, m, x0, y0, z0, x1, y1, z1, r0 + pad0, r0 + pad0, r1 + pad1, r1 + pad1, col, true);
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
