/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.neoforge.clientgametest;

import com.hrznstudio.titanium._impl.test.MachineTestBlock;
import com.hrznstudio.titanium._impl.test.TestBlock;
import com.hrznstudio.titanium._impl.test.tile.TestTile;
import com.hrznstudio.titanium.api.client.AssetTypes;
import com.hrznstudio.titanium.api.client.IScreenAddon;
import com.hrznstudio.titanium.api.transfer.IFluidStorage;
import com.hrznstudio.titanium.block.tile.ActiveTile;
import com.hrznstudio.titanium.client.screen.addon.BasicScreenAddon;
import com.hrznstudio.titanium.client.screen.addon.StateButtonAddon;
import com.hrznstudio.titanium.client.screen.addon.TankScreenAddon;
import com.hrznstudio.titanium.client.screen.asset.IAssetProvider;
import com.hrznstudio.titanium.client.screen.container.BasicAddonScreen;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Opens Titanium GUIs in the real NeoForge client and clicks them like a player would. NeoForge has no client game test
 * API, so this test mod drives the game from its own thread: it creates a test world, right-clicks the blocks, and
 * sends mouse and key input through {@link net.minecraft.client.MouseHandler} and
 * {@link net.minecraft.client.KeyboardHandler}, the same entry points the window's input callbacks use (NeoForge's input
 * events included). Assertions check the server state. Screenshots are saved to {@code runs/clientGametest/screenshots}
 * for a visual check. The game exits with code 0 when every check passes, and 1 otherwise.
 */
@Mod(value = TitaniumNeoForgeGuiTest.MOD_ID, dist = Dist.CLIENT)
public class TitaniumNeoForgeGuiTest {
    public static final String MOD_ID = "titanium_client_gametest";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TICK_MILLIS = 50;
    private static final BlockPos POS = new BlockPos(0, 200, 2);

