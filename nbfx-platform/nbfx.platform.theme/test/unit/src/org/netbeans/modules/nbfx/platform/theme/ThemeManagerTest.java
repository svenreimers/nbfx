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
package org.netbeans.modules.nbfx.platform.theme;

import java.net.URL;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.layer.LayerPaths;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.api.nbfx.theme.ThemeScope;
import org.netbeans.modules.nbfx.platform.theme.impl.AccentSchemes;
import org.netbeans.modules.nbfx.platform.theme.impl.ThemeResources;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbPreferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** ThemeManager, live mode/accent updates, typed tokens and theme scopes. */
public class ThemeManagerTest {

    @After
    public void tearDown() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            if (manager != null && manager.policy().isPresent()) {
                manager.configure(new ThemePolicy("test:open", "light", ThemeMode.SYSTEM, true,
                        List.of("default", "teal", "purple", "amber")));
            }
            NbfxTheme.dispose();
            NbPreferences.forModule(NbfxTheme.class).remove("theme");
            NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
            AccentSchemes.clear();
            return null;
        });
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void registeredThemeParticipatesInDiscoveryLiveApplicationScopesAndPolicies()
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            String id = "custom-registered-dark-" + System.nanoTime();
            FileObject entry = registerTheme(id, "Registered Dark", ThemeMode.DARK);
            try {
                URL registeredUrl = ThemeManagerTest.class.getResource("registered-theme.css");
                assertNotNull("registered theme stylesheet", registeredUrl);
                String registered = registeredUrl.toExternalForm();

                assertTrue("registered theme is listed", NbfxTheme.themes().contains(id));
                Theme listed = manager.themes().stream().filter(theme -> id.equals(theme.id()))
                        .findFirst().orElseThrow();
                assertEquals("Registered Dark", listed.displayName());
                assertEquals(ThemeMode.DARK, listed.mode());
                assertNotNull(listed.tokens().color("-nbfx-accent"));
                assertEquals(registered,
                        ThemeResources.resolve(listed.stylesheets().get(0)).toExternalForm());

                manager.setTheme(id);
                Theme active = manager.theme().getValue();
                assertEquals(id, active.id());
                assertEquals("Registered Dark", active.displayName());
                assertEquals(ThemeMode.DARK, active.mode());
                assertEquals(ThemeMode.DARK, manager.mode());
                assertEquals(Color.web("#1A2B3C"), active.tokens().color("-nbfx-accent").orElseThrow());
                assertEquals("#1A2B3C", active.tokens().value("-nbfx-accent-text").orElseThrow());

                Scene scene = new Scene(new StackPane(), 200, 100);
                manager.attach(scene);
                assertTrue(scene.getStylesheets().contains(registered));
                assertEquals(registered,
                        scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));
                assertEquals(ColorScheme.DARK, scene.getPreferences().getColorScheme());

                manager.setTheme("light");
                assertFalse("switching away removes the registered stylesheet",
                        scene.getStylesheets().contains(registered));
                manager.setTheme(id);
                assertTrue(scene.getStylesheets().contains(registered));

                Pane root = new Pane();
                ThemeScope live = manager.createScope(root);
                try {
                    assertEquals(id, live.theme().id());
                    assertTrue(root.getStylesheets().contains(registered));
                    assertEquals(Color.web("#1A2B3C"),
                            live.tokens().color("-nbfx-accent").orElseThrow());
                } finally {
                    live.close();
                }
                assertFalse(root.getStylesheets().contains(registered));

                Pane explicitRoot = new Pane();
                ThemeScope explicit = manager.createScope(explicitRoot, listed);
                try {
                    assertEquals(id, explicit.theme().id());
                    assertTrue(explicitRoot.getStylesheets().contains(registered));
                } finally {
                    explicit.close();
                }
                assertFalse(explicitRoot.getStylesheets().contains(registered));

                NbPreferences.forModule(NbfxTheme.class).remove("theme");
                NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
                AccentSchemes.clear();
                ThemePolicy fixed = new ThemePolicy("product:registered", id, ThemeMode.DARK,
                        false, List.of("default"));
                manager.configure(fixed);
                assertEquals(id, manager.theme().getValue().id());
                assertEquals("Registered Dark", manager.theme().getValue().displayName());
                assertEquals(ThemeMode.DARK, manager.mode());
                assertThrows(IllegalStateException.class, () -> manager.setTheme("light"));

                manager.configure(new ThemePolicy("test:open", "light", ThemeMode.SYSTEM, true,
                        List.of("default", "teal", "purple", "amber")));
                manager.setTheme(id);
                assertEquals(id, manager.theme().getValue().id());
                assertEquals(ThemeMode.DARK, manager.mode());
            } finally {
                if (entry != null) {
                    try {
                        entry.delete();
                    } catch (java.io.IOException ex) {
                        throw new AssertionError(ex);
                    }
                }
            }
            return null;
        });
    }

    private static FileObject registerTheme(String id, String displayName, ThemeMode mode) {
        try {
            FileObject folder = FileUtil.createFolder(FileUtil.getConfigRoot(), LayerPaths.THEMES);
            FileObject file = folder.createData(id);
            file.setAttribute("owner", ThemeManagerTest.class.getName());
            file.setAttribute("stylesheet", "registered-theme.css");
            file.setAttribute("mode", mode.name());
            file.setAttribute("displayName", displayName);
            return file;
        } catch (java.io.IOException ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    public void managerExposesThemesTypedTokensAndLiveModeAccent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            assertTrue(manager.themes().stream().map(Theme::id)
                    .toList().containsAll(java.util.List.of(
                            "light", "dark", "solarized-dark", "high-contrast")));
            assertEquals(java.util.List.of("light", "dark", "high-contrast",
                    "solarized-dark"), manager.themes().stream().filter(theme ->
                            !theme.id().startsWith("custom-")).map(Theme::id).toList());
            assertEquals(java.util.List.of("default", "teal", "purple", "amber"),
                    manager.accentSchemes());
            for (Theme theme : manager.themes()) {
                assertNotNull(theme.id(), theme.tokens().color("-nbfx-accent").orElseThrow());
                assertFalse(theme.stylesheets().isEmpty());
            }

            manager.setMode(ThemeMode.LIGHT);
            assertEquals(ThemeMode.LIGHT, manager.mode());
            manager.setTheme("light");
            Theme light = manager.theme().getValue();
            assertNotNull(light);
            assertEquals("light", light.id());
            assertEquals(ThemeMode.LIGHT, light.mode());
            assertEquals("default", light.accentScheme());
            assertEquals("#2775BF", light.tokens().value("-nbfx-accent").orElseThrow());
            assertEquals("token aliases resolve in typed snapshots",
                    light.tokens().value("-nbfx-accent").orElseThrow(),
                    light.tokens().value("-nbfx-accent-text").orElseThrow());

            Scene scene = new Scene(new StackPane(), 300, 200);
            manager.attach(scene);
            URL lightUrl = NbfxTheme.class.getResource("themes/light.css");
            assertTrue(scene.getStylesheets().contains(lightUrl.toExternalForm()));
            assertEquals(ColorScheme.LIGHT, scene.getPreferences().getColorScheme());

            manager.setMode(ThemeMode.DARK);
            Theme dark = manager.theme().getValue();
            assertEquals("dark", dark.id());
            assertEquals(ThemeMode.DARK, dark.mode());
            URL darkUrl = NbfxTheme.class.getResource("themes/dark.css");
            assertTrue(scene.getStylesheets().contains(darkUrl.toExternalForm()));
            assertFalse(scene.getStylesheets().contains(lightUrl.toExternalForm()));
            assertEquals(ColorScheme.DARK, scene.getPreferences().getColorScheme());

            manager.setAccentScheme("teal");
            Theme teal = manager.theme().getValue();
            assertEquals("teal", teal.accentScheme());
            assertEquals("#0F766E", teal.tokens().value("-nbfx-accent").orElseThrow());
            String tealUrl = AccentSchemes.url("teal", true);
            assertNotNull(tealUrl);
            assertTrue(scene.getStylesheets().contains(tealUrl));
            assertEquals("accent overlay follows the active theme stylesheet",
                    scene.getStylesheets().indexOf(darkUrl.toExternalForm()) + 1,
                    scene.getStylesheets().indexOf(tealUrl));
            assertEquals("#5EEAD4", teal.tokens().value("-nbfx-accent-text").orElseThrow());

            manager.setAccentScheme("amber");
            assertTrue(scene.getStylesheets().contains(AccentSchemes.url("amber", true)));
            assertFalse(scene.getStylesheets().contains(tealUrl));
            assertEquals("#FBBF24", manager.theme().getValue().tokens()
                    .value("-nbfx-accent-text").orElseThrow());

            manager.setAccentScheme("default");
            Theme defaults = manager.theme().getValue();
            assertEquals("default", defaults.accentScheme());
            assertFalse(scene.getStylesheets().contains(tealUrl));
            assertEquals(manager.themes().stream().filter(theme -> "dark".equals(theme.id()))
                    .findFirst().orElseThrow().tokens().value("-nbfx-accent"),
                    defaults.tokens().value("-nbfx-accent"));

            assertThrows(IllegalArgumentException.class, () -> manager.setTheme("missing"));
            assertThrows(IllegalArgumentException.class,
                    () -> manager.setAccentScheme("missing"));
            assertThrows(NullPointerException.class, () -> manager.setMode(null));

            Stage stage = new Stage();
            try {
                Scene stageScene = new Scene(new StackPane(), 200, 100);
                stage.setScene(stageScene);
                manager.attach(stage);
                assertTrue(stageScene.getStylesheets().contains(darkUrl.toExternalForm()));
            } finally {
                stage.close();
            }
            return null;
        });
    }

    @Test
    public void installDisposeAndAttachIfInstalledControlApplicationTheming()
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            manager.setMode(ThemeMode.LIGHT);
            manager.setTheme("light");
            manager.setAccentScheme("default");
            assertFalse("clean application installation", manager.isInstalled());

            Scene scene = new Scene(new StackPane(), 200, 100);
            manager.attachIfInstalled(scene);
            assertTrue("uninstalled manager leaves scenes untouched",
                    scene.getStylesheets().isEmpty());

            manager.install();
            manager.install();
            assertTrue("install is idempotent", manager.isInstalled());
            manager.attachIfInstalled(scene);
            String lightUrl = NbfxTheme.class.getResource("themes/light.css").toExternalForm();
            assertTrue(scene.getStylesheets().contains(lightUrl));
            assertEquals("scene property announces the applied theme",
                    lightUrl, scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));

            DialogPane pane = new DialogPane();
            Scene dialogScene = new Scene(pane, 200, 100);
            manager.attach(pane);
            assertTrue(dialogScene.getStylesheets().contains(lightUrl));

            manager.dispose();
            manager.dispose();
            assertFalse("dispose is idempotent", manager.isInstalled());
            Scene later = new Scene(new StackPane(), 100, 100);
            manager.attachIfInstalled(later);
            assertTrue("disposed manager leaves later scenes untouched",
                    later.getStylesheets().isEmpty());
            return null;
        });
    }

    @Test
    public void productPolicySeedsFreshProfileAndRestrictsAccents() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            NbPreferences.forModule(NbfxTheme.class).remove("theme");
            NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
            AccentSchemes.clear();

            ThemePolicy policy = new ThemePolicy("product:theme", "dark", ThemeMode.DARK, true,
                    List.of("teal", "purple"));
            manager.configure(policy);

            assertEquals(Optional.of(policy), manager.policy());
            assertEquals(ThemeMode.DARK, manager.mode());
            assertEquals("dark", manager.theme().getValue().id());
            assertEquals("teal", manager.theme().getValue().accentScheme());
            assertEquals(List.of("teal", "purple"), manager.accentSchemes());

            Scene scene = new Scene(new StackPane(), 200, 100);
            manager.attach(scene);
            String darkUrl = NbfxTheme.class.getResource("themes/dark.css").toExternalForm();
            String tealUrl = AccentSchemes.url("teal", true);
            assertTrue(scene.getStylesheets().contains(darkUrl));
            assertTrue(scene.getStylesheets().contains(tealUrl));
            assertEquals(scene.getStylesheets().indexOf(darkUrl) + 1,
                    scene.getStylesheets().indexOf(tealUrl));

            manager.setAccentScheme("purple");
            assertEquals("purple", manager.theme().getValue().accentScheme());
            assertThrows(IllegalArgumentException.class, () -> manager.setAccentScheme("amber"));
            assertThrows(IllegalArgumentException.class, () -> manager.setAccentScheme("missing"));
            return null;
        });
    }

    @Test
    public void productPolicyPreservesExistingUserSelectionWhenSelectable()
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            NbPreferences.forModule(NbfxTheme.class).remove("theme");
            NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
            AccentSchemes.clear();
            manager.setTheme("light");
            manager.setMode(ThemeMode.LIGHT);
            manager.setAccentScheme("purple");

            manager.configure(new ThemePolicy("product:theme", "dark", ThemeMode.DARK, true,
                    List.of("teal", "purple")));

            assertEquals("light", manager.theme().getValue().id());
            assertEquals(ThemeMode.LIGHT, manager.mode());
            assertEquals("purple", manager.theme().getValue().accentScheme());
            assertEquals(List.of("teal", "purple"), manager.accentSchemes());
            return null;
        });
    }

    @Test
    public void fixedProductPolicyEnforcesDefaultsAndRejectsMutation()
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            NbPreferences.forModule(NbfxTheme.class).remove("theme");
            NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
            AccentSchemes.clear();
            manager.setTheme("light");
            manager.setMode(ThemeMode.LIGHT);
            manager.setAccentScheme("amber");

            ThemePolicy fixed = new ThemePolicy("product:fixed", "dark", ThemeMode.DARK, false,
                    List.of("teal", "purple"));
            manager.configure(fixed);

            assertEquals("dark", manager.theme().getValue().id());
            assertEquals(ThemeMode.DARK, manager.mode());
            assertEquals("teal", manager.theme().getValue().accentScheme());
            assertThrows(IllegalStateException.class, () -> manager.setTheme("light"));
            assertThrows(IllegalStateException.class, () -> manager.setMode(ThemeMode.LIGHT));
            assertThrows(IllegalStateException.class, () -> manager.setAccentScheme("teal"));
            assertThrows(IllegalStateException.class, () -> manager.setAccentScheme("purple"));
            assertThrows(IllegalArgumentException.class, () -> manager.setAccentScheme("amber"));

            ThemePolicy replacement = new ThemePolicy("product:other", "solarized-dark",
                    ThemeMode.DARK, false, List.of("default"));
            manager.configure(replacement);
            assertEquals(Optional.of(replacement), manager.policy());
            assertEquals("solarized-dark", manager.theme().getValue().id());
            assertEquals("default", manager.theme().getValue().accentScheme());
            assertEquals(List.of("default"), manager.accentSchemes());
            return null;
        });
    }

    @Test
    public void invalidProductPolicyFailsWithoutMutatingState() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            NbPreferences.forModule(NbfxTheme.class).remove("theme");
            NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
            AccentSchemes.clear();
            manager.setTheme("light");
            manager.setMode(ThemeMode.LIGHT);
            manager.setAccentScheme("teal");
            Theme active = manager.theme().getValue();

            assertThrows(IllegalArgumentException.class, () -> manager.configure(
                    new ThemePolicy("bad:theme", "missing", ThemeMode.LIGHT, true,
                            List.of("teal"))));
            assertThrows(IllegalArgumentException.class, () -> manager.configure(
                    new ThemePolicy("bad:accent", "light", ThemeMode.LIGHT, true,
                            List.of("missing"))));
            assertEquals("light", manager.theme().getValue().id());
            assertEquals("teal", manager.theme().getValue().accentScheme());
            assertEquals(List.of("default", "teal", "purple", "amber"),
                    manager.accentSchemes());
            assertEquals(active, manager.theme().getValue());
            return null;
        });
    }

    @Test
    public void legacyStaticChangesUpdateTheManagerObservable() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            manager.setMode(ThemeMode.LIGHT);
            manager.setTheme("light");
            assertEquals("light", manager.theme().getValue().id());

            NbfxTheme.setTheme("dark");
            assertEquals("dark", manager.theme().getValue().id());
            NbfxTheme.setMode(ThemeMode.LIGHT);
            assertEquals("light", manager.theme().getValue().id());
            return null;
        });
    }

    @Test
    public void scopeAppliesOnlyToItsRootAndFollowsLiveChanges() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            manager.setMode(ThemeMode.LIGHT);
            manager.setTheme("light");
            manager.setAccentScheme("default");

            StackPane hostRoot = new StackPane();
            StackPane scopeRoot = new StackPane();
            hostRoot.getChildren().add(scopeRoot);
            Scene hostScene = new Scene(hostRoot, 400, 300);
            String hostSheet = "file:/host/theme.css";
            hostScene.getStylesheets().add(hostSheet);
            java.util.List<String> hostSheets = java.util.List.copyOf(hostScene.getStylesheets());

            ThemeScope scope = manager.createScope(scopeRoot);
            try {
                assertEquals("light", scope.theme().id());
                assertTrue(scopeRoot.getStyleClass().contains("nbfx-theme-scope"));
                URL lightUrl = NbfxTheme.class.getResource("themes/light.css");
                URL controlsUrl = NbfxTheme.class.getResource("impl/controls.css");
                assertNotNull("controls stylesheet", controlsUrl);
                assertEquals("common control styles precede the scope theme",
                        controlsUrl.toExternalForm(), scopeRoot.getStylesheets().get(0));
                assertTrue(scopeRoot.getStylesheets().contains(lightUrl.toExternalForm()));
                assertTrue(scopeRoot.getStylesheets().containsAll(ThemeTokenRegistry.stylesheets()));
                assertEquals("host scene is untouched", hostSheets, hostScene.getStylesheets());

                Theme dark = manager.themes().stream()
                        .filter(theme -> "dark".equals(theme.id())).findFirst().orElseThrow();
                scope.setTheme(dark);
                assertEquals(ThemeMode.DARK, scope.theme().mode());
                URL darkUrl = NbfxTheme.class.getResource("themes/dark.css");
                assertTrue(scopeRoot.getStylesheets().contains(darkUrl.toExternalForm()));
                assertFalse(scopeRoot.getStylesheets().contains(lightUrl.toExternalForm()));
                assertFalse(scope.tokens().isEmpty());
                assertEquals("host scene is still untouched", hostSheets,
                        hostScene.getStylesheets());

                manager.setMode(ThemeMode.LIGHT);
                manager.setAccentScheme("purple");
                assertEquals("light", scope.theme().id());
                assertEquals("purple", scope.theme().accentScheme());
                assertEquals("#6B21A8", scope.tokens().value("-nbfx-accent").orElseThrow());
                assertTrue(scopeRoot.getStylesheets().contains(AccentSchemes.url("purple", false)));
                assertEquals("host scene is still untouched", hostSheets,
                        hostScene.getStylesheets());

                scope.close();
                assertFalse(scopeRoot.getStyleClass().contains("nbfx-theme-scope"));
                assertFalse(scopeRoot.getStylesheets().contains(lightUrl.toExternalForm()));
                assertTrue(scopeRoot.getStylesheets().isEmpty());
                assertEquals("host scene is still untouched", hostSheets,
                        hostScene.getStylesheets());
                scope.close();
                assertThrows(IllegalStateException.class, () -> scope.setTheme(dark));
            } finally {
                scope.close();
            }
            return null;
        });
    }

    @Test
    public void explicitThemeScopeIsIndependentOfManagerChanges() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            manager.setMode(ThemeMode.LIGHT);
            manager.setTheme("light");
            manager.setAccentScheme("default");
            Theme dark = manager.themes().stream()
                    .filter(theme -> "dark".equals(theme.id())).findFirst().orElseThrow();
            Pane root = new Pane();
            ThemeScope scope = manager.createScope(root, dark);
            try {
                assertEquals("dark", scope.theme().id());
                String darkUrl = NbfxTheme.class.getResource("themes/dark.css").toExternalForm();
                assertTrue(root.getStylesheets().contains(darkUrl));

                manager.setMode(ThemeMode.LIGHT);
                manager.setTheme("light");
                manager.setAccentScheme("teal");
                assertEquals("explicit scope does not follow manager changes",
                        "dark", scope.theme().id());
                assertFalse(root.getStylesheets().contains(AccentSchemes.url("teal", false)));

                Theme light = manager.themes().stream()
                        .filter(theme -> "light".equals(theme.id())).findFirst().orElseThrow();
                scope.setTheme(light);
                assertEquals("explicit scope accepts setTheme", "light", scope.theme().id());
                String lightUrl = NbfxTheme.class.getResource("themes/light.css").toExternalForm();
                assertTrue(root.getStylesheets().contains(lightUrl));
                assertFalse(root.getStylesheets().contains(darkUrl));
            } finally {
                scope.close();
            }
            assertFalse(root.getStyleClass().contains("nbfx-theme-scope"));
            return null;
        });
    }

    @Test
    public void scopeKeepsPreExistingHostClassesAndSheets() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            manager.setMode(ThemeMode.LIGHT);
            manager.setTheme("light");
            Pane root = new Pane();
            String hostSheet = "file:/host/pre.css";
            String controlsUrl = NbfxTheme.class.getResource("impl/controls.css").toExternalForm();
            String lightUrl = NbfxTheme.class.getResource("themes/light.css").toExternalForm();
            root.getStylesheets().addAll(hostSheet, controlsUrl, lightUrl);
            root.getStyleClass().add("nbfx-theme-scope");
            ThemeScope scope = manager.createScope(root);
            scope.close();
            assertTrue(root.getStyleClass().contains("nbfx-theme-scope"));
            assertTrue(root.getStylesheets().contains(hostSheet));
            assertEquals("pre-existing control sheet is not duplicated",
                    1, root.getStylesheets().stream().filter(controlsUrl::equals).count());
            assertTrue(root.getStylesheets().contains(lightUrl));
            return null;
        });
    }

    @Test
    public void uiMutationRequiresFxThread() throws InterruptedException {
        AtomicReference<Pane> rootRef = new AtomicReference<>();
        AtomicReference<Scene> sceneRef = new AtomicReference<>();
        AtomicReference<DialogPane> dialogRef = new AtomicReference<>();
        AtomicReference<ThemeScope> scopeRef = new AtomicReference<>();
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            manager.setMode(ThemeMode.LIGHT);
            manager.setTheme("light");
            manager.setAccentScheme("default");
            Pane root = new Pane();
            rootRef.set(root);
            sceneRef.set(new Scene(new StackPane(), 100, 100));
            dialogRef.set(new DialogPane());
            scopeRef.set(manager.createScope(root));
            return null;
        });
        assertFalse(Platform.isFxApplicationThread());
        ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
        ThemeScope scope = scopeRef.get();
        Pane root = rootRef.get();
        assertThrows(IllegalStateException.class, () -> manager.setTheme("dark"));
        assertThrows(IllegalStateException.class, () -> manager.setMode(ThemeMode.DARK));
        assertThrows(IllegalStateException.class, () -> manager.setAccentScheme("teal"));
        assertThrows(IllegalStateException.class, () -> manager.attach(sceneRef.get()));
        assertThrows(IllegalStateException.class, () -> manager.attach(dialogRef.get()));
        assertThrows(IllegalStateException.class, manager::install);
        assertThrows(IllegalStateException.class, manager::dispose);
        assertThrows(IllegalStateException.class, () -> manager.configure(
                new ThemePolicy("off:thread", "light", ThemeMode.LIGHT, true,
                        List.of("default"))));
        assertThrows(IllegalStateException.class, () -> manager.createScope(root));
        assertThrows(IllegalStateException.class, () -> manager.createScope(root, scope.theme()));
        assertThrows(IllegalStateException.class, () -> scope.setTheme(scope.theme()));
        assertThrows(IllegalStateException.class, scope::close);
        assertTrue("rejected close leaves the scope open",
                root.getStyleClass().contains("nbfx-theme-scope"));
        JavaFxTestSupport.onFx(() -> {
            scope.close();
            return null;
        });
        assertFalse(root.getStyleClass().contains("nbfx-theme-scope"));
        assertTrue(root.getStylesheets().isEmpty());
    }
}
