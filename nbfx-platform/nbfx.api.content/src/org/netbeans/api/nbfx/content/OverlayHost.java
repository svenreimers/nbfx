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
package org.netbeans.api.nbfx.content;

import javafx.scene.Node;
import org.openide.util.Lookup;

/**
 * A host for overlay layers (window, area, group or content scoped). Overlays are not split
 * leaves: they sit above their owner and follow its lifecycle. Every mutating method requires the
 * JavaFX Application Thread.
 * <p>
 * A host is bound to one {@link OverlayAnchor}; adding a specification with another anchor is
 * rejected. Adding an overlay with a duplicate id or a parented node is rejected.
 * {@link OverlayInputMode#PASS_THROUGH}/{@link OverlayInputMode#HUD} overlays are mouse-transparent
 * and their whole subtree is non-focusable, so content below keeps pointer drags and focus. A host
 * removes and restores focus/action context deterministically when an interactive overlay is
 * dismissed.
 *
 * @since 1.7
 */
public interface OverlayHost {

    /** A no-op host for shells that do not mount overlays. */
    OverlayHost NONE = new OverlayHost() {
        @Override
        public void add(OverlaySpec spec, Node node, Lookup lookup) {
        }

        @Override
        public void remove(OverlayId id) {
        }

        @Override
        public void setVisible(OverlayId id, boolean visible) {
        }
    };

    /**
     * Adds an overlay node.
     *
     * @param spec   the overlay specification
     * @param node   the unparented overlay root
     * @param lookup the overlay action-context lookup (used while an interactive overlay is active)
     */
    void add(OverlaySpec spec, Node node, Lookup lookup);

    /**
     * Removes and detaches the overlay with {@code id}; unknown ids are ignored.
     *
     * @param id the overlay identity
     */
    void remove(OverlayId id);

    /**
     * Shows or hides the overlay with {@code id}; unknown ids are ignored.
     *
     * @param id      the overlay identity
     * @param visible whether the overlay is visible
     */
    void setVisible(OverlayId id, boolean visible);
}
