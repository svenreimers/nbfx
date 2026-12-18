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
package org.netbeans.api.nbfx.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javafx.scene.Node;
import org.netbeans.spi.nbfx.shell.ShellEmbeddingProvider;
import org.openide.util.Lookup;

/**
 * The platform shell mounted inside a host-owned JavaFX {@link javafx.scene.Scene scene} instead
 * of an application-owned {@link javafx.stage.Stage stage}. The host mounts {@link #root()} into
 * its scene graph and keeps ownership of the stage, scene and theme.
 * <p>
 * Embedded mode composes the same product, layout, panes, frame, regions, action and content
 * services as the standalone shell through the supplied lookup. It never creates or shows a
 * {@code Stage} or {@code Scene}, never installs or applies the NBFX theme, and never persists or
 * restores window sessions. The shell adds its component stylesheet to the host scene when its
 * panes attach; {@link #stylesheets()} also lists the component and resolved product stylesheets so
 * a host can add or order them explicitly in its own theme. If the supplied lookup publishes a
 * {@link org.netbeans.api.nbfx.theme.HostTheme}, the embedded root applies that theme through a
 * scoped {@code ThemeScope}; the host scene stylesheets and properties stay untouched. Only one
 * active shell runtime (full or embedded) is supported per JVM.
 *
 * @since 1.31
 */
public interface ShellEmbedding extends AutoCloseable {

    /**
     * The unparented root node for the host scene graph. The host owns placement and must not add
     * the same node to more than one parent.
     *
     * @return the embedded shell root
     */
    Node root();

    /**
     * The shell context with the resolved product, profile, region host, toolbars, content and
     * window services. Call it from the JavaFX Application Thread.
     *
     * @return the embedded shell context
     */
    ShellContext context();

    /**
     * The stylesheets owned by the embedded shell: its component stylesheet first, then any
     * resolved product stylesheets. A host may add them to the scene in its own order, or add its
     * own theme after them to override shell defaults. Missing product resources are logged and
     * skipped.
     *
     * @return immutable stylesheet URLs
     */
    List<String> stylesheets();

    /**
     * Releases the embedded shell resources, detaches the root from a {@code Pane} or {@code Group} parent and clears the active runtime. Must run on the JavaFX Application Thread; idempotent.
     */
    @Override
    void close();

    /**
     * Opens an embedded shell over the global lookup. Must run on the JavaFX Application Thread.
     *
     * @return the embedded shell
     */
    static ShellEmbedding open() {
        return open(Lookup.getDefault());
    }

    /**
     * Opens an embedded shell over {@code lookup}. The lookup supplies the product, profile,
     * {@link ShellProvider} frame and other composition services; the platform runtime supplies the
     * per-shell content/window/pane services. Use a
     * {@link org.openide.util.lookup.ProxyLookup} to layer overrides over
     * {@link Lookup#getDefault()}. Must run on the JavaFX Application Thread.
     *
     * @param lookup composition lookup
     * @return the embedded shell
     */
    static ShellEmbedding open(Lookup lookup) {
        Objects.requireNonNull(lookup, "lookup");
        List<ShellEmbeddingProvider> providers = new ArrayList<>(
                Lookup.getDefault().lookupAll(ShellEmbeddingProvider.class));
        if (providers.size() != 1) {
            throw new IllegalStateException("Exactly one ShellEmbeddingProvider is required; found "
                    + providers.size());
        }
        ShellEmbeddingProvider provider = providers.get(0);
        if (provider == null) {
            throw new IllegalStateException("ShellEmbeddingProvider lookup contains null");
        }
        ShellEmbedding embedding = provider.open(lookup);
        if (embedding == null) {
            throw new IllegalStateException("ShellEmbeddingProvider returned null");
        }
        return embedding;
    }
}
