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



import java.util.logging.Level;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.shell.SessionState;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowOptions;
import org.netbeans.api.nbfx.shell.WindowState;
import org.netbeans.modules.nbfx.platform.workspace.DockArea;
import org.netbeans.modules.nbfx.platform.workspace.DockArea.Anchor;
import org.netbeans.modules.nbfx.platform.workspace.DockTree;
import org.netbeans.modules.nbfx.platform.workspace.DockTrees;
import org.netbeans.modules.nbfx.platform.shell.Docking;
import org.netbeans.modules.nbfx.platform.shell.EditorSplit;
import org.netbeans.modules.nbfx.platform.shell.NbfxTabPane;
import org.netbeans.modules.nbfx.platform.shell.SlidingArea;

import org.netbeans.api.nbfx.editor.ContentManager;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.view.ViewManager;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.api.nbfx.views.ViewRegistration;
import org.netbeans.modules.nbfx.platform.shell.AppState.Layout;
import org.netbeans.modules.nbfx.platform.shell.AppState.PaneLayout;
import org.netbeans.modules.nbfx.platform.shell.AppState.PaneLayout.Minimized;
import org.netbeans.api.nbfx.editor.SavedDocument;
import org.netbeans.spi.nbfx.editor.DocumentRestorer;
import org.netbeans.modules.nbfx.platform.shell.AppState.SplitEntry;
import org.netbeans.modules.nbfx.platform.shell.AppState.TabEntry;
import org.netbeans.modules.nbfx.platform.shell.AppState.TabKind;
import org.netbeans.api.nbfx.views.ViewRegistry;
import org.netbeans.api.nbfx.views.ViewSpec;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.stage.Stage;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

/**
 * Session orchestration on top of {@link AppState}: captures the live window layout and tree state
 * into the persistence layer and restores them back onto the scene graph. Unlike {@link AppState},
 * this reaches into the global {@link Lookup}, {@link ContentManager}, {@link EditorDocument},
 * {@link NbfxTabPane} and {@link Platform#runLater}, and is therefore FX-thread-bound and
 * scene-graph-coupled.
 *
 * <p>Layout is persisted <em>per pane</em> rather than per tab kind, because the user may drag any
 * tab into any pane: the main pane can hold navigator tabs, the navigator pane can hold editors, and
 * a detached window can hold a mix of both. Each pane is identified by its
 * {@link PaneRole}; detached panes also persist their physical {@link DockGroupId}, with list position
 * retained only for deterministic legacy and duplicate-id fallback.</p>
 */
public final class SessionRestorer {

    private static final Logger LOG = Logger.getLogger(SessionRestorer.class.getName());

    private final AppState appState;

    /**
     * Resolves a view provider id to its tab, reusing the existing one wherever it currently lives
     * and creating it only if it has none. Supplied by the launcher, which owns the providers.
     */
    private final Function<String, Tab> viewTabs;

    /** The product's project-tree state store, resolved lazily so a subclass can install it. */
    private final Supplier<ViewStateStore> viewStateStore;

    public SessionRestorer(AppState appState, Function<String, Tab> viewTabs,
            Supplier<ViewStateStore> viewStateStore) {
        this.appState = appState;
        this.viewTabs = viewTabs;
        this.viewStateStore = viewStateStore;
    }

    // --- Capture ------------------------------------------------------------

    /**
     * Captures the given projects' expanded tree nodes and the current window layout so the whole
     * session can be restored at the next launch. Every open project's tree state is captured under
     * its own key, while the layout - which spans every project, since one window holds the tabs of
     * all of them - is captured once. Must be called on the FX thread; detached stages hidden by
     * their close policy are captured as hidden rather than being shown for capture.
     */
    public void captureSession(Collection<File> projects,
            Collection<? extends ViewStateProvider> providers) {
        if (projects != null) {
            for (File project : projects) {
                captureExpansion(project, providers);
            }
        }
        captureLayout();
        if (Docking.windowManager() instanceof DefaultWindowManager manager) {
            manager.captureCustomWindows(appState);
        }
    }

    private void captureExpansion(File project, Collection<? extends ViewStateProvider> providers) {
        if (project == null || providers == null) {
            return;
        }
        FileObject root = FileUtil.toFileObject(FileUtil.normalizeFile(project));
        if (root == null) {
            return;
        }
        List<String> expanded = new ArrayList<>();
        String selected = null;
        for (ViewStateProvider provider : providers) {
            // Only this project's own nodes: with several projects open the providers hold one tree
            // per root, and each project's state is persisted under its own key.
            expanded.addAll(provider.getExpandedPaths(root));
            if (selected == null) {
                selected = provider.getSelectedPath(root);
            }
        }
        ViewStateStore store = viewStateStore == null ? null : viewStateStore.get();
        if (store != null) {
            store.setExpandedNodes(project.getPath(), expanded);
            store.setSelectedNode(project.getPath(), selected);
        }
    }

