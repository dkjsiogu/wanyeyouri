package com.wanyeyouri.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * 「万业有日涅槃无枝」v2.1 浓墨重彩·活体燃枝·沸腾流火 3D 武器渲染器。
 *
 * <p>在 v2.0 精准还原拓扑的基础上，全面强化国漫厚涂的浓郁色气与双活体动态：</p>
 * <ul>
 *   <li><b>活体动枝</b>：纯白捧日枯枝笼、冲天白锋、外侧分杈与刃身燃烧侧枝随热浪摇曳；</li>
 *   <li><b>流火木心</b>：主干外覆实时向上滚动 UV 的「涅槃沸焰流光膜」，火焰沿木纹源源不断向上涌动；</li>
 *   <li><b>浓烈厚涂色气</b>：高饱和洋红/绯红刃身侧气焰晕 + 护手妖异血光雾 + 纯白枝笼外缘滚烫金橙热浪包裹 + 深邃血朱红日腔；</li>
 *   <li><b>万业之【日】神徽</b>：悬空 360° 球形自转浓金飞白螺旋【日】（带细微苍白雷脉）+ 反向缓转日冕火环；</li>
 *   <li><b>漫天焰丝与墨屑</b>：16 股沿枝身缠绕翻涌的立体火舌 + 44 颗升腾金白/浓橙星火 + 20 颗飘散国漫水墨星屑。</li>
 * </ul>
 */
public final class NirvanaBladeMesh {
    public static final float SUN_CX = 0.0F;
    public static final float SUN_CY = 38.6F;
    public static final float SUN_CZ = 0.0F;
    private static final float SUN_LAYER_DEPTH = 0.004F * 16.0F;

    private static final ResourceLocation TEX_TRUNK = tex("blade_trunk_molten.png");
    private static final ResourceLocation TEX_FLOW = tex("molten_flow_overlay.png");
    private static final ResourceLocation TEX_BARK = tex("charred_bark.png");
    private static final ResourceLocation TEX_WHITE_BRANCH = tex("white_branch_glow.png");
    private static final ResourceLocation TEX_SUN_SPIRAL = tex("sun_spiral_core.png");
    private static final ResourceLocation TEX_SOFT_GLOW = tex("soft_glow.png");
    private static final ResourceLocation TEX_FLAME_WISP = tex("flame_wisp.png");
    private static final ResourceLocation TEX_INK_FLECK = tex("ink_fleck.png");
    private static final ResourceLocation TEX_OUTLINE = tex("outline.png");

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private NirvanaBladeMesh() {
    }

    /** 渲染整把「万业有日涅槃无枝」（ticks 为连续时间，charge ∈ [0, 1] 为蓄力强度）。 */
    public static void render(PoseStack pose, MultiBufferSource buffer, float ticks, float charge) {
        render(pose, buffer, ticks, charge, 0.0F);
    }

    /** 渲染整把「万业有日涅槃无枝」（powerBoost ∈ [0, 1.2] 为全威力巨剑解封带来的日炎沸腾增幅）。 */
    public static void render(PoseStack pose, MultiBufferSource buffer, float ticks, float charge, float powerBoost) {
        pose.pushPose();
        try {
            pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
            float boostedCharge = Mth.clamp(charge + powerBoost * 0.72F, 0.0F, 1.38F);
            renderLayers(pose.last().pose(), buffer, ticks * (1.0F + 0.18F * powerBoost), boostedCharge);
        } finally {
            pose.popPose();
        }
    }

