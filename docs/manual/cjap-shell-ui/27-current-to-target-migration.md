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
# 27. Current-to-target migration

**Baseline:** `08877bb6ad`.
**Target sources:** [ADR 0001](../../architecture/adr-0001-cjap-shell-ui.md), [CJAP target reference](../../reference/cjap-shell-ui.md), and [implementation plan](../../plan/cjap-shell-ui-implementation.md).

The ADR deliberately accepts nbfx-owned public API breaks. Old APIs are deleted after consumer migration, not deprecated forever. Persisted session formats are the exception: migrate them once, retain a backup, and provide deterministic fallback.

## 27.1 Current-to-target matrix

| Area | Baseline | Status | Target direction |
|---|---|---|---|
| Application ownership | `ShellApplication` owns runtime fields; one shell per JVM; tab/dock state and `Docking` facade are process-wide | **Legacy** | One `ShellRuntime` per product application instance owns `DockRuntime`, `WindowSystem`, content/views/theme/focus |
| Product metadata | Optional `ProductProvider`/`Product` resolved by `ProductComposition`, published through `ShellContext.product()`; drives title, window icons, stylesheets, root classes, product theme policy (`ThemePolicyProvider`), layout (`LayoutRegistry`), and chrome policy (`ChromeProfilePolicyProvider`). `platform.product` provides `product.yaml` validation, API-only `ProductProvider` generation, family/variant planning, and `ant product-validate`/`product-generate`. | **Partial** | Apply remaining product metadata (`about`, `installer`, associations, `tokenResources`, full identity hooks) and finish packaging integration |
| Default/custom shell | `ShellProvider`, `ShellFrame`, runtime region host, exact DOCK mount work for main shell; `ShellEmbedding`/`ShellEmbeddingProvider` (`api.shell 1.31`) mounts the same composition in a host-owned root without Stage/theme/session, with live `HostTheme.themeProperty()` scopes over the embedded root, custom/detached windows, shell dialogs, and owned popups | **Implemented/Partial** | Multiple concurrent runtimes, full per-window chrome frames; no subclassing |
| Shell context | `ShellContext(Lookup)` with nullable service accessors including `product()` (`@since 1.30`) and legacy `command` overload | **Legacy** | Target multi-service context with explicit defaults/Optional access and no deprecated overloads |
| Shell window facade | Exposes `Stage`, `BorderPane`, `TabPane`, `slidingArea`, `WindowManager` | **Legacy** | Exposes `Window`, `Parent`, `WindowManager`, `WindowSystem`; no concrete pane types |
| Embedded shell | `ShellEmbedding.open(open lookup)` composes product/layout/profile/frame/regions/content/window services into an unparented root; host mounts it, embedding inserts/removes only its component stylesheet, live `HostTheme` scopes cover the embedded root, custom/detached windows, shell dialogs, and popups owned by embedded content without touching the host scene; hide/close removes scopes and re-show reapplies; close disposes embedded windows/content without confirmation | **Implemented/Partial** | One active runtime per JVM; arbitrary host-created windows/dialogs/popups outside embedding ownership remain host-managed; remove static engine/process-wide state |
| Shell regions | Declarative ids/kinds/spec/contributions/actions; runtime host; main default regions | **Implemented** | Same model across every window; full renderer set and contribution invalidation |
| Chrome profiles | Declarative profiles, policy, resolver, main-window pre-frame selection, and effective floating/custom profile/decoration resolution before show | **Partial** | MAIN/FLOATING/CUSTOM each build their own declarative frame/region host/theme before creation |
| Actions | Registration/reference reuse, context/profile filters, owned scoped commands via `resolve(id, Lookup)`/`Command.forContext(Lookup)`, `Command.selectedProperty()` toggles, `Command.getCategory()` grouping, `Command.scopesToActiveDocument()`, removed `createScoped` methods, `ActionIds.OUTPUT_FILTER`; `FileContextMenuContributor.itemsToCreateIn` default hook supplies the trees' New menu (`api.actions 2.11`) | **Implemented** | Unified target action package/module; remove provider and editor-specific fallback APIs and replace legacy `FileContextMenuContributor` with layer refs/`NodeContextMenuBuilder` |
| Toolbars | `ShellChromeProfile.customizableToolBar`, `ToolBarContainer` wrapping/hidden/drag reordering, `ToolBarItems`/`ToolBarEdit`/`ToolBarCustomizer`/`ToolBarMenu`, user bars `user.N`, small icons, View > Toolbars and context menus, persisted `AppState` preferences | **Implemented** | Keep behavior; migrate permissions/commands to unified target action model; no physical-OS DnD coverage yet |
| Window commands / Window menu | `ActionIds` pane/window commands (`MAXIMIZE_PANE`, `MINIMIZE_PANE`, `RESTORE_MINIMIZED`, `CLOSE_WINDOW`, `HIDE_WINDOW`, `NEXT/PREVIOUS_WINDOW`, `CLOSE_OTHER_WINDOWS`), non-conflicting shortcuts, showing-window cycling, open-window radio list with live `DockWindow.title()`, Close Other/Close/Hide window enablement | **Implemented (platform)** | Keep in unified target commands; remove legacy `WindowPane*`/provider fallbacks; IDE-specific commands remain in `IdeActionIds` |
| Layout model | Pure `LayoutSpec`, builder, XML, annotations, validation/normalization; `PresentationId.HEADERLESS`; strict XML numbers/style rejection; compile-time `#key` layout text | **Implemented** | Keep pure model as the runtime's actual composition input |
| Live layout input | `LayoutRegistry`/`Product.layoutId()`/neutral `PlatformLayout` selected by `WindowCompositionResolver` and converted by `LayoutComposition` to live panes/`DockTree`; `WindowComposition.layoutRoles` + `DockRoles` bridge logical and runtime roles; legacy `WindowPanes`, `ViewAreas`, `WindowLayouts` remain fallback/legacy composition | **Partial** | Expand `LayoutSpec` runtime model beyond permanent-pane/startup-placeholder mapping to full groups/slots/hosts; remove legacy fallback and view-area weights |
| Docking contracts | `api.docking 1.0` owns moved `DockRequest`/`DockDecision`/`DockResult`/`DockPolicy`/`DockPolicySpec`/`DockModifier`; target areas use logical `api.layout.PaneRole`; internal `DockRoles` maps them; `platform.workspace` renamed `platform.docking`; executable `DockPolicy` enforced on programmatic and pointer/keyboard paths; `DockPolicySpec` remains pure factory | **Partial** | Add target public `DockHost`; construct `DockPolicySpec` resolvers from runtime content/group metadata; remove legacy pane-role surface after consumer migration |
| WindowManager | Content/group operations, policy-enforced move/attach/float/redock, split/edge/FLOAT, MAIN-group float, custom windows, `moveGroup`, undo/redo (MAIN non-permanent float recorded; unsupported source invalidates), declared pane capabilities, open/showing window tracking | **Partial** | Same public surface over generic `Content` and all window kinds; remove tab-specific resolution; record every pointer/keyboard gesture uniformly |
| Generic content | `Content` (no `AutoCloseable`), factory/state/requirements, per-shell manager with `activate`, manager-only close, view/editor adapters; `ContentSource`/`SourceHandler`/`ContentManager.open(ContentSource)` with `platform.content.SourceRouter` routing | **Partial** | Wire `SourceRouter` into shell/editor/file open call sites, add production handlers, async cancellation and cooperative source/drop gestures; arbitrary generic `Content` docking still tab-adapter-limited |
| Explorer model / views | `api.nodes 1.1` `NodeModel`/`ChildrenModel`/`ChildFactory`/`ExplorerContext`/simple models; `api.views 1.14` `NodeView`/`NodeViewFactory`/`NodeContextMenuBuilder`; `platform.nodes` default JavaFX renderer (tree/list/tree-table/table, lazy expansion, selection/lookup, owner-module icons) | **Partial** | Add custom cell factories, badges, DnD, inline rename, grouping/filtering/sorting, layer-backed context menus, wire into all explorer panels; unify target `ViewManager`/NodeView |
| Content persistence | `ContentStateStore` implemented and covered by `ContentStateStoreTest` for round-trip, instance-key separation, replacement, and clear; malformed Base64 decode containment exists in source but is not directly covered by that test; still not wired to shell | **Partial** | Store owns only opaque payloads keyed by id/instance key; window store owns order/placement |
| Window/session persistence | `SessionState`/`SessionWindowState` + `WindowState`/`AreaState`; `ViewStateStore` schema 2 with schema-1 backup; `AppState`/`SessionRestorer` sidecars; custom v1 descriptors (no presentation options) + legacy 6/12/13-field read compatibility and future `vN` preservation; provider restore owns presentation, persisted state owns visibility/bounds | **Partial** | Rename/own as `WindowStateStore`; one-window `WindowState`; complete multi-window migration and production `ContentStateStore` wiring |
| Windows | Main/floating/custom handles; `DockWindow.title()`/`dispose()`; main close-request veto; hide/close; custom bounds; provider-based custom restore; explicit create always visible; detached-pane adoption/redock; safe option persistence | **Partial** | Full geometry/owner/modality/profile/decoration/state restore, owner close propagation, and per-window frames |
| Close policy | `WindowClosePolicy` HIDE/REDOCK/CLOSE_CONTENT; 11-argument/default `CLOSE_CONTENT`; floating/custom behavior; floating `REDOCK` is anchor-first then per-tab home/MAIN fallback; `CloseConfirmation` deduplicates shared editor text; safe close-policy persistence; custom `REDOCK` rejected/ignored | **Partial** | Target default floating `REDOCK`, owner-window propagation, complete veto behavior (floating `REDOCK`/custom `CLOSE_CONTENT` still bypass normal confirmation) |
| Focus | `WindowActivation.show`; `TabMover` focus-loss cancellation; package-private `FocusController`; `ActiveWindowContext` window/group/open-window observables; showing-window list; active-component bridges; keyboard-target/active-pane tests (`PaneFocusTest`) | **Partial** | Public focus model separating OS activation, logical selection, keyboard focus, with deterministic restore across every transition |
| Drop | Neutral contracts, layer registration, content/group/area routing, `ExternalDrop` payload extraction, legacy file fallback, policy-refused drop announcements | **Partial** | Full target routing order, global fallback, Escape cancel, authoritative decision, keyboard equivalents, real Dragboard/e2e coverage |
| Theme | `api.theme 1.5` public contracts (`ThemeManager`, `Theme`, `ThemeTokens`, `ThemeScope`, `HostTheme` with live `themeProperty()`, `ThemePolicy` with `alternateDefaultTheme`/live OS scheme following, `@ThemeRegistration`); `platform.theme 1.4` internal no exports; background token cache/user-theme watcher and registry-change reapply; standalone shell installs/disposes/attaches and configures product theme policy before frame; bundled themes + user overlays + registered themes; live host scopes cover embedded root, custom/detached windows, shell dialogs, owned popups; AA contrast and install isolation retained | **Implemented (public) / Partial (runtime)** | Finish internal static engine cleanup, remove `NbfxTheme` facade/process-wide state, complete non-selectable/multi-theme edge coverage and scoping beyond embedding-owned scenes |
| Status | Window status bar with left/fill/right registrations | **Partial** | `StatusScope.WINDOW/AREA/GROUP/CONTENT` and multiple hosts |
| Overlays | Visual shell OVERLAY region and slide/progress overlays | **Partial** | Distinct `OverlayHost`/`OverlaySpec` anchored HUD model plus `ShellFrame.overlays()` |
| Editor tabs / multi-view | `NbFx/MultiViews` + `MultiViews`/`@MultiViewElementRegistration` SPI; shell `MultiViewTab` host, Source toolbar, lazy element lifecycle, split-aware Source activation, `openElement` callbacks, `SavedDocument`/`DocumentRestorer`, `EditorSettings.indentation`, `LineNote`/`setLineNotes`, `EditorDocument.isSaveable`; `ViewToolBar`/`ViewTabPane` and `ToolIcons` editor glyphs | **Partial/Implemented** | Target unified `api.views` package/NodeView and shared `ViewManager`; keep shell behavior while removing legacy view APIs and tab-specific host assumptions |
| Diagnostics | Logging, reason keys, test XML, API audit | **Partial** | Public diagnostics/event/source-health model |
| Extensions | NBM lookup/layer contributions | **Partial** | `api.plugins` ownership/invalidation/unload lifecycle |
| Static UI state | `Docking`, internal `NbfxTheme` engine/facade, process-wide registries and one-window provider | **Legacy** | Per-application instances; old internal statics removed; public API statics already migrated |
| API governance | Type-level snapshot includes Legacy APIs; method sigtests deferred | **Legacy** | Target-only signatures, `arch.xml`, `apichanges`, sigtests and reference-product proof |

