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
# 12. Floating and redocking

**Baseline:** `eda7ea7e96` (`main`).

**Audience:** product code detaching content/groups and shell maintainers changing detached-window lifecycle.

## 12.1 Status at a glance

| Area | Status | Baseline behavior |
|---|---|---|
| `floatContent`, `floatGroup`, `FLOAT`, `redock`, `DockWindow` | **Implemented** | Public operations preserve tab/content identity and return managed floating handles. `DockWindow.title()` and `dispose()` exist on the public handle contract. |
| Policy gating and refusal behavior | **Implemented** | `floatContent`/`floatGroup` throw `IllegalArgumentException` on policy refusal; float/dock gestures announce refusals and return `null`/no mutation; explicit `redock` preflights every tab; close-policy `REDOCK` is policy-preflighted. |
| MAIN group float | **Implemented** | A nonempty `MAIN` group floats its tabs into a new detached window while MAIN stays empty; an empty MAIN rejects with `IllegalArgumentException("The main pane has no content to float")`. |
| `WindowClosePolicy.HIDE/REDOCK/CLOSE_CONTENT` for floating windows | **Implemented** | Native and direct close dispatch through the selected policy; `dispose()` bypasses HIDE/REDOCK policy (after editor confirmation) to release the window for good. |
| `FloatingWindow` stage lifecycle | **Implemented** | Show, hide, policy close, empty-pane close, cleanup, `dispose`, title fallback, and enumeration exist. |
| `WindowActivation` for `DockWindow.show()` | **Implemented** | Main/floating/custom handles call `show`, `toFront`, and `requestFocus`; native focus remains best effort. |
| Split/edge redock of a whole pane | **Implemented** | `DockArea.detach`/`dockDetached` preserve pane identity and group id. |
| Options: owner, modality, title, size, resizable, decoration, icon | **Implemented** | Applied before the floating stage is shown; `WindowOptions.builder` supplies the same validated record. |
| Chrome profiles for floating windows | **Partial** | Effective profile is resolved once before show, drives detached bars/decoration, and is reported in window state; a full per-window `ShellFrame`/region host is still target-only. |
| `WindowOptions.rememberBounds` for floating windows | **Target only** | Still ignored by `FloatingWindow`; detached-pane session persistence is separate and unconditional. |
| Close policy, decoration, resizable and visibility persistence | **Implemented** | Persisted in the pane sidecar and overridden by session schema 2 entries; applied before the restored stage is shown. |
| Original whole-group REDOCK anchor | **Implemented** | Close-policy REDOCK first preflights policy for every open tab, then reattaches at the retained original split/share when the **live** tree/leaf identity still matches; restored anchors use the exact recorded shape plus leaf indexes, then fall back to per-tab homes/MAIN. |
| Undo of float/group float/split-edge/group redock | **Implemented** | Successful gestures record reversible edits; policy refusals record none (exception: context-menu `redockFloatingPane` clears history even on refusal and ignores the result); low-level failures are still not transactional. |
| `FocusController` and `ActiveWindowContext` | **Implemented** | Active window/group and the open-window/showing-window lists are published; stage activation remains best effort. |
| Complete multiwindow session restore | **Implemented** | MAIN, detached and custom windows restore with stable ids; per-window declarative shells remain target-only. |

See [requests and policies](10-docking-requests-and-policies.md) for explicit request acceptance and [main/custom handles](13-main-custom-and-multiwindow-handles.md) for enumeration and custom-window policy behavior.

## 12.2 Public contracts

Sources: [`WindowManager.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowManager.java), [`DockWindow.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockWindow.java), [`WindowOptions.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java), [`WindowClosePolicy.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java).

```java
DockWindow floatContent(ContentId content, WindowOptions options);
DockWindow floatGroup(DockGroupId group, WindowOptions options);
DockResult redock(DockWindow window, DockRequest request);

public interface DockWindow {
    WindowId id();
    default String title() { return id().value(); }
    WindowKind kind();
    Window window();
    LayoutNode layout();
    WindowContent content();
    void show();
    void hide();
    void close();
    default void dispose() { close(); }
    WindowState state();
}

public enum WindowClosePolicy {
    HIDE, REDOCK, CLOSE_CONTENT
}

public record WindowOptions(
        WindowKind kind,
        ShellChromeProfile profile,
        String title,
        ResourceRef icon,
        Window owner,
        boolean modal,
        double width,
        double height,
        boolean resizable,
        boolean rememberBounds,
        WindowDecoration decoration,
        WindowClosePolicy closePolicy) {

    public WindowOptions(WindowKind kind, ShellChromeProfile profile, String title,
            ResourceRef icon, Window owner, boolean modal, double width, double height,
            boolean resizable, boolean rememberBounds, WindowDecoration decoration) {
        this(kind, profile, title, icon, owner, modal, width, height, resizable,
                rememberBounds, decoration, WindowClosePolicy.CLOSE_CONTENT);
    }
}
```

`WindowOptions` requires non-null `kind` and `closePolicy`, plus finite positive width/height. The 11-argument compatibility constructor defaults to `CLOSE_CONTENT`; it does **not** choose the target's floating `REDOCK` default. There is no public options accessor on `DockWindow`, so callers must retain the options they supplied.

`WindowOptions.builder(WindowKind)` is the fluent alternative and constructs the same validated record. The builder rejects a null kind immediately, rejects a null `closePolicy(...)` argument, defaults to `width=900`, `height=650`, `resizable=true`, `modal=false`, `rememberBounds=false`, `closePolicy=CLOSE_CONTENT`, and `null` profile/title/icon/owner/decoration; `build()` validates finite positive dimensions and non-null kind/close policy just like the canonical constructor:

```java
WindowOptions options = WindowOptions.builder(WindowKind.FLOATING)
        .title("Inspector")
        .size(800.0d, 600.0d)
        .resizable(false)
        .rememberBounds(true)
        .closePolicy(WindowClosePolicy.HIDE)
        .build();
```

`DockWindow.title()` defaults to `id().value()`; `FloatingWindow` and `CustomWindow` override it to use a nonblank stage title, then a nonblank `WindowOptions.title()`, then the id. `DockWindow.dispose()` defaults to `close()`; `FloatingWindow`/`CustomWindow` override it to release the window regardless of HIDE/REDOCK policy (`MainDockWindow` inherits the default and therefore uses its close-request path).

## 12.3 `floatContent`

Source: [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

Algorithm:

1. If `content` is open in the content manager, evaluate `allowFloat(content)` (`canDock` with placement `FLOAT`). A policy refusal throws `IllegalArgumentException("Floating is rejected by DockPolicy")` **before** options validation. Content not found in the content manager bypasses this precheck and fails later as not docked.
2. Require non-null options (null throws `NullPointerException`) and `WindowKind.FLOATING`; null content is not rejected here. It reaches the tab lookup in step 4 and throws `IllegalArgumentException("Content is not docked")`.
3. Compute default x/y independently: use the explicit owner, else the current main-area window, else no owner; a finite coordinate gets `+40`, otherwise the fallback is `100`.
4. Resolve the content to an existing tab; failure throws `IllegalArgumentException("Content is not docked")`.
5. If the tab is already in a floating pane:
   - reuse the registered handle, or register the legacy/unregistered floating pane with `defaultFloatingOptions()` if necessary (that raw adoption uses the neutral default options whose profile is `null`, so its `state().profileId()` can be `null`, unlike manager-created/restored handles);
   - call `existing.show()`, which uses `WindowActivation`;
   - return it;
   - **do not re-resolve the profile, reapply options/decoration, or record an undo edit**.
6. Otherwise resolve the effective window options **once**, before mutation and before the stage is shown:
   - start from the supplied `WindowOptions`;
   - resolve a `ShellProfileHint` from the content lookup;
   - resolve the product policy from the shell service lookup;
   - apply `ShellProfileResolver` precedence: explicit profile → hint → product default for `FLOATING` → policy fallback → neutral `floating-editor`;
   - decoration is the explicit option override, else the selected spec decoration, else `NATIVE`.
7. Capture the source location and, for a non-permanent single-tab source, a reversible `GroupSourceState` before mutation.
8. Call `NbfxTabPane.floatTab`:
   - create a new `DETACHED` `NbfxTabPane`, therefore a new stable `nbfx:detached.N` group;
   - choose editor kind when the tab has an `EditorDocument`, otherwise copy the source pane kind;
   - remove the same tab from its source and attach it to the new pane;
   - configure and show a new stage at the requested initial bounds with the effective profile/decoration.
9. Register and return a `FloatingWindow` with the effective options, then record undo:
   - a non-permanent single-tab source records a group-source edit that can recreate the source after disposal;
   - a surviving source group records a tab edit;
   - if neither inverse is representable, undo/redo history is cleared.

`DefaultWindowManager.floatContentAtForGesture(content, x, y)` is the managed pointer/keyboard gesture entry. It first checks `allowFloat`; on refusal it builds the `FLOAT` request, calls `canDock`, announces the reason on the source pane through `DropAccessibility`, and returns `null` without mutating anything. On allowance it creates the window through the same recorded path with default floating options.

The `Tab`, content node, editor document/view, and content-manager entry are preserved. Initial floating creation still uses the direct `stage.show()` path; the activation helper is used when the public handle is shown again. Session restore passes `visible=false` to keep a hidden window unshown and non-activating. The source pane's normal emptiness cleanup runs afterward.

## 12.4 `floatGroup`

Algorithm:

1. If the group resolves to a pane, check every tab with a stable content id and open content through `allowFloat` (`canDock` with placement `FLOAT`). Any policy refusal throws `IllegalArgumentException("Floating is rejected by DockPolicy")`, before options validation and before mutation.
2. Require non-null options (null throws `NullPointerException`) and `WindowKind.FLOATING`; a null group is not rejected here.
3. Resolve the group to an `NbfxTabPane`; null or unknown group throws `IllegalArgumentException("Unknown dock group: " + group)` (so a null group reports `Unknown dock group: null`).
4. **MAIN group:** `floatGroupAt` supports `PaneRole.MAIN` when it has tabs. It copies the current tabs, rejects an empty MAIN with `IllegalArgumentException("The main pane has no content to float")`, creates a **new** `DETACHED` pane via `NbfxTabPane.floatTabs` (editor kind if any tab has an `EditorDocument`; selected tab retained), configures/shows a new stage, and returns the registered handle with a null detach anchor. The original MAIN pane/identity remains empty. The manager path records a custom undo edit that moves still-open tabs back into MAIN and closes/unregisters the detached pane; redo floats the current MAIN group again. Tabs closed while floating are not recreated by undo (`undoingMainGroupFloatReturnsOnlyTabsStillOpen`).
5. If already floating (non-MAIN), reuse/register/show the handle through `WindowActivation`; new options/policy are not reapplied and no edit is recorded. An unregistered legacy floating pane is registered with default `CLOSE_CONTENT` options.
6. Resolve the effective profile/decoration once before detaching, from the selected tab's content lookup and the product policy; an explicit profile still wins over a content hint.
7. For non-MAIN, require the pane to be currently contained in the active `DockArea`. Hidden, minimized, set-aside, detached, or foreign panes fail with `IllegalArgumentException("Dock group is not in the dock area: ...")`.
8. For non-MAIN, call `area.detach(pane)`, which rejects main, sole, non-contained, and set-aside panes and returns the former anchor.
9. Show the **same pane object** (non-MAIN) in a new stage, register a `FloatingWindow` with that anchor and the effective options, and record a whole-group float edit when the anchor is usable. Undo closes the floating window and reattaches the pane at the captured anchor; redo floats the same group again.
10. If no anchor is available for a non-MAIN group, history is cleared rather than recording an inverse that cannot restore the geometry. For MAIN the explicit custom edit above is recorded instead.

The pane role, kind, group id, tabs, content, selected close policy, and effective chrome profile are preserved for a non-MAIN group float. There is no explicit nonempty check in `floatGroup` for non-MAIN panes; a temporarily retained empty docked pane can reach this path. The pointer context-menu float-group action requires a nonempty pane and `DETACHABLE` (MAIN is allowed; an empty MAIN does nothing there). `floatGroupAtForGesture` evaluates the same per-tab `FLOAT` policy; a refusal announces on the pane and returns `null` without creating a window.

The handle stores the live detach anchor **and** the dock-tree shape/leaf snapshot taken at detach. A MAIN group handle has no anchor; its close-policy `REDOCK` therefore goes directly to the per-tab home/MAIN fallback. Restored handles instead re-resolve sidecar leaf indexes against the rebuilt recorded shape, then register the resulting live anchor. Close-policy REDOCK uses that anchor as its first choice after policy preflight; explicit `redock(window, request)` still uses the request's target.

## 12.5 `DockPlacement.FLOAT`

A request with `placement=FLOAT` is accepted only after the normal structural/policy pipeline. It requires a resolvable tab but no target group/area. Execution calls `floatContent` with effective defaults:

```java
new WindowOptions(WindowKind.FLOATING, null, null, null, null,
                  false, 600, 400, true, false, null,
                  WindowClosePolicy.CLOSE_CONTENT);
```

The implementation uses the 11-argument constructor, whose compatibility default is `CLOSE_CONTENT`. That object is then passed through the same effective-profile resolution as `floatContent`: content hint, product policy, and neutral `floating-editor` can supply the profile and decoration, and the resolved values are retained by the handle and reported by `state()`. The result group is the content's new/existing floating group. Policies may reject FLOAT (returning rejected from `dock`) or refine another placement to FLOAT. During `FLOAT` execution, `performDock` calls `floatContent`, which checks `allowFloat`/`canDock` again—an extra policy evaluation after the initial `dock` decision. `DockModifier.FLOAT` alone does nothing. `NEW_WINDOW` remains unsupported.

## 12.6 Floating state machine

```mermaid
stateDiagram-v2
    [*] --> Docked
    Docked --> FloatingShown: floatContent / floatGroup / FLOAT (policy allowed; resolve effective profile; record undo)
    Docked --> Rejected: policy refusal
    FloatingShown --> Hidden: hide or HIDE close
    Hidden --> FloatingShown: show or re-float existing pane (no restyle, no new edit)
    FloatingShown --> ClosePolicy: handle.close or native close
    Hidden --> ClosePolicy: handle.close or native close
    FloatingShown --> Closed: handle.dispose (after editor confirmation)
    Hidden --> Closed: handle.dispose (after editor confirmation)
    state ClosePolicy <<choice>>
    ClosePolicy --> Hidden: HIDE
    ClosePolicy --> RedockOnClose: REDOCK
    ClosePolicy --> LegacyClose: CLOSE_CONTENT
    LegacyClose --> CloseConfirmation: hidden stage uses no-show cleanup
    CloseConfirmation --> FloatingShown: cancel / save failure
    CloseConfirmation --> Closed: confirmed
    state RedockOnClose {
        [*] --> RedockPreflight
        RedockPreflight --> RedockRefused: any open tab rejected
        RedockPreflight --> RedockAnchor: all allowed and anchor usable
        RedockPreflight --> RedockFallback: all allowed and no usable anchor
        RedockAnchor --> Docked: reattach same pane
        RedockFallback --> Docked: move tabs to homes / MAIN
    }
    RedockRefused --> FloatingShown: announce reason; remains live
    RedockRefused --> Hidden: announce reason; remains live
    Closed --> [*]
```

“Live” is not the same as “showing.” Hidden floating windows remain registered in `windows()` and retain their pane/tabs. Restored hidden windows are populated/adopted without `show()` or activation. A rejected explicit `redock(...)` returns to the prior shown/hidden state; close-policy REDOCK has no rejection result, but a policy/target refusal now leaves the window live (shown or hidden) and announces the reason. `handle.dispose()` bypasses HIDE/REDOCK policy after confirming dirty editor documents; a cancelled confirmation leaves the window live.

Successful float, group float (including MAIN group float), split/edge redock, group redock and pointer detach gestures are undoable. Already-floating calls are activation-only and do not restyle or add history. Policy-refused operations record nothing and normally preserve history; the context-menu `redockFloatingPane` path is the exception because it clears undo/redo unconditionally without checking `redockFloatingOnClose`'s result (see §12.9.2).

## 12.7 `FloatingWindow` handle behavior

Source: [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java).

| Member | Behavior |
|---|---|
| `id()` | `WindowId.of("nbfx:window." + pane.groupId().name())`; for `nbfx:detached.3`, the window id is `nbfx:window.detached.3`. |
| `title()` | Nonblank `stage.getTitle()`, else nonblank `options.title()`, else `id().value()`. Tab selection updates the stage title; window lists use this method. |
| `kind()` | `WindowKind.FLOATING`. |
| `window()` | The backing JavaFX `Stage`. |
| `layout()` | `LayoutNode.group(pane.groupId())`; one group, no split. |
| `content().root()` | The floating `NbfxTabPane`. |
| `content().lookup()` | Selected editor document lookup, else selected view provider lookup, else `Lookup.EMPTY`. It does not check whether the stage is focused. |
| `content().saveState()` | `WindowContentState` with `selectedTab` = selected index, clamped to at least zero. |
| `show()` | Calls `WindowActivation.show`: `stage.show()`, `stage.toFront()`, `stage.requestFocus()`. Throws `IllegalStateException` after the handle is closed. |
| `hide()` | Hides without closing; no-op after closed. |
| `close()` | Dispatches through the owner's `WindowClosePolicy` switch; repeated close after closure is a no-op. |
| `dispose()` | Calls `owner.disposeFloatingWindow(this)`: requires this manager, confirms dirty editor documents with `CloseConfirmation.confirmClose` (cancel leaves the window live and returns), bypasses the configured HIDE/REDOCK/CLOSE_CONTENT switch, preserve-closes/closes the floating pane, marks the handle closed, removes it from `floating`, refreshes the window list, and clears undo/redo. Repeated dispose after closure is a no-op. |
| `state()` | One detached `AreaState` plus geometry. View ids are captured; editor tabs are not represented in `AreaState.viewIds`. Manager-created and restored floating handles carry the **effective** profile id resolved before show (explicit, hint, policy or neutral). Exception: a raw already-floating pane adopted through `defaultFloatingOptions()` (legacy/unregistered pane with no resolved profile) reports `profileId = null`. |

The handle retains the effective `WindowOptions` (profile, decoration, close policy, resizable, size, title, icon, owner, modality). `rememberBounds` is retained but still not consulted by the floating-window implementation. `WindowActivation` is a native stage activation helper; logical active window/group tracking is provided separately by `FocusController`/`ActiveWindowContext`.

`dispose()` is the supported way to release a floating window whose policy is `HIDE` or `REDOCK` without invoking that policy; it still runs dirty-editor confirmation (`CloseConfirmation`), unlike a direct `close()` of `CLOSE_CONTENT` which uses the manager's `closeConfirmation` predicate and not the stage confirmation dialog. `disposeFloatingWindow` uses `closeFloatingPane(pane, false)` (the compatibility overload with `showIfHidden=true`); if the window was hidden/never shown this can synchronously show it briefly to run close cleanup. Use `close()` for normal policy dispatch.

## 12.8 Stage construction and options

Sources: [`NbfxTabPane.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

A floating stage uses a `BorderPane` whose center is the pane. If a `WindowEnvironment` supplies detached bars, they are mounted at the top and owned/disposed with the window. The environment receives the **effective** `ShellChromeProfile` before the stage is shown, so detached bars follow the selected floating/product profile rather than always behaving as `main`. The scene is created at the requested width/height. The stage tracks the selected tab title (file name for file-backed editor tabs) and installs navigator-reveal/project-switch shortcuts.

| Option | Floating behavior |
|---|---|
| `kind` | Must be `FLOATING`; otherwise `IllegalArgumentException`. |
| `profile` | Resolved to the effective profile once, before mutation/show, for manager-created/restored floating handles; drives detached bars, decoration default, and `state().profileId()`. Already-floating reuse keeps the existing handle's options; raw unregistered adoption uses `defaultFloatingOptions()` and can report `null`. Full per-window shell frames/regions are not built. |
| `title` | Applied when nonblank before show; later tab selection changes update the stage title. |
| `icon` | Loaded through `Lookup.getDefault().lookup(ClassLoader.class)` using `ResourceRef.path()`. `ResourceRef.module()` is not used here. Missing resource logs a warning; invalid image logs a warning; the default icon remains. |
| `owner` | Applied with `Stage.initOwner` when non-null. Used for default placement even when no implicit owner is set. |
| `modal` | `WINDOW_MODAL` with an owner, otherwise `APPLICATION_MODAL`. |
| `width`/`height` | Initial scene size. |
| `resizable` | Applied with `Stage.setResizable`; also controls whether the undecorated chrome installs a resize grip. |
| `rememberBounds` | **Ignored for floating windows.** Detached-pane session persistence saves stage bounds independently. |
| `decoration` | Explicit `NATIVE`/`UNDECORATED` overrides the selected profile decoration. Null uses the profile spec decoration, then `NATIVE`. |
| `closePolicy` | Stored on the handle, used for direct/native close dispatch, and persisted in the sidecar/session. |

For an `UNDECORATED` floating stage, the configurator installs `DetachedWindowChrome`: a draggable title bar bound to the stage title, a close button that fires `WINDOW_CLOSE_REQUEST`, and optional right/bottom resize grips when `resizable=true`. A restored `UNDECORATED` window gets the same chrome before it is shown.

Default x/y calculation does **not** call `initOwner` implicitly. Icon and decoration are applied before the initial direct `stage.show()`. Hidden restore creates and configures the stage without calling `show()`.

## 12.9 Close policies

```mermaid
flowchart TD
    A[DockWindow.close or native WINDOW_CLOSE_REQUEST] --> B{options.closePolicy}
    B -->|HIDE| H[Consume native request if present; hide; keep handle live]
    B -->|REDOCK| R[Consume native request if present; redockFloatingOnClose]
    B -->|CLOSE_CONTENT| C[Legacy closeFloatingPane false]
    R --> D{empty pane?}
    D -- yes --> F0[Preserve-close; unregister source; closed]
    D -- no --> D2{all fallback destinations resolved?}
    D2 -- no --> E[Announce dock.target.missing; remain live]
    D2 -- yes --> P{canDock preflight passes for every open tab?}
    P -- no --> PR[Announce reason; remain live, no mutation]
    P -- yes --> F{anchor usable?}
    F -- yes --> FA[Preserve-close; reattach same pane at anchor; docked]
    F -- no --> FB[Move tabs to per-tab homes; preserve-close; unregister source; docked]
    C --> G{editor close confirmation}
    G -- cancel --> I[Remain live]
    G -- confirm --> J[WINDOW_HIDDEN cleanup and close handle]
```

### 12.9.1 HIDE

For `WindowClosePolicy.HIDE`:

- A native `WINDOW_CLOSE_REQUEST` is consumed and `hide()` is called.
- Direct `DockWindow.close()` calls the same hide path without firing a native request.
- There is no dirty-editor confirmation and no content close.
- The stage, pane, tabs, content-manager entries, and handle remain live, enumerated, and re-showable.
- A later explicit `redock(...)` still works.

### 12.9.2 REDOCK

For `WindowClosePolicy.REDOCK`:

- A native close request is consumed, then `owner.closeFloatingWindow(this)` invokes `redockFloatingOnClose`.
- Direct `DockWindow.close()` invokes the same helper directly.
- This path does **not** use the public `DockRequest` API and does **not** run dirty-editor confirmation, but it **is policy-preflighted**: before moving anything it calls `canDock` for every tab whose content is still open, using an `INTO_GROUP`/`MOVE` request with `sourceGroup = floating pane group`, `targetArea = anchor role (permanent pane role, else MAIN)` for the anchor branch or the resolved destination pane's role for the fallback branch, `targetGroup = null`, and no modifiers. A rejection leaves the window live and announces the reason.
- Success is an explicit return value, not `Stage.isShowing()`: a hidden window can redock without being shown.

Algorithm for a nonempty pane:

1. Snapshot tabs in source order and remember the selected tab.
2. Determine whether the retained whole-group anchor is usable for the **original anchor** branch:
   - the anchor must be non-null and not a join anchor;
   - a dock-tree shape and leaf snapshot must have been retained at detach/adoption;
   - for a **live** handle, the live area's leaves must still identity-match that snapshot, `DockTrees.sameShape(liveTree, anchorShape)` must hold, and both anchor leaves must still be contained in the area;
   - for a **restored** handle, the sidecar stores leaf **indexes** plus the recorded shape. They are resolved only when the persisted dock tree rebuilt that exact recorded shape; there is no cross-session identity or reorder comparison;
   - a MAIN group float has no anchor (its tabs moved into a new detached pane), so it always takes the fallback branch.
3. If the anchor is not usable, resolve the fallback destination for every tab **before** policy preflight:
   - fallback is the active `DockArea.mainPane()`, else the registered `MAIN`-role pane;
   - each tab uses `NbfxTabPane.homeOf(tab)` only when registered, contained in `tabPanes()`, and not the floating source; otherwise fallback;
   - if any tab has no destination, announce `dock.target.missing` on the floating pane and return false without closing or moving; the native close request has already been consumed and the handle remains live.
4. Policy preflight: for each tab whose content id resolves to open content, call `canDock` with the synthetic `INTO_GROUP` request described above (target area is the anchor's role for anchor branch, destination pane's role for fallback branch). If any decision rejects, announce its reason on the floating pane and return false without mutating layout, closing, or removing the handle.
5. When the anchor is usable, preserve-close the floating stage, `area.reattach(samePane, anchor)`, mark the pane docked, and reselect the remembered tab. The pane object, tabs, role/identity and group id are retained. A hidden/background close selects without activation; a visible focused close selects and fronts normally.
6. In the fallback branch, move tabs to their destinations in source order, appending to each target, preserve-close the stage, mark the handle closed, unregister the source pane when its role is `DETACHED` or `DOCKED`, remove the handle from the map, refresh the window list, clear undo/redo, and reselect the remembered tab.

For an empty pane, the helper happens before destination/ policy resolution: it preserve-closes the stage, marks the handle closed, unregisters the source pane when its role is `DETACHED` or `DOCKED`, removes it from the map, and clears history.

`closeFloatingWindow` only marks/removes/clears history when `redockFloatingOnClose` returns true; a refusal or cancelled confirmation returns false and leaves the handle live with its prior shown/hidden state. A successful redock also refreshes `ActiveWindowContext`'s window list.

**Baseline limitation — context-menu `redockFloatingPane`.** The tab context menu's Dock/Dock Group on a floating pane calls `DefaultWindowManager.redockFloatingPane`, not `closeFloatingWindow`. This helper calls `redockFloatingOnClose(window)` but **ignores its boolean result** and then unconditionally clears `undoStack`/`redoStack`. Consequences:

- a policy/destination refusal leaves the window live (and announced by `redockFloatingOnClose`) but still destroys undo/redo history—the general "refusals leave history unchanged" rule has this exception;
- on success it does not itself mark the handle closed, remove it from `floating`, or refresh the window list. `redockFloatingOnClose` relies on the stage-close `WINDOW_HIDDEN` filter installed by `registerFloating` and/or `closeFloatingWindow` cleanup to do that bookkeeping. For a shown stage `closeFloatingPane` triggers that filter; for a hidden stage the no-show cleanup runs directly and `stage.close()` need not emit `WINDOW_HIDDEN`, so the handle can remain stale in `floating`/`windows()` (especially in the anchor reattach branch where the pane stays registered). Prefer `close()` on a policy/REDOCK window or explicit `redock(window, request)` when cleanup semantics must be checked.

The retained anchor and tree shape are written into the detached-pane sidecar so an original split/share survives restart. On restore, `SessionRestorer` resolves the stored leaf **indexes** only after the persisted dock tree has been rebuilt into the exact recorded shape; partial or restructured trees invalidate the anchor and deterministically use the home/MAIN fallback. Same-shape-but-reordered leaves are **not** detected across the restart because the restored anchor is index-based. Once adopted, the handle's live anchor references the current leaves and later close-policy REDOCK applies the live identity/shape check above. Session geometry/options/visibility override the sidecar, but the sidecar remains authoritative for the anchor.

This is not transactional. Destination and policy checks are preflighted, but a low-level move/reattach failure after earlier mutations is not rolled back.

### 12.9.3 CLOSE_CONTENT

`CLOSE_CONTENT` retains the legacy close path:

1. Direct close calls `closeFloatingPane(pane, false, false)`; a native close request on a showing stage reaches the pane's existing close-request handler.
2. A hidden stage is **not** re-shown. When it is hidden and a close-cleanup runnable is registered, `closeFloatingPane` runs that cleanup directly, then closes the stage. A showing stage follows the normal visible close path and runs cleanup from `WINDOW_HIDDEN`.
3. A native/showing close confirms all editor documents through the pane's close-request handler; programmatic close has already run the manager's confirmation. Cancel consumes the event, clears the closing marker, and leaves the window/handle live.
4. On confirmation, `WINDOW_HIDDEN`/no-show processing runs in this order:
   - the manager's `WINDOW_HIDDEN` **event filter** marks the handle closed, removes it from the floating map, and refreshes the window list (when the event filter runs; hidden no-show cleanup executes the registered cleanup directly);
   - the pane's cleanup (`setOnHidden` or direct no-show runnable) snapshots and clears all closing tabs when content is not preserved, unregisters/releases the detached pane and clears focus tracking;
   - scoped detached commands and disposable bars are disposed;
   - every closing tab—editors **and views**—is passed to the same idempotent `unregisterIfClosed` lifecycle.

No-show cleanup is not editor-only: when `!preserveContent`, the cleanup snapshots all current tabs, temporarily marks the pane with `CLOSING_PANE`, clears `newPane`'s tabs, unregisters/releases the detached pane, and then calls the same idempotent `unregisterIfClosed` lifecycle for **every** closing tab, including view tabs. A view tab routes to the bound `ViewLifecycle.viewClosed`; `ShellApplication.bindViewContentLifecycle` then looks up the open `ViewContent` by id and calls `ContentManager.close(viewContent)` (close + dispose), falling back to `ViewProvider.viewClosed()` when no matching open content exists. Editor tabs route to the editor-close lifecycle/`ContentManager`. Products without a bound lifecycle fall back to the provider/`EditorContext` fallback path.

### 12.9.4 Empty-pane close

Removing the last tab schedules a close on the next FX pulse. If a drag is active, close is deferred until drag teardown and one more pulse to avoid a macOS Cocoa drag-manager crash. A reorder that removes and re-adds a tab before the check keeps the window open. This pane-empty lifecycle sets `CLOSING_WINDOW` before `Stage.close()`; it should not be treated as an explicit `DockWindow.close()` policy call.

### 12.9.5 Redock cleanup mode

`closeFloatingPane(pane, true, false)` is the internal transfer cleanup used by the manager:

- sets `PRESERVE_CONTENT_ON_HIDE`;
- removes the stage close-request handler, bypassing dirty confirmation;
- uses the no-show path: a hidden stage runs its registered cleanup directly and closes without being shown; a showing stage closes normally;
- releases stage resources without unregistering the pane/documents because the caller has already moved the pane or tabs.

Both close-policy REDOCK and explicit `redock(...)` use this preservation mode after placement. (`closeFloatingPane(pane, true)` is a compatibility overload that passes `showIfHidden=true`, but the manager's redock/close paths pass `false`.)

## 12.10 Explicit `redock` validation and algorithms

Source: [`DefaultWindowManager.redockWindow`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

Explicit `redock` is request-based and **does** run `canDock` (and, additionally, per-tab policy preflight before `redockWindow`); close-policy REDOCK also runs policy preflight now. Explicit `redock` ignores the remembered whole-group anchor and uses the request target. Validation order:

1. `redockInternal` requires an owned `FloatingWindow`; otherwise `dock.window.missing`.
2. It snapshots geometry/options/group/selected tab/tabs, then preflights **every tab whose content id resolves to open content** by calling `canDock` with a copy of the request whose `content` is that tab's `ContentId` (all other request fields unchanged). The first rejection is returned without mutation and, from public `redock`, announced on the floating pane. A request with `null` fields/placement can therefore fail during this pass; in particular, in this baseline `redock(window, null)` throws `NullPointerException` during per-tab preflight when any tab has open content, because `redockInternal` dereferences the request before `redockWindow`'s null guard.
3. `redockWindow` checks that the stage exists and the pane is still registered; otherwise `dock.window.missing`.
4. A null request reaching `redockWindow` (when no tab had open content to preflight) returns `dock.request.invalid`.
5. `request.content()` must resolve to a tab in that exact floating pane; otherwise `dock.window.mismatch`.
6. Defensive empty-pane check → `dock.content.missing` (an empty pane fails the representative check as mismatch first).
7. Run `canDock(request)` again, including policies and refined-placement revalidation.
8. For group placements, if the resolved target pane is the floating source pane itself → `dock.target.same`. For split/edge placements, a split target equal to the floating pane rejects as `dock.target.missing` (edge placements ignore the target).

Public `redock` announces any rejected decision on the floating pane through `DropAccessibility` and returns `DockResult.rejected` while leaving the window live and unchanged. After success, a split/edge redock records an edit that floats the same group again at the old geometry; a group placement records an edit that restores the same floating pane and all tabs. A rejected redock records nothing and does not clear history. Both success branches reselect via `selectTabAndMoveToFront`, so explicit redock always activates/fronts the destination (unlike the hidden/background close-policy path).

### 12.10.1 Redock INTO_GROUP / TAB_STRIP / BEFORE / AFTER

1. Resolve/find the target group; missing → `dock.target.missing`.
2. If the target pane is the floating source pane, reject `dock.target.same` without mutation, closing, or unregistering the pane.
3. Snapshot all floating tabs and remember the selected tab (or first).
4. For relative placement, validate `targetContent` in the target pane (self/foreign/missing target content still rejects `dock.target.missing`) and compute the insertion base.
5. Move tabs in source order: append for non-relative placements, or insert at `base + i`.
6. Preserve-close the stage, mark closed, unregister `DETACHED`/`DOCKED` source panes, remove the handle, refresh the window list, select/front the remembered tab, and return the target group.

The previous unsupported self-group redock edge is therefore closed: a group placement targeting the floating pane now returns `dock.target.same` and the window/handle remain intact. This rejection exists in source but has no dedicated automated test in this baseline. For a permanent non-main pane redocked to a different group, the source pane is not unregistered; its old group can remain tracked and empty. Prefer split/edge when preserving that pane/group is intended.

### 12.10.2 Redock SPLIT / EDGE

1. Require the active area and valid split target contained in the area; a split target equal to the floating pane is rejected `dock.target.missing`. Edge placements require only the area.
2. Remember the selected tab.
3. Preserve-close the stage and mark the handle closed.
4. `area.dockDetached(samePane, target)` re-establishes emptiness tracking and inserts the whole pane.
5. Remove the handle, refresh the window list, select/front the remembered tab, and return the pane's existing group id.

No tabs are extracted and no group id changes. The stored detach anchor is not consulted.

### 12.10.3 Unsupported effective placement

`canDock` may allow `FLOAT`, but explicit `redockWindow` has no FLOAT branch and returns `dock.placement.unsupported`. `NEW_WINDOW` is normally rejected during validation.

## 12.11 Errors and failure behavior

| Operation | Failure |
|---|---|
| Null options | `NullPointerException` (unless an open content is first refused by policy in `floatContent`). |
| Options kind not `FLOATING` | `IllegalArgumentException`. |
| Policy refuses `floatContent`/`floatGroup` | `IllegalArgumentException("Floating is rejected by DockPolicy")` before mutation/options validation (open content only). |
| Null content | `IllegalArgumentException("Content is not docked")` from `floatContent`. |
| Content open but not dockable | `IllegalArgumentException` from `floatContent`. |
| Null/unknown/non-area group | `IllegalArgumentException` (`Unknown dock group: null` for a null group). |
| Empty MAIN group float | `IllegalArgumentException("The main pane has no content to float")`. |
| Custom `REDOCK` policy | Rejected by `createCustomWindow`; see chapter 13. |
| `show()` after close/redock | `IllegalStateException`. |
| `dispose()` after close | No-op (FloatingWindow/CustomWindow). |
| `dispose()` dirty editor confirmation cancelled | Window/handle remain live; no close or removal. |
| Wrong manager/non-floating/stale explicit-redock handle | Rejected `dock.window.missing`. |
| Representative content not in window | Rejected `dock.window.mismatch`. |
| Missing explicit-redock target/area, split target equal to floating pane | Rejected `dock.target.missing`. |
| Explicit redock group target equal to floating pane | Rejected `dock.target.same`. |
| Null explicit-redock request with open content | `NullPointerException` during per-tab preflight in this baseline; without open-content tabs reaches `dock.request.invalid` in `redockWindow`. |
| Missing/invalid icon | Warning; window still opens with default icon. |
| Close-policy REDOCK with no destinations | Announces `dock.target.missing`; native request consumed, handle remains live. |
| Close-policy REDOCK policy refusal | Announces reason; native request consumed, no mutation, handle remains live. |

There is no rollback if a low-level stage/dock operation throws after mutation.

## 12.12 Examples

### Float with HIDE, then explicitly redock

```java
WindowOptions options = new WindowOptions(
        WindowKind.FLOATING, null, "Inspector", null, null,
        false, 500, 350, true, false, WindowDecoration.UNDECORATED,
        WindowClosePolicy.HIDE);

DockWindow floating = windows.floatContent(contentId, options);
floating.close();                     // hides; handle remains live
floating.show();                      // WindowActivation: show + front + focus request

DockGroupId target = windows.primary(PaneRole.NAVIGATOR).orElseThrow();
DockRequest request = new DockRequest(
        contentId, windows.groupOf(contentId).orElse(null),
        null, target, null,
        DockPlacement.INTO_GROUP, TransferMode.MOVE, Set.of());
DockResult result = windows.redock(floating, request);
```

### Close-policy REDOCK

```java
WindowOptions options = new WindowOptions(
        WindowKind.FLOATING, null, "Inspector", null, null,
        false, 500, 350, true, false, WindowDecoration.NATIVE,
        WindowClosePolicy.REDOCK);

DockWindow floating = windows.floatContent(contentId, options);
floating.close(); // native close: policy preflight for every open tab, then original anchor first, then homeOf/MAIN fallback
// For a HIDE/REDOCK window, floating.dispose() instead confirms editors and releases it regardless of policy
// (a repeated close()/dispose() after closure is a no-op).
```

### Float Group on MAIN

```java
DockGroupId mainGroup = windows.primary(PaneRole.MAIN).orElseThrow();
DockWindow floating = windows.floatGroup(mainGroup,
        WindowOptions.builder(WindowKind.FLOATING)
                .title("Editors")
                .size(700, 450)
                .build());
// MAIN is now empty; the tabs live in a new detached pane. Undo moves still-open tabs back to MAIN.
```

## 12.13 Focus, ownership, and persistence

- Content ownership never changes during float/redock. The content manager remains the close/dispose owner.
- `FocusController` tracks the active window and group from real stage focus; `ActiveWindowContext` publishes `activeWindow`, `activeGroup`, and the read-only MAIN-first `openWindows` list (the service also maintains a showing-window subset used by cycling commands and window-list/visibility updates). `WindowActivation` remains best-effort OS activation.
- Public handle `show()` requests native activation; initial floating creation still directly shows the stage. Hidden restore never shows the stage or publishes its selection as active.
- Close-policy REDOCK remembers/reselects the previous tab and suppresses destination activation when the floating window was hidden/background. Explicit `redock(window, request)` remembers/reselects too, but always uses `selectTabAndMoveToFront`, so it **does** front/activate the destination even when the floating window was hidden. The tab context-menu Dock/Dock Group path uses `redockFloatingPane`, which has the ignored-result/history and hidden-pane stale-handle limitation documented in §12.9.2.
- `DockWindow.title()` is used by window lists/switchers and falls back from stage title to configured title to id. `DockWindow.dispose()` releases floating/custom windows regardless of HIDE/REDOCK policy; `close()` remains policy-dispatched. `MainDockWindow.hide()` routes to `close()`, which fires `WINDOW_CLOSE_REQUEST` and honors a veto (see [chapter 13](13-main-custom-and-multiwindow-handles.md#134-main-window-adapter)).
- Detached panes use the `DETACHED` neutral capability default, which includes `DETACHABLE` (as well as `CLOSABLE`, `MOVABLE`, `REORDERABLE`, `ACCEPTS_DROPS`; no maximize/minimize). The `FloatingWindow` handle reflects those pane capabilities; see [chapter 11](11-docking-operations-and-pane-behavior.md#1164-pane-capabilities-and-context-actions).
- Detached bars receive the effective floating profile and are disposed on actual close, not plain hide. The IDE's detached chrome narrows that profile with its legacy reduced menus/toolbars rather than replacing its id with `main`.
- `FloatingWindow.state()` is a snapshot, not the complete persisted session entry. Manager-created and restored handles report the effective profile id; a raw already-floating pane adopted with `defaultFloatingOptions()` can report `null`. It also reports view ids/selection and geometry; the session/sidecar additionally persist close policy, decoration, resizable, visibility and the whole-group redock anchor.
- `WindowClosePolicy`, decoration, profile id, resizability and visibility **are** persisted for detached panes. Session schema 2 options override the sidecar, while the sidecar keeps tabs, content and the redock anchor. Custom windows differ: their sidecar stores live state only (visibility/bounds/rememberBounds/payload/layout) and the provider's current options own presentation; see [chapter 13](13-main-custom-and-multiwindow-handles.md#137-custom-window-persistence-and-provider-restoration).
- `WindowOptions.rememberBounds` is still **ignored for floating windows**. Detached-pane bounds are persisted by the window session regardless of that flag.
- A full per-window declarative `ShellFrame`/region host for floating windows is still target-only; the implemented profile effect is decoration, bars and state metadata.
- Custom windows cannot use `WindowClosePolicy.REDOCK`; creation/restoration rejects it.

## 12.14 Tests and source map

- [`WindowManagerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java) — FLOAT requests, content/group float including MAIN group float and undo, policy-refused float/redock announcements, per-tab redock/close-policy REDOCK preflight, hide/show/close, floating HIDE and REDOCK close behavior, original-anchor redock, partial/restructured/reordered fallback, hidden no-activation fallback, and open/showing window list.
- [`PaneCapabilitiesTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java) — detached defaults include `DETACHABLE`; slide pane has no detach/maximize; MAIN Float Group capability check.
- [`WindowChromeRuntimeTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeRuntimeTest.java) — effective float profile resolution before show, undo/redo retention, detached bars receiving the profile, mixed groups, content hints, custom windows, and failure-before-mutation.
- [`WindowChromeProfilesTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfilesTest.java) — explicit/hint/product/neutral effective options and ambiguity failure.
- [`SessionRestorerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java) — detached profile/options/visibility/anchor restore, session overrides, hidden restore, stable ids.
- [`DockUndoTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java) — float/group-float/split-edge/group redock undo, source restoration, and invalidation.
- [`AppStateLayoutTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateLayoutTest.java) — sidecar floating options, redock anchors, pruning/remapping.
- [`WindowActivationTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java) — show and `toFront`; no native-focus/logical-context assertion.
- [`DockWindowContractTest.java`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockWindowContractTest.java) — 11-argument options default to `CLOSE_CONTENT`; null close policy is rejected; window-id grammar/state copying.
- [`ShellProfileApiTest.java`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileApiTest.java) — `WindowOptions.builder` matches the canonical record and validates dimensions.
- [`NbfxTabPaneFloatTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPaneFloatTest.java) — source kind, preserved registration, hidden detached configuration, profile before show, double-show rejection, detached drag-out, normal close unregister.
- [`DropAccessibilityTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibilityTest.java) — refusal announcement text/help.
- [`DockAreaTest.java`](../../../nbfx-platform/nbfx.platform.workspace/test/unit/src/org/netbeans/modules/nbfx/platform/workspace/DockAreaTest.java) — detach/redock geometry and invalid pane/target rejection.
- [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`CustomWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java), [`DetachedWindowChrome.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DetachedWindowChrome.java), [`AppState.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java), [`WindowOptions.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java).

## 12.15 Current versus target

`WindowClosePolicy` is **Implemented** for floating windows, and profile/decoration/close policy/resizability/visibility and the original redock anchor are persisted. `floatContent`/`floatGroup` enforce `DockPolicy` with `IllegalArgumentException`, gesture refusals announce and return `null`, explicit `redock` preflights every open tab (including `dock.target.same` rejection), and close-policy REDOCK is policy-preflighted before preferring the original whole-group anchor and then per-tab home/MAIN fallback. MAIN group float is supported for nonempty MAIN, `DockWindow.title()`/`dispose()` exist, and `WindowOptions.builder` supplies validated options. `FocusController`/`ActiveWindowContext` and complete MAIN/detached/custom session restore now exist.

Remaining target gaps: internal FLOAT still defaults to `CLOSE_CONTENT` rather than `REDOCK`; close-policy REDOCK remains a direct transfer rather than returning an explicit policy-aware `DockRequest` result; MAIN close does not cascade its close policy to owned windows; `WindowOptions.rememberBounds` is still ignored for floating; and floating windows get effective profile decoration/bars but not a full per-window `ShellFrame`/region host. See [current-to-target migration](27-current-to-target-migration.md).
