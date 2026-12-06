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

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.ObservableList;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.input.KeyCombination;
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.actions.Command;
import org.netbeans.api.nbfx.actions.CommandsProvider;
import org.netbeans.api.nbfx.actions.RunnableCommand;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.shell.ActiveWindowContext;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;

/**
 * Generic shell commands for closing editor documents. They live in the platform shell so every
 * product gets them; the workbench keeps only the IDE-specific navigator/editor-selection commands.
 *
 * @since 1.0
 */
@ServiceProvider(service = CommandsProvider.class)
public final class ShellCommandsProvider implements CommandsProvider {

    @Override
    public Collection<Command> createCommands() {
        ObservableList<EditorDocument> documents = EditorContexts.openDocuments();
        ObservableValue<Boolean> empty = Bindings.isEmpty(documents);
        ObservableValue<Boolean> fewerThanTwo = Bindings.size(documents).lessThan(2);
        ObservableValue<TabPane> focused = FocusState.FOCUSED_PANE;
        ObservableValue<Boolean> noMaximizable = Bindings.createBooleanBinding(() -> {
            TabPane pane = focused.getValue();
            return pane == null || !PaneCapabilities.supports(pane,
                    org.netbeans.api.nbfx.layout.ViewAreaCapability.MAXIMIZABLE);
        }, focused);
        ObservableValue<Boolean> noMinimizable = Bindings.createBooleanBinding(() -> {
            TabPane pane = focused.getValue();
            return pane == null || !PaneCapabilities.supports(pane,
                    org.netbeans.api.nbfx.layout.ViewAreaCapability.MINIMIZABLE);
        }, focused);
        ActiveWindowContext windows = Lookup.getDefault().lookup(ActiveWindowContext.class);
        ObservableValue<Boolean> noDetachedWindow = windows == null
                ? new SimpleBooleanProperty(true)
                : Bindings.createBooleanBinding(() -> {
                    WindowId id = windows.activeWindow().getValue();
                    return id == null || SessionWindowState.MAIN_ID.equals(id);
                }, windows.activeWindow());
        ObservableList<WindowId> openWindows = windows == null
                ? javafx.collections.FXCollections.emptyObservableList() : windows.openWindows();
        ObservableValue<Boolean> singleWindow = windows == null
                ? new SimpleBooleanProperty(true) : Bindings.size(openWindows).lessThan(2);
        ObservableValue<Boolean> noOtherWindows = windows == null
                ? new SimpleBooleanProperty(true)
                : Bindings.createBooleanBinding(() -> {
                    WindowId active = windows.activeWindow().getValue();
                    return openWindows.stream().noneMatch(id ->
                            !SessionWindowState.MAIN_ID.equals(id) && !id.equals(active));
                }, windows.activeWindow(), openWindows);
        return List.of(
                new RunnableCommand(ActionIds.SELECT_EDITOR, message("CTL_SelectEditorCommand"),
                        new KeyCodeCombination(KeyCode.DIGIT0, KeyCombination.SHORTCUT_DOWN),
                        ShellCommandsProvider::selectEditor),
                new RunnableCommand(ActionIds.CLOSE_DOCUMENT, message("CTL_CloseDocumentCommand"),
                        new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN),
                        () -> DocumentCloser.closeDocument(activeDocument()), empty),
                new RunnableCommand(ActionIds.CLOSE_ALL_DOCUMENTS, message("CTL_CloseAllDocumentsCommand"),
                        new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN),
                        DocumentCloser::closeAllDocuments, empty),
                new RunnableCommand(ActionIds.CLOSE_OTHER_DOCUMENTS, message("CTL_CloseOtherDocumentsCommand"),
                        null, () -> DocumentCloser.closeOtherDocuments(activeDocument()), fewerThanTwo),
                new RunnableCommand(ActionIds.MAXIMIZE_PANE, message("CTL_MaximizePaneCommand"),
                        new KeyCodeCombination(KeyCode.M, KeyCombination.SHORTCUT_DOWN,
                                KeyCombination.SHIFT_DOWN), ShellCommandsProvider::maximizePane,
                        noMaximizable),
                new RunnableCommand(ActionIds.MINIMIZE_PANE, message("CTL_MinimizePaneCommand"),
                        new KeyCodeCombination(KeyCode.MINUS, KeyCombination.SHORTCUT_DOWN,
                                KeyCombination.SHIFT_DOWN), ShellCommandsProvider::minimizePane,
                        noMinimizable),
                new RunnableCommand(ActionIds.RESTORE_MINIMIZED, message("CTL_RestoreMinimizedCommand"),
                        new KeyCodeCombination(KeyCode.U, KeyCombination.SHORTCUT_DOWN,
                                KeyCombination.SHIFT_DOWN), ShellCommandsProvider::restoreMinimized,
                        Bindings.not(SlidingArea.minimizedAvailable())),
                new RunnableCommand(ActionIds.HIDE_WINDOW, message("CTL_HideWindowCommand"),
                        new KeyCodeCombination(KeyCode.H, KeyCombination.SHORTCUT_DOWN,
                                KeyCombination.SHIFT_DOWN), ShellCommandsProvider::hideActiveWindow,
                        noDetachedWindow),
                new RunnableCommand(ActionIds.CLOSE_WINDOW, message("CTL_CloseWindowCommand"),
                        new KeyCodeCombination(KeyCode.F4, KeyCombination.SHORTCUT_DOWN,
                                KeyCombination.SHIFT_DOWN), ShellCommandsProvider::closeActiveWindow,
                        noDetachedWindow),
                new RunnableCommand(ActionIds.NEXT_WINDOW, message("CTL_NextWindowCommand"),
                        new KeyCodeCombination(KeyCode.PERIOD, KeyCombination.SHORTCUT_DOWN,
                                KeyCombination.ALT_DOWN), () -> cycleWindow(1), singleWindow),
                new RunnableCommand(ActionIds.PREVIOUS_WINDOW, message("CTL_PreviousWindowCommand"),
                        new KeyCodeCombination(KeyCode.COMMA, KeyCombination.SHORTCUT_DOWN,
                                KeyCombination.ALT_DOWN), () -> cycleWindow(-1), singleWindow),
                new RunnableCommand(ActionIds.CLOSE_OTHER_WINDOWS,
                        message("CTL_CloseOtherWindowsCommand"), null,
                        ShellCommandsProvider::closeOtherWindows, noOtherWindows));
    }

    @Override
    public Optional<Command> createScoped(String id, ObservableValue<EditorDocument> activeDocument) {
        if (activeDocument == null) {
            return Optional.empty();
        }
        ObservableList<EditorDocument> documents = EditorContexts.openDocuments();
        ObservableValue<Boolean> noDocument = Bindings.createBooleanBinding(
                () -> activeDocument.getValue() == null, activeDocument);
        ObservableValue<Boolean> noOtherDocument = Bindings.createBooleanBinding(
                () -> activeDocument.getValue() == null || documents.size() < 2,
                activeDocument, documents);
        return switch (id) {
            case ActionIds.CLOSE_DOCUMENT -> Optional.of(new RunnableCommand(
                    ActionIds.CLOSE_DOCUMENT, message("CTL_CloseDocumentCommand"),
                    new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN),
                    () -> DocumentCloser.closeDocument(activeDocument.getValue()), noDocument));
            case ActionIds.CLOSE_OTHER_DOCUMENTS -> Optional.of(new RunnableCommand(
                    ActionIds.CLOSE_OTHER_DOCUMENTS, message("CTL_CloseOtherDocumentsCommand"),
                    null, () -> DocumentCloser.closeOtherDocuments(activeDocument.getValue()),
                    noOtherDocument));
            default -> Optional.empty();
        };
    }

    private static void maximizePane() {
        SlidingArea slides = Docking.slides();
        TabPane pane = NbfxTabPane.focusedPane();
        Tab tab = pane == null ? null : pane.getSelectionModel().getSelectedItem();
        if (slides != null && tab != null) {
            slides.toggleMaximize(tab);
        }
    }

    private static void minimizePane() {
        SlidingArea slides = Docking.slides();
        TabPane pane = NbfxTabPane.focusedPane();
        if (slides != null && pane != null) {
            slides.minimize(pane);
        }
    }

    private static void restoreMinimized() {
        SlidingArea slides = Docking.slides();
        if (slides != null) {
            slides.restoreAllMinimized();
        }
    }

    private static void closeActiveWindow() {
        activeDetachedWindow().ifPresent(DockWindow::close);
    }

    private static void hideActiveWindow() {
        activeDetachedWindow().ifPresent(DockWindow::hide);
    }

    private static void closeOtherWindows() {
        ActiveWindowContext context = Lookup.getDefault().lookup(ActiveWindowContext.class);
        WindowManager manager = Docking.windowManager();
        if (context == null || manager == null) {
            return;
        }
        WindowId active = context.activeWindow().getValue();
        for (DockWindow window : List.copyOf(manager.windows())) {
            if (window.kind() != WindowKind.MAIN && !window.id().equals(active)) {
                window.close();
            }
        }
    }

    private static void cycleWindow(int step) {
        ActiveWindowContext context = Lookup.getDefault().lookup(ActiveWindowContext.class);
        WindowManager manager = Docking.windowManager();
        if (context == null || manager == null) {
            return;
        }
        WindowId next = cycle(List.copyOf(context.openWindows()),
                context.activeWindow().getValue(), step);
        if (next == null) {
            return;
        }
        manager.windows().stream()
                .filter(window -> next.equals(window.id()))
                .findFirst()
                .ifPresent(DockWindow::show);
    }

    static WindowId cycle(List<WindowId> windows, WindowId active, int step) {
        if (windows == null || windows.size() < 2) {
            return null;
        }
        int index = windows.indexOf(active);
        if (index < 0) {
            index = 0;
        }
        return windows.get(Math.floorMod(index + step, windows.size()));
    }

    private static Optional<DockWindow> activeDetachedWindow() {
        ActiveWindowContext context = Lookup.getDefault().lookup(ActiveWindowContext.class);
        WindowId id = context == null ? null : context.activeWindow().getValue();
        WindowManager manager = Docking.windowManager();
        if (id == null || SessionWindowState.MAIN_ID.equals(id) || manager == null) {
            return Optional.empty();
        }
        return manager.windows().stream()
                .filter(window -> id.equals(window.id()) && window.kind() != WindowKind.MAIN)
                .findFirst();
    }

    private static void selectEditor() {
        ContentManager content = Lookup.getDefault().lookup(ContentManager.class);
        if (content != null) {
            content.focusActiveEditor();
        }
    }

    private static EditorDocument activeDocument() {
        ObservableValue<EditorDocument> active = EditorContexts.activeDocument();
        return active == null ? null : active.getValue();
    }

    private static String message(String key) {
        return NbBundle.getMessage(ShellCommandsProvider.class, key);
    }
}
