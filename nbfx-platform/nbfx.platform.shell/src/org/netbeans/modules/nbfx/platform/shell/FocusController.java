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

import java.util.Objects;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowId;

/**
 * The shell's focus policy: which window is active, which group is active and - through the
 * {@code ActiveComponentContext} - which content owns the global action context.
 * <p>
 * Window activation is driven by real stage focus, not by the last snapshot. Hiding or closing the
 * active window falls back to MAIN. Group activation follows the active tab pane and is cleared when
 * no pane is active.
 */
final class FocusController {

    private final ObjectProperty<WindowId> activeWindow =
            new SimpleObjectProperty<>(this, "activeWindow", SessionWindowState.MAIN_ID);
    private final ObjectProperty<DockGroupId> activeGroup =
            new SimpleObjectProperty<>(this, "activeGroup");

    WindowId activeWindowId() {
        WindowId window = activeWindow.get();
        return window == null ? SessionWindowState.MAIN_ID : window;
    }

    DockGroupId activeGroupId() {
        return activeGroup.get();
    }

    /** A window gained focus; it becomes the active window. */
    void windowFocused(WindowId window) {
        activeWindow.set(Objects.requireNonNull(window, "window"));
    }

    /** A window was hidden or closed; fall back to MAIN and clear the group when it was active. */
    void windowUnavailable(WindowId window) {
        if (Objects.requireNonNull(window, "window").equals(activeWindow.get())) {
            activeWindow.set(SessionWindowState.MAIN_ID);
            clearGroup();
        }
    }

    /** A pane's tab selection or focus changed; it becomes the active group. */
    void paneFocused(DockGroupId group) {
        activeGroup.set(group);
    }

    /** No pane is active (for example the shell lost focus). */
    void clearGroup() {
        activeGroup.set(null);
    }
}
