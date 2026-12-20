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
# CJAP Shell/UI API and implementation task plan

Status: active — shell/UI foundation landed through #248–#252; remaining slices tracked below.
Scope: the nbfx platform delivery (CJAP), M0.
Companion reference: [`../reference/cjap-shell-ui.md`](../reference/cjap-shell-ui.md).
Alignment source: [gluonhq/nbfx#104](https://github.com/gluonhq/nbfx/issues/104).

This is a task-based implementation plan for the new shell, layout, content, chrome, window,
theming and UI extension contracts. It is deliberately independent of downstream product names.
Acceptance uses four usage scenarios: live-data cockpit, architecture/knowledge workbench,
document editor/vault and geospatial/EO workbench.

## 0. Implementation status (2026-12-18)

The first CJAP shell/UI slices landed through #248–#252: product/layout/resource contracts,
declarative shell regions/profiles/contributions, action references, DockRuntime and content/view/editor
adapters, drop routing, window lifecycle/custom windows/policies/undo, multi-window session persistence,
and focus/window commands. The remaining plan phases are:

| Phase | Status | Remaining work |
|---|---|---|
| T0 Baseline and contracts | foundation landed | keep module/API governance and fixtures current as later slices land |
| T1 Pure layout and metadata | runtime bridge landed (model, builder, XML, validation, normalization, node snapshots; neutral `default` and product `layoutId` layouts drive `WindowComposition` with legacy fallback) | target-only cleanup of transient `PaneRole` values, final persistence boundaries, and richer split-group/slot mapping after the docking migration |
| T2 Product, shell regions and chrome | partial (product metadata, `platform.product` descriptor loader/provider generator/family-variant NBM cluster-kit plan/runtime composition, regions, contributions, action references, provider/frame/context, profiles, embedded mode landed) | overlays and final API-surface cleanup remain (downstream cluster/kit build validation and template stay CJAP-7) |
| T3 Docking runtime and windows | partial (runtime, hosts/windows, transfer/policy, undo, multi-window, focus/minimize/maximize/slide; `api.docking` policy/request split and `platform.docking` rename landed) | public host/controller and presentation contracts, `NEW_WINDOW` semantics, remaining focus-within ordering |
| T4 Content, views and editor integration | partial (content ids/state/manager, view/editor adapters, drop vocabulary/router) | `ContentSource`/`SourceHandler`, `Document` capabilities/`DocumentType`/`EditorProvider`, dynamic views, content state versioning, overlays/render-loop contract |
| T5 Nodes and scoped actions | not started (only property model/landed property sheet; action resolve/context read exists) | `NodeModel`/children/explorer context, `NodeView`, `NodeContextMenuBuilder`, remove old context-menu contributor APIs |
| T6 Theme, design, status and overlays | landed (`api.theme` module and contracts, DefaultThemeManager/ThemeScope/typed tokens/mode+accent, embedded `HostTheme`, legacy call-site migration/internalized `NbfxTheme`, product theme-policy wiring, `@ThemeRegistration` and live matrix, `platform.design` neutral stylesheet/kit, scoped status hosts, and `api.content` overlay/HUD contract plus runtime `OverlayHost` and `ShellFrame.overlays()`) | follow-ups noted in ADR (content/area/group overlay host integration with CJAP-4/5 content and dock groups) |
| T7 Services, extensions and build | not started | workspace/settings/dialogs/diagnostics/extensions modules, NBM/product packaging and templates |
| T8 Migration, conformance and freeze | not started | consumer migration and old-API deletion, reference product, four usage scenarios, a11y/perf/leak gates and API freeze |

Follow-ups inside already-landed slices are tracked in the reference/ADR: final `WindowSystem.snapshot()`
session read-side wiring, persisted undo history, richer `DropRouter` node/Escape semantics, and legacy
`ShellApplication`/compatibility adapters until the C8 migration.

The CJAP-1 runtime layout bridge, the `api.docking`/`platform.docking` module shape and the product
descriptor/composition boundary are landed: `LayoutRegistry` and `Product.layoutId` select the
first-run layout ahead of the legacy `WindowLayoutRegistry` fallback, docking policy/request contracts
live in `api.docking`, the workspace runtime module is `platform.docking`, and `platform.product`
loads/validates `product.yaml`, generates the API-only `ProductProvider`, resolves optional
family/variant NBM cluster/kit plans, resolves the optional runtime product, and publishes it to the
shell for identity/style/icons and `ShellContext.product()`. Embedded mode is landed through
`ShellEmbedding`: a host mounts the composed shell root in its own scene without owning a stage,
theme or session. The resolved `LayoutSpec` is authoritative (including the neutral layout's explicit
divider and capability inheritance); legacy `default` trees and overridden explorer weights are
fallback-only. Area matching is rank-ordered, namespace- and kind-safe, declared pane positions are
preserved for `defaultViewRole`, and extra groups/slots are empty startup placeholders dropped once
startup completes. The remaining T2 items are overlays and final API-surface cleanup (downstream
cluster/kit build validation/template wiring remains CJAP-7). CJAP-3 has started: `api.theme` owns
the theme contracts and `platform.theme` implements `ThemeManager`, typed tokens, mode+accent and
`ThemeScope` over the existing engine. Production call sites are migrated to
`ThemeManager`/`ThemeScope`/theme-neutral `attachIfInstalled`, `platform.theme` exports no public
package, and the standalone shell wires product `themePolicyId` through `ThemePolicyProvider` into
`ThemeManager.configure(policy)` (defaults for fresh profiles, preserved user selections, fixed
policy enforcement, shipped-accent limits, menu disabling). `@ThemeRegistration` declarations are
processed into `NbFx/Themes/<id>`, resolved through the internal `ThemeRegistry`, and participate
in discovery, modes, tokens, live application, scopes and policies. The live matrix verifies the
main shell scene, detached windows (including hidden updates), shell dialogs, completion popups
and scopes follow live theme/mode/accent changes, while embedded detached windows, dialogs and
popups stay neutral. The neutral default design system (`platform.design`) landed next: shared
`design.css` controls/kit classes plus `DesignSystem` factories/helpers, wired into themes/scopes,
the default shell and `platform.nodes` property sheet, with live theme and product restyle tests.
Scoped status hosts landed next (`StatusScope`/`StatusHost`, scoped registration and window/area/
group/content host loading). Overlays/HUD landed last: `api.content` 1.7 overlay host/spec/mode
contract, `ShellFrame.overlays()`, runtime window `DefaultOverlayHost` mounted in the OVERLAY
region, input/focus/action-context rules and shell/default-frame/custom-frame coverage. CJAP-3
(T6) is complete; CJAP-4/CJAP-5 continue. The PR #308 docking-policy review was resolved:
pointer/keyboard edge drops now map `MAIN` through `DockRoles.layoutRole` like moves and redock
(neutral `nbfx:editor` vs legacy `nbfx:main`), with layout-backed policy tests for edge drops,
group moves, cross-area and redock, and documented area-less target/floating semantics.

## 1. Architectural decisions

1. **CJAP is the nbfx platform delivery.** It is not a separate specification, runtime or product.
2. **The product owns layout and visible shell.** Framework defaults are neutral and replaceable.
3. **#104 is the layout/docking baseline.** Its region/group/content/policy model is adopted with
   nbfx naming: `ViewArea` is the logical region, `PaneRole` its stable identity, `DockGroup` the
   physical group.
4. **Existing names are reused.** `ShellApplication`, `ShellContext`, `ShellWindow`,
   `WindowManager`, `WindowSystem`, `WindowState`, `AreaState`, `ViewProvider`, `ViewManager`,
   `ContentManager`, `EditorDocument`, `EditorService`, `ActionRegistry` and `ViewKind` remain.
5. **Shell chrome is declarative.** `NbFx/ShellRegions` declares region slots, contributions and
   action references. `NbFx/ShellProfiles` selects chrome per window.
6. **Actions are registered once and placed many times.** `@ActionRegistration` owns behaviour;
   `@ActionReference(path = ...)` owns placement in menus, toolbars, ribbons, shell regions,
   context menus and palettes.
7. **No feature packs.** NBM modules, clusters and kit modules are the only composition model.
8. **No public compatibility adapters.** Old nbfx APIs are deleted after their consumers migrate.
   Persisted session data may be migrated once.
9. **No new nbfx UI/API dependency on `DataObject`/`DataNode`/`openide.loaders`.** The platform keeps
   the bridge for NetBeans core/NBM compatibility.
10. **No static UI singletons.** `WindowSystem`, `DockRuntime`, content, theme and extension
    registries are per application/shell instance.

## 2. #104 alignment

| #104 concept | nbfx target | Note |
|---|---|---|
| `RegionId` | `PaneRole` | existing stable area identity |
| `RegionTypeId`/`RegionSpec` | `ViewArea` | existing logical area name; evolves to carry capabilities/policy/style |
| `DockGroupId`/`DockGroupSpec` | same | physical tabbed/single/canvas group |
| `LayoutSpec`/`LayoutNode` | same | pure Java, content-free |
| `Slot` | `LayoutNode.Slot` | stable runtime split/drop slot |
| `DockPolicy`/`DockRequest`/`DockDecision` | same | semantic transfer decisions and reasons |
| `Content`/`ContentFactory`/`ContentState` | same | generic content lifecycle |
| `DockHost`/`DockController` | `DockHost`; controller behind `WindowManager` | public operations stay on `WindowManager` |
| `DockWindow` | same | main/floating/custom windows |
| `LayoutStore`/`ContentStateStore` | `WindowStateStore` + `ContentStateStore` | reuse existing window-state name |
| builder + annotations + XML | same | no DSL |
| no static `Docking` | application-scoped `DockRuntime` | existing static implementation is removed |
| separate layout/content persistence | same | one writer per concern |
| neutral platform defaults | same | product layout wins |

The shell-region model is additional to #104:

- `ViewArea`/`DockGroup` model the content dock.
- `ShellRegion` models window chrome: brand, menu, toolbar, ribbon, dock host, status, overlay.
- `OverlayHost` models HUD/palette layers that are not split leaves.

## 3. Target module map

### API modules

| Module | Tier | Target contents |
|---|---|---|
| `api.resources` | M | `ResourceRef` and neutral resource references |
| `api.product` | M | `Product`, `ProductProvider`, identity/icons/style/About/associations; policy ids |
| `api.shell` | T2-FX | `ShellProvider`, `ShellFrame`, `ShellContext`, `ShellWindow`, `WindowManager`, `WindowSystem`, `WindowKind`, `WindowOptions`, `DockWindow`, chrome/profile contracts |
| `api.layout` | M | `LayoutSpec`, `LayoutNode`, `ViewArea`, `ViewAreaKind`, `DockGroupSpec`, `PaneRole`, `DockLocation`, `PaneKind`, `PresentationId`, `AreaStyle`, builder/XML |
| `api.docking` | T2-FX | `DockPolicy`, `DockPolicySpec`, `DockRequest`, `DockDecision`, `DockResult`, `DockModifier`; public `DockHost`/`DockController` and presentation contracts follow CJAP-5 |
| `api.content` | T2-FX | `Content`, `ContentId`, `ContentFactory`, `ContentState`, `ContentSource`, `SourceHandler`, `DropHandler`, `OverlayHost`, `DockPlacement`, `TransferMode` |
| `api.views` | T2-FX | `ViewProvider`, `ViewManager`, `ViewSpec`, `ViewRegistry`, `ViewInfo`, `ViewKind`, `NodeView`; depends on `api.nodes` |
| `api.actions` | T2-FX | existing action model, scoped `Lookup`, shell-region references |
| `api.nodes` | M | `NodeModel`, `ChildrenModel`, `ChildFactory`, `ExplorerContext` |
| `api.editor` | T2-FX | `EditorDocument`, `EditorService`, editor capabilities over `Content` |
| `api.theme` | T2-FX | `Theme`, `ThemeManager`, `ThemeTokens`, `ThemeScope`, `HostTheme`, `ThemePolicy`, `@ThemeRegistration`, `@ThemeTokenRegistration` |
| `api.workspace` | M | product workspace lifecycle |
| `api.settings` | M | scoped settings |
| `api.dialogs` | T2-FX | dialogs/notifications/About/diagnostics/file chooser/close guard |
| `api.diagnostics` | M | event/source-health model |
| `api.plugins` | T1 | contribution ownership/invalidation; install/update later |
| `api.layer` | T1 | typed layer reader/registry |
| `api.status` | T2-FX | status element/registry contract extended with `StatusScope`/`StatusHost`, scoped registration and host-aware loading |

### Implementation modules

| Module | Responsibility |
|---|---|
| `platform.shell` | `ShellApplication`/`ShellRuntime`, window/focus/composition |
| `platform.shell.default` | neutral default shell/frame and chrome renderers |
| `platform.docking` | `DockRuntime`, groups, hosts, transfer, persistence; renamed from `platform.workspace` |
| `platform.content` | content registry/manager/routing |
| `platform.views` | view registry/manager/routing |
| `platform.design` | neutral component/design system (T0, friend-only; shared stylesheet and `DesignSystem` kit) |
| `platform.nodes` | `NodeView` renderer and property sheet |
| `platform.theme` | `ThemeManager` implementation |
| `platform.product` | product descriptor/build integration |
| `platform.workspaces` | product workspace implementation |
| `platform.settings` | settings implementation |
| `platform.dialogs` | dialogs/notifications/About implementation |
| `platform.diagnostics` | diagnostics/event log implementation |
| `platform.plugins` | contribution/plugin lifecycle implementation |

## 4. Layered target architecture

```text
Product
  identity/icons/style/theme policy/About
  layoutId + shellId + chromeProfileId

ShellApplication / ShellRuntime
  Window + FocusController + ShellContext
  ShellProvider → ShellFrame
    WindowDecoration
    ShellRegion(BRAND)
    ShellRegion(MENUBAR)
    ShellRegion(TOOLBAR)
    ShellRegion(RIBBON)
    ShellRegion(DOCK) → DockRuntime
    ShellRegion(STATUS)
    OverlayHost

DockRuntime
  LayoutSpec → ViewArea → DockGroup → DockHost → Content
  WindowManager / WindowSystem
  DockPolicy + transfer + persistence

ContentManager
  ContentFactory / ContentState / SourceHandler / DropHandler

ViewManager
  ViewProvider / ViewRegistry / routing

ActionRegistry
  @ActionRegistration + @ActionReference
  resolve(id, Lookup)

NodeModel / ExplorerContext / NodeView

ThemeManager / ThemeScope / platform.design

Workspace / Settings / Diagnostics / Contributions
```

## 5. Task plan

### Phase 0 — Baseline and contracts

#### T0.1 — #104 alignment decision record

- Map #104 names to nbfx names.
- Record product-owned layout, neutral defaults and deletion of old APIs.
- Record shell-region vs content-layout vs overlay boundaries.
- Record no feature packs and NBM-only composition.

Acceptance: no unresolved naming or ownership decision blocks Phase 1.

#### T0.2 — Target module skeleton and API reset

- Create new API/implementation modules in devel state.
- Add package-level `package-info.java`.
- Do not reset existing API snapshots/signatures yet; reset them in the domain PR that deletes the
  old API after the replacement exists.
- Update cluster fragments and dependency graph.

Acceptance: target modules compile; old APIs may remain temporarily but are no longer the target.

#### T0.3 — Layer registry foundation

- Extend `api.layer` with typed folder/entry reading, ordering, singleton/fresh scopes and change
  notifications.
- Support `.instance`, `.ref`, `.dynamic`, folder attributes and `.shadow` where required.
- Keep `LayerPaths` internal.

Acceptance: shell/layout/action registries can be implemented without direct `FileUtil` access.

#### T0.4 — UI test harness

- Headless JavaFX support for multiple windows, themes, drag/drop and custom content.
- Fixture for API-only product modules.
- Guards for no T0/DataObject imports and no static UI registries.

Acceptance: a minimal product fixture compiles and starts headlessly.

### Phase 1 — Pure layout and metadata model

#### T1.1 — Ids and value types

- `PaneRole`, `ViewAreaKind`, `DockGroupId`, `SlotId`, `PresentationId`.
- `PaneRole` is only a logical-area identity; `DOCKED`/`DETACHED`/`SLIDE` are removed from it.
- Neutral built-ins are `MAIN`, `SIDE`, `BOTTOM`, `CENTER`; consumer areas register their own kinds.
- Built-in constants plus `of(...)` parsing.
- One namespaced string form (`namespace:name`) with built-in short forms.
- Stable equality/hashCode and XML/layer string forms.

Acceptance: id round-trip tests; unknown product ids work.

#### T1.2 — `ViewArea`, `DockGroupSpec`, `LayoutSpec`

- Evolve `ViewArea` to carry `PaneRole`, `ViewAreaKind`, display name, default location/weight,
  default `PresentationId`, capabilities, policy id, `AreaStyle`, visibility, empty-state policy
  and order.
- Add `DockGroupSpec` with area, `PaneKind`, `PresentationId`, capacity, policy id and group lifetime.
- Add `LayoutSpec`/`LayoutNode` (`Split`, `Group`, `Slot`).
- All public records defensively copy collections; layout contains no executable policy or content.
- `DockPolicySpec` is implemented in `api.docking`, not `api.layout`.

Acceptance: zero-content layout with multiple groups/areas validates.

#### T1.3 — Builder, annotations and XML

- `LayoutBuilder` canonical API.
- `@LayoutRegistration` carries a complete self-contained layout XML document; the neutral `default`
  layout and product layouts feed `WindowComposition` through the `platform.shell` bridge.
- `@ViewAreaRegistration` and `@DockGroupRegistration` declare neutral standalone area/group
  metadata, with group presentation/policy inheritance from the resolved area.
- Layer XML reader/writer with path diagnostics and includes.

Acceptance: builder/XML/annotation paths produce equal `LayoutSpec`.

#### T1.4 — Validation and normalization

- Duplicate ids, missing refs, bad dividers, cycles, unknown types, group/area mismatch.
- Divider arity/range/order (N-1 strictly increasing positions), root shape, group reference
  uniqueness, slot-id uniqueness and slot materialization.
- Empty policy sets are unrestricted; a restricted dimension lists its accepted values.
- Normalize away unreferenced transient groups, canonicalize signed-zero dividers and impose
  deterministic declaration order. Invalid geometry remains rejected rather than silently clamped;
  deterministic fallback for corrupt persisted state belongs to T1.5.

Acceptance: property/fuzz tests; normalization is idempotent.

#### T1.5 — Persistence model (after T4.1)

- `WindowState` is one window: layout/groups/content order/active/geometry/profile.
- `SessionState` is all windows plus active window.
- `WindowStateStore` owns `SessionState`; `ContentStateStore` owns only per-content payloads keyed by
  `ContentId`/instance key.
- Versioned schema and one-time old-session migration utility.
- Missing/corrupt persisted state produces diagnostics and falls back deterministically to the
  normalized product default layout.

C3-4a starts this slice: `SessionState`/`SessionWindowState` model all windows, `ViewStateStore`
writes schema 2, and the legacy single-window snapshot migrates once as the MAIN entry with its
backup retained. C3-4b adds `WindowSink.snapshotSession()` and makes the window system persist the
reported session without dropping not-yet-reported loaded non-MAIN entries. C3-4c makes
`ShellApplication.snapshotSession()` report every live DockWindow with focused/last-active fallback and
defensive id filtering, so the session carries MAIN, FLOATING and CUSTOM entries; the read-side
restore from the session is the next step. C3-4d adds the safe per-window options (visibility, title,
decoration, close policy, resizability, remembered bounds) to `SessionWindowState` and schema 2.
C3-4e starts the read side: custom-window restore takes visibility/geometry/safe options from the
session entry when present, with the sidecar still supplying content and layout and acting as the
fallback. C3-4f extends this to detached floating panes, which take geometry/options from the session
while the sidecar keeps tabs, redock anchors and content. After restore the shell captures a session
baseline, so a restored window closed before the first regular save is treated as closed.

Acceptance: old fixture migrates; new state round-trips without JavaFX types; corruption fallback is
repeatable.

### Phase 2 — Product, shell regions and chrome

#### T2.1 — Product descriptor

- `ProductProvider`/`Product` exactly one per distribution, resolved through `Lookup.lookupAll`.
- Immutable product metadata source and validation.
- Product namespace through `ProductIdentity.id`.

Acceptance: missing/duplicate/null provider fails; name/icon/version/About come from one immutable
source.

Landed in the product-composition slice: `platform.product` parses strict schema-1 `product.yaml`
into validated `Product` values with source/key-path diagnostics, generates a no-arg
`ProductProvider` using API/SPI imports only, and exposes `ProductDescriptorTool validate|generate`
for build tooling. Runtime `ProductComposition` keeps zero/one product semantics and the shell
publishes `Product` in `ShellContext` before frame creation; product identity/style/icons drive the
main window with legacy `ShellBranding` only as the no-product fallback.

Landed in the product-variants slice: descriptors may declare one `family` and a non-empty `variants`
list. Each variant selects existing NBM clusters (`nb.cluster.*`) and optional kit module code names
and may replace top-level product metadata in its `product` block (omitted fields inherit the base;
present sections replace whole sections). `ProductDescriptorLoader.loadDescriptor` returns the immutable
`ProductDescriptor`/`ProductFamily`/`ProductVariant` model; `ProductDescriptorTool` validates all
variants, generates a provider for a selected variant with `--variant <id>`, and emits `plan` output
with the effective product metadata plus `clusters=`/`kits=` properties. Runtime `Product` and the
runtime API remain family/variant-free; no module/dependency/feature/pack graph fields are accepted.

#### T2.2 — Declarative shell regions

- `ShellRegionSpec`/registry.
- `NbFx/ShellRegions` layer schema.
- `@ShellRegionRegistration`.
- Built-in ids/kinds including `DOCK`.
- Neutral default declarations for brand/menubar/toolbar/dock/status/overlay; ribbon remains opt-in.

Acceptance: default shell declares brand/menubar/toolbar/dock/status/overlay in the generated layer,
with exactly one canonical `DOCK` region.

#### T2.3 — Shell contributions

- `ShellContribution` and `@ShellContributionRegistration`.
- Per-shell instantiation, ownership and disposal.
- Region/entry ordering and profile filtering.

Acceptance: a product adds a brand bar without shell implementation imports.

#### T2.4 — Action registration and placement reuse

- `@ActionRegistration` classes implement `Command`.
- `ActionRegistry` loads actions through `api.layer`.
- `@ActionReference(path = "ShellRegions/...")` places the same command in multiple surfaces.
- Context filtering by `Lookup`, MIME, language and profile.

Acceptance: one command appears in menu, toolbar, ribbon and brand bar; scoped enablement works.

#### T2.5 — Shell provider/frame/context

- `ShellProvider`, `ShellFrame`, `ShellRegionHost`, `ShellRegionContext`, `ShellRegionRenderer`.
- `ShellFrame` exposes root, dock-root mounting, region host, overlay host and close. `overlays()`
  was delivered in T6.4 with `OverlayHost` in `api.content` (compatibility default `NONE`).
- `ShellApplication` becomes the default composition root, not a subclassing API.
- Default shell consumes `ShellRegionRegistry`; custom shells use `ShellRegionHost`.
- Runtime region host/default frame implement stable mount/update/dispose and DOCK-by-kind ownership.
- `ShellApplication` selects zero/one/many `ShellProvider` implementations deterministically, publishes
  the runtime host in `ShellContext`, and preserves the legacy subclass chrome path until C8.

Acceptance: default shell and an API-only custom shell run with the same services, toolbar persistence
and View-menu controls; duplicate providers, missing DOCK mounts and invalid roots fail with rollback.

#### T2.6 — Window chrome profiles

- C2-6a: `ShellProfileSpec`, `ShellProfileRegistry`, repeatable `@ShellProfileRegistration`,
  `ShellProfileHint`, `ChromeProfilePolicy`, `WindowKind`, `WindowDecoration` and `WindowOptions`.
- `NbFx/ShellProfiles` declarations and neutral `main`, `floating-editor`, `floating-tool` and
  `presentation` profiles; profile allow-lists intersect region applicability in `ShellRegionHost`.
- C2-6b: `ShellProfileResolver`/`ShellProfileSelection` and `ChromeProfilePolicyProvider` implement
  explicit/hint/product-default/policy-fallback/neutral precedence. `ShellApplication` publishes the
  selected main profile before frame creation and applies its decoration; menu/toolbar builders and
  shell-region action reads consume profile-filtered references.
- C2-6c: optional `WindowState.profileId` persistence with backward-compatible state loading.
  C3-3a restores a valid persisted MAIN-window profile before frame creation; complete multi-window
  profile/frame restoration remains part of C3-3.

Acceptance for C2-6a: profile metadata round-trips through annotations/layer discovery, malformed
entries are isolated, neutral profiles expose exactly one reusable `DOCK`, and allow-lists narrow
neutral/product regions without breaking legacy predicate profiles.

Acceptance for C2-6b: resolver tests prove every precedence/fallback branch and decoration override;
runtime tests prove neutral operation without a product, mandatory named policy discovery,
missing/duplicate-policy failure, hint/explicit precedence, selected-profile publication before
provider creation and native/undecorated startup. Action
reader/menu/toolbar tests prove profile filtering and null/blank all-profile semantics without
broadening other context dimensions. Full task acceptance remains: MAIN/FLOATING/CUSTOM windows
select different chrome and restored windows retain their profile.

#### T2.7 — Embedded mode

- `ShellEmbedding` and `ShellEmbeddingProvider` in `api.shell` (1.31).
- `ShellEmbedding.open()`/`open(Lookup)` compose the same product, layout, panes, frame/regions,
  profile, toolbar and content/window services as the standalone shell, mounted as a host-owned root
  without creating a stage or scene.
- Theme neutrality: embedded panes/custom windows/dialogs never install or apply `NbfxTheme`; the
  component stylesheet is inserted before the host theme and `stylesheets()` exposes component and
  resolved product sheets for explicit host ordering.
- No session/AppState persistence, `ShellWindowProvider` publication, global `@OnUiReady` dispatch,
  application-menu install or platform exit on embedded open/close; close is FX-thread-confined,
  idempotent and releases frame/regions/toolbars/windows/content/panes/runtime.

Acceptance: a host JavaFX scene embeds the neutral default shell or a product `ShellProvider` frame,
shows the content/window services in `ShellContext`, keeps its own scene/theme (no NBFX theme applied),
handles custom windows theme-neutrally, and closes cleanly without closing the host stage.

Landed: `ShellEmbedding`/`ShellEmbeddingProvider`, `EmbeddedShell`, theme-application policy threaded
through the active docking runtime (panes/custom windows/dialogs), `ShellContentLifecycles` shared by
full and embedded roots, and `ShellEmbeddingTest` covering host-theme neutrality, custom product/frame
composition, custom windows, FX-thread checks, idempotent close and runtime cleanup.

### Phase 3 — Docking runtime and windows

#### T3.1 — `DockRuntime` and `WindowSystem`

- Application-scoped runtime; no static `Docking`.
- Build runtime from `LayoutSpec`.
- `WindowSystem` load/save/reset lifecycle.

Acceptance: isolated runtimes in tests; zero-content layout renders.

#### T3.2 — Dock hosts and presentations

- Tabbed, single, canvas, overlay and headerless hosts.
- `PresentationProvider` registry.
- Stable content node across presentation changes.

Acceptance: tabbed and canvas groups coexist; no content recreation.

#### T3.3 — `WindowManager` operations

- Public operations use `ContentId`/`DockGroupId`, not `Tab`/`WindowPaneHost`.
- `canDock` returns `DockDecision`; `dock` returns `DockResult`.
- Attach/move/select plus group split/close/float/redock.
- Undo unit = one user gesture.

Acceptance: keyboard and pointer split/move/float tests.

#### T3.4 — Multi-window

- `WindowKind.MAIN/FLOATING/CUSTOM`.
- `DockWindow`, `WindowContent`, `WindowOptions`, `WindowClosePolicy`.
- Geometry, owner, focus, close and persistence.
- C3-3b adopts restored detached panes into `WindowManager`, preserving kind/tabs/selection/bounds;
  whole-pane redock is captured as a docked group rather than losing its tabs.
- C3-3c resolves FLOATING/CUSTOM profile and decoration before first show and retains the effective
  profile in window state.
- C3-3d delivers that profile to detached bars before show; IDE chrome intersects it with the legacy
  reduced predicates and uses its id for action filtering.
- C3-3e persists detached profile/decoration/close-policy/resizability with legacy fallback and
  minimal undecorated window controls; full session schema, visibility, custom windows and original
  redock anchors remain follow-up.
- C3-3f persists detached visibility with legacy-visible fallback, restores hidden stages without
  showing or activating them, and falls back to MAIN when persisted focus names a hidden window.
- C3-3g persists whole-group redock anchors against the pruned dock tree, resolves them only after an
  exact tree restore, and makes REDOCK close return the same group to its original split/share.
- C3-3h persists detached group/window identities with pre-shaping reservation, legacy fallback and
  deterministic duplicate/live-collision handling.
- C3-3i reconciles product-recreated custom windows with persisted visibility and remembered bounds,
  pruning closed windows without treating legacy bounds as liveness.
- C3-3j restores custom content through a single product provider per stable id, persisting opaque
  content payloads and safe options while skipping missing/ambiguous providers.
- C3-3k persists custom `WindowContentState.layout` as a standalone sidecar and passes it to the
  provider; malformed layout falls back safely without interpreting it in the shell.
- Same content instance moves between windows; close policy is REDOCK/CLOSE_CONTENT/HIDE.
- C3-5a introduces `FocusController` for active window/group tracking (stage focus with MAIN
  fallback); keyboard focus and the global `ActiveComponentContext` remain the existing paths.
- C3-5b publishes custom-window content lookups as `ActiveComponent.LookupComponent`, so the global
  action context follows arbitrary product content as well as editor/view tabs.
- C3-5c adds `MAXIMIZE_PANE`/`MINIMIZE_PANE` commands and shortcuts that reuse the existing
  sliding-area maximize/minimize behavior.
- C3-5d routes maximize/minimize eligibility through `ViewAreaCapability`, preferring a declared
  `WindowPane` capability set and falling back to neutral role/kind defaults. C3-5f routes
  detach/float and whole-group close through `DETACHABLE`/`CLOSABLE`. C3-5e adds a
  `RESTORE_MINIMIZED` command/shortcut for the persisted sliding groups. C3-5g returns focus when a
  slid-in tab closes; C3-5i adds a captured per-pane focus intent so removing a focused docked pane
  republishes the active component and moves focus without disturbing hidden detached teardown.
  C3-5j keeps selected content selected when it moves to another group; C3-5k restores the source
  selection on undo. C3-5l publishes the active window/group through `ActiveWindowContext`; C3-5m
  adds them to the global action context for window-scoped commands. C3-5n adds a policy-aware
  Close Window command for detached/custom windows; C3-5o adds Hide Window, C3-5p their
  keyboard equivalents, C3-5q Next/Previous Window cycling, C3-5r the Window-menu window list,
  and C3-5t Close Other Windows.

Acceptance: float/redock preserves state; custom window hosts arbitrary content.

#### T3.5 — Focus and action context

- Active window → group → content.
- Selection/lookup preserved on move.
- Global `ActionContext` follows active window.

Acceptance: focus switching updates commands and shortcuts deterministically.

#### T3.6 — Minimize/maximize/slide

- Port current anchor/slide behavior to groups.
- Region capabilities drive allowed operations.
- Keyboard equivalents and persistence.

Acceptance: no regression in split/minimize/maximize scenarios.

### Phase 4 — Content, views and editor integration

#### T4.1 — Content model

- `Content`, `ContentFactory`, `ContentState`, `ContentKind`.
- Content requirements and lifecycle.
- `ContentManager` as generic manager/router.

Acceptance: view and editor content share one lifecycle.

#### T4.2 — View model

- Keep `ViewProvider`, `ViewManager`, `ViewSpec`, `ViewRegistry`, `ViewInfo`, `ViewKind`.
- Dynamic view instances and per-view state.
- Route views to `ViewArea`/`DockGroup`.

Acceptance: dynamic view restore and open/close work.

#### T4.3 — Editor integration

- `EditorDocument` becomes a `Content` capability.
- `EditorService` remains factory/registry.
- `EditorPreview`/`OpenSources`/`FileSelectionContext`/`FileTypes` remain as facades where useful.

Acceptance: code editor and non-code content coexist; no `FileObject` requirement in base content.

#### T4.4 — Sources and drop

- `ContentSource`, `SourceHandler`, `DropHandler`, `TransferSource`, `DropRequest`, `DropDecision`.
- File/URI/text/multi-file and internal content/node transfer.
- Area/group/content drop policies.

Acceptance: map/editor/explorer targets accept different sources; illegal drops explain why.

#### T4.5 — Dynamic content and persistence

- Create/recreate content from state.
- Missing content diagnostics.
- Content state versioning.

Acceptance: session restore with missing/unknown content is deterministic.

### Phase 5 — Nodes and scoped actions

#### T5.1 — Explorer model

- `NodeModel`, `ChildrenModel`, `ChildFactory`, `ExplorerContext`.
- Typed Lookup; no `Action[]`.

Acceptance: structure/navigator model works headlessly.

#### T5.2 — NodeView renderer

- Tree/list/tree-table/table.
- Custom cells, badges, icons, DnD, inline rename, multi-select, grouping/filter/sort, a11y.

Acceptance: one renderer serves all M0 explorer scenarios.

#### T5.3 — Scoped actions

- `ActionRegistry.resolve(id, Lookup)`.
- `ActionLayerReader.readForContext`.
- Remove editor-document-specific scoped provider methods.

Acceptance: right-click uses clicked node, not global selection.

#### T5.4 — Context menus

- `NodeContextMenuBuilder`.
- Layer refs with context/language/MIME filters.
- Remove `FileContextMenuContributor`/`ElementContextMenuContributor`.

Acceptance: navigator/structure context menus are declarative.

### Phase 6 — Theme, design, status and overlays

#### T6.1 — Theme API

- `Theme`, `ThemeManager`, `ThemeTokens`, `ThemeScope`, `HostTheme`.
- Mode + accent; typed tokens; scoped/embedded application.
- Remove public static `NbfxTheme`.

Acceptance: main/detached/dialog/popup/scoped content update live.

Landed in the theme-foundation slice: new `api.theme` 1.0 module with `Theme`, `ThemeManager`,
`ThemeTokens`, `ThemeScope`, `HostTheme`, `ThemePolicy`/`ThemePolicyProvider` and the moved
`ThemeMode`/`ThemeToken*` contracts; `platform.theme` 1.1 implements `DefaultThemeManager`
(observable active theme, theme/mode/accent selection, scene/window attachment, theme-neutral
parent scopes with live updates, explicit host-theme scopes, common control styles and FX-thread
enforcement) and typed CSS token snapshots over registered component defaults; built-in light/dark
accent overlays (`default`, `teal`, `purple`, `amber`, AA contrast tested across all bundled themes)
apply live through the existing engine. The embedded shell consumes a lookup-provided `HostTheme`
through an explicit root scope without touching the host scene, and custom theme resource
references resolve through the platform classloader. The legacy `NbfxTheme` static class remains an
internal engine facade and is no longer exported. The migration slice adds `ThemeManager.install`/
`dispose`/`isInstalled`, `attach(DialogPane)`, `attachIfInstalled` and `SCENE_THEME_PROPERTY`; shell
windows/dialogs attach through the manager, editor/output/popup/dialog components use the neutral
hooks, module dependencies expose only the `api.theme` contracts (with `platform.theme` as runtime
implementation), and `platform.theme` 1.2 removes its exported package from the API snapshot.
Product theme-policy wiring landed too: the standalone shell resolves `ThemePolicyProvider` by
`Product.themePolicyId()` and configures `ThemeManager` (missing providers fail; defaults seed a
fresh profile; existing selections survive selectable policies; fixed policies enforce defaults and
reject mutation; shipped accents constrain selection; menu items disable when fixed). The
registration slice adds `@ThemeRegistration`/`ThemeRegistrations` in `api.theme` 1.1 and
`LayerPaths.THEMES` in `api.layer` 1.13: the processor writes `NbFx/Themes/<id>` metadata and the
internal `ThemeRegistry` resolves class-relative stylesheets with cache invalidation, skipping
invalid, `template`, bundled-colliding and unresolvable entries with warnings. Registered themes
have concrete modes, display names, token snapshots, live scene application, scopes and product
policy support, with `nbfx-themes` overlays keeping registered metadata. The live theme matrix
landed through integration tests for the main shell scene, detached windows (including hidden
updates), shell dialogs, completion popups and scopes, with embedded counterparts verified
theme-neutral. The completion popup footer measurement scene no longer joins the live theme's
tracked scenes. The default design system landed in T6.2; scoped status hosts landed in T6.3; overlays/HUD
landed in T6.4, completing the T6 slices.

#### T6.2 — Default design system

- `platform.design` controls/cards/drawers/tables/trees/dialogs/notifications/density/a11y.
- Default shell and NodeView use it.
- Product restyle without `!important`.

Acceptance: default shell usable; custom shell needs no platform control imports.

Landed: T0 `platform.design` (friend-only for `platform.theme`/`platform.shell`/`platform.nodes`;
no public package/spec version) owns the neutral `design.css` stylesheet moved from
`platform.theme/impl/controls.css` plus the `DesignSystem` kit (card, drawer, notification,
empty state, typography, density, spacing, icon/focus/surface classes, accessibility helper and
constants). `platform.theme` applies `DesignSystem.stylesheets()` to themes and scopes; the default
shell scene carries it and `PropertySheet` adds `nbfx-property-sheet`. Tests verify every kit class
without `!important`/raw palette colours, factory structure/accessibility/density, live
light/dark theme changes, explicit scope styling, and a product sheet restyling `.nbfx-card`
directly. NodeView consumption follows CJAP-4; dialogs/notifications/overlays consume the kit as
those services land. The neutral control stylesheet is replaceable through product layering or a
custom shell; no platform control internals are imported by products.

#### T6.3 — Status scopes

- `StatusScope.WINDOW/AREA/GROUP/CONTENT`.
- Scoped `StatusElement` registration.
- Multiple status hosts.

Acceptance: window and content-local status bars coexist.

Landed: `api.status` 1.3 adds `StatusScope` and `StatusHost` (scope plus atomic target),
`@StatusRegistration.scope()/target()` metadata (generated into the layer), `StatusElementSpec`
scope/target, `StatusElement.init(StatusHost, Lookup)`, and `StatusElementRegistry.discover(StatusHost)`/
`load(StatusHost, ...)`; existing window/default overloads remain compatible and malformed
scope/target metadata is skipped with a warning. `platform.status.StatusBar` accepts a
`StatusHost`/host lookup, adds `status-bar-<scope>` styling and accessible naming, and the default
shell/legacy chrome use the active chrome profile id as their `WINDOW` target. The default
`StatusMessageElement` stays window-only and resolves its service from the host lookup, removing
its listener on dispose. Tests cover layer scope/target parsing/skipping, host matching and
initialization, processor validation/output, window/content bar coexistence, the started shell
main-profile bar, and message-element lookup/disposal. Outside the shell friend boundary, local
hosts use the public registry plus element nodes; `platform.status` remains the T0 renderer.

#### T6.4 — Overlay/HUD

- `OverlaySpec`, `OverlayAnchor`, `OverlayInputMode`, `OverlayHost`; add `ShellFrame.overlays()`.
- Content/area/window overlays; distinguish shell overlay slot, dockable overlay presentation and
  anchored HUD layers.
- Normative input/focus rules and anchor lifecycle across move/float/redock.
- Scoped theme/focus/input.

Acceptance: HUD does not steal map drag; palette overlay works.

Landed: `api.content` 1.7 adds `OverlayId`, `OverlayAnchor`, `OverlayInputMode`, `OverlaySpec`,
`OverlayHost` (`NONE` no-op) and optional `OverlayContent`; specs reject focusable non-interactive
overlays and ids use the namespaced form. `api.shell` 1.32 adds `ShellFrame.overlays()` with a
compatible `NONE` default; the runtime publishes the window host in shell context. `platform.shell`
`DefaultOverlayHost` layers nodes by layer/insertion, enforces anchor/duplicate/parented/off-FX
rules, makes PASS_THROUGH/HUD subtrees mouse-transparent and non-focusable, and publishes/restores
an interactive overlay's lookup and focus through `ActiveComponentContext` on focus/dismissal.
`DefaultShellRegionHost` mounts the host in the single OVERLAY region slot; `DefaultShellFrame`
returns it and clears it on close; custom frames receive the runtime host from context lookup.
Tests cover validation, HUD/pass-through map-drag safety, ordering/visibility, interactive
lookup/focus restoration, shell overlay slot mounting and the started shell/API-only frame.
Content/area/group owners expose anchor-bound hosts through `OverlayContent`; integrating those
with dynamic content/dock hosts follows CJAP-4/5.

### Phase 7 — Services, extensions and build

#### T7.1 — Workspace/settings/diagnostics

- `Workspace`, `WorkspaceService`, `Settings`, `Diagnostic`, `DiagnosticsService`.
- Open/close/recent/reload/watch/trust/state.
- Bounded event/source-health log.

Acceptance: product workspace and diagnostics work without IDE modules.

#### T7.2 — Contributions and plugin lifecycle

- `Contribution`, `ContributionOwner`, `ContributionRegistry` in `api.plugins`.
- Ownership/invalidation/close.
- ServiceLoader bridge and NBM policy.

Acceptance: plugin unload leaves no ghost chrome/content/actions.

#### T7.3 — NBM composition and downstream build

- `nbfx.extra.clusters`, fragments, downstream template.
- NBM wrapper generator.
- Cluster/kit validation; no feature packs.

Acceptance: a product cluster builds without post-processing.

#### T7.4 — Product packaging

- Product metadata drives runtime identity and jpackage/jlink metadata.
- Icons, associations, About, update channel.
- Platform BOM/POMs/update-center layout.

Acceptance: packaged product has correct identity and starts.

### Phase 8 — Migration, conformance and freeze

#### T8.1 — Migrate nbfx consumers

- IDE, Java and platform consumers move to the new APIs.
- No temporary public adapters.

Acceptance: full build/test green on new APIs.

#### T8.2 — Delete old APIs

- Delete `ShellBranding`, `ShellChromeProvider`, `WindowPane*`, `ViewLocation`, old window/layout
  state APIs, public `Docking`/`AppState`/`SessionRestorer`, internal legacy theme facade, duplicate
  `view` package and editor-specific context contributors.

Acceptance: old symbols are absent; API snapshot reflects target only.

#### T8.3 — Reference product

- Product-native shell/layout/theme/design.
- One content/action/source/status/workspace.
- No T0 imports.

Acceptance: reference product hides platform feel.

#### T8.4 — Four usage scenarios

- Live-data cockpit.
- Architecture/knowledge workbench.
- Document editor/vault.
- Geospatial/EO workbench.

Acceptance: all pass on platform-only distribution.

#### T8.5 — UX/a11y/performance and freeze

- Keyboard/focus/a11y/RTL/contrast/reduced motion.
- Startup/theme/render/leak budgets.
- Final `arch.xml`/`apichanges`/sigtest and reference docs.

Acceptance: CJAP API set frozen for release.

## 6. PR slicing

| PR | Scope | Depends on |
|---|---|---|
| C0-1 | #104 alignment ADR + target module map | — |
| C0-2 | module skeleton only; no API snapshot reset | C0-1 |
| C1-1 | ids + `ViewArea`/`DockGroupSpec`/`LayoutSpec` | C0-2 |
| C1-2 | builder/XML/annotations/validation | C1-1 |
| C1-3 | persistence model + migration fixture | C1-1, C4-1 |
| C2-1 | `Product` + metadata | C0-2 |
| C2-2 | shell-region layer/registry/defaults | C1-1, C2-1 |
| C2-3 | shell contributions/lifecycle | C2-2 |
| C2-4 | action registration/reference reuse | C2-3 |
| C2-5 | `ShellProvider`/`ShellFrame`/region host | C2-2, C2-4 |
| C2-6 | window chrome profiles | C2-5 |
| C2-7 | embedded shell mode | C2-5 |
| C3-1 | `DockRuntime` + tabbed/single hosts | C1-2 |
| C3-2 | `WindowManager` transfer/split/float | C3-1 |
| C3-3 | multi-window + profiles + persistence | C2-6, C3-2 |
| C3-4 | focus/minimize/maximize/slide | C3-2 |
| C4-1 | `Content`/`ContentManager` | C3-1 |
| C4-2 | views/dynamic views/editor integration | C4-1 |
| C4-3 | sources/drop/transfer | C4-1 |
| C5-1 | node model + NodeView | C4-1 |
| C5-2 | scoped actions/context menus | C5-1, C2-4 |
| C6-1 | theme API/scopes/tokens | C2-4 |
| C6-2 | design system/status/overlay | C6-1, C5-1 |
| C7-1 | workspace/settings/diagnostics | C4-1 |
| C7-2 | contributions/plugin lifecycle | C2-2, C7-1 |
| C7-3 | downstream build/NBM composition/packaging | C2-1, C7-2 |
| C8-1 | consumer migration + old API deletion | C3–C7 |
| C8-2 | reference product + scenarios | C8-1 |
| C8-3 | UX/a11y/perf/freeze | C8-2 |

## 6.1 Review resolutions carried into implementation

- `api.layout` is M-tier and contains no JavaFX, executable policy, theme or content dependency.
- `DockPolicySpec` is immutable data; executable `DockPolicy` lives in `api.docking`.
- `WindowStateStore` owns `SessionState`; `ContentStateStore` owns only content payloads.
- `WindowManager` uses `ContentId`/`DockGroupId`; `ShellWindow` exposes `WindowManager`/
  `WindowSystem`, not `mainPane` or T0 `DockRuntime`.
- Custom shells receive `ShellRegionHost` and `OverlayHost` from context lookup; dockable custom
  shells must mount `DOCK` and custom frames returning overlays mount the runtime OVERLAY region.
- Overlay modes, multiwindow close policy, focus precedence and drop routing are normative before runtime
  API freeze.
- Existing `DockArea` interaction behavior is adapted, not rewritten.
- API snapshot resets happen with domain deletion, not in the skeleton PR.

## 7. Test matrix

| Area | Required tests |
|---|---|
| Layout model | builder/XML equality, validation, property/fuzz, normalization |
| Layer | `.instance`/`.ref`/`.dynamic`, ordering, shadow/include, invalidation |
| Shell regions | default/custom regions, contributions, profiles, ownership |
| Actions | one registration/multiple refs, scoped enablement, context filters |
| Docking | split/move/float/redock/minimize/maximize, undo, keyboard |
| Windows | MAIN/FLOATING/CUSTOM, geometry, focus, close, persistence |
| Content | stable node, create/recreate, state, missing content |
| Views/editor | dynamic views, editor adapter, preview/open sources |
| Sources/drop | file/URI/text/multi-file, policy rejection, copy/move/link |
| Nodes | lazy children, custom cells, DnD/rename/multi-select/a11y |
| Theme | mode/accent, scoped/embedded, typed tokens, detached/dialog/popup |
| Design | default shell usable, product restyle, no `!important`, a11y |
| Status | window/area/group/content scopes |
| Overlay | pass-through/HUD/interactive input, focus, theme |
| Extensions | unload/invalidation, ServiceLoader failure containment |
| Persistence | old migration, corrupt/missing content/window/monitor |
| Performance | startup, theme switch, content repaint, render budget, leaks |

## 8. Cut line

Cut in this order:

1. individual usage-scenario fixtures;
2. extra presentations beyond tabbed/single/canvas/overlay;
3. multi-monitor polish;
4. extra design-system components.

Do not cut:

- target model/API reset;
- product/shell/layout/dock/content/theme contracts;
- declarative shell regions/action reuse;
- NBM-only composition;
- reference product;
- no-T0/no-platform-feel acceptance.

## 9. Definition of done

- #104 model implemented with nbfx naming.
- Product-owned layout and shell.
- Declarative shell regions/profiles/contributions/action refs.
- One action registry; actions reusable across all surfaces.
- MAIN/FLOATING/CUSTOM windows with per-window chrome.
- Generic content/views/editor integration.
- Node model/renderer and scoped context menus.
- Theme/brand/design system with scoped/embedded support.
- Sources/drop/overlay/status contracts.
- NBM modules/clusters/kits only; no feature packs.
- Old APIs deleted; consumers migrated.
- Reference product and four scenarios pass on platform-only distribution.
- No T0/DataObject imports in product/API modules.
- All guards, tests, a11y and performance gates green.

## 10. First tasks

1. C0-1: write the #104 alignment ADR and finalize the target naming map.
2. C0-2: create module skeleton only; defer API snapshot resets to domain deletion PRs.
3. C1-1: implement ids, `ViewArea`, `DockGroupSpec`, `LayoutSpec`.
4. C1-2: implement builder/XML/annotations/validation with headless tests.
