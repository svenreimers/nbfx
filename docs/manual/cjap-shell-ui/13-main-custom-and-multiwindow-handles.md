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

**Baseline:** `08877bb6ad` (`main`).
**Audience:** product developers creating custom windows and maintainers working on enumeration, close, or persistence.

## 13.1 Status at a glance

| Area | Status | Baseline behavior |
|---|---|---|
| Main-window `DockWindow` adapter | **Implemented** | `windows()` exposes the live main stage first when the dock area is attached to a stage. `hide()` routes through `close()`; `close()` fires `WINDOW_CLOSE_REQUEST` and honors a veto; `title()` falls back to the id; layout dividers are normalized. |
| Floating-window handles and enumeration | **Implemented** | Hidden windows remain live; closed/stale handles are removed; `title()` and policy-bypassing `dispose()` exist. |
| Custom `DockWindow` over `WindowContent` | **Implemented** | Arbitrary unparented JavaFX content can be hosted in a stage. |
| Embedded host theme on custom windows | **Implemented** | With a `HostTheme` in the embedded shell lookup, the custom window scene receives an explicit live host-theme scope, follows `themeProperty()` changes, releases on hide/dispose and reapplies on show; without a `HostTheme` it stays theme-neutral. |
| Exactly-once custom content host close | **Implemented** | Constructor close-event filter, `closed`/`disposing` guards, and `finally` removal give one content close per FX-thread close/dispose path; bounds/content close failures are logged and cleanup continues. |
| `windows()` order | **Implemented** | Main, then floating creation order, then custom creation order. |
| Duplicate custom ids and attached-root rejection | **Implemented** | Duplicate ids are checked within the custom-window map (hidden included); roots with a scene or parent are rejected; id is reusable after close/dispose. |
| Explicit custom creation visibility | **Implemented** | `createCustomWindow` always shows the new window; only automatic `restoreCustomWindows` honors persisted `visible=false`. |
| Remembered custom bounds and descriptor state | **Partial** | Custom descriptor stores only live state (visibility, bounds, rememberBounds, payload/layout); remembered bounds use off-screen clamping. Presentation options live in the provider's current `WindowOptions`. |
| Custom content/layout restoration | **Implemented** | `CustomWindowProvider` restores fresh content from an opaque `WindowContentState` payload plus layout; geometry/visibility/rememberBounds come from session/sidecar, while provider current options own profile/title/decoration/policy/resizability. |
| Missing or ambiguous custom provider | **Implemented** | The window is skipped for this launch and its descriptor/payload is retained for a later launch. |
| Complete multiwindow persistence | **Implemented** | Session schema 2 persists MAIN/floating/custom visibility, safe options and stable ids; sidecars keep tab/layout/content payloads. Detached sidecars/session options override presentation; custom restore ignores persisted presentation options. Future schema/descriptor versions are preserved. |
| Per-window declarative shell frames/regions | **Target only** | Custom windows have effective profile/decoration and action context, but no per-window `ShellFrame` or region host. |
| `WindowClosePolicy` for custom windows | **Implemented** | HIDE keeps the window live through `close()`; CLOSE_CONTENT uses dispose-once/stage close; REDOCK is rejected at creation and sanitized out of persisted state. `dispose()` bypasses HIDE to release the identity. MAIN still has no policy cascade. |
| Close-policy persistence and owner-window cascade | **Partial** | Detached close policy is persisted; custom presentation/policy is provider-owned; MAIN close still does not apply close policy to owned windows. |
| `FocusController` and active-window context | **Implemented** | Active window/group, open-window list plus showing subset, custom `LookupComponent` context, window list menu, Close Other Windows, and showing-only cycling exist. |
| Hide/close window commands | **Implemented** | Window-menu commands act on the active non-MAIN window through its `DockWindow` close/hide policy; Close Other Windows closes all non-MAIN windows except the active one and stops only when close leaves a stage showing (veto/cancelled confirmation). HIDE-policy windows hide successfully, remain live, and the batch continues. |

See [floating and redocking](12-floating-and-redocking.md) for floating-specific lifecycle and [window state and persistence](07-window-state-and-persistence.md) for the legacy state system.

## 13.2 Handle and content contracts

Sources: [`DockWindow.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockWindow.java), [`WindowContent.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContent.java), [`WindowContentState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContentState.java), [`WindowId.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowId.java), [`WindowOptions.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java), [`WindowClosePolicy.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java).

