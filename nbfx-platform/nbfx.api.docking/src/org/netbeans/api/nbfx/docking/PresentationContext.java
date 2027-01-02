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
package org.netbeans.api.nbfx.docking;

import java.util.Objects;
import org.netbeans.api.nbfx.layout.ContentCapacity;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.PresentationId;

/**
 * Immutable input for creating a presentation host for one dock group.
 *
 * @param group the stable identity of the group to present
 * @param presentation the presentation identity requested for the group
 * @param capacity the maximum number of content instances the group accepts
 * @since 1.1
 */
public record PresentationContext(
        DockGroupId group,
        PresentationId presentation,
        ContentCapacity capacity) {

    public PresentationContext {
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(presentation, "presentation");
        Objects.requireNonNull(capacity, "capacity");
    }
}
