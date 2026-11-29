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
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.scene.control.Tab;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellProfileSpec;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.views.PaneKind;
import org.netbeans.modules.nbfx.platform.workspace.WindowEnvironment;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.test.MockLookup;

import static org.junit.Assert.*;

public class NbfxTabPaneFloatTest {

    @Test
    public void floatsTabWithSourceKindAndPreservesContentOnRedockClose() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane source = new NbfxTabPane(PaneRole.MAIN, PaneKind.EDITOR);
            NbfxTabPane floating = null;
            try {
                Tab tab = new Tab("Editor");
                NbfxTabPane.attachTab(source, tab);

                floating = NbfxTabPane.floatTab(tab, 10, 20, 400, 300);
                Stage stage = NbfxTabPane.stageOf(floating);
                assertNotNull(stage);
                assertTrue(stage.isShowing());
                assertTrue(source.getTabs().isEmpty());
                assertEquals(java.util.List.of(tab), floating.getTabs());
                assertEquals(PaneRole.DETACHED, floating.role());
                assertEquals(PaneKind.EDITOR, NbfxTabPane.kindOf(floating));

                try {
                    NbfxTabPane.showDetachedPane(floating, 0, 0, 400, 300);
                    fail("a pane already in a window was shown again");
                } catch (IllegalArgumentException expected) {
                    // as documented
                }

                stage.hide();
                assertFalse(stage.isShowing());
                assertTrue(NbfxTabPane.tabPanes().contains(floating));
                assertEquals(java.util.List.of(tab), floating.getTabs());
                stage.show();
                assertTrue(stage.isShowing());

                NbfxTabPane.closeFloatingPane(floating, true);
                assertFalse(stage.isShowing());
                assertTrue(NbfxTabPane.tabPanes().contains(floating));
                assertEquals(java.util.List.of(tab), floating.getTabs());
            } finally {
                if (floating != null) {
                    NbfxTabPane.closeFloatingPane(floating, false);
                    NbfxTabPane.unregister(floating);
                }
                NbfxTabPane.unregister(source);
            }
            return null;
        });
    }

    @Test
    public void detachedConfigurationRunsBeforeFirstShow() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            Tab tab = new Tab("Configured");
            AtomicBoolean configured = new AtomicBoolean();
            NbfxTabPane floating = (NbfxTabPane) NbfxTabPane.openDetachedWindow(
                    List.of(tab), tab, 10, 20, 400, 300, pane -> {
                        configured.set(true);
                        assertFalse(NbfxTabPane.stageOf(pane).isShowing());
                        pane.setKind(PaneKind.EDITOR);
                    });
            try {
                assertTrue(configured.get());
                assertTrue(NbfxTabPane.stageOf(floating).isShowing());
                assertEquals(PaneKind.EDITOR, floating.getKind());
            } finally {
                NbfxTabPane.closeFloatingPane(floating, false);
                NbfxTabPane.unregister(floating);
            }
            return null;
        });
    }

    @Test
    public void hiddenDetachedConfigurationDoesNotShowOrActivate() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane source = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane floating = null;
            try {
                Tab tab = new Tab("Hidden");
                NbfxTabPane.attachTab(source, tab);
                AtomicBoolean configured = new AtomicBoolean();
                AtomicInteger shown = new AtomicInteger();

                floating = (NbfxTabPane) NbfxTabPane.openDetachedWindow(
                        List.of(tab), tab, 10, 20, 400, 300, null, false, pane -> {
                            Stage stage = NbfxTabPane.stageOf(pane);
                            stage.addEventHandler(WindowEvent.WINDOW_SHOWN, _ -> shown.incrementAndGet());
                            configured.set(true);
                            assertFalse(stage.isShowing());
                        });
                Stage stage = NbfxTabPane.stageOf(floating);

                assertTrue(configured.get());
                assertFalse(stage.isShowing());
                assertEquals(0, shown.get());
                assertSame(tab, floating.getSelectionModel().getSelectedItem());
                assertSame("hidden restore must not publish its selection", source, NbfxTabPane.componentPane());

                NbfxTabPane.selectTabAndMoveToFront(tab);

                assertTrue(stage.isShowing());
                assertEquals(1, shown.get());
                assertSame(floating, NbfxTabPane.componentPane());
            } finally {
                if (floating != null) {
                    NbfxTabPane.closeFloatingPane(floating, false, false);
                    NbfxTabPane.unregister(floating);
                }
                NbfxTabPane.unregister(source);
            }
            return null;
        });
    }

    @Test
    public void nonActivatingSelectionPreservesOuterSuppression() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane source = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane floating = null;
            try {
                Tab first = new Tab("First");
                Tab second = new Tab("Second");
                NbfxTabPane.attachTab(source, first);
                NbfxTabPane.attachTab(source, second);
                floating = (NbfxTabPane) NbfxTabPane.openDetachedWindow(
                        List.of(first, second), first, 10, 20, 400, 300, null, false, pane -> {
                            NbfxTabPane.selectTabWithoutActivation(second);
                            assertSame(second, pane.getSelectionModel().getSelectedItem());
                            assertSame(source, NbfxTabPane.componentPane());
                        });
                assertSame(second, floating.getSelectionModel().getSelectedItem());
                assertSame(source, NbfxTabPane.componentPane());
            } finally {
                if (floating != null) {
                    NbfxTabPane.closeFloatingPane(floating, false, false);
                    NbfxTabPane.unregister(floating);
                }
                NbfxTabPane.unregister(source);
            }
            return null;
        });
    }

    @Test
    public void detachedBarsReceiveProfileBeforeConfigurationAndShow() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ShellProfileSpec profile = new ShellProfileSpec("floating-editor", WindowKind.FLOATING,
                    Set.of(), null, false);
            Region bars = new Region();
            AtomicInteger builds = new AtomicInteger();
            AtomicInteger configurations = new AtomicInteger();
            WindowEnvironment environment = new WindowEnvironment() {
                @Override
                public Region createDetachedBars(
                        javafx.beans.value.ObservableValue<org.netbeans.api.nbfx.editor.EditorDocument> activeDocument,
                        List<org.netbeans.api.nbfx.actions.Command> scopedCommands,
                        ShellChromeProfile selected) {
                    builds.incrementAndGet();
                    assertSame(profile, selected);
                    assertEquals(0, configurations.get());
                    return bars;
                }
            };
            MockLookup.setInstances(environment);
            NbfxTabPane floating = null;
            try {
                Tab tab = new Tab("Profile");
                floating = (NbfxTabPane) NbfxTabPane.openDetachedWindow(
                        List.of(tab), tab, 10, 20, 400, 300, profile, pane -> {
                            configurations.incrementAndGet();
                            assertEquals(1, builds.get());
                            assertFalse(NbfxTabPane.stageOf(pane).isShowing());
                        });
                Stage stage = NbfxTabPane.stageOf(floating);
                assertTrue(stage.isShowing());
                assertEquals(1, builds.get());
                assertEquals(1, configurations.get());
                assertSame(bars, ((BorderPane) stage.getScene().getRoot()).getTop());
            } finally {
                if (floating != null) {
                    NbfxTabPane.closeFloatingPane(floating, false);
                    NbfxTabPane.unregister(floating);
                }
                MockLookup.setInstances();
            }
            return null;
        });
    }

    @Test
    public void detachedIdentityAllocationIsStableAndUnique() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            DockGroupId stored = DockGroupId.of("product:allocated.float");
            DockGroupId firstId = NbfxTabPane.resolveDetachedGroupId(stored);
            NbfxTabPane first = new NbfxTabPane(PaneRole.DETACHED, PaneKind.VIEW, firstId);
            NbfxTabPane generated = new NbfxTabPane(PaneRole.DETACHED);
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            try {
                assertEquals(stored, firstId);
                NbfxTabPane.register(first);
                NbfxTabPane.unregister(first);
                DockGroupId secondId = NbfxTabPane.resolveDetachedGroupId(stored);
                assertNotEquals(firstId, secondId);
                assertNotEquals(main.groupId(), NbfxTabPane.resolveDetachedGroupId(main.groupId()));
                NbfxTabPane.unregister(generated);
                NbfxTabPane next = new NbfxTabPane(PaneRole.DETACHED);
                assertNotEquals(generated.groupId(), next.groupId());
                NbfxTabPane.unregister(next);
                DockGroupId beforeMaximum = DockGroupId.of("nbfx:detached.9223372036854775806");
                DockGroupId maximum = DockGroupId.of("nbfx:detached.9223372036854775807");
                NbfxTabPane.reserveDetachedGroupId(beforeMaximum);
                NbfxTabPane.reserveDetachedGroupId(maximum);
                NbfxTabPane afterMaximum = new NbfxTabPane(PaneRole.DETACHED);
                NbfxTabPane afterRollover = new NbfxTabPane(PaneRole.DETACHED);
                assertFalse(afterMaximum.groupId().name().contains(".-"));
                assertFalse(afterRollover.groupId().name().contains(".-"));
                assertNotEquals(beforeMaximum, afterMaximum.groupId());
                assertNotEquals(maximum, afterMaximum.groupId());
                assertNotEquals(afterMaximum.groupId(), afterRollover.groupId());
                NbfxTabPane.unregister(afterMaximum);
                NbfxTabPane.unregister(afterRollover);
            } finally {
                NbfxTabPane.unregister(first);
                NbfxTabPane.unregister(generated);
                NbfxTabPane.unregister(main);
            }
            return null;
        });
    }

    @Test
    public void normalFloatingWindowCloseUnregistersPane() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane floating = new NbfxTabPane(PaneRole.DETACHED, PaneKind.VIEW);
            try {
                NbfxTabPane.attachTab(floating, new Tab("View"));
                NbfxTabPane.showDetachedPane(floating, 0, 0, 300, 200);
                Stage stage = NbfxTabPane.stageOf(floating);
                assertTrue(stage.isShowing());

                NbfxTabPane.closeFloatingPane(floating, false);
                assertFalse(stage.isShowing());
                assertFalse(NbfxTabPane.tabPanes().contains(floating));
            } finally {
                NbfxTabPane.closeFloatingPane(floating, false);
                NbfxTabPane.unregister(floating);
            }
            return null;
        });
    }
}
