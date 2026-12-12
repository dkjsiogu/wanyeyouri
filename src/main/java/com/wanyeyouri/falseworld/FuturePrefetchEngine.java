package com.wanyeyouri.falseworld;

import com.wanyeyouri.causal.CausalJournal;
import com.wanyeyouri.network.NirvanaEffectPayload;
import com.wanyeyouri.network.WanYeNetworking;
import com.wanyeyouri.registry.WanYeSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.ConcretePowderBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Advances the aimed world result or spends the player's existing resources on self recovery. */
public final class FuturePrefetchEngine {
    private static final double REACH = 10.0;
    private static final float SATURATION_PER_HP = 1.5F;
    private static final int MAX_FOOD = 20;

    private record Result(Vec3 pos, String message, float radius) {
    }

    private FuturePrefetchEngine() {
    }

    public static boolean prefetch(ServerPlayer player, Vec3 eye, Vec3 look) {
        ServerLevel level = player.serverLevel();
        Result result = player.isShiftKeyDown() ? null : prefetchWorld(level, player, eye, look.normalize());
        if (result == null) result = prefetchSelf(player);
        if (result == null) return false;

        Vec3 pos = result.pos();
        WanYeNetworking.broadcastNear(level, pos.x, pos.y, pos.z, 64, new NirvanaEffectPayload(
                NirvanaEffectPayload.TYPE_PREFETCH_WORLD_RIPPLE, player.getId(),
                pos.x, pos.y, pos.z, pos.x, pos.y, pos.z, result.radius(), 20.0F));
        level.playSound(null, pos.x, pos.y, pos.z, WanYeSounds.PREFETCH_EXTRACT.get(),
                SoundSource.PLAYERS, 0.9F, 1.1F);
        player.displayClientMessage(Component.literal("预取未来 · " + result.message())
                .withStyle(ChatFormatting.GREEN), true);
        return true;
    }

