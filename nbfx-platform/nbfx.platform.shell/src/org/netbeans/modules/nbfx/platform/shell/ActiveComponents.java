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

import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.view.ActiveComponent;
import org.netbeans.api.nbfx.view.ActiveComponentContext;
import org.netbeans.api.nbfx.view.ViewProvider;

/** Publishes a tab pane's selected editor/view to the active-component context. */
final class ActiveComponents {

    private ActiveComponents() {
    }

    static void publish(ActiveComponentContext components, TabPane pane) {
        Tab tab = pane == null ? null : pane.getSelectionModel().getSelectedItem();
        EditorDocument document = NbfxTabPane.focusedDocumentOf(tab);
        ViewProvider view = NbfxTabPane.viewOf(tab);
        if (document != null) {
            components.setActiveComponent(new ActiveComponent.EditorComponent(document));
            EditorContexts.setActiveDocument(document);
        } else if (view != null) {
            components.setActiveComponent(new ActiveComponent.ViewComponent(view));
        } else {
            components.setActiveComponent(null);
            EditorContexts.setActiveDocument(null);
        }
    }
}