    public TitaniumNeoForgeGuiTest() {
        Thread thread = new Thread(TitaniumNeoForgeGuiTest::run, "Titanium GUI test");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run() {
        try {
            createWorld();
            testBlockGui();
            machineTestGui();
            LOGGER.info("Titanium GUI tests passed");
            onClient(() -> client().stop());
        } catch (Throwable throwable) {
            LOGGER.error("Titanium GUI tests failed", throwable);
            try {
                LOGGER.error("Open screen when failing: {}", compute(() -> String.valueOf(client().gui.screen())));
                screenshot("titanium_neoforge_failure");
                Thread.sleep(2000);
            } catch (Throwable ignored) {
                // Best effort, the failure itself is already logged
            }
            Runtime.getRuntime().halt(1);
        }
    }

    private static void createWorld() throws Exception {
        waitFor("the game to finish loading", 20 * 120, () -> {
            Minecraft client = Minecraft.getInstance();
            return client != null && compute(() -> client.gui.overlay() == null && client.gui.screen() != null);
        });
        onClient(() -> CreateWorldScreen.testWorld(client(), () -> {
        }));
        waitFor("the create world screen", 20 * 60, () -> compute(() -> client().gui.screen() instanceof CreateWorldScreen));
        onClient(() -> {
            try {
                Method create = CreateWorldScreen.class.getDeclaredMethod("onCreate");
                create.setAccessible(true);
                create.invoke(client().gui.screen());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Can't create the test world", e);
            }
        });
        // The test world uses the experimental "tests" data pack, which the game asks to confirm
        waitFor("the test world", 20 * 120, () -> {
            int[] yesButton = compute(() -> client().gui.screen() instanceof ConfirmScreen confirm ? yesButtonCenter(confirm) : null);
            if (yesButton != null) clickGui(yesButton);
            return compute(() -> client().player != null && client().level != null && client().gui.screen() == null);
        });

        // A small platform in the air, so the terrain of the test world doesn't matter
        command("gamemode survival @a");
        command("fill -3 199 -3 3 199 3 minecraft:stone");
        command("fill -3 200 -3 3 203 3 minecraft:air");
        command("tp @a 0.5 200 0.5 0 0");
        waitTicks(20);
    }

    /**
     * Left-clicking the tank with a water bucket fills it, and the button left of the background reacts without the
     * carried item being thrown out.
     */
    private static void testBlockGui() throws Exception {
        give(Items.WATER_BUCKET);
        openGui(TestBlock.TEST.getBlock());
        screenshot("titanium_neoforge_test_block_gui");

        pickUpFromPlayerInventory(Items.WATER_BUCKET);
        clickGui(onScreen(screen -> addonCenter(screen, TankScreenAddon.class, addon -> true)));
        waitFor("the tank to be filled", 100, () -> computeOnServer(server -> tankAmount(server) == 1000));
        waitTicks(5);
        assertNothingDropped("when filling the tank from the cursor");
        waitFor("the empty bucket on the cursor", 100, () -> compute(() -> withScreen(screen -> screen.getMenu().getCarried().is(Items.BUCKET))));

        clickGui(onScreen(screen -> addonCenter(screen, StateButtonAddon.class, addon -> addon.getPosX() < 0)));
        waitFor("the button state to change", 100, () -> computeOnServer(server -> testTileState(server) == 1));
        waitTicks(5);
        assertNothingDropped("when clicking the button outside of the background with an item on the cursor");

        closeGui();
    }

    /**
     * Items can be put into and taken out of the tank bundle slot, which is outside of the GUI background.
     */
    private static void machineTestGui() throws Exception {
        give(Items.BUCKET);
        openGui(MachineTestBlock.TEST.getBlock());
        screenshot("titanium_neoforge_machine_test_gui");

        // The tank bundle input: outside of the background and accepting buckets (unlike the augment slots next to it)
        int slotIndex = onScreen(screen -> {
            int backgroundWidth = IAssetProvider.getAsset(screen.getAssetProvider(), AssetTypes.BACKGROUND).getArea().width;
            return screen.getMenu().slots.stream()
                .filter(slot -> !(slot.container instanceof Inventory) && slot.x >= backgroundWidth && slot.mayPlace(new ItemStack(Items.BUCKET)))
                .min(Comparator.comparingInt(slot -> slot.y))
                .orElseThrow(() -> new AssertionError("No slot accepting buckets outside of the GUI background"))
                .index;
        });

        assertNothingDropped("before using the slot outside of the background");
        pickUpFromPlayerInventory(Items.BUCKET);
        clickGui(onScreen(screen -> slotCenter(screen, screen.getMenu().getSlot(slotIndex))));
        waitFor("the bucket in the slot", 100, () -> compute(() -> withScreen(screen -> screen.getMenu().getSlot(slotIndex).getItem().is(Items.BUCKET) && screen.getMenu().getCarried().isEmpty())));
        waitTicks(5);
        assertNothingDropped("while using the slot outside of the background");

        clickGui(onScreen(screen -> slotCenter(screen, screen.getMenu().getSlot(slotIndex))));
        waitFor("the bucket back on the cursor", 100, () -> compute(() -> withScreen(screen -> screen.getMenu().getCarried().is(Items.BUCKET))));

        closeGui();
    }

    // Player actions

    private static void openGui(Block block) throws Exception {
        runOnServer(server -> server.overworld().setBlockAndUpdate(POS, block.defaultBlockState()));
        waitTicks(5);
        onClient(() -> client().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(POS)));
        waitTicks(2);
        screenshot("titanium_neoforge_before_opening_" + BuiltInRegistries.BLOCK.getKey(block).getPath());
        onClient(() -> KeyMapping.click(client().options.keyUse.getKey()));
        waitFor("the Titanium GUI to open", 100, () -> compute(() -> client().gui.screen() instanceof BasicAddonScreen));
        waitTicks(5);
    }

