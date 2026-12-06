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

import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import javafx.geometry.Orientation;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.junit.Test;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.netbeans.api.nbfx.content.ContentId;
import org.netbeans.api.nbfx.content.DockPlacement;
import org.netbeans.api.nbfx.content.TransferMode;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.api.nbfx.shell.AreaState;
import org.netbeans.api.nbfx.shell.DockDecision;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.DockRequest;
import org.netbeans.api.nbfx.shell.DockResult;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowState;
import org.netbeans.api.nbfx.shell.WindowManager;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.api.nbfx.views.ViewContent;
import org.netbeans.modules.nbfx.platform.content.DefaultContentManager;
import org.netbeans.modules.nbfx.platform.workspace.DockArea.Anchor;
import org.netbeans.modules.nbfx.platform.workspace.DockTree;
import org.netbeans.modules.nbfx.platform.workspace.DockTrees;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The public {@link WindowManager} exposes dock group and content operations by stable identity.
 */
public class WindowManagerTest {

    @Test
    public void exposesGroupAndContentOperations() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            NbfxTabPane custom = new NbfxTabPane(PaneRole.of("TEST_PRIMARY"));
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewProvider view = new FakeView("demo.view", "Demo");
                ViewContent content = new ViewContent(view);
                ContentId contentId = content.id();
                contentManager.open(content);

                Tab viewTab = new Tab(view.getTitle());
                NbfxTabPane.setViewId(viewTab, view.getId());
                NbfxTabPane.attachTab(main, viewTab);

                assertTrue(manager.groups().contains(main.groupId()));
                assertSame(main.groupId(), manager.groupOf(contentId).orElseThrow());
                assertSame(main.groupId(), manager.primary(PaneRole.MAIN).orElseThrow());
                assertSame(custom.groupId(), manager.primary(custom.role()).orElseThrow());

                DockGroupId otherGroup = other.groupId();
                manager.move(contentId, otherGroup, 0);
                assertSame(otherGroup, manager.groupOf(contentId).orElseThrow());
                assertEquals(0, other.getTabs().indexOf(viewTab));

                Tab second = new Tab("second");
                NbfxTabPane.setViewId(second, "other.view");
                NbfxTabPane.attachTab(other, second);
                assertSame(second, other.getSelectionModel().getSelectedItem());
                manager.select(contentId);
                assertSame(viewTab, other.getSelectionModel().getSelectedItem());

