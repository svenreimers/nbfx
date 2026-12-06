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
package org.netbeans.modules.nbfx.platform.workspace;

import org.netbeans.api.nbfx.shell.AreaState;
import org.netbeans.api.nbfx.shell.SessionState;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowSink;
import org.netbeans.api.nbfx.shell.WindowState;
import org.netbeans.api.nbfx.shell.WindowSystem;
import org.netbeans.api.nbfx.shell.WindowSystemListener;
import org.netbeans.api.nbfx.views.DockLocation;
import org.netbeans.api.nbfx.views.ViewRegistration.PersistenceType;
import org.netbeans.api.nbfx.views.ViewArea;
import org.netbeans.api.nbfx.views.ViewKind;
import org.netbeans.api.nbfx.views.ViewSpec;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * Exercises the window-system orchestration: the layer-derived defaults merged over the persisted
 * state, the start-up tab selection, the pruning of stale areas and views, the persistence round
 * trip and the lifecycle guards.
 *
 * @since 1.0
 */
public class FxWindowSystemTest {

    /** Records the applied states so the tests can assert on what the "shell" received. */
    private static final class RecordingSink implements WindowSink {
        final List<WindowState> applied = new CopyOnWriteArrayList<>();
        WindowState snapshotState = WindowState.empty();
        SessionState sessionSnapshot;
        boolean shown;
        boolean hidden;

        @Override
        public void apply(WindowState state) {
            applied.add(state);
        }

        @Override
        public WindowState snapshot() {
            return snapshotState;
        }

        @Override
        public SessionState snapshotSession() {
            return sessionSnapshot != null ? sessionSnapshot : WindowSink.super.snapshotSession();
        }

        @Override
        public void show() {
            shown = true;
        }

        @Override
        public void hide() {
            hidden = true;
        }
    }

    private static final class RecordingListener implements WindowSystemListener {
        final List<String> events = new CopyOnWriteArrayList<>();
        final Runnable onLoadStart;

        RecordingListener(Runnable onLoadStart) {
            this.onLoadStart = onLoadStart;
        }

        @Override
        public void loadStarted() {
            onLoadStart.run();
            events.add("loadStarted");
        }

        @Override
        public void loadCompleted() {
            events.add("loadCompleted");
        }

        @Override
        public void saveStarted() {
            events.add("saveStarted");
        }

        @Override
        public void saveCompleted() {
            events.add("saveCompleted");
        }
    }

