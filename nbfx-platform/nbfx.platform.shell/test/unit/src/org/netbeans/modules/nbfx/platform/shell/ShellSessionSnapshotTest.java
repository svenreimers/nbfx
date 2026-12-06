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

import java.util.List;
import java.util.Map;
import javafx.stage.Window;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.SessionState;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowContent;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.api.nbfx.shell.WindowState;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The shell's write-side session snapshot filters invalid entries and keeps live windows. */
public class ShellSessionSnapshotTest {

    @Test
    public void includesAllLiveWindowsAndKeepsActive() {
        WindowId floatingId = WindowId.of("product:window.floating");
        WindowId customId = WindowId.of("product:window.custom");
        WindowState mainState = state(1);
        SessionState session = ShellApplication.sessionState(List.of(
                window(SessionWindowState.MAIN_ID, WindowKind.MAIN, mainState),
                window(floatingId, WindowKind.FLOATING, state(2)),
                window(customId, WindowKind.CUSTOM, state(3))), state(9), floatingId);

        assertEquals(3, session.windows().size());
        assertEquals(floatingId, session.activeWindowId());
        assertSame(mainState, session.main().orElseThrow().state());
        assertTrue(session.windows().stream().allMatch(SessionWindowState::visible));
    }

    @Test
    public void synthesizesMissingMainAndKeepsOtherWindows() {
        WindowId floatingId = WindowId.of("product:window.floating");
        WindowState mainState = state(7);
        SessionState session = ShellApplication.sessionState(
                List.of(window(floatingId, WindowKind.FLOATING, state(2))), mainState, floatingId);

        assertEquals(2, session.windows().size());
        assertEquals(SessionWindowState.MAIN_ID, session.windows().get(0).id());
        assertSame(mainState, session.main().orElseThrow().state());
        assertEquals(floatingId, session.activeWindowId());
    }

    @Test
    public void filtersReservedDuplicateAndNonCanonicalEntries() {
        WindowId floatingId = WindowId.of("product:window.floating");
        SessionState session = ShellApplication.sessionState(List.of(
                window(WindowId.of("product:not-main"), WindowKind.MAIN, state(1)),
                window(floatingId, WindowKind.FLOATING, state(2)),
                window(floatingId, WindowKind.CUSTOM, state(3)),
                window(SessionWindowState.MAIN_ID, WindowKind.CUSTOM, state(4))), state(9),
                floatingId);

        assertEquals(2, session.windows().size());
        assertEquals(SessionWindowState.MAIN_ID, session.windows().get(0).id());
        assertEquals(WindowKind.MAIN, session.windows().get(0).kind());
        assertTrue(session.windows().stream().anyMatch(window -> window.id().equals(floatingId)));
    }

    @Test
    public void capturesSafeWindowOptions() {
        WindowOptions options = new WindowOptions(WindowKind.FLOATING, null, "Detached", null,
                null, false, 500, 400, false, true, WindowDecoration.NATIVE,
                WindowClosePolicy.HIDE);

        SessionWindowState entry = ShellApplication.sessionEntry(
                window(WindowId.of("product:window.floating"), WindowKind.FLOATING, state(2)),
                options, false);

        assertFalse(entry.visible());
        assertEquals("Detached", entry.title());
        assertEquals(WindowDecoration.NATIVE, entry.decoration());
        assertEquals(WindowClosePolicy.HIDE, entry.closePolicy());
        assertFalse(entry.resizable());
        assertTrue(entry.rememberBounds());
    }

    @Test
    public void missingPreferredActiveFallsBackToMain() {
        SessionState session = ShellApplication.sessionState(
                List.of(window(SessionWindowState.MAIN_ID, WindowKind.MAIN, state(1))),
                state(9), WindowId.of("product:window.gone"));

        assertEquals(SessionWindowState.MAIN_ID, session.activeWindowId());
    }

    private static WindowState state(double x) {
        return new WindowState(List.of(), x, x, 400, 300, false, Map.of());
    }

    private static DockWindow window(WindowId id, WindowKind kind, WindowState state) {
        return new DockWindow() {
            @Override
            public WindowId id() {
                return id;
            }

            @Override
            public WindowKind kind() {
                return kind;
            }

            @Override
            public Window window() {
                return null;
            }

            @Override
            public LayoutNode layout() {
                return null;
            }

            @Override
            public WindowContent content() {
                return null;
            }

            @Override
            public void show() {
            }

            @Override
            public void hide() {
            }

            @Override
            public void close() {
            }

            @Override
            public WindowState state() {
                return state;
            }
        };
    }
}