```java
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
- `DockWindow.title()` returns a never-blank display title: stage title when nonblank, else configured options title (floating/custom), else the stable id. `DockWindow.dispose()` defaults to `close()`; floating and custom handles override it to release the window regardless of HIDE/REDOCK policy. Main inherits the default and therefore uses its close-request path.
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
- `ActiveWindowContext.openWindows()` is a separate, read-only, MAIN-first observable list of live window ids. It is refreshed whenever the manager's window set changes (window creation/restore, stage showing/hidden changes, redock/removal, stale pruning, shell startup), always keeps at least MAIN, and includes hidden windows. The `ActiveWindowContextService` also maintains an internal **showing** subset used by `ShellCommandsProvider` only for Next/Previous **enablement** (and close/hide behavior); the actual cycle filters `manager.windows()` by `isShowing()`. If the active id is not in that showing list, `cycle` uses index 0 and then applies the step: Next selects the second showing window and Previous selects the last. The public interface exposes only `openWindows()`. `windows()` remains the way to obtain handles, including `title()`.
- Window-list and Close Other behavior: `WindowListMenuFactory` (Window menu position 8, separator before) builds one radio item per id in `openWindows()` using `DockWindow.title()`, marks the active window, calls `show()` on selection, and follows open-window, active-window, and stage-title changes. `CLOSE_OTHER_WINDOWS` is enabled while `openWindows()` contains a non-MAIN id other than the active id; running it calls `close()` on every non-MAIN window except the active one in `windows()` order and stops only if `close()` leaves the stage showing (veto or cancelled confirmation). HIDE-policy windows hide successfully, remain live, and the batch continues. MAIN is never closed.

Window identities are stable: MAIN is `nbfx:window.main`, a floating window derives its id from its stable detached `DockGroupId`, and a custom window keeps the product-supplied `WindowId`. Restored detached group ids are reserved at startup and re-used only when still available.

## 13.4 Main-window adapter

Source: [`MainDockWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindow.java).

| Member | Behavior |
|---|---|
| `id()` | `nbfx:window.main`. |
| `title()` | Nonblank `stage.getTitle()`, else `id().value()`. |
| `kind()` | `MAIN`. |
| `window()` | The shell's `Stage`. |
| `content().root()` | The runtime `SlidingArea`, not the whole custom/default frame root. |
| `layout()` | Converts the **current** `DockArea.tree()` to `LayoutNode.Group`/`Split`, pairing depth-first leaves with each pane's unique group id. Dividers are normalized: finite source values are clamped/corrected to strictly increasing values between `0` and `1` with `1e-6` separation, missing/non-finite values fall back to even spacing, and a node with fewer than two children has an empty divider list. |
| `show()` | Uses `WindowActivation` (`show`, `toFront`, `requestFocus`). A closed main stage can be shown again. |
| `hide()` | Routes to `close()`—hiding the last showing stage would end the application, so hide must take the close-request path. |
| `close()` | Fires a `WindowEvent.WINDOW_CLOSE_REQUEST` on the stage via `stage.fireEvent`; if the event is not consumed and the stage is still showing, calls `stage.hide()`. A consumed/vetoed close leaves the stage showing. The adapter itself has no `WindowClosePolicy` dispatch or owned-window cascade. `dispose()` is inherited from `DockWindow` and calls `close()`. |
| `state()` | Live visible pane/view snapshots merged with shell geometry/profile state. |
| `content().lookup()` | Empty unless the main stage is focused; then uses global `ActiveComponentContext` and its active component lookup. |
| `content().saveState()` | Empty payload with the main id and current layout. |

### 13.4.1 Layout/state limitations

- Only current `area.leaves()` are converted. Hidden empty permanent panes and minimized panes are not leaves; the slide pane is not part of the dock tree.
- While maximized, the area's current root is the maximized pane, so the adapter's layout snapshot reflects that shown shape, not the set-aside tree.
- Divider normalization keeps `LayoutNode.Split` valid even if live `SplitPane` divider positions are malformed, decreasing, or duplicated; it does not alter the live split pane.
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
    H -- yes --> I[create Stage and Scene; install close-event filter; style/theme/options]
    I --> J[put in custom map; wire focus/window list]
    J --> K[WindowActivation.show and return handle; visible always true on explicit create]
    K --> L{close or native WINDOW_CLOSE_REQUEST}
    L --> M{disposing?}
    M -- yes --> Z[allow stage close]
    M -- no --> N{closePolicy?}
    N -->|HIDE| O[consume request; hide and save bounds; remain live]
    O --> K
    N -->|CLOSE_CONTENT| P[consume request if native; disposeContent once]
    P --> Q[save bounds if enabled, errors logged]
    Q --> R[content.close, errors logged]
    R --> S[finally closed=true; remove from manager/descriptor; refresh window list; clear history]
    S --> T[stage.close; show throws IllegalStateException]