## 27.2 Migration path

```mermaid
flowchart TD
    A[Baseline: ShellApplication + legacy DockTree/tabs<br/>ViewStateStore + AppState/SessionRestorer] --> B[1. Extract per-application ShellRuntime<br/>and instance-owned registries]
    B --> C[2. api.docking 1.0 + api.theme 1.5 landed<br/>platform.workspace→platform.docking, platform.theme internal<br/>remaining: DockHost, spec resolvers, static engine cleanup]
    C --> D[3. LayoutRegistry/PlatformLayout/LayoutComposition live first-run<br/>DockRoles bridges roles; remaining generic Content hosts and full groups/slots]
    D --> E[4. SessionState/schema 2 and custom/detached restore partially landed<br/>finish WindowStateStore ownership + ContentStateStore; migrate old state once]
    E --> F[5. Floating/custom profile resolution + internal FocusController + close-policy persistence landed<br/>product/layout/theme/profile composition, ShellEmbedding and live host child-scene scopes landed; finish per-window frames + owner close + public focus model]
    F --> G[6. Add OverlayHost and ShellFrame.overlays<br/>anchor/input/focus/theme lifecycle]
    G --> H[7. Migrate IDE and downstream consumers to API/SPI only<br/>theme call sites migrated to ThemeManager; legacy launch/session hooks remain]
    H --> I[8. Delete Legacy APIs and internal static facades<br/>reset API baselines; freeze target]
```

