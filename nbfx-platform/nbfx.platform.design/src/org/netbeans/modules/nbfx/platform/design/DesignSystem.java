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

import java.net.URL;
import java.util.List;
import java.util.Objects;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * The neutral default design system: the shared control stylesheet and small composite building
 * blocks layered on the theme's {@code -nbfx-*} tokens. It is internal to the platform; the
 * public styling contract is the token names and the documented style classes, not these helper
 * types. A product can restyle the classes with its own stylesheet or replace the shell.
 */
public final class DesignSystem {

    /** Root style of a neutral card surface. */
    public static final String CARD = "nbfx-card";
    public static final String CARD_HEADER = "nbfx-card-header";
    public static final String CARD_TITLE = "nbfx-card-title";
    public static final String CARD_SUBTITLE = "nbfx-card-subtitle";
    public static final String CARD_BODY = "nbfx-card-body";

    /** Root style of a neutral side drawer. */
    public static final String DRAWER = "nbfx-drawer";
    public static final String DRAWER_HEADER = "nbfx-drawer-header";
    public static final String DRAWER_TITLE = "nbfx-drawer-title";
    public static final String DRAWER_BODY = "nbfx-drawer-body";
    public static final String DRAWER_FOOTER = "nbfx-drawer-footer";

    /** Neutral notification banner and its severity variants. */
    public static final String NOTIFICATION = "nbfx-notification";
    public static final String NOTIFICATION_INFO = "nbfx-notification-info";
    public static final String NOTIFICATION_SUCCESS = "nbfx-notification-success";
    public static final String NOTIFICATION_WARNING = "nbfx-notification-warning";
    public static final String NOTIFICATION_DANGER = "nbfx-notification-danger";
    public static final String NOTIFICATION_BODY = "nbfx-notification-body";
    public static final String NOTIFICATION_TITLE = "nbfx-notification-title";
    public static final String NOTIFICATION_MESSAGE = "nbfx-notification-message";
    public static final String NOTIFICATION_ACTIONS = "nbfx-notification-actions";

    /** Neutral empty-state placeholder. */
    public static final String EMPTY_STATE = "nbfx-empty-state";
    public static final String EMPTY_STATE_TITLE = "nbfx-empty-state-title";
    public static final String EMPTY_STATE_MESSAGE = "nbfx-empty-state-message";

    /** Accent outline for custom interactive surfaces that manage their own focus state. */
    public static final String FOCUS_RING = "nbfx-focus-ring";

    /** Applied to the property sheet surface by {@code platform.nodes}. */
    public static final String PROPERTY_SHEET = "nbfx-property-sheet";

    /** Typography classes applied on top of the neutral control styles. */
    public static final String TEXT_TITLE = "nbfx-text-title";
    public static final String TEXT_HEADING = "nbfx-text-heading";
    public static final String TEXT_CAPTION = "nbfx-text-caption";
    public static final String TEXT_MUTED = "nbfx-text-muted";
    public static final String TEXT_MONOSPACE = "nbfx-text-monospace";

    /** Density modifiers applied to a container. */
    public static final String DENSITY_COMPACT = "nbfx-density-compact";
    public static final String DENSITY_COMFORTABLE = "nbfx-density-comfortable";

    /** Spacing utility classes for containers. */
    public static final String GAP_XS = "nbfx-gap-xs";
    public static final String GAP_SM = "nbfx-gap-sm";
    public static final String GAP_MD = "nbfx-gap-md";
    public static final String GAP_LG = "nbfx-gap-lg";

    /** Icon size classes for region-backed icon hosts. */
    public static final String ICON_SMALL = "nbfx-icon-small";
    public static final String ICON_MEDIUM = "nbfx-icon-medium";
    public static final String ICON_LARGE = "nbfx-icon-large";

    /** Neutral spacing and radius scale shared by default kit pieces. */
    public static final double SPACE_XS = 2;
    public static final double SPACE_SM = 4;
    public static final double SPACE_MD = 8;
    public static final double SPACE_LG = 12;
    public static final double RADIUS_SM = 2;
    public static final double RADIUS_MD = 4;
    public static final double RADIUS_LG = 6;

