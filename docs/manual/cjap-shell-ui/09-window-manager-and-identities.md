<!--

    Licensed to the Apache Software Foundation (ASF) under one
    or more contributor license agreements.  See the NOTICE file
    distributed with this work for additional information
    regarding copyright ownership.  The ASF licenses this file
    to you under the Apache License, Version 2.0 (the
    "License"); you may not use this file except in compliance
    with the License.  You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.

-->
# 9. WindowManager and identities

**Baseline:** `9146a8487d` (C3-5q).
**Audience:** product code that locates, selects, moves, attaches, or closes docked content.

## 9.1 Status at a glance

| Area | Status | Baseline behavior |
|---|---|---|
| Public `WindowManager` over `ContentId`/`DockGroupId` | **Implemented** | Groups, primary lookup, `groupOf`, select, move, `moveGroup`, attach, close, requests, floating, redocking, custom windows, enumeration, undo/redo exist. |
| `DefaultWindowManager` | **Implemented**, internally | The implementation is package-private and translates handles to internal tab-pane operations. |
| Stable ids for live panes | **Implemented** | Permanent roles have role-derived ids; docked/detached panes have unique sequenced ids; restored detached panes keep a usable persisted `GROUP_ID`. |
| Generic content lookup | **Partial** | Only `ViewContent`, `EditorContent`, and the `nbfx:view.*` convention resolve to tabs. Arbitrary open `Content` does not. |
| `WindowClosePolicy` and floating close dispatch | **Implemented** | `HIDE`, `REDOCK`, and `CLOSE_CONTENT` are dispatched by floating handles and native close requests. |
| Custom-window close dispatch | **Implemented** | `HIDE` and `CLOSE_CONTENT` work; `REDOCK` is rejected by contract for custom windows. |
| `DockWindow.show()` activation | **Implemented** | Main, floating, and custom handles show, bring to front, and request focus through `WindowActivation`. |
| Focus tracking (`FocusController`/`ActiveWindowContext`) | **Implemented** internally | Stage focus selects the window, pane selection selects the group, and MAIN is the fallback. The full three-fact focus model is partial. |
| Programmatic move/attach/dock/float/redock undo/redo | **Implemented** | Bounded per-gesture edits, selection restoration, redo re-execution, and history invalidation when no inverse exists. |
| `moveGroup` one-gesture semantics | **Implemented** | All source tabs move as one edit; `GroupMoveResult` distinguishes moved, unavailable identity and rejected lifecycle. |
| Effective secondary-window profiles/options | **Implemented** | FLOATING/CUSTOM options resolve through `WindowChromeProfiles` before first show; restored windows use the same path. |
| Window close/hide/cycle commands | **Implemented** | Active detached/custom window close/hide; MAIN-first wrapping Next/Previous Window. |
| Group enumeration as a pure logical-area model | **Partial** | Enumeration includes all tracked panes, including transient/minimized/slide state, not only pure `DockGroupSpec`s. |
| Public tab/pane-handle operations | **Legacy** | `Tab` and `WindowPaneHost` remain in the platform, but are not `WindowManager` operation handles. |
| Target `DockController`, `api.docking` contracts, and complete cross-window identity routing | **Target only** | Docking request types still live in `api.shell`; no `api.docking` module exists in this baseline. |

Start with [layout and composition](08-layout-and-window-composition.md) if you need to understand where groups come from. Request validation and policies are in [chapter 10](10-docking-requests-and-policies.md); physical split/relocate behavior is in [chapter 11](11-docking-operations-and-pane-behavior.md).

## 9.2 Current public surface

