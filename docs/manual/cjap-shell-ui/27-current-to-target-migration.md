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

**Baseline:** `eda7ea7e96`.
**Target sources:** [ADR 0001](../../architecture/adr-0001-cjap-shell-ui.md), [CJAP target reference](../../reference/cjap-shell-ui.md), and [implementation plan](../../plan/cjap-shell-ui-implementation.md).

The ADR deliberately accepts nbfx-owned public API breaks. Old APIs are deleted after consumer migration, not deprecated forever. Persisted session formats are the exception: migrate them once, retain a backup, and provide deterministic fallback.

## 27.1 Current-to-target matrix

| Area | Baseline | Status | Target direction |
|---|---|---|---|
| Application ownership | `ShellApplication` owns runtime fields; one shell per JVM; tab/dock state and `Docking` facade are process-wide | **Legacy** | One `ShellRuntime` per product application instance owns `DockRuntime`, `WindowSystem`, content/views/theme/focus |
| Product metadata | Immutable `ProductProvider`/`Product` family exists; shell uses only `chromeProfilePolicyId` | **Partial** | Product metadata drives identity, icons, style, About, layout/shell/theme/profile defaults and packaging |
| Default/custom shell | `ShellProvider`, `ShellFrame`, runtime region host, exact DOCK mount work for main shell | **Implemented** | Same contract, plus `overlays()` when `OverlayHost` exists; no subclassing |
| Shell context | `ShellContext(Lookup)` with nullable service accessors | **Legacy** | Target multi-service context with explicit defaults/Optional access and no deprecated overloads |
| Shell window facade | Exposes `Stage`, `BorderPane`, `TabPane`, `slidingArea`, `WindowManager` | **Legacy** | Exposes `Window`, `Parent`, `WindowManager`, `WindowSystem`; no concrete pane types |
| Shell regions | Declarative ids/kinds/spec/contributions/actions; runtime host; main default regions | **Implemented** | Same model across every window; full renderer set and contribution invalidation |
| Chrome profiles | Declarative profiles, policy, resolver, main-window pre-frame selection, and effective floating/custom profile/decoration resolution before show | **Partial** | MAIN/FLOATING/CUSTOM each build their own declarative frame/region host/theme before creation |
| Actions | Registration/reference reuse, context/profile filters, owned scoped commands, `Command.selectedProperty()` toggle state; `api.actions 2.7` | **Implemented** | Unified target action package/module; remove provider and editor-specific fallback APIs |
| Window commands / Window menu | `ActionIds` pane/window commands (`MAXIMIZE_PANE`, `MINIMIZE_PANE`, `RESTORE_MINIMIZED`, `CLOSE_WINDOW`, `HIDE_WINDOW`, `NEXT/PREVIOUS_WINDOW`, `CLOSE_OTHER_WINDOWS`), non-conflicting shortcuts, showing-window cycling, open-window radio list with live `DockWindow.title()`, Close Other/Close/Hide window enablement | **Implemented (platform)** | Keep in unified target commands; remove legacy `WindowPane*`/provider fallbacks; IDE-specific commands remain in `IdeActionIds` |
| Layout model | Pure `LayoutSpec`, builder, XML, annotations, validation/normalization; `PresentationId.HEADERLESS`; strict XML numbers/style rejection; compile-time `#key` layout text | **Implemented** | Keep pure model; make it the runtime's actual composition input |
| Live layout input | `WindowPanes`, `ViewAreas`, `WindowLayouts`, `DockTree`, `WindowComposition`; plus landed `ViewToolBar`/`ViewTabPane` min-size behavior | **Legacy** | `LayoutSpec` → `ViewArea` → `DockGroupSpec` → hosts/content |
| Docking contracts | `DockRequest`/`DockDecision`/`DockPolicy`/`DockPolicySpec` in `api.shell`; executable `DockPolicy` enforced on programmatic and pointer/keyboard move/attach/float/redock/dock requests; `DockPlacement` in `api.content`; implementation `DockHost` in workspace | **Partial** | Move the existing contracts to `api.docking`, add target public `DockHost`, and construct `DockPolicySpec` resolvers from runtime content/group metadata; pointer policy consultation already landed |
| WindowManager | Content/group operations, policy-enforced move/attach/float/redock, split/edge/FLOAT, MAIN-group float, custom windows, `moveGroup`, undo/redo (MAIN non-permanent float recorded; unsupported source invalidates), declared pane capabilities, open/showing window tracking | **Partial** | Same public surface over generic `Content` and all window kinds; remove tab-specific resolution; record every pointer/keyboard gesture uniformly |
| Generic content | `Content` (no `AutoCloseable`), factory/state/requirements, per-shell manager with `activate`, manager-only close, view/editor adapters | **Partial** | Arbitrary content docks/floats/redocks without view/editor tab assumptions |
| Content persistence | `ContentStateStore` implemented and covered by `ContentStateStoreTest` for round-trip, instance-key separation, replacement, and clear; malformed Base64 decode containment exists in source but is not directly covered by that test; still not wired to shell | **Partial** | Store owns only opaque payloads keyed by id/instance key; window store owns order/placement |
| Window/session persistence | `SessionState`/`SessionWindowState` + `WindowState`/`AreaState`; `ViewStateStore` schema 2 with schema-1 backup; `AppState`/`SessionRestorer` sidecars; custom v1 descriptors (no presentation options) + legacy 6/12/13-field read compatibility and future `vN` preservation; provider restore owns presentation, persisted state owns visibility/bounds | **Partial** | Rename/own as `WindowStateStore`; one-window `WindowState`; complete multi-window migration and production `ContentStateStore` wiring |
| Windows | Main/floating/custom handles; `DockWindow.title()`/`dispose()`; main close-request veto; hide/close; custom bounds; provider-based custom restore; explicit create always visible; detached-pane adoption/redock; safe option persistence | **Partial** | Full geometry/owner/modality/profile/decoration/state restore, owner close propagation, and per-window frames |
| Close policy | `WindowClosePolicy` HIDE/REDOCK/CLOSE_CONTENT; 11-argument/default `CLOSE_CONTENT`; floating/custom behavior; floating `REDOCK` is anchor-first then per-tab home/MAIN fallback; `CloseConfirmation` deduplicates shared editor text; safe close-policy persistence; custom `REDOCK` rejected/ignored | **Partial** | Target default floating `REDOCK`, owner-window propagation, complete veto behavior (floating `REDOCK`/custom `CLOSE_CONTENT` still bypass normal confirmation) |
| Focus | `WindowActivation.show`; `TabMover` focus-loss cancellation; package-private `FocusController`; `ActiveWindowContext` window/group/open-window observables; showing-window list; active-component bridges; keyboard-target/active-pane tests (`PaneFocusTest`) | **Partial** | Public focus model separating OS activation, logical selection, keyboard focus, with deterministic restore across every transition |
| Drop | Neutral contracts, layer registration, content/group/area routing, `ExternalDrop` payload extraction, legacy file fallback, policy-refused drop announcements | **Partial** | Full target routing order, global fallback, Escape cancel, authoritative decision, keyboard equivalents, real Dragboard/e2e coverage |
| Theme | Token API in `platform.theme`; static `NbfxTheme` with AA-contrast bundled themes, common control/table-header/spinner styling, idempotent install and per-window failure isolation | **Legacy (hardened)** | `api.theme.ThemeManager`, `Theme`, `ThemeTokens`, `ThemeScope`, `HostTheme`, policy; delete static public state |
| Status | Window status bar with left/fill/right registrations | **Partial** | `StatusScope.WINDOW/AREA/GROUP/CONTENT` and multiple hosts |
| Overlays | Visual shell OVERLAY region and slide/progress overlays | **Partial** | Distinct `OverlayHost`/`OverlaySpec` anchored HUD model plus `ShellFrame.overlays()` |
| Editor tabs / multi-view | `NbFx/MultiViews` + `MultiViews`/`@MultiViewElementRegistration` SPI; shell `MultiViewTab` host, Source toolbar, lazy element lifecycle, split-aware Source activation, `openElement` callbacks, `SavedDocument`/`DocumentRestorer`, `EditorSettings.indentation`; `ViewToolBar`/`ViewTabPane` and `ToolIcons` editor glyphs | **Partial/Implemented** | Target unified `api.views` package/NodeView and shared `ViewManager`; keep shell behavior while removing legacy view APIs and tab-specific host assumptions |
| Nodes/views | Legacy view APIs plus properties/output; `ViewArea`/`DockLocation` moved to `api.views`, duplicate `ViewLocation` removed; no target node model/NodeView | **Partial** | Unified `api.views`, node model/explorer/NodeView and dynamic views |
| Diagnostics | Logging, reason keys, test XML, API audit | **Partial** | Public diagnostics/event/source-health model |
| Extensions | NBM lookup/layer contributions | **Partial** | `api.plugins` ownership/invalidation/unload lifecycle |
| Static UI state | `Docking`, `NbfxTheme`, registries and one-window provider | **Legacy** | Per-application instances; old public statics removed |
| API governance | Type-level snapshot includes Legacy APIs; method sigtests deferred | **Legacy** | Target-only signatures, `arch.xml`, `apichanges`, sigtests and reference-product proof |

