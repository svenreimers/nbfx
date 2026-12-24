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
# 4. AppShell startup

## Behavior summary

`ShellApplication.start(Stage)` is the current composition root. It reserves persisted detached
identities, builds content/window managers and a focus controller, resolves the permanent pane
composition, creates an instance `DockRuntime`, reads the persisted MAIN profile, chooses a
declarative frame or legacy chrome, creates the scene, wires focus/`WindowSystem`, publishes the
shell, runs `@OnUiReady` tasks, and defers versioned session restoration plus a post-restore session
baseline.

Status: **Implemented** for the default shell, custom `ShellProvider` shell, main-window profile
selection including restored profile, schema-2 session capture, and focus wiring; **Partial** for
full target runtime/session integration and per-window frame chrome; **Legacy** for subclass chrome
hooks and the static docking facade.

All work in `start()` runs on the JavaFX Application Thread. The method is `final`:

```java
public final void start(Stage stage)
```

The subclass overrides and their actual invocation order during startup/restore are (shutdown
hooks are called later, only on shutdown):

```java
// startup, in ShellApplication.start():
protected void prepare()                                       // after identity reservation/theme/binds
protected Lookup shellLookup()                                 // after composition resolve, before panes/frame
protected WindowPaneHost createPane(WindowPane pane, WindowPaneContext context) // during pane instantiation
protected ShellChrome createChrome(ShellContext context)       // legacy branch only, after DockRuntime
protected void decorate(BorderPane root)                       // legacy branch, after chrome placement
protected void sceneReady(Scene scene)                         // after Scene/theme/branding, before setScene
protected void started()                                       // after stage shown/usable, before UiReady

// deferred restore (Platform.runLater after UiReady):
protected void restoreSession()                                // delegates to restoreProductSession()
protected void restoreProductSession()                         // default calls restoreWindowSession()
// final: restoreWindowSession(), restoreWindowSession(Consumer<EditorDocument>)

// lazy SessionRestorer callbacks (passed by method reference at field init):
protected Tab viewTabFor(String viewId)                        // during restore, when resolving VIEW tabs
protected ViewStateStore viewStateStore()                      // during captureExpansion (when projects supplied)

// shutdown:
protected boolean confirmClose()                               // normal requestQuit only
protected boolean requestQuit()
protected void captureSession()                                // normal quit, or stop() if not captured
protected void stopping()                                      // final stop()
```

`createChrome` and `decorate` are only used by the legacy subclass branch. `shellLookup()` is also
called by the manager's chrome lookup/snapshot path after construction, `viewTabFor`/`viewStateStore`
are supplied to `SessionRestorer` by method reference at field initialization (so `viewStateStore()`
is only invoked when a product capture passes projects to `captureSession`), and the final
`restoreWindowSession(...)` helpers cannot be overridden.

New products should normally use the neutral default frame or supply a `ShellProvider`, not
subclass `ShellApplication` merely to obtain standard chrome.

## Launcher boundary

`GuiRunLevel.run()` chooses the registered `AppProvider` with the highest `priority()` and launches
its application class on a daemon thread named `nbfx-javafx-launcher`. The default
`ShellAppProvider` returns `ShellApplication.class` and has priority `0`; a product application can
win with a higher priority. Tests set `nbfx.test=true`, which suppresses automatic launch.

This happens after NetBeans module bootstrap, so global lookup services used by `start()` are
expected to be present. A missing `AppProvider` logs a severe error and asks the platform lifecycle
to exit.

## Startup sequence and branching

