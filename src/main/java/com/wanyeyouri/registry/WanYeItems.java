package com.wanyeyouri.registry;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.FalseWorldSealItem;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.item.PoMiBladeItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.Tiers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** 物品与创造标签页注册。 */
public final class WanYeItems {
    private WanYeItems() {
    }

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(WanYeYouRi.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, WanYeYouRi.MOD_ID);

    /**
     * 万业有日涅磐无枝：重刃，基础 11 点伤害、1.0 攻速（净下界合金档再加重），稀有度史诗、抗火。
     * 美术交付的第一优先级是模型/贴图/发光，因此数值只做「拿在手上配得上这把巨刃」的量级。
     */
    public static final DeferredItem<NirvanaBladeItem> WAN_YE_YOU_RI = ITEMS.register("wan_ye_you_ri",
            () -> new NirvanaBladeItem(new Item.Properties()
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .stacksTo(1)
                    .attributes(NirvanaBladeItem.createBladeAttributes())));

    /** 破迷除信剑：高皓光以借宝术法炼制的三真万法剑，双轨机巧长柄、赤纹护格与随心延展的烈焰剑刃。 */
    public static final DeferredItem<PoMiBladeItem> PO_MI_CHU_XIN = ITEMS.register("po_mi_chu_xin",
            () -> new PoMiBladeItem(new Item.Properties()
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .stacksTo(1)
                    .attributes(PoMiBladeItem.createBladeAttributes())));

    /** 本命神通 · 假世真界预取身：常驻物品栏即可施展假世隔绝因果、预知轨迹与预取未来。 */
    public static final DeferredItem<FalseWorldSealItem> FALSE_WORLD_BODY = ITEMS.register("false_world_body",
            () -> new FalseWorldSealItem(new Item.Properties()
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .stacksTo(1)));

    public static final Supplier<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup." + WanYeYouRi.MOD_ID))
            .icon(() -> new ItemStack(WAN_YE_YOU_RI.get()))
            .displayItems((parameters, output) -> {
                output.accept(WAN_YE_YOU_RI.get());
                output.accept(PO_MI_CHU_XIN.get());
                output.accept(FALSE_WORLD_BODY.get());
            })
            .build());

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
        TABS.register(modEventBus);
    }

    /** 供验收驱动在无命令权限时直接取物品。 */
    public static Item blade() {
        return WAN_YE_YOU_RI.get();
    }

    public static Item poMiBlade() {
        return PO_MI_CHU_XIN.get();
    }

    public static Item falseWorldSeal() {
        return FALSE_WORLD_BODY.get();
    }

    static {
        // 触类加载一次，避免某些环境下 Tiers 静态初始化顺序造成属性为空。
        assert Tiers.NETHERITE != null;
    }
}
