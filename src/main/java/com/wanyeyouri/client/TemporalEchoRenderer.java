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
 * 「溯往 · 斩过去」电影级 3D 残影长链与「溯往蜃楼」冰青黑墨锁定阵渲染器。
 *
 * <ul>
 *   <li><b>多帧流动残影长链</b>：为每个生物渲染 3 帧递减靛青水墨残影 + 主过去锚点幽影，
 *       以双层逆流因果光带串联现世与过去；已自爆消亡的苦力怕仍保留 14 秒完整 3D 残影与白色异常因果环；</li>
 *   <li><b>「溯往 · 万业蜃楼」专属锁定阵</b>：准心选中任意过去虚影时，在其侧前方撕开
 *       焦黑水墨枯枝×冷青寒雾裂隙，探出高速震颤的冰白寒锋剑尖直指过去虚影咽喉！</li>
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
        if (Minecraft.getInstance().level == null) {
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

        // Pass 1: 渲染多帧历史水墨青影长链（中间 2 帧淡青拖影 + 锚点清晰过去真影！）
        for (PastEchoEntry e : snap) {
            Entity modelEntity = resolveEntityForGhost(level, e);
            if (modelEntity == null) continue;
            boolean isLocked = locked != null && locked.entityUuid().equals(e.entityUuid());
            float linger = Mth.clamp(e.lingerRatio(), 0.25F, 1.0F);

            // 1A. 中间历史拖影（trail[1], trail[2]）形成电影感残影拖尾
            List<TrailNode> trail = e.trail();
            if (trail.size() >= 3) {
                for (int idx = trail.size() - 2; idx >= 1; idx--) {
                    TrailNode n = trail.get(idx);
                    double d2Cur = sqDist(n.x(), n.y(), n.z(), e.curX(), e.curY(), e.curZ());
                    double d2Anchor = sqDist(n.x(), n.y(), n.z(), e.echoX(), e.echoY(), e.echoZ());
                    if (d2Cur < 0.22 || d2Anchor < 0.22) continue;
                    int fadeA = (int) ((idx == 1 ? 82 : 48) * linger);
                    renderGhostEntityAt(dispatcher, modelEntity, n.x(), n.y(), n.z(), n.yaw(),
                            camPos, pose, buffer, 64, 152, 224, fadeA, "trail_" + idx);
                }
            }

            // 1B. 主过去锚点幽影（被「溯往蜃楼」锁定时泛起冷冽炽白微光！）
            int r = isLocked ? 175 : (e.hasUndoableActions() ? 148 : 98);
            int g = isLocked ? 242 : (e.hasUndoableActions() ? 236 : 216);
            int b = 255;
            int a = (int) ((isLocked ? 205 : 168) * linger);
            float bob = 0.035F * Mth.sin(time * 0.16F + e.entityUuid().hashCode());
            renderGhostEntityAt(dispatcher, modelEntity, e.echoX(), e.echoY() + bob, e.echoZ(), e.yaw(),
                    camPos, pose, buffer, r, g, b, a, "anchor");
        }

        // Pass 2: 脚下双层法阵（外层黑墨水印 + 内层冰青反转时间环；带可撤回爆炸因果的额外浮现炽白因果异常环！）
        VertexConsumer darkSealVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_seal_ink", TEX_RING));
        for (PastEchoEntry e : snap) {
            float rad = Math.max(0.95F, e.width() * 1.38F);
            float spin = (float) Math.toRadians(time * 1.1F);
            drawGroundRing(darkSealVc, pose, camPos, e.echoX(), e.echoY() + 0.04, e.echoZ(), rad, spin,
                    12, 18, 28, (int) (185 * Mth.clamp(e.lingerRatio(), 0.35F, 1.0F)));
        }
        buffer.endBatch();

        VertexConsumer ringVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("past_seal_cyan", TEX_RING));
        for (PastEchoEntry e : snap) {
            boolean isLocked = locked != null && locked.entityUuid().equals(e.entityUuid());
            float linger = Mth.clamp(e.lingerRatio(), 0.35F, 1.0F);
            float rad = Math.max(0.76F, e.width() * 1.12F) * (isLocked ? (1.08F + 0.08F * Mth.sin(time * 0.5F)) : 1.0F);
            float spin = (float) Math.toRadians(-time * (isLocked ? 3.6F : 2.1F));
            drawGroundRing(ringVc, pose, camPos, e.echoX(), e.echoY() + 0.07, e.echoZ(), rad, spin,
                    isLocked ? 180 : 95, isLocked ? 248 : 224, 255, (int) ((isLocked ? 245 : 210) * linger));
            // 若该过去残影带有「可回溯爆炸/破坏因果」（如已自爆苦力怕），额外渲染一层脉冲白金警报时间环！
            if (e.hasUndoableActions()) {
                float pulseR = rad * (1.28F + 0.14F * Mth.sin(time * 0.32F));
                drawGroundRing(ringVc, pose, camPos, e.echoX(), e.echoY() + 0.10, e.echoZ(), pulseR, -spin * 0.7F,
                        230, 252, 255, (int) (195 * linger));
            }
        }
        buffer.endBatch();

        // Pass 3: 双层逆流因果丝带（沿 4 帧历史路径平滑弯曲，外层靛青柔光 + 内层纯白细丝！）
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
                // 逆流脉动光波（从现世流向过去锚点！）
                float flow = 0.65F + 0.35F * Mth.sin(t * 10.0F + time * 0.55F);
                float hwHalo = (isLocked ? 0.16F : 0.11F) * (0.55F + 0.45F * Mth.sin(t * (float) Math.PI));
                float hwCore = hwHalo * 0.36F;
                emitQuad(threadVc, m,
                        prev.subtract(perp.scale(hwHalo)), 0.1F, 0.1F,
                        prev.add(perp.scale(hwHalo)), 0.9F, 0.1F,
                        next.add(perp.scale(hwHalo)), 0.9F, 0.9F,
                        next.subtract(perp.scale(hwHalo)), 0.1F, 0.9F,
                        72, 198, 255, (int) ((isLocked ? 185 : 128) * flow));
                emitQuad(threadVc, m,
                        prev.subtract(perp.scale(hwCore)), 0.25F, 0.25F,
                        prev.add(perp.scale(hwCore)), 0.75F, 0.25F,
                        next.add(perp.scale(hwCore)), 0.75F, 0.75F,
                        next.subtract(perp.scale(hwCore)), 0.25F, 0.75F,
                        235, 252, 255, (int) ((isLocked ? 235 : 175) * flow));
                prev = next;
            }
            pose.popPose();
        }
        buffer.endBatch();

        // Pass 4: 「溯往 · 万业蜃楼」过去虚影专属锁定阵（焦黑墨枝裂隙 + 寒青白锋剑尖直指过去虚影咽喉！）
        if (locked != null && lockProg > 0.02F) {
            renderPastMirageLockOn(pose, buffer, camPos, mc.player, locked, lockProg, partial, time);
            buffer.endBatch();
        }
    }

    /**
     * 渲染与原版「万业蜃楼」同源国漫水墨画风的「溯往蜃楼」锁定阵：
     * 漆黑狂草枯枝 + 寒青银白空间裂隙 + 蓄势高速微颤的冰白寒锋剑尖直指选中的过去虚影！
     */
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
        float riftRadius = (1.38F + 0.16F * Math.min(2.2F, target.height())) * open;
        float spinRad = (float) Math.toRadians(-time * 1.15F);

        pose.pushPose();
        pose.translate(riftPos.x - camPos.x, riftPos.y - camPos.y, riftPos.z - camPos.z);
        Matrix4f m = pose.last().pose();

        // A. 寒青×漆黑墨枝空间裂隙环（使用冷冽青白染色，一眼区分「溯往」与「现世」！）
        VertexConsumer riftVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_lock_rift", TEX_MIRAGE_RIFT));
        emitBillboardQuad(riftVc, m, side, up, riftRadius, spinRad, 118, 226, 255, (int) (245 * lockProg));

        // B. 10 枝立体焦黑狂草水墨枯枝自裂隙周缘盘旋伸出（纯正「万业蜃楼」灵魂！）
        VertexConsumer barkVc = buffer.getBuffer(BladeRenderTypes.solidUnlit(TEX_BARK));
        for (int i = 0; i < 10; i++) {
            float a = (float) (2.0 * Math.PI * i / 10.0) - time * 0.025F;
            Vec3 rDir = side.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
            Vec3 tDir = side.scale(-Mth.sin(a)).add(up.scale(Mth.cos(a)));
            double len = (0.72 + 0.34 * Mth.sin(i * 3.1F)) * open;
            double curl = (i % 2 == 0 ? 1 : -1) * 0.38 * len;
            Vec3 b0 = rDir.scale(riftRadius * 0.42).subtract(tDir.scale(0.055 * open));
            Vec3 b1 = rDir.scale(riftRadius * 0.42).add(tDir.scale(0.055 * open));
            Vec3 mid0 = rDir.scale(riftRadius * 0.42 + len * 0.55).add(tDir.scale(curl * 0.48 - 0.03 * open)).add(aimDir.scale(0.22 * len));
            Vec3 mid1 = rDir.scale(riftRadius * 0.42 + len * 0.55).add(tDir.scale(curl * 0.48 + 0.03 * open)).add(aimDir.scale(0.22 * len));
            Vec3 tip = rDir.scale(riftRadius * 0.42 + len).add(tDir.scale(curl)).add(aimDir.scale(0.55 * len));
            emitDoubleSidedQuad(barkVc, m, b0, b1, mid1, mid0, 10, 10, 18, 255);
            emitDoubleSidedQuad(barkVc, m, mid0, mid1, tip, tip, 10, 10, 18, 255);
        }

        // C. 裂隙正中探出高速微颤的「冰白寒青剑尖」（4 面立体星形残影直指过去虚影咽喉！）
        VertexConsumer tipVc = buffer.getBuffer(BladeRenderTypes.additiveLayer("past_lock_tip", TEX_MIRAGE_TIP));
        float tipLen = (1.50F + 0.16F * Mth.sin(time * 0.45F)) * open;
        float tipHalfW = 0.54F * open;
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
                    168, 240, 255, (int) (240 * lockProg));
        }

        // D. 16 颗逆向旋入裂隙的漆黑墨屑与银青时间微粒
        VertexConsumer inkVc = buffer.getBuffer(BladeRenderTypes.translucentLayer("past_lock_ink", TEX_INK_FLECK));
        Vec3 toCam = camPos.subtract(riftPos).normalize();
        Vec3 ir = new Vec3(0, 1, 0).cross(toCam);
        ir = ir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : ir.normalize();
        Vec3 iu = toCam.cross(ir).normalize();
        for (int i = 0; i < 16; i++) {
            float lf = 1.0F - ((time * 0.018F + i * 0.213F) % 1.0F); // 逆流向内旋入！
            float ang = i * 2.39996F - lf * 1.8F;
            float rr = riftRadius * (0.38F + 0.65F * lf);
            Vec3 pos = side.scale(Mth.cos(ang) * rr).add(up.scale(Mth.sin(ang) * rr)).add(aimDir.scale(0.18 * lf));
            float sz = 0.038F * (0.5F + 0.5F * lf);
            boolean cyan = (i % 3 == 0);
            emitBillboardAt(inkVc, m, pos, ir, iu, sz * 1.4F, sz * 0.75F,
                    cyan ? 150 : 10, cyan ? 238 : 10, cyan ? 255 : 18,
                    (int) (228 * lockProg * Mth.sin(lf * (float) Math.PI)));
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

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void renderGhostEntityAt(EntityRenderDispatcher dispatcher, Entity entity,
                                            double x, double y, double z, float yaw,
                                            Vec3 camPos, PoseStack pose, MultiBufferSource.BufferSource buffer,
                                            int r, int g, int b, int a, String layerTag) {
        try {
            EntityRenderer renderer = dispatcher.getRenderer(entity);
            ResourceLocation tex = renderer.getTextureLocation(entity);
            if (tex == null) return;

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
                lv.yBodyRot = yaw;
                lv.yBodyRotO = yaw;
                lv.yHeadRot = yaw;
                lv.yHeadRotO = yaw;
                lv.hurtTime = 0;
            }
            entity.setYRot(yaw);
            entity.yRotO = yaw;

            RenderType ghostType = BladeRenderTypes.translucentLayer("past_ghost_" + layerTag, tex);
            MultiBufferSource ghostSource = rt -> new TintingVertexConsumer(buffer.getBuffer(ghostType), r, g, b, a);

            pose.pushPose();
            pose.translate(x - camPos.x, y - camPos.y, z - camPos.z);
            renderer.render(entity, yaw, 0.0F, pose, ghostSource, LightTexture.FULL_BRIGHT);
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

    private static Entity resolveEntityForGhost(ClientLevel level, PastEchoEntry e) {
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
