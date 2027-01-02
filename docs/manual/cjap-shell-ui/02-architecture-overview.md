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
# 2. Architecture overview

## Behavior summary

The baseline has a working JavaFX application shell, but its ownership is split between
per-shell objects, a global `WindowSystem` service, and legacy process-wide facades/registries.
That split is the most important fact for maintenance and testing.

There is **no** `ShellRuntime` in this baseline. `ShellApplication` currently performs several of
that role's duties directly. It creates and exposes public API handles, but it also coordinates
legacy tabs, panes, chrome, persistence, an internal focus controller, and shutdown. It composes the
multiview editor-tab host (`MultiViewTab`/`SourceElement`), the Window-menu open-window list
(`WindowListMenuFactory`), and the active-content bridge to the per-shell content manager.

Status: **Implemented** shell composition, per-shell content ownership, schema-2 session
persistence, a bounded window-manager undo history with top-only edits, multiview editor tabs/Source
tool bars, executable programmatic docking-policy checks, live observable host-theme scopes for
embedded shells, and landed execution/terminal/template/wizard services; **Partial** unified
runtime, complete multi-window ownership, per-window frame chrome, and the three-fact focus model;
**Legacy** static docking/tab/session integration; **Target only** the `ShellRuntime` owner and
owner-close cascade.

## Runtime ownership

```mermaid
flowchart TB
    subgraph APP["One ShellApplication instance (current composition root)"]
        SA["ShellApplication<br/>Application + WindowSink + ShellWindow"]
        STAGE["Primary Stage / Scene"]
        FRAME["ShellFrame or legacy ShellChrome"]
        CM["DefaultContentManager<br/>(api.content)"]
        WM["DefaultWindowManager<br/>operations + bounded undo/redo"]
        AS["AppState<br/>layout/custom sidecars"]
        SR["SessionRestorer"]
        FC["FocusController<br/>window + group policy"]
        DR["DockRuntime"]
        AREA["DockArea / NbfxTabPane registry"]
        SLIDES["SlidingArea"]
        SA --> STAGE
        SA --> FRAME
        SA --> CM
        SA --> WM
        SA --> AS
        SA --> SR
        SA --> FC
        SA --> DR
        DR --> AREA
        DR --> SLIDES
        WM --> CM
        WM --> FC
        SR --> AS
    end

    subgraph GLOBAL["Global lookup / service ownership"]
        WS["DefaultWindowSystem<br/>@ServiceProvider"]
        WV["workspace.ViewStateStore<br/>schema 2 SessionState"]
        AWC["ActiveWindowContextService<br/>activeWindow/activeGroup/openWindows + showing count"]
        LOOKUP["Global Lookup<br/>views, actions, editors, policies, participants"]
        WS --> WV
        SA -. "setSink/init/load/show/save" .-> WS
        WS -. "snapshotSession/baseline callbacks" .-> SA
        SA -. "services" .-> LOOKUP
        FC -. "publishes" .-> AWC
        WM -. "DockPolicy lookup + enforcement" .-> LOOKUP
        SR -. "legacy editor ContentManager / ViewManager" .-> LOOKUP
    end

    subgraph LEGACY["Legacy process-wide state"]
        DOCKING["Docking.active<br/>most recent DockRuntime"]
        TABS["NbfxTabPane static pane/lifecycle registries"]
        WINDOW["ShellWindowProviderService.window<br/>volatile current shell"]
        THEME["ThemeManager install/attach/dispose"]
        HOOK["JVM shutdown hook<br/>nbfx-state-save"]
        DOCKING --> DR
        WM -. "current area/slides" .-> DOCKING
        SR -. "current area/slides" .-> DOCKING
        AREA --> TABS
        SA --> WINDOW
        SA --> THEME
        AS --> HOOK
    end

    subgraph HELPERS["Window, editor and chrome helpers"]
        ACT["WindowActivation<br/>show → toFront → requestFocus"]
        WCP["WindowChromeProfiles<br/>effective profile/decoration"]
        PC["PaneCapabilities<br/>declared set or role/kind defaults"]
        DWC["DetachedWindowChrome<br/>undecorated FLOATING chrome"]
        UI["NbfxTabPane / TabContextMenu / SlidingArea<br/>pane affordances"]
        MV["MultiViewTab / SourceElement<br/>element bar + Source tool bar"]
        VT["ViewToolBar / ViewTabPane<br/>narrow minimum size / overflow"]
        SCP["ShellCommandsProvider<br/>Window-menu commands"]
        WLM["WindowListMenuFactory<br/>dynamic open-window list"]
        DROP["ExternalDrop + localFilesFrom<br/>testable payload adaptation"]
        HANDLES["FloatingWindow / CustomWindow / MainDockWindow<br/>close-policy dispatch + title/dispose"]
        WM -. "effective options before show" .-> WCP
        UI -. "capability checks" .-> PC
        SCP -. "command enablement" .-> PC
        SCP -. "enablement counts (open/showing)" .-> AWC
        SCP -. "close/cycle execution over live handles" .-> WM
        WLM -. "openWindows + titles" .-> AWC
        HANDLES -. "undecorated floating chrome" .-> DWC
        WM -. "close dispatch" .-> HANDLES
        HANDLES -. "show/activate" .-> ACT
        TABS -. "editor tab content" .-> MV
        MV -. "Source/min widths" .-> VT
        TABS -. "external-drop routing" .-> DROP
    end

    subgraph STORE["Separate persistence owner"]
        CS["ContentStateStore<br/>standalone; no shell wiring"]
    end

    CM -. "saveState exists, but no store call" .-> CS
```

