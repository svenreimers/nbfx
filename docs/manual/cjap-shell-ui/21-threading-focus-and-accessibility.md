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
# 21. Threading, focus, and accessibility

The baseline has a clear FX-thread rule, a few deliberate headless/persistence exceptions, a
package-private `FocusController`, and the public read-only `ActiveWindowContext`. Together with the
active-component bridge they implement most of the current logical-selection policy; the target
three-fact model, overlay precedence and a public per-window controller remain partial.

Navigation: [previous: drag and drop](20-drag-and-drop.md) ·
[next: product integration recipes](22-product-integration-recipes.md) · [manual home](README.md)

## 21.1 Current status

| Area | Status | Baseline behavior |
|---|---|---|
| JavaFX scene/window mutation on the FX Application Thread | **Implemented** | Shell startup, frame/region lifecycle, docking, view, contribution, focus and session capture paths are FX-owned. |
| `DefaultContentManager` usable headlessly from any thread | **Implemented** | Lock-based (`Object lock`, not synchronized methods); JavaFX properties updated outside lock; live-shell callers still use FX. |
| `ContentStateStore` persistence independent of JavaFX nodes | **Implemented** | Synchronized preferences access; still not wired into generic shell persistence. |
| `AppState.save()` from a JVM shutdown hook | **Implemented** | Uses volatile snapshots, an atomic once guard, and preferences flush. |
| Normal shutdown cleanup off the FX thread | **Implemented** | `requestQuit` runs coordinator cleanup asynchronously with a 30-second timeout. |
| Last-resort shutdown cleanup | **Legacy** | `stop()` invokes it synchronously on FX when normal quit was bypassed. |
| Public active-window/group observation (`ActiveWindowContext`) | **Implemented** | Global service exposes `activeWindow()`, `activeGroup()` and read-only `openWindows()`; package-private service also tracks showing-only subset for cycling. Updates on FX. |
| `FocusController` policy | **Implemented, package-private** | Tracks real stage focus, active group's owning window retention, `paneFocused(group, window)`, MAIN fallback, and open/showing window lists; publishes through `ActiveWindowContext`. No public controller API. |
| Active content selection synchronization | **Implemented** | Active-pane bridge publishes `ActiveComponent` and calls generic `ContentManager.activate(contentIdForTab(selected))`. |
| View focus target and one speaking pane per window | **Implemented** | `focusDocument` targets preferred view controls (`TreeView`/`TableView`/`TreeTableView`/`ListView`/`TextArea`, else first focusable); window re-focus lets only one pane per scene speak, preserving focus owner/toolbar fields. |
| Active view/editor/custom action-context bridge | **Implemented** | `ShellApplication` publishes editor/view selections from `NbfxTabPane`; a focused custom window publishes `ActiveComponent.LookupComponent`. |
| Global action context carries active window/group | **Implemented** | `NbfxGlobalContextProvider` adds `WindowId` and `DockGroupId` to the active component lookup and republishes on focus changes. |
| Window and pane keyboard commands | **Implemented** | Maximize/Minimize Pane use pane capabilities; Restore Minimized uses minimized availability and Alt+U; Close/Hide/Next/Previous/Close Other Windows use active/open/showing-window state and unique shortcuts. |
| Focus restoration after close/hide/minimize/slide/undo, split half memory, deiconify | **Implemented/Partial** | Focus moves to surviving content-bearing pane, MAIN, restored minimized group or undone selection; split remembers keyboard half; `WindowActivation.show` deiconifies iconified stages; not every platform/window-manager path has direct coverage. |
| Separate OS activation, logical selection, and keyboard focus | **Partial** | `FocusController` separates active window/group from content selection, but stage focus, tab selection and scene focus owner remain three cooperating sources; no public three-fact model. |
| Per-window focus scope and deterministic multiwindow restoration | **Partial** | Active window/group are now observable, but the shell, `NbfxTabPane` registries and several services remain one-per-JVM; restoration is heuristic. |
| Shell region roles/names and external drop announcements | **Implemented** | Hard-coded English region labels; menu/toolbar roles; accessible text/help notifications. |
| Complete tab/split/float/empty-state accessibility | **Partial** | Multiview buttons are radio-role/focus-visible, toolbar overflow hides out-of-room bars from keyboard/mouse, theme contrast/table/spinner/scrollbar hardening is tested; no comprehensive shell audit. |
| RTL mirroring of logical placement/drop affordances | **Target only** | Logical `START`/`END` values exist; no shell code reads node orientation or mirrors sides. |
| High-contrast support | **Partial** | A selectable bundled `high-contrast` theme exists; no automatic OS high-contrast policy or validated fallback. |
| Reduced-motion support | **Target only** | No reduced-motion setting; slide fade/delays remain, although tab open/close animations are disabled. |

## 21.2 FX-thread rule and enforcement points

The practical rule is: **create or mutate JavaFX nodes, scenes, windows, controls, focus, or FX
properties on the JavaFX Application Thread.** Background work may prepare immutable data and must
hand results back with `Platform.runLater`.