Source: [`WindowManager.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowManager.java).

```java
public interface WindowManager {
    List<DockGroupId> groups();
    Optional<DockGroupId> primary(PaneRole role);
    Optional<DockGroupId> groupOf(ContentId content);

    void select(ContentId content);
    void move(ContentId content, DockGroupId target, int index);
    void moveGroup(DockGroupId source, DockGroupId target, int index);
    void attach(ContentId content, DockGroupId group, int index);
    void closeGroup(DockGroupId group);

    DockDecision canDock(DockRequest request);
    DockResult dock(DockRequest request);

    DockWindow floatContent(ContentId content, WindowOptions options);
    DockWindow floatGroup(DockGroupId group, WindowOptions options);
    DockWindow createCustomWindow(WindowId id, WindowOptions options,
                                  WindowContent content);
    DockResult redock(DockWindow window, DockRequest request);

    boolean canUndo();
    void undo();
    boolean canRedo();
    void redo();

    List<DockWindow> windows();
}
```

All scene/window-changing methods must run on the JavaFX Application Thread. `groups()` and
`windows()` return immutable snapshots. `primary(null)` returns empty. Unknown ids are ignored by
select/move/moveGroup/attach/closeGroup; request-based methods instead return a rejected
decision/result.

`ShellApplication` creates one manager over its per-shell `DefaultContentManager`, global
`DockPolicy` lookup, shell snapshot supplier, `AppState`, content-hint lookup and the internal
`FocusController`. The manager is published in the shell lookup and reachable through
`ShellWindow.windowManager()`. Effective secondary-window options are resolved through
`WindowChromeProfiles` once at creation; restored windows use the same path.

## 9.3 Identity model

```mermaid
flowchart LR
    C[ContentId] --> CM[per-shell ContentManager]
    CM --> A[ViewContent / EditorContent adapter]
    A --> T[internal Tab]
    T --> P[NbfxTabPane]
    P --> G[DockGroupId]
    R[PaneRole] --> PR[primary role lookup]
    PR --> P
    P --> W[FloatingWindow]
    W --> WI[WindowId]
```

### 9.3.1 `ContentId`

Source: [`ContentId.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentId.java).

```java
public record ContentId(String namespace, String name) {
    public static ContentId of(String value);
    public String value();
}
```

Ids use `namespace:name`, with the same part grammar as other typed ids. They identify open content, not tabs or files. Two document clones may have different content ids even when they share a file.

Important adapter conventions:

- `ViewContent.id()` is `nbfx:view.<sanitized-view-id>`. Characters outside `[A-Za-z0-9._-]` become `-`.
- `EditorContent` assigns `nbfx:editor.<sanitized-path>-<sequence>` per document instance. The sequence distinguishes clones and untitled documents.
- The manager's fallback scanner also recognizes any `ContentId` whose value starts with `nbfx:view.`, even if the open content is not a `ViewContent`.

Sources: [`ViewContent.java`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/views/ViewContent.java), [`EditorContent.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorContent.java).

### 9.3.2 `DockGroupId`

Source: [`DockGroupId.java`](../../../nbfx-platform/nbfx.api.layout/src/org/netbeans/api/nbfx/layout/DockGroupId.java).

```java
public record DockGroupId(String namespace, String name) {
    public static DockGroupId of(String value);
    public String value();
}
```

Every `NbfxTabPane` receives its group id at construction. Source: [`NbfxTabPane.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java).

| Live pane role | Assigned group id | Stability |
|---|---|---|
| `MAIN` | `nbfx:main` | Stable for the pane/session. |
| `NAVIGATOR` | `nbfx:navigator` | Stable for the pane/session. |
| Other permanent product role | `nbfx:<lowercase-sanitized-role>` | Stable while that pane object lives. |
| `DOCKED` | `nbfx:docked.<N>` | Unique for new panes; `N` comes from a process-local atomic sequence. |
| `DETACHED` | `nbfx:detached.<N>` | Unique for new panes; a restored pane keeps its persisted `GROUP_ID` when usable, otherwise it allocates a fresh sequence. |
| `SLIDE` | `nbfx:slide` | Identifies the transient slide-panel pane. |

Sanitization lowercases the role and replaces characters outside `[a-z0-9._-]` with `-`. New
`DOCKED`/`DETACHED` sequences are process-local, but a restored detached pane persists its
`DockGroupId` in the layout sidecar `GROUP_ID` field and reserves it before startup shaping. The
first usable saved id wins; duplicate/live-colliding or malformed ids receive a fresh sequence.
Do not construct a guessed `nbfx:docked.N`; obtain it from `groups()`, `groupOf()`, a request result,
or a window handle.

A group id belongs to a pane, not to an area declaration. Moving the last tab out of a docked pane can remove that pane and its group. Floating one tab creates a new `DETACHED` group; floating a whole group preserves its existing group id.

