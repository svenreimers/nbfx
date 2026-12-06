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
# 1. Scope and current status

## What this manual describes

This manual describes the CJAP shell/UI code at documentation baseline commit
`9146a8487d` (`C3-5q: add window cycling`). It covers the implemented
application shell, `WindowSystem`, docking/window handles, shell frames and chrome, content
lifecycle, and the persistence paths that actually run at this baseline.

The governing sources are:

- the [ADR 0001 architecture decision](../../architecture/adr-0001-cjap-shell-ui.md);
- the [CJAP target reference](../../reference/cjap-shell-ui.md);
- the [implementation plan](../../plan/cjap-shell-ui-implementation.md); and
- the linked Java sources and tests in this repository.

The ADR and target reference describe the intended end state. They are **not** evidence that an
API exists. Where source and target differ, this manual says so explicitly. Later branches and
uncommitted work are outside this baseline.

## Status vocabulary

| Label | Meaning in this manual |
|---|---|
| **Implemented** | The behavior exists at this baseline. A direct implementation and relevant test evidence are linked where available. |
| **Partial** | A usable subset exists, but the complete CJAP contract is not present or not wired into the running shell. |
| **Legacy** | Transitional behavior remains for existing consumers; it is not the target ownership/API model. |
| **Target only** | The ADR/reference describes it, but the baseline has no usable implementation. |

“Implemented” does not mean “complete CJAP conformance.” In particular, an implemented
`WindowSystem` lifecycle can coexist with a partial shell integration.

## The shortest accurate description of the baseline

1. **`ShellApplication` is the composition root.** It owns the primary `Stage`, frame or legacy
   chrome, a per-shell `DefaultContentManager`, a `DefaultWindowManager`, `AppState`, a
   `SessionRestorer`, and an internal `FocusController`. There is no `ShellRuntime` class yet.
2. **The live dock is still the legacy composition model.** `WindowCompositionResolver`,
   `WindowPaneRegistry`, `WindowLayoutRegistry`, `DockTree`, `NbfxTabPane`, and `SlidingArea` build
   the running UI. The pure `api.layout` `LayoutSpec` model exists, but startup does not construct
   the live dock from it.
3. **`WindowSystem` is real and phase-guarded.** Its phases are `IDLE`, `INIT`, `LOADED`, and
   `SHOWN`; it merges view defaults with the persisted MAIN `WindowState` and calls a `WindowSink`.
   Saves go through the schema-2 `SessionState` store; a public `WindowSystem.snapshot()` is still
   absent.
4. **The shell is a session-aware but still partial `WindowSink` adapter.**
   `ShellApplication.apply(WindowState)` applies main-stage geometry/maximization, not area/tab
   placement. Its `snapshotSession()` reports every live `DockWindow` as MAIN, FLOATING or CUSTOM,
   including per-area view-tab ids and the active view for MAIN/FLOATING. Editor tabs, full legacy
   tab order and sidecar content still run through `SessionRestorer` and `AppState`.
5. **Persistence now has a real all-window session plus shell sidecars.** Workspace
   `ViewStateStore` owns schema-2 `SessionState`; shell `AppState` keeps the legacy pane/tab layout,
   detached `WINDOW_OPTIONS`/`GROUP_ID`/redock anchor sidecar, toolbar/editor settings, project-tree
   hooks, and custom-window descriptors. They are not one atomic transaction.
6. **`ContentStateStore` is standalone.** It correctly stores opaque per-content payloads, but no
   shell startup/shutdown path calls it; custom-window payloads stay in `AppState`.
7. **Chrome profiles are implemented for the main window and effective for secondary windows.**
   Explicit/hint/restored/profile-policy selection happens before MAIN frame creation; floating and
   custom windows resolve an effective profile and decoration before their first show. They do not
   yet get a full per-window `ShellFrame`/region host.
8. **Shutdown has two paths.** Normal close requests confirm and save before coordinator cleanup;
   JavaFX `stop()` is the fallback and also captures/saves before disposing shell resources. Both
   paths now persist the full live-window session.

## Current status by area

