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

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A snapshot of every window in the session plus the active window. This is the all-window
 * persistence model: each entry keeps its own {@link WindowState} and safe window options, and the
 * session adds the stable window identity, kind and which window was active.
 * <p>
 * Window ids are unique; a non-empty session contains exactly one {@link WindowKind#MAIN} entry,
 * which must use {@link SessionWindowState#MAIN_ID}; and a non-{@code null} active id must name one
 * of the entries. The record never holds JavaFX types.
 *
 * @param activeWindowId the active window, or {@code null} when none was active
 * @param windows        the windows, in a deterministic identity order
 * @since 1.20
 */
public record SessionState(WindowId activeWindowId, List<SessionWindowState> windows) {

    public SessionState {
        windows = windows.stream()
                .sorted(Comparator.comparing(window -> window.id().value()))
                .toList();
        Set<WindowId> ids = new HashSet<>();
        boolean seenMain = false;
        for (SessionWindowState window : windows) {
            if (!ids.add(window.id())) {
                throw new IllegalArgumentException("duplicate session window id: " + window.id());
            }
            boolean mainKind = window.kind() == WindowKind.MAIN;
            if (mainKind != SessionWindowState.MAIN_ID.equals(window.id())) {
                throw new IllegalArgumentException(
                        "the main window kind and id must agree: " + window.id());
            }
            if (mainKind) {
                if (seenMain) {
                    throw new IllegalArgumentException("session has more than one main window");
                }
                seenMain = true;
            }
        }
        if (!seenMain && !windows.isEmpty()) {
            throw new IllegalArgumentException("a non-empty session must contain the main window");
        }
        if (activeWindowId != null && !ids.contains(activeWindowId)) {
            throw new IllegalArgumentException("active window is not in the session: " + activeWindowId);
        }
    }

    /** An empty session with no windows and no active window. */
    public static SessionState empty() {
        return new SessionState(null, List.of());
    }

    /**
     * A session containing only the canonical main window.
     *
     * @param main the main-window snapshot
     * @return the single-window session
     */
    public static SessionState of(WindowState main) {
        Objects.requireNonNull(main, "main");
        return new SessionState(SessionWindowState.MAIN_ID, List.of(SessionWindowState.main(main)));
    }

    /**
     * The main-window entry, if one is present.
     *
     * @return the main entry, or empty
     */
    public Optional<SessionWindowState> main() {
        return windows.stream().filter(window -> window.kind() == WindowKind.MAIN).findFirst();
    }
}
