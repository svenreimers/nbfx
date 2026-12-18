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
import java.util.Optional;
import javafx.beans.value.ObservableValue;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

/**
 * Application theme manager: the available themes, the live active theme, mode/accent selection,
 * application installation, scene/window/dialog attachment and scoped subtree themes. The manager
 * is published as a service; all UI-mutating methods must run on the JavaFX Application Thread and
 * reject other threads.
 *
 * @since 1.0
 */
public interface ThemeManager {

    /**
     * Scene property holding the active theme stylesheet URL when a theme is applied to the scene.
     * Components that cache CSS colors listen for changes of this property. The value is removed
     * when no theme stylesheet is available.
     */
    String SCENE_THEME_PROPERTY = "nbfx.theme.url";

    /** The live active theme, including the effective mode and accent scheme. */
    ObservableValue<Theme> theme();

    /** The available themes in stable display order (default first). */
    List<Theme> themes();

    /** The available accent scheme ids in stable order, with {@code default} first. */
    List<String> accentSchemes();

    /** The configured color-mode selection ({@code SYSTEM}, {@code LIGHT} or {@code DARK}). */
    ThemeMode mode();

    /**
     * Applies a product theme policy. Its default theme, mode and first shipped accent seed a
     * fresh profile; existing user selections are preserved when {@link ThemePolicy#userSelectable()}
     * is {@code true}. When selection is not user-selectable, the policy defaults are enforced and
     * theme/mode/accent mutations are rejected. Accent selection is limited to the policy's
     * shipped accents (an empty list exposes only {@code default}); theme selection exposes all
     * available themes unless fixed. Must run on the JavaFX Application Thread. Standalone
     * application roots call this; embedded shells let the host own the theme.
     *
     * @param policy the product theme policy; never {@code null}
     * @throws IllegalArgumentException when the default theme or a shipped accent is unknown
     */
    void configure(ThemePolicy policy);

    /**
     * The active product theme policy, or empty when none has been configured.
     *
     * @return the active policy, if any
     */
    Optional<ThemePolicy> policy();

    /** Selects a theme by id; an unknown id or a fixed product policy is an error. */
    void setTheme(String id);

    /** Selects the color mode ({@code SYSTEM}, {@code LIGHT} or {@code DARK}). */
    void setMode(ThemeMode mode);

    /**
     * Selects a shipped accent scheme; the default scheme id is {@code default}. An accent not
     * shipped by the active product policy or a fixed product policy is an error.
     */
    void setAccentScheme(String id);

    /**
     * Installs application-wide theme application: follows the OS color scheme and applies the
     * active theme to windows shown later. Idempotent; must run on the JavaFX Application Thread.
     * Embedded hosts do not call this method.
     */
    void install();

    /**
     * Releases application-wide theme listeners and tracked scenes. Idempotent; must run on the
     * JavaFX Application Thread.
     */
    void dispose();

    /**
     * Whether application-wide theme application is installed by {@link #install()}.
     *
     * @return {@code true} while installed
     */
    boolean isInstalled();

    /**
     * Applies the active theme to a window and keeps it following live changes. Must run on the
     * JavaFX Application Thread.
     */
    void attach(Window window);

    /**
     * Applies the active theme to a scene and keeps it following live changes. This does not
     * install application-wide window following; call {@link #install()} for that. Must run on the
     * JavaFX Application Thread.
     */
    void attach(Scene scene);

    /**
     * Applies the active theme to a dialog pane and its future scene. Must run on the JavaFX
     * Application Thread.
     */
    void attach(DialogPane dialogPane);

    /**
     * Attaches {@code scene} only when application-wide theme application is installed; otherwise
     * leaves it untouched. Used by optional popups and dialogs that must stay theme-neutral in
     * embedded hosts. Must run on the JavaFX Application Thread when installed.
     */
    default void attachIfInstalled(Scene scene) {
        if (isInstalled()) {
            attach(scene);
        }
    }

    /**
     * Attaches {@code dialogPane} only when application-wide theme application is installed;
     * otherwise leaves it untouched. Used by optional dialogs that must stay theme-neutral in
     * embedded hosts. Must run on the JavaFX Application Thread when installed.
     */
    default void attachIfInstalled(DialogPane dialogPane) {
        if (isInstalled()) {
            attach(dialogPane);
        }
    }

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
