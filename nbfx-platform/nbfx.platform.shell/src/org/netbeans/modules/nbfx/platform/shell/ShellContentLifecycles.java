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
package org.netbeans.modules.nbfx.platform.shell;

import org.netbeans.api.nbfx.content.Content;
import org.netbeans.api.nbfx.content.ContentManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.api.nbfx.views.ViewContent;

/**
 * Binds view/editor tab lifecycle events to one shell's content manager. Shared by the standalone
 * and embedded shell roots so both keep the same open-content lifecycle without duplicating the
 * listener bridge.
 */
final class ShellContentLifecycles {

    private final ContentManager contentManager;
    private NbfxTabPane.ViewLifecycle viewLifecycle;
    private NbfxTabPane.EditorLifecycle editorLifecycle;

    ShellContentLifecycles(ContentManager contentManager) {
        this.contentManager = contentManager;
    }

    /** Binds view tab open/close to the content manager. Idempotent. */
    void bindView() {
        if (viewLifecycle != null) {
            return;
        }
        viewLifecycle = new NbfxTabPane.ViewLifecycle() {
            @Override
            public void viewOpened(ViewProvider view) {
                contentManager.open(new ViewContent(view));
            }

            @Override
            public void viewClosed(ViewProvider view) {
                closeViewContent(view);
            }

            @Override
            public void viewWindowClosed(ViewProvider view) {
                closeViewContent(view);
            }

            private void closeViewContent(ViewProvider view) {
                Content content = new ViewContent(view);
                Content open = contentManager.find(content.id()).orElse(null);
                if (open != null) {
                    contentManager.close(open);
                } else {
                    view.viewClosed();
                }
            }
        };
        NbfxTabPane.addViewLifecycle(viewLifecycle);
    }

    /** Binds editor tab open/close to the content manager. Idempotent. */
    void bindEditor() {
        if (editorLifecycle != null) {
            return;
        }
        editorLifecycle = new NbfxTabPane.EditorLifecycle() {
            @Override
            public void editorOpened(EditorDocument document) {
                contentManager.open(new EditorContent(document));
            }

            @Override
            public void editorClosed(EditorDocument document) {
                // A tab that was just closed may already be on its way back: the document must
                // keep its content until the new tab is attached.
                if (NbfxTabPane.isShownOrArriving(document)) {
                    return;
                }
                closeEditorContent(document);
            }

            @Override
            public void editorWindowClosed(EditorDocument document) {
                closeEditorContent(document);
            }

            private void closeEditorContent(EditorDocument document) {
                Content content = new EditorContent(document);
                Content open = contentManager.find(content.id()).orElse(null);
                if (open != null) {
                    contentManager.close(open);
                } else {
                    org.netbeans.api.nbfx.editor.EditorContext context =
                            org.openide.util.Lookup.getDefault().lookup(
                                    org.netbeans.api.nbfx.editor.EditorContext.class);
                    if (context != null) {
                        context.unregister(document);
                    }
                }
            }
        };
        NbfxTabPane.addEditorLifecycle(editorLifecycle);
    }

    /** Unbinds both lifecycles. Idempotent. */
    void unbind() {
        if (viewLifecycle != null) {
            NbfxTabPane.removeViewLifecycle(viewLifecycle);
            viewLifecycle = null;
        }
        if (editorLifecycle != null) {
            NbfxTabPane.removeEditorLifecycle(editorLifecycle);
            editorLifecycle = null;
        }
    }
}
