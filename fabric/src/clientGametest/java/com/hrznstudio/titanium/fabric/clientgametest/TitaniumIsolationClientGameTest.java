/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.fabric.clientgametest;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDLKeycode;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.sdl.SDLScancode;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_Event;

import java.lang.reflect.Field;
import java.util.function.Consumer;

/**
 * The UI tests can't be disturbed by, and don't disturb, the person using the PC meanwhile:
 * <ul>
 *     <li>the real keyboard and mouse don't reach the game (real input is simulated by pushing SDL events into SDL's
 *     queue, the same path events from the OS take), while the test's simulated input still works;</li>
 *     <li>the window never captures or confines the cursor, even in game where vanilla would;</li>
 *     <li>the sound engine is never started, so there's no sound at all.</li>
 * </ul>
 * The last parts come from the mixins of this test mod ({@code mixin} package).
 */
public class TitaniumIsolationClientGameTest implements FabricClientGameTest {

    private static final double CURSOR_X = 123.25;
    private static final double CURSOR_Y = 77.75;

    @Override
    public void runTest(ClientGameTestContext context) {
        context.runOnClient(client -> check(!soundEngineLoaded(client), "The sound engine was started on the title screen"));

        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 0");
            world.getServer().runCommand("execute as @p at @s run fill ~-1 ~ ~ ~1 ~2 ~8 minecraft:air");
            context.setScreen(() -> null);
            context.waitTicks(10);
            // Grabbing the mouse makes MouseHandler skip the next cursor move; use that up, so real mouse motion would
            // turn the camera if it got through
            context.getInput().moveCursor(1, 0);
            context.waitTicks(2);

            // In game, where vanilla captures the mouse: the game thinks it has it, but SDL never captured or confined it
            context.runOnClient(client -> {
                long handle = client.getWindow().handle();
                check(client.mouseHandler.isMouseGrabbed(), "The game didn't grab the mouse in game");
                check(!SDLMouse.SDL_GetWindowRelativeMouseMode(handle), "The window captured the mouse (relative mouse mode)");
                check(!SDLVideo.SDL_GetWindowMouseGrab(handle), "The window confined the cursor (mouse grab)");
                check(!soundEngineLoaded(client), "The sound engine was started in game");
            });

            // Real input in game: walking, the pause menu, turning, scrolling and pausing on focus loss are ignored
            PlayerState before = context.computeOnClient(PlayerState::of);
            context.runOnClient(client -> {
                int window = SDLVideo.SDL_GetWindowID(client.getWindow().handle());
                pushKey(window, SDLEvents.SDL_EVENT_KEY_DOWN, SDLScancode.SDL_SCANCODE_W, SDLKeycode.SDLK_W);
                pushKey(window, SDLEvents.SDL_EVENT_KEY_DOWN, SDLScancode.SDL_SCANCODE_ESCAPE, SDLKeycode.SDLK_ESCAPE);
                pushKey(window, SDLEvents.SDL_EVENT_KEY_UP, SDLScancode.SDL_SCANCODE_ESCAPE, SDLKeycode.SDLK_ESCAPE);
                push(SDLEvents.SDL_EVENT_MOUSE_MOTION, event -> event.motion().windowID(window).x(400).y(300).xrel(300).yrel(150));
                push(SDLEvents.SDL_EVENT_MOUSE_BUTTON_DOWN, event -> event.button().windowID(window).button((byte) SDLMouse.SDL_BUTTON_LEFT).down(true).clicks((byte) 1).x(400).y(300));
                push(SDLEvents.SDL_EVENT_MOUSE_WHEEL, event -> event.wheel().windowID(window).x(0).y(3).direction(SDLMouse.SDL_MOUSEWHEEL_NORMAL));
                push(SDLEvents.SDL_EVENT_WINDOW_FOCUS_LOST, event -> event.window().windowID(window));
            });
            context.waitTicks(10);
            context.runOnClient(client -> {
                check(!SDLEvents.SDL_HasEvents(SDLEvents.SDL_EVENT_KEY_DOWN, SDLEvents.SDL_EVENT_MOUSE_WHEEL), "The pushed input events weren't polled");
                check(!SDLEvents.SDL_HasEvents(SDLEvents.SDL_EVENT_WINDOW_FIRST, SDLEvents.SDL_EVENT_WINDOW_LAST), "The pushed window events weren't polled");
                check(client.gui.screen() == null, "Real input opened a screen: " + client.gui.screen());
                check(client.isWindowActive(), "The window lost focus from a real focus event");
                check(!client.options.keyUp.isDown(), "A real key press held the forward key");
                check(!client.mouseHandler.isLeftPressed(), "A real mouse click pressed the left mouse button");
                PlayerState after = PlayerState.of(client);
                check(after.position.distanceTo(before.position) < 0.01, "Real input moved the player from " + before.position + " to " + after.position);
                check(after.yRot == before.yRot && after.xRot == before.xRot, "Real mouse motion turned the camera");
                check(after.slot == before.slot, "Real scrolling changed the selected hotbar slot");
            });

            // Simulated input still works
            context.getInput().holdKeyFor(options -> options.keyUp, 10);
            context.waitTicks(2);
            PlayerState walked = context.computeOnClient(PlayerState::of);
            check(walked.position.distanceTo(before.position) > 0.5, "Holding the forward key with TestInput didn't move the player");

            // Resyncing the mouse position (window/GUI scale changes) keeps the simulated cursor position instead of
            // reading the real one
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(client -> client.gui.screen() instanceof PauseScreen);
            context.getInput().setCursorPos(CURSOR_X, CURSOR_Y);
            context.runOnClient(client -> {
                client.mouseHandler.resyncMousePosition();
                check(client.mouseHandler.xpos() == CURSOR_X && client.mouseHandler.ypos() == CURSOR_Y,
                    "Resyncing the mouse position replaced the simulated cursor position with " + client.mouseHandler.xpos() + ", " + client.mouseHandler.ypos());
            });
            context.setScreen(() -> null);
            context.waitTicks(2);
        }
    }

    private static boolean soundEngineLoaded(Minecraft client) {
        try {
            Field engineField = client.getSoundManager().getClass().getDeclaredField("soundEngine");
            engineField.setAccessible(true);
            Object engine = engineField.get(client.getSoundManager());
            Field loaded = engine.getClass().getDeclaredField("loaded");
            loaded.setAccessible(true);
            return loaded.getBoolean(engine);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Can't read the state of the sound engine", e);
        }
    }

    private static void pushKey(int window, int type, int scancode, int key) {
        push(type, event -> event.key().windowID(window).scancode(scancode).key(key).down(type == SDLEvents.SDL_EVENT_KEY_DOWN));
    }

    private static void push(int type, Consumer<SDL_Event> setup) {
        SDL_Event event = SDL_Event.calloc();
        try {
            event.type(type);
            setup.accept(event);
            check(SDLEvents.SDL_PushEvent(event), "Couldn't push an SDL event of type " + type);
        } finally {
            event.free();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record PlayerState(Vec3 position, float yRot, float xRot, int slot) {
        private static PlayerState of(Minecraft client) {
            return new PlayerState(client.player.position(), client.player.getYRot(), client.player.getXRot(), client.player.getInventory().getSelectedSlot());
        }
    }
}
