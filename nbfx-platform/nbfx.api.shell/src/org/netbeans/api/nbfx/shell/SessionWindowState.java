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
package org.netbeans.api.nbfx.shell;

import java.util.Objects;

/**
 * One window inside a {@link SessionState}: its stable identity, kind, current {@link WindowState}
 * snapshot and the safe per-window options that belong to the window rather than its content.
 * Window ids, kinds, geometry and options are persisted; JavaFX windows, icons, owners and modality
 * remain product-owned.
 *
 * @param id             the stable window identity
 * @param kind           the window kind
 * @param state          the window's layout, view and geometry snapshot
 * @param visible        whether the window was showing when captured
 * @param title          the persisted title, or {@code null} to keep the product default
 * @param decoration     the persisted decoration, or {@code null} to keep the product default
 * @param closePolicy    the persisted close policy, or {@code null} to keep the product default
 * @param resizable      the persisted resizability, or {@code null} to keep the product default
 * @param rememberBounds the persisted remembered-bounds flag, or {@code null} to keep the default
 * @since 1.20 (option components added in 1.22)
 */
public record SessionWindowState(WindowId id, WindowKind kind, WindowState state, boolean visible,
        String title, WindowDecoration decoration, WindowClosePolicy closePolicy, Boolean resizable,
        Boolean rememberBounds) {

    /** The canonical main-window identity used by session snapshots. */
    public static final WindowId MAIN_ID = WindowId.of("nbfx:window.main");

    /**
     * A visible window with product-owned option defaults.
     *
     * @param id    the stable window identity
     * @param kind  the window kind
     * @param state the window snapshot
     */
    public SessionWindowState(WindowId id, WindowKind kind, WindowState state) {
        this(id, kind, state, true, null, null, null, null, null);
    }

    public SessionWindowState {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(state, "state");
    }

    /**
     * A main-window entry for {@code state}.
     *
     * @param state the main-window snapshot
     * @return the session entry
     */
    public static SessionWindowState main(WindowState state) {
        return new SessionWindowState(MAIN_ID, WindowKind.MAIN, state);
    }
}
