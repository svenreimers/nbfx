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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.beans.value.ObservableValue;
import javafx.scene.Parent;
import javafx.util.Subscription;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.api.nbfx.theme.Theme;
import org.netbeans.api.nbfx.theme.ThemeScope;
import org.netbeans.api.nbfx.theme.ThemeTokens;
import org.netbeans.modules.nbfx.platform.theme.ThemeTokenRegistry;

/**
 * Applies a theme only to its root Parent and removes exactly what it added: common control
 * styles, component token defaults, the theme and its accent overlay, plus the temporary scope
 * style class.
 */
final class ThemeScopeImpl implements ThemeScope {

    private static final Logger LOG = Logger.getLogger(ThemeScopeImpl.class.getName());
    private static final String SCOPE_CLASS = "nbfx-theme-scope";

    private final Parent root;
    private final Set<String> ownedSheets = new LinkedHashSet<>();
    private final boolean addedScopeClass;
    private Subscription subscription = Subscription.EMPTY;
    private Theme theme;
    private ThemeTokens tokens;
    private boolean closed;

    ThemeScopeImpl(Parent root, Theme initial, ObservableValue<Theme> following) {
        this.root = Objects.requireNonNull(root, "root");
        this.theme = Objects.requireNonNull(initial, "initial");
        this.addedScopeClass = !root.getStyleClass().contains(SCOPE_CLASS);
        if (addedScopeClass) {
            root.getStyleClass().add(SCOPE_CLASS);
        }
        try {
            apply(initial);
            if (following != null) {
                this.subscription = following.subscribe(active -> {
                    if (!closed && active != null) {
                        apply(active);
                    }
                });
            }
        } catch (RuntimeException | Error ex) {
            try {
                removeOwned();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != ex) {
                    ex.addSuppressed(cleanup);
                }
            }
            throw ex;
        }
    }

    private void apply(Theme next) {
        List<String> common = ThemeResources.commonStylesheets();
        List<String> desired = new ArrayList<>(common);
        desired.addAll(ThemeTokenRegistry.stylesheets());
        for (ResourceRef ref : next.stylesheets()) {
            URL url = ThemeResources.resolve(ref);
            if (url == null) {
                LOG.warning("Theme resource not found: " + ref);
                continue;
            }
            desired.add(url.toExternalForm());
        }
        List<String> current = new ArrayList<>(root.getStylesheets());
        for (String owned : List.copyOf(ownedSheets)) {
            if (!desired.contains(owned)) {
                current.remove(owned);
                ownedSheets.remove(owned);
            }
        }
        for (String sheet : desired) {
            if (!current.contains(sheet)) {
                if (common.contains(sheet)) {
                    int at = 0;
                    for (String commonSheet : common) {
                        int existing = current.indexOf(commonSheet);
                        if (existing >= 0) {
                            at = Math.max(at, existing + 1);
                        }
                    }
                    current.add(Math.min(at, current.size()), sheet);
                } else {
                    current.add(sheet);
                }
                ownedSheets.add(sheet);
            }
        }
        root.getStylesheets().setAll(current);
        theme = next;
        tokens = next.tokens();
    }

    @Override
    public Theme theme() {
        return theme;
    }

    @Override
    public ThemeTokens tokens() {
        return tokens;
    }

    @Override
    public void setTheme(Theme theme) {
        requireFxThread();
        if (closed) {
            throw new IllegalStateException("Theme scope is closed");
        }
        apply(Objects.requireNonNull(theme, "theme"));
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        requireFxThread();
        closed = true;
        subscription.unsubscribe();
        removeOwned();
    }

    private void removeOwned() {
        List<String> current = new ArrayList<>(root.getStylesheets());
        current.removeAll(ownedSheets);
        root.getStylesheets().setAll(current);
        ownedSheets.clear();
        if (addedScopeClass) {
            root.getStyleClass().remove(SCOPE_CLASS);
        }
    }

    private static void requireFxThread() {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException(
                    "ThemeScope UI mutation requires the JavaFX Application Thread");
        }
    }
}
