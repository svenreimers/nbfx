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

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javafx.scene.paint.Color;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Typed token parsing and immutable token snapshots. */
public class ThemeTokensTest {

    @Test
    public void defensivelyCopiesAndParsesTypedValues() {
        Map<String, String> values = new HashMap<>();
        values.put("-nbfx-accent", " #2775BF ");
        values.put("-acme-gap", "12 px");
        values.put("-acme-line", "2");
        values.put("-acme-font", "System 13px");
        values.put("-acme-bad-length", "large");

        ThemeTokens tokens = ThemeTokens.of(values);
        values.clear();
        values.put("-nbfx-accent", "red");

        assertEquals("#2775BF", tokens.value("-nbfx-accent").orElseThrow());
        assertEquals(Optional.of(Color.web("#2775BF")), tokens.color("-nbfx-accent"));
        assertEquals(Optional.of(12.0), tokens.length("-acme-gap"));
        assertEquals(Optional.of(2.0), tokens.number("-acme-line"));
        assertEquals(Optional.of("System 13px"), tokens.font("-acme-font"));
        assertEquals(Optional.empty(), tokens.length("-acme-bad-length"));
        assertEquals(Optional.empty(), tokens.color("-acme-gap"));
        assertEquals(Optional.empty(), tokens.value("-nbfx.missing"));
        assertFalse(tokens.isEmpty());
        assertEquals(5, tokens.values().size());
        assertThrows(UnsupportedOperationException.class,
                () -> tokens.values().put("-acme-new", "1"));
    }

    @Test
    public void emptyAndValidation() {
        assertTrue(ThemeTokens.empty().isEmpty());
        assertEquals(Map.of(), ThemeTokens.empty().values());
        assertThrows(NullPointerException.class, () -> ThemeTokens.of(null));
        assertThrows(IllegalArgumentException.class,
                () -> ThemeTokens.of(Map.of(" ", "1")));
        assertThrows(IllegalArgumentException.class,
                () -> ThemeTokens.of(Map.of("-acme-blank", " ")));
        assertThrows(NullPointerException.class,
                () -> ThemeTokens.of(Map.of("-acme-null", null)));
    }
}
