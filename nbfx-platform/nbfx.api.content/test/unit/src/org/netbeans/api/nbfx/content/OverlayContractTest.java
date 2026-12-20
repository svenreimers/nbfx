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

import java.util.List;
import javafx.scene.Node;
import org.junit.Test;
import org.openide.util.Lookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Overlay/HUD vocabulary and spec validation. */
public class OverlayContractTest {

    @Test
    public void overlayIdUsesNamespacedIdentity() {
        OverlayId id = OverlayId.of("product:map.hud");
        assertEquals("product", id.namespace());
        assertEquals("map.hud", id.name());
        assertEquals("product:map.hud", id.value());
        assertEquals(new OverlayId("product", "map.hud"), id);
        assertThrows(NullPointerException.class, () -> OverlayId.of(null));
        assertThrows(IllegalArgumentException.class, () -> OverlayId.of("missing-namespace"));
        assertThrows(IllegalArgumentException.class, () -> OverlayId.of("bad space:name"));
    }

    @Test
    public void anchorAndInputModesCoverTheNormativeVocabulary() {
        assertEquals(List.of("CONTENT", "GROUP", "AREA", "WINDOW"),
                java.util.Arrays.stream(OverlayAnchor.values()).map(Enum::name).toList());
        assertEquals(List.of("PASS_THROUGH", "HUD", "INTERACTIVE"),
                java.util.Arrays.stream(OverlayInputMode.values()).map(Enum::name).toList());
    }

    @Test
    public void focusableIsOnlyAllowedForInteractiveOverlays() {
        OverlayId id = OverlayId.of("nbfx:palette");
        assertTrue(new OverlaySpec(id, OverlayAnchor.WINDOW, 10, true,
                OverlayInputMode.INTERACTIVE, true).focusable());
        assertFalse(new OverlaySpec(id, OverlayAnchor.CONTENT, 0, false,
                OverlayInputMode.HUD, true).focusable());
        assertThrows(IllegalArgumentException.class, () -> new OverlaySpec(id,
                OverlayAnchor.WINDOW, 0, true, OverlayInputMode.HUD, true));
        assertThrows(IllegalArgumentException.class, () -> new OverlaySpec(id,
                OverlayAnchor.WINDOW, 0, true, OverlayInputMode.PASS_THROUGH, true));
        assertThrows(NullPointerException.class, () -> new OverlaySpec(null,
                OverlayAnchor.WINDOW, 0, false, OverlayInputMode.HUD, true));
        assertThrows(NullPointerException.class, () -> new OverlaySpec(id,
                null, 0, false, OverlayInputMode.HUD, true));
        assertThrows(NullPointerException.class, () -> new OverlaySpec(id,
                OverlayAnchor.WINDOW, 0, false, null, true));
    }

    @Test
    public void overlayContentIsAnOptionalContentCapability() {
        Content content = new OverlayContent() {
            @Override
            public OverlayHost overlays() {
                return OverlayHost.NONE;
            }

            @Override
            public ContentId id() {
                return ContentId.of("test:content");
            }

            @Override
            public String instanceKey() {
                return "instance";
            }

            @Override
            public ContentKind kind() {
                return ContentKind.CANVAS;
            }

            @Override
            public String title() {
                return "Overlay content";
            }

            @Override
            public Node node() {
                return null;
            }

            @Override
            public Lookup getLookup() {
                return Lookup.EMPTY;
            }

            @Override
            public ContentRequirements requirements() {
                return ContentRequirements.SESSION_ONLY;
            }

            @Override
            public boolean canClose() {
                return true;
            }

            @Override
            public void close() {
            }

            @Override
            public ContentState saveState() {
                return ContentState.empty(id(), instanceKey());
            }

            @Override
            public void dispose() {
            }
        };
        assertTrue(content instanceof OverlayContent);
        assertSame(OverlayHost.NONE, ((OverlayContent) content).overlays());
        OverlayId id = OverlayId.of("test:overlay");
        OverlayHost.NONE.add(new OverlaySpec(id, OverlayAnchor.WINDOW, 0, false,
                OverlayInputMode.HUD, true), null, Lookup.EMPTY);
        OverlayHost.NONE.setVisible(id, false);
        OverlayHost.NONE.remove(id);
    }
}
