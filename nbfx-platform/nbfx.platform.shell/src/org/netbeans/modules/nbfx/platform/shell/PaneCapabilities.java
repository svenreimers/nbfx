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

import java.util.EnumSet;
import java.util.Set;
import javafx.scene.control.TabPane;
import org.netbeans.api.nbfx.layout.ViewAreaCapability;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.views.PaneKind;
import org.netbeans.spi.nbfx.shell.WindowPane;

/**
 * Capability policy for dock panes. A declared {@link WindowPane} capability set drives the
 * operation set; without one, the pane role and kind supply the neutral defaults. An empty declared
 * set keeps the defaults.
 */
final class PaneCapabilities {

    private static final Set<ViewAreaCapability> EDITOR = Set.copyOf(EnumSet.of(
            ViewAreaCapability.MAXIMIZABLE, ViewAreaCapability.SPLITTABLE,
            ViewAreaCapability.DETACHABLE, ViewAreaCapability.CLOSABLE,
            ViewAreaCapability.MOVABLE, ViewAreaCapability.REORDERABLE,
            ViewAreaCapability.ACCEPTS_DROPS));

    private static final Set<ViewAreaCapability> VIEW = Set.copyOf(EnumSet.of(
            ViewAreaCapability.MINIMIZABLE, ViewAreaCapability.MAXIMIZABLE,
            ViewAreaCapability.DETACHABLE, ViewAreaCapability.CLOSABLE,
            ViewAreaCapability.MOVABLE, ViewAreaCapability.REORDERABLE,
            ViewAreaCapability.ACCEPTS_DROPS));

    private static final Set<ViewAreaCapability> DETACHED = Set.copyOf(EnumSet.of(
            ViewAreaCapability.CLOSABLE, ViewAreaCapability.MOVABLE,
            ViewAreaCapability.REORDERABLE, ViewAreaCapability.ACCEPTS_DROPS));

    private static final Set<ViewAreaCapability> SLIDE = Set.copyOf(EnumSet.of(
            ViewAreaCapability.CLOSABLE));

    private PaneCapabilities() {
    }

    /** The capabilities of {@code pane}, preferring its declared pane registration. */
    static Set<ViewAreaCapability> of(TabPane pane) {
        if (pane == null) {
            return Set.of();
        }
        PaneRole role = NbfxTabPane.roleOf(pane);
        return of(role, NbfxTabPane.kindOf(pane), declared(role));
    }

    /** The declared capabilities for {@code role}, or an empty set when none are declared. */
    static Set<ViewAreaCapability> declared(PaneRole role) {
        return WindowPaneRegistry.discover().stream()
                .filter(pane -> pane.role().equals(role))
                .map(WindowPane::capabilities)
                .filter(capabilities -> !capabilities.isEmpty())
                .findFirst().orElse(Set.of());
    }

    /** Resolves capabilities from a declared set, falling back to the role/kind defaults. */
    static Set<ViewAreaCapability> of(PaneRole role, PaneKind kind,
            Set<ViewAreaCapability> declared) {
        return declared != null && !declared.isEmpty() ? declared : defaults(role, kind);
    }

    static boolean supports(TabPane pane, ViewAreaCapability capability) {
        return of(pane).contains(capability);
    }

    /** The neutral defaults used when the declared pane has no explicit capabilities. */
    static Set<ViewAreaCapability> defaults(PaneRole role, PaneKind kind) {
        if (role == PaneRole.DETACHED) {
            return DETACHED;
        }
        if (role == PaneRole.SLIDE) {
            return SLIDE;
        }
        if (role == PaneRole.MAIN || kind == PaneKind.EDITOR) {
            return EDITOR;
        }
        return VIEW;
    }
}