    /**
     * Persists the current arrangement of every pane and the tabs it holds, and the shape of the dock
     * area - pruned of the docked panes that are not persisted, so its leaves still match. A pane
     * minimized to a sliding side is persisted with its side, its slide-in size and the leaf of the
     * (pruned) tree it goes back to.
     */
    private void captureLayout() {
        SlidingArea slides = Docking.slides();
        // The layout persisted is the one with nothing maximized - the maximized pane is noted and
        // maximized again on restore - so the shape it set aside comes back first. Captured at exit,
        // so the change is not seen.
        TabPane maximized = slides == null ? null : slides.maximizedPane();
        if (maximized != null) {
            slides.restoreMaximized();
        }
        Map<TabPane, PaneLayout> captured = new LinkedHashMap<>();
        Set<TabPane> skipped = new HashSet<>();
        for (TabPane pane : NbfxTabPane.panesByRole()) {
            PaneLayout layout = capturePane(pane);
            if (layout == null) {
                skipped.add(pane);
            } else {
                captured.put(pane, layout);
            }
        }
        DockTree dock = null;
        List<TabPane> keptLeaves = List.of();
        DockArea<TabPane> area = Docking.area();
        if (area != null) {
            List<TabPane> leaves = area.leaves();
            dock = area.tree().retainLeaves(i -> !skipped.contains(leaves.get(i)));
            keptLeaves = leaves.stream().filter(leaf -> !skipped.contains(leaf)).toList();
        }
        TabPane focusedPane = NbfxTabPane.focusedPane();
        List<TabPane> capturedPanes = new ArrayList<>(captured.keySet());
        List<PaneLayout> panes = new ArrayList<>();
        int focused = -1;
        for (Map.Entry<TabPane, PaneLayout> entry : captured.entrySet()) {
            TabPane pane = entry.getKey();
            PaneLayout layout = withRedockAnchor(pane, entry.getValue(), keptLeaves);
            if (slides != null && slides.isMinimized(pane)) {
                layout = layout.withMinimized(minimizedState(pane, slides, area, keptLeaves, capturedPanes));
            }
            if (pane == focusedPane) {
                focused = panes.size();
            }
            panes.add(layout);
        }
        appState.setSessionLayout(new Layout(panes, focused, dock, capturedPanes.indexOf(maximized)));
        int focusedIndex = focused;
        LOG.info(() -> "Captured layout: " + panes.size() + " panes, focused index " + focusedIndex
                + " (" + (focusedIndex >= 0 ? panes.get(focusedIndex).role() : "none") + ")");
        LOG.fine(NbfxTabPane::describeFocus);
    }

    /**
     * Captures one pane, or {@code null} if it should not be persisted: the sliding panel's pane, a
     * non-permanent pane with no window or dock/sliding location, or a detached or docked pane left
     * with no persistable tab. A minimized pane's tabs include the one slid in.
     */
    private static PaneLayout capturePane(TabPane pane) {
        PaneRole role = NbfxTabPane.roleOf(pane);
        if (role == PaneRole.SLIDE) {
            // The sliding panel's tab is captured with the group it is on loan from.
            return null;
        }
        DockArea<TabPane> area = Docking.area();
        boolean inArea = area != null && area.contains(pane);
        SlidingArea slides = Docking.slides();
        boolean minimized = slides != null && slides.isMinimized(pane);
        boolean floating = NbfxTabPane.isFloatingPane(pane);
        Stage stage = floating ? NbfxTabPane.stageOf(pane) : null;
        if (floating) {
            // A DOCKED pane floated as a whole is still persisted as a detached window.
            role = PaneRole.DETACHED;
        } else if (inArea || minimized) {
            // Whole-pane redock may retain a detached runtime role; location decides persistence.
            role = role == PaneRole.DETACHED ? PaneRole.DOCKED : role;
        } else if (!role.isPermanent()) {
            return null;
        }
        List<TabEntry> tabs = new ArrayList<>();
        Tab selected = minimized ? slides.selectedOf(pane) : pane.getSelectionModel().getSelectedItem();
        int activeIndex = -1;
        for (Tab tab : minimized ? slides.tabsOf(pane) : pane.getTabs()) {
            TabEntry entry = entryFor(tab);
            if (entry == null) {
                continue;
            }
            if (tab == selected) {
                activeIndex = tabs.size();
            }
            tabs.add(entry);
        }
        if (tabs.isEmpty() && !role.isPermanent()) {
            return null;
        }
        if (role == PaneRole.DETACHED) {
            PaneLayout layout = new PaneLayout(role, stage.getX(), stage.getY(),
                    stage.getWidth(), stage.getHeight(), tabs, activeIndex)
                    .withKind(NbfxTabPane.kindOf(pane));
            if (pane instanceof NbfxTabPane nbfx) {
                layout = layout.withGroupId(nbfx.groupId());
            }
            WindowOptions options = pane instanceof NbfxTabPane nbfx
                    && Docking.windowManager() instanceof DefaultWindowManager manager
                    ? manager.floatingOptions(nbfx) : null;
            PaneLayout.FloatingOptions stored = options == null
                    ? new PaneLayout.FloatingOptions(null, null, WindowClosePolicy.CLOSE_CONTENT,
                            stage.isResizable(), stage.isShowing())
                    : new PaneLayout.FloatingOptions(
                            options.profile() == null ? null : options.profile().id(),
                            options.decoration(), options.closePolicy(), options.resizable(),
                            stage.isShowing());
            return layout.withFloatingOptions(stored);
        }
        return PaneLayout.docked(role, tabs, activeIndex).withKind(NbfxTabPane.kindOf(pane));
    }

    /** Adds a whole-group float's original position, indexed into the persisted pruned tree. */
    private static PaneLayout withRedockAnchor(TabPane pane, PaneLayout layout, List<TabPane> leaves) {
        if (!(pane instanceof NbfxTabPane nbfx) || layout.floatingOptions() == null
                || !(Docking.windowManager() instanceof DefaultWindowManager manager)) {
            return layout;
        }
        Anchor<TabPane> anchor = manager.floatingAnchor(nbfx);
        if (anchor == null || anchor.joins()) {
            return layout;
        }
        int leaf = leaves.indexOf(anchor.leaf());
        int far = leaves.indexOf(anchor.farLeaf());
        if (leaf < 0 || far < 0) {
            return layout;
        }
        PaneLayout.FloatingOptions.RedockAnchor stored =
                new PaneLayout.FloatingOptions.RedockAnchor(leaf, far, anchor.side(), anchor.share());
        return layout.withFloatingOptions(layout.floatingOptions().withRedockAnchor(stored));
    }