```mermaid
sequenceDiagram
    participant L as GuiRunLevel
    participant A as ShellApplication
    participant D as Docking / DockRuntime
    participant F as ShellProvider / DefaultShellFrame
    participant W as WindowSystem
    participant V as workspace.ViewStateStore
    participant U as UiReady / ShellWindowProvider
    participant R as SessionRestorer

    L->>A: Application.launch → start(Stage) on FX thread
    A->>A: reserve restored detached GROUP_IDs
    A->>A: bind view/editor lifecycles; ThemeManager.install(); prepare()
    A->>A: resolve WindowComposition; build shellLookup and panes
    A->>D: Docking.create(composition, panes)
    D-->>A: DockArea + SlidingArea; static active runtime
    A->>A: create base ShellContext

    alt more than one ShellProvider
        A->>A: close shell resolver; throw IllegalStateException
    else provider exists OR exact ShellApplication class
        A->>V: loadProfileId()
        V-->>A: Optional<String> (validated)
        A->>A: select MAIN profile (explicit > hint > restored > policy > neutral) before frame
        A->>A: publish profile; apply stage decoration before show
        A->>F: create custom/default ShellFrame with runtime region host
        F->>F: mount exact runtime DOCK root
        A->>A: validate root/host/mount; initialize toolbars
    else subclass with no ShellProvider
        A->>A: legacy createChrome(); decorate(root)
    end

    A->>A: branding, Scene(1200x800), CSS/theme, sceneReady, title, close handler
    A->>A: track bounds; wire FocusController/ActiveWindowContext; init editor settings;
    A->>A: install AppState shutdown hook

    opt WindowSystem service exists
        A->>W: setSink(this); init(); load(); show()
        W->>V: loadSession()
        V-->>W: Optional<SessionState>
        W->>A: apply(merged MAIN) → geometry before show
        W->>A: show() → stage.show()
    else no WindowSystem
        A->>A: stage.show()
    end

    A->>A: active-component/content activation bridge; budget usable; install application menu
    A->>U: publish ShellWindow; started(); UiReady.dispatch()
    A->>A: Platform.runLater(this::restoreSession → restoreProductSession)
    A->>V: restoreWindowSession: loadSession() (read errors logged)
    V-->>A: Optional<SessionState>
    A->>R: restoreSession(callback, session)
    alt layout empty or no ContentManager
        R->>A: callback synchronously (captureSessionBaseline + optional done)
        A->>A: completeStartupLayout() after restoreSession returns
    else non-empty layout
        R-->>A: schedules Platform.runLater(layout/tabs), returns
        A->>A: completeStartupLayout() immediately after scheduling
        R->>R: queued FX work: apply sidecars/layout/content, focus separate
        R->>A: callback when layout applied (not focus-settled; exceptions logged; focus still requested)
    end
```

## Step-by-step implementation

### 1. Initialize per-shell services and legacy lifecycle hooks

Field initialization has already created:

- `AppState appState`;
- `SessionRestorer sessionRestorer` bound to this shell's tab/state-store hooks
  (`this::viewTabFor`, `this::viewStateStore`);
- one `org.netbeans.modules.nbfx.platform.content.DefaultContentManager`;
- one `DefaultWindowManager` bound to that content manager, `DockPolicy` lookup, shell snapshot,
  and `AppState`;
- an internal `FocusController` (initially without a publisher).

`start()` then:

1. records `Budget.mark("fxStart")`;
2. calls `sessionRestorer.reservePersistedIdentities()`, which reserves every persisted detached
   `GROUP_ID` **before** `prepare()` and any product/dock shaping can allocate dynamic groups;
3. stores the primary `Stage`;
4. installs `NbfxTabPane.ViewLifecycle` and `EditorLifecycle` callbacks in static tab-pane
   registries;
5. looks up the required `ThemeManager` service and calls `themeManager.install()` before
   `prepare()`; resolves the optional product after `prepare()` and configures its `ThemePolicy`
   before `WindowCompositionResolver` selects the product layout, before profile publication and
   before frame creation;
6. calls the legacy `prepare()` hook.

A `RuntimeException`/`Error` from `prepare()` is rethrown after removing the content lifecycles;
identity reservations are process-wide and remain reserved.