```

### 13.5.1 Creation rules

`createCustomWindow` checks, in order:

1. Non-null id, options, and content.
2. `options.kind() == WindowKind.CUSTOM`.
3. `options.closePolicy() != WindowClosePolicy.REDOCK`; otherwise `IllegalArgumentException("Custom windows cannot redock content")`.
4. No existing live custom entry with the same id (hidden entries count).
5. Resolve the effective profile/decoration once through the same runtime adapter as floating windows: explicit profile → content hint → product default for `CUSTOM` (neutral `presentation`) → policy fallback → neutral; explicit decoration wins, else spec decoration, else `NATIVE`.
6. Read the sidecar descriptor (`AppState.CustomWindowState`) only for remembered bounds. An **explicit** creation is always shown (`visible=true`); stored `visible=false` is honored only by session restoration. When `effective.rememberBounds()` is true and a descriptor exists, its bounds are used only if the descriptor's own `rememberBounds` flag is true; when no descriptor exists, legacy `appState.customWindowBounds(id)` is used as fallback. A descriptor with `rememberBounds=false` suppresses stored bounds.
7. Construct `CustomWindow`, which requires a non-null root with both `root.getScene() == null` and `root.getParent() == null`.

The root is mounted as follows:

- If it is already a `Parent`, it becomes the scene root directly.
- Otherwise it is wrapped in a `StackPane`.
- The scene gets the tab-pane stylesheet. In standalone mode (`applyTheme=true`) `ThemeManager.attach(scene)` tracks the application theme. The embedded shell constructs custom windows with `applyTheme=false`; when its lookup publishes a `HostTheme`, the window registers an explicit host-theme scope through `Docking.registerHostTheme(sceneRoot, stage)`. That scope follows `HostTheme.themeProperty()` live, closes on hide/dispose and reapplies the current host theme on show; embedding close releases it. Without a `HostTheme` such a window is theme-neutral. See [chapter 18](18-branding-theming-status-and-overlays.md), [chapter 30](30-embedded-shell-and-host-themes.md), and [chapter 31](31-theme-manager-themes-and-scopes.md).
- The shared stage configurator applies owner, modality, title, decoration, icon, resizability, x, and y before show. Custom windows do not use `DetachedWindowChrome`; they may legitimately have no dock area.
- The `CustomWindow` constructor installs a `WINDOW_CLOSE_REQUEST` event **filter**: when `disposing` it lets the event through; otherwise it consumes it and routes HIDE to `hide()` or any other policy to `close()`.
- The handle is inserted into the custom map, focus/active-component wiring is installed, the window list is refreshed, and the stage is always shown for explicit creation. Creation clears undo/redo history.
- Remembered bounds are clamped by `AppState.clampBounds` before the stage is configured, so off-screen/invalid stored bounds are repaired.

A null root throws `NullPointerException`; an attached root throws `IllegalArgumentException`. Constructor failure closes the partially created stage and suppresses close failures. Close does not detach the root from its old scene, so reusing the same `WindowContent` root after close may still fail the attached-root check unless the product detaches it.

### 13.5.2 Hide versus close, dispose, and error handling

- `hide()` hides the stage, saves remembered bounds when enabled, and leaves the content/handle live. The persisted descriptor records `visible=false`, so the next launch restores it hidden without showing or stealing focus. `hide()` after closed is a no-op.
- `show()` uses `WindowActivation.show` (`show`, `toFront`, `requestFocus`) on the same stage; after close/dispose it throws `IllegalStateException`.
- With `WindowClosePolicy.HIDE`, direct `close()` simply hides. A native close request is consumed by the event filter and hides as well—no confirmation or content close occurs, and the handle remains enumerated/re-showable.
- With `WindowClosePolicy.CLOSE_CONTENT`, direct `close()` sets `disposing=true`, calls `disposeContent()`, then `stage.close()` in a `finally`; a native close request is consumed by the filter and calls the same `close()`. `disposeContent()` saves bounds (errors logged), calls `content.close()` (a `RuntimeException` is caught and logged as a warning), sets `closed=true`, and removes the handle/descriptor in a `finally` block via `owner.removeCustomWindow`, which refreshes the window list and clears undo/redo. The stage close is not skipped by a content close exception in this baseline because the exception is logged inside `disposeContent`.
- `dispose()` **bypasses `WindowClosePolicy.HIDE`** (and any other policy): it sets `disposing=true`, runs the same `disposeContent()` (logs bounds/content errors, marks closed, removes handle/descriptor), and closes the stage in `finally`. It therefore releases the stable custom `WindowId` for reuse even when the window's policy was HIDE. Repeated `close()`/`dispose()` after closure is a no-op; `show()` then throws `IllegalStateException`.
- The event filter checks `disposing`, so a stage close initiated by `disposeContent`/`close` is not re-consumed. Direct programmatic close does not call `stage.setOnCloseRequest(null)`.
- `content.close()` is invoked at most once per handle on the FX thread because of the `closed` guard and `finally` removal. Exceptions from bounds saving or `content.close()` are logged and do not prevent removal; exceptions from `stage.close()` itself are not wrapped by `CustomWindow`.
- Manager removal also prunes the persisted descriptor (payload/layout/id sidecars) so a closed custom window cannot resurrect. Identity becomes reusable only after removal completes.

The Window-menu `Hide Window`, `Close Window`, and `Close Other Windows` commands act on the active/other custom/floating windows through `DockWindow.hide()`/`close()`; a custom `HIDE` policy makes `Close Window` hide rather than dispose. `Close Other Windows` calls `close()`, so a HIDE-policy custom window successfully hides and remains live; the batch stops only if `close()` leaves a window showing (confirmation cancelled or other veto). `dispose()` is the API for truly releasing a HIDE window; Hide/Close commands are disabled while the active window is MAIN (Close Other remains enabled when another non-MAIN window exists).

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

Two persistence layers cooperate with different ownership:

1. **Session schema 2** (`ViewStateStore`/`SessionState`) stores every live window's stable id/kind, `WindowState`, visibility and safe options (title, decoration, close policy, resizable, rememberBounds). For floating/detached windows these options override the sidecar. For **custom** windows, restore consumes only geometry, visibility (when the entry carries option keys) and `rememberBounds` from the session; persisted title/decoration/closePolicy/resizable/profileId are ignored in favor of the provider's current `WindowOptions`.
2. **`AppState` sidecar** stores the custom-window **live-state** descriptor and content sidecars: visibility, geometry, rememberBounds, opaque `WindowContentState` payload and layout. Current writes leave presentation fields (profile id, title, decoration, close policy, resizability) null. It also keeps descriptors for provider-unresolved windows.

On restore, session entry geometry overrides the sidecar's geometry when all four values are finite/positive; visibility is taken from the entry only when the entry carries compatible option keys (entries written before options keep sidecar visibility); `rememberBounds` is taken from the entry when non-null. The sidecar remains authoritative for the opaque payload/layout. Future descriptor versions and unknown session schemas are preserved rather than rewritten (see §13.7.1 and [chapter 16](16-chrome-profiles.md#169-profileid-persistence-and-restore)).

### 13.7.1 Sidecar representation

`AppState.CustomWindowState` is still the API record, including compatibility presentation fields:

```java
public record CustomWindowState(WindowId id, boolean visible, WindowBounds bounds,
        boolean rememberBounds, String profileId, String title,
        WindowDecoration decoration, WindowClosePolicy closePolicy,
        Boolean resizable, Map<String, String> contentState, LayoutNode layout) {}