The order is dependency-driven: runtime ownership precedes safe module moves; a generic host precedes arbitrary-content multiwindow behavior; persistence ownership precedes reliable multiwindow restore; close/focus behavior precedes overlay interaction; consumers migrate before public deletion.

## 27.3 Stage 1 — `ShellRuntime` and per-application ownership

### Current blockers

- `ShellApplication` is one per JVM and directly owns `DockRuntime`, `WindowManager`, `ContentManager`, `AppState`, and lifecycle fields.
- `Docking.active` is static and public facades delegate to the most recently created runtime.
- `NbfxTabPane` registries and window environment/composition helpers are process-wide.
- `ShellWindowProvider` publishes one global window.
- `NbfxTheme` is static.

### Work

1. Introduce `ShellRuntime` as the owner of one `DockRuntime`, `WindowSystem`, `ContentManager`, `ViewManager`, theme manager, and later `FocusController`.
2. Make `ShellApplication` a thin composition/launch adapter; products use `ShellProvider`, not subclasses.
3. Move tab/pane/window registries and active-runtime lookup behind the instance.
4. Publish per-window `ShellContext`/lookup instead of relying on one global shell.
5. Keep any temporary `Docking` delegation internal to the migration and remove its public surface in Stage 8.
6. Add isolated-runtime tests for two application instances in one JVM, including independent layout, content, theme, and shutdown.

