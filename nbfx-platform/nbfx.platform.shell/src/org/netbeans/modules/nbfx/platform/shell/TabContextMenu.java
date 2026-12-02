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

import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.modules.nbfx.platform.shell.NbfxTabPane;

import org.netbeans.api.nbfx.content.ContentId;
import org.netbeans.api.nbfx.content.DockPlacement;
import org.netbeans.api.nbfx.content.TransferMode;
import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.shell.DockDecision;
import org.netbeans.api.nbfx.shell.DockRequest;
import org.netbeans.api.nbfx.shell.DockResult;
import org.netbeans.api.nbfx.shell.WindowManager;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.modules.nbfx.platform.workspace.DockArea;
import org.netbeans.modules.nbfx.platform.workspace.DropTarget;
import org.netbeans.api.nbfx.views.ViewRegistry;
import org.netbeans.modules.nbfx.platform.shell.DocumentCloser;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.geometry.Orientation;
import javafx.geometry.Point2D;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.NbBundle;

/**
 * The context menu of a tab header, as in NetBeans, in two flavours.
 * <p>
 * <b>View tabs</b> (Projects, Files): closing the tab or its whole pane (the <em>group</em>);
 * floating them into a new window and docking them back home; moving them by keyboard (see
 * {@link TabMover}); shifting the tab among its neighbours.
 * <p>
 * <b>Editor tabs</b> add closing all / the other tabs of the pane, moving the tab into a new
 * <em>document tab group</em> (pane) or collapsing the pane into another, and file actions:
 * revealing the file in the Projects view, copying its path, opening it with the system application;
 * and splitting the tab in two editors of the same file (see {@link EditorSplit}).
 * <p>
 * The items that only make sense in the main window (Float) or in a detached one (Dock) are disabled
 * elsewhere, and Minimize / Minimize Group only apply to a pane docked next to the editor pane (see
 * {@link SlidingArea}); the state of every item is refreshed each time the menu opens, as the tab may
 * have been dragged anywhere in between. Maximize and Size Group are placeholders for now.
 * <p>
 * The same actions are offered from the Window menu's <em>Configure Window</em> submenu (see
 * {@link #createConfigureWindowMenu()}), applied to the tab that holds the focus - the editor-only
 * items (Clone, Split, tab groups) are disabled while a view tab is the active one.
 */
public final class TabContextMenu {

    private TabContextMenu() {}

    /** Gives the view {@code tab} (Projects, Files, ...) its context menu. */
    public static void installForView(Tab tab) {
        ContextMenu menu = new ContextMenu();

        MenuItem close = item("close", e -> close(tab));
        close.setAccelerator(new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN));
        MenuItem closeGroup = item("closeGroup", e -> closeGroupIfAllowed(tab.getTabPane()));

        MenuItem maximize = item("maximize", e -> maximize(tab));
        MenuItem minimize = item("minimize", e -> minimize(tab));
        MenuItem minimizeGroup = item("minimizeGroup", e -> minimizeGroup(tab.getTabPane()));
        MenuItem floatTab = item("float", e -> floatTab(tab));
        MenuItem floatGroup = item("floatGroup", e -> floatGroup(tab.getTabPane()));
        MenuItem dock = item("dock", e -> dock(tab));
        MenuItem dockGroup = item("dockGroup", e -> dockGroup(tab.getTabPane()));

        MenuItem move = item("move", e -> TabMover.moveTab(tab));
        MenuItem moveGroup = item("moveGroup", e -> TabMover.movePane(tab.getTabPane()));
        MenuItem shiftLeft = item("shiftLeft", e -> shift(tab, -1));
        MenuItem shiftRight = item("shiftRight", e -> shift(tab, 1));
        MenuItem sizeGroup = todo("sizeGroup");

        menu.getItems().addAll(close, closeGroup, new SeparatorMenuItem(),
                maximize, minimize, minimizeGroup, floatTab, floatGroup, dock, dockGroup, new SeparatorMenuItem(),
                move, moveGroup, shiftLeft, shiftRight, sizeGroup);