```

Current baseline semantics:

- Descriptor writes are **live-state only**. `serializeCustomWindowState` writes versioned `v1` with visibility, x/y/width/height, `rememberBounds`, payload generation/chunk count and layout chunk count. Capture creates descriptors with null profile/title/decoration/closePolicy/resizable. The compatibility components remain for source/API compatibility and for reading old descriptors; callers must not assume they are persisted or applied.
- The constructor still sanitizes `closePolicy == REDOCK` to null because custom windows cannot redock.
- Legacy unprefixed 6-field descriptors (visibility/bounds/rememberBounds), 12-field descriptors (with old options) and 13-field descriptors (with layout) are accepted on read; old profile/title/decoration/closePolicy/resizable fields are not applied to the restored window because the provider's current options drive presentation.
- Descriptors written by a newer build (`v` + version other than `v1`) are **not loaded** (`customWindowState` returns null) but are **preserved**: `saveCustomWindows` scans non-live `.session` keys, records bases whose raw value starts with `v` and not `v1\t`, and skips pruning/removal of their `.session`, `.id`, `.payload.*` and `.layout.*` keys. A future-version descriptor remains intact across saves by this build.
- The descriptor is stored under a fixed-length hashed key derived from the stable `WindowId`, with the raw id in a companion `.id` key. Payloads and layouts are chunked and generation-tagged, so long ids and large payloads round-trip without colliding. Reads are strict for descriptors with an invalid/unsupported shape (bad size, unexpected field count, future version): those normally yield `null` and skip only that entry. However, a **five-field** descriptor whose width/height fields are valid throws `ArrayIndexOutOfBoundsException` while reading `fields[5]` (a direct `customWindowState(id)` lookup propagates too); `customWindowStates()` catches the `RuntimeException` and throws `IllegalStateException("Cannot read custom-window session", ...)`, so the entire snapshot becomes unavailable. `DefaultWindowManager.restoreCustomWindows` catches that, sets `customWindowSnapshotUnavailable`, and preserves the stored descriptors rather than overwriting them. An unreadable snapshot is therefore preserved, but it is not always true that one malformed descriptor skips only itself.

`captureCustomWindows` writes only live custom handles, calls `content.saveState()` when available, falls back to the previous payload/layout on failure, and re-adds still-unresolved descriptors so temporary provider failures do not delete saved windows. If reading a descriptor fails, it sets `customWindowSnapshotUnavailable` and returns without overwriting the stored session. Before a successful `restoreCustomWindows` has happened (`customWindowsRestored == false`), capture preserves every stored descriptor that is not live, so a product that creates windows before the first capture does not prune descriptors it has not had a chance to restore. Explicit close/dispose removes the descriptor and its payload/layout sidecars; a closed window cannot be resurrected by legacy bounds.

### 13.7.2 Remembered bounds

When options/handle remember bounds and the sidecar/session has bounds, `AppState.clampBounds` applies:

1. Width/height that are missing, non-finite or non-positive are replaced by the detached defaults (`900 × 650`), capped by the screen-union size.
2. Finite positive sizes are retained but **shrunk to the screen-union width/height** when oversized.
3. x/y that are non-finite, or a rectangle that intersects no screen, are repositioned.
4. Repositioning first centers the window on the union of all screen visual bounds.
5. If that union-centered rectangle still intersects no screen, it centers on the primary screen's visual bounds.
6. Use the resulting x/y/width/height instead of product defaults; retain every other option.

`clampBounds` therefore both defaults invalid sizes and shrinks valid oversized ones; it does not preserve a window larger than the screen union. Invalid sidecar descriptors are skipped before this point; session geometry falls back as a unit (if the session entry has infinite/non-positive width/height, the sidecar bounds are kept).

For custom windows, bounds are used on explicit create only when `effective.rememberBounds()` is true and the stored descriptor preserves bounds (or legacy bounds exist with no descriptor); a descriptor whose own `rememberBounds` is false suppresses using saved bounds (`customSessionDoesNotOverrideRememberBoundsFalse`). On automatic restore, saved bounds are applied only when both the merged state's `rememberBounds` and the provider's current `rememberBounds()` are true. Bounds save on custom hide and dispose when `options.rememberBounds()` is true. Width/height must be finite and positive to be written. Preferences are flushed immediately; flush failures are logged rather than preventing close. Maximized/iconic state is not stored for custom windows.

### 13.7.3 Provider restoration algorithm

`DefaultWindowManager.applySession(stored, session)` is the custom merge helper:

- If `session == null` returns `stored` unchanged; if no CUSTOM entry matches the id returns `stored` unchanged (same instance, preserving lazy descriptor identity).
- If the entry's `WindowState` has all finite x/y/width/height with positive width/height, replaces bounds with a new `WindowBounds(..., false)`; otherwise keeps sidecar bounds.
- `visible`: when the session entry has any of title/decoration/closePolicy/resizable/rememberBounds non-null, uses `entry.visible()`; otherwise (pre-options entry) keeps sidecar visibility.
- `rememberBounds`: uses `entry.rememberBounds()` when non-null, else sidecar `state.rememberBounds()`.
- Keeps stored `profileId`, `title`, `decoration`, `closePolicy`, `resizable`, `contentState`, `layout` unchanged. Those persisted presentation fields are not applied by `restoreCustomWindow`.

```mermaid
flowchart TD
    A[read custom sidecar descriptors] --> B[session CUSTOM entry?]
    B -- yes --> C[apply geometry, visibility when option keys present, rememberBounds only]
    B -- no --> D[keep sidecar state]
    C --> E[find providers supporting id]
    D --> E
    E --> F{exactly one?}
    F -- no --> G[skip; retain descriptor]
    F -- yes --> H[provider.restore id + WindowContentState payload/layout]
    H --> I[use provider current WindowOptions as presentation]
    I --> J[apply remembered geometry only when state.rememberBounds && current.rememberBounds]
    J --> K[resolve effective profile/decoration from current options + content hint + product policy]
    K --> L[construct + register + wire focus + refresh window list]
    L --> M{sidecar/session visible?}
    M -- yes --> N[show without explicit front/focus]
    M -- no --> O[remain hidden; no show/activation]
    N --> P[remove unresolved id; clear history]
    O --> P
    H -- failure --> Q[close partial content/stage, retain descriptor]
