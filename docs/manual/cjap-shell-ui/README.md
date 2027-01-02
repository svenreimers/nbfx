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
# CJAP Shell/UI implementation manual

This manual explains the WindowSystem, AppShell, docking, window, theme, and chrome behavior implemented on
`main`. It is written for product developers, module contributors, shell maintainers, and
test authors who need to use or extend the nbfx application framework without importing platform
implementation types.

**Documentation baseline:** commit `08877bb6ad` (`main`: live theme, execution, terminal, templates and test updates).
The manual describes that committed branch state. Later or uncommitted work is outside its baseline.

The existing [CJAP target reference](../../reference/cjap-shell-ui.md) describes the intended end state.
This manual describes what the branch actually does. Where the two differ, the difference is called out
explicitly rather than presenting a planned API as available.

## Status legend

| Label | Meaning |
|---|---|
| **Implemented** | The behavior exists in this branch and has direct implementation/test coverage. |
| **Partial** | A usable subset exists, but the complete CJAP contract is not implemented. |
| **Legacy** | Transitional behavior remains available for existing consumers. |
| **Target only** | Described by the ADR/reference but not available in this baseline. |

## Read this first

- New products should normally use the neutral default shell or provide a `ShellProvider`; they should
  not subclass `ShellApplication` merely to obtain standard chrome.
- `WindowSystem` orchestrates lifecycle and persists the versioned all-window session (schema 2). The
  running shell reports every live window through `WindowSink.snapshotSession()`; the current
  `api.shell` specification version is 1.31, and the implementation module is now
  `platform.docking`.
- `WindowManager` is the public docking/window operation surface. Its `DockRequest`, decision,
  result, and policy types moved to the dedicated `api.docking` module, and their target area is a
  logical `api.layout.PaneRole`. `DockRoles` maps runtime roles to/from the active layout.
- The product layout now drives first-run composition: `WindowCompositionResolver` resolves the
  product's `LayoutSpec` (or neutral `PlatformLayout`) from `LayoutRegistry` and converts it through
  `LayoutComposition`; the legacy `WindowLayouts` tree is only the fallback.
- Themes are public through `api.theme` 1.5: `ThemeManager`, `Theme`, `ThemeTokens`, `ThemeScope`,
  `ThemePolicy` (including paired light/dark defaults), and `@ThemeRegistration`. The standalone
  shell owns `ThemeManager.install/dispose` and product policy; embedded shells remain host-themed
  unless a `HostTheme` supplies `themeProperty()` (a constant snapshot of `theme()` by default).
  A published host theme is applied through explicit scopes across the embedded root, custom and
  floating windows, detached stages, shell dialogs, and popups owned by shell windows or nodes;
  those scopes follow host theme changes live without touching the host scene.
- `ShellEmbedding` mounts the complete AppShell inside a host-owned JavaFX root without creating a
  Stage, installing an application theme, or persisting a session. With a `HostTheme` in the
  embedding lookup, the root and its own windows, detached stages, dialogs and owned popups receive
  live scoped theming; the host scene remains untouched.
- Tool bars are customizable at runtime: users can toggle bars, choose small icons, reorder, add or
  remove commands, and create their own bars through `ToolBarContainer`, `ToolBarCustomizer`, and
  the View > Toolbars menu.
- `ContentSource` and `SourceHandler` define source-to-content routing through `SourceRouter`; the
  API is landed but not yet wired into shell/editor open call sites.
- `NodeModel`, `ExplorerContext`, `NodeView`, and the default `platform.nodes` renderer provide the
  toolkit-free explorer contract and initial JavaFX implementation.
- Main chrome profiles select the **main window's** profile before frame creation, and the restored
  MAIN profile is read before publication. Floating and custom windows resolve an effective
  profile, decoration and safe options once before first show, but they still do not build a full
  per-window `ShellFrame`/`ShellRegionHost` chrome tree.
