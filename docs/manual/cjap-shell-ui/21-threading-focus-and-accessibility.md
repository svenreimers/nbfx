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
| `DefaultContentManager` usable headlessly from any thread | **Implemented** | Public methods are synchronized; live-shell callers still must use FX. |
| `ContentStateStore` persistence independent of JavaFX nodes | **Implemented** | Synchronized preferences access; still not wired into generic shell persistence. |
| `AppState.save()` from a JVM shutdown hook | **Implemented** | Uses volatile snapshots, an atomic once guard, and preferences flush. |
| Normal shutdown cleanup off the FX thread | **Implemented** | `requestQuit` runs coordinator cleanup asynchronously with a 30-second timeout. |
| Last-resort shutdown cleanup | **Legacy** | `stop()` invokes it synchronously on FX when normal quit was bypassed. |
| Public active-window/group observation (`ActiveWindowContext`) | **Implemented** | Global service exposes `activeWindow()`, `activeGroup()` and read-only `openWindows()`; updates on FX. |
| `FocusController` policy | **Implemented, package-private** | Tracks real stage focus, active group, MAIN fallback and the live window list; publishes through `ActiveWindowContext`. No public controller API. |
| Active view/editor/custom action-context bridge | **Implemented** | `ShellApplication` publishes editor/view selections from `NbfxTabPane`; a focused custom window publishes `ActiveComponent.LookupComponent`. |
| Global action context carries active window/group | **Implemented** | `NbfxGlobalContextProvider` adds `WindowId` and `DockGroupId` to the active component lookup and republishes on focus changes. |
| Window and pane keyboard commands | **Implemented** | Maximize/Minimize Pane use pane capabilities; Restore Minimized uses minimized availability; Close/Hide/Next/Previous use active-window/open-window state. |
| Focus restoration after close/hide/minimize/slide/undo | **Implemented/Partial** | Focus moves to a surviving content-bearing pane, MAIN, restored minimized group or undone selection; not every platform/window-manager path has direct coverage. |
| Separate OS activation, logical selection, and keyboard focus | **Partial** | `FocusController` separates active window/group from content selection, but stage focus, tab selection and scene focus owner remain three cooperating sources; no public three-fact model. |
| Per-window focus scope and deterministic multiwindow restoration | **Partial** | Active window/group are now observable, but the shell, `NbfxTabPane` registries and several services remain one-per-JVM; restoration is heuristic. |
| Shell region roles/names and external drop announcements | **Implemented** | Hard-coded English region labels; menu/toolbar roles; accessible text/help notifications. |
| Complete tab/split/float/empty-state accessibility | **Partial** | JavaFX control defaults exist, but there is no comprehensive shell a11y contract or audit. |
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
| `ShellRegionHost.mount/update/dispose/close` | Explicit FX check with message `Shell region lifecycle requires the JavaFX Application Thread`. |
| `ShellContribution.create/dispose` | Contract requires FX; host calls them on FX. |
| `WindowManager` operations that change the scene graph | API documents FX requirement; implementation does not marshal or consistently pre-check. Undo/redo, move selection and focus fallbacks run on the caller's FX thread. |
| `DockWindow.show` / window commands | Calls `WindowActivation.show` on FX: `Stage.show`, `toFront`, then `requestFocus`. Next/Previous Window resolve the target from `ActiveWindowContext.openWindows()` and then show that handle; OS activation remains best effort. |
| `FocusController` / `ActiveWindowContext` | Package-private controller mutates JavaFX properties and the global service publishes them on FX; window, pane and hide/close callbacks are expected there. |
| `ViewManager.show/hide` | FX requirement; tab creation/removal and focus are immediate or `Platform.runLater` deferred. |
| `Command.run` | API contract says FX. Long work must be moved to a worker by the command. |
| Tab drag/drop, `TabMover`, accessible announcements | JavaFX event/filter paths; FX. |
| `EditorDocument.requestFocus` and view-node focus | Deferred with `Platform.runLater` by `NbfxTabPane.focusDocument`. |
| Programmatic status elements | `StatusElementSupport.runOnFxThread` executes immediately on FX, otherwise queues. |

