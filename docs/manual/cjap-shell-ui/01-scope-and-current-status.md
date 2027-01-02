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
`08877bb6ad` (`main`: live theme, execution, terminal, templates and test updates). It covers the implemented
application shell, `WindowSystem`, docking/window handles, shell frames and chrome, content
lifecycle, and the persistence paths that actually run at this baseline. It also summarizes the
landed extension services around the shell: `api.execution`/`platform.execution`,
`api.terminal`/`platform.terminal`, `api.templates`/`platform.templates`, and
`api.wizard`/`platform.wizard`.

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
2. **The live dock is composed from the product layout registry.** `WindowCompositionResolver`
   selects the product or neutral `LayoutSpec` from `LayoutRegistry`, `LayoutComposition` maps it to
   `WindowPane`s and a `DockTree`, and the historical `WindowLayoutRegistry` tree is now only the
   fallback. Runtime gestures map between legacy roles and logical layout roles through `DockRoles`.
3. **`WindowSystem` is real and phase-guarded.** Its phases are `IDLE`, `INIT`, `LOADED`, and
   `SHOWN`; it merges view defaults with the persisted MAIN `WindowState` and calls a `WindowSink`.
   Saves go through the schema-2 `SessionState` store; a public `WindowSystem.snapshot()` is still
   absent.
4. **The shell is a session-aware but still partial `WindowSink` adapter.**
   `ShellApplication.apply(WindowState)` applies main-stage geometry/maximization, not area/tab
   placement. Its `snapshotSession()` reports every live `DockWindow` as MAIN, FLOATING or CUSTOM,
   including per-area view-tab ids and the active view for MAIN/FLOATING. Editor tabs (including
   multiview element selection and saved-state document tabs), full legacy tab order and sidecar
   content still run through `SessionRestorer` and `AppState`.
5. **Persistence now has a real all-window session plus shell sidecars.** Workspace
   `ViewStateStore` owns schema-2 `SessionState`; shell `AppState` keeps the legacy pane/tab layout,
   detached `WINDOW_OPTIONS` v1/`GROUP_ID`/redock anchor sidecar, toolbar/editor settings
   (including `editor.indentation`), project-tree hooks, and custom-window v1 live-state
   descriptors plus payload/layout chunks. They are not one atomic transaction.
6. **`ContentStateStore` is standalone.** It correctly stores opaque per-content payloads, but no
   shell startup/shutdown path calls it; custom-window payloads stay in `AppState`.
7. **Chrome profiles are implemented for the main window and effective for secondary windows.**
   Explicit/hint/restored/profile-policy selection happens before MAIN frame creation; floating and
   custom windows resolve an effective profile and decoration before their first show. They do not
   yet get a full per-window `ShellFrame`/region host. Custom providers supply current options
   (title, decoration, profile/hint, close policy, resizability) while the session supplies
   geometry, visibility and remember-bounds state; explicit custom-window creation always shows.
8. **Shutdown has two paths.** Normal close requests confirm and save before coordinator cleanup;
   JavaFX `stop()` is the fallback and captures/saves only when the normal path did not, before
   disposing shell resources. Both paths persist the full live-window session.
9. **Main UX integrations are wired.** Editor tabs use `MultiViewTab`/`SourceElement` where a file
   has extra multiview elements, `ViewToolBar`/`ViewTabPane` keep narrow views usable, the Window
   menu lists open windows via `WindowListMenuFactory`, the Projects/Files trees receive their New
   menu through `FileContextMenuContributor.itemsToCreateIn`, and bundled themes meet AA contrast
   with per-window failure isolation.
10. **Theme ownership is split between standalone and embedded shells.** The standalone shell
    installs `ThemeManager`, configures any product `ThemePolicy` and attaches the main scene. An
    embedded shell does not install the manager; when its lookup publishes a `HostTheme`, explicit
    scopes theme the embedded root, custom/floating windows, detached stages, shell dialogs and
    popups owned by shell windows or nodes, follow `HostTheme.themeProperty()` live and release on
    hide/dispose or embedding close. Parsed theme tokens are cached in the background and
    invalidated by token/theme layer changes or a watcher on the user `nbfx-themes` folder.

## Current status by area