- Custom windows are recreated by a single `CustomWindowProvider` (since 1.20). Its current options
  own title, icon, owner, modality, decoration, profile/hint selection, close policy and
  resizability; the versioned session and sidecar supply geometry, visibility and the
  remembered-bounds flag. The `AppState` custom descriptor is v1 and writes only live state
  (visibility, bounds, remember-bounds, payload/layout generation counts). Detached windows restore
  stable group ids, redock anchors, visibility and safe options from their `WINDOW_OPTIONS` v1
  sidecar plus versioned session overrides.
- Editor tabs can host registered multiview elements: `MultiViewTab` adds the element-picking bar
  and element tool bar, `SourceElement` supplies the Source view and its editor tool bar beside the
  tab, and `ViewToolBar`/`ViewTabPane` provide the public narrow-view minimum-size and overflow
  behavior. The Window menu also has a dynamic open-window list (`WindowListMenuFactory`) with
  radio selection and live stage-title refresh.
- A custom `ShellFrame` must use the runtime `ShellRegionHost` (default `DefaultShellRegionHost`)
  and mount the exact runtime DOCK root.
- The visual shell OVERLAY region is not the target anchored `OverlayHost`/HUD model.
- Bundled themes are covered at WCAG AA contrast (4.5:1) for text pairs, table/tree-table column
  headers take the theme, and one window failing to theme is logged without keeping the others
  from it or uninstalling the theme.
- JavaFX scene and window mutations belong on the JavaFX Application Thread unless a chapter explicitly
  documents a headless/persistence exception.

## Recent implementation additions

- **Docking module split.** `DockDecision`, `DockModifier`, `DockPolicy`, `DockPolicySpec`,
  `DockRequest`, and `DockResult` now live in `api.docking`; `platform.workspace` was renamed to
  `platform.docking`. Policy target areas use logical `api.layout.PaneRole` values and `DockRoles`
  maps them to the runtime panes (`nbfx:editor`, `nbfx:explorer` in the neutral layout).
- **Theme API, live host themes, and scoped theming.** `api.theme` 1.5 provides `ThemeManager`,
  `Theme`, typed `ThemeTokens`, `ThemeScope`, `ThemePolicy`/provider, `HostTheme` and repeatable
  `@ThemeRegistration`; `platform.theme` 1.4 keeps the runtime internal. `HostTheme.themeProperty()`
  is observable (its default is a constant snapshot of `theme()`), and `ThemePolicy` gained an
  optional `alternateDefaultTheme` so policy defaults can pair light and dark themes and follow
  live OS scheme changes until the user explicitly chooses a theme. Embedded shells apply a
  published host theme as explicit scopes on the embedded root, custom/floating windows, detached
  stages, shell dialogs and popups owned by shell windows or nodes; `ThemeScope.setTheme` updates
  every live scope, scopes close on hide/dispose and reapply on show, and embedding close releases
  them all while leaving host scene styles and properties untouched.
- **Theme token cache and registration recovery.** `platform.theme` prefetches and caches parsed
  token snapshots in the background keyed by theme, accent, mode and the active token stylesheet
  list. A daemon `WatchService` on the user `nbfx-themes` folder invalidates the cache when an
  overlay `.css` or sidecar `.properties` changes; token/theme layer invalidation also clears the
  derived cache, and `ThemeRegistry` invalidation reapplies the active theme on the FX thread
  (deferring with `Platform.runLater` off it) so added or removed registered themes take effect
  immediately. Processor and runtime theme-registration validators are held to identical
  decisions by `ThemeRegistrationParityTest`.
- **Product composition and layout registry.** Product metadata is published through
  `ShellContext.product()`, drives title/icons/styles/root classes, theme policy and layout
  selection. `WindowCompositionResolver` + `LayoutComposition` turn the selected `LayoutSpec` into
  live panes/groups/tree, with the legacy tree as fallback. `platform.product` provides strict
  `product.yaml` validation, provider generation, family/variant tooling and build targets.
- **Embedded AppShell.** `ShellEmbedding.open(...)` mounts the complete shell in a host JavaFX
  root with no Stage, no global theme installation and no session persistence. Closing disposes
  embedded windows/content and removes only stylesheets the embedding inserted.
