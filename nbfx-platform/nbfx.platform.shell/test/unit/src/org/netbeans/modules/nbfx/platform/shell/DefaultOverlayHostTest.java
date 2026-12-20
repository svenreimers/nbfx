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

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.netbeans.api.nbfx.content.OverlayAnchor;
import org.netbeans.api.nbfx.content.OverlayId;
import org.netbeans.api.nbfx.content.OverlayInputMode;
import org.netbeans.api.nbfx.content.OverlaySpec;
import org.netbeans.api.nbfx.view.ActiveComponent;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Overlay input modes, layer order, visibility and focus/action-context lifecycle. */
public class DefaultOverlayHostTest {

    @After
    public void hideWindows() throws InterruptedException {
        JavaFxTestSupport.hideWindows();
    }

    @Test
    public void hudAndPassThroughLeaveInputToContentAndAreValidated() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            DefaultOverlayHost host = new DefaultOverlayHost(OverlayAnchor.WINDOW,
                    new ActiveComponentContextService());
            StackPane map = new StackPane(new Region());
            map.setPickOnBounds(true);
            Label hud = new Label("Scale 1:1");
            OverlayId hudId = OverlayId.of("test:map.hud");
            host.add(new OverlaySpec(hudId, OverlayAnchor.WINDOW, 10, false,
                    OverlayInputMode.HUD, true), hud, Lookup.EMPTY);
            assertTrue("HUD must not intercept pointer input over the map",
                    hud.isMouseTransparent());
            assertFalse(hud.isFocusTraversable());
            assertTrue(host.getChildren().contains(hud));

            HBox pass = new HBox(new Label("Marker"), new Button("Not interactive"));
            Button hiddenButton = (Button) pass.getChildren().get(1);
            OverlayId passId = OverlayId.of("test:map.pass");
            host.add(new OverlaySpec(passId, OverlayAnchor.WINDOW, 20, false,
                    OverlayInputMode.PASS_THROUGH, true), pass, Lookup.EMPTY);
            assertTrue(pass.isMouseTransparent());
            assertFalse("descendants of non-interactive overlays cannot take focus",
                    hiddenButton.isFocusTraversable());

            assertThrows(IllegalArgumentException.class, () -> host.add(
                    new OverlaySpec(hudId, OverlayAnchor.WINDOW, 0, false,
                            OverlayInputMode.HUD, true), new Label("duplicate"), Lookup.EMPTY));
            StackPane parented = new StackPane();
            new StackPane(parented);
            assertThrows(IllegalArgumentException.class, () -> host.add(
                    new OverlaySpec(OverlayId.of("test:parented"), OverlayAnchor.WINDOW, 0,
                            false, OverlayInputMode.HUD, true), parented, Lookup.EMPTY));
            assertThrows(IllegalArgumentException.class, () -> host.add(
                    new OverlaySpec(OverlayId.of("test:wrong-anchor"), OverlayAnchor.CONTENT, 0,
                            false, OverlayInputMode.HUD, true), new Label("anchor"), Lookup.EMPTY));