### Exit gate

No product or API module needs a static UI singleton to obtain its runtime. Existing `DockRuntimeIsolationTest` proves only the current lower-level runtime isolation, not complete `ShellRuntime` isolation.

## 27.4 Stage 2 — `api.docking` and `api.theme`

### Landed

- `nbfx.api.docking 1.0` exists with `DockRequest`, `DockDecision`, `DockResult`, `DockPolicy`, `DockPolicySpec`, and `DockModifier` moved out of `api.shell` (`1.29`); `WindowManager` now uses those types. Target areas are logical `api.layout.PaneRole` values. `platform.workspace` was renamed `platform.docking`; its internal `DockHost` interface is still implementation-only.
- Executable `DockPolicy` services are consulted on programmatic and pointer/keyboard `dock`/`move`/`attach`/`float`/`redock` paths (refusals return/announce `dock.policy.*`, `floatContent`/`floatGroup` throw); `DockPolicy.fromSpec` remains a pure factory.
- `nbfx.api.theme 1.5` exists with `ThemeManager`, `Theme`, typed `ThemeTokens`, `ThemeScope`, `HostTheme` (including observable `themeProperty()`), `ThemePolicy`/`ThemePolicyProvider` (including optional `alternateDefaultTheme` paired light/dark defaults), `ThemeMode`, token types, and `@ThemeRegistration`. `platform.theme 1.4` exports no packages; its static `NbfxTheme` engine is internal behind `DefaultThemeManager`. The runtime selects paired policy defaults for the active scheme, follows live OS color-scheme changes while the theme choice remains policy-seeded, caches/prefetches tokens on a background executor with a user-theme folder watcher, and reapplies the active theme when `NbFx/Themes` registrations change.
- The standalone shell installs/disposes `ThemeManager`, configures the product `ThemePolicy` before frame creation, attaches the scene, and supports manager-following and explicit host `ThemeScope`s. Embedded shells use internal `HostThemeSupport` to apply live host-owned scopes to the embedded root, custom/detached windows, shell dialogs, and popups owned by embedded content, updating all scopes when `HostTheme.themeProperty()` changes, closing scopes on hide/close, and leaving the host scene untouched. `ThemeRegistrationProcessor` writes `NbFx/Themes/<id>`.
- `api.layout` remains JavaFX-free and now feeds live first-run composition (`LayoutRegistry` → `WindowCompositionResolver` → `LayoutComposition`).

### Remaining blockers

- The target public `DockHost` contract does not exist; `DockHost` remains in internal `platform.docking`. The platform does not yet synthesize a `DockPolicySpec` from runtime content-kind/group-area resolvers.
- Internal static `NbfxTheme`/theme state remains behind the public manager. Host-theme scopes now cover embedded root, custom/detached windows, shell dialogs, and owned popups; arbitrary host-created windows/dialogs/popups outside embedding ownership are not scoped.
- `platform.shell` still carries legacy `api.shell.PaneRole` and static `Docking`/process-wide registries; the role bridge `DockRoles` is internal transition machinery.

### Work

1. Keep the landed `api.docking`/`api.theme` public packages and dependency direction acyclic; do not reintroduce the moved types in `api.shell`.
2. Add the target public `DockHost` contract and move content-host lifecycle out of internal `platform.docking`.
3. Wire `DockPolicy.fromSpec` to production content-kind/group-area resolvers; the factory exists and registered policies are already enforced on programmatic and pointer/keyboard requests.
4. Remove the internal static `NbfxTheme` facade/process-wide state once host/application manager behavior fully covers child scenes; keep the landed live host-scope, contrast/header/spinner/install-isolation, token-cache, and registration-reapply guarantees.
5. Add API-only downstream fixture compilation/guard coverage for the new module graph (the product provider generator already emits API-only source).

### Exit gate

`api.shell` no longer owns docking policy contracts or legacy role shapes needed by new consumers; `api.theme` has no implementation dependency; the target public `DockHost` and runtime-produced `DockPolicySpec` resolvers exist; `platform.theme` has no exported legacy static facade; target dependency direction is acyclic and guarded.

## 27.5 Stage 3 — `LayoutSpec` runtime adoption and generic content hosts

### Landed

- `LayoutRegistry` (`api.layout 1.1`) now supplies first-run composition: `WindowCompositionResolver` selects `Product.layoutId()` or neutral `PlatformLayout` (`@LayoutRegistration(id = "default")`), and `LayoutComposition` maps areas to declared panes or synthesizes permanent panes, maps later groups/slots to startup placeholders, and builds the `DockTree`; `WindowComposition.layoutRoles` plus `DockRoles` bridge logical and runtime roles.
- Legacy `WindowPanes`, `ViewAreas`, and `WindowLayouts` remain live inputs/fallback (`WindowLayouts` only when no layout resolves or composition fails) and `LayoutRegistry` reads standalone area/group catalogs independently.
- Multi-view editor-tab host (`MultiViewTab`, Source toolbar, `openElement`), view min-size classes (`ViewToolBar`/`ViewTabPane`), and manager-only content close/activation remain landed inside `platform.shell`/existing APIs; source routing (`ContentSource`/`SourceHandler`/`SourceRouter`) is landed but not wired to open call sites.