    /** Neutral motion durations for shell/kit animations. */
    public static final int MOTION_FAST_MS = 120;
    public static final int MOTION_NORMAL_MS = 180;

    /** Severity of a neutral notification banner. */
    public enum Severity {
        INFO, SUCCESS, WARNING, DANGER
    }

    /** Density modifier supported by the neutral kit. */
    public enum Density {
        NORMAL, COMPACT, COMFORTABLE
    }

    private static final URL STYLESHEET_URL = Objects.requireNonNull(
            DesignSystem.class.getResource("design.css"), "design.css");

    private DesignSystem() {
    }

    /** URL of the neutral design stylesheet. */
    public static URL stylesheetUrl() {
        return STYLESHEET_URL;
    }

    /** External form of the neutral design stylesheet URL. */
    public static String stylesheet() {
        return STYLESHEET_URL.toExternalForm();
    }

    /** Ordered stylesheets of the neutral design system. */
    public static List<String> stylesheets() {
        return List.of(stylesheet());
    }

    /** Wraps {@code body} in a neutral card surface. */
    public static VBox card(Node body) {
        return card(null, null, body);
    }

    /** Wraps {@code body} in a neutral card with optional title and subtitle header. */
    public static VBox card(String title, String subtitle, Node body) {
        Objects.requireNonNull(body, "body");
        VBox root = new VBox();
        root.getStyleClass().add(CARD);
        if (isPresent(title) || isPresent(subtitle)) {
            VBox header = new VBox();
            header.getStyleClass().add(CARD_HEADER);
            if (isPresent(title)) {
                Label label = new Label(title);
                label.getStyleClass().add(CARD_TITLE);
                label.setWrapText(true);
                header.getChildren().add(label);
            }
            if (isPresent(subtitle)) {
                Label label = new Label(subtitle);
                label.getStyleClass().add(CARD_SUBTITLE);
                label.setWrapText(true);
                header.getChildren().add(label);
            }
            root.getChildren().add(header);
        }
        VBox content = new VBox(body);
        content.getStyleClass().add(CARD_BODY);
        root.getChildren().add(content);
        return root;
    }

    /** Creates a neutral side drawer with optional title and footer. */
    public static VBox drawer(String title, Node body, Node footer) {
        Objects.requireNonNull(body, "body");
        VBox root = new VBox();
        root.getStyleClass().add(DRAWER);
        if (isPresent(title)) {
            VBox header = new VBox();
            header.getStyleClass().add(DRAWER_HEADER);
            Label label = new Label(title);
            label.getStyleClass().add(DRAWER_TITLE);
            label.setWrapText(true);
            header.getChildren().add(label);
            root.getChildren().add(header);
        }
        VBox content = new VBox(body);
        content.getStyleClass().add(DRAWER_BODY);
        root.getChildren().add(content);
        if (footer != null) {
            VBox actions = new VBox(footer);
            actions.getStyleClass().add(DRAWER_FOOTER);
            root.getChildren().add(actions);
        }
        return root;
    }