    /**
     * How the minimized {@code pane} is persisted: its side and slide-in size from the sliding area,
     * and its anchor as the index of the anchor leaf among the persisted {@code leaves} of the dock
     * area, or - the anchor leaf being a minimized pane itself - among the persisted {@code panes}
     * ({@link Minimized#NO_ANCHOR} when it has none, or the leaf is not persisted).
     */
    private static Minimized minimizedState(TabPane pane, SlidingArea slides, DockArea<TabPane> area,
            List<TabPane> leaves, List<TabPane> panes) {
        Anchor<TabPane> anchor = area == null ? null : area.anchorOf(pane);
        int leaf = anchor == null ? Minimized.NO_ANCHOR : leaves.indexOf(anchor.leaf());
        int far = anchor == null || leaf < 0 ? Minimized.NO_ANCHOR : leaves.indexOf(anchor.farLeaf());
        int other = anchor == null || leaf >= 0 || !slides.isMinimized(anchor.leaf())
                ? Minimized.NO_ANCHOR : panes.indexOf(anchor.leaf());
        boolean anchored = leaf >= 0 || other >= 0;
        return new Minimized(slides.sideOf(pane), slides.sizeOf(pane), leaf,
                anchored ? anchor.side() : null, anchor == null ? Double.NaN : anchor.share(), other, far);
    }

