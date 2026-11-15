/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.neoforge.gametest;

import com.hrznstudio.titanium.item.EnergyItem;
import com.hrznstudio.titanium.module.DeferredRegistryHelper;
import com.hrznstudio.titanium.registry.RegistryEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Test-only content and test registration: a block that only speaks the NeoForge energy capability (like another mod's
 * machine would), a Titanium {@link EnergyItem} registered through Titanium's own registry helper, and the game tests.
 */
@Mod(TitaniumGameTestMod.MOD_ID)
public class TitaniumGameTestMod {
    public static final String MOD_ID = "titanium_gametest";

    public static final int BUFFER_CAPACITY = 1000;
    public static final int BUFFER_MAX_INSERT = 100;

    public static final int BATTERY_CAPACITY = 1000;
    public static final int BATTERY_INPUT = 100;
    public static final int BATTERY_OUTPUT = 40;

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<Consumer<GameTestHelper>> TEST_FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, MOD_ID);

    public static final DeferredBlock<BufferBlock> BUFFER = BLOCKS.registerBlock("energy_buffer", BufferBlock::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BufferBlockEntity>> BUFFER_TYPE =
        BLOCK_ENTITIES.register("energy_buffer", () -> new BlockEntityType<>(BufferBlockEntity::new, BUFFER.get()));
    public static RegistryEntry<Item, EnergyItem> BATTERY;

    public TitaniumGameTestMod(IEventBus modBus) {
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        BATTERY = new DeferredRegistryHelper(MOD_ID).registerTyped(Registries.ITEM, "battery",
            () -> new EnergyItem("battery", BATTERY_CAPACITY, BATTERY_INPUT, BATTERY_OUTPUT, new Item.Properties()));

        Map<String, Consumer<GameTestHelper>> tests = new LinkedHashMap<>();
        TitaniumNeoForgeGameTests.collect(tests);
        tests.forEach((name, test) -> TEST_FUNCTIONS.register(name, () -> test));
        TEST_FUNCTIONS.register(modBus);

        modBus.addListener((RegisterCapabilitiesEvent event) ->
            event.registerBlockEntity(Capabilities.Energy.BLOCK, BUFFER_TYPE.get(), (blockEntity, side) -> blockEntity.energy));
        modBus.addListener((RegisterGameTestsEvent event) -> {
            Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("default"));
            for (String name : tests.keySet()) {
                ResourceKey<Consumer<GameTestHelper>> function = ResourceKey.create(Registries.TEST_FUNCTION, id(name));
                event.registerTest(id(name), new FunctionGameTestInstance(function, new TestData<>(environment, id("empty"), 100, 0, true)));
            }
        });
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    public static class BufferBlock extends Block implements EntityBlock {
        public BufferBlock(Properties properties) {
            super(properties);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new BufferBlockEntity(pos, state);
        }
    }

    public static class BufferBlockEntity extends BlockEntity {
        public final SimpleEnergyHandler energy = new SimpleEnergyHandler(BUFFER_CAPACITY, BUFFER_MAX_INSERT, BUFFER_MAX_INSERT);

        public BufferBlockEntity(BlockPos pos, BlockState state) {
            super(BUFFER_TYPE.get(), pos, state);
        }
    }
}