            DefaultOverlayHost contentHost = new DefaultOverlayHost(OverlayAnchor.CONTENT, null);
            Label contentHud = new Label("Content HUD");
            OverlayId contentId = OverlayId.of("test:content.hud");
            contentHost.add(new OverlaySpec(contentId, OverlayAnchor.CONTENT, 0, false,
                    OverlayInputMode.HUD, true), contentHud, Lookup.EMPTY);
            assertTrue(contentHost.getChildren().contains(contentHud));
            contentHost.remove(contentId);
            assertFalse(contentHost.getChildren().contains(contentHud));
            contentHost.remove(contentId);
            return null;
        });
        DefaultOverlayHost offFx = JavaFxTestSupport.onFx(() ->
                new DefaultOverlayHost(OverlayAnchor.WINDOW, null));
        assertThrows(IllegalStateException.class, () -> offFx.add(
                new OverlaySpec(OverlayId.of("test:offfx"), OverlayAnchor.WINDOW, 0, false,
                        OverlayInputMode.HUD, true), new Label("off"), Lookup.EMPTY));
    }

    @Test
    public void layerOrderAndVisibilityAreStable() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            DefaultOverlayHost host = new DefaultOverlayHost(OverlayAnchor.WINDOW, null);
            Label low = new Label("low");
            Label high = new Label("high");
            Label later = new Label("later");
            OverlayId highId = OverlayId.of("test:high");
            OverlayId lowId = OverlayId.of("test:low");
            OverlayId laterId = OverlayId.of("test:later");
            host.add(new OverlaySpec(highId, OverlayAnchor.WINDOW, 20, false,
                    OverlayInputMode.HUD, false), high, Lookup.EMPTY);
            host.add(new OverlaySpec(lowId, OverlayAnchor.WINDOW, 10, false,
                    OverlayInputMode.HUD, true), low, Lookup.EMPTY);
            host.add(new OverlaySpec(laterId, OverlayAnchor.WINDOW, 20, false,
                    OverlayInputMode.HUD, true), later, Lookup.EMPTY);
            assertEquals(java.util.List.of(low, high, later), host.getChildren());
            assertFalse(high.isVisible());
            assertFalse(high.isManaged());
            host.setVisible(highId, true);
            assertTrue(high.isVisible());
            assertTrue(high.isManaged());
            host.setVisible(OverlayId.of("test:missing"), false);
            host.remove(highId);
            assertEquals(java.util.List.of(low, later), host.getChildren());
            host.clear();
            assertTrue(host.getChildren().isEmpty());
            return null;
        });
    }

    @Test
    public void interactiveOverlayUsesItsLookupWhileFocusedAndRestoresOwner() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            ActiveComponentContextService active = new ActiveComponentContextService();
            Lookup contentLookup = Lookups.fixed("content-selection");
            ActiveComponent contentComponent = new ActiveComponent.LookupComponent(contentLookup);
            active.setActiveComponent(contentComponent);

            Button contentButton = new Button("Map");
            StackPane content = new StackPane(contentButton);
            DefaultOverlayHost host = new DefaultOverlayHost(OverlayAnchor.WINDOW, active);
            Scene scene = new Scene(new StackPane(content, host), 260, 140);
            Stage stage = new Stage();
            stage.setScene(scene);
            stage.show();
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            contentButton.requestFocus();
            assertTrue("content button takes initial focus", contentButton.isFocused());

            Button paletteField = new Button("Search");
            StackPane palette = new StackPane(paletteField);
            Lookup paletteLookup = Lookups.fixed("palette-selection");
            OverlayId paletteId = OverlayId.of("test:palette");
            host.add(new OverlaySpec(paletteId, OverlayAnchor.WINDOW, 30, true,
                    OverlayInputMode.INTERACTIVE, true), palette, paletteLookup);
            assertFalse(palette.isMouseTransparent());
            paletteField.requestFocus();
            assertTrue("palette button can take focus", paletteField.isFocused());
            assertSame("scene focus follows palette", paletteField, scene.getFocusOwner());
            ActiveComponent activeNow = active.activeComponent().getValue();
            assertTrue("interactive overlay publishes its lookup while focused",
                    activeNow instanceof ActiveComponent.LookupComponent);
            assertEquals("palette-selection",
                    ((ActiveComponent.LookupComponent) activeNow).getLookup().lookup(String.class));
            assertSame(paletteLookup, ((ActiveComponent.LookupComponent) activeNow).getLookup());

            host.setVisible(paletteId, false);
            assertEquals("owner action context is restored after dismissal",
                    contentComponent, active.activeComponent().getValue());
            assertSame("focus returns to the owner after dismissal",
                    contentButton, scene.getFocusOwner());
            return null;
        });
    }
}