There is no universal shell dispatcher. Calling a scene-mutating API from a worker is not made safe by
the API's existence; products must dispatch explicitly.

## 21.3 Headless and persistence exceptions

### `DefaultContentManager`

The implementation synchronizes `open`, `close`, `find`, and `openContent`, so a headless unit test can
use one manager from any thread without starting JavaFX. `activeContent()` exposes a JavaFX
`ReadOnlyObjectWrapper`; the manager does not ensure property listeners run on FX.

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
is package-private. It owns two `ObjectProperty`s and optionally publishes through
`ActiveWindowContextService`:

- `activeWindow` defaults to `SessionWindowState.MAIN_ID` and is never null;
- `activeGroup` defaults to `null`;
- `windowFocused(id)` clears the previous group **before** setting/publishing the new window when the
  window changes, so a listener never sees the new window paired with the old group;
- `windowUnavailable(id)` falls back to MAIN and clears the group only when the disappearing window
  was active; a background window disappearing is a no-op;
- `paneFocused(group)` follows the selected/focused pane; `clearGroup()` publishes `null`;
- `windowsChanged(list)` publishes the live window list; `reset()` returns to MAIN/`null` at teardown.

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

Products can **observe** focus and enumerate windows, but cannot set focus through this interface;
there is no public controller or per-window controller API. Values update on FX. On a window switch
the old group is cleared while the previous window is still current, then the new window is
published; a later pane notification supplies the new group. A listener therefore never sees the
previous group paired with the new window.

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
- each detached stage `WINDOW_HIDDEN` -> `windowUnavailable(id)`, and handle removal refreshes
  `openWindows`;
- `NbfxTabPane` active-pane notifications -> `trackActiveGroup(...)`, which publishes the pane's
  `DockGroupId` (or `null`).

`NbfxTabPane` still keeps three pane references plus a fourth command signal:

- `lastFocusedPane`: last pane whose focus was entered;
- `activePane`: visual `:active` styling;
- `componentPane`: selected-tab candidate for action context, following selection and mouse presses;
- `FocusState.FOCUSED_PANE`: package-private current focus-owner pane used by pane commands without
  initializing the toolkit.

Selection changes, mouse presses that change `componentPane`, and pane/window focus callbacks notify
active-pane listeners; `ShellApplication` publishes the selected component. `ActiveComponents.publish`
maps a focused split-editor document to `EditorComponent` and sets the editor active document, a view
to `ViewComponent`, and an empty pane to `null`. The view branch does not explicitly clear
`EditorContext.activeDocument`.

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

- Selecting a tab focuses an editor through `EditorDocument.requestFocus`; other content is focused
  directly if traversable, otherwise the pane is focused only when focus is outside it. Requests are
  queued with `Platform.runLater` and rechecked to reduce focus stealing.
- `MainDockWindow.show`, `FloatingWindow.show`, and `CustomWindow.show` delegate to
  `WindowActivation.show(stage)`: `show()`, `toFront()`, then `requestFocus()`. Real stage focus then
  feeds `FocusController`. This is still best-effort OS/window activation; it does not itself select a
  tab or publish content context.
- The built-in window commands are **Close Window** (`Ctrl/Cmd+Shift+F4`), **Hide Window**
  (`Ctrl/Cmd+Shift+H`), **Next Window** (`Ctrl/Cmd+Alt+.`) and **Previous Window**
  (`Ctrl/Cmd+Alt+,`). Close/Hide are enabled only for an active detached window; cycling is enabled
  only with at least two open windows, wraps in `openWindows()` order and shows the target handle.
- **Maximize Pane** (`Ctrl/Cmd+Shift+M`) and **Minimize Pane** (`Ctrl/Cmd+Shift+-`) consult the
  focused pane's declared/role capabilities. **Restore Minimized** (`Ctrl/Cmd+Shift+U`) is not
  capability-gated; it is enabled solely by the sliding area's minimized availability and restores
  every user-minimized group. Maximize/Minimize act on the focused group, not an arbitrary window.
- `TabMover` cancels on Escape, mouse press, or window focus loss and removes its filters/listeners.
  Confirmed moves use the manager path when possible, so selection and undo are restored.
