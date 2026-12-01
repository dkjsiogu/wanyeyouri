package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * 客户端接线：把自定义渲染器挂到物品上，并把 7 个图层模型注册为需要烘焙的独立模型。
 *
 * <p>为什么必须显式注册图层模型：它们不是 blockstate 也不是 item 顶层模型，
 * 不注册的话 {@code ModelManager.getModel(standalone(...))} 只会拿到 missing model
 * （实机表现就是"手里什么都没有"，而日志不会报错 —— 这是最容易被忽略的坑）。</p>
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class WanYeClient {
    private WanYeClient() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        WanYeNetworking.setClientHandler(NirvanaWorldEffects::onPayload);
    }

    @SubscribeEvent
    public static void registerClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return BladeItemRenderer.INSTANCE;
            }

            /** 重刃的挥砍手感：先下沉、再带一点过冲地甩出去（原版变换之上叠加）。 */
            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                                   ItemStack stack, float partialTick, float equipProcess,
                                                   float swingProcess) {
                if (swingProcess > 0.0F) {
                    float dip = Mth.sin(Mth.sqrt(swingProcess) * (float) Math.PI);
                    pose.translate(0.0F, -0.10F * dip, 0.05F * dip);
                    pose.mulPose(Axis.ZP.rotationDegrees(-16.0F * dip));
                    pose.mulPose(Axis.XP.rotationDegrees(8.0F * dip));
                }
                return false;
            }
        }, WanYeItems.WAN_YE_YOU_RI);
    }

    @SubscribeEvent
    public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(WanYeParticles.NIRVANA_EMBER.get(), NirvanaEmberParticle.Provider::new);
    }

    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        for (BladeLayer layer : BladeLayer.values()) {
            event.register(ModelResourceLocation.standalone(layer.modelId()));
        }
        event.register(ModelResourceLocation.standalone(BladeItemRenderer.ICON_MODEL));
    }

    /** v55：unlit 实体着色器（去方向漫射/去雾，保留光照图）—— 见 {@link BladeShaders}。 */
    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) {
        BladeShaders.onRegisterShaders(event);
    }

    /**
     * v56：每帧开始清空实例探针/矩阵诊断。
     *
     * <p>不清空的话，"本帧没渲染的实例"会留下上一帧的读数（v55 的 FIXED 探针就是这样在
     * art-02/art-03 上给出完全相同的值）—— 那会让"探针有位置"变成假证据，也会让按实例归属像素的
     * 判据张冠李戴。见 {@link BladeItemRenderer#clearFrameProbes()}。</p>
     */
    @SubscribeEvent
    public static void onRenderFramePre(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre event) {
        BladeItemRenderer.clearFrameProbes();
    }
}
