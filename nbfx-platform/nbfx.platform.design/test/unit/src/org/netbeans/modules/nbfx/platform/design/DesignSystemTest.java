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
package org.netbeans.modules.nbfx.platform.design;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.junit.Test;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Contract of the neutral default design system: CSS classes, kit pieces, density and a11y. */
public class DesignSystemTest {

    private static final List<String> CLASSES = List.of(
            DesignSystem.CARD, DesignSystem.CARD_HEADER, DesignSystem.CARD_TITLE,
            DesignSystem.CARD_SUBTITLE, DesignSystem.CARD_BODY,
            DesignSystem.DRAWER, DesignSystem.DRAWER_HEADER, DesignSystem.DRAWER_TITLE,
            DesignSystem.DRAWER_BODY, DesignSystem.DRAWER_FOOTER,
            DesignSystem.NOTIFICATION, DesignSystem.NOTIFICATION_INFO,
            DesignSystem.NOTIFICATION_SUCCESS, DesignSystem.NOTIFICATION_WARNING,
            DesignSystem.NOTIFICATION_DANGER, DesignSystem.NOTIFICATION_BODY,
            DesignSystem.NOTIFICATION_TITLE, DesignSystem.NOTIFICATION_MESSAGE,
            DesignSystem.NOTIFICATION_ACTIONS,
            DesignSystem.EMPTY_STATE, DesignSystem.EMPTY_STATE_TITLE,
            DesignSystem.EMPTY_STATE_MESSAGE, DesignSystem.FOCUS_RING,
            DesignSystem.PROPERTY_SHEET,
            DesignSystem.TEXT_TITLE, DesignSystem.TEXT_HEADING, DesignSystem.TEXT_CAPTION,
            DesignSystem.TEXT_MUTED, DesignSystem.TEXT_MONOSPACE,
            DesignSystem.DENSITY_COMPACT, DesignSystem.DENSITY_COMFORTABLE,
            DesignSystem.GAP_XS, DesignSystem.GAP_SM, DesignSystem.GAP_MD, DesignSystem.GAP_LG,
            DesignSystem.ICON_SMALL, DesignSystem.ICON_MEDIUM, DesignSystem.ICON_LARGE);

