/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.fabric.clientgametest.mixin;

import com.hrznstudio.titanium.fabric.clientgametest.ClientGameTestIsolation;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No sound during the UI tests, title screen included: the sound library is never opened, so the engine stays
 * unloaded and every play() returns right away.
 */
@Mixin(SoundEngine.class)
public class SoundEngineMixin {

    @Inject(method = "loadLibrary", at = @At("HEAD"), cancellable = true)
    private void titanium_tests$noSound(CallbackInfo ci) {
        if (ClientGameTestIsolation.ACTIVE) {
            ci.cancel();
        }
    }
}
