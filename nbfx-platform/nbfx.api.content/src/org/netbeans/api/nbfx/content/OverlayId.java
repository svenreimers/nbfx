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
 * Stable identity of an overlay hosted by an {@link OverlayHost}. Identities use the shared
 * namespaced {@code namespace:name} form.
 *
 * @param namespace the namespace, for example {@code nbfx} or a product id
 * @param name      the name within the namespace
 * @since 1.7
 */
public record OverlayId(String namespace, String name) {

    /** Creates an overlay id. */
    public OverlayId {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(name, "name");
        ContentIds.Parts parts = ContentIds.parse(namespace + ":" + name);
        namespace = parts.namespace();
        name = parts.name();
    }

    /** Resolves a namespaced {@code namespace:name} overlay id. */
    public static OverlayId of(String value) {
        Objects.requireNonNull(value, "value");
        ContentIds.Parts parts = ContentIds.parse(value);
        return new OverlayId(parts.namespace(), parts.name());
    }

    /** The canonical {@code namespace:name} identity. */
    public String value() {
        return namespace + ":" + name;
    }

    @Override
    public String toString() {
        return value();
    }
}