### 9.3.3 `WindowId` is separate

`DockWindow.id()` is a `WindowId`, not a `DockGroupId`. Main uses `nbfx:window.main`; floating handles derive `nbfx:window.<group-name>`; custom windows use the caller's stable namespaced id. See [main, custom, and multiwindow handles](13-main-custom-and-multiwindow-handles.md).

## 9.4 Lookup algorithms and actual ordering

### 9.4.1 `groups()`

Implementation:

```java
return NbfxTabPane.panesByRole().stream()
        .filter(NbfxTabPane.class::isInstance)
        .map(NbfxTabPane::groupId)
        .toList();
```

`panesByRole()` builds the list in this order:

1. Current `DockArea.leaves()` in depth-first tree order.
2. Registered permanent panes not already present, in resolved-composition declaration order (includes hidden/minimized permanent panes).
3. Every remaining tracked `NbfxTabPane`, in creation order (includes minimized docked panes, detached panes, the slide pane, and test/legacy panes not attached to the area).

Consequences:

- The result is broader than “visible groups” and broader than a pure `LayoutSpec.groups()` catalog.
- A hidden empty permanent pane may still have a group id.
- A minimized pane remains enumerated.
- The transient `SLIDE` pane is tracked and can appear.
- Detached panes are included, but the list is not grouped by `DockWindow`; it is pane enumeration order.

### 9.4.2 `primary(PaneRole role)`

The implementation asks `NbfxTabPane.paneWithRole(role)`, which scans tracked panes in creation order and returns the first matching live role. It then returns that pane's group id.

This is a role lookup, not a geometry lookup. For unique permanent roles it is deterministic. For repeated runtime roles such as `DOCKED`, `DETACHED`, or `SLIDE`, “first” is an implementation-order choice; use an explicit `DockGroupId` when you mean a particular pane.

### 9.4.3 `groupOf(ContentId content)` and `findTab`

`groupOf` resolves a tab, reads `Tab.getTabPane()`, and returns the group id only when that pane is an `NbfxTabPane`.

`findTab` uses the per-shell `ContentManager` first:

1. Null content id → empty.
2. Content not open in the manager → empty.
3. Open `ViewContent` → `NbfxTabPane.findViewTab(view.getId())`.
4. Open `EditorContent` → `NbfxTabPane.findTab(document)` by document object identity.
5. Otherwise, if `contentId.value()` starts with `nbfx:view.`, scan for that view id.
6. Otherwise → empty.

View scans search every tracked pane and return the first tab with the matching view id. Editor scans compare the associated `EditorDocument` instance.

### 9.4.4 Content lookup limitations

These are real baseline constraints, not suggested future extensions:

- An arbitrary `Content` implementation can be open in `ContentManager` and still be invisible to `WindowManager`, because there is no generic tab/content association.
- `ViewContent` identity sanitization can collapse two different raw view ids to the same `ContentId`; `DefaultContentManager` then keeps the first open content.
- If legacy code creates duplicate tabs with one view id, the first tracked tab wins; `groupOf` cannot distinguish them.
- While a minimized tab is on loan to the sliding panel, its `Tab.getTabPane()` is the `SLIDE` pane, so `groupOf` reports `nbfx:slide`. `SlidingArea.groupOf(tab)` retains the logical minimized-group relationship, but that is not the public manager API.
- A content id that is open but whose tab was never created is treated as not docked.
- `WindowManager.attach` does not create a tab for open content. It only moves an already resolvable tab.

For reliable integration, use the provided view/editor paths or obtain a handle from an operation result rather than synthesizing ids.

## 9.5 Select, move, group move, attach, and close

### 9.5.1 `select`

```java
findTab(content).ifPresent(NbfxTabPane::selectTabAndMoveToFront);
```

Selection does more than change a tab index:

- If the target pane is minimized, the tab slides in.
- If the pane is set aside by maximize, maximize is restored.
- The tab is selected and its stage is brought to front.
- Focus is requested on the selected content; editor focus goes through the document, other focusable content directly. Focus requests are queued with `Platform.runLater`.
- A null/unknown/undocked content id is ignored.

