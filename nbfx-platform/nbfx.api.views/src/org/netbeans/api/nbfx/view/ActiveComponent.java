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
package org.netbeans.api.nbfx.view;

import org.netbeans.api.nbfx.editor.EditorDocument;
import java.util.Objects;
import org.openide.util.Lookup;

/**
 * The component that is currently the active one in the focused pane or window: a tool view, an
 * editor or arbitrary product content.
 * <p>
 * This is the nbfx replacement for the activated Swing {@code TopComponent}: the global action
 * context follows it. It models the editor as a component too (the earlier view-only signal left the
 * context on the previously active view when an editor was selected), so selecting an editor makes
 * the context carry that editor's document. {@link LookupComponent} covers custom windows whose
 * content is not a view or editor tab.
 *
 * @since 1.0
 */
public sealed interface ActiveComponent extends Lookup.Provider {

    /**
     * A tool view (navigator, properties, ...) is the active component; its lookup is the context.
     *
     * @param view the active view
     */
    record ViewComponent(ViewProvider view) implements ActiveComponent {

        public ViewComponent {
            Objects.requireNonNull(view, "view");
        }

        @Override
        public Lookup getLookup() {
            return view.getLookup();
        }
    }

    /**
     * An editor tab is the active component; the context is the active editor document's lookup.
     *
     * @param document the active editor document (the focused half when the tab is split)
     */
    record EditorComponent(EditorDocument document) implements ActiveComponent {

        public EditorComponent {
            Objects.requireNonNull(document, "document");
        }

        @Override
        public Lookup getLookup() {
            return document.getLookup();
        }
    }

    /**
     * Arbitrary product content is the active component; its lookup is the context. Used for custom
     * windows whose content is not one of the shell's view or editor tabs.
     *
     * @param lookup the active content's lookup
     * @since 1.11
     */
    record LookupComponent(Lookup lookup) implements ActiveComponent {

        public LookupComponent {
            Objects.requireNonNull(lookup, "lookup");
        }

        @Override
        public Lookup getLookup() {
            return lookup;
        }
    }
}
