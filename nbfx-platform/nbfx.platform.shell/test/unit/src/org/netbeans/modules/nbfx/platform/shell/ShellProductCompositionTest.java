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

import java.util.List;
import java.util.Map;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.product.AboutInfo;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.product.ProductIdentity;
import org.netbeans.api.nbfx.product.ProductIcons;
import org.netbeans.api.nbfx.product.ProductProvider;
import org.netbeans.api.nbfx.product.ProductStyle;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicy;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicyProvider;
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
import org.netbeans.api.nbfx.theme.ThemePolicyProvider;
import org.netbeans.modules.nbfx.platform.design.DesignSystem;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Product metadata drives shell presentation and is published before frame creation. */
public class ShellProductCompositionTest {

    private static final String ICON = "org/netbeans/modules/nbfx/platform/shell/element.png";
    private static final String STYLESHEET = "org/netbeans/modules/nbfx/platform/shell/styles.css";
    private static final String RESTYLE = "org/netbeans/modules/nbfx/platform/shell/product-restyle.css";

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void productDrivesTitleStyleIconsAndContext() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            Preferences prefs = Preferences.userRoot().node(
                    "org/netbeans/modules/nbfx/shell-product-composition-test/"
                    + System.nanoTime());
            try {
                Product product = product(
                        List.of(ResourceRef.of("example", ICON)),
                        List.of(ResourceRef.of("example", STYLESHEET)),
                        List.of("product-test"), "product:theme");
                ThemePolicy fixed = new ThemePolicy("product:theme", "dark", ThemeMode.DARK,
                        false, List.of("teal", "purple"));
                ChromeProfilePolicy policy = new ChromeProfilePolicy("product:chrome",
                        Map.of(WindowKind.MAIN, "main"), "main");
                ShellProvider provider = (context, profile) -> {
                    assertSame(product, context.product());
                    assertSame(product, context.lookup().lookup(Product.class));
                    return new Frame(context);
                };
                Application application = new Application(provider,
                        Lookups.fixed((ChromeProfilePolicyProvider) () -> policy,
                                (ThemePolicyProvider) () -> fixed,
                                (ProductProvider) () -> product),
                        new org.netbeans.modules.nbfx.platform.docking.ViewStateStore(prefs));
                application.start(new Stage());

                assertEquals("Example App", application.getStage().getTitle());
                assertTrue(application.getRoot().getStyleClass().contains("product-test"));
                Scene scene = application.getStage().getScene();
                assertTrue(scene.getStylesheets().stream()
                        .anyMatch(stylesheet -> stylesheet.endsWith(STYLESHEET)));
                assertEquals(1, application.getStage().getIcons().size());
                assertTrue(application.getStage().getIcons().getFirst().getUrl()
                        .endsWith(ICON));

                assertEquals("product:theme", manager.policy().orElseThrow().id());
                assertEquals(ThemeMode.DARK, manager.mode());
                Theme active = manager.theme().getValue();
                assertNotNull(active);
                assertEquals("dark", active.id());
                assertEquals("teal", active.accentScheme());
                assertEquals(List.of("teal", "purple"), manager.accentSchemes());
                assertThrows(IllegalStateException.class, () -> manager.setTheme("light"));
                assertThrows(IllegalStateException.class, () -> manager.setMode(ThemeMode.LIGHT));
                assertThrows(IllegalStateException.class, () -> manager.setAccentScheme("teal"));
                assertThrows(IllegalArgumentException.class, () -> manager.setAccentScheme("amber"));
                return null;
            } finally {
                // Restore an open neutral policy so later tests keep the full default palette.
                manager.configure(new ThemePolicy("test:restore", "light", ThemeMode.LIGHT, false,
                        List.of("default", "teal", "purple", "amber")));
                manager.configure(openPolicy("test:open"));
                try {
                    prefs.removeNode();
                } catch (BackingStoreException ex) {
                    throw new AssertionError(ex);
                }
            }
        });
    }

    @Test
    public void productStylesheetRestylesNeutralDesignClassesWithoutImportant()
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            manager.configure(openPolicy("test:restyle"));
            manager.setTheme("light");
            manager.setMode(ThemeMode.LIGHT);
            manager.setAccentScheme("default");
            try {
                Product product = product(List.of(), List.of(ResourceRef.of("example", RESTYLE)),
                        List.of(), "theme.default");
                Region card = new Region();
                card.getStyleClass().add(DesignSystem.CARD);
                Scene scene = new Scene(new BorderPane(card), 240, 120);
                manager.attach(scene);
                ProductAppearance.applyScene(product, scene);
                assertTrue("design base sheet is in the themed scene",
                        scene.getStylesheets().contains(DesignSystem.stylesheet()));
                assertTrue("product sheet follows the theme in the scene",
                        scene.getStylesheets().stream().anyMatch(sheet -> sheet.endsWith(RESTYLE)));

                scene.getRoot().applyCss();
                scene.getRoot().layout();
                assertEquals(Color.web("#123456"),
                        card.getBackground().getFills().get(0).getFill());
                return null;
            } finally {
                manager.configure(openPolicy("test:open"));
                manager.setTheme("light");
                manager.setMode(ThemeMode.LIGHT);
                manager.setAccentScheme("default");
            }
        });
    }

    @Test
    public void missingProductThemePolicyProviderFailsDeterministically() {
        Product product = product(List.of(), List.of(), List.of(), "product:missing");
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> WindowThemePolicy.productPolicy(Lookup.EMPTY, product));
        assertTrue(failure.getMessage().contains("product:missing"));
    }

    @Test
    public void missingProductResourcesAreSkipped() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Stage stage = new Stage();
            BorderPane root = new BorderPane();
            Scene scene = new Scene(root);
            Product product = product(
                    List.of(ResourceRef.of("example", "missing/icon.png")),
                    List.of(ResourceRef.of("example", "missing/product.css")),
                    List.of("product-test"));

            ProductAppearance.applyRoot(product, root);
            ProductAppearance.applyScene(product, scene);
            ProductAppearance.applyStage(product, stage);

            assertEquals("Example App", stage.getTitle());
            assertTrue(root.getStyleClass().contains("product-test"));
            assertTrue(scene.getStylesheets().isEmpty());
            assertTrue(stage.getIcons().isEmpty());
            return null;
        });
    }

    private static Product product(List<ResourceRef> icons, List<ResourceRef> stylesheets,
            List<String> rootClasses) {
        return product(icons, stylesheets, rootClasses, "theme.default");
    }

    private static Product product(List<ResourceRef> icons, List<ResourceRef> stylesheets,
            List<String> rootClasses, String themePolicyId) {
        return new Product(
                new ProductIdentity("example", "Example App", "1.0", null, null, null, null),
                new ProductIcons(icons, null, List.of()),
                new ProductStyle(stylesheets, List.of(), rootClasses),
                themePolicyId, "default", "shell.default", "product:chrome",
                List.of(), new AboutInfo("", List.of(), List.of(), null));
    }

    private static ThemePolicy openPolicy(String id) {
        return new ThemePolicy(id, "light", ThemeMode.SYSTEM, true,
                List.of("default", "teal", "purple", "amber"));
    }

    private static ThemePolicyProvider themePolicyProvider(ThemePolicy policy) {
        return () -> policy;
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