                manager.attach(contentId, main.groupId(), -1);
                assertSame(main.groupId(), manager.groupOf(contentId).orElseThrow());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                NbfxTabPane.unregister(custom);
            }
            return null;
        });
    }

    @Test
    public void movePreservesSelectionOfMovedContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent first = new ViewContent(new FakeView("move.first", "First"));
                ViewContent second = new ViewContent(new FakeView("move.second", "Second"));
                contentManager.open(first);
                contentManager.open(second);
                Tab firstTab = new Tab("First");
                Tab secondTab = new Tab("Second");
                Tab mainKeep = new Tab("Keep");
                NbfxTabPane.setViewId(firstTab, "move.first");
                NbfxTabPane.setViewId(secondTab, "move.second");
                NbfxTabPane.setViewId(mainKeep, "move.keep");
                NbfxTabPane.attachTab(main, mainKeep);
                NbfxTabPane.attachTab(main, firstTab);
                NbfxTabPane.attachTab(other, secondTab);
                main.getSelectionModel().select(firstTab);
                other.getSelectionModel().select(secondTab);

                manager.move(first.id(), other.groupId(), 0);
                assertSame(firstTab, other.getSelectionModel().getSelectedItem());

                manager.undo();
                assertSame(mainKeep, main.getTabs().getFirst());
                assertSame(firstTab, main.getSelectionModel().getSelectedItem());

                manager.redo();
                assertSame(firstTab, other.getSelectionModel().getSelectedItem());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
            }
            return null;
        });
    }

    @Test
    public void dockedGroupsHaveUniqueStableIdentities() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane first = new NbfxTabPane(PaneRole.DOCKED);
            NbfxTabPane second = new NbfxTabPane(PaneRole.DOCKED);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("docked.identity", "Identity"));
                contentManager.open(content);
                Tab tab = new Tab("Identity");
                NbfxTabPane.setViewId(tab, "docked.identity");
                NbfxTabPane.attachTab(main, tab);

                assertTrue(!first.groupId().equals(second.groupId()));
                assertTrue(manager.groups().containsAll(List.of(first.groupId(), second.groupId())));
                manager.move(content.id(), second.groupId(), 0);
                assertEquals(second.groupId(), manager.groupOf(content.id()).orElseThrow());
                assertEquals(List.of(tab), second.getTabs());
                assertTrue(first.getTabs().isEmpty());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(first);
                NbfxTabPane.unregister(second);
            }
            return null;
        });
    }

    @Test
    public void closeGroupUsesExistingTabCloseLifecycle() throws InterruptedException {
        AtomicReference<NbfxTabPane> paneRef = new AtomicReference<>();
        AtomicReference<DefaultWindowManager> managerRef = new AtomicReference<>();
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane pane = new NbfxTabPane(PaneRole.MAIN);
            paneRef.set(pane);
            DefaultWindowManager manager = new DefaultWindowManager(new DefaultContentManager());
            managerRef.set(manager);
            NbfxTabPane.attachTab(pane, new Tab("First"));
            NbfxTabPane.attachTab(pane, new Tab("Second"));
            manager.closeGroup(pane.groupId());
            manager.closeGroup(DockGroupId.of("nbfx:missing"));
            return null;
        });
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane pane = paneRef.get();
            try {
                assertTrue(pane.getTabs().isEmpty());
            } finally {
                NbfxTabPane.unregister(pane);
            }
            return null;
        });
    }

    @Test
    public void dockPolicyCanReject() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager,
                        () -> List.of(request -> DockDecision.reject("dock.policy.denied")));
                ViewContent content = new ViewContent(new FakeView("policy.view", "Policy"));
                contentManager.open(content);
                Tab tab = new Tab("Policy");
                NbfxTabPane.setViewId(tab, "policy.view");
                NbfxTabPane.attachTab(main, tab);

                DockRequest request = new DockRequest(content.id(), main.groupId(), null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                DockDecision decision = manager.canDock(request);
                assertTrue(!decision.allowed());
                assertEquals("dock.policy.denied", decision.reasonKey());
                DockResult result = manager.dock(request);
                assertTrue(!result.decision().allowed());
                assertSame(main.groupId(), manager.groupOf(content.id()).orElseThrow());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
            }
            return null;
        });
    }

    @Test
    public void canDockAndDockIntoExistingGroup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("dock.view", "Dock"));
                contentManager.open(content);
                Tab tab = new Tab("Dock");
                NbfxTabPane.setViewId(tab, "dock.view");
                NbfxTabPane.attachTab(main, tab);

                DockRequest request = new DockRequest(content.id(), main.groupId(), null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                DockDecision decision = manager.canDock(request);
                assertTrue(decision.allowed());

                DockResult result = manager.dock(request);
                assertTrue(result.decision().allowed());
                assertEquals(other.groupId(), result.group());
                assertEquals(other.groupId(), manager.groupOf(content.id()).orElseThrow());

                DockRequest missing = new DockRequest(ContentId.of("nbfx:view.missing"), null, null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(missing).allowed());
                assertTrue(!manager.dock(missing).decision().allowed());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
            }
            return null;
        });
    }

    @Test
    public void docksBeforeAndAfterTargetContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent target = new ViewContent(new FakeView("relative.target", "Target"));
                ViewContent source = new ViewContent(new FakeView("relative.source", "Source"));
                contentManager.open(target);
                contentManager.open(source);
                Tab targetTab = new Tab("Target");
                Tab sourceTab = new Tab("Source");
                NbfxTabPane.setViewId(targetTab, "relative.target");
                NbfxTabPane.setViewId(sourceTab, "relative.source");
                NbfxTabPane.attachTab(main, targetTab);
                NbfxTabPane.attachTab(other, sourceTab);

                DockRequest before = new DockRequest(source.id(), other.groupId(), null,
                        main.groupId(), target.id(), DockPlacement.BEFORE, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(before).allowed());
                DockResult beforeResult = manager.dock(before);
                assertTrue(beforeResult.decision().allowed());
                assertEquals(main.groupId(), beforeResult.group());
                assertEquals(List.of(sourceTab, targetTab), main.getTabs());

                DockRequest after = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), target.id(), DockPlacement.AFTER, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(after).allowed());
                DockResult afterResult = manager.dock(after);
                assertTrue(afterResult.decision().allowed());
                assertEquals(List.of(targetTab, sourceTab), main.getTabs());

                DockRequest beforeAgain = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), target.id(), DockPlacement.BEFORE, TransferMode.MOVE, Set.of());
                assertTrue(manager.dock(beforeAgain).decision().allowed());
                assertEquals(List.of(sourceTab, targetTab), main.getTabs());

                DockRequest missingTarget = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), ContentId.of("nbfx:view.missing"), DockPlacement.BEFORE,
                        TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(missingTarget).allowed());
                DockRequest selfTarget = new DockRequest(source.id(), main.groupId(), null,
                        main.groupId(), source.id(), DockPlacement.AFTER, TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(selfTarget).allowed());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
            }
            return null;
        });
    }

    @Test
    public void docksWithSplitAndEdgePlacements() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);

                WindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("split.view", "Split"));
                contentManager.open(content);
                Tab tab = new Tab("Split");
                NbfxTabPane.setViewId(tab, "split.view");
                NbfxTabPane.attachTab(main, tab);

                DockRequest split = new DockRequest(content.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of());
                DockDecision decision = manager.canDock(split);
                assertTrue(decision.allowed());
                DockResult result = manager.dock(split);
                assertTrue(result.decision().allowed());
                DockGroupId createdGroup = result.group();
                assertTrue(createdGroup != null && !createdGroup.equals(main.groupId()));
                assertEquals(createdGroup, manager.groupOf(content.id()).orElseThrow());

                DockRequest edge = new DockRequest(content.id(), createdGroup, PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(edge).allowed());
                DockResult edgeResult = manager.dock(edge);
                assertTrue(edgeResult.decision().allowed());
                assertEquals(edgeResult.group(), manager.groupOf(content.id()).orElseThrow());

                DockRequest unsupported = new DockRequest(content.id(), null, null,
                        main.groupId(), DockPlacement.NEW_WINDOW, TransferMode.MOVE, Set.of());
                assertTrue(!manager.canDock(unsupported).allowed());
            } finally {
                for (javafx.scene.control.TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void dockRequestFloatsContentAndHonorsPolicy() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            DefaultWindowManager manager = null;
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("dock.float", "Float"));
                contentManager.open(content);
                Tab tab = new Tab("Float");
                NbfxTabPane.setViewId(tab, "dock.float");
                NbfxTabPane.attachTab(main, tab);

                DockRequest request = new DockRequest(content.id(), main.groupId(), null,
                        null, DockPlacement.FLOAT, TransferMode.MOVE, Set.of());
                assertTrue(manager.canDock(request).allowed());
                DockResult result = manager.dock(request);
                assertTrue(result.decision().allowed());
                assertEquals(DockPlacement.FLOAT, result.decision().placement());
                assertEquals(result.group(), manager.groupOf(content.id()).orElseThrow());
                assertEquals(1, manager.windows().size());

                DefaultWindowManager rejecting = new DefaultWindowManager(contentManager,
                        () -> List.of(r -> DockDecision.reject("dock.policy.denied")));
                assertTrue(!rejecting.canDock(request).allowed());
                assertTrue(!rejecting.dock(request).decision().allowed());
                assertEquals(1, manager.windows().size());
            } finally {
                if (manager != null) {
                    manager.windows().forEach(DockWindow::close);
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatsContentAndRedocksIntoGroup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.content", "Float"));
                contentManager.open(content);
                Tab tab = new Tab("Float");
                NbfxTabPane.setViewId(tab, "float.content");
                NbfxTabPane.attachTab(main, tab);

                DockWindow window = manager.floatContent(content.id(), floatingOptions());
                DockGroupId floatingGroup = manager.groupOf(content.id()).orElseThrow();
                assertTrue(window.window().isShowing());
                assertEquals(WindowKind.FLOATING, window.kind());
                assertEquals(LayoutNode.group(floatingGroup), window.layout());
                assertEquals(floatingGroup, manager.groupOf(content.id()).orElseThrow());
                assertEquals(List.of(window), manager.windows());
                WindowState state = window.state();
                assertTrue(state.areas().getFirst().detached());
                assertEquals(floatingGroup.value(), state.areas().getFirst().areaId());
                assertTrue(window.content().root() instanceof TabPane);

                window.hide();
                assertFalse(window.window().isShowing());
                assertEquals(List.of(window), manager.windows());

                DockRequest request = new DockRequest(content.id(), floatingGroup, null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                DockResult result = manager.redock(window, request);
                assertTrue(result.decision().allowed());
                assertEquals(other.groupId(), result.group());
                assertEquals(other.groupId(), manager.groupOf(content.id()).orElseThrow());
                assertFalse(window.window().isShowing());
                assertTrue(manager.windows().isEmpty());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void dockWindowHideShowAndCloseStayManaged() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.lifecycle", "Lifecycle"));
                contentManager.open(content);
                Tab tab = new Tab("Lifecycle");
                NbfxTabPane.setViewId(tab, "float.lifecycle");
                NbfxTabPane.attachTab(main, tab);

                ResourceRef icon = ResourceRef.of("org.netbeans.modules.nbfx.api.views",
                        "org/netbeans/api/nbfx/icons/file_view.png");
                WindowOptions options = new WindowOptions(WindowKind.FLOATING, null, "Floating",
                        icon, null, false, 400, 300, true, false, WindowDecoration.UNDECORATED);
                DockWindow window = manager.floatContent(content.id(), options);
                javafx.stage.Stage stage = (javafx.stage.Stage) window.window();
                assertEquals(javafx.stage.StageStyle.UNDECORATED, stage.getStyle());
                assertFalse(stage.getIcons().isEmpty());
                assertTrue(stage.getIcons().getFirst().getUrl().endsWith(icon.path()));
                assertEquals("0", window.content().saveState().payload().get("selectedTab"));
                window.hide();
                assertFalse(window.window().isShowing());
                assertEquals(List.of(window), manager.windows());
                assertEquals(window.layout(), LayoutNode.group(manager.groupOf(content.id()).orElseThrow()));

                window.show();
                assertTrue(window.window().isShowing());
                window.close();
                assertFalse(window.window().isShowing());
                assertTrue(manager.windows().isEmpty());
                try {
                    window.show();
                    fail("a closed window was shown again");
                } catch (IllegalStateException expected) {
                    // as documented
                }
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void windowsEnumeratesMainBeforeFloating() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            DefaultWindowManager manager = null;
            Stage stage = null;
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                org.netbeans.modules.nbfx.platform.workspace.DockArea<TabPane> area =
                        Docking.create(new WindowComposition(List.of(), null), panes);
                SlidingArea slides = Docking.runtime().slides();
                stage = new Stage();
                stage.setScene(new Scene(slides, 800, 600));
                stage.show();
                WindowState shellState = new WindowState(List.of(), 10, 20, 900, 700,
                        true, java.util.Map.of("view", "state"), "test.profile");
                manager = new DefaultWindowManager(contentManager, () -> List.of(), () -> shellState);
                ViewContent content = new ViewContent(new FakeView("main.window", "Main"));
                contentManager.open(content);
                Tab tab = new Tab("Main");
                NbfxTabPane.setViewId(tab, "main.window");
                NbfxTabPane.attachTab(main, tab);

                List<DockWindow> initial = manager.windows();
                assertEquals(1, initial.size());
                DockWindow mainWindow = initial.getFirst();
                assertEquals(WindowKind.MAIN, mainWindow.kind());
                assertEquals("nbfx:window.main", mainWindow.id().value());
                assertSame(stage, mainWindow.window());
                assertSame(slides, mainWindow.content().root());
                assertTrue(mainWindow.layout() instanceof LayoutNode.Split);
                WindowState state = mainWindow.state();
                assertEquals(2, state.areas().size());
                assertTrue(state.areas().stream().noneMatch(AreaState::detached));
                assertEquals(10, state.x(), 0.001);
                assertEquals(20, state.y(), 0.001);
                assertEquals(900, state.width(), 0.001);
                assertEquals(700, state.height(), 0.001);
                assertTrue(state.maximized());
                assertEquals("test.profile", state.profileId());
                assertEquals("state", state.viewState().get("view"));

                DockWindow floating = manager.floatContent(content.id(), floatingOptions());
                List<DockWindow> all = manager.windows();
                assertEquals(2, all.size());
                assertSame(mainWindow, all.getFirst());
                assertSame(floating, all.get(1));
                mainWindow.hide();
                assertFalse(stage.isShowing());
                assertEquals(2, manager.windows().size());
                mainWindow.show();
                assertTrue(stage.isShowing());
            } finally {
                if (manager != null) {
                    manager.windows().stream()
                            .filter(window -> window.kind() == WindowKind.FLOATING)
                            .forEach(DockWindow::close);
                }
                if (stage != null) {
                    stage.close();
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatingCloseCanHideWithoutClosingContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            DefaultWindowManager manager = null;
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("close.hide", "Hide"));
                contentManager.open(content);
                Tab tab = new Tab("Hide");
                NbfxTabPane.setViewId(tab, "close.hide");
                NbfxTabPane.attachTab(main, tab);

                DockWindow window = manager.floatContent(content.id(),
                        floatingOptions(WindowClosePolicy.HIDE));
                DockGroupId floatingGroup = manager.groupOf(content.id()).orElseThrow();
                Stage stage = (Stage) window.window();
                stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
                assertFalse(window.window().isShowing());
                assertEquals(List.of(window), manager.windows());
                assertEquals(floatingGroup, manager.groupOf(content.id()).orElseThrow());

                DockRequest request = new DockRequest(content.id(), floatingGroup, null,
                        other.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
                assertTrue(manager.redock(window, request).decision().allowed());
                assertTrue(manager.windows().isEmpty());
            } finally {
                if (manager != null) {
                    manager.windows().forEach(DockWindow::close);
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatingCloseCanRedockContent() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("close.redock", "Redock"));
                contentManager.open(content);
                Tab tab = new Tab("Redock");
                NbfxTabPane.setViewId(tab, "close.redock");
                NbfxTabPane.attachTab(main, tab);

                DockWindow window = manager.floatContent(content.id(),
                        floatingOptions(WindowClosePolicy.REDOCK));
                assertNull("single-content floats have no original group anchor",
                        ((FloatingWindow) window).anchor());
                Stage stage = (Stage) window.window();
                stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
                assertFalse(window.window().isShowing());
                assertEquals(main.groupId(), manager.groupOf(content.id()).orElseThrow());
                assertEquals(List.of(tab), main.getTabs());
                assertTrue(manager.windows().isEmpty());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void partialRedockAnchorUsesContentHomeFallback() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                Docking.create(new WindowComposition(List.of(), null),
                        java.util.Map.of(PaneRole.MAIN.name(), main));
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent mainContent = new ViewContent(new FakeView("anchor.partial.main", "Main"));
                ViewContent upperContent = new ViewContent(new FakeView("anchor.partial.upper", "Upper"));
                ViewContent lowerContent = new ViewContent(new FakeView("anchor.partial.lower", "Lower"));
                contentManager.open(mainContent);
                contentManager.open(upperContent);
                contentManager.open(lowerContent);
                Tab mainTab = new Tab("Main");
                Tab upperTab = new Tab("Upper");
                Tab lowerTab = new Tab("Lower");
                NbfxTabPane.setViewId(mainTab, mainContent.view().getId());
                NbfxTabPane.setViewId(upperTab, upperContent.view().getId());
                NbfxTabPane.setViewId(lowerTab, lowerContent.view().getId());
                NbfxTabPane.attachTab(main, mainTab);
                NbfxTabPane.attachTab(main, upperTab);
                NbfxTabPane.attachTab(main, lowerTab);
                manager.dock(new DockRequest(upperContent.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of()));
                NbfxTabPane upperPane = (NbfxTabPane) upperTab.getTabPane();
                NbfxTabPane lowerPane = (NbfxTabPane) Docking.area().splitArea(Side.BOTTOM);
                NbfxTabPane.attachTab(lowerPane, lowerTab);
                DockWindow window = manager.floatGroup(lowerPane.groupId(),
                        floatingOptions(WindowClosePolicy.REDOCK));
                assertTrue(((FloatingWindow) window).anchor().leaf() == upperPane
                        || ((FloatingWindow) window).anchor().farLeaf() == upperPane);
                Docking.area().detach(upperPane);
                NbfxTabPane.unregister(upperPane);

                window.close();

                assertSame(main, lowerTab.getTabPane());
                assertFalse(Docking.area().contains(lowerPane));
                assertTrue(manager.windows().isEmpty());
            } finally {
                for (TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void restructuredRedockAnchorUsesContentHomeFallback() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent mainContent = new ViewContent(new FakeView("anchor.moved.main", "Main"));
                ViewContent otherContent = new ViewContent(new FakeView("anchor.moved.other", "Other"));
                ViewContent upperContent = new ViewContent(new FakeView("anchor.moved.upper", "Upper"));
                ViewContent lowerContent = new ViewContent(new FakeView("anchor.moved.lower", "Lower"));
                for (ViewContent content : List.of(mainContent, otherContent, upperContent, lowerContent)) {
                    contentManager.open(content);
                }
                Tab mainTab = new Tab("Main");
                Tab otherTab = new Tab("Other");
                Tab upperTab = new Tab("Upper");
                Tab lowerTab = new Tab("Lower");
                NbfxTabPane.setViewId(mainTab, mainContent.view().getId());
                NbfxTabPane.setViewId(otherTab, otherContent.view().getId());
                NbfxTabPane.setViewId(upperTab, upperContent.view().getId());
                NbfxTabPane.setViewId(lowerTab, lowerContent.view().getId());
                NbfxTabPane.attachTab(main, mainTab);
                NbfxTabPane.attachTab(other, otherTab);
                NbfxTabPane.attachTab(main, upperTab);
                NbfxTabPane.attachTab(main, lowerTab);
                manager.dock(new DockRequest(upperContent.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of()));
                NbfxTabPane lowerPane = (NbfxTabPane) Docking.area().splitArea(Side.BOTTOM);
                NbfxTabPane.attachTab(lowerPane, lowerTab);
                FloatingWindow window = (FloatingWindow) manager.floatGroup(lowerPane.groupId(),
                        floatingOptions(WindowClosePolicy.REDOCK));
                Anchor<TabPane> anchor = window.anchor();
                TabPane endpoint = anchor.leaf() == Docking.area().mainPane() ? anchor.farLeaf() : anchor.leaf();
                TabPane target = endpoint == anchor.leaf() ? anchor.farLeaf() : anchor.leaf();
                Docking.area().relocate(endpoint,
                        new org.netbeans.modules.nbfx.platform.workspace.DropTarget<>(target, Side.BOTTOM));
                assertTrue(Docking.area().contains(anchor.leaf()));
                assertTrue(Docking.area().contains(anchor.farLeaf()));

                window.close();

                assertSame(main, lowerTab.getTabPane());
                assertFalse(Docking.area().contains(lowerPane));
                assertTrue(manager.windows().isEmpty());
            } finally {
                for (TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void sameShapeRedockAnchorWithReorderedLeavesUsesFallback() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                Docking.create(new WindowComposition(List.of(), null),
                        java.util.Map.of(PaneRole.MAIN.name(), main));
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                DockTree row = new DockTree.Split(Orientation.VERTICAL,
                        List.of(DockTree.DOCKED, DockTree.DOCKED), List.of(0.5));
                DockTree tree = new DockTree.Split(Orientation.HORIZONTAL,
                        List.of(row, DockTree.DOCKED, row), List.of(0.25, 0.75));
                List<TabPane> leaves = Docking.area().applyTree(tree);
                TabPane a = leaves.get(0);
                TabPane b = leaves.get(1);
                TabPane g = leaves.get(2);
                TabPane c = leaves.get(3);
                TabPane d = leaves.get(4);
                Tab gTab = new Tab("G");
                NbfxTabPane.setViewId(gTab, "anchor.identity.g");
                NbfxTabPane.attachTab(g, gTab);
                FloatingWindow window = (FloatingWindow) manager.floatGroup(((NbfxTabPane) g).groupId(),
                        floatingOptions(WindowClosePolicy.REDOCK));
                List<TabPane> originalLeaves = List.copyOf(Docking.area().leaves());
                DockTree originalShape = Docking.area().tree();

                Docking.area().relocate(a,
                        new org.netbeans.modules.nbfx.platform.workspace.DropTarget<>(c, Side.BOTTOM));
                Docking.area().relocate(d,
                        new org.netbeans.modules.nbfx.platform.workspace.DropTarget<>(b, Side.TOP));

                assertTrue(DockTrees.sameShape(originalShape, Docking.area().tree()));
                assertFalse(originalLeaves.equals(Docking.area().leaves()));
                assertTrue(Docking.area().contains(window.anchor().leaf()));
                assertTrue(Docking.area().contains(window.anchor().farLeaf()));
                window.close();
                assertSame(main, gTab.getTabPane());
                assertFalse(Docking.area().contains(g));
                assertTrue(manager.windows().isEmpty());
            } finally {
                for (TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void hiddenRedockCloseDoesNotRevealMainStage() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            DefaultContentManager contentManager = new DefaultContentManager();
            Stage mainStage = null;
            try {
                Docking.create(new WindowComposition(List.of(), null),
                        java.util.Map.of(PaneRole.MAIN.name(), main));
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                mainStage = new Stage();
                mainStage.setScene(new Scene(Docking.runtime().slides(), 800, 600));
                mainStage.show();
                ViewContent content = new ViewContent(new FakeView("anchor.hidden.main", "Hidden"));
                contentManager.open(content);
                Tab tab = new Tab("Hidden");
                NbfxTabPane.setViewId(tab, content.view().getId());
                NbfxTabPane.attachTab(main, tab);
                DockGroupId group = manager.dock(new DockRequest(content.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of())).group();
                NbfxTabPane pane = (NbfxTabPane) tab.getTabPane();
                FloatingWindow window = (FloatingWindow) manager.floatGroup(group,
                        floatingOptions(WindowClosePolicy.REDOCK));
                AtomicInteger mainShown = new AtomicInteger();
                AtomicInteger floatingShown = new AtomicInteger();
                mainStage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> mainShown.incrementAndGet());
                window.stage().addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> floatingShown.incrementAndGet());
                mainStage.hide();
                window.hide();

                window.close();

                assertFalse(mainStage.isShowing());
                assertEquals(0, mainShown.get());
                assertEquals(0, floatingShown.get());
                assertTrue(Docking.area().contains(pane));
                assertSame(tab, pane.getSelectionModel().getSelectedItem());
                assertTrue(manager.windows().stream()
                        .noneMatch(candidate -> candidate.kind() == WindowKind.FLOATING));
            } finally {
                if (mainStage != null) {
                    mainStage.close();
                }
                for (TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void hiddenFallbackRedockDoesNotActivateDestination() throws InterruptedException {
        AtomicReference<NbfxTabPane> mainRef = new AtomicReference<>();
        AtomicReference<NbfxTabPane> otherRef = new AtomicReference<>();
        AtomicReference<Stage> mainStageRef = new AtomicReference<>();
        AtomicReference<FloatingWindow> windowRef = new AtomicReference<>();
        AtomicReference<Tab> tabRef = new AtomicReference<>();
        AtomicInteger notifications = new AtomicInteger();
        AtomicBoolean cleaned = new AtomicBoolean();
        java.util.function.Consumer<TabPane> listener = pane -> notifications.incrementAndGet();
        try {
            JavaFxTestSupport.onFx(() -> {
                NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
                NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
                mainRef.set(main);
                otherRef.set(other);
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultContentManager contentManager = new DefaultContentManager();
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                Stage mainStage = new Stage();
                mainStageRef.set(mainStage);
                mainStage.setScene(new Scene(Docking.runtime().slides(), 800, 600));
                mainStage.show();
                ViewContent content = new ViewContent(new FakeView("anchor.hidden.fallback", "Fallback"));
                contentManager.open(content);
                Tab tab = new Tab("Fallback");
                tabRef.set(tab);
                NbfxTabPane.setViewId(tab, content.view().getId());
                NbfxTabPane.attachTab(main, tab);
                FloatingWindow window = (FloatingWindow) manager.floatContent(
                        content.id(), floatingOptions(WindowClosePolicy.REDOCK));
                windowRef.set(window);
                AtomicInteger mainShown = new AtomicInteger();
                AtomicInteger floatingShown = new AtomicInteger();
                mainStage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> mainShown.incrementAndGet());
                window.stage().addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> floatingShown.incrementAndGet());
                mainStage.hide();
                window.hide();
                NbfxTabPane.addActivePaneListener(listener);

                window.close();

                assertEquals(0, mainShown.get());
                assertEquals(0, floatingShown.get());
                return null;
            });
            JavaFxTestSupport.onFx(() -> {
                try {
                    assertEquals(0, notifications.get());
                    assertFalse(mainStageRef.get().isShowing());
                    assertSame(mainRef.get(), tabRef.get().getTabPane());
                    assertSame(tabRef.get(), mainRef.get().getSelectionModel().getSelectedItem());
                } finally {
                    NbfxTabPane.removeActivePaneListener(listener);
                    if (windowRef.get() != null && NbfxTabPane.tabPanes().contains(windowRef.get().pane())) {
                        NbfxTabPane.closeFloatingPane(windowRef.get().pane(), false, false);
                        NbfxTabPane.unregister(windowRef.get().pane());
                    }
                    if (mainStageRef.get() != null) {
                        mainStageRef.get().close();
                    }
                    NbfxTabPane.unregister(mainRef.get());
                    NbfxTabPane.unregister(otherRef.get());
                    DockRuntime runtime = Docking.runtime();
                    if (runtime != null) {
                        runtime.dispose();
                    }
                    cleaned.set(true);
                }
                return null;
            });
        } finally {
            if (!cleaned.get()) {
                JavaFxTestSupport.onFx(() -> {
                    NbfxTabPane.removeActivePaneListener(listener);
                    if (mainStageRef.get() != null) {
                        mainStageRef.get().close();
                    }
                    if (mainRef.get() != null) {
                        NbfxTabPane.unregister(mainRef.get());
                    }
                    if (otherRef.get() != null) {
                        NbfxTabPane.unregister(otherRef.get());
                    }
                    return null;
                });
            }
        }
    }

    @Test
    public void failedHiddenRedockKeepsWindowAndContentLive() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            FloatingWindow window = null;
            Tab tab = null;
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("close.redock.failed", "Failed"));
                contentManager.open(content);
                tab = new Tab("Failed");
                NbfxTabPane.setViewId(tab, content.view().getId());
                NbfxTabPane.attachTab(main, tab);
                window = (FloatingWindow) manager.floatContent(content.id(),
                        floatingOptions(WindowClosePolicy.REDOCK));
                Stage stage = window.stage();
                AtomicInteger shown = new AtomicInteger();
                stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                window.hide();
                Docking.runtime().dispose();
                for (TabPane pane : List.copyOf(NbfxTabPane.tabPanes())) {
                    if (pane != main && NbfxTabPane.roleOf(pane) == PaneRole.MAIN) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);

                assertFalse(manager.closeFloatingWindow(window));
                assertFalse(stage.isShowing());
                assertEquals(0, shown.get());
                assertEquals(List.of(window), manager.windows());
                assertSame(window.pane(), tab.getTabPane());
                NbfxTabPane.closeFloatingPane(window.pane(), false, false);
                NbfxTabPane.unregister(window.pane());
            } finally {
                if (window != null && NbfxTabPane.tabPanes().contains(window.pane())) {
                    NbfxTabPane.closeFloatingPane(window.pane(), false, false);
                    NbfxTabPane.unregister(window.pane());
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatsGroupAndRedocksToEdgePreservingGroup() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager);
                ViewContent content = new ViewContent(new FakeView("float.group", "Group"));
                contentManager.open(content);
                Tab tab = new Tab("Group");
                NbfxTabPane.setViewId(tab, "float.group");
                NbfxTabPane.attachTab(main, tab);

                DockRequest split = new DockRequest(content.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of());
                DockGroupId group = manager.dock(split).group();
                NbfxTabPane docked = (NbfxTabPane) tab.getTabPane();
                DockWindow window = manager.floatGroup(group, floatingOptions());
                assertTrue(window.window().isShowing());
                assertFalse(Docking.area().contains(docked));
                assertEquals(group, manager.groupOf(content.id()).orElseThrow());
                assertEquals(LayoutNode.group(group), window.layout());

                DockRequest edge = new DockRequest(content.id(), group, PaneRole.MAIN,
                        null, DockPlacement.EDGE_BOTTOM, TransferMode.MOVE, Set.of());
                DockResult result = manager.redock(window, edge);
                assertTrue(result.decision().allowed());
                assertEquals(group, result.group());
                assertTrue(Docking.area().contains(docked));
                assertEquals(group, manager.groupOf(content.id()).orElseThrow());
                assertFalse(window.window().isShowing());
                assertTrue(manager.windows().isEmpty());
            } finally {
                for (javafx.scene.control.TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    @Test
    public void floatingGroupRedockCloseUsesOriginalSplitAnchor() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane other = new NbfxTabPane(PaneRole.NAVIGATOR);
            DefaultContentManager contentManager = new DefaultContentManager();
            AtomicInteger confirmations = new AtomicInteger();
            try {
                java.util.Map<String, NbfxTabPane> panes = new java.util.LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), other);
                Docking.create(new WindowComposition(List.of(), null), panes);
                DefaultWindowManager manager = new DefaultWindowManager(contentManager,
                        documents -> {
                            confirmations.incrementAndGet();
                            return false;
                        });
                ViewContent upper = new ViewContent(new FakeView("anchor.upper", "Upper"));
                ViewContent lower = new ViewContent(new FakeView("anchor.lower", "Lower"));
                contentManager.open(upper);
                contentManager.open(lower);
                Tab mainTab = new Tab("Main");
                Tab upperTab = new Tab("Upper");
                Tab lowerTab = new Tab("Lower");
                NbfxTabPane.setViewId(mainTab, "anchor.main");
                NbfxTabPane.setViewId(upperTab, upper.view().getId());
                NbfxTabPane.setViewId(lowerTab, lower.view().getId());
                NbfxTabPane.attachTab(main, mainTab);
                NbfxTabPane.attachTab(main, upperTab);
                NbfxTabPane.attachTab(main, lowerTab);
                manager.dock(new DockRequest(upper.id(), main.groupId(), null,
                        main.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of()));
                NbfxTabPane lowerPane = (NbfxTabPane) Docking.area().splitArea(Side.BOTTOM);
                NbfxTabPane.attachTab(lowerPane, lowerTab);
                DockGroupId lowerGroup = lowerPane.groupId();
                String originalTree = DockTrees.format(Docking.area().tree());
                List<TabPane> row = Docking.area().leaves().stream()
                        .filter(pane -> pane != lowerPane).toList();
                DockWindow window = manager.floatGroup(lowerGroup, floatingOptions(WindowClosePolicy.REDOCK));
                FloatingWindow floating = (FloatingWindow) window;
                Stage stage = floating.stage();

                assertTrue(row.contains(floating.anchor().leaf()));
                assertTrue(row.contains(floating.anchor().farLeaf()));
                assertTrue(floating.anchor().leaf() != floating.anchor().farLeaf());
                assertEquals(Side.BOTTOM, floating.anchor().side());
                AtomicInteger shown = new AtomicInteger();
                stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                window.hide();
                window.close();

                assertEquals(0, confirmations.get());
                assertEquals(0, shown.get());
                assertTrue(Docking.area().contains(lowerPane));
                assertEquals(lowerGroup, manager.groupOf(lower.id()).orElseThrow());
                assertSame(lowerPane, lowerTab.getTabPane());
                assertSame(lowerTab, lowerPane.getSelectionModel().getSelectedItem());
                assertEquals(originalTree, DockTrees.format(Docking.area().tree()));
                assertTrue(manager.windows().isEmpty());
                assertTrue(contentManager.openContent().contains(lower));
            } finally {
                for (TabPane pane : new java.util.ArrayList<>(NbfxTabPane.panesByRole())) {
                    if (pane instanceof NbfxTabPane nbfx && nbfx.role() == PaneRole.DOCKED) {
                        NbfxTabPane.unregister(pane);
                    }
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(other);
                disposeDocking();
            }
            return null;
        });
    }

    private static void disposeDocking() {
        DockRuntime runtime = Docking.runtime();
        if (runtime != null) {
            runtime.dispose();
        }
    }

    private static WindowOptions floatingOptions() {
        return floatingOptions(WindowClosePolicy.CLOSE_CONTENT);
    }

    private static WindowOptions floatingOptions(WindowClosePolicy closePolicy) {
        return new WindowOptions(WindowKind.FLOATING, null, "Floating", null, null,
                false, 400, 300, true, false, null, closePolicy);
    }

    private static final class FakeView implements ViewProvider {

        private final String id;
        private final String title;

        FakeView(String id, String title) {
            this.id = id;
            this.title = title;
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
            return new Pane();
        }
    }
}