    /**
     * Creates an accessible neutral notification banner with optional action controls. The title
     * and message carry the meaning; the severity only accents the leading border, so callers do
     * not rely on colour alone to explain the outcome.
     */
    public static HBox notification(Severity severity, String title, String message,
            Node... actions) {
        Objects.requireNonNull(severity, "severity");
        HBox root = new HBox();
        root.getStyleClass().addAll(NOTIFICATION, severityClass(severity));
        root.setFocusTraversable(false);
        VBox body = new VBox();
        body.getStyleClass().add(NOTIFICATION_BODY);
        if (isPresent(title)) {
            Label label = new Label(title);
            label.getStyleClass().add(NOTIFICATION_TITLE);
            label.setWrapText(true);
            body.getChildren().add(label);
        }
        if (isPresent(message)) {
            Label label = new Label(message);
            label.getStyleClass().add(NOTIFICATION_MESSAGE);
            label.setWrapText(true);
            body.getChildren().add(label);
        }
        if (!body.getChildren().isEmpty()) {
            root.getChildren().add(body);
        }
        if (actions != null && actions.length > 0) {
            HBox actionBox = new HBox();
            actionBox.getStyleClass().add(NOTIFICATION_ACTIONS);
            actionBox.setAlignment(Pos.CENTER_RIGHT);
            for (Node action : actions) {
                if (action != null) {
                    actionBox.getChildren().add(action);
                }
            }
            if (!actionBox.getChildren().isEmpty()) {
                HBox.setHgrow(body, Priority.ALWAYS);
                root.getChildren().add(actionBox);
            }
        }
        String accessible = accessibleText(title, message);
        if (!accessible.isEmpty()) {
            root.setAccessibleText(accessible);
        }
        return root;
    }

    /** Creates a neutral empty-state placeholder with optional action. */
    public static VBox emptyState(String title, String message, Node action) {
        VBox root = new VBox();
        root.getStyleClass().add(EMPTY_STATE);
        root.setAlignment(Pos.CENTER);
        root.setFocusTraversable(false);
        if (isPresent(title)) {
            Label label = new Label(title);
            label.getStyleClass().add(EMPTY_STATE_TITLE);
            label.setWrapText(true);
            root.getChildren().add(label);
        }
        if (isPresent(message)) {
            Label label = new Label(message);
            label.getStyleClass().add(EMPTY_STATE_MESSAGE);
            label.setWrapText(true);
            root.getChildren().add(label);
        }
        if (action != null) {
            root.getChildren().add(action);
        }
        String accessible = accessibleText(title, message);
        if (!accessible.isEmpty()) {
            root.setAccessibleText(accessible);
        }
        return root;
    }

    /** Creates a title label of the neutral typography scale. */
    public static Label title(String text) {
        return styledLabel(text, TEXT_TITLE);
    }

    /** Creates a heading label of the neutral typography scale. */
    public static Label heading(String text) {
        return styledLabel(text, TEXT_HEADING);
    }

    /** Creates a caption label of the neutral typography scale. */
    public static Label caption(String text) {
        return styledLabel(text, TEXT_CAPTION);
    }

    /** Applies the neutral density modifier to {@code node}. */
    public static <T extends Node> T density(T node, Density density) {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(density, "density");
        node.getStyleClass().removeAll(DENSITY_COMPACT, DENSITY_COMFORTABLE);
        if (density == Density.COMPACT) {
            node.getStyleClass().add(DENSITY_COMPACT);
        } else if (density == Density.COMFORTABLE) {
            node.getStyleClass().add(DENSITY_COMFORTABLE);
        }
        return node;
    }

    /** Sets accessible name and help text on {@code node} when nonblank. */
    public static <T extends Node> T accessible(T node, String accessibleText, String accessibleHelp) {
        Objects.requireNonNull(node, "node");
        if (isPresent(accessibleText)) {
            node.setAccessibleText(accessibleText);
        }
        if (isPresent(accessibleHelp)) {
            node.setAccessibleHelp(accessibleHelp);
        }
        return node;
    }

    private static Label styledLabel(String text, String styleClass) {
        Label label = new Label(Objects.requireNonNull(text, "text"));
        label.getStyleClass().add(styleClass);
        return label;
    }

    private static String severityClass(Severity severity) {
        return switch (severity) {
            case INFO -> NOTIFICATION_INFO;
            case SUCCESS -> NOTIFICATION_SUCCESS;
            case WARNING -> NOTIFICATION_WARNING;
            case DANGER -> NOTIFICATION_DANGER;
        };
    }

    private static String accessibleText(String title, String message) {
        if (isPresent(title) && isPresent(message)) {
            return title + ". " + message;
        }
        return isPresent(title) ? title : isPresent(message) ? message : "";
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }
}
