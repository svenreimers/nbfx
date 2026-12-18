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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.netbeans.modules.nbfx.platform.theme.NbfxTheme;
import org.netbeans.modules.nbfx.platform.theme.ThemeRegistry;
import org.openide.util.Lookup;

/** Resolves theme resource references and keeps the module-resource convention in one place. */
public final class ThemeResources {

    /** Module code name that owns bundled theme and accent resources. */
    public static final String MODULE = "org.netbeans.modules.nbfx.platform.theme";
    /** Pseudo-module id for user theme overlays in the nbfx-themes folder. */
    public static final String USER_THEMES = "nbfx.themes";
    /** Pseudo-module id for themes registered with {@code @ThemeRegistration}. */
    public static final String REGISTERED_THEMES = "nbfx.registered-themes";

    private static final Logger LOG = Logger.getLogger(ThemeResources.class.getName());
    private static final String PACKAGE = "org/netbeans/modules/nbfx/platform/theme/";

    private ThemeResources() {
    }

    /**
     * The stylesheet reference for a theme id, preferring a user overlay over the bundled file,
     * then a stylesheet registered with {@code @ThemeRegistration}.
     */
    public static ResourceRef themeRef(String id) {
        Objects.requireNonNull(id, "id");
        Path folder = NbfxTheme.folder();
        if (folder != null && Files.isRegularFile(folder.resolve(id + ".css"))) {
            return ResourceRef.of(USER_THEMES, id + ".css");
        }
        if (NbfxTheme.class.getResource("themes/" + id + ".css") != null) {
            return ResourceRef.of(MODULE, PACKAGE + "themes/" + id + ".css");
        }
        return ResourceRef.of(REGISTERED_THEMES, id);
    }

    /** Resolves a theme resource reference to a URL, or {@code null} when it is missing. */
    public static URL resolve(ResourceRef ref) {
        Objects.requireNonNull(ref, "ref");
        if (USER_THEMES.equals(ref.module())) {
            Path folder = NbfxTheme.folder();
            Path file = folder == null ? null : folder.resolve(ref.path());
            if (file != null && Files.isRegularFile(file)) {
                try {
                    return file.toUri().toURL();
                } catch (java.net.MalformedURLException ex) {
                    LOG.log(Level.WARNING, "Cannot resolve theme resource " + ref, ex);
                    return null;
                }
            }
            return null;
        }
        if (REGISTERED_THEMES.equals(ref.module())) {
            return ThemeRegistry.stylesheetUrl(ref.path());
        }
        ClassLoader loader = Lookup.getDefault().lookup(ClassLoader.class);
        if (loader != null) {
            URL url = loader.getResource(ref.path());
            if (url != null) {
                return url;
            }
        }
        URL url = NbfxTheme.class.getResource("/" + ref.path());
        if (url == null) {
            ClassLoader context = Thread.currentThread().getContextClassLoader();
            if (context != null) {
                url = context.getResource(ref.path());
            }
        }
        return url;
    }

    /**
     * The common control stylesheet URLs, which must precede component and theme sheets.
     *
     * @return the control stylesheet URLs, or an empty list when the resource is missing
     */
    public static List<String> commonStylesheets() {
        URL controls = NbfxTheme.class.getResource("impl/controls.css");
        return controls == null ? List.of() : List.of(controls.toExternalForm());
    }

    /**
     * Resolves the URL of a theme's base stylesheet: a user overlay first, then the bundled
     * resource, then the stylesheet of a registered theme.
     */
    public static URL themeUrl(String id) {
        Path folder = NbfxTheme.folder();
        if (folder != null) {
            Path file = folder.resolve(id + ".css");
            if (Files.isRegularFile(file)) {
                try {
                    return file.toUri().toURL();
                } catch (java.net.MalformedURLException ex) {
                    LOG.log(Level.WARNING, "Cannot resolve user theme " + id, ex);
                }
            }
        }
        URL bundled = NbfxTheme.class.getResource("themes/" + id + ".css");
        return bundled != null ? bundled : ThemeRegistry.stylesheetUrl(id);
    }
}