| Operation | Current rule/enforcement |
|---|---|
| `ShellApplication.start`/`stop` | JavaFX `Application` lifecycle; FX thread. |
| `ShellProvider.create(ShellContext, ShellChromeProfile)` | Called on FX after runtime services are published. |
| `ShellFrame.setDockRoot` / `DefaultShellFrame.close` | Explicit `Platform.isFxApplicationThread()` check; throws `IllegalStateException` off FX. |
| `ShellRegionHost.mount/update/dispose` | Explicit FX check with message `Shell region lifecycle requires the JavaFX Application Thread`. The public `ShellRegionHost` interface has no `close()`. `DefaultShellRegionHost` implements `ShellRegionHost` and `AutoCloseable`; its `close()` is also FX-checked with the same message (`regions()` is metadata-only). |
| `ShellContribution.create/dispose` | Contract requires FX; host calls them on FX. |
| `WindowManager` operations that change the scene graph | API documents FX requirement; implementation does not marshal or consistently pre-check. Undo/redo, move selection and focus fallbacks run on the caller's FX thread. |
| `DockWindow.show` / window commands | Calls `WindowActivation.show` on FX: if iconified, `setIconified(false)` (deiconify), then `show`, `toFront`, then `requestFocus`. Next/Previous Window cycle only currently showing windows (MAIN always counts while showing) and show the target handle; OS activation remains best effort. |
| `FocusController` / `ActiveWindowContext` | Package-private controller mutates JavaFX properties and global service publishes them on FX; window focus/unavailable, pane focus with owning window, open/showing window lists, and reset callbacks are expected there. |
| `ViewManager.show/hide` | FX requirement; tab creation/removal and focus are immediate or `Platform.runLater` deferred. |
| `Command.run` | API contract says FX. Long work must be moved to a worker by the command. |
| Tab drag/drop, `TabMover`, accessible announcements | JavaFX event/filter paths; FX. |
| `EditorDocument.requestFocus` and view-node focus | Deferred with `Platform.runLater` by `NbfxTabPane.focusDocument`; view roots resolve to `keyboardTargetOf` (preferred content control or first focusable) before requesting focus. |
| Programmatic status elements | `StatusElementSupport.runOnFxThread` executes immediately on FX, otherwise queues. |

There is no universal shell dispatcher. Calling a scene-mutating API from a worker is not made safe by
the API's existence; products must dispatch explicitly.

## 21.3 Headless and persistence exceptions

### `DefaultContentManager`

The implementation uses a private `Object lock` (not `synchronized` methods) around the
`LinkedHashMap<ContentId, Content>` open set and active-value decisions, so a headless unit test can
use one manager from any thread without starting JavaFX. JavaFX property updates (`active.set(...)`)
are performed outside the lock after map mutation. `activeContent()` exposes a read-only JavaFX
value; the manager does not ensure property listeners run on FX. `open`/`close`/`find`/`openContent`
plus `activate(ContentId)` (null clears active) are covered in chapter 19.

Use the exception for headless model tests, not as permission to mutate live content nodes or observe
FX properties from workers. In a running shell, call the manager on FX.

### `ContentStateStore`

`ContentStateStore` synchronizes save/load/loadAll/remove/clear and contains no scene-graph access. It
uses `java.util.prefs.Preferences`, SHA-256, and Base64. It can run off FX, but it is an implementation
type and is not currently constructed by the shell. Corrupt Base64 can throw
`IllegalArgumentException`; callers need their own containment if they use the store directly.

### `AppState`

[`AppState`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java)
keeps toolbar/view settings in volatile snapshots updated by FX listeners. `save()`:

1. uses `AtomicBoolean.compareAndSet(false, true)` so it saves at most once;
2. reads only the snapshot, not live nodes;
3. writes preferences and calls `flush`;
4. logs runtime persistence failures.

A JVM shutdown hook named `nbfx-state-save` calls this method as a safety net. Custom-window bounds
are flushed immediately when hide/close requests them. The once guard also means a later `save()`
does not write subsequent changes; products should not treat `AppState` as a general repeated-save
API. The custom-window descriptor capture (including `WindowContent.saveState()`) runs during FX
session capture; the schema-2 `ViewStateStore` write itself is JavaFX-free and remains safe to call
from the same shutdown path.

`DefaultWindowSystem.save()` reads a snapshot through `WindowSink.snapshotSession()` and
`captureSessionBaseline()` records the post-restore window set. Both are shell-side FX operations;
the store and `SessionState` model contain no JavaFX objects.

### Pure model and resolver APIs

Content ids/kinds/state/requirements, layout values, profile metadata, and `ShellProfileResolver` are
safe to construct/evaluate without touching a scene. `ShellProfileResolver` performs no global lookup
or window operation. `WindowOptions` can carry a JavaFX `Window` owner, so passing it around does not
make window access thread-safe.

### Annotation processors

Registration processors run in `javac`, not on the FX thread:

| Processor | Output/validation |
|---|---|
| `ActionRegistrationProcessor` | `NbFx/Actions`, menu/toolbar/context/shell-region references; file-safe ids, public no-arg `Command`, profile/hint validation. |
| `ShellRegionRegistrationProcessor` | Region metadata under `NbFx/ShellRegions`; declaration classes are not instantiated. |
| `ShellContributionRegistrationProcessor` | Per-mount contribution instances and placement/profile metadata. |
| `ShellProfileRegistrationProcessor` | Profile metadata under `NbFx/ShellProfiles`. |
| `ViewRegistrationProcessor` | View metadata under `NbFx/Views`. |
| `DropRegistrationProcessor` | Handler instances under `NbFx/DropHandlers`; target/source metadata. |

Compilation failures are deterministic configuration errors. At runtime, region/contribution/action
instantiation that creates nodes occurs through the FX-owned mount path. Layer discovery itself does
not create nodes. See [chapter 24](24-annotations-and-layer-schema.md) for the complete schema.

## 21.4 Background shutdown

The normal close path deliberately separates UI confirmation from potentially blocking cleanup.

```mermaid
sequenceDiagram
    participant UI as FX thread / ShellApplication
    participant User
    participant Coord as ShutdownCoordinatorService
    participant Worker as CompletableFuture worker
    participant Part as ShutdownParticipants

    UI->>UI: confirmClose()
    UI->>Coord: impact()
    Coord->>Part: contributeImpact in position order (must not block remotely)
    Coord-->>UI: ShutdownImpact
    UI->>User: confirm(impact) when nonempty
    User-->>UI: selection or cancel
    alt cancel
        UI-->>UI: consume close request; keep window open
    else proceed
        UI->>UI: captureSession(); if shown, windowSystem.save()
        UI->>UI: root.setDisable(true); shutdownStarted = true
        UI->>Worker: runAsync(coordinator.shutdown(selection))
        Worker->>Part: shutdown in position order (blocking allowed)
        Worker-->>UI: completion, failure, or 30-second timeout
        UI->>UI: log failure/timeout
        UI->>UI: Platform.runLater(shutdownCompleted = true; Platform.exit())
    end
```