    @Nullable
    private static Result prefetchWorld(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look) {
        Vec3 end = eye.add(look.scale(REACH));
        BlockHitResult block = level.clip(new ClipContext(eye, end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        Vec3 stop = block.getLocation();
        double nearest = eye.distanceToSqr(stop);
        Entity aimed = null;
        AABB bounds = new AABB(eye, stop).inflate(1.0);
        for (Entity entity : level.getEntities(player, bounds,
                candidate -> candidate.isAlive() && (candidate.isPickable() || candidate instanceof PrimedTnt))) {
            AABB box = entity.getBoundingBox().inflate(entity.getPickRadius());
            Vec3 intersection = box.contains(eye) ? eye : box.clip(eye, stop).orElse(null);
            if (intersection == null || eye.distanceToSqr(intersection) > nearest) continue;
            nearest = eye.distanceToSqr(intersection);
            aimed = entity;
        }
        if (aimed != null) return prefetchEntity(player, aimed);
        if (block.getType() != HitResult.Type.BLOCK || !canChange(level, player, block.getBlockPos())) return null;
        return prefetchBlock(level, player, block.getBlockPos());
    }

    @Nullable
    private static Result prefetchEntity(ServerPlayer player, Entity entity) {
        ServerLevel level = player.serverLevel();
        if (!level.mayInteract(player, entity.blockPosition())) return null;
        String message;
        if (entity instanceof AgeableMob mob && mob.isBaby()) {
            mob.setAge(0);
            message = "幼体已长成";
        } else if (entity instanceof Sheep sheep && sheep.isSheared()) {
            sheep.setSheared(false);
            message = "羊毛已长回";
        } else if (entity instanceof Chicken chicken && !chicken.isChickenJockey()) {
            chicken.spawnAtLocation(Items.EGG);
            chicken.eggTime = 6000 + level.random.nextInt(6000);
            level.playSound(null, chicken, SoundEvents.CHICKEN_EGG, SoundSource.NEUTRAL, 1.0F, 1.0F);
            message = "鸡已产蛋";
        } else if (entity instanceof ZombieVillager villager && villager.isConverting()) {
            // Keep the original curing player and let the normal conversion hooks finish the cure.
            CompoundTag data = new CompoundTag();
            villager.addAdditionalSaveData(data);
            data.putInt("ConversionTime", 1);
            villager.readAdditionalSaveData(data);
            message = "僵尸村民即将治愈";
        } else if (entity instanceof PrimedTnt tnt && tnt.getFuse() > 1) {
            tnt.setFuse(1);
            message = "引信已燃尽";
        } else {
            return null;
        }
        return new Result(entity.position(), message, 2.5F);
    }

    @Nullable
    private static Result prefetchBlock(ServerLevel level, ServerPlayer player, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (isCrop(block)) return prefetchCrops(level, player, pos, state);
        if (block instanceof SaplingBlock sapling) {
            CausalJournal.recordBlockBeforeChange(level, pos, state);
            if (state.getValue(SaplingBlock.STAGE) == 0) {
                sapling.advanceTree(level, pos, state, level.random);
                state = level.getBlockState(pos);
            }
            if (state.is(sapling)) sapling.advanceTree(level, pos, state, level.random);
            return level.getBlockState(pos).is(sapling) ? null : at(pos, "树木已长成", 4.0F);
        }
        BlockEntity machine = level.getBlockEntity(pos);
        if (machine instanceof AbstractFurnaceBlockEntity furnace) {
            int count = smelt(level, furnace);
            return count > 0 ? at(pos, "熔炼完成 ×" + count, 2.5F) : null;
        }
        if (machine instanceof CampfireBlockEntity campfire) {
            int count = cookCampfire(level, pos, state, campfire);
            return count > 0 ? at(pos, "营火烹饪完成 ×" + count, 2.5F) : null;
        }
        if (machine instanceof BrewingStandBlockEntity stand) {
            return brew(level, pos, state, stand) ? at(pos, "酿造已完成", 2.5F) : null;
        }
        if (block instanceof WeatheringCopper) {
            int changed = 0;
            for (BlockPos cell : patch(pos)) {
                if (!canChange(level, player, cell)) continue;
                BlockState copper = level.getBlockState(cell);
                if (copper.getBlock() instanceof WeatheringCopper weathering) {
                    BlockState next = weathering.getNext(copper).orElse(copper);
                    if (next != copper && setBlockAndRecord(level, cell, next)) changed++;
                }
            }
            return changed > 0 ? at(pos, "铜块氧化推进 ×" + changed, 3.0F) : null;
        }
        if (block instanceof AmethystClusterBlock && !state.is(Blocks.AMETHYST_CLUSTER)) {
            return setBlockAndRecord(level, pos, Blocks.AMETHYST_CLUSTER.withPropertiesOf(state))
                    ? at(pos, "紫水晶已结簇", 2.5F) : null;
        }
        if (block instanceof BuddingAmethystBlock && growAmethyst(level, player, pos)) {
            return at(pos, "紫水晶已结簇", 2.5F);
        }
        if (state.is(Blocks.WET_SPONGE)) {
            return setBlockAndRecord(level, pos, Blocks.SPONGE.defaultBlockState())
                    ? at(pos, "海绵已干燥", 2.5F) : null;
        }
        if (block instanceof ConcretePowderBlock) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id.getPath().endsWith("_concrete_powder")) {
                ResourceLocation concreteId = id.withPath(path -> path.substring(0, path.length() - "_powder".length()));
                Block concrete = BuiltInRegistries.BLOCK.getOptional(concreteId).orElse(null);
                if (concrete != null && setBlockAndRecord(level, pos, concrete.defaultBlockState())) {
                    return at(pos, "混凝土已硬化", 2.5F);
                }
            }
        }
        return null;
    }

    private static boolean growAmethyst(ServerLevel level, ServerPlayer player, BlockPos pos) {
        BlockPos open = null;
        Direction face = null;
        for (Direction direction : Direction.values()) {
            BlockPos side = pos.relative(direction);
            if (!canChange(level, player, side)) continue;
            BlockState bud = level.getBlockState(side);
            if (bud.getBlock() instanceof AmethystClusterBlock
                    && bud.getValue(AmethystClusterBlock.FACING) == direction
                    && !bud.is(Blocks.AMETHYST_CLUSTER)) {
                return setBlockAndRecord(level, side, Blocks.AMETHYST_CLUSTER.withPropertiesOf(bud));
            }
            if (open == null && BuddingAmethystBlock.canClusterGrowAtState(bud)) {
                open = side;
                face = direction;
            }
        }
        return open != null && setBlockAndRecord(level, open, Blocks.AMETHYST_CLUSTER.defaultBlockState()
                .setValue(AmethystClusterBlock.FACING, face)
                .setValue(AmethystClusterBlock.WATERLOGGED, level.getBlockState(open).is(Blocks.WATER)));
    }

    private static boolean isCrop(Block block) {
        return block instanceof CropBlock || block instanceof NetherWartBlock || block instanceof SweetBerryBushBlock
                || block instanceof CocoaBlock || block instanceof PitcherCropBlock || block instanceof StemBlock
                || block instanceof SugarCaneBlock || block instanceof CactusBlock || block instanceof BambooStalkBlock
                || block instanceof BambooSaplingBlock;
    }