### Remaining blockers

- `DockRuntime` still consumes `WindowComposition`/`DockTree`, not a complete target host tree; `LayoutComposition` maps areas one-to-one to the legacy permanent-pane model and treats extra groups/slots as startup placeholders removed when empty. The target public `DockHost` content lifecycle is still absent (internal `platform.docking.DockHost` exists).
- `DefaultWindowManager.findTab` recognizes only `ViewContent`, `EditorContent`, and `nbfx:view.<id>`; arbitrary `Content` is not dockable through `WindowManager` yet.
- Physical group identity is attached to `NbfxTabPane`; there is no public target `DockHost` content lifecycle, and source-to-content routing/explorer NodeView are not integrated into shell/editor panels.

### Work

1. Extend the landed `LayoutComposition` path so `LayoutSpec` materializes the full area/group/split/slot/presentation/capacity/lifetime/style/zero-content model, not only permanent panes plus startup placeholders.
2. Preserve current `DockArea` split/minimize/maximize/drop behavior behind the new host abstraction rather than rewriting it blindly.
3. Keep legacy first-run translation and `WindowLayouts` fallback temporary; do not promote `DockRoles`/legacy translation to public API.
4. Introduce target public `DockHost` semantics: stable Node, capacity, immutable content snapshot, detach-only remove, observable empty/state, resource-only dispose.
5. Make `WindowManager` resolve arbitrary `Content` through host/content identity, not tab implementation objects.
6. Keep content Node identity stable across move, split, float, redock, and presentation changes.
7. Preserve the landed multi-view editor-tab/Source-toolbar behavior, `ViewToolBar`/`ViewTabPane` minimum-size behavior, content activation/manager-only close, `SourceRouter` API, and explorer/NodeView contracts while moving construction to the target host/view model.

### Exit gate

A product-defined `LayoutSpec` with zero content renders; arbitrary non-editor/non-view `Content` can attach, move, split, float, and redock; existing DockArea interaction tests remain green through the adapter.

## 27.6 Stage 4 — `WindowStateStore`, `SessionState`, and content payloads

### Current blockers

- `WindowState` still means whole-main-window/view state; `AreaState` stores view ids and detach geometry. It is now the MAIN entry inside `SessionState`, not a complete one-window group/tree model.
- `SessionState`/`SessionWindowState`, schema 2, a schema-1 main backup, custom-window provider restore, detached-pane adoption/redock, and safe option persistence **have landed** in `ViewStateStore`.
- The owner is still named `ViewStateStore` and lives in `platform.docking`; there is no separately named/public `WindowStateStore`.
- `AppState`/`SessionRestorer` still own pane/tab sidecars, editor paths, minimized/maximized state, toolbars, settings, custom content/layout sidecars, and project tree state. These are merged with the versioned session, not fully replaced.
- `ContentStateStore` is still not wired into the production shell lifecycle; malformed Base64 decode is contained per entry in source (not directly covered by the current `ContentStateStoreTest`), and payloads remain opaque/id+instance-key keyed.
- Custom sidecars are now current v1 descriptors that store visibility/bounds/payload/layout only; product presentation (profile/title/decoration/close policy/resizability) is owned by the provider's current options, legacy 6/12/13-field descriptors still read, and unknown future `vN` descriptors are preserved across saves.
- A future/unknown schema is preserved and read through the legacy backup; there is not yet a general version-upgrade chain beyond schema 1 → 2.

### Work

1. Evolve `WindowState` into one-window state containing areas/groups/tree/dividers, content ids/order/active, geometry/profile/decoration, and content-state references; keep the MAIN compatibility path during migration.
2. Keep `SessionState` as the all-window model; make `DockWindow.state()` return one-window state and `WindowSystem.snapshot()`/`snapshotSession()` consistently return session state.
3. Rename/extract `WindowStateStore` as the sole owner of order/placement/window geometry, leaving `ViewStateStore` only as a compatibility reader if needed.
4. Move custom-window descriptors/layout sidecars into that owner; retain the landed v1 descriptor shape, provider-owned presentation + persisted visibility/bounds split, legacy-field read compatibility, and future-descriptor preservation.
5. Wire `ContentStateStore` to `Content.saveState()`/`ContentFactory.create(ContentState)` and key payloads by `ContentId` plus instance key only.
6. Complete one-time migration from `AppState`/`SessionRestorer` sidecars: read old data, write a backup, write the new format immediately, and log diagnostics. Schema 2 → future upgrade remains additive.
7. Define deterministic fallback for missing content/window/monitor/corruption: normalized product default layout, no JavaFX types persisted.

### Exit gate

New state round-trips without JavaFX types; old fixture migrates once with backup; corrupt/missing/unknown-future state repeatedly falls back deterministically; content payload store cannot alter order or placement; no shell code needs `AppState` sidecars for window geometry/content.

## 27.7 Stage 5 — Per-window chrome/profiles, close policy, and focus

### Current blockers

