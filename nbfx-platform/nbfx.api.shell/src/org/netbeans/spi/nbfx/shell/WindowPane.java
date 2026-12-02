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
package org.netbeans.spi.nbfx.shell;

import java.util.Objects;
import java.util.Set;
import org.netbeans.api.nbfx.layout.ViewAreaCapability;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.views.PaneKind;

/**
 * A declared permanent window pane.
 *
 * @param id            stable role id
 * @param displayName   display name
 * @param kind          editor or view pane
 * @param area          hosted view area id, or empty
 * @param keepWhenEmpty whether an empty pane stays visible
 * @param position      order among panes
 * @param capabilities  operations this pane supports; empty keeps the neutral role/kind defaults
 * @since 1.0 (capabilities added in 1.23)
 */
public record WindowPane(String id, String displayName, PaneKind kind, String area,
        boolean keepWhenEmpty, int position, Set<ViewAreaCapability> capabilities) {

    public WindowPane {
        capabilities = Set.copyOf(Objects.requireNonNull(capabilities, "capabilities"));
    }

    /**
     * A pane with neutral role/kind capability defaults.
     *
     * @param id            stable role id
     * @param displayName   display name
     * @param kind          editor or view pane
     * @param area          hosted view area id, or empty
     * @param keepWhenEmpty whether an empty pane stays visible
     * @param position      order among panes
     */
    public WindowPane(String id, String displayName, PaneKind kind, String area,
            boolean keepWhenEmpty, int position) {
        this(id, displayName, kind, area, keepWhenEmpty, position, Set.of());
    }

    /** The pane's role value. */
    public PaneRole role() {
        return PaneRole.of(id);
    }
}