## 27.2 Migration path

```mermaid
flowchart TD
    A[Baseline: ShellApplication + legacy DockTree/tabs<br/>ViewStateStore + AppState/SessionRestorer] --> B[1. Extract per-application ShellRuntime<br/>and instance-owned registries]
    B --> C[2. Move contracts to api.docking/api.theme<br/>and acyclic target module graph]
    C --> D[3. Adopt LayoutSpec in DockRuntime<br/>and introduce generic Content hosts]
    D --> E[4. SessionState/schema 2 and custom/detached restore partially landed<br/>finish WindowStateStore ownership + ContentStateStore; migrate old state once]
    E --> F[5. Floating/custom profile resolution + internal FocusController + close-policy persistence landed<br/>finish per-window frames + owner close + public focus model]
    F --> G[6. Add OverlayHost and ShellFrame.overlays<br/>anchor/input/focus/theme lifecycle]
    G --> H[7. Migrate IDE and downstream consumers<br/>to API/SPI only]
    H --> I[8. Delete Legacy APIs and static facades<br/>reset API baselines; freeze target]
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

### Current blockers

- There is no `nbfx.api.docking` module. `DockRequest`, `DockDecision`, `DockPolicy`, and the already-implemented `DockPolicySpec` live in `api.shell`; placement/mode live in `api.content`; an incompatible internal `DockHost` lives in `platform.workspace`.
- Executable `DockPolicy` services are consulted on programmatic and pointer/keyboard `dock`/`move`/`attach`/`float`/`redock` paths (refusals return/announce `dock.policy.*`, `floatContent`/`floatGroup` throw); `DockPolicy.fromSpec` itself remains a pure factory. The platform does not yet construct a `DockPolicySpec` from runtime content-kind/group-area resolvers, and the target public `DockHost` is absent.
- There is no `nbfx.api.theme` module. Public token types and static `NbfxTheme` live in `platform.theme`; the static implementation now has AA-contrast bundled themes, common control/table-header/spinner styling, and per-window install/failure isolation, but still lacks the target per-application lifecycle.
- `api.layout` is already JavaFX-free and should remain M-tier.

### Work

1. Create target API modules with explicit public packages and dependency direction from the ADR.
2. Move the existing `DockPolicySpec`, `DockRequest`, `DockDecision`, and executable `DockPolicy` to `api.docking`, together with the target public `DockHost`; keep `DockPlacement`/`TransferMode` in `api.content`. Do not invent a second spec type.
3. Wire `DockPolicy.fromSpec` to production content-kind/group-area resolvers when that integration slice lands; the factory already exists and registered policies are already enforced on programmatic and pointer/keyboard requests.
4. Move theme contracts and implementation behind `api.theme`; introduce `ThemeManager` before removing static state, carrying over the landed contrast/install-isolation guarantees.
5. Update shell/content/layout signatures and consumers in the same coordinated domain change; do not add permanent public compatibility adapters.
6. Add API-only downstream fixture compilation and layer/API guards for the new graph.

### Exit gate

`api.shell` no longer owns docking policy contracts; `api.theme` has no implementation dependency; target dependency direction is acyclic and guarded.

## 27.5 Stage 3 — `LayoutSpec` runtime adoption and generic content hosts

### Current blockers

- `DockRuntime` consumes `WindowComposition` and `DockTree`, not `LayoutSpec`.
- `WindowCompositionResolver` reads `WindowPanes`/`WindowLayouts`/`ViewAreas`.
- `DefaultWindowManager.findTab` recognizes only `ViewContent`, `EditorContent`, and `nbfx:view.<id>`; arbitrary `Content` is not dockable through `WindowManager` yet.
- Physical group identity is attached to `NbfxTabPane`; there is no target public `DockHost` content lifecycle.
- The multi-view editor-tab host (`MultiViewTab`, Source toolbar, `openElement`), view min-size classes (`ViewToolBar`/`ViewTabPane`), and manager-only content close/activation have landed inside `platform.shell`/existing APIs, still over tab/legacy view structures rather than a generic `DockHost`/NodeView model.

### Work

1. Add a `LayoutSpec`-driven construction path in `DockRuntime`: materialize areas/groups, split/group tree, slots, presentations, capacity, lifetime, style, and zero-content groups.
2. Preserve current `DockArea` split/minimize/maximize/drop behavior behind the new host abstraction rather than rewriting it blindly.
3. Translate legacy first-run `DockTree`/pane declarations into the new internal model only for transition; do not make that translation a permanent public API.
4. Introduce target `DockHost` semantics: stable Node, capacity, immutable content snapshot, detach-only remove, observable empty/state, resource-only dispose.
5. Make `WindowManager` resolve arbitrary `Content` through host/content identity, not tab implementation objects.
6. Keep content Node identity stable across move, split, float, redock, and presentation changes.
7. Preserve the landed multi-view editor-tab/Source-toolbar behavior, `ViewToolBar`/`ViewTabPane` minimum-size behavior, and content activation/manager-only close semantics while moving construction to the target host/view model.

### Exit gate

A product-defined `LayoutSpec` with zero content renders; arbitrary non-editor/non-view `Content` can attach, move, split, float, and redock; existing DockArea interaction tests remain green through the adapter.

## 27.6 Stage 4 — `WindowStateStore`, `SessionState`, and content payloads

### Current blockers

- `WindowState` still means whole-main-window/view state; `AreaState` stores view ids and detach geometry. It is now the MAIN entry inside `SessionState`, not a complete one-window group/tree model.
- `SessionState`/`SessionWindowState`, schema 2, a schema-1 main backup, custom-window provider restore, detached-pane adoption/redock, and safe option persistence **have landed** in `ViewStateStore`.
- The owner is still named `ViewStateStore` and lives in `platform.workspace`; there is no separately named/public `WindowStateStore`.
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

- Main-window profile selection occurs before frame creation; floating and custom windows resolve an effective profile/decoration, but they do not build a full declarative per-window frame/region host/theme. Floating windows use legacy detached bars/`DetachedWindowChrome`; custom windows apply the effective profile/decoration to their own stage and do not use those detached surfaces.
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

[`JavaFXLaunchApp`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/JavaFXLaunchApp.java) still extends `ShellApplication` and uses legacy hooks plus `AppState`, `SessionRestorer`, and `WindowPane` APIs. `AppChromeTest` now proves generic layer/contribution chrome and unique accelerators, and `SessionRestoreIdePathsTest` proves the versioned window session still restores with no projects, missing project folders, or aborted project restore; the launch path itself is still legacy. Other concrete consumers include:

- [`ProjectBranding`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/ProjectBranding.java) — `ShellBranding`;
- [`NavigatorPaneProvider`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/NavigatorPaneProvider.java) — `WindowPaneProvider`, `WindowPaneHost`, `AppState`;
- [`ProjectState`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/ProjectState.java) — `AppState` session migration;
- project/search/usages context-menu contributors — `FileContextMenuContributor`/`ElementContextMenuContributor`;
- [`ProjectProblemsUi`](../../../nbfx-ide/nbfx.project.ui/src/org/netbeans/modules/nbfx/project/ui/problems/ProjectProblemsUi.java) — static `NbfxTheme`.

### Work packages

1. Replace `JavaFXLaunchApp` subclass chrome with a `ShellProvider`/declarative shell or neutral default.
2. Move product identity/style from `ShellBranding` to `Product`/`ProductStyle`.
3. Replace navigator pane construction and startup layout assumptions with `LayoutSpec`/view routing.
4. Move project/session/tree persistence to target workspace/window/content stores.
5. Replace editor/file context contributors with layer references and `NodeContextMenuBuilder`.
6. Replace static theme calls with per-window/scoped `ThemeManager`/`ThemeScope`.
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
- public static `NbfxTheme`;
- duplicate `org.netbeans.api.nbfx.view` package after consolidation into target `views`;
- `FileContextMenuContributor` and `ElementContextMenuContributor`;
- provider-command and editor-specific scoped fallback methods once layer/scoped actions cover all consumers;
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
| `DockPolicy` / `DockPolicySpec` | executable policy factory + enforcement in `api.shell`; move to `api.docking` and add public `DockHost` + production spec resolvers |
| `Window menu commands` | `ActionIds` + `ShellCommandsProvider` / `WindowListMenuFactory` / `ConfigureWindowMenuFactory`; keep behavior while migrating to target command package and removing legacy provider fallbacks |
| `EditorDocument` / `EditorService` | retained as content/document capabilities; `SavedDocument`/`DocumentRestorer`/`EditorSettings.indentation`/line actions/`EditorMarks` landed |
| `ContentManager` | retained as generic lifecycle/router; `activate` and manager-only close landed, `Content` no longer `AutoCloseable` |
| `ViewProvider` / `ViewManager` | retained in unified target views package; `ViewContent` (`SESSION_ONLY`, injective id), `ViewToolBar`/`ViewTabPane`, `TabPaneActivation`, `ToolIcons` landed |
| `MultiView*` / `NbFx/MultiViews` | `MultiViews` + SPI + processor + shell `MultiViewTab` host/Source toolbar landed; migrate to target unified views and generic host |
| `FileContextMenuContributor` / `ElementContextMenuContributor` | layer refs + `NodeContextMenuBuilder` |
| static `NbfxTheme` | `ThemeManager` / `ThemeScope`; static implementation is hardened with AA contrast/failure isolation |
| public `Docking` / `AppState` / `SessionRestorer` | internal `DockRuntime` / `WindowStateStore` / `ContentStateStore`; `ViewStateStore` schema 2 is the interim session owner |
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