    /**
     * The entry of {@code document}, which is no file's, or {@code null} when it is not restored:
     * it says so, it fails to say, or what it says is more than a layout can carry. One document
     * must not keep the layout of all the others from being saved.
     */
    static TabEntry documentEntry(EditorDocument document) {
        SavedDocument saved;
        try {
            saved = document.getSavedState();
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "A document could not tell how to open it again; it is not restored", ex);
            return null;
        }
        if (saved == null) {
            return null;
        }
        if (saved.restorerId().length() + saved.state().length() > AppState.MOST_DOCUMENT_STATE) {
            LOG.log(Level.WARNING, "The saved state of a document of {0} is {1} characters, more than the {2}"
                    + " a layout carries; it is not restored",
                    new Object[] {saved.restorerId(), saved.state().length(), AppState.MOST_DOCUMENT_STATE});
            return null;
        }
        return TabEntry.document(saved);
    }

    /** The persistable descriptor of {@code tab}, or {@code null} if it carries no stable id. */
    private static TabEntry entryFor(Tab tab) {
        EditorDocument document = NbfxTabPane.documentOf(tab);
        if (document != null) {
            String path = pathOf(document.getFileObject());
            if (path == null) {
                // The editor of no file - a diff: restored by who made it, if it says how.
                return documentEntry(document);
            }
            EditorDocument second = EditorSplit.secondOf(tab);
            SplitEntry split = second == null ? null : new SplitEntry(EditorSplit.orientationOf(tab),
                    second.getTopParagraph(), second.getCaretParagraph(), second.getCaretColumn());
            return new TabEntry(TabKind.EDITOR, path, document.getTopParagraph(), document.getCaretParagraph(),
                    document.getCaretColumn(), split);
        }
        String viewId = NbfxTabPane.viewId(tab);
        return viewId == null ? null : TabEntry.view(viewId);
    }

    // --- Restore ------------------------------------------------------------

    private void restoreCustomWindows(SessionState session) {
        if (Docking.windowManager() instanceof DefaultWindowManager manager) {
            manager.restoreCustomWindows(appState, session);
        }
    }

    /**
     * The persisted session layout stripped of its editor tabs, holding view tabs only. Used at
     * start-up to arrange the navigator pane before the session's projects have loaded; the editors
     * come back with {@link #restoreSession(Consumer)} once they have.
     */
    public Layout startupLayout() {
        reservePersistedIdentities();
        return appState.getSessionLayout().withoutEditors();
    }

    /** Reserves saved detached ids before any product startup layout can allocate dynamic groups. */
    void reservePersistedIdentities() {
        reserveDetachedGroupIds(appState.getSessionLayout());
    }

    private static void reserveDetachedGroupIds(Layout layout) {
        for (PaneLayout pane : layout.panes()) {
            if (pane.role() == PaneRole.DETACHED) {
                NbfxTabPane.reserveDetachedGroupId(pane.groupId());
            }
        }
    }

    /**
     * Restores the persisted session: reopens the editors of every project, moves the view tabs
     * into the panes they were left in and recreates the detached windows at their bounds and saved
     * visibility. Files that no longer exist - typically those of a project that is no longer open -
     * are skipped. Safe to call on the FX thread once every project of the session has finished loading.
     *
     * @param done run on the FX thread once the layout has been applied and focus resolved, with the
     *             document of the tab that ended up focused ({@code null} when that is not an editor);
     *             may be {@code null} itself
     */
    public void restoreSession(Consumer<EditorDocument> done) {
        restoreSession(done, null);
    }

    /**
     * Restores the persisted session, letting versioned CUSTOM and FLOATING entries override safe
     * options and geometry while the sidecars keep tabs, content and redock anchors.
     *
     * @param done    called once the layout is applied and focus resolved
     * @param session the versioned session, or {@code null}
     */
    public void restoreSession(Consumer<EditorDocument> done, SessionState session) {
        Layout layout = appState.getSessionLayout();
        reserveDetachedGroupIds(layout);
        if (layout.isEmpty()) {
            openStartupViews();
            restoreCustomWindows(session);
            runSafely(done, null);
            return;
        }
        ContentManager cm = Lookup.getDefault().lookup(ContentManager.class);
        if (cm == null) {
            LOG.warning("No ContentManager found; cannot restore the window layout");
            // The platform-only shell has no ContentManager but still has panes; open the declared
            // start-up views so its default layout is not empty.
            openStartupViews();
            restoreCustomWindows(session);
            runSafely(done, null);
            return;
        }
        openEditors(cm, layout);
        Platform.runLater(() -> {
            Map<Tab, TabEntry> editors = new IdentityHashMap<>();
            TabPane focusPane = applyLayout(applySession(layout, session), cm, editors);
            restoreViews(editors);
            // Open any newly introduced defaults before restoring focus: ViewManager.show()
            // focuses the new tab, and the persisted active pane must win afterwards.
            openStartupViews();
            restoreCustomWindows(session);
            // A persisted hidden window cannot take focus. Resolve the actual fallback and report
            // its document only after that pane has been focused.
            focusActivePane(focusPane, done);
        });
    }

    /** The document of the tab selected in {@code pane}, or {@code null} if it holds no editor. */
    private static EditorDocument focusedDocument(TabPane pane) {
        return pane == null ? null : NbfxTabPane.documentOf(pane.getSelectionModel().getSelectedItem());
    }

    private static void runSafely(Consumer<EditorDocument> done, EditorDocument focused) {
        if (done != null) {
            done.accept(focused);
        }
    }

    /**
     * Applies versioned session entries to detached panes before they are created. The sidecar keeps
     * tabs, redock anchors and content; the session entry overrides geometry and safe options.
     */
    static Layout applySession(Layout layout, SessionState session) {
        if (session == null || layout.panes().isEmpty()) {
            return layout;
        }
        List<PaneLayout> panes = new ArrayList<>();
        boolean changed = false;
        for (PaneLayout pane : layout.panes()) {
            PaneLayout updated = applySession(pane, session);
            changed |= updated != pane;
            panes.add(updated);
        }
        return changed ? new Layout(panes, layout.focusedIndex(), layout.dock(),
                layout.maximizedIndex()) : layout;
    }

    private static PaneLayout applySession(PaneLayout pane, SessionState session) {
        if (pane.role() != PaneRole.DETACHED || pane.groupId() == null) {
            return pane;
        }
        SessionWindowState entry = floatingEntry(session, pane.groupId());
        if (entry == null) {
            return pane;
        }
        WindowState windowState = entry.state();
        double x = pane.x();
        double y = pane.y();
        double width = pane.width();
        double height = pane.height();
        if (Double.isFinite(windowState.x()) && Double.isFinite(windowState.y())
                && Double.isFinite(windowState.width()) && Double.isFinite(windowState.height())
                && windowState.width() > 0 && windowState.height() > 0) {
            x = windowState.x();
            y = windowState.y();
            width = windowState.width();
            height = windowState.height();
        }
        PaneLayout.FloatingOptions stored = pane.floatingOptions();
        boolean optionsPresent = entry.title() != null || entry.decoration() != null
                || entry.closePolicy() != null || entry.resizable() != null
                || entry.rememberBounds() != null;
        String profileId = windowState.profileId() != null ? windowState.profileId()
                : stored == null ? null : stored.profileId();
        WindowDecoration decoration = entry.decoration() != null ? entry.decoration()
                : stored == null ? null : stored.decoration();
        WindowClosePolicy closePolicy = entry.closePolicy() != null ? entry.closePolicy()
                : stored == null ? WindowClosePolicy.CLOSE_CONTENT : stored.closePolicy();
        boolean resizable = entry.resizable() != null ? entry.resizable()
                : stored == null || stored.resizable();
        boolean visible = optionsPresent ? entry.visible() : stored == null || stored.visible();
        PaneLayout.FloatingOptions options = new PaneLayout.FloatingOptions(profileId, decoration,
                closePolicy, resizable, visible, stored == null ? null : stored.redockAnchor());
        return new PaneLayout(pane.role(), x, y, width, height, pane.tabs(), pane.activeIndex(),
                pane.minimized(), pane.kind(), options, pane.groupId());
    }

    private static SessionWindowState floatingEntry(SessionState session, DockGroupId group) {
        WindowId expected = WindowId.of(group.namespace() + ":window." + group.name());
        SessionWindowState areaMatch = null;
        for (SessionWindowState entry : session.windows()) {
            if (entry.kind() != WindowKind.FLOATING) {
                continue;
            }
            if (entry.id().equals(expected)) {
                return entry;
            }
            if (areaMatch == null && entry.state().areas().stream()
                    .anyMatch(area -> area.areaId().equals(group.value()))) {
                areaMatch = entry;
            }
        }
        return areaMatch;
    }

    /**
     * Opens the views the layer declares as start-up tabs when they have never been introduced.
     * {@code openAtStartup} is a one-time default: once a view has been recorded in
     * {@link AppState#getIntroducedViews()}, a persisted layout that omits it means the user closed
     * it and it stays closed. The window system's default areas already attach
     * {@code openAtStartup} and {@code navigator} views when there is no persisted state, so this
     * only has to handle defaults introduced by an update. Views that never persist are ignored,
     * matching the window system's default areas.
     */
    private void openStartupViews() {
        ViewManager manager = Lookup.getDefault().lookup(ViewManager.class);
        if (manager == null) {
            return;
        }
        Set<String> introduced = appState.getIntroducedViews();
        boolean changed = false;
        for (ViewSpec spec : ViewRegistry.discover()) {
            if (spec.persistenceType() == ViewRegistration.PersistenceType.NEVER
                    || !spec.openAtStartup()) {
                continue;
            }
            if (introduced.contains(spec.id())) {
                continue;
            }
            ViewProvider view = ViewRegistry.provider(spec.id());
            if (view == null) {
                LOG.warning("View " + spec.id() + " is registered but has no ViewProvider service");
                continue;
            }
            if (!manager.isShowing(view)) {
                manager.show(view);
            }
            introduced.add(spec.id());
            changed = true;
        }
        if (changed) {
            appState.setIntroducedViews(introduced);
        }
    }

    /**
     * Opens every editor the layout holds. Each one attaches its tab in its own
     * {@link Platform#runLater}, so a block queued after this call sees them all and can distribute
     * them. Paths are de-duplicated because {@code openFile} only finds an existing tab once it has
     * been attached, so opening the same file twice in one block would create two tabs for it; the
     * further entries of a file (its clones) are recreated when the layout is applied.
     */
    private static void openEditors(ContentManager cm, Layout layout) {
        Set<String> opened = new LinkedHashSet<>();
        for (PaneLayout pane : layout.panes()) {
            for (TabEntry tab : pane.tabs()) {
                if (tab.kind() == TabKind.DOCUMENT) {
                    // Asked for once for each tab there was, as an editor is cloned for each: whether
                    // two tabs of the same are two documents or one is for who restores them to say.
                    restoreDocument(tab);
                }
                if (tab.kind() != TabKind.EDITOR || !opened.add(tab.id())) {
                    continue;
                }
                FileObject fo = toFileObject(tab.id());
                if (fo == null) {
                    LOG.warning("Skipping restore of missing file: " + tab.id());
                    continue;
                }
                cm.openFile(fo, null);
            }
        }
    }

    /** Has the restorer of the document saved as {@code entry} open it again, if there still is one. */
    private static void restoreDocument(TabEntry entry) {
        SavedDocument saved = entry.saved();
        if (saved == null) {
            return;
        }
        for (DocumentRestorer restorer : Lookup.getDefault().lookupAll(DocumentRestorer.class)) {
            if (saved.restorerId().equals(restorer.id())) {
                try {
                    restorer.restore(saved.state());
                } catch (RuntimeException ex) {
                    LOG.log(Level.WARNING, "Cannot restore the document of " + saved.restorerId(), ex);
                }
                return;
            }
        }
    }

    /** The tab of the document saved as {@code entry} that {@code taken} does not hold yet, or {@code null}. */
    private static Tab documentTab(TabEntry entry, Set<Tab> claimed, List<Tab> taken) {
        SavedDocument saved = entry.saved();
        if (saved == null) {
            return null;
        }
        for (TabPane pane : NbfxTabPane.tabPanes()) {
            for (Tab tab : pane.getTabs()) {
                EditorDocument document = NbfxTabPane.documentOf(tab);
                if (document != null && saved.equals(document.getSavedState())
                        && !claimed.contains(tab) && !taken.contains(tab)) {
                    return tab;
                }
            }
        }
        return null;
    }

    /**
     * Moves the existing tabs into the panes described by {@code layout}. The dock area is first given
     * the shape the layout recorded (creating the docked panes its tabs call for), then the docked
     * panes are filled in place, each minimized pane is minimized again to its side (anchored to the
     * leaf of the shaped area it goes back to) and filled, and each detached pane is recreated as a
     * new window. View tabs the layout does not mention were closed by the user and are removed.
     *
     * @param editors receives every editor tab placed, with the entry it was restored from
     * @return the pane requested by the persisted focus index, or {@code null} when the layout does
     *         not say
     */
    private TabPane applyLayout(Layout layout, ContentManager cm, Map<Tab, TabEntry> editors) {
        Set<Tab> placed = new LinkedHashSet<>();
        PaneLayout focusedPane = layout.focusedPane();
        TabPane focusTarget = null;
        Shaped shaped = shapeArea(layout);
        Map<PaneLayout, TabPane> dockedTargets = shaped.targets();
        Map<PaneLayout, TabPane> minimizedTargets = new IdentityHashMap<>();
        for (PaneLayout pane : layout.panes()) {
            List<Tab> tabs = resolveTabs(pane, cm, placed, editors);
            placed.addAll(tabs);
            if (pane.role() == PaneRole.DETACHED) {
                if (tabs.isEmpty()) {
                    continue;
                }
                TabPane detached = restoreDetachedPane(pane, tabs, activeTab(tabs, pane.activeIndex()), shaped);
                if (pane == focusedPane) {
                    focusTarget = detached;
                }
            } else {
                if (tabs.isEmpty() && !pane.role().isPermanent()) {
                    continue;
                }
                TabPane target;
                if (pane.isMinimized() && !pane.role().isMain()) {
                    target = minimizedTarget(pane, shaped);
                    if (target != null) {
                        minimizedTargets.put(pane, target);
                    }
                } else {
                    target = dockedTargets.containsKey(pane)
                            ? dockedTargets.get(pane)
                            : NbfxTabPane.paneWithRole(pane.role());
                }
                if (target == null) {
                    LOG.info("Pane " + pane.role() + " is no longer registered; moving its tabs");
                    moveTabsToFallback(tabs,
                            NbfxTabPane.paneWithRole(PaneRole.MAIN),
                            NbfxTabPane.paneWithRole(ViewPlacement.defaultViewRole()));
                    continue;
                }
                // Only tabs that are not already in place are moved, so re-applying an unchanged
                // layout leaves the panes (and the editors' skins) untouched. Tabs the layout does
                // not mention stay, pushed after the ones it does.
                for (int i = 0; i < tabs.size(); i++) {
                    if (target.getTabs().indexOf(tabs.get(i)) != i) {
                        NbfxTabPane.moveTab(target, tabs.get(i), i);
                    }
                }
                Tab active = activeTab(tabs, pane.activeIndex());
                if (active != null) {
                    target.getSelectionModel().select(active);
                }
                if (target instanceof NbfxTabPane nbfx && pane.role() == PaneRole.DOCKED) {
                    // An editor group split off the editor pane stays maximizable, not minimizable.
                    nbfx.setKind(pane.kind());
                }
                if (pane == focusedPane) {
                    focusTarget = target;
                }
            }
        }
        anchorMinimizedToEachOther(layout, minimizedTargets);
        closeUnplacedViewTabs(placed);
        maximizeRecorded(layout, dockedTargets);
        Docking.logLayout("restoring the session");
        return focusTarget;
    }

    /** Recreates one persisted detached window and adopts it into the installed shell manager. */
    static TabPane restoreDetachedPane(PaneLayout layout, List<Tab> tabs, Tab active) {
        return restoreDetachedPane(layout, tabs, active, null);
    }

    private static TabPane restoreDetachedPane(PaneLayout layout, List<Tab> tabs, Tab active, Shaped shaped) {
        double[] bounds = AppState.clampBounds(layout.x(), layout.y(), layout.width(), layout.height());
        boolean visible = layout.floatingOptions() == null || layout.floatingOptions().visible();
        Anchor<TabPane> anchor = resolveRedockAnchor(layout, shaped);
        DockGroupId groupId = NbfxTabPane.resolveDetachedGroupId(layout.groupId());
        if (Docking.windowManager() instanceof DefaultWindowManager manager) {
            WindowOptions options = manager.restoredFloatingOptions(
                    tabs, active, bounds[2], bounds[3], layout.floatingOptions());
            return NbfxTabPane.openDetachedWindow(tabs, active,
                    bounds[0], bounds[1], bounds[2], bounds[3], options.profile(), groupId, visible, pane -> {
                        pane.setKind(layout.kind());
                        manager.adoptRestoredFloating(pane, options, anchor);
                    });
        }
        TabPane detached = NbfxTabPane.openDetachedWindow(tabs, active,
                bounds[0], bounds[1], bounds[2], bounds[3], null, groupId, visible, _ -> { });
        if (detached instanceof NbfxTabPane nbfx) {
            nbfx.setKind(layout.kind());
        }
        return detached;
    }

    /** Resolves positional metadata only after the exact recorded tree has been rebuilt. */
    private static Anchor<TabPane> resolveRedockAnchor(PaneLayout layout, Shaped shaped) {
        PaneLayout.FloatingOptions.RedockAnchor stored = layout.floatingOptions() == null
                ? null : layout.floatingOptions().redockAnchor();
        if (stored == null || shaped == null || !shaped.recordedShape()
                || stored.leafIndex() >= shaped.leaves().size()
                || stored.farLeafIndex() >= shaped.leaves().size()) {
            return null;
        }
        TabPane leaf = shaped.leaves().get(stored.leafIndex());
        TabPane far = shaped.leaves().get(stored.farLeafIndex());
        return new Anchor<>(leaf, far, stored.side(), stored.share());
    }

    /**
     * Moves the tabs of a pane whose role is no longer registered to their natural home instead of
     * dropping them: documents to the editor pane, views to the default view pane.
     */
    static void moveTabsToFallback(List<Tab> tabs, TabPane editorTarget, TabPane viewTarget) {
        for (Tab tab : tabs) {
            TabPane target = NbfxTabPane.documentOf(tab) != null ? editorTarget : viewTarget;
            if (target != null && target != tab.getTabPane()) {
                NbfxTabPane.moveTab(target, tab, target.getTabs().size());
            }
        }
    }

    /** Maximizes again the pane the layout had maximized, once every pane is in place. */
    private static void maximizeRecorded(Layout layout, Map<PaneLayout, TabPane> dockedTargets) {
        PaneLayout recorded = layout.maximizedPane();
        SlidingArea slides = Docking.slides();
        if (recorded == null || slides == null || recorded.role() == PaneRole.DETACHED || recorded.isMinimized()) {
            return;
        }
        TabPane target = dockedTargets.containsKey(recorded)
                ? dockedTargets.get(recorded)
                : NbfxTabPane.paneWithRole(recorded.role());
        Tab selected = target == null ? null : target.getSelectionModel().getSelectedItem();
        if (selected != null) {
            slides.maximize(selected);
        }
    }

    /**
     * Sets the anchors between minimized panes - a group that goes back next to another minimized
     * group - once every minimized pane of the layout has been recreated, as they refer to each
     * other by their position in the layout.
     */
    private static void anchorMinimizedToEachOther(Layout layout, Map<PaneLayout, TabPane> targets) {
        SlidingArea slides = Docking.slides();
        if (slides == null) {
            return;
        }
        for (Map.Entry<PaneLayout, TabPane> entry : targets.entrySet()) {
            Minimized state = entry.getKey().minimized();
            int other = state.anchorPane();
            if (state.anchorIndex() >= 0 || other < 0 || other >= layout.panes().size()) {
                continue;
            }
            TabPane leaf = targets.get(layout.panes().get(other));
            if (leaf != null && leaf != entry.getValue()) {
                slides.minimize(entry.getValue(), state.side(), state.size(),
                        new Anchor<>(leaf, state.anchorSide(), state.anchorShare()));
            }
        }
    }

    /**
     * The pane a minimized pane of the layout is restored into: the permanent pane playing its role,
     * or a new docked pane; minimized again to the side the layout recorded, anchored to the leaf of
     * the shaped area it went back to - only when the area took the recorded shape, as the anchor
     * is an index into that tree. Returns {@code null} without a sliding area to minimize to.
     */
    private static TabPane minimizedTarget(PaneLayout pane, Shaped shaped) {
        SlidingArea slides = Docking.slides();
        if (slides == null) {
            return null;
        }
        TabPane target = pane.role().isPermanent()
                ? NbfxTabPane.paneWithRole(pane.role())
                : new NbfxTabPane(PaneRole.DOCKED);
        if (target == null) {
            return null;
        }
        Minimized state = pane.minimized();
        Anchor<TabPane> anchor = null;
        if (shaped.recordedShape() && state.anchorIndex() >= 0 && state.anchorIndex() < shaped.leaves().size()) {
            TabPane leaf = shaped.leaves().get(state.anchorIndex());
            TabPane far = state.anchorFar() >= 0 && state.anchorFar() < shaped.leaves().size()
                    ? shaped.leaves().get(state.anchorFar()) : leaf;
            if (leaf != target) {
                anchor = new Anchor<>(leaf, far == target ? leaf : far, state.anchorSide(), state.anchorShare());
            }
        }
        slides.minimize(target, state.side(), state.size(), anchor);
        return target;
    }

    /**
     * The shaped dock area: the live pane each docked pane of the layout fills, the area's leaves in
     * depth-first order, and whether the area took the recorded shape (so the layout's leaf indexes
     * name those leaves) rather than the fallback.
     */
    private record Shaped(Map<PaneLayout, TabPane> targets, List<TabPane> leaves, boolean recordedShape) {}

    /**
     * Gives the dock area the shape {@code layout} recorded and maps every docked pane of the layout
     * to the live pane it fills. A permanent pane the recorded tree leaves out was hidden (empty) or
     * minimized when captured and stays out until it receives a tab (or is minimized again). When
     * the recorded tree does not fit the panes (or there is none, as in layouts written before
     * docking) the docked panes are stacked below the permanent ones in their default arrangement
     * instead.
     */
    private static Shaped shapeArea(Layout layout) {
        Map<PaneLayout, TabPane> targets = new IdentityHashMap<>();
        DockArea<TabPane> area = Docking.area();
        List<PaneLayout> docked = layout.dockedPanes();
        if (area == null || docked.isEmpty()) {
            return new Shaped(targets, area == null ? List.of() : area.leaves(), false);
        }
        DockTree recorded = layout.dock();
        DockTree tree = recorded;
        List<PaneLayout> leafPanes = recorded == null || !area.accepts(recorded) ? null : layout.leafPanes(recorded);
        if (leafPanes != null) {
            // A permanent pane the tree leaves out must have been hidden, so must be empty.
            for (PaneLayout pane : docked) {
                if (pane.role().isPermanent() && !leafPanes.contains(pane) && !pane.tabs().isEmpty()) {
                    leafPanes = null;
                    break;
                }
            }
        }
        boolean recordedShape = leafPanes != null;
        if (leafPanes == null) {
            if (recorded != null) {
                LOG.warning(() -> "The recorded dock tree " + DockTrees.format(recorded)
                        + " does not fit its " + docked.size() + " panes; stacking them");
            }
            tree = fallbackTree(area, docked);
            leafPanes = layout.leafPanes(tree);
        }
        List<TabPane> leaves = area.applyTree(tree);
        for (int i = 0; i < leafPanes.size(); i++) {
            targets.put(leafPanes.get(i), leaves.get(i));
        }
        for (PaneLayout pane : docked) {
            if (!targets.containsKey(pane) && pane.role().isPermanent() && area.primary(pane.role().name()) != null) {
                targets.put(pane, area.primary(pane.role().name()));
            }
        }
        return new Shaped(targets, leaves, recordedShape);
    }

    /**
     * The permanent panes in their default arrangement with the layout's {@code DOCKED} panes
     * stacked below - always a tree the area accepts and {@code layout} can match leaves to.
     */
    private static DockTree fallbackTree(DockArea<TabPane> area, List<PaneLayout> docked) {
        long dockedCount = docked.stream().filter(pane -> pane.role() == PaneRole.DOCKED).count();
        DockTree base = Docking.defaultTree();
        if (base == null || !area.accepts(base)) {
            base = area.defaultTree();
        }
        if (dockedCount == 0) {
            return base;
        }
        List<String> stack = new ArrayList<>();
        for (int i = 0; i < dockedCount; i++) {
            stack.add(null);
        }
        DockTree below = DockTrees.stacked(stack);
        double share = 1.0 / (dockedCount + 1);
        return new DockTree.Split(Orientation.VERTICAL, List.of(base, below), List.of(1 - share * dockedCount));
    }

    /**
     * The tabs of {@code pane}, in order, skipping entries whose tab could not be resolved. A file
     * listed more than once in the layout was open in clones: each further entry takes an editor tab
     * of the file not yet {@code claimed} by an earlier entry, or has a new clone opened when there is
     * none left, so re-applying an unchanged layout reuses the existing tabs.
     */
    private List<Tab> resolveTabs(PaneLayout pane, ContentManager cm, Set<Tab> claimed, Map<Tab, TabEntry> editors) {
        List<Tab> tabs = new ArrayList<>();
        for (TabEntry entry : pane.tabs()) {
            Tab tab = switch (entry.kind()) {
                case VIEW -> viewTabs.apply(entry.id());
                case DOCUMENT -> documentTab(entry, claimed, tabs);
                case EDITOR -> editorTab(entry.id(), cm, claimed, tabs);
            };
            if (tab != null && !tabs.contains(tab)) {
                tabs.add(tab);
                if (entry.kind() == TabKind.EDITOR) {
                    editors.put(tab, entry);
                }
            }
        }
        return tabs;
    }

    private static Tab activeTab(List<Tab> tabs, int activeIndex) {
        return activeIndex >= 0 && activeIndex < tabs.size() ? tabs.get(activeIndex) : null;
    }

    /**
     * The first editor tab of {@code path} that neither {@code claimed} (earlier panes) nor
     * {@code taken} (this pane) hold; when every tab of the file is spoken for, a clone of the last
     * one is opened and its tab returned.
     */
    private static Tab editorTab(String path, ContentManager cm, Set<Tab> claimed, List<Tab> taken) {
        FileObject fo = toFileObject(path);
        if (fo == null) {
            return null;
        }
        Tab last = null;
        for (TabPane pane : NbfxTabPane.tabPanes()) {
            for (Tab tab : pane.getTabs()) {
                if (fo.equals(tab.getUserData())) {
                    if (!claimed.contains(tab) && !taken.contains(tab)) {
                        return tab;
                    }
                    last = tab;
                }
            }
        }
        if (last == null) {
            return null;
        }
        EditorDocument clone = cm.cloneDocument(NbfxTabPane.documentOf(last));
        return clone == null ? null : NbfxTabPane.findTab(clone).orElse(null);
    }

    /**
     * Removes every view tab the restored layout did not claim. Such a tab was closed by the user
     * before the layout was captured; without this it would linger from the previous project's
     * arrangement (or from the default one built at start-up).
     *
     * <p>The persisted layout is authoritative once the user has seen a view. A view declared
     * {@code openAtStartup} is therefore only kept when it has never been introduced - for example
     * a new default view shipped by an update - and is recorded as introduced here. Once recorded,
     * closing it keeps it closed across restarts.</p>
     */
    private void closeUnplacedViewTabs(Set<Tab> placed) {
        Set<String> introduced = appState.getIntroducedViews();
        boolean changed = false;
        for (TabPane pane : NbfxTabPane.tabPanes()) {
            List<Tab> unplaced = new ArrayList<>();
            for (Tab tab : pane.getTabs()) {
                String id = NbfxTabPane.viewId(tab);
                if (id == null) {
                    continue;
                }
                ViewSpec spec = ViewRegistry.find(id);
                // Dynamic views are created at runtime and cannot be represented by a layer
                // registration, so a saved layout can never claim them.
                if (spec == null) {
                    continue;
                }
                if (placed.contains(tab)) {
                    // A default view present in the persisted layout has been offered.
                    if (spec.openAtStartup() && introduced.add(id)) {
                        changed = true;
                    }
                    continue;
                }
                if (spec.openAtStartup() && !introduced.contains(id)) {
                    // A default view the user has never been offered: keep it and remember it, so
                    // closing it later is respected by the pending-startup logic.
                    introduced.add(id);
                    changed = true;
                    continue;
                }
                unplaced.add(tab);
            }
            pane.getTabs().removeAll(unplaced);
        }
        if (changed) {
            appState.setIntroducedViews(introduced);
        }
    }

    /**
     * Restores the scroll and caret position of each reopened editor (each clone keeps its own), and
     * the split of the tabs that had one, with the position of their second editor.
     */
    private static void restoreViews(Map<Tab, TabEntry> editors) {
        editors.forEach((tab, entry) -> {
            EditorDocument document = NbfxTabPane.documentOf(tab);
            if (document == null) {
                return;
            }
            document.restoreView(entry.topParagraph(), entry.caretParagraph(), entry.caretColumn());
            SplitEntry split = entry.split();
            if (split != null && !EditorSplit.isSplit(tab)) {
                EditorSplit.split(tab, split.orientation());
                EditorDocument second = EditorSplit.secondOf(tab);
                if (second != null) {
                    second.restoreView(split.topParagraph(), split.caretParagraph(), split.caretColumn());
                }
            }
        });
    }

    /**
     * Brings {@code pane}'s window to the front and gives focus to the tab selected in it - the pane
     * that was active when the layout was captured, which is not necessarily the main one since
     * editors can be dragged into any pane. A hidden stage cannot receive focus, so it falls back to
     * MAIN; an unrecorded focus does the same.
     * <p>
     * Every pane already focuses its own selected tab when its window becomes active, so focusing
     * ours right away would just be undone by those handlers. Waiting for the window to actually
     * become active and listening after them (listeners run in registration order) makes ours the
     * one that wins.
     *
     * @param done receives the document selected in the pane that actually receives focus
     */
    private static void focusActivePane(TabPane pane, Consumer<EditorDocument> done) {
        Stage initialStage = NbfxTabPane.stageOf(pane);
        TabPane target = pane == null || (initialStage != null && !initialStage.isShowing())
                ? NbfxTabPane.paneWithRole(PaneRole.MAIN) : pane;
        if (target == null) {
            runSafely(done, null);
            return;
        }
        Stage stage = NbfxTabPane.stageOf(target);
        if (stage == null || stage.isFocused()) {
            // Already active: no focus change is coming, so nothing will compete with this.
            NbfxTabPane.focusDocument(target.getSelectionModel().getSelectedItem());
            runSafely(done, focusedDocument(target));
            return;
        }
        stage.focusedProperty().addListener(new ChangeListener<Boolean>() {
            @Override
            public void changed(ObservableValue<? extends Boolean> obs, Boolean was, Boolean active) {
                if (Boolean.TRUE.equals(active)) {
                    stage.focusedProperty().removeListener(this);
                    NbfxTabPane.focusDocument(target.getSelectionModel().getSelectedItem());
                    runSafely(done, focusedDocument(target));
                }
            }
        });
        stage.toFront();
        stage.requestFocus();
    }

    private static String pathOf(FileObject fo) {
        // A document that is no file's editor - a diff, a history - has none: it is restored by
        // who made it, from what it says of itself, not from a path.
        File f = fo == null ? null : FileUtil.toFile(fo);
        return f != null ? f.getAbsolutePath() : null;
    }

    private static FileObject toFileObject(String path) {
        File f = new File(path);
        return f.isFile() ? FileUtil.toFileObject(f) : null;
    }

}
