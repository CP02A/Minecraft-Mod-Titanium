/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.fabric.clientgametest.mixin;

import com.hrznstudio.titanium.fabric.clientgametest.ClientGameTestIsolation;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the user's real mouse out of the UI tests. Fabric's client game test API already drops real key, text, mouse,
 * scroll, drop and focus events and cancels the SDL cursor grab/warp (InputConstants#grabMouse/releaseMouse), but
 * {@link MouseHandler#resyncMousePosition()} (window and GUI scale changes) still reads the real cursor position from
 * SDL and overwrites the simulated cursor position of the test.
 */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {

    @Inject(method = "resyncMousePosition", at = @At("HEAD"), cancellable = true)
    private void titanium_tests$ignoreRealCursorPosition(CallbackInfo ci) {
        if (ClientGameTestIsolation.ACTIVE) {
            ci.cancel();
        }
    }
}