        menu.setOnShowing(e -> {
            refreshCommon(tab, floatTab, floatGroup, dock, dockGroup, move, moveGroup, shiftLeft, shiftRight);
            refreshMinimize(tab.getTabPane(), minimize, minimizeGroup);
            refreshMaximize(tab, maximize);
            closeGroup.setDisable(!canClose(tab.getTabPane()));
        });
        tab.setContextMenu(menu);
    }

    /** Gives the editor {@code tab} its context menu. */
    public static void installForEditor(Tab tab) {
        ContextMenu menu = new ContextMenu();

        MenuItem close = item("close", e -> close(tab));
        close.setAccelerator(new KeyCodeCombination(KeyCode.W, KeyCombination.SHORTCUT_DOWN));
        MenuItem closeAll = item("closeAll", e -> closeGroupIfAllowed(tab.getTabPane()));
        closeAll.setAccelerator(new KeyCodeCombination(KeyCode.W,
                KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_DOWN));
        MenuItem closeOther = item("closeOther", e -> closeOthers(tab));

        MenuItem maximize = item("maximize", e -> maximize(tab));
        // An editor dragged into a pane next to the editor pane minimizes with that pane, as in NetBeans.
        MenuItem minimize = item("minimize", e -> minimize(tab));
        MenuItem minimizeGroup = item("minimizeGroup", e -> minimizeGroup(tab.getTabPane()));
        MenuItem floatTab = item("float", e -> floatTab(tab));
        MenuItem floatAll = item("floatAll", e -> floatGroup(tab.getTabPane()));
        MenuItem dock = item("dock", e -> dock(tab));
        MenuItem dockAll = item("dockAll", e -> dockGroup(tab.getTabPane()));

        MenuItem move = item("move", e -> TabMover.moveTab(tab));
        MenuItem moveAll = item("moveAll", e -> TabMover.movePane(tab.getTabPane()));
        MenuItem shiftLeft = item("shiftLeft", e -> shift(tab, -1));
        MenuItem shiftRight = item("shiftRight", e -> shift(tab, 1));

        MenuItem clone = item("clone", e -> cloneDocument(tab));
        MenuItem newGroup = item("newGroup", e -> newGroup(tab));
        MenuItem collapseGroup = item("collapseGroup", e -> collapseGroup(tab.getTabPane()));

        MenuItem selectInProjects = item("selectInProjects", e -> NbfxTabPane.revealInNavigator(fileOf(tab), 0));
        MenuItem copyPath = item("copyPath", e -> copyPath(fileOf(tab)));
        MenuItem openInSystem = item("openInSystem", e -> DesktopActions.openInSystem(toFile(fileOf(tab))));

        Menu split = new Menu(message("split"));
        MenuItem splitVertically = item("splitVertically", e -> EditorSplit.split(tab, Orientation.VERTICAL));
        MenuItem splitHorizontally = item("splitHorizontally", e -> EditorSplit.split(tab, Orientation.HORIZONTAL));
        MenuItem splitClear = item("splitClear", e -> EditorSplit.clear(tab));
        split.getItems().addAll(splitVertically, splitHorizontally, splitClear);

        menu.getItems().addAll(close, closeAll, closeOther, new SeparatorMenuItem(),
                maximize, minimize, minimizeGroup, floatTab, floatAll, dock, dockAll, new SeparatorMenuItem(),
                move, moveAll, shiftLeft, shiftRight, new SeparatorMenuItem(),
                clone, newGroup, collapseGroup, new SeparatorMenuItem(),
                selectInProjects, copyPath, openInSystem, new SeparatorMenuItem(),
                split);

        menu.setOnShowing(e -> {
            refreshCommon(tab, floatTab, floatAll, dock, dockAll, move, moveAll, shiftLeft, shiftRight);
            TabPane pane = tab.getTabPane();
            refreshMinimize(pane, minimize, minimizeGroup);
            refreshMaximize(tab, maximize);
            closeAll.setDisable(!canClose(pane));
            int count = pane == null ? 0 : pane.getTabs().size();
            boolean inArea = inArea(pane);
            closeOther.setDisable(count <= 1);
            newGroup.setDisable(!inArea || count <= 1);
            collapseGroup.setDisable(!inArea || collapseTargetOf(pane) == null);
            File file = toFile(fileOf(tab));
            clone.setDisable(!EditorSplit.canClone(NbfxTabPane.documentOf(tab)));
            selectInProjects.setDisable(file == null);
            copyPath.setDisable(file == null);
            openInSystem.setDisable(file == null);
            Orientation current = EditorSplit.orientationOf(tab);
            splitVertically.setDisable(!EditorSplit.canSplit(tab) || current == Orientation.VERTICAL);
            splitHorizontally.setDisable(!EditorSplit.canSplit(tab) || current == Orientation.HORIZONTAL);
            splitClear.setDisable(current == null);
        });
        tab.setContextMenu(menu);
    }

    /**
     * Builds the Window ▸ Configure Window submenu: the layout actions of the tab context menus, applied
     * to the tab that holds the keyboard focus ({@link NbfxTabPane#focusedPane()}'s selected tab) when
     * the menu opens. The enablement is refreshed each time, and every item is disabled when no tab
     * has the focus.
     */
    public static Menu createConfigureWindowMenu() {
        Menu menu = new Menu(message("configureWindow"));

        MenuItem maximize = item("maximize", e -> withFocusedTab(TabContextMenu::maximize));
        MenuItem floatTab = item("float", e -> withFocusedTab(TabContextMenu::floatTab));
        MenuItem floatGroup = item("floatGroup", e -> withFocusedTab(tab -> floatGroup(tab.getTabPane())));
        MenuItem minimize = item("minimize", e -> withFocusedTab(TabContextMenu::minimize));
        MenuItem minimizeGroup = item("minimizeGroup", e -> withFocusedTab(tab -> minimizeGroup(tab.getTabPane())));
        MenuItem dock = item("dock", e -> withFocusedTab(TabContextMenu::dock));
        MenuItem dockGroup = item("dockGroup", e -> withFocusedTab(tab -> dockGroup(tab.getTabPane())));

        MenuItem clone = item("cloneDocument", e -> withFocusedTab(TabContextMenu::cloneDocument));
        Menu split = new Menu(message("splitDocument"));
        MenuItem splitVertically = item("splitVertically",
                e -> withFocusedTab(tab -> EditorSplit.split(tab, Orientation.VERTICAL)));
        MenuItem splitHorizontally = item("splitHorizontally",
                e -> withFocusedTab(tab -> EditorSplit.split(tab, Orientation.HORIZONTAL)));
        MenuItem splitClear = item("splitClear", e -> withFocusedTab(EditorSplit::clear));
        split.getItems().addAll(splitVertically, splitHorizontally, splitClear);
        MenuItem newGroup = item("newGroup", e -> withFocusedTab(TabContextMenu::newGroup));
        MenuItem collapseGroup = item("collapseGroup", e -> withFocusedTab(tab -> collapseGroup(tab.getTabPane())));

        menu.getItems().addAll(maximize, floatTab, floatGroup, minimize, minimizeGroup, dock, dockGroup,
                new SeparatorMenuItem(), clone, split, newGroup, collapseGroup);

        menu.setOnShowing(e -> {
            Tab tab = focusedTab();
            TabPane pane = tab == null ? null : tab.getTabPane();
            boolean detached = pane != null && NbfxTabPane.roleOf(pane) == PaneRole.DETACHED;
            boolean inArea = inArea(pane);
            boolean editor = tab != null && NbfxTabPane.documentOf(tab) != null;
            int count = pane == null ? 0 : pane.getTabs().size();
            boolean grouped = isGrouped(tab);
            refreshMaximize(tab, maximize);
            floatTab.setDisable(tab == null || detached || grouped || !canDetach(pane));
            floatGroup.setDisable(tab == null || detached || grouped || !canDetachGroup(pane));
            refreshMinimize(pane, minimize, minimizeGroup);
            dock.setDisable(!(detached || grouped) || homeOf(tab) == null);
            dockGroup.setDisable(!(detached || grouped));
            clone.setDisable(!editor);
            Orientation current = tab == null ? null : EditorSplit.orientationOf(tab);
            boolean canSplit = editor && EditorSplit.canSplit(tab);
            splitVertically.setDisable(!canSplit || current == Orientation.VERTICAL);
            splitHorizontally.setDisable(!canSplit || current == Orientation.HORIZONTAL);
            splitClear.setDisable(current == null);
            split.setDisable(!editor);
            newGroup.setDisable(!editor || !inArea || count <= 1);
            collapseGroup.setDisable(!editor || !inArea || collapseTargetOf(pane) == null);
        });
        return menu;
    }

    /**
     * The selected tab of the pane that holds the focus - the sliding panel's pane when a slid-in
     * tab has it - or {@code null} when there is none.
     */
    private static Tab focusedTab() {
        TabPane pane = NbfxTabPane.focusedPane();
        return pane == null ? null : pane.getSelectionModel().getSelectedItem();
    }

    private static void withFocusedTab(Consumer<Tab> action) {
        Tab tab = focusedTab();
        if (tab != null) {
            action.accept(tab);
        }
    }

    /** Refreshes the enabled state of the items shared by both menus. */
    private static void refreshCommon(Tab tab, MenuItem floatTab, MenuItem floatGroup, MenuItem dock,
            MenuItem dockGroup, MenuItem move, MenuItem moveGroup, MenuItem shiftLeft, MenuItem shiftRight) {
        TabPane pane = tab.getTabPane();
        boolean detached = pane != null && NbfxTabPane.roleOf(pane) == PaneRole.DETACHED;
        boolean grouped = isGrouped(tab);
        boolean inArea = inArea(pane);
        int index = pane == null ? -1 : pane.getTabs().indexOf(tab);
        floatTab.setDisable(detached || grouped || !canDetach(pane));
        floatGroup.setDisable(detached || grouped || !canDetachGroup(pane));
        dock.setDisable(!(detached || grouped) || homeOf(tab) == null);
        dockGroup.setDisable(!(detached || grouped));
        move.setDisable(Docking.area() == null || (!inArea && !detached));
        moveGroup.setDisable(Docking.area() == null || (!inArea && !detached));
        shiftLeft.setDisable(index <= 0);
        shiftRight.setDisable(pane == null || index >= pane.getTabs().size() - 1);
    }

    /**
     * The pane a tab belongs in: the host's home, or - in the platform-only shell, which has no
     * {@code TabHomeResolver} - the registered area of a view tab and the editor pane of a
     * document tab.
     */
    private static TabPane homeOf(Tab tab) {
        if (tab == null) {
            return null;
        }
        TabPane home = NbfxTabPane.homeOf(tab);
        if (home != null) {
            return home;
        }
        ViewProvider view = NbfxTabPane.viewOf(tab);
        if (view != null) {
            return ViewPlacement.homeFor(ViewRegistry.find(view.getId()), view);
        }
        return NbfxTabPane.documentOf(tab) == null ? null : Docking.primary(PaneRole.MAIN);
    }

    private static boolean inArea(TabPane pane) {
        return pane != null && Docking.area() != null && Docking.area().contains(pane);
    }

    /** Whether {@code tab} belongs to a minimized group - in its slide bar, or slid in from it. */
    private static boolean isGrouped(Tab tab) {
        SlidingArea slides = Docking.slides();
        return slides != null && slides.groupOf(tab) != null;
    }

    /**
     * Labels the Maximize item Restore Window while {@code tab}'s pane is the maximized one, and
     * disables it for a tab in a detached window, which has no layout to fill.
     */
    private static void refreshMaximize(Tab tab, MenuItem maximize) {
        SlidingArea slides = Docking.slides();
        TabPane pane = tab == null ? null : tab.getTabPane();
        boolean maximized = slides != null && pane != null && slides.maximizedPane() == pane;
        maximize.setText(message(maximized ? "restoreWindow" : "maximize"));
        maximize.setDisable(tab == null || slides == null || (pane != null
                && !PaneCapabilities.supports(pane,
                        org.netbeans.api.nbfx.layout.ViewAreaCapability.MAXIMIZABLE)));
    }

    /** Enables Minimize / Minimize Group only for a pane that can be minimized to a sliding side. */
    private static void refreshMinimize(TabPane pane, MenuItem minimize, MenuItem minimizeGroup) {
        SlidingArea slides = Docking.slides();
        boolean minimizable = slides != null && slides.isMinimizable(pane);
        minimize.setDisable(!minimizable);
        minimizeGroup.setDisable(!minimizable);
    }

    private static String message(String key) {
        return NbBundle.getMessage(TabContextMenu.class, "TabMenu." + key);
    }

    private static MenuItem item(String key, EventHandler<ActionEvent> action) {
        MenuItem item = new MenuItem(message(key));
        item.setOnAction(action);
        return item;
    }

    private static MenuItem todo(String key) {
        MenuItem item = new MenuItem(message(key));
        item.setDisable(true);
        return item;
    }

    private static FileObject fileOf(Tab tab) {
        return tab.getUserData() instanceof FileObject fo ? fo : null;
    }

    private static File toFile(FileObject file) {
        return file == null ? null : FileUtil.toFile(file);
    }

    // --- Close -----------------------------------------------------------------------------------

    /** Closes {@code tab}: an editor through the document closer (confirming unsaved changes), a view directly. */
    static void close(Tab tab) {
        EditorDocument document = NbfxTabPane.documentOf(tab);
        if (document != null) {
            DocumentCloser.closeDocument(document);
        } else {
            NbfxTabPane.closeTab(tab);
        }
    }

    private static void closeGroupIfAllowed(TabPane pane) {
        if (canClose(pane)) {
            closeGroup(pane);
        }
    }

    /** Closes every tab of {@code pane}, confirming the unsaved editors once; an emptied pane goes away by itself. */
    static boolean closeGroup(TabPane pane) {
        return pane != null && closeTabs(pane, List.copyOf(pane.getTabs()));
    }

    private static boolean canDetach(TabPane pane) {
        return pane != null && PaneCapabilities.supports(pane,
                org.netbeans.api.nbfx.layout.ViewAreaCapability.DETACHABLE);
    }

    private static boolean canDetachGroup(TabPane pane) {
        return canDetach(pane) && NbfxTabPane.roleOf(pane) != PaneRole.MAIN;
    }

    private static boolean canClose(TabPane pane) {
        return pane != null && PaneCapabilities.supports(pane,
                org.netbeans.api.nbfx.layout.ViewAreaCapability.CLOSABLE);
    }

    /** Closes every tab of {@code tab}'s pane but {@code tab} itself. */
    private static boolean closeOthers(Tab tab) {
        TabPane pane = tab.getTabPane();
        if (pane == null) {
            return false;
        }
        List<Tab> others = new ArrayList<>(pane.getTabs());
        others.remove(tab);
        return closeTabs(pane, others);
    }

    /** Closes {@code tabs} of {@code pane}: the editors first, all confirmed at once, then the views unless cancelled. */
    private static boolean closeTabs(TabPane pane, List<Tab> tabs) {
        List<EditorDocument> documents = new ArrayList<>();
        List<Tab> views = new ArrayList<>();
        for (Tab tab : tabs) {
            EditorDocument document = NbfxTabPane.documentOf(tab);
            if (document != null) {
                documents.add(document);
            } else {
                views.add(tab);
            }
        }
        if (DocumentCloser.closeDocuments(documents)) {
            views.forEach(NbfxTabPane::closeTab);
            return true;
        }
        return false;
    }

    // --- Maximize --------------------------------------------------------------------------------

    /** Maximizes {@code tab}, or restores the layout when it is the maximized one; see {@link SlidingArea#toggleMaximize}. */
    private static void maximize(Tab tab) {
        SlidingArea slides = Docking.slides();
        if (slides != null) {
            slides.toggleMaximize(tab);
        }
    }

    // --- Minimize --------------------------------------------------------------------------------

    /** Minimizes {@code tab} alone to a sliding side of the main window; see {@link SlidingArea#minimize(Tab)}. */
    private static void minimize(Tab tab) {
        SlidingArea slides = Docking.slides();
        if (slides != null) {
            slides.minimize(tab);
        }
    }

    /** Minimizes the whole {@code pane} to a sliding side of the main window; see {@link SlidingArea#minimize(TabPane)}. */
    private static void minimizeGroup(TabPane pane) {
        SlidingArea slides = Docking.slides();
        if (slides != null) {
            slides.minimize(pane);
        }
    }

    // --- Float / Dock ----------------------------------------------------------------------------

    private static void floatTab(Tab tab) {
        if (tab == null || !canDetach(tab.getTabPane())) {
            return;
        }
        Point2D at = screenLocationOf(tab);
        if (at != null) {
            NbfxTabPane.detachTabToWindowAt(tab, at.getX(), at.getY());
        }
    }

    static void floatGroup(TabPane pane) {
        if (pane == null || pane.getTabs().isEmpty() || !canDetachGroup(pane)) {
            return;
        }
        Bounds b = pane.localToScreen(pane.getBoundsInLocal());
        double x = b == null ? 0 : b.getMinX();
        double y = b == null ? 0 : b.getMinY();
        double width = b == null ? 300 : Math.max(b.getWidth(), 300);
        double height = b == null ? 200 : Math.max(b.getHeight(), 200);
        org.netbeans.api.nbfx.shell.WindowManager manager = Docking.windowManager();
        if (manager instanceof DefaultWindowManager defaultManager && pane instanceof NbfxTabPane nbfx) {
            defaultManager.floatGroupAtForGesture(nbfx.groupId(), x, y, width, height);
        } else {
            Tab selected = pane.getSelectionModel().getSelectedItem();
            NbfxTabPane.openDetachedWindow(List.copyOf(pane.getTabs()), selected, x, y, width, height);
        }
    }

    private static void dock(Tab tab) {
        if (tab == null) {
            return;
        }
        if (isGrouped(tab)) {
            // Back from a sliding side rather than from a detached window.
            Docking.slides().dock(tab);
            return;
        }
        TabPane pane = tab.getTabPane();
        if (pane == null || NbfxTabPane.roleOf(pane) != PaneRole.DETACHED) {
            // Dock only restores a detached tab. A tab already in the dock area is moved with
            // drag-and-drop or the Window menu, not with "Dock".
            return;
        }
        TabPane home = homeOf(tab);
        if (home != null) {
            NbfxTabPane.moveTab(home, tab, home.getTabs().size());
            NbfxTabPane.selectTabAndMoveToFront(tab);
        }
    }

    private static void dockGroup(TabPane pane) {
        if (pane == null) {
            return;
        }
        SlidingArea slides = Docking.slides();
        boolean minimized = slides != null && slides.isMinimized(pane);
        if (!minimized && NbfxTabPane.roleOf(pane) != PaneRole.DETACHED) {
            // Same rule as dock(Tab): a docked group is not "docked back" from the context menu.
            return;
        }
        if (minimized) {
            slides.restore(pane);
            return;
        }
        Tab selected = pane.getSelectionModel().getSelectedItem();
        for (Tab tab : List.copyOf(pane.getTabs())) {
            TabPane home = homeOf(tab);
            if (home != null) {
                NbfxTabPane.moveTab(home, tab, home.getTabs().size());
            }
        }
        if (selected != null && selected.getTabPane() != pane) {
            NbfxTabPane.selectTabAndMoveToFront(selected);
        }
    }

    // --- Document tab groups ---------------------------------------------------------------------

    /** Moves {@code tab} into a new pane split off to the right of its current one. */
    static void newGroup(Tab tab) {
        TabPane pane = tab == null ? null : tab.getTabPane();
        DockArea<TabPane> area = Docking.area();
        if (pane == null || area == null || !area.contains(pane) || pane.getTabs().size() <= 1) {
            return;
        }
        WindowManager manager = Docking.windowManager();
        Optional<ContentId> content = NbfxTabPane.contentIdForTab(tab);
        if (manager != null && content.isPresent() && pane instanceof NbfxTabPane source) {
            DockResult result = manager.dock(new DockRequest(content.get(), source.groupId(), null,
                    source.groupId(), DockPlacement.SPLIT_RIGHT, TransferMode.MOVE, Set.of()));
            if (result.decision().allowed()) {
                manager.select(content.get());
                Docking.logLayout("New Document Tab Group");
            }
            return;
        }
        TabPane target = area.split(new DropTarget<>(pane, Side.RIGHT));
        NbfxTabPane.moveTab(target, tab, 0);
        NbfxTabPane.selectTabAndMoveToFront(tab);
        Docking.logLayout("New Document Tab Group");
    }

    /** Moves every tab of {@code pane} into another pane of the area; the emptied pane goes away by itself. */
    static void collapseGroup(TabPane pane) {
        TabPane target = collapseTargetOf(pane);
        if (target == null) {
            return;
        }
        if (collapseGroupWithManager(pane, target)) {
            return;
        }
        Tab selected = pane.getSelectionModel().getSelectedItem();
        for (Tab tab : List.copyOf(pane.getTabs())) {
            NbfxTabPane.moveTab(target, tab, target.getTabs().size());
        }
        if (selected != null) {
            NbfxTabPane.selectTabAndMoveToFront(selected);
        }
        Docking.logLayout("Collapse Document Tab Group");
    }

    /**
     * Preflights every tab through the manager's policies, then collapses the group as one edit.
     * Returns {@code true} when the manager path was available, including a policy rejection, so a
     * rejected gesture never falls back to an unrecorded layout mutation.
     */
    private static boolean collapseGroupWithManager(TabPane pane, TabPane target) {
        WindowManager manager = Docking.windowManager();
        if (manager == null || !(pane instanceof NbfxTabPane source)
                || !(target instanceof NbfxTabPane destination)) {
            return false;
        }
        List<Tab> tabs = List.copyOf(pane.getTabs());
        List<ContentId> contents = new ArrayList<>(tabs.size());
        for (Tab tab : tabs) {
            Optional<ContentId> content = NbfxTabPane.contentIdForTab(tab);
            if (content.isEmpty()) {
                return false;
            }
            contents.add(content.get());
        }
        for (ContentId content : contents) {
            DockDecision decision = manager.canDock(new DockRequest(content, source.groupId(), null,
                    destination.groupId(), DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of()));
            if (!decision.allowed() || (decision.placement() != DockPlacement.INTO_GROUP
                    && decision.placement() != DockPlacement.TAB_STRIP)) {
                return true;
            }
        }
        Tab selected = pane.getSelectionModel().getSelectedItem();
        manager.moveGroup(source.groupId(), destination.groupId(), target.getTabs().size());
        if (selected != null) {
            NbfxTabPane.contentIdForTab(selected).ifPresent(manager::select);
        }
        Docking.logLayout("Collapse Document Tab Group");
        return true;
    }

    /**
     * The pane {@code pane} collapses into: the main pane when it is showing, otherwise another
     * visible pane of the area that already holds editors. {@code null} when there is none - a
     * document group never collapses into a pane of views only, such as the navigator.
     */
    private static TabPane collapseTargetOf(TabPane pane) {
        DockArea<TabPane> area = Docking.area();
        if (pane == null || area == null || !area.contains(pane)) {
            return null;
        }
        List<TabPane> leaves = area.leaves();
        TabPane main = area.mainPane();
        if (main != null && main != pane && leaves.contains(main)) {
            return main;
        }
        for (TabPane leaf : leaves) {
            if (leaf != pane && !NbfxTabPane.documentsOf(leaf).isEmpty()) {
                return leaf;
            }
        }
        return null;
    }

    // --- File ------------------------------------------------------------------------------------

    /** Opens a clone of {@code tab}'s document next to it (see {@link ContentManager#cloneDocument}). */
    private static void cloneDocument(Tab tab) {
        EditorDocument document = NbfxTabPane.documentOf(tab);
        ContentManager cm = Lookup.getDefault().lookup(ContentManager.class);
        if (document != null && cm != null) {
            cm.cloneDocument(document);
        }
    }

    private static void copyPath(FileObject file) {
        File f = toFile(file);
        if (f != null) {
            ClipboardContent content = new ClipboardContent();
            content.putString(f.getAbsolutePath());
            Clipboard.getSystemClipboard().setContent(content);
        }
    }

    // --- Shift -----------------------------------------------------------------------------------

    /** Moves {@code tab} one place left ({@code -1}) or right ({@code +1}) among its pane's tabs, keeping it selected. */
    private static void shift(Tab tab, int by) {
        TabPane pane = tab.getTabPane();
        if (pane == null) {
            return;
        }
        int index = pane.getTabs().indexOf(tab);
        int target = index + by;
        if (index < 0 || target < 0 || target >= pane.getTabs().size()) {
            return;
        }
        NbfxTabPane.moveTab(pane, tab, target);
        pane.getSelectionModel().select(tab);
    }

    /** The screen position of {@code tab}'s header (its graphic), or {@code null} if it is not showing. */
    private static Point2D screenLocationOf(Tab tab) {
        Node graphic = tab.getGraphic();
        if (graphic == null || graphic.getScene() == null) {
            return null;
        }
        Bounds b = graphic.localToScreen(graphic.getBoundsInLocal());
        return b == null ? null : new Point2D(b.getMinX(), b.getMinY());
    }
}
