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

import java.util.ArrayList;
import java.util.List;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ToggleGroup;
import javafx.stage.Stage;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.shell.ActiveWindowContext;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowManager;
import org.netbeans.api.nbfx.views.DynamicMenu;
import org.netbeans.api.nbfx.views.DynamicMenuRegistration;
import org.openide.util.Lookup;
import org.openide.util.lookup.ServiceProvider;

/** Window menu section listing the open windows and activating the chosen one. */
@ServiceProvider(service = DynamicMenu.Factory.class)
@DynamicMenuRegistration(path = "Menus/Window", id = "open-windows", position = 8,
        separatorBefore = true)
public final class WindowListMenuFactory implements DynamicMenu.Factory {

    @Override
    public DynamicMenu create(Lookup context) {
        return new WindowListMenu(context);
    }

    private static final class WindowListMenu implements DynamicMenu {

        private final ObservableList<MenuItem> items = FXCollections.observableArrayList();
        private final Lookup lookup;
        private final ActiveWindowContext context;
        private final ListChangeListener<WindowId> windowsListener = change -> refresh();
        private final List<Subscription> titleSubscriptions = new ArrayList<>();
        private final Subscription activeSubscription;

        private WindowListMenu(Lookup lookup) {
            this.lookup = lookup;
            context = lookup.lookup(ActiveWindowContext.class);
            if (context != null) {
                context.openWindows().addListener(windowsListener);
                activeSubscription = context.activeWindow().subscribe(_ -> refresh());
            } else {
                activeSubscription = Subscription.EMPTY;
            }
            refresh();
        }

        @Override
        public ObservableList<MenuItem> items() {
            return items;
        }

        @Override
        public void dispose() {
            if (context != null) {
                context.openWindows().removeListener(windowsListener);
            }
            activeSubscription.unsubscribe();
            titleSubscriptions.forEach(Subscription::unsubscribe);
            titleSubscriptions.clear();
            items.clear();
        }

        private void refresh() {
            if (context == null) {
                items.clear();
                return;
            }
            WindowManager manager = lookup.lookup(WindowManager.class);
            if (manager == null) {
                manager = Docking.windowManager();
            }
            List<DockWindow> windows = manager == null ? List.of() : manager.windows();
            titleSubscriptions.forEach(Subscription::unsubscribe);
            titleSubscriptions.clear();
            WindowId active = context.activeWindow().getValue();
            ToggleGroup group = new ToggleGroup();
            List<MenuItem> built = new ArrayList<>();
            for (WindowId id : List.copyOf(context.openWindows())) {
                DockWindow window = windows.stream()
                        .filter(candidate -> id.equals(candidate.id()))
                        .findFirst().orElse(null);
                if (window == null) {
                    continue;
                }
                RadioMenuItem item = new RadioMenuItem(window.title());
                item.setMnemonicParsing(false);
                item.setToggleGroup(group);
                item.setSelected(id.equals(active));
                item.setOnAction(_ -> window.show());
                if (window.window() instanceof Stage stage) {
                    titleSubscriptions.add(stage.titleProperty().subscribe((old, now) -> refresh()));
                }
                built.add(item);
            }
            items.setAll(built);
        }
    }
}