Solid arrows are direct ownership/construction relationships. Dotted arrows are lookup,
delegation, or lifecycle interactions. `Docking.active` is a static reference, not ownership: a
new shell replaces it, and `DockRuntime.dispose()` does not clear it. `dispose()` clears its
`area`, `slides`, `composition` and `windowManager` references and clears the process-wide
minimized-availability flag (`SlidingArea.clearMinimizedAvailable()`); it does not close panes or
content.

## Component responsibilities

| Component | Owns | Does not own |
|---|---|---|
| `ShellApplication` | Primary stage/scene; frame or legacy chrome; one per-shell content manager and window manager; `AppState`; `SessionRestorer`; `FocusController`; `WindowSystem` sink registration; startup/shutdown order; the all-window `snapshotSession()`; active-component/content activation bridge; `restoreProductSession`/`restoreWindowSession` hooks. | A complete `ShellRuntime`; global view/editor service lifecycles; anchored overlays; full per-window frame chrome; owner-close cascade. |
| `ShellContext` | A non-null `Lookup` view and helpers for actions, profile, window, commands, and icons. | It does not construct services or store lifecycle state. The current record has only `lookup`, not the target's explicit service fields. |
| `ShellWindow` | Public facade over the running shell: stage, `BorderPane` root, main `TabPane`, sliding node, and `WindowManager`. | It currently exposes concrete JavaFX layout/control types and has no `windowSystem()` accessor. |
| `DefaultWindowSystem` | Lifecycle phase, listener list, discovered `ViewSpec`s, default/persisted MAIN merge, schema-2 session save/reset orchestration, unreported-window retention, post-restore baseline capture. | JavaFX scene mutation; live pane/tab reconstruction; full restoration of detached/custom windows. |
| `WindowSink` | The seam for applying one MAIN `WindowState`, capturing one `WindowState`, capturing the all-window session (`snapshotSession()`, `@since` 1.22), and showing/hiding the main window. | Persistence itself; window-system phase transitions; session sidecars. |
| `FocusController` | Active `WindowId`/`DockGroupId`, ownership of the active group's window so same-window focus events keep it, MAIN fallback when a window hides or closes, and publication through `ActiveWindowContextService`. | The live JavaFX focus owner; content selection (`ActiveComponentContext`); full split-group focus ordering. |
| `ActiveWindowContextService` | Global observable `activeWindow()`, `activeGroup()`, and MAIN-first read-only `openWindows()` (`@since` 1.26) for products and window lists; internal `showingWindows()` exposes the currently showing subset only for cycle enablement, while cycle execution filters `WindowManager.windows()` by `isShowing()`. | Shell lifecycle or JavaFX scene ownership. |
| `DockRuntime` | One `DockArea`, one `SlidingArea`, composition, area/location lookup maps, empty-pane retention during startup, and `windowManager` reference for gestures. | Content close/dispose; window-state persistence (`saveLayout()` is empty); global facade cleanup. |
| `Docking` | **Legacy** static delegation to the most recently registered runtime. | Independent runtime ownership or safe multi-shell isolation. |
| `DefaultWindowManager` | Public content/group operations, `moveGroup`, floating/custom handles, `WindowClosePolicy` dispatch, executable `DockPolicy` evaluation (including move/attach/moveGroup/float/redock), effective-profile resolution, selection-preserving moves, top-only bounded undo/redo, custom-bound persistence hooks, and provider restore with current options. | A dedicated injected `DockRuntime`; most runtime access still goes through static `Docking`. |
| `MultiViewTab` / `SourceElement` | Per-editor-tab element picker, element tool bar and element lifecycle; Source element for every file (position 1000) with its editor tool bar and split-aware focus. | Tab/document ownership; replacing editor documents; the legacy plain tab when only Source is needed. |
| `ViewToolBar` / `ViewTabPane` | Public `api.views` controls (since 1.10) that compute minimum sizes for narrow docking and overflow excess items/tabs instead of cutting controls. | Window layout or docking policy. |
| `WindowListMenuFactory` | Dynamic `Menus/Window` section (`open-windows`, position 8) listing `openWindows()` as radio items, activating the chosen window, selecting the active one, and refreshing on stage title changes. | Window management or command shortcuts. |
| `WindowChromeProfiles` | Effective profile/decoration resolution for secondary `WindowOptions` from explicit profiles, content hints and product policy. | Frame/region construction or persisted options. |
| `PaneCapabilities` | Capability resolution from a declared `WindowPane` set or neutral role/kind defaults (including `DETACHABLE` on detached panes). | Pure `api.layout.ViewArea` capability enforcement. |
| `DetachedWindowChrome` | Minimal drag/close/resize chrome installed on undecorated detached stages. | A full per-window shell frame or region host. |
| `WindowActivation` | Consistent public-handle show behavior: de-iconify if needed, `show()`, `toFront()`, `requestFocus()`. | Logical selection or group tracking; those belong to `FocusController`. |
| `ExternalDrop` / `FileDragAndDrop.localFilesFrom` | Neutral drag payload adaptation and local-file extraction for testable routing. | Drop-handler ownership, policy decisions, or content opening. |
| `HostThemeSupport` (embedded shell) | Tracks `HostTheme.themeProperty()` on the FX thread and owns explicit `ThemeScope`s for the embedded root, its custom/floating windows, detached stages, shell dialogs and popups owned by shell windows/nodes; updates live scopes through `setTheme`, closes them on hide/dispose, reapplies on show, and releases everything on embedding close. | Host scene stylesheets/properties; standalone application theming; popups owned outside a shell window/scoped root. |
| `DefaultContentManager` | Open content by `ContentId`, active-content property, `activate(ContentId)` selection updates, close/dispose calls. | Multiple instances of one `ContentId`; content-state persistence; tab order or window placement. |
| `AppState` | Preferences snapshots for toolbars/editor settings (including `editor.indentation`)/introduced views/project-tree hooks; serialized legacy pane layout with detached v1 sidecar options; custom-window v1 live-state descriptors, payloads and layout generations; remembered custom bounds. | The window system's schema-2 session; generic content payloads; a unified transaction. |
| `SessionRestorer` | FX-thread capture/restore of legacy panes, tabs (`EDITOR`/`VIEW`/`DOCUMENT`), detached windows, editor view state, startup views, stable detached identities, session-entry overrides, custom-window provider restore, and multiview element selection; completion callback runs when layout is applied (not focus-settled), exceptions are logged, and focus is still requested. | `WindowStateStore`; generic content factories; `ContentStateStore`; independent per-shell dock access. |
| workspace `ViewStateStore` | Schema-2 `SessionState`: all windows, active id, per-window geometry/areas/payloads/profile and safe options; legacy MAIN backup; completion marker and migration. | Pane tabs, content payloads, custom content, or JavaFX types. |
| shell `ViewStateStore` | SPI for per-project navigator expansion/selection. | Window geometry/layout. It is a different type in a different module. |
| `ContentStateStore` | Opaque payloads keyed by `ContentId` plus instance key. | Order, group membership, window placement, lifecycle wiring. |
| `ShutdownCoordinatorService` | One-shot coordinator over globally discovered `ShutdownParticipant`s. | Shell capture/save order; frame/content disposal; a per-application coordinator instance. |