    @Test
    public void firstLoadAppliesLayerDefaults() {
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER),
                reg("beta", 20, false, false, ViewArea.EXPLORER),
                reg("zeta", 5, true, true, ViewArea.EDITOR));
        RecordingSink sink = new RecordingSink();
        WindowSystem windowSystem = new DefaultWindowSystem(regs, newStore("firstLoad"), sink);

        windowSystem.init();
        windowSystem.load();

        WindowState applied = sink.applied.get(0);
        assertEquals(ViewArea.defaults().size(), applied.areas().size());
        assertEquals(List.of("alpha"), viewsOf(applied, "explorer"));
        assertEquals(List.of("zeta"), viewsOf(applied, "editor"));
        assertEquals(List.of(), viewsOf(applied, "output"));
        assertNull(activeOf(applied, "output"));
    }

    @Test
    public void persistedOverridesDefaultOrderAndGeometry() {
        ViewStateStore store = newStore("persistedOverrides");
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER),
                reg("beta", 20, false, false, ViewArea.EXPLORER));
        store.save(new WindowState(List.of(AreaState.docked("explorer", List.of("beta", "alpha"), "beta")),
                5, 6, 1200, 800, true, Map.of()));

        initAndLoad(new DefaultWindowSystem(regs, store, sink));

        WindowState applied = sink.applied.get(0);
        assertEquals(List.of("beta", "alpha"), viewsOf(applied, "explorer"));
        assertEquals("beta", activeOf(applied, "explorer"));
        assertEquals(5d, applied.x(), 0.0d);
        assertEquals(1200d, applied.width(), 0.0d);
        assertTrue(applied.maximized());
    }

    @Test
    public void staleViewsPrunedFromPersistedOrder() {
        ViewStateStore store = newStore("staleViews");
        store.save(new WindowState(List.of(AreaState.docked("explorer",
                List.of("ghost", "beta"), "ghost")), Double.NaN, Double.NaN, 0, 0, false, Map.of()));
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER),
                reg("beta", 20, false, false, ViewArea.EXPLORER));

        initAndLoad(new DefaultWindowSystem(regs, store, sink));

        WindowState applied = sink.applied.get(0);
        assertEquals(List.of("beta"), viewsOf(applied, "explorer"));
        assertEquals("beta", activeOf(applied, "explorer"));
    }

    @Test
    public void persistedAreaNotADefaultIsDropped() {
        ViewStateStore store = newStore("staleAreas");
        store.save(new WindowState(List.of(AreaState.docked("ghostArea", List.of("alpha"), "alpha")),
                Double.NaN, Double.NaN, 0, 0, false, Map.of()));
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));

        initAndLoad(new DefaultWindowSystem(regs, store, sink));

        WindowState applied = sink.applied.get(0);
        assertEquals(ViewArea.defaults().size(), applied.areas().size());
        assertNull(area(applied, "ghostArea"));
    }

    @Test
    public void neverPersistingViewIsNotAttachedNorRestored() {
        ViewStateStore store = newStore("never");
        store.save(new WindowState(List.of(AreaState.docked("explorer",
                List.of("hidden", "alpha"), "hidden")), Double.NaN, Double.NaN, 0, 0, false,
                Map.of("hidden", "payload", "alpha", "expanded")));
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("hidden", 5, true, false, ViewArea.EXPLORER, PersistenceType.NEVER),
                reg("alpha", 10, true, true, ViewArea.EXPLORER));

        initAndLoad(new DefaultWindowSystem(regs, store, sink));

        WindowState applied = sink.applied.get(0);
        assertEquals(List.of("alpha"), viewsOf(applied, "explorer"));
        assertEquals(Map.of("alpha", "expanded"), applied.viewState());
    }

    @Test
    public void savePersistsAndReloadRestores() {
        ViewStateStore store = newStore("roundtrip");
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem first = new DefaultWindowSystem(regs, store, sink);
        first.init();
        first.load();
        sink.snapshotState = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                10, 20, 1024, 768, false, Map.of("alpha", "expanded:path"));
        first.save();

        RecordingSink secondSink = new RecordingSink();
        initAndLoad(new DefaultWindowSystem(regs, store, secondSink));

        WindowState restored = secondSink.applied.get(0);
        assertEquals(List.of("alpha"), viewsOf(restored, "explorer"));
        assertEquals(10d, restored.x(), 0.0d);
        assertEquals(1024d, restored.width(), 0.0d);
        assertEquals(Map.of("alpha", "expanded:path"), restored.viewState());
    }

    @Test
    public void profileIdPersistsAndReloadRestores() {
        ViewStateStore store = newStore("profile-id");
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem first = new DefaultWindowSystem(regs, store, sink);
        first.init();
        first.load();
        sink.snapshotState = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                10, 20, 1024, 768, false, Map.of(), "floating-editor");
        first.save();

        RecordingSink secondSink = new RecordingSink();
        initAndLoad(new DefaultWindowSystem(regs, store, secondSink));

        assertEquals("floating-editor", secondSink.applied.get(0).profileId());
    }

    @Test
    public void profileIdLoadsWithoutReadingWindowPayloads() {
        java.util.prefs.Preferences prefs = MemoryPreferences.root().node("test").node("profile-only");
        prefs.put("schema", "1");
        prefs.put("profile", "presentation");

        assertEquals("presentation", new ViewStateStore(prefs).loadProfileId().orElseThrow());
    }

    @Test
    public void missingProfileKeyLoadsAsNoProfile() {
        ViewStateStore store = newStore("profile-absent");
        // The pre-profile constructor writes no profile key.
        store.save(new WindowState(List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                Double.NaN, Double.NaN, 0, 0, false, Map.of()));
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));

        initAndLoad(new DefaultWindowSystem(regs, store, sink));

        assertNull(sink.applied.get(0).profileId());
    }

    @Test
    public void malformedProfileKeyLoadsAsNoProfile() {
        java.util.prefs.Preferences prefs = MemoryPreferences.root().node("test").node("profile-malformed");
        prefs.put("schema", "1");
        prefs.put("profile", "not an atomic token");

        ViewStateStore store = new ViewStateStore(prefs);
        assertNull(store.load().orElseThrow().profileId());
        assertNull(store.loadProfileId().orElse(null));
    }

    @Test
    public void corruptPartialStateFallsBackToDefaults() {
        ViewStateStore store = newStore("corrupt");
        store.save(new WindowState(List.of(), 0, 0, 0, 0, false, Map.of()));
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));

        initAndLoad(new DefaultWindowSystem(regs, store, sink));

        WindowState applied = sink.applied.get(0);
        assertEquals(List.of("alpha"), viewsOf(applied, "explorer"));
        assertTrue(Double.isNaN(applied.width()));
        assertFalse(applied.maximized());
    }

    @Test
    public void sessionRoundTripsMultipleWindows() {
        ViewStateStore store = newStore("session-roundtrip");
        WindowState main = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                10, 20, 1024, 768, false, Map.of("alpha", "expanded"), "presentation");
        WindowState floating = new WindowState(
                List.of(new AreaState("editor", List.of("beta"), "beta",
                        30, 40, 600, 400, true)),
                30, 40, 600, 400, false, Map.of(), null);
        WindowId floatingId = WindowId.of("product:window.floating");
        SessionState session = new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, floating)));

        store.saveSession(session);

        SessionState loaded = store.loadSession().orElseThrow();
        assertEquals(session, loaded);
        assertEquals("nbfx:window.main", loaded.main().orElseThrow().id().value());
        assertEquals(floatingId, loaded.activeWindowId());
    }

    @Test
    public void sessionRoundTripsSafeWindowOptions() {
        ViewStateStore store = newStore("session-options");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        WindowState floating = new WindowState(List.of(), 5, 6, 500, 400, false, Map.of());
        SessionWindowState detached = new SessionWindowState(floatingId, WindowKind.FLOATING,
                floating, false, "Detached", WindowDecoration.NATIVE, WindowClosePolicy.HIDE,
                false, true);
        SessionState session = new SessionState(floatingId, List.of(
                SessionWindowState.main(main), detached));

        store.saveSession(session);

        assertEquals(session, store.loadSession().orElseThrow());
    }

    @Test
    public void schema2EntryWithoutOptionKeysUsesDefaults() {
        ViewStateStore store = newStore("session-options-absent");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, main))));
        clearOptionKeys("session-options-absent");

        SessionWindowState loaded = store.loadSession().orElseThrow().windows().stream()
                .filter(window -> window.id().equals(floatingId)).findFirst().orElseThrow();

        assertTrue(loaded.visible());
        assertNull(loaded.title());
        assertNull(loaded.decoration());
        assertNull(loaded.closePolicy());
        assertNull(loaded.resizable());
        assertNull(loaded.rememberBounds());
    }

    @Test
    public void malformedWindowOptionsFallBackToDefaults() {
        ViewStateStore store = newStore("session-options-malformed");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, main, false, "T",
                        WindowDecoration.NATIVE, WindowClosePolicy.HIDE, true, true))));
        java.util.prefs.Preferences window = windowNode("session-options-malformed");
        window.put("decoration", "junk");
        window.put("resizable", "maybe");

        SessionWindowState loaded = store.loadSession().orElseThrow().windows().stream()
                .filter(windowState -> windowState.id().equals(floatingId)).findFirst().orElseThrow();

        assertNull(loaded.decoration());
        assertNull(loaded.resizable());
        assertFalse(loaded.visible());
        assertEquals("T", loaded.title());
    }

    @Test
    public void oversizedTitleDoesNotAbortSession() {
        ViewStateStore store = newStore("session-title-long");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        String longTitle = "t".repeat(9000);
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, main, true, longTitle,
                        null, null, null, null))));

        SessionState loaded = store.loadSession().orElseThrow();
        assertEquals(2, loaded.windows().size());
        assertEquals(1024, loaded.windows().stream()
                .filter(window -> window.id().equals(floatingId)).findFirst().orElseThrow()
                .title().length());
    }

    private static void clearOptionKeys(String test) {
        java.util.prefs.Preferences windows = MemoryPreferences.root().node("test").node(test)
                .node("session").node("windows");
        try {
            for (String child : windows.childrenNames()) {
                java.util.prefs.Preferences node = windows.node(child);
                node.remove("visible");
                node.remove("title");
                node.remove("decoration");
                node.remove("closePolicy");
                node.remove("resizable");
                node.remove("rememberBounds");
            }
        } catch (java.util.prefs.BackingStoreException ex) {
            throw new AssertionError(ex);
        }
    }

    private static java.util.prefs.Preferences windowNode(String test) {
        java.util.prefs.Preferences windows = MemoryPreferences.root().node("test").node(test)
                .node("session").node("windows");
        try {
            for (String child : windows.childrenNames()) {
                java.util.prefs.Preferences node = windows.node(child);
                if ("product:window.floating".equals(node.get("id", null))) {
                    return node;
                }
            }
        } catch (java.util.prefs.BackingStoreException ex) {
            throw new AssertionError(ex);
        }
        throw new AssertionError("floating window node not found");
    }

    @Test
    public void legacyStateMigratesToVersionedSession() {
        java.util.prefs.Preferences prefs = MemoryPreferences.root().node("test").node("legacy-migration");
        prefs.put("schema", "1");
        prefs.putDouble("x", 5);
        prefs.putDouble("y", 6);
        prefs.putDouble("width", 1200);
        prefs.putDouble("height", 800);
        prefs.putBoolean("maximized", true);
        prefs.put("profile", "presentation");
        prefs.node("areas").node("explorer").put("order", "beta,alpha");
        prefs.node("areas").node("explorer").put("active", "beta");
        prefs.node("views").put("beta", "expanded");

        SessionState session = new ViewStateStore(prefs).loadSession().orElseThrow();

        assertEquals(1, session.windows().size());
        SessionWindowState main = session.main().orElseThrow();
        assertEquals(WindowKind.MAIN, main.kind());
        assertEquals(5d, main.state().x(), 0.0d);
        assertEquals(1200d, main.state().width(), 0.0d);
        assertEquals("presentation", main.state().profileId());
        assertEquals("2", prefs.get("schema", null));
        assertTrue(prefs.get("x", null) != null);
    }

    @Test
    public void corruptSessionFallsBackToRetainedLegacyBackup() {
        ViewStateStore store = newStore("corrupt-session");
        WindowState state = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                7, 8, 900, 700, false, Map.of());
        store.save(state);
        try {
            MemoryPreferences.root().node("test").node("corrupt-session")
                    .node("session").removeNode();
        } catch (java.util.prefs.BackingStoreException ex) {
            throw new AssertionError(ex);
        }

        WindowState loaded = store.load().orElseThrow();
        assertEquals(7d, loaded.x(), 0.0d);
        assertEquals(List.of("alpha"), viewsOf(loaded, "explorer"));
    }

    @Test
    public void missingActiveWindowFallsBackToMain() {
        ViewStateStore store = newStore("missing-active");
        WindowState main = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, main))));
        MemoryPreferences.root().node("test").node("missing-active")
                .put("session.active", "product:window.gone");

        SessionState loaded = store.loadSession().orElseThrow();

        assertEquals(SessionWindowState.MAIN_ID, loaded.activeWindowId());
    }

    @Test
    public void windowSinkDefaultSessionSnapshotWrapsMain() {
        RecordingSink sink = new RecordingSink();
        WindowState main = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                Double.NaN, Double.NaN, 0, 0, false, Map.of());
        sink.snapshotState = main;

        assertEquals(SessionState.of(main), sink.snapshotSession());
    }

    @Test
    public void savePreservesUnreportedDetachedSessionWindows() {
        ViewStateStore store = newStore("preserve-detached");
        WindowState main = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                1, 2, 800, 600, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        WindowState floating = new WindowState(
                List.of(new AreaState("editor", List.of("beta"), "beta",
                        30, 40, 500, 300, true)),
                30, 40, 500, 300, false, Map.of());
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, floating))));

        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        WindowState updatedMain = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                9, 10, 900, 700, false, Map.of());
        sink.snapshotState = updatedMain;

        windowSystem.save();
        windowSystem.save();

        SessionState saved = store.loadSession().orElseThrow();
        assertEquals(2, saved.windows().size());
        assertEquals(9d, saved.main().orElseThrow().state().x(), 0.0d);
        SessionWindowState savedFloating = saved.windows().stream()
                .filter(window -> window.id().equals(floatingId)).findFirst().orElseThrow();
        assertEquals(floating, savedFloating.state());
        assertEquals(floatingId, saved.activeWindowId());
    }

    @Test
    public void reportedWindowCloseIsNotResurrected() {
        ViewStateStore store = newStore("reported-close");
        WindowState main = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                1, 2, 800, 600, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        WindowState floating = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false,
                Map.of());
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, floating))));

        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        sink.sessionSnapshot = new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, floating)));
        windowSystem.save();

        sink.sessionSnapshot = SessionState.of(main);
        windowSystem.save();

        SessionState saved = store.loadSession().orElseThrow();
        assertEquals(1, saved.windows().size());
        assertTrue(saved.windows().stream().noneMatch(window -> window.id().equals(floatingId)));
    }

    @Test
    public void postRestoreBaselineMakesLaterAbsenceAuthoritative() {
        ViewStateStore store = newStore("post-restore-baseline");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        WindowState floating = new WindowState(List.of(), 5, 6, 500, 400, false, Map.of());
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, floating))));

        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        DefaultWindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        sink.sessionSnapshot = new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, floating)));
        windowSystem.captureSessionBaseline();

        sink.sessionSnapshot = SessionState.of(main);
        windowSystem.save();

        assertTrue(store.loadSession().orElseThrow().windows().stream()
                .noneMatch(window -> window.id().equals(floatingId)));
    }

    @Test
    public void emptyFirstReportDoesNotWipeStoredSession() {
        ViewStateStore store = newStore("empty-report");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, main))));

        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        sink.sessionSnapshot = SessionState.empty();

        windowSystem.save();

        assertEquals(2, store.loadSession().orElseThrow().windows().size());
    }

    @Test
    public void emptyFirstReportDoesNotWipeMainOnlySession() {
        ViewStateStore store = newStore("empty-report-main");
        WindowState main = new WindowState(
                List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                11, 12, 800, 600, false, Map.of());
        store.save(main);

        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        sink.sessionSnapshot = SessionState.empty();

        windowSystem.save();

        assertEquals(11d, store.load().orElseThrow().x(), 0.0d);
    }

    @Test
    public void emptyAfterReportIsAuthoritative() {
        ViewStateStore store = newStore("empty-after-report");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        store.save(main);

        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        sink.sessionSnapshot = SessionState.of(main);
        windowSystem.save();
        sink.sessionSnapshot = SessionState.empty();

        windowSystem.save();

        assertTrue(store.loadSession().orElseThrow().windows().isEmpty());
    }

    @Test
    public void resetThenSaveWritesMainOnly() {
        ViewStateStore store = newStore("reset-then-save");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());
        WindowId floatingId = WindowId.of("product:window.floating");
        store.saveSession(new SessionState(floatingId, List.of(
                SessionWindowState.main(main),
                new SessionWindowState(floatingId, WindowKind.FLOATING, main))));

        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER));
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        windowSystem.resetLayout();
        sink.snapshotState = main;

        windowSystem.save();

        SessionState saved = store.loadSession().orElseThrow();
        assertEquals(1, saved.windows().size());
        assertEquals(WindowKind.MAIN, saved.windows().get(0).kind());
    }

    @Test
    public void unsupportedSchemaSaveIsRefused() {
        java.util.prefs.Preferences prefs = MemoryPreferences.root().node("test")
                .node("future-save");
        prefs.put("schema", "99");
        prefs.node("session").node("windows").node("future").put("id", "future:window");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());

        new ViewStateStore(prefs).saveSession(SessionState.of(main));

        assertEquals("99", prefs.get("schema", null));
        assertEquals("future:window", prefs.node("session").node("windows")
                .node("future").get("id", null));
    }

    @Test
    public void unsupportedSchemaUsesLegacyBackupAndPreservesFutureState() {
        java.util.prefs.Preferences prefs = MemoryPreferences.root().node("test").node("future-schema");
        prefs.put("schema", "99");
        prefs.putDouble("x", 3);
        prefs.putDouble("width", 500);
        prefs.node("areas").node("explorer").put("order", "alpha");
        prefs.node("session").node("windows").node("future").put("id", "future:window");

        WindowState loaded = new ViewStateStore(prefs).load().orElseThrow();

        assertEquals(3d, loaded.x(), 0.0d);
        assertEquals(List.of("alpha"), viewsOf(loaded, "explorer"));
        assertEquals("99", prefs.get("schema", null));
        assertEquals("future:window", prefs.node("session").node("windows")
                .node("future").get("id", null));
    }

    @Test
    public void incompleteSessionFallsBackToLegacyBackup() {
        ViewStateStore store = newStore("incomplete-session");
        store.save(new WindowState(List.of(AreaState.docked("explorer", List.of("alpha"), "alpha")),
                7, 8, 900, 700, false, Map.of()));
        MemoryPreferences.root().node("test").node("incomplete-session")
                .remove("session.complete");

        WindowState loaded = store.load().orElseThrow();

        assertEquals(7d, loaded.x(), 0.0d);
        assertEquals(List.of("alpha"), viewsOf(loaded, "explorer"));
    }

    @Test
    public void sessionWithoutMainIsRejectedOnSave() {
        ViewStateStore store = newStore("no-main");
        WindowId floatingId = WindowId.of("product:window.floating");
        WindowState state = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false, Map.of());

        assertThrows(IllegalArgumentException.class, () -> store.saveSession(
                new SessionState(floatingId, List.of(
                        new SessionWindowState(floatingId, WindowKind.FLOATING, state)))));
    }

    @Test
    public void schema2ProfileLoadsWithoutRestoringAreas() {
        ViewStateStore store = newStore("schema2-profile");
        WindowState main = new WindowState(List.of(), Double.NaN, Double.NaN, 0, 0, false,
                Map.of(), "presentation");
        store.saveSession(new SessionState(SessionWindowState.MAIN_ID,
                List.of(SessionWindowState.main(main))));

        assertEquals("presentation", store.loadProfileId().orElseThrow());
    }

    @Test
    public void resetClearsPersistedAndAppliesDefaults() {
        ViewStateStore store = newStore("reset");
        store.save(new WindowState(List.of(AreaState.docked("explorer", List.of("beta"), "beta")),
                Double.NaN, Double.NaN, 0, 0, false, Map.of()));
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of(
                reg("alpha", 10, true, true, ViewArea.EXPLORER),
                reg("beta", 20, false, false, ViewArea.EXPLORER));
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        initAndLoad(windowSystem);
        assertEquals(List.of("beta"), viewsOf(sink.applied.get(0), "explorer"));

        windowSystem.resetLayout();

        assertFalse(store.hasState());
        assertEquals(List.of("alpha"), viewsOf(sink.applied.get(1), "explorer"));
    }

    @Test
    public void lifecycleGuards() {
        ViewStateStore store = newStore("guards");
        WindowSystem windowSystem = new DefaultWindowSystem(() -> List.of(), store, new RecordingSink());

        assertThrows(IllegalStateException.class, windowSystem::load);
        windowSystem.init();
        assertThrows(IllegalStateException.class, windowSystem::init);
        assertThrows(IllegalStateException.class, windowSystem::save);
        assertThrows(IllegalStateException.class, windowSystem::resetLayout);
        windowSystem.load();
        assertThrows(IllegalStateException.class, windowSystem::load);
        windowSystem.show();
        windowSystem.save();
        windowSystem.resetLayout();
        windowSystem.hide();
    }

    @Test
    public void listenerDiscoveredFromLookupIsNotified() {
        ViewStateStore store = newStore("listener-lookup");
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of();
        RecordingListener listener = new RecordingListener(() -> { });
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink,
                org.openide.util.lookup.Lookups.fixed(listener));
        windowSystem.init();
        windowSystem.load();
        windowSystem.save();

        assertEquals(List.of("loadStarted", "loadCompleted", "saveStarted", "saveCompleted"),
                listener.events);
    }

    @Test
    public void listenerNotifiedAroundLoadAndSave() {
        ViewStateStore store = newStore("listener");
        RecordingSink sink = new RecordingSink();
        Supplier<List<ViewSpec>> regs = () -> List.of();
        WindowSystem windowSystem = new DefaultWindowSystem(regs, store, sink);
        RecordingListener listener = new RecordingListener(() -> assertEquals(0, sink.applied.size()));
        windowSystem.addWindowSystemListener(listener);
        windowSystem.init();
        windowSystem.load();
        windowSystem.save();

        assertEquals(List.of("loadStarted", "loadCompleted", "saveStarted", "saveCompleted"), listener.events);
    }

    private static ViewStateStore newStore(String test) {
        return new ViewStateStore(MemoryPreferences.root().node("test").node(test));
    }

    private static void initAndLoad(WindowSystem windowSystem) {
        windowSystem.init();
        windowSystem.load();
    }

    private static ViewSpec reg(String id, int position,
            boolean openAtStartup, boolean navigator, ViewArea area) {
        return reg(id, position, openAtStartup, navigator, area, PersistenceType.ALWAYS);
    }

    private static ViewSpec reg(String id, int position,
            boolean openAtStartup, boolean navigator, ViewArea area, PersistenceType persistenceType) {
        return new ViewSpec(id, id, "", ViewKind.TOOL, position, navigator, area,
                openAtStartup, persistenceType);
    }

    private static List<String> viewsOf(WindowState state, String areaId) {
        return area(state, areaId).viewIds();
    }

    private static String activeOf(WindowState state, String areaId) {
        return area(state, areaId).activeViewId();
    }

    private static AreaState area(WindowState state, String areaId) {
        for (AreaState area : state.areas()) {
            if (area.areaId().equals(areaId)) {
                return area;
            }
        }
        return null;
    }
}