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
package org.netbeans.api.nbfx.theme;

import java.util.Map;
import java.util.Optional;
import javafx.scene.paint.Color;

/**
 * Immutable typed view over resolved theme token values. Token ids are CSS property names such as
 * {@code -nbfx-accent}. Values are already resolved (token references followed); the typed accessors
 * parse colors, lengths, numbers and fonts and return empty for a missing or unparseable value.
 *
 * @since 1.0
 */
public interface ThemeTokens {

    /** All resolved raw token values; keys are token ids, values are non-blank CSS values. */
    Map<String, String> values();

    /** The raw value of {@code id}, if present. */
    Optional<String> value(String id);

    /** The value of {@code id} parsed as a JavaFX color, if possible. */
    Optional<Color> color(String id);

    /** The value of {@code id} parsed as a pixel/number length, if possible. */
    Optional<Double> length(String id);

    /** The value of {@code id} parsed as a finite number, if possible. */
    Optional<Double> number(String id);

    /** The raw non-blank font value of {@code id}, if present. */
    Optional<String> font(String id);

    /** Whether there are no tokens. */
    default boolean isEmpty() {
        return values().isEmpty();
    }

    /** An empty token set. */
    static ThemeTokens empty() {
        return of(Map.of());
    }

    /**
     * Creates an immutable token set from resolved token values.
     *
     * @param values token id to non-blank CSS value
     * @return immutable typed tokens
     */
    static ThemeTokens of(Map<String, String> values) {
        return new ImmutableThemeTokens(values);
    }
}
