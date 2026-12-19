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
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.api.nbfx.theme.ThemeScope;
import org.netbeans.modules.nbfx.platform.design.DesignSystem;
import org.netbeans.modules.nbfx.platform.theme.impl.AccentSchemes;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.NbPreferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Neutral design pieces follow live themes and can be restyled by a product stylesheet. */
public class DesignSystemIntegrationTest {

    @After
    public void tearDown() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            if (manager != null && manager.policy().isPresent()) {
                manager.configure(new ThemePolicy("test:open", "light", ThemeMode.SYSTEM, true,
                        java.util.List.of("default", "teal", "purple", "amber")));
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
    public void designPiecesFollowLiveThemeAndProductRestyle() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            ThemeManager manager = Lookup.getDefault().lookup(ThemeManager.class);
            assertNotNull(manager);
            NbPreferences.forModule(NbfxTheme.class).remove("theme");
            NbPreferences.forModule(NbfxTheme.class).remove("themeMode");
            AccentSchemes.clear();
            manager.setTheme("light");
            manager.setMode(ThemeMode.LIGHT);
            manager.setAccentScheme("default");

            Label body = new Label("Body");
            VBox card = DesignSystem.card("Card", "Subtitle", body);
            Label cardTitle = (Label) ((VBox) card.getChildren().get(0)).getChildren().get(0);
            Label cardSubtitle = (Label) ((VBox) card.getChildren().get(0)).getChildren().get(1);
            TextField field = new TextField("Text");
            Button button = new Button("Action");
            VBox root = new VBox(card, field, button);
            Scene scene = new Scene(root, 420, 320);
            manager.attach(scene);
            root.applyCss();
            root.layout();

            assertTrue("the design stylesheet is part of the themed scene",
                    scene.getStylesheets().contains(DesignSystem.stylesheet()));
            Theme light = manager.theme().getValue();
            assertColor(light.tokens().color("-nbfx-surface").orElseThrow(), card);
            assertEquals(light.tokens().color("-nbfx-text-strong").orElseThrow(),
                    cardTitle.getTextFill());
            assertEquals(light.tokens().color("-nbfx-text-muted").orElseThrow(),
                    cardSubtitle.getTextFill());
            assertEquals(light.tokens().color("-nbfx-surface").orElseThrow(),
                    lastFill(field));

            manager.setMode(ThemeMode.DARK);
            root.applyCss();
            root.layout();
            Theme dark = manager.theme().getValue();
            assertColor(dark.tokens().color("-nbfx-surface").orElseThrow(), card);
            assertEquals(dark.tokens().color("-nbfx-text-strong").orElseThrow(),
                    cardTitle.getTextFill());
            assertEquals(dark.tokens().color("-nbfx-text-muted").orElseThrow(),
                    cardSubtitle.getTextFill());
            assertEquals(dark.tokens().color("-nbfx-surface").orElseThrow(),
                    lastFill(field));
            assertFalse("the card colour changes with the theme",
                    light.tokens().color("-nbfx-surface").orElseThrow()
                            .equals(dark.tokens().color("-nbfx-surface").orElseThrow()));

            // A product stylesheet is layered after the theme and overrides a design class
            // directly: no !important is needed or used.
            URL restyle = DesignSystemIntegrationTest.class.getResource("product-restyle.css");
            assertNotNull("product restyle stylesheet", restyle);
            scene.getStylesheets().add(restyle.toExternalForm());
            root.applyCss();
            root.layout();
            assertColor(Color.web("#123456"), card);

            // Explicit scopes receive the neutral control styles too, on their own root only.
            StackPane host = new StackPane();
            StackPane scoped = new StackPane(DesignSystem.card(body));
            host.getChildren().add(scoped);
            Scene hostScene = new Scene(host, 220, 120);
            ThemeScope scope = manager.createScope(scoped, dark);
            try {
                assertTrue("scope carries the design stylesheet",
                        scoped.getStylesheets().contains(DesignSystem.stylesheet()));
                hostScene.getRoot().applyCss();
                hostScene.getRoot().layout();
                VBox scopedCard = (VBox) scoped.getChildren().get(0);
                assertColor(dark.tokens().color("-nbfx-surface").orElseThrow(), scopedCard);
            } finally {
                scope.close();
            }
            return null;
        });
    }

    private static void assertColor(Color expected, javafx.scene.layout.Region region) {
        Color actual = lastFill(region);
        assertEquals(expected, actual);
    }

    private static Color lastFill(javafx.scene.layout.Region region) {
        assertNotNull("background", region.getBackground());
        java.util.List<BackgroundFill> fills = region.getBackground().getFills();
        assertFalse("background fills", fills.isEmpty());
        return (Color) fills.get(fills.size() - 1).getFill();
    }
}