The standalone shell requires a `ThemeManager` service; installation and product theme-policy
application happen before frame creation. `themeManager.attach(scene)` applies the active theme to
the main scene, then product/branding stylesheet and root-class hooks run.
the other windows are themed, with the theme staying installed. A structural installation failure
(scheme listener or the list of windows itself) uninstalls the theme and rethrows; `start()` does
not catch it, so startup aborts before `prepare()`.

The view/editor callbacks bridge tab open/close to the per-shell generic content manager. If no
matching generic content is open on close, they fall back to `ViewProvider.viewClosed()` or editor
context unregister. These listeners are removed in `stop()`. A `prepare()` failure removes them
before rethrowing; later startup failures generally do not.

### 2. Resolve composition and instantiate panes

`WindowCompositionResolver.resolve()` reads:

- permanent `WindowPane` registrations from `WindowPaneRegistry`; and
- the default `NbFx/WindowLayouts/default` tree from `WindowLayoutRegistry`, resolving divider
  weights through registered `ViewArea.weight()` values when possible.

The platform's default declaration is:

```text
H[](P:NAVIGATOR,P:MAIN)
```

which resolves to an explorer share of `0.3` when the standard explorer area is present. The pure
`api.layout.LayoutSpec` API is not consulted here.

`shellLookup()` creates the initial context. Its default implementation is:

```java
new ProxyLookup(
    Lookups.fixed(this, windowManager, contentManager),
    Lookup.getDefault())
```

A `WindowPaneContext` is created with that lookup, the composition's panes, the shell, and a
pane-host factory. `WindowPaneProvider`s are resolved from the context and sorted by descending
`priority()`.

For each declared pane:

- main/editor panes use `createMainPane()`, which may reuse the main `NbfxTabPane` from the legacy
  global `ContentManagerService`;
- other panes try providers in priority order;
- a provider returning `null` is skipped;
- a non-`NbfxTabPane` or wrong-role host is logged, disposed through its provider, and replaced by a
  default `NbfxTabPane`;
- if no usable pane exists, startup throws `IllegalStateException("The shell has no primary pane")`;
- `MAIN` is preferred as `mainPane`; otherwise the first instantiated pane is used.

### 3. Create the dock runtime

```java
dockArea = Docking.create(composition, panes);
dockRuntime = Docking.runtime();
slidingArea = Docking.slides();
```

`Docking.create` constructs a new `DockRuntime`, stores it as the static active runtime, and
returns its `DockArea`. The runtime:

- validates that supplied primary roles are permanent;
- orders panes by the composition tree and appends unmentioned registered panes;
- chooses the explicit main role (or the last role if no `MAIN`);
- applies a valid declared tree, otherwise logs and retains the area default;
- restores `keepWhenEmpty` primary panes;
- retains empty docked panes until startup layout completion; and
- creates the `SlidingArea`.

A base `ShellContext` is then created from `shellLookup()` and assigned to `shellContext`.

### 4. Choose declarative frame versus legacy chrome

All `ShellProvider` instances are resolved from the initial shell lookup. More than one is an
error **before frame creation**. There is no provider priority or silent fallback.

The declarative branch is selected when:

```java
!frameProviders.isEmpty() || getClass() == ShellApplication.class
```

Therefore:

- exact `ShellApplication` with zero providers → neutral `DefaultShellFrame`;
- any shell with exactly one provider → that provider's frame;
- a subclass with zero providers → legacy chrome branch.

### 5. Declarative branch: select and publish the main profile

Before `ShellProvider.create(...)`, the shell reads `stateStore.loadProfileId()` and calls
`selectMainProfile(shellLookup, restoredProfileId)`:

1. reject more than one `ProductProvider`;
2. if a product exists, resolve exactly one `ChromeProfilePolicyProvider` whose policy id equals
   `Product.chromeProfilePolicyId()`; a missing match is a startup error;
3. reject more than one explicit `ShellChromeProfile` or more than one `ShellProfileHint`;
4. treat the restored id as a candidate only when no explicit profile exists and the declared hint
   does not name a discovered profile;