```

`restoreCustomWindows(appState, session)` has different ordering depending on the restore path:

- **Normal deferred restore** (nonempty layout and a `ContentManager`): `openEditors` runs first; then, on a later FX pulse, `applyLayout(applySession(layout, session))`, `restoreViews`, `openStartupViews`, and finally `restoreCustomWindows`; `focusActivePane` runs last so the saved focus wins.
- **Empty-layout or no-`ContentManager` path**: `openStartupViews`, then `restoreCustomWindows` immediately, then the completion callback with a `null` focused document.

Within `restoreCustomWindows`:

1. Read all sidecar descriptors; on a snapshot-read failure, set `customWindowSnapshotUnavailable`, preserve them, and return without setting `customWindowsRestored`.
2. Mark `customWindowsRestored=true`, reset `customWindowSnapshotUnavailable=false`, clear unresolved ids, and seed unresolved ids from all descriptors.
3. For each stored descriptor, merge the matching CUSTOM session entry via `applySession`; a merge exception is logged and the stored descriptor is used instead.
4. Skip an id that is already live and remove it from unresolved (product-created window wins over automatic restore; provider is not called).
5. Discover all `CustomWindowProvider`s and call `supports(id)` (provider discovery or support exceptions are logged and skipped).
6. Require exactly one supporter:
   - none → skip and retain the descriptor in unresolved;
   - more than one → skip as ambiguous and retain the descriptor.
7. Build `WindowContentState(id, state.layout, state.contentState)` and call `provider.restore(id, state)`.
8. `restoreCustomWindow` takes the provider's returned `CustomWindowRestoration`:
   - provider `options()` supplies current profile, title, icon, owner, modal, resizable, decoration, closePolicy, rememberBounds and default width/height;
   - if merged `state.rememberBounds()` **and** provider `current.rememberBounds()` are true, clamp the persisted bounds and use them for x/y/width/height; otherwise use provider defaults/position;
   - construct `WindowOptions` with the provider's current profile/presentation and the chosen geometry, then resolve effective profile/decoration through `WindowChromeProfiles.effective` using the restored content's lookup and shell services. Persisted profile id from sidecar/session is ignored; content hints and product policy still apply on top of the provider's profile (provider explicit profile wins over hint).
9. Construct `CustomWindow`, `putIfAbsent` into the map (existing id throws `IllegalStateException`), wire focus/active context, refresh window list.
10. Show only when merged `state.visible()` is true; visible restores call `stage.show()` without an explicit front/focus request, hidden restores are neither shown nor activated.
11. On success remove the id from the unresolved set and clear undo/redo history. On failure, remove any partially registered window, mark unresolved, close its stage, and let the outer catch close `restoration.content()` (suppressing close failures) and log; the descriptor stays stored for a later launch.
12. Restoration clears undo/redo history.

The provider may receive stale payload and layout from different saves. It must return fresh unattached content and current product options; the shell owns the returned host lifecycle. Because the current provider options own presentation, changing a product's default profile/title/decoration/policy/resizability takes effect on the next restore even if old descriptors/session entries still carry the previous values; only user geometry, visibility and the remember-bounds flag survive from custom persistence.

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
- `SessionState` is the all-window model: exactly one canonical MAIN entry, unique stable ids, optional active id, and per-window safe options. `WindowSink.snapshotSession()` captures it, `WindowSystem.save()` persists it through `ViewStateStore`, and `DefaultWindowSystem` preserves loaded non-MAIN entries until the sink reports them, with a post-restore baseline so later absence is authoritative. `ViewStateStore` refuses to overwrite an unknown/future schema and preserves a completed schema 2 session's backup/fallback behavior.
- `WindowSystem` itself exposes lifecycle methods (`load`, `save`, `resetLayout`), not a `snapshot()`; the JavaFX sink supplies `snapshot()`/`snapshotSession()`.
- `DockWindow.title()` is the display title for window lists/switchers; `DockWindow.dispose()` releases floating/custom windows independently of HIDE/REDOCK policy.

## 13.9 Options and chrome boundaries

The shared stage configurator applies `WindowOptions` to custom stages exactly as described for floating stages, with these important differences:

- `kind` must be `CUSTOM`, not `FLOATING`.
- `rememberBounds` is implemented through `AppState`/session for custom windows; only geometry/visibility/rememberBounds gate restoration.
- `closePolicy` may be `HIDE` or `CLOSE_CONTENT`; `REDOCK` is rejected before construction and sanitized out of restored state. `dispose()` bypasses HIDE/CLOSE_CONTENT to release the window and identity.
- The effective profile is resolved before show from the provider's **current** options (explicit → content hint → product `CUSTOM` default/fallback → neutral `presentation`) and its decoration applies unless explicitly overridden. Persisted sidecar/session profile/title/decoration/closePolicy/resizable values do not override current provider options.
- `WindowOptions.builder(WindowKind.CUSTOM)` can construct options with the same validation/defaults as the record; `createCustomWindow` still requires `WindowKind.CUSTOM` and non-REDOCK policy.
- `WindowActivation.show` is best-effort native activation; `FocusController`/`ActiveWindowContext` provide the logical active window/group separately.
- In an embedded shell with a `HostTheme`, the custom window scene participates in the live host-theme scope matrix (root, custom/floating windows, detached stages, shell dialogs and popups owned by shell windows or nodes); the scope is released on hide/dispose and reapplied on show.

Still not implemented for custom windows:

- a full per-window declarative `ShellFrame` or DOCK region host;
- per-window `ShellContext` or region contribution mounting (host theming is covered separately by the embedded `HostTheme` scope above);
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
        WindowClosePolicy.HIDE);

DockWindow window = windows.createCustomWindow(
        id, options, new InspectorContent(id));

window.hide();  // still enumerated, bounds saved when enabled
window.show();
window.close(); // HIDE policy hides and keeps the id live
window.dispose(); // releases the HIDE-policy window, logs bounds/content errors, removes descriptor; id reusable
```