## Construction and lookup flow

```text
GuiRunLevel
  └─ chooses highest-priority AppProvider
      └─ Application.launch(ShellApplication or product application)
          └─ ShellApplication.start(Stage) on FX thread
              ├─ new per-shell DefaultContentManager / DefaultWindowManager
              ├─ new AppState / SessionRestorer / FocusController (field initialization)
              ├─ reserve persisted detached group ids before prepare()
              ├─ resolve WindowComposition from global registries/layer
              ├─ instantiate NbfxTabPane hosts
              ├─ Docking.create(...) → new DockRuntime + static active reference
              ├─ create ShellContext from shellLookup()
              ├─ select MAIN profile (explicit > hint > restored > policy > neutral) before frame creation
              ├─ choose default/custom ShellFrame OR legacy chrome
              ├─ wire FocusController to ActiveWindowContext/stage focus and refresh window list
              ├─ initialize EditorSettings (line numbers, breadcrumbs, editor.indentation)
              ├─ lookup global WindowSystem
              │    ├─ setSink(this)
              │    ├─ init() / load() / show()     (MAIN merge + geometry before show)
              │    └─ later save()                 (snapshotSession → schema 2)
              ├─ install active-component/content activation bridge
              └─ publish ShellWindowProvider, dispatch UiReady,
                 defer restoreSession() → restoreProductSession()
                     → restoreWindowSession(Consumer) with Platform.runLater
                         ├─ loadSession() → SessionRestorer with sidecars
                         ├─ empty layout: callback synchronously, then completeStartupLayout()
                         └─ non-empty layout: schedule FX layout work, call completeStartupLayout()
                            immediately after scheduling; queued layout restores sidecar layout +
                            detached/custom overrides, then callback (layout applied, not focus-settled;
                            captureSessionBaseline + optional done) and separate focus request
```

