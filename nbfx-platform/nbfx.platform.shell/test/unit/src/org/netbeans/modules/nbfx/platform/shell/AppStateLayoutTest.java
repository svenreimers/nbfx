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
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.modules.nbfx.platform.shell.AppState.Layout;
import org.netbeans.modules.nbfx.platform.shell.AppState.PaneLayout;
import org.netbeans.modules.nbfx.platform.shell.AppState.PaneLayout.Minimized;
import org.netbeans.modules.nbfx.platform.shell.AppState.TabEntry;
import org.netbeans.modules.nbfx.platform.shell.AppState.TabKind;
import org.netbeans.api.nbfx.views.PaneKind;
import org.netbeans.modules.nbfx.platform.workspace.DockTrees;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;
import java.util.List;
import javafx.geometry.Rectangle2D;
import javafx.geometry.Side;
import javafx.stage.Screen;
import org.junit.Test;
import org.netbeans.api.nbfx.editor.SavedDocument;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Verifies the persisted form of a pane minimized to a sliding side: it survives a round trip with
 * its side, size and anchor, a line written before sliding sides still reads as a showing pane, and
 * the anchors follow the tree when the editor-only panes are pruned from a layout.
 */
public class AppStateLayoutTest {

    private static final TabEntry PROJECTS = new TabEntry(TabKind.VIEW, "projects", 0, 0, 0);
    private static final TabEntry EDITOR = new TabEntry(TabKind.EDITOR, "/tmp/A.java", 3, 4, 5);

    @Test
    public void aDocumentThatIsNoFilesEditorKeepsItsSavedStateWhateverItHolds() {
        // The state holds the characters that separate the fields and the tabs of a pane line.
        SavedDocument saved = new SavedDocument("git-diff", "HEAD_VS_INDEX\nfile\n/tmp/a\tb\rc.java");
        PaneLayout pane = PaneLayout.docked(PaneRole.MAIN, List.of(EDITOR, TabEntry.document(saved)), 1);

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertEquals(2, read.tabs().size());
        assertEquals(TabKind.DOCUMENT, read.tabs().get(1).kind());
        assertEquals(saved, read.tabs().get(1).saved());
        // Not the state of a document: an editor, or an id that cannot be read.
        assertNull(EDITOR.saved());
        assertNull(new TabEntry(TabKind.DOCUMENT, "git-diff:not base64!", 0, 0, 0).saved());
        assertNull(new TabEntry(TabKind.DOCUMENT, "no colon", 0, 0, 0).saved());
    }

    @Test
    public void corruptPaneRoleIsIgnored() {
        assertNull(AppState.parsePane("BAD-ROLE\tNaN\tNaN\tNaN\tNaN\t0\tVIEW\rprojects\r0\r0\r0"));
    }

    @Test
    public void minimizedPaneRoundTrips() {
        PaneLayout pane = PaneLayout.docked(PaneRole.DOCKED, List.of(PROJECTS), 0)
                .withMinimized(new Minimized(Side.LEFT, 250, 1, Side.BOTTOM, 0.4));

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertNotNull(read);
        assertTrue(read.isMinimized());
        assertEquals(pane.minimized(), read.minimized());
        assertEquals(pane.tabs(), read.tabs());
        assertEquals(PaneRole.DOCKED, read.role());
    }

    @Test
    public void anchorIntoALeafRoundTrips() {
        PaneLayout pane = PaneLayout.docked(PaneRole.DOCKED, List.of(EDITOR), 0)
                .withMinimized(new Minimized(Side.BOTTOM, 180, 0, null, Double.NaN));

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertNotNull(read);
        assertEquals(Side.BOTTOM, read.minimized().side());
        assertEquals(180, read.minimized().size(), 0.0);
        assertEquals(0, read.minimized().anchorIndex());
        assertNull("an anchor into a leaf has no side", read.minimized().anchorSide());
    }

    @Test
    public void anchorNextToAMinimizedPaneRoundTrips() {
        PaneLayout pane = PaneLayout.docked(PaneRole.DOCKED, List.of(PROJECTS), 0)
                .withMinimized(new Minimized(Side.LEFT, 200, Minimized.NO_ANCHOR, Side.BOTTOM, 0.35, 3));

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertNotNull(read);
        assertEquals(pane.minimized(), read.minimized());
        assertTrue(read.minimized().hasAnchor());
        assertEquals(3, read.minimized().anchorPane());
    }

