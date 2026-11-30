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

import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import java.util.List;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.junit.Test;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowContent;
import org.netbeans.api.nbfx.shell.WindowContentState;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.modules.nbfx.platform.content.DefaultContentManager;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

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

    private static final class FakeContent implements WindowContent {

        private final WindowId id;
        private final StackPane root = new StackPane();
        private boolean closed;

        FakeContent(WindowId id) {
            this.id = id;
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
            return WindowContentState.empty(id, null);
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
