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
 * One window inside a {@link SessionState}: its stable identity, kind and current
 * {@link WindowState} snapshot. Window ids and kinds are persisted; JavaFX windows are not.
 *
 * @param id    the stable window identity
 * @param kind  the window kind
 * @param state the window's layout, view and geometry snapshot
 * @since 1.20
 */
public record SessionWindowState(WindowId id, WindowKind kind, WindowState state) {

    /** The canonical main-window identity used by session snapshots. */
    public static final WindowId MAIN_ID = WindowId.of("nbfx:window.main");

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
