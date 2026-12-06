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
import org.junit.Test;
import org.netbeans.api.nbfx.layout.ViewAreaCapability;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.views.PaneKind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Neutral role/kind capability defaults used when no logical area is registered. */
public class PaneCapabilitiesTest {

    @Test
    public void mainAndEditorPanesMaximizeButDoNotMinimize() {
        assertTrue(PaneCapabilities.defaults(PaneRole.MAIN, PaneKind.EDITOR)
                .contains(ViewAreaCapability.MAXIMIZABLE));
        assertFalse(PaneCapabilities.defaults(PaneRole.MAIN, PaneKind.EDITOR)
                .contains(ViewAreaCapability.MINIMIZABLE));
        assertFalse(PaneCapabilities.defaults(PaneRole.DOCKED, PaneKind.EDITOR)
                .contains(ViewAreaCapability.MINIMIZABLE));
        assertTrue(PaneCapabilities.defaults(PaneRole.MAIN, PaneKind.EDITOR)
                .contains(ViewAreaCapability.DETACHABLE));
        assertTrue(PaneCapabilities.defaults(PaneRole.MAIN, PaneKind.EDITOR)
                .contains(ViewAreaCapability.CLOSABLE));
    }

    @Test
    public void dockedViewPanesSupportTheFullViewOperations() {
        var capabilities = PaneCapabilities.defaults(PaneRole.DOCKED, PaneKind.VIEW);

        assertTrue(capabilities.contains(ViewAreaCapability.MINIMIZABLE));
        assertTrue(capabilities.contains(ViewAreaCapability.MAXIMIZABLE));
        assertTrue(capabilities.contains(ViewAreaCapability.DETACHABLE));
        assertTrue(capabilities.contains(ViewAreaCapability.CLOSABLE));
    }

    @Test
    public void declaredCapabilitiesBeatDefaults() {
        Set<ViewAreaCapability> declared = EnumSet.of(ViewAreaCapability.MINIMIZABLE);

        Set<ViewAreaCapability> resolved = PaneCapabilities.of(PaneRole.DOCKED, PaneKind.VIEW,
                declared);

        assertEquals(declared, resolved);
        assertFalse(resolved.contains(ViewAreaCapability.MAXIMIZABLE));
    }

    @Test
    public void emptyDeclaredCapabilitiesKeepDefaults() {
        assertEquals(PaneCapabilities.defaults(PaneRole.DOCKED, PaneKind.VIEW),
                PaneCapabilities.of(PaneRole.DOCKED, PaneKind.VIEW, Set.of()));
    }

    @Test
    public void detachedEditorPanesDoNotMaximize() {
        assertFalse(PaneCapabilities.defaults(PaneRole.DETACHED, PaneKind.EDITOR)
                .contains(ViewAreaCapability.MAXIMIZABLE));
        assertFalse(PaneCapabilities.defaults(PaneRole.SLIDE, PaneKind.EDITOR)
                .contains(ViewAreaCapability.MAXIMIZABLE));
    }

    @Test
    public void detachedAndSlidePanesDoNotMaximizeOrMinimize() {
        assertFalse(PaneCapabilities.defaults(PaneRole.DETACHED, PaneKind.VIEW)
                .contains(ViewAreaCapability.MAXIMIZABLE));
        assertFalse(PaneCapabilities.defaults(PaneRole.DETACHED, PaneKind.VIEW)
                .contains(ViewAreaCapability.MINIMIZABLE));
        assertFalse(PaneCapabilities.defaults(PaneRole.DETACHED, PaneKind.VIEW)
                .contains(ViewAreaCapability.DETACHABLE));
        assertFalse(PaneCapabilities.defaults(PaneRole.SLIDE, PaneKind.VIEW)
                .contains(ViewAreaCapability.DETACHABLE));
        assertFalse(PaneCapabilities.defaults(PaneRole.SLIDE, PaneKind.VIEW)
                .contains(ViewAreaCapability.MAXIMIZABLE));
        assertTrue(PaneCapabilities.defaults(PaneRole.SLIDE, PaneKind.VIEW)
                .contains(ViewAreaCapability.CLOSABLE));
    }

    @Test
    public void nullPaneHasNoCapabilities() {
        assertFalse(PaneCapabilities.supports(null, ViewAreaCapability.MAXIMIZABLE));
        assertTrue(PaneCapabilities.of(null).isEmpty());
    }
}