| Area | Status | Baseline reality |
|---|---|---|
| Product metadata and chrome-profile policy | **Implemented** | `ProductProvider`/`Product` and policy resolution exist; the main shell resolves a profile deterministically. |
| Pure layout model, builder, XML, registrations | **Implemented** | `api.layout` supplies the value model and authoring APIs, and `WindowCompositionResolver`/`LayoutComposition` now consume registered layouts for the live composition. |
| Default/custom `ShellFrame` and region host | **Implemented** | The default frame and an API-only custom frame use the runtime host and exact runtime DOCK root. |
| Main-window profile selection/publication | **Implemented** | Explicit profile, valid startup hint, valid restored profile, product default, policy fallback, then neutral fallback; decoration is applied before show. |
| Floating/custom per-window shell chrome | **Partial** | Effective profile/decoration is resolved once before first show; `DetachedWindowChrome` supplies move/close/resize chrome for undecorated **FLOATING** stages. Undecorated custom windows get only the stage style, and there is still no per-window `ShellFrame`/`ShellRegionHost` tree. |
| Instance-scoped `DockRuntime` | **Implemented** | A shell creates an instance with its own `DockArea` and `SlidingArea`. |
| Static `Docking` facade | **Legacy** | It delegates to the most recently registered runtime and remains used by `SessionRestorer`, `DefaultWindowManager`, and other shell code. |
| `WindowSystem` lifecycle/default merge | **Implemented** | Phase guards, listeners, defaults/persisted merge, pruning, session save, baseline capture, and reset are covered by `FxWindowSystemTest`. |
| `WindowSystem` → live pane/tab integration | **Partial** | The running shell's `apply` ignores area/tab data. `snapshotSession()` (since `api.shell` 1.22) persists MAIN/FLOATING view-tab ids and the active view per area from `DockWindow.state()`, but editor tabs, the full legacy tab order, content payloads and detached anchors remain shell sidecars. |
| `SessionState` / schema-2 session persistence | **Implemented** | `SessionState`/`SessionWindowState` exist in `api.shell` (1.21; safe option components added in 1.23); workspace `ViewStateStore` writes schema 2 with migration, backup, completion marker and unsupported-schema refusal. |
| Legacy `AppState`/`SessionRestorer` | **Legacy** | The functioning pane/tab capture and restore path, including detached panes, versioned `WINDOW_OPTIONS` v1/`GROUP_ID` sidecars, editor view state, `DOCUMENT` tabs with `SavedDocument`/`DocumentRestorer`, `TabEntry.element`, and session-entry overrides. |
| Main geometry/profile persistence | **Implemented** | Geometry and profile id round-trip through the session store; `loadProfileId()` is read before profile publication and frame creation. `AppState` also persists `editor.indentation` beside the other editor settings. |
| Detached-window restore | **Implemented** | Restores stable group ids, redock anchors, visibility, safe options, tabs and content through the sidecar plus optional session geometry/options; future-version `WINDOW_OPTIONS` fields are preserved rather than downgraded. |
| Custom-window restore | **Implemented** | `CustomWindowProvider` (`@since` 1.20) recreates fresh content and current options; custom descriptors are v1 and persist only live state (visibility, bounds, remember-bounds, payload/layout generation counts) plus payload/layout. Presentation fields are not written and legacy ones are ignored on restore. The session supplies geometry, visibility and remember-bounds; explicit create always shows; capture before restore preserves stored descriptors. |
| Remembered custom-window bounds | **Implemented** | `WindowOptions.rememberBounds()` uses `AppState`; bounds save on hide/close and restore by stable `WindowId`, now coordinated with the versioned session. |
| Generic content manager | **Partial** | The per-shell manager owns open/close/dispose, activates selected content, and keys by `ContentId`; a second instance with the same id is ignored. Arbitrary open `Content` is still not resolved to a tab by `WindowManager`. |
| Active-content activation bridge | **Implemented** | The shell publishes active view/editor/arbitrary-content lookup through `ActiveComponentContext` (`ActiveComponent.LookupComponent` for custom content) and calls `contentManager.activate(contentId)` for the selected tab; only focus owners inside the dock root republish. |
| Multiview editor tabs and Source tool bar | **Implemented** | `MultiViewTab` adds the element-picking bar and element tool bar around an editor tab; `SourceElement` registers Source at position 1000 with its find/highlight/shift/comment bar. Selection is saved as `TabEntry.element`; `ViewToolBar`/`ViewTabPane` (since 1.10) keep narrow docks from cutting controls. |
| Standalone `ContentStateStore` | **Implemented** | Opaque payload round-trip, per-instance keys, replacement, removal, and clear are tested. |
| Content-state integration with session restore | **Partial** | The store is not connected to shell capture, shutdown, content factories, or layout restoration. Custom-window content state uses the `AppState` sidecar instead. |
| `WindowStateStore` | **Target only** | There is still no type with that name. `ViewStateStore` is the schema-2 implementation, and `WindowSystem` has no public `snapshot()`/`defaultState()`. |
| `FocusController` / `ActiveWindowContext` | **Implemented** internally | `FocusController` tracks active window/group from stage focus, falls back to MAIN, owns the active group's window across same-window focus events, and publishes through the `ActiveWindowContext` service (1.25, `openWindows()` 1.26). The internal service also tracks the showing subset used only for cycle enablement; cycle execution filters `WindowManager.windows()` by `isShowing()`. |
| `DockWindow` title and dispose | **Implemented** | `DockWindow.title()` (`@since` 1.27) supplies a non-blank display title; `DockWindow.dispose()` (`@since` 1.19) releases a window and its content regardless of close policy. Main `hide()` follows the close-request path. |
| Complete three-fact focus model | **Partial** | Window activation and active group are tracked; precise focus-within-window ordering for split groups and full deterministic focus restoration across every lifecycle remain target work. |
| Window close/hide/cycle commands | **Implemented** | `CLOSE_WINDOW` (`Shortcut+Shift+F4`), `HIDE_WINDOW` (no accelerator), `CLOSE_OTHER_WINDOWS` (no accelerator), and wrapping `NEXT_WINDOW`/`PREVIOUS_WINDOW` (`Shortcut+Alt+Period/Comma`; enablement uses showing count, execution filters `WindowManager.windows()` by `isShowing()`). `RESTORE_MINIMIZED` is `Shortcut+Alt+U`. |
| Window menu open-window list | **Implemented** | `WindowListMenuFactory` registers a dynamic `Menus/Window` list of open windows as radio items, marks the active window, activates on selection, and refreshes on stage-title changes. Hidden open windows stay listed but are skipped by cycling. |
| Pane capability policy | **Implemented** | `WindowPane.capabilities` (`@since` 1.24) or neutral role/kind defaults gate maximize/minimize/detach/group-close affordances; `DETACHED` defaults include `DETACHABLE`. Pure `ViewArea` capabilities still do not drive the live dock. |
| Programmatic move/group undo/redo | **Implemented** | `move`, `attach`, dock, float and redock record bounded edits; `moveGroup` is one edit per gesture; structural operations without a complete inverse invalidate history. Undo/redo inspect only the top edit, and exceptions drop the offending edit while older undo entries remain. |
| Executable `DockPolicy` enforcement | **Implemented** | `DefaultWindowManager` evaluates registered `DockPolicy` services for `canDock`/`dock`, programmatic `move`/`attach`/`moveGroup`, floating and redocking; rejected operations do not mutate and announce the reason for accessible gestures. `DockPolicySpec`/`fromSpec` exist; automatic `policyId` resolution is still target work. |
| Coordinated shutdown | **Partial** | Confirmation, ordered participants, asynchronous cleanup, timeout, and `stop()` fallback exist; no direct shutdown unit/integration test was found. `stop()` avoids a duplicate `windowSystem.save()` after a normal capture. |
| `WindowClosePolicy` API and floating close dispatch | **Implemented** | `HIDE`, `REDOCK`, and `CLOSE_CONTENT` are public; floating handles and native close requests dispatch them, with hide/redock tests. |
| Custom-window close dispatch | **Implemented** | `HIDE` and `CLOSE_CONTENT` are implemented and tested; `REDOCK` is rejected by contract for custom windows. |
| `DockPolicySpec` / `DockPolicy.fromSpec` | **Implemented** | Immutable policy data and executable adapter now live in `api.docking`; runtime `DockPolicy` checks use logical layout roles via `DockRoles`. Automatic `ViewArea.policyId` resolution remains target work. |
| `DockWindow.show()` activation | **Implemented** | Main, floating, and custom handles use `WindowActivation` to show, front, and request focus. |
| `ExternalDrop` / `localFilesFrom` | **Implemented** | Drag payloads and local files are adapted into a testable routing record; routing tests cover files, URIs, text, nodes, priority, and exclusions. |
| `TabMover` focus-loss cancellation | **Implemented** | The keyboard move ends and removes its filters/listener when the owning window loses focus. |
| Owner-close propagation and unified multi-window close policy | **Target only** | Individual handle policies and commands exist, but closing MAIN does not yet apply a policy cascade to owned windows, and there is no unified multi-window shutdown state machine. |
| Anchored HUD `OverlayHost` | **Target only** | The visual shell `OVERLAY` region exists, but it is not the target anchored overlay model. |
| Bundled theme contrast and failure isolation | **Implemented** | Bundled theme text pairs meet AA contrast (4.5:1); table/tree-table column headers are themed; a window that fails to theme is logged and isolated from the others; theme disposal clears scenes and attempts both listener removals. |
| `api.theme`, `ThemeManager`, `ThemeScope`, nested theme policy | **Implemented** | The public theme API is in `api.theme` 1.5; `platform.theme` 1.4 is internal and exports no packages. Standalone shell owns install/dispose and product policy; embedded hosts use explicit `ThemeScope`/`HostTheme`, whose `themeProperty()` is observable for live host-theme changes; `ThemePolicy` supports paired `defaultTheme`/`alternateDefaultTheme` defaults and live OS-scheme following while policy-seeded. See [chapter 18](18-branding-theming-status-and-overlays.md), [chapter 30](30-embedded-shell-and-host-themes.md), and [chapter 31](31-theme-manager-themes-and-scopes.md). Remaining target work is mainly `platform.design`, `api.plugins`, and anchored overlays. |
| Live `HostTheme` scopes | **Implemented** | An embedded shell applies the lookup `HostTheme` through explicit scopes on the embedded root, custom/floating windows, detached stages, shell dialogs, and popups whose owner window is a shell window or owner node lies in a scoped root. `HostTheme.themeProperty()` changes update every active scope; scopes close on hide/dispose and reapply on show; embedding close releases all scopes and listeners. Host scene stylesheets/properties stay untouched. |
| Theme token cache, watcher, and registration recovery | **Implemented** | `DefaultThemeTokens` prefetches/caches resolved token snapshots in the background keyed by theme, accent, mode and token stylesheet list; a daemon `WatchService` on the user `nbfx-themes` folder invalidates on `.css`/`.properties` changes; `ThemeTokenRegistry`/`ThemeRegistry` invalidation clears derived token caches, and `ThemeRegistry` invalidation reapplies the active theme on the FX thread (or defers off it) so changed registrations take effect immediately. |
| Execution, terminal, templates, and wizard modules | **Implemented** | `api.execution` 1.1 + `platform.execution` start processes on pipes or platform pseudo-terminals (POSIX PTY on macOS/Linux, ConPTY on Windows); `api.terminal` 1.1 + `platform.terminal` provide the Terminal view, settings and run-in-terminal service; `api.templates` 1.0 + `platform.templates` list/create NetBeans configuration templates; `api.wizard` 1.2 + `platform.wizard` provide the wizard API and dialog with steps, messages and dynamic pages. The New File UI and Projects/Files trees consume these through their own modules and `FileContextMenuContributor`. |