The default `shellLookup()` is a `ProxyLookup` containing the shell itself, its
`WindowManager`, its `api.content.ContentManager`, and the global lookup. Subclasses may extend
it. The declarative frame path wraps it with an `InstanceContent` containing the selected profile,
runtime `ShellRegionHost`, and toolbar container before calling a `ShellProvider`.

See [startup](04-appshell-startup.md) for every branch and rollback point.

## Actual dependency layers

```mermaid
flowchart TD
    subgraph PUBLIC["Public API/SPI modules"]
        API_SHELL["nbfx.api.shell"]
        API_LAYOUT["nbfx.api.layout"]
        API_CONTENT["nbfx.api.content"]
        API_VIEWS["nbfx.api.views"]
        API_ACTIONS["nbfx.api.actions"]
        API_PRODUCT["nbfx.api.product"]
        API_EDITOR["nbfx.api.editor"]
        API_LAYER["nbfx.api.layer"]
        API_RESOURCES["nbfx.api.resources"]
    end

    subgraph IMPL["Implementation modules"]
        P_SHELL["nbfx.platform.shell"]
        P_WORKSPACE["nbfx.platform.docking"]
        P_CONTENT["nbfx.platform.content"]
        P_THEME["nbfx.platform.theme"]
        P_LAUNCHER["nbfx.platform.launcher"]
    end

    API_SHELL --> API_LAYOUT
    API_SHELL --> API_CONTENT
    API_SHELL --> API_VIEWS
    API_SHELL --> API_ACTIONS
    API_SHELL --> API_LAYER
    API_SHELL --> API_RESOURCES
    API_CONTENT --> API_LAYOUT
    API_VIEWS --> API_CONTENT
    API_VIEWS --> API_EDITOR
    API_PRODUCT --> API_RESOURCES

    P_SHELL --> API_SHELL
    P_SHELL --> API_PRODUCT
    P_SHELL --> API_EDITOR
    P_SHELL --> API_VIEWS
    P_SHELL --> P_WORKSPACE
    P_SHELL --> P_CONTENT
    P_SHELL --> P_THEME
    P_SHELL --> P_LAUNCHER
    P_WORKSPACE --> API_SHELL
    P_WORKSPACE --> API_VIEWS
    P_CONTENT --> API_CONTENT
    P_THEME --> API_VIEWS
```

