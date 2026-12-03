package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.TemporalEchoPayload;
import com.wanyeyouri.network.TemporalEchoPayload.EchoEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 「斩三世」客户端 3D 虚影渲染器：
 *
 * <ul>
 *   <li><b>过去虚影（冷靛青）</b>：真实 3D 生物半透明幽影 + 脚下反转水墨时间环 + 连接真身的过去因果丝线；
 *       即便原生物（如自爆苦力怕）已消失，依然能借助缓存实体模型渲染出完整苦力怕幽影供玩家斩杀回溯！</li>
 *   <li><b>未来虚影（琥珀鎏金）</b>：生物预测落点的金色虚影 + 前向命运丝线；</li>
 *   <li><b>命运锁定态（炽白鎏金）</b>：头顶悬停倒悬炽金剑尖印记，随倒计时逼近加速震颤直至爆发必杀一斩！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class TemporalEchoRenderer {
    private static final ResourceLocation TEX_RING = ResourceLocation.fromNamespaceAndPath(
            WanYeYouRi.MOD_ID, "textures/item/blade/temporal_ring.png");
    private static final ResourceLocation TEX_TIP = ResourceLocation.fromNamespaceAndPath(
            WanYeYouRi.MOD_ID, "textures/item/blade/mirage_sword_tip.png");
    private static final ResourceLocation TEX_GLOW = ResourceLocation.fromNamespaceAndPath(
            WanYeYouRi.MOD_ID, "textures/item/blade/soft_glow.png");

    private static volatile boolean sightEnabled = false;
    private static volatile List<EchoEntry> echoes = Collections.emptyList();
    private static final Map<String, Entity> DUMMY_CACHE = new HashMap<>();

    private TemporalEchoRenderer() {
    }

    public static void onPayload(TemporalEchoPayload payload) {
        sightEnabled = payload.sightEnabled();
        echoes = payload.sightEnabled() ? payload.entries() : Collections.emptyList();
    }

    public static boolean isSightEnabled() {
        return sightEnabled;
    }

    public static int getEchoCount() {
        return echoes.size();
    }

    public static void clearAll() {
        sightEnabled = false;
        echoes = Collections.emptyList();
        DUMMY_CACHE.clear();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            clearAll();
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (!sightEnabled || echoes.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = level.getGameTime() + partial;
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();

        List<EchoEntry> snap = echoes;

        // Pass 1: 每个虚影的真实 3D 生物幽影轮廓（逐实体单独提交，严守 MC 1.21 BufferSource 单层规则）
        for (EchoEntry e : snap) {
            Entity modelEntity = resolveEntityForGhost(level, e);
            if (modelEntity == null) continue;
            int r, g, b, a;
            if (e.kind() == TemporalEchoPayload.KIND_PAST) {
                r = 88;
                g = 210;
                b = 255;
                a = (int) (150 * Mth.clamp(e.progress(), 0.25F, 1.0F));
            } else if (e.kind() == TemporalEchoPayload.KIND_FATE_LOCKED) {
                float pulse = 0.78F + 0.22F * Mth.sin(time * (0.45F + e.progress() * 1.4F));
                r = 255;
                g = (int) (218 * pulse + 35);
                b = (int) (115 * pulse + 25);
                a = 195;
            } else {
                r = 255;
                g = 190;
                b = 68;
                a = 148;
            }
            renderGhostEntityModel(dispatcher, modelEntity, e, camPos, pose, buffer, r, g, b, a, time);
        }

        // Pass 2: 脚下旋转水墨时间环（过去=冷靛青反转，未来=鎏金正转）
        VertexConsumer ringVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("temporal_echo_rings", TEX_RING));
        for (EchoEntry e : snap) {
            boolean isPast = e.kind() == TemporalEchoPayload.KIND_PAST;
            boolean locked = e.kind() == TemporalEchoPayload.KIND_FATE_LOCKED;
            int cr = isPast ? 88 : 255;
            int cg = isPast ? 215 : (locked ? 232 : 186);
            int cb = isPast ? 255 : (locked ? 130 : 62);
            int ca = (int) ((locked ? 245 : 210) * Mth.clamp(e.progress(), 0.35F, 1.0F));
            float rad = Math.max(0.75F, e.width() * 1.15F) * (locked ? (1.05F + 0.12F * Mth.sin(time * 0.65F)) : 1.0F);
            float spin = (float) Math.toRadians(time * (isPast ? -1.8F : (locked ? 4.8F : 1.8F)));

            pose.pushPose();
            pose.translate(e.echoX() - camPos.x, e.echoY() + 0.06 - camPos.y, e.echoZ() - camPos.z);
            Matrix4f m = pose.last().pose();
            float cs = Mth.cos(spin), sn = Mth.sin(spin);
            Vec3 rx = new Vec3(cs * rad, 0, sn * rad);
            Vec3 rz = new Vec3(-sn * rad, 0, cs * rad);
            emitQuad(ringVc, m,
                    rx.scale(-1).subtract(rz), 0, 1,
                    rx.subtract(rz), 1, 1,
                    rx.add(rz), 1, 0,
                    rx.scale(-1).add(rz), 0, 0,
                    cr, cg, cb, ca);
            pose.popPose();
        }
        buffer.endBatch();

        // Pass 3: 连接过去虚影 ↔ 真身 ↔ 未来虚影的发光因果时间丝线
        VertexConsumer threadVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("temporal_echo_threads", TEX_GLOW));
        for (EchoEntry e : snap) {
            Vec3 p0 = new Vec3(e.echoX(), e.echoY() + e.height() * 0.52, e.echoZ());
            Vec3 p1 = new Vec3(e.curX(), e.curY() + e.height() * 0.52, e.curZ());
            if (p0.distanceToSqr(p1) < 0.08) continue;

            boolean isPast = e.kind() == TemporalEchoPayload.KIND_PAST;
            boolean locked = e.kind() == TemporalEchoPayload.KIND_FATE_LOCKED;
            int cr = isPast ? 96 : 255;
            int cg = isPast ? 218 : (locked ? 228 : 184);
            int cb = isPast ? 255 : (locked ? 112 : 66);
            int ca = locked ? 225 : 145;

            pose.pushPose();
            pose.translate(-camPos.x, -camPos.y, -camPos.z);
            Matrix4f m = pose.last().pose();
            int segs = 10;
            float archH = Math.min(1.4F, (float) p0.distanceTo(p1) * 0.16F);
            Vec3 prev = p0;
            for (int s = 1; s <= segs; s++) {
                float t = s / (float) segs;
                Vec3 next = p0.lerp(p1, t).add(0, Mth.sin(t * (float) Math.PI) * archH, 0);
                Vec3 seg = next.subtract(prev);
                Vec3 view = camPos.subtract(prev.lerp(next, 0.5));
                Vec3 perp = seg.cross(view);
                perp = perp.lengthSqr() < 1e-5 ? new Vec3(0, 1, 0) : perp.normalize();
                float hw = (locked ? 0.11F : 0.068F) * (0.65F + 0.35F * Mth.sin(t * (float) Math.PI));
                emitQuad(threadVc, m,
                        prev.subtract(perp.scale(hw)), 0.15F, 0.15F,
                        prev.add(perp.scale(hw)), 0.85F, 0.15F,
                        next.add(perp.scale(hw)), 0.85F, 0.85F,
                        next.subtract(perp.scale(hw)), 0.15F, 0.85F,
                        cr, cg, cb, ca);
                prev = next;
            }
            pose.popPose();
        }
        buffer.endBatch();

        // Pass 4: 已被「命运锁定」的未来虚影头顶悬停炽金倒悬剑印，倒计时逼近时剧烈震颤！
        boolean drewSword = false;
        VertexConsumer swordVc = null;
        for (EchoEntry e : snap) {
            if (e.kind() != TemporalEchoPayload.KIND_FATE_LOCKED) continue;
            if (swordVc == null) {
                swordVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("temporal_fate_sword", TEX_TIP));
            }
            drewSword = true;
            float hoverY = e.height() + 0.85F + (1.0F - e.progress()) * 1.15F;
            float vib = 0.04F * e.progress() * Mth.sin(time * 2.8F);
            pose.pushPose();
            pose.translate(e.echoX() - camPos.x + vib, e.echoY() + hoverY - camPos.y, e.echoZ() - camPos.z);
            Matrix4f m = pose.last().pose();
            Vec3 top = new Vec3(0, 1.45, 0);
            Vec3 bot = new Vec3(0, -0.35, 0);
            for (int p = 0; p < 3; p++) {
                float a = (float) (Math.PI * p / 3.0) + time * 0.12F;
                Vec3 ax = new Vec3(Mth.cos(a), 0, Mth.sin(a)).scale(0.42);
                emitQuad(swordVc, m,
                        top.subtract(ax), 0.0F, 0.0F,
                        top.add(ax), 0.0F, 1.0F,
                        bot.add(ax), 1.0F, 1.0F,
                        bot.subtract(ax), 1.0F, 0.0F,
                        255, 224, 118, 240);
            }
            pose.popPose();
        }
        if (drewSword) {
            buffer.endBatch();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void renderGhostEntityModel(EntityRenderDispatcher dispatcher, Entity entity, EchoEntry e,
                                               Vec3 camPos, PoseStack pose, MultiBufferSource.BufferSource buffer,
                                               int r, int g, int b, int a, float time) {
        try {
            EntityRenderer renderer = dispatcher.getRenderer(entity);
            ResourceLocation tex = renderer.getTextureLocation(entity);
            if (tex == null) return;

            float bob = 0.04F * Mth.sin(time * 0.16F + e.entityUuid().hashCode());
            float savedYRot = entity.getYRot();
            float savedYRotO = entity.yRotO;
            float savedBody = 0, savedBodyO = 0, savedHead = 0, savedHeadO = 0;
            int savedHurt = 0;
            if (entity instanceof LivingEntity lv) {
                savedBody = lv.yBodyRot;
                savedBodyO = lv.yBodyRotO;
                savedHead = lv.yHeadRot;
                savedHeadO = lv.yHeadRotO;
                savedHurt = lv.hurtTime;
                lv.yBodyRot = e.yaw();
                lv.yBodyRotO = e.yaw();
                lv.yHeadRot = e.yaw();
                lv.yHeadRotO = e.yaw();
                lv.hurtTime = 0;
            }
            entity.setYRot(e.yaw());
            entity.yRotO = e.yaw();

            RenderType ghostType = BladeRenderTypes.translucentLayer("temporal_ghost_" + e.kind(), tex);
            MultiBufferSource ghostSource = rt -> new TintingVertexConsumer(buffer.getBuffer(ghostType), r, g, b, a);

            pose.pushPose();
            pose.translate(e.echoX() - camPos.x, e.echoY() + bob - camPos.y, e.echoZ() - camPos.z);
            renderer.render(entity, e.yaw(), 0.0F, pose, ghostSource, LightTexture.FULL_BRIGHT);
            pose.popPose();
            buffer.endBatch(ghostType);

            entity.setYRot(savedYRot);
            entity.yRotO = savedYRotO;
            if (entity instanceof LivingEntity lv) {
                lv.yBodyRot = savedBody;
                lv.yBodyRotO = savedBodyO;
                lv.yHeadRot = savedHead;
                lv.yHeadRotO = savedHeadO;
                lv.hurtTime = savedHurt;
            }
        } catch (Throwable ignored) {
        }
    }

    private static Entity resolveEntityForGhost(ClientLevel level, EchoEntry e) {
        if (e.entityId() >= 0) {
            Entity live = level.getEntity(e.entityId());
            if (live != null) return live;
        }
        return DUMMY_CACHE.computeIfAbsent(e.entityTypeId(), id -> {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) return null;
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
            return type.create(level);
        });
    }

    private static void emitQuad(VertexConsumer vc, Matrix4f m,
                                 Vec3 p0, float u0, float v0,
                                 Vec3 p1, float u1, float v1,
                                 Vec3 p2, float u2, float v2,
                                 Vec3 p3, float u3, float v3,
                                 int r, int g, int b, int a) {
        vc.addVertex(m, (float) p0.x, (float) p0.y, (float) p0.z).setColor(r, g, b, a).setUv(u0, v0).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        vc.addVertex(m, (float) p1.x, (float) p1.y, (float) p1.z).setColor(r, g, b, a).setUv(u1, v1).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        vc.addVertex(m, (float) p2.x, (float) p2.y, (float) p2.z).setColor(r, g, b, a).setUv(u2, v2).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        vc.addVertex(m, (float) p3.x, (float) p3.y, (float) p3.z).setColor(r, g, b, a).setUv(u3, v3).setOverlay(0).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    /** 将真实生物模型的所有顶点统一覆写为冷青/鎏金半透明幽影色。 */
    private static final class TintingVertexConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final int r, g, b, a;

        TintingVertexConsumer(VertexConsumer delegate, int r, int g, int b, int a) {
            this.delegate = delegate;
            this.r = r;
            this.g = g;
            this.b = b;
            this.a = a;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            delegate.setColor(this.r, this.g, this.b, this.a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float nx, float ny, float nz) {
            delegate.setNormal(nx, ny, nz);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v,
                              int overlay, int light, float nx, float ny, float nz) {
            delegate.addVertex(x, y, z)
                    .setColor(this.r, this.g, this.b, this.a)
                    .setUv(u, v)
                    .setOverlay(overlay)
                    .setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(nx, ny, nz);
        }
    }
}
