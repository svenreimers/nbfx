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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import org.junit.Test;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.modules.nbfx.platform.workspace.DockArea;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Restore-all availability and behavior for user-minimized groups. */
public class SlidingRestoreTest {

    @Test
    public void restoreAllClearsMinimizedAvailability() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
            try {
                Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), navigator);
                Docking.create(new WindowComposition(List.of(), null), panes);
                SlidingArea slides = Docking.slides();
                DockArea<javafx.scene.control.TabPane> area = Docking.area();

                slides.minimize(navigator);
                assertTrue(area.minimizedPanes().contains(navigator));
                assertTrue(SlidingArea.minimizedAvailable().get());

                slides.restoreAllMinimized();

                assertTrue(area.minimizedPanes().isEmpty());
                assertFalse(SlidingArea.minimizedAvailable().get());
            } finally {
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(navigator);
            }
            return null;
        });
    }

    @Test
    public void removingFocusedDockedPanePublishesFallback() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
            NbfxTabPane docked = new NbfxTabPane(PaneRole.DOCKED);
            AtomicInteger notifications = new AtomicInteger();
            Consumer<TabPane> listener = pane -> notifications.incrementAndGet();
            NbfxTabPane.addActivePaneListener(listener);
            try {
                Tab tab = new Tab("Docked");
                NbfxTabPane.attachTab(docked, tab);
                docked.getSelectionModel().select(tab);
                FocusState.FOCUSED_PANE.set(docked);

                docked.getTabs().remove(tab);
                notifications.set(0);
                NbfxTabPane.unregister(docked);

                assertTrue(NbfxTabPane.componentPane() == main
                        || NbfxTabPane.componentPane() == navigator);
                assertNull(FocusState.FOCUSED_PANE.get());
                assertTrue("unregister did not republish the fallback", notifications.get() > 0);
            } finally {
                NbfxTabPane.removeActivePaneListener(listener);
                NbfxTabPane.unregister(docked);
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(navigator);
            }
            return null;
        });
    }

    @Test
    public void maximizeOnlyMinimizedPanesDoNotEnableRestoreAll() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane main = new NbfxTabPane(PaneRole.MAIN);
            NbfxTabPane navigator = new NbfxTabPane(PaneRole.NAVIGATOR);
            try {
                Map<String, NbfxTabPane> panes = new LinkedHashMap<>();
                panes.put(PaneRole.MAIN.name(), main);
                panes.put(PaneRole.NAVIGATOR.name(), navigator);
                Docking.create(new WindowComposition(List.of(), null), panes);
                SlidingArea slides = Docking.slides();
                Tab tab = new Tab("Editor");
                NbfxTabPane.attachTab(main, tab);

                slides.maximize(tab);

                assertTrue(Docking.area().isMaximized());
                assertTrue(Docking.area().minimizedPanes().contains(navigator));
                assertFalse(SlidingArea.minimizedAvailable().get());
            } finally {
                if (Docking.area() != null && Docking.area().isMaximized()) {
                    Docking.slides().restoreMaximized();
                }
                NbfxTabPane.unregister(main);
                NbfxTabPane.unregister(navigator);
            }
            return null;
        });
    }
}