- Main-window profile selection occurs before frame creation using explicit profile/hint/restored id/product policy; product metadata now drives title/icons/styles/root classes, product theme policy and layout selection, and `ShellEmbedding` mounts the same composed shell in a host root. Floating and custom windows still resolve an effective profile/decoration and product-owned options before show, but they do not build a full declarative per-window frame/region host/theme. Floating windows use legacy detached bars/`DetachedWindowChrome`; custom windows apply the effective profile/decoration to their own stage and do not use those detached surfaces. Independently, embedded shells now apply live `HostTheme` scopes to their own root, custom/detached windows, shell dialogs, and owned popups (using explicit `ThemeScope`s rather than per-window declarative frames).
- `WindowOptions.profile`/presentation on custom windows is provider-owned and resolved before show; persisted session/sidecar state supplies only visibility and remembered geometry, and explicit `createCustomWindow` always shows the window while automatic restore preserves hidden visibility.
- Floating chrome still comes from legacy `DetachedBarsProvider`/window environment; the profile narrows its menus/toolbars and is resolved once before show.
- `WindowClosePolicy` exists, and the selected policy is persisted in safe session options (and provider-owned for custom windows). The 11-argument constructor and internal floating default still select `CLOSE_CONTENT`, not the target default `REDOCK`.
- `HIDE` works for floating/custom windows; `dispose()` bypasses `HIDE`; floating `REDOCK` uses the retained whole-group anchor first, then per-tab home/MAIN fallback with policy consultation; custom `REDOCK` is intentionally invalid and a persisted custom `REDOCK` is ignored. MAIN-group float now creates a new floating window from the main tabs (empty MAIN float has a clear error). Owner-window propagation remains absent.
- Close veto behavior is incomplete: floating `CLOSE_CONTENT` now deduplicates shared editor text via `CloseConfirmation` and honors confirmation, but custom `CLOSE_CONTENT` still directly closes `WindowContent` and floating `REDOCK` bypasses normal close confirmation. Main-window `close()` fires the close request and honors veto/hide.
- The package-private `FocusController` now separates window activation, logical active group, publishes `ActiveWindowContext` (open vs showing windows), and is paired with `PaneFocusTest` keyboard-target/active-pane behavior; it is not yet a public model and does not yet cover every keyboard/overlay transition.
- Window-menu commands (`Close Other Windows`, pane/window commands, non-conflicting shortcuts, live open-window list) and pane-capability-driven enablement are implemented in `platform.shell`; the targeted command/module cleanup remains tied to the target command package.

### Work

1. Keep resolving profile/decoration for every `WindowKind` using explicit options, content/group hint, product default, policy fallback, and neutral fallback.
2. Build a per-window `ShellContext`, region host, frame, and theme attachment before showing each window; replace `DetachedBars` construction with the declarative frame path.
3. Restore persisted profile id before frame creation, not after the window exists.
4. Align the default floating close policy with target `REDOCK` at the coordinated behavior cutover, while retaining explicit `HIDE`/`CLOSE_CONTENT`; keep the landed main-group float and policy consultation on redock/fallback paths.
5. Apply owner-window close policy to owned floating/custom windows and complete dirty-content veto behavior for floating `REDOCK`/custom close; keep persisting/merging the selected policy and deduplicating shared-text confirmations.
6. Promote the internal focus policy to the target public model if required, retaining independent OS-window activation, logical active group/content, keyboard focus, and `ActiveWindowContext` observables.
7. Restore focus/action context after float, redock, close, and overlay dismissal; menus use a context snapshot.

### Exit gate

MAIN/FLOATING/CUSTOM windows can have different persisted chrome and their own frames; close behavior is explicit and vetoable; focus/context restoration is deterministic across windows.

## 27.8 Stage 6 — `OverlayHost` and HUD lifecycle

### Current blockers

- The shell OVERLAY region is a visual slot; `ShellFrame` has no `overlays()`.
- Progress/slide overlays are implementation-specific, not anchored HUD contracts.
- No `OverlaySpec`, `OverlayAnchor`, `OverlayInputMode`, or `OverlayContent` exists.

### Work

1. Add `OverlayHost` to `api.content` and `ShellFrame.overlays()` to `api.shell` in the same slice.
2. Implement `OverlaySpec` validation, including `focusable=true` only for `INTERACTIVE`.
3. Keep shell OVERLAY region, `PresentationId.OVERLAY`, and anchored `OverlayHost` as distinct concepts.
4. Anchor overlays to content/group/area/window and reattach across move/float/redock.
5. Implement pass-through/HUD/interactive pointer, focus, action-context, accessibility, and theme behavior.
6. Persist overlay state with its owner and dispose/reattach on owner close/move.

### Exit gate

HUD does not steal map/content gestures; palette overlays participate in focus/context; empty overlays do not pick pointer bounds; owner lifecycle is leak-free.

## 27.9 Stage 7 — IDE and downstream consumer migration

### Current IDE coupling

[`JavaFXLaunchApp`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/JavaFXLaunchApp.java) still extends `ShellApplication` and uses legacy hooks plus `AppState`, `SessionRestorer`, and `WindowPane` APIs. `AppChromeTest` proves generic layer/contribution chrome and unique accelerators, `SessionRestoreIdePathsTest` proves the versioned window session still restores with no projects, missing project folders, or aborted project restore, and theme call sites such as `ProjectProblemsUi` now resolve `api.theme.ThemeManager` instead of static `NbfxTheme`; the launch path itself is still legacy. Other concrete consumers include:

