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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import javafx.application.ColorScheme;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicy;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicyProvider;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellFrame;
import org.netbeans.api.nbfx.shell.ShellProvider;
import org.netbeans.api.nbfx.shell.ShellRegionContext;
import org.netbeans.api.nbfx.shell.ShellRegionHost;
import org.netbeans.api.nbfx.shell.ShellRegionKind;
import org.netbeans.api.nbfx.shell.ShellRegionSpec;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.modules.nbfx.platform.design.DesignSystem;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The live theme matrix: main shell scene, detached panes, shell dialogs and their embedded
 * counterparts follow theme, mode and accent changes (or stay neutral under a host theme).
 */
public class ThemeLiveMatrixTest {

    private static final String THEME_PACKAGE = "org/netbeans/modules/nbfx/platform/theme/";
    private static final String DIALOG_STYLESHEET =
            "org/netbeans/modules/nbfx/platform/shell/dialogs.css";

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void mainShellSceneFollowsLiveThemeModeAndAccentChanges() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            Preferences prefs = Preferences.userRoot().node(
                    "org/netbeans/modules/nbfx/shell-theme-matrix-main/" + System.nanoTime());
            openTheme(manager);
            Set<TabPane> panesBefore = Set.copyOf(NbfxTabPane.tabPanes());
            Application application = null;
            try {
                ShellProvider provider = (context, profile) -> new Frame(context);
                ChromeProfilePolicy chrome = new ChromeProfilePolicy("product:chrome",
                        Map.of(WindowKind.MAIN, "main"), "main");
                application = new Application(provider,
                        Lookups.fixed((ChromeProfilePolicyProvider) () -> chrome),
                        new org.netbeans.modules.nbfx.platform.docking.ViewStateStore(prefs));
                application.start(new Stage());
                Stage stage = application.stage();
                Scene scene = stage.getScene();
                assertNotNull("main scene", scene);
                assertTrue("standalone shell installs the theme", manager.isInstalled());
                assertTrue("the default shell uses the neutral design system",
                        scene.getStylesheets().contains(DesignSystem.stylesheet()));
                assertTrue(scene.getStylesheets().contains(NbfxTabPane.stylesheet()));
                String light = themeUrl(manager, "light");
                assertSceneTheme(scene, light, ColorScheme.LIGHT);

                manager.setMode(ThemeMode.DARK);
                String dark = themeUrl(manager, "dark");
                assertEquals("dark", manager.theme().getValue().id());
                assertSceneTheme(scene, dark, ColorScheme.DARK);
                assertFalse(scene.getStylesheets().contains(light));

                manager.setAccentScheme("teal");
                String darkTeal = resource(THEME_PACKAGE + "accents/dark/teal.css");
                assertTrue(scene.getStylesheets().contains(darkTeal));
                assertEquals("accent overlay follows the active theme stylesheet",
                        scene.getStylesheets().indexOf(dark) + 1,
                        scene.getStylesheets().indexOf(darkTeal));

                manager.setTheme("high-contrast");
                String contrast = themeUrl(manager, "high-contrast");
                assertSceneTheme(scene, contrast, ColorScheme.DARK);
                assertFalse(scene.getStylesheets().contains(dark));
                assertEquals(scene.getStylesheets().indexOf(contrast) + 1,
                        scene.getStylesheets().indexOf(darkTeal));

                manager.setMode(ThemeMode.LIGHT);
                assertEquals("light", manager.theme().getValue().id());
                assertSceneTheme(scene, light, ColorScheme.LIGHT);
                assertFalse(scene.getStylesheets().contains(contrast));
                String lightTeal = resource(THEME_PACKAGE + "accents/light/teal.css");
                assertTrue(scene.getStylesheets().contains(lightTeal));
                assertFalse(scene.getStylesheets().contains(darkTeal));

                manager.setTheme("solarized-dark");
                String solarized = themeUrl(manager, "solarized-dark");
                assertEquals(ThemeMode.DARK, manager.mode());
                assertSceneTheme(scene, solarized, ColorScheme.DARK);
                assertFalse(scene.getStylesheets().contains(light));
                assertTrue(scene.getStylesheets().contains(darkTeal));
            } finally {
                if (application != null) {
                    try {
                        DockRuntime runtime = application.getDockRuntime();
                        if (runtime != null) {
                            Docking.clear(runtime);
                            runtime.dispose();
                        }
                    } finally {
                        application.stage().hide();
                    }
                }
                for (TabPane pane : NbfxTabPane.tabPanes()) {
                    if (!panesBefore.contains(pane)) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                restoreTheme(manager, prefs);
            }
            return null;
        });
    }

    @Test
    public void detachedWindowFollowsLiveThemeChangesIncludingWhileHidden()
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            openTheme(manager);
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane floating = null;
            DockRuntime runtime = null;
            try {
                Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                Docking.create(new WindowComposition(List.of(), null), panes);
                runtime = Docking.runtime();
                Tab tab = new Tab("Detached");
                NbfxTabPane.attachTab(main, tab);
                floating = NbfxTabPane.floatTab(tab, 20, 30, 320, 200);
                Stage stage = NbfxTabPane.stageOf(floating);
                assertNotNull("detached stage", stage);
                assertTrue(stage.isShowing());
                Scene scene = stage.getScene();
                assertTrue(scene.getStylesheets().contains(NbfxTabPane.stylesheet()));
                String light = themeUrl(manager, "light");
                assertSceneTheme(scene, light, ColorScheme.LIGHT);

                manager.setMode(ThemeMode.DARK);
                String dark = themeUrl(manager, "dark");
                assertSceneTheme(scene, dark, ColorScheme.DARK);
                assertFalse(scene.getStylesheets().contains(light));

                stage.hide();
                manager.setTheme("solarized-dark");
                String solarized = themeUrl(manager, "solarized-dark");
                assertSceneTheme(scene, solarized, ColorScheme.DARK);
                assertFalse(scene.getStylesheets().contains(dark));
                manager.setAccentScheme("purple");
                assertTrue(scene.getStylesheets().contains(
                        resource(THEME_PACKAGE + "accents/dark/purple.css")));
                stage.show();
                assertEquals(solarized,
                        scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));
            } finally {
                if (floating != null) {
                    NbfxTabPane.closeFloatingPane(floating, false);
                    NbfxTabPane.unregister(floating);
                }
                NbfxTabPane.unregister(main);
                if (runtime != null) {
                    Docking.clear(runtime);
                    runtime.dispose();
                }
                restoreTheme(manager, null);
            }
            return null;
        });
    }

    @Test
    public void embeddedDetachedWindowStaysThemeNeutral() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            manager.dispose();
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane floating = null;
            DockRuntime runtime = null;
            try {
                Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                Docking.create(new WindowComposition(List.of(), null), panes, false);
                runtime = Docking.runtime();
                Tab tab = new Tab("Embedded detached");
                NbfxTabPane.attachTab(main, tab);
                floating = NbfxTabPane.floatTab(tab, 20, 30, 320, 200);
                Scene scene = NbfxTabPane.stageOf(floating).getScene();
                assertTrue(scene.getStylesheets().contains(NbfxTabPane.stylesheet()));
                assertNoTheme(scene);
                assertFalse(manager.isInstalled());
            } finally {
                if (floating != null) {
                    NbfxTabPane.closeFloatingPane(floating, false);
                    NbfxTabPane.unregister(floating);
                }
                NbfxTabPane.unregister(main);
                if (runtime != null) {
                    Docking.clear(runtime);
                    runtime.dispose();
                }
                manager.dispose();
            }
            return null;
        });
    }

    @Test
    public void shellDialogFollowsLiveThemeChanges() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            openTheme(manager);
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            DockRuntime runtime = null;
            Dialog<Void> dialog = null;
            try {
                Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                Docking.create(new WindowComposition(List.of(), null), panes);
                runtime = Docking.runtime();
                dialog = new Dialog<>();
                dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
                ShellDialogSupport.install(dialog, "Theme matrix");
                dialog.show();
                Scene scene = dialog.getDialogPane().getScene();
                assertNotNull("dialog scene", scene);
                assertTrue("dialog stylesheet",
                        dialog.getDialogPane().getStylesheets().contains(resource(DIALOG_STYLESHEET)));
                String light = themeUrl(manager, "light");
                assertSceneTheme(scene, light, ColorScheme.LIGHT);

                manager.setMode(ThemeMode.DARK);
                String dark = themeUrl(manager, "dark");
                assertSceneTheme(scene, dark, ColorScheme.DARK);
                assertFalse(scene.getStylesheets().contains(light));

                manager.setAccentScheme("purple");
                String purple = resource(THEME_PACKAGE + "accents/dark/purple.css");
                assertTrue(scene.getStylesheets().contains(purple));
                assertEquals(scene.getStylesheets().indexOf(dark) + 1,
                        scene.getStylesheets().indexOf(purple));
            } finally {
                if (dialog != null) {
                    dialog.close();
                }
                NbfxTabPane.unregister(main);
                if (runtime != null) {
                    Docking.clear(runtime);
                    runtime.dispose();
                }
                restoreTheme(manager, null);
            }
            return null;
        });
    }

    @Test
    public void embeddedShellDialogStaysThemeNeutral() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            manager.dispose();
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            DockRuntime runtime = null;
            Dialog<Void> dialog = null;
            try {
                Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                Docking.create(new WindowComposition(List.of(), null), panes, false);
                runtime = Docking.runtime();
                dialog = new Dialog<>();
                dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
                ShellDialogSupport.install(dialog, "Embedded dialog");
                dialog.show();
                Scene scene = dialog.getDialogPane().getScene();
                assertNotNull("dialog scene", scene);
                assertTrue("dialog stylesheet",
                        dialog.getDialogPane().getStylesheets().contains(resource(DIALOG_STYLESHEET)));
                assertNoTheme(scene);
                assertFalse(manager.isInstalled());
            } finally {
                if (dialog != null) {
                    dialog.close();
                }
                NbfxTabPane.unregister(main);
                if (runtime != null) {
                    Docking.clear(runtime);
                    runtime.dispose();
                }
                manager.dispose();
            }
            return null;
        });
    }

    private static void openTheme(ThemeManager manager) {
        manager.configure(new ThemePolicy("test:open", "light", ThemeMode.LIGHT, true,
                List.of("default", "teal", "purple", "amber")));
        manager.setTheme("light");
        manager.setMode(ThemeMode.LIGHT);
        manager.setAccentScheme("default");
    }

    private static void restoreTheme(ThemeManager manager, Preferences prefs) {
        try {
            manager.configure(new ThemePolicy("test:open", "light", ThemeMode.LIGHT, true,
                    List.of("default", "teal", "purple", "amber")));
            manager.setTheme("light");
            manager.setMode(ThemeMode.LIGHT);
            manager.setAccentScheme("default");
            manager.dispose();
        } finally {
            if (prefs != null) {
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new AssertionError(ex);
                }
            }
        }
    }

    private static void assertSceneTheme(Scene scene, String theme, ColorScheme scheme) {
        assertTrue("scene contains theme " + theme + " in " + scene.getStylesheets(),
                scene.getStylesheets().contains(theme));
        assertEquals(theme, scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));
        assertEquals(scheme, scene.getPreferences().getColorScheme());
    }

    private static void assertNoTheme(Scene scene) {
        assertNull("scene property", scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));
        assertFalse("no NBFX theme stylesheets in " + scene.getStylesheets(),
                scene.getStylesheets().stream().anyMatch(sheet ->
                        sheet.contains("/themes/") || sheet.contains("accents/")
                                || sheet.equals(DesignSystem.stylesheet())
                                || sheet.contains("impl/defaults.css")));
    }

    private static String themeUrl(ThemeManager manager, String id) {
        Theme theme = manager.themes().stream().filter(candidate -> id.equals(candidate.id()))
                .findFirst().orElseThrow();
        return resource(theme.stylesheets().get(0).path());
    }

    private static String resource(String path) {
        java.net.URL url = ThemeLiveMatrixTest.class.getClassLoader().getResource(path);
        assertNotNull("resource " + path, url);
        return url.toExternalForm();
    }

    private static final class Application extends ShellApplication {

        private final ShellProvider provider;
        private final Lookup extra;

        private Application(ShellProvider provider, Lookup extra,
                org.netbeans.modules.nbfx.platform.docking.ViewStateStore stateStore) {
            super(stateStore);
            this.provider = provider;
            this.extra = extra;
        }

        @Override
        protected Lookup shellLookup() {
            return new ProxyLookup(Lookups.fixed(provider), extra, super.shellLookup());
        }
    }

    private static final class Frame implements ShellFrame {

        private final ShellContext context;
        private final ShellRegionHost host;
        private final StackPane root = new StackPane();
        private ShellRegionSpec dock;
        private Node dockNode;

        private Frame(ShellContext context) {
            this.context = context;
            this.host = context.lookup().lookup(ShellRegionHost.class);
        }

        @Override
        public Node root() {
            return root;
        }

        @Override
        public void setDockRoot(Node dockRoot) {
            dock = host.regions(context.profile()).stream()
                    .filter(region -> region.kind().equals(ShellRegionKind.DOCK))
                    .findFirst().orElseThrow();
            dockNode = host.mount(dock, new ShellRegionContext(context));
            root.getChildren().add(dockNode);
        }

        @Override
        public ShellRegionHost regions() {
            return host;
        }

        @Override
        public void close() {
            if (dock != null && dockNode != null) {
                host.dispose(dock, dockNode);
                root.getChildren().remove(dockNode);
                dock = null;
                dockNode = null;
            }
        }
    }
}
