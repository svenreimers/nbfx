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

**Baseline:** `9146a8487d` (C3-5q).

**Audience:** product code detaching content/groups and shell maintainers changing detached-window lifecycle.

## 12.1 Status at a glance

| Area | Status | Baseline behavior |
|---|---|---|
| `floatContent`, `floatGroup`, `FLOAT`, `redock`, `DockWindow` | **Implemented** | Public operations preserve tab/content identity and return managed floating handles. |
| `WindowClosePolicy.HIDE/REDOCK/CLOSE_CONTENT` for floating windows | **Implemented** | Native and direct close dispatch through the selected policy. |
| `FloatingWindow` stage lifecycle | **Implemented** | Show, hide, policy close, empty-pane close, cleanup, and enumeration exist. |
| `WindowActivation` for `DockWindow.show()` | **Implemented** | Main/floating/custom handles call `show`, `toFront`, and `requestFocus`; native focus remains best effort. |
| Split/edge redock of a whole pane | **Implemented** | `DockArea.detach`/`dockDetached` preserve pane identity and group id. |
| Options: owner, modality, title, size, resizable, decoration, icon | **Implemented** | Applied before the floating stage is shown. |
| Chrome profiles for floating windows | **Partial** | Effective profile is resolved once before show, drives detached bars/decoration, and is reported in window state; a full per-window `ShellFrame`/region host is still target-only. |
| `WindowOptions.rememberBounds` for floating windows | **Target only** | Still ignored by `FloatingWindow`; detached-pane session persistence is separate and unconditional. |
| Close policy, decoration, resizable and visibility persistence | **Implemented** | Persisted in the pane sidecar and overridden by session schema 2 entries; applied before the restored stage is shown. |
| Original whole-group REDOCK anchor | **Implemented** | Close-policy REDOCK reattaches at the retained original split/share when the **live** tree/leaf identity still matches; restored anchors use the exact recorded shape plus leaf indexes, then fall back to per-tab homes/MAIN. |
| Undo of float/group float/split-edge/group redock | **Implemented** | Successful gestures record reversible edits; low-level failures are still not transactional. |
| `FocusController` and `ActiveWindowContext` | **Implemented** | Active window/group and the open-window list are published; stage activation remains best effort. |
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
    WindowKind kind();
    Window window();
    LayoutNode layout();
    WindowContent content();
    void show();
    void hide();
    void close();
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

## 12.3 `floatContent`

