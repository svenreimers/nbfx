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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ObservableValue;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.api.nbfx.theme.ThemeScope;
import org.netbeans.modules.nbfx.platform.theme.NbfxTheme;
import org.openide.util.lookup.ServiceProvider;

/**
 * Default {@link ThemeManager} backed by the existing theme engine and bundled/overlay themes. It
 * keeps the observable active theme in sync with legacy {@code NbfxTheme} changes and applies the
 * selected accent scheme through the engine.
 */
@ServiceProvider(service = ThemeManager.class)
public final class DefaultThemeManager implements ThemeManager {

    private final ReadOnlyObjectWrapper<Theme> active = new ReadOnlyObjectWrapper<>(this, "theme");
    private final ReadOnlyObjectProperty<Theme> activeView = active.getReadOnlyProperty();
    private final Set<Window> attachedWindows =
            Collections.newSetFromMap(new WeakHashMap<>());
    private String lastKey;
    private volatile ThemePolicy policy;

    public DefaultThemeManager() {
        ThemeEvents.addListener(this::refreshFromEvent);
        refresh();
    }

    private void refreshFromEvent() {
        if (Platform.isFxApplicationThread()) {
            refresh();
        } else {
            try {
                Platform.runLater(this::refresh);
            } catch (IllegalStateException ex) {
                refresh();
            }
        }
    }

    private synchronized void refresh() {
        String id = currentThemeId();
        String accent = AccentSchemes.id();
        ThemeMode mode = NbfxTheme.colorScheme(id) == ColorScheme.DARK
                ? ThemeMode.DARK : ThemeMode.LIGHT;
        String key = id + "|" + mode + "|" + accent;
        if (key.equals(lastKey) && active.get() != null) {
            return;
        }
        lastKey = key;
        active.set(new DefaultTheme(id, NbfxTheme.displayName(id), mode, accent));
    }

    private static String currentThemeId() {
        try {
            return NbfxTheme.current();
        } catch (RuntimeException ex) {
            // JavaFX preferences may not be readable before the toolkit starts; fall back to
            // the selected/default files so lookup construction remains harmless.
            String selected = NbfxTheme.selectedTheme();
            return ThemeResources.themeUrl(selected) != null ? selected : NbfxTheme.defaultTheme();
        }
    }

    @Override
    public ObservableValue<Theme> theme() {
        return activeView;
    }

    @Override
    public void install() {
        requireFxThread();
        NbfxTheme.install();
    }

    @Override
    public void dispose() {
        requireFxThread();
        NbfxTheme.dispose();
    }

    @Override
    public boolean isInstalled() {
        return NbfxTheme.isInstalled();
    }

    @Override
    public List<Theme> themes() {
        List<Theme> result = new ArrayList<>();
        for (String id : NbfxTheme.themes()) {
            ThemeMode mode = NbfxTheme.colorScheme(id) == ColorScheme.DARK
                    ? ThemeMode.DARK : ThemeMode.LIGHT;
            result.add(new DefaultTheme(id, NbfxTheme.displayName(id), mode, AccentSchemes.id()));
        }
        return List.copyOf(result);
    }

    @Override
    public List<String> accentSchemes() {
        ThemePolicy current = policy;
        if (current == null) {
            return AccentSchemes.schemes();
        }
        return current.shippedAccents().isEmpty()
                ? List.of(AccentSchemes.DEFAULT) : current.shippedAccents();
    }