Current details:

- `impact()` and `confirm(...)` run on FX and may show UI.
- `contributeImpact` must not block on remote work. Participant runtime exceptions are logged and do
  not prevent other impact descriptions.
- `shutdown(selection)` normally runs on the default asynchronous worker. Participants are sorted by
  ascending `position()`; one participant's exception is logged and the rest continue.
- The service has an `AtomicBoolean completed` guard, so repeated shutdown calls are no-ops.
- The shell bounds the asynchronous stage with `orTimeout(30, TimeUnit.SECONDS)`. Timeout does not
  forcibly stop a blocked participant thread; it allows the completion callback to schedule exit.
- After cleanup starts, the shell root is disabled to prevent edits during the save/exit gap.
- Close confirmation, impact/selection, `captureSession()`, and (when shown) `windowSystem.save()`
  execute on FX before the asynchronous participant phase. The baseline does not move all persistence
  I/O off FX.
- `appState.save()` is not part of that pre-participant `requestQuit` sequence. It runs later in
  `stop()` and from the installed JVM shutdown hook.
- With no coordinator, `requestQuit` calls `Platform.exit()` directly after confirmation and session/
  window-system save.
- `stop()` is the last-resort path. If normal shutdown did not complete, it calls
  `shutdownWithoutConfirmation()` synchronously on FX with default or previously selected cleanup.
  This can block and contradicts the normal off-FX participant expectation; the API documents the
  exception.

A participant should not assume JavaFX is available in normal `shutdown`. If it must update a still
visible UI, it can queue `Platform.runLater`, but that work may not run before exit. Durable cleanup
should be thread-safe and independent of the scene graph.

## 21.5 Focus policy, active-window context and active component

### `FocusController` and `ActiveWindowContext`

[`FocusController`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java)
is package-private. It owns active window/group properties, tracks the **owning window of the active
group**, and optionally publishes through `ActiveWindowContextService`:

- `activeWindow` defaults to `SessionWindowState.MAIN_ID` and is never null;
- `activeGroup` defaults to `null`; `activeGroupWindow` records which window owns the current group;
- `paneFocused(group, window)` sets `activeGroupWindow = window`, publishes the group, and follows the
  selected/focused pane even if that pane's window has not published focus yet;
  `paneFocused(group)` delegates to `paneFocused(group, activeWindow.get())`;
- `windowFocused(id)` computes whether the window changed. If it changed and the current group is not
  owned by `id` (owner is null or belongs to another window), it clears the previous group
  **before** setting/publishing the new window, so a listener never sees the new window paired with
  the old group. If `paneFocused(group, id)` already ran for this window, focusing that same window
  retains the group (`paneFocusInFloatingWindowSurvivesItsWindowFocus`);
- `windowUnavailable(id)` falls back to MAIN and clears the group only when the disappearing window
  was active; a background window disappearing is a no-op;
- `clearGroup()` clears the owning-window record and publishes `null`;
- `windowsChanged(windows, showing)` publishes both the complete live `openWindows()` list and the
  internal `showingWindows()` subset to `ActiveWindowContextService`; `windowsChanged(list)` uses the
  same list for both;
- `reset()` returns to MAIN/`null`, clears the owning window, republishes active state, and publishes
  the MAIN-only window list at teardown.

The public read-only view is
[`ActiveWindowContext`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java),
registered globally by `ActiveWindowContextService`:

```java
public interface ActiveWindowContext {
    ObservableValue<WindowId> activeWindow();  // never null
    ObservableValue<DockGroupId> activeGroup(); // null when no group has focus
    ObservableList<WindowId> openWindows();    // read-only, MAIN first, at least MAIN
}
```

`ActiveWindowContextService` additionally keeps a package-private `showingWindows()` read-only list
(the subset whose stages are currently showing, in the same order as `openWindows()`), used by
`ShellCommandsProvider` to gate window cycling. Hidden windows remain in public `openWindows()` (they
are still managed/live) but are not cyclable/showing. Products can **observe** focus/open windows but
cannot set focus through `ActiveWindowContext`; there is no public controller or per-window controller
API. Values update on FX. On a window switch the old group is cleared while the previous window is
still current, then the new window is published; a later pane notification supplies the new group. A
listener therefore never sees the previous group paired with the new window.

```mermaid
flowchart TD
    subgraph Stage[Window stages]
        MAIN[MAIN stage focus]
        FLOAT[floating stage focus/hide]
        CUSTOM[custom stage focus/hide]
    end

    subgraph Tabs[NbfxTabPane process-wide state]
        LF[lastFocusedPane]
        AP[activePane visual :active]
        CP[componentPane action candidate]
        SEL[selected tab / pane focus]
        FS[FocusState.FOCUSED_PANE\npackage-private command signal]
    end

    FC[FocusController\npackage-private]
    AWC[ActiveWindowContextService\npublic read-only service]
    ACC[ActiveComponentContextService]
    AC[ActiveComponents.publish\nEditor/View/LookupComponent]
    ED[EditorContexts activeDocument]
    GLOBAL[NbfxGlobalContextProvider\ncontent + WindowId + DockGroupId]

    MAIN -->|stage.focused| FC
    FLOAT -->|stage.focused / WINDOW_HIDDEN| FC
    CUSTOM -->|stage.focused / WINDOW_HIDDEN| FC
    FC -->|activeWindow + activeGroup + openWindows| AWC
    SEL --> CP
    SEL --> FS
    CP --> AC
    FS --> AC
    AC --> ACC
    AC --> ED
    ACC --> GLOBAL
    AWC --> GLOBAL
    AWC -. window-scoped actions .-> CMD[ShellCommandsProvider]
```

### Shell wiring

