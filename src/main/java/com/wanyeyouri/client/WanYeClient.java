package com.wanyeyouri.client;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeItems;
import com.wanyeyouri.registry.WanYeParticles;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * 客户端接线：挂接万业有日、破迷除信剑与三真明子剑（常世明子剑）自定义 3D 渲染器与快捷键。
 */
@EventBusSubscriber(modid = WanYeYouRi.MOD_ID, value = Dist.CLIENT)
public final class WanYeClient {
    /** 地形破坏模式切换热键（默认 V）。 */
    public static final KeyMapping TOGGLE_TERRAIN_KEY = new KeyMapping(
            "key.wanyeyouri.toggle_terrain",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.wanyeyouri");

    /** 斩过去（溯往视界）切换热键（默认 G）。 */
    public static final KeyMapping TOGGLE_PAST_KEY = new KeyMapping(
            "key.wanyeyouri.toggle_past",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.wanyeyouri");

    /** 三界同观 · 三界同斩切换热键（默认 N）。 */
    public static final KeyMapping TOGGLE_TRIREALM_KEY = new KeyMapping(
            "key.wanyeyouri.toggle_trirealm",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            "key.categories.wanyeyouri");

    /** 三界同观鼠标点选秒传键（默认 Left Alt，按住或鼠标中键释放光标点选左右世界秒传！）。 */
    public static final KeyMapping TRIREALM_CURSOR_KEY = new KeyMapping(
            "key.wanyeyouri.trirealm_cursor",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_ALT,
            "key.categories.wanyeyouri");

    /** 「假世真界预取身」步入假世 / 兑现预取未来热键（默认 H）。 */
    public static final KeyMapping TOGGLE_FALSE_WORLD_KEY = new KeyMapping(
            "key.wanyeyouri.toggle_false_world",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.wanyeyouri");

    /** 现世「预取未来」/ 假世「撤回真界锚点」热键（默认 J）。 */
    public static final KeyMapping PREFETCH_EXTRACT_KEY = new KeyMapping(
            "key.wanyeyouri.prefetch_extract",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J,
            "key.categories.wanyeyouri");

    /** 切换「万业有日」3 阶全威力巨剑形态热键（默认 B：常态 → 15 格巨刃 → 36 格通天巨剑）。 */
    public static final KeyMapping CYCLE_POWER_SCALE_KEY = new KeyMapping(
            "key.wanyeyouri.cycle_power_scale",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.wanyeyouri");

    /** 常世万法仙君 · 展开/收拢「本命神通 · 常世明子」青焰神树与元神剥离热键（默认 K）。 */
    public static final KeyMapping TOGGLE_MINGZI_KEY = new KeyMapping(
            "key.wanyeyouri.toggle_mingzi",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.categories.wanyeyouri");

    /** 常世万法仙君 · 「燃枝借法 · 跨六千年时间线投射」热键（默认 M：把法宝挂上燃烧枝桠，点化破碗为仙器！）。 */
    public static final KeyMapping MINGZI_PROJECT_KEY = new KeyMapping(
            "key.wanyeyouri.mingzi_project",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_M,
            "key.categories.wanyeyouri");

    private WanYeClient() {
    }

    @SubscribeEvent
    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_TERRAIN_KEY);
        event.register(TOGGLE_PAST_KEY);
        event.register(TOGGLE_TRIREALM_KEY);
        event.register(TRIREALM_CURSOR_KEY);
        event.register(TOGGLE_FALSE_WORLD_KEY);
        event.register(PREFETCH_EXTRACT_KEY);
        event.register(CYCLE_POWER_SCALE_KEY);
        event.register(TOGGLE_MINGZI_KEY);
        event.register(MINGZI_PROJECT_KEY);
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        WanYeNetworking.setClientHandler(NirvanaWorldEffects::onPayload);
        WanYeNetworking.setTemporalHandler(TemporalEchoRenderer::onPayload);
        WanYeNetworking.setTriRealmHandler(TriRealmViewportRenderer::onPayload);
        WanYeNetworking.setFalseWorldHandler(PrefetchBodyRenderer::onSyncPayload);
        WanYeNetworking.setMingZiSyncHandler(ChangShiMingZiRenderer::onSyncPayload);
        WanYeNetworking.setMirageStrikeDispatcher(() -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) {
                NirvanaTargeter.dispatchMirageStrike(mc.player);
            }
        });
        WanYeNetworking.setPoMiRightSlashDispatcher(() -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) {
                NirvanaTargeter.dispatchPoMiRightSlash(mc.player);
            }
        });
        WanYeNetworking.setSealUseDispatcher(sneaking -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) {
                NirvanaTargeter.dispatchSealUse(mc.player, sneaking);
            }
        });
        WanYeNetworking.setMingZiSealUseDispatcher(sneaking -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) {
                NirvanaTargeter.dispatchMingZiSealUse(mc.player, sneaking);
            }
        });
        WanYeNetworking.setMingZiProjectDispatcher(() -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) {
                NirvanaTargeter.dispatchMingZiProject(mc.player);
            }
        });
        WanYeNetworking.setMingZiDeterrenceDispatcher(() -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) {
                NirvanaTargeter.dispatchMingZiDeterrence(mc.player);
            }
        });
        WanYeNetworking.setMingZiDoorNailDispatcher(usedTicks -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player != null) {
                NirvanaTargeter.dispatchMingZiDoorNail(mc.player);
            }
        });
    }

    @SubscribeEvent
    public static void registerClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return BladeItemRenderer.INSTANCE;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                                   ItemStack stack, float partialTick, float equipProcess,
                                                   float swingProcess) {
                return BladeFirstPersonAnimator.apply(pose, player, arm, stack, partialTick, equipProcess, swingProcess);
            }

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                return HumanoidModel.ArmPose.ITEM;
            }
        }, WanYeItems.WAN_YE_YOU_RI);

        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return PoMiBladeRenderer.INSTANCE;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                                   ItemStack stack, float partialTick, float equipProcess,
                                                   float swingProcess) {
                return PoMiFirstPersonAnimator.apply(pose, player, arm, stack, partialTick, equipProcess, swingProcess);
            }

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                return HumanoidModel.ArmPose.ITEM;
            }
        }, WanYeItems.PO_MI_CHU_XIN);

        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return SanZhenMingZiSwordRenderer.INSTANCE;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                                   ItemStack stack, float partialTick, float equipProcess,
                                                   float swingProcess) {
                return SanZhenMingZiSwordRenderer.applyFirstPersonTransform(
                        pose, player, arm, stack, partialTick, equipProcess, swingProcess);
            }

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                return HumanoidModel.ArmPose.ITEM;
            }
        }, WanYeItems.SAN_ZHEN_MING_ZI_JIAN);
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

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) {
        BladeShaders.onRegisterShaders(event);
    }

    @SubscribeEvent
    public static void onRenderFramePre(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre event) {
        BladeItemRenderer.clearFrameProbes();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        BladeItemRenderer.clearAllErrors();
        BladeScaleController.resetState();
        PrefetchBodyRenderer.clearAll();
        ChangShiMingZiRenderer.clearAll();
        PoMiFirstPersonAnimator.resetState();
    }
}