## Names that must not be conflated

| Name | Current meaning | Target distinction |
|---|---|---|
| `org.netbeans.api.nbfx.shell.PaneRole` | Legacy permanent/docked/detached/slide pane identity used by the live shell. | Target `PaneRole` is a logical-area identity in `api.layout`; runtime states are not roles. |
| `org.netbeans.api.nbfx.layout.PaneRole` | Pure CJAP logical-area identity. | It exists, but the live shell imports the shell package's role type. |
| `org.netbeans.api.nbfx.views.ViewArea` | Lightweight live area with `id`, name, location, and weight. | Target `ViewArea` is the richer record in `api.layout`. |
| `WindowState` | One window record: areas/view ids, main geometry, view payload map, profile id. | It is now one entry inside a `SessionState`; it still lacks groups/tree/content order/decoration. |
| `SessionState` | All windows plus the active `WindowId`; non-empty sessions require exactly one canonical MAIN entry (`@since` 1.21). | It is the schema-2 persistence model, not a live JavaFX scene graph. |
| `SessionWindowState` | One window's id, kind, `WindowState` and safe options (visibility, title, decoration, close policy, resizability, remembered bounds; option components `@since` 1.23). | Icons, owners and modality remain product-owned and are not persisted. |
| `WindowContentState` | A `WindowContent.saveState()` snapshot with window id, optional layout, and payload. | It is not `api.content.ContentState`; the shell persists custom content through `AppState` sidecars. |
| `CustomWindowProvider` | Restore-side provider (`@since` 1.20) that owns a custom-window id and returns fresh content plus current options. | Current options own presentation (title, decoration, profile/hint, close policy, resizability); session/descriptor supply geometry, visibility and remember-bounds. |
| `DockWindow.title()` / `dispose()` | Display title (`@since` 1.27) and unconditional release (`@since` 1.19) on public window handles. | `dispose()` is not `close()` policy dispatch; Main hide/close goes through the close-request path. |
| `ContentState` | `ContentId`, instance key, and opaque payload in `api.content`. | It is the input to the standalone `ContentStateStore`. |
| `platform.docking.ViewStateStore` | Preferences-backed schema-2 store for `SessionState`, with the legacy single-window snapshot retained as backup; window child names are lowercase SHA-256 hex. | It implements the target role but is not named `WindowStateStore`; there is no public `WindowSystem.snapshot()`. |
| `platform.shell.ViewStateStore` | SPI for per-project navigator expansion/selection; default is `NONE`. | Unrelated to the workspace class despite the simple name. |
| `DockRuntime.saveLayout()` | Instance method whose body is intentionally empty. | Window-system persistence is owned by `ViewStateStore`; the runtime does not save itself. |
| `WindowSink.snapshot()` | One-window sink operation; the default `snapshotSession()` wraps it as the canonical MAIN entry. | It does not create a public `WindowSystem.snapshot()` API. |
| `WindowSink.snapshotSession()` | Session write seam (`@since` 1.22) used by `WindowSystem.save()`; `ShellApplication` reports every live window. | The public `WindowSystem` interface still exposes no snapshot method. |
| `FocusController` | Internal shell focus policy: active window/group, active-group window ownership, MAIN fallback, publish/reset. | `ActiveWindowContext` is the public observable service; the complete three-fact model remains partial. |
| `ActiveWindowContextService` | Default observable service for active window/group and read-only `openWindows()` (`@since` 1.26); internal `showingWindows()` is used only for cycle enablement (cycle execution filters live `WindowManager.windows()` by `isShowing()`). | Showing windows are not a separate public API; hidden open windows remain in `openWindows()`. |
| `WindowListMenuFactory` | Dynamic `Menus/Window` list built from `openWindows()` and live `WindowManager.windows()`, with radio activation and title refresh. | It does not close windows or replace cycle commands. |
| `MultiViewTab` / `SourceElement` | Internal editor-tab multiview host and public Source element (`api.editor` multiview SPI) that add the element bar and Source tool bar. | They do not replace the editor tab or document ownership. |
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
- [DefaultShellRegionHost.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java)
- [DockWindow.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockWindow.java)
- [CustomWindowProvider.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/CustomWindowProvider.java)
- [WindowSink.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSink.java)
- [WindowOptions.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java)
- [MultiViewTab.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTab.java)
- [SourceElement.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SourceElement.java)
- [ViewToolBar.java](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewToolBar.java)
- [ViewTabPane.java](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewTabPane.java)
- [WindowListMenuFactory.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowListMenuFactory.java)
- [WindowSystem contract](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSystem.java)
- [WindowSystem implementation](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java)
- [WindowSystem tests](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/FxWindowSystemTest.java)
- [AppShell conformance tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppShellConformanceTest.java)
- [Custom shell/rollback tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomShellProviderTest.java)
- [Remembered custom bounds tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java)
- [Custom descriptor tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java)
- [MultiViewTab tests](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java)
- [ContentStateStore tests](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/ContentStateStoreTest.java)
- [WindowClosePolicy.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java)
- [DockPolicySpec.java](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockPolicySpec.java)
- [WindowActivation.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java)
- [ExternalDrop.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ExternalDrop.java)
- [ExternalDropRoutingTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ExternalDropRoutingTest.java)
- [WindowManagerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java)
- [DockPolicyTest.java](../../../nbfx-platform/nbfx.api.docking/test/unit/src/org/netbeans/api/nbfx/docking/DockPolicyTest.java)
- [SessionState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionState.java)
- [SessionWindowState.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionWindowState.java)
- [ActiveWindowContext.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java)
- [FocusController.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java)
- [ActiveWindowContextService.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveWindowContextService.java)
- [PaneCapabilities.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilities.java)
- [WindowChromeProfiles.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfiles.java)
- [DetachedWindowChrome.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DetachedWindowChrome.java)
- [ViewStateStore.java (schema 2)](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/ViewStateStore.java)
- [ShellSessionSnapshotTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java)
- [FocusControllerTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java)
- [PaneCapabilitiesTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java)
- [WindowChromeProfilesTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfilesTest.java)
- [DockUndoTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java)
- [CustomWindowStateTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java)
- [ShellCommandsProviderTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java)
- [HostTheme.java](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/HostTheme.java)
- [ThemeManager.java](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemeManager.java)
- [ThemePolicy.java](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemePolicy.java)
- [HostThemeSupport.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/HostThemeSupport.java)
- [DefaultThemeTokens.java](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokens.java)
- [ThemeRegistry.java](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistry.java)
- [ShellEmbeddingTest.java](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellEmbeddingTest.java)
- [DefaultThemeTokensTest.java](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokensTest.java)
- [ThemeRegistrationParityTest.java](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistrationParityTest.java)
- [ExecutionService.java](../../../nbfx-platform/nbfx.api.execution/src/org/netbeans/api/nbfx/execution/ExecutionService.java)
- [TerminalService.java](../../../nbfx-platform/nbfx.api.terminal/src/org/netbeans/api/nbfx/terminal/TerminalService.java)
- [TemplateRegistry.java](../../../nbfx-platform/nbfx.api.templates/src/org/netbeans/api/nbfx/templates/TemplateRegistry.java)
- [TemplateCreator.java](../../../nbfx-platform/nbfx.api.templates/src/org/netbeans/api/nbfx/templates/TemplateCreator.java)
- [Wizard.java](../../../nbfx-platform/nbfx.api.wizard/src/org/netbeans/api/nbfx/wizard/Wizard.java)
- [WizardPanel.java](../../../nbfx-platform/nbfx.api.wizard/src/org/netbeans/api/nbfx/wizard/WizardPanel.java)
- [WizardMessage.java](../../../nbfx-platform/nbfx.api.wizard/src/org/netbeans/api/nbfx/wizard/WizardMessage.java)

## Current versus target

The target is one application-scoped runtime owning one dock runtime, window system, content
manager, view manager, theme manager, and focus controller; `WindowStateStore` owns a complete
`SessionState`, while `ContentStateStore` owns only content payloads. The baseline now has a real
versioned session store, a session-aware sink, restored MAIN/secondary profiles, provider-based
custom-window restore with current product options, an internal focus controller with active-group
ownership, live pane capabilities, enforced programmatic docking policies, multiview editor tabs
with Source tool bars, a Window-menu window list with Close Other, live observable host-theme
scopes for embedded roots/windows/dialogs/owned popups, background token caching with user-theme
watch invalidation, and AA-contrast themes. The baseline also carries the execution, terminal,
template, and wizard platform services described in the module map. It still lacks the unified
runtime, the named `WindowStateStore`/public `WindowSystem.snapshot()`, full per-window
frame/region chrome, owner-close cascade, the complete three-fact focus model, and a single atomic
persistence transaction across session, sidecars and content payloads. Use the current APIs above
when coding against this baseline; use the ADR/reference only when planning migration.