At startup `ShellApplication` resolves the global `ActiveWindowContext`. If it is the platform
`ActiveWindowContextService`, the shell creates a `FocusController` with that publisher, publishes the
current state, passes the controller to `DefaultWindowManager.setFocusController(...)` and refreshes
the window list. Focus sources are then:

- MAIN stage `focusedProperty` -> `windowFocused(MAIN_ID)`;
- each floating/custom stage `focusedProperty` -> `windowFocused(that id)`;
- each detached stage `WINDOW_HIDDEN` -> `windowUnavailable(id)`; stage showing changes and handle
  additions/removals call `refreshWindowList()`, which computes both live `openWindows` and
  `showingWindows`;
- `NbfxTabPane` active-pane notifications -> `trackActiveGroup(pane)`, which resolves the pane's
  window id via `DefaultWindowManager.windowIdFor(...)` (MAIN fallback) and calls
  `focusController.paneFocused(groupId, windowId)`.

`NbfxTabPane` still keeps three pane references plus a fourth command signal and a last-focused map
per scene:

- `lastFocusedPane` / per-scene last-focused pane: last pane whose focus was entered;
- `activePane`: visual `:active` styling;
- `componentPane`: selected-tab candidate for action context, following selection and mouse presses;
- `FocusState.FOCUSED_PANE`: package-private current focus-owner pane used by pane commands without
  initializing the toolkit.

Selection changes, mouse presses that change `componentPane`, and pane/window focus callbacks notify
active-pane listeners; `ShellApplication`'s listener both publishes the selected component
(`ActiveComponents.publish`) and activates generic content by calling
`contentManager.activate(contentIdForTab(selected))`. `ActiveComponents.publish` maps a focused
split-editor document to `EditorComponent` and sets the editor active document, a view to
`ViewComponent`, and an empty pane to `null`. The view branch does not explicitly clear
`EditorContext.activeDocument`.

### One speaking pane per window

Every pane of a window can observe window focus. `NbfxTabPane.speaksForItsWindow(tabPane)` elects
exactly one pane to publish the window's active component when the scene's window is focused again:

1. the pane that currently holds the scene's focus owner (`holdsFocusOwner`) speaks;
2. if focus is in no pane (for example a toolbar/menu field), the last pane of that scene that had
   focus speaks;
3. if none ever had focus, the first pane in the scene speaks.

Only the elected pane updates `componentPane` and notifies active-tab/active-pane listeners. On window
re-focus it only calls `focusDocument(selectedTab)` when the pane holds the focus owner or the scene
has no focus owner, so it neither takes focus back from another pane nor from a toolbar field, and a
view asked for while its window was unfocused keeps its keyboard target when the window returns.
`PaneFocusTest` covers: a view-requested list receives focus while its window is unfocused and keeps
it on re-focus; only one pane announces itself on re-focus; focus in a field outside panes is kept and
the last pane speaks.

### Global action context

[`NbfxGlobalContextProvider`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProvider.java)
keeps a stable proxy over the active component:

- editor -> document lookup, remembered as the last selection;
- view with a nonempty lookup -> view lookup, remembered;
- `ActiveComponent.LookupComponent` (arbitrary custom-window content) with a nonempty lookup ->
  content lookup, remembered;
- empty view/custom lookup -> keep the last selection-bearing lookup;
- no remembered selection -> `Lookup.EMPTY`.

“Nonempty” is `lookup.lookup(Object.class) != null`, so a follower view/content does not blank the
previous selection. The provider also subscribes to `ActiveWindowContext.activeWindow()` and
`activeGroup()` and republishes; `withActiveWindow(...)` adds the current `WindowId` and, when present,
`DockGroupId` to the content lookup. Window-scoped commands and actions can therefore match on either
identity even when the underlying content lookup has no window object.

### What remains target

