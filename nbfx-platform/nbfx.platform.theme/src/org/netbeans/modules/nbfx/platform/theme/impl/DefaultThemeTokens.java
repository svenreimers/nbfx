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

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.netbeans.api.nbfx.theme.ThemeTokens;
import org.netbeans.modules.nbfx.platform.theme.NbfxTheme;
import org.netbeans.modules.nbfx.platform.theme.ThemeTokenRegistry;

/** Parses and resolves the CSS token definitions of bundled/user themes and accent overlays. */
final class DefaultThemeTokens {

    private static final Logger LOG = Logger.getLogger(DefaultThemeTokens.class.getName());
    private static final Pattern DEFINITION = Pattern.compile(
            "(?m)^\\s*(-[a-z][A-Za-z0-9-]*)\\s*:\\s*([^;]+);");

    private DefaultThemeTokens() {
    }

    static ThemeTokens load(String themeId, String accentScheme, boolean dark) {
        Map<String, String> raw = new LinkedHashMap<>();
        List<String> tokenSheets = ThemeTokenRegistry.stylesheets();
        if (tokenSheets.isEmpty()) {
            read(NbfxTheme.class.getResource("impl/defaults.css"), raw);
        } else {
            for (String sheet : tokenSheets) {
                read(sheet, raw);
            }
        }
        read(ThemeResources.themeUrl(themeId), raw);
        String accentUrl = AccentSchemes.url(accentScheme, dark);
        if (accentUrl != null) {
            read(accentUrl, raw);
        }
        Map<String, String> resolved = new LinkedHashMap<>();
        for (String key : raw.keySet()) {
            if (key.startsWith("-nbfx-")) {
                resolved.put(key, resolve(key, raw));
            }
        }
        return ThemeTokens.of(resolved);
    }

    private static void read(String url, Map<String, String> definitions) {
        try {
            read(java.net.URI.create(url).toURL(), definitions);
        } catch (IllegalArgumentException | java.net.MalformedURLException ex) {
            LOG.log(Level.WARNING, "Cannot parse theme token stylesheet " + url, ex);
        }
    }

    private static void read(URL url, Map<String, String> definitions) {
        if (url == null) {
            return;
        }
        try (InputStream in = url.openStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("(?s)/\\*.*?\\*/", "");
            Matcher matcher = DEFINITION.matcher(text);
            while (matcher.find()) {
                definitions.put(matcher.group(1), matcher.group(2).trim());
            }
        } catch (IOException ex) {
            LOG.log(Level.WARNING, "Cannot read theme tokens from " + url, ex);
        }
    }

    private static String resolve(String key, Map<String, String> raw) {
        String value = raw.get(key);
        String current = key;
        for (int hops = 0; hops < 16; hops++) {
            if (value == null || !value.startsWith("-")) {
                return value == null ? "" : value;
            }
            String next = raw.get(value);
            if (next == null || value.equals(current)) {
                return value;
            }
            current = value;
            value = next;
        }
        return value == null ? "" : value;
    }
}
