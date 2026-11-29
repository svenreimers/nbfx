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

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.openide.util.NbBundle;

/** Minimal move/close/resize chrome for floating stages that opt out of native decorations. */
final class DetachedWindowChrome {

    private static final String INSTALLED = "nbfx.detachedChrome"; // NOI18N

    private DetachedWindowChrome() {
    }

    static void install(Stage stage, boolean resizable) {
        if (Boolean.TRUE.equals(stage.getProperties().get(INSTALLED))) {
            return;
        }
        stage.getProperties().put(INSTALLED, Boolean.TRUE);
        Node content = stage.getScene().getRoot();
        content.getStyleClass().add("nbfx-detached-content"); // NOI18N

        Label title = new Label();
        title.getStyleClass().add("nbfx-detached-title"); // NOI18N
        title.textProperty().bind(stage.titleProperty());
        Button close = new Button();
        close.getStyleClass().addAll("nbfx-icon-button", "close"); // NOI18N
        Region glyph = new Region();
        glyph.getStyleClass().addAll("nbfx-glyph", "close"); // NOI18N
        close.setGraphic(glyph);
        String closeText = NbBundle.getMessage(DetachedWindowChrome.class, "DetachedWindow.close"); // NOI18N
        close.setAccessibleText(closeText);
        close.setTooltip(new javafx.scene.control.Tooltip(closeText));
        close.setOnAction(_ -> {
            WindowEvent event = new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST);
            stage.fireEvent(event);
            if (!event.isConsumed()) {
                stage.close();
            }
        });
        HBox titleBar = new HBox(title, close);
        titleBar.getStyleClass().add("nbfx-detached-titlebar"); // NOI18N
        titleBar.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(title, Priority.ALWAYS);
        installDrag(titleBar, title, stage);

        BorderPane chrome = new BorderPane();
        chrome.setTop(titleBar);
        if (resizable) {
            BorderPane center = new BorderPane();
            center.setCenter(content);
            Region right = resizeRegion("nbfx-detached-resize-vertical", javafx.scene.Cursor.E_RESIZE); // NOI18N
            right.setPrefWidth(5);
            center.setRight(right);
            installResize(stage, right, true);
            chrome.setCenter(center);
            Region bottom = resizeRegion("nbfx-detached-resize-horizontal", javafx.scene.Cursor.S_RESIZE); // NOI18N
            bottom.setPrefHeight(5);
            chrome.setBottom(bottom);
            installResize(stage, bottom, false);
        } else {
            chrome.setCenter(content);
        }
        stage.getScene().setRoot(chrome);
    }

    private static Region resizeRegion(String styleClass, javafx.scene.Cursor cursor) {
        Region region = new Region();
        region.getStyleClass().add(styleClass);
        region.setCursor(cursor);
        return region;
    }

    private static void installDrag(HBox titleBar, Label title, Stage stage) {
        double[] offset = new double[2];
        boolean[] dragging = {false};
        titleBar.setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.PRIMARY
                    && (event.getTarget() == titleBar || event.getTarget() == title)) {
                offset[0] = event.getScreenX() - stage.getX();
                offset[1] = event.getScreenY() - stage.getY();
                dragging[0] = true;
            }
        });
        titleBar.setOnMouseDragged(event -> {
            if (dragging[0] && event.getButton() == MouseButton.PRIMARY
                    && (event.getTarget() == titleBar || event.getTarget() == title)) {
                stage.setX(event.getScreenX() - offset[0]);
                stage.setY(event.getScreenY() - offset[1]);
            }
        });
        titleBar.setOnMouseReleased(_ -> dragging[0] = false);
    }

    private static void installResize(Stage stage, Region region, boolean adjustWidth) {
        double[] origin = new double[2];
        region.setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                origin[0] = event.getScreenX();
                origin[1] = event.getScreenY();
            }
        });
        region.setOnMouseDragged(event -> {
            if (event.getButton() != MouseButton.PRIMARY) {
                return;
            }
            if (adjustWidth) {
                stage.setWidth(Math.max(120, stage.getWidth() + event.getScreenX() - origin[0]));
            } else {
                stage.setHeight(Math.max(100, stage.getHeight() + event.getScreenY() - origin[1]));
            }
            origin[0] = event.getScreenX();
            origin[1] = event.getScreenY();
        });
    }
}
