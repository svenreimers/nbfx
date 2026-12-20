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
package org.netbeans.modules.nbfx.platform.status;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.layer.LayerPaths;
import org.netbeans.api.nbfx.status.StatusAlignment;
import org.netbeans.api.nbfx.status.StatusElement;
import org.netbeans.api.nbfx.status.StatusHost;
import org.netbeans.api.nbfx.status.StatusMessageService;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Scoped status rendering: one window status bar and a content-local status bar coexist, each
 * loading only the elements registered for its scope/target.
 */
public class StatusBarTest {

    private final List<FileObject> created = new ArrayList<>();

    @After
    public void removeRegisteredTestElements() throws IOException {
        for (FileObject file : created) {
            if (file.isValid()) {
                file.delete();
            }
        }
        created.clear();
    }

    @Test
    public void windowAndContentStatusHostsCoexist() throws Exception {
        register("test.window.any", "WINDOW", null);
        register("test.window.main", "WINDOW", "main");
        register("test.window.floating", "WINDOW", "floating-editor");
        register("test.area.editor", "AREA", "editor");
        register("test.group.nbfx", "GROUP", "nbfx:group");
        register("test.content.any", "CONTENT", null);
        register("test.content.doc", "CONTENT", "acme:doc");

        JavaFxTestSupport.onFx(() -> {
            StatusBar window = new StatusBar(StatusHost.window("main"), Lookup.getDefault());
            StatusBar content = new StatusBar(StatusHost.content("acme:doc"), Lookup.getDefault());
            StatusBar genericWindow = new StatusBar(StatusHost.window(), Lookup.getDefault());
            try {
                new HBox(window, content, genericWindow);

                assertEquals(StatusHost.window("main"), window.host());
                assertEquals(StatusHost.content("acme:doc"), content.host());
                assertTrue(window.getStyleClass().contains("status-bar-window"));
                assertTrue(content.getStyleClass().contains("status-bar-content"));
                assertEquals("Status bar", window.getAccessibleText());
                assertEquals("Status bar", content.getAccessibleText());

                List<String> windowIds = ids(window);
                assertTrue(windowIds.contains("test.window.any"));
                assertTrue(windowIds.contains("test.window.main"));
                assertTrue("default message element stays in window bars",
                        windowIds.contains("message"));
                assertFalse("window bar must not contain another window profile",
                        windowIds.contains("test.window.floating"));
                assertFalse(windowIds.contains("test.area.editor"));
                assertFalse(windowIds.contains("test.group.nbfx"));
                assertFalse(windowIds.contains("test.content.doc"));

                List<String> contentIds = ids(content);
                assertTrue(contentIds.contains("test.content.any"));
                assertTrue(contentIds.contains("test.content.doc"));
                assertFalse("content bar must not contain window elements",
                        contentIds.contains("message"));
                assertFalse(contentIds.contains("test.window.any"));
                assertFalse(contentIds.contains("test.area.editor"));
                assertFalse(contentIds.contains("test.group.nbfx"));

                List<String> genericIds = ids(genericWindow);
                assertTrue(genericIds.contains("test.window.any"));
                assertFalse("generic window host has an empty target",
                        genericIds.contains("test.window.main"));
                assertFalse(genericIds.contains("test.content.any"));
            } finally {
                window.dispose();
                content.dispose();
                genericWindow.dispose();
            }
            return null;
        });
    }

    @Test
    public void messageElementUsesTheHostLookupAndRemovesItsListenerOnDispose()
            throws Exception {
        JavaFxTestSupport.onFx(() -> {
            RecordingService service = new RecordingService();
            StatusMessageElement element = new StatusMessageElement();
            element.init(StatusHost.window("main"), Lookups.fixed(service));
            Node node = element.getNode();
            assertNotNull(node);
            assertTrue(node instanceof Label);
            assertEquals("", ((Label) node).getText());
            assertEquals(1, service.listeners.size());
            service.setMessage("Connected");
            assertEquals("Connected", ((Label) node).getText());
            element.dispose();
            assertEquals(0, service.listeners.size());
            return null;
        });
    }

    private void register(String id, String scope, String target) throws IOException {
        FileObject folder = FileUtil.createFolder(FileUtil.getConfigRoot(), LayerPaths.STATUS);
        FileObject file = folder.createData(id, "instance");
        file.setAttribute("instanceClass", TestElement.class.getName());
        file.setAttribute("alignment", StatusAlignment.LEFT.name());
        file.setAttribute("position", 100);
        file.setAttribute("scope", scope);
        if (target != null) {
            file.setAttribute("target", target);
        }
        created.add(file);
    }

    private static List<String> ids(StatusBar bar) {
        return bar.elements().stream().map(entry -> entry.id()).toList();
    }

    /** A message service owned by the test host lookup, not the global lookup. */
    private static final class RecordingService implements StatusMessageService {

        private final List<Consumer<String>> listeners = new ArrayList<>();
        private String message = "";

        @Override
        public void setMessage(String message) {
            this.message = message == null ? "" : message;
            for (Consumer<String> listener : List.copyOf(listeners)) {
                listener.accept(this.message);
            }
        }

        @Override
        public String getMessage() {
            return message;
        }

        @Override
        public void addListener(Consumer<String> listener) {
            if (listener != null) {
                listeners.add(listener);
            }
        }

        @Override
        public void removeListener(Consumer<String> listener) {
            listeners.remove(listener);
        }
    }

    /** A public no-argument element class instantiated through the test layer entries. */
    public static final class TestElement implements StatusElement {

        private Label node;

        public TestElement() {
        }

        @Override
        public String getId() {
            return "test.element";
        }

        @Override
        public Node getNode() {
            if (node == null) {
                node = new Label("element");
            }
            return node;
        }

        @Override
        public void dispose() {
            node = null;
        }
    }
}