The shell now has an internal `FocusController`, but `select` does not drive it directly: real
stage focus selects the active window, and the component pane's selection/click/activation selects
the active group. Products observe those values through the public `ActiveWindowContext` service.
Keyboard focus remains the JavaFX focus owner, and the selected editor/view remains the content
published through `ActiveComponentContext`; the complete three-fact model is still partial.

### 9.5.2 `move`

```java
void move(ContentId content, DockGroupId target, int index);
```

Algorithm:

1. Resolve the source tab and target pane; if either is absent, return.
2. Record whether the tab was selected and its source location.
3. Remove the tab from its current pane, if any.
4. Insert it at `Math.clamp(index, 0, target.getTabs().size())`.
5. If it was selected, select it in the target **without activation**; an unselected tab leaves the
   target's current selection alone.
6. Reinstall drag handlers and record one undo edit.

`move` deliberately does **not** front the window. A negative index means zero, not append. An index
beyond the end appends. The content instance and tab identity are preserved. Because the same `Tab`
and `Content` instance move, the content lookup is unchanged; only its group/index/selection state
changes.

Undo moves the tab back to the recorded group/index and re-selects it when it was selected; redo
re-applies the target move and target selection. Undo/redo may reveal the content's window (unlike
the move itself), because `select(ContentId)` is used to restore selection.

### 9.5.3 `moveGroup`

```java
void moveGroup(DockGroupId source, DockGroupId target, int index);
```

1. Resolve source and target panes. A missing pane or same-pane move is unavailable (`UNAVAILABLE`).
2. Capture every source tab in logical order. An empty group or a tab without a stable
   `ContentId` is unavailable and the layout is not mutated.
3. Capture the source's undo state: docked/minimized/floating/root-only, anchor, stage geometry,
   options, sliding side/size and the selected/lent tab.
4. Move all tabs to the target as one gesture, preserving source order.
5. Clear redo and record one edit:
   - a permanent source records per-content source locations;
   - a non-permanent source records a custom inverse that can recreate/re-register the pane or
     restore a minimized/floating/root-only source.
6. Return `MOVED`, `UNAVAILABLE` (no stable identity) or `REJECTED` (source lifecycle cannot be
   safely restored); rejection never falls back to an unrecorded mutation.

`GroupMoveResult` is package-internal (used by keyboard/context gestures), not a public
`WindowManager` return type. `WindowManager.moveGroup` discards the result, so programmatic callers
cannot synchronously distinguish the three cases.

### 9.5.4 `attach`

```java
void attach(ContentId content, DockGroupId group, int index);
```

Algorithm:

1. Resolve the existing tab and target pane; if either is absent, return.
2. If `index < 0` or `index >= target.getTabs().size()`, append through `attachTab`.
3. Otherwise move to the clamped index, then select and front.
4. `attachTab` also selects/fronts, so both branches activate the content.

Unlike `move`, `attach` is an activation-oriented operation. It is not a content factory and cannot make an unresolved open `Content` dockable.

### 9.5.5 `closeGroup`

```java
void closeGroup(DockGroupId group);
```

Unknown groups are ignored. `closeGroup` is a lifecycle operation, not a UI action: it does **not**
consult `ViewAreaCapability.CLOSABLE`. The capability only hides/disables the menu/header affordance;
an explicit programmatic `closeGroup` still attempts the normal close. A known group delegates to
the same `TabContextMenu.closeGroup` path used by the pointer context menu:

1. Snapshot the group's tabs.
2. Partition them into editor documents and view tabs.
3. Confirm all dirty editors once through `DocumentCloser.closeDocuments`.
4. If the user cancels or a save fails, close **none** of the group's views either.
5. If confirmed, close the editor documents and then remove/view-close the view tabs.
6. Pane emptiness listeners remove empty docked panes, hide eligible empty permanent panes, or leave the main pane empty.

View tab removal is deferred with `Platform.runLater`; editor closing uses the editor content-manager/context path. `closeGroup` returns no veto/result, so callers cannot synchronously distinguish “unknown,” “cancelled,” and “closed” from its return value.

For a single tab, plain pointer close uses the same document confirmation for editors and direct close for views. Shift+close invokes close-all; Alt/Option+close invokes close-other for editor tabs. See [pane behavior](11-docking-operations-and-pane-behavior.md).