Source: [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

Algorithm:

1. Require non-null options (null throws `NullPointerException`) and `WindowKind.FLOATING`; null content is not rejected here. It reaches the tab lookup in step 3 and throws `IllegalArgumentException("Content is not docked")`.
2. Compute default x/y independently: use the explicit owner, else the current main-area window, else no owner; a finite coordinate gets `+40`, otherwise the fallback is `100`.
3. Resolve the content to an existing tab; failure throws `IllegalArgumentException("Content is not docked")`.
4. If the tab is already in a floating pane:
   - reuse the registered handle, or register the legacy floating pane with `defaultFloatingOptions()` if necessary;
   - call `existing.show()`, which uses `WindowActivation`;
   - return it;
   - **do not re-resolve the profile, reapply options/decoration, or record an undo edit**.
5. Otherwise resolve the effective window options **once**, before mutation and before the stage is shown:
   - start from the supplied `WindowOptions`;
   - resolve a `ShellProfileHint` from the content lookup;
   - resolve the product policy from the shell service lookup;
   - apply `ShellProfileResolver` precedence: explicit profile → hint → product default for `FLOATING` → policy fallback → neutral `floating-editor`;
   - decoration is the explicit option override, else the selected spec decoration, else `NATIVE`.
6. Capture the source location and, for a non-permanent single-tab source, a reversible `GroupSourceState` before mutation.
7. Call `NbfxTabPane.floatTab`:
   - create a new `DETACHED` `NbfxTabPane`, therefore a new stable `nbfx:detached.N` group;
   - choose editor kind when the tab has an `EditorDocument`, otherwise copy the source pane kind;
   - remove the same tab from its source and attach it to the new pane;
   - configure and show a new stage at the requested initial bounds with the effective profile/decoration.
8. Register and return a `FloatingWindow` with the effective options, then record undo:
   - a non-permanent single-tab source records a group-source edit that can recreate the source after disposal;
   - a surviving source group records a tab edit;
   - if neither inverse is representable, undo/redo history is cleared.

The `Tab`, content node, editor document/view, and content-manager entry are preserved. Initial floating creation still uses the direct `stage.show()` path; the activation helper is used when the public handle is shown again. Session restore passes `visible=false` to keep a hidden window unshown and non-activating. The source pane's normal emptiness cleanup runs afterward.

## 12.4 `floatGroup`

Algorithm:

1. Require non-null options (null throws `NullPointerException`) and `WindowKind.FLOATING`; a null group is not rejected here.
2. Resolve the group to an `NbfxTabPane`; null or unknown group throws `IllegalArgumentException("Unknown dock group: " + group)` (so a null group reports `Unknown dock group: null`).
3. Reject `PaneRole.MAIN` with `IllegalArgumentException("The main pane cannot be floated")`.
4. If already floating, reuse/register/show the handle through `WindowActivation`; new options/policy are not reapplied and no edit is recorded. An unregistered legacy floating pane is registered with default `CLOSE_CONTENT` options.
5. Resolve the effective profile/decoration once before detaching, from the selected tab's content lookup and the product policy; an explicit profile still wins over a content hint.
6. Require the pane to be currently contained in the active `DockArea`. Hidden, minimized, set-aside, detached, or foreign panes fail with `IllegalArgumentException("Dock group is not in the dock area: ...")`.
7. Call `area.detach(pane)`, which rejects main, sole, non-contained, and set-aside panes and returns the former anchor.
8. Show the **same pane object** in a new stage, register a `FloatingWindow` with that anchor and the effective options, and record a whole-group float edit when the anchor is usable. Undo closes the floating window and reattaches the pane at the captured anchor; redo floats the same group again.
9. If no anchor is available, history is cleared rather than recording an inverse that cannot restore the geometry.

The pane role, kind, group id, tabs, content, selected close policy, and effective chrome profile are preserved. There is no explicit nonempty check in `floatGroup`; a temporarily retained empty docked pane can reach this path. The pointer context-menu float-group action does require a nonempty pane.

The handle stores the live detach anchor **and** the dock-tree shape/leaf snapshot taken at detach. Restored handles instead re-resolve sidecar leaf indexes against the rebuilt recorded shape, then register the resulting live anchor. Close-policy REDOCK uses that anchor as its first choice; explicit `redock(window, request)` still uses the request's target.

## 12.5 `DockPlacement.FLOAT`

A request with `placement=FLOAT` is accepted only after the normal structural/policy pipeline. It requires a resolvable tab but no target group/area. Execution calls `floatContent` with effective defaults:

```java
new WindowOptions(WindowKind.FLOATING, null, null, null, null,
                  false, 600, 400, true, false, null,
                  WindowClosePolicy.CLOSE_CONTENT);
```

The implementation uses the 11-argument constructor, whose compatibility default is `CLOSE_CONTENT`. That object is then passed through the same effective-profile resolution as `floatContent`: content hint, product policy, and neutral `floating-editor` can supply the profile and decoration, and the resolved values are retained by the handle and reported by `state()`. The result group is the content's new/existing floating group. Policies may reject FLOAT or refine another placement to FLOAT. `DockModifier.FLOAT` alone does nothing. `NEW_WINDOW` remains unsupported.

## 12.6 Floating state machine

```mermaid
stateDiagram-v2
    [*] --> Docked
    Docked --> FloatingShown: floatContent / floatGroup / FLOAT (resolve effective profile; record undo)
    FloatingShown --> Hidden: hide or HIDE close
    Hidden --> FloatingShown: show or re-float existing pane (no restyle, no new edit)
    FloatingShown --> ClosePolicy: handle.close or native close
    Hidden --> ClosePolicy: handle.close or native close
    state ClosePolicy <<choice>>
    ClosePolicy --> Hidden: HIDE
    ClosePolicy --> RedockOnClose: REDOCK
    ClosePolicy --> LegacyClose: CLOSE_CONTENT
    LegacyClose --> CloseConfirmation: hidden stage uses no-show cleanup
    CloseConfirmation --> FloatingShown: cancel / save failure
    CloseConfirmation --> Closed: confirmed
    RedockOnClose --> Docked: original anchor usable
    RedockOnClose --> Docked: per-tab homes / MAIN fallback
    RedockOnClose --> FloatingShown: no destination while shown
    RedockOnClose --> Hidden: no destination while hidden
    Closed --> [*]
```

“Live” is not the same as “showing.” Hidden floating windows remain registered in `windows()` and retain their pane/tabs. Restored hidden windows are populated/adopted without `show()` or activation. A rejected explicit `redock(...)` returns to the prior shown/hidden state; close-policy REDOCK has no rejection result and can leave the window live when no destination exists.

Successful float, group float, split/edge redock, group redock and pointer detach gestures are undoable. Already-floating calls are activation-only and do not restyle or add history.

## 12.7 `FloatingWindow` handle behavior

Source: [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java).

| Member | Behavior |
|---|---|
| `id()` | `WindowId.of("nbfx:window." + pane.groupId().name())`; for `nbfx:detached.3`, the window id is `nbfx:window.detached.3`. |
| `kind()` | `WindowKind.FLOATING`. |
| `window()` | The backing JavaFX `Stage`. |
| `layout()` | `LayoutNode.group(pane.groupId())`; one group, no split. |
| `content().root()` | The floating `NbfxTabPane`. |
| `content().lookup()` | Selected editor document lookup, else selected view provider lookup, else `Lookup.EMPTY`. It does not check whether the stage is focused. |
| `content().saveState()` | `WindowContentState` with `selectedTab` = selected index, clamped to at least zero. |
| `show()` | Calls `WindowActivation.show`: `stage.show()`, `stage.toFront()`, `stage.requestFocus()`. Throws `IllegalStateException` after the handle is closed. |
| `hide()` | Hides without closing; no-op after closed. |
| `close()` | Dispatches through the owner's `WindowClosePolicy` switch; repeated close after closure is a no-op. |
| `state()` | One detached `AreaState` plus geometry. View ids are captured; editor tabs are not represented in `AreaState.viewIds`. `profileId` is the **effective** profile id resolved before show (explicit, hint, policy or neutral), not just an explicitly supplied option. |

The handle retains the effective `WindowOptions` (profile, decoration, close policy, resizable, size, title, icon, owner, modality). `rememberBounds` is retained but still not consulted by the floating-window implementation. `WindowActivation` is a native stage activation helper; logical active window/group tracking is provided separately by `FocusController`/`ActiveWindowContext`.

## 12.8 Stage construction and options

Sources: [`NbfxTabPane.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

A floating stage uses a `BorderPane` whose center is the pane. If a `WindowEnvironment` supplies detached bars, they are mounted at the top and owned/disposed with the window. The environment receives the **effective** `ShellChromeProfile` before the stage is shown, so detached bars follow the selected floating/product profile rather than always behaving as `main`. The scene is created at the requested width/height. The stage tracks the selected tab title (file name for file-backed editor tabs) and installs navigator-reveal/project-switch shortcuts.

| Option | Floating behavior |
|---|---|
| `kind` | Must be `FLOATING`; otherwise `IllegalArgumentException`. |
| `profile` | Resolved to the effective profile once, before mutation/show; drives detached bars, decoration default, and `state().profileId()`. Full per-window shell frames/regions are not built. |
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
    R --> D{all tab destinations resolved?}
    D -- no --> E[Silently return; native request already consumed]
    D -- yes --> F[Move tabs to per-tab homes; preserve-close; unregister source; activate previous tab]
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
- This path **bypasses `DockPolicy`, `canDock`, `DockRequest`, and dirty-editor confirmation**. It is not the same operation as explicit `redock(window, request)`.
- Success is an explicit return value, not `Stage.isShowing()`: a hidden window can redock without being shown.

Algorithm for a nonempty pane:

1. Snapshot tabs in source order and remember the selected tab.
2. If the handle has a retained whole-group anchor, first try the **original anchor**:
   - the anchor must be non-null and not a join anchor;
   - a dock-tree shape and leaf snapshot must have been retained at detach/adoption;
   - for a **live** handle, the live area's leaves must still identity-match that snapshot, `DockTrees.sameShape(liveTree, anchorShape)` must hold, and both anchor leaves must still be contained in the area;
   - for a **restored** handle, the sidecar stores leaf **indexes** plus the recorded shape. They are resolved only when the persisted dock tree rebuilt that exact recorded shape; there is no cross-session identity or reorder comparison.
3. When the anchor is usable, preserve-close the floating stage, `area.reattach(samePane, anchor)`, mark the pane docked, and reselect the remembered tab. The pane object, tabs, role/identity and group id are retained. A hidden/background close selects without activation; a visible focused close selects and fronts normally.
4. Otherwise use the fallback destination algorithm:
   - fallback is the active `DockArea.mainPane()`, else the registered `MAIN`-role pane;
   - resolve **every** destination before moving anything; each tab uses `NbfxTabPane.homeOf(tab)` only when registered and not the floating source, else fallback;
   - if any tab has no destination, return silently without closing or moving; a native close request has already been consumed.
5. In the fallback branch, move tabs to their destinations in source order, appending to each target, preserve-close the stage, mark the handle closed, unregister the source pane when its role is `DETACHED` or `DOCKED`, remove the handle from the map, and reselect the remembered tab.

For an empty pane, the helper preserve-closes the stage, marks the handle closed, unregisters the source pane when its role is `DETACHED` or `DOCKED`, and removes it from the map.

The retained anchor and tree shape are written into the detached-pane sidecar so an original split/share survives restart. On restore, `SessionRestorer` resolves the stored leaf **indexes** only after the persisted dock tree has been rebuilt into the exact recorded shape; partial or restructured trees invalidate the anchor and deterministically use the home/MAIN fallback. Same-shape-but-reordered leaves are **not** detected across the restart because the restored anchor is index-based. Once adopted, the handle's live anchor references the current leaves and later close-policy REDOCK applies the live identity/shape check above. Session geometry/options/visibility override the sidecar, but the sidecar remains authoritative for the anchor.

This is not transactional. Destination resolution is preflighted, but a low-level move/reattach failure after earlier mutations is not rolled back.

### 12.9.3 CLOSE_CONTENT

`CLOSE_CONTENT` retains the legacy close path:

1. Direct close calls `closeFloatingPane(pane, false, false)`; a native close request on a showing stage reaches the pane's existing close-request handler.
2. A hidden stage is **not** re-shown. When it is hidden and a close-cleanup runnable is registered, `closeFloatingPane` runs that cleanup directly, then closes the stage. A showing stage follows the normal visible close path and runs cleanup from `WINDOW_HIDDEN`.
3. A native/showing close confirms all editor documents through the pane's close-request handler; programmatic close has already run the manager's confirmation. Cancel consumes the event, clears the closing marker, and leaves the window/handle live.
4. On confirmation, `WINDOW_HIDDEN`/no-show processing runs in this order:
   - the manager's `WINDOW_HIDDEN` **event filter** marks the handle closed and removes it from the floating map;
   - the pane's `setOnHidden` handler removes the non-primary pane from tracked panes and clears `lastFocusedPane`/`activePane` references;
   - scoped detached commands and disposable bars are disposed;
   - editor documents still present are unregistered.

This is not a uniform generic `ContentManager.close` for every tab. View tabs are not explicitly removed or view-closed by the stage-hidden handler. Products needing uniform content close must use the content/view lifecycle deliberately.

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

Explicit `redock` is request-based and **does** run `canDock`; close-policy REDOCK does not. It ignores the remembered whole-group anchor and uses the request target. Validation order:

1. Handle must be an owned `FloatingWindow`; otherwise `dock.window.missing`.
2. Stage must exist and pane remain registered; otherwise `dock.window.missing`.
3. Null request → `dock.request.invalid`.
4. `request.content()` must resolve to a tab in that exact floating pane; otherwise `dock.window.mismatch`.
5. Defensive empty-pane check → `dock.content.missing` (normally the representative check returns mismatch first for an empty pane).
6. Run `canDock`, including policies and refined-placement revalidation.

After success, a split/edge redock records an edit that floats the same group again at the old geometry; a group placement records an edit that restores the same floating pane and all tabs. A rejected redock records nothing. Both branches reselect via `selectTabAndMoveToFront`, so explicit redock always activates/fronts the destination (unlike the hidden/background close-policy path).

### 12.10.1 Redock INTO_GROUP / TAB_STRIP / BEFORE / AFTER

1. Resolve/find the target group; missing → `dock.target.missing`.
2. Snapshot all floating tabs and remember the selected tab (or first).
3. For relative placement, validate `targetContent` in the target pane and compute the insertion base.
4. Move tabs in source order: append for non-relative placements, or insert at `base + i`.
5. Preserve-close the stage, mark closed, unregister `DETACHED`/`DOCKED` source panes, remove the handle, select/front the remembered tab, and return the target group.

**Unsupported baseline edge — self-group redock.** No validation rejects a target group equal to the floating source pane. `INTO_GROUP`/`TAB_STRIP`, or `BEFORE`/`AFTER` with a target tab in that pane, reorder tabs in place, then preserve-close the stage and may unregister a still-nonempty `DETACHED`/`DOCKED` pane. The result is accepted and the handle closes. Do not issue self-group redocks; choose another group or split/edge.

For a permanent non-main pane redocked to a different group, the source pane is not unregistered; its old group can remain tracked and empty. Prefer split/edge when preserving that pane/group is intended.

### 12.10.2 Redock SPLIT / EDGE

1. Require the active area and valid split target.
2. Remember the selected tab.
3. Preserve-close the stage and mark the handle closed.
4. `area.dockDetached(samePane, target)` re-establishes emptiness tracking and inserts the whole pane.
5. Remove the handle, select/front the remembered tab, and return the pane's existing group id.

No tabs are extracted and no group id changes. The stored detach anchor is not consulted.

### 12.10.3 Unsupported effective placement

`canDock` may allow `FLOAT`, but explicit `redockWindow` has no FLOAT branch and returns `dock.placement.unsupported`. `NEW_WINDOW` is normally rejected during validation.

## 12.11 Errors and failure behavior

| Operation | Failure |
|---|---|
| Null options | `NullPointerException`. |
| Options kind not `FLOATING` | `IllegalArgumentException`. |
| Null content | `IllegalArgumentException("Content is not docked")` from `floatContent`. |
| Content open but not dockable | `IllegalArgumentException` from `floatContent`. |
| Null/unknown/main/non-area group | `IllegalArgumentException` (`Unknown dock group: null` for a null group). |
| Custom `REDOCK` policy | Rejected by `createCustomWindow`; see chapter 13. |
| `show()` after close/redock | `IllegalStateException`. |
| Wrong manager/non-floating/stale explicit-redock handle | Rejected `dock.window.missing`. |
| Representative content not in window | Rejected `dock.window.mismatch`. |
| Missing explicit-redock target/area | Rejected `dock.target.missing`. |
| Missing/invalid icon | Warning; window still opens with default icon. |
| Close-policy REDOCK with no destinations | Silent return; native request consumed, handle remains live. |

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
floating.close(); // original whole-group anchor first; per-tab homeOf/MAIN fallback; no DockPolicy/confirmation
```

## 12.13 Focus, ownership, and persistence

- Content ownership never changes during float/redock. The content manager remains the close/dispose owner.
- `FocusController` tracks the active window and group from real stage focus; `ActiveWindowContext` publishes `activeWindow`, `activeGroup`, and the read-only MAIN-first `openWindows` list. `WindowActivation` remains best-effort OS activation.
- Public handle `show()` requests native activation; initial floating creation still directly shows the stage. Hidden restore never shows the stage or publishes its selection as active.
- Close-policy REDOCK remembers/reselects the previous tab and suppresses destination activation when the floating window was hidden/background. Explicit `redock(window, request)` remembers/reselects too, but always uses `selectTabAndMoveToFront`, so it **does** front/activate the destination even when the floating window was hidden.
- Detached bars receive the effective floating profile and are disposed on actual close, not plain hide. The IDE's detached chrome narrows that profile with its legacy reduced menus/toolbars rather than replacing its id with `main`.
- `FloatingWindow.state()` is a snapshot, not the complete persisted session entry. It reports the effective profile id, view ids/selection and geometry; the session/sidecar additionally persist close policy, decoration, resizable, visibility and the whole-group redock anchor.
- `WindowClosePolicy`, decoration, profile id, resizability and visibility **are** persisted for detached panes. Session schema 2 options override the sidecar, while the sidecar keeps tabs, content and the redock anchor.
- `WindowOptions.rememberBounds` is still **ignored for floating windows**. Detached-pane bounds are persisted by the window session regardless of that flag.
- A full per-window declarative `ShellFrame`/region host for floating windows is still target-only; the implemented profile effect is decoration, bars and state metadata.
- Custom windows cannot use `WindowClosePolicy.REDOCK`; creation/restoration rejects it.

## 12.14 Tests and source map

- [`WindowManagerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java) — FLOAT requests, content/group float, hide/show/close, floating HIDE and REDOCK close behavior, original-anchor redock, partial/restructured/reordered fallback, hidden no-activation fallback, and main-first enumeration.
- [`WindowChromeRuntimeTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeRuntimeTest.java) — effective float profile resolution before show, undo/redo retention, detached bars receiving the profile, mixed groups, content hints, custom windows, and failure-before-mutation.
- [`WindowChromeProfilesTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfilesTest.java) — explicit/hint/product/neutral effective options and ambiguity failure.
- [`SessionRestorerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java) — detached profile/options/visibility/anchor restore, session overrides, hidden restore, stable ids.
- [`DockUndoTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java) — float/group-float/split-edge/group redock undo, source restoration, and invalidation.
- [`AppStateLayoutTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateLayoutTest.java) — sidecar floating options, redock anchors, pruning/remapping.
- [`WindowActivationTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java) — show and `toFront`; no native-focus/logical-context assertion.
- [`DockWindowContractTest.java`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockWindowContractTest.java) — 11-argument options default to `CLOSE_CONTENT`; null close policy is rejected.
- [`NbfxTabPaneFloatTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPaneFloatTest.java) — source kind, preserved registration, hidden detached configuration, profile before show, double-show rejection, normal close unregister.
- [`DockAreaTest.java`](../../../nbfx-platform/nbfx.platform.workspace/test/unit/src/org/netbeans/modules/nbfx/platform/workspace/DockAreaTest.java) — detach/redock geometry and invalid pane/target rejection.
- [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`CustomWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java), [`DetachedWindowChrome.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DetachedWindowChrome.java), [`AppState.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java).

## 12.15 Current versus target

`WindowClosePolicy` is **Implemented** for floating windows, and profile/decoration/close policy/resizability/visibility and the original redock anchor are persisted. Close-policy REDOCK prefers the original whole-group anchor when the live tree/leaf identity still matches (restored anchors are index-based against the exact recorded shape), then uses per-tab home/MAIN fallback. `FocusController`/`ActiveWindowContext` and complete MAIN/detached/custom session restore now exist.

Remaining target gaps: internal FLOAT still defaults to `CLOSE_CONTENT` rather than `REDOCK`; close-policy REDOCK remains a direct transfer rather than a policy-aware `DockRequest`; MAIN close does not cascade its close policy to owned windows; `WindowOptions.rememberBounds` is still ignored for floating; and floating windows get effective profile decoration/bars but not a full per-window `ShellFrame`/region host. See [current-to-target migration](27-current-to-target-migration.md).
