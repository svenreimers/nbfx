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

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.WindowEvent;
import org.junit.Test;
import org.netbeans.api.nbfx.content.DockPlacement;
import org.netbeans.api.nbfx.content.TransferMode;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.shell.DockRequest;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.shell.SessionState;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellProfileHint;
import org.netbeans.api.nbfx.shell.ShellProfileRegistry;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.api.nbfx.shell.WindowState;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.api.nbfx.views.PaneKind;
import org.netbeans.api.nbfx.views.ViewContent;
import org.netbeans.modules.nbfx.platform.content.DefaultContentManager;
import org.netbeans.modules.nbfx.platform.workspace.DockTrees;
import org.netbeans.modules.nbfx.platform.workspace.WindowEnvironment;
import org.netbeans.modules.nbfx.platform.shell.AppState.Layout;
import org.netbeans.modules.nbfx.platform.shell.AppState.PaneLayout;
import org.netbeans.modules.nbfx.platform.shell.AppState.PaneLayout.FloatingOptions.RedockAnchor;
import org.netbeans.modules.nbfx.platform.shell.AppState.TabEntry;
import org.netbeans.modules.nbfx.platform.shell.AppState.TabKind;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.test.MockLookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Detached session panes restore as manager-owned floating windows. */
public class SessionRestorerTest {

    private static final class View implements ViewProvider {

        private final String id;
        private final String title;
        private final Lookup lookup;

        View() {
            this("conformance.removed-pane", "Removed Pane View");
        }

        View(String id, String title) {
            this(id, title, Lookup.EMPTY);
        }

        View(String id, String title, Lookup lookup) {
            this.id = id;
            this.title = title;
            this.lookup = lookup;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public String getTitle() {
            return title;
        }

        @Override
        public Node getView() {
            return new Region();
        }

        @Override
        public Lookup getLookup() {
            return lookup;
        }
    }

    private static final class TrackingChrome extends Region implements DisposableChrome {

        private int disposals;

        @Override
        public void dispose() {
            disposals++;
        }
    }

    private static final class Fixture {

        final NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
        final DefaultContentManager contentManager = new DefaultContentManager();
        final DefaultWindowManager manager;
        final DockRuntime runtime;
        final Preferences prefs;
        final AppState appState;

        Fixture() {
            this(null, null);
        }

        Fixture(Predicate<List<EditorDocument>> closeConfirmation) {
            this(closeConfirmation, null);
        }

        Fixture(Predicate<List<EditorDocument>> closeConfirmation, Supplier<Lookup> chromeLookup) {
            Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
            panes.put(PaneRole.MAIN.name(), main);
            Docking.create(new WindowComposition(List.of(), null), panes);
            runtime = Docking.runtime();
            manager = chromeLookup == null
                    ? closeConfirmation == null ? new DefaultWindowManager(contentManager)
                            : new DefaultWindowManager(contentManager, closeConfirmation)
                    : new DefaultWindowManager(contentManager, () -> List.of(), () -> null, null,
                            chromeLookup, closeConfirmation == null ? CloseConfirmation::confirmClose : closeConfirmation);
            runtime.setWindowManager(manager);
            prefs = Preferences.userRoot().node("nbfx-session-restorer-" + System.nanoTime());
            appState = new AppState(prefs);
        }

        ViewContent open(String id) {
            ViewContent content = new ViewContent(new View(id, id));
            contentManager.open(content);
            return content;
        }

        void close() {
            manager.windows().forEach(DockWindow::close);
            for (TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                if (pane instanceof NbfxTabPane nbfx && !nbfx.role().isPermanent()
                        && nbfx.role() != PaneRole.SLIDE) {
                    if (NbfxTabPane.isFloatingPane(nbfx)) {
                        NbfxTabPane.closeFloatingPane(nbfx, true, false);
                    }
                    NbfxTabPane.unregister(pane);
                }
            }
            NbfxTabPane.unregister(main);
            runtime.dispose();
            try {
                prefs.removeNode();
            } catch (BackingStoreException ex) {
                throw new AssertionError(ex);
            }
        }
    }