5. call `ShellProfileResolver.resolve(WindowKind.MAIN, explicitOrRestored, hint, policy,
   discoveredProfiles)`.

Selection precedence is:

```text
explicit profile object
  → valid declared content/group ShellProfileHint
  → valid restored MAIN profile id from the session store
  → product default for MAIN
  → policy fallback
  → neutral "main" profile
```

Unknown hint/policy/restored ids fall through. An explicit profile is authoritative. A malformed or
unknown persisted profile id is ignored and logged by the store/selection path; it neither aborts
startup nor discards the rest of the stored session. The effective decoration is the selected
`ShellProfileSpec` decoration when present, otherwise `NATIVE` for the main-selection overload.
`ShellApplication.applyWindowDecoration` maps `UNDECORATED` to `StageStyle.UNDECORATED` and every
other value to `StageStyle.DECORATED`, calling `initStyle` before the stage is shown. The persisted
profile read happens before the stage is shown, so there is no decorated/undecorated flash.

Publication order is significant:

```mermaid
sequenceDiagram
    participant S as ShellApplication
    participant V as workspace.ViewStateStore
    participant C as ShellContext / Lookup
    participant H as DefaultShellRegionHost
    participant P as ShellProvider

    S->>V: loadProfileId()
    V-->>S: Optional<String> (validated, sanitized)
    S->>S: selectMainProfile(shellLookup, restoredId)
    S->>C: InstanceContent contains selected ShellChromeProfile
    Note over C: profile is visible before host or provider creation
    S->>C: replace shellContext with ProxyLookup(frameServices, shellLookup)
    S->>S: create ShellToolBars(context)
    S->>H: new DefaultShellRegionHost(context, slidingArea, renderers)
    S->>C: add regionHost and toolbar container to frameServices
    S->>P: create(context, context.profile())
    P-->>S: ShellFrame
    S->>P: setDockRoot(slidingArea)
```

The selected id is also stored in the shell's `profileId` field for later `WindowSink.snapshot()`
and session entries. `WindowSystem.load()` still happens later and merges MAIN geometry; the
profile read above is deliberately narrow, so it does not restore areas or view payloads early.

### 6. Declarative branch: create and validate the frame

The runtime creates `ShellToolBars` and `DefaultShellRegionHost` with the exact `slidingArea` as the
DOCK root. Then:

- with a provider, `frame = provider.create(context, context.profile())`;
- without a provider, `frame = new DefaultShellFrame(context, regionHost)`;
- `frame.root()` must be non-null; a provider root must also be unparented;
- `frame.regions()` must be the exact runtime `regionHost` instance;
- `frame.setDockRoot(slidingArea)` is called;
- after it returns, `slidingArea` must have a parent, be inside `frame.root()`, and be registered
  as a mounted DOCK region.

The default frame itself requires exactly one applicable DOCK region. The region host mounts the
exact runtime node for DOCK; it does not create a replacement dock node.

On success, toolbar persistence is initialized from the frame's `ToolBarContainer`, and the frame
root is wrapped in a new `BorderPane` assigned to `root`.

### 7. Legacy branch

For a subclass with no `ShellProvider`:

1. `root = new BorderPane(slidingArea)`;
2. `chrome = createChrome(context)`;
3. non-null `chrome.top()`/`bottom()` are placed on the root;
4. if the chrome implements `ToolBarHost`, toolbar persistence is initialized from it;
5. `decorate(root)` is called.

The default `createChrome` chooses the highest-priority global `ShellChromeProvider`, or
`ShellChrome.NONE`. This path does not select/publish a declarative profile, does not create a
`DefaultShellRegionHost`, and leaves `profileId == null`. The IDE's `JavaFXLaunchApp` uses this legacy
path.

### 8. Branding and scene construction

`ShellBranding.select(context.lookup())` may supply branding. If present, the shell:

- adds root style classes;
- adds branding scene stylesheets;
- installs branding icons when non-empty; and
- applies positive minimum width/height values.