An explicitly created window is always shown even if a sidecar says `visible=false`; only automatic restoration honors hidden visibility. Use a fresh unparented root for each creation. If the content itself is a generic `Content` managed elsewhere, do not assume `WindowContent.close()` will close it.

## 13.11 Errors and invariants

| Case | Result |
|---|---|
| Null id/options/content | `NullPointerException`. |
| Non-CUSTOM kind | `IllegalArgumentException`. |
| Custom `REDOCK` close policy | `IllegalArgumentException("Custom windows cannot redock content")`. |
| Duplicate live custom id | `IllegalArgumentException` (hidden windows count). |
| Null content root | `NullPointerException`. |
| Root already has scene or parent | `IllegalArgumentException`. |
| Invalid dimensions | `WindowOptions` constructor/builder `build()` throws `IllegalArgumentException`. |
| `show()` after custom close/dispose | `IllegalStateException`. |
| Repeated custom close/dispose | No-op; content host close is not repeated. |
| Custom `HIDE` + `close()` | Hides and stays live; use `dispose()` to release identity. |
| Bounds save or `content.close()` throws during close/dispose | Warning logged; `closed`/removal cleanup continues; stage close still attempted. |
| Malformed descriptor fields | Invalid size/unsupported field count/future version normally skips only that descriptor. A five-field descriptor with valid width/height throws while reading `fields[5]` during `customWindowStates()`, making the whole snapshot unavailable; restore preserves stored descriptors (`customWindowSnapshotUnavailable`). Unreadable snapshot is preserved rather than overwritten. |
| Future `vN` custom descriptor | Not loaded; preserved across saves with its id/payload/layout sidecars. |
| Missing/invalid icon | Warning; creation/show continues with default icon. |
| Preferences flush failure | Logged; close/removal continues. |

