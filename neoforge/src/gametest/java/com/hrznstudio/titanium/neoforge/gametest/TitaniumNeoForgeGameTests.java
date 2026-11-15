/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.neoforge.gametest;

import com.hrznstudio.titanium._impl.creative.CreativeFEGeneratorBlock;
import com.hrznstudio.titanium._impl.test.MachineTestBlock;
import com.hrznstudio.titanium._impl.test.TestBlock;
import com.hrznstudio.titanium._impl.test.TwentyFourTestBlock;
import com.hrznstudio.titanium._impl.test.tile.MachineTestTile;
import com.hrznstudio.titanium.api.transfer.IEnergyStorage;
import com.hrznstudio.titanium.api.transfer.IFluidStorage;
import com.hrznstudio.titanium.api.transfer.IItemStorage;
import com.hrznstudio.titanium.attachment.StoredEnergyAttachment;
import com.hrznstudio.titanium.block.tile.ActiveTile;
import com.hrznstudio.titanium.component.energy.EnergyStorageComponent;
import com.hrznstudio.titanium.energy.EnergyStorageItemStack;
import com.hrznstudio.titanium.fluid.TitaniumFluidStack;
import com.hrznstudio.titanium.neoforge.gametest.TitaniumGameTestMod.BufferBlockEntity;
import com.hrznstudio.titanium.platform.Services;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Tests the bridges between Titanium's storages and the NeoForge capabilities (energy, items, fluids) in both
 * directions, including transaction rollback, and that drained energy items can be saved and synced.
 */
public final class TitaniumNeoForgeGameTests {
    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final BlockPos NEXT = POS.east();

    private TitaniumNeoForgeGameTests() {
    }

    static void collect(Map<String, Consumer<GameTestHelper>> tests) {
        tests.put("energy_inserts_into_titanium_tile", TitaniumNeoForgeGameTests::energyInsertsIntoTitaniumTile);
        tests.put("energy_extracts_from_titanium_tile", TitaniumNeoForgeGameTests::energyExtractsFromTitaniumTile);
        tests.put("aborted_transaction_restores_titanium_energy", TitaniumNeoForgeGameTests::abortedTransactionRestoresTitaniumEnergy);
        tests.put("titanium_pushes_energy_into_other_block", TitaniumNeoForgeGameTests::titaniumPushesEnergyIntoOtherBlock);
        tests.put("creative_generator_charges_other_block", TitaniumNeoForgeGameTests::creativeGeneratorChargesOtherBlock);
        tests.put("energy_item_through_capability", TitaniumNeoForgeGameTests::energyItemThroughCapability);
        tests.put("drained_energy_item_saves_and_syncs", TitaniumNeoForgeGameTests::drainedEnergyItemSavesAndSyncs);
        tests.put("items_insert_and_extract", TitaniumNeoForgeGameTests::itemsInsertAndExtract);
        tests.put("aborted_transaction_restores_titanium_items", TitaniumNeoForgeGameTests::abortedTransactionRestoresTitaniumItems);
        tests.put("titanium_moves_items_into_and_out_of_chest", TitaniumNeoForgeGameTests::titaniumMovesItemsIntoAndOutOfChest);
        tests.put("fluids_insert_and_extract", TitaniumNeoForgeGameTests::fluidsInsertAndExtract);
        tests.put("aborted_transaction_restores_titanium_fluids", TitaniumNeoForgeGameTests::abortedTransactionRestoresTitaniumFluids);
        tests.put("titanium_moves_fluids_into_and_out_of_cauldron", TitaniumNeoForgeGameTests::titaniumMovesFluidsIntoAndOutOfCauldron);
        tests.put("bucket_fills_and_drains_titanium_tank", TitaniumNeoForgeGameTests::bucketFillsAndDrainsTitaniumTank);
    }

    // Energy

    private static void energyInsertsIntoTitaniumTile(GameTestHelper helper) {
        EnergyStorageComponent<?> machine = placeMachine(helper);
        EnergyHandler tile = capability(helper, Capabilities.Energy.BLOCK, "energy");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(tile.insert(300, transaction), 300, "inserted energy");
            transaction.commit();
        }

