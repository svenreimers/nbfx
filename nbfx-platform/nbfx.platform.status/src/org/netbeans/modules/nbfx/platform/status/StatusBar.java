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
package org.netbeans.modules.nbfx.platform.status;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.netbeans.api.nbfx.status.StatusElementRegistry;
import org.netbeans.api.nbfx.status.StatusElementEntry;
import org.netbeans.api.nbfx.status.StatusHost;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * A registry-driven JavaFX status bar with three slots (left, centre, right).
 * <p>
 * The elements are supplied by {@link StatusElementRegistry} for one {@link StatusHost} (or passed
 * in directly, for tests and custom windows). A bar carries {@code status-bar} and a
 * {@code status-bar-<scope>} style class so scoped bars can be styled independently. The bar is a
 * plain JavaFX component; nothing about it is Swing.
 * <p>
 * The no-argument constructor and every method that creates a node must be called on the JavaFX
 * Application Thread.
 *
 * @since 1.0
 */
public class StatusBar extends BorderPane {

    private final StatusHost host;
    private final List<StatusElementEntry> elements;

    /** Builds the status bar for the generic window host from registered window elements. */
    public StatusBar() {
        this(StatusHost.window());
    }

    /** Builds the status bar for {@code host} from the matching registered elements. */
    public StatusBar(StatusHost host) {
        this(host, StatusElementRegistry.load(host));
    }

    /**
     * Builds the status bar for {@code host} from the matching registered elements, initializing
     * them with {@code services}.
     *
     * @param host     the status host
     * @param services the host lookup passed to each element
     * @since 1.3
     */
    public StatusBar(StatusHost host, Lookup services) {
        this(host, StatusElementRegistry.load(host, services));
    }

    /**
     * Builds a generic window status bar from {@code elements}.
     *
     * @param elements the elements to place, in discovery order
     */
    public StatusBar(List<StatusElementEntry> elements) {
        this(StatusHost.window(), elements);
    }

    /**
     * Builds the status bar for {@code host} from {@code elements}.
     *
     * @param host     the status host
     * @param elements the elements to place, in discovery order
     * @since 1.3
     */
    public StatusBar(StatusHost host, List<StatusElementEntry> elements) {
        this.host = Objects.requireNonNull(host, "host");
        this.elements = List.copyOf(Objects.requireNonNull(elements, "elements"));
        getStyleClass().addAll("status-bar",
                "status-bar-" + host.scope().name().toLowerCase(Locale.ROOT));
        setAccessibleText(NbBundle.getMessage(StatusBar.class, "StatusBar.accessibleText"));

        HBox left = slot(Pos.CENTER_LEFT, "status-bar-left", false);
        HBox fill = slot(Pos.CENTER_LEFT, "status-bar-fill", true);
        HBox right = slot(Pos.CENTER_RIGHT, "status-bar-right", false);

        for (StatusElementEntry registered : this.elements) {
            Node node = registered.element().getNode();
            if (node == null) {
                continue;
            }
            switch (registered.alignment()) {
                case LEFT -> left.getChildren().add(node);
                case CENTER, FILL -> {
                    HBox.setHgrow(node, Priority.ALWAYS);
                    if (node instanceof Region region) {
                        region.setMaxWidth(Double.MAX_VALUE);
                    }
                    fill.getChildren().add(node);
                }
                case RIGHT -> right.getChildren().add(node);
            }
        }

        setLeft(left);
        setCenter(fill);
        setRight(right);
        BorderPane.setAlignment(left, Pos.CENTER_LEFT);
        BorderPane.setAlignment(fill, Pos.CENTER_LEFT);
        BorderPane.setAlignment(right, Pos.CENTER_RIGHT);
    }

    /** The host this bar serves. */
    public final StatusHost host() {
        return host;
    }

    /** The elements this bar was built from, in order. */
    public final List<StatusElementEntry> elements() {
        return elements;
    }

    /** Disposes every element; called when the window using this status bar is closed. */
    public void dispose() {
        for (StatusElementEntry registered : elements) {
            registered.element().dispose();
        }
    }

    private static HBox slot(Pos alignment, String styleClass, boolean grow) {
        HBox box = new HBox();
        box.getStyleClass().add(styleClass);
        box.setAlignment(alignment);
        box.setFillHeight(true);
        if (grow) {
            HBox.setHgrow(box, Priority.ALWAYS);
        } else {
            box.setMaxWidth(Region.USE_PREF_SIZE);
        }
        return box;
    }
}
