/*
 * This file is part of Titanium
 * Copyright (C) 2026, Horizon Studio <contact@hrznstudio.com>.
 *
 * This code is licensed under GNU Lesser General Public License v3.0, the full license text can be found in LICENSE.txt
 */

package com.hrznstudio.titanium.fabric.clientgametest;

/**
 * The mixins of the test mod ({@code mixin} package) only act during client game test runs, even though the test mod is only loaded by the
 * clientGametest run anyway.
 */
public final class ClientGameTestIsolation {
    public static final boolean ACTIVE = System.getProperty("fabric.client.gametest") != null;

    private ClientGameTestIsolation() {
    }
}