    @Test
    public void stylesheetDefinesEveryKitClassWithoutImportantOrRawColours() throws Exception {
        assertSame(DesignSystem.stylesheetUrl(), DesignSystem.stylesheetUrl());
        assertEquals(List.of(DesignSystem.stylesheet()), DesignSystem.stylesheets());
        String source;
        try (InputStream in = DesignSystem.stylesheetUrl().openStream()) {
            source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertFalse("stylesheet is empty", source.isBlank());
        String css = source.replaceAll("(?s)/\\*.*?\\*/", "");
        assertFalse("no !important hacks", css.contains("!important"));
        assertFalse("no raw hex colours in the neutral kit", css.matches("(?s).*#[0-9A-Fa-f]{3,8}.*"));
        assertTrue("theme tokens map to Modena variables",
                css.contains("-fx-base: -nbfx-neutral;"));
        for (String styleClass : CLASSES) {
            assertTrue("missing style rule for ." + styleClass,
                    css.contains("." + styleClass));
        }
    }

    @Test
    public void buildsCardsDrawersNotificationsEmptyStatesAndTypography() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            Label body = new Label("Body");
            VBox card = DesignSystem.card("Card title", "Card subtitle", body);
            assertTrue(card.getStyleClass().contains(DesignSystem.CARD));
            VBox header = (VBox) card.getChildren().get(0);
            assertTrue(header.getStyleClass().contains(DesignSystem.CARD_HEADER));
            Label title = (Label) header.getChildren().get(0);
            assertEquals("Card title", title.getText());
            assertTrue(title.getStyleClass().contains(DesignSystem.CARD_TITLE));
            Label subtitle = (Label) header.getChildren().get(1);
            assertEquals("Card subtitle", subtitle.getText());
            assertTrue(subtitle.getStyleClass().contains(DesignSystem.CARD_SUBTITLE));
            VBox cardBody = (VBox) card.getChildren().get(1);
            assertTrue(cardBody.getStyleClass().contains(DesignSystem.CARD_BODY));
            assertSame(body, cardBody.getChildren().get(0));
            assertEquals(1, DesignSystem.card(body).getChildren().size());

            VBox drawer = DesignSystem.drawer("Drawer title", body, new Button("Done"));
            assertTrue(drawer.getStyleClass().contains(DesignSystem.DRAWER));
            assertEquals(3, drawer.getChildren().size());
            assertTrue(drawer.getChildren().get(0).getStyleClass()
                    .contains(DesignSystem.DRAWER_HEADER));
            assertTrue(((VBox) drawer.getChildren().get(0)).getChildren().get(0).getStyleClass()
                    .contains(DesignSystem.DRAWER_TITLE));
            assertTrue(drawer.getChildren().get(1).getStyleClass()
                    .contains(DesignSystem.DRAWER_BODY));
            assertTrue(drawer.getChildren().get(2).getStyleClass()
                    .contains(DesignSystem.DRAWER_FOOTER));

            Button action = new Button("Retry");
            HBox notification = DesignSystem.notification(DesignSystem.Severity.WARNING,
                    "Heads up", "The build did not finish.", action);
            assertTrue(notification.getStyleClass().contains(DesignSystem.NOTIFICATION));
            assertTrue(notification.getStyleClass().contains(DesignSystem.NOTIFICATION_WARNING));
            assertEquals("Heads up. The build did not finish.", notification.getAccessibleText());
            assertFalse("the banner itself is not in the tab order",
                    notification.isFocusTraversable());
            assertTrue("action controls stay focusable", action.isFocusTraversable());
            VBox notificationBody = (VBox) notification.getChildren().get(0);
            assertTrue(notificationBody.getStyleClass().contains(DesignSystem.NOTIFICATION_BODY));
            assertTrue(notificationBody.getChildren().get(0).getStyleClass()
                    .contains(DesignSystem.NOTIFICATION_TITLE));
            assertTrue(notificationBody.getChildren().get(1).getStyleClass()
                    .contains(DesignSystem.NOTIFICATION_MESSAGE));
            HBox actions = (HBox) notification.getChildren().get(1);
            assertTrue(actions.getStyleClass().contains(DesignSystem.NOTIFICATION_ACTIONS));
            assertSame(action, actions.getChildren().get(0));
            assertTrue(DesignSystem.notification(DesignSystem.Severity.INFO, "Info", null)
                    .getStyleClass().contains(DesignSystem.NOTIFICATION_INFO));
            assertTrue(DesignSystem.notification(DesignSystem.Severity.SUCCESS, "Done", null)
                    .getStyleClass().contains(DesignSystem.NOTIFICATION_SUCCESS));
            assertTrue(DesignSystem.notification(DesignSystem.Severity.DANGER, "Failed", null)
                    .getStyleClass().contains(DesignSystem.NOTIFICATION_DANGER));

            Button emptyAction = new Button("Open");
            VBox empty = DesignSystem.emptyState("Nothing here", "Open a file to begin.", emptyAction);
            assertTrue(empty.getStyleClass().contains(DesignSystem.EMPTY_STATE));
            assertEquals("Nothing here. Open a file to begin.", empty.getAccessibleText());
            assertFalse(empty.isFocusTraversable());
            assertTrue(empty.getChildren().get(0).getStyleClass()
                    .contains(DesignSystem.EMPTY_STATE_TITLE));
            assertTrue(empty.getChildren().get(1).getStyleClass()
                    .contains(DesignSystem.EMPTY_STATE_MESSAGE));
            assertSame(emptyAction, empty.getChildren().get(2));

            Label titleLabel = DesignSystem.title("Title");
            Label headingLabel = DesignSystem.heading("Heading");
            Label captionLabel = DesignSystem.caption("Caption");
            assertEquals("Title", titleLabel.getText());
            assertTrue(titleLabel.getStyleClass().contains(DesignSystem.TEXT_TITLE));
            assertTrue(headingLabel.getStyleClass().contains(DesignSystem.TEXT_HEADING));
            assertTrue(captionLabel.getStyleClass().contains(DesignSystem.TEXT_CAPTION));
            return null;
        });
    }

    @Test
    public void densityAndAccessibilityHelpersAreIdempotent() throws Exception {
        JavaFxTestSupport.onFx(() -> {
            VBox root = new VBox();
            assertSame(root, DesignSystem.density(root, DesignSystem.Density.COMPACT));
            assertTrue(root.getStyleClass().contains(DesignSystem.DENSITY_COMPACT));
            DesignSystem.density(root, DesignSystem.Density.COMFORTABLE);
            assertFalse(root.getStyleClass().contains(DesignSystem.DENSITY_COMPACT));
            assertTrue(root.getStyleClass().contains(DesignSystem.DENSITY_COMFORTABLE));
            DesignSystem.density(root, DesignSystem.Density.NORMAL);
            assertFalse(root.getStyleClass().contains(DesignSystem.DENSITY_COMPACT));
            assertFalse(root.getStyleClass().contains(DesignSystem.DENSITY_COMFORTABLE));

            Node node = DesignSystem.accessible(new Button("Go"), "Run the task",
                    "Runs the selected task");
            assertEquals("Run the task", node.getAccessibleText());
            assertEquals("Runs the selected task", node.getAccessibleHelp());
            DesignSystem.accessible(node, " ", null);
            assertEquals("blank text does not clear the name",
                    "Run the task", node.getAccessibleText());
            assertEquals("Runs the selected task", node.getAccessibleHelp());
            assertNotNull(node);
            return null;
        });
    }
}