- [`ProjectBranding`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/ProjectBranding.java) — `ShellBranding`;
- [`NavigatorPaneProvider`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/NavigatorPaneProvider.java) — `WindowPaneProvider`, `WindowPaneHost`, `AppState`;
- [`ProjectState`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/ProjectState.java) — `AppState` session migration;
- project/search/usages context-menu contributors — `FileContextMenuContributor`/`ElementContextMenuContributor`; the project New File contributor uses `FileContextMenuContributor.itemsToCreateIn` to supply the navigator trees' New menu.

### Work packages

1. Replace `JavaFXLaunchApp` subclass chrome with a `ShellProvider`/declarative shell or neutral default.
2. Move product identity/style from `ShellBranding` to `Product`/`ProductStyle`.
3. Replace navigator pane construction and startup layout assumptions with `LayoutSpec`/view routing.
4. Move project/session/tree persistence to target workspace/window/content stores.
5. Replace editor/file context contributors with layer references and `NodeContextMenuBuilder`.
6. Keep theme call sites on per-window/scoped `ThemeManager`/`ThemeScope` (`attachIfInstalled` where host-neutral) and remove remaining internal `NbfxTheme` references as the engine split completes.
7. Compile an API-only product fixture with no T0, IDE, project, Java, or loader imports.
8. Run platform-only conformance, full IDE scenario, and downstream build before deletion.

### Exit gate

No IDE/product source imports the APIs scheduled for deletion; full build and scenario tests pass using target APIs only.

## 27.10 Stage 8 — Delete old APIs and freeze

### ADR deletion list

Delete rather than adapt after Stage 7:

- `ShellBranding`;
- `ShellChromeProvider` and transitional `ShellChrome` shape;
- `WindowPane*` and `WindowPaneHost`;
- Legacy `org.netbeans.api.nbfx.shell.PaneRole` semantics;
- `ViewLocation` — already removed by `api.views 1.4`, which moved `ViewArea` and `DockLocation` into `org.netbeans.api.nbfx.views`; no source type remains, so there is nothing left to delete here;
- public `Docking`, `AppState`, and `SessionRestorer`;
- the internal static `NbfxTheme` engine/facade after `ThemeManager` fully replaces it (it is already outside exported packages);
- duplicate `org.netbeans.api.nbfx.view` package after consolidation into target `views`;
- `FileContextMenuContributor` and `ElementContextMenuContributor`;
- provider-command and editor-specific scoped fallback methods once layer/scoped actions cover all consumers (`createScoped` already removed in 2.9; `ShellContext.command(..., preferFile)` and `ShellCommandResolver.resolve(..., preferFile)` remain);
- deprecated `ShellContext.command(..., preferFile)` and `ShellCommandResolver.resolve(..., preferFile)` overloads.

### Deletion gate

1. Persisted-state migration is complete and verified with backup/fallback.
2. Source searches and API-only fixture compilation show zero consumer references.
3. Generated layer paths and processors no longer emit deleted schemas.
4. Platform conformance and full IDE/Java tests pass.
5. Reset API snapshots/signatures in the same domain PR that deletes the old API, not before.
6. Update `arch.xml`, `apichanges.xml`, sigtests, public-package declarations, and documentation together.
7. Remove friend-package exemptions that only supported the old implementation.

## 27.11 Naming and schema migration map