### 9.5.6 `DockWindow.show()` and close-policy dispatch

Sources: [`WindowClosePolicy.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

`DockWindow.show()` now calls `WindowActivation.show(stage)`, which performs `stage.show()`,
`stage.toFront()`, and `stage.requestFocus()`. A closed floating/custom handle still throws
`IllegalStateException` when shown again.

`WindowOptions.closePolicy()` controls what `DockWindow.close()` and the native close request do:

| Policy | Floating window | Custom window |
|---|---|---|
| `HIDE` | Hides the stage; handle, pane, tabs, and content stay live/managed and can be shown or redocked later. | Hides the stage; handle and content stay live/managed. |
| `REDOCK` | Moves tabs to their live home pane or main fallback, releases floating chrome, unregisters detached/docked pane identity, and selects the previously selected tab. | Rejected by `createCustomWindow` with `IllegalArgumentException`. |
| `CLOSE_CONTENT` | Runs the normal floating-pane editor/view close lifecycle, including existing close confirmation behavior. | Calls `WindowContent.close()`, removes the handle, and closes the stage. |

For floating native close requests, `HIDE` and `REDOCK` are consumed and dispatched by the handle;
`CLOSE_CONTENT` follows the normal close path. Custom native close requests consume/hide for
`HIDE`; otherwise they dispose the custom content host.

The eleven-argument `WindowOptions` compatibility constructor defaults to `CLOSE_CONTENT`, and the
built-in floating options use it. The target's default floating `REDOCK` policy is therefore not
the current default.

Close policy is behavior, not content ownership. `HIDE` and `REDOCK` preserve content and do not
call its close/dispose lifecycle. `CLOSE_CONTENT` enters that lifecycle; generic content remains
owned by `DefaultContentManager`, while a custom window invokes its `WindowContent.close()` host
cleanup directly. Placement operations such as move, attach, float, and explicit `redock` still do
not close content.

### 9.5.7 Window close, hide and cycling commands

The shell registers these `ActionIds` as Window-menu commands with keyboard equivalents:

| Command | Shortcut | Behavior |
|---|---|---|
| `CLOSE_WINDOW` | Shortcut+Shift+F4 | Closes the active **detached or custom** window through its configured close policy. Disabled for MAIN. |
| `HIDE_WINDOW` | Shortcut+Shift+H | Hides the active detached/custom window without closing its content. Disabled for MAIN. |
| `NEXT_WINDOW` | Shortcut+Alt+Period | Shows the next window in `ActiveWindowContext.openWindows()`, wrapping around. Disabled with fewer than two windows. |
| `PREVIOUS_WINDOW` | Shortcut+Alt+Comma | Shows the previous window, wrapping around. Disabled with fewer than two windows. |
| `MAXIMIZE_PANE` | Shortcut+Shift+M | Toggles the focused pane; gated by `MAXIMIZABLE`. |
| `MINIMIZE_PANE` | Shortcut+Shift+Minus | Minimizes the focused group to its sliding side; gated by `MINIMIZABLE`. |
| `RESTORE_MINIMIZED` | Shortcut+Shift+U | Restores user-minimized groups last-minimized first; disabled when none exist. |

Close/hide resolve the active id from `ActiveWindowContext`, find the matching non-MAIN
`DockWindow`, and call `close()`/`hide()`. Cycle commands copy the read-only MAIN-first
`openWindows()` list, compute `floorMod(index + step, size)`, and call `DockWindow.show()` on the
chosen handle. The list is updated as detached/custom windows appear, are restored/adopted, or
close; hiding a window keeps it live and therefore keeps it in the list. The active id is updated by real
stage focus, so a command always targets the window the user last focused, not a snapshot-time guess.

`DockWindow.show()` activation is show + toFront + requestFocus through `WindowActivation`; a closed
handle still throws `IllegalStateException` if shown again.

### 9.5.8 Effective profiles and custom-window errors

`floatContent`, `floatGroup` and `createCustomWindow` resolve `WindowOptions` once, before mutating
or showing a stage, through `WindowChromeProfiles.effective(...)`. The adapter applies the same
rules as MAIN: explicit profile, content/group hint, product policy and discovered profiles. It
returns a new `WindowOptions` with the selected profile and effective decoration. The handle retains
that object and reports its profile through `WindowState.profileId()`. An already-floating handle
does not re-resolve or re-style; restored detached/custom windows use the same pre-show callback.
`DetachedWindowChrome` installs minimal drag/close/conditional-resize chrome for undecorated
**FLOATING** windows only. An undecorated custom window gets the stage style without installed
chrome.

`createCustomWindow` rejects with `IllegalArgumentException`:

- a null id/options/content;
- a non-`CUSTOM` kind;
- `WindowClosePolicy.REDOCK` (custom windows cannot redock);
- an id that already has a live custom window; and
- a content root that is already attached to a scene or parent.

`CustomWindowRestoration` itself rejects a non-`CUSTOM` kind or `REDOCK`. Restore does not throw to
the caller for a single bad window: it skips a duplicated live id, skips a window with no provider or
ambiguous providers (retaining it as unresolved), logs invalid session entries and falls back to the
sidecar, and closes the provider's content/stage if a later restore step fails. A malformed custom
`REDOCK` value is replaced by the sidecar/product default rather than applied.

## 9.6 Undo, redo and gesture semantics

```mermaid
flowchart LR
    G["successful reversible gesture"] --> P["push one undo edit<br/>clear redo"]
    P --> U["undo()<br/>apply undo, push redo"]
    U --> R["redo()<br/>re-execute, push undo"]
    R --> U
    U --> P
    X["structural edit without inverse<br/>or closeGroup"] --> C["clear undo and redo"]
```

Rules:

- History is bounded to 100 edits and lives in memory only; restart loses it.
- A new recorded edit clears redo.
- `canUndo()`/`canRedo()` also discard edits whose applicability predicate is now false, so a
  closed/missing target does not leave an impossible action enabled.
- `undo()` moves each recorded content back to its source location, then re-selects the recorded
  content when it was selected. `redo()` re-executes the captured redo action and selects the
  recorded target content when applicable.
- Split/edge redo re-executes the request so a removed target group can be recreated. Group moves
  capture the source pane/tab membership and can recreate/re-register a disposed source.
- Moving selected content keeps it selected in the target (and redo); moving an unselected tab
  leaves the target's current selection. Undo symmetrically restores source selection.
- Genuine single-pane relocations, whole-group float/redock with an incomplete inverse, custom
  window create/close and `closeGroup` clear history rather than recording a partial edit.
- `closeGroup` clears both stacks after the normal close lifecycle confirms. It is not itself undoable.

Keyboard and context-menu gestures route through the same manager when identity is available:
keyboard tab moves record one edit per Enter gesture, keyboard pane joins use `moveGroup`, and
pointer tab joins/splits/detaches record the corresponding manager edit. A policy rejection is
authoritative and never falls back to an unrecorded direct mutation. Runtimes without a manager keep
the direct layout path.

## 9.7 Example: use handles, not tabs

```java
// Runs on the JavaFX Application Thread.
ShellWindow shell = context.window();
WindowManager windows = shell.windowManager();
ViewManager views = context.lookup().lookup(ViewManager.class);

views.show(myView); // creates/selects the view through the normal view lifecycle
ContentId id = new ViewContent(myView).id();
DockGroupId navigator = windows.primary(PaneRole.NAVIGATOR).orElseThrow();

windows.move(id, navigator, 0); // reorder without activation
windows.select(id);            // activate and front

Optional<DockGroupId> current = windows.groupOf(id);
windows.attach(id, navigator, -1); // append and activate

// Later, if closing the entire navigator group is intended:
windows.closeGroup(navigator);
```

Use `org.netbeans.api.nbfx.shell.PaneRole` here, not the pure layout role with the same simple name. If the view is already open, `ViewManager.show` selects its existing tab rather than creating a duplicate.

## 9.8 Ownership, threading, and failure rules

- `WindowManager` does not own content close/dispose. Moving, attaching, selecting, floating, and explicit redocking change placement only.
- `DefaultContentManager` owns open content and calls `Content.close()` then `Content.dispose()` when its own close operation succeeds.
- `closeGroup` intentionally enters the normal editor/view close lifecycle; it is not a mere detach and it does not consult `CLOSABLE`.
- `WindowClosePolicy.HIDE` and `REDOCK` preserve content; `CLOSE_CONTENT` enters the normal close lifecycle. Custom `REDOCK` is invalid, and custom `CLOSE_CONTENT` calls `WindowContent.close()` directly.
- Manager collections are snapshots. Holding a `DockGroupId` does not keep the pane alive; later operations can report it missing.
- The content manager is per-shell, but pane tracking and the active `Docking` area are still process-wide. Two concurrent managers are not fully isolated from each other's panes.
- Undo history is manager-local, bounded to 100, non-persistent and not shared across managers. A second manager does not see the first manager's edits.
- Effective profile/decoration is resolved once at creation; later product-policy changes do not re-style an existing window.
- No method enforces FX-thread affinity at runtime. Calling mutation methods from a background thread violates the contract and can corrupt scene state or throw JavaFX errors.
- Policy exceptions during `canDock`/`dock` are not caught or converted to reason keys.
- Null handling differs by method: `primary(null)` is empty; move/moveGroup/attach with unresolved handles are no-ops; request/window methods have the explicit errors documented in chapters 10, 12, and 13.

## 9.9 Tests and source map

- [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java) — all algorithms in this chapter, including undo/redo, `moveGroup`, effective profiles, capability-independent close and custom restore.
- [`NbfxTabPane.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java) — group assignment/reservation, tracked-pane order, tab lookup, move/select/close, slide lending, capability checks.
- [`FocusController.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java) and [`ActiveWindowContextService.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveWindowContextService.java) — active window/group publication and MAIN fallback.
- [`PaneCapabilities.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilities.java) — live capability resolution.
- [`WindowChromeProfiles.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfiles.java) — effective secondary-window options.
- [`WindowManagerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java) — group/content operations, unique docked ids, normal close lifecycle, policies, relative placement, split/edge, float/redock, main-first enumeration, selection-preserving move, and floating `HIDE`/`REDOCK` close behavior.
- [`DockUndoTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java) — move/attach/dock/float/redock/group-move undo/redo, selection, one-gesture group moves, root-only/minimized/floating sources, policy rejection, disallowed identities and history invalidation.
- [`FocusControllerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java) — MAIN start, focus follow/fallback, group clear, publish order.
- [`PaneCapabilitiesTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java) — defaults/declared/empty/null behavior.
- [`WindowChromeProfilesTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfilesTest.java) — neutral/explicit/hint/policy precedence and ambiguous configuration failures.
- [`ShellCommandsProviderTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java) — close-window enablement, shortcut presence, MAIN-first read-only window list and wrapping cycling.
- [`CustomWindowTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java) — custom close/hide/re-show, `HIDE` policy, `REDOCK` rejection, remembered bounds, provider restore and option merge.
- [`WindowActivationTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java) — show brings the stage to front.
- [`DockWindowContractTest.java`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockWindowContractTest.java) — window-id, opaque content-state, and compatibility-constructor `CLOSE_CONTENT` default.
- [`DefaultContentManager.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManager.java) and [`DefaultContentManagerTest.java`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManagerTest.java) — open-content ownership.

## 9.10 Current versus target

The target keeps `WindowManager` as the public operation surface but places docking contracts in
`api.docking`, introduces an internal controller, and guarantees content/group routing independent
of tab implementation. This baseline has the public handle surface, a working adapter, bounded
undo/redo, selection-preserving moves and one-gesture group moves, but content lookup is still
coupled to `ViewContent`/`EditorContent` and internal tabs.

The target also separates logical areas, physical groups, and runtime window states. Here, live
`PaneRole` still contains `DOCKED`/`DETACHED`/`SLIDE`, and `groups()` exposes tracked panes rather
than a declarative group registry. Individual `WindowClosePolicy` dispatch, Close/Hide Window,
MAIN-first cycling, `FocusController`/`ActiveWindowContext` and live pane capabilities now exist.
Owner-window policy propagation, a unified multi-window close state machine, the complete
three-fact focus model, and persisted undo history remain target-only. See
[current-to-target migration](27-current-to-target-migration.md).