| Area | Status | Baseline reality |
|---|---|---|
| Product metadata and chrome-profile policy | **Implemented** | `ProductProvider`/`Product` and policy resolution exist; the main shell resolves a profile deterministically. |
| Pure layout model, builder, XML, registrations | **Implemented** | `api.layout` contains the CJAP value model and authoring APIs. It is not the live dock's startup schema. |
| Default/custom `ShellFrame` and region host | **Implemented** | The default frame and an API-only custom frame use the runtime host and exact runtime DOCK root. |
| Main-window profile selection/publication | **Implemented** | Explicit profile, valid startup hint, valid restored profile, product default, policy fallback, then neutral fallback; decoration is applied before show. |
| Floating/custom per-window shell chrome | **Partial** | Effective profile/decoration is resolved once before first show; `DetachedWindowChrome` supplies move/close/resize chrome for undecorated **FLOATING** stages. Undecorated custom windows get only the stage style, and there is still no per-window `ShellFrame`/`ShellRegionHost` tree. |
| Instance-scoped `DockRuntime` | **Implemented** | A shell creates an instance with its own `DockArea` and `SlidingArea`. |
| Static `Docking` facade | **Legacy** | It delegates to the most recently registered runtime and remains used by `SessionRestorer`, `DefaultWindowManager`, and other shell code. |
| `WindowSystem` lifecycle/default merge | **Implemented** | Phase guards, listeners, defaults/persisted merge, pruning, session save, baseline capture, and reset are covered by `FxWindowSystemTest`. |
| `WindowSystem` → live pane/tab integration | **Partial** | The running shell's `apply` ignores area/tab data. `snapshotSession()` persists MAIN/FLOATING view-tab ids and the active view per area from `DockWindow.state()`, but editor tabs, the full legacy tab order, content payloads and detached anchors remain shell sidecars. |
| `SessionState` / schema-2 session persistence | **Implemented** | `SessionState`/`SessionWindowState` exist in `api.shell` (1.20/1.22); workspace `ViewStateStore` writes schema 2 with migration, backup, completion marker and unsupported-schema refusal. |
| Legacy `AppState`/`SessionRestorer` | **Legacy** | The functioning pane/tab capture and restore path, including detached panes, stable `GROUP_ID`/`WINDOW_OPTIONS` sidecars, editor view state, and session-entry overrides. |
| Main geometry/profile persistence | **Implemented** | Geometry and profile id round-trip through the session store; `loadProfileId()` is read before profile publication and frame creation. |
| Detached-window restore | **Implemented** | Restores stable group ids, redock anchors, visibility, safe options, tabs and content through the sidecar plus optional session geometry/options. |
| Custom-window restore | **Implemented** | `CustomWindowProvider` recreates product content from persisted payload/layout; safe options, visibility and bounds merge with the session entry. |
| Remembered custom-window bounds | **Implemented** | `WindowOptions.rememberBounds()` uses `AppState`; bounds save on hide/close and restore by stable `WindowId`, now coordinated with the versioned session. |
| Generic content manager | **Partial** | The per-shell manager owns open/close/dispose, but keys only by `ContentId`; a second instance with the same id is ignored. |
| Standalone `ContentStateStore` | **Implemented** | Opaque payload round-trip, per-instance keys, replacement, removal, and clear are tested. |
| Content-state integration with session restore | **Partial** | The store is not connected to shell capture, shutdown, content factories, or layout restoration. Custom-window content state uses the `AppState` sidecar instead. |
| `WindowStateStore` | **Target only** | There is still no type with that name. `ViewStateStore` is the schema-2 implementation, and `WindowSystem` has no public `snapshot()`/`defaultState()`. |
| `FocusController` / `ActiveWindowContext` | **Implemented** internally | `FocusController` tracks active window/group from stage focus, falls back to MAIN, and publishes through the `ActiveWindowContext` service (1.24/1.25). |
| Complete three-fact focus model | **Partial** | Window activation and active group are tracked; precise focus-within-window ordering for split groups and full deterministic focus restoration across every lifecycle remain target work. |
| Window close/hide/cycle commands | **Implemented** | `CLOSE_WINDOW` (Shortcut+Shift+F4), `HIDE_WINDOW` (Shortcut+Shift+H), and wrapping `NEXT_WINDOW`/`PREVIOUS_WINDOW` (Shortcut+Alt+Period/Comma) act on the active detached/custom window and the MAIN-first open-window list. |
| Pane capability policy | **Implemented** | `WindowPane.capabilities` (1.23) or neutral role/kind defaults gate maximize/minimize/detach/group-close affordances. Pure `ViewArea` capabilities still do not drive the live dock. |
| Programmatic move/group undo/redo | **Implemented** | `move`, `attach`, dock, float and redock record bounded edits; `moveGroup` is one edit per gesture; structural operations without a complete inverse invalidate history. |
| Coordinated shutdown | **Partial** | Confirmation, ordered participants, asynchronous cleanup, timeout, and `stop()` fallback exist; no direct shutdown unit/integration test was found. |
| `WindowClosePolicy` API and floating close dispatch | **Implemented** | `HIDE`, `REDOCK`, and `CLOSE_CONTENT` are public; floating handles and native close requests dispatch them, with hide/redock tests. |
| Custom-window close dispatch | **Implemented** | `HIDE` and `CLOSE_CONTENT` are implemented and tested; `REDOCK` is rejected by contract for custom windows. |
| `DockPolicySpec` / `DockPolicy.fromSpec` | **Implemented** | Immutable declarative policy data and an executable adapter exist in `api.shell`; production code does not yet construct/wire them. |
| `DockWindow.show()` activation | **Implemented** | Main, floating, and custom handles use `WindowActivation` to show, front, and request focus. |
| `ExternalDrop` / `localFilesFrom` | **Implemented** | Drag payloads and local files are adapted into a testable routing record; routing tests cover files, URIs, text, nodes, priority, and exclusions. |
| `TabMover` focus-loss cancellation | **Implemented** | The keyboard move ends and removes its filters/listener when the owning window loses focus. |
| Owner-close propagation and unified multi-window close policy | **Target only** | Individual handle policies and commands exist, but closing MAIN does not yet apply a policy cascade to owned windows, and there is no unified multi-window shutdown state machine. |
| Anchored HUD `OverlayHost` | **Target only** | The visual shell `OVERLAY` region exists, but it is not the target anchored overlay model. |
| Target theme/design/plugin module split | **Target only** | Current theme and shell implementation modules do not match the target `api.theme`, `platform.design`, `api.plugins`, and `platform.shell.default` map. |