    @Test
    public void editorKindOfADockedPaneRoundTrips() {
        PaneLayout pane = PaneLayout.docked(PaneRole.DOCKED, List.of(EDITOR), 0).withKind(PaneKind.EDITOR);

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertNotNull(read);
        assertEquals(PaneKind.EDITOR, read.kind());
        assertTrue("the kind is written only when it is not the role's default",
                AppState.serialize(pane).startsWith("DOCKED#EDITOR\t"));
        assertEquals("a docked pane is a view pane unless the layout says otherwise",
                PaneKind.VIEW, AppState.parsePane("DOCKED\tNaN\tNaN\tNaN\tNaN\t0\tVIEW\rprojects\r0\r0\r0").kind());
        assertEquals(PaneKind.EDITOR, PaneLayout.docked(PaneRole.MAIN, List.of(EDITOR), 0).kind());
    }

    @Test
    public void editorKindOfADetachedPaneRoundTrips() {
        PaneLayout pane = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                List.of(EDITOR), 0).withKind(PaneKind.EDITOR);

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertNotNull(read);
        assertEquals(PaneKind.EDITOR, read.kind());
        assertTrue(AppState.serialize(pane).startsWith("DETACHED#EDITOR\t"));
    }

    @Test
    public void detachedFloatingOptionsRoundTripWithStableFormat() {
        PaneLayout.FloatingOptions options = new PaneLayout.FloatingOptions(
                "presentation", WindowDecoration.UNDECORATED, WindowClosePolicy.HIDE, false);
        PaneLayout pane = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                List.of(EDITOR), 0, null, PaneKind.EDITOR, options);

        String serialized = AppState.serialize(pane);

        assertEquals("DETACHED#EDITOR\t100.0\t200.0\t640.0\t480.0\t0\t"
                + "WINDOW_OPTIONS\rpresentation\rUNDECORATED\rHIDE\rfalse\rtrue\t"
                + "EDITOR\r/tmp/A.java\r3\r4\r5", serialized);
        assertEquals(pane, AppState.parsePane(serialized));
        assertTrue(AppState.parsePane(serialized).floatingOptions().visible());
    }

    @Test
    public void hiddenDetachedFloatingOptionsRoundTrip() {
        PaneLayout.FloatingOptions options = new PaneLayout.FloatingOptions(
                "presentation", WindowDecoration.UNDECORATED, WindowClosePolicy.HIDE, true, false);
        PaneLayout pane = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                List.of(EDITOR), 0, null, PaneKind.EDITOR, options);

        String serialized = AppState.serialize(pane);

        assertEquals("DETACHED#EDITOR\t100.0\t200.0\t640.0\t480.0\t0\t"
                + "WINDOW_OPTIONS\rpresentation\rUNDECORATED\rHIDE\rtrue\rfalse\t"
                + "EDITOR\r/tmp/A.java\r3\r4\r5", serialized);
        assertEquals(pane, AppState.parsePane(serialized));
        assertFalse(AppState.parsePane(serialized).floatingOptions().visible());
    }

    @Test
    public void legacyDetachedLayoutHasNoFloatingOptions() {
        PaneLayout read = AppState.parsePane(
                "DETACHED\t100\t200\t640\t480\t0\tVIEW\rprojects\r0\r0\r0");

        assertNotNull(read);
        assertNull(read.floatingOptions());
    }

    @Test
    public void floatingOptionsSurvivePaneCopyHelpers() {
        PaneLayout.FloatingOptions options = new PaneLayout.FloatingOptions(
                "missing-profile", null, WindowClosePolicy.REDOCK, true, false);
        PaneLayout pane = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                List.of(PROJECTS, EDITOR), 0, null, PaneKind.VIEW, options);

        assertFalse(options.visible());
        assertSame(options, pane.withKind(PaneKind.VIEW).floatingOptions());
        assertSame(options, pane.withMinimized(null).floatingOptions());
        assertSame(options, pane.withoutEditors().floatingOptions());
        assertNull(PaneLayout.docked(PaneRole.MAIN, List.of(PROJECTS), 0)
                .withFloatingOptions(options).floatingOptions());
        assertFalse(AppState.serialize(PaneLayout.docked(PaneRole.DOCKED, List.of(PROJECTS), 0))
                .contains("WINDOW_OPTIONS"));
    }

    @Test
    public void malformedFloatingOptionsFallBackWithoutLosingTabs() {
        PaneLayout read = AppState.parsePane("DETACHED\t100\t200\t640\t480\t0\t"
                + "WINDOW_OPTIONS\rbad token\rUNKNOWN\rUNKNOWN\tyes\thidden\tVIEW\rprojects\r0\r0\r0");

        assertNotNull(read);
        assertEquals(List.of(PROJECTS), read.tabs());
        assertNotNull(read.floatingOptions());
        assertNull(read.floatingOptions().profileId());
        assertNull(read.floatingOptions().decoration());
        assertEquals(WindowClosePolicy.CLOSE_CONTENT, read.floatingOptions().closePolicy());
        assertTrue(read.floatingOptions().resizable());
        assertTrue("malformed visibility falls back to shown", read.floatingOptions().visible());

        PaneLayout truncated = AppState.parsePane("DETACHED\t100\t200\t640\t480\t0\t"
                + "WINDOW_OPTIONS\tVIEW\rprojects\r0\r0\r0");
        assertNotNull(truncated);
        assertEquals(List.of(PROJECTS), truncated.tabs());
        assertTrue(truncated.floatingOptions().resizable());
        assertTrue("missing visibility falls back to shown", truncated.floatingOptions().visible());

        PaneLayout beforeVisibility = AppState.parsePane("DETACHED\t100\t200\t640\t480\t0\t"
                + "WINDOW_OPTIONS\rpresentation\rNATIVE\rHIDE\ttrue\tVIEW\rprojects\r0\r0\r0");
        assertNotNull(beforeVisibility);
        assertTrue(beforeVisibility.floatingOptions().visible());
    }

    @Test
    public void legacyDetachedEditorLayoutInfersEditorKind() {
        PaneLayout read = AppState.parsePane(
                "DETACHED\t100\t200\t640\t480\t0\tEDITOR\r/tmp/A.java\r3\r4\r5");

        assertNotNull(read);
        assertEquals(PaneKind.EDITOR, read.kind());
        assertEquals(PaneKind.VIEW, AppState.parsePane(
                "DETACHED\t100\t200\t640\t480\t0\tVIEW\rprojects\r0\r0\r0").kind());
        assertEquals(PaneKind.VIEW, AppState.parsePane(
                "DETACHED\t100\t200\t640\t480\t0\tVIEW\rprojects\r0\r0\r0\tEDITOR\r/tmp/A.java\r3\r4\r5").kind());
    }

    @Test
    public void invalidDetachedBoundsFallBackToFiniteDefaults() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            double[] bounds = AppState.clampBounds(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                    Double.POSITIVE_INFINITY, Double.NaN);

            assertTrue(Double.isFinite(bounds[0]));
            assertTrue(Double.isFinite(bounds[1]));
            assertTrue(bounds[2] > 0 && Double.isFinite(bounds[2]));
            assertTrue(bounds[3] > 0 && Double.isFinite(bounds[3]));
            assertTrue(AppState.isVisibleOnAnyScreen(bounds[0], bounds[1], bounds[2], bounds[3]));

            double[] extreme = AppState.clampBounds(0, 0, Double.MAX_VALUE, Double.MAX_VALUE);
            Rectangle2D union = screenUnion();
            assertTrue(extreme[2] <= union.getWidth());
            assertTrue(extreme[3] <= union.getHeight());
            return null;
        });
    }

    @Test
    public void anchorNextToARowOfPanesRoundTrips() {
        PaneLayout pane = PaneLayout.docked(PaneRole.DOCKED, List.of(PROJECTS), 0)
                .withMinimized(new Minimized(Side.BOTTOM, 180, 2, Side.BOTTOM, 0.35, Minimized.NO_ANCHOR, 1));

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertNotNull(read);
        assertEquals(pane.minimized(), read.minimized());
        assertEquals(1, read.minimized().anchorFar());
        assertEquals("a line without the far leaf reads as anchored to a single pane", Minimized.NO_ANCHOR,
                AppState.parsePane("DOCKED@BOTTOM@180.0@2@BOTTOM@0.35@-1\tNaN\tNaN\tNaN\tNaN\t0\tVIEW\rprojects\r0\r0\r0")
                        .minimized().anchorFar());
    }

    @Test
    public void paneWithoutAnchorRoundTrips() {
        PaneLayout pane = PaneLayout.docked(PaneRole.NAVIGATOR, List.of(PROJECTS), 0)
                .withMinimized(new Minimized(Side.RIGHT, 300, Minimized.NO_ANCHOR, null, Double.NaN));

        PaneLayout read = AppState.parsePane(AppState.serialize(pane));

        assertNotNull(read);
        assertFalse(read.minimized().hasAnchor());
        assertEquals(Side.RIGHT, read.minimized().side());
    }

    @Test
    public void lineWrittenBeforeSlidingSidesReadsAsShowing() {
        PaneLayout read = AppState.parsePane("NAVIGATOR\tNaN\tNaN\tNaN\tNaN\t0\tVIEW\rprojects\r0\r0\r0");

        assertNotNull(read);
        assertFalse(read.isMinimized());
        assertEquals(List.of(PROJECTS), read.tabs());
    }

    @Test
    public void editorAndDetachedPanesNeverReadAsMinimized() {
        PaneLayout main = AppState.parsePane("MAIN@LEFT@200\tNaN\tNaN\tNaN\tNaN\t-1");

        assertNotNull(main);
        assertFalse(main.isMinimized());
    }

    @Test
    public void prunedLayoutRemapsTheAnchorsOfMinimizedPanes() {
        // Leaves: a docked pane of editors only (dropped), the navigator, the editor pane.
        Layout layout = new Layout(List.of(
                PaneLayout.docked(PaneRole.DOCKED, List.of(EDITOR), 0),
                PaneLayout.docked(PaneRole.NAVIGATOR, List.of(PROJECTS), 0),
                PaneLayout.docked(PaneRole.MAIN, List.of(EDITOR), 0),
                PaneLayout.docked(PaneRole.DOCKED, List.of(PROJECTS), 0)
                        .withMinimized(new Minimized(Side.LEFT, 200, 2, Side.LEFT, 0.3)),
                PaneLayout.docked(PaneRole.DOCKED, List.of(PROJECTS), 0)
                        .withMinimized(new Minimized(Side.LEFT, 200, 0, Side.BOTTOM, 0.5)),
                PaneLayout.docked(PaneRole.DOCKED, List.of(PROJECTS), 0)
                        .withMinimized(new Minimized(Side.LEFT, 200, Minimized.NO_ANCHOR, Side.BOTTOM, 0.5, 3))),
                -1, DockTrees.parse("H[0.2000,0.5000](L,P:NAVIGATOR,P:MAIN)"));

        Layout pruned = layout.withoutEditors();

        assertEquals("H[0.3750](P:NAVIGATOR,P:MAIN)", DockTrees.format(pruned.dock()));
        List<PaneLayout> minimized = pruned.panes().stream().filter(PaneLayout::isMinimized).toList();
        assertEquals(3, minimized.size());
        assertEquals("anchored at the editor pane, which moved up one leaf", 1, minimized.get(0).minimized().anchorIndex());
        assertEquals(Side.LEFT, minimized.get(0).minimized().anchorSide());
        assertFalse("anchored at the dropped leaf", minimized.get(1).minimized().hasAnchor());
        assertEquals("anchored next to the first minimized pane, which moved up one pane", 2,
                minimized.get(2).minimized().anchorPane());
        assertEquals(2, pruned.dockedPanes().size());
    }

    private static Rectangle2D screenUnion() {
        Rectangle2D union = null;
        for (Screen screen : Screen.getScreens()) {
            Rectangle2D bounds = screen.getVisualBounds();
            if (union == null) {
                union = bounds;
            } else {
                double minX = Math.min(union.getMinX(), bounds.getMinX());
                double minY = Math.min(union.getMinY(), bounds.getMinY());
                double maxX = Math.max(union.getMaxX(), bounds.getMaxX());
                double maxY = Math.max(union.getMaxY(), bounds.getMaxY());
                union = new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
            }
        }
        return union == null ? Screen.getPrimary().getVisualBounds() : union;
    }
}