- **Toolbar customization.** `ToolBarContainer` now wraps bars across rows, supports hidden bars,
  drag reorder/new rows, context-menu and View > Toolbars commands, a Customize Toolbars dialog,
  user bars (`user.N`), small toolbar icons, and persisted arrangement/visibility/item edits.
- **Actions and context scoping.** `Command.getCategory()` groups toolbar commands;
  `Command.scopesToActiveDocument()` and live `Lookup` resolution replace the removed
  `createScoped(...)` APIs; `ActionIds.OUTPUT_FILTER` is registered. `api.actions` 2.11 adds
  `FileContextMenuContributor.itemsToCreateIn(FileObject)`; the Projects and Files trees ask
  contributors for their New menu and placement rules without depending on templates or wizards.
- **Execution, terminal, templates, and wizards.** `api.execution` 1.1 / `platform.execution` start
  processes on pipes or pseudo-terminals (JDK POSIX PTY on macOS/Linux, ConPTY on Windows).
  `api.terminal` 1.1 / `platform.terminal` provide the dockable Terminal view, settings/options and
  run-in-terminal service. `api.templates` 1.0 / `platform.templates` list and create NetBeans
  configuration templates, `api.wizard` 1.2 / `platform.wizard` provide the wizard contract and
  themed dialog with steps, messages and pages that depend on earlier pages, and the New File
  integration uses these services through its own contributor.
- **Content sources and explorer models.** `ContentSource`, `SourceHandler`, `SourceRouter`, and
  `ContentManager.open(ContentSource)` define source routing. `api.nodes` supplies `NodeModel`,
  `ChildrenModel`, `ChildFactory`, and `ExplorerContext`; `api.views` adds `NodeView` and the
  `platform.nodes` default JavaFX renderer.
- **Earlier main features remain current.** Schema-2 session persistence, restored MAIN/detached/
  custom windows, provider-owned custom presentation, executable docking policies, undo/redo,
  pane capabilities, multiview editor tabs and `SourceElement`, `WindowListMenuFactory`,
  `DockWindow.title()/dispose()`, focus/window context, and WCAG-AA theme contrast all remain
  implemented as documented in their chapters.

## Quick navigation by task

| Task | Start here |
|---|---|
| Understand the architecture | [Architecture overview](02-architecture-overview.md) |
| Start or stop an application | [AppShell startup](04-appshell-startup.md), [shutdown](05-appshell-shutdown.md) |
| Drive window lifecycle or reset layout | [WindowSystem lifecycle](06-window-system-lifecycle.md) |
| Understand saved state | [Window state and persistence](07-window-state-and-persistence.md) |
| Move, split, float, or redock content | [WindowManager](09-window-manager-and-identities.md), [docking operations](11-docking-operations-and-pane-behavior.md) |
| Create a custom window | [Main, custom, and multiwindow handles](13-main-custom-and-multiwindow-handles.md) |
| Provide a custom shell | [ShellProvider and ShellFrame](14-shell-provider-and-frame-contract.md) |
| Add chrome contributions | [Shell regions](15-shell-regions-and-contributions.md), [profiles](16-chrome-profiles.md) |
| Add menus/toolbars/actions or New menu/context-menu contributions | [Actions and surfaces](17-actions-menus-toolbars-and-ribbons.md), [toolbar customization](32-toolbar-customization.md) |
| Use themes or scoped theming | [Theme manager, themes, and scopes](31-theme-manager-themes-and-scopes.md), [branding/theming](18-branding-theming-status-and-overlays.md), [embedded host themes](30-embedded-shell-and-host-themes.md) |
| Compose a product or embed the shell | [Product composition](29-product-composition-and-descriptors.md), [embedded shell](30-embedded-shell-and-host-themes.md) |
| Run processes, open terminals, or use templates/wizards | [Module map and dependencies](03-module-map-and-dependencies.md), [actions and menus](17-actions-menus-toolbars-and-ribbons.md) |
| Route content sources or render explorer models | [Content sources](33-content-sources-and-routing.md), [explorer and NodeView](34-explorer-model-and-nodeview.md) |
| Register declarative metadata | [Annotations and layer schema](24-annotations-and-layer-schema.md) |
| Test a change | [Testing, build, and conformance](26-testing-build-and-conformance.md) |
| Diagnose a failure | [Errors and troubleshooting](25-errors-and-troubleshooting.md) |
| Plan migration to the target | [Current-to-target migration](27-current-to-target-migration.md) |