The [target reference](../../reference/cjap-shell-ui.md#focus-and-action-context) requires three
separate facts:

```text
1. OS-window activation
2. Logical selection: active window -> group -> content
3. Keyboard focus owner
```

with precedence:

```text
interactive transient UI
  > keyboard-focused content/overlay
  > selected content in active group
  > active group/window
  > application-global context
```

The baseline now models 1 and most of 2: `FocusController` follows real stage activation, publishes
active window/group/MAIN fallback, and the component bridge publishes content. It still does not expose
a public/per-window controller, does not model temporary menu/palette/overlay lookup precedence, and
does not make the keyboard focus owner independently inspectable or restorable through a public API.
The shell, `NbfxTabPane` registries, `ActiveComponentContextService` and `EditorContextService` remain
one-per-JVM/global-service designs; running two independent shells in one JVM is not a supported
focus-isolation scenario.

## 21.6 Focus behavior, restoration and product responsibilities

- Selecting a tab focuses an editor through `EditorDocument.requestFocus`; for views/split stand-ins
  `focusedDocumentOf(tab)` selects the active multiview stand-in or remembered split half. Other
  content: if the content node is focus-traversable it is focused directly; otherwise, only when the
  pane is not already focus-within, `focusDocument` defers a `keyboardTargetOf(content)` lookup and
  focuses that target (or the pane when none). Requests use `Platform.runLater` and recheck to reduce
  focus stealing.
- **View focus target:** `keyboardTargetOf(Node content)` calls `content.applyCss()` and walks the
  scene graph depth-first, skipping invisible and disabled nodes. It prefers the first focus-traversable
  `TreeView`, `TableView`, `TreeTableView`, `ListView`, or `TextArea`; if none exist, it takes the
  first focus-traversable node (for example a `TextField` or `Button`). It does not descend into a
  focus-traversable `Control` (cells/fields belong to the control), and returns `null` when nothing can
  take focus. Thus a view's toolbar `TextField` is skipped in favor of its tree/table/list/text, and
  a view with only a toolbar button/field focuses the first usable control rather than the pane.
  `PaneFocusTest` covers tree/list precedence over leading toolbar controls, field fallback, hidden
  and disabled node exclusion, and null for label-only content.
- **Split half memory:** `EditorSplit` records `lastInSecond` when either half gains focus; its focus
  subscriptions subscribe first/second halves and call `NbfxTabPane.setActiveDocument`. When neither
  half has focus—for example after switching to another multiview element then back—the last half is
  returned by `EditorSplit.focusedDocumentOf(tab)`. `SourceElement` toolbar actions and
  `requestFocus()`, `ActiveComponents.publish`, and `NbfxTabPane.focusedDocumentOf` all use that
  remembered half, so commands/toolbars act on the half that had the keyboard and return focus there.
  `MultiViewTabTest` and `SplitHighlightTest` cover toolbar/command highlight and focus restoration.
- **Deiconify:** `MainDockWindow.show`, `FloatingWindow.show`, and `CustomWindow.show` delegate to
  `WindowActivation.show(stage)`, which first calls `stage.setIconified(false)` when the stage is
  iconified (OS-minimized), then `show()`, `toFront()`, and `requestFocus()`. Real stage focus then
  feeds `FocusController`. This remains best-effort OS/window activation; it does not select a tab or
  publish content context. `WindowActivationTest` verifies show/toFront requests.
- **Built-in commands and shortcuts** (`ShellCommandsProvider`; all tested for unique accelerators
  across discovered providers and command enablement):
  - `SELECT_EDITOR` `Ctrl/Cmd+0` focuses the active editor.
  - `CLOSE_DOCUMENT` `Ctrl/Cmd+W` and `CLOSE_OTHER_DOCUMENTS` (no accelerator) exist in global and
    live `ActionRegistry.resolve(id, lookup)`/`Command.forContext(lookup)` views bound to that window's
    action lookup (commands with `scopesToActiveDocument()` use its active document; the removed
    `createScoped` APIs are not used), and scoped close acts on the active document of that window
    and is disabled without one. `CLOSE_ALL_DOCUMENTS` `Ctrl/Cmd+Shift+W` remains global. Close Other
    Documents is disabled with fewer than two open documents.
  - `CLOSE_WINDOW` `Ctrl/Cmd+Shift+F4` and `HIDE_WINDOW` (no accelerator, deliberately not stealing
    Replace in Projects) are enabled only when the active window is detached/custom (not MAIN).
  - `CLOSE_OTHER_WINDOWS` (no accelerator) is enabled when any open non-main window other than the
    active one exists. It closes each open non-main window except the active one; if a window vetoes
    close or chooses to hide (remains showing), the batch stops.
  - `NEXT_WINDOW` `Ctrl/Cmd+Alt+Period` and `PREVIOUS_WINDOW` `Ctrl/Cmd+Alt+Comma` are enabled only
    when at least two windows are **showing** (`ActiveWindowContextService.showingWindows()`); hidden
    windows do not count. `cycleWindow` filters `WindowManager.windows()` by `window().isShowing()`,
    cycles only those showing windows with wrap-around (disabled if <2 or target null), and shows the
    target handle. Public `openWindows()` still includes hidden windows.
  - `MAXIMIZE_PANE` `Ctrl/Cmd+Shift+M` and `MINIMIZE_PANE` `Ctrl/Cmd+Shift+Minus` consult the focused
    pane's declared/role capabilities. `RESTORE_MINIMIZED` `Ctrl/Cmd+Alt+U` is not capability-gated;
    it is enabled only by `SlidingArea.minimizedAvailable()` (user-minimized groups, not panes
    minimized only for maximize) and restores every user-minimized group.
- `TabMover` cancels on Escape, mouse press, or window focus loss and removes its filters/listeners.
  Confirmed moves use the manager path when possible, so policy, selection, and undo apply; see
  chapter 20 for split-vs-edge placement.
- Clicking a different pane publishes its selected tab even when selection did not change. Window
  re-focus now elects exactly one speaking pane per scene (see 21.5), so component publication no
  longer depends on pane listener order.
- Sliding-pane selection deliberately does not activate/focus content; a click/reveal is required.
- Toolbars that do not fit: `ToolBarContainer.layoutRows` clamps overflowing bars to the remaining row
  width (or zero), calls `setRoom(bar, room)`, and for a bar with no room installs a clip rectangle
  and disables the bar so its controls are neither shown nor reachable by mouse/keyboard; a bar with
  no room for its own overflow menu and following bars are out of sight until width returns. User
  visibility is preserved. `ViewToolBar` computes minimum size from controls/buttons that must stay
  (labels/separators after the last staying control may overflow to the menu), and `ShellToolBars`
  uses the standard overflow menu for what does not fit. `ShellToolBarsTest` covers narrow bars,
  overflow menu actions, hidden bars returning, and toggle-button selected binding.

### Focus restoration matrix

| Trigger | Baseline behavior |
|---|---|
| Focused docked pane loses its last tab | Before the dock area detaches it, the pane captures that it held focus. `unregister` republishes the active component/group and moves focus to a surviving content-bearing pane, preferring `componentPane`/`lastFocusedPane`, then MAIN. Hidden detached teardown neither publishes nor steals focus. |
| Slid-in tab closes | If the slide panel had focus, it clears its state and returns focus to the remembered pane or MAIN; a hover-only slide does not move focus. |
| Minimized group restored | `SlidingArea.restore` puts the group back and focuses its selected tab; `restoreAllMinimized` restores a maximized shape first and deliberately does not move keyboard focus. |
| Active detached window hidden or closed | `WINDOW_HIDDEN`/handle removal reports `windowUnavailable`, which falls back to MAIN and clears the group. A hidden window is released/cleaned without being shown. |
| Background restored window closes | Its close does not pull the active component/global context away from another focused window; closing the active one publishes a fallback. |
| Undo of a move/group/float | The manager records the selected content and source state. Undo restores the source selection (and source group/order for group edits); redo re-applies the recorded selection. A normal move keeps the selected content selected in the target without fronting it. |
| Window cycling | Only showing windows are cycled in `showingWindows()`/filtered `windows()` order (hidden windows excluded); target shown via show/front/focus; tab/content selection inside that window is not changed unless the window itself restores it. |
| Iconified/OS-minimized stage shown | `WindowActivation.show` calls `setIconified(false)` before `show`/`toFront`/`requestFocus`, restoring the stage instead of leaving it iconified. |
| Split editor half and multiview round-trip | `EditorSplit` remembers which half last held keyboard focus even while neither is shown; switching to another multiview element and back, or invoking Source/commands, targets/returns focus to that half (`SplitHighlightTest`, `MultiViewTabTest`). |

Custom frames still use the shell's main-scene/dock bridge. A custom shell must not install a second
competing global active-component publisher without coordinating ownership. Custom content should
publish its selection through `WindowContent.lookup()` (surfaced as `ActiveComponent.LookupComponent`);
an empty lookup means “keep the previous selection,” not “clear the context.” Product nodes remain
responsible for focus traversal, accessible names/roles and selected state; the shell cannot infer
them from an arbitrary `Content.node()` or `WindowContent.root()`.

## 21.7 Current accessibility semantics

### Shell frame and regions

[`DefaultShellFrame`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellFrame.java)
assigns accessible text `Shell`, `Shell content`, `Shell overlays`, and `Shell top`. Its overlay
`StackPane` has `pickOnBounds == false` so an empty overlay does not intercept pointer input.

[`DefaultShellRegionHost`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java)
assigns the following hard-coded English accessible names:

| Region kind | Accessible name | Explicit accessible role |
|---|---|---|
| `BRAND` | `Brand` | none |
| `MENUBAR` | `Menu bar` | `MENU_BAR` |
| `TOOLBAR` | `Tool bar` | `TOOL_BAR` |
| `RIBBON` | `Ribbon` | none |
| `DOCK` | `Docking area` | none |
| `STATUS` | `Status bar` | none |
| `OVERLAY` | `Overlay` | none |
| Product kind | `Shell region` | none |

Names are not bundle keys and `ShellRegionSpec` has no accessible-name field. A custom frame using
the runtime host inherits these names; it may adjust the mounted node only if it preserves host
ownership and update/dispose behavior.

Shell-region action buttons receive their visible text as accessible text. Toolbar bars receive the
folder's `displayName` or id as accessible text. Menu/toolbar JavaFX controls supply their standard
control semantics. Undecorated detached stages add a title label and a named close button (bundle
text + tooltip) through `DetachedWindowChrome`; the resize handles have no separately announced role
or keyboard equivalent.

### Tabs, splitters, floating controls, and drop feedback

- Tabs use JavaFX `Tab`/`TabPane` semantics. The shell does not assign explicit accessible names to
  ordinary tab headers, split panes, minimize/maximize/dock buttons, or placeholder tabs.
- **Multiview element buttons** (`MultiViewTab`) are `ToggleButton`s in one `ToggleGroup` with
  accessible role `RADIO_BUTTON`, localized display name and icon; they keep a minimum preferred
  width so labels stay whole, use `:focus-visible` accent border for keyboard focus, show muted
  disabled state instead of hiding failed elements, and the bar exposes `TOOL_BAR` role. Source
  toolbar buttons have accessible text, shortcut tooltips when a command accelerator exists, and
  `focusTraversable=false` so their mouse actions do not steal editor focus. `MultiViewTabTest`
  asserts radio grouping/role, icon loading/missing-icon logging, and non-focusable Source buttons;
  `styles.css` defines the `:focus-visible` accent outline for multiview buttons.
- **Clipped/disabled toolbars:** `ToolBarContainer` gives an overflowing bar only the remaining row
  width; if that is less than its minimum width, it clips the bar and disables it (`setRoom`) so its
  controls are not reachable by pointer or keyboard until there is room, while preserving user-chosen
  visibility. `ViewToolBar` ensures buttons/controls that must stay keep room and sends trailing
  labels/separators to the overflow menu; `ShellToolBars` exposes the toolbar overflow button.
  `ShellToolBarsTest` covers narrow bars, overflow actions still firing from the menu, and restoring
  all items when widened.
- **Theme/control accessibility hardening:** `ThemeContrastTest` enforces WCAG AA 4.5:1 text contrast
  across all bundled themes for surface/hover/neutral/canvas/chrome/accent pairs, accent-hover,
  changed-file states, and error text, and forbids using the accent fill as a text color;
  `ThemeTableHeaderTest` verifies themed `TableView`/`TreeTableView` column headers with normal-weight
  text and border/canvas paints in light and dark; `ThemeSpinnerTest` verifies right-aligned spinner
  text, stacked same-width arrow buttons, flipped chevrons and themed icon color;
  `NbfxThemeInstallTest` verifies robust install/dispose; `NbfxThemeTest` verifies high-contrast
  theme availability. Common-controls CSS also styles `TextArea` scrollbar tracks/thumbs like view
  scrollbars and uses the accent token for selected tabs.
- Internal placeholder tabs are non-closable visual feedback, not a documented accessible drop target.
- CONTENT/GROUP/AREA acceptance is shown with CSS classes/pseudo-classes. There is no equivalent
  accessible hover-target description.
- External drop completion has accessible text/help announcements as described in
  [chapter 20](20-drag-and-drop.md). Dock policy/structural refusals announce `Move rejected: ...`
  with built-in localization for content missing/target missing/placement unsupported; arbitrary
  product reason keys are not localized.
- Keyboard Move/Move Group exists and consumes arrows/Enter/Escape, but there is no complete
  keyboard equivalent for every external drop, float/redock, split, and target-selection operation.
- Empty editor content has a visual mouse-transparent placeholder; target product-owned empty/recovery
  states with accessible actions do not exist.
- Custom-window content is published to the action context as `LookupComponent`, but its accessible
  tree is entirely product-owned; the shell does not add a role/name around `WindowContent.root()`.
- Window/group observables are not announced by themselves; accessibility still follows the focused
  control/content, not the logical active-window change.

### RTL, high contrast, and reduced motion

**RTL — Target only.** `DockLocation` and `DockSide` expose logical `START`/`END`, but the shell does
not query `Node.getNodeOrientation()` or map start/end to visual left/right. Pointer split indicators
use `javafx.geometry.Side.LEFT/RIGHT` directly. The target requirement to mirror docking/drop
affordances is not implemented.

**High contrast — Partial.** The bundled theme list includes `high-contrast.css`, and `NbfxTheme`
treats that id as a dark color scheme. `ThemeContrastTest` checks its token pairs at WCAG AA like
other bundled themes, but it remains a user/product-selected theme, not an automatic response to an
OS high-contrast setting; there is no conformance test proving non-color state cues across the shell.
`ThemeTableHeaderTest` and `ThemeSpinnerTest` cover light/dark control appearance as noted above.

**Reduced motion — Target only.** There is no platform preference or media query integration that
disables shell animation. `SlidingArea` uses 200 ms slide-in and 400 ms slide-out delays and a 120 ms
fade. Standard nbfx tab panes disable JavaFX tab open/close animations to prevent empty-tab bugs, but
that limited setting does not implement the target reduced-motion policy.

## 21.8 Copyable threading examples

### Hand background work back to FX

```java
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

static void analyzeAsync(TextField input, Label status,
        Function<String, String> analysis, Logger log) {
    String snapshot = input.getText(); // Capture UI-owned state on FX first.
    CompletableFuture.supplyAsync(() -> analysis.apply(snapshot))
            .whenComplete((result, error) -> Platform.runLater(() -> {
                if (error != null) {
                    status.setText("Analysis failed");
                    log.log(Level.WARNING, "Analysis failed", error);
                } else {
                    status.setText(result);
                }
            }));
}
```

Do not call `analyze` inline on FX if it may block. Do not touch `textField`/`statusLabel` in the
worker. `whenComplete` itself may run on the worker; only its queued UI lambda is FX-owned.

### Headless manager use

```java
// No toolkit is required for this model-only test.
DefaultContentManager manager = new DefaultContentManager();
manager.open(content);
manager.close(content);
```

This uses an implementation type and is appropriate for tests. A live product resolves the generic
`ContentManager` from the shell lookup and calls it on FX.

### Observe active window/group and window-scoped context

```java
import org.netbeans.api.nbfx.shell.ActiveWindowContext;
import org.netbeans.api.nbfx.shell.DockWindow;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowManager;
import org.openide.util.Lookup;

ActiveWindowContext focus = Lookup.getDefault().lookup(ActiveWindowContext.class);
if (focus != null) {
    focus.activeWindow().addListener((obs, old, now) -> {
        // FX thread; now is never null.
    });
    focus.activeGroup().addListener((obs, old, now) -> {
        // FX thread; now is null when no dock group has focus.
    });
}

// Activate a known window through its public handle, not static pane state.
WindowManager windows = shellLookup.lookup(WindowManager.class);
WindowId target = WindowId.of("product:window.inspector");
if (windows != null) {
    windows.windows().stream()
            .filter(window -> target.equals(window.id()))
            .findFirst()
            .ifPresent(DockWindow::show);
}
```

A command that needs the active window/group can resolve `WindowId`/`DockGroupId` from the global
action context, or call `ActiveWindowContext` directly on FX. Use `windows()`/`show()` for activation;
`ActiveWindowContext` is observation-only.

### Persist an immutable snapshot off FX

```java
ContentState snapshot = content.saveState(); // FX thread if content is UI-backed
CompletableFuture.runAsync(() -> contentStore.save(snapshot));
```

`ContentStateStore` is implementation-only and not wired into the shell. A product should use its own
API-level persistence service until that integration exists, and must contain corrupt-store errors if
it uses this class directly.

### Shutdown participant

```java
import java.util.prefs.Preferences;
import org.netbeans.api.nbfx.shell.shutdown.ShutdownImpact;
import org.netbeans.api.nbfx.shell.shutdown.ShutdownParticipant;
import org.netbeans.api.nbfx.shell.shutdown.ShutdownSelection;
import org.openide.util.NbPreferences;
import org.openide.util.lookup.ServiceProvider;

@ServiceProvider(service = ShutdownParticipant.class)
public final class FlushParticipant implements ShutdownParticipant {

    private final Preferences prefs = NbPreferences.root().node("example/shutdown");

    @Override public int position() { return 100; }

    @Override public void contributeImpact(ShutdownImpact.Builder impact) {
        // Describe impact only; do not perform remote or blocking work here.
    }

    @Override public void shutdown(ShutdownSelection selection) throws Exception {
        // Normal quit calls this off FX. Preferences flushes are durable and thread-safe.
        prefs.flush();
    }
}
```

The same method may be called synchronously on FX by the last-resort `stop()` path, so an
implementation must not unconditionally block for a long time.

## 21.9 Source and test map

### Implementing source

- [`ShellApplication`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java)
  (start/stop, `requestQuit`, active-component bridge),
  [`ShutdownCoordinatorService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShutdownCoordinatorService.java)
- [`ShutdownCoordinator`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/shutdown/ShutdownCoordinator.java),
  [`ShutdownParticipant`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/shutdown/ShutdownParticipant.java)
- [`NbfxTabPane`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java)
  (focus tracking/fallback, slide/close focus, undo selection),
  [`ActiveComponentContextService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveComponentContextService.java),
  [`ActiveComponents`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveComponents.java),
  [`FocusController`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java),
  [`FocusState`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusState.java),
  [`ActiveWindowContextService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveWindowContextService.java),
  [`NbfxGlobalContextProvider`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProvider.java),
  [`EditorContextService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorContextService.java)
- [`ActiveComponentContext`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ActiveComponentContext.java),
  [`ActiveComponent`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ActiveComponent.java),
  [`ActiveWindowContext`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java)
- [`ShellCommandsProvider`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProvider.java),
  [`PaneCapabilities`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilities.java),
  [`DefaultWindowManager`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java)
  (focus wiring, undo selection/fallback)
- [`DefaultWindowSystem`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java),
  [`ViewStateStore`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/ViewStateStore.java)
- [`DefaultShellFrame`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellFrame.java),
  [`DefaultShellRegionHost`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java),
  [`ShellToolBars`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBars.java),
  [`ToolBarContainer`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ToolBarContainer.java),
  [`ViewToolBar`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewToolBar.java),
  [`ViewTabPane`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewTabPane.java)
- [`SourceElement`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SourceElement.java),
  [`MultiViewTab`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTab.java),
  [`EditorSplit`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorSplit.java)
- [`DefaultContentManager`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManager.java),
  [`ContentStateStore`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/ContentStateStore.java),
  [`AppState`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java)
- [`SlidingArea`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SlidingArea.java),
  [`NbfxTheme`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/NbfxTheme.java)
- [`WindowActivation`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java),
  [`MainDockWindow`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindow.java),
  [`FloatingWindow`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java),
  [`CustomWindow`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java),
  [`TabMover`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/TabMover.java)

### Tests

- [`DefaultContentManagerTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManagerTest.java),
  [`ContentStateStoreTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/ContentStateStoreTest.java)
- [`FocusControllerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java)
  covers MAIN start/fallback, active window/group publication, owning-window group retention when a
  pane in a floating window focuses before/survives that window's focus event,
  cleared-group-before-window ordering on switching windows, `paneFocused(group, window)`, and
  non-active window disappearance.
- [`PaneFocusTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneFocusTest.java)
  covers the preferred view focus target (`TreeView`/`ListView` etc. before leading toolbar
  controls), fallback to first focusable control, hidden/disabled/null exclusion, a view asked for
  while unfocused keeping its keyboard target, one speaking pane per window on re-focus, and toolbar
  field focus kept with the last pane speaking.
- [`SplitHighlightTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SplitHighlightTest.java)
  covers split-half focus memory and highlight toggling from both the Source toolbar and menu acting
  on the half with the keyboard.
- [`MultiViewTabTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java)
  covers multiview radio-role focus/selection buttons, focus-visible CSS, Source button
  non-focusability, and split toolbar focus routing.
- [`NbfxGlobalContextProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProviderTest.java)
  covers editor/view/`LookupComponent` selection, empty-lookup retention, and active
  `WindowId`/`DockGroupId` in the global context.
- [`ShellCommandsProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java)
  covers scoped Close/Close Other, Close/Hide gating and accelerators (Hide has none), Maximize/
  Minimize shortcuts, Restore Minimized Alt+U gating, Close Other Windows against open/active
  windows, showing-only window cycling/wrap, and no duplicate accelerators among registered providers.
- [`ShellToolBarsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBarsTest.java)
  covers narrow-window toolbar overflow menus, out-of-room bars clipped/disabled and restored,
  hidden-bar preservation, and toggle buttons following command selected state.
- [`ThemeContrastTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeContrastTest.java),
  [`ThemeTableHeaderTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeTableHeaderTest.java),
  [`ThemeSpinnerTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeSpinnerTest.java),
  [`NbfxThemeInstallTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeInstallTest.java)
  cover theme AA contrast/tokens, table headers, spinner geometry/colors, and install/dispose
  isolation.
- [`PaneCapabilitiesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java)
  covers role/kind defaults and declared capability precedence.
- [`SlidingRestoreTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SlidingRestoreTest.java)
  covers minimized restore and focus capture when a focused docked pane disappears.
- [`TabDropUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabDropUndoTest.java)
  and [`DockUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java)
  cover manager undo selection/source-state restoration for pointer and programmatic moves.
- [`TabPaneActivationTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/TabPaneActivationTest.java)
  covers focus-driven active view behavior.
- [`DefaultShellRegionHostTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHostTest.java)
  covers region FX-thread enforcement, accessibility labels/roles, and frame lifecycle.
- [`DropAccessibilityTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibilityTest.java)
  covers result announcements.
- [`NbfxThemeTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeTest.java)
  covers the bundled high-contrast theme/color scheme.
- [`WindowChromeRuntimeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeRuntimeTest.java)
  covers profile/decoration before show.
- [`WindowActivationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java)
  verifies `show()`, deiconify (`setIconified(false)`) and `toFront()` requests; it does not assert
  actual OS activation.
- [`WindowManagerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java)
  verifies `openWindows()` retains hidden managed windows while `showingWindows()` tracks only
  showing windows, and window list refresh on hide/show/close.
- [`TabMoverTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabMoverTest.java)
  verifies Escape/explicit cancellation, not window-focus-loss cancellation.

There is no dedicated shutdown timeout/participant-order test and no shell RTL/reduced-motion
conformance suite. Focus restoration is tested for the covered close/slide/undo paths, but not every
native window-manager activation sequence.

## 21.10 Current vs target

The [target threading/lifecycle reference](../../reference/cjap-shell-ui.md#22-threading-and-lifecycle)
requires thread-safe model/persistence APIs, FX-only UI mutation, per-window shell contexts/focus
scopes, background source/task work, and disposal on close/unload. Much of the FX/background split is
present, including explicit region checks and asynchronous normal shutdown.

The [target accessibility reference](../../reference/cjap-shell-ui.md#accessibility-motion-rtl-and-localization)
goes further: distinct selected/focus state, complete chrome/drop/split semantics, keyboard
alternatives, reduced motion, high contrast, and RTL mirroring. Those remain **Partial** or
**Target only** as listed above. `WindowActivation` improves best-effort window raising, while
`FocusController` now publishes real stage activation plus active window/group and MAIN fallback.
The remaining gap is the public three-fact/per-window model, overlay/transient precedence, and a
complete focus-restoration contract across every platform window-manager sequence.

Next: [22. Product integration recipes](22-product-integration-recipes.md).