The scene is always initially constructed as:

```java
new Scene(root, AppState.DEFAULT_WIDTH, AppState.DEFAULT_HEIGHT)
```

The scene receives the tab-pane component stylesheet, then `themeManager.attach(scene)`, then
product/branding stylesheets. The order keeps host/component resources before the active theme and
theme before brand overrides.
styles. `sceneReady(scene)` runs before `stage.setScene(scene)`.

The title is the branding title or `ShellBranding.DEFAULT_APPLICATION_NAME`. A non-null branding
title property is subscribed; the subscription is retained for shutdown.

The stage close handler calls `requestQuit()`. A `false` result consumes the close request. See
[shutdown](05-appshell-shutdown.md).

### 9. Prepare persistence and drive the window system

Before showing, the shell:

1. subscribes to stage x/y/width/height to remember the last non-maximized geometry;
2. resolves the global `ActiveWindowContext`; when the default service is found it replaces the
   internal focus controller with one that publishes to it, wires the same controller into
   `DefaultWindowManager`, publishes the current state, refreshes the window list, and subscribes
   MAIN stage focus to `windowFocused(MAIN)`;
3. initializes editor view settings from global `EditorSettings`: line numbers, breadcrumbs and
   `editor.indentation` (default 4, clamped by the settings to 1–8) are restored into the shared
   settings before editors are opened;
4. installs a JVM shutdown hook that calls `AppState.save()`; and
5. looks up the global `WindowSystem`.

If a `WindowSystem` exists:

```java
windowSystem.setSink(this);
windowSystem.init();
windowSystem.load();
windowSystem.show();
windowSystemShown = true;
```

`load()` reads `ViewStateStore.loadSession()`, merges only the MAIN entry over layer defaults and
invokes this shell's `WindowSink.apply(...)`. At this baseline that method applies only main-window
geometry/maximization; it does not attach the `AreaState` view tabs. When the merged state has no
positive width, the sink falls back to legacy `AppState.persistedWindowBounds()`. A stored x/y is
applied only when both are non-NaN and the rectangle intersects some screen's visual bounds.

If no `WindowSystem` exists, the shell calls `stage.show()` directly. In that case
`windowSystemShown` remains `false`, so shutdown does not call `WindowSystem.save()`.

### 10. Publish usability and defer restore

After the stage is showing, the shell:

1. installs the active-component and active-group bridges for pane selection and focus inside the
   dock, publishing `ActiveComponentContext` (including `ActiveComponent.LookupComponent` for
   arbitrary content) and activating the selected tab's content through
   `contentManager.activate(contentId)`; the scene focus-owner subscription only republishes for
   focus owners inside the sliding/dock root, so toolbars/menus and other windows do not steal it;
2. marks `Budget.usable`/`markUsable`;
3. installs the platform `ApplicationMenu`, if present;
4. publishes itself through `ShellWindowProviderService`;
5. calls `started()`;
6. calls `UiReady.dispatch()`; and
7. schedules `Platform.runLater(this::restoreSession)`.

`@OnUiReady(position = ...)` tasks are discovered as `Runnable`s at `NbFx/UIReady`, ordered by
position (default `Integer.MAX_VALUE`), and run synchronously on the FX thread. A task's
`RuntimeException` is logged and later tasks still run. `ShellWindowProvider.window()` is already
set at this point.

The base `restoreSession()` delegates to the product hook `restoreProductSession()`, whose default
calls the final `restoreWindowSession()`. That method reads the versioned session with
`stateStore.loadSession()` (logging and treating a read failure as `null`), then calls:

```java
sessionRestorer.restoreSession(document -> {
    captureSessionBaseline();
    if (done != null) {
        done.accept(document);
    }
}, session);
if (dockRuntime != null) {
    dockRuntime.completeStartupLayout();
} else {
    Docking.completeStartupLayout();
}
```

