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

import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowId;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** The shell's focus policy tracks the active window and group with a MAIN fallback. */
public class FocusControllerTest {

    @Test
    public void startsOnMain() {
        FocusController controller = new FocusController();

        assertEquals(SessionWindowState.MAIN_ID, controller.activeWindowId());
        assertNull(controller.activeGroupId());
    }

    @Test
    public void followsFocusedWindowAndFallsBackWhenItDisappears() {
        FocusController controller = new FocusController();
        WindowId floating = WindowId.of("product:window.floating");

        controller.windowFocused(floating);
        assertEquals(floating, controller.activeWindowId());
        controller.paneFocused(DockGroupId.of("product:group"));

        controller.windowUnavailable(floating);
        assertEquals(SessionWindowState.MAIN_ID, controller.activeWindowId());
        assertNull(controller.activeGroupId());
    }

    @Test
    public void publishesActiveWindowAndGroup() {
        ActiveWindowContextService service = new ActiveWindowContextService();
        FocusController controller = new FocusController(service);
        WindowId floating = WindowId.of("product:window.published");
        DockGroupId group = DockGroupId.of("product:group.published");

        controller.windowFocused(floating);
        controller.paneFocused(group);

        assertEquals(floating, service.activeWindow().getValue());
        assertEquals(group, service.activeGroup().getValue());

        controller.windowUnavailable(floating);

        assertEquals(SessionWindowState.MAIN_ID, service.activeWindow().getValue());
        assertNull(service.activeGroup().getValue());
    }

    @Test
    public void switchingWindowClearsThePreviousGroup() {
        FocusController controller = new FocusController();
        WindowId floating = WindowId.of("product:window.first");
        WindowId other = WindowId.of("product:window.second");
        controller.windowFocused(floating);
        controller.paneFocused(DockGroupId.of("product:first.group"));

        controller.windowFocused(other);

        assertEquals(other, controller.activeWindowId());
        assertNull(controller.activeGroupId());
    }

    @Test
    public void windowSwitchPublishesClearedGroupBeforeNewWindow() {
        ActiveWindowContextService service = new ActiveWindowContextService();
        FocusController controller = new FocusController(service);
        WindowId floating = WindowId.of("product:window.first");
        WindowId other = WindowId.of("product:window.second");
        controller.windowFocused(floating);
        controller.paneFocused(DockGroupId.of("product:first.group"));
        AtomicReference<DockGroupId> groupAtSwitch = new AtomicReference<>();
        service.activeWindow().addListener((obs, old, now) ->
                groupAtSwitch.set(service.activeGroup().getValue()));

        controller.windowFocused(other);

        assertNull(groupAtSwitch.get());
    }

    @Test
    public void followsAndClearsActiveGroup() {
        FocusController controller = new FocusController();
        DockGroupId group = DockGroupId.of("product:group");

        controller.paneFocused(group);
        assertEquals(group, controller.activeGroupId());

        controller.clearGroup();
        assertNull(controller.activeGroupId());
    }

    @Test
    public void unavailableNonActiveWindowKeepsActiveWindow() {
        FocusController controller = new FocusController();
        WindowId floating = WindowId.of("product:window.floating");
        WindowId other = WindowId.of("product:window.other");
        controller.windowFocused(floating);

        controller.windowUnavailable(other);

        assertEquals(floating, controller.activeWindowId());
    }
}