| Existing baseline | Target |
|---|---|
| `ShellBranding` | `Product` / `ProductIdentity` / `ProductStyle` |
| `ShellChromeProvider` | `ShellProvider` |
| `ShellChrome` | `ShellFrame` + `ShellContribution` / renderers |
| `WindowPane*` | `ViewArea` + `LayoutSpec` + `DockGroupSpec` |
| `api.shell.PaneRole` | `api.layout.PaneRole` plus group/window state |
| lightweight `api.views.ViewArea` | logical `api.layout.ViewArea` |
| `WindowLayouts` / `DockTree` | `Layouts` / `LayoutSpec` |
| `ViewLocation` semantics | `DockLocation` |
| `WindowManager` | retained and extended over generic content/groups; executable `DockPolicy` enforcement, MAIN-group float, and open/showing tracking already landed |
| `WindowSystem` | retained as layout/session lifecycle |
| `WindowState` / `AreaState` | evolved one-window state; `SessionState`/`SessionWindowState` now carry all windows, with schema-2 persistence and a legacy main backup; custom v1 descriptors + provider-owned presentation already landed |
| `DockPolicy` / `DockPolicySpec` | moved to `api.docking 1.0` with `DockRequest`/`DockDecision`/`DockResult`/`DockModifier`; executable enforcement and `DockPolicy.fromSpec` landed; remaining public `DockHost` + production spec resolvers |
| `Window menu commands` | `ActionIds` + `ShellCommandsProvider` / `WindowListMenuFactory` / `ConfigureWindowMenuFactory`; keep behavior while migrating to target command package and removing legacy provider fallbacks |
| `EditorDocument` / `EditorService` | retained as content/document capabilities; `SavedDocument`/`DocumentRestorer`/`EditorSettings.indentation`/line actions/`EditorMarks`/`LineNote`/`setLineNotes`/`isSaveable` landed |
| `ActionRegistry` / `CommandsProvider` | `resolve(id, Lookup)`/`Command.forContext`/`Command.scopesToActiveDocument`/`Command.getCategory`; `createScoped` methods removed; `ActionIds.OUTPUT_FILTER` registered; `FileContextMenuContributor.itemsToCreateIn` supplies tree New menus (`api.actions 2.11`) |
| `ContentManager` | retained as generic lifecycle/router; `activate`, source routing `ContentSource`/`SourceHandler`/`SourceRouter`/`open(ContentSource)`, and manager-only close landed; `Content` no longer `AutoCloseable`; call-site routing migration remains |
| `ViewProvider` / `ViewManager` | retained in unified target views package; `ViewContent` (`SESSION_ONLY`, deterministic id (not fully injective)), `ViewToolBar`/`ViewTabPane`, `TabPaneActivation`, `ToolIcons` landed |
| `NodeModel` / `NodeView` | `api.nodes 1.1` toolkit-free `NodeModel`/`ChildrenModel`/`ChildFactory`/`ExplorerContext`; `api.views 1.14` `NodeView`/`NodeViewFactory`/`NodeContextMenuBuilder`; `platform.nodes` default renderer landed; dynamic views/panel migration remain |
| `MultiView*` / `NbFx/MultiViews` | `MultiViews` + SPI + processor + shell `MultiViewTab` host/Source toolbar landed; migrate to target unified views and generic host |
| `FileContextMenuContributor` / `ElementContextMenuContributor` | layer refs + `NodeContextMenuBuilder`; `itemsToCreateIn` (`api.actions 2.11`) remains a legacy create-in hook New File uses to supply the trees' New menu until replaced |
| static `NbfxTheme` | `ThemeManager` / `ThemeScope` / `Theme` / `ThemeTokens` / `ThemePolicy` / `HostTheme` / `@ThemeRegistration` landed in `api.theme 1.5`; `platform.theme 1.4` internal; live host scopes cover embedded root, custom/detached windows, shell dialogs, and owned popups; token cache/watcher and registration reapply landed; remaining internal engine cleanup and arbitrary host-owned scene scoping |
| product metadata / descriptors | `Product` metadata drives runtime title/icons/styles/root classes/theme policy/layout/chrome policy; `platform.product` internal `product.yaml` validation/generation/variant planning (not a layer schema) |
| public `Docking` / `AppState` / `SessionRestorer` | internal `DockRuntime` / `WindowStateStore` / `ContentStateStore`; `ViewStateStore` schema 2 is the interim session owner; `ShellEmbedding` provides host-mounted composition without stage/session |
| internal `FocusController` + `ActiveWindowContext` | target public focus model, if the ADR keeps one beyond the observables; open/showing lists and pane-focus behavior already landed |
| duplicate `view` package / `ViewLocation` | unified `views` package; `ViewArea`/`DockLocation` moved in `api.views 1.4`, `ViewLocation` removed |

## 27.12 Migration risks and controls

| Risk | Control |
|---|---|
| Runtime ownership change breaks tests/products that rely on “latest shell” statics | Introduce instance lookup first; keep only temporary internal delegation; test two runtimes concurrently |
| Moving contracts creates API cycles | Follow ADR direction; keep `AreaStyle` in layout and transfer vocabulary in content; run `LayerGuard --api` plus an API-only fixture |
| Layout adoption regresses split/minimize/maximize/drop behavior | Adapt existing `DockArea`; preserve its tests; compare old/new layouts and interaction scenarios |
| Arbitrary content docking loses Node identity or ownership | Define host detach/dispose semantics; ContentManager alone closes/disposes; assert Node identity in tests |
| State migration loses user layout or duplicates writes | One-time reader, backup, immediate new-format write, deterministic fallback, corruption fixtures |
| Per-window profile restore happens too late | Resolve from persisted state before frame/stage show; test provider observes profile at creation |
| Close/focus changes cause data loss or context theft | Explicit close policy, shared-text confirmation dedupe, dirty veto, three-fact focus tests, owner-window propagation tests |
| Policy enforcement regresses mouse/shortcut docking | Keep `DockPolicyTest`/`WindowManagerTest`/`TabDropUndoTest` coverage for programmatic and pointer rejections, refinement, a11y announcements, and main-group float |
| Multi-view editor tabs or view min-size behavior regresses | Keep `MultiViewTabTest`, `MultiViewsTest`, `MultiViewElementRegistrationProcessorTest`, `ViewToolBarTest`/`ViewTabPaneTest`, and `TabPaneMinimumSizeTest` green through host migration |
| Overlays steal input or leak with owner | Normative input modes, focusable validation, anchor lifecycle and leak tests |
| IDE migration exposes T0 types | API/SPI-only fixture and AppShellGuard; remove friend exemptions only after consumers compile |
| Old APIs deleted before replacement is proven | Domain deletion PR requires replacement tests, consumer migration, and API baseline reset together |

The target reference still lists open decisions such as exact area/template model, whether `PaneKind` stays closed, final store naming, renderer registration mechanism, NodeView placement, and cross-window routing ownership. Treat those as design decisions to close before API freeze, not as implemented baseline behavior.

For exact current signatures use [public API catalog](23-public-api-catalog.md); for current generated metadata use [annotations and layer schema](24-annotations-and-layer-schema.md); for test gates use [testing, build, and conformance](26-testing-build-and-conformance.md).
