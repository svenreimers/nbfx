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

/**
 * Scoped theming for one subtree. A scope owns only the stylesheets, style classes and token set it
 * adds to its root; disposing it removes those and never changes the host scene. UI-mutating
 * methods must run on the JavaFX Application Thread and reject other threads.
 *
 * @since 1.0
 */
public interface ThemeScope extends AutoCloseable {

    /** The theme currently applied to this scope. */
    Theme theme();

    /** The resolved typed tokens currently applied to this scope. */
    ThemeTokens tokens();

    /**
     * Applies another theme to this scope on the JavaFX Application Thread; {@code null} is
     * rejected.
     */
    void setTheme(Theme theme);

    /**
     * Removes this scope's stylesheets and classes from its root on the JavaFX Application Thread.
     * Idempotent; an already closed scope returns without mutating the UI.
     */
    @Override
    void close();
}