    @Test
    public void viewTabsMoveToTheDefaultViewPane() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
            try {
                Tab tab = ViewTabs.create(new View(), "Removed Pane View");

                SessionRestorer.moveTabsToFallback(List.of(tab), null, navigator);

                assertSame(navigator, tab.getTabPane());
                assertTrue(navigator.getTabs().contains(tab));
            } finally {
                NbfxTabPane.unregister(navigator);
            }
            return null;
        });
    }

    @Test
    public void capturePersistsEffectiveFloatingOptions() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.options.capture");
                Tab tab = tab(content);
                NbfxTabPane source = (NbfxTabPane) Docking.area().split(
                        new org.netbeans.modules.nbfx.platform.workspace.DropTarget<>(
                                f.main, javafx.geometry.Side.RIGHT));
                NbfxTabPane.attachTab(source, tab);
                WindowOptions options = new WindowOptions(WindowKind.FLOATING,
                        ShellProfileRegistry.find("presentation").orElseThrow(), null, null, null,
                        false, 640, 480, false, false, WindowDecoration.NATIVE,
                        WindowClosePolicy.HIDE);
                f.manager.floatGroup(source.groupId(), options);

                SessionRestorer restorer = new SessionRestorer(f.appState, _ -> null, () -> null);
                restorer.captureSession(null, null);
                PaneLayout saved = f.appState.getSessionLayout().panes().stream()
                        .filter(layout -> layout.role() == PaneRole.DETACHED)
                        .findFirst().orElseThrow();

                assertEquals("presentation", saved.floatingOptions().profileId());
                assertEquals(WindowDecoration.NATIVE, saved.floatingOptions().decoration());
                assertEquals(WindowClosePolicy.HIDE, saved.floatingOptions().closePolicy());
                assertFalse(saved.floatingOptions().resizable());
                assertTrue(saved.floatingOptions().visible());
                assertEquals(640, saved.width(), 0.001);
                assertEquals(480, saved.height(), 0.001);
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void hiddenRestoredWindowIsAdoptedRecapturedAndRecovered() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.visibility.hidden");
                Tab tab = tab(content);
                TabPane activeBefore = NbfxTabPane.componentPane();
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        hiddenDetachedLayout("restore.visibility.hidden"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                Stage stage = NbfxTabPane.stageOf(pane);
                AtomicInteger shown = new AtomicInteger();
                stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                SessionRestorer restorer = new SessionRestorer(f.appState, _ -> null, () -> null);

                assertFalse(stage.isShowing());
                assertEquals(List.of(window), f.manager.windows());
                assertSame(activeBefore, NbfxTabPane.componentPane());
                restorer.captureSession(null, null);
                assertFalse(savedDetached(f.appState).floatingOptions().visible());

                window.close();

                assertFalse(stage.isShowing());
                assertEquals(0, shown.get());
                assertEquals(List.of(window), f.manager.windows());
                f.manager.select(content.id());
                assertTrue(stage.isShowing());
                assertEquals(1, shown.get());
                restorer.captureSession(null, null);
                assertTrue(savedDetached(f.appState).floatingOptions().visible());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void closingLastTabReleasesHiddenRestoredWindow() throws InterruptedException {
        assertHiddenEmptyWindowRelease(false);
        assertHiddenEmptyWindowRelease(true);
    }

    private static void assertHiddenEmptyWindowRelease(boolean showFirst) throws InterruptedException {
        TrackingChrome chrome = new TrackingChrome();
        WindowEnvironment environment = new WindowEnvironment() {
            @Override
            public Region createDetachedBars(
                    javafx.beans.value.ObservableValue<EditorDocument> activeDocument,
                    List<org.netbeans.api.nbfx.actions.Command> scopedCommands,
                    ShellChromeProfile profile) {
                return chrome;
            }
        };
        AtomicReference<Fixture> fixture = new AtomicReference<>();
        AtomicReference<DockWindow> handle = new AtomicReference<>();
        AtomicReference<NbfxTabPane> pane = new AtomicReference<>();
        AtomicReference<Stage> stage = new AtomicReference<>();
        AtomicInteger shown = new AtomicInteger();
        AtomicBoolean cleaned = new AtomicBoolean();
        MockLookup.setInstances(environment);
        try {
            JavaFxTestSupport.onFx(() -> {
                Fixture f = new Fixture();
                fixture.set(f);
                ViewContent content = f.open("restore.visibility.empty." + showFirst);
                Tab tab = tab(content);
                NbfxTabPane restored = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        hiddenDetachedLayout(content.view().getId()), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                Stage restoredStage = NbfxTabPane.stageOf(restored);
                if (showFirst) {
                    window.show();
                    window.hide();
                }
                restoredStage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                handle.set(window);
                pane.set(restored);
                stage.set(restoredStage);
                restored.getTabs().remove(tab);
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                Fixture f = fixture.get();
                try {
                    assertEquals(0, shown.get());
                    assertFalse(NbfxTabPane.tabPanes().contains(pane.get()));
                    assertTrue(f.manager.windows().isEmpty());
                    assertNull(stage.get().getScene());
                    assertEquals(1, chrome.disposals);
                    assertThrows(IllegalStateException.class, handle.get()::show);
                } finally {
                    f.close();
                    cleaned.set(true);
                }
                return null;
            });
        } finally {
            MockLookup.setInstances();
            if (!cleaned.get() && fixture.get() != null) {
                JavaFxTestSupport.onFx(() -> {
                    fixture.get().close();
                    return null;
                });
            }
        }
    }

    @Test
    public void managerlessNeverShownWindowLastTabCloseReleasesResources() throws InterruptedException {
        TrackingChrome chrome = new TrackingChrome();
        WindowEnvironment environment = new WindowEnvironment() {
            @Override
            public Region createDetachedBars(
                    javafx.beans.value.ObservableValue<EditorDocument> activeDocument,
                    List<org.netbeans.api.nbfx.actions.Command> scopedCommands,
                    ShellChromeProfile profile) {
                return chrome;
            }
        };
        AtomicReference<Fixture> fixture = new AtomicReference<>();
        AtomicReference<NbfxTabPane> pane = new AtomicReference<>();
        AtomicReference<Stage> stage = new AtomicReference<>();
        AtomicInteger shown = new AtomicInteger();
        AtomicBoolean cleaned = new AtomicBoolean();
        MockLookup.setInstances(environment);
        try {
            JavaFxTestSupport.onFx(() -> {
                Fixture f = new Fixture();
                fixture.set(f);
                f.runtime.setWindowManager(null);
                Tab tab = new Tab("Raw empty");
                NbfxTabPane.setViewId(tab, "restore.visibility.raw.empty");
                NbfxTabPane restored = (NbfxTabPane) NbfxTabPane.openDetachedWindow(
                        List.of(tab), tab, 100, 200, 640, 480, null, false, _ -> { });
                Stage restoredStage = NbfxTabPane.stageOf(restored);
                restoredStage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                pane.set(restored);
                stage.set(restoredStage);
                restored.getTabs().remove(tab);
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                Fixture f = fixture.get();
                try {
                    assertEquals(0, shown.get());
                    assertFalse(NbfxTabPane.tabPanes().contains(pane.get()));
                    assertNull(stage.get().getScene());
                    assertEquals(1, chrome.disposals);
                } finally {
                    f.close();
                    cleaned.set(true);
                }
                return null;
            });
        } finally {
            MockLookup.setInstances();
            if (!cleaned.get() && fixture.get() != null) {
                JavaFxTestSupport.onFx(() -> {
                    fixture.get().close();
                    return null;
                });
            }
        }
    }

    @Test
    public void managerlessDetachedCaptureStoresNeutralVisibility() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            f.runtime.setWindowManager(null);
            try {
                Tab tab = new Tab("Raw hidden");
                NbfxTabPane.setViewId(tab, "restore.visibility.raw");
                NbfxTabPane pane = new NbfxTabPane(PaneRole.DETACHED, PaneKind.VIEW);
                NbfxTabPane.attachTab(pane, tab);
                NbfxTabPane.showDetachedPane(pane, 100, 200, 640, 480);
                Stage stage = NbfxTabPane.stageOf(pane);
                stage.setResizable(false);
                stage.hide();

                SessionRestorer restorer = new SessionRestorer(f.appState, _ -> null, () -> null);
                restorer.captureSession(null, null);
                PaneLayout.FloatingOptions saved = savedDetached(f.appState).floatingOptions();

                assertNull(saved.profileId());
                assertNull(saved.decoration());
                assertEquals(WindowClosePolicy.CLOSE_CONTENT, saved.closePolicy());
                assertFalse(saved.resizable());
                assertFalse(saved.visible());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void restoreAppliesPersistedOptionsBeforeContentHint() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture(null, () -> Lookup.EMPTY);
            try {
                ViewContent content = new ViewContent(new View("restore.options.apply", "Options",
                        Lookups.singleton(new ShellProfileHint("floating-editor"))));
                f.contentManager.open(content);
                Tab tab = tab(content);
                PaneLayout.FloatingOptions stored = new PaneLayout.FloatingOptions(
                        "presentation", WindowDecoration.NATIVE, WindowClosePolicy.HIDE, false);
                PaneLayout layout = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                        List.of(TabEntry.view("restore.options.apply")), 0, null,
                        PaneKind.VIEW, stored);

                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        layout, List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();

                assertEquals("presentation", window.state().profileId());
                assertEquals(StageStyle.DECORATED, NbfxTabPane.stageOf(pane).getStyle());
                assertFalse(NbfxTabPane.stageOf(pane).isResizable());
                assertEquals(WindowClosePolicy.HIDE, ((FloatingWindow) window).options().closePolicy());
                window.close();
                assertFalse(window.window().isShowing());
                assertEquals(List.of(window), f.manager.windows());
                assertFalse(f.manager.canUndo());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void unknownPersistedProfileFallsBackToContentHint() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture(null, () -> Lookup.EMPTY);
            try {
                ViewContent content = new ViewContent(new View("restore.options.unknown", "Unknown",
                        Lookups.singleton(new ShellProfileHint("floating-editor"))));
                f.contentManager.open(content);
                Tab tab = tab(content);
                PaneLayout layout = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                        List.of(TabEntry.view("restore.options.unknown")), 0, null,
                        PaneKind.VIEW, new PaneLayout.FloatingOptions(
                                "missing-profile", null, WindowClosePolicy.CLOSE_CONTENT, true));

                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        layout, List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();

                assertEquals("floating-editor", window.state().profileId());
                assertTrue(NbfxTabPane.stageOf(pane).isResizable());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void restoredUndecoratedWindowHasUsableChrome() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture(null, () -> Lookup.EMPTY);
            try {
                ViewContent content = new ViewContent(new View("restore.options.chrome", "Chrome",
                        Lookup.EMPTY));
                f.contentManager.open(content);
                Tab tab = tab(content);
                PaneLayout layout = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                        List.of(TabEntry.view("restore.options.chrome")), 0, null,
                        PaneKind.VIEW, new PaneLayout.FloatingOptions(
                                "presentation", WindowDecoration.UNDECORATED,
                                WindowClosePolicy.HIDE, false));

                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        layout, List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                Stage stage = NbfxTabPane.stageOf(pane);
                BorderPane root = (BorderPane) stage.getScene().getRoot();

                assertEquals(StageStyle.UNDECORATED, stage.getStyle());
                assertFalse(stage.isResizable());
                assertTrue(root.getTop().getStyleClass().contains("nbfx-detached-titlebar"));
                assertTrue(stage.getScene().lookup(".nbfx-detached-resize-vertical") == null);
                assertTrue(stage.getScene().lookup(".nbfx-detached-resize-horizontal") == null);
                Button close = (Button) stage.getScene().lookup(".nbfx-detached-titlebar .close");
                assertTrue(close != null);
                close.fire();
                assertFalse(stage.isShowing());
                assertEquals(List.of(window), f.manager.windows());
                f.manager.select(content.id());
                assertTrue(stage.isShowing());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void restoredDetachedWindowResolvesProfileBeforeShow() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture(null, () -> Lookup.EMPTY);
            AtomicReference<ShellChromeProfile> received = new AtomicReference<>();
            AtomicInteger builds = new AtomicInteger();
            WindowEnvironment environment = new WindowEnvironment() {
                @Override
                public Region createDetachedBars(
                        javafx.beans.value.ObservableValue<EditorDocument> activeDocument,
                        List<org.netbeans.api.nbfx.actions.Command> scopedCommands,
                        ShellChromeProfile profile) {
                    builds.incrementAndGet();
                    received.set(profile);
                    return new Region();
                }
            };
            MockLookup.setInstances(environment);
            try {
                ViewContent content = new ViewContent(new View("restore.profile", "Profile",
                        Lookups.singleton(new ShellProfileHint("presentation"))));
                f.contentManager.open(content);
                Tab tab = tab(content);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.profile"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();

                assertEquals("presentation", window.state().profileId());
                assertEquals(StageStyle.UNDECORATED, NbfxTabPane.stageOf(pane).getStyle());
                assertSame(((FloatingWindow) window).options().profile(), received.get());
                assertEquals(1, builds.get());
                assertEquals(WindowClosePolicy.CLOSE_CONTENT, ((FloatingWindow) window).options().closePolicy());
                assertFalse(((FloatingWindow) window).options().rememberBounds());
                assertFalse(f.manager.canUndo());
                assertFalse(f.manager.canRedo());
            } finally {
                try {
                    f.close();
                } finally {
                    MockLookup.setInstances();
                }
            }
            return null;
        });
    }

    @Test
    public void restoredDetachedPaneIsAdoptedAndRedockedAsOneWindow() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent first = f.open("restore.first");
                ViewContent second = f.open("restore.second");
                Tab firstTab = tab(first);
                Tab secondTab = tab(second);
                PaneLayout layout = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                        List.of(TabEntry.view(first.view().getId()),
                                TabEntry.view(second.view().getId())), 1)
                        .withKind(PaneKind.EDITOR);

                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        layout, List.of(firstTab, secondTab), secondTab);
                assertEquals(PaneKind.EDITOR, pane.getKind());
                assertEquals(List.of(firstTab, secondTab), pane.getTabs());
                assertSame(secondTab, pane.getSelectionModel().getSelectedItem());
                assertEquals(100, NbfxTabPane.stageOf(pane).getX(), 0.001);
                assertEquals(200, NbfxTabPane.stageOf(pane).getY(), 0.001);
                assertEquals(640, NbfxTabPane.stageOf(pane).getWidth(), 0.001);
                assertEquals(480, NbfxTabPane.stageOf(pane).getHeight(), 0.001);
                assertEquals(1, f.manager.windows().size());
                DockWindow window = f.manager.windows().getFirst();
                assertTrue(window instanceof FloatingWindow);
                FloatingWindow floating = (FloatingWindow) window;
                assertNull(floating.anchor());
                assertEquals(WindowClosePolicy.CLOSE_CONTENT, floating.options().closePolicy());
                assertFalse(floating.options().rememberBounds());
                assertFalse(f.manager.canUndo());
                assertFalse(f.manager.canRedo());
                assertThrows(IllegalStateException.class,
                        () -> f.manager.adoptRestoredFloating(pane, floating.options()));
                assertEquals(1, f.manager.windows().size());

                window.hide();
                assertEquals(List.of(window), f.manager.windows());
                window.show();
                assertTrue(NbfxTabPane.stageOf(pane).isShowing());
                DockRequest join = new DockRequest(first.id(), pane.groupId(), null,
                        f.main.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                assertTrue(f.manager.redock(window, join).decision().allowed());
                assertEquals(List.of(firstTab, secondTab), f.main.getTabs());
                assertTrue(f.manager.windows().isEmpty());
                assertFalse(NbfxTabPane.tabPanes().contains(pane));
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void adoptedRestoredWindowCloseReleasesHandle() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.close");
                Tab tab = tab(content);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.close"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();

                window.close();

                assertTrue(f.manager.windows().isEmpty());
                assertFalse(NbfxTabPane.tabPanes().contains(pane));
                assertFalse(f.manager.canUndo());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void detachedRestoreKeepsDirectFallbackWithoutManager() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            DockRuntime runtime = null;
            NbfxTabPane pane = null;
            try {
                Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                Docking.create(new WindowComposition(List.of(), null), panes);
                runtime = Docking.runtime();
                Tab tab = new Tab("Fallback");
                NbfxTabPane.setViewId(tab, "restore.fallback");

                pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.fallback"), List.of(tab), tab);

                assertNull(Docking.windowManager());
                assertEquals(PaneKind.EDITOR, pane.getKind());
                assertSame(tab, pane.getSelectionModel().getSelectedItem());
                assertTrue(NbfxTabPane.stageOf(pane).isShowing());
            } finally {
                if (pane != null) {
                    Stage stage = NbfxTabPane.stageOf(pane);
                    if (stage != null) {
                        stage.close();
                    }
                    NbfxTabPane.unregister(pane);
                }
                NbfxTabPane.unregister(main);
                if (runtime != null) {
                    runtime.dispose();
                }
            }
            return null;
        });
    }

    @Test
    public void managerlessHiddenDetachedRestoreStaysHiddenUntilActivation() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            f.runtime.setWindowManager(null);
            try {
                Tab tab = new Tab("Fallback hidden");
                NbfxTabPane.setViewId(tab, "restore.visibility.fallback");
                TabPane activeBefore = NbfxTabPane.componentPane();
                DockGroupId stored = DockGroupId.of("product:fallback.hidden");
                PaneLayout layout = hiddenDetachedLayout("restore.visibility.fallback").withGroupId(stored);

                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        layout, List.of(tab), tab);
                Stage stage = NbfxTabPane.stageOf(pane);

                assertNull(Docking.windowManager());
                assertEquals(stored, pane.groupId());
                assertFalse(stage.isShowing());
                assertSame(activeBefore, NbfxTabPane.componentPane());
                NbfxTabPane.selectTabAndMoveToFront(tab);
                assertTrue(stage.isShowing());
                assertSame(pane, NbfxTabPane.componentPane());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void restoreCompletionWaitsForFallbackStageFocus() throws InterruptedException {
        AtomicReference<Fixture> fixture = new AtomicReference<>();
        AtomicReference<Stage> mainStage = new AtomicReference<>();
        AtomicBoolean focusedAtCompletion = new AtomicBoolean();
        CountDownLatch completed = new CountDownLatch(1);
        MockLookup.setInstances();
        try {
            JavaFxTestSupport.onFx(() -> {
                Fixture f = new Fixture();
                fixture.set(f);
                unregisterOtherMainPanes(f.main);
                MockLookup.setLayersAndInstances(f.contentManager);
                Tab tab = new Tab("Focused view");
                NbfxTabPane.setViewId(tab, "restore.visibility.async.focus");
                NbfxTabPane.attachTab(f.main, tab);
                Stage stage = new Stage();
                stage.setScene(new Scene(Docking.slides(), 800, 600));
                stage.show();
                stage.hide();
                stage.show();
                mainStage.set(stage);
                f.appState.setSessionLayout(new Layout(List.of(PaneLayout.docked(PaneRole.MAIN,
                        List.of(TabEntry.view("restore.visibility.async.focus")), 0)), -1));
                SessionRestorer restorer = new SessionRestorer(
                        f.appState, _ -> tab, () -> null);
                restorer.restoreSession(_ -> {
                    focusedAtCompletion.set(stage.isFocused());
                    completed.countDown();
                });
                return null;
            });
            assertTrue("restore did not complete after MAIN received focus",
                    completed.await(10, TimeUnit.SECONDS));
            JavaFxTestSupport.onFx(() -> {
                assertTrue(focusedAtCompletion.get());
                assertTrue(mainStage.get().isFocused());
                return null;
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                try {
                    if (mainStage.get() != null) {
                        mainStage.get().close();
                    }
                    if (fixture.get() != null) {
                        fixture.get().close();
                    }
                } finally {
                    MockLookup.setInstances();
                }
                return null;
            });
        }
    }

    @Test
    public void hiddenPersistedFocusFallsBackToMainDocument() throws InterruptedException {
        AtomicReference<Fixture> fixture = new AtomicReference<>();
        AtomicReference<File> tempFile = new AtomicReference<>();
        AtomicReference<EditorDocument> mainDocument = new AtomicReference<>();
        AtomicReference<EditorDocument> focusedDocument = new AtomicReference<>();
        AtomicReference<TabPane> paneAtCompletion = new AtomicReference<>();
        AtomicBoolean restored = new AtomicBoolean();
        try {
            JavaFxTestSupport.onFx(() -> {
                File file;
                try {
                    file = Files.createTempFile("nbfx-hidden-focus-", ".java").toFile();
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
                tempFile.set(file);
                Fixture f = new Fixture(documents -> true);
                fixture.set(f);
                unregisterOtherMainPanes(f.main);
                FileObject editorFile = FileUtil.toFileObject(file);
                EditorDocument document = restorableDocument(editorFile);
                mainDocument.set(document);
                Tab mainTab = new Tab("Main editor");
                mainTab.setUserData(editorFile);
                NbfxTabPane.setDocument(mainTab, document);
                NbfxTabPane.attachTab(f.main, mainTab);
                Tab hiddenTab = new Tab("Hidden view");
                NbfxTabPane.setViewId(hiddenTab, "restore.visibility.focus");
                ContentManager contentManager = (ContentManager) Proxy.newProxyInstance(
                        ContentManager.class.getClassLoader(), new Class<?>[]{ContentManager.class},
                        (proxy, method, args) -> "openFile".equals(method.getName())
                                ? null : method.invoke(f.contentManager, args));
                MockLookup.setLayersAndInstances(contentManager);
                PaneLayout main = PaneLayout.docked(PaneRole.MAIN,
                        List.of(new TabEntry(TabKind.EDITOR, file.getAbsolutePath(), 0, 0, 0)), 0)
                        .withKind(PaneKind.EDITOR);
                f.appState.setSessionLayout(new Layout(
                        List.of(main, hiddenDetachedLayout("restore.visibility.focus")), 1));
                SessionRestorer restorer = new SessionRestorer(
                        f.appState, _ -> hiddenTab, () -> null);

                restorer.restoreSession(focused -> {
                    focusedDocument.set(focused);
                    paneAtCompletion.set(NbfxTabPane.paneWithRole(PaneRole.MAIN));
                    restored.set(true);
                });
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                Fixture f = fixture.get();
                assertTrue(restored.get());
                assertSame(f.main, paneAtCompletion.get());
                assertSame(mainDocument.get(), focusedDocument.get());
                assertSame(mainDocument.get(), NbfxTabPane.documentOf(
                        f.main.getSelectionModel().getSelectedItem()));
                assertEquals(1, f.manager.windows().size());
                Tab hiddenTab = NbfxTabPane.findViewTab("restore.visibility.focus").orElseThrow();
                Stage hidden = NbfxTabPane.stageOf(hiddenTab.getTabPane());
                assertFalse(hidden.isShowing());
                return null;
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                try {
                    Fixture f = fixture.get();
                    if (f != null) {
                        f.close();
                    }
                } finally {
                    MockLookup.setInstances();
                    File file = tempFile.get();
                    if (file != null) {
                        try {
                            Files.deleteIfExists(file.toPath());
                        } catch (IOException ex) {
                            throw new UncheckedIOException(ex);
                        }
                    }
                }
                return null;
            });
        }
    }

    @Test
    public void redockedDetachedPaneIsCapturedAsDocked() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.redock");
                Tab tab = tab(content);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.redock"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                DockRequest edge = new DockRequest(content.id(), pane.groupId(), PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                assertTrue(f.manager.redock(window, edge).decision().allowed());
                assertTrue(Docking.area().contains(pane));
                assertEquals(PaneRole.DOCKED, NbfxTabPane.roleOf(pane));

                SessionRestorer restorer = new SessionRestorer(f.appState, _ -> null, () -> null);
                restorer.captureSession(null, null);
                Layout saved = f.appState.getSessionLayout();

                assertTrue(saved.panes().stream().noneMatch(layout -> layout.role() == PaneRole.DETACHED));
                PaneLayout docked = saved.panes().stream()
                        .filter(layout -> layout.role() == PaneRole.DOCKED)
                        .findFirst().orElseThrow();
                assertEquals(List.of(TabEntry.view("restore.redock")), docked.tabs());
                assertEquals(PaneKind.EDITOR, docked.kind());
                assertTrue(saved.dock().leafCount() >= 2);
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void floatedDockedPaneIsCapturedAsDetached() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.docked.float");
                Tab tab = tab(content);
                NbfxTabPane source = (NbfxTabPane) Docking.area().split(
                        new org.netbeans.modules.nbfx.platform.workspace.DropTarget<>(
                                f.main, javafx.geometry.Side.RIGHT));
                NbfxTabPane.attachTab(source, tab);
                WindowOptions options = new WindowOptions(WindowKind.FLOATING, null, null, null, null,
                        false, 640, 480, true, false, null);
                f.manager.floatGroup(source.groupId(), options);
                assertTrue(NbfxTabPane.isFloatingPane(source));

                SessionRestorer restorer = new SessionRestorer(f.appState, _ -> null, () -> null);
                restorer.captureSession(null, null);
                PaneLayout saved = f.appState.getSessionLayout().panes().stream()
                        .filter(candidate -> candidate.role() == PaneRole.DETACHED)
                        .findFirst().orElseThrow();

                assertEquals(List.of(TabEntry.view("restore.docked.float")), saved.tabs());
                assertEquals(640, saved.width(), 0.001);
                assertEquals(480, saved.height(), 0.001);
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void restoredDetachedIdentitiesAreUniqueOnDuplicatesAndPrimaryCollisions() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                Tab first = new Tab("First");
                Tab second = new Tab("Second");
                Tab collision = new Tab("Collision");
                NbfxTabPane.setViewId(first, "identity.first");
                NbfxTabPane.setViewId(second, "identity.second");
                NbfxTabPane.setViewId(collision, "identity.collision");
                DockGroupId stored = DockGroupId.of("product:duplicate.float");
                NbfxTabPane firstPane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("identity.first").withGroupId(stored), List.of(first), first);
                NbfxTabPane secondPane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("identity.second").withGroupId(stored), List.of(second), second);
                NbfxTabPane collisionPane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("identity.collision").withGroupId(f.main.groupId()),
                        List.of(collision), collision);

                assertEquals(stored, firstPane.groupId());
                assertFalse(stored.equals(secondPane.groupId()));
                assertFalse(f.main.groupId().equals(collisionPane.groupId()));
                assertFalse(secondPane.groupId().equals(collisionPane.groupId()));
                assertFalse(firstPane.groupId().equals(collisionPane.groupId()));
                assertEquals(3, f.manager.windows().size());
                DockWindow window = f.manager.windows().getFirst();
                assertEquals("product:window.duplicate.float", window.id().value());
                assertEquals(LayoutNode.group(stored), window.layout());
                assertEquals(window.id(), window.content().saveState().windowId());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void savedDetachedIdentityIsReservedBeforeDockShaping() throws InterruptedException {
        AtomicReference<Fixture> fixture = new AtomicReference<>();
        AtomicReference<DockGroupId> stored = new AtomicReference<>();
        AtomicBoolean restored = new AtomicBoolean();
        try {
            JavaFxTestSupport.onFx(() -> {
                Fixture f = new Fixture();
                fixture.set(f);
                unregisterOtherMainPanes(f.main);
                NbfxTabPane probe = new NbfxTabPane(PaneRole.DOCKED);
                int next = Integer.parseInt(probe.groupId().name().substring(
                        probe.groupId().name().lastIndexOf('.') + 1)) + 1;
                NbfxTabPane.unregister(probe);
                DockGroupId groupId = DockGroupId.of("nbfx:docked." + next);
                stored.set(groupId);
                Map<String, Tab> tabs = new LinkedHashMap<>();
                for (String id : List.of("identity.reserve.main", "identity.reserve.docked",
                        "identity.reserve.floating")) {
                    Tab tab = new Tab(id);
                    NbfxTabPane.setViewId(tab, id);
                    tabs.put(id, tab);
                }
                PaneLayout detached = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                        List.of(TabEntry.view("identity.reserve.floating")), 0, null,
                        PaneKind.VIEW, null, groupId);
                f.appState.setSessionLayout(new Layout(List.of(
                        PaneLayout.docked(PaneRole.MAIN,
                                List.of(TabEntry.view("identity.reserve.main")), 0),
                        PaneLayout.docked(PaneRole.DOCKED,
                                List.of(TabEntry.view("identity.reserve.docked")), 0), detached),
                        -1, DockTrees.parse("H[0.50](P:MAIN,L)")));
                MockLookup.setInstances(f.contentManager);
                SessionRestorer restorer = new SessionRestorer(f.appState, tabs::get, () -> null);
                Layout startup = restorer.startupLayout();
                assertEquals(groupId, startup.panes().stream()
                        .filter(pane -> pane.role() == PaneRole.DETACHED)
                        .findFirst().orElseThrow().groupId());
                restorer.restoreSession(_ -> restored.set(true));
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                Fixture f = fixture.get();
                try {
                    assertTrue(restored.get());
                    Tab floatingTab = NbfxTabPane.findViewTab("identity.reserve.floating").orElseThrow();
                    Tab dockedTab = NbfxTabPane.findViewTab("identity.reserve.docked").orElseThrow();
                    assertEquals(stored.get(), ((NbfxTabPane) floatingTab.getTabPane()).groupId());
                    assertFalse(stored.get().equals(((NbfxTabPane) dockedTab.getTabPane()).groupId()));
                    assertFalse(f.main.groupId().equals(((NbfxTabPane) dockedTab.getTabPane()).groupId()));
                    new SessionRestorer(f.appState, _ -> null, () -> null).captureSession(null, null);
                    assertEquals(stored.get(), savedDetached(f.appState).groupId());
                } finally {
                    f.close();
                    fixture.set(null);
                }
                return null;
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                if (fixture.get() != null) {
                    fixture.get().close();
                }
                MockLookup.setInstances();
                return null;
            });
        }
    }

    @Test
    public void restoredRedockAnchorReturnsGroupToOriginalSplit() throws InterruptedException {
        AtomicReference<Fixture> sourceFixture = new AtomicReference<>();
        AtomicReference<Fixture> targetFixture = new AtomicReference<>();
        AtomicReference<Layout> savedLayout = new AtomicReference<>();
        AtomicReference<String> originalTree = new AtomicReference<>();
        AtomicInteger confirmations = new AtomicInteger();
        AtomicBoolean restored = new AtomicBoolean();
        try {
            JavaFxTestSupport.onFx(() -> {
                Fixture source = new Fixture();
                sourceFixture.set(source);
                unregisterOtherMainPanes(source.main);
                try {
                    ViewContent mainContent = source.open("anchor.restore.main");
                    ViewContent rowContent = source.open("anchor.restore.row");
                    ViewContent floatingContent = source.open("anchor.restore.floating");
                    ViewContent extraContent = source.open("anchor.restore.extra");
                    Tab mainTab = tab(mainContent);
                    Tab rowTab = tab(rowContent);
                    Tab floatingTab = tab(floatingContent);
                    Tab extraTab = tab(extraContent);
                    NbfxTabPane.attachTab(source.main, mainTab);
                    NbfxTabPane.attachTab(source.main, rowTab);
                    NbfxTabPane.attachTab(source.main, floatingTab);
                    source.manager.dock(new DockRequest(rowContent.id(), source.main.groupId(), null,
                            source.main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of()));
                    NbfxTabPane skipped = (NbfxTabPane) Docking.area().splitArea(javafx.geometry.Side.TOP);
                    NbfxTabPane.attachTab(skipped, new Tab("Not persistable"));
                    NbfxTabPane lower = (NbfxTabPane) Docking.area().splitArea(javafx.geometry.Side.BOTTOM);
                    NbfxTabPane.attachTab(lower, floatingTab);
                    NbfxTabPane.attachTab(lower, extraTab);
                    lower.setKind(PaneKind.EDITOR);
                    lower.getSelectionModel().select(extraTab);
                    List<TabPane> fullLeaves = Docking.area().leaves();
                    originalTree.set(DockTrees.format(Docking.area().tree().retainLeaves(
                            i -> fullLeaves.get(i) != skipped)));
                    WindowOptions options = new WindowOptions(WindowKind.FLOATING, null, null, null, null,
                            false, 640, 480, true, false, null, WindowClosePolicy.REDOCK);
                    DockWindow window = source.manager.floatGroup(lower.groupId(), options);
                    window.hide();

                    SessionRestorer restorer = new SessionRestorer(source.appState, _ -> null, () -> null);
                    restorer.captureSession(null, null);
                    Layout captured = source.appState.getSessionLayout();
                    savedLayout.set(captured);
                    RedockAnchor anchor = savedDetached(source.appState).floatingOptions().redockAnchor();
                    assertEquals(lower.groupId(), savedDetached(source.appState).groupId());
                    assertNotNull(anchor);
                    assertTrue(anchor.leafIndex() >= 0 && anchor.leafIndex() < captured.dock().leafCount());
                    assertTrue(anchor.farLeafIndex() >= 0 && anchor.farLeafIndex() < captured.dock().leafCount());
                    assertTrue(anchor.leafIndex() != anchor.farLeafIndex());
                    assertFalse(savedDetached(source.appState).floatingOptions().visible());
                    // The allocator intentionally never reuses an id inside one process. Simulate
                    // the next process with a fresh persisted identity while retaining the anchor.
                    DockGroupId restoredIdentity = DockGroupId.of("product:anchor.restored");
                    List<PaneLayout> restoredPanes = captured.panes().stream()
                            .map(pane -> pane.role() == PaneRole.DETACHED
                                    ? pane.withGroupId(restoredIdentity) : pane).toList();
                    savedLayout.set(new Layout(restoredPanes, captured.focusedIndex(),
                            captured.dock(), captured.maximizedIndex()));
                } finally {
                    source.close();
                    sourceFixture.set(null);
                }
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                Fixture target = new Fixture(documents -> {
                    confirmations.incrementAndGet();
                    return false;
                });
                targetFixture.set(target);
                unregisterOtherMainPanes(target.main);
                Map<String, Tab> tabs = new LinkedHashMap<>();
                for (String id : List.of("anchor.restore.main", "anchor.restore.row",
                        "anchor.restore.floating", "anchor.restore.extra")) {
                    Tab tab = new Tab(id);
                    NbfxTabPane.setViewId(tab, id);
                    tabs.put(id, tab);
                }
                MockLookup.setInstances(target.contentManager);
                target.appState.setSessionLayout(savedLayout.get());
                SessionRestorer restorer = new SessionRestorer(target.appState, tabs::get, () -> null);
                restorer.restoreSession(_ -> restored.set(true));
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                Fixture target = targetFixture.get();
                try {
                    assertTrue(restored.get());
                    Tab extraTab = NbfxTabPane.findViewTab("anchor.restore.extra").orElseThrow();
                    NbfxTabPane pane = (NbfxTabPane) extraTab.getTabPane();
                    FloatingWindow window = (FloatingWindow) target.manager.windows().getFirst();
                    Stage stage = window.stage();
                    RedockAnchor stored = savedDetached(target.appState).floatingOptions().redockAnchor();
                    DockGroupId storedGroup = savedDetached(target.appState).groupId();

                    assertFalse(stage.isShowing());
                    assertEquals(storedGroup, pane.groupId());
                    assertEquals(LayoutNode.group(storedGroup), window.layout());
                    assertEquals(window.id(), window.content().saveState().windowId());
                    assertEquals(storedGroup.namespace() + ":window." + storedGroup.name(),
                            window.id().value());
                    assertEquals(storedGroup.value(), window.state().areas().getFirst().areaId());
                    assertEquals(PaneKind.EDITOR, pane.getKind());
                    assertEquals(List.of(
                            NbfxTabPane.findViewTab("anchor.restore.floating").orElseThrow(), extraTab),
                            pane.getTabs());
                    assertSame(extraTab, pane.getSelectionModel().getSelectedItem());
                    assertSame(Docking.area().leaves().get(stored.leafIndex()), window.anchor().leaf());
                    assertSame(Docking.area().leaves().get(stored.farLeafIndex()), window.anchor().farLeaf());
                    assertEquals(stored.side(), window.anchor().side());
                    assertEquals(stored.share(), window.anchor().share(), 0.0001);
                    assertFalse(target.manager.canUndo());
                    assertFalse(target.manager.canRedo());
                    AtomicInteger shown = new AtomicInteger();
                    stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                    new SessionRestorer(target.appState, _ -> null, () -> null).captureSession(null, null);
                    assertEquals(storedGroup, savedDetached(target.appState).groupId());

                    window.close();

                    assertEquals(0, confirmations.get());
                    assertEquals(0, shown.get());
                    assertTrue(Docking.area().contains(pane));
                    assertSame(pane, extraTab.getTabPane());
                    assertEquals(originalTree.get(), DockTrees.format(Docking.area().tree()));
                    assertTrue(target.manager.windows().isEmpty());
                    assertNull(stage.getScene());
                } finally {
                    target.close();
                    targetFixture.set(null);
                }
                return null;
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                if (sourceFixture.get() != null) {
                    sourceFixture.get().close();
                }
                if (targetFixture.get() != null) {
                    targetFixture.get().close();
                }
                MockLookup.setInstances();
                return null;
            });
        }
    }

    @Test
    public void restoredRedockAnchorIsIgnoredWhenTreeFallsBack() throws InterruptedException {
        assertRestoredAnchorIgnored("P:MISSING", 0, 0);
    }

    @Test
    public void restoredRedockAnchorWithMissingFarLeafIsIgnored() throws InterruptedException {
        assertRestoredAnchorIgnored("P:MAIN", 0, 1);
    }

    private static void assertRestoredAnchorIgnored(String tree, int leaf, int far) throws InterruptedException {
        AtomicReference<Fixture> fixture = new AtomicReference<>();
        AtomicBoolean restored = new AtomicBoolean();
        try {
            JavaFxTestSupport.onFx(() -> {
                Fixture f = new Fixture();
                fixture.set(f);
                unregisterOtherMainPanes(f.main);
                Tab mainTab = new Tab("Main");
                Tab hiddenTab = new Tab("Hidden");
                NbfxTabPane.setViewId(mainTab, "anchor.fallback.main");
                NbfxTabPane.setViewId(hiddenTab, "anchor.fallback.hidden");
                NbfxTabPane.attachTab(f.main, mainTab);
                Map<String, Tab> tabs = Map.of("anchor.fallback.main", mainTab,
                        "anchor.fallback.hidden", hiddenTab);
                PaneLayout detached = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                        List.of(TabEntry.view("anchor.fallback.hidden")), 0, null, PaneKind.VIEW,
                        new PaneLayout.FloatingOptions(null, null, WindowClosePolicy.REDOCK, true, false,
                                new RedockAnchor(leaf, far, Side.RIGHT, 0.3)));
                f.appState.setSessionLayout(new Layout(List.of(
                        PaneLayout.docked(PaneRole.MAIN,
                                List.of(TabEntry.view("anchor.fallback.main")), 0), detached),
                        1, DockTrees.parse(tree)));
                MockLookup.setInstances(f.contentManager);
                SessionRestorer restorer = new SessionRestorer(f.appState, tabs::get, () -> null);
                restorer.restoreSession(_ -> restored.set(true));
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                Fixture f = fixture.get();
                try {
                    assertTrue(restored.get());
                    FloatingWindow window = (FloatingWindow) f.manager.windows().getFirst();
                    assertNull(window.anchor());
                    window.close();
                    Tab hiddenTab = NbfxTabPane.findViewTab("anchor.fallback.hidden").orElseThrow();
                    assertSame(f.main, hiddenTab.getTabPane());
                    assertTrue(f.manager.windows().isEmpty());
                } finally {
                    f.close();
                    fixture.set(null);
                }
                return null;
            });
        } finally {
            JavaFxTestSupport.onFx(() -> {
                if (fixture.get() != null) {
                    fixture.get().close();
                }
                MockLookup.setInstances();
                return null;
            });
        }
    }

    @Test
    public void wholePaneRedockUndoRestoresDetachedRole() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.role.undo");
                Tab tab = tab(content);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.role.undo"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                DockRequest edge = new DockRequest(content.id(), pane.groupId(), PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                assertTrue(f.manager.redock(window, edge).decision().allowed());
                assertEquals(PaneRole.DOCKED, NbfxTabPane.roleOf(pane));
                assertTrue(f.manager.canUndo());

                f.manager.undo();

                assertEquals(PaneRole.DETACHED, NbfxTabPane.roleOf(pane));
                assertTrue(NbfxTabPane.isFloatingPane(pane));
                assertEquals(1, f.manager.windows().size());
                f.manager.redo();
                assertEquals(PaneRole.DOCKED, NbfxTabPane.roleOf(pane));
                assertTrue(Docking.area().contains(pane));
                assertTrue(f.manager.windows().isEmpty());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void redockedDetachedPaneUsesDockedGroupOperations() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.group.move");
                Tab tab = tab(content);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.group.move"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                DockRequest edge = new DockRequest(content.id(), pane.groupId(), PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                assertTrue(f.manager.redock(window, edge).decision().allowed());
                assertEquals(PaneRole.DOCKED, NbfxTabPane.roleOf(pane));

                f.manager.moveGroup(pane.groupId(), f.main.groupId(), -1);

                assertEquals(List.of(tab), f.main.getTabs());
                assertTrue(pane.getTabs().isEmpty());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void minimizedRedockedDetachedPaneIsCaptured() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.minimized");
                Tab tab = tab(content);
                PaneLayout layout = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                        List.of(TabEntry.view("restore.minimized")), 0).withKind(PaneKind.VIEW);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        layout, List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                DockRequest edge = new DockRequest(content.id(), pane.groupId(), PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                assertTrue(f.manager.redock(window, edge).decision().allowed());
                Docking.slides().minimize(pane);
                assertFalse(Docking.area().contains(pane));
                assertTrue(Docking.slides().isMinimized(pane));

                SessionRestorer restorer = new SessionRestorer(f.appState, _ -> null, () -> null);
                restorer.captureSession(null, null);
                PaneLayout saved = f.appState.getSessionLayout().panes().stream()
                        .filter(candidate -> candidate.role() == PaneRole.DOCKED)
                        .findFirst().orElseThrow();

                assertTrue(saved.isMinimized());
                assertEquals(List.of(TabEntry.view("restore.minimized")), saved.tabs());
                assertTrue(AppState.parsePane(AppState.serialize(saved)).isMinimized());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void closingBackgroundRestoredWindowKeepsActiveComponent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent floatingContent = f.open("restore.background.floating");
                Tab floatingTab = tab(floatingContent);
                SessionRestorer.restoreDetachedPane(detachedLayout("restore.background.floating"),
                        List.of(floatingTab), floatingTab);
                ViewContent mainContent = f.open("restore.background.main");
                Tab mainTab = tab(mainContent);
                NbfxTabPane.attachTab(f.main, mainTab);
                assertSame(f.main, NbfxTabPane.componentPane());

                f.manager.windows().getFirst().close();

                assertSame(f.main, NbfxTabPane.componentPane());
                assertSame(mainTab, f.main.getSelectionModel().getSelectedItem());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void closingActiveRestoredWindowPublishesFallback() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            AtomicReference<TabPane> published = new AtomicReference<>();
            Consumer<TabPane> listener = published::set;
            NbfxTabPane.addActivePaneListener(listener);
            try {
                ViewContent content = f.open("restore.active.close");
                Tab tab = tab(content);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.active.close"), List.of(tab), tab);
                assertSame(pane, NbfxTabPane.componentPane());
                published.set(null);

                f.manager.windows().getFirst().close();

                assertTrue(published.get() != null);
                assertTrue(published.get() != pane);
                assertSame(NbfxTabPane.componentPane(), published.get());
            } finally {
                NbfxTabPane.removeActivePaneListener(listener);
                f.close();
            }
            return null;
        });
    }

    @Test
    public void hiddenRestoredWindowRedockDoesNotShowStage() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.hidden.redock");
                Tab tab = tab(content);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("restore.hidden.redock"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                Stage stage = NbfxTabPane.stageOf(pane);
                AtomicInteger shown = new AtomicInteger();
                stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                window.hide();

                DockRequest join = new DockRequest(content.id(), pane.groupId(), null,
                        f.main.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                assertTrue(f.manager.redock(window, join).decision().allowed());

                assertEquals(0, shown.get());
                assertEquals(List.of(tab), f.main.getTabs());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void hiddenFloatingGroupUndoDoesNotShowStage() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Fixture f = new Fixture();
            try {
                ViewContent content = f.open("restore.hidden.float.undo");
                Tab tab = tab(content);
                NbfxTabPane source = (NbfxTabPane) Docking.area().split(
                        new org.netbeans.modules.nbfx.platform.workspace.DropTarget<>(
                                f.main, javafx.geometry.Side.RIGHT));
                NbfxTabPane.attachTab(source, tab);
                WindowOptions options = new WindowOptions(WindowKind.FLOATING, null, null, null, null,
                        false, 640, 480, true, false, null);
                DockWindow window = f.manager.floatGroup(source.groupId(), options);
                Stage stage = NbfxTabPane.stageOf(source);
                AtomicInteger shown = new AtomicInteger();
                stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                window.hide();

                f.manager.undo();

                assertEquals(0, shown.get());
                assertTrue(Docking.area().contains(source));
                assertEquals(PaneRole.DOCKED, NbfxTabPane.roleOf(source));
                assertTrue(f.manager.windows().isEmpty());
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void restoredWindowClosePublishesContentLifecycleOnce() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            AtomicInteger viewClosed = new AtomicInteger();
            AtomicInteger editorClosed = new AtomicInteger();
            Fixture f = new Fixture(documents -> true);
            NbfxTabPane.ViewLifecycle viewLifecycle = new NbfxTabPane.ViewLifecycle() {
                @Override
                public void viewOpened(ViewProvider view) {
                }

                @Override
                public void viewClosed(ViewProvider view) {
                    viewClosed.incrementAndGet();
                    f.contentManager.find(new ViewContent(view).id())
                            .ifPresent(f.contentManager::close);
                }
            };
            NbfxTabPane.EditorLifecycle editorLifecycle = new NbfxTabPane.EditorLifecycle() {
                @Override
                public void editorOpened(EditorDocument document) {
                }

                @Override
                public void editorClosed(EditorDocument document) {
                    editorClosed.incrementAndGet();
                    f.contentManager.find(new EditorContent(document).id())
                            .ifPresent(f.contentManager::close);
                }
            };
            NbfxTabPane.addViewLifecycle(viewLifecycle);
            NbfxTabPane.addEditorLifecycle(editorLifecycle);
            try {
                ViewContent view = f.open("restore.lifecycle.view");
                EditorContent editor = new EditorContent(dirtyDocument());
                f.contentManager.open(editor);
                Tab viewTab = tab(view);
                Tab editorTab = new Tab("Dirty");
                NbfxTabPane.setDocument(editorTab, editor.document());
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("unused"), List.of(viewTab, editorTab), editorTab);

                f.manager.windows().getFirst().close();

                assertEquals(1, viewClosed.get());
                assertEquals(1, editorClosed.get());
                assertTrue(f.contentManager.openContent().isEmpty());
                assertFalse(NbfxTabPane.tabPanes().contains(pane));
            } finally {
                NbfxTabPane.removeViewLifecycle(viewLifecycle);
                NbfxTabPane.removeEditorLifecycle(editorLifecycle);
                f.close();
            }
            return null;
        });
    }

    @Test
    public void visibleRestoredEditorCloseConfirmsOnce() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            AtomicInteger confirmations = new AtomicInteger();
            Fixture f = new Fixture(documents -> {
                confirmations.incrementAndGet();
                return true;
            });
            try {
                EditorContent content = new EditorContent(dirtyDocument());
                f.contentManager.open(content);
                Tab tab = new Tab("Dirty");
                NbfxTabPane.setDocument(tab, content.document());
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("unused"), List.of(tab), tab);

                f.manager.windows().getFirst().close();

                assertEquals(1, confirmations.get());
                assertTrue(f.manager.windows().isEmpty());
                assertFalse(NbfxTabPane.tabPanes().contains(pane));
            } finally {
                f.close();
            }
            return null;
        });
    }

    @Test
    public void hiddenRestoredEditorCloseConfirmationCanCancel() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            AtomicBoolean allowClose = new AtomicBoolean();
            AtomicInteger confirmations = new AtomicInteger();
            AtomicInteger shown = new AtomicInteger();
            Fixture f = new Fixture(documents -> {
                confirmations.incrementAndGet();
                assertEquals(1, documents.size());
                assertTrue(documents.getFirst().isModified());
                return allowClose.get();
            });
            try {
                EditorDocument document = dirtyDocument();
                EditorContent content = new EditorContent(document);
                f.contentManager.open(content);
                Tab tab = new Tab("Dirty");
                NbfxTabPane.setDocument(tab, document);
                NbfxTabPane pane = (NbfxTabPane) SessionRestorer.restoreDetachedPane(
                        detachedLayout("unused"), List.of(tab), tab);
                DockWindow window = f.manager.windows().getFirst();
                Stage stage = NbfxTabPane.stageOf(pane);
                stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                window.hide();

                window.close();

                assertEquals(1, confirmations.get());
                assertEquals(List.of(window), f.manager.windows());
                assertFalse(stage.isShowing());
                assertEquals(0, shown.get());
                assertSame(pane, tab.getTabPane());

                allowClose.set(true);
                window.close();

                assertEquals(2, confirmations.get());
                assertTrue(f.manager.windows().isEmpty());
                assertFalse(NbfxTabPane.tabPanes().contains(pane));
                assertTrue(NbfxTabPane.componentPane() != null);
                assertTrue(NbfxTabPane.componentPane() != pane);
                assertEquals(0, shown.get());
            } finally {
                f.close();
            }
            return null;
        });
    }

    private static void unregisterOtherMainPanes(NbfxTabPane main) {
        for (TabPane pane : List.copyOf(NbfxTabPane.tabPanes())) {
            if (pane != main && NbfxTabPane.roleOf(pane) == PaneRole.MAIN) {
                NbfxTabPane.unregister(pane);
            }
        }
    }

    private static PaneLayout savedDetached(AppState appState) {
        return appState.getSessionLayout().panes().stream()
                .filter(layout -> layout.role() == PaneRole.DETACHED)
                .findFirst().orElseThrow();
    }

    private static PaneLayout hiddenDetachedLayout(String viewId) {
        return detachedLayout(viewId).withFloatingOptions(new PaneLayout.FloatingOptions(
                null, null, WindowClosePolicy.HIDE, true, false));
    }

    private static EditorDocument restorableDocument(FileObject file) {
        return document(file, false);
    }

    private static EditorDocument dirtyDocument() {
        return document(null, true);
    }

    private static EditorDocument document(FileObject file, boolean modified) {
        return (EditorDocument) Proxy.newProxyInstance(EditorDocument.class.getClassLoader(),
                new Class<?>[]{EditorDocument.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isModified" -> modified;
                    case "getTitle" -> "Dirty";
                    case "getFileObject" -> file;
                    case "getNode" -> new Region();
                    case "getLookup" -> Lookup.EMPTY;
                    case "sharesContentWith" -> false;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "DirtyEditorDocument";
                    default -> {
                        Class<?> type = method.getReturnType();
                        if (type == boolean.class) {
                            yield false;
                        }
                        if (type == int.class) {
                            yield 0;
                        }
                        if (type == long.class) {
                            yield 0L;
                        }
                        if (type == double.class) {
                            yield 0d;
                        }
                        yield null;
                    }
                });
    }

    @Test
    public void sessionOverridesDetachedPaneGeometryAndOptions() {
        DockGroupId group = DockGroupId.of("product:detached-session");
        WindowId windowId = WindowId.of(group.namespace() + ":window." + group.name());
        PaneLayout pane = new PaneLayout(PaneRole.DETACHED, 1, 2, 300, 200, List.of(), -1,
                null, null, new PaneLayout.FloatingOptions("old", WindowDecoration.NATIVE,
                        WindowClosePolicy.CLOSE_CONTENT, true, true, null), group);
        Layout layout = new Layout(List.of(pane), -1);
        WindowState windowState = new WindowState(List.of(), 10, 20, 640, 480, false, Map.of(),
                "presentation");
        SessionState session = new SessionState(windowId, List.of(
                SessionWindowState.main(new WindowState(List.of(), Double.NaN, Double.NaN,
                        0, 0, false, Map.of())),
                new SessionWindowState(windowId, WindowKind.FLOATING, windowState, false, "T",
                        WindowDecoration.UNDECORATED, WindowClosePolicy.HIDE, false, true)));

        PaneLayout merged = SessionRestorer.applySession(layout, session).panes().get(0);

        assertEquals(10d, merged.x(), 0.0d);
        assertEquals(20d, merged.y(), 0.0d);
        assertEquals(640d, merged.width(), 0.0d);
        assertEquals(480d, merged.height(), 0.0d);
        assertEquals("presentation", merged.floatingOptions().profileId());
        assertEquals(WindowDecoration.UNDECORATED, merged.floatingOptions().decoration());
        assertEquals(WindowClosePolicy.HIDE, merged.floatingOptions().closePolicy());
        assertEquals(Boolean.FALSE, merged.floatingOptions().resizable());
        assertFalse(merged.floatingOptions().visible());
    }

    @Test
    public void legacyFloatingPaneWithPreOptionsEntryUsesSafeDefaults() {
        DockGroupId group = DockGroupId.of("product:legacy-detached");
        WindowId windowId = WindowId.of(group.namespace() + ":window." + group.name());
        PaneLayout pane = new PaneLayout(PaneRole.DETACHED, 1, 2, 300, 200, List.of(), -1,
                null, null, null, group);
        Layout layout = new Layout(List.of(pane), -1);
        SessionState session = new SessionState(windowId, List.of(
                SessionWindowState.main(new WindowState(List.of(), Double.NaN, Double.NaN,
                        0, 0, false, Map.of())),
                new SessionWindowState(windowId, WindowKind.FLOATING,
                        new WindowState(List.of(), 10, 20, 640, 480, false, Map.of()))));

        PaneLayout merged = SessionRestorer.applySession(layout, session).panes().get(0);

        assertEquals(10d, merged.x(), 0.0d);
        assertTrue(merged.floatingOptions().resizable());
        assertTrue(merged.floatingOptions().visible());
        assertEquals(WindowClosePolicy.CLOSE_CONTENT, merged.floatingOptions().closePolicy());
    }

    @Test
    public void unmatchedFloatingEntryKeepsLayout() {
        DockGroupId group = DockGroupId.of("product:unmatched-detached");
        PaneLayout pane = new PaneLayout(PaneRole.DETACHED, 1, 2, 300, 200, List.of(), -1,
                null, null, new PaneLayout.FloatingOptions(null, null,
                        WindowClosePolicy.HIDE, true, false, null), group);
        Layout layout = new Layout(List.of(pane), -1);
        SessionState session = SessionState.of(new WindowState(List.of(), Double.NaN, Double.NaN,
                0, 0, false, Map.of()));

        assertSame(layout, SessionRestorer.applySession(layout, session));
    }

    private static PaneLayout detachedLayout(String viewId) {
        return new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                List.of(TabEntry.view(viewId)), 0).withKind(PaneKind.EDITOR);
    }

    private static Tab tab(ViewContent content) {
        Tab tab = new Tab(content.title());
        NbfxTabPane.setViewId(tab, content.view().getId());
        tab.getProperties().put(NbfxTabPane.VIEW_PROVIDER_KEY, content.view());
        return tab;
    }
}