`SessionRestorer` applies the legacy sidecar layout with session-entry overrides, restores custom
windows through providers, and invokes the completion callback once the layout has been applied —
**not** when OS focus settles. Focus is a separate best-effort step that requests focus immediately
if the target stage is already focused, or on its first subsequent focus change. Callback
exceptions are caught and logged; focus is still requested afterwards. `captureSessionBaseline()`
runs inside that callback before an optional product `done` consumer.

The ordering of the callback and `completeStartupLayout()` depends on whether restore work is
queued:

- **Empty layout (or no `ContentManager`):** `SessionRestorer.restoreSession(...)` opens startup
  views/custom windows and calls the completion callback synchronously before returning; the base
  `restoreWindowSession` method then calls `completeStartupLayout()` after `restoreSession`
  returns.
- **Non-empty layout:** `SessionRestorer.restoreSession(...)` queues a `Platform.runLater` to apply
  tabs/layout and returns immediately. `restoreWindowSession` calls `completeStartupLayout()` just
  after scheduling — **before** the queued layout work and its completion callback run. The queued
  FX work then applies the sidecar layout/session overrides, restores custom windows, and invokes
  the callback (baseline capture plus optional `done`) when layout is applied, with focus
  requested separately.

Products that load projects asynchronously override `restoreProductSession()` and call
`restoreWindowSession(Consumer<EditorDocument>)` when ready; the same session read, provider
restore, layout-applied callback, baseline capture and separate focus request apply. The IDE
subclass uses this legacy product-specific orchestration. A persisted focus target that is hidden
or missing falls back to MAIN. Because completion reports layout application, restore can finish
even when a stage is never shown/focused (covered by `SessionRestorerTest`).

## Rollback and failure behavior

| Failure point | Cleanup performed by `start()` | Important gap |
|---|---|---|
| Persisted identity reservation failure | None; it happens before `prepare()`. | Reserved ids are process-wide and never released. |
| `ThemeManager.install()` failure | Installation rolls back and startup rethrows before `prepare()`. A product theme-policy failure disposes theme installation; per-window failures are logged/isolated. |
| Zero usable panes | None beyond throwing. | Lifecycle callbacks/theme may already be installed. |
| More than one `ShellProvider` | Closes shell command resolver, then throws. | Runtime/panes already exist; no frame was created. |
| Profile/product/policy resolution failure in frame branch | Closes resolver; assigned frame/host are null at that point. | No rollback of runtime or pane creation. A malformed persisted profile itself is ignored, not fatal. |
| Provider returns null; null/parented root; wrong host; missing/raw DOCK mount | Closes an assigned frame (runtime failure logged), closes region host, closes resolver, clears frame/host fields, rethrows. | Does not dispose `DockRuntime`, panes, or theme. |
| Default frame constructor/mount failure | Same frame-branch rollback; default frame also attempts its own partial mount cleanup. | Same earlier-startup gap. |
| Legacy `createChrome`/`decorate` failure | Disposes non-null chrome (failure logged), closes resolver, rethrows. | No pane/runtime rollback. |
| Branding/scene/window-system/focus/active-bridge failure | No enclosing rollback block. | Previously created resources are not comprehensively unwound; focus listeners are installed before `WindowSystem` load and are not removed on this failure path. |

Frame rollback catches `RuntimeException` from `frame.close()` but not `Error`. Region-host and
resolver cleanup likewise follow straight-line code rather than a complete `finally` transaction.
Startup exceptions propagate to the JavaFX launcher.

## Defaults and invariants

