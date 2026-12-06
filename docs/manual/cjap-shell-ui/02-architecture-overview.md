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
legacy tabs, panes, chrome, persistence, an internal focus controller, and shutdown.

Status: **Implemented** shell composition, per-shell content ownership, schema-2 session
persistence, and a bounded window-manager undo history; **Partial** unified runtime, complete
multi-window ownership, per-window frame chrome, and the three-fact focus model; **Legacy** static
docking/tab/session integration; **Target only** the `ShellRuntime` owner and owner-close cascade.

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
        AWC["ActiveWindowContextService<br/>activeWindow/activeGroup/openWindows"]
        LOOKUP["Global Lookup<br/>views, actions, editors, policies, participants"]
        WS --> WV
        SA -. "setSink/init/load/show/save" .-> WS
        WS -. "snapshotSession/baseline callbacks" .-> SA
        SA -. "services" .-> LOOKUP
        FC -. "publishes" .-> AWC
        WM -. "DockPolicy discovery" .-> LOOKUP
        SR -. "legacy editor ContentManager / ViewManager" .-> LOOKUP
    end

    subgraph LEGACY["Legacy process-wide state"]
        DOCKING["Docking.active<br/>most recent DockRuntime"]
        TABS["NbfxTabPane static pane/lifecycle registries"]
        WINDOW["ShellWindowProviderService.window<br/>volatile current shell"]
        THEME["NbfxTheme static install/dispose"]
        HOOK["JVM shutdown hook<br/>nbfx-state-save"]
        DOCKING --> DR
        WM -. "current area/slides" .-> DOCKING
        SR -. "current area/slides" .-> DOCKING
        AREA --> TABS
        SA --> WINDOW
        SA --> THEME
        AS --> HOOK
    end

    subgraph HELPERS["Window, chrome and drop helpers"]
        ACT["WindowActivation<br/>show → toFront → requestFocus"]
        WCP["WindowChromeProfiles<br/>effective profile/decoration"]
        PC["PaneCapabilities<br/>declared set or role/kind defaults"]
        DWC["DetachedWindowChrome<br/>undecorated FLOATING chrome"]
        UI["NbfxTabPane / TabContextMenu / SlidingArea<br/>pane affordances"]
        SCP["ShellCommandsProvider<br/>Window-menu commands"]
        DROP["ExternalDrop + localFilesFrom<br/>testable payload adaptation"]
        HANDLES["FloatingWindow / CustomWindow<br/>WindowClosePolicy dispatch"]
        WM -. "effective options before show" .-> WCP
        UI -. "capability checks" .-> PC
        SCP -. "command enablement" .-> PC
        HANDLES -. "undecorated floating chrome" .-> DWC
        WM -. "close dispatch" .-> HANDLES
        HANDLES -. "show/activate" .-> ACT
        TABS -. "external-drop routing" .-> DROP
    end

    subgraph STORE["Separate persistence owner"]
        CS["ContentStateStore<br/>standalone; no shell wiring"]
    end

    CM -. "saveState exists, but no store call" .-> CS
