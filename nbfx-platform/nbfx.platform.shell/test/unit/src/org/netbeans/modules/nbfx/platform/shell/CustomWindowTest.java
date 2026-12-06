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

import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.shell.CustomWindowProvider;
import org.netbeans.api.nbfx.shell.CustomWindowRestoration;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellProfileRegistry;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowContent;
import org.netbeans.api.nbfx.shell.WindowContentState;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.modules.nbfx.platform.content.DefaultContentManager;
import org.netbeans.modules.nbfx.platform.shell.AppState.WindowBounds;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.test.MockLookup;

import static org.junit.Assert.*;

public class CustomWindowTest {

    @Test
    public void createsEnumeratesAndClosesProductWindow() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager());
            WindowId id = WindowId.of("product:window.inspector");
            FakeContent content = new FakeContent(id);
            ShellChromeProfile profile = new ShellChromeProfile() {
                @Override public boolean includeMenu(String menuId) { return true; }
                @Override public boolean includeMenuItem(String menuId, String itemId) { return true; }
                @Override public boolean includeToolBar(String toolBarId) { return true; }
                @Override public String id() { return "product.inspector"; }
            };
            WindowOptions options = new WindowOptions(WindowKind.CUSTOM, profile, "Inspector",
                    null, null, false, 500, 350, true, false, null);
            DockWindow window = manager.createCustomWindow(id, options, content);
            try {
                assertEquals(id, window.id());
                assertEquals(WindowKind.CUSTOM, window.kind());
                assertSame(content, window.content());
                assertSame(content.root, window.content().root());
                assertNull(window.layout());
                assertTrue(window.window().isShowing());
                assertEquals("product.inspector", window.state().profileId());
                assertEquals("custom", window.content().lookup().lookup(String.class));
                assertEquals(java.util.List.of(window), manager.windows());

                assertThrows(IllegalArgumentException.class,
                        () -> manager.createCustomWindow(id, options, new FakeContent(id)));
                assertThrows(IllegalArgumentException.class,
                        () -> manager.createCustomWindow(WindowId.of("product:window.other"), options, content));

                window.hide();
                assertFalse(window.window().isShowing());
                assertEquals(java.util.List.of(window), manager.windows());
                assertFalse(content.closed);
                window.show();
                assertTrue(window.window().isShowing());
            } finally {
                window.close();
            }
            assertFalse(window.window().isShowing());
            assertTrue(content.closed);
            assertTrue(manager.windows().isEmpty());
            assertThrows(IllegalStateException.class, window::show);
            return null;
        });
    }

    @Test
    public void customCloseCanHideAndRejectsRedockPolicy() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager());
            WindowId id = WindowId.of("product:window.hide");
            FakeContent content = new FakeContent(id);
            WindowOptions options = new WindowOptions(WindowKind.CUSTOM, null, "Hide",
                    null, null, false, 400, 300, true, false, null, WindowClosePolicy.HIDE);
            DockWindow window = manager.createCustomWindow(id, options, content);
            assertEquals("presentation", window.state().profileId());
            assertEquals(StageStyle.UNDECORATED, ((Stage) window.window()).getStyle());
            window.close();
            assertFalse(window.window().isShowing());
            assertFalse(content.closed);
            assertEquals(java.util.List.of(window), manager.windows());

            WindowOptions redock = new WindowOptions(WindowKind.CUSTOM, null, "Redock",
                    null, null, false, 400, 300, true, false, null, WindowClosePolicy.REDOCK);
            assertThrows(IllegalArgumentException.class, () -> manager.createCustomWindow(
                    WindowId.of("product:window.redock"), redock, new FakeContent(id)));
            return null;
        });
    }

    @Test
    public void remembersCustomWindowBoundsAcrossManagers() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-bounds-" + System.nanoTime());
            AppState appState = new AppState(prefs);
            WindowId id = WindowId.of("product:window.bounds");
            WindowOptions options = new WindowOptions(WindowKind.CUSTOM, null, "Bounds",
                    null, null, false, 300, 200, true, true, null);
            DockWindow first = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState)
                    .createCustomWindow(id, options, new FakeContent(id));
            try {
                Stage stage = (Stage) first.window();
                stage.setX(50);
                stage.setY(60);
                stage.setWidth(640);
                stage.setHeight(480);
                first.hide();
            } finally {
                first.close();
            }

            WindowOptions differentDefaults = new WindowOptions(WindowKind.CUSTOM, null, "Bounds",
                    null, null, false, 200, 100, true, true, null);
            DockWindow restored = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState)
                    .createCustomWindow(id, differentDefaults, new FakeContent(id));
            try {
                Stage stage = (Stage) restored.window();
                assertEquals(50, stage.getX(), 0.001);
                assertEquals(60, stage.getY(), 0.001);
                assertEquals(640, stage.getWidth(), 0.001);
                assertEquals(480, stage.getHeight(), 0.001);
                assertEquals("presentation", restored.state().profileId());
                assertEquals(StageStyle.UNDECORATED, stage.getStyle());
            } finally {
                restored.close();
                try {
                    prefs.removeNode();
                } catch (java.util.prefs.BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void reconcilesHiddenCustomWindowWhenProductRecreatesContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-session-" + System.nanoTime());
            NbfxTabPane main = new NbfxTabPane(org.netbeans.api.nbfx.shell.PaneRole.MAIN);
            DockRuntime runtime = null;
            try {
                AppState appState = new AppState(prefs);
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(org.netbeans.api.nbfx.shell.PaneRole.MAIN.name(), main);
                Docking.create(new WindowComposition(List.of(), null), panes);
                runtime = Docking.runtime();
                DefaultWindowManager firstManager = new DefaultWindowManager(new DefaultContentManager(),
                        () -> java.util.List.of(), () -> null, appState);
                runtime.setWindowManager(firstManager);
                WindowId id = WindowId.of("product:window.session");
                WindowOptions options = new WindowOptions(WindowKind.CUSTOM, null, "Session",
                        null, null, false, 300, 200, true, true, null);
                DockWindow first = firstManager.createCustomWindow(id, options, new FakeContent(id));
                Stage firstStage = (Stage) first.window();
                firstStage.setX(50);
                firstStage.setY(60);
                firstStage.setWidth(640);
                firstStage.setHeight(480);
                first.hide();
                new SessionRestorer(appState, _ -> null, () -> null).captureSession(null, null);

                DefaultWindowManager secondManager = new DefaultWindowManager(new DefaultContentManager(),
                        () -> java.util.List.of(), () -> null, appState);
                FakeContent secondContent = new FakeContent(id);
                DockWindow restored = secondManager.createCustomWindow(id, options, secondContent);
                Stage restoredStage = (Stage) restored.window();
                assertFalse(restoredStage.isShowing());
                assertSame(secondContent, restored.content());
                assertEquals(50, restoredStage.getX(), 0.001);
                assertEquals(60, restoredStage.getY(), 0.001);
                assertEquals(640, restoredStage.getWidth(), 0.001);
                assertEquals(480, restoredStage.getHeight(), 0.001);
                restored.show();
                secondManager.captureCustomWindows(appState);

                DefaultWindowManager thirdManager = new DefaultWindowManager(new DefaultContentManager(),
                        () -> java.util.List.of(), () -> null, appState);
                DockWindow visible = thirdManager.createCustomWindow(id, options, new FakeContent(id));
                assertTrue(visible.window().isShowing());
                visible.close();
                assertNull(appState.customWindowState(id));

                DefaultWindowManager fourthManager = new DefaultWindowManager(new DefaultContentManager(),
                        () -> java.util.List.of(), () -> null, appState);
                DockWindow recreated = fourthManager.createCustomWindow(id, options, new FakeContent(id));
                assertTrue("a closed custom window is not restored hidden", recreated.window().isShowing());
                first.close();
                restored.close();
                recreated.close();
            } finally {
                if (runtime != null) {
                    runtime.dispose();
                }
                NbfxTabPane.unregister(main);
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void customSessionDoesNotOverrideRememberBoundsFalse() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-no-bounds-" + System.nanoTime());
            try {
                AppState appState = new AppState(prefs);
                WindowId id = WindowId.of("product:window.no-bounds");
                appState.saveCustomWindowBounds(id, 10, 20, 900, 700);
                appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, false,
                        new AppState.WindowBounds(10, 20, 900, 700, false), false)));
                WindowOptions options = new WindowOptions(WindowKind.CUSTOM, null, "No bounds",
                        null, null, false, 320, 240, true, true, null);
                DockWindow window = new DefaultWindowManager(new DefaultContentManager(),
                        () -> java.util.List.of(), () -> null, appState)
                        .createCustomWindow(id, options, new FakeContent(id));
                try {
                    Stage stage = (Stage) window.window();
                    assertFalse(stage.isShowing());
                    assertEquals(320, stage.getWidth(), 0.001);
                    assertEquals(240, stage.getHeight(), 0.001);
                } finally {
                    window.close();
                }
            } finally {
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void automaticallyRestoresContentAndSafeOptionsThroughProvider() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-provider-" + System.nanoTime());
            NbfxTabPane main = new NbfxTabPane(org.netbeans.api.nbfx.shell.PaneRole.MAIN);
            DockRuntime runtime = null;
            DefaultWindowManager originalManager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, new AppState(prefs));
            DefaultWindowManager restoredManager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, null);
            DockWindow original = null;
            DockWindow restored = null;
            MockLookup.setInstances();
            try {
                AppState appState = new AppState(prefs);
                originalManager = new DefaultWindowManager(new DefaultContentManager(),
                        () -> java.util.List.of(), () -> null, appState);
                restoredManager = new DefaultWindowManager(new DefaultContentManager(),
                        () -> java.util.List.of(), () -> null, appState);
                WindowId id = WindowId.of("product:window.automatic");
                Map<String, String> payload = Map.of("selection", "saved", "empty", "");
                LayoutNode layout = new LayoutNode.Group(DockGroupId.of("product:inspector"));
                WindowOptions options = new WindowOptions(WindowKind.CUSTOM,
                        ShellProfileRegistry.find("presentation").orElseThrow(), "Saved\tTitle",
                        null, null, false, 300, 200, false, true, WindowDecoration.UNDECORATED,
                        WindowClosePolicy.HIDE);
                original = originalManager.createCustomWindow(id, options, new FakeContent(id, payload, layout));
                Stage originalStage = (Stage) original.window();
                originalStage.setX(70);
                originalStage.setY(80);
                originalStage.setWidth(800);
                originalStage.setHeight(600);
                original.hide();
                originalManager.captureCustomWindows(appState);
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(org.netbeans.api.nbfx.shell.PaneRole.MAIN.name(), main);
                Docking.create(new WindowComposition(List.of(), null), panes);
                runtime = Docking.runtime();
                runtime.setWindowManager(restoredManager);
                FakeContent restoredContent = new FakeContent(id);
                AtomicReference<WindowContentState> received = new AtomicReference<>();
                CustomWindowProvider provider = new CustomWindowProvider() {
                    @Override
                    public boolean supports(WindowId windowId) {
                        return id.equals(windowId);
                    }

                    @Override
                    public CustomWindowRestoration restore(WindowId windowId, WindowContentState state) {
                        received.set(state);
                        WindowOptions defaults = new WindowOptions(WindowKind.CUSTOM, null, "Current",
                                null, null, false, 400, 300, true, true, null);
                        return new CustomWindowRestoration(defaults, restoredContent);
                    }
                };
                MockLookup.setInstances(provider);

                new SessionRestorer(appState, _ -> null, () -> null).restoreSession(null);

                assertEquals(1, restoredManager.windows().size());
                restored = restoredManager.windows().getFirst();
                Stage stage = (Stage) restored.window();
                assertFalse(stage.isShowing());
                assertSame(restoredContent, restored.content());
                assertEquals(id, received.get().windowId());
                assertEquals(payload, received.get().payload());
                assertEquals(layout, received.get().layout());
                assertEquals(layout, appState.customWindowState(id).layout());
                assertEquals("Saved\tTitle", ((CustomWindow) restored).options().title());
                assertEquals("presentation", restored.state().profileId());
                assertEquals(StageStyle.UNDECORATED, stage.getStyle());
                assertEquals(WindowClosePolicy.HIDE, ((CustomWindow) restored).options().closePolicy());
                assertFalse(stage.isResizable());
                assertEquals(70, stage.getX(), 0.001);
                assertEquals(80, stage.getY(), 0.001);
                assertEquals(800, stage.getWidth(), 0.001);
                assertEquals(600, stage.getHeight(), 0.001);
                assertFalse(restoredManager.canUndo());
            } finally {
                MockLookup.setInstances();
                if (restored != null) {
                    disposeCustomWindow(restoredManager, restored);
                }
                if (original != null) {
                    disposeCustomWindow(originalManager, original);
                }
                if (runtime != null) {
                    runtime.dispose();
                }
                NbfxTabPane.unregister(main);
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void longIdentityBoundsAndCloseDoNotBreakCleanup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-long-bounds-" + System.nanoTime());
            AppState appState = new AppState(prefs);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState);
            DockWindow window = null;
            try {
                WindowId id = WindowId.of("product:" + "b".repeat(42));
                FakeContent content = new FakeContent(id);
                WindowOptions options = new WindowOptions(WindowKind.CUSTOM, null, "Long",
                        null, null, false, 400, 300, true, true, null);
                window = manager.createCustomWindow(id, options, content);
                Stage stage = (Stage) window.window();
                stage.setX(30);
                stage.setY(40);
                stage.setWidth(700);
                stage.setHeight(500);
                window.hide();
                assertEquals(700, appState.customWindowBounds(id).width(), 0.001);
                window.close();
                assertTrue(content.closed);
                assertTrue(manager.windows().isEmpty());
                assertNull(appState.customWindowState(id));
            } finally {
                if (window != null && manager.windows().contains(window)) {
                    disposeCustomWindow(manager, window);
                }
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void failedContentSavePreservesLastGoodPayload() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-save-failure-" + System.nanoTime());
            AppState appState = new AppState(prefs);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState);
            DockWindow window = null;
            try {
                WindowId id = WindowId.of("product:window.save-failure");
                FakeContent content = new FakeContent(id, Map.of("selection", "good"));
                WindowOptions options = new WindowOptions(WindowKind.CUSTOM, null, "Save",
                        null, null, false, 400, 300, true, true, null);
                window = manager.createCustomWindow(id, options, content);
                manager.captureCustomWindows(appState);
                content.failSave = true;
                manager.captureCustomWindows(appState);
                assertEquals(Map.of("selection", "good"),
                        appState.customWindowState(id).contentState());
            } finally {
                if (window != null) {
                    disposeCustomWindow(manager, window);
                }
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void failedProviderContentIsClosedAndDescriptorPreserved() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-provider-failure-" + System.nanoTime());
            AppState appState = new AppState(prefs);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState);
            MockLookup.setInstances();
            try {
                WindowId id = WindowId.of("product:window.provider-failure");
                appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, false,
                        new WindowBounds(0, 0, 400, 300, false), true)));
                FakeContent content = new FakeContent(id);
                new Scene(content.root());
                CustomWindowProvider provider = new CustomWindowProvider() {
                    @Override
                    public boolean supports(WindowId windowId) {
                        return id.equals(windowId);
                    }

                    @Override
                    public CustomWindowRestoration restore(WindowId windowId, WindowContentState state) {
                        return new CustomWindowRestoration(new WindowOptions(WindowKind.CUSTOM, null, null,
                                null, null, false, 400, 300, true, true, null), content);
                    }
                };
                MockLookup.setInstances(provider);

                manager.restoreCustomWindows(appState);

                assertTrue(content.closed);
                assertTrue(manager.windows().isEmpty());
                manager.captureCustomWindows(appState);
                assertNotNull(appState.customWindowState(id));
            } finally {
                MockLookup.setInstances();
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void missingOrAmbiguousProviderSkipsWithoutFailingStartup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-provider-missing-" + System.nanoTime());
            AppState appState = new AppState(prefs);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState);
            DockWindow restored = null;
            MockLookup.setInstances();
            try {
                WindowId id = WindowId.of("product:window.no-provider");
                appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, false,
                        new WindowBounds(0, 0, 400, 300, false), true)));
                manager.restoreCustomWindows(appState);
                assertTrue(manager.windows().isEmpty());
                manager.captureCustomWindows(appState);
                assertNotNull(appState.customWindowState(id));

                AtomicInteger calls = new AtomicInteger();
                CustomWindowProvider first = provider(id, calls);
                CustomWindowProvider second = provider(id, calls);
                MockLookup.setInstances(first, second);
                manager.restoreCustomWindows(appState);
                assertTrue(manager.windows().isEmpty());
                assertEquals(0, calls.get());
                manager.captureCustomWindows(appState);
                assertNotNull(appState.customWindowState(id));

                MockLookup.setInstances(first);
                manager.restoreCustomWindows(appState);
                assertEquals(1, manager.windows().size());
                restored = manager.windows().getFirst();
                assertEquals(1, calls.get());
            } finally {
                MockLookup.setInstances();
                if (restored != null) {
                    disposeCustomWindow(manager, restored);
                }
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void invalidPersistedRedockUsesProviderClosePolicy() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-invalid-redock-" + System.nanoTime());
            AppState appState = new AppState(prefs);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState);
            DockWindow restored = null;
            MockLookup.setInstances();
            try {
                WindowId id = WindowId.of("product:window.invalid-redock");
                appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, false,
                        new WindowBounds(0, 0, 400, 300, false), true,
                        null, null, null, WindowClosePolicy.REDOCK, null, Map.of())));
                MockLookup.setInstances(new CustomWindowProvider() {
                    @Override
                    public boolean supports(WindowId windowId) {
                        return id.equals(windowId);
                    }

                    @Override
                    public CustomWindowRestoration restore(WindowId windowId, WindowContentState state) {
                        return new CustomWindowRestoration(new WindowOptions(WindowKind.CUSTOM, null, null,
                                null, null, false, 400, 300, true, true, null, WindowClosePolicy.HIDE),
                                new FakeContent(id));
                    }
                });

                manager.restoreCustomWindows(appState);

                restored = manager.windows().getFirst();
                assertEquals(WindowClosePolicy.HIDE, ((CustomWindow) restored).options().closePolicy());
            } finally {
                MockLookup.setInstances();
                if (restored != null) {
                    disposeCustomWindow(manager, restored);
                }
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    @Test
    public void productCreatedWindowWinsOverAutomaticRestore() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Preferences prefs = Preferences.userRoot().node("nbfx-custom-provider-duplicate-" + System.nanoTime());
            AppState appState = new AppState(prefs);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager(),
                    () -> java.util.List.of(), () -> null, appState);
            DockWindow window = null;
            MockLookup.setInstances();
            try {
                WindowId id = WindowId.of("product:window.already-created");
                appState.saveCustomWindows(List.of(new AppState.CustomWindowState(id, false,
                        new WindowBounds(0, 0, 400, 300, false), true)));
                WindowOptions options = new WindowOptions(WindowKind.CUSTOM, null, "Product",
                        null, null, false, 400, 300, true, true, null);
                window = manager.createCustomWindow(id, options, new FakeContent(id));
                AtomicInteger calls = new AtomicInteger();
                MockLookup.setInstances(provider(id, calls));

                manager.restoreCustomWindows(appState);

                assertEquals(1, manager.windows().size());
                assertSame(window, manager.windows().getFirst());
                assertEquals(0, calls.get());
            } finally {
                MockLookup.setInstances();
                if (window != null) {
                    disposeCustomWindow(manager, window);
                }
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return null;
        });
    }

    private static CustomWindowProvider provider(WindowId id, AtomicInteger calls) {
        return new CustomWindowProvider() {
            @Override
            public boolean supports(WindowId windowId) {
                return id.equals(windowId);
            }

            @Override
            public CustomWindowRestoration restore(WindowId windowId, WindowContentState state) {
                calls.incrementAndGet();
                return new CustomWindowRestoration(new WindowOptions(WindowKind.CUSTOM, null, null,
                        null, null, false, 400, 300, true, true, null), new FakeContent(id));
            }
        };
    }

    private static void disposeCustomWindow(DefaultWindowManager manager, DockWindow window) {
        manager.removeCustomWindow((CustomWindow) window);
        window.content().close();
        Stage stage = (Stage) window.window();
        stage.setOnCloseRequest(null);
        stage.close();
    }

    private static final class FakeContent implements WindowContent {

        private final WindowId id;
        private final StackPane root = new StackPane();
        private final Map<String, String> payload;
        private final LayoutNode layout;
        private boolean closed;
        private boolean failSave;

        FakeContent(WindowId id) {
            this(id, Map.of(), null);
        }

        FakeContent(WindowId id, Map<String, String> payload) {
            this(id, payload, null);
        }

        FakeContent(WindowId id, Map<String, String> payload, LayoutNode layout) {
            this.id = id;
            this.payload = Map.copyOf(payload);
            this.layout = layout;
        }

        @Override
        public StackPane root() {
            return root;
        }

        @Override
        public Lookup lookup() {
            return Lookups.singleton("custom");
        }

        @Override
        public WindowContentState saveState() {
            if (failSave) {
                throw new IllegalStateException("save failed");
            }
            return new WindowContentState(id, layout, payload);
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
