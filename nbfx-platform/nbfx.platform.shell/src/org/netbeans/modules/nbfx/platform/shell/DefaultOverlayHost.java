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
import java.util.Objects;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.layout.StackPane;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.content.OverlayAnchor;
import org.netbeans.api.nbfx.content.OverlayHost;
import org.netbeans.api.nbfx.content.OverlayId;
import org.netbeans.api.nbfx.content.OverlayInputMode;
import org.netbeans.api.nbfx.content.OverlaySpec;
import org.netbeans.api.nbfx.view.ActiveComponent;
import org.netbeans.api.nbfx.view.ActiveComponentContext;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * Layered window overlay host: HUD/pass-through layers leave pointer and focus input to content,
 * interactive overlays join focus traversal and publish their lookup to the active-component
 * context while focused.
 */
final class DefaultOverlayHost extends StackPane implements OverlayHost {

    private final OverlayAnchor anchor;
    private final ActiveComponentContext activeComponents;
    private final Map<OverlayId, Entry> entries = new LinkedHashMap<>();
    private long sequence;
    private Subscription focusSubscription = Subscription.EMPTY;
    private Entry activeEntry;
    private ActiveComponent.LookupComponent published;
    private ActiveComponent previousComponent;
    private Node previousFocus;
    private Node lastOwnerFocus;

    DefaultOverlayHost(OverlayAnchor anchor, ActiveComponentContext activeComponents) {
        this.anchor = Objects.requireNonNull(anchor, "anchor");
        this.activeComponents = activeComponents;
        getStyleClass().add("nbfx-overlay-host");
        setPickOnBounds(false);
        setAccessibleText(NbBundle.getMessage(DefaultOverlayHost.class,
                "OverlayHost.accessibleText"));
        sceneProperty().addListener((observable, oldScene, newScene) -> {
            focusSubscription.unsubscribe();
            focusSubscription = Subscription.EMPTY;
            if (newScene != null) {
                lastOwnerFocus = newScene.getFocusOwner();
                focusSubscription = newScene.focusOwnerProperty().subscribe(this::updateActive);
                updateActive(newScene.getFocusOwner());
            } else {
                lastOwnerFocus = null;
                deactivate(activeEntry, false);
            }
        });
    }

    OverlayAnchor anchor() {
        return anchor;
    }

    @Override
    public void add(OverlaySpec spec, Node node, Lookup lookup) {
        fxThread();
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(lookup, "lookup");
        if (spec.anchor() != anchor) {
            throw new IllegalArgumentException("Overlay " + spec.id() + " is anchored to "
                    + spec.anchor() + ", but this host is " + anchor);
        }
        if (entries.containsKey(spec.id())) {
            throw new IllegalArgumentException("Overlay already added: " + spec.id());
        }
        if (node.getParent() != null) {
            throw new IllegalArgumentException("Overlay node is already parented: " + spec.id());
        }
        if (spec.inputMode() == OverlayInputMode.INTERACTIVE) {
            node.setMouseTransparent(false);
            node.setFocusTraversable(spec.focusable());
        } else {
            node.setMouseTransparent(true);
            nonInteractive(node);
        }
        node.setVisible(spec.visibleByDefault());
        node.setManaged(spec.visibleByDefault());
        Entry entry = new Entry(spec, node, lookup, sequence++);
        int index = 0;
        for (Entry existing : entries.values()) {
            if (compare(existing, entry) < 0) {
                index++;
            }
        }
        entries.put(spec.id(), entry);
        getChildren().add(index, node);
        if (spec.inputMode() == OverlayInputMode.INTERACTIVE && getScene() != null) {
            updateActive(getScene().getFocusOwner());
        }
    }

    @Override
    public void remove(OverlayId id) {
        fxThread();
        Objects.requireNonNull(id, "id");
        Entry entry = entries.remove(id);
        if (entry == null) {
            return;
        }
        if (entry == activeEntry) {
            deactivate(entry, true);
        }
        getChildren().remove(entry.node);
    }

