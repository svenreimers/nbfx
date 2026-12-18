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

import java.util.List;
import javafx.beans.value.ObservableValue;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Window;

/**
 * Application theme manager: the available themes, the live active theme, mode/accent selection,
 * scene/window attachment and scoped subtree themes. The manager is published as a service; all
 * UI-mutating methods must run on the JavaFX Application Thread and reject other threads.
 *
 * @since 1.0
 */
public interface ThemeManager {

    /** The live active theme, including the effective mode and accent scheme. */
    ObservableValue<Theme> theme();

    /** The available themes in stable display order (default first). */
    List<Theme> themes();

    /** The available accent scheme ids in stable order, with {@code default} first. */
    List<String> accentSchemes();

    /** Selects a theme by id; an unknown id is an error. */
    void setTheme(String id);

    /** Selects the color mode ({@code SYSTEM}, {@code LIGHT} or {@code DARK}). */
    void setMode(ThemeMode mode);

    /** Selects a shipped accent scheme; the default scheme id is {@code default}. */
    void setAccentScheme(String id);

    /** Applies the active theme to a window and keeps it following live changes. */
    void attach(Window window);

    /** Applies the active theme to a scene and keeps it following live changes. */
    void attach(Scene scene);

    /**
     * Creates a theme scope on {@code root} using the manager's active theme; the scope follows
     * later manager theme/accent changes and never changes the host scene.
     */
    ThemeScope createScope(Parent root);

    /**
     * Creates a theme scope on {@code root} using the explicit {@code theme} instead of the
     * manager's active theme. The scope does not follow later manager changes; it changes only via
     * {@link ThemeScope#setTheme(Theme)} and never changes the host scene. This is the host-owned
     * theming hook used by embedded content.
     */
    ThemeScope createScope(Parent root, Theme theme);
}