    @Nullable
    private static Result harvestExactCrop(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        Block crop = state.getBlock();
        if (crop == Blocks.SUGAR_CANE) {
            BlockPos base = columnBase(level, pos, crop);
            BlockPos top = base;
            while (level.getBlockState(top.above()).is(crop)) top = top.above();
            if (top.getY() - base.getY() < 2) return null;
            int harvested = harvestCane(level, player, List.of(pos));
            if (harvested <= 0) return null;
            give(player, level, pos, new ItemStack(Items.SUGAR, Math.max(1, (harvested + 1) / 2)));
            give(player, level, pos, new ItemStack(Items.PAPER, Math.max(1, harvested / 2)));
            return at(pos, "甘蔗预取为糖与纸", 3.5F);
        }
        if (!(crop instanceof CropBlock harvestCrop) || !harvestCrop.isMaxAge(state)) return null;
        Item product;
        String message;
        if (crop == Blocks.WHEAT) {
            product = Items.BREAD;
            message = "小麦预取为面包";
        } else if (crop == Blocks.POTATOES) {
            product = Items.BAKED_POTATO;
            message = "马铃薯预取为烤马铃薯";
        } else if (crop == Blocks.CARROTS) {
            product = Items.CARROT;
            message = "胡萝卜已丰收";
        } else if (crop == Blocks.BEETROOTS) {
            product = Items.BEETROOT_SOUP;
            message = "甜菜根预取为甜菜汤";
        } else {
            return null;
        }
        BlockState replacement = crop == Blocks.WHEAT ? Blocks.AIR.defaultBlockState()
                : harvestCrop.getStateForAge(0);
        if (!setBlockAndRecord(level, pos, replacement)) return null;
        int count = crop == Blocks.WHEAT || crop == Blocks.BEETROOTS ? 1
                : (crop == Blocks.CARROTS ? 3 : 1);
        give(player, level, pos, new ItemStack(product, count));
        return at(pos, message + " ×" + count, 3.5F);
    }

    @Nullable
    private static Result prefetchCrops(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState aimed) {
        if (aimed.getBlock() instanceof PitcherCropBlock
                && aimed.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            pos = pos.below();
        } else if (aimed.getBlock() instanceof SugarCaneBlock || aimed.getBlock() instanceof CactusBlock
                || aimed.getBlock() instanceof BambooStalkBlock) {
            pos = columnBase(level, pos, aimed.getBlock());
        }
        aimed = level.getBlockState(pos);
        Result exactHarvest = harvestExactCrop(level, player, pos, aimed);
        if (exactHarvest != null) return exactHarvest;
        List<BlockPos> cells = new ArrayList<>(9);
        for (BlockPos cell : patch(pos)) {
            if (canChange(level, player, cell)) cells.add(cell.immutable());
        }
        int grown = 0;
        for (BlockPos cell : cells) {
            BlockState crop = level.getBlockState(cell);
            if (matureCrop(level, player, cell, crop)) grown++;
        }
        if (grown > 0) return at(pos, "作物已成熟 ×" + grown, 3.5F);

        Block crop = aimed.getBlock();
        if (crop == Blocks.SUGAR_CANE) {
            int harvested = harvestCane(level, player, cells);
            if (harvested == 0) return null;
            give(player, level, pos, new ItemStack(Items.SUGAR, Math.max(1, (harvested + 1) / 2)));
            give(player, level, pos, new ItemStack(Items.PAPER, Math.max(1, harvested / 2)));
            return at(pos, "甘蔗预取为糖与纸", 3.5F);
        }
        Item product;
        String message;
        if (crop == Blocks.WHEAT) {
            product = Items.BREAD;
            message = "小麦预取为面包";
        } else if (crop == Blocks.POTATOES) {
            product = Items.BAKED_POTATO;
            message = "马铃薯预取为烤马铃薯";
        } else if (crop == Blocks.CARROTS) {
            product = Items.CARROT;
            message = "胡萝卜已丰收";
        } else if (crop == Blocks.BEETROOTS) {
            product = Items.BEETROOT_SOUP;
            message = "甜菜根预取为甜菜汤";
        } else {
            return null;
        }
        if (!(crop instanceof CropBlock harvestCrop) || !harvestCrop.isMaxAge(aimed)) return null;
        List<BlockPos> ripe = new ArrayList<>();
        for (BlockPos cell : cells) {
            BlockState state = level.getBlockState(cell);
            if (state.is(crop) && harvestCrop.isMaxAge(state)) ripe.add(cell);
        }
        int harvested = 0;
        BlockState replacement = crop == Blocks.WHEAT && ripe.size() == 1
                ? Blocks.AIR.defaultBlockState() : harvestCrop.getStateForAge(0);
        for (BlockPos cell : ripe) {
            if (setBlockAndRecord(level, cell, replacement)) harvested++;
        }
        if (harvested == 0) return null;
        int count = crop == Blocks.WHEAT || crop == Blocks.BEETROOTS ? (harvested + 1) / 2
                : (crop == Blocks.CARROTS ? harvested * 3 : harvested);
        give(player, level, pos, new ItemStack(product, count));
        return at(pos, message + " ×" + count, 3.5F);
    }

