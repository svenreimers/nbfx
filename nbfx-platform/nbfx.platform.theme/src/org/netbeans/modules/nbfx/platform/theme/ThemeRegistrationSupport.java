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
package org.netbeans.modules.nbfx.platform.theme;

/**
 * Pure validation shared by the theme registration processor and the runtime registry. Keeping
 * it free of JavaFX and runtime references lets annotation processing validate inputs without
 * loading the theme engine.
 */
public final class ThemeRegistrationSupport {

    private ThemeRegistrationSupport() {
    }

    /** Whether {@code id} is a file-safe atomic token usable as a theme id. */
    public static boolean isValidId(String id) {
        return id != null && !id.isBlank()
                && id.equals(id.trim())
                && !".".equals(id) && !"..".equals(id)
                && id.indexOf('/') < 0 && id.indexOf('\\') < 0
                && id.chars().noneMatch(character -> Character.isWhitespace(character)
                        || Character.isISOControl(character) || character == ',');
    }

    /** Whether {@code path} is a safe class-relative stylesheet resource path. */
    public static boolean isValidStylesheet(String path) {
        if (path == null || path.isBlank() || !path.equals(path.trim())
                || path.startsWith("/") || path.endsWith("/") || path.indexOf('\\') >= 0
                || path.chars().anyMatch(Character::isISOControl)) {
            return false;
        }
        for (String segment : path.split("/", -1)) {
            if (segment.isBlank() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }
}
