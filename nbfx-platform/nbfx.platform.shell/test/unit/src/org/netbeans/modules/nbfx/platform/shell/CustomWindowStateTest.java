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
import java.util.Map;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.DockSide;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.layout.PaneRole;
import org.netbeans.api.nbfx.layout.SlotId;
import org.netbeans.api.nbfx.layout.SplitOrientation;
import org.netbeans.api.nbfx.shell.SessionState;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowState;
import org.netbeans.modules.nbfx.platform.shell.AppState.CustomWindowState;
import org.netbeans.modules.nbfx.platform.shell.AppState.WindowBounds;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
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
    public void roundTripsSafeOptionsAndOpaqueContentPayload() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-payload-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.payload");
            Map<String, String> payload = Map.of("selection", "alpha\tbeta\nγ", "empty", "",
                    "large", "x".repeat(20000));
            CustomWindowState state = new CustomWindowState(id, false,
                    new WindowBounds(10, 20, 800, 600, false), true,
                    "presentation", "", WindowDecoration.UNDECORATED,
                    WindowClosePolicy.HIDE, false, payload);
            WindowId other = WindowId.of("product:window.payload-title");
            CustomWindowState titled = new CustomWindowState(other, true,
                    new WindowBounds(0, 0, 400, 300, false), false,
                    null, "Inspector\tπ", null, null, null, Map.of());

            appState.saveCustomWindows(List.of(state, titled));
            String canonical = "custom.window." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(id.value().getBytes(StandardCharsets.UTF_8)) + ".session";
            String padded = "custom.window." + Base64.getUrlEncoder()
                    .encodeToString(id.value().getBytes(StandardCharsets.UTF_8)) + ".session";
            prefs.put(padded, prefs.get(canonical, ""));

            assertEquals(state, appState.customWindowState(id));
            assertEquals("", appState.customWindowState(id).title());
            assertEquals(titled, appState.customWindowState(other));
            assertEquals(List.of(state, titled), appState.customWindowStates());
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void longIdentityUsesBoundedKeysAndChunkedPayload() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-long-id-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:" + "a".repeat(34));
            CustomWindowState state = new CustomWindowState(id, false,
                    new WindowBounds(0, 0, 400, 300, false), true,
                    null, null, null, null, null, Map.of("large", "x".repeat(33000)));

            appState.saveCustomWindows(List.of(state));

            assertEquals(state, appState.customWindowState(id));
            for (String key : prefs.keys()) {
                assertTrue("preference key exceeds platform limit: " + key,
                        key.length() <= Preferences.MAX_KEY_LENGTH);
            }
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void roundTripsCustomWindowLayout() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-layout-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.layout");
            LayoutNode layout = new LayoutNode.Split(SplitOrientation.HORIZONTAL, List.of(
                    new LayoutNode.Group(DockGroupId.of("product:left")),
                    new LayoutNode.Slot(SlotId.of("product:slot"), PaneRole.of("product:area"), DockSide.BOTTOM)),
                    List.of(0.5d));
            CustomWindowState state = new CustomWindowState(id, true,
                    new WindowBounds(10, 20, 800, 600, false), true,
                    "presentation", "Inspector", WindowDecoration.NATIVE,
                    WindowClosePolicy.HIDE, true, Map.of("k", "v"), layout);

            appState.saveCustomWindows(List.of(state));

            CustomWindowState restored = appState.customWindowState(id);
            assertEquals(layout, restored.layout());
            assertEquals(state.contentState(), restored.contentState());
            assertEquals(state.title(), restored.title());
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void layoutAndPayloadSurviveManyGenerations() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-generations-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.generations");
            LayoutNode layout = new LayoutNode.Group(DockGroupId.of("product:g"));
            for (int i = 0; i < 12; i++) {
                appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, true,
                        new AppState.WindowBounds(0, 0, 400, 300, false), true,
                        null, "T" + i, null, null, null, Map.of("k", "v" + i), layout)));
            }

            AppState.CustomWindowState restored = appState.customWindowState(id);
            assertEquals(layout, restored.layout());
            assertEquals(Map.of("k", "v11"), restored.contentState());
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void malformedLayoutFallsBackToNullButPreservesDescriptor() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-layout-bad-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.bad-layout");
            LayoutNode layout = new LayoutNode.Group(DockGroupId.of("product:g"));
            CustomWindowState state = new CustomWindowState(id, false,
                    new WindowBounds(0, 0, 400, 300, false), true,
                    null, "T", null, null, null, Map.of("k", "v"), layout);
            appState.saveCustomWindows(List.of(state));

            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(id.value().getBytes(StandardCharsets.UTF_8));
            String base = "custom.window." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(java.util.Arrays.copyOf(digest, 32));
            for (String key : prefs.keys()) {
                if (key.contains(".layout.")) {
                    prefs.put(key, "not-base64-xml");
                }
            }

            CustomWindowState restored = appState.customWindowState(id);
            assertNull(restored.layout());
            assertEquals(Map.of("k", "v"), restored.contentState());
            assertEquals("T", restored.title());
            assertFalse(restored.visible());
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new RuntimeException(ex);
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void twelveFieldDescriptorCompatLoadsWithoutLayout() throws Exception {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-12field-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.compat12");
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(id.value().getBytes(StandardCharsets.UTF_8));
            String key = "custom.window." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(java.util.Arrays.copyOf(digest, 32)) + ".session";
            prefs.put(key, "true\t1\t2\t300\t200\ttrue\tcHJlc2VudGF0aW9u\tVGl0bGU\tNATIVE\tHIDE\ttrue\t0:0");

            AppState.CustomWindowState restored = appState.customWindowState(id);

            assertNotNull(restored);
            assertNull(restored.layout());
            assertEquals("presentation", restored.profileId());
            assertEquals("Title", restored.title());
            assertEquals(Map.of(), restored.contentState());
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void layoutSidecarsAreRemovedWhenWindowRemoved() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-layout-remove-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.layout-remove");
            AppState.CustomWindowState state = new AppState.CustomWindowState(id, true,
                    new AppState.WindowBounds(0, 0, 400, 300, false), true,
                    null, "T", null, null, null, Map.of("k", "v"),
                    new LayoutNode.Group(DockGroupId.of("product:g")));
            appState.saveCustomWindows(List.of(state));
            assertTrue(java.util.Arrays.stream(prefs.keys()).anyMatch(k -> k.contains(".layout.")));

            appState.removeCustomWindowState(id);

            assertFalse(java.util.Arrays.stream(prefs.keys()).anyMatch(k -> k.contains(".layout.")));
            assertNull(appState.customWindowState(id));
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void oversizedLayoutDescriptorFallsBackToNull() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-layout-oversized-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.layout-oversized");
            AppState.CustomWindowState state = new AppState.CustomWindowState(id, true,
                    new AppState.WindowBounds(0, 0, 400, 300, false), true,
                    null, "T", null, null, null, Map.of("k", "v"),
                    new LayoutNode.Group(DockGroupId.of("product:g")));
            appState.saveCustomWindows(List.of(state));

            for (String key : prefs.keys()) {
                if (key.endsWith(".session")) {
                    String raw = prefs.get(key, "");
                    String[] fields = raw.split("\t", -1);
                    fields[12] = "999999";
                    prefs.put(key, String.join("\t", fields));
                }
            }

            AppState.CustomWindowState restored = appState.customWindowState(id);
            assertNull(restored.layout());
            assertEquals("T", restored.title());
            assertEquals(Map.of("k", "v"), restored.contentState());
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void encodeFailureLayoutFallsBackToPreviousLayout() throws Exception {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-layout-encode-fail-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.layout-encode-fail");
            LayoutNode previousLayout = new LayoutNode.Group(DockGroupId.of("product:previous"));
            appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, true,
                    new AppState.WindowBounds(0, 0, 400, 300, false), true,
                    null, "T", null, null, null, Map.of("k", "v"), previousLayout)));

            LayoutNode tooDeep = deepGroup(257);
            appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, true,
                    new AppState.WindowBounds(1, 2, 400, 300, false), true,
                    null, "T2", null, null, null, Map.of("k", "v2"), tooDeep)));

            AppState.CustomWindowState restored = appState.customWindowState(id);
            assertEquals(previousLayout, restored.layout());
            assertEquals("T2", restored.title());
            assertEquals(Map.of("k", "v2"), restored.contentState());
        } finally {
            prefs.removeNode();
        }
    }

    private static LayoutNode deepGroup(int depth) {
        LayoutNode node = new LayoutNode.Group(DockGroupId.of("p:leaf"));
        for (int i = 0; i < depth; i++) {
            node = new LayoutNode.Split(SplitOrientation.HORIZONTAL, List.of(
                    new LayoutNode.Group(DockGroupId.of("p:g" + i)), node), List.of(0.5d));
        }
        return node;
    }

    @Test
    public void sessionEntryOverridesCustomWindowOptions() {
        WindowId id = WindowId.of("product:window.custom");
        LayoutNode layout = new LayoutNode.Group(DockGroupId.of("product:g"));
        AppState.CustomWindowState stored = new AppState.CustomWindowState(id, false,
                new AppState.WindowBounds(1, 2, 300, 200, false), false, "old", "Old",
                WindowDecoration.NATIVE, WindowClosePolicy.CLOSE_CONTENT, true,
                Map.of("k", "v"), layout);
        WindowState windowState = new WindowState(List.of(), 10, 20, 640, 480, false,
                Map.of(), "presentation");
        SessionState session = new SessionState(id, List.of(
                SessionWindowState.main(new WindowState(List.of(), Double.NaN, Double.NaN,
                        0, 0, false, Map.of())),
                new SessionWindowState(id, WindowKind.CUSTOM, windowState, true, "New",
                        WindowDecoration.UNDECORATED, WindowClosePolicy.HIDE, false, true)));

        AppState.CustomWindowState merged = DefaultWindowManager.applySession(stored, session);

        assertTrue(merged.visible());
        assertEquals(10d, merged.bounds().x(), 0.0d);
        assertEquals(640d, merged.bounds().width(), 0.0d);
        assertEquals("presentation", merged.profileId());
        assertEquals("New", merged.title());
        assertEquals(WindowDecoration.UNDECORATED, merged.decoration());
        assertEquals(WindowClosePolicy.HIDE, merged.closePolicy());
        assertEquals(Boolean.FALSE, merged.resizable());
        assertTrue(merged.rememberBounds());
        assertEquals(Map.of("k", "v"), merged.contentState());
        assertEquals(layout, merged.layout());
    }

    @Test
    public void preOptionsSessionEntryKeepsSidecarVisibility() {
        WindowId id = WindowId.of("product:window.pre-options");
        AppState.CustomWindowState stored = new AppState.CustomWindowState(id, false,
                new AppState.WindowBounds(1, 2, 300, 200, false), true);
        SessionState session = session(id, new SessionWindowState(id, WindowKind.CUSTOM,
                new WindowState(List.of(), 5, 6, 400, 300, false, Map.of())));

        AppState.CustomWindowState merged = DefaultWindowManager.applySession(stored, session);

        assertFalse(merged.visible());
        assertEquals(5d, merged.bounds().x(), 0.0d);
    }

    @Test
    public void infiniteSessionGeometryKeepsSidecarBounds() {
        WindowId id = WindowId.of("product:window.infinite");
        AppState.CustomWindowState stored = new AppState.CustomWindowState(id, true,
                new AppState.WindowBounds(1, 2, 300, 200, false), true);
        SessionState session = session(id, new SessionWindowState(id, WindowKind.CUSTOM,
                new WindowState(List.of(), 5, 6, Double.POSITIVE_INFINITY, 300, false, Map.of()),
                true, "T", null, null, true, true));

        AppState.CustomWindowState merged = DefaultWindowManager.applySession(stored, session);

        assertEquals(1d, merged.bounds().x(), 0.0d);
        assertEquals(300d, merged.bounds().width(), 0.0d);
    }

    @Test
    public void redockSessionClosePolicyKeepsSidecarPolicy() {
        WindowId id = WindowId.of("product:window.redock-session");
        AppState.CustomWindowState stored = new AppState.CustomWindowState(id, true,
                new AppState.WindowBounds(1, 2, 300, 200, false), true,
                null, null, null, WindowClosePolicy.HIDE, null, Map.of());
        SessionState session = session(id, new SessionWindowState(id, WindowKind.CUSTOM,
                new WindowState(List.of(), 5, 6, 400, 300, false, Map.of()),
                true, "T", null, WindowClosePolicy.REDOCK, true, true));

        AppState.CustomWindowState merged = DefaultWindowManager.applySession(stored, session);

        assertEquals(WindowClosePolicy.HIDE, merged.closePolicy());
    }

    private static SessionState session(WindowId id, SessionWindowState entry) {
        return new SessionState(id, List.of(
                SessionWindowState.main(new WindowState(List.of(), Double.NaN, Double.NaN,
                        0, 0, false, Map.of())), entry));
    }

    @Test
    public void missingSessionEntryKeepsCustomWindowState() {
        WindowId id = WindowId.of("product:window.custom-missing");
        AppState.CustomWindowState stored = new AppState.CustomWindowState(id, false,
                new AppState.WindowBounds(1, 2, 300, 200, false), true);

        assertSame(stored, DefaultWindowManager.applySession(stored, SessionState.empty()));
        assertSame(stored, DefaultWindowManager.applySession(stored, null));
    }

    @Test
    public void legacyDescriptorKeepsProductOwnedOptionDefaults() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-legacy-state-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.legacy-state");
            String key = "custom.window." + Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(id.value().getBytes(StandardCharsets.UTF_8)) + ".session";
            prefs.put(key, "false\t50\t60\t640\t480\ttrue");

            CustomWindowState state = appState.customWindowState(id);

            assertTrue(!state.visible());
            assertTrue(state.rememberBounds());
            assertNull(state.profileId());
            assertNull(state.title());
            assertNull(state.decoration());
            assertNull(state.closePolicy());
            assertNull(state.resizable());
            assertTrue(state.contentState().isEmpty());
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void oversizedPayloadFallbackKeepsCurrentMetadata() {
        WindowId id = WindowId.of("product:window.oversized");
        CustomWindowState previous = new CustomWindowState(id, true,
                new WindowBounds(1, 2, 300, 200, false), true,
                "presentation", "Old", WindowDecoration.NATIVE,
                WindowClosePolicy.HIDE, true, Map.of("selection", "old"));
        CustomWindowState current = new CustomWindowState(id, false,
                new WindowBounds(10, 20, 800, 600, false), false,
                null, "New", WindowDecoration.UNDECORATED,
                WindowClosePolicy.CLOSE_CONTENT, false, Map.of("selection", "new"));

        CustomWindowState safe = AppState.withSafePayload(current, previous);

        assertFalse(safe.visible());
        assertEquals(current.bounds(), safe.bounds());
        assertEquals(current.title(), safe.title());
        assertEquals(current.decoration(), safe.decoration());
        assertEquals(current.closePolicy(), safe.closePolicy());
        assertEquals(current.resizable(), safe.resizable());
        assertEquals(previous.contentState(), safe.contentState());
    }

    @Test
    public void snapshotReadFailuresAreNotSilentlyTreatedAsEmpty() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-read-failure-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.read-failure");
            appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, false,
                    new WindowBounds(0, 0, 400, 300, false), true,
                    null, null, null, null, null, Map.of("key", "value"),
                    new LayoutNode.Group(DockGroupId.of("product:g")))));
            for (String failingPart : List.of(".session", ".id", ".payload.", ".layout.")) {
                AppState unavailable = new AppState(new FailingPreferences(prefs, failingPart));
                assertThrows(failingPart, IllegalStateException.class, unavailable::customWindowStates);
            }
        } finally {
            prefs.removeNode();
        }
    }

    @Test
    public void invalidCustomRedockPolicyFallsBackToProductDefault() throws BackingStoreException {
        Preferences prefs = Preferences.userRoot().node("nbfx-custom-redock-" + System.nanoTime());
        try {
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.redock");
            CustomWindowState state = new CustomWindowState(id, true,
                    new WindowBounds(0, 0, 400, 300, false), true,
                    null, null, null, WindowClosePolicy.REDOCK, null, Map.of());
            assertNull(state.closePolicy());
            appState.saveCustomWindows(List.of(state));
            assertNull(appState.customWindowState(id).closePolicy());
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

    private static final class FailingPreferences extends AbstractPreferences {

        private final Preferences delegate;
        private final String failingPart;

        FailingPreferences(Preferences delegate, String failingPart) {
            super(null, "");
            this.delegate = delegate;
            this.failingPart = failingPart;
        }

        @Override
        public String get(String key, String def) {
            if (key.contains(failingPart)) {
                throw new IllegalStateException("injected read failure");
            }
            return delegate.get(key, def);
        }

        @Override
        protected void putSpi(String key, String value) {
            delegate.put(key, value);
        }

        @Override
        protected String getSpi(String key) {
            if (key.contains(failingPart)) {
                throw new IllegalStateException("injected read failure");
            }
            return delegate.get(key, null);
        }

        @Override
        protected void removeSpi(String key) {
            delegate.remove(key);
        }

        @Override
        protected void removeNodeSpi() throws BackingStoreException {
            delegate.removeNode();
        }

        @Override
        protected String[] keysSpi() throws BackingStoreException {
            return delegate.keys();
        }

        @Override
        protected String[] childrenNamesSpi() throws BackingStoreException {
            return delegate.childrenNames();
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            return (AbstractPreferences) delegate.node(name);
        }

        @Override
        protected void syncSpi() throws BackingStoreException {
            delegate.sync();
        }

        @Override
        protected void flushSpi() throws BackingStoreException {
            delegate.flush();
        }
    }
}