- Clicking a different pane publishes its selected tab even when selection did not change. Reactivating
  a window can still notify several panes; the final component publication may depend on notification
  order, while the active group is driven by the pane notification path.
- Sliding-pane selection deliberately does not activate/focus content; a click/reveal is required.

### Focus restoration matrix

| Trigger | Baseline behavior |
|---|---|
| Focused docked pane loses its last tab | Before the dock area detaches it, the pane captures that it held focus. `unregister` republishes the active component/group and moves focus to a surviving content-bearing pane, preferring `componentPane`/`lastFocusedPane`, then MAIN. Hidden detached teardown neither publishes nor steals focus. |
| Slid-in tab closes | If the slide panel had focus, it clears its state and returns focus to the remembered pane or MAIN; a hover-only slide does not move focus. |
| Minimized group restored | `SlidingArea.restore` puts the group back and focuses its selected tab; `restoreAllMinimized` restores a maximized shape first and deliberately does not move keyboard focus. |
| Active detached window hidden or closed | `WINDOW_HIDDEN`/handle removal reports `windowUnavailable`, which falls back to MAIN and clears the group. A hidden window is released/cleaned without being shown. |
| Background restored window closes | Its close does not pull the active component/global context away from another focused window; closing the active one publishes a fallback. |
| Undo of a move/group/float | The manager records the selected content and source state. Undo restores the source selection (and source group/order for group edits); redo re-applies the recorded selection. A normal move keeps the selected content selected in the target without fronting it. |
| Window cycling | The target window is shown/activated; tab/content selection inside that window is not changed unless the window itself restores it. |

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

[`ShellRegionHostImpl`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellRegionHostImpl.java)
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

- Tabs use JavaFX `Tab`/`TabPane` semantics. The shell does not explicitly assign accessible roles or
  names to tab headers, split panes, minimize/maximize/dock buttons, or placeholder tabs.
- Internal placeholder tabs are non-closable visual feedback, not a documented accessible drop target.
- CONTENT/GROUP/AREA acceptance is shown with CSS classes/pseudo-classes. There is no equivalent
  accessible hover-target description.
- External drop completion has accessible text/help announcements as described in
  [chapter 20](20-drag-and-drop.md). Rejection reason keys other than the two built-ins are not
  localized.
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
treats that id as a dark color scheme. It is a user/product-selected theme, not an automatic response
to an OS high-contrast setting. There is no shell conformance test proving non-color state cues or
product/CSS fallback contrast.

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
- [`DefaultWindowSystem`](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/DefaultWindowSystem.java),
  [`ViewStateStore`](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/ViewStateStore.java)
- [`DefaultShellFrame`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellFrame.java),
  [`ShellRegionHostImpl`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellRegionHostImpl.java),
  [`ShellToolBars`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBars.java)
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
  covers MAIN start/fallback, active window/group publication, cleared-group-before-window ordering,
  and non-active window disappearance.
- [`NbfxGlobalContextProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProviderTest.java)
  covers editor/view/`LookupComponent` selection, empty-lookup retention, and active
  `WindowId`/`DockGroupId` in the global context.
- [`ShellCommandsProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java)
  covers close/hide gating, window cycling/wrap and command enablement.
- [`PaneCapabilitiesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java)
  covers role/kind defaults and declared capability precedence.
- [`SlidingRestoreTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SlidingRestoreTest.java)
  covers minimized restore and focus capture when a focused docked pane disappears.
- [`TabDropUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabDropUndoTest.java)
  and [`DockUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java)
  cover manager undo selection/source-state restoration for pointer and programmatic moves.
- [`TabPaneActivationTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/TabPaneActivationTest.java)
  covers focus-driven active view behavior.
- [`ShellRegionHostImplTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellRegionHostImplTest.java)
  covers region FX-thread enforcement, accessibility labels/roles, and frame lifecycle.
- [`DropAccessibilityTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibilityTest.java)
  covers result announcements.
- [`NbfxThemeTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeTest.java)
  covers the bundled high-contrast theme/color scheme.
- [`WindowChromeRuntimeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeRuntimeTest.java)
  covers profile/decoration before show.
- [`WindowActivationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java)
  verifies `show()` and a `toFront()` request; it does not assert `requestFocus()` or actual OS
  activation.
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
