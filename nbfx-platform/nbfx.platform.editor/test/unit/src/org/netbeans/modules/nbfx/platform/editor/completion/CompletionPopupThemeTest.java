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
package org.netbeans.modules.nbfx.platform.editor.completion;

import java.util.List;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.Test;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The completion popup follows live theme changes and stays neutral when no theme is installed. */
public class CompletionPopupThemeTest {

    @Test
    public void completionPopupFollowsLiveThemeChangesAndStaysNeutralWithoutInstallation()
            throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull("ThemeManager service", manager);
            manager.dispose();
            manager.configure(new ThemePolicy("test:popup", "light", ThemeMode.LIGHT, true,
                    List.of("default", "teal", "purple", "amber")));
            manager.setTheme("light");
            manager.setMode(ThemeMode.LIGHT);
            manager.setAccentScheme("default");
            CompletionPopup popup = null;
            CompletionPopup neutral = null;
            Stage owner = null;
            try {
                manager.install();
                owner = new Stage();
                owner.setScene(new Scene(new StackPane(), 120, 80));
                owner.show();
                popup = new CompletionPopup();
                popup.show(owner, 20, 20);
                assertTrue("popup is showing", popup.isShowing());
                Scene scene = popup.getScene();
                assertNotNull("popup scene", scene);
                String popupSheet = CompletionPopup.class.getResource("completion-popup.css")
                        .toExternalForm();
                assertTrue(scene.getRoot().getStylesheets().contains(popupSheet));
                String light = themeUrl(manager, "light");
                assertTrue(scene.getStylesheets().contains(light));
                assertEquals(light, scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));

                manager.setTheme("dark");
                String dark = themeUrl(manager, "dark");
                assertTrue(scene.getStylesheets().contains(dark));
                assertFalse(scene.getStylesheets().contains(light));
                assertEquals(dark, scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));

                manager.setAccentScheme("teal");
                String teal = resource(
                        "org/netbeans/modules/nbfx/platform/theme/accents/dark/teal.css");
                assertTrue(scene.getStylesheets().contains(teal));
                assertEquals(scene.getStylesheets().indexOf(dark) + 1,
                        scene.getStylesheets().indexOf(teal));
            } finally {
                if (popup != null) {
                    popup.hide();
                }
                if (owner != null) {
                    owner.hide();
                }
                manager.dispose();
            }

            try {
                neutral = new CompletionPopup();
                Scene scene = neutral.getScene();
                assertNotNull("neutral popup scene", scene);
                assertTrue(scene.getRoot().getStylesheets().contains(CompletionPopup.class
                        .getResource("completion-popup.css").toExternalForm()));
                assertNull(scene.getProperties().get(ThemeManager.SCENE_THEME_PROPERTY));
                assertFalse(scene.getStylesheets().stream().anyMatch(sheet ->
                        sheet.contains("/themes/") || sheet.contains("accents/")
                                || sheet.contains("impl/controls.css")
                                || sheet.contains("impl/defaults.css")));
            } finally {
                if (neutral != null) {
                    neutral.hide();
                }
                manager.setTheme("light");
                manager.setMode(ThemeMode.LIGHT);
                manager.setAccentScheme("default");
                manager.dispose();
            }
            return null;
        });
    }

    private static String themeUrl(ThemeManager manager, String id) {
        Theme theme = manager.themes().stream().filter(candidate -> id.equals(candidate.id()))
                .findFirst().orElseThrow();
        return resource(theme.stylesheets().get(0).path());
    }

    private static String resource(String path) {
        java.net.URL url = CompletionPopupThemeTest.class.getClassLoader().getResource(path);
        assertNotNull("resource " + path, url);
        return url.toExternalForm();
    }
}
