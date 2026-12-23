package com.wanyeyouri.registry;

import com.wanyeyouri.WanYeYouRi;
import com.wanyeyouri.item.ChangShiMingZiSealItem;
import com.wanyeyouri.item.FalseWorldSealItem;
import com.wanyeyouri.item.NirvanaBladeItem;
import com.wanyeyouri.item.PoMiBladeItem;
import com.wanyeyouri.item.SanZhenMingZiSwordItem;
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

    /** 本命神通 · 常世明子：常世万法仙君姜明子本命神通，展开燃烧青焰墨树、元神剥离与跨六千年燃枝法宝投射。 */
    public static final DeferredItem<ChangShiMingZiSealItem> CHANG_SHI_MING_ZI = ITEMS.register("chang_shi_ming_zi",
            () -> new ChangShiMingZiSealItem(new Item.Properties()
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .stacksTo(1)));

    /** 三真明子剑（常世明子剑）：当世仅显宝塔剑柄与青云切面，跨三千年天降 92 格「万业尸仙的门钉」巨刃！ */
    public static final DeferredItem<SanZhenMingZiSwordItem> SAN_ZHEN_MING_ZI_JIAN = ITEMS.register("san_zhen_ming_zi_jian",
            () -> new SanZhenMingZiSwordItem(new Item.Properties()
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .stacksTo(1)
                    .attributes(SanZhenMingZiSwordItem.createBladeAttributes())));

    public static final Supplier<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup." + WanYeYouRi.MOD_ID))
            .icon(() -> new ItemStack(WAN_YE_YOU_RI.get()))
            .displayItems((parameters, output) -> {
                output.accept(WAN_YE_YOU_RI.get());
                output.accept(PO_MI_CHU_XIN.get());
                output.accept(FALSE_WORLD_BODY.get());
                output.accept(CHANG_SHI_MING_ZI.get());
                output.accept(SAN_ZHEN_MING_ZI_JIAN.get());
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

    public static Item changShiMingZi() {
        return CHANG_SHI_MING_ZI.get();
    }

    public static Item sanZhenMingZiJian() {
        return SAN_ZHEN_MING_ZI_JIAN.get();
    }

    static {
        assert Tiers.NETHERITE != null;
    }
}