    private static boolean matureCrop(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock crop) {
            return !crop.isMaxAge(state) && setBlockAndRecord(level, pos, crop.getStateForAge(crop.getMaxAge()));
        }
        if (block instanceof NetherWartBlock || block instanceof SweetBerryBushBlock) {
            return state.getValue(BlockStateProperties.AGE_3) < 3
                    && setBlockAndRecord(level, pos, state.setValue(BlockStateProperties.AGE_3, 3));
        }
        if (block instanceof CocoaBlock) {
            return state.getValue(CocoaBlock.AGE) < 2 && setBlockAndRecord(level, pos, state.setValue(CocoaBlock.AGE, 2));
        }
        if (block instanceof PitcherCropBlock) {
            if (state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.LOWER
                    || state.getValue(PitcherCropBlock.AGE) >= PitcherCropBlock.MAX_AGE
                    || !canChange(level, player, pos.above())) return false;
            BlockState upper = level.getBlockState(pos.above());
            if (!upper.isAir() && !(upper.is(block)
                    && upper.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER)) return false;
            BlockState grown = state.setValue(PitcherCropBlock.AGE, PitcherCropBlock.MAX_AGE);
            if (!setBlockAndRecord(level, pos, grown, Block.UPDATE_CLIENTS)) return false;
            setBlockAndRecord(level, pos.above(), grown.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
            return true;
        }
        if (block instanceof StemBlock) {
            boolean grown = state.getValue(StemBlock.AGE) < 7
                    && setBlockAndRecord(level, pos, state.setValue(StemBlock.AGE, 7));
            if (state.is(Blocks.MELON_STEM) || state.is(Blocks.PUMPKIN_STEM)) {
                return bearFruit(level, player, pos, state.is(Blocks.MELON_STEM)) || grown;
            }
            return grown;
        }
        if (block instanceof SugarCaneBlock || block instanceof CactusBlock || block instanceof BambooStalkBlock
                || block instanceof BambooSaplingBlock) {
            return growColumn(level, player, pos, state);
        }
        return false;
    }