## Names that must not be conflated

| Name | Current meaning | Target distinction |
|---|---|---|
| `org.netbeans.api.nbfx.shell.PaneRole` | Legacy permanent/docked/detached/slide pane identity used by the live shell. | Target `PaneRole` is a logical-area identity in `api.layout`; runtime states are not roles. |
| `org.netbeans.api.nbfx.layout.PaneRole` | Pure CJAP logical-area identity. | It exists, but the live shell imports the shell package's role type. |
| `org.netbeans.api.nbfx.views.ViewArea` | Lightweight live area with `id`, name, location, and weight. | Target `ViewArea` is the richer record in `api.layout`. |
| `WindowState` | One window record: areas/view ids, main geometry, view payload map, profile id. | It is now one entry inside a `SessionState`; it still lacks groups/tree/content order/decoration. |
| `SessionState` | All windows plus the active `WindowId`; non-empty sessions require exactly one canonical MAIN entry. | It is the schema-2 persistence model, not a live JavaFX scene graph. |
| `SessionWindowState` | One window's id, kind, `WindowState` and safe options (visibility, title, decoration, close policy, resizability, remembered bounds). | Icons, owners and modality remain product-owned and are not persisted. |
| `WindowContentState` | A `WindowContent.saveState()` snapshot with window id, optional layout, and payload. | It is not `api.content.ContentState`; the shell persists custom content through its own sidecar. |
| `ContentState` | `ContentId`, instance key, and opaque payload in `api.content`. | It is the input to the standalone `ContentStateStore`. |
| `platform.workspace.ViewStateStore` | Preferences-backed schema-2 store for `SessionState`, with the legacy single-window snapshot retained as backup. | It implements the target role but is not named `WindowStateStore`; there is no public `WindowSystem.snapshot()`. |
| `platform.shell.ViewStateStore` | SPI for per-project navigator expansion/selection; default is `NONE`. | Unrelated to the workspace class despite the simple name. |
| `DockRuntime.saveLayout()` | Instance method whose body is intentionally empty. | Window-system persistence is owned by `ViewStateStore`; the runtime does not save itself. |
| `WindowSink.snapshot()` | One-window sink operation; the default `snapshotSession()` wraps it as the canonical MAIN entry. | It does not create a public `WindowSystem.snapshot()` API. |
| `WindowSink.snapshotSession()` | Session write seam used by `WindowSystem.save()`; `ShellApplication` reports every live window. | The public `WindowSystem` interface still exposes no snapshot method. |
| `FocusController` | Internal shell focus policy: active window/group, MAIN fallback, publish/reset. | `ActiveWindowContext` is the public observable service; the complete three-fact model remains partial. |
| `WindowChromeProfiles` | Internal runtime adapter around `ShellProfileResolver` for product policy/hints and effective secondary-window options. | It is not a public profile API. |
| `PaneCapabilities` | Internal resolver of declared `WindowPane` capabilities and neutral role/kind defaults. | It drives live pane affordances, not pure `api.layout.ViewArea.capabilities`. |

