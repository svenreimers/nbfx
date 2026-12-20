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
package org.netbeans.api.nbfx.status;

import java.util.Objects;

/**
 * Identifies one status host: its {@link StatusScope} and the stable target within that scope.
 * <p>
 * Targets are opaque atomic tokens chosen by the host owner: a window profile id (for example
 * {@code main}, {@code floating-editor} or a custom window/profile id), an area id, a dock group id
 * or a content id. An empty target denotes a generic host of the scope. Status elements registered
 * with an empty target apply to every host of the same scope; an element with a target applies only
 * to hosts with the same scope and target.
 *
 * @param scope  the host scope
 * @param target the host target within the scope, or empty for a generic host
 * @since 1.3
 */
public record StatusHost(StatusScope scope, String target) {

    /** Creates a host descriptor. */
    public StatusHost {
        Objects.requireNonNull(scope, "scope");
        target = StatusTokens.target(target);
    }

    /** A generic window host (empty target), matching window elements with an empty target. */
    public static StatusHost window() {
        return new StatusHost(StatusScope.WINDOW, "");
    }

    /** A window host, typically a chrome profile id or custom window id. */
    public static StatusHost window(String target) {
        return new StatusHost(StatusScope.WINDOW, target);
    }

    /** An area-local status host. */
    public static StatusHost area(String target) {
        return new StatusHost(StatusScope.AREA, target);
    }

    /** A group-local status host. */
    public static StatusHost group(String target) {
        return new StatusHost(StatusScope.GROUP, target);
    }

    /** A content-local status host. */
    public static StatusHost content(String target) {
        return new StatusHost(StatusScope.CONTENT, target);
    }
}