    private static boolean bearFruit(ServerLevel level, ServerPlayer player, BlockPos pos, boolean melon) {
        Block fruit = melon ? Blocks.MELON : Blocks.PUMPKIN;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos next = pos.relative(direction);
            if (canChange(level, player, next) && level.getBlockState(next).is(fruit)) return false;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos next = pos.relative(direction);
            if (!canChange(level, player, next) || !level.isEmptyBlock(next)) continue;
            if (!setBlockAndRecord(level, next, fruit.defaultBlockState())) continue;
            Block attached = melon ? Blocks.ATTACHED_MELON_STEM : Blocks.ATTACHED_PUMPKIN_STEM;
            setBlockAndRecord(level, pos, attached.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, direction));
            return true;
        }
        return false;
    }

    private static boolean growColumn(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        Block plant = state.getBlock();
        boolean bamboo = plant instanceof BambooStalkBlock || plant instanceof BambooSaplingBlock;
        int limit = bamboo ? 6 : 3;
        if (bamboo) plant = Blocks.BAMBOO;
        BlockPos base = columnBase(level, pos, plant);
        int height = 1;
        while (height < limit && level.getBlockState(base.above(height)).is(plant)) height++;
        BlockPos top = base.above(height - 1);
        if (height >= limit || !canChange(level, player, top) || !canChange(level, player, top.above())) return false;
        BlockState next = plant.defaultBlockState();
        boolean changed = false;
        if (state.getBlock() instanceof BambooSaplingBlock) {
            if (!level.isEmptyBlock(top.above())) return false;
            changed = setBlockAndRecord(level, top, next);
        }
        while (height < limit && canChange(level, player, top.above()) && level.isEmptyBlock(top.above())
                && next.canSurvive(level, top.above())) {
            BlockState grown = bamboo ? next.setValue(BambooStalkBlock.AGE, 1)
                    .setValue(BambooStalkBlock.LEAVES, height >= limit - 2 ? BambooLeaves.LARGE : BambooLeaves.NONE)
                    .setValue(BambooStalkBlock.STAGE, height == limit - 1 ? 1 : 0) : next;
            if (!setBlockAndRecord(level, top.above(), grown)) break;
            top = top.above();
            height++;
            changed = true;
        }
        return changed;
    }

    private static BlockPos columnBase(ServerLevel level, BlockPos pos, Block plant) {
        while (pos.getY() > level.getMinBuildHeight() && level.getBlockState(pos.below()).is(plant)) {
            pos = pos.below();
        }
        return pos;
    }

    private static int harvestCane(ServerLevel level, ServerPlayer player, List<BlockPos> cells) {
        int harvested = 0;
        for (BlockPos cell : cells) {
            if (!level.getBlockState(cell).is(Blocks.SUGAR_CANE)) continue;
            BlockPos base = columnBase(level, cell, Blocks.SUGAR_CANE);
            BlockPos top = base;
            while (level.getBlockState(top.above()).is(Blocks.SUGAR_CANE)) top = top.above();
            if (top.getY() - base.getY() < 2) continue;
            while (top.getY() > base.getY() && canChange(level, player, top)) {
                if (setBlockAndRecord(level, top, Blocks.AIR.defaultBlockState())) harvested++;
                top = top.below();
            }
        }
        return harvested;
    }

    private static int smelt(ServerLevel level, AbstractFurnaceBlockEntity furnace) {
        RecipeType<? extends AbstractCookingRecipe> type;
        if (furnace.getClass() == BlastFurnaceBlockEntity.class) type = RecipeType.BLASTING;
        else if (furnace.getClass() == SmokerBlockEntity.class) type = RecipeType.SMOKING;
        else if (furnace.getClass() == FurnaceBlockEntity.class) type = RecipeType.SMELTING;
        else return 0;
        ItemStack input = furnace.getItem(0);
        if (input.isEmpty()) return 0;
        SingleRecipeInput recipeInput = new SingleRecipeInput(input);
        RecipeHolder<? extends AbstractCookingRecipe> recipe = level.getRecipeManager()
                .getRecipeFor(type, recipeInput, level).orElse(null);
        if (recipe == null) return 0;
        ItemStack product = recipe.value().assemble(recipeInput, level.registryAccess());
        if (product.isEmpty() || !product.isItemEnabled(level.enabledFeatures())) return 0;
        ItemStack output = furnace.getItem(2);
        if (!output.isEmpty() && !ItemStack.isSameItemSameComponents(output, product)) return 0;
        int capacity = Math.min(furnace.getMaxStackSize(), product.getMaxStackSize()) - output.getCount();
        int cookTime = Math.max(1, recipe.value().getCookingTime());

        var registries = level.registryAccess();
        CompoundTag state = furnace.saveWithoutMetadata(registries);
        int burnLeft = Math.max(0, state.getInt("BurnTime"));
        int progress = Math.clamp(state.getInt("CookTime"), 0, cookTime - 1);
        ItemStack fuel = furnace.getItem(1);
        int fuelTicks = fuel.getBurnTime(type) / (type == RecipeType.SMELTING ? 1 : 2);
        long effectiveBurn = Math.max(0L, (long) burnLeft - 1L);
        long available = effectiveBurn + (long) fuel.getCount() * fuelTicks + progress;
        int count = (int) Math.min(Math.min(input.getCount(), capacity / product.getCount()), available / cookTime);
        if (count <= 0) return 0;
        long cost = (long) count * cookTime - progress;
        long fuelCost = Math.max(0, cost - effectiveBurn);
        int fuelUsed = fuelCost == 0 ? 0 : (int) ((fuelCost + fuelTicks - 1) / fuelTicks);

        ItemStack fuelRemainder = fuelUsed == 0 ? ItemStack.EMPTY : fuel.getCraftingRemainingItem();
        CausalJournal.recordBlockBeforeChange(level, furnace.getBlockPos(), level.getBlockState(furnace.getBlockPos()));
        boolean wetSponge = input.is(Blocks.WET_SPONGE.asItem());
        input.shrink(count);
        fuel.shrink(fuelUsed);
        int droppedRemainders = fuelUsed;
        if (!fuelRemainder.isEmpty() && fuel.isEmpty()) {
            furnace.setItem(1, fuelRemainder.copy());
            droppedRemainders--;
        }
        if (wetSponge && furnace.getItem(1).is(Items.BUCKET)) {
            ItemStack buckets = furnace.getItem(1);
            buckets.shrink(1);
            ItemStack water = new ItemStack(Items.WATER_BUCKET);
            if (buckets.isEmpty()) furnace.setItem(1, water);
            else drop(level, furnace.getBlockPos(), water);
        }
        if (output.isEmpty()) furnace.setItem(2, product.copyWithCount(count * product.getCount()));
        else output.grow(count * product.getCount());
        for (int i = 0; i < count; i++) furnace.setRecipeUsed(recipe);

        // The timing fields have no public setters. Round-trip the vanilla machine state after editing the slots.
        state = furnace.saveWithoutMetadata(registries);
        int remainingBurn = (int) (effectiveBurn + (long) fuelUsed * fuelTicks - cost);
        state.putInt("BurnTime", remainingBurn);
        state.putInt("CookTime", 0);
        state.putInt("CookTimeTotal", cookTime);
        furnace.loadWithComponents(state, registries);
        furnace.setChanged();
        BlockPos pos = furnace.getBlockPos();
        BlockState block = level.getBlockState(pos);
        if (block.hasProperty(BlockStateProperties.LIT)) {
            setBlockAndRecord(level, pos, block.setValue(BlockStateProperties.LIT, remainingBurn > 0));
        }
        for (int i = 0; i < droppedRemainders && !fuelRemainder.isEmpty(); i++) {
            drop(level, pos, fuelRemainder.copy());
        }
        return count;
    }

    private static int cookCampfire(ServerLevel level, BlockPos pos, BlockState state, CampfireBlockEntity campfire) {
        if (!state.hasProperty(BlockStateProperties.LIT) || !state.getValue(BlockStateProperties.LIT)) return 0;
        CausalJournal.recordBlockBeforeChange(level, pos, state);
        var items = campfire.getItems();
        int changed = 0;
        for (int i = 0; i < items.size(); i++) {
            ItemStack input = items.get(i);
            if (input.isEmpty()) continue;
            SingleRecipeInput recipeInput = new SingleRecipeInput(input);
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, recipeInput, level);
            if (recipe.isEmpty()) continue;
            ItemStack cooked = recipe.get().value().assemble(recipeInput, level.registryAccess());
            if (cooked.isEmpty() || !cooked.isItemEnabled(level.enabledFeatures())) continue;
            drop(level, pos, cooked);
            items.set(i, ItemStack.EMPTY);
            changed++;
        }
        if (changed > 0) {
            campfire.setChanged();
            level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
        }
        return changed;
    }

    private static boolean brew(ServerLevel level, BlockPos pos, BlockState state, BrewingStandBlockEntity stand) {
        var registries = level.registryAccess();
        CompoundTag data = stand.saveWithoutMetadata(registries);
        if (data.getShort("BrewTime") <= 0) return false;
        ItemStack ingredient = stand.getItem(3);
        if (!level.potionBrewing().isIngredient(ingredient)) return false;
        ItemStack[] bottles = new ItemStack[3];
        boolean canFinish = false;
        for (int i = 0; i < bottles.length; i++) {
            bottles[i] = stand.getItem(i).copy();
            canFinish |= !bottles[i].isEmpty() && level.potionBrewing().hasMix(bottles[i], ingredient);
        }
        if (!canFinish) return false;
        CausalJournal.recordBlockBeforeChange(level, pos, state);
        data.putShort("BrewTime", (short) 1);
        stand.loadWithComponents(data, registries);
        BrewingStandBlockEntity.serverTick(level, pos, state, stand);
        for (int i = 0; i < bottles.length; i++) {
            if (!ItemStack.matches(bottles[i], stand.getItem(i))) return true;
        }
        return false;
    }

    @Nullable
    private static Result prefetchSelf(ServerPlayer player) {
        List<String> results = new ArrayList<>();
        boolean cleared = player.isOnFire();
        if (cleared) player.clearFire();
        for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) cleared |= player.removeEffect(effect.getEffect());
        }
        if (cleared) results.add("越过负面状态终点");

        int eaten = prefetchFood(player);
        if (eaten > 0) results.add("进食 ×" + eaten);
        float beforeRegen = player.getHealth();
        prefetchRegeneration(player);
        if (player.getHealth() > beforeRegen) results.add("兑现生命恢复");
        float beforeNatural = player.getHealth();
        prefetchNaturalHealing(player);
        if (player.getHealth() > beforeNatural) results.add("兑现饱食回复");

        Set<Item> cooled = new HashSet<>();
        clearCooldown(player, player.getMainHandItem(), cooled);
        clearCooldown(player, player.getOffhandItem(), cooled);
        for (int i = 0; i < 9; i++) clearCooldown(player, player.getInventory().getItem(i), cooled);
        if (!cooled.isEmpty()) results.add("越过物品冷却 ×" + cooled.size());
        return results.isEmpty() ? null : new Result(player.position(), String.join(" · ", results), 2.0F);
    }

    private static int prefetchFood(ServerPlayer player) {
        FoodData data = player.getFoodData();
        if (!data.needsFood() && data.getSaturationLevel() >= 16.0F) return 0;
        List<ItemStack> candidates = new ArrayList<>();
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        addFoodCandidate(candidates, seen, player.getMainHandItem());
        addFoodCandidate(candidates, seen, player.getOffhandItem());
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            addFoodCandidate(candidates, seen, player.getInventory().getItem(i));
        }

        int hunger = data.getFoodLevel();
        float saturation = data.getSaturationLevel();
        int eaten = 0;
        List<ItemStack> remains = new ArrayList<>();
        for (ItemStack stack : candidates) {
            FoodProperties food = stack.getFoodProperties(player);
            if (food == null || stack.is(Items.ROTTEN_FLESH) || stack.is(Items.SPIDER_EYE)
                    || stack.is(Items.PUFFERFISH) || stack.is(Items.POISONOUS_POTATO) || stack.is(Items.CHICKEN)
                    || stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)
                    || stack.is(Items.CHORUS_FRUIT) || stack.is(Items.SUSPICIOUS_STEW)
                    || stack.is(Items.HONEY_BOTTLE) || stack.is(Items.MILK_BUCKET)
                    || food.effects().stream().anyMatch(effect -> !effect.effect().getEffect().value().isBeneficial())) {
                continue;
            }
            if (hunger >= MAX_FOOD
                    && !(player.getHealth() < player.getMaxHealth() && saturation < 16.0F)) {
                break;
            }
            int nutrition = Math.clamp(food.nutrition(), 0, MAX_FOOD);
            float saturationGain = food.saturation();
            if (!Float.isFinite(saturationGain) || saturationGain < 0) continue;
            int forHunger = nutrition == 0 ? 0 : (MAX_FOOD - hunger + nutrition - 1) / nutrition;
            int forSaturation = saturationGain == 0 ? 0 : (int) Math.ceil((MAX_FOOD - saturation) / saturationGain);
            int count = Math.min(Math.max(forHunger, forSaturation), player.isCreative() ? Integer.MAX_VALUE : stack.getCount());
            hunger = (int) Math.min(MAX_FOOD, hunger + (long) count * nutrition);
            saturation = Math.min(MAX_FOOD, saturation + count * saturationGain);
            if (count > 0 && !player.isCreative()) {
                stack.shrink(count);
                ItemStack remainder = food.usingConvertsTo().orElse(ItemStack.EMPTY);
                if (!remainder.isEmpty()) remains.add(remainder.copyWithCount(count * remainder.getCount()));
            }
            eaten += count;
            if (hunger == MAX_FOOD && saturation >= MAX_FOOD) break;
        }
        if (eaten == 0) return 0;
        data.setFoodLevel(hunger);
        data.setSaturation(Math.min(hunger, saturation));
        for (ItemStack remainder : remains) give(player, player.serverLevel(), player.blockPosition(), remainder);
        return eaten;
    }

    private static void addFoodCandidate(List<ItemStack> candidates, Set<ItemStack> seen, ItemStack stack) {
        if (!stack.isEmpty() && seen.add(stack)) candidates.add(stack);
    }

    private static void prefetchRegeneration(ServerPlayer player) {
        MobEffectInstance regen = player.getEffect(MobEffects.REGENERATION);
        float missing = player.getMaxHealth() - player.getHealth();
        if (regen == null || missing <= 0) return;
        int interval = Math.max(1, 50 >> Math.min(30, regen.getAmplifier()));
        int available = regen.isInfiniteDuration() ? Integer.MAX_VALUE : regen.getDuration() / interval;
        float amount = Math.min(missing, available);
        if (amount <= 0) return;
        int cost = regen.isInfiniteDuration() ? 0 : (int) Math.ceil(amount) * interval;
        boolean updated = true;
        if (!regen.isInfiniteDuration()) {
            CompoundTag data = (CompoundTag) regen.save();
            CompoundTag remaining = advanceEffect(data, cost);
            if (remaining == null) {
                player.removeEffect(MobEffects.REGENERATION);
                updated = player.getEffect(MobEffects.REGENERATION) == null;
            } else {
                remaining.putString("id", data.getString("id"));
                MobEffectInstance next = MobEffectInstance.load(remaining);
                if (next == null) {
                    updated = false;
                } else {
                    player.forceAddEffect(next, null);
                    MobEffectInstance applied = player.getEffect(MobEffects.REGENERATION);
                    updated = applied != null && applied.getDuration() < regen.getDuration();
                }
            }
        }
        if (!updated) return;
        player.heal(amount);
    }

    @Nullable
    private static CompoundTag advanceEffect(CompoundTag effect, int ticks) {
        int duration = effect.getInt("duration");
        CompoundTag next = effect.contains("hidden_effect")
                ? advanceEffect(effect.getCompound("hidden_effect"), ticks) : null;
        if (duration >= 0 && duration <= ticks) return next;
        if (duration >= 0) effect.putInt("duration", duration - ticks);
        if (next == null) effect.remove("hidden_effect");
        else effect.put("hidden_effect", next);
        return effect;
    }

    private static void prefetchNaturalHealing(ServerPlayer player) {
        if (!player.serverLevel().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_NATURAL_REGENERATION)) return;
        FoodData food = player.getFoodData();
        float missing = player.getMaxHealth() - player.getHealth();
        if (missing <= 0 || food.getFoodLevel() < 18) return;
        float saturation = food.getSaturationLevel();
        float exhaustion = food.getExhaustionLevel() / 4.0F;
        int foodBudget = food.getFoodLevel() - 17;
        float amount = Math.min(missing, Math.max(0.0F, saturation - exhaustion + foodBudget * 4.0F) / SATURATION_PER_HP);
        player.heal(amount);
        float healed = missing - (player.getMaxHealth() - player.getHealth());
        if (healed <= 0) return;

        float cost = healed * SATURATION_PER_HP;
        food.setSaturation(Math.max(0, saturation - cost));
        if (cost > saturation) {
            int spent = Math.clamp((int) Math.ceil((cost - saturation) / 4.0F), 0, foodBudget);
            food.setFoodLevel(food.getFoodLevel() - spent);
        }
    }

    private static void clearCooldown(ServerPlayer player, ItemStack stack, Set<Item> cooled) {
        Item item = stack.getItem();
        if (!stack.isEmpty() && player.getCooldowns().isOnCooldown(item) && cooled.add(item)) {
            player.getCooldowns().removeCooldown(item);
        }
    }

    private static boolean canChange(ServerLevel level, ServerPlayer player, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.hasChunkAt(pos) && level.mayInteract(player, pos);
    }

    private static boolean setBlockAndRecord(ServerLevel level, BlockPos pos, BlockState next) {
        return setBlockAndRecord(level, pos, next, Block.UPDATE_ALL);
    }

    private static boolean setBlockAndRecord(ServerLevel level, BlockPos pos, BlockState next, int flags) {
        BlockState previous = level.getBlockState(pos);
        if (previous.equals(next)) return false;
        CausalJournal.recordBlockBeforeChange(level, pos, previous);
        return level.setBlock(pos, next, flags);
    }

    private static Iterable<BlockPos> patch(BlockPos center) {
        return BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1));
    }

    private static Result at(BlockPos pos, String message, float radius) {
        return new Result(Vec3.atCenterOf(pos), message, radius);
    }

    private static void drop(ServerLevel level, BlockPos pos, ItemStack stack) {
        Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
    }

    private static void give(ServerPlayer player, ServerLevel level, BlockPos pos, ItemStack stack) {
        while (!stack.isEmpty()) {
            ItemStack portion = stack.split(stack.getMaxStackSize());
            var inventory = player.getInventory();
            int mergeSlot = inventory.getSlotWithRemainingSpace(portion);
            boolean mergeFits = mergeSlot >= 0 && inventory.getItem(mergeSlot).getCount() + portion.getCount()
                    <= Math.min(inventory.getMaxStackSize(), portion.getMaxStackSize());
            if (!player.isCreative() || inventory.getFreeSlot() >= 0 || mergeFits) {
                inventory.add(portion);
            }
            if (!portion.isEmpty()) drop(level, pos, portion);
        }
    }
}