Ownership invariants:

- The manager owns handle registration/enumeration, focus/window-list publication, not domain content.
- The product owns `WindowContent` resources and must implement its host cleanup; `CustomWindowProvider` recreates fresh content on restore and supplies the current presentation options.
- `AppState` owns the custom live-state descriptor/sidecars (visibility, geometry, rememberBounds, opaque payload/layout); `ViewStateStore` session schema 2 owns the all-window snapshot and overrides sidecar geometry/visibility/rememberBounds for custom restore. Presentation (`profile`, title, decoration, closePolicy, resizable, icon, owner, modality) is owned by provider current `WindowOptions`; detached/floating options from sidecar/session still override.
- Main-window `hide()` routes through `close()`; `close()` fires `WINDOW_CLOSE_REQUEST` and honors veto. It does not dispatch `WindowClosePolicy` or cascade to floating/custom windows. Any broader shutdown behavior belongs to the shell shutdown lifecycle, not this adapter contract.
- Hiding/closing the active window falls back logically to MAIN through `FocusController`; floating/custom windows remain live when hidden unless their close policy disposes/hides them or `dispose()` is called.
- `Close Other Windows` and the Window-list menu act through `DockWindow.close()`/`show()`/`title()`; HIDE-policy windows hide and remain live, and a close veto stops the batch.