This is a simplified source-level view, not a replacement for `nbproject/project.xml`. The exact
module list, friend packages, and target differences are in
[module map and dependencies](03-module-map-and-dependencies.md).

Landed extension modules sit beside this core graph rather than inside the shell runtime:
`api.execution` 1.1 / `platform.execution` provide process execution (pipes and platform
pseudo-terminals), `api.terminal` 1.1 / `platform.terminal` add the Terminal view and
run-in-terminal service, `api.templates` 1.0 / `platform.templates` expose NetBeans configuration
templates, and `api.wizard` 1.2 / `platform.wizard` provide the wizard API and themed dialog.
`platform.shell` does not depend on these modules; product/IDE modules consume them, and the
Projects/Files trees reach the New menu only through `FileContextMenuContributor.itemsToCreateIn`
(`api.actions` 2.11).

## Ownership, threading, and disposal rules

| Concern | Rule at this baseline |
|---|---|
| JavaFX thread | `ShellApplication.start/stop`, frame/region lifecycle, live `WindowSink` methods, `WindowManager` scene mutations, and `SessionRestorer` run on the JavaFX Application Thread. |
| `WindowSystem` contract | All public methods are documented as FX-thread calls. `DefaultWindowSystem` synchronizes its lifecycle and public listener methods; `setSink` is an unsynchronized volatile write. Tests may drive the pure orchestration headlessly. |
| Region lifecycle | Mount/update/dispose/close require the FX thread. Mounted node identity is stable; contribution/renderer/scoped-command resources are disposed by the host. |
| Content lifecycle | The per-shell `DefaultContentManager` owns `close()` then `dispose()`. Host removal alone does not close content. State is guarded by an internal `Object lock`, not synchronized methods; the `active` JavaFX property is updated outside the lock. `WindowClosePolicy.HIDE` and `REDOCK` preserve live content; `CLOSE_CONTENT` enters the normal editor/view close lifecycle. Custom `REDOCK` is invalid. |
| Window-system save | `saveStarted` runs before `sink.snapshotSession()`; `saveCompleted` runs after the save attempt (including when the empty-first-report write is skipped). The store write (when any) occurs on the calling FX thread; loaded non-MAIN entries the sink does not report are retained. |
| Focus publication | `FocusController` mutates and publishes `ActiveWindowContext` on the FX thread. The controller remembers the window owning the active group, so a focus event for that same window keeps the group; a different window switch clears the group before publishing the new window. `ActiveWindowContextService` additionally maintains an internal showing subset for cycle enablement only; cycle execution filters live `WindowManager.windows()` by `isShowing()`, and hidden open windows remain in `openWindows()`. `stop()` resets to MAIN and a MAIN-only open-window list. |
| Undo history | `DefaultWindowManager` records edits on the FX thread; history is bounded (100 entries), cleared by new structural operations or `closeGroup`, and is not persisted across restarts. `canUndo()`/`canRedo()` check only the top edit's applicability; an exception while applying the top edit is logged and drops that edit while older undo entries remain usable. |
| AppState save | Uses volatile snapshots and a one-shot `AtomicBoolean`; it may run on the JVM shutdown hook. It must not read live scene nodes off the FX thread. |
| Custom bounds/descriptors | Bounds are flushed on hide/close; descriptors are v1 live-state only (visibility, bounds, remember-bounds, payload/layout generation counts) and are written as one generation during `captureCustomWindows`, on the FX thread. Provider current options supply presentation on restore. A non-`HIDE` close or `dispose()` removes the descriptor; a `HIDE` close/hide keeps the live handle, content and descriptor (saving bounds) for later restore. Capture before restore preserves stored descriptors. |
| Shutdown cleanup | Normal coordinator cleanup runs on a `CompletableFuture` worker; `stop()` fallback may run it synchronously on the FX thread. |
| Frame disposal | `ShellApplication` closes the frame, then the runtime region host, then the shell command resolver. Region disposal is idempotent. |
| Theme lifecycle | Standalone `ShellApplication` requires `ThemeManager`, installs it before `prepare()`, configures any product `ThemePolicy` before frame creation, attaches the main scene, and disposes it at stop/failure. `ThemeManager.install()` is idempotent; per-window failures are logged/isolated; `dispose()` clears policy and tracked scene/dialog attachments. Embedded shells do not install the manager. When the lookup publishes a `HostTheme`, `HostThemeSupport` creates explicit `ThemeScope`s for the embedded root, custom/floating windows, detached `NbfxTabPane` stages, shell dialogs and popups owned by shell windows or scoped roots. It observes `HostTheme.themeProperty()` (default: constant property holding `theme()`); each change updates all live scopes with `ThemeScope.setTheme` on the FX thread, scopes close on hide/dispose and reapply the current host theme on show, and embedding close releases all scopes/listeners. Host scene stylesheets/properties stay untouched; without a `HostTheme` embedded content remains theme-neutral. See [chapter 18](18-branding-theming-status-and-overlays.md), [chapter 30](30-embedded-shell-and-host-themes.md), and [chapter 31](31-theme-manager-themes-and-scopes.md). |
| Theme policy and tokens | `ThemePolicy` validates an optional `alternateDefaultTheme` (unknown/default-same/wrong-scheme alternates fail before mutation) and selects the policy default matching `SYSTEM` or a concrete mode; while the theme is policy-seeded the manager follows live OS scheme changes until the user explicitly chooses a theme. `platform.theme` prefetches and caches resolved token snapshots in the background keyed by theme, accent, mode and current token stylesheet list; a daemon `WatchService` on the user `nbfx-themes` folder invalidates on `.css`/`.properties` changes, token/theme layer invalidation clears the derived cache, and `ThemeRegistry` invalidation reapplies the active theme on the FX thread (deferred via `Platform.runLater` off it, ignored without a toolkit). |
| Runtime disposal | `DockRuntime.dispose()` unsubscribes/disposes slides, clears minimized availability, clears `Docking.active` when it names this runtime, and nulls area/slides/composition/windowManager references. It does not close tabs/content. |
| Global publication | `ShellWindowProviderService` is set after the window is usable and cleared in `stop()`. `OnUiReady` tasks therefore see the current shell. |