        helper.assertValueEqual(machine.getEnergyStored(), 300, "Titanium tile energy");
        helper.succeed();
    }

    private static void energyExtractsFromTitaniumTile(GameTestHelper helper) {
        EnergyStorageComponent<?> machine = placeMachine(helper);
        machine.setEnergyStored(800);
        EnergyHandler tile = capability(helper, Capabilities.Energy.BLOCK, "energy");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(tile.extract(500, transaction), 500, "extracted energy");
            transaction.commit();
        }

        helper.assertValueEqual(machine.getEnergyStored(), 300, "Titanium tile energy");
        helper.succeed();
    }

    private static void abortedTransactionRestoresTitaniumEnergy(GameTestHelper helper) {
        EnergyStorageComponent<?> machine = placeMachine(helper);
        machine.setEnergyStored(1000);
        EnergyHandler tile = capability(helper, Capabilities.Energy.BLOCK, "energy");

        try (Transaction outer = Transaction.openRoot()) {
            helper.assertValueEqual(tile.insert(200, outer), 200, "inserted energy");
            try (Transaction nested = Transaction.open(outer)) {
                helper.assertValueEqual(tile.extract(700, nested), 700, "extracted energy");
                nested.commit();
            }
            helper.assertValueEqual(machine.getEnergyStored(), 500, "energy after the nested commit");
            // Closed without commit: everything is rolled back
        }

        helper.assertValueEqual(machine.getEnergyStored(), 1000, "energy after the abort");
        helper.assertValueEqual(tile.getAmountAsInt(), 1000, "capability view of the energy after the abort");
        helper.succeed();
    }

    private static void titaniumPushesEnergyIntoOtherBlock(GameTestHelper helper) {
        helper.setBlock(NEXT, TitaniumGameTestMod.BUFFER.get());
        BufferBlockEntity buffer = helper.getBlockEntity(NEXT, BufferBlockEntity.class);
        EnergyStorageComponent<?> source = new EnergyStorageComponent<>(1000, 0, 0);
        source.setEnergyStored(1000);

        int pushed = Services.TRANSFER.pushEnergy(helper.getLevel(), helper.absolutePos(NEXT), Direction.WEST, source, 250);

        // The buffer only accepts BUFFER_MAX_INSERT per operation
        helper.assertValueEqual(pushed, TitaniumGameTestMod.BUFFER_MAX_INSERT, "pushed energy");
        helper.assertValueEqual(source.getEnergyStored(), 1000 - TitaniumGameTestMod.BUFFER_MAX_INSERT, "Titanium source energy");
        helper.assertValueEqual(buffer.energy.getAmountAsInt(), TitaniumGameTestMod.BUFFER_MAX_INSERT, "buffer energy");
        helper.succeed();
    }

    private static void creativeGeneratorChargesOtherBlock(GameTestHelper helper) {
        helper.setBlock(POS, CreativeFEGeneratorBlock.INSTANCE.getBlock());
        helper.setBlock(NEXT, TitaniumGameTestMod.BUFFER.get());

        helper.succeedWhen(() -> helper.assertValueEqual(
            helper.getBlockEntity(NEXT, BufferBlockEntity.class).energy.getAmountAsInt(),
            TitaniumGameTestMod.BUFFER_CAPACITY, "buffer energy"));
    }

    private static void energyItemThroughCapability(GameTestHelper helper) {
        ItemStacksResourceHandler slot = new ItemStacksResourceHandler(NonNullList.of(ItemStack.EMPTY, new ItemStack(TitaniumGameTestMod.BATTERY.get())));
        EnergyHandler item = ItemAccess.forHandlerIndex(slot, 0).getCapability(Capabilities.Energy.ITEM);
        helper.assertTrue(item != null, "Titanium energy item has no energy capability");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(item.insert(150, transaction), TitaniumGameTestMod.BATTERY_INPUT, "inserted energy");
            transaction.commit();
        }
        helper.assertValueEqual(titaniumEnergy(slot), TitaniumGameTestMod.BATTERY_INPUT, "Titanium view after the insert");

        try (Transaction transaction = Transaction.openRoot()) {
            item.insert(50, transaction);
        }
        helper.assertValueEqual(titaniumEnergy(slot), TitaniumGameTestMod.BATTERY_INPUT, "Titanium view after the abort");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(item.extract(1000, transaction), TitaniumGameTestMod.BATTERY_OUTPUT, "extracted energy");
            transaction.commit();
        }
        helper.assertValueEqual(titaniumEnergy(slot), TitaniumGameTestMod.BATTERY_INPUT - TitaniumGameTestMod.BATTERY_OUTPUT, "Titanium view after the extract");
        helper.succeed();
    }

    private static void drainedEnergyItemSavesAndSyncs(GameTestHelper helper) {
        ItemStack stack = new ItemStack(TitaniumGameTestMod.BATTERY.get());
        stack.set(StoredEnergyAttachment.TYPE.get(), EnergyStorageItemStack.with(TitaniumGameTestMod.BATTERY.get(), 0));
        RegistryAccess registries = helper.getLevel().registryAccess();

        // Saving
        Tag saved = ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack)
            .getOrThrow(error -> new AssertionError("Saving a drained energy item failed: " + error));
        ItemStack loaded = ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), saved)
            .getOrThrow(error -> new AssertionError("Loading a drained energy item failed: " + error));
        helper.assertTrue(ItemStack.matches(stack, loaded), "Drained energy item changed when saved and loaded");

        // Syncing to clients
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            ItemStack.STREAM_CODEC.encode(buffer, stack);
            helper.assertTrue(ItemStack.matches(stack, ItemStack.STREAM_CODEC.decode(buffer)), "Drained energy item changed when synced");
        } finally {
            buffer.release();
        }

        // Items that only receive or only send energy have a zero rate
        StoredEnergyAttachment.CODEC.encodeStart(NbtOps.INSTANCE, new StoredEnergyAttachment(0, 1000, 100, 0))
            .getOrThrow(error -> new AssertionError("Saving an input only energy item failed: " + error));
        helper.succeed();
    }

    // Items

    private static void itemsInsertAndExtract(GameTestHelper helper) {
        IItemStorage titanium = placeItemTile(helper);
        ResourceHandler<ItemResource> tile = capability(helper, Capabilities.Item.BLOCK, "item");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(tile.insert(ItemResource.of(Items.IRON_INGOT), 20, transaction), 20, "inserted items");
            transaction.commit();
        }
        helper.assertValueEqual(count(titanium, Items.IRON_INGOT), 20, "iron after the insert");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(tile.extract(ItemResource.of(Items.IRON_INGOT), 15, transaction), 15, "extracted items");
            transaction.commit();
        }
        helper.assertValueEqual(count(titanium, Items.IRON_INGOT), 5, "iron after the extract");
        helper.succeed();
    }

    private static void abortedTransactionRestoresTitaniumItems(GameTestHelper helper) {
        IItemStorage titanium = placeItemTile(helper);
        titanium.getSlot(0).setStack(new ItemStack(Items.IRON_INGOT, 20));
        ResourceHandler<ItemResource> tile = capability(helper, Capabilities.Item.BLOCK, "item");

        try (Transaction outer = Transaction.openRoot()) {
            helper.assertValueEqual(tile.insert(ItemResource.of(Items.GOLD_INGOT), 8, outer), 8, "inserted gold");
            try (Transaction nested = Transaction.open(outer)) {
                helper.assertValueEqual(tile.extract(ItemResource.of(Items.IRON_INGOT), 20, nested), 20, "extracted iron");
                nested.commit();
            }
            helper.assertValueEqual(count(titanium, Items.IRON_INGOT), 0, "iron after the nested commit");
        }

        helper.assertValueEqual(count(titanium, Items.IRON_INGOT), 20, "iron after the abort");
        helper.assertValueEqual(count(titanium, Items.GOLD_INGOT), 0, "gold after the abort");
        helper.succeed();
    }

    private static void titaniumMovesItemsIntoAndOutOfChest(GameTestHelper helper) {
        IItemStorage titanium = placeItemTile(helper);
        titanium.getSlot(0).setStack(new ItemStack(Items.IRON_INGOT, 20));
        helper.setBlock(NEXT, Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(NEXT, ChestBlockEntity.class);

        helper.assertTrue(Services.TRANSFER.transferItems(helper.getLevel(), helper.absolutePos(NEXT), Direction.WEST, titanium, true, 8), "pushing into the chest failed");
        helper.assertValueEqual(chest.countItem(Items.IRON_INGOT), 8, "iron in the chest after the push");
        helper.assertValueEqual(count(titanium, Items.IRON_INGOT), 12, "iron in the Titanium tile after the push");

        helper.assertTrue(Services.TRANSFER.transferItems(helper.getLevel(), helper.absolutePos(NEXT), Direction.WEST, titanium, false, 5), "pulling from the chest failed");
        helper.assertValueEqual(chest.countItem(Items.IRON_INGOT), 3, "iron in the chest after the pull");
        helper.assertValueEqual(count(titanium, Items.IRON_INGOT), 17, "iron in the Titanium tile after the pull");
        helper.succeed();
    }

    // Fluids

    private static void fluidsInsertAndExtract(GameTestHelper helper) {
        IFluidStorage titanium = placeFluidTile(helper);
        ResourceHandler<FluidResource> tile = capability(helper, Capabilities.Fluid.BLOCK, "fluid");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(tile.insert(FluidResource.of(Fluids.WATER), 3000, transaction), 3000, "inserted water");
            transaction.commit();
        }
        assertTank(helper, titanium, 3000, "after the insert");

        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertValueEqual(tile.extract(FluidResource.of(Fluids.WATER), 1000, transaction), 1000, "extracted water");
            transaction.commit();
        }
        assertTank(helper, titanium, 2000, "after the extract");
        helper.succeed();
    }

    private static void abortedTransactionRestoresTitaniumFluids(GameTestHelper helper) {
        IFluidStorage titanium = placeFluidTile(helper);
        titanium.getTank(0).setFluid(new TitaniumFluidStack(Fluids.WATER, 3000));
        ResourceHandler<FluidResource> tile = capability(helper, Capabilities.Fluid.BLOCK, "fluid");

        try (Transaction outer = Transaction.openRoot()) {
            helper.assertValueEqual(tile.insert(FluidResource.of(Fluids.WATER), 1000, outer), 1000, "inserted water");
            try (Transaction nested = Transaction.open(outer)) {
                helper.assertValueEqual(tile.extract(FluidResource.of(Fluids.WATER), 4000, nested), 4000, "extracted water");
                nested.commit();
            }
            helper.assertValueEqual(titanium.getFluidInTank(0).getAmount(), 0, "water after the nested commit");
        }

        assertTank(helper, titanium, 3000, "after the abort");
        helper.succeed();
    }

    private static void titaniumMovesFluidsIntoAndOutOfCauldron(GameTestHelper helper) {
        IFluidStorage titanium = placeFluidTile(helper);
        titanium.getTank(0).setFluid(new TitaniumFluidStack(Fluids.WATER, 3000));
        helper.setBlock(NEXT, Blocks.CAULDRON);

        // A cauldron only takes whole buckets
        helper.assertTrue(Services.TRANSFER.transferFluids(helper.getLevel(), helper.absolutePos(NEXT), Direction.WEST, titanium, true, 1000), "pushing into the cauldron failed");
        helper.assertBlockPresent(Blocks.WATER_CAULDRON, NEXT);
        assertTank(helper, titanium, 2000, "after the push");

        helper.assertTrue(Services.TRANSFER.transferFluids(helper.getLevel(), helper.absolutePos(NEXT), Direction.WEST, titanium, false, 1000), "pulling from the cauldron failed");
        helper.assertBlockPresent(Blocks.CAULDRON, NEXT);
        assertTank(helper, titanium, 3000, "after the pull");
        helper.succeed();
    }

    /**
     * What clicking a tank in a GUI with a bucket on the cursor does: the client checks that the bucket can be emptied
     * into the tank, then the server moves the fluid between the cursor and the tank.
     */
    private static void bucketFillsAndDrainsTitaniumTank(GameTestHelper helper) {
        IFluidStorage titanium = placeFluidTile(helper);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);

        helper.assertTrue(Services.TRANSFER.isFluidContainer(new ItemStack(Items.WATER_BUCKET)), "A water bucket isn't a fluid container");
        helper.assertValueEqual(Services.TRANSFER.simulateTransferWithStack(new ItemStack(Items.WATER_BUCKET), titanium, true, 1000), 1000, "simulated water from the bucket");
        helper.assertValueEqual(titanium.getFluidInTank(0).getAmount(), 0, "water after the simulation");

        player.containerMenu.setCarried(new ItemStack(Items.WATER_BUCKET));
        helper.assertValueEqual(Services.TRANSFER.transferWithCarried(player, titanium, true, 1000, false), 1000, "water from the carried bucket");
        assertTank(helper, titanium, 1000, "after emptying the bucket");
        helper.assertTrue(player.containerMenu.getCarried().is(Items.BUCKET), "The carried item is " + player.containerMenu.getCarried() + " instead of an empty bucket");

        helper.assertValueEqual(Services.TRANSFER.simulateTransferWithStack(new ItemStack(Items.BUCKET), titanium, false, 1000), 1000, "simulated water into the bucket");
        helper.assertValueEqual(Services.TRANSFER.transferWithCarried(player, titanium, false, 1000, false), 1000, "water into the carried bucket");
        assertTank(helper, titanium, 0, "after filling the bucket");
        helper.assertTrue(player.containerMenu.getCarried().is(Items.WATER_BUCKET), "The carried item is " + player.containerMenu.getCarried() + " instead of a water bucket");

        // The tank bundle slot of machines: the item in the slot is swapped for the emptied or filled one
        ItemStack emptied = Services.TRANSFER.exchangeFluidWithItem(new ItemStack(Items.WATER_BUCKET), titanium, true);
        helper.assertTrue(emptied.is(Items.BUCKET), "Exchanging a water bucket gave " + emptied + " instead of an empty bucket");
        assertTank(helper, titanium, 1000, "after exchanging a water bucket");
        ItemStack filled = Services.TRANSFER.exchangeFluidWithItem(new ItemStack(Items.BUCKET), titanium, true);
        helper.assertTrue(filled.is(Items.WATER_BUCKET), "Exchanging an empty bucket gave " + filled + " instead of a water bucket");
        assertTank(helper, titanium, 0, "after exchanging an empty bucket");
        helper.succeed();
    }

    // Helpers

    private static EnergyStorageComponent<?> placeMachine(GameTestHelper helper) {
        helper.setBlock(POS, MachineTestBlock.TEST.getBlock());
        return helper.getBlockEntity(POS, MachineTestTile.class).getEnergyStorage();
    }

    private static IItemStorage placeItemTile(GameTestHelper helper) {
        helper.setBlock(POS, TwentyFourTestBlock.TEST.getBlock());
        IItemStorage storage = helper.getBlockEntity(POS, ActiveTile.class).getItemHandler(Direction.UP);
        helper.assertTrue(storage != null, "The test tile has no item storage on top");
        return storage;
    }

    private static IFluidStorage placeFluidTile(GameTestHelper helper) {
        helper.setBlock(POS, TestBlock.TEST.getBlock());
        IFluidStorage storage = helper.getBlockEntity(POS, ActiveTile.class).getFluidHandler(Direction.UP);
        helper.assertTrue(storage != null && storage.getTanks() > 0, "The test tile has no fluid tank");
        return storage;
    }

    private static <T> T capability(GameTestHelper helper, net.neoforged.neoforge.capabilities.BlockCapability<T, Direction> capability, String what) {
        T handler = helper.getLevel().getCapability(capability, helper.absolutePos(POS), Direction.UP);
        helper.assertTrue(handler != null, "No " + what + " capability on the Titanium tile");
        return handler;
    }

    private static int titaniumEnergy(ItemStacksResourceHandler slot) {
        ItemStack stack = slot.getResource(0).toStack(slot.getAmountAsInt(0));
        return TitaniumGameTestMod.BATTERY.get().getEnergyStorage(stack).map(IEnergyStorage::getEnergyStored).orElse(-1);
    }

    private static int count(IItemStorage storage, Item item) {
        int count = 0;
        for (int i = 0; i < storage.getSlots(); i++) {
            ItemStack stack = storage.getStackInSlot(i);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static void assertTank(GameTestHelper helper, IFluidStorage storage, int amount, String when) {
        TitaniumFluidStack fluid = storage.getFluidInTank(0);
        helper.assertValueEqual(fluid.getAmount(), amount, "water in the Titanium tank " + when);
        if (amount > 0) helper.assertTrue(fluid.is(Fluids.WATER), "The Titanium tank holds " + fluid.getFluid() + " " + when);
    }
}
