/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.fabric.clientgametest.mixin;

import com.hrznstudio.titanium.fabric.clientgametest.ClientGameTestIsolation;
import com.mojang.blaze3d.platform.Window;
import org.lwjgl.sdl.SDLHints;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the UI test window from taking over the PC while the tests run.
 */
@Mixin(Window.class)
public class WindowMixin {

    /**
     * The window opens without taking the focus from whatever the user is doing.
     */
    @Inject(method = "createWindow", at = @At("HEAD"))
    private void titanium_tests$dontActivateOnShow(CallbackInfoReturnable<Long> cir) {
        if (ClientGameTestIsolation.ACTIVE) {
            SDLHints.SDL_SetHint(SDLHints.SDL_HINT_WINDOW_ACTIVATE_WHEN_SHOWN, "0");
        }
    }

    /**
     * The cursor is never confined to the window (vanilla does that in exclusive fullscreen).
     */
    @Inject(method = "updateWindowMouseGrab", at = @At("HEAD"), cancellable = true)
    private void titanium_tests$neverConfineCursor(CallbackInfo ci) {
        if (ClientGameTestIsolation.ACTIVE) {
            ci.cancel();
        }
    }
}