## Error containment

- Shell-provider count, frame root, runtime-host identity, and DOCK-mount failures abort startup.
  The frame branch closes an assigned frame and the region host, then closes the command resolver.
- The legacy chrome branch disposes created chrome and closes the resolver on failure.
- These rollback blocks do **not** undo earlier lifecycle-listener registration, theme install,
  pane creation, or `Docking.active`. Later scene/window-system failures also have no surrounding
  rollback block.
- `ThemeManager.install()` failures roll back and propagate before `prepare()`; a product theme-policy
  failure disposes theme installation and unbinds content lifecycles. Per-window theme failures are
  logged and isolated. Embedded `HostTheme` failures (null theme, null/non-null-returning property,
  missing `ThemeManager`, invalid theme resources) roll back the open cleanly. A later
  `themeProperty()` change to null is logged while the current host theme is kept; a scope update
  failure is logged per scope without stopping other scopes.
- Region renderer/contribution failures are generally logged and isolated by
  `DefaultShellRegionHost`; duplicate mounts, wrong-thread calls, and invalid DOCK roots fail fast.
- `WindowSystem` phase violations throw `IllegalStateException`. Listener exceptions are not
  caught and can abort load/save.
- `SessionRestorer` catches and logs restore-completion callback exceptions and still requests
  focus; per-document restorer exceptions are logged.
- Shutdown participant `RuntimeException`/`Exception` failures are logged and later participants
  continue. Errors are not caught by the coordinator.
- `stop()` is a straight-line sequence, not a `try/finally` transaction. An uncaught failure in an
  earlier step can prevent later cleanup. `ThemeManager.dispose()` clears tracked attachments and
  attempts all listener removals; the shell also clears its product and manager references.

## Current versus target

