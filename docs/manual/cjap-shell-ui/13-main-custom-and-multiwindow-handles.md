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
# 13. Main, custom, and multiwindow handles

**Baseline:** `9146a8487d` (C3-5q).
**Audience:** product developers creating custom windows and maintainers working on enumeration, close, or persistence.

## 13.1 Status at a glance

| Area | Status | Baseline behavior |
|---|---|---|
| Main-window `DockWindow` adapter | **Implemented** | `windows()` exposes the live main stage first when the dock area is attached to a stage. |
| Floating-window handles and enumeration | **Implemented** | Hidden windows remain live; closed/stale handles are removed. |
| Custom `DockWindow` over `WindowContent` | **Implemented** | Arbitrary unparented JavaFX content can be hosted in a stage. |
| Exactly-once custom content host close | **Partial** | A closed guard and `finally` removal implement the intent, but coverage remains a boolean-flag close, not repeated/native/programmatic races. |
| `windows()` order | **Implemented** | Main, then floating creation order, then custom creation order. |
| Duplicate custom ids and attached-root rejection | **Implemented** | Duplicate ids are checked within the custom-window map; roots with a scene or parent are rejected. |
| Remembered custom bounds and safe options | **Implemented** | Bounds, visibility, profile, title, decoration, close policy and resizability persist by stable `WindowId`, with off-screen fallback. |
| Custom content/layout restoration | **Implemented** | `CustomWindowProvider` restores fresh content from an opaque `WindowContentState` payload plus layout; safe options and visibility are merged before show. |
| Missing or ambiguous custom provider | **Implemented** | The window is skipped for this launch and its descriptor/payload is retained for a later launch. |
| Complete multiwindow persistence | **Implemented** | Session schema 2 persists MAIN/floating/custom visibility, safe options and stable ids; sidecars keep tab/layout/content payloads. Session entries override sidecar options. |
| Per-window declarative shell frames/regions | **Target only** | Custom windows have effective profile/decoration and action context, but no per-window `ShellFrame` or region host. |
| `WindowClosePolicy` for custom windows | **Implemented** | HIDE keeps the window live; CLOSE_CONTENT uses dispose-once/stage close; REDOCK is rejected at creation and sanitized out of persisted state. MAIN still has no policy cascade. |
| Close-policy persistence and owner-window cascade | **Partial** | Custom/floating close policy is persisted; MAIN close still does not apply it to owned windows. |
| `FocusController` and active-window context | **Implemented** | Active window/group, open-window list, custom `LookupComponent` context, and window cycling exist. |
| Hide/close window commands | **Implemented** | Window-menu commands act on the active non-MAIN window through its `DockWindow` close/hide policy. |

See [floating and redocking](12-floating-and-redocking.md) for floating-specific lifecycle and [window state and persistence](07-window-state-and-persistence.md) for the legacy state system.

## 13.2 Handle and content contracts

Sources: [`DockWindow.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockWindow.java), [`WindowContent.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContent.java), [`WindowContentState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContentState.java), [`WindowId.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowId.java), [`WindowOptions.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java), [`WindowClosePolicy.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java).

```java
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

public interface WindowContent extends AutoCloseable {
    Node root();
    Lookup lookup();
    WindowContentState saveState();
    @Override default void close();
}

public record WindowContentState(WindowId windowId, LayoutNode layout,
                                 Map<String, String> payload) {
    public static WindowContentState empty(WindowId windowId, LayoutNode layout);
}

public record WindowId(String namespace, String name) {
    public static WindowId of(String value);
    public String value();
}
```

- `WindowId` requires `namespace:name`; each part uses `[A-Za-z0-9][A-Za-z0-9._-]*`. Product ids are case-sensitive.
- `WindowContentState` requires a window id and payload, defensively copies the payload, and permits a null layout for custom content.
- `WindowContent.close()` is explicitly a **host-resource** release hook. It is not a replacement for `ContentManager.close`/`Content.dispose`.
- `layout()` is a snapshot. Custom windows return null; main/floating return live-derived group/split snapshots.
- `WindowKind` is `MAIN`, `FLOATING`, or `CUSTOM`.

`WindowManager.createCustomWindow` signature:

```java
DockWindow createCustomWindow(WindowId id, WindowOptions options,
                              WindowContent content);
```

Session restoration adds two SPI contracts:

```java
public interface CustomWindowProvider {
    boolean supports(WindowId id);
    CustomWindowRestoration restore(WindowId id, WindowContentState state);
}

public record CustomWindowRestoration(WindowOptions options, WindowContent content) {
    // options.kind must be CUSTOM; closePolicy must not be REDOCK
}
```

At most one provider may support a given id. `state` carries the last best-effort `WindowContentState` payload and layout; both may be stale or absent, so implementations must tolerate that. The returned content root must be unattached. The shell owns the returned content's host lifecycle; domain content close remains product-owned. Providers run on the JavaFX Application Thread.

## 13.3 Window enumeration model

Source: [`DefaultWindowManager.windows()`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

```mermaid
flowchart TD
    A[windows] --> B{active area has Scene with Stage window?}
    B -- no --> C[mainWindow = null; omit main]
    B -- yes --> D{cached adapter matches root, area, stage?}
    D -- no --> E[create MainDockWindow adapter]
    D -- yes --> F[reuse adapter]
    E --> G[add main first]
    F --> G
    G --> H[iterate floating map in insertion order]
    H --> I{pane still registered?}
    I -- no --> J[prune stale handle]
    I -- yes --> K[add floating handle even if hidden]
    J --> L[iterate custom map in insertion order]
    K --> L
    L --> M[add live custom handles even if hidden]
    M --> N[return List.copyOf]
```

Actual order:

```text
1. MainDockWindow          only when the active DockArea is in a Scene backed by a Stage
2. FloatingWindow(s)       LinkedHashMap insertion/creation order; hidden included
3. CustomWindow(s)         LinkedHashMap insertion/creation order; hidden included
```

Important limits:

- Enumeration is manager-local bookkeeping, not `Window.getWindows()` and not a global OS-window list.
- The main handle is omitted before the area is attached to a stage, or after the active runtime is disposed.
- A hidden main/floating/custom window remains “live” and enumerated.
- Closing a custom window removes it; recreating the same id later appends it at the end of custom order.
- Stale floating entries are pruned when their pane is no longer tracked.
- Custom ids are checked only against other **custom** ids. A custom id equal to the main or a floating window id is not rejected by this implementation, so global cross-kind id uniqueness is not guaranteed.
- `ActiveWindowContext.openWindows()` is a separate, read-only, MAIN-first observable list of live window ids. It is refreshed whenever the manager's window set changes, always keeps at least MAIN, and drives Next/Previous Window. `windows()` remains the way to obtain handles.

Window identities are stable: MAIN is `nbfx:window.main`, a floating window derives its id from its stable detached `DockGroupId`, and a custom window keeps the product-supplied `WindowId`. Restored detached group ids are reserved at startup and re-used only when still available.

## 13.4 Main-window adapter

Source: [`MainDockWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindow.java).

| Member | Behavior |
|---|---|
| `id()` | `nbfx:window.main`. |
| `kind()` | `MAIN`. |
| `window()` | The shell's `Stage`. |
| `content().root()` | The runtime `SlidingArea`, not the whole custom/default frame root. |
| `layout()` | Converts the **current** `DockArea.tree()` to `LayoutNode.Group`/`Split`, pairing depth-first leaves with each pane's unique group id. |
| `show()` / `hide()` | `show()` uses `WindowActivation` (`show`, `toFront`, `requestFocus`); `hide()` directly hides. A closed main stage can be shown again. |
| `close()` | Direct `Stage.close()`; the adapter itself has no `WindowClosePolicy` dispatch or owned-window cascade. |
| `state()` | Live visible pane/view snapshots merged with shell geometry/profile state. |
| `content().lookup()` | Empty unless the main stage is focused; then uses global `ActiveComponentContext` and its active component lookup. |
| `content().saveState()` | Empty payload with the main id and current layout. |

### 13.4.1 Layout/state limitations

- Only current `area.leaves()` are converted. Hidden empty permanent panes and minimized panes are not leaves; the slide pane is not part of the dock tree.
- While maximized, the area's current root is the maximized pane, so the adapter's layout snapshot reflects that shown shape, not the set-aside tree.
- `AreaState.viewIds` contains only tabs with nonblank view ids. Editor documents are not represented there.
- Geometry comes from finite values in the shell snapshot supplier, falling back to stage geometry. `ShellApplication.snapshot()` preserves normal restore bounds while maximized.
- `maximized`, `profileId`, and `viewState` come from that shell snapshot. The adapter does not create a `SessionState` or include floating/custom windows.

The main adapter is cached until its `SlidingArea`, `DockArea`, or `Stage` identity changes.

## 13.5 Custom-window lifecycle

Sources: [`CustomWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java), [`DefaultWindowManager.createCustomWindow`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

```mermaid
flowchart TD
    A[createCustomWindow] --> B{id, options, content non-null?}
    B -- no --> X1[NullPointerException]
    B -- yes --> C{options.kind == CUSTOM?}
    C -- no --> X2[IllegalArgumentException]
    C -- yes --> D{closePolicy == REDOCK?}
    D -- yes --> X3[IllegalArgumentException: Custom windows cannot redock content]
    D -- no --> E{custom id already live?}
    E -- yes --> X4[IllegalArgumentException]
    E -- no --> F[compute default or remembered bounds]
    F --> G[construct CustomWindow]
    G --> H{content.root non-null and unparented?}
    H -- no --> X5[NPE for null / IAE if attached]
    H -- yes --> I[create Stage and Scene; apply stylesheet/theme/options]
    I --> J[put in custom map]
    J --> K[WindowActivation.show and return handle]
    K --> L{close or native close request}
    L --> M{closePolicy?}
    M -->|HIDE| N[consume native request if needed; hide and save bounds; remain live]
    N --> K
    M -->|CLOSE_CONTENT| O[dispose once]
    O --> P[save bounds if enabled]
    P --> Q[content.close]
    Q --> R[finally remove from manager]
    R --> S[closed handle; show throws IllegalStateException]
```

### 13.5.1 Creation rules

`createCustomWindow` checks, in order:

1. Non-null id, options, and content.
2. `options.kind() == WindowKind.CUSTOM`.
3. `options.closePolicy() != WindowClosePolicy.REDOCK`; otherwise `IllegalArgumentException("Custom windows cannot redock content")`.
4. No existing live custom entry with the same id.
5. Resolve the effective profile/decoration once through the same runtime adapter as floating windows: explicit profile → content hint → product default for `CUSTOM` (neutral `presentation`) → policy fallback → neutral; explicit decoration wins, else spec decoration, else `NATIVE`.
6. Read the sidecar descriptor (`AppState.CustomWindowState`) for visibility and, when `rememberBounds` is true, remembered bounds. A missing descriptor means visible.
7. Construct `CustomWindow`, which requires a non-null root with both `root.getScene() == null` and `root.getParent() == null`.

The root is mounted as follows:

- If it is already a `Parent`, it becomes the scene root directly.
- Otherwise it is wrapped in a `StackPane`.
- The scene gets the tab-pane stylesheet and legacy `NbfxTheme.apply(scene)`.
- The shared stage configurator applies owner, modality, title, decoration, icon, resizability, x, and y before show. Custom windows do not use `DetachedWindowChrome`; they may legitimately have no dock area.
- The handle is inserted into the custom map, focus/active-component wiring is installed, the window list is refreshed, and the stage is shown only when the sidecar says visible. Creation clears undo/redo history.

A null root throws `NullPointerException`; an attached root throws `IllegalArgumentException`. Close does not detach the root from its old scene, so reusing the same `WindowContent` root after close may still fail the attached-root check unless the product detaches it.

### 13.5.2 Hide versus close

- `hide()` hides the stage, saves remembered bounds when enabled, and leaves the content/handle live. The persisted descriptor records `visible=false`, so the next launch restores it hidden without showing or stealing focus.
- `show()` uses `WindowActivation.show` (`show`, `toFront`, `requestFocus`) on the same stage; after CLOSE_CONTENT disposal it throws `IllegalStateException`.
- With `WindowClosePolicy.HIDE`, direct `close()` simply hides. A native close request is consumed and hides as well—no confirmation or content close occurs, and the handle remains enumerated/re-showable.
- With `WindowClosePolicy.CLOSE_CONTENT`, direct `close()` clears the stage close-request handler, calls `dispose()`, then closes the stage. A native close request calls `dispose()` and JavaFX performs normal stage closing.
- `dispose()` sets `closed=true` before calling `content.close()`, saves bounds, and removes the handle in a `finally` block. Manager removal also prunes the persisted descriptor so a closed window cannot resurrect.
- Therefore CLOSE_CONTENT invokes `content.close()` at most once per handle even if close is repeated or native/programmatic paths race on the FX thread.
- If `content.close()` throws, the exception propagates, but manager removal still happens. In the programmatic CLOSE_CONTENT path, the subsequent `stage.close()` is not reached because `dispose()` threw.

The Window-menu `Hide Window` and `Close Window` commands act on the active custom/floating window through the same `DockWindow.hide()`/`close()` methods, so a custom `HIDE` policy makes `Close Window` hide rather than dispose. Both commands are disabled while the active window is MAIN.

Duplicate-id rejection applies to hidden windows too. Once close/dispose removes the entry, the id can be reused with a fresh unattached root.

## 13.6 `WindowContent` ownership rules

A product implementation should:

- return a stable root that is unparented at creation;
- return a current `Lookup` for its own actions/context;
- return an immutable/opaque `WindowContentState` from `saveState()`;
- use `close()` to release resources owned by the **window host integration** (subscriptions, renderers, adapters);
- separately arrange content-manager close/dispose for domain content.

The custom adapter captures `content.saveState()` during session capture, not on every hide. `CustomWindow.state()` reports shell geometry and the effective profile only; it does not embed the opaque payload. The manager persists the last successful payload/layout in the custom sidecar and, on restore, passes it to the provider as `WindowContentState(windowId, layout, payload)`.

While a custom stage is focused, the shell publishes its `WindowContent.lookup()` as an `ActiveComponent.LookupComponent`, so the global action context follows custom content as well as editors/views. On hiding, the previous selection-bearing component is restored. `NbfxGlobalContextProvider` adds the active `WindowId`/`DockGroupId` to that global context, enabling window-scoped actions. `ShellCommandsProvider` only consumes `ActiveWindowContext` for command enablement and hide/close/cycle callbacks; it does not add context entries.

`WindowOptions.profile` is now resolved to the effective profile before the custom stage is shown; it drives `state().profileId()` and the effective decoration. No profile-specific regions or `ShellFrame` are mounted yet.

## 13.7 Custom-window persistence and provider restoration

Sources: [`AppState.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java), [`CustomWindowStateTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java), [`SessionRestorer.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorer.java).

Two persistence layers cooperate:

1. **Session schema 2** (`ViewStateStore`/`SessionState`) stores every live window's stable id/kind, `WindowState`, visibility and safe options (title, decoration, close policy, resizable, rememberBounds). It is the all-window source of truth when present.
2. **`AppState` sidecar** stores the custom-window descriptor and content sidecars: visibility, geometry, rememberBounds, profile id, title, decoration, close policy, resizability, opaque `WindowContentState` payload and layout. It also keeps descriptors for provider-unresolved windows.

On restore, the session entry overrides the sidecar's geometry and safe options when the corresponding fields are present. The sidecar remains authoritative for the opaque payload/layout. Entries written before options were persisted keep the sidecar visibility instead of defaulting to visible.

### 13.7.1 Sidecar representation

`AppState.CustomWindowState` is:

```java
public record CustomWindowState(WindowId id, boolean visible, WindowBounds bounds,
        boolean rememberBounds, String profileId, String title,
        WindowDecoration decoration, WindowClosePolicy closePolicy,
        Boolean resizable, Map<String, String> contentState, LayoutNode layout) {}
```

The descriptor is stored under a fixed-length hashed key derived from the stable `WindowId`, with the raw id in a companion `.id` key. Payloads and layouts are chunked and generation-tagged, so long ids and large payloads round-trip without colliding. Reads are strict: malformed size/fields skip only that descriptor; an unreadable snapshot is preserved rather than treated as “no windows.” A persisted `REDOCK` close policy is sanitized to null/product default because custom windows cannot redock.

`captureCustomWindows` writes only live custom handles, calls `content.saveState()` when available, falls back to the previous payload/layout on failure, and re-adds still-unresolved descriptors so temporary provider failures do not delete saved windows. Explicit close removes the descriptor and its payload/layout sidecars. A closed window cannot be resurrected by legacy bounds.

### 13.7.2 Remembered bounds

When `options.rememberBounds()` is true and the sidecar/session has bounds, `AppState.clampBounds` applies:

1. Width/height that are missing, non-finite or non-positive are replaced by the detached defaults (`900 × 650`), capped by the screen-union size.
2. Finite positive sizes are retained but **shrunk to the screen-union width/height** when oversized.
3. x/y that are non-finite, or a rectangle that intersects no screen, are repositioned.
4. Repositioning first centers the window on the union of all screen visual bounds.
5. If that union-centered rectangle still intersects no screen, it centers on the primary screen's visual bounds.
6. Use the resulting x/y/width/height instead of product defaults; retain every other option.

`clampBounds` therefore both defaults invalid sizes and shrinks valid oversized ones; it does not preserve a window larger than the screen union. Invalid sidecar descriptors are skipped before this point; session geometry falls back per field. Bounds save on custom hide and dispose when `rememberBounds` is true. Width/height must be finite and positive to be written. Preferences are flushed immediately; flush failures are logged rather than preventing close. Maximized/iconic state is not stored for custom windows.

### 13.7.3 Provider restoration algorithm

```mermaid
flowchart TD
    A[read custom sidecar descriptors] --> B[session CUSTOM entry?]
    B -- yes --> C[override geometry/safe options/visibility]
    B -- no --> D[keep sidecar]
    C --> E[find providers supporting id]
    D --> E
    E --> F{exactly one?}
    F -- no --> G[skip; retain descriptor]
    F -- yes --> H[provider.restore id + WindowContentState]
    H --> I[merge product defaults with persisted options]
    I --> J[resolve effective profile/decoration]
    J --> K[construct + register + wire focus]
    K --> L{visible?}
    L -- yes --> M[show without explicit front/focus]
    L -- no --> N[remain hidden; no show/activation]
    M --> O[remove unresolved id]
    N --> O
    H -- failure --> P[close partial content/stage, retain descriptor]
```

`restoreCustomWindows(appState, session)` has different ordering depending on the restore path:

- **Normal deferred restore** (nonempty layout and a `ContentManager`): `openEditors` runs first; then, on a later FX pulse, `applyLayout(applySession(layout, session))`, `restoreViews`, `openStartupViews`, and finally `restoreCustomWindows`; `focusActivePane` runs last so the saved focus wins.
- **Empty-layout or no-`ContentManager` path**: `openStartupViews`, then `restoreCustomWindows` immediately, then the completion callback with a `null` focused document.

Within `restoreCustomWindows`:

1. Read all sidecar descriptors; on a snapshot-read failure, preserve them and stop.
2. Track every descriptor id as unresolved.
3. Merge the matching CUSTOM session entry (geometry/options/visibility) over the sidecar; an invalid entry falls back to the sidecar.
4. Skip an id that is already live.
5. Discover all `CustomWindowProvider`s and call `supports(id)` (exceptions from one provider are logged and skipped).
6. Require exactly one supporter:
   - none → skip and retain the descriptor;
   - more than one → skip as ambiguous and retain the descriptor.
7. Build `WindowContentState(id, sidecar.layout, sidecar.payload)` and call `provider.restore(id, state)`.
8. Merge the returned product defaults with persisted safe options: persisted profile resolves through the registry, else the product profile; title/decoration/closePolicy/resizable/rememberBounds fall back per field; geometry uses remembered bounds when enabled.
9. Resolve the effective profile/decoration once, construct `CustomWindow`, put it in the map, wire focus/active context and refresh the window list.
10. Show only when persisted `visible` is true. Visible restores appear without an explicit front/focus request; hidden restores are neither shown nor activated.
11. On success remove the id from the unresolved set. On failure, close the partially created stage/content, retain the descriptor, and log.
12. Restoring a custom window clears undo/redo history.

The provider may receive stale payload and layout from different saves. It must return fresh unattached content and current product options; the shell owns the returned host lifecycle.

## 13.8 `WindowState` snapshots in this baseline

Sources: [`WindowState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowState.java), [`AreaState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/AreaState.java).

```java
public record WindowState(List<AreaState> areas, double x, double y,
                          double width, double height, boolean maximized,
                          Map<String, String> viewState, String profileId) {
    public WindowState(List<AreaState> areas, double x, double y,
                       double width, double height, boolean maximized,
                       Map<String, String> viewState); // profileId = null
    public static WindowState empty();
}

public record AreaState(String areaId, List<String> viewIds, String activeViewId,
                        double x, double y, double width, double height,
                        boolean detached) {
    public static AreaState docked(String areaId, List<String> viewIds,
                                   String activeViewId);
}
```

- Collections are defensively copied.
- Docked `AreaState` geometry is `NaN`; detached geometry is concrete.
- `WindowState.empty()` uses NaN geometry, no areas/payloads/profile, and `maximized=false`.
- Custom `state()` has no areas, current stage geometry, `maximized=false`, empty view state, and the **effective** profile id.
- Main/floating snapshots were described in chapters 12 and 13.4.
- `SessionState` is the all-window model: exactly one canonical MAIN entry, unique stable ids, optional active id, and per-window safe options. `WindowSink.snapshotSession()` captures it, `WindowSystem.save()` persists it through `ViewStateStore`, and `DefaultWindowSystem` preserves loaded non-MAIN entries until the sink reports them.
- `WindowSystem` itself exposes lifecycle methods (`load`, `save`, `resetLayout`), not a `snapshot()`; the JavaFX sink supplies `snapshot()`/`snapshotSession()`.

## 13.9 Options and chrome boundaries

The shared stage configurator applies `WindowOptions` to custom stages exactly as described for floating stages, with these important differences:

- `kind` must be `CUSTOM`, not `FLOATING`.
- `rememberBounds` is implemented through `AppState`/session for custom windows.
- `closePolicy` may be `HIDE` or `CLOSE_CONTENT`; `REDOCK` is rejected before construction and sanitized out of restored state.
- The effective profile is resolved before show (explicit → content hint → product `CUSTOM` default/fallback → neutral `presentation`) and its decoration applies unless explicitly overridden.
- `WindowActivation.show` is best-effort native activation; `FocusController`/`ActiveWindowContext` provide the logical active window/group separately.

Still not implemented for custom windows:

- a full per-window declarative `ShellFrame` or DOCK region host;
- per-window `ShellContext`, theme scope, or region contribution mounting;
- automatic product content factories beyond the explicit `CustomWindowProvider` SPI;
- icon/owner/modality restoration (these remain product-owned and are not persisted);
- MAIN close cascading its close policy to owned custom windows.

## 13.10 Example: product-owned custom window

```java
import java.util.Map;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.shell.*;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

final class InspectorContent implements WindowContent {
    private final WindowId id;
    private final StackPane root = new StackPane();

    InspectorContent(WindowId id) { this.id = id; }

    @Override public StackPane root() { return root; }
    @Override public Lookup lookup() { return Lookups.singleton("inspector"); }

    @Override
    public WindowContentState saveState() {
        return new WindowContentState(id, null, Map.of("section", "details"));
    }

    @Override public void close() {
        // Release host subscriptions/renderers here.
        // Domain Content close/dispose remains a separate responsibility.
    }
}

// JavaFX Application Thread:
WindowId id = WindowId.of("product:window.inspector");
WindowOptions options = new WindowOptions(
        WindowKind.CUSTOM, null, "Inspector", null, null,
        false, 500, 350, true, true, WindowDecoration.NATIVE,
        WindowClosePolicy.CLOSE_CONTENT);

DockWindow window = windows.createCustomWindow(
        id, options, new InspectorContent(id));

window.hide();  // still enumerated, bounds saved when enabled
window.show();
window.close(); // content.close() once; removed from windows()
```

Use a fresh unparented root for each creation. If the content itself is a generic `Content` managed elsewhere, do not assume `WindowContent.close()` will close it.

## 13.11 Errors and invariants

| Case | Result |
|---|---|
| Null id/options/content | `NullPointerException`. |
| Non-CUSTOM kind | `IllegalArgumentException`. |
| Custom `REDOCK` close policy | `IllegalArgumentException("Custom windows cannot redock content")`. |
| Duplicate live custom id | `IllegalArgumentException`. |
| Null content root | `NullPointerException`. |
| Root already has scene or parent | `IllegalArgumentException`. |
| Invalid dimensions | `WindowOptions` constructor throws `IllegalArgumentException`. |
| `show()` after custom close | `IllegalStateException`. |
| Repeated custom close | No-op; content host close is not repeated. |
| Missing/invalid icon | Warning; creation/show continues with default icon. |
| Preferences flush failure | Logged; close/removal continues. |

Ownership invariants:

- The manager owns handle registration/enumeration, not domain content.
- The product owns `WindowContent` resources and must implement its host cleanup; `CustomWindowProvider` recreates fresh content on restore.
- `AppState` owns the custom descriptor/sidecars (safe options, visibility, geometry, opaque payload/layout); `ViewStateStore` session schema 2 owns the all-window snapshot and overrides sidecar safe options.
- Main-window close does not dispatch `WindowClosePolicy` or cascade to floating/custom windows. Any broader shutdown behavior belongs to the shell shutdown lifecycle, not this adapter contract.
- Hiding/closing the active window falls back logically to MAIN through `FocusController`; floating/custom windows remain live when hidden unless their close policy disposes/hides them.

## 13.12 Tests and source map

- [`CustomWindowTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java) — create/enumerate/hide/show, duplicate id, attached root, one close with a boolean closed flag, custom HIDE, custom REDOCK rejection, hidden restore, and remembered bounds across managers.
- [`CustomWindowStateTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java) — descriptor round-trip/pruning, safe options, opaque payload/layout, chunking/generations, malformed fallbacks, session override rules, unresolved retention, and snapshot-read failures.
- [`SessionRestorerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java) — provider restore, visible/hidden restore, missing/ambiguous providers, failure cleanup, session-safe options, stable ids, and all-window restore.
- [`ShellSessionSnapshotTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java) — all live windows, missing MAIN synthesis, duplicate/reserved filtering, active fallback, safe option capture.
- [`ShellIdentityReservationTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellIdentityReservationTest.java) — reserved detached group ids and collision handling.
- [`WindowManagerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java) — main state merge, main-before-floating order, hidden-main retention, floating close behavior.
- [`ShellCommandsProviderTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java) — Hide/Close enablement for the active non-MAIN window, open-window list, cycling wrap.
- [`FocusControllerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java) — active window/group and window fallback.
- [`NbfxGlobalContextProviderTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProviderTest.java) — custom `LookupComponent` content drives the global action context; active window/group are carried.
- [`DockWindowContractTest.java`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockWindowContractTest.java) — window-id grammar, opaque state copying, and the 11-argument `WindowOptions` default/null-policy contract.
- [`WindowActivationTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java) — `WindowActivation.show` shows and requests `toFront`; it does not verify native focus or logical context.
- [`ViewStateStore`](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/ViewStateStore.java), [`MainDockWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindow.java), [`CustomWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java), [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

## 13.13 Current versus target

The [target reference](../../reference/cjap-shell-ui.md#8-windows-and-chrome-profiles) expects one `DockRuntime` to coordinate MAIN/FLOATING/CUSTOM windows, per-window chrome profiles, explicit close policy, deterministic focus, and `WindowStateStore` ownership of `SessionState`. This baseline now restores custom windows through providers from opaque payload/layout plus session-safe options, persists stable ids/visibility/close policy, publishes active window/group and custom lookup context, and supports window hide/close/cycling.

`WindowClosePolicy` is **Implemented** for floating/custom stages: floating supports HIDE/REDOCK/CLOSE_CONTENT, while custom supports HIDE/CLOSE_CONTENT and rejects REDOCK. `FocusController` and close-policy persistence now exist. Remaining target gaps are the full per-window declarative `ShellFrame`/region host, MAIN close-policy cascade, and product-owned icon/owner/modality restoration. Do not conflate the all-window session with a complete per-window shell composition. See [current-to-target migration](27-current-to-target-migration.md).