## Reading paths

- **Part I:** [architecture overview](02-architecture-overview.md) and
  [module map/dependencies](03-module-map-and-dependencies.md).
- **Part II:** [startup](04-appshell-startup.md), [shutdown](05-appshell-shutdown.md),
  [WindowSystem lifecycle](06-window-system-lifecycle.md), and
  [state/persistence](07-window-state-and-persistence.md).
- Later chapters cover layout/docking/windows, shell providers/chrome, content/interaction, and
  practical migration guidance. This chapter does not assume those unread chapters.

## Primary evidence

- [Shell composition root](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java)
- [WindowSystem contract](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSystem.java)
- [WindowSystem implementation](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/DefaultWindowSystem.java)
- [WindowSystem tests](../../../nbfx-platform/nbfx.platform.workspace/test/unit/src/org/netbeans/modules/nbfx/platform/workspace/FxWindowSystemTest.java)
- [AppShell conformance tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppShellConformanceTest.java)
- [Custom shell/rollback tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomShellProviderTest.java)
- [Remembered custom bounds tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java)
- [ContentStateStore tests](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/ContentStateStoreTest.java)
- [WindowClosePolicy.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java)
- [DockPolicySpec.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockPolicySpec.java)
- [WindowActivation.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java)
- [ExternalDrop.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ExternalDrop.java)
- [ExternalDropRoutingTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ExternalDropRoutingTest.java)
- [WindowManagerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java)
- [DockPolicyTest.java](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockPolicyTest.java)
- [SessionState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionState.java)
- [SessionWindowState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionWindowState.java)
- [ActiveWindowContext.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java)
- [FocusController.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java)
- [ActiveWindowContextService.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveWindowContextService.java)
- [PaneCapabilities.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilities.java)
- [WindowChromeProfiles.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfiles.java)
- [DetachedWindowChrome.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DetachedWindowChrome.java)
- [ViewStateStore.java (schema 2)](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/ViewStateStore.java)
- [ShellSessionSnapshotTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java)
- [FocusControllerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java)
- [PaneCapabilitiesTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java)
- [WindowChromeProfilesTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfilesTest.java)
- [DockUndoTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java)
- [CustomWindowStateTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java)
- [ShellCommandsProviderTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java)

## Current versus target

The target is one application-scoped runtime owning one dock runtime, window system, content
manager, view manager, theme manager, and focus controller; `WindowStateStore` owns a complete
`SessionState`, while `ContentStateStore` owns only content payloads. The baseline now has a real
versioned session store, a session-aware sink, restored MAIN/secondary profiles, provider-based
custom-window restore, an internal focus controller and live pane capabilities. It still lacks the
unified runtime, the named `WindowStateStore`/public `WindowSystem.snapshot()`, full per-window
frame/region chrome, owner-close cascade, the complete three-fact focus model, and a single atomic
persistence transaction across session, sidecars and content payloads. Use the current APIs above
when coding against this baseline; use the ADR/reference only when planning migration.