    private static void renderLayers(Matrix4f m, MultiBufferSource buffer, float ticks, float charge) {
        // ------------------------------------------------------------------
        // Pass 1：不透明 3D 实体主体（写深度，绝对立体无穿帮）
        // ------------------------------------------------------------------
        VertexConsumer trunkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_TRUNK));
        StaticGeometry.TRUNK.draw(trunkVc, m);
        renderTrunkSideBranches(trunkVc, m, ticks, charge);

        VertexConsumer outlineVc = buffer.getBuffer(BladeRenderTypes.outlineUnlit(TEX_OUTLINE));
        StaticGeometry.OUTLINE.draw(outlineVc, m);

        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        StaticGeometry.BARK.draw(barkVc, m);

        VertexConsumer whiteVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_WHITE_BRANCH));
        renderWhiteBranchCage(whiteVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 2：日腔浓血朱红底 + 护手/刃身浓郁绯红气焰 + 白枝外缘金橙热浪（Translucent）
        // ------------------------------------------------------------------
        VertexConsumer richAuraVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("rich_color_aura", TEX_SOFT_GLOW));
        renderRichColorBackAuras(richAuraVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 3：刃身实时向上滚动的「涅槃沸焰流光膜」（Additive）
        // ------------------------------------------------------------------
        VertexConsumer flowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("molten_flow", TEX_FLOW));
        renderMoltenFlowMantle(flowVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 4：炽烈加性大气辉光（日腔热芒 + 冠顶帝王金光 + 白枝外缘金橙火晕 + 护手血光）
        // ------------------------------------------------------------------
        VertexConsumer addGlowVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("sun_cavity_add", TEX_SOFT_GLOW));
        renderAtmosphericGlows(addGlowVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 5：悬空缓慢自转的 360° 万业标识【日】（浓金飞白螺旋 + 反向日冕微环）
        // ------------------------------------------------------------------
        VertexConsumer sunVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("sun_core", TEX_SUN_SPIRAL));
        renderFloatingSun(sunVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 6：8 股浓色厚涂半透明跃动火舌（白昼极浓！）+ 16 股炽烈加性螺旋焰丝
        // ------------------------------------------------------------------
        VertexConsumer transWispVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("flame_wisps_rich", TEX_FLAME_WISP));
        renderTranslucentFlamePetals(transWispVc, m, ticks, charge);

        VertexConsumer wispVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("flame_wisps", TEX_FLAME_WISP));
        renderDynamicWisps(wispVc, m, ticks, charge);

        // ------------------------------------------------------------------
        // Pass 7：飘散国漫黑墨星屑（Translucent）+ 上升金白火星 & 妖异品红脉点（Additive）
        // ------------------------------------------------------------------
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("ink_flecks", TEX_INK_FLECK));
        renderFloatingInkFlecks(inkVc, m, ticks, charge);

        VertexConsumer sparkVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("sparks_and_veins", TEX_SOFT_GLOW));
        renderSparksAndVeinDots(sparkVc, m, ticks, charge);
    }

    /** Model-space mesh data is generated once, on the first blade draw. */
    private static final class StaticGeometry {
        private static final CachedMesh TRUNK = buildTrunk(false);
        private static final CachedMesh OUTLINE = buildTrunk(true);
        private static final CachedMesh BARK = buildBark();

        private static CachedMesh buildTrunk(boolean outline) {
            MeshBuilder builder = new MeshBuilder();
            renderMainTrunk(builder, new Matrix4f(), outline);
            return builder.build();
        }

        private static CachedMesh buildBark() {
            MeshBuilder builder = new MeshBuilder();
            Matrix4f identity = new Matrix4f();
            renderHangingRoots(builder, identity);
            renderGuardBranches(builder, identity);
            renderClimbingCharBranches(builder, identity);
            return builder.build();
        }
    }

    private static final class CachedMesh {
        private static final int STRIDE = 8; // position, UV, normal
        private final float[] vertices;
        private final int[] colors;

        private CachedMesh(float[] vertices, int[] colors) {
            this.vertices = vertices;
            this.colors = colors;
        }

        private void draw(VertexConsumer consumer, Matrix4f matrix) {
            Vector3f position = new Vector3f();
            for (int i = 0, offset = 0; i < colors.length; i++, offset += STRIDE) {
                matrix.transformPosition(vertices[offset], vertices[offset + 1], vertices[offset + 2], position);
                consumer.addVertex(position.x, position.y, position.z)
                        .setColor(colors[i])
                        .setUv(vertices[offset + 3], vertices[offset + 4])
                        .setOverlay(0)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(vertices[offset + 5], vertices[offset + 6], vertices[offset + 7]);
            }
        }
    }

    private static final class MeshBuilder implements VertexConsumer {
        private final FloatArrayList vertices = new FloatArrayList();
        private final IntArrayList colors = new IntArrayList();

        private CachedMesh build() {
            return new CachedMesh(vertices.toFloatArray(), colors.toIntArray());
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(x);
            vertices.add(y);
            vertices.add(z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            colors.add(FastColor.ARGB32.color(a, r, g, b));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            vertices.add(u);
            vertices.add(v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            vertices.add(x);
            vertices.add(y);
            vertices.add(z);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }
    }

    // =========================================================================
    // 1. 一体化连续燃烧巨刃主干
    // =========================================================================
    private static void renderMainTrunk(VertexConsumer vc, Matrix4f m, boolean outline) {
        final float yMin = -6.6F;
        final float yMax = 32.4F;
        final int rings = outline ? 44 : 64;
        final int sides = 18;
        final float endY = outline ? 23.8F : yMax;

        float[][][] pts = new float[rings + 1][sides][3];
        float[][][] nrm = new float[rings + 1][sides][3];
        float[] ys = new float[rings + 1];

        for (int r = 0; r <= rings; r++) {
            float frac = r / (float) rings;
            float y = Mth.lerp(frac, yMin, endY);
            ys[r] = y;
            float[] prof = trunkProfile(y);
            float rx = prof[0], rz = prof[1], cx = prof[2], cz = prof[3];

            float outlineGrow = outline ? 0.155F * (1.0F - smoothstep(16.5F, 23.8F, y)) : 0.0F;
            float twist = 0.20F * (y - yMin) / (yMax - yMin);

            for (int j = 0; j < sides; j++) {
                float theta = (float) (2.0 * Math.PI * j / sides);
                float sn = Mth.sin(theta);
                float cs = Mth.cos(theta);

                float bladeFactor = smoothstep(4.5F, 9.5F, y);
                float superExp = Mth.lerp(bladeFactor, 1.0F, 0.85F);
                float sx = (float) (Math.signum(sn) * Math.pow(Math.abs(sn), superExp));
                float sz = (float) (Math.signum(cs) * Math.pow(Math.abs(cs), 1.06F));

                float barkGroove = 1.0F
                        + 0.060F * Mth.sin(theta * 5.0F + y * 0.28F + twist)
                        + 0.035F * Mth.sin(theta * 3.0F - y * 0.19F + 1.2F);

                float px = cx + rx * sx * barkGroove;
                float pz = cz + rz * sz * barkGroove;

                float nx = sx / Math.max(rx, 0.2F);
                float nz = sz / Math.max(rz, 0.2F);
                float nl = Mth.sqrt(nx * nx + nz * nz);
                if (nl < 1e-4F) { nx = 0.0F; nz = 1.0F; nl = 1.0F; }
                nx /= nl;
                nz /= nl;

                pts[r][j][0] = px + nx * outlineGrow;
                pts[r][j][1] = y;
                pts[r][j][2] = pz + nz * outlineGrow;
                nrm[r][j][0] = nx;
                nrm[r][j][1] = 0.0F;
                nrm[r][j][2] = nz;
            }
        }

        for (int r = 0; r < rings; r++) {
            float v0 = Mth.clamp(1.0F - (Math.max(-4.2F, ys[r]) + 4.2F) / (30.2F + 4.2F), 0.005F, 0.995F);
            float v1 = Mth.clamp(1.0F - (Math.max(-4.2F, ys[r + 1]) + 4.2F) / (30.2F + 4.2F), 0.005F, 0.995F);
            float selfLit0 = smoothstep(4.5F, 19.5F, ys[r]);
            float selfLit1 = smoothstep(4.5F, 19.5F, ys[r + 1]);

            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                float u0 = j / (float) sides;
                float u1 = (j + 1) / (float) sides;

                if (outline) {
                    emitV(vc, m, pts[r][j], 0.5F, 0.5F, nrm[r][j], 8, 3, 6, 255);
                    emitV(vc, m, pts[r + 1][j], 0.5F, 0.5F, nrm[r + 1][j], 8, 3, 6, 255);
                    emitV(vc, m, pts[r + 1][j2], 0.5F, 0.5F, nrm[r + 1][j2], 8, 3, 6, 255);
                    emitV(vc, m, pts[r][j2], 0.5F, 0.5F, nrm[r][j2], 8, 3, 6, 255);
                } else {
                    float s00 = Mth.lerp(selfLit0, BladeShade.lit(nrm[r][j][0], 0.1F, nrm[r][j][2], 0.74F, 1.08F), 1.0F);
                    float s01 = Mth.lerp(selfLit0, BladeShade.lit(nrm[r][j2][0], 0.1F, nrm[r][j2][2], 0.74F, 1.08F), 1.0F);
                    float s11 = Mth.lerp(selfLit1, BladeShade.lit(nrm[r + 1][j2][0], 0.1F, nrm[r + 1][j2][2], 0.74F, 1.08F), 1.0F);
                    float s10 = Mth.lerp(selfLit1, BladeShade.lit(nrm[r + 1][j][0], 0.1F, nrm[r + 1][j][2], 0.74F, 1.08F), 1.0F);

                    emitV(vc, m, pts[r][j], u0, v0, nrm[r][j], toByte(s00), toByte(s00), toByte(s00), 255);
                    emitV(vc, m, pts[r][j2], u1, v0, nrm[r][j2], toByte(s01), toByte(s01), toByte(s01), 255);
                    emitV(vc, m, pts[r + 1][j2], u1, v1, nrm[r + 1][j2], toByte(s11), toByte(s11), toByte(s11), 255);
                    emitV(vc, m, pts[r + 1][j], u0, v1, nrm[r + 1][j], toByte(s10), toByte(s10), toByte(s10), 255);
                }
            }
        }

        if (!outline) {
            float[] botC = {0.0F, yMin, 0.0F};
            float[] dn = {0, -1, 0};
            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                emitV(vc, m, botC, 0.5F, 0.99F, dn, 180, 180, 180, 255);
                emitV(vc, m, pts[0][j2], 0.5F, 0.99F, dn, 180, 180, 180, 255);
                emitV(vc, m, pts[0][j], 0.5F, 0.99F, dn, 180, 180, 180, 255);
                emitV(vc, m, pts[0][j], 0.5F, 0.99F, dn, 180, 180, 180, 255);
            }
        }
    }

    /** 实时向上奔涌的「涅槃沸焰流光膜」：紧贴主干外扩 1.055×，UV 沿 +Y 持续滚动！ */
    private static void renderMoltenFlowMantle(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        final float y0 = 3.8F, y1 = 31.4F;
        final int rings = 22;
        final int sides = 14;
        float scroll = ticks * (0.036F + 0.048F * charge);

        float[][][] pts = new float[rings + 1][sides][3];
        float[] ys = new float[rings + 1];
        for (int r = 0; r <= rings; r++) {
            float t = r / (float) rings;
            float y = Mth.lerp(t, y0, y1);
            ys[r] = y;
            float[] prof = trunkProfile(y);
            // 表面微弱热浪膨胀脉动
            float inflate = 1.06F + 0.045F * Mth.sin(t * 7.5F - ticks * 0.24F) + 0.05F * charge;
            for (int j = 0; j < sides; j++) {
                float th = (float) (2.0 * Math.PI * j / sides);
                pts[r][j][0] = prof[2] + prof[0] * inflate * Mth.sin(th);
                pts[r][j][1] = y;
                pts[r][j][2] = prof[3] + prof[1] * inflate * Mth.cos(th);
            }
        }

        for (int r = 0; r < rings; r++) {
            float t0 = r / (float) rings;
            float t1 = (r + 1) / (float) rings;
            // 无缝向上滚动 UV
            float v0 = (1.0F - t0 * 1.65F + scroll);
            float v1 = (1.0F - t1 * 1.65F + scroll);

            int[] col0 = flowColorAt(t0);
            int[] col1 = flowColorAt(t1);
            float env0 = Mth.sin(t0 * (float) Math.PI);
            float env1 = Mth.sin(t1 * (float) Math.PI);
            int a0 = Math.min(255, Math.round((156.0F + 68.0F * charge) * (0.28F + 0.72F * env0)));
            int a1 = Math.min(255, Math.round((156.0F + 68.0F * charge) * (0.28F + 0.72F * env1)));

            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                float u0 = j / (float) sides;
                float u1 = (j + 1) / (float) sides;
                vc.addVertex(m, pts[r][j][0], pts[r][j][1], pts[r][j][2]).setColor(col0[0], col0[1], col0[2], a0).setUv(u0, v0).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
                vc.addVertex(m, pts[r][j2][0], pts[r][j2][1], pts[r][j2][2]).setColor(col0[0], col0[1], col0[2], a0).setUv(u1, v0).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
                vc.addVertex(m, pts[r + 1][j2][0], pts[r + 1][j2][1], pts[r + 1][j2][2]).setColor(col1[0], col1[1], col1[2], a1).setUv(u1, v1).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
                vc.addVertex(m, pts[r + 1][j][0], pts[r + 1][j][1], pts[r + 1][j][2]).setColor(col1[0], col1[1], col1[2], a1).setUv(u0, v1).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
            }
        }
    }

    private static int[] flowColorAt(float t) {
        if (t < 0.42F) {
            float f = t / 0.42F;
            return new int[]{255, (int) Mth.lerp(f, 12, 54), (int) Mth.lerp(f, 88, 18)};
        } else if (t < 0.78F) {
            float f = (t - 0.42F) / 0.36F;
            return new int[]{255, (int) Mth.lerp(f, 54, 198), (int) Mth.lerp(f, 18, 36)};
        } else {
            float f = (t - 0.78F) / 0.22F;
            return new int[]{255, (int) Mth.lerp(f, 198, 250), (int) Mth.lerp(f, 36, 205)};
        }
    }

    private static float[] trunkProfile(float y) {
        float rx, rz;
        if (y < 2.6F) {
            float t = Mth.clamp((y + 6.6F) / 9.2F, 0.0F, 1.0F);
            rx = Mth.lerp(t, 0.72F, 0.92F) + 0.05F * Mth.sin(y * 1.6F);
            rz = Mth.lerp(t, 0.68F, 0.88F);
        } else if (y < 7.0F) {
            float t = smoothstep(2.6F, 7.0F, y);
            rx = Mth.lerp(t, 0.92F, 1.94F);
            rz = Mth.lerp(t, 0.88F, 1.15F);
        } else if (y < 27.6F) {
            float t = (y - 7.0F) / 20.6F;
            rx = Mth.lerp(t, 1.94F, 1.58F) + 0.11F * Mth.sin(t * (float) Math.PI * 2.4F);
            rz = Mth.lerp(t, 1.15F, 0.80F);
        } else {
            float t = smoothstep(27.6F, 32.4F, y);
            rx = Mth.lerp(t, 1.58F, 0.18F);
            rz = Mth.lerp(t, 0.80F, 0.16F);
        }
        float cx = 0.10F * Mth.sin(y * 0.21F + 0.35F) * smoothstep(2.0F, 8.0F, y);
        float cz = 0.05F * Mth.cos(y * 0.18F) * smoothstep(2.0F, 8.0F, y);
        return new float[]{rx, rz, cx, cz};
    }

    // =========================================================================
    // 2. 刃身两侧活体摇曳的燃烧剥裂侧枝（既像木枝，又像舔舐向上的火舌！）
    // =========================================================================
    private static void renderTrunkSideBranches(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float[][] specs = {
                {-1.0F,  8.6F,  0.22F, 2.85F, 6.0F,  0.55F, 0.64F, -0.35F},
                { 1.0F, 10.8F, -0.25F, 3.25F, 7.0F, -0.60F, 0.68F,  0.25F},
                {-1.0F, 14.4F, -0.18F, 3.00F, 6.6F, -0.50F, 0.60F,  0.30F},
                { 1.0F, 17.8F,  0.22F, 2.65F, 6.0F,  0.48F, 0.54F, -0.20F},
                {-1.0F, 19.6F,  0.24F, 3.35F, 7.4F,  0.52F, 0.58F, -0.40F},
                { 1.0F, 22.8F, -0.20F, 3.20F, 6.8F, -0.45F, 0.56F,  0.35F},
                {-1.0F, 24.8F, -0.15F, 3.50F, 7.1F, -0.35F, 0.54F,  0.20F},
                { 1.0F, 26.2F,  0.15F, 3.30F, 6.4F,  0.35F, 0.52F, -0.25F},
                { 0.35F, 12.6F,  0.92F, 0.85F, 5.2F,  1.95F, 0.44F,  0.15F},
                {-0.35F, 16.5F, -0.88F,-0.80F, 5.4F, -1.90F, 0.42F, -0.15F},
                { 0.25F, 22.0F,  0.75F, 0.65F, 4.8F,  1.70F, 0.38F,  0.10F},
        };
        float dyn = 1.0F + 0.75F * charge;
        for (int i = 0; i < specs.length; i++) {
            float[] s = specs[i];
            float side = s[0], y0 = s[1], z0 = s[2], ox = s[3], ry = s[4], zd = s[5], r0 = s[6], curl = s[7];
            float[] prof = trunkProfile(y0);
            float bx = prof[2] + (Math.abs(side) > 0.5F ? Math.signum(side) * (prof[0] * 0.65F) : side);
            float sx = Math.abs(side) > 0.5F ? Math.signum(side) * ox : ox;

            float[][] pts = {
                    {bx * 0.72F, y0 - 0.6F, z0 * 0.6F},
                    {bx + sx * 0.48F, y0 + ry * 0.25F, z0 + zd * 0.42F},
                    {bx + sx * 0.92F, y0 + ry * 0.62F, z0 + zd * 0.82F},
                    {bx + sx * (0.98F + curl * 0.25F), y0 + ry * 1.02F, z0 + zd * 1.05F},
            };
            // 施加活体火焰波浪摆动 + 向上火舌吞吐！
            swayBranch(pts, ticks, 0.40F * dyn, 0.22F * dyn, 0.28F, i * 1.43F, 0.62F * dyn);
            float[] rad = {r0, r0 * 0.66F, r0 * 0.32F, 0.035F};
            emitHeightMappedTube(vc, m, pts, rad, 7, 4, -4.2F, 30.2F, 255, 255, 255);

            float[] mid = pts[1];
            float[][] twig = {
                    mid,
                    {mid[0] + sx * 0.52F, mid[1] + ry * 0.34F, mid[2] + zd * 0.38F},
                    {mid[0] + sx * 0.72F, mid[1] + ry * 0.70F, mid[2] + zd * 0.55F},
            };
            swayBranch(twig, ticks, 0.48F * dyn, 0.28F * dyn, 0.34F, i * 2.17F + 0.9F, 0.52F * dyn);
            emitHeightMappedTube(vc, m, twig, new float[]{r0 * 0.45F, r0 * 0.22F, 0.025F}, 5, 3, -4.2F, 30.2F, 255, 255, 255);
        }
    }

    // =========================================================================
    // 3. 垂落枯根须
    // =========================================================================
    private static void renderHangingRoots(VertexConsumer vc, Matrix4f m) {
        float[][] roots = {
                {-0.45F,  0.22F, -1.85F,  0.65F, 4.6F},
                { 0.48F, -0.18F,  1.90F, -0.55F, 5.0F},
                {-0.18F, -0.42F, -0.95F, -1.55F, 5.4F},
                { 0.22F,  0.40F,  1.00F,  1.45F, 4.3F},
                { 0.02F,  0.05F, -0.35F,  0.25F, 5.7F},
                {-0.52F, -0.12F, -2.35F, -0.30F, 3.8F},
                { 0.50F,  0.15F,  2.25F,  0.45F, 4.0F},
        };
        for (float[] r : roots) {
            float y0 = -6.05F;
            float[][] pts = {
                    {r[0], y0, r[1]},
                    {r[0] + r[2] * 0.42F, y0 - r[4] * 0.36F, r[1] + r[3] * 0.42F},
                    {r[0] + r[2] * 0.82F, y0 - r[4] * 0.74F, r[1] + r[3] * 0.78F},
                    {r[0] + r[2] * 0.65F, y0 - r[4], r[1] + r[3] * 0.62F},
            };
            emitSolidTube(vc, m, pts, new float[]{0.28F, 0.17F, 0.10F, 0.04F}, 6, 4, 210, 195, 200, 0.65F);
        }
    }

    // =========================================================================
    // 4. 护手「水墨狂草」焦黑枯枝
    // =========================================================================
    private static void renderGuardBranches(VertexConsumer vc, Matrix4f m) {
        float[][] mainGuard = {
                {  0.0F, 4.4F, 7.8F, 5.6F, 0.54F, 1.2F},
                {180.0F, 4.7F, 8.2F, 6.0F, 0.56F, 1.3F},
                { 16.0F, 5.3F, 6.6F, 7.0F, 0.46F, 1.1F},
                {164.0F, 5.1F, 7.0F, 6.6F, 0.46F, 1.1F},
                {-22.0F, 4.1F, 6.4F, 3.8F, 0.42F, 0.8F},
                {202.0F, 4.0F, 6.7F, 4.1F, 0.44F, 0.8F},
                {-10.0F, 3.3F, 5.2F, -1.9F, 0.38F, -0.5F},
                {190.0F, 3.4F, 5.6F, -2.1F, 0.38F, -0.5F},
                { 78.0F, 4.6F, 4.5F, 5.2F, 0.38F, 0.9F},
                {108.0F, 4.4F, 4.2F, 4.4F, 0.36F, 0.8F},
                {255.0F, 4.7F, 4.6F, 5.4F, 0.38F, 0.9F},
                {288.0F, 4.3F, 4.1F, 4.2F, 0.36F, 0.8F},
        };
        for (int i = 0; i < mainGuard.length; i++) {
            float[] g = mainGuard[i];
            float ang = (float) Math.toRadians(g[0]);
            float dx = Mth.cos(ang), dz = Mth.sin(ang);
            float px = -dz, pz = dx;
            float y0 = g[1], len = g[2], rise = g[3], r0 = g[4], curl = g[5];
            float jitter = Mth.sin(i * 2.31F) * 0.65F;

            float[][] pts = {
                    {dx * 0.75F, y0, dz * 0.75F},
                    {dx * (0.9F + len * 0.38F) + px * jitter * 0.45F, y0 + rise * 0.22F, dz * (0.9F + len * 0.38F) + pz * jitter * 0.45F},
                    {dx * (0.9F + len * 0.74F) - px * jitter * 0.35F, y0 + rise * 0.62F, dz * (0.9F + len * 0.74F) - pz * jitter * 0.35F},
                    {dx * (0.9F + len * 0.98F) + px * jitter * 0.55F, y0 + rise * 1.06F + curl * 0.75F, dz * (0.9F + len * 0.98F) + pz * jitter * 0.55F},
            };
            float[] rad = {r0, r0 * 0.64F, r0 * 0.28F, 0.028F};
            emitSolidTube(vc, m, pts, rad, 7, 4, 210, 195, 200, 0.65F);

            for (int f = 0; f < 2; f++) {
                float[] anchor = pts[f == 0 ? 1 : 2];
                float sideSign = ((i + f) % 2 == 0) ? 1.0F : -1.0F;
                float flen = len * (f == 0 ? 0.45F : 0.32F);
                float frise = rise * (f == 0 ? 0.50F : 0.38F) + 0.9F;
                float fdx = dx * 0.68F + px * sideSign * 0.68F;
                float fdz = dz * 0.68F + pz * sideSign * 0.68F;
                float[][] sub = {
                        anchor,
                        {anchor[0] + fdx * flen * 0.55F, anchor[1] + frise * 0.42F, anchor[2] + fdz * flen * 0.55F},
                        {anchor[0] + fdx * flen, anchor[1] + frise, anchor[2] + fdz * flen},
                };
                float fr = r0 * (f == 0 ? 0.46F : 0.28F);
                emitSolidTube(vc, m, sub, new float[]{fr, fr * 0.46F, 0.022F}, 5, 3, 205, 190, 195, 0.65F);

                if (f == 0 && i < 8) {
                    float[] a2 = sub[1];
                    float[][] sub2 = {
                            a2,
                            {a2[0] + (fdx * 0.38F - px * sideSign * 0.52F) * flen * 0.55F, a2[1] + frise * 0.58F, a2[2] + (fdz * 0.38F - pz * sideSign * 0.52F) * flen * 0.55F},
                    };
                    emitSolidTube(vc, m, sub2, new float[]{fr * 0.44F, 0.018F}, 4, 2, 200, 185, 190, 0.65F);
                }
            }
        }
    }

    private static void renderClimbingCharBranches(VertexConsumer vc, Matrix4f m) {
        float[][] climbs = {
                { 0.35F,  1.25F, 4.0F, 15.8F, 0.28F},
                {-0.45F, -1.35F, 4.2F, 16.5F, 0.28F},
                { 2.70F,  1.90F, 4.4F, 15.2F, 0.25F},
                {-2.60F, -1.80F, 4.1F, 14.5F, 0.25F},
        };
        for (int c = 0; c < climbs.length; c++) {
            float[] cl = climbs[c];
            int n = 6;
            float[][] pts = new float[n][3];
            float[] rad = new float[n];
            for (int k = 0; k < n; k++) {
                float t = k / (float) (n - 1);
                float y = Mth.lerp(t, cl[2], cl[3]);
                float th = Mth.lerp(t, cl[0], cl[1]) + 0.18F * Mth.sin(t * 7.0F + c * 1.9F);
                float[] prof = trunkProfile(y);
                float rOff = 1.03F;
                pts[k][0] = prof[2] + prof[0] * rOff * Mth.sin(th);
                pts[k][1] = y;
                pts[k][2] = prof[3] + prof[1] * rOff * Mth.cos(th);
                rad[k] = cl[4] * (1.0F - 0.88F * t) + 0.025F;
            }
            emitSolidTube(vc, m, pts, rad, 5, 3, 210, 195, 200, 0.65F);
        }
    }

    // =========================================================================
    // 5. 核心灵魂：活体燃动 3D「纯白炽热捧日枯枝笼」（像火焰、像枝桠！）
    // =========================================================================
    private static void renderWhiteBranchCage(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float dyn = 1.0F + 0.85F * charge;

        for (int side = -1; side <= 1; side += 2) {
            float s = (float) side;
            float asymY = side < 0 ? 0.65F : -0.45F;
            float asymX = side < 0 ? -0.18F : 0.28F;
            float sidePhase = side < 0 ? 0.0F : 2.35F;

            // (1) 主捧日巨臂（根部沉稳锁死，上部如白焰枝桠般灵动摇曳吞吐！）
            float[][] arm = {
                    {s * 0.42F, 26.6F, 0.00F},
                    {s * 1.38F, 29.2F, 0.02F},
                    {s * (3.65F + asymX), 32.4F + asymY * 0.4F, s * 0.18F},
                    {s * (5.25F + asymX), 36.4F + asymY * 0.5F, s * 0.26F},
                    {s * (5.05F + asymX), 41.2F + asymY * 0.5F, -s * 0.14F},
                    {s * (3.25F + asymX * 0.5F), 45.6F + asymY, -s * 0.16F},
                    {s * 2.10F, 50.0F + asymY * 1.1F, 0.06F},
                    {s * (side < 0 ? 1.55F : 1.95F), side < 0 ? 54.6F : 53.8F, 0.0F},
            };
            swayBranch(arm, ticks, 0.44F * dyn, 0.24F * dyn, 0.26F, sidePhase, 1.15F * dyn);
            float[] armRad = {1.16F, 1.02F, 0.86F, 0.72F, 0.62F, 0.48F, 0.28F, 0.04F};
            emitSolidTube(vc, m, arm, armRad, 9, 4, 255, 255, 255, 1.0F);

            // (2) 冠顶冲天白锋（高频火焰吞吐伸展，像真正向上窜烧的纯白火柱枝！）
            float[][] spire1 = {
                    arm[5],
                    {arm[5][0] - s * 0.10F, arm[5][1] + 2.6F, 0.10F},
                    {s * 3.30F, 51.8F, 0.14F},
                    {s * 2.95F, side < 0 ? 54.2F : 55.6F, 0.08F},
            };
            swayBranch(spire1, ticks, 0.64F * dyn, 0.32F * dyn, 0.34F, sidePhase + 1.1F, 1.55F * dyn);
            emitSolidTube(vc, m, spire1, new float[]{0.44F, 0.34F, 0.20F, 0.032F}, 7, 3, 255, 255, 255, 1.0F);

            float[][] innerNeedle = {
                    {arm[5][0] - s * 0.85F, arm[5][1] + 1.4F, 0.0F},
                    {s * 1.25F, 50.4F, 0.05F},
                    {s * 0.95F, side < 0 ? 54.0F : 53.0F, 0.0F},
            };
            swayBranch(innerNeedle, ticks, 0.58F * dyn, 0.28F * dyn, 0.38F, sidePhase + 2.7F, 1.65F * dyn);
            emitSolidTube(vc, m, innerNeedle, new float[]{0.32F, 0.20F, 0.028F}, 6, 3, 255, 255, 255, 1.0F);

            // (3) 外侧狂野折转枯枝分杈（每根带独立风火波动，枝梢像跳跃的白色火焰！）
            float[][][] outerTwigs = {
                    {
                            arm[2],
                            {s * 5.85F, 33.6F + asymY * 0.5F, s * 0.45F},
                            {s * 7.25F, 36.8F + asymY * 0.5F, s * 0.68F},
                            {s * 7.85F, 39.4F + asymY, s * 0.74F},
                    },
                    {
                            arm[3],
                            {s * 6.80F, 40.4F - asymY * 0.4F, -s * 0.36F},
                            {s * 7.45F, 43.8F - asymY * 0.3F, -s * 0.56F},
                            {s * 7.10F, 47.0F, -s * 0.60F},
                    },
                    {
                            arm[4],
                            {s * 5.90F, 45.4F + asymY * 0.4F, s * 0.40F},
                            {s * 6.05F, 48.8F + asymY * 0.5F, s * 0.54F},
                            {s * 5.45F, 51.8F + asymY * 0.5F, s * 0.48F},
                    },
                    {
                            arm[5],
                            {s * 4.25F, 49.6F, -s * 0.26F},
                            {s * 4.55F, 52.6F, -s * 0.30F},
                    },
            };
            float[][] outerRads = {
                    {0.52F, 0.32F, 0.16F, 0.028F},
                    {0.46F, 0.28F, 0.14F, 0.026F},
                    {0.38F, 0.24F, 0.11F, 0.024F},
                    {0.28F, 0.14F, 0.022F},
            };
            for (int k = 0; k < outerTwigs.length; k++) {
                swayBranch(outerTwigs[k], ticks, 0.74F * dyn, 0.38F * dyn, 0.32F + k * 0.04F, sidePhase + k * 1.65F, 0.92F * dyn);
                emitSolidTube(vc, m, outerTwigs[k], outerRads[k], 6, 3, 255, 255, 255, 1.0F);

                float[] base = outerTwigs[k][1];
                float[][] micro = {
                        base,
                        {base[0] + s * 1.25F, base[1] + 1.55F, base[2] + (k % 2 == 0 ? 0.55F : -0.55F)},
                        {base[0] + s * 1.55F, base[1] + 3.25F, base[2] + (k % 2 == 0 ? 0.78F : -0.78F)},
                };
                swayBranch(micro, ticks, 0.66F * dyn, 0.34F * dyn, 0.40F, sidePhase + k * 2.9F + 1.2F, 0.72F * dyn);
                emitSolidTube(vc, m, micro, new float[]{outerRads[k][1] * 0.68F, 0.09F, 0.020F}, 5, 2, 255, 255, 255, 1.0F);
            }

            // (4) 日腔底部内侧托日棘芽（轻微跳动）
            float[][] innerThorn1 = {
                    {s * 2.45F, 31.0F, 0.05F},
                    {s * 1.70F, 33.0F, 0.12F},
                    {s * 1.42F, 34.8F, 0.08F},
            };
            swayBranch(innerThorn1, ticks, 0.22F * dyn, 0.12F * dyn, 0.34F, sidePhase + 0.5F, 0.28F);
            emitSolidTube(vc, m, innerThorn1, new float[]{0.32F, 0.16F, 0.024F}, 5, 2, 255, 255, 255, 1.0F);

            float[][] innerThorn2 = {
                    {s * 4.55F, 34.8F, 0.0F},
                    {s * 3.45F, 36.0F, 0.08F},
                    {s * 3.15F, 37.3F, 0.05F},
            };
            swayBranch(innerThorn2, ticks, 0.22F * dyn, 0.12F * dyn, 0.36F, sidePhase + 1.8F, 0.24F);
            emitSolidTube(vc, m, innerThorn2, new float[]{0.26F, 0.12F, 0.022F}, 5, 2, 255, 255, 255, 1.0F);
        }

        // 中轴托日白针（轻微呼吸跳动）
        float[][] bottomPin = {
                {0.0F, 29.8F, 0.0F},
                {0.08F, 32.6F, 0.05F},
                {0.0F, 35.1F, 0.0F},
        };
        swayBranch(bottomPin, ticks, 0.18F * dyn, 0.12F * dyn, 0.30F, 4.1F, 0.35F);
        emitSolidTube(vc, m, bottomPin, new float[]{0.36F, 0.16F, 0.024F}, 6, 3, 255, 255, 255, 1.0F);

        // (5) 3D 立体前后四象限环抱次级弧枝（全部带独立火焰波浪摇曳！）
        float[][] quadDirs = {
                { 0.74F,  0.67F},
                {-0.74F,  0.67F},
                { 0.74F, -0.67F},
                {-0.74F, -0.67F},
        };
        for (int q = 0; q < quadDirs.length; q++) {
            float dx = quadDirs[q][0], dz = quadDirs[q][1];
            float[][] rib = {
                    {dx * 0.75F, 27.4F, dz * 0.45F},
                    {dx * 3.15F, 32.2F, dz * 2.25F},
                    {dx * 4.35F, 37.2F, dz * 3.25F},
                    {dx * 3.90F, 42.0F, dz * 2.75F},
                    {dx * 2.45F, 46.6F, dz * 1.55F},
                    {dx * 1.55F, 51.2F + (q % 2) * 1.6F, dz * 0.90F},
            };
            swayBranch(rib, ticks, 0.36F * dyn, 0.34F * dyn, 0.27F, q * 1.73F, 0.75F * dyn);
            emitSolidTube(vc, m, rib, new float[]{0.64F, 0.50F, 0.40F, 0.34F, 0.22F, 0.032F}, 7, 3, 255, 254, 248, 1.0F);

            float[] a = rib[2];
            float[][] sideTwig = {
                    a,
                    {a[0] + dx * 1.65F, a[1] + 2.9F, a[2] + dz * 1.85F},
                    {a[0] + dx * 1.95F, a[1] + 6.0F, a[2] + dz * 2.25F},
            };
            swayBranch(sideTwig, ticks, 0.42F * dyn, 0.42F * dyn, 0.33F, q * 2.41F + 0.8F, 0.55F * dyn);
            emitSolidTube(vc, m, sideTwig, new float[]{0.28F, 0.14F, 0.024F}, 5, 2, 255, 254, 248, 1.0F);
        }
    }

    // =========================================================================
    // 6A. 「浓色魂」半透明浓郁气焰底晕（Translucent —— 无论晴空白昼还是黑夜都极浓厚涂！）
    // =========================================================================
    private static void renderRichColorBackAuras(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float pulse = 1.0F + 0.055F * Mth.sin(ticks * 0.14F) + 0.14F * charge;
        float[][] cam = cameraBasisInModelSpace(m);
        float[] right = cam[0];
        float[] up = {0.0F, 1.0F, 0.0F};

        // 1) 包裹整个纯白枯枝笼外缘的「广域滚烫焦橙金火晕」（彻底复刻原图白枝外厚重暖橙烈焰光晕！）
        emitOrientedGlow(vc, m, SUN_CX, SUN_CY + 0.4F, SUN_CZ, right, up,
                22.8F * pulse, 29.5F * pulse, 255, 96, 8, (int) (158 + 38 * charge));
        emitOrientedGlow(vc, m, -5.8F, 39.2F, 0.0F, right, up,
                14.8F * pulse, 22.5F * pulse, 255, 126, 12, (int) (142 + 40 * charge));
        emitOrientedGlow(vc, m,  5.8F, 39.2F, 0.0F, right, up,
                14.8F * pulse, 22.5F * pulse, 255, 126, 12, (int) (142 + 40 * charge));
        emitOrientedGlow(vc, m,  0.0F, 30.8F, 0.0F, right, up,
                16.2F * pulse, 14.2F * pulse, 255, 146, 12, (int) (146 + 38 * charge));

        // 2) 冠顶浓郁「帝王金耀天光」（收紧光斑半径，保留浓金辉芒、杜绝虚浮光污染感！）
        emitOrientedGlow(vc, m, 0.0F, 48.8F, 0.0F, right, up,
                14.5F * pulse, 16.5F * pulse, 255, 166, 14, (int) (145 + 42 * charge));
        emitOrientedGlow(vc, m, 0.0F, 52.0F, 0.0F, right, up,
                9.2F * pulse, 11.4F * pulse, 255, 206, 36, (int) (118 + 38 * charge));

        // 3) 日腔极浓深血朱红心（叠加在宽橙晕之内，白枝×血红腔×帝王金【日】形成爆炸对比！）
        emitOrientedGlow(vc, m, SUN_CX, SUN_CY + 0.5F, SUN_CZ, right, up,
                12.8F * pulse, 20.0F * pulse, 220, 8, 12, (int) (238 + 16 * charge));
        emitOrientedGlow(vc, m, SUN_CX, SUN_CY, SUN_CZ, right, up,
                10.0F * pulse, 13.2F * pulse, 255, 48, 10, (int) (215 + 32 * charge));

        // 4) 刃身中下段极浓妖艳「霓虹洋红/绯红」广域厚涂气焰（复刻原图刃身两侧厚重桃红绯红辉光！）
        emitOrientedGlow(vc, m, 0.0F, 15.8F, 0.0F, right, up,
                15.0F * pulse, 24.0F, 246, 6, 68, (int) (172 + 42 * charge));
        emitOrientedGlow(vc, m, 0.0F, 24.4F, 0.0F, right, up,
                13.8F * pulse, 16.5F, 255, 56, 10, (int) (158 + 38 * charge));

        // 5) 护手焦黑枯枝背后的浓郁妖异血红/品红背光雾（复刻图2/图3手部诡谲血雾！）
        emitOrientedGlow(vc, m, 0.0F, 5.4F, 0.0F, right, up,
                19.6F * pulse, 14.6F * pulse, 222, 6, 76, (int) (165 + 42 * charge));
    }

    // =========================================================================
    // 6B. 克制的加性热芒高光（黑夜锦上添花，白昼绝不漂白浓金！）
    // =========================================================================
    private static void renderAtmosphericGlows(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float pulse = 1.0F + 0.06F * Mth.sin(ticks * 0.16F) + 0.20F * charge;
        float[][] cam = cameraBasisInModelSpace(m);
        float[] right = cam[0];
        float[] upAxis = {0.0F, 1.0F, 0.0F};

        // 日腔炽橙热核微芒
        emitOrientedGlow(vc, m, SUN_CX, SUN_CY, SUN_CZ, right, cam[1], 11.5F * pulse, 13.5F * pulse,
                255, 86, 12, (int) (88 + 48 * charge));

        // 冠顶微弱暖金高光（克制 alpha，避免与白天蓝天叠加漂白！）
        emitOrientedGlow(vc, m, 0.0F, 50.4F, 0.0F, right, cam[1], 12.2F * pulse, 14.8F * pulse,
                255, 174, 18, (int) (68 + 42 * charge));

        // 刃身与护手霓虹绯红加性微光
        emitOrientedGlow(vc, m, 0.0F, 16.5F, 0.0F, right, upAxis, 9.8F * pulse, 19.5F, 255, 14, 72, (int) (64 + 34 * charge));
        emitOrientedGlow(vc, m, 0.0F, 5.2F, 0.0F, right, upAxis, 15.2F, 10.8F, 236, 12, 86, (int) (72 + 36 * charge));
    }

    // =========================================================================
    // 7. 悬空缓慢自转的 360° 万业标识【日】（深血浓金飞白螺旋 + 反向日冕微环！）
    // =========================================================================
    private static void renderFloatingSun(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float pulse = 1.0F + 0.04F * Mth.sin(ticks * 0.17F) + 0.14F * charge;
        float radius = 4.90F * pulse;
        float spinRad = (float) Math.toRadians(ticks * (1.35F + 5.2F * charge));

        float[][] cam = cameraBasisInModelSpace(m);
        float[] cr = cam[0];
        float[] cu = cam[1];
        float[] normal = normalize3(cross(cr, cu));
        float dx = normal[0] * SUN_LAYER_DEPTH;
        float dy = normal[1] * SUN_LAYER_DEPTH;
        float dz = normal[2] * SUN_LAYER_DEPTH;

        // Keep the crown glow at the center plane with the corona behind it and the core in front.
        // 外层淡淡反向缓慢旋转的日冕残影（增加神圣流动感，不糊主螺旋！）
        emitRotatedSunQuad(vc, new Matrix4f(m).translate(-dx, -dy, -dz), cr, cu,
                radius * 1.12F, -spinRad * 0.45F, 255, 130, 32, 95);
        // 核心清晰锐利的万业飞白金色螺旋【日】
        emitRotatedSunQuad(vc, new Matrix4f(m).translate(dx, dy, dz), cr, cu, radius, spinRad, 255, 255, 255, 255);
    }

    private static void emitRotatedSunQuad(VertexConsumer vc, Matrix4f m, float[] cr, float[] cu,
                                           float radius, float spinRad, int r, int g, int b, int a) {
        float cs = Mth.cos(spinRad), sn = Mth.sin(spinRad);
        float rx = cr[0] * cs + cu[0] * sn;
        float ry = cr[1] * cs + cu[1] * sn;
        float rz = cr[2] * cs + cu[2] * sn;

        float ux = -cr[0] * sn + cu[0] * cs;
        float uy = -cr[1] * sn + cu[1] * cs;
        float uz = -cr[2] * sn + cu[2] * cs;

        float x0 = SUN_CX + (-rx - ux) * radius, y0 = SUN_CY + (-ry - uy) * radius, z0 = SUN_CZ + (-rz - uz) * radius;
        float x1 = SUN_CX + ( rx - ux) * radius, y1 = SUN_CY + ( ry - uy) * radius, z1 = SUN_CZ + ( rz - uz) * radius;
        float x2 = SUN_CX + ( rx + ux) * radius, y2 = SUN_CY + ( ry + uy) * radius, z2 = SUN_CZ + ( rz + uz) * radius;
        float x3 = SUN_CX + (-rx + ux) * radius, y3 = SUN_CY + (-ry + uy) * radius, z3 = SUN_CZ + (-rz + uz) * radius;

        emitQuadSimple(vc, m,
                x0, y0, z0, 0.0F, 1.0F,
                x1, y1, z1, 1.0F, 1.0F,
                x2, y2, z2, 1.0F, 0.0F,
                x3, y3, z3, 0.0F, 0.0F,
                r, g, b, a);
    }

    // =========================================================================
    // 8A. 8 股浓色厚涂半透明跃动火舌（白昼蓝天下亦浓红焦橙翻涌、像火焰又像枝桠！）
    // =========================================================================
    private static void renderTranslucentFlamePetals(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        // {angleDeg, yStart, height, rStart, rEnd, halfW, speed, mode(0=极浓洋红绯红, 1=浓橘焦金)}
        float[][] petals = {
                {  8.0F,  9.5F, 15.5F, 2.25F, 2.65F, 1.18F, 0.32F, 0.0F},
                {172.0F, 10.2F, 15.5F, 2.25F, 2.65F, 1.18F, 0.35F, 0.0F},
                { 88.0F, 12.0F, 14.0F, 1.55F, 1.90F, 0.96F, 0.30F, 0.0F},
                {272.0F, 12.5F, 14.0F, 1.55F, 1.90F, 0.96F, 0.33F, 0.0F},
                { 14.0F, 25.0F, 19.5F, 2.60F, 6.20F, 1.38F, 0.36F, 1.0F},
                {166.0F, 25.5F, 19.5F, 2.60F, 6.20F, 1.38F, 0.38F, 1.0F},
                { 92.0F, 27.0F, 18.0F, 2.00F, 4.10F, 1.12F, 0.34F, 1.0F},
                {268.0F, 27.5F, 18.0F, 2.00F, 4.10F, 1.12F, 0.37F, 1.0F},
        };
        final int segs = 10;
        for (int i = 0; i < petals.length; i++) {
            float[] w = petals[i];
            float a0 = (float) Math.toRadians(w[0]);
            float y0 = w[1], h = w[2] * (1.0F + 0.16F * charge);
            float r0 = w[3], r1 = w[4], hw = w[5];
            float phase = ticks * w[6] * (1.0F + 0.65F * charge) + i * 2.17F;
            int mode = (int) w[7];

            float[][] p = new float[segs + 1][3];
            float[] ww = new float[segs + 1];
            for (int s = 0; s <= segs; s++) {
                float t = s / (float) segs;
                float a = a0 + 0.52F * t + 0.30F * Mth.sin(t * 5.4F - phase);
                float rad = Mth.lerp(t, r0, r1) + 0.65F * Mth.sin(t * 6.2F - phase * 1.2F) * t;
                p[s][0] = Mth.cos(a) * rad;
                p[s][1] = y0 + h * t + 0.60F * Mth.sin(phase * 0.85F + i) * t;
                p[s][2] = Mth.sin(a) * rad * 0.72F;
                ww[s] = hw * (0.48F + 0.68F * Mth.sin(t * (float) Math.PI)) * (1.0F - 0.55F * t);
            }
            for (int plane = 0; plane < 2; plane++) {
                float wx = plane == 0 ? 1.0F : 0.0F;
                float wz = plane == 0 ? 0.0F : 1.0F;
                for (int s = 0; s < segs; s++) {
                    float t0 = s / (float) segs, t1 = (s + 1) / (float) segs;
                    int cr = mode == 0 ? 248 : 255;
                    int cg = mode == 0 ? (int) Mth.lerp(t0, 10, 62) : (int) Mth.lerp(t0, 82, 184);
                    int cb = mode == 0 ? (int) Mth.lerp(t0, 70, 14) : (int) Mth.lerp(t0, 8, 22);
                    int al = (int) ((mode == 0 ? 152 : 146) * (1.0F + 0.35F * charge) * Mth.sin(t0 * (float) Math.PI));
                    emitQuadSimple(vc, m,
                            p[s][0] - wx * ww[s], p[s][1], p[s][2] - wz * ww[s], 0.0F, 1.0F - t0,
                            p[s][0] + wx * ww[s], p[s][1], p[s][2] + wz * ww[s], 1.0F, 1.0F - t0,
                            p[s + 1][0] + wx * ww[s + 1], p[s + 1][1], p[s + 1][2] + wz * ww[s + 1], 1.0F, 1.0F - t1,
                            p[s + 1][0] - wx * ww[s + 1], p[s + 1][1], p[s + 1][2] - wz * ww[s + 1], 0.0F, 1.0F - t1,
                            cr, cg, cb, Math.min(255, Math.max(0, al)));
                }
            }
        }
    }

    // =========================================================================
    // 8B. 16 股沿枝身翻涌升腾的立体动态加性火舌（洋红→炽橙→帝王金→白热！）
    // =========================================================================
    private static void renderDynamicWisps(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        // {angleDeg, yStart, height, rStart, rEnd, halfW, speed, colorMode(0=洋红赤焰, 1=浓橙金焰, 2=白金冲天焰)}
        float[][] wisps = {
                // 下中段：浓洋红/绯红狂飙舔舐刃身火舌
                {  0.0F,  9.0F, 14.5F, 2.15F, 1.95F, 0.85F, 0.34F, 0.0F},
                {180.0F, 10.5F, 14.0F, 2.15F, 1.95F, 0.85F, 0.36F, 0.0F},
                { 90.0F, 12.0F, 13.5F, 1.45F, 1.40F, 0.72F, 0.32F, 0.0F},
                {270.0F, 11.5F, 13.5F, 1.45F, 1.40F, 0.72F, 0.35F, 0.0F},
                // 中上段：滚烫熔岩橙金螺旋爬升火舌
                { 25.0F, 20.0F, 16.5F, 2.05F, 4.95F, 0.92F, 0.38F, 1.0F},
                {155.0F, 20.5F, 16.5F, 2.05F, 4.95F, 0.92F, 0.40F, 1.0F},
                {205.0F, 21.5F, 15.5F, 2.00F, 4.85F, 0.86F, 0.36F, 1.0F},
                {335.0F, 22.0F, 15.5F, 2.00F, 4.85F, 0.86F, 0.39F, 1.0F},
                { 88.0F, 23.0F, 14.5F, 1.40F, 2.85F, 0.76F, 0.35F, 1.0F},
                {272.0F, 23.5F, 14.5F, 1.40F, 2.85F, 0.76F, 0.37F, 1.0F},
                // 冠部：紧贴纯白枯枝笼外缘翻滚升腾的炽金→纯白火舌
                {  6.0F, 32.5F, 21.0F, 5.10F, 2.95F, 0.96F, 0.42F, 2.0F},
                {174.0F, 33.0F, 20.5F, 5.10F, 2.95F, 0.96F, 0.44F, 2.0F},
                { 42.0F, 35.0F, 19.5F, 4.60F, 2.40F, 0.84F, 0.40F, 2.0F},
                {138.0F, 35.5F, 19.0F, 4.60F, 2.40F, 0.84F, 0.43F, 2.0F},
                {222.0F, 35.5F, 19.0F, 4.60F, 2.40F, 0.84F, 0.41F, 2.0F},
                {318.0F, 35.0F, 19.5F, 4.60F, 2.40F, 0.84F, 0.39F, 2.0F},
        };
        final int segs = 10;
        for (int i = 0; i < wisps.length; i++) {
            float[] w = wisps[i];
            float a0 = (float) Math.toRadians(w[0]);
            float y0 = w[1], h = w[2] * (1.0F + 0.16F * charge);
            float r0 = w[3], r1 = w[4], hw = w[5];
            float phase = ticks * w[6] * (1.0F + 0.65F * charge) + i * 1.93F;
            int mode = (int) w[7];

            float[][] p = new float[segs + 1][3];
            float[] ww = new float[segs + 1];
            for (int s = 0; s <= segs; s++) {
                float t = s / (float) segs;
                float a = a0 + 0.62F * t + 0.24F * Mth.sin(t * 5.6F - phase);
                float rad = Mth.lerp(t, r0, r1) + 0.46F * Mth.sin(t * 6.5F - phase * 1.25F) * t;
                p[s][0] = Mth.cos(a) * rad;
                p[s][1] = y0 + h * t + 0.45F * Mth.sin(phase * 0.8F + i) * t;
                p[s][2] = Mth.sin(a) * rad * 0.72F;
                ww[s] = hw * (0.45F + 0.70F * Mth.sin(t * (float) Math.PI)) * (1.0F - 0.58F * t);
            }

            for (int plane = 0; plane < 2; plane++) {
                float wx = plane == 0 ? 1.0F : 0.0F;
                float wz = plane == 0 ? 0.0F : 1.0F;
                for (int s = 0; s < segs; s++) {
                    float t0 = s / (float) segs, t1 = (s + 1) / (float) segs;
                    int cr = 255, cg, cb, baseA;
                    if (mode == 0) {
                        // 浓洋红 → 炽朱红火舌
                        cg = (int) Mth.lerp(t0, 14, 72);
                        cb = (int) Mth.lerp(t0, 74, 18);
                        baseA = 112;
                    } else if (mode == 1) {
                        // 滚烫橙红 → 帝王金火舌
                        cg = (int) Mth.lerp(t0, 78, 218);
                        cb = (int) Mth.lerp(t0, 14, 48);
                        baseA = 118;
                    } else {
                        // 浓金橙 → 炽白金冠焰
                        cg = (int) Mth.lerp(t0, 186, 254);
                        cb = (int) Mth.lerp(t0, 48, 224);
                        baseA = 104;
                    }
                    int al = (int) (baseA * (1.0F + 0.45F * charge) * Mth.sin(t0 * (float) Math.PI));

                    emitQuadSimple(vc, m,
                            p[s][0] - wx * ww[s], p[s][1], p[s][2] - wz * ww[s], 0.0F, 1.0F - t0,
                            p[s][0] + wx * ww[s], p[s][1], p[s][2] + wz * ww[s], 1.0F, 1.0F - t0,
                            p[s + 1][0] + wx * ww[s + 1], p[s + 1][1], p[s + 1][2] + wz * ww[s + 1], 1.0F, 1.0F - t1,
                            p[s + 1][0] - wx * ww[s + 1], p[s + 1][1], p[s + 1][2] - wz * ww[s + 1], 0.0F, 1.0F - t1,
                            cr, cg, cb, Math.min(255, Math.max(0, al)));
                }
            }
        }
    }

    // =========================================================================
    // 9A. 飘散国漫水墨黑点星屑（还原图1/图3/图5手部与刃身下段四溅黑墨！）
    // =========================================================================
    private static void renderFloatingInkFlecks(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        float[][] cam = cameraBasisInModelSpace(m);
        float[] cr = cam[0];
        float[] cu = cam[1];
        final int count = 20;
        for (int i = 0; i < count; i++) {
            float spd = 0.008F + 0.006F * (0.5F + 0.5F * Mth.sin(i * 3.17F));
            float life = (ticks * spd * (1.0F + 1.2F * charge) + i * 0.211F) % 1.0F;
            float ang = i * 2.39996F + 0.4F * Mth.sin(life * 4.0F + i);
            float rad = 2.2F + 6.4F * life + 0.7F * Mth.sin(i * 2.7F);
            float x = Mth.cos(ang) * rad;
            float y = 2.5F + 18.0F * ((i * 0.618F) % 1.0F) + 3.2F * life;
            float z = Mth.sin(ang) * rad * 0.65F;
            float sz = (0.34F + 0.26F * (0.5F + 0.5F * Mth.sin(i * 5.3F))) * (1.0F - 0.55F * life);
            int al = (int) (220.0F * Mth.sin(life * (float) Math.PI));
            emitOrientedGlow(vc, m, x, y, z, cr, cu, sz, sz * 1.25F, 14, 5, 9, al);
        }
    }

    // =========================================================================
    // 9B. 44 颗升腾浓金/白热星火 + 18 颗护手妖异品红脉点
    // =========================================================================
    private static void renderSparksAndVeinDots(VertexConsumer vc, Matrix4f m, float ticks, float charge) {
        final int sparks = 44;
        for (int i = 0; i < sparks; i++) {
            float spd = 0.012F + 0.010F * (0.5F + 0.5F * Mth.sin(i * 2.13F));
            float life = (ticks * spd * (1.0F + 1.6F * charge) + i * 0.137F) % 1.0F;
            float ang = i * 2.39996F + ticks * 0.018F;
            boolean lowerCrimson = (i % 4 == 0);
            float rad = (lowerCrimson ? 1.8F : 2.0F) + 5.4F * (0.30F + 0.70F * life) + 0.9F * Mth.sin(i * 3.1F);
            float y = (lowerCrimson ? 10.0F : 24.0F) + life * (lowerCrimson ? 22.0F : 34.0F);
            float x = Mth.cos(ang) * rad;
            float z = Mth.sin(ang) * rad * 0.72F;
            float sz = (0.44F + 0.34F * (1.0F - life)) * (1.0F + 0.35F * charge);
            int al = (int) (240.0F * Mth.sin(life * (float) Math.PI));
            int cg = lowerCrimson ? (int) Mth.lerp(life, 48.0F, 18.0F) : (int) Mth.lerp(life, 250.0F, 130.0F);
            int cb = lowerCrimson ? (int) Mth.lerp(life, 108.0F, 48.0F) : (int) Mth.lerp(life, 215.0F, 24.0F);
            emitCrossedGlowPlanes(vc, m, x, y, z, sz, sz * 1.45F, 255, cg, cb, al);
        }

        float[][] veinDots = {
                {-2.6F, 5.8F,  0.55F, 0.82F}, { 2.8F, 6.2F, -0.50F, 0.85F},
                {-4.6F, 7.6F,  0.90F, 0.72F}, { 4.8F, 8.0F, -0.85F, 0.74F},
                {-2.0F, 4.6F,  1.25F, 0.68F}, { 2.1F, 4.9F, -1.20F, 0.68F},
                {-1.1F, 7.4F,  1.15F, 0.64F}, { 1.2F, 8.8F, -1.05F, 0.64F},
                {-3.6F, 5.0F, -0.75F, 0.66F}, { 3.8F, 5.4F,  0.80F, 0.66F},
                {-5.8F, 9.2F,  0.30F, 0.62F}, { 6.0F, 9.6F, -0.35F, 0.62F},
                {-1.6F, -8.0F,  0.65F, 0.56F}, { 1.7F, -8.3F, -0.55F, 0.56F},
                {-0.6F, -8.9F, -1.00F, 0.54F}, { 0.2F, -9.2F,  0.25F, 0.58F},
                {-2.2F, -6.4F,  0.30F, 0.52F}, { 2.1F, -6.6F, -0.30F, 0.52F},
        };
        for (int i = 0; i < veinDots.length; i++) {
            float[] d = veinDots[i];
            float blink = 0.62F + 0.38F * Mth.sin(ticks * 0.16F + i * 1.4F);
            int al = (int) (250.0F * blink);
            emitCrossedGlowPlanes(vc, m, d[0], d[1], d[2], d[3], d[3], 255, 28, 122, al);
        }
    }

    // =========================================================================
    // 活体枝桠火焰波浪动画辅助（根部锁死，枝梢越远越灵动摇曳吞吐！）
    // =========================================================================
    private static void swayBranch(float[][] pts, float ticks, float ampXY, float ampZ,
                                   float speed, float phase, float stretchY) {
        int n = pts.length;
        if (n < 2) return;
        float baseY = pts[0][1];
        float breathY = stretchY * Mth.sin(ticks * speed * 0.72F + phase * 1.3F);
        for (int k = 1; k < n; k++) {
            float t = k / (float) (n - 1);
            float w = t * Mth.sqrt(t); // t^1.5：根部绝对稳固，枝梢自然飞扬
            float wave1 = Mth.sin(t * 3.6F - ticks * speed + phase);
            float wave2 = Mth.sin(t * 7.2F - ticks * speed * 1.68F + phase * 1.9F);
            float dx = (wave1 * 0.72F + wave2 * 0.28F) * ampXY * w;
            float dz = Mth.cos(t * 3.2F - ticks * speed * 0.92F + phase + 0.7F) * ampZ * w;
            pts[k][0] += dx;
            pts[k][1] += breathY * w * (pts[k][1] >= baseY ? 1.0F : -0.4F);
            pts[k][2] += dz;
        }
    }

    // =========================================================================
    // 几何与渲染辅助工具（Parallel Transport Frame 100% 朝外正面绕序）
    // =========================================================================
    private static float[][] cameraBasisInModelSpace(Matrix4f modelMat) {
        try {
            Matrix4f inv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(modelMat).invert();
            Vector4f r = new Vector4f(1.0F, 0.0F, 0.0F, 0.0F).mul(inv);
            Vector4f u = new Vector4f(0.0F, 1.0F, 0.0F, 0.0F).mul(inv);
            return new float[][]{
                    normalize3(new float[]{r.x, r.y, r.z}),
                    normalize3(new float[]{u.x, u.y, u.z})
            };
        } catch (Throwable ignored) {
            return new float[][]{{1, 0, 0}, {0, 1, 0}};
        }
    }

    private static void emitOrientedGlow(VertexConsumer vc, Matrix4f m,
                                         float cx, float cy, float cz,
                                         float[] right, float[] up, float w, float h,
                                         int r, int g, int b, int a) {
        if (a <= 0) return;
        float hw = w * 0.5F, hh = h * 0.5F;
        float rx = right[0] * hw, ry = right[1] * hw, rz = right[2] * hw;
        float ux = up[0] * hh, uy = up[1] * hh, uz = up[2] * hh;
        emitQuadSimple(vc, m,
                cx - rx - ux, cy - ry - uy, cz - rz - uz, 0, 1,
                cx + rx - ux, cy + ry - uy, cz + rz - uz, 1, 1,
                cx + rx + ux, cy + ry + uy, cz + rz + uz, 1, 0,
                cx - rx + ux, cy - ry + uy, cz - rz + uz, 0, 0,
                r, g, b, Math.min(255, a));
    }

    private static void emitSolidTube(VertexConsumer vc, Matrix4f m, float[][] ctrl, float[] radii,
                                      int sides, int sub, int cr, int cg, int cb, float shadeLo) {
        emitTubeInternal(vc, m, ctrl, radii, sides, sub, false, 0.0F, 1.0F, cr, cg, cb, shadeLo);
    }

    private static void emitHeightMappedTube(VertexConsumer vc, Matrix4f m, float[][] ctrl, float[] radii,
                                             int sides, int sub, float yMin, float yMax,
                                             int cr, int cg, int cb) {
        emitTubeInternal(vc, m, ctrl, radii, sides, sub, true, yMin, yMax, cr, cg, cb, 0.92F);
    }

    private static void emitTubeInternal(VertexConsumer vc, Matrix4f m, float[][] ctrl, float[] radii,
                                         int sides, int sub, boolean heightMapUv, float yMin, float yMax,
                                         int cr, int cg, int cb, float shadeLo) {
        int n = ctrl.length;
        if (n < 2) return;
        int steps = (n - 1) * sub;

        float[][] centers = new float[steps + 1][3];
        float[][] tangents = new float[steps + 1][3];
        float[] rads = new float[steps + 1];

        for (int s = 0; s <= steps; s++) {
            float t = s / (float) steps;
            centers[s] = catmullPos(ctrl, t);
            tangents[s] = normalize3(catmullTan(ctrl, t));
            rads[s] = Math.max(0.008F, catmullScalar(radii, t));
        }

        float[] t0 = tangents[0];
        float[] ref = Math.abs(t0[1]) < 0.90F ? new float[]{0, 1, 0} : new float[]{1, 0, 0};
        float[] sideVec = normalize3(cross(ref, t0));
        float[] upVec = normalize3(cross(t0, sideVec));

        float[][][] rings = new float[steps + 1][sides][3];
        float[][][] nrms = new float[steps + 1][sides][3];

        for (int s = 0; s <= steps; s++) {
            if (s > 0) {
                float[] curT = tangents[s];
                float dot = sideVec[0] * curT[0] + sideVec[1] * curT[1] + sideVec[2] * curT[2];
                float sx = sideVec[0] - curT[0] * dot;
                float sy = sideVec[1] - curT[1] * dot;
                float sz = sideVec[2] - curT[2] * dot;
                float sl = Mth.sqrt(sx * sx + sy * sy + sz * sz);
                if (sl > 1e-4F) {
                    sideVec = new float[]{sx / sl, sy / sl, sz / sl};
                }
                upVec = normalize3(cross(curT, sideVec));
            }
            float[] c = centers[s];
            float rad = rads[s];
            for (int j = 0; j < sides; j++) {
                float a = (float) (2.0 * Math.PI * j / sides);
                float ca = Mth.cos(a), sa = Mth.sin(a);
                float nx = sideVec[0] * ca + upVec[0] * sa;
                float ny = sideVec[1] * ca + upVec[1] * sa;
                float nz = sideVec[2] * ca + upVec[2] * sa;
                nrms[s][j][0] = nx;
                nrms[s][j][1] = ny;
                nrms[s][j][2] = nz;
                rings[s][j][0] = c[0] + nx * rad;
                rings[s][j][1] = c[1] + ny * rad;
                rings[s][j][2] = c[2] + nz * rad;
            }
        }

        for (int s = 0; s < steps; s++) {
            float f0 = s / (float) steps;
            float f1 = (s + 1) / (float) steps;
            float v0 = heightMapUv ? Mth.clamp(1.0F - (centers[s][1] - yMin) / (yMax - yMin), 0.008F, 0.992F) : (1.0F - f0);
            float v1 = heightMapUv ? Mth.clamp(1.0F - (centers[s + 1][1] - yMin) / (yMax - yMin), 0.008F, 0.992F) : (1.0F - f1);

            for (int j = 0; j < sides; j++) {
                int j2 = (j + 1) % sides;
                float u0 = j / (float) sides;
                float u1 = (j + 1) / (float) sides;

                float k00 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s][j][0], nrms[s][j][1], nrms[s][j][2], shadeLo, 1.08F);
                float k01 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s][j2][0], nrms[s][j2][1], nrms[s][j2][2], shadeLo, 1.08F);
                float k11 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s + 1][j2][0], nrms[s + 1][j2][1], nrms[s + 1][j2][2], shadeLo, 1.08F);
                float k10 = shadeLo >= 0.99F ? 1.0F : BladeShade.lit(nrms[s + 1][j][0], nrms[s + 1][j][1], nrms[s + 1][j][2], shadeLo, 1.08F);

                emitV(vc, m, rings[s][j], u0, v0, nrms[s][j], mulByte(cr, k00), mulByte(cg, k00), mulByte(cb, k00), 255);
                emitV(vc, m, rings[s][j2], u1, v0, nrms[s][j2], mulByte(cr, k01), mulByte(cg, k01), mulByte(cb, k01), 255);
                emitV(vc, m, rings[s + 1][j2], u1, v1, nrms[s + 1][j2], mulByte(cr, k11), mulByte(cg, k11), mulByte(cb, k11), 255);
                emitV(vc, m, rings[s + 1][j], u0, v1, nrms[s + 1][j], mulByte(cr, k10), mulByte(cg, k10), mulByte(cb, k10), 255);
            }
        }
    }

    private static void emitCrossedGlowPlanes(VertexConsumer vc, Matrix4f m,
                                              float cx, float cy, float cz, float w, float h,
                                              int r, int g, int b, int a) {
        if (a <= 0) return;
        float hw = w * 0.5F, hh = h * 0.5F;
        emitQuadSimple(vc, m,
                cx - hw, cy - hh, cz, 0, 1,
                cx + hw, cy - hh, cz, 1, 1,
                cx + hw, cy + hh, cz, 1, 0,
                cx - hw, cy + hh, cz, 0, 0, r, g, b, Math.min(255, a));
        float hz = hw * 0.78F;
        emitQuadSimple(vc, m,
                cx, cy - hh, cz - hz, 0, 1,
                cx, cy - hh, cz + hz, 1, 1,
                cx, cy + hh, cz + hz, 1, 0,
                cx, cy + hh, cz - hz, 0, 0, r, g, b, Math.min(255, a));
    }

    private static void emitV(VertexConsumer vc, Matrix4f m, float[] p, float u, float v, float[] n,
                              int r, int g, int b, int a) {
        vc.addVertex(m, p[0], p[1], p[2])
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(0)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(n[0], n[1], n[2]);
    }

    private static void emitQuadSimple(VertexConsumer vc, Matrix4f m,
                                       float x0, float y0, float z0, float u0, float v0,
                                       float x1, float y1, float z1, float u1, float v1,
                                       float x2, float y2, float z2, float u2, float v2,
                                       float x3, float y3, float z3, float u3, float v3,
                                       int r, int g, int b, int a) {
        vc.addVertex(m, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static int toByte(float k) {
        return Mth.clamp(Math.round(255.0F * k), 0, 255);
    }

    private static int mulByte(int c, float k) {
        return Mth.clamp(Math.round(c * k), 0, 255);
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{
                a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]
        };
    }

    private static float[] normalize3(float[] v) {
        float l = Mth.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l < 1e-5F) return new float[]{0, 1, 0};
        return new float[]{v[0] / l, v[1] / l, v[2] / l};
    }

    private static float[] catmullPos(float[][] p, float t) {
        int n = p.length;
        float ft = t * (n - 1);
        int i = Math.min(n - 2, Math.max(0, (int) Math.floor(ft)));
        float f = ft - i;
        float[] p0 = p[Math.max(0, i - 1)];
        float[] p1 = p[i];
        float[] p2 = p[i + 1];
        float[] p3 = p[Math.min(n - 1, i + 2)];
        return new float[]{
                cr(p0[0], p1[0], p2[0], p3[0], f),
                cr(p0[1], p1[1], p2[1], p3[1], f),
                cr(p0[2], p1[2], p2[2], p3[2], f)
        };
    }

    private static float[] catmullTan(float[][] p, float t) {
        float e = 0.01F;
        float[] a = catmullPos(p, Math.max(0.0F, t - e));
        float[] b = catmullPos(p, Math.min(1.0F, t + e));
        return new float[]{b[0] - a[0], b[1] - a[1], b[2] - a[2]};
    }

    private static float catmullScalar(float[] p, float t) {
        int n = p.length;
        float ft = t * (n - 1);
        int i = Math.min(n - 2, Math.max(0, (int) Math.floor(ft)));
        float f = ft - i;
        float p0 = p[Math.max(0, i - 1)], p1 = p[i], p2 = p[i + 1], p3 = p[Math.min(n - 1, i + 2)];
        return cr(p0, p1, p2, p3, f);
    }

    private static float cr(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        return 0.5F * ((2.0F * p1)
                + (-p0 + p2) * t
                + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * t2
                + (-p0 + 3.0F * p1 - 3.0F * p2 + p3) * t3);
    }
}
