package com.wanyeyouri.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.TemporalEchoPayload;
import com.wanyeyouri.network.TemporalEchoPayload.PastEchoEntry;
import com.wanyeyouri.network.TemporalEchoPayload.TrailNode;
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
import net.minecraft.world.entity.player.Player;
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
 * 「溯往 · 斩过去」统一水墨黑×炽绯红×熔金画风 3D 残影长链与「万业蜃楼」过去锁定阵渲染器。
 *
 * <p>与「万业有日涅槃无枝」整套国漫水墨业火画风 100% 统一（彻底告别违和冰蓝色）：</p>
 * <ul>
 *   <li><b>焦墨绯红残影长链</b>：身后拖曳焦墨暗红历史虚影，主过去锚点泛起炽红熔金余烬微光；</li>
 *   <li><b>双层水墨余烬阵与逆流业火丝带</b>：漆黑墨印外环 + 炽橙熔金反转时间环 + 绯红熔金逆流因果丝带；</li>
 *   <li><b>「万业蜃楼 · 溯往」精准锁定阵</b>：准心选中任一过去残影时，撕开与原版同源的
 *       漆黑狂草枯枝粉雾空间裂隙 + 蓄势微颤的炽橙金剑尖直指过去残影咽喉！</li>
 * </ul>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class TemporalEchoRenderer {
    private static final ResourceLocation TEX_RING = tex("temporal_ring.png");
    private static final ResourceLocation TEX_MIRAGE_RIFT = tex("mirage_rift.png");
    private static final ResourceLocation TEX_MIRAGE_TIP = tex("mirage_sword_tip.png");
    private static final ResourceLocation TEX_INK_FLECK = tex("ink_fleck.png");
    private static final ResourceLocation TEX_BARK = tex("charred_bark.png");
    private static final ResourceLocation TEX_GLOW = tex("soft_glow.png");

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WanYeYouRi.MOD_ID, "textures/item/blade/" + name);
    }

    private static volatile boolean pastModeEnabled = false;
    private static volatile List<PastEchoEntry> echoes = Collections.emptyList();
    private static final Map<String, Entity> DUMMY_CACHE = new HashMap<>();
    private static ClientLevel lastLevel;

    private TemporalEchoRenderer() {
    }

    public static void onPayload(TemporalEchoPayload payload) {
        pastModeEnabled = payload.pastModeEnabled();
        echoes = payload.pastModeEnabled() ? payload.entries() : Collections.emptyList();
    }

    public static boolean isPastModeEnabled() {
        return pastModeEnabled;
    }

    public static List<PastEchoEntry> getCurrentEchoes() {
        return echoes;
    }

    public static int getEchoCount() {
        return echoes.size();
    }

    public static void clearAll() {
        pastModeEnabled = false;
        echoes = Collections.emptyList();
        DUMMY_CACHE.clear();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != lastLevel) {
            DUMMY_CACHE.clear();
            lastLevel = level;
        }
        if (level == null) {
            clearAll();
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (!pastModeEnabled || echoes.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = level.getGameTime() + partial;
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();

        List<PastEchoEntry> snap = echoes;
        PastEchoEntry locked = NirvanaTargeter.getLockedPastEcho();
        float lockProg = NirvanaTargeter.getPastLockProgress();

        // Pass 1: 焦墨暗红→炽红熔金 多帧过去残影长链（与武器焦木业火 100% 统一视觉！）
        for (PastEchoEntry e : snap) {
            Entity modelEntity = resolveEntityForGhost(level, e);
            if (modelEntity == null) continue;
            boolean isLocked = locked != null && locked.entityUuid().equals(e.entityUuid());
            float linger = Mth.clamp(e.lingerRatio(), 0.25F, 1.0F);

            // 1A. 中间历史拖影：焦黑墨红渐隐剪影
            List<TrailNode> trail = e.trail();
            if (trail.size() >= 2) {
                for (int idx = 3; idx >= 1; idx--) {
                    float t = idx / 4.0F;
                    Vec3 node = sampleSmoothTrail(trail, 0.0F, t);
                    double d2Cur = sqDist(node.x, node.y, node.z, e.curX(), e.curY(), e.curZ());
                    double d2Anchor = sqDist(node.x, node.y, node.z, e.echoX(), e.echoY(), e.echoZ());
                    if (d2Cur < 0.22 || d2Anchor < 0.22) continue;
                    float index = t * (trail.size() - 1);
                    int lo = (int) index;
                    float yaw = Mth.rotLerp(index - lo, trail.get(lo).yaw(), trail.get(lo + 1).yaw());
                    int fadeA = (int) (42 + (4 - idx) * (34.0F / 3.0F) * linger);
                    renderGhostEntityAt(dispatcher, modelEntity, node.x, node.y, node.z,
                            yaw, yaw, 0.0F, camPos, pose, buffer, 96, 19, 13, fadeA, "trail");
                }
            }

            // 1B. 主过去锚点幽影：炽红余烬（被锁定或携带爆炸因果时转为炽橙熔金高亮！）
            int g = isLocked ? 154 : (e.hasUndoableActions() ? 104 : 51);
            int b = isLocked ? 53 : 24;
            int a = (int) ((isLocked ? 245 : 223) * Mth.lerp(linger, 0.72F, 1.0F));
            renderGhostEntityAt(dispatcher, modelEntity, e.echoX(), e.echoY(), e.echoZ(),
                    e.yaw(), e.headYaw(), e.xRot(), camPos, pose, buffer, 255, g, b, a, "anchor");
        }

        // Pass 2: 脚下漆黑墨印外环 + 炽橙熔金反转时间法阵
        VertexConsumer darkSealVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_seal_ink", TEX_RING));
        for (PastEchoEntry e : snap) {
            float rad = Math.max(0.98F, e.width() * 1.42F);
            float spin = (float) Math.toRadians(time * 1.1F);
            drawGroundRing(darkSealVc, pose, camPos, e.echoX(), e.echoY() + 0.04, e.echoZ(), rad, spin,
                    12, 4, 7, (int) (205 * Mth.clamp(e.lingerRatio(), 0.35F, 1.0F)));
        }
        buffer.endBatch();

        VertexConsumer ringVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("past_seal_ember", TEX_RING));
        for (PastEchoEntry e : snap) {
            boolean isLocked = locked != null && locked.entityUuid().equals(e.entityUuid());
            boolean hasUndoableActions = e.hasUndoableActions();
            float linger = Mth.clamp(e.lingerRatio(), 0.35F, 1.0F);
            float rad = Math.max(0.76F, e.width() * 1.12F) * (isLocked ? (1.10F + 0.08F * Mth.sin(time * 0.5F)) : 1.0F);
            float spin = (float) Math.toRadians(-time * (isLocked ? 3.8F : 2.1F));
            float ringAlpha = isLocked ? 245.0F : (hasUndoableActions ? 210.0F * 0.62F : 118.0F);
            int green = isLocked ? 168 : (hasUndoableActions ? 109 : 73);
            drawGroundRing(ringVc, pose, camPos, e.echoX(), e.echoY() + 0.07, e.echoZ(), rad, spin,
                    255, green, isLocked ? 52 : 26, (int) (ringAlpha * linger));
            if (isLocked) {
                float pulseR = rad * (1.28F + 0.14F * Mth.sin(time * 0.32F));
                drawGroundRing(ringVc, pose, camPos, e.echoX(), e.echoY() + 0.10, e.echoZ(), pulseR, -spin * 0.7F,
                        255, 195, 79, (int) (220 * linger));
            }
        }
        buffer.endBatch();

        // Pass 3: 绯红熔金逆流因果丝带（外层深绯红火晕 + 内层炽金白丝，从现世逆流回过去！）
        VertexConsumer threadVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("past_causal_stream", TEX_GLOW));
        for (PastEchoEntry e : snap) {
            List<TrailNode> trail = e.trail();
            if (trail.size() < 2) continue;
            boolean isLocked = locked != null && locked.entityUuid().equals(e.entityUuid());
            float yOff = e.height() * 0.52F;
            pose.pushPose();
            pose.translate(-camPos.x, -camPos.y, -camPos.z);
            Matrix4f m = pose.last().pose();
            int segs = 14;
            Vec3 pStart = new Vec3(e.echoX(), e.echoY() + yOff, e.echoZ());
            Vec3 pEnd = new Vec3(e.curX(), e.curY() + yOff, e.curZ());
            if (pStart.distanceToSqr(pEnd) < 0.08) {
                pose.popPose();
                continue;
            }
            float archH = Math.min(1.5F, (float) pStart.distanceTo(pEnd) * 0.18F);
            Vec3 prev = pStart;
            for (int s = 1; s <= segs; s++) {
                float t = s / (float) segs;
                Vec3 next = sampleSmoothTrail(trail, yOff, t).add(0, Mth.sin(t * (float) Math.PI) * archH, 0);
                Vec3 seg = next.subtract(prev);
                Vec3 view = camPos.subtract(prev.lerp(next, 0.5));
                Vec3 perp = seg.cross(view);
                perp = perp.lengthSqr() < 1e-5 ? new Vec3(0, 1, 0) : perp.normalize();
                float flow = 0.65F + 0.35F * Mth.sin(t * 10.0F + time * 0.55F);
                float hwHalo = (isLocked ? 0.16F : 0.11F) * (0.55F + 0.45F * Mth.sin(t * (float) Math.PI));
                float hwCore = hwHalo * 0.36F;
                emitQuad(threadVc, m,
                        prev.subtract(perp.scale(hwHalo)), 0.1F, 0.1F,
                        prev.add(perp.scale(hwHalo)), 0.9F, 0.1F,
                        next.add(perp.scale(hwHalo)), 0.9F, 0.9F,
                        next.subtract(perp.scale(hwHalo)), 0.1F, 0.9F,
                        238, 66, 24, (int) ((isLocked ? 195 : 138) * flow));
                emitQuad(threadVc, m,
                        prev.subtract(perp.scale(hwCore)), 0.25F, 0.25F,
                        prev.add(perp.scale(hwCore)), 0.75F, 0.25F,
                        next.add(perp.scale(hwCore)), 0.75F, 0.75F,
                        next.subtract(perp.scale(hwCore)), 0.25F, 0.75F,
                        255, 228, 152, (int) ((isLocked ? 240 : 185) * flow));
                prev = next;
            }
            pose.popPose();
        }
        buffer.endBatch();

        // Pass 4: 100% 统一画风的「万业蜃楼 · 溯往」锁定阵（焦黑墨枝粉雾裂隙 + 极速炽橙金剑尖！）
        if (locked != null && lockProg > 0.02F) {
            renderPastMirageLockOn(pose, buffer, camPos, mc.player, locked, lockProg, partial, time);
            buffer.endBatch();
        }
    }

    /** 100% 统一原版「万业蜃楼」橙黑水墨业火画风的过去虚影锁定阵！ */
    private static void renderPastMirageLockOn(PoseStack pose, MultiBufferSource buffer, Vec3 camPos,
                                               Player player, PastEchoEntry target, float lockProg,
                                               float partial, float time) {
        Vec3 neckPos = new Vec3(target.echoX(), target.echoY() + target.height() * 0.66, target.echoZ());
        Vec3 fromPlayer = neckPos.subtract(player.getEyePosition(partial));
        Vec3 viewDir = fromPlayer.lengthSqr() < 1e-4 ? player.getLookAngle() : fromPlayer.normalize();
        Vec3 rightRef = new Vec3(-viewDir.z, 0.0, viewDir.x);
        rightRef = rightRef.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : rightRef.normalize();

        double offsetDist = Math.max(2.0, target.width() * 1.4 + 1.35);
        Vec3 riftPos = neckPos.subtract(viewDir.scale(offsetDist * 0.56))
                .add(rightRef.scale(offsetDist * 0.84))
                .add(0.0, 0.42 + 0.07 * Mth.sin(time * 0.16F), 0.0);

        Vec3 aimDir = neckPos.subtract(riftPos).normalize();
        Vec3 upRef = Math.abs(aimDir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 side = upRef.cross(aimDir).normalize();
        Vec3 up = aimDir.cross(side).normalize();

        float c1 = 1.70158F;
        float x = Mth.clamp(lockProg, 0.0F, 1.0F) - 1.0F;
        float open = 1.0F + (c1 + 1.0F) * x * x * x + c1 * x * x;
        float riftRadius = (1.42F + 0.16F * Math.min(2.2F, target.height())) * open;
        float spinRad = (float) Math.toRadians(-time * 1.15F);

        pose.pushPose();
        pose.translate(riftPos.x - camPos.x, riftPos.y - camPos.y, riftPos.z - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 原汁原味「万业蜃楼」漆黑墨枝粉红雾裂隙环
        VertexConsumer riftVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_lock_rift", TEX_MIRAGE_RIFT));
        emitBillboardQuad(riftVc, m, side, up, riftRadius, spinRad, 255, 255, 255, (int) (248 * lockProg));

        // B. 10 枝立体焦黑狂草水墨枯枝盘旋伸出
        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        for (int i = 0; i < 10; i++) {
            float a = (float) (2.0 * Math.PI * i / 10.0) - time * 0.025F;
            Vec3 rDir = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            Vec3 tDir = side.scale(-Mth.sin(a)).add(up.scale(Mth.cos(a)));
            double len = (0.76 + 0.34 * Mth.sin(i * 3.1F)) * open;
            double curl = (i % 2 == 0 ? 1 : -1) * 0.38 * len;
            Vec3 b0 = rDir.scale(riftRadius * 0.42).subtract(tDir.scale(0.055 * open));
            Vec3 b1 = rDir.scale(riftRadius * 0.42).add(tDir.scale(0.055 * open));
            Vec3 mid0 = rDir.scale(riftRadius * 0.42 + len * 0.55).add(tDir.scale(curl * 0.48 - 0.03 * open)).add(aimDir.scale(0.22 * len));
            Vec3 mid1 = rDir.scale(riftRadius * 0.42 + len * 0.55).add(tDir.scale(curl * 0.48 + 0.03 * open)).add(aimDir.scale(0.22 * len));
            Vec3 tip = rDir.scale(riftRadius * 0.42 + len).add(tDir.scale(curl)).add(aimDir.scale(0.55 * len));
            emitDoubleSidedQuad(barkVc, m, b0, b1, mid1, mid0, 12, 4, 8, 255);
            emitDoubleSidedQuad(barkVc, m, mid0, mid1, tip, tip, 12, 4, 8, 255);
        }

        // C. 裂隙正中探出高速微颤的「极速炽橙金剑尖」直指过去残影咽喉！
        VertexConsumer tipVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_lock_tip", TEX_MIRAGE_TIP));
        float tipLen = (1.55F + 0.16F * Mth.sin(time * 0.45F)) * open;
        float tipHalfW = 0.56F * open;
        float vibX = 0.026F * Mth.sin(time * 3.3F);
        float vibY = 0.026F * Mth.cos(time * 3.9F);
        Vec3 tipBase = side.scale(vibX).add(up.scale(vibY));
        Vec3 tipHead = tipBase.add(aimDir.scale(tipLen));
        for (int p = 0; p < 4; p++) {
            float a = (float) (Math.PI * p / 4.0) - time * 0.05F;
            Vec3 ax = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            emitQuad(tipVc, m,
                    tipBase.subtract(ax.scale(tipHalfW)), 0.0F, 0.0F,
                    tipBase.add(ax.scale(tipHalfW)), 0.0F, 1.0F,
                    tipHead.add(ax.scale(tipHalfW)), 1.0F, 1.0F,
                    tipHead.subtract(ax.scale(tipHalfW)), 1.0F, 0.0F,
                    255, 255, 255, (int) (245 * lockProg));
        }

        // D. 16 颗逆向旋入裂隙的漆黑墨屑与炽橙火星
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_lock_ink", TEX_INK_FLECK));
        Vec3 toCam = camPos.subtract(riftPos).normalize();
        Vec3 ir = new Vec3(0, 1, 0).cross(toCam);
        ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
        Vec3 iu = toCam.cross(ir).normalize();
        for (int i = 0; i < 16; i++) {
            float lf = 1.0F - ((time * 0.018F + i * 0.213F) % 1.0F);
            float ang = i * 2.39996F - lf * 1.8F;
            float rr = riftRadius * (0.38F + 0.65F * lf);
            Vec3 pos = side.scale(Mth.cos(ang) * rr).add(up.scale(Mth.sin(ang) * rr)).add(aimDir.scale(0.18 * lf));
            float sz = 0.038F * (0.5F + 0.5F * lf);
            boolean ember = (i % 3 == 0);
            emitBillboardAt(inkVc, m, pos, ir, iu, sz * 1.4F, sz * 0.75F,
                    ember ? 255 : 10, ember ? 120 : 4, ember ? 28 : 7,
                    (int) (230 * lockProg * Mth.sin(lf * (float) Math.PI)));
        }

        pose.popPose();
    }

    private static Vec3 sampleSmoothTrail(List<TrailNode> trail, float yOff, float t) {
        if (trail.size() == 1) {
            TrailNode n = trail.get(0);
            return new Vec3(n.x(), n.y() + yOff, n.z());
        }
        float scaled = Mth.clamp(t, 0.0F, 1.0F) * (trail.size() - 1);
        int i0 = Math.min(trail.size() - 2, (int) scaled);
        float frac = scaled - i0;
        TrailNode a = trail.get(i0);
        TrailNode b = trail.get(i0 + 1);
        return new Vec3(
                Mth.lerp(frac, a.x(), b.x()),
                Mth.lerp(frac, a.y(), b.y()) + yOff,
                Mth.lerp(frac, a.z(), b.z()));
    }

    private static void drawGroundRing(VertexConsumer vc, PoseStack pose, Vec3 camPos,
                                       double x, double y, double z, float rad, float spin,
                                       int r, int g, int b, int a) {
        if (a <= 2) return;
        pose.pushPose();
        pose.translate(x - camPos.x, y - camPos.y, z - camPos.z);
        Matrix4f m = pose.last().pose();
        float cs = Mth.cos(spin), sn = Mth.sin(spin);
        Vec3 rx = new Vec3(cs * rad, 0, sn * rad);
        Vec3 rz = new Vec3(-sn * rad, 0, cs * rad);
        emitQuad(vc, m,
                rx.scale(-1).subtract(rz), 0, 1,
                rx.subtract(rz), 1, 1,
                rx.add(rz), 1, 0,
                rx.scale(-1).add(rz), 0, 0,
                r, g, b, a);
        pose.popPose();
    }

    /** 渲染指定实体的半透明纯色投影幽影（供溯往残影与假世未来预知残影共用）。 */
    static void renderGhostEntityAt(EntityRenderDispatcher dispatcher, Entity entity,
                                    double x, double y, double z, float yaw, float headYaw, float pitch,
                                    Vec3 camPos, PoseStack pose, MultiBufferSource.BufferSource buffer,
                                    int r, int g, int b, int a, String layerTag) {
        try {
            EntityRenderer<? super Entity> renderer = dispatcher.getRenderer(entity);
            ResourceLocation tex = renderer.getTextureLocation(entity);
            if (tex == null) return;

            LivingEntity living = entity instanceof LivingEntity lv ? lv : null;
            float savedYaw = entity.getYRot();
            float savedYRotO = entity.yRotO;
            float savedPitch = entity.getXRot();
            float savedXRotO = entity.xRotO;
            float savedBody = living == null ? 0.0F : living.yBodyRot;
            float savedBodyO = living == null ? 0.0F : living.yBodyRotO;
            float savedHead = living == null ? 0.0F : living.yHeadRot;
            float savedHeadO = living == null ? 0.0F : living.yHeadRotO;
            int savedHurt = living == null ? 0 : living.hurtTime;
            try {
                entity.setYRot(yaw);
                entity.yRotO = yaw;
                entity.setXRot(pitch);
                entity.xRotO = pitch;
                if (living != null) {
                    living.yBodyRot = yaw;
                    living.yBodyRotO = yaw;
                    living.yHeadRot = headYaw;
                    living.yHeadRotO = headYaw;
                    living.hurtTime = 0;
                }

                RenderType ghostType = BladeRenderTypes.translucentLayer("past_ghost_" + layerTag, tex);
                MultiBufferSource ghostSource = rt -> new TintingVertexConsumer(buffer.getBuffer(ghostType), r, g, b, a);

                // A renderer can throw after pushing its own poses. Keep them off the shared stack.
                PoseStack ghostPose = new PoseStack();
                ghostPose.mulPose(pose.last().pose());
                ghostPose.pushPose();
                try {
                    ghostPose.translate(x - camPos.x, y - camPos.y, z - camPos.z);
                    renderer.render(entity, yaw, 0.0F, ghostPose, ghostSource, LightTexture.FULL_BRIGHT);
                } finally {
                    ghostPose.popPose();
                }
                buffer.endBatch(ghostType);
            } finally {
                entity.setYRot(savedYaw);
                entity.yRotO = savedYRotO;
                entity.setXRot(savedPitch);
                entity.xRotO = savedXRotO;
                if (living != null) {
                    living.yBodyRot = savedBody;
                    living.yBodyRotO = savedBodyO;
                    living.yHeadRot = savedHead;
                    living.yHeadRotO = savedHeadO;
                    living.hurtTime = savedHurt;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static Entity resolveEntityForGhost(ClientLevel level, PastEchoEntry e) {
        if (e.entityId() >= 0) {
            Entity live = level.getEntity(e.entityId());
            if (live != null && live.getUUID().equals(e.entityUuid())) return live;
        }
        return DUMMY_CACHE.computeIfAbsent(e.entityTypeId(), id -> {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) return null;
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
            return type.create(level);
        });
    }

    private static double sqDist(double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x0 - x1, dy = y0 - y1, dz = z0 - z1;
        return dx * dx + dy * dy + dz * dz;
    }

    private static void emitDoubleSidedQuad(VertexConsumer vc, Matrix4f m,
                                            Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                            int r, int g, int b, int a) {
        emitQuad(vc, m, p0, 0, 1, p1, 1, 1, p2, 1, 0, p3, 0, 0, r, g, b, a);
        emitQuad(vc, m, p1, 1, 1, p0, 0, 1, p3, 0, 0, p2, 1, 0, r, g, b, a);
    }

    private static void emitBillboardQuad(VertexConsumer vc, Matrix4f m, Vec3 right, Vec3 up,
                                          float r, float spinRad, int cr, int cg, int cb, int a) {
        if (a <= 0) return;
        float cs = Mth.cos(spinRad), sn = Mth.sin(spinRad);
        Vec3 rx = right.scale(cs).add(up.scale(sn)).scale(r);
        Vec3 uy = right.scale(-sn).add(up.scale(cs)).scale(r);
        emitQuad(vc, m,
                rx.scale(-1).subtract(uy), 0, 1,
                rx.subtract(uy), 1, 1,
                rx.add(uy), 1, 0,
                rx.scale(-1).add(uy), 0, 0,
                cr, cg, cb, a);
    }

    private static void emitBillboardAt(VertexConsumer vc, Matrix4f m, Vec3 center, Vec3 right, Vec3 up,
                                        float rxScale, float uyScale, int cr, int cg, int cb, int a) {
        if (a <= 0) return;
        Vec3 rx = right.scale(rxScale);
        Vec3 uy = up.scale(uyScale);
        emitQuad(vc, m,
                center.subtract(rx).subtract(uy), 0, 1,
                center.add(rx).subtract(uy), 1, 1,
                center.add(rx).add(uy), 1, 0,
                center.subtract(rx).add(uy), 0, 0,
                cr, cg, cb, a);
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