| Setting | Default/rule |
|---|---|
| Initial scene size | `1200 × 800` (`AppState.DEFAULT_WIDTH/HEIGHT`). |
| Main chrome profile | Explicit → valid hint → valid restored id → product default → policy fallback → neutral `main`; `NATIVE` decoration when nothing else selects it. |
| Persisted identities | Detached `GROUP_ID`s are reserved before `prepare()` and again before session restore; allocated ids are never reused. |
| Shell providers | Zero on exact base class → default frame; one → custom frame; more than one → fail. |
| Product providers | Zero is allowed for neutral shell operation; more than one fails during main-profile selection. |
| Product chrome policy | A present product must have exactly one matching policy provider. |
| Legacy chrome providers | Highest priority wins; default priority is `0`. |
| Main pane | `MAIN` if present; otherwise first instantiated pane. |
| DOCK root | Exact `SlidingArea` instance, mounted through the runtime region host. |
| Focus defaults | Active window `nbfx:window.main`; active group `null`; open-window list MAIN-first. |
| UI-ready ordering | Lower `position()` first; default `Integer.MAX_VALUE`. |
| Restore timing | One `Platform.runLater` after `UiReady`; may enqueue further FX work. Empty layout runs callback synchronously, then `completeStartupLayout()`; non-empty layout schedules FX work, calls `completeStartupLayout()` immediately after scheduling, and runs the layout callback later when layout is applied (not focus-settled). Callback exceptions are logged and focus is still requested separately. |

## Threading, ownership, and accessibility

- All pane/frame/scene/stage mutations in startup belong on the FX thread.
- `ShellProvider.create` and all `ShellRegionHost` lifecycle calls are FX-thread-only.
- The shell owns the frame and region host; a custom frame must not replace the runtime host or
  take ownership of the dock node.
- The shell owns `ShellToolBars` persistence wiring; frame close releases mounted regions and
  contributions, while host close releases any remaining mounts.
- `ShellWindowProviderService.window()` is a volatile process-wide current-shell reference. It is
  null before startup publication and cleared on stop.
- Default region wrappers provide accessible names and menu-bar/tool-bar roles; product frames
  should preserve the mounted nodes rather than recreate inaccessible substitutes.

## Test evidence

- [AppShellConformanceTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppShellConformanceTest.java)
  starts the exact default shell and proves platform-only operation.
- [CustomShellProviderTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomShellProviderTest.java)
  covers API-only frame creation, duplicate providers, omitted DOCK mount, and raw DOCK attachment.
- [ShellProfileStartupTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileStartupTest.java)
  proves profile publication before provider creation and undecorated startup.
- [ShellProfileSelectionTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileSelectionTest.java)
  covers precedence, missing/duplicate policies/providers/hints, and decoration.
- [ShellProfileStartupTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileStartupTest.java)
  also covers a persisted profile selecting the frame before the stage is shown.
- [SessionRestorerTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java)
  covers detached pane restore, session geometry/option overrides, stable ids and anchors, and
  restore completion not waiting for focus plus callback-exception/focus behavior.
- [AppStateEditorSettingsTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateEditorSettingsTest.java)
  covers `editor.indentation` persistence across sessions and clamping.
- [NbfxThemeInstallTest](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeInstallTest.java)
  and [ThemeContrastTest](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeContrastTest.java)
  cover per-window theme isolation and AA contrast.
- [ShellSessionSnapshotTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java)
  proves the shell reports every live window and filters invalid ids.
- [WindowCompositionTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowCompositionTest.java)
  covers the default tree and divider weight.
- [UiReadyTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/UiReadyTest.java)
  and [ShellWindowProviderTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellWindowProviderTest.java)
  cover UI-ready discovery and current-window publication.

## Current versus target

The target has one `ShellRuntime` per product application and one `ShellContext` per window. The
baseline has one `ShellApplication`, one global `WindowSystem` service, a static current runtime,
and a single main-shell context. Main-profile selection before frame creation and restored-profile
selection are implemented. Detached/custom windows restore profile/decoration options and stage
chrome, but full per-window `ShellFrame`/region composition, complete session atomicity, owner-close
cascade and the full three-fact focus model remain **Target only/Partial**.

Continue with [shutdown](05-appshell-shutdown.md),
[WindowSystem lifecycle](06-window-system-lifecycle.md), and
[window state and persistence](07-window-state-and-persistence.md).