    @Override
    public synchronized void configure(ThemePolicy policy) {
        requireFxThread();
        Objects.requireNonNull(policy, "policy");
        List<String> themes = NbfxTheme.themes();
        if (!themes.contains(policy.defaultTheme())) {
            throw new IllegalArgumentException("Unknown default theme '" + policy.defaultTheme()
                    + "' in theme policy '" + policy.id() + "' (available: "
                    + String.join(", ", themes) + ")");
        }
        List<String> allowedAccents = policy.shippedAccents().isEmpty()
                ? List.of(AccentSchemes.DEFAULT) : policy.shippedAccents();
        for (String accent : allowedAccents) {
            if (!AccentSchemes.schemes().contains(accent)) {
                throw new IllegalArgumentException("Unknown accent scheme '" + accent
                        + "' in theme policy '" + policy.id() + "' (available: "
                        + String.join(", ", AccentSchemes.schemes()) + ")");
            }
        }
        String theme = !policy.userSelectable() || !NbfxTheme.hasSelectedTheme()
                ? policy.defaultTheme()
                : NbfxTheme.selectedTheme();
        if (!themes.contains(theme)) {
            theme = policy.defaultTheme();
        }
        ThemeMode mode = !policy.userSelectable() || !NbfxTheme.hasSelectedMode()
                ? policy.mode()
                : NbfxTheme.mode();
        String accent = !policy.userSelectable() || !AccentSchemes.hasSelection()
                ? allowedAccents.getFirst()
                : AccentSchemes.id();
        if (!allowedAccents.contains(accent)) {
            accent = allowedAccents.getFirst();
        }
        this.policy = policy;
        AccentSchemes.setId(accent);
        NbfxTheme.selectTheme(theme, mode);
        refresh();
    }

    @Override
    public Optional<ThemePolicy> policy() {
        return Optional.ofNullable(policy);
    }

    @Override
    public ThemeMode mode() {
        return NbfxTheme.mode();
    }

    @Override
    public void setTheme(String id) {
        requireFxThread();
        Objects.requireNonNull(id, "id");
        requireUserSelectable("theme");
        if (!NbfxTheme.themes().contains(id)) {
            throw new IllegalArgumentException("Unknown theme '" + id + "' (available: "
                    + String.join(", ", NbfxTheme.themes()) + ")");
        }
        NbfxTheme.setTheme(id);
        refresh();
    }

    @Override
    public void setMode(ThemeMode mode) {
        requireFxThread();
        Objects.requireNonNull(mode, "mode");
        requireUserSelectable("mode");
        NbfxTheme.setMode(mode);
        refresh();
    }

    @Override
    public void setAccentScheme(String id) {
        requireFxThread();
        Objects.requireNonNull(id, "accentScheme");
        List<String> allowed = accentSchemes();
        if (!allowed.contains(id)) {
            ThemePolicy current = policy;
            throw new IllegalArgumentException("Accent scheme '" + id + "' is not available"
                    + (current == null ? "" : " for product policy '" + current.id() + "'")
                    + " (available: " + String.join(", ", allowed) + ")");
        }
        requireUserSelectable("accent scheme");
        String scheme = AccentSchemes.require(id);
        if (scheme.equals(AccentSchemes.id())) {
            return;
        }
        AccentSchemes.setId(scheme);
        // Reapplies the engine to every known scene and fires the theme change event.
        NbfxTheme.setMode(NbfxTheme.mode());
        refresh();
    }

    @Override
    public void attach(Window window) {
        requireFxThread();
        Objects.requireNonNull(window, "window");
        if (attachedWindows.add(window)) {
            window.sceneProperty().addListener((observable, oldScene, scene) -> {
                if (scene != null) {
                    NbfxTheme.apply(scene);
                }
            });
        }
        if (window.getScene() != null) {
            NbfxTheme.apply(window.getScene());
        }
    }

    @Override
    public void attach(Scene scene) {
        requireFxThread();
        Objects.requireNonNull(scene, "scene");
        NbfxTheme.apply(scene);
    }

    @Override
    public void attach(DialogPane dialogPane) {
        requireFxThread();
        Objects.requireNonNull(dialogPane, "dialogPane");
        NbfxTheme.apply(dialogPane);
    }

    @Override
    public ThemeScope createScope(Parent root) {
        Objects.requireNonNull(root, "root");
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("ThemeScope requires the JavaFX Application Thread");
        }
        Theme current = active.get();
        if (current == null) {
            refresh();
            current = active.get();
        }
        return new ThemeScopeImpl(root, current, theme());
    }

    @Override
    public ThemeScope createScope(Parent root, Theme theme) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(theme, "theme");
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("ThemeScope requires the JavaFX Application Thread");
        }
        return new ThemeScopeImpl(root, theme, null);
    }

    private void requireUserSelectable(String what) {
        ThemePolicy current = policy;
        if (current != null && !current.userSelectable()) {
            throw new IllegalStateException("The product theme policy '" + current.id()
                    + "' does not allow changing the " + what);
        }
    }

    private static void requireFxThread() {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("ThemeManager UI mutation requires the JavaFX Application Thread");
        }
    }
}