    /**
     * Closes the GUI with Escape like a player, so the server closes the menu too and returns the carried item
     */
    private static void closeGui() throws Exception {
        onClient(() -> client().keyboardHandler.keyPress(client().getWindow().handle(), InputConstants.PRESS, new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)));
        onClient(() -> client().keyboardHandler.keyPress(client().getWindow().handle(), InputConstants.RELEASE, new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)));
        waitFor("the GUI to close", 100, () -> compute(() -> client().gui.screen() == null));
        waitTicks(5);
    }

    private static void pickUpFromPlayerInventory(Item item) throws Exception {
        clickGui(onScreen(screen -> slotCenter(screen, screen.getMenu().slots.stream()
            .filter(slot -> slot.container instanceof Inventory && slot.getItem().is(item))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No " + item + " in the player inventory")))));
        waitFor(item + " on the cursor", 100, () -> compute(() -> withScreen(screen -> screen.getMenu().getCarried().is(item))));
    }

    /**
     * Moves the cursor to the GUI position and left-clicks, converting GUI coordinates to window coordinates.
     */
    private static void clickGui(int[] guiPos) throws Exception {
        onClient(() -> {
            Minecraft client = client();
            long window = client.getWindow().handle();
            double scale = (double) client.getWindow().getScreenWidth() / client.getWindow().getGuiScaledWidth();
            MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
            client.mouseHandler.onMove(window, guiPos[0] * scale, guiPos[1] * scale, 0, 0);
            client.mouseHandler.onButton(window, left, InputConstants.PRESS);
            client.mouseHandler.onButton(window, left, InputConstants.RELEASE);
        });
        waitTicks(1);
    }

    /**
     * Puts the item in the main inventory, not the hotbar: right-clicking the block while holding a fluid container
     * would interact with its tank instead of opening the GUI.
     */
    private static void give(Item item) throws Exception {
        runOnServer(server -> player(server).getInventory().setItem(9, new ItemStack(item)));
    }

    private static void command(String command) throws Exception {
        runOnServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private static void screenshot(String name) throws Exception {
        onClient(() -> Screenshot.grab(client().gameDirectory, name + ".png", client().gameRenderer.mainRenderTarget(), 1, message -> {
        }));
    }

    // Checks

    private static void assertNothingDropped(String when) throws Exception {
        runOnServer(server -> {
            var dropped = server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(POS).inflate(8));
            if (!dropped.isEmpty()) {
                throw new AssertionError("Items were thrown out " + when + ": " + dropped.stream().map(entity -> entity.getItem().toString()).toList());
            }
        });
    }

    private static int tankAmount(MinecraftServer server) {
        BlockEntity blockEntity = server.overworld().getBlockEntity(POS);
        if (!(blockEntity instanceof ActiveTile<?> tile)) return -1;
        IFluidStorage storage = tile.getFluidHandler(null);
        return storage == null || storage.getTanks() == 0 ? -1 : storage.getFluidInTank(0).getAmount();
    }

    private static int testTileState(MinecraftServer server) {
        if (!(server.overworld().getBlockEntity(POS) instanceof TestTile tile)) return -1;
        try {
            Field state = TestTile.class.getDeclaredField("state");
            state.setAccessible(true);
            return state.getInt(tile);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Can't read the state of the test tile", e);
        }
    }

    // GUI positions

    private static int[] yesButtonCenter(ConfirmScreen screen) {
        try {
            Field field = ConfirmScreen.class.getDeclaredField("yesButton");
            field.setAccessible(true);
            Button button = (Button) field.get(screen);
            return button == null ? null : new int[]{button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2};
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Can't find the confirm button", e);
        }
    }

    private static int[] slotCenter(BasicAddonScreen screen, Slot slot) {
        return new int[]{screen.leftPos + slot.x + 8, screen.topPos + slot.y + 8};
    }

    private static <T extends BasicScreenAddon> int[] addonCenter(BasicAddonScreen screen, Class<T> type, Predicate<T> filter) {
        for (IScreenAddon addon : screen.getAddons()) {
            if (type.isInstance(addon) && filter.test(type.cast(addon))) {
                BasicScreenAddon basic = type.cast(addon);
                return new int[]{screen.leftPos + basic.getPosX() + basic.getXSize() / 2, screen.topPos + basic.getPosY() + basic.getYSize() / 2};
            }
        }
        throw new AssertionError("No " + type.getSimpleName() + " in the GUI");
    }

    private static <T> T onScreen(Function<BasicAddonScreen, T> function) throws Exception {
        return compute(() -> {
            if (!(client().gui.screen() instanceof BasicAddonScreen screen)) {
                throw new AssertionError("Expected a Titanium GUI to be open, found " + client().gui.screen());
            }
            return function.apply(screen);
        });
    }

    private static boolean withScreen(Predicate<BasicAddonScreen> predicate) {
        return client().gui.screen() instanceof BasicAddonScreen screen && predicate.test(screen);
    }

    // Threading: game state is only touched on the client and server threads

    private static Minecraft client() {
        return Minecraft.getInstance();
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void onClient(Runnable task) throws Exception {
        compute(() -> {
            task.run();
            return null;
        });
    }

    private static <T> T compute(Supplier<T> task) throws Exception {
        return client().submit(task).get(30, TimeUnit.SECONDS);
    }

    private static void runOnServer(java.util.function.Consumer<MinecraftServer> task) throws Exception {
        computeOnServer(server -> {
            task.accept(server);
            return null;
        });
    }

    private static <T> T computeOnServer(Function<MinecraftServer, T> task) throws Exception {
        MinecraftServer server = client().getSingleplayerServer();
        if (server == null) throw new AssertionError("No singleplayer server");
        return server.submit(() -> task.apply(server)).get(30, TimeUnit.SECONDS);
    }

    private static void waitTicks(int ticks) throws InterruptedException {
        Thread.sleep((long) ticks * TICK_MILLIS);
    }

    private static void waitFor(String what, int maxTicks, ThrowingBooleanSupplier condition) throws Exception {
        for (int tick = 0; tick < maxTicks; tick++) {
            if (condition.getAsBoolean()) return;
            waitTicks(1);
        }
        throw new AssertionError("Timed out waiting for " + what);
    }

    @FunctionalInterface
    private interface ThrowingBooleanSupplier {
        boolean getAsBoolean() throws Exception;
    }
}
