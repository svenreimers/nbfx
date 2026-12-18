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

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Registers a concrete CSS theme. The annotation processor writes one
 * {@code NbFx/Themes/<id>} layer entry with the declaring class, stylesheet resource, mode and
 * display name; the theme implementation resolves the stylesheet relative to the annotated class
 * and lists the theme alongside bundled themes and user overlays.
 * <p>
 * Theme ids must be unique and file-safe atomic tokens. {@code template} and ids of bundled themes
 * are reserved; a registration using them is ignored with a warning at runtime. An entry in the
 * user's {@code nbfx-themes} folder with the same id overlays the stylesheet while the declared
 * mode and display name stay authoritative. A blank display name is derived from the id.
 *
 * @since 1.1
 */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
@Repeatable(ThemeRegistrations.class)
public @interface ThemeRegistration {

    /** Stable theme id and generated layer file name. */
    String id();

    /**
     * Literal user-visible name (no bundle-key lookup); blank derives a readable name from
     * {@link #id()}.
     */
    String displayName() default "";

    /**
     * Concrete color mode of the theme. {@link ThemeMode#SYSTEM} is rejected because a registered
     * theme is a single concrete stylesheet.
     */
    ThemeMode mode() default ThemeMode.LIGHT;

    /** CSS resource relative to the annotated class, for example {@code editor-dark.css}. */
    String stylesheet();
}
