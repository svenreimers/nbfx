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

import java.util.Objects;

/**
 * The immutable description of one overlay hosted by an {@link OverlayHost}.
 *
 * @param id                the overlay identity within the host
 * @param anchor            the owner level the overlay follows; must match the host's anchor
 * @param layer             stacking layer within the host; higher layers are above lower ones
 * @param focusable         whether an interactive overlay takes keyboard focus
 * @param inputMode         the pointer/focus/action-context mode
 * @param visibleByDefault  whether the overlay starts visible
 * @since 1.7
 */
public record OverlaySpec(OverlayId id, OverlayAnchor anchor, int layer, boolean focusable,
        OverlayInputMode inputMode, boolean visibleByDefault) {

    /** Creates an overlay specification. */
    public OverlaySpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(inputMode, "inputMode");
        if (focusable && inputMode != OverlayInputMode.INTERACTIVE) {
            throw new IllegalArgumentException(
                    "focusable overlays must use OverlayInputMode.INTERACTIVE");
        }
    }
}
