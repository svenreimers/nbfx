/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.platform.shell;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.junit.Test;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.modules.nbfx.platform.shell.AppState.CustomWindowState;
import org.netbeans.modules.nbfx.platform.shell.AppState.WindowBounds;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Custom-window session descriptors are live-window state, independent of legacy bounds. */
public class CustomWindowStateTest {

    @Test
    public void roundTripsAndPrunesClosedWindows() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-state-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId first = WindowId.of("product:window.first");
            WindowId second = WindowId.of("product:window.second");
            CustomWindowState hidden = new CustomWindowState(first, false,
                    new WindowBounds(50, 60, 640, 480, false), true);
            CustomWindowState visible = new CustomWindowState(second, true,
                    new WindowBounds(Double.NaN, Double.NaN, 800, 600, false), false);

            appState.saveCustomWindows(List.of(hidden, visible));

            assertEquals(hidden, appState.customWindowState(first));
            assertEquals(visible, appState.customWindowState(second));
            appState.saveCustomWindows(List.of(hidden));
            assertNull(appState.customWindowState(second));
            appState.removeCustomWindowState(first);
            assertNull(appState.customWindowState(first));
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void malformedFieldsFallBackWithoutLosingValidDescriptor() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-state-malformed-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.malformed");
            String key = "custom.window." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(id.value().getBytes(StandardCharsets.UTF_8)) + ".session";
            prefs.put(key, "not\ta\tvalid\tdescriptor");

            assertNull(appState.customWindowState(id));

            prefs.put(key, "maybe\tNaN\tNaN\t640\t480\ttrue");
            CustomWindowState state = appState.customWindowState(id);
            assertTrue("malformed visibility falls back to shown", state.visible());
            assertTrue(state.rememberBounds());
        } finally {
            prefs.removeNode();
        }
    }
}
