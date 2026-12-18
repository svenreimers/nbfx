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

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ToggleGroup;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.api.nbfx.views.DynamicMenu;
import org.netbeans.api.nbfx.views.DynamicMenuRegistration;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;

/**
 * The View &gt; Theme section. It lists the theme files currently available and applies the
 * selected one to every open window.
 *
 * @since 1.0
 */
@ServiceProvider(service = DynamicMenu.Factory.class)
@DynamicMenuRegistration(path = "Menus/View", id = "themes", position = 30)
public final class ThemeMenuFactory implements DynamicMenu.Factory {

    @Override
    public DynamicMenu create(Lookup context) {
        return new ThemeMenu();
    }

    private static final class ThemeMenu implements DynamicMenu {

        private final ObservableList<MenuItem> items = FXCollections.observableArrayList();
        private final Menu menu = new Menu(NbBundle.getMessage(ThemeMenuFactory.class, "Menu.view.themes"));

        ThemeMenu() {
            menu.setOnShowing(event -> refresh());
            refresh();
            items.add(menu);
        }

        private void refresh() {
            menu.getItems().clear();
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            if (manager == null) {
                return;
            }
            Theme active = manager.theme().getValue();
            ThemeMode selectedMode = manager.mode();
            boolean userSelectable = manager.policy().map(ThemePolicy::userSelectable).orElse(true);
            ToggleGroup modes = new ToggleGroup();
            RadioMenuItem system = modeItem("Menu.view.theme.system", ThemeMode.SYSTEM, modes, manager,
                    userSelectable);
            RadioMenuItem light = modeItem("Menu.view.theme.light", ThemeMode.LIGHT, modes, manager,
                    userSelectable);
            RadioMenuItem dark = modeItem("Menu.view.theme.dark", ThemeMode.DARK, modes, manager,
                    userSelectable);
            system.setSelected(selectedMode == ThemeMode.SYSTEM);
            light.setSelected(selectedMode == ThemeMode.LIGHT);
            dark.setSelected(selectedMode == ThemeMode.DARK);
            menu.getItems().addAll(system, light, dark);
            menu.getItems().add(new SeparatorMenuItem());

            ToggleGroup themes = new ToggleGroup();
            String currentId = active == null ? null : active.id();
            for (Theme theme : manager.themes()) {
                RadioMenuItem item = new RadioMenuItem(theme.displayName());
                item.setToggleGroup(themes);
                item.setSelected(theme.id().equals(currentId));
                item.setDisable(!userSelectable);
                item.setOnAction(event -> manager.setTheme(theme.id()));
                menu.getItems().add(item);
            }

            menu.getItems().add(new SeparatorMenuItem());
            Menu accentMenu = new Menu(NbBundle.getMessage(ThemeMenuFactory.class,
                    "Menu.view.theme.accent"));
            ToggleGroup accents = new ToggleGroup();
            String currentAccent = active == null ? null : active.accentScheme();
            for (String accent : manager.accentSchemes()) {
                RadioMenuItem item = new RadioMenuItem(NbBundle.getMessage(ThemeMenuFactory.class,
                        "Menu.view.theme.accent." + accent, accent));
                item.setToggleGroup(accents);
                item.setSelected(accent.equals(currentAccent));
                item.setDisable(!userSelectable);
                item.setOnAction(event -> manager.setAccentScheme(accent));
                accentMenu.getItems().add(item);
            }
            menu.getItems().add(accentMenu);
        }

        private static RadioMenuItem modeItem(String key, ThemeMode mode, ToggleGroup group,
                ThemeManager manager, boolean userSelectable) {
            RadioMenuItem item = new RadioMenuItem(NbBundle.getMessage(ThemeMenuFactory.class, key));
            item.setToggleGroup(group);
            item.setDisable(!userSelectable);
            item.setOnAction(event -> manager.setMode(mode));
            return item;
        }

        @Override
        public ObservableList<MenuItem> items() {
            return items;
        }
    }
}