    @Override
    public void setVisible(OverlayId id, boolean visible) {
        fxThread();
        Objects.requireNonNull(id, "id");
        Entry entry = entries.get(id);
        if (entry == null) {
            return;
        }
        if (!visible && entry == activeEntry) {
            deactivate(entry, true);
        }
        entry.node.setVisible(visible);
        entry.node.setManaged(visible);
        if (visible && entry.spec.inputMode() == OverlayInputMode.INTERACTIVE
                && getScene() != null) {
            updateActive(getScene().getFocusOwner());
        }
    }

    /** Removes every overlay; used when the owning frame closes. */
    void clear() {
        fxThread();
        for (OverlayId id : List.copyOf(entries.keySet())) {
            remove(id);
        }
        deactivate(activeEntry, true);
    }

    private void updateActive(Node focusOwner) {
        Entry next = null;
        if (focusOwner != null) {
            for (Entry entry : entries.values()) {
                if (entry.spec.inputMode() == OverlayInputMode.INTERACTIVE
                        && entry.node.isVisible() && isDescendant(entry.node, focusOwner)) {
                    next = entry;
                    break;
                }
            }
        }
        if (next == null && focusOwner != null) {
            lastOwnerFocus = focusOwner;
        }
        if (next == activeEntry) {
            return;
        }
        if (activeEntry != null && next != null && published != null) {
            activeEntry = next;
            published = new ActiveComponent.LookupComponent(next.lookup);
            activeComponents.setActiveComponent(published);
            return;
        }
        if (activeEntry != null) {
            boolean leavingFocusInside = focusOwner != null
                    && isDescendant(activeEntry.node, focusOwner);
            deactivate(activeEntry, next == null && leavingFocusInside);
        }
        if (next != null) {
            activate(next);
        }
    }

    private void activate(Entry entry) {
        activeEntry = entry;
        if (activeComponents == null) {
            return;
        }
        if (published == null) {
            previousComponent = activeComponents.activeComponent().getValue();
            previousFocus = lastOwnerFocus;
        }
        published = new ActiveComponent.LookupComponent(entry.lookup);
        activeComponents.setActiveComponent(published);
    }

    private void deactivate(Entry leaving, boolean restoreFocus) {
        if (leaving == null || leaving != activeEntry) {
            return;
        }
        activeEntry = null;
        Node focus = previousFocus;
        previousFocus = null;
        ActiveComponent.LookupComponent component = published;
        published = null;
        ActiveComponent restore = previousComponent;
        previousComponent = null;
        if (component != null && activeComponents != null) {
            ActiveComponent current = activeComponents.activeComponent().getValue();
            if (current == component || component.equals(current)) {
                activeComponents.setActiveComponent(restore);
            }
        }
        if (restoreFocus && focus != null && getScene() != null
                && focus.getScene() == getScene()) {
            Node owner = getScene().getFocusOwner();
            if (owner == null || isDescendant(leaving.node, owner)) {
                focus.requestFocus();
            }
        }
    }

    private static void nonInteractive(Node node) {
        node.setFocusTraversable(false);
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                nonInteractive(child);
            }
        }
    }

    private static boolean isDescendant(Node ancestor, Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (current == ancestor) {
                return true;
            }
        }
        return false;
    }

    private static int compare(Entry left, Entry right) {
        int layer = Integer.compare(left.spec.layer(), right.spec.layer());
        return layer != 0 ? layer : Long.compare(left.sequence, right.sequence);
    }

    private static void fxThread() {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("Overlay host mutation requires the JavaFX Application Thread");
        }
    }

    private static final class Entry {
        final OverlaySpec spec;
        final Node node;
        final Lookup lookup;
        final long sequence;

        Entry(OverlaySpec spec, Node node, Lookup lookup, long sequence) {
            this.spec = spec;
            this.node = node;
            this.lookup = lookup;
            this.sequence = sequence;
        }
    }
}