The [target conceptual model](../../reference/cjap-shell-ui.md#3-conceptual-model) places
`ShellRuntime`, `DockRuntime`, managers, theme, focus, and per-window contexts under one
application-scoped owner. The baseline instead has:

- a per-shell `ShellApplication` but a global `WindowSystem` service;
- an instance `DockRuntime` behind a legacy static facade;
- a per-shell content manager beside legacy global editor/view services;
- a real schema-2 session store, but shell sidecars still carry tabs, anchors and custom content;
- an internal `FocusController` and public `ActiveWindowContext` with active-group ownership and a
  showing subset used for cycle enablement, but not the complete three-fact focus model;
- individual `WindowClosePolicy` dispatch, executable `DockPolicy` checks for move/attach/group
  move/float/redock, and window commands including Close Other, but no owner-close propagation or
  unified multi-window shutdown;
- multiview editor tabs with a Source tool bar and public narrow-dock view controls, plus a dynamic
  Window-menu window list; and
- static tab/theme/current-window compatibility state, alongside live host-theme scopes, token
  cache invalidation, and AA-contrast themes with per-window theme failure isolation.

The execution, terminal, template, and wizard modules are separate platform services rather than
parts of the `ShellRuntime` ownership graph.

IDE-side adjacent modules (`api.diff` 1.1, `api.vcs` 1.0 and `ide.diff`) sit outside this
platform-only dependency subgraph and are catalogued in [module map and dependencies](03-module-map-and-dependencies.md).

Code against public handles (`ShellWindow`, `WindowManager`, `WindowSystem`, `ShellProvider`,
`ActiveWindowContext`) where possible. Do not make new product code depend on `ShellApplication`,
`Docking`, `NbfxTabPane`, `FocusController`, `WindowChromeProfiles`, `PaneCapabilities`, or
`AppState` implementation packages.

## Source and test index

- [ShellApplication.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java)
- [DockRuntime.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DockRuntime.java)
- [Docking.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/Docking.java)
- [DefaultWindowManager.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java)
- [DefaultWindowSystem.java](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java)
- [DefaultContentManager.java](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManager.java)
- [SessionState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionState.java)
- [SessionWindowState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionWindowState.java)
- [ActiveWindowContext.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java)
- [Workspace ViewStateStore.java](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/ViewStateStore.java)
- [FocusController.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java)
- [ActiveWindowContextService.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveWindowContextService.java)
- [WindowChromeProfiles.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfiles.java)
- [PaneCapabilities.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilities.java)
- [DefaultShellRegionHost.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java)
- [MultiViewTab.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTab.java)
- [SourceElement.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SourceElement.java)
- [ViewToolBar.java](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewToolBar.java)
- [ViewTabPane.java](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewTabPane.java)
- [WindowListMenuFactory.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowListMenuFactory.java)
- [MainDockWindow.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindow.java)
- [FloatingWindow.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java)
- [CustomWindow.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java)
- [DetachedWindowChrome.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DetachedWindowChrome.java)
- [WindowClosePolicy.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java)
- [DockPolicySpec.java](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockPolicySpec.java)
- [WindowActivation.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java)
- [ExternalDrop.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ExternalDrop.java)
- [FileDragAndDrop.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FileDragAndDrop.java)
- [DockRuntimeIsolationTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockRuntimeIsolationTest.java)
- [WindowActivationTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java)
- [ExternalDropRoutingTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ExternalDropRoutingTest.java)
- [ShellContentManagerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellContentManagerTest.java)
- [ShellSessionSnapshotTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java)
- [FxWindowSystemTest.java](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/FxWindowSystemTest.java)
- [FocusControllerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java)
- [PaneCapabilitiesTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java)
- [DockUndoTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java)
- [MultiViewTabTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java)
- [WindowManagerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java)
- [ShellCommandsProviderTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java)
- [SessionRestorerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java)
- [AppStateEditorSettingsTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateEditorSettingsTest.java)
- [HostTheme.java](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/HostTheme.java)
- [ThemeManager.java](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemeManager.java)
- [ThemePolicy.java](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemePolicy.java)
- [HostThemeSupport.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/HostThemeSupport.java)
- [DefaultThemeTokens.java](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokens.java)
- [ThemeRegistry.java](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistry.java)
- [ThemeContrastTest.java](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeContrastTest.java)
- [ThemeRegistrationParityTest.java](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistrationParityTest.java)
- [DefaultThemeTokensTest.java](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokensTest.java)
- [ShellEmbeddingTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellEmbeddingTest.java)

Continue with [module map and dependencies](03-module-map-and-dependencies.md),
[startup](04-appshell-startup.md), [shutdown](05-appshell-shutdown.md),
[WindowSystem lifecycle](06-window-system-lifecycle.md), and
[window state and persistence](07-window-state-and-persistence.md).