## 13.12 Tests and source map

- [`MainDockWindowTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindowTest.java) — main close fires `WINDOW_CLOSE_REQUEST` and honors veto without hiding the stage.
- [`CustomWindowTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java) — create/enumerate/hide/show, duplicate id, attached root, one close, custom HIDE, custom REDOCK rejection, explicit create always showing even with hidden session descriptor, remembered bounds across managers, session not overriding bound memory when descriptor forbids it, provider current title/profile/policy, hidden restore, missing/ambiguous provider, failed provider content cleanup, long ids, and cleanup paths.
- [`CustomWindowStateTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java) — live-state-only descriptor round-trip/pruning, presentation fields not persisted, opaque payload/layout generation/chunking, legacy 6/12/13-field compatibility reads, malformed fallbacks (including snapshot-read failure preservation), session merge only geometry/visibility/rememberBounds, future `vN` preservation with sidecars, and unresolved retention.
- [`SessionRestorerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java) — provider restore, visible/hidden restore, missing/ambiguous providers, failure cleanup, session-safe options, stable ids, restored custom provider options, and all-window restore.
- [`ShellSessionSnapshotTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java) — all live windows, missing MAIN synthesis, duplicate/reserved filtering, active fallback, safe option capture.
- [`ShellIdentityReservationTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellIdentityReservationTest.java) — reserved detached group ids and collision handling.
- [`WindowManagerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java) — main state merge, main-before-floating order, hidden-main retention, Main hide/close route indirectly, floating close behavior, open vs showing window list (`windowListSeparatesOpenAndShowingWindows`), per-tab redock/close REDOCK policy behavior.
- [`ShellCommandsProviderTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java) — Hide/Close enablement for the active non-MAIN window, Close Other Windows enablement, showing-only window cycling, open-window list read-only, Restore Minimized shortcut.
- [`ShellEmbeddingTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellEmbeddingTest.java) — live host-theme scopes for embedded root and custom windows (including hide/show and close), detached stages, shell dialogs, owned popups, custom host theme stylesheet resolution, and invalid-host-theme rollback.
- [`FocusControllerTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java) — active window/group and window fallback.
- [`NbfxGlobalContextProviderTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProviderTest.java) — custom `LookupComponent` content drives the global action context; active window/group are carried.
- [`DockWindowContractTest.java`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockWindowContractTest.java) — window-id grammar, opaque state copying, and the 11-argument `WindowOptions` default/null-policy contract.
- [`ShellProfileApiTest.java`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileApiTest.java) — `WindowOptions.builder` parity/defaults.
- [`WindowActivationTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java) — `WindowActivation.show` shows and requests `toFront`; it does not verify native focus or logical context.
- [`ViewStateStore`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/ViewStateStore.java), [`DefaultWindowSystem`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java), [`MainDockWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindow.java), [`CustomWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java), [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java), [`AppState.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java), [`WindowListMenuFactory.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowListMenuFactory.java), [`HostThemeSupport.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/HostThemeSupport.java), [`HostTheme.java`](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/HostTheme.java).

## 13.13 Current versus target

The [target reference](../../reference/cjap-shell-ui.md#8-windows-and-chrome-profiles) expects one `DockRuntime` to coordinate MAIN/FLOATING/CUSTOM windows, per-window chrome profiles, explicit close policy, deterministic focus, and `WindowStateStore` ownership of `SessionState`. This baseline now restores custom windows through providers from opaque payload/layout plus current provider presentation options and geometry/visibility/rememberBounds from session/sidecar, persists stable ids/visibility/detached options, publishes active window/group and custom lookup context, supports window list/Close Other/showing-only cycling, and handles Main hide/close with close-request veto, title, and divider normalization.

`WindowClosePolicy` is **Implemented** for floating/custom stages: floating supports HIDE/REDOCK/CLOSE_CONTENT, custom supports HIDE/CLOSE_CONTENT, rejects REDOCK, and both override `dispose()` to bypass HIDE/REDOCK and release identity. Custom sidecars are live-state-only and provider options own presentation; future custom descriptor versions and unknown session schemas are preserved. Remaining target gaps are the full per-window declarative `ShellFrame`/region host, MAIN close-policy cascade, and product-owned icon/owner/modality restoration. Embedded custom and floating windows, detached stages, shell dialogs and owned popups are covered by live host-theme scopes when a `HostTheme` is published. Do not conflate the all-window session with a complete per-window shell composition. See [current-to-target migration](27-current-to-target-migration.md).
