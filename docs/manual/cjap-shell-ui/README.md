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

This manual explains the WindowSystem, AppShell, docking, window, and chrome behavior implemented on
`feat/cjap-shell-ui`. It is written for product developers, module contributors, shell maintainers, and
test authors who need to use or extend the nbfx application framework without importing platform
implementation types.

**Documentation baseline:** commit `eda7ea7e96` (`main`: CJAP session and shell UX).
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
  running shell reports every live window through `WindowSink.snapshotSession()` (since `api.shell`
  1.22); a public `WindowSystem.snapshot()` returning `SessionState` is still absent. The current
  shell API specification version is 1.27.
- `WindowManager` is the public docking/window operation surface. Its requests use `ContentId` and
  `DockGroupId`, not tabs or pane implementation objects; registered `DockPolicy` services are
  enforced for programmatic move, attach, group move, floating and redocking, and programmatic
  moves and group moves are undoable/redoable.
- The pure `LayoutSpec` API exists, with `ViewArea.builder(...)`/`DockGroupSpec.builder(...)`, strict
  version-1 XML, and `PresentationId.HEADERLESS`; the live dock is still assembled from the legacy
  window composition/layer model. Live pane capabilities are enforced through `WindowPane`
  declarations (`WindowPane.capabilities`, since 1.24).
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

- **Merged main API baseline.** The manual baseline includes the merged shell APIs: `api.shell`
  1.27, `api.actions` 2.7, `api.views` 1.13, `api.content` 1.6, `api.editor` 1.14 and `api.layer`
  1.12; `platform.shell` requires `api.shell` 1.27 and `platform.workspace` keeps its `api.shell`
  1.23 floor. The IDE also ships `api.diff` 1.1, `api.vcs` 1.0 and `ide.diff`.
- **Multiview tabs and Source tool bar.** Editor tabs with more than one element (and a Source
  element) get a `MultiViewTab` bar; `SourceElement` registers the Source at position 1000 and
  presents its find/highlight/shift/comment tool bar. Selection is saved as `TabEntry.element`.
  `ViewToolBar` and `ViewTabPane` (both since `api.views` 1.10) report minimum sizes for narrow
  docks and overflow bars/tabs without cutting controls.
- **Versioned all-window session.** `SessionState`/`SessionWindowState` live in `api.shell` (1.21;
  option components 1.23), `DockWindow.dispose()` is since 1.19, `CustomWindowProvider` is since
  1.20, `WindowSink.snapshotSession()` is since 1.22, `ActiveWindowContext` is since 1.25 with
  `openWindows()` since 1.26, and `DockWindow.title()` is since 1.27. Workspace `ViewStateStore`
  writes schema 2 behind a completion marker, migrates the legacy single-window snapshot once as
  the MAIN backup, and refuses to overwrite unknown future schemas.
- **Restored MAIN profile.** Startup reads `ViewStateStore.loadProfileId()` before profile
  publication and frame/provider creation, so a valid persisted MAIN profile wins over product policy
  and neutral fallback.
- **Detached/custom window restore.** Detached panes persist versioned `WINDOW_OPTIONS` v1
  (visibility, profile, decoration, close policy, resizability, redock anchor) and `GROUP_ID`;
  future-version option fields are preserved rather than downgraded. Custom descriptors are v1 and
  persist only live state (visibility, bounds, remember-bounds and payload/layout generation counts)
  plus opaque content payload and `LayoutNode` chunks. Presentation fields (title, decoration,
  close policy, resizability) are no longer written; legacy fields are ignored on restore.
  `CustomWindowProvider.restore(...)` recreates fresh content and current options; the shell merges
  geometry/visibility and remember-bounds state. An explicit `createCustomWindow` always shows.
  Capture before any restore preserves stored descriptors rather than pruning them.
- **Per-window chrome resolution.** `WindowChromeProfiles` resolves the effective profile and
  decoration for FLOATING/CUSTOM windows before the stage is shown; `DetachedWindowChrome` supplies
  move/close/resize chrome for undecorated FLOATING stages only.
- **Focus, window lists and commands.** `FocusController` tracks active window/group from real
  stage focus, owns the active group's window so same-window focus events keep it, and publishes
  `ActiveWindowContext` (1.25, with `openWindows()` 1.26). The internal service also tracks the
  showing subset for cycle enablement; cycle execution filters `WindowManager.windows()` by
  `isShowing()`. `WindowListMenuFactory` adds the Window-menu open-window list (radio
  items, active selection, live title refresh). Close Window, Hide Window (no accelerator), Close
  Other Windows, Next/Previous Window (cycling showing windows only) and Restore Minimized
  (`Shortcut+Alt+U`) are registered; Main hide follows the close-request path.
- **Pane capabilities.** `WindowPane` carries a `ViewAreaCapability` set (since 1.24);
  `PaneCapabilities` resolves declared sets or neutral role/kind defaults (including `DETACHABLE`
  for detached panes) and gates maximize, minimize, detach and group-close affordances.
- **Executable docking policy enforcement.** `DefaultWindowManager` evaluates registered
  `DockPolicy` services for `canDock`/`dock`, programmatic `move`/`attach`/`moveGroup`, floating and
  redocking; rejected operations do not mutate layout and announce the reason when a gesture has an
  accessible target. `DockPolicySpec`/`DockPolicy.fromSpec` remain API-level adapters; layout
  `policyId` resolution is still not automatic.
- **Undo/redo and group moves.** `WindowManager.moveGroup` records one edit per gesture; programmatic
  move/attach/dock/float/redock edits preserve selection, and structural operations invalidate
  history when no complete inverse exists. `canUndo()`/`canRedo()` inspect only the top edit;
  exceptions while applying the top undo/redo edit are logged and drop that edit while older undo
  entries remain usable.
- **Theme contrast and isolation.** Every bundled theme's text/fill pairs meet AA contrast (4.5:1),
  table and tree-table column headers are themed, and a window that fails to theme is logged and
  isolated from the others. `NbfxTheme.dispose()` clears tracked scenes and detaches each listener
  even if the other removal fails.
- **Post-restore baseline.** After session restore the shell captures a session baseline, so a window
  closed before the first regular save is treated as closed instead of being preserved forever.
  Restore completion callbacks run once the layout is applied (not when OS focus settles);
  callback exceptions are logged and focus is still requested.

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
| Add menus/toolbars/actions | [Actions and surfaces](17-actions-menus-toolbars-and-ribbons.md) |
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
