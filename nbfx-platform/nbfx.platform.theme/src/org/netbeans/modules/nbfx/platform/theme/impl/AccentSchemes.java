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
package org.netbeans.modules.nbfx.platform.theme.impl;

import java.net.URL;
import java.util.List;
import java.util.Objects;
import org.netbeans.modules.nbfx.platform.theme.NbfxTheme;
import org.openide.util.NbPreferences;

/**
 * Built-in accent schemes and their per-mode CSS overlays. The default scheme keeps the accent of
 * the active theme; the others override the accent token family in light and dark variants.
 */
public final class AccentSchemes {

    /** The id that keeps the accent declared by the active theme. */
    public static final String DEFAULT = "default";

    private static final String PREFERENCE_KEY = "accentScheme";
    private static final List<String> SCHEMES = List.of(DEFAULT, "teal", "purple", "amber");
    private static final String PACKAGE = "org/netbeans/modules/nbfx/platform/theme/";

    private AccentSchemes() {
    }

    /** Available accent scheme ids in stable order, default first. */
    public static List<String> schemes() {
        return SCHEMES;
    }

    /** The selected accent scheme id, falling back to {@link #DEFAULT}. */
    public static String id() {
        String value = NbPreferences.forModule(NbfxTheme.class).get(PREFERENCE_KEY, DEFAULT);
        return SCHEMES.contains(value) ? value : DEFAULT;
    }

    /** Whether an accent scheme has been stored in preferences. */
    static boolean hasSelection() {
        return NbPreferences.forModule(NbfxTheme.class).get(PREFERENCE_KEY, null) != null;
    }

    /** Validates and stores {@code id} without applying it. */
    public static void setId(String id) {
        require(id);
        NbPreferences.forModule(NbfxTheme.class).put(PREFERENCE_KEY, id);
    }

    /** Validates an accent scheme id. */
    public static String require(String id) {
        Objects.requireNonNull(id, "accentScheme");
        if (!SCHEMES.contains(id)) {
            throw new IllegalArgumentException("Unknown accent scheme '" + id
                    + "' (available: " + String.join(", ", SCHEMES) + ")");
        }
        return id;
    }

    /** Resource path of an accent overlay for the given color mode. */
    public static String resourcePath(String id, boolean dark) {
        return PACKAGE + "accents/" + (dark ? "dark" : "light") + "/" + id + ".css";
    }

    /** Resource URL of an accent overlay, or {@code null} for {@link #DEFAULT} or a missing file. */
    public static String url(String id, boolean dark) {
        if (DEFAULT.equals(id)) {
            return null;
        }
        URL resource = NbfxTheme.class.getResource(
                "accents/" + (dark ? "dark" : "light") + "/" + id + ".css");
        return resource == null ? null : resource.toExternalForm();
    }

    /** Whether {@code url} is one of the bundled accent overlay stylesheets. */
    public static boolean isStylesheet(String url) {
        if (url == null) {
            return false;
        }
        for (String scheme : SCHEMES) {
            if (DEFAULT.equals(scheme)) {
                continue;
            }
            for (boolean dark : new boolean[]{false, true}) {
                URL resource = NbfxTheme.class.getResource(
                        "accents/" + (dark ? "dark" : "light") + "/" + scheme + ".css");
                if (resource != null && url.equals(resource.toExternalForm())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Clears the stored accent; used by tests. */
    public static void clear() {
        NbPreferences.forModule(NbfxTheme.class).remove(PREFERENCE_KEY);
    }
}