## Table of contents

### Part I — Orientation and architecture

1. [Scope and current status](01-scope-and-current-status.md)
2. [Architecture overview](02-architecture-overview.md)
3. [Module map and dependencies](03-module-map-and-dependencies.md)

### Part II — AppShell and WindowSystem lifecycle

4. [AppShell startup](04-appshell-startup.md)
5. [AppShell shutdown](05-appshell-shutdown.md)
6. [WindowSystem lifecycle](06-window-system-lifecycle.md)
7. [Window state and persistence](07-window-state-and-persistence.md)

### Part III — Layout, docking, and windows

8. [Layout and window composition](08-layout-and-window-composition.md)
9. [WindowManager and identities](09-window-manager-and-identities.md)
10. [Docking requests and policies](10-docking-requests-and-policies.md)
11. [Docking operations and pane behavior](11-docking-operations-and-pane-behavior.md)
12. [Floating and redocking](12-floating-and-redocking.md)
13. [Main, custom, and multiwindow handles](13-main-custom-and-multiwindow-handles.md)

### Part IV — ShellProvider and Chrome

14. [ShellProvider and frame contract](14-shell-provider-and-frame-contract.md)
15. [Shell regions and contributions](15-shell-regions-and-contributions.md)
16. [Chrome profiles](16-chrome-profiles.md)
17. [Actions, menus, toolbars, and ribbons](17-actions-menus-toolbars-and-ribbons.md)
18. [Branding, theming, status, and overlays](18-branding-theming-status-and-overlays.md)

### Part V — Content, interaction, and integration

19. [Content, view, and editor lifecycle](19-content-view-and-editor-lifecycle.md)
20. [Drag and drop](20-drag-and-drop.md)
21. [Threading, focus, and accessibility](21-threading-focus-and-accessibility.md)
22. [Product integration recipes](22-product-integration-recipes.md)

### Part VI — Practical guides and reference

23. [Public API catalog](23-public-api-catalog.md)
24. [Annotations and layer schema](24-annotations-and-layer-schema.md)
25. [Errors and troubleshooting](25-errors-and-troubleshooting.md)
26. [Testing, build, and conformance](26-testing-build-and-conformance.md)
27. [Current-to-target migration](27-current-to-target-migration.md)
28. [Glossary and source index](28-glossary-and-source-index.md)

### Part VII — Landed extension subsystems

29. [Product composition and descriptors](29-product-composition-and-descriptors.md)
30. [Embedded shell and host themes](30-embedded-shell-and-host-themes.md)
31. [Theme manager, themes, and scopes](31-theme-manager-themes-and-scopes.md)
32. [Toolbar customization](32-toolbar-customization.md)
33. [Content sources and routing](33-content-sources-and-routing.md)
34. [Explorer model and NodeView](34-explorer-model-and-nodeview.md)

## Documentation conventions

Every chapter aims to provide:

1. a plain-language behavior summary;
2. current public API signatures;
3. a step-by-step runtime sequence;
4. Mermaid or ASCII diagrams for significant behavior;
5. defaults, invariants, ownership, and disposal rules;
6. error cases and rejection reasons;
7. threading and accessibility notes;
8. a copyable example where applicable;
9. links to implementing source files and tests; and
10. a **Current vs target** note.

All diagrams are source-controlled text. No screenshot is required to understand a lifecycle or state
transition.

## Architectural context

- [ADR 0001 — CJAP shell and UI architecture](../../architecture/adr-0001-cjap-shell-ui.md)
- [CJAP target reference](../../reference/cjap-shell-ui.md)
- [CJAP shell/UI implementation plan](../../plan/cjap-shell-ui-implementation.md)
- [Repository and build guide](../../repo-and-build.md)
