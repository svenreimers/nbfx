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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javafx.scene.paint.Color;

/** Immutable implementation backing {@link ThemeTokens#of(Map)}. */
final class ImmutableThemeTokens implements ThemeTokens {

    private final Map<String, String> values;

    ImmutableThemeTokens(Map<String, String> values) {
        Objects.requireNonNull(values, "values");
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = Objects.requireNonNull(entry.getKey(), "token id");
            if (key.isBlank() || !key.equals(key.trim())) {
                throw new IllegalArgumentException("token id must be non-blank and trimmed: " + key);
            }
            String value = Objects.requireNonNull(entry.getValue(), "token value for " + key).trim();
            if (value.isBlank()) {
                throw new IllegalArgumentException("token value must not be blank: " + key);
            }
            copy.put(key, value);
        }
        this.values = Map.copyOf(copy);
    }

    @Override
    public Map<String, String> values() {
        return values;
    }

    @Override
    public Optional<String> value(String id) {
        return Optional.ofNullable(values.get(Objects.requireNonNull(id, "id")));
    }

    @Override
    public Optional<Color> color(String id) {
        return value(id).flatMap(text -> {
            try {
                return Optional.of(Color.web(text));
            } catch (IllegalArgumentException ex) {
                return Optional.empty();
            }
        });
    }

    @Override
    public Optional<Double> length(String id) {
        return value(id).flatMap(text -> {
            String number = text.trim();
            if (number.endsWith("px")) {
                number = number.substring(0, number.length() - 2).trim();
            }
            return parse(number);
        });
    }

    @Override
    public Optional<Double> number(String id) {
        return value(id).flatMap(text -> parse(text.trim()));
    }

    @Override
    public Optional<String> font(String id) {
        return value(id).map(String::trim).filter(text -> !text.isEmpty());
    }

    private static Optional<Double> parse(String text) {
        if (text.isEmpty()) {
            return Optional.empty();
        }
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? Optional.of(value) : Optional.empty();
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ThemeTokens tokens && values.equals(tokens.values());
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return "ThemeTokens" + values;
    }
}
