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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.content.ContentManager;
import org.netbeans.api.nbfx.product.AboutInfo;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.product.ProductIdentity;
import org.netbeans.api.nbfx.product.ProductIcons;
import org.netbeans.api.nbfx.product.ProductProvider;
import org.netbeans.api.nbfx.product.ProductStyle;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicy;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicyProvider;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellEmbedding;
import org.netbeans.api.nbfx.shell.ShellFrame;
import org.netbeans.api.nbfx.shell.ShellProvider;
import org.netbeans.api.nbfx.shell.ShellRegionContext;
import org.netbeans.api.nbfx.shell.ShellRegionHost;
import org.netbeans.api.nbfx.shell.ShellRegionKind;
import org.netbeans.api.nbfx.shell.ShellRegionSpec;
import org.netbeans.api.nbfx.shell.WindowContent;
import org.netbeans.api.nbfx.shell.WindowContentState;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowManager;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.modules.nbfx.platform.theme.NbfxTheme;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Embedded shell composition in a host-owned scene without theme or stage takeover. */
public class ShellEmbeddingTest {

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void mountsInHostSceneWithoutInstallingTheme() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            StackPane hostRoot = new StackPane();
            Scene hostScene = new Scene(hostRoot, 800, 600);
            String hostTheme = NbfxTabPane.class.getResource("dialogs.css").toExternalForm();
            hostScene.getStylesheets().add(hostTheme);
            ShellEmbedding embedding = ShellEmbedding.open();
            boolean closed = false;
            try {
                assertNotNull(embedding.root());
                assertNull("embedded root starts unparented", embedding.root().getParent());
                ShellContext context = embedding.context();
                assertNotNull(context);
                assertNotNull(context.lookup().lookup(ContentManager.class));
                assertNotNull(context.lookup().lookup(WindowManager.class));
                assertNotNull(context.lookup().lookup(ShellRegionHost.class));
                assertEquals("main", context.profile().id());
                assertSame(context.profile(),
                        context.lookup().lookup(ShellChromeProfile.class));
                assertSame(embedding,
                        context.lookup().lookup(ShellEmbedding.class));
                assertNull("neutral host has no product", context.product());
                assertEquals(List.of(NbfxTabPane.stylesheet()), embedding.stylesheets());

                hostRoot.getChildren().add(embedding.root());
                assertSame(hostScene, embedding.root().getScene());
                List<String> sheets = hostScene.getStylesheets();
                assertTrue(sheets.contains(NbfxTabPane.stylesheet()));
                assertTrue(sheets.contains(hostTheme));
                assertTrue("component stylesheet precedes host theme",
                        sheets.indexOf(NbfxTabPane.stylesheet()) < sheets.indexOf(hostTheme));
                assertNull("embedded shell must not install the NBFX theme",
                        hostScene.getProperties().get(NbfxTheme.THEME_URL_KEY));
                assertFalse("embedded shell must not apply NBFX theme stylesheets",
                        sheets.stream().anyMatch(sheet ->
                                sheet.contains("/themes/") || sheet.contains("impl/controls.css")
                                        || sheet.contains("defaults.css")));

                DockWindow custom = context.lookup().lookup(WindowManager.class)
                        .createCustomWindow(WindowId.of("product:window.embedded"),
                                new WindowOptions(WindowKind.CUSTOM, null, "Embedded", null, null,
                                        false, 320, 200, true, false, null),
                                new Content(WindowId.of("product:window.embedded")));
                assertNotNull(custom.window());
                Scene customScene = custom.window().getScene();
                assertTrue(customScene.getStylesheets().contains(NbfxTabPane.stylesheet()));
                assertNull("embedded custom windows use the host theme",
                        customScene.getProperties().get(NbfxTheme.THEME_URL_KEY));
                custom.close();

                embedding.close();
                closed = true;
                assertNull("close detaches the root", embedding.root().getParent());
                assertTrue(hostRoot.getChildren().isEmpty());
                assertNull("close clears the active runtime", Docking.runtime());
                embedding.close();
            } finally {
                if (!closed) {
                    embedding.close();
                }
            }
            return null;
        });
    }

    @Test
    public void customFrameAndProductComposeInEmbeddedMode() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            AtomicInteger created = new AtomicInteger();
            AtomicInteger closed = new AtomicInteger();
            AtomicReference<ShellContext> received = new AtomicReference<>();
            ShellProvider provider = (context, profile) -> {
                created.incrementAndGet();
                received.set(context);
                return new Frame(context, closed);
            };
            Product product = product();
            ChromeProfilePolicy policy = new ChromeProfilePolicy("product:chrome",
                    Map.of(WindowKind.MAIN, "presentation"), "main");
            ShellEmbedding embedding = ShellEmbedding.open(Lookups.fixed(
                    provider, (ProductProvider) () -> product,
                    (ChromeProfilePolicyProvider) () -> policy));
            boolean done = false;
            try {
                assertEquals(1, created.get());
                ShellContext context = embedding.context();
                assertSame(context, received.get());
                assertSame(product, context.product());
                assertSame(product, context.lookup().lookup(Product.class));
                assertEquals("presentation", context.profile().id());
                assertNotNull(context.lookup().lookup(ShellRegionHost.class));
                assertNotNull(context.lookup().lookup(ToolBarContainer.class));
                assertNotNull(context.lookup().lookup(WindowManager.class));
                assertNotNull(context.lookup().lookup(ContentManager.class));
                BorderPane root = (BorderPane) embedding.root();
                assertTrue(root.getStyleClass().contains("embedded-product"));
                assertTrue(embedding.stylesheets().contains(NbfxTabPane.stylesheet()));
                assertTrue(embedding.stylesheets().stream()
                        .anyMatch(sheet -> sheet.endsWith("dialogs.css")));

                embedding.close();
                done = true;
                assertEquals(1, closed.get());
                assertNull(Docking.runtime());
                embedding.close();
                assertEquals(1, closed.get());
            } finally {
                if (!done) {
                    embedding.close();
                }
            }
            return null;
        });
    }

    @Test
    public void openAndCloseRequireTheFxThread() throws InterruptedException {
        assertThrows(IllegalStateException.class,
                () -> ShellEmbedding.open(Lookup.getDefault()));
        AtomicReference<ShellEmbedding> opened = new AtomicReference<>();
        JavaFxTestSupport.onFx(() -> {
            opened.set(ShellEmbedding.open());
            return null;
        });
        assertThrows(IllegalStateException.class, () -> opened.get().close());
        JavaFxTestSupport.onFx(() -> {
            opened.get().close();
            return null;
        });
    }

    private static Product product() {
        return new Product(
                new ProductIdentity("example", "Example App", "1.0", null, null, null, null),
                new ProductIcons(List.of(), null, List.of()),
                new ProductStyle(
                        List.of(ResourceRef.of("example",
                                "org/netbeans/modules/nbfx/platform/shell/dialogs.css")),
                        List.of(), List.of("embedded-product")),
                "theme.default", "default", "shell.default", "product:chrome",
                List.of(), new AboutInfo("", List.of(), List.of(), null));
    }

    private static final class Frame implements ShellFrame {

        private final ShellContext context;
        private final ShellRegionHost host;
        private final StackPane root = new StackPane();
        private final AtomicInteger closed;
        private ShellRegionSpec dock;
        private Node dockNode;

        private Frame(ShellContext context, AtomicInteger closed) {
            this.context = context;
            this.host = context.lookup().lookup(ShellRegionHost.class);
            this.closed = closed;
            root.getChildren().add(new Label(context.product().identity().name()));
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
            closed.incrementAndGet();
        }
    }

    private static final class Content implements WindowContent {

        private final WindowId id;
        private final StackPane root = new StackPane(new Label("custom"));

        private Content(WindowId id) {
            this.id = id;
        }

        @Override
        public Node root() {
            return root;
        }

        @Override
        public Lookup lookup() {
            return Lookup.EMPTY;
        }

        @Override
        public WindowContentState saveState() {
            return WindowContentState.empty(id, null);
        }
    }
}