```

Solid arrows are direct ownership/construction relationships. Dotted arrows are lookup,
delegation, or lifecycle interactions. `Docking.active` is a static reference, not ownership: a
new shell replaces it, and `DockRuntime.dispose()` does not clear it.

## Component responsibilities

| Component | Owns | Does not own |
|---|---|---|
| `ShellApplication` | Primary stage/scene; frame or legacy chrome; one per-shell content manager and window manager; `AppState`; `SessionRestorer`; `FocusController`; `WindowSystem` sink registration; startup/shutdown order; the all-window `snapshotSession()`. | A complete `ShellRuntime`; global view/editor service lifecycles; anchored overlays; full per-window frame chrome; owner-close cascade. |
| `ShellContext` | A non-null `Lookup` view and helpers for actions, profile, window, commands, and icons. | It does not construct services or store lifecycle state. The current record has only `lookup`, not the target's explicit service fields. |
| `ShellWindow` | Public facade over the running shell: stage, `BorderPane` root, main `TabPane`, sliding node, and `WindowManager`. | It currently exposes concrete JavaFX layout/control types and has no `windowSystem()` accessor. |
| `DefaultWindowSystem` | Lifecycle phase, listener list, discovered `ViewSpec`s, default/persisted MAIN merge, schema-2 session save/reset orchestration, unreported-window retention, post-restore baseline capture. | JavaFX scene mutation; live pane/tab reconstruction; full restoration of detached/custom windows. |
| `WindowSink` | The seam for applying one MAIN `WindowState`, capturing one `WindowState`, capturing the all-window session (`snapshotSession()`), and showing/hiding the main window. | Persistence itself; window-system phase transitions; session sidecars. |
| `FocusController` | Active `WindowId`/`DockGroupId`, MAIN fallback when a window hides or closes, and publication through `ActiveWindowContextService`. | The live JavaFX focus owner; content selection (`ActiveComponentContext`); full split-group focus ordering. |
| `ActiveWindowContextService` | Global observable `activeWindow()`, `activeGroup()`, and MAIN-first `openWindows()` for products and window commands. | Shell lifecycle or JavaFX scene ownership. |
| `DockRuntime` | One `DockArea`, one `SlidingArea`, composition, area/location lookup maps, empty-pane retention during startup. | Content close/dispose; window-state persistence (`saveLayout()` is empty); global facade cleanup. |
| `Docking` | **Legacy** static delegation to the most recently registered runtime. | Independent runtime ownership or safe multi-shell isolation. |
| `DefaultWindowManager` | Public content/group operations, `moveGroup`, floating/custom handles, `WindowClosePolicy` dispatch, policy evaluation, effective-profile resolution, selection-preserving moves, bounded undo/redo, and custom-bound persistence hooks. | A dedicated injected `DockRuntime`; most runtime access still goes through static `Docking`. |
| `WindowChromeProfiles` | Effective profile/decoration resolution for secondary `WindowOptions` from explicit profiles, content hints and product policy. | Frame/region construction or persisted options. |
| `PaneCapabilities` | Capability resolution from a declared `WindowPane` set or neutral role/kind defaults. | Pure `api.layout.ViewArea` capability enforcement. |
| `DetachedWindowChrome` | Minimal drag/close/resize chrome installed on undecorated detached stages. | A full per-window shell frame or region host. |
| `WindowActivation` | Consistent public-handle show behavior: `show()`, `toFront()`, `requestFocus()`. | Logical selection or group tracking; those belong to `FocusController`. |
| `ExternalDrop` / `FileDragAndDrop.localFilesFrom` | Neutral drag payload adaptation and local-file extraction for testable routing. | Drop-handler ownership, policy decisions, or content opening. |
| `DefaultContentManager` | Open content by `ContentId`, active-content property, close/dispose calls. | Multiple instances of one `ContentId`; content-state persistence; tab order or window placement. |
| `AppState` | Preferences snapshots for toolbars/editor settings/introduced views/project-tree hooks; serialized legacy pane layout with detached sidecar options; custom-window descriptors, payloads and layout generations; remembered custom bounds. | The window system's schema-2 session; generic content payloads; a unified transaction. |
| `SessionRestorer` | FX-thread capture/restore of legacy panes, tabs, detached windows, editor view state, startup views, stable detached identities, session-entry overrides and custom-window provider restore. | `WindowStateStore`; generic content factories; `ContentStateStore`; independent per-shell dock access. |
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
              ├─ select MAIN profile (explicit > hint > restored > policy > neutral)
              ├─ choose default/custom ShellFrame OR legacy chrome
              ├─ wire FocusController to ActiveWindowContext and stage focus
              ├─ lookup global WindowSystem
              │    ├─ setSink(this)
              │    ├─ init() / load() / show()     (MAIN merge + geometry)
              │    └─ later save()                 (snapshotSession → schema 2)
              └─ publish ShellWindowProvider, dispatch UiReady,
                 defer restoreSession() with Platform.runLater
                     ├─ loadSession() → SessionRestorer with sidecars
                     ├─ apply MAIN profile/geometry and detached/custom overrides
                     ├─ restore callback → captureSessionBaseline()
                     └─ completeStartupLayout()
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
        P_WORKSPACE["nbfx.platform.workspace"]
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

## Ownership, threading, and disposal rules

| Concern | Rule at this baseline |
|---|---|
| JavaFX thread | `ShellApplication.start/stop`, frame/region lifecycle, live `WindowSink` methods, `WindowManager` scene mutations, and `SessionRestorer` run on the JavaFX Application Thread. |
| `WindowSystem` contract | All public methods are documented as FX-thread calls. `DefaultWindowSystem` synchronizes its lifecycle and public listener methods; `setSink` is an unsynchronized volatile write. Tests may drive the pure orchestration headlessly. |
| Region lifecycle | Mount/update/dispose/close require the FX thread. Mounted node identity is stable; contribution/renderer/scoped-command resources are disposed by the host. |
| Content lifecycle | The per-shell `DefaultContentManager` owns `close()` then `dispose()`. Host removal alone does not close content. `open`, `close`, `find`, and `openContent` are synchronized; `activeContent()` simply returns the observable property and is not synchronized. `WindowClosePolicy.HIDE` and `REDOCK` preserve live content; `CLOSE_CONTENT` enters the normal editor/view close lifecycle. Custom `REDOCK` is invalid. |
| Window-system save | `saveStarted` runs before `sink.snapshotSession()`; `saveCompleted` runs after `store.saveSession(...)`. The store write occurs on the calling FX thread; loaded non-MAIN entries the sink does not report are retained. |
| Focus publication | `FocusController` mutates and publishes `ActiveWindowContext` on the FX thread. A window switch clears the group before publishing the new window. `stop()` resets to MAIN and a MAIN-only open-window list. |
| Undo history | `DefaultWindowManager` records edits on the FX thread; history is bounded (100 entries), cleared by new structural operations or `closeGroup`, and is not persisted across restarts. |
| AppState save | Uses volatile snapshots and a one-shot `AtomicBoolean`; it may run on the JVM shutdown hook. It must not read live scene nodes off the FX thread. |
| Custom bounds/descriptors | Bounds are flushed on hide/close; descriptors, payload and layout are written as one generation during `captureCustomWindows`, on the FX thread. Explicit close removes the descriptor. |
| Shutdown cleanup | Normal coordinator cleanup runs on a `CompletableFuture` worker; `stop()` fallback may run it synchronously on the FX thread. |
| Frame disposal | `ShellApplication` closes the frame, then the runtime region host, then the shell command resolver. Region disposal is idempotent. |
| Runtime disposal | `DockRuntime.dispose()` only clears its area/slides/composition references. It does not close tabs/content or clear `Docking.active`. |
| Global publication | `ShellWindowProviderService` is set after the window is usable and cleared in `stop()`. `OnUiReady` tasks therefore see the current shell. |

## Error containment

- Shell-provider count, frame root, runtime-host identity, and DOCK-mount failures abort startup.
  The frame branch closes an assigned frame and the region host, then closes the command resolver.
- The legacy chrome branch disposes created chrome and closes the resolver on failure.
- These rollback blocks do **not** undo earlier lifecycle-listener registration, theme install,
  pane creation, or `Docking.active`. Later scene/window-system failures also have no surrounding
  rollback block.
- Region renderer/contribution failures are generally logged and isolated by
  `ShellRegionHostImpl`; duplicate mounts, wrong-thread calls, and invalid DOCK roots fail fast.
- `WindowSystem` phase violations throw `IllegalStateException`. Listener exceptions are not
  caught and can abort load/save.
- Shutdown participant `RuntimeException`/`Exception` failures are logged and later participants
  continue. Errors are not caught by the coordinator.
- `stop()` is a straight-line sequence, not a `try/finally` transaction. An uncaught failure in an
  earlier step can prevent later cleanup.

## Current versus target

The [target conceptual model](../../reference/cjap-shell-ui.md#3-conceptual-model) places
`ShellRuntime`, `DockRuntime`, managers, theme, focus, and per-window contexts under one
application-scoped owner. The baseline instead has:

- a per-shell `ShellApplication` but a global `WindowSystem` service;
- an instance `DockRuntime` behind a legacy static facade;
- a per-shell content manager beside legacy global editor/view services;
- a real schema-2 session store, but shell sidecars still carry tabs, anchors and custom content;
- an internal `FocusController` and public `ActiveWindowContext`, but not the complete three-fact
  focus model;
- individual `WindowClosePolicy` dispatch and window commands, but no owner-close propagation or
  unified multi-window shutdown; and
- static tab/theme/current-window state.

Code against public handles (`ShellWindow`, `WindowManager`, `WindowSystem`, `ShellProvider`,
`ActiveWindowContext`) where possible. Do not make new product code depend on `ShellApplication`,
`Docking`, `NbfxTabPane`, `FocusController`, `WindowChromeProfiles`, `PaneCapabilities`, or
`AppState` implementation packages.

## Source and test index

- [ShellApplication.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java)
- [DockRuntime.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DockRuntime.java)
- [Docking.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/Docking.java)
- [DefaultWindowManager.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java)
- [DefaultWindowSystem.java](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/DefaultWindowSystem.java)
- [DefaultContentManager.java](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManager.java)
- [SessionState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionState.java)
- [SessionWindowState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionWindowState.java)
- [ActiveWindowContext.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java)
- [Workspace ViewStateStore.java](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/ViewStateStore.java)
- [FocusController.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java)
- [ActiveWindowContextService.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveWindowContextService.java)
- [WindowChromeProfiles.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfiles.java)
- [PaneCapabilities.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilities.java)
- [DetachedWindowChrome.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DetachedWindowChrome.java)
- [WindowClosePolicy.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java)
- [DockPolicySpec.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockPolicySpec.java)
- [WindowActivation.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java)
- [ExternalDrop.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ExternalDrop.java)
- [FileDragAndDrop.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FileDragAndDrop.java)
- [DockRuntimeIsolationTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockRuntimeIsolationTest.java)
- [WindowActivationTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java)
- [ExternalDropRoutingTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ExternalDropRoutingTest.java)
- [ShellContentManagerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellContentManagerTest.java)
- [ShellSessionSnapshotTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java)
- [FxWindowSystemTest.java](../../../nbfx-platform/nbfx.platform.workspace/test/unit/src/org/netbeans/modules/nbfx/platform/workspace/FxWindowSystemTest.java)
- [FocusControllerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java)
- [PaneCapabilitiesTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java)
- [DockUndoTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java)

Continue with [module map and dependencies](03-module-map-and-dependencies.md),
[startup](04-appshell-startup.md), [shutdown](05-appshell-shutdown.md),
[WindowSystem lifecycle](06-window-system-lifecycle.md), and
[window state and persistence](07-window-state-and-persistence.md).
