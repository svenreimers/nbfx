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
# nbfx — the plan

**One document. One plan.** Everything else under `docs/plan/archive/` is historical research kept for
evidence; it is not the plan and is not maintained.

This plan is written so that a new contributor can (1) understand the architecture, (2) know the naming and
API rules, (3) find the module they need to touch, and (4) pick the next step. When this document and a
module disagree, the document wins until it is changed here.

---

## 1. What nbfx is

nbfx has **two deliverables** — the IDE and the platform — and the platform deliverable is named
**CJAP** (Complete JavaFX Application Platform). CJAP is not a product or a separate delivery: it is the
platform delivery, with a better name and a product-facing surface for downstream products.

**The IDE is the primary deliverable.** It is a pure-JavaFX IDE built on the NetBeans runtime:

- a JavaFX **application shell** owns the window, docking, menus, views and dialogs;
- nbfx provides JavaFX replacements for every **user-facing** service of the NetBeans platform, IDE and
  Java clusters;
- the NetBeans **headless engines** are reused as-is (project model, parsing/indexing, `java.source`,
  build/execution primitives, debugger, profiler, VCS, templates, autoupdate) — "as-is" means **per the
  matrix in [Appendix D](appendix/D-bridge-and-retirement-matrix.md)**: reuse / bridge / replace / drop, one
  row per upstream module, with owners and milestones;
- **the FX shell renders no Swing**; upstream Swing modules still load until the retirement-matrix rows land
  ([Appendix D.4](appendix/D-bridge-and-retirement-matrix.md)) — `openide.nodes` is enabled and initialized via
  `core.ui` and `DataObject` today ([D.2.1](appendix/D-bridge-and-retirement-matrix.md));
- a **published plugin API** lets third parties build NBMs on nbfx.

**The platform is the secondary deliverable.** Its application framework is the **AppShell**: the JavaFX
application platform on which the IDE is built. The AppShell is not just `platform.shell` (the composition
root); it is the
platform's whole application framework — window system and docking, actions and action context, keymap,
menus/toolbars, status, options/settings, wizards, nodes/explorer and property sheet, dialogs/notifications,
progress, output, execution, terminal, quick search, theme, credentials, favorites, templates and the
launcher. Its service inventory is §6.6.

**The platform deliverable is called CJAP** (Complete JavaFX Application Platform). CJAP is not a separate
specification, runtime or product: it is the name of the nbfx platform deliverable when it is ready to host
real JavaFX products. Its APIs are nbfx APIs, shipped in nbfx modules and releases. A standalone CJAP
specification may exist later; it is not the target of this plan.

CJAP adds the missing product-facing surface to the AppShell: a product descriptor (identity, icons, version,
About, packaging), a product-owned layout, a replaceable shell/frame, a layered theme and default design
system, generic content/documents/sources, window/tab persistence, an NBM module/cluster/kit composition
model, and a build/distribution path. Downstream products can use the whole AppShell, a custom shell with
the platform runtime, individual services, or an embedded subset. They may be assembled as NBM products,
embedded applications, or classpath applications with their own shell. A downstream product adds its own
cluster; that cluster is not part of the CJAP platform delivery.

**Composition for CJAP is NBM modules, clusters and kit modules.** There is no CJAP-level feature-pack
manifest or second dependency graph in M0; a future pack layer is explicitly deferred.

The IDE is the AppShell's **primary consumer and completeness proof**. A platform feature the IDE does not
need is not thereby forbidden, but the IDE's needs decide priority. The platform delivery has its own
acceptance scenarios (§10.5) that exercise non-IDE, product-native usage.

**Non-goals.** Web/JS/JavaEE/PHP/C++ languages, the Swing form editor, WebStart/JNLP execution, Java ME,
`native-image`, JavaHelp topics, database/server tooling. These are **product** non-goals: the architecture is
validated against a second language by the soundness spikes of [Appendix I](appendix/I-language-soundness.md)
— a non-goal is not a licence for a hole.

## 2. Deliverables, clusters and dependency rules

**Deliverables are cluster combinations, not modules or assembly tiers:**

```
platform deliverable   nbfx-libs + nbfx-platform   (named CJAP)
IDE deliverable        platform + nbfx-ide + nbfx-java
                       (+ nbfx-javafx when its first module lands)
```

A downstream product adds its own cluster, descriptor, layout/theme resources and optional NBM kit modules;
that product cluster is not part of the CJAP platform delivery. Modules and clusters remain the source of
truth; there is no parallel composition format.

```
clusters (build order, dependencies downward only):

  nbfx-libs      bundled external libraries            (jline, async-profiler, javafx, jgit, jacoco, jna)
      │
  nbfx-platform  AppShell + platform services + APIs    org.netbeans.modules.nbfx.platform.*
      │
  nbfx-ide       IDE building blocks + IDE APIs         org.netbeans.modules.nbfx.ide.*
      │
  nbfx-java      Java/JVM usage + Java APIs             org.netbeans.modules.nbfx.java.*
  nbfx-javafx    JavaFX usage + JavaFX APIs             org.netbeans.modules.nbfx.javafx.*
```

**There is no `nbfx-api` cluster.** An API is a module tier, not a cluster: each API module lives in the
cluster that owns its domain. `refactor/api-clusters` has dissolved the transitional `nbfx-api` cluster
(W1.7, §11); the placement is §6.6.

**Rules.**

1. **Downward only (nbfx edges).** `javafx`/`java` → `ide` → `platform` → `libs`. No upward edges, no
   cycles. Siblings are allowed only in the declared order `java` → `javafx`. **Upstream reuse edges** (an
   nbfx module depending on a NetBeans module) are not layer edges; they are allowlisted separately with a
   justification (Appendix A). Enforced by the module-graph guard.
2. **The platform must not depend on the IDE.** No `nbfx-platform` module may depend on `nbfx-ide`,
   `nbfx-java` or `nbfx-javafx`. This is the AppShell boundary; `check-appshell` enforces it.
3. **Services do not depend on the shell.** `platform.shell` composes the platform services; it does not own
   them. Downstream may use the shell, only the services, or another composition.
4. **No split packages.** A package has exactly one owning module.
5. **Models are toolkit-free.** Any module that a headless engine or a plugin backend uses contains no
   `javafx.*`, no `javax.swing`/`java.awt`, no legacy NetBeans UI.
6. **The UI toolkit lives in implementations**, never in an API type name.
7. **State the tree.** A claim in this plan refers to `main`; local branches are named explicitly.
8. **One semantic boundary per language.** The Java semantic layer (`java.*`) is the only place that may
   import `org.netbeans.api.java.source`/`org.netbeans.libs.javacapi`; every other layer consumes the
   toolkit-free seams (`api.editor.EditorDocument`, `api.editor.OpenSources`, `api.language.ElementRef`). See
   [Appendix B](appendix/B-java-source-isolation.md).
9. **The toolkit policy is Appendix A.** Allowed/forbidden types per tier, the exemption register and the
   guard mechanism live in [Appendix A](appendix/A-toolkit-policy.md); §9 states the guard, Appendix A
   states the rule.
10. **Test edges are not layer edges.** `<test-dependency>` may point upward — the W0 scenario in `nbfx-ide`
    needs the Java project type from `nbfx-java` — but it must never be a run dependency, and the test artefact
    is not shipped. The graph guard distinguishes test edges.
11. **Downstream product clusters are platform-only.** A product cluster depends on `nbfx-platform`/
    `nbfx-libs` and its own modules, never on `nbfx-ide`/`nbfx-java`/`nbfx-javafx`. It is not a CJAP
    deliverable; CJAP is the platform deliverable it consumes.
12. **NBM is the composition source.** Modules, clusters and kit modules define the application; there is no
    CJAP feature-pack manifest, pack registry, pack installer or parallel dependency graph in M0.
13. **nbfx UI does not depend on `DataObject`.** `openide.loaders` may remain in the platform distribution
    for NBM/core compatibility, but no nbfx API or UI module imports it; a loader-free distribution is a
    separate project.

## 3. Naming conventions

### 3.1 Modules

```
org.netbeans.modules.nbfx.api.<capability>            published/shared API        (cluster of its domain)
org.netbeans.modules.nbfx.platform.<capability>       AppShell/platform impl      (cluster nbfx-platform)
org.netbeans.modules.nbfx.ide.<capability>            IDE implementation          (cluster nbfx-ide)
org.netbeans.modules.nbfx.java.<capability>           Java/JVM usage              (cluster nbfx-java)
org.netbeans.modules.nbfx.javafx.<capability>         JavaFX usage                (cluster nbfx-javafx)
org.netbeans.libs.nbfx.<library>                      bundled external library    (cluster nbfx-libs)
```

- An **API module** lives in the cluster of its domain (§6.6), not in a shared API cluster. The API tier is
  module metadata; the cluster is the deliverable/domain boundary.
- Module code names are `org.netbeans.modules.nbfx.<module>`; module directories are `nbfx.<module>`.
  **Package == module code-name** no longer holds: API packages are `org.netbeans.api.nbfx.*`, SPI packages
  are `org.netbeans.spi.nbfx.*`, and implementation packages are `org.netbeans.modules.nbfx.*`. A
  domain-specific API may add the domain segment, for example `org.netbeans.api.nbfx.java.elements`; it
  still follows the `org.netbeans.api.nbfx.*` root. Library directories use `libs.nbfx.<library>` because
  `nbbuild` derives the directory from the `org.netbeans.libs.*` code name.
- A module that must expose a model to headless code but a UI elsewhere is split:
  `…ide.<capability>` (UI) + `…api.<capability>` (model). A module never mixes a public model with FX UI.
- `<capability>` is a noun: `actions`, `views`, `status`, `dialogs`, `options`, `settings`, `progress`,
  `output`, `execution`, `terminal`, `language`, `nodes`, `property`, `project`, `build`, `editor`, `wizard`,
  `templates`, `search`, `debug`, `profile`, `tests`, `vcs`, `diff`, `tasklist`, `plugins`, `shell`,
  `workbench`.

### 3.2 Types

| Kind | Rule | Examples |
|---|---|---|
| SPI/API type | capability noun, no toolkit | `OptionsPanelController`, `Wizard`, `WizardPanel`, `ViewProvider`, `PropertyEditor`, `ProjectModel`, `NodeModel`, `Settings`, `Dialogs`, `TerminalSession` |
| Registration annotation | `@<Capability>Registration` | `@ViewRegistration`, `@ActionRegistration`, `@OptionsRegistration`, `@ProjectTypeRegistration` |
| Implementation type | may carry the toolkit **and must be non-public** in API packages | `FxOptionsWindow` in `…platform.options` (private/package-private) |
| Service | registered via `@ServiceProvider(service = X.class)` for singletons; via layer annotations for contributions | `Dialogs`, `Settings`, `ActionRegistry`, `FxOptions` |
| Ids | one vocabulary per domain, `@since`-tagged | `ActionIds`, `TemplateIds`, `EditorCommands` |

**Forbidden in public API:** `Fx*`/`Sw*` names, `*Impl` names, `Object`-typed factories,
`Map`-parameters with string keys. The only permitted shared constant class is `LayerPaths` (§3.3).
The current tree has **4 public `Fx*` types**, all implementation types in non-exported packages
(`nbfx.progress`/`platform.actions`, where C.1 allows the prefix — [`figures.md`](figures.md)); the annotations,
`api.*` and implementation renames have landed, `LayerPaths` lives in `api.layer`, and `check-naming` is green.
The writer/reader contract test landed in PR #33 and was split per owning module in #63.

### 3.3 Layer paths

Layer folder names are a **contract**, not an implementation detail: the writer (annotation processor) and
the reader (the shell) must query the same folder. The module `nbfx.api.layer` (target cluster `nbfx-platform`,
tier T1) now owns `LayerPaths`; every processor writes through it and every registry reads through it. The writer/reader agreement is asserted by
**per-module processor tests**, each of which builds a layer from a sample annotated class and checks
its emitted folders against `LayerPaths`. "Private constant per reader" is rejected: no test can compare two privates, so a typo becomes a
silent runtime no-op. See [Appendix C](appendix/C-naming-and-rename-table.md) §C.3.

## 4. API tiers and governance

| Tier | Who consumes it | Toolkit | Promise |
|---|---|---|---|
| **T0** implementation | its own module, plus named friends | any | none; publishes nothing (friend packages only, named and dated) |
| **T1** shared API | other nbfx layers | documented per package | internal compatibility only |
| **T2-FX** published plugin API | third-party NBMs | **JavaFX allowed** (`Node`, `ObservableValue`, `KeyCombination`) | additive compatibility, version range, docs, signature tests, deprecation |
| **M** model/backend API | nbfx layers, plugin backends | **toolkit-free** | as T2, no toolkit types |
| **L** library | nbfx | bundled library | licence/notice; allowlisted in the guard |

**The tier is module metadata, not a cluster.** Each nbfx module records its tier in
`nbproject/nbfx-policy.properties` (`tier=T0|T1|T2-FX|M`); W2a adds the file to every module and the guard
reads it instead of the module name or the cluster. `L` is the library tier for `libs.nbfx.*` modules and is
not written in `nbfx-policy.properties`. T1/T2-FX/M modules live in the cluster of their domain
(§6.6). An API module may depend only on other API modules in the same or a lower cluster, on `nbfx-libs`, and
on allowlisted upstream APIs; it may not depend on an implementation module (`check-api-isolation`, §9).

**T0 publishes nothing.** A T0 module keeps its implementation packages unexported. When another nbfx module
needs one of them, the package is exported as a **friend package** to that named module, with an owner and a
removal milestone. Friend packages are internal compatibility only; they are not part of the plugin contract
and cannot be used by a third-party NBM. A package shared beyond a named friend is promoted to T1/T2-FX/M
deliberately. T0 modules carry no specification version, `arch.xml` or `apichanges.xml`; a module that becomes T0
drops its spec version when its last public package is removed, and its friend consumers use implementation
dependencies.

**Governance per T1/T2-FX/M module:** explicit `<public-packages>` (one package per capability, never
`<subpackages>`), `arch.xml` `<api>` entries, `apichanges.xml` on every change, `@since` on new elements,
a signature test, and a **starting specification version of 1.0** with the bump rule: additive → 1.1,
incompatible → 2.0. The guard checks that a dependant's `<specification-version>` exists. The
signature-test harness is the NetBeans `sigtest` support in `nbbuild`; name the target per module.

**Contract completeness is the gate (M0).** A module is *landed* only when the contract it promises exists in
its exported API/SPI packages, its consumers import only API/SPI, and a downstream fixture can implement the
extension point using the plugin allowlist. A directory, an annotation and a processor are not a contract:
the type a plugin implements must live in the API/SPI module, never in a T0 module. Modules whose contract is
still being completed stay `devel` and are exempt from sigtest, with a named removal milestone; they are not
listed as landed in §6.1 or §18. The API reality in §6.1.1 records the current gap.

**Why the API split existed (W1, landed).** `nbfx.api`/`nbfx.annotations` exported their whole subtree, so
every class was public API and `arch.xml` had no `<api>` entries. W1 replaced subtree exports with explicit
packages plus `arch.xml` entries; `check-api` asserts *exported set ⊆ arch set*. The split was a **module
move**, not a contract extraction: the API modules exist, but several of them still hold only annotations or
utilities while the SPI a consumer implements remains in a T0 module. W2a completes those contracts before W2b
signs them.

**Plugin contract.** A plugin may use: the registration annotations, the T2-FX/M API modules of the
extension points it implements, the platform core (`org.openide.util`, `org.openide.filesystems`,
`org.openide.util.lookup`), plus `org.openide.loaders` **API only** (`DataObject`/`DataFolder`, never
`DataNode`) and `org.netbeans.api.project` up to `Project` — the full allowlist is
[Appendix E.6](appendix/E-contracts.md); note that using `DataObject` also initializes `openide.nodes`
([D.2.1](appendix/D-bridge-and-retirement-matrix.md)). It may not use: T0 modules, layer paths (`LayerPaths`), `*Impl`
classes, view layouts, theme CSS classes. A `Node`-returning API documents ownership (new node per call; the
shell owns what a view hands over) and the shell sets an `AccessibleRole` where the plugin does not. Menu
contributions are FX `MenuItem`s.

**Trust (proposed until shipped).** NBM JAR signature verification with a system/pinned trust anchor, HTTPS
update centers, pinned SHA-256 for bundled native artifacts, install-time capability display.

## 5. Architecture of the UI layer

1. **One model, many views.** `api.nodes` (M) defines the node/children/property model and the
   explorer context; the platform provides the FX views (tree, tree-table, table, list) and the property
   sheet. The navigator, structure view, breakpoints, test results, variables and task list all render
   through it. Explorer-like panels use it; popups/overlays (completion, breadcrumbs) keep their private
   list models. The inventory and the migration order are in
   [Appendix F](appendix/F-node-and-view-migration.md) (25 view files, ≥5 item models today).
2. **Model-first panels, concrete FX factories.** Component-producing SPIs are **concrete and FX-typed**
   (`OptionsPanelFactory` returning `javafx.scene.Node`), because there is exactly one front end; the
   portability lives in the toolkit-free model (`PanelModel`, `FieldModel`, `Validator`), which a future
   front end binds. The `OptionsPanelFactory<C>`/`WizardUi<C>`/`ViewFactory<C>` generics are removed: NetBeans
   `Lookup` cannot resolve a parameterised type, so the plan forbade the only mechanism it needed. See
   [Appendix E.7](appendix/E-contracts.md).
3. **Model-first panels.** A panel that is only fields/validation is a `PanelModel` (ordered `FieldModel`s
   with a `PropertyEditorRef`, actions as command ids, a validator) rendered by the property sheet — no
   component factory at all. Use the factory only for genuinely custom visualisations.
4. **Uniform async.** Analysis, usages, hints, refactoring preview, output, execution, VCS and profiler all
   run as cancellable jobs with progress; the FX thread never blocks. One job/task model drives the status
   line and the all-tasks popup.
5. **One notification surface.** `api.dialogs`: dialogs with roles, notification line, toasts,
   "show again" keys, exception reporting.
6. **One settings layer.** `api.settings` (M) is a typed facade over `NbPreferences`; panels bind through a
   UI adapter; keys are a documented, stable convention (`nbfx.<capability>.<key>`).
7. **One search surface.** `api.search` (quick search/command palette) + providers; find-in-projects,
   find-usages and Go-to are providers over the same index.
8. **One theme.** Semantic token CSS for every FX surface, light/dark, brandable (doc: theming section in
   the archived research).
9. **One Java semantic boundary.** `java.source`/`libs.javacapi` are confined to the Java layer behind one
   bridge (`java.model`) and the toolkit-free seams; the editor core, the generic usages engine and the
   platform never import them. The editor's text model is the FX rich-text model, and the semantic layer
   deals in character offsets — never in a Swing `Document`. See
   [Appendix B](appendix/B-java-source-isolation.md).
10. **Every SPI states its thread; every subscription is owned and disposed; every published view is
    accessible.** The thread rule per SPI, the disposal/ownership rules (a `subscribe` returns a resource),
    the leak test and the a11y requirement are normative in
    [Appendix E](appendix/E-contracts.md) §§E.1–E.3.
11. **One language registry.** `api.language` (M) is the only place a language is registered (`LanguageId`,
    `LanguageRegistration`, `Languages`); every provider SPI is scoped by `LanguageId`, and syntax decoration
    is a provider, not a `switch` in the core. See [Appendix I](appendix/I-language-soundness.md).
12. **The AppShell is the platform deliverable's application framework.** `platform.shell` is its
    composition root; the AppShell also includes the platform services of §6.6 — actions and **action
    context**, options/settings, wizards,
    nodes/explorer and property sheet, dialogs, progress, output, execution, terminal, quick search, theme,
    credentials, favorites, templates and the launcher. The IDE contributes through `ide.workbench`.
    The default `ShellApplication` must itself provide the generic chrome — menu bar, tool bars, status bar,
    application menu, branding/title and window environment — from registrations; a downstream product must
    not need to subclass the shell just to get standard chrome. Downstream may use the whole AppShell, individual
    services, or another composition.
13. **Action context is a platform service.** The global context, active component, focus scope, enablement
    and keymap dispatch live in `platform.actions`/`platform.shell`. Project and editor contexts are IDE
    contributions; no platform service imports project types.
14. **The product owns the layout.** The CJAP layout model is `LayoutSpec` (regions, groups, slots, splits),
    authored with a builder, simple annotations and layer XML. The platform ships neutral defaults and region
    types; the IDE/product supplies its own layout. No framework action assumes `navigator`/`editor`/`output`
    ids.
15. **The product owns the visible shell.** `ShellProvider`/`ShellFrame` replace the default shell at the
    composition root; `ShellContribution` slots extend the default shell. A product may use the platform
    runtime with a completely custom frame, or services-only with its own layout. The platform never requires
    a particular visual design.
16. **Theme, brand and design system are three layers.** A theme (mode + accent) is user-selectable; product
    brand/style persists across themes; the neutral default design system supplies controls/cards/drawers/
    dialogs and is replaceable. Typed `ThemeTokens` and scoped `ThemeScope` serve Canvas/3D/HUD and embedded
    content; `NbfxTheme` is implementation, not public API.
17. **Content is generic; documents are a capability.** `Content`/`ContentFactory`/`ContentState` own a stable
    node and lifecycle. `Document`/`EditorProvider` add file/text/editor capabilities. Sources, drops, dynamic
    views, overlays and background tasks are platform services. Content nodes survive moves, theme changes and
    float/redock without recreation.
18. **CJAP is accepted by product scenarios, not by the IDE alone.** The M0 scenario set (§10.5) covers a
    live-data cockpit, an architecture/knowledge workbench, a document editor and a geospatial/EO workbench.
    Each is named by its usage, not by a downstream project.

## 6. Module catalogue

### 6.1 API modules — published/shared APIs

The table is the API **catalogue**, not a cluster: each module lives in its domain cluster (§6.6). The
`nbfx-api` cluster is dissolved by `refactor/api-clusters` (W1.7, landed). The catalogue is the **target**;
§6.1.1 is the current contract baseline. A `partial` row means the module exists but the type a consumer or
plugin implements is not yet in its API/SPI packages.

| Module | Tier | State | Contents |
|---|---|---|---|
| `api.actions` | T2-FX | **landed; CJAP-2 references landed** | `Command`, `CommandsProvider`, `ActionRegistry`, `KeyMap`, `ActionContext`, `@ActionRegistration`, `@ActionReference(s)`, generic `ActionIds` (IDE ids live in `ide.workbench.IdeActionIds`); CJAP-2 adds reusable context/profile references and profile-only surface reads (#248) |
| `api.views` | T2-FX | **landed (1.9); CJAP-5 extends** | `ViewProvider`, `ViewManager`, `ViewSpec`, `ViewRegistry`, `ViewAreaRegistry`, `FileSelectionContext`, `ViewArea`, `DockLocation`, `ViewKind`, `PaneKind`, `@ViewRegistration`, `@AreaRegistration`, `@MenuRegistration(s)`, `@ToolbarRegistration(s)`, plus the CJAP `ViewContent`/profile-aware surfaces landed in #248–#252; dynamic views, tab/group metadata and per-view state remain follow-up |
| `api.status` | T2-FX | **landed (1.3; scoped hosts)** | `StatusElement` (host-aware `init`), `StatusElementSpec` (scope/target), `StatusElementEntry`, `StatusElementRegistry` (`discover`/`load` for `StatusHost`), `StatusAlignment`, `StatusScope`, `StatusHost`, `StatusMessageService`, `@StatusRegistration` (scope/target); `platform.status` is the T0 renderer |
| `api.shell` | T2-FX | **landed; CJAP-2/CJAP-3/CJAP-5 windows landed** | `ShellWindow`, `WindowManager`, `PaneRole`, `ShellContext`, `ShellCommandResolver`, `ShellIconProvider`, `ShellWindowProvider`, `@OnUiReady`, window-environment capabilities, shutdown, and the window-system/session contracts; CJAP adds `ShellProvider`/`ShellFrame` (including `overlays()` in 1.32), `ShellContribution`/registry, `ShellProfileSpec`/registry/resolver, `ChromeProfilePolicyProvider`, `ShellRegionHost`, `WindowKind`/`WindowDecoration`/`WindowOptions`, `WindowContent`/`WindowContentState`/`DockWindow`, `WindowClosePolicy`, `SessionState`/`SessionWindowState`, `ActiveWindowContext` (#248–#252), embedded composition (`ShellEmbedding`, `ShellEmbeddingProvider`) in 1.31. Docking request/policy types moved to `api.docking` in 1.29; `ShellContext.product()` added in 1.30. Legacy `ShellBranding`, `ShellChromeProvider` and `WindowPane*` remain compatibility adapters until C8 |
| `api.product` | M | **landed — CJAP-2** | `Product`, `ProductProvider`, `ProductIdentity`, `ProductIcons`, `ProductStyle`, `DesktopAssociation`, `AboutInfo`; immutable metadata, string policy ids and exactly-one provider discovery; no feature-pack API |
| `api.layout` | M | **landed — CJAP-1/CJAP-2** | `PaneRole`, `ViewAreaKind`, `ViewArea`, `DockGroupId`, `SlotId`, `PresentationId`, `DockGroupSpec`, `LayoutSpec`, `LayoutNode`, builder, XML reader/writer, registration/discovery, validation and normalization; `platform.shell` selects the neutral/product layout from `LayoutRegistry` into `WindowComposition` with legacy fallback; persistence follows CJAP-3 |
| `api.content` | T2-FX | **partial — CJAP-4 foundation + T6.4 overlays landed (#249/#252)** | Landed: `Content`, `ContentFactory`, `ContentState`, `ContentId`/`ContentIds`, `ContentKind`, `ContentRequirements`, `ContentManager`, `DockPlacement`, `TransferKind`/`TransferMode`, `TransferSource`, `DropRequest`/`DropDecision`/`DropTarget`/`DropHandler`/`@DropRegistration`; overlays/HUD contract in 1.7 (`OverlayId`, `OverlayAnchor`, `OverlayInputMode`, `OverlaySpec`, `OverlayHost`, optional `OverlayContent`); `ContentStateStore` and `DropRouter` in `platform.content`. Remaining: `ContentSource`/`SourceHandler`/file-open routing, Document/EditorProvider integration, dynamic content render-loop/versioning and persistence integration, content/area/group overlay-host integration with CJAP-4/5 hosts |
| `api.docking` | T2-FX | **landed (1.0) — CJAP-1/CJAP-5** | `DockPolicy`, `DockPolicySpec`, `DockRequest`, `DockDecision`, `DockResult`, `DockModifier` over `api.layout.PaneRole`/content vocabulary; public `DockHost`/`DockController`, tab/group/focus and presentation contracts remain CJAP-5 |
| `api.theme` | T2-FX | **landed foundation (1.0; registrations 1.1) — CJAP-3** | `Theme`, `ThemeManager` (live and explicit host scopes, `mode`, `install`/`dispose`/`attach`/`attachIfInstalled`, `SCENE_THEME_PROPERTY`, product-policy `configure`/`policy`), `ThemeMode`, `ThemeTokens`, `ThemeScope`, `HostTheme`, `ThemePolicy`/`ThemePolicyProvider`, `ThemeToken*`/`@ThemeTokenRegistration`, `@ThemeRegistration`/`ThemeRegistrations` and typed Color/Length/Number/Font tokens |
| `api.workspace` | M/T2 | **planned — CJAP-6** | product workspace lifecycle: open/close/recent/reload, roots, trust, dirty guard, watchers, workspace-scoped state and selection |
| `api.diagnostics` | M/T2 | **planned — CJAP-4** | bounded event/source-health log, severity/source/operation, redaction, diagnostic panel contract |
| `api.extensions` | M | **planned — CJAP-6** | contribution ownership, invalidation, application plugin/NBM policy and the ServiceLoader bridge; no feature-pack API |
| `api.dialogs` | T2-FX | **partial — CJAP-6** | `ErrorReporter` landed; CJAP adds notifications/toasts, exception view, About/Diagnostics, file chooser, close/dirty guard and external-change prompts |
| `api.options` | T2-FX | **landed (#162)** | `OptionsPanelController`, `OptionsDisplayer`, `@OptionsRegistration`/`Container`/`Sub`; the layer entry owns id/display name/position, and `platform.options` is the T0 implementation |
| `api.settings` | M | **planned — CJAP-6/M0** | `Settings`, typed keys, app/workspace/plugin scopes, defaults, migration, change listeners, export/import |
| `api.progress` | M | **landed** | `Progress`, `Progress.Handle`, `Cancellation`, task tree, determinate progress |
| `api.output` | M | **partial — first slices landed (#171, #172)**, complete M1 | landed: `OutputConsole`, `ConsolePanel`, `ConsoleRun` (re-run, and a run that ends by identity), `OutputKind` (text coloured by kind through theme tokens); M1: `OutputWriter`, hyperlinks, folds, ANSI colours, tool-contributed console actions |
| `api.execution` | M | **planned — M1** | `ExecutionService`, `ExecutionDescriptor`, `ExecutionHandle`, `PtySupport`; process execution first |
| `api.terminal` | M | **planned — M2** | `TerminalModel`, `PtyProcess`, `TerminalSession`; M1 decides the VT parser/library and scope |
| `api.language` | M | **landed** | `LanguageId`, `LanguageRegistration`, `Languages`, neutral `ElementRef`/`SourceLocation`/`SourceElementKind`/`SourceTypeKind`/`ElementModifiers` — the one language registry and the neutral element vocabulary ([Appendix I](appendix/I-language-soundness.md)) |
| `api.elements` | dissolved | **dissolved** | neutral `SourceElementKind`/`SourceTypeKind`/`SourceLocation`/`ElementModifiers` → `api.language` (no `java.lang.reflect.Modifier` bits); Java conversion (`SourceModifiers`, `JavaElementTypes`) → `java.elements`; FX `ElementIcons` → `api.editor` |
| `api.nodes` | M | **partial — property contract landed; explorer model CJAP-4/M0 remains** | `PropertyModel`, `PropertySetModel`, `PropertiesProvider`, `PropertyListener`, `PropertySubscription`, `SimplePropertyModel`/`SimplePropertySetModel`; `NodeModel`, `ChildrenModel`, `ChildFactory`, `ExplorerContext` and the public `NodeView` tree/list/tree-table/table contract are not yet landed |
| `api.property` | T2-FX | **partial — property-editor contract landed** | `PropertyEditor`, `PropertyEditorRegistration`, `PropertyContextProvider`, `ObservablePropertyModel`, `SimpleObservablePropertyModel`; the editor takes the M-tier `PropertyModel`; `PropertyEnv`/`PropertyEditorRef` wait for a custom-editor consumer |
| `api.usages` | M | **landed** | `UsagesTarget` (opaque `ElementRef` + `LanguageId` + location), `UsagesProvider`, `UsageResult`, `UsageKind` — the generic usages SPI; the Java provider is `java.usages` |
| `api.project` | M | **partial — M1** | `ProjectRegistry`, `ProjectOpener`, `ProjectLifecycle`, `OpenProject`, `SourceRoot`, `@ProjectTypeRegistration`; the project-kind/build SPI still moves from `project.ui.api`, and `OpenProjects` remains the documented IDE-tier bridge |
| `api.build` | M | **planned — M1** | `BuildActionProvider`, `BuildExecution`, `BuildOutput`, `BuildProgress`, `BuildCommands`, `RunConfiguration` |
| `api.project.customizer` | T2-FX | **planned — M1** | `ProjectCustomizerPanel`, `@CustomizerRegistration`, `ProjectCustomizerPanel` rendering |
| `api.editor` | T2-FX | **partial — language SPI devel; migration M1; multiview contract devel (1.9), hosted by `platform.shell`; CJAP-4 adds documents (1.2)** | `EditorService`, `EditorDocument`, `EditorContext`, annotations, completion/breadcrumbs SPIs, `ElementIcons`, `FileTypes`, `FileIconProvider`; the language decoration/lex SPI (`LineDecoration`, `MarkedDecoration`, `TokenCategory`, `SourceContext`, `TextPosResult`, `SourceUtils`, `BreadcrumbsElements`) and `org.netbeans.spi.nbfx.editor` (`BaseSyntaxDecorator`, `SyntaxDecoratorFactory`, `BaseLexDecorationProcessor`, `CachingBreadcrumbsProvider`, `CompletionImportSupport`); the **multiview** contract, after NetBeans' `core.multiview`: `org.netbeans.spi.nbfx.multiview` (`MultiViewElement`, `MultiViewElementCallback`, `MultiViewDescription`, `@MultiViewElementRegistration` by MIME type) and `org.netbeans.api.nbfx.multiview.MultiViews`, the registry the editor area builds a tab's views from (Source, History; Visual with `javafx.scenebuilder`, M3), with `ContentManager.openElement` to open a file on one of them; CJAP adds `Document` capabilities, `DocumentType`/`EditorProvider`, non-file documents and document state, with `EditorDocument` as an adapter |
| `api.editor.intelligence` | M | **planned — M2** | `GotoProvider`, `NavigationProvider`, `StructureProvider`, `UsagesProvider`, `HierarchyProvider`, `HintProvider`, `RefactoringProvider`, `CodeGenerator` — all scoped by `LanguageId` ([Appendix I.3](appendix/I-language-soundness.md)) |
| `api.wizard` | T2-FX | **landed** | `Wizard`, `WizardPanel`, metadata-only `WizardEntry`, `WizardRegistry`, `WizardDisplayer`, bundle-aware `@WizardRegistration`; `platform.wizard` is the T0 themed dialog |
| `api.templates` | M | **planned — M1** | `TemplateRegistry`, `TemplateCreator`, `@TemplateRegistration` |
| `api.search` | T2-FX | **partial — M1** | only `TextSearch`/`SearchOptions`; `SearchProvider`, `SearchRequest`, `SearchResult`, `SearchScope` are the M1 contract (`SearchScope` currently lives in `ide.search`) |
| `api.file` | dissolved | **dissolved (#188)** | `FileSelectionContext` → `api.views`; `FileTypes`/`FileIconProvider` → `api.editor` |
| `api.debug` | M | **planned — M2** | `DebuggerBackend`, `DebuggerSession`, `Breakpoint`, `StackFrame`, `Variable` |
| `api.profile` | M | **planned — M2** | `ProfileBackend`, `ProfileSession`, `StackTree`, `HeapSnapshot` |
| `api.tests` | M | **planned — M2** | `TestRunner`, `TestSession`, `TestReportParser`, `CoverageProvider` |
| `api.vcs` | M | **partial — M2** (`devel` until M2) | only `VcsAnnotator`/`VcsFileState` (the file state the Projects and Files trees colour names by; Git answers from `ide.vcs`); `VcsProvider`, `VcsStatus`, `VcsHistoryProvider` are the M2 contract (the status model currently lives in `ide.vcs`); annotator ownership/priority, a "not known yet" answer and finer states (untracked, renamed, copied) are settled with that contract |
| `api.diff` | M | **partial — M2** (`devel` until the diff view, its first consumer, is complete) | only the line comparison and its unified text: `Diff`, `DiffResult`, `Difference`, `DiffOptions`, `UnifiedDiff` (the Hunt-McIlroy engine ported from NetBeans' `HuntDiff`, no dependencies); `Patch` and `Merge` are the M2 contract |
| `api.tasklist` | M | **planned — M2** | `TaskProvider`, `Task`, `TaskScope` |
| `api.plugins` | T1 | **planned — M5** | plugin metadata, install/update service surface |
| `api.layer` | T1 | **landed** | `LayerPaths` — the one owner of the layer folder constants (`NbFx/Views`, `NbFx/MultiViews`, …) — and `LayerInstances`/`LayerEntry` — the node-free reader of class-based `.instance` entries with their attributes and layer order; nbfx-internal, not part of the published plugin API (§3.3, Appendix C.3) |

**Rule of creation:** an `api.*` module exists only when a second module (or a plugin) needs it. Start with
T0/T1 inside the owning module and promote deliberately. The table is the **target catalogue**, not a backlog:
`refactor/api-split` creates only the modules whose consumers exist at that point; the rest are created by their
own step. A module with a planned consumer is `M`/T2-FX from the start and published `devel` when its first
consumer lands — the word *proposed* does not appear in a tier column (Decision 21). A module that exists but
whose contract is incomplete is `partial`, not `landed`; it stays `devel` and is not signed until W2a completes
the contract (Decision 26).

### 6.1.1 API reality (M0 baseline)

The API split created the modules; it did not finish the contracts. A module is only *landed* when the type a
consumer or plugin implements is in its exported API/SPI packages and a downstream fixture can implement it
without importing a T0 module. The property/nodes contract now has its toolkit-free property model,
`api.property` editor SPI and the property sheet on it. CJAP moves `NodeModel`/children/explorer context and
the public `NodeView` into M0 because the platform delivery needs a generic explorer. The wizard, status,
shell/window and workspace contracts have landed; the editor language SPI is extracted. CJAP adds the
product/layout/content/theme/workspace/diagnostics/extensions contracts and the `Document` model in M0.
Dialogs and search still complete in M1, and `api.project` remains IDE-tier. Options landed with #162.

State vocabulary: **planned** = module not created; **partial** = module exists but its contract is incomplete;
**landed** = contract complete and consumable; **dissolved** = removed by a step. Run `ant api-audit` for the
generated, per-module report (`build/api-audit.txt`); it is a report, not a gate.

### 6.2 `nbfx-platform` — shell and platform services

| Module | Purpose | Notes |
|---|---|---|
| `platform.shell` | AppShell composition root: main window, docking, session, menu/toolbar/status wiring, active component and focus scope | landed with the generic core (tab panes, docking, sliding areas, toolbar, status helpers, file drag-and-drop, desktop actions, close/document adapters, tab-title SPI, action-context services, progress overlay, session state and restorer) and the default `ShellApplication`/`ShellAppProvider`; `ide.workbench` contributes the IDE assembly and overrides the app provider by priority. **Generic chrome landed:** the `api.shell` contracts/SPI, `DefaultShellChrome`/`ToolBarHost`, `ShellMenuBar`/`ShellToolBars`, `ShellChromeProfile`, `DynamicMenu`, `ShellBranding`, `ShellCommandResolver`, `ShellIconProvider`, `ShellCommandsProvider`, `DefaultWindowEnvironment` and status-bar composition (`platform.status`). The IDE main window and detached windows both use it and supply contributions; `ActionBars` has been removed. **M0 extraction landed (#186):** the API/SPI packages are `api.shell` (`org.netbeans.api.nbfx.shell`/`org.netbeans.spi.nbfx.shell`); `WindowPaneProvider` returns a `WindowPaneHost` created by `WindowPaneContext.createHost`; `PaneRole` and `WindowManager` are public; `NbfxTabPane` and the implementation root are internal, friend-only for `ide.workbench`, `project.ui` and `java.navigation` during the transition; the stable window facade is `ShellWindow` **Multiview host:** an editor tab whose file has more than one `MultiViewElement` registered shows the bar that picks among them (`MultiViewTab`); the shell registers the Source (`SourceElement`, every MIME type), keeps Split inside it, publishes the element's lookup with the tab's context, and saves the element shown with the session **Element tool bars:** the tool bar of the element shown is beside the buttons that pick it; the Source has the start of NetBeans' editor tool bar (find selection / previous / next, toggle highlight search, shift left / right, comment / uncomment), acting on its document through `EditorDocument` **Embedded mode landed:** `ShellEmbedding` mounts the composed default or product `ShellProvider` frame as a host-owned root without stage/scene/theme/session takeover; panes, shell dialogs and custom windows use a theme-neutral policy and expose component/product stylesheets for host ordering. **Overlay/HUD host landed (T6.4):** the runtime `DefaultOverlayHost` is mounted in the single OVERLAY region, published in the frame shell context and returned by `ShellFrame.overlays()`; `PASS_THROUGH`/`HUD` layers are mouse-transparent/non-focusable, interactive layers publish/restore their lookup and focus, and custom frames receive the same host |
| `platform.design` | neutral default design system (controls, cards, drawers, tables, trees, dialogs, notifications, density, icons, a11y); **T0**, no public package | **landed — CJAP-3 (T6.2)** — friend-only package for `platform.theme`/`platform.shell`/`platform.nodes`. Owns the shared `design.css` (token-mapped neutral controls, tables/trees/lists, tabs/menus, cards/drawers/notifications/empty states, typography, density, icons/focus, property-sheet surface) and `DesignSystem` factories/helpers/a11y; applied to every themed scene and scope ahead of theme/product sheets. The default shell and `platform.nodes` `PropertySheet` use it; product brand sheets restyle kit classes without `!important`. NodeView (CJAP-4) and dialogs/notifications/overlays (CJAP-6) consume the kit as they land |
| `platform.product` | product descriptor loading, product family/variant metadata, NBM cluster/kit selection and packaging integration | **landed (CJAP-2)** — strict `product.yaml` loader, API-only provider generator, CLI (`validate`/`generate`/`plan`), family/variant metadata with NBM cluster/kit selections and optional runtime `ProductComposition`; friend-only T0 module. Downstream cluster/kit build validation/template wiring and packaging integration follow CJAP-7 |
| `platform.docking` | CJAP layout/dock runtime: regions, groups, hosts, transfer, focus and persistence; **T0**, no public package; renamed from `platform.workspace` | replaces `nbfx.docking`/`nbfx.windows`. **M0 extraction landed (#187):** `ViewSpec`/`ViewRegistry`/`ViewAreaRegistry` are `api.views`; `WindowSystem`/`WindowSink`/`WindowState`/`AreaState`/`WindowSystemListener` are `api.shell`, with `DefaultWindowSystem` as the service implementation; `ViewStateStore` and the docking internals stay internal, friend-only for `platform.shell`/`ide.workbench`. **CJAP shell/docking foundation landed (#248–#252):** `DockRuntime`, DockArea/WindowManager lifecycle, content/view/editor adapters, transfer/drop routing, custom/floating windows, policies/undo and versioned session persistence; the module and package are renamed to `platform.docking`, and the product workspace is `platform.workspaces`; public presentation providers/hosts remain CJAP-5 |
| `platform.extensions` | contribution ownership/invalidation, app-plugin/NBM policy and the ServiceLoader bridge | planned — CJAP-6; no feature-pack implementation |
| `platform.diagnostics` | event/source-health log and diagnostic panel implementation | planned — CJAP-4 |
| `platform.workspaces` | product workspace implementation behind `api.workspace` | planned — CJAP-6; separate from the docking runtime |
| `platform.editor` | FX code area, buffers, decorations, search/replace, completion popup; **no language**; **T0**, no public package | landed; project/Java-vocabulary coupling removed. **M0 extraction landed (#189):** the language decoration/lex SPI is `api.editor`/`org.netbeans.spi.nbfx.editor`; `CodeEditor`, `SearchSupport` and the breadcrumb widgets stay internal; consumers compile against the API/SPI only. CJAP-4 adds the adapter for the new `Document` model |
| `platform.actions` | command registry, keymap, action context impl | replaces `nbfx.actions` + `nbfx.context`; the generic context services live in `platform.shell` |
| `platform.menus` | menu/toolbar registrations and generic menu vocabulary; the JavaFX menu/toolbar builder is in `platform.shell`, IDE entries are contributed by `ide.workbench` | replaces `nbfx.menus` |
| `platform.status` | status bar + element rendering; **T0**, no public package | replaces `nbfx.statusbar`; friend of `platform.shell` |
| `platform.dialogs` | dialog host, notification line, toasts, exception reporting | Not yet created; `api.dialogs` is partial (`ErrorReporter` only), while notifications/exception/About/file chooser/close guards remain CJAP-6 |
| `platform.progress` | progress UI (status line, all-tasks popup, task details) | replaces `nbfx.progress` (landed, PR #2 — §18) |
| `platform.theme` | theme manager, light/dark palettes, branding, editor syntax palettes | **landed legacy + CJAP-3 foundation (1.3 internal implementation)** (light/dark palettes, token providers, OS light/dark; `DefaultThemeManager` service, live mode+accent overlays, typed token snapshots and theme-scoped `Parent` stylesheets receiving `platform.design`'s shared sheet; no exported package, legacy `NbfxTheme` facade internal) |
| `platform.settings` | settings storage UI (preferences browser, export/import) | planned — M1 |
| `platform.options` | options window (categories, tabs, search, validity) | **T0** implementation; the panel SPI and displayer live in `api.options` (#162); no public package, spec, arch or apichanges |
| `platform.nodes` | FX node views + generic property sheet; project/editor property contributors live in `ide.workbench` | property sheet on `api.nodes`/`api.property` landed; node views planned M1; T0 implementation with no public package |
| `platform.output` | Output window and console service behind `api.output` | **T0** implementation (#171): pane-styled console tabs, tool bar (re-run, stop), read-only `RichTextArea` over a line model coloured by `OutputKind` through `-nbfx-output-*` theme tokens, NetBeans' context menu (copy, wrap, font size, save, clear, close); no public package, spec, arch or apichanges; **window parity M1** (§11 W3b) |
| `platform.execution` | process launcher, pumps, PTY (JLine), cancellation | planned — M1 (process first; terminal separate) |
| `platform.terminal` | VT/xterm model + FX renderer + tabs | planned — M2, after the VT parser/library decision in M1 |
| `platform.quicksearch` | command palette + providers | planned — M1, after `api.search` is redesigned |
| `platform.credentials` | keyring service + unlock prompt | planned — M1 |
| `platform.favorites` | favourites view | planned — M1 |
| `platform.templates` | template model (discovery/creation) | planned — M1; replaces `nbfx.templates` |
| `platform.wizard` | T0 themed wizard dialog (`WizardDialog`/CSS); the SPI and discovery are `api.wizard` | replaces `nbfx.wizard` |
| `platform.launcher` | application entry point; `AppProvider` selects the JavaFX application | landed; replaces `nbfx.launcher`; the IDE app provider is `ide.workbench.NbfxAppProvider` |
| `platform.macos` | macOS integration (menus, file associations) | replaces `nbfx.macos` |

The platform cluster also owns the platform API modules listed in §6.6. The **AppShell** is this cluster's
application framework; `platform.shell` is its composition root, not the whole AppShell.

*(Shell annotations — action/view/menu/toolbar/status — live in their `api.*` module, not in a separate
`platform.annotations` module; the annotation processors ship in the same jar. See Decision 4.)*

### 6.3 `nbfx-ide` — IDE building blocks

| Module | Purpose | Notes |
|---|---|---|
| `ide.actions` | stable IDE-only command ids (`IdeActionIds`), shared by project, file, editor, debug, search, VCS and workbench modules | new; kept below `ide.workbench` so those modules do not depend on the assembly |
| `ide.workbench` | IDE assembly and contributions to the AppShell: app provider, launcher app, project switching and loading, project session state, project-aware tab titles, IDE branding and the IDE scenario runner; owns `IdeMenus`; the action vocabulary lives in `ide.actions` | landed; absorbs the former `nbfx.ui` module. The main window and detached windows use the generic shell chrome; contributions include `RecentProjectsMenuFactory`, `OpenProjectsMenuFactory`, `IdeShellCommandResolver`, `IdeShellIconProvider`, `ProjectBranding`, `DetachedBars` and `DetachedChromeProfile`; `ProjectEditorScope` moved to `project.context`; project/session state moved to `ProjectState`; `ActionBars` removed; the IDE is the AppShell's primary consumer |
| `ide.project` | project model impl, registry, kind detection | on `api.project` |
| `ide.project.ui` | New File/New Project wizards, project views, project context, and **project problems UI** | replaces `nbfx.project`/`project.ui`; implements `ProjectProblemsImplementation` in JavaFX (alert + resolve customizer), replacing `projectui`’s `BrokenReferencesImpl` Swing panels |
| `ide.project.actions` | project commands/menus | replaces `nbfx.project.actions`; owns the project lifecycle commands (open/close/close all/next/previous), New Project/New File wizard commands, the File/Window menu and File toolbar metadata, and the build commands, with the shell providing `ProjectOpener`/`ProjectLifecycle` |
| `ide.project.customizer` | customizer host + built-in categories | on `api.project.customizer` |
| `ide.build` | build/run orchestration on `api.build` + `api.execution` | replaces `nbfx.run` |
| `ide.editor.xml`, `ide.editor.css` | XML/CSS syntax decoration, breadcrumbs and the CSS Find Usages provider (language modules, not core) | from `nbfx.editor` |
| `ide.editor.intelligence` | UI for goto/search, usages, hierarchies, hints, refactoring preview, codegen, Javadoc | new; engines/SPIs are `api.editor.intelligence` (M) |
| `ide.javadoc` | Javadoc viewing/index/completion | new |
| `ide.structure` | structure/navigator view on `api.nodes` | replaces `nbfx.structure` |
| `ide.structure.xml`, `ide.structure.css` | XML/CSS structure providers for the generic structure panel | from `nbfx.structure.xml`/`nbfx.structure.css` (landed, PR #5) |
| `ide.search` | find in projects + results view | replaces `nbfx.findinprojects` |
| `ide.usages` | generic usages engine + results tree/UI over `api.usages` | generic half of `nbfx.findusages` |
| `ide.file` | file actions/desktop API | replaces `nbfx.file.actions` |
| `ide.debug` | debugger views + session UI on `api.debug` | replaces `nbfx.debug` UI |
| `ide.profiler` | profiler views on `api.profile` | new |
| `ide.tests` | test runner UI + coverage view | new |
| `ide.vcs` | VCS framework + status/badges | replaces `nbfx.vcs`; the Git History of a file is a `MultiViewElement` of its editor tab (`GitHistoryElement`, every MIME type, after the Source), showing the commits of the file over the diff of the one selected with the current file (or with what the commit changed), as NetBeans' editor History, and Show History on a file opens the tab on it; a folder or project history keeps a tab of its own, with its summary and the files of each commit; the bar of the History of a file is its element tool bar, beside the Source/History buttons |
| `ide.vcs.git` | Git provider (jgit) | new |
| `ide.diff` | diff/merge view + patch UI (landed so far: the side-by-side view of two texts in an editor-area tab, over `api.diff`, with connectors, navigation and an overview; and the header a `DiffProvider` feeds - compare-mode toggles, Refresh and the table of the files that differ; the Textual tab of the unified diff; the right side edited when it is a file on disk, compared again as it changes, with per-block Revert and Revert All) | new |
| `ide.localhistory` | local history view | new |
| `ide.tasklist` | task list view + providers | new |
| `ide.bookmarks` | bookmarks view | new |
| `ide.libraries` | libraries manager | new |
| `ide.plugins` | plugin manager UI | replaces `nbfx.plugins` |
| `ide.modulegraph` | module dependency graph | new |
| `ide.i18n`, `ide.beans`, `ide.jshell` | i18n/beans/JShell tooling | new |

The IDE cluster also owns the IDE API modules listed in §6.6. Projects are an **IDE-tier** capability: the
platform AppShell starts without them.

### 6.4 `nbfx-java` — Java/JVM usage

| Module | Purpose |
|---|---|
| `java.platforms` | Java Platforms (JDK storage, sources/javadoc, JavaFX capability) + options |
| `java.projecttype.java` | J2SE (Ant) project type |
| `java.projecttype.maven` | Maven project type (process-based builds) |
| `java.projecttype.gradle` | Gradle project type |
| `java.projecttype.ant` | Ant project support |
| `java.build.ant` | Ant runner (in-process listeners) |
| `java.model` | **T0 bridge** over `org.netbeans.api.java.source`/`libs.javacapi`: classpath cache, in-memory `FileObject`, task runner, position↔offset, nb-javac normalisation into `api.language`/`java.elements` values (Appendix B) |
| `java.elements` | the Java element vocabulary (`SourceElementKind`, `SourceTypeKind`, `SourceModifiers`) moved out of the neutral `api.*` ([Appendix I.3](appendix/I-language-soundness.md)) |
| `java.editor` | Java semantics of the editor: lexer decoration, semantic completion, mark-occurrences, highlights, diagnostics, Java breadcrumbs, hints/refactoring/codegen/Javadoc engines |
| `java.structure` | Java structure provider |
| `java.usages` | Java provider for `api.usages` (Java search over `java.model`) |
| `java.navigation` | open-at-caret / `TreeNav` |
| `java.debug` | JPDA backend (`api.debug`) |
| `java.profiler` | JFR + async-profiler backends (`api.profile`) |
| `java.tests` | JUnit/TestNG + Ant/Maven/Gradle + JaCoCo (`api.tests`) |
| `java.module` | module-info support + module graph data |
| `java.beans`, `java.i18n`, `java.jshell` | language-specific tooling |

### 6.5 `nbfx-javafx` and `nbfx-libs`

| Module | Purpose |
|---|---|
| `javafx.project` | JavaFX project usage (J2SE Ant + `javafx.enabled=true`), customizers, run/build |
| `javafx.fxml` | FXML editing/completion |
| `javafx.scenebuilder` | embedded SceneBuilder (kit 26.0.0) |
| `libs.javafx` | bundled JavaFX runtime |

**Deferred — created only when the owning step lands, never before:** `libs.jline` (execution/terminal,
M1/M2), `libs.asyncprofiler.<os>-<arch>` (profiler, M2), `libs.jgit` (Git, M1 — reuse NetBeans' jgit modules),
`libs.jacoco` (coverage, M2 — reuse the shipped `org.jacoco.core`). A `libs.*` module exists only when the step
that needs it starts ([Appendix G](appendix/G-licences-and-notices.md) rule 6).

### 6.6 Deliverables, the AppShell and API placement

The deliverables are cluster combinations; none is a module or an assembly tier:

| Deliverable | Clusters | Acceptance |
|---|---|---|
| **IDE** (primary) | `nbfx-libs`, `nbfx-platform`, `nbfx-ide`, `nbfx-java` (+ `nbfx-javafx` when it lands) | the W0/M1/M2 scenarios on a real project; the application image |
| **Platform** (secondary; named **CJAP**) | `nbfx-libs`, `nbfx-platform` | `ant platform-build` produces the platform-only distribution; the default `ShellApplication` starts without IDE modules; `ant appshell-conformance` passes; platform modules and APIs are published as source and binary modules; the reference product and four scenario fixtures (§10.5.7) pass |

Each deliverable also includes the upstream clusters its nbfx cluster dependencies require (today the
platform set uses upstream `platform` and `ide`; the IDE set adds upstream `ide`, `java`, `extide` and
`apisupport`). A downstream product adds its own cluster; it is not a third nbfx deliverable.

**The AppShell** is the platform deliverable's application framework. `platform.shell` is its composition
root; the services below are the AppShell. The IDE is its primary consumer; downstream may use the whole
AppShell, individual services, or another composition. "State" is honest: `landed` (the UI/implementation
works), `partial` (the API/SPI is not yet the contract a plugin can implement), or `planned`.

| AppShell service | Modules | State |
|---|---|---|
| Window system, docking, tabs, detached windows | `platform.docking` + `platform.shell` + `api.shell` + `api.layout`/`api.docking` | landed legacy: `api.shell` has `ShellWindow`, `WindowManager`, `PaneRole`, `WindowPaneHost`, the pane-provider SPI and the `WindowSystem`/`WindowSink`/`WindowState` lifecycle; CJAP-1 replaces the fixed pane model with product-owned `LayoutSpec`, regions/groups, `DockRuntime` and adapters |
| Actions, keymap, command registry | `platform.actions` + `api.actions` | landed |
| Action context, global selection, focus, enablement | `platform.actions` + `platform.shell` | landed; generic services in `platform.shell`, `OpenProject` contexts in `ide.workbench` |
| Views and view areas | `api.views` (`ViewSpec`, `ViewRegistry`, `ViewAreaRegistry`, `ViewArea`, `@ViewRegistration`, `@AreaRegistration`) + `platform.docking` + `platform.shell` | landed legacy metadata/area discovery; CJAP-1/5 adds dynamic views, product routing, tab/group/pin metadata and per-view state |
| Menus, toolbars, context menus | `platform.menus` (registrations and generic menu ids) + `platform.shell` (JavaFX menu/toolbar builder) + `ide.workbench` (IDE entries/contributions) | landed; `ShellMenuBar`/`ShellToolBars` build from the layer and dynamic sections, the IDE main window uses them, and `ViewMenuFactory`/`ConfigureWindowMenuFactory` supply the platform sections; detached windows use `DetachedBars` with a reduced profile |
| Shell chrome | `platform.shell` (composition, menu/tool bar builder, application menu, branding, default window environment) + `platform.status`/`api.status` (status bar) + `platform.menus` (registrations) + `ide.workbench` contributions | landed for the main window; `ShellChrome` exposes only top/bottom/dispose; the default `ShellApplication` gets the generic chrome, branding, status bar, application menu and window environment without a subclass; detached windows use the generic builders too. The M0 extraction is landed: the API/SPI packages are `api.shell` and `NbfxTabPane` is internal |
| Status bar | `platform.status` + `api.status` | landed: the element SPI and registry are `api.status`, the renderer is T0 `platform.status` |
| Options | `platform.options` + `api.options` | **landed (#162)**; `platform.options` is T0, the controller/displayer contract is `api.options` |
| Settings | `platform.settings` + `api.settings` | planned — CJAP-6/M0: app/workspace/plugin scopes, migration, export/import |
| Wizards | `platform.wizard` + `api.wizard` | **landed**: `Wizard`/`WizardPanel`/`WizardEntry`/`WizardRegistry`/`WizardDisplayer` are `api.wizard`; `platform.wizard` is the T0 themed dialog |
| Nodes/explorer + property sheet | `platform.nodes` + `api.nodes` + `api.property` + `platform.design` | property model and sheet landed; CJAP-4 adds `NodeModel`/children/explorer context and the public `NodeView` tree/list/tree-table/table with product cells, DnD, rename, multi-select, grouping and a11y |
| Dialogs, notifications | `platform.dialogs` + `api.dialogs` + `platform.design` | **API partial (`ErrorReporter` only); CJAP-6 adds notifications/toasts, exception view, About/Diagnostics, file chooser, close/dirty guard and external-change prompts** |
| Progress | `platform.progress` + `api.progress` | landed |
| Output | `platform.output` + `api.output` | output UI landed (tabs, tool bar, rich-text console, context menu); `platform.output` is T0 and the console contract is `api.output` (#171, partial); **contract completion + window parity M1** |
| Execution | `platform.execution` + `api.execution` | planned — M1 (process first) |
| Terminal | `platform.terminal` + `api.terminal` | planned — M2; M1 chooses the VT parser/library |
| Quick search | `platform.quicksearch` + `api.search` | **API partial; search contract + palette M1** |
| Theme/branding/design | `platform.theme` + `api.theme` + `platform.design` | **CJAP-3 complete (T6):** legacy light/dark/token/OS plus CJAP-3 foundation — `api.theme` contracts, `DefaultThemeManager`, live mode+accent, typed `ThemeTokens`, `ThemeScope`, `@ThemeRegistration` discovery, live main/detached/dialog/popup matrix, neutral replaceable `platform.design` kit (shared `design.css`, `DesignSystem` factories/a11y, default shell + property sheet, product restyle), scoped status hosts (`api.status` 1.3 `StatusScope`/`StatusHost`, window/area/group/content bars), and overlays/HUD (`api.content` 1.7 `OverlayHost`/`OverlaySpec`/modes, window runtime host, `ShellFrame.overlays()`) |
| Credentials | `platform.credentials` | planned — M1 |
| Favorites | `platform.favorites` | planned — M1 |
| Templates | `platform.templates` + `api.templates` | planned — M1 |
| Launcher | `platform.launcher` | landed; `AppProvider` + generic `GuiRunLevel`/`LauncherInstall` |
| Editor core | `platform.editor` + `api.editor` | landed; the language SPI is on `api.editor`/`org.netbeans.spi.nbfx.editor`, `platform.editor` is T0, and consumer migration continues in M1 |
| Projects | `api.project` + `ide.project` | **IDE-tier**; the AppShell starts without projects; `OpenProjects` is the documented bridge until M1 review |
| File actions | platform file service + `ide.file` | drag-and-drop and desktop integration landed in `platform.shell`; IDE-specific file actions stay in `ide.file`; `api.file` is dissolved (#188) |
| Product identity/build | `api.product` + `platform.product` | `api.product` and `platform.product` descriptor loading/generation/runtime composition, family/variant metadata and NBM cluster/kit selection plan landed — CJAP-2; product metadata drives runtime title/icons/style and `ShellContext.product()`, with legacy `ShellBranding` only as the no-product fallback. Downstream cluster/kit build validation/template wiring and packaging follow CJAP-7; one descriptor per distribution; no feature packs |
| Layout/docking | `api.layout` + `api.docking` + `platform.docking` + `api.content` | `api.layout` and the `api.docking` policy/request split landed; `platform.docking` is renamed from `platform.workspace`; docking host/presentation and content runtime work follows CJAP-3/4/5; old `Docking`/`AppState` adapters remain |
| Shell composition | `api.shell` (`ShellProvider`/`ShellFrame`/slots/`ShellEmbedding`) + `platform.shell` | landed — CJAP-2; custom frame is a visual adapter over the platform runtime; default shell is one product; embedded hosts mount the composed root in their own scene without stage, theme or session takeover |
| Theme/brand/design | `api.theme` + `platform.theme` + `platform.design` + `api.status`/`api.theme` tokens + `api.content` overlays | **CJAP-3 complete (T6):** `api.theme` contracts, `DefaultThemeManager`, mode+accent, typed tokens, scoped `ThemeScope`, embedded `HostTheme`, migrated/internalized theme call sites, product theme-policy wiring, `@ThemeRegistration` discovery, live main/detached/dialog/popup matrix, `platform.design` shared stylesheet/kit used by the default shell and property sheet, `api.status` 1.3 `StatusScope`/`StatusHost` with coexisting window/area/group/content status hosts, and `api.content` 1.7 overlay/HUD host/spec/modes with runtime window host and `ShellFrame.overlays()` |
| Content/documents/sources | `api.content` + `api.editor` (`Document`/`EditorProvider`) + `api.views` + `api.nodes` | planned — CJAP-4; source→content, stable nodes, render/overlay and diagnostic tasks |
| Workspace/settings/dialogs/extensions | `api.workspace`/`platform.workspaces` + `api.settings`/`api.dialogs` + `api.extensions` | planned — CJAP-6; product workspace, scoped settings, notifications/About, contribution ownership |
| CJAP conformance | reference product + four usage scenarios (§10.5.7) | planned — CJAP-8; platform-only distribution, no T0 imports, no platform feel |

**CJAP surface rules.** Product identity is exactly one descriptor; no `ShellBranding.priority()` or
`ShellChromeProvider.priority()` product selection. The product owns layout and may replace the entire
`ShellFrame`; a custom frame is a visual adapter over `ShellRuntime`/`DockRuntime`. Theme, brand and design
system are three layers; `NbfxTheme` is internal. NBM modules/clusters/kits are the only composition model;
feature packs are deferred. No nbfx UI/API imports `DataObject`/`DataNode`/`openide.loaders`.

**Chrome contract rules.** `ShellChrome` is a composition contract, not a second implementation:
`Node top()`, `Node bottom()` and `void dispose()`. Concrete `MenuBar`/`ToolBarContainer`/`StatusBar`
controls stay inside `DefaultShellChrome` and are not part of the product SPI. Contribution contexts are
narrow (the action registry, `ActionContext` and a `Lookup`); they do not expose `AppState`,
`DockArea`, `SlidingArea` or `NbfxTabPane`. `DynamicMenu.Factory`, `StatusContribution` and
`WindowEnvironmentContribution` are ordered, failure-isolated and disposed with the shell. New chrome SPIs
are T1/T2-FX API and must be covered by W2 `arch.xml`/`apichanges`/`check-api`; anything not intended for
downstream stays in an internal package. M0 renames the exported API/SPI packages to
`org.netbeans.api.nbfx.shell`/`org.netbeans.spi.nbfx.shell`; `WindowPaneProvider` returns a `WindowPaneHost`,
and the implementation root is removed from `public-packages`. The detailed contracts and layer rules are in
[`appshell-chrome.md`](appshell-chrome.md).

**API placement.** The API tier is module metadata, not a cluster. The `nbfx-api` cluster is dissolved
(W1.7, landed); each API module lives in its domain cluster:

| Cluster | API modules |
|---|---|
| `nbfx-platform` | `api.actions`, `api.content`, `api.dialogs`, `api.diagnostics`, `api.docking`, `api.editor`, `api.extensions`, `api.layer`, `api.layout`, `api.options`, `api.product`, `api.progress`, `api.property`, `api.search`, `api.shell`, `api.status`, `api.theme`, `api.views`, `api.wizard`, `api.settings`, `api.workspace`, `api.output`, `api.execution`, `api.terminal`, `api.language`, `api.nodes`, `api.templates`, `api.plugins` |
| `nbfx-ide` | `api.project`, `api.build`, `api.project.customizer`, `api.editor.intelligence`, `api.usages`, `api.debug`, `api.profile`, `api.tests`, `api.vcs`, `api.diff`, `api.tasklist` |
| `nbfx-java` | `java.elements` (from `api.elements`) |

Boundary decisions: projects are IDE-tier (a downstream app that needs projects adds the IDE cluster); the
plugin API/manager is platform, the plugin UI is `ide.plugins`; generic file selection/drag-drop/desktop
integration is platform, IDE-specific file actions stay in `ide.file`.

**API isolation.** An API module may depend only on other API modules in the same or a lower cluster, on
`nbfx-libs`, and on allowlisted upstream APIs. It may not depend on an implementation module. Before the
cluster move, the leaks are removed: `api.editor` loses `api.project`/`api.elements`, `api.usages` loses the
Java vocabulary, `api.actions` loses the Java-specific element location, `api.views` loses project-specific
navigator callbacks, and `api.actions.ActionIds` loses the IDE command ids. W2a adds the **consumer edge**:
a module outside an implementation module may import its `org.netbeans.modules.nbfx.*` packages only through
a declared friend package; the compiler plus the friend guard enforce it.

## 7. Module migration map (current → target)

| Current module | Target |
|---|---|
| `nbfx.api` (61 classes in 12 packages + 4 root classes) | `api.actions`; `api.views` (from `api.view` + `api.icons`); `api.status`; `api.editor` (from `api.editor` + `api.breadcrumbs` + `api.completion`); `api.elements` → `api.language` (neutral `SourceElementKind`/`SourceTypeKind`/`SourceLocation`/`ElementModifiers`) + `java.elements` (`SourceModifiers`/`JavaElementTypes`) + `api.editor` (`ElementIcons`); `api.project`; `api.build`; `api.progress`; `api.search`; `api.file` → `api.views` (`FileSelectionContext`)/`api.editor` (`FileTypes`, `FileIconProvider`). Root classes: `Cancellation` → `api.progress`, `ContentManager` → `api.editor`, `ErrorReporter` → `api.dialogs`, `FxApplicationMenu` → `api.views`/`platform.menus` |
| `nbfx.annotations` | dissolved: annotations move into their `api.*` module; path constants are owned by `api.layer.LayerPaths` |
| `nbfx-api` cluster | **dissolved (W1.7, landed)**: each API module moved to its domain cluster (§6.6); the API tier stays module metadata |
| `nbfx.actions`, `nbfx.context` | `platform.actions` |
| `nbfx.docking`, `nbfx.windows` | `platform.workspace` → CJAP-1 rename `platform.docking` (landed) |
| `nbfx.menus` | `platform.menus` (registrations and vocabulary) + `platform.shell` (JavaFX builder) + `ide.workbench` (IDE entries) |
| `nbfx.statusbar` | `platform.status` (+ `api.status`) |
| `nbfx.options` | `platform.options` (+ `api.options`) |
| `nbfx.output` | `platform.output` (+ `api.output`) |
| `nbfx.wizard` | `platform.wizard` (+ `api.wizard`) |
| `nbfx.ui` | **dissolved**: generic shell → `platform.shell`, IDE assembly/project/editor contributions → `ide.workbench`; generic menu/toolbar/status/application-menu/branding/window-environment chrome is extracted from `ide.workbench.ActionBars`/`JavaFXLaunchApp` into `platform.shell` in W3a `feature/shell` (landed) |
| `nbfx.ui.context` | generic action-context services → `platform.shell` (landed); `OpenProject` contexts → `ide.workbench` (landed) |
| `nbfx.launcher` | `platform.launcher` (generic lifecycle) + `ide.workbench` (`NbfxAppProvider` + scenario runner); landed |
| `nbfx.macos` | `platform.macos` |
| `libs.nbfx.javafx` | `libs.javafx` |
| `nbfx.propertysheet` | `platform.nodes` (generic FX sheet) + `api.property` (editor SPI) + `api.nodes` (model); project/editor property contributors → `ide.workbench` (landed) |
| `nbfx.project` (wizards) | `ide.project.ui` |
| `nbfx.project.ui`, `nbfx.project.actions` | `ide.project.ui`, `ide.project.actions` |
| `nbfx.project.ui.api` | `api.project` (kind + identity), `api.build` (build/run), UI → `ide.project.ui` |
| `nbfx.project.context` | `api.project` (context service) or `ide.project` |
| `nbfx.project.customizer` | `ide.project.customizer` (+ `api.project.customizer`) |
| `nbfx.run` | `ide.build` (+ `api.build`, `api.execution`) |
| `nbfx.editor`, `nbfx.editor.actions` (88 files, `figures.md`) | `platform.editor` (Java-free core, ~50 files) + `java.editor` (Java, ~36 files) + `ide.editor.{xml,css}` + `api.editor` (seam) |
| `nbfx.structure` | `ide.structure` |
| `nbfx.structure.css`, `nbfx.structure.xml` | `ide.structure.css`, `ide.structure.xml` |
| `nbfx.progress` | `platform.progress` (+ `api.progress` seam) |
| `nbfx.findinprojects` | `ide.search` |
| `nbfx.findusages` (34 files) | `ide.usages` (generic engine + UI) + `java.usages` (Java search) + `api.usages` |
| `nbfx.file.actions` | `ide.file` (+ `api.views` file context) |
| `nbfx.debug` | `ide.debug` (+ `api.debug` + `java.debug`) |
| `nbfx.vcs` | `ide.vcs` (+ `ide.vcs.git` + `api.vcs`) |
| `nbfx.plugins` | `ide.plugins` (+ `api.plugins`) |
| `nbfx.build.ant` | `java.build.ant` |
| `nbfx.project.ui.java` | `java.projecttype.java` (+ `java.navigation` for `utils/TreeNav`) |
| `nbfx.project.ui.maven` | `java.projecttype.maven` |
| `nbfx.project.ui.gradle` | `java.projecttype.gradle` |
| `nbfx.project.ui.ant` | `java.projecttype.ant` |
| `nbfx.structure.java` | `java.structure` (+ `java.model`) |

**CJAP additions are not renames:** `api.product`, `api.layout`, `api.content`, `api.docking`, `api.theme`,
`api.workspace`, `api.diagnostics`, `api.extensions`, `platform.product`, `platform.docking` (rename of
`platform.workspace`), `platform.design`, `platform.diagnostics`, `platform.extensions` and
`platform.workspaces` are new modules in the platform cluster. Their consumers are the reference product and
the four M0 scenarios; no IDE module is required.

The table is **total**: every current module and every root-package class has exactly one target. The
tree's current counts are generated in [`figures.md`](figures.md); do not hand-type them. A reverse index
(target ← sources) is added when the split starts; a target with neither a source nor a "new" note is a bug
in the table.

The rename (`refactor/module-names`, landed) was one step, mechanical in *code*, and it ran **before** the
API split so the API modules got the final names. It was **not** behaviour-free: a module code-name change
moves the `NbPreferences` root, the `Modules/<code-name>` layer namespace, the autoupdate id and the
cluster/guard paths. Pre-1.0 that is allowed (no released version ⇒ code-name churn is permitted); the rule
to record is **code-names freeze at 1.0**, and the step adds a settings/layer round-trip test before and
after.

## 8. Data and compatibility

- **Project properties** keep the NetBeans names (`javac.classpath`, `run.classpath`, `javadoc.*`, …) so
  Ant/Maven/Gradle projects round-trip; the customizer is the only FX part.
- **Project type ids are user data.** An existing project stores `<type>` in `nbproject/project.xml`
  (J2SE: `org.netbeans.modules.java.j2seproject`). Our modules may be renamed, but the *provided project
  type id* and the `javafx.enabled` property must match the NetBeans convention exactly, or every existing
  project stops opening. This is a hard rule, not a preference.
- **nb-javac duplicates JDK types.** The IDE can run on nb-javac, which bundles its own
  `javax.lang.model` classes; never compare element/modifier identity across the semantic boundary —
  convert by name (Appendix A.4, `java.elements.SourceModifiers`).
- **Preferences** keep the NetBeans nodes where a reused headless module owns them; nbfx-specific keys use
  `nbfx.<capability>.<key>`. The project-problems “show this warning again” preference is
  `nbfx/project/problems/showAgain`. Module code-name changes move `NbPreferences` roots: covered by a round-trip
  test in `refactor/module-names`, and code-names freeze at 1.0.
- **Formats**: we *read* `.nps`, `.hprof`, `.jfr`; we write only formats we own or that are public.
- **Keymap/breakpoints/platform storage** stay in the platform storage; the UI reads/writes them.
- **Debuggees/VCS/native tools** are launched through `api.execution` (PTY by default for run), so no
  module starts processes itself.

### 8.1 Baseline (the compatibility contract)

The plan stated none of this; a plugin author and the CI both need it.

| Item | Value | Consequence |
|---|---|---|
| **Minimum JDK** | **25** (LTS) | every nbfx module compiles with `javac.release=25` (as `lib.javafx` does today) → class file 69 |
| **JavaFX** | **27** (`libs.javafx/javafx-sdk.properties`, a pinned OpenJFX SDK per platform) | jars fetched into `libs.javafx/release/modules/ext/` at bootstrap: `javafx.base`, `javafx.graphics`, `javafx.controls`, `javafx.fxml`, `jfx.incubator.richtext`, `jfx.incubator.input`; **no `javafx.web`** (licence and size, [Appendix G](appendix/G-licences-and-notices.md)) |
| **FX internals** | `platform.editor` uses `com.sun.jfx.incubator.scene.control.richtext.{RichTextAreaSkinHelper,VFlow,CaretInfo}` | reachable today because the FX jars sit on the **classpath (unnamed module)**; if FX ever moves to the module path, the launcher must add `--add-exports javafx.controls/com.sun.jfx.incubator.scene.control.richtext=ALL-UNNAMED` — centralised in one launcher config, never scattered |
| **JPMS posture** | NetBeans module system on the classpath; FX is an autoload module (`is.autoload=true`) started by `launcher.FxGuiRunLevel` (`Application.launch`) | no module-path requirement today; a future `jpackage`/`jlink` step must revisit this ([§11 W10](PLAN.md)) |
| **Profiler** | **agent-free** | the NetBeans profiler agent cannot read class files newer than **55 (JDK 11)** while the target is JDK 25 → profiling = JFR + bundled async-profiler + a JMX sampler. Record this, or someone will "fix" it by re-adding the agent |
| **Test JVM** | Headless glass (§10.3) | FX tests run without a window in CI; no Monocle |

Checked by `check-baseline` (§9): one `javac.release` across nbfx modules; no `javafx.web` in the bundle; the
launcher's `--add-exports` list is empty today and lives in one file.

## 9. Guardrails (structural, in the build)

The rule is [Appendix A](appendix/A-toolkit-policy.md); this is the implementation. **Status is honest**:
the checks marked **exists** run today (`check-purity.xml` has `check-sources`, `check-java-source`,
`check-languages`, `check-naming`, `check-namespace`, `check-layers`, `check-api-isolation`, `check-appshell`,
`check-dependencies`, `check-jars`, `check-packaging`, `check-figures`, `check-budget`, `check-baseline`,
`check-logging`; the root `ant guards` target adds `check-api`); the rest are `pending` with the step that
lands them — a pending check is not a guardrail until `feature/ci` runs it (§11 W0/W12).

| Target | Status | Mechanism | Fails when |
|---|---|---|---|
| `check-sources` | **exists** | import denylist + per-module allowlist | a forbidden import family outside its declared owner |
| `check-dependencies` | **exists** | walk each `project.xml` graph | a forbidden NetBeans UI module |
| `check-layers` | **exists** (W1.7) | compare every nbfx module dependency with the cluster order | an upward nbfx edge (`ide` → `platform`, `platform` → `ide`, …) |
| `check-api-isolation` | **exists** (W1.7); W2a extends it to the tier graph | T1/T2-FX/M modules may depend only on API modules in the same or a lower cluster, plus libs/upstream APIs; T2/M may not depend on T0; T0 may depend on anything | an API module depends on an implementation module, or a published API depends on a T0 package |
| `check-appshell` | **exists** | source scan of `nbfx-platform` modules | an AppShell module imports project/IDE/Java/JavaFX-usage/parsing types |
| `check-platform-delivery` | **exists** (W1.7) | the platform-only configuration selects no `nbfx-ide`/`nbfx-java` cluster, and the platform cluster contains no IDE/Java jars and does contain `platform.shell` | an IDE/Java cluster or module leaks into the platform deliverable |
| `check-jars` | **exists** (the current four cluster directories; `jdeps` + `nbfx-javafx` pending) | jar listing (bundled classes) on the cluster directories of the selected deliverable; `jdeps`/`nbfx-javafx` when the cluster lands | a reference/bundle of a forbidden package outside an allowed tier or exemption |
| `check-packaging` | **exists** (extend to the retirement matrix and per deliverable) | the retirement matrix (absent modules per milestone); the platform artifact must not contain `nbfx-ide`/`nbfx-java` | a retired module reappears in the distribution, or an IDE module appears in the platform artifact |
| `check-figures` | **exists** | `ant -f check-purity.xml check-figures` → `java docs/plan/tools/Counts.java --check` | stale figures, a hand-typed count ([`figures.md`](figures.md)) |
| `check-java-source` | **exists** (W1) | `org.netbeans.api.java.source`/`libs.javacapi` only in the `java.*` semantic modules | imported anywhere else (Appendix B.5) |
| `check-languages` | **exists** (W1) | `LanguageGuard` rejects concrete `java`/`css`/`xml`/`fxml` branches in `platform.editor`; providers are language-scoped through `SyntaxDecoratorFactory`, and unknown extensions get a plain-text decorator (Appendix I.3/I.4) | an `if (java)` in the core, or an unknown language falling back to Java |
| `check-api` | **exists** (type snapshot); W2a/W2b extend it | exported set ⊆ `arch.xml` set; governed module has `apichanges`/`.sig`; contract-complete modules only; dependant spec versions exist; the API tier is read from `nbproject/nbfx-policy.properties`, not from a cluster | a subtree export, a missing `arch.xml` `<api>` entry, a signed stub, or a tier inferred from `nbfx-api` |
| `check-naming` | **exists** (W1) | no `Fx*`/`Impl`/`Object`-factory in public API; `LayerPaths` is the only shared constants class | a forbidden public name |
| AppShell conformance | **exists** (first slice, W1.7/W3) | platform-only fixture asserts no IDE class is loadable, the default `ShellApplication` starts, and exercises the action registry/context, property sheet, progress, output and wizard registry; grows with the W3 services, starting with generic shell chrome (menus/toolbars/status/application menu/branding), then nodes, dialogs, terminal, quick search, theme, credentials, favorites, templates. M0 adds an **API-only downstream fixture** that implements the plugin extension points with API/SPI imports only | a service cannot be used without IDE modules, downstream must subclass `ShellApplication` for standard chrome, or an extension point needs a T0 import |
| `check-namespace` | **exists** (W1.6); W2a extends it to the tier metadata | `NamespaceGuard` enforces module code names, directories and API/SPI/implementation package roots; API packages are `org.netbeans.api.nbfx.*`, SPI packages `org.netbeans.spi.nbfx.*`, implementation packages `org.netbeans.modules.nbfx.*`; the tier is read from `nbproject/nbfx-policy.properties` | an old `com.gluonhq` module directory, a non-namespaced package, or an API/SPI-root package exported by a T0 module |
| `check-baseline` | **exists** (W1) | one `javac.release`; no `javafx.web`; one `--add-exports` file (§8.1) | a drifting JDK/FX/class-file baseline |
| `check-i18n` | pending (W4) | every user-visible string is an `NbBundle` key in `Bundle.properties` | a missing key, a hardcoded string |
| `check-bundles` | **exists** (W1.7) | `BundleGuard`: every literal key passed to `NbBundle.getMessage(X.class, "key")`, directly or through a one-line `message(key)` helper, exists in the `Bundle.properties` of `X`'s package | a key stranded in another module after a class moved (a `MissingResourceException` at run time) |
| `check-logging` | **exists** (W1) | no `System.out`/`printStackTrace`; `Logger` named after the module | a stray print |
| `check-lookup` | pending (W3) | the `Lookups.forPath` invocation count is constant across N user actions (Appendix E.5) | a per-action layer lookup |
| leak test | pending (W3) | open/close a view N times; listener count returns to baseline and the view is weakly reachable (Appendix E.2) | a leaked subscription |
| `check-licences` | pending (W10) | every bundled jar/native has a `NOTICE` entry; `javafx.web` absent (`LICENSE`/`THIRDPARTY` present) ([Appendix G](appendix/G-licences-and-notices.md)) | an unnotified bundle |
| `check-budget` | **exists** (W0) | startup, "usable", first completion, module count, memory | >20 % regression vs the milestone baseline |

The grep-only `check-jars` now covers the nbfx cluster directories of the selected deliverable for bundled
`javax.swing/` and `java/awt/` classes; it still cannot see a class that merely imports a JDK Swing type,
which is the gap `jdeps` closes. `nbfx-javafx` is scanned when its first module lands.

## 10. Roadmap

M0 stays at **2026-12**. The milestone dates are unchanged; M0 is re-scoped to include the API-contract work
and the shell/window/workspace public surface. M1 stays at **2027-03** and carries both the remaining AppShell
services and IDE core. If M0 or M1 does not fit, that is a cut-list decision or an explicit plan change — not a
pre-emptive date move.

| Milestone | Target | Content | Exit |
|---|---|---|---|
| **M0 — Foundation + plugin contracts + CJAP** | **2026-12** | all W2a contract and W2b governance work; **CJAP-0..CJAP-8** (§10.5): product descriptor/identity, product-owned layout and dock runtime, `ShellProvider`/`ShellFrame` and slots, theme/brand/design system, content/documents/sources, window/tabs/persistence, services/extensions, NBM composition/build/productization, reference product and scenario conformance; options, wizard, status, property/nodes, shell/window/workspace contracts; `api.file` dissolution; progress, theme, output, launcher, packaging | the walking-skeleton scenario runs on a real Ant/J2SE fixture; platform-only distribution starts without IDE modules; **CJAP scenarios** (§10.5.7) build and run on the platform-only distribution with only API/SPI imports: a live-data cockpit, an architecture/knowledge workbench, a document editor and a geospatial/EO workbench; a reference product can define its own layout, replace the shell and design system, switch theme/brand, open sources, move/float content and restore a session; product/scenario tests show no T0 imports, no platform feel, no feature packs, and NBM modules/clusters/kits as the sole composition; all guards green; budget baseline recorded; contract modules complete and signed |
| **M1 — AppShell services + IDE core + CJAP adoption** | **2027-03** | Finish CJAP adoption in real products and the remaining AppShell services: `platform.editor` consumer migration; dialogs/output/settings/search/quicksearch/execution/templates/credentials/favorites/indexing; terminal scope/parser. IDE core: project model, project kind/build extraction, editor (core + Java), structure, search, usages (generic + Java), file actions, VCS+Git, diff, local history, tests **UI**, libraries, task list/bookmarks, plugins UI; migrate the remaining UI waves onto CJAP `NodeModel`/content/actions | every service is platform-only and covered by the conformance fixture; no product/IDE consumer imports a T0 package outside a declared friend; `api.dialogs`, `api.output`, `api.settings`, `api.search`, `api.execution`, `api.templates` are complete and signed; open/edit/search/find/commit/run-tests in FX on a J2SE project; every explorer panel renders through `api.nodes` (except popups); real product migrations use CJAP with zero T0/patches; the M1 rows of the retirement matrix absent; guards green |
| **M2 — Java tooling** | **2027-07** | project types (J2SE/Maven/Gradle/Ant), Java Platforms, editor intelligence (goto, usages, hints, refactoring, codegen, Javadoc), debugger, profiler, Java tests engines/coverage, terminal | daily Java work on a Maven **and** an Ant project; the M2 rows of the retirement matrix absent; guards green |
| **M3 — JavaFX usage** | **2027-09** | JavaFX project, FXML editing, SceneBuilder | a JavaFX project opens, edits FXML, and runs; `javafx.enabled` round-trips |
| **M4 — Breadth** | **2027-12** | i18n, beans, JShell, remote debug/profiler, export/import, accessibility, multi-window, module graph view, OS bundles/installers (jpackage, Decision 19) | the intended feature scope is present; guards green; a11y pass recorded |
| **M5 — Ecosystem** | **2028** | plugin API hardening, compatibility reports, update centers, docs/tutorials | a third-party plugin builds against the published API and is published |

### 10.1 Critical path

The chain that decides the dates; everything else can slip around it:

```
feature/walking-skeleton → feature/ci → refactor/guard-java-source → refactor/api-naming → refactor/module-names → refactor/api-split
  → refactor/api-contracts (options/wizard/status/property/nodes) → refactor/shell-window-contract
  → refactor/workspace-public-surface                   → refactor/editor-spi
  → feature/appshell-conformance (API-only)             → M0
  → refactor/editor-consumers                           → feature/dialogs/output/settings/search
  → feature/execution                                   → feature/terminal (M2)
  → feature/projecttypes.java (J2SE)                    → feature/debugger (java.debug)
```

The platform branch is now on the critical path for M0: the plugin contracts (options, wizard, status,
property/nodes) and the shell/workspace public surface gate the platform deliverable. The editor branch
(`platform.editor` → `java.editor`) and the project branch (`api.project` → `java.projecttype.java`) run in
parallel after the contract work; they meet at `feature/build-run`. M1 (AppShell services + IDE core) is
gated by the editor consumer migration; M2 ("daily Java work") is gated by `feature/debugger`.

The **platform-deliverable path** after `refactor/api-split`:
`refactor/api-neutral → refactor/api-clusters → refactor/appshell-boundary → refactor/api-contracts →
refactor/shell-window-contract → refactor/workspace-public-surface → feature/appshell-conformance`.
W2a (contract completion) must land before W2b (governance/sigtest); governance for a `partial` module is
deferred, not faked.

The **CJAP platform path** is M0-critical after the W2a contracts and runs in parallel with W2b governance:

```
refactor/cjap-0-contracts
  → refactor/cjap-layout              (#104 phases 0–2)
  → refactor/cjap-product-shell       (Product, ShellProvider/ShellFrame, slots)
  → refactor/cjap-theme-design        (theme, brand, ThemeScope, platform.design)
  → refactor/cjap-content             (Content, Document, sources, nodes, render)
  → refactor/cjap-window              (groups, tabs, float, persistence)
  → refactor/cjap-services            (settings, dialogs, workspace, extensions)
  → feature/cjap-build                (NBM clusters/kits, wrappers, packaging)
  → feature/cjap-conformance          (reference product + scenario fixtures)
  → M0
```

W2b governance signs the M0 API set after CJAP-4 and before CJAP-8. No CJAP API is published stable
before the reference product and scenario fixtures pass.

Two upstream prototypes run in parallel with the critical path and are **not** allowed to delay it:
`chore/upstream-module-tools` (H.6, portable `nbbuild` checks → `nbfx-tools/`) with `refactor/guardrails`, and
`spike/java-source-headless` (H.1) with `refactor/java-plumbing`; `spike/progress-neutral-spi` (H.2) is the M0
upstream win.

### 10.2 Cut list (in cut order)

If a date is missed, cut in this order; each cut is a plan change, not a silent slip:
1. **M4 breadth** — JShell, beans/i18n tooling, module-graph view, remote debug/profiler, multi-window.
2. **M3 SceneBuilder** — FXML editing stays; the embedded SceneBuilder editor goes.
3. **Terminal** — `api.terminal`/`platform.terminal` stay at M2; if M2 slips, M4. Process execution stays.
4. **Profiler** beyond JFR sampling; heap-dump analysis visualisation.
5. **Non-Git VCS** providers.
6. **Maven/Gradle** project types — J2SE + Ant first, Maven/Gradle later (the M2 exit changes to "Ant and
   J2SE", the original JavaFX-cluster scope).
7. **M1 breadth** — credentials/favorites, then templates, then quicksearch.
8. **CJAP scenario breadth** — keep CJAP-0..CJAP-7 and the reference product; move individual workbench
   fixtures to M1 if necessary. The product surface, NBM composition and reference product are not cuttable.
Not cuttable: the walking skeleton, the guards, the API split, the **AppShell module boundary**, the
**M0 plugin contracts**, the CJAP platform surface/layout/theme/reference product, the editor core, the J2SE
project type. The platform **distribution** (source/binary
artifacts) may follow the IDE if dates slip; the module boundary and the plugin contracts may not.

### 10.3 Test kit and test gate (implemented before W2a)

- **FX headless**: **glass headless** (`-Dglass.platform=Headless -Dprism.order=sw`), already used by the
  platform and shell modules; no test opens a real window in CI. Monocle is not bundled and not needed.
- **UI**: TestFX (`FxRobot`) only for shell scenarios; the W0 scenario is service-level (no UI events).
  Use `org.testfx:testfx-core:4.0.19-gluon` (the Gluon build) with the Headless platform; official TestFX
  still pulls in Monocle, which nbfx does not use.
- **QA placement**: IDE end-to-end scenarios live in the IDE cluster's test module (`ide.workbench` or a
  test-only IDE module) — not in the platform launcher; platform modules keep service tests, and the
  AppShell conformance fixture lives with the platform. `<test-dependency>` may cross layers, is never a run
  dependency and the test artefact is not shipped; the graph guard treats test edges separately. The test-only
  `nbfx-qa` cluster exists: `nbfx-tests/nbfx.test.fx` holds the shared `JavaFxTestSupport`, and the cluster is in
  `clusters.config.full.list` for test dependencies but not in the product `clusters.config.nbfx.list`, so it is
  never shipped.
- **CJAP gates**: the reference product and four scenario fixtures (§10.5.7) run on the platform-only
  distribution with API/SPI imports only. Separate checks cover: product descriptor/duplicate detection;
  product-owned layout and zero-content layout; custom `ShellFrame` and default-shell slots; theme mode/accent,
  `ThemeScope`/`HostTheme`, detached/dialog/popup and contrast; design-system restyle without `!important`;
  sources/file/URI/drop; content move/float without node recreation; background task cancellation;
  layout/content migration; NBM cluster/kit closure and plugin-dialog grouping; no feature-pack manifest;
  no `DataObject`/`DataNode`/T0 imports in product/scenario modules; a11y, keyboard, reduced-motion and
  performance/leak budgets.
- **Harness**: NetBeans `nbjunit` (the test-file count is in [`figures.md`](figures.md)) + `nbbuild` `sigtest` targets for the
  governed API modules.
- **All unit tests are a PR gate.** `ant test` discovers every module under `nbfx-*/*` and runs its
  `test-unit` target. Modules without `test/unit/src` no-op, so the gate has no hand-maintained module list
  that can drift when a module is renamed. `-Dtest.modules=nbfx-platform/*` narrows the run for the local loop.
  CI runs all of them on every PR and on `main`; a failure uploads the module JUnit XML.
- **Scenario is part of the suite.** The headless IDE `ScenarioTest` lives in the IDE test module and is one
  of the `test-unit` runs; it proves the module system, layer, launcher and fixture project still work
  together. The platform shell smoke and AppShell conformance fixture are separate runs on the platform
  deliverable. CI does not repeat them in a second step.
- **Required test types**: unit (model, `M` modules), contract (threading per SPI, layer writer/reader), leak
  (open/close, Appendix E.2), budget (startup/usable/first completion, `check-budget`), smoke (walking
  skeleton, W0), AppShell conformance (platform-only), API-only downstream fixture (plugin contracts), and a
  project-problems test that the nbfx `ProjectProblemsImplementation` wins, the alert and customizer dialogs
  open with the expected problems, and the alert/resolver-list UI creates no Swing dialog. Dialogs opened by
  upstream resolvers (Ant Library Manager, variables customizer, file choosers, Maven platform customizer)
  remain Swing until those resolvers are replaced.
  Baseline to beat: **79 test files, 33 of 63 modules with tests, zero signature tests, headless FX tests
  present** — state the numbers in the W2 acceptance.
- **Fast loop**: `nbfx.overlay=symlink` and `ant module -Dmodule=<cluster>/<module>` (PR #8) build one module in
  seconds; `ant test -Dtest.modules=<cluster>/*` runs its tests. CI and the local loop use the same targets,
  so the loop and the gate cannot diverge.

### 10.4 Owners and capacity

A plan without owners is a wish. Every step in §11 must have an owner and a size (S/M/L) before M0 starts;
the table is maintained in the issue tracker, not here. Until then, no step is "in progress".

### 10.5 CJAP — platform delivery readiness (M0)

**CJAP is the name of the nbfx platform deliverable**, not a separate specification, runtime or product. It
makes the AppShell usable as the foundation of real JavaFX products without importing platform
implementation packages, subclassing a product-specific shell, or accepting the platform's default look.
The task-based implementation plan is
[`cjap-shell-ui-implementation.md`](cjap-shell-ui-implementation.md); the target API/reference is
[`../reference/cjap-shell-ui.md`](../reference/cjap-shell-ui.md).

#### 10.5.1 Acceptance

A product can:

- build and package on a platform-only distribution;
- provide a product descriptor (id, name, version, vendor, icons, license, About, associations);
- own its layout and, if desired, its entire `ShellFrame`;
- use a product theme, accent scheme and brand that survive theme switching;
- use or replace the neutral default design system;
- open files/URIs/drops as content, host arbitrary documents/views/tools, and move/float content without
  recreation;
- restore layout, content and per-content state;
- use NBM modules/clusters/kits as the only composition model;
- use only API/SPI, never `org.netbeans.modules.nbfx.*` or `DataObject`/`DataNode`;
- be embedded in another JavaFX host without taking over its scene or theme.

#### 10.5.2 Architecture

```
product / distribution
  product descriptor, NBM clusters/kits, packaging, update

product composition
  ShellProvider / ShellFrame / default shell / slots / brand chrome

services and extensions
  settings, dialogs, workspace, content, plugin lifecycle, diagnostics

presentation
  Theme, product style, component tokens, design system

actions, views, nodes, editor
  action registry/context, view registration, NodeModel, Document

content and routing
  Content, ContentFactory, ContentState, sources, persistence

docking runtime
  DockRuntime, Region, DockGroup, DockHost, controller, focus

layout and policy
  LayoutSpec, RegionSpec, DockGroupSpec, LayoutNode, DockPolicy

declarative metadata
  annotations, layer XML, registries, validation
```

Lower layers never depend on higher layers. Product modules import API/SPI only.

#### 10.5.3 Product surface

`api.product` (M) provides:

- `Product`/`ProductProvider` — exactly one per distribution, no priority;
- `ProductIdentity`, `ProductIcons`, `ProductStyle`, `DesktopAssociation`, `AboutInfo`;
- immutable metadata and stable string ids for theme/layout/shell/chrome policies;
- no feature-pack API. Product composition is NBM modules/clusters/kits.

`api.shell` (T2-FX) adds:

- `ShellProvider`/`ShellFrame` — product-owned visual shell;
- `ShellContribution`/named slots for the default shell (`BRAND`, `MENUBAR`, `TOOLBAR`, `CONTENT_HEADER`,
  `STATUS`, `EMPTY_STATE`, `ABOUT`);
- `WindowDecoration` and narrow `ShellWindow`/`ShellContext` facades;
- the custom-shell value boundary: a custom frame is a visual adapter over `ShellRuntime`/`DockRuntime`;
  services-only mode is explicit when the product owns layout too.

Product identity is a singleton. Duplicate providers fail. Product family/variant metadata is build-time;
NBM clusters/kits select the modules.

#### 10.5.4 Layout and docking (#104)

Adopt the layout model of [gluonhq/nbfx#104](https://github.com/gluonhq/nbfx/issues/104):

- `api.layout` (M): `PaneRole`, `ViewArea`, `ViewAreaKind`, `DockGroupId`, `SlotId`, `PresentationId`,
  `LayoutSpec`, `LayoutNode`, `DockGroupSpec`, builder, XML, registration/discovery, validation and
  normalization; executable `DockPolicy` lives in `api.docking`.
- `api.docking` (T2-FX): `DockPolicy`, `DockPolicySpec`, `DockRequest`, `DockDecision`, `DockResult`,
  `DockModifier` landed in 1.0; public `DockHost`/`DockController` and presentation contracts follow.
  `api.content` supplies `Content`, `ContentFactory`, `ContentState`, transfer and focus.
- `platform.docking` (T0; renamed from `platform.workspace`): internal runtime, groups, hosts,
  split/float, anchors and persistence.

Rules:

- product layout is the default; platform layout is a neutral fallback;
- well-known regions are neutral `RegionType` registrations, not framework ontology;
- no framework action assumes product region ids;
- zero-content layouts are valid;
- layout and content persist separately; old sessions migrate once;
- `PaneRole`/`ViewArea`/`Docking`/`AppState` remain compatibility adapters with a dated removal.

#### 10.5.5 Theme, brand and default design system

`api.theme` (M/T2):

- `Theme` (mode + accent + stylesheets + typed `ThemeTokens`);
- `ThemeManager` (themes, mode, accent, attach to window/scene, `ThemeScope`);
- `@ThemeRegistration`, `ThemeScope`, `HostTheme` for embedded/scoped content;
- `NbfxTheme` becomes internal implementation, no static public API.

Layers and order:

1. component token defaults;
2. active theme;
3. product brand/style;
4. plugin style.

`platform.design` (T0, friend-only package, no public API) provides a neutral, replaceable default
design system: shared control stylesheet and kit classes/factories for controls, cards/drawers,
notifications/empty states, tables/trees/tree-tables/lists, density/typography, icons/focus and
accessibility. The default shell and `platform.nodes` property sheet use it; products restyle kit
classes with later product stylesheets (no `!important` hacks) or replace the shell entirely, and
product code never imports platform control classes.

#### 10.5.6 Content, documents, sources, windows

- `Content`/`ContentFactory`/`ContentState`: stable node, lifecycle, multi-instance, move/float without
  recreation, separate state store.
- `Document` capabilities + `DocumentType`/`EditorProvider`: optional file, text/navigable/preview/state
  capabilities, non-file/untitled/generated documents; `EditorDocument` becomes an adapter.
- sources: `ContentSource`, `SourceHandler`/`FileOpenHandler`, `DropHandler`; file/URI/stream/text/multi-file,
  async, cancellation, unknown-source fallback.
- rendering/overlays: content may own an AnimationTimer/Canvas/SubScene/3D renderer, HUD/overlay nodes,
  suspend/resume; theme changes deliver tokens, not content rebuild.
- `api.nodes`: `NodeModel`/children/explorer context + public `NodeView` tree/list/tree-table/table with
  custom cells, DnD, inline rename, multi-select, grouping/filter/sort and a11y.
- tabs/groups: recursive groups, pinned/preview, tab/group metadata, per-content state, float/redock,
  recently closed, layout/content stores and migration.
- tasks/diagnostics: per-content background tasks, cancellation on close/unload, bounded event/source-health
  log with redaction and batched UI updates.

#### 10.5.7 Usage scenarios (M0 acceptance)

The M0 scenarios are named by usage, not by downstream project:

1. **Live-data cockpit** — multi-target tabs, live metrics, charts, per-target workspace, dynamic views,
   status/diagnostics, context-sensitive commands.
2. **Architecture/knowledge workbench** — workspace open/recent, model tree, inspectors, checks/findings,
   documents/preview, perspectives/layout presets.
3. **Document editor/vault** — pinned tabs, recursive split groups, per-note state, palette/quick open,
   external-change handling, plugin unload, scoped theme.
4. **Geospatial/EO workbench** — globe/map content, HUD/overlays, drawers, timeline, source import, typed
   theme tokens, accent schemes, content-owned render loop, gesture routing, frame budget.

Each scenario is a platform-only fixture or an API-only product harness. Full downstream migrations are M1;
M0 proves the platform surface and the reference product, not every product's feature parity.

#### 10.5.8 NBM composition

Composition is NBM modules, clusters and kit modules — the only source for M0:

- NBM module dependencies define closure;
- clusters define distribution;
- kit modules group modules as one plugin-dialog feature (`AutoUpdate-Show-In-Client`);
- product variants select cluster/kit sets and product metadata;
- `product.yaml` drives identity/packaging, not the module graph;
- no feature-pack manifest, registry, installer, `FeaturePackId`/`FeaturePackInfo` or parallel dependency
  graph;
- feature packs are deferred; a future pack layer must remain a manifest above NBM.

Classpath/embedded/app-plugin modes remain explicit non-NBM modes for libraries and custom shells; they do
not get NBM kit/update semantics.

#### 10.5.9 CJAP stages in M0

| Stage | Deliverable | Exit |
|---|---|---|
| **CJAP-0** | architecture/contracts, module names, product metadata schema, API/SPI/implementation rules, compatibility policy | decisions recorded; reference product sketched; no T0 imports |
| **CJAP-1** | #104 phases 0–2: layout model/builder/XML/validation, `DockRuntime`, content/state, legacy adapters, product layout provider | zero-content layout renders; current UI runs through the new model; no hardcoded panes |
| **CJAP-2** | `Product`/`ShellProvider`/`ShellFrame`, default shell, slots, window/decoration, embedded mode, family/variant, NBM cluster/kit selection | product-native shell; brand bar without T0; four variant configs from one family |
| **CJAP-3** | `api.theme`, theme manager, mode/accent, typed tokens, `ThemeScope`/`HostTheme`, `platform.design` | live theme on main/detached/dialog; scoped/embedded; default shell usable out of the box |
| **CJAP-4** | content/documents/sources/dynamic views, render/overlay contract, tasks/diagnostics, `api.nodes` renderer | document, cockpit and globe content models work; stable nodes; sources import |
| **CJAP-5** | transfer, float/redock, presentations, focus, multi-window, tabs/pins, layout/content stores, migration | recursive groups, pinned, restore, missing-content/monitor recovery |
| **CJAP-6** | settings/dialogs/output/workspace/diagnostics, extension ownership/invalidation, app-plugin/NBM/ServiceLoader policy | product services work; plugin unload no ghosts; no feature packs |
| **CJAP-7** | downstream template, NBM wrapper generator, product metadata, packaging, cluster/kit validation, update center, compatibility matrix | product-only distribution builds; no post-processing; kit module groups a feature |
| **CJAP-8** | UX/a11y/perf audit, reference product, four scenario gates, docs/playbooks | reference product hides platform feel; scenarios pass with zero T0/patches |

**Current status (2026-12-20):** the shell/UI foundation is landed through CJAP-0/CJAP-1/CJAP-2/CJAP-3
and parts of CJAP-4/CJAP-5 (layout/resource/product contracts, runtime product/neutral layout
selection with legacy fallback, product descriptor loading/provider generation/family-variant
metadata and NBM cluster/kit selection plan/runtime composition with shell presentation and
`ShellContext.product()`, `api.docking` policy/request split and `platform.docking` rename from
`platform.workspace` (all docking gesture routes now send composition-mapped logical areas through
`DockRoles.layoutRole`; floating/area-less target semantics are documented), declarative
regions/profiles/contributions/action references, DockRuntime/content/view/editor adapters, drop
routing, window lifecycle/custom windows/policies/undo, multi-window session persistence and
focus/window commands, plus embedded shell mode without stage/theme/session takeover, and the
complete CJAP-3 T6 surface: theme foundation/design system, scoped status hosts and overlays/HUD).
CJAP-4/CJAP-5, CJAP-6, CJAP-7 and CJAP-8 remain; see `cjap-shell-ui-implementation.md` §0 for the
phase breakdown.

#### 10.5.10 M0 exit for CJAP

- CJAP-0..CJAP-8 complete.
- A platform-only distribution starts with no IDE modules.
- A reference product and the four scenario fixtures run with API/SPI only.
- The default shell is usable out of the box; a product can replace the shell, layout, theme, brand and
  design system without T0 imports.
- No CJAP feature packs; NBM modules/clusters/kits are the sole composition.
- No nbfx API/UI imports `DataObject`/`DataNode`/`openide.loaders`; the bridge remains for NBM compatibility.
- No `org.netbeans.modules.nbfx.*` imports in product/scenario modules.
- All guards, budget and a11y checks green.

#### 10.5.11 Explicit deferrals

- feature packs and any pack manifest/registry/installer;
- a standalone CJAP specification;
- loader-free platform distribution;
- full product feature parity in M0 (M1 adopts the platform; Java/IDE services continue in M1);
- language/editor intelligence beyond the M0 `Document`/`EditorProvider` and language SPI (M1/M2).

---

## 11. Workstreams (the work, sliced)

Each workstream is a branch family; each step lands alone. **Order inside a workstream matters; across
workstreams only the stated dependencies do.**

### 11.0 Definition of done (every step, no exceptions)

1. **Scope** — one concern, one sentence; no drive-by refactors.
2. **Acceptance test** — named, added in the same commit, failing before the change.
3. **Guards green** — the §9 checks, plus `check-figures` when a number changed and `check-baseline` when a
   build setting changed.
4. **Docs** — the module's `arch.xml`/`apichanges.xml` entry when a public type changed; this plan updated when
   a rule or a figure changed.
5. **Rollback** — revertable without touching later steps; no half-migrations.
6. **Green trunk** — after every integration commit the application still **starts, opens a file, edits it,
   builds and runs**. A refactor that leaves the app unusable for more than one step is rejected; the module
   being replaced stays in the distribution until its replacement passes the scenario.

### 11.0.1 Acceptance per workstream (the evidence that closes it)

| Workstream | Acceptance |
|---|---|
| W0 walking skeleton | the scenario (open → edit → build → run → output → commit) runs on a J2SE project; budget baseline recorded |
| W1 containment/naming/split | `check-java-source` green with the 4-module allowlist; no `Fx*` in an exported package; all consumers compile after `api-split`; layer contract test green; `check-jars` scans the cluster set |
| W1.5 full test gate | `ant test` discovers every nbfx test module; all unit tests and the headless scenario pass on `main`; the full suite is a required CI check; no hardcoded module list |
| W1.6 namespace alignment | all module code names are under `org.netbeans.modules.nbfx.*` / `org.netbeans.libs.nbfx.*`; directories use `nbfx.` (libraries `libs.nbfx.`); API packages are `org.netbeans.api.nbfx.*`; SPI packages are `org.netbeans.spi.nbfx.*`; implementation packages are `org.netbeans.modules.nbfx.*`; no live `com.gluonhq` module directory remains |
| W1.7 platform boundary/API clusters | APIs live in their domain clusters and `nbfx-api` is gone; `ant platform-build` produces a platform-only distribution whose default `ShellApplication` starts; `ant appshell-conformance` passes; `check-appshell`, `check-platform-delivery` and `check-api-isolation` are green; the IDE scenario is green |
| W2a contract completion | every M0 extension point (options, wizard, status, property/nodes) has its implementable type in the API/SPI packages; consumers import only API/SPI; an API-only downstream fixture compiles; `partial` modules are listed with a removal milestone |
| W2b governance | every **complete** governed module has `arch.xml` + `apichanges` + a `sigtest` target; incomplete modules are `devel` with a named exemption, not signed; spec-version guard green; exemption/friend register has owners and dates; the language conformance fixture passes |
| W2c CJAP platform delivery | §10.5.10: CJAP-0..CJAP-8 complete; platform-only distribution; reference product + four usage scenarios (§10.5.7) with API/SPI only; custom shell/theme/design, content/sources/windows, NBM clusters/kits, no feature packs, no T0 imports, a11y/perf/leak green |
| W3a AppShell chrome | shell chrome, declarative views/panes/layouts and theme are platform-only and covered by the conformance fixture; `ActionBars` is gone; no IDE class is needed for standard chrome |
| W3b AppShell services | each remaining service is platform-only, documents its thread, disposal and lease tests, and is covered by the AppShell conformance fixture; index-on-open has progress and cancellation; every product/IDE consumer imports API/SPI only, except a declared service friend |
| W4 IDE core | the M1 scenario (open/edit/search/find/commit/run-tests) on a J2SE project; every explorer panel renders through `api.nodes` |
| W5 Java tooling | the M2 scenario on an Ant **and** a Maven project, including a debugging session |
| W6 JavaFX usage | FXML edits and runs; `javafx.enabled` round-trips |
| W7 *(withdrawn)* | — |
| W8 upstream/retirement | the milestone rows of the retirement matrix are absent (guard); `chore/upstream-sync` green |
| W9 upstream proposals | ≥1 accepted upstream change; each proposal filed with its prototype, size and fallback |
| W10 packaging | a clean machine installs, launches and passes the guards on the packaged image |
| W11 language soundness | the conformance fixture passes in CI; a second language (Groovy) is highlighted, completed and run without editing core; the PHP/web spikes decided `api.servers`; `check-languages` green |
| W12 CI | the workflow is red on a planted violation and green on the current tree |

**W0 — Walking skeleton & baseline (first on the critical path).** `feature/walking-skeleton`: make the
existing shell modules run **open → edit → build → run → output → commit** on a real Ant/J2SE project and
record the budget baseline. The skeleton is the file set that **exists today** (`figures.md`: launcher, ui,
docking, windows, menus, statusbar, output, editor, project.context, api) — **no new module, no split**.

1. **Fixture** — `nbfx-tests/fixtures/ant-hello`, adapted from
   `netbeans/ide/jellytools.ide/test/qa-functional/data/SampleProject` (J2SE Ant, `build-impl.xml` checked
   in); `hello.Main` prints `NB_FX_SCENARIO_OK`. Acceptance: `ant clean build run` prints the marker.
2. **Scenario** — `ScenarioTest` in `nbfx-ide/.../nbfx.ide.workbench/test/unit` (moved from `nbfx.launcher`) with
   test-only deps on
   `nbfx.editor`, `nbfx.run`, `nbfx.vcs`, `nbfx.output`, `project.ui.ant`: copy the fixture to a temp git
   repo, wait for the async `OpenProjects` open, edit+save, build, run (assert the marker), commit, assert a
   clean status. Headless: `-Dglass.platform=Headless -Dprism.order=sw`.
3. **Budget** — a `--budget` mode on the launcher records startup→usable, open, first editor, build; median of
   5; commit the baseline; `check-budget` compares.
4. **CI** — Linux, JDK 25: `ant bootstrap`, `ant build`, `ant test` (all nbfx unit tests,
   including the headless scenario), `check-purity` and `Counts --check`; PR template and required check.
5. **Close** — green from a clean checkout, `docs/w0-scenario.md`, a §18 row.

Acceptance: the scenario runs headless from a clean checkout, the budget numbers are recorded, and everything
else keeps the trunk green (§11.0.6).

**W1 — Containment, naming and API split.** `refactor/guard-java-source` (denylist/allowlist guard over the
current 4-module allowlist; [Appendix B.5](appendix/B-java-source-isolation.md)) → `refactor/api-naming`
`refactor/guard-java-source` (**landed**, PR #20) → `refactor/api-naming` (**landed**, PRs #21, #30 and #32: drop
`Fx*` from the remaining exported types, move processors out of exported packages, introduce
`api.layer.LayerPaths`; no behaviour change) →
`refactor/java-plumbing` (`java.model` bridge; dedupe the three in-memory-file helpers and the position
conversions) → `refactor/editor-split` (`platform.editor` / `java.editor` / `ide.editor.{xml,css}`; delivers the
`api.editor` decoration SPI + `api.language`, acceptance: XML/CSS are modules and the core contains no
language branch) →
`refactor/usages-split` (`api.usages` + `ide.usages` + `java.usages`) → `refactor/cluster-layout` (**landed**,
PRs #31 and #42: `nbfx-libs` and the transitional `nbfx-api` created; `nbfx.actions`/`nbfx.context` merged into
`platform.actions`; `nbfx.docking`/`nbfx.windows` merged into `platform.workspace`; `check-jars`/`${nbfx.dist.dir}`
scans cover the cluster set. `nbfx-javafx` is deferred until its first module lands) →
`refactor/module-names` (**landed**, PRs #34–#38) → `refactor/api-split` (**landed**, PRs #22–#28: create the
`api.*` modules; move packages **wholesale** — same package names, consumers update only their `project.xml`;
topological order: elements/file/project → editor → actions/views → root last; no shims) →
`refactor/objects-not-statics` (services with lifecycles; typed contracts; no `Lookup.forPath` per call).
The writer/reader layer contract test landed in PR #33.

**W1.5 — Full test gate (before W2a).** `ci/all-unit-tests` (**landed**, PR #70): the root `ant test` target
discovers every module with tests and runs `test-unit`; CI uses that target, uploads the module JUnit XML on
failure, and runs the headless scenario as part of the same suite. Acceptance: the suite is green on `main`,
the full run is a required check, and neither the CI job nor the local loop uses a hand-maintained module
list.

**W1.6 — Namespace alignment (before W2a).** `refactor/namespace-modules` (**landed**, PR #71) renamed module
directories to `nbfx.<module>` and code names to `org.netbeans.modules.nbfx.<module>`, with the bundled
library at `org.netbeans.libs.nbfx.javafx` / `libs.nbfx.javafx`; packages stayed unchanged.
`refactor/namespace-packages` (**landed**, PR #72) moved API packages to `org.netbeans.api.nbfx.*`, SPI
packages to `org.netbeans.spi.nbfx.*`, implementation packages to `org.netbeans.modules.nbfx.*`, and
processors to non-exported `org.netbeans.modules.nbfx.api.*` packages; `check-namespace` enforces the
contract. Acceptance: full tests and scenario green, no live `com.gluonhq` module directory, module
graph/build/patches guards green.

**W1.7 — Platform boundary and API clusters (before W2a).** This is the platform-deliverable path; the IDE
scenario remains the gate.

1. `refactor/api-neutral` (**landed**) — remove the API leaks the single API cluster hides: `api.editor` loses
   `api.project` and `api.elements`; `api.usages` loses the Java vocabulary; `api.actions` uses the neutral
   `SourceLocation` from `api.language` and loses the IDE command ids; `api.views` loses project-specific
   navigator callbacks. Split `api.elements`: neutral kinds/location/modifiers to `api.language`, Java
   conversions to `java.elements`, and the FX icon mapping to `api.editor`. Then `refactor/api-editor-neutral`
   removes the project path from `api.editor` and moves the project-aware editor scope to `ide.workbench`.
2. `refactor/api-clusters` (**landed**) — moved each API module into its domain cluster (§6.6); dissolved
   `nbfx-api`; updated `nbfx.properties`, the cluster fragment, `build.xml`, the guards, the
   launcher-cluster patch and the docs; added `check-layers` and `check-api-isolation`.
3. `refactor/appshell-boundary` (**landed**) — extracted `ide.workbench` from `nbfx.ui`; moved `nbfx.ui` → `platform.shell`,
   `nbfx.launcher` → `platform.launcher`, `nbfx.propertysheet` → `platform.nodes`, and the generic
   action-context services → `platform.shell`; added `check-appshell`; dissolved `nbfx.ui`.
4. `feature/appshell-conformance` — a platform-only fixture that starts the AppShell and exercises options,
   action context, wizards, property sheet, nodes, dialogs, progress, output, terminal, quick search, theme,
   credentials, favorites and templates. The fixture starts here and grows with each W3b service.

Acceptance: the IDE scenario is green; the platform-only distribution starts with no IDE modules; the
AppShell conformance fixture passes; `check-appshell` and `check-api-isolation` are green.

**W2a — Contract completion (before W2b, M0).** `refactor/api-contracts`: move the implementable type of each
M0 extension point into its API/SPI module and migrate consumers:

- `refactor/options-contract` (**landed, #162**) — `OptionsPanelHost` → `api.options.OptionsPanelController`, add
  `OptionsDisplayer`, validate the registration type in the processor, migrate the options window and built-in
  panels; `platform.options` is T0.
- `refactor/wizard-contract` (**landed, #181**) — `Wizard`/`WizardPanel` in `api.wizard`;
  `WizardEntry`/`WizardRegistry` are the metadata-only discovery contract; the processor validates `Wizard`
  and writes bundle-aware metadata; `WizardDisplayer` is the seam implemented by the T0 `platform.wizard`.
- `refactor/status-contract` (**landed, #185**) — merge `StatusElementHolder` into `api.status.StatusElement`;
  `StatusElementSpec` is the public metadata registration and `StatusElementEntry` the loaded instance; migrate
  the caret, line-separator and project elements; validate the registration type.
- `refactor/nodes-property-contract` — create `api.nodes` with the M0 property slice
  (`PropertyModel`, `PropertySetModel`, `PropertiesProvider`, `PropertyListener`, `PropertySubscription`,
  `SimplePropertyModel`/`SimplePropertySetModel`), move `PropertyEditor` to `api.property`, add
  `PropertyContextProvider`/`ObservablePropertyModel`, and put the property sheet on the model as its first
  consumer. `NodeModel`, `ChildrenModel`, `ChildFactory` and `ExplorerContext` land with the first explorer
  view in M1.
- `refactor/shell-window-contract` (**landed, #186**) — the shell API/SPI packages are
  `org.netbeans.api.nbfx.shell`/`org.netbeans.spi.nbfx.shell`; `WindowPaneProvider` returns a
  `WindowPaneHost`; `PaneRole` and `WindowManager` are public; `NbfxTabPane` is internal (friend-only for the
  built-in product modules); `WindowManager`/`ViewManager`/`ShellWindow` replace the product-facing static
  tab operations.
- `refactor/workspace-public-surface` (**landed, #187**) — `ViewSpec`/`ViewRegistry`/`ViewAreaRegistry` →
  `api.views`; `WindowSystem`/`WindowState`/`AreaState`/`WindowSink`/`WindowSystemListener` → `api.shell`,
  with `DefaultWindowSystem` as the service implementation; `platform.workspace` becomes a T0 module whose
  docking internals are friend-only for `platform.shell` and `ide.workbench`.
- `refactor/editor-spi` (**landed, #189**) — the language decoration/lex SPI is
  `api.editor`/`org.netbeans.spi.nbfx.editor`; `java.editor`, `ide.editor.xml` and `ide.editor.css`
  compile against the API/SPI only; `CodeEditor`/`SearchSupport`/breadcrumb widgets stay internal and
  `platform.editor` becomes T0. The consumer migration may finish in M1.
- `refactor/api-file-dissolve` (**landed, #188**) — `FileSelectionContext` → `api.views`;
  `FileTypes`/`FileIconProvider` → `api.editor` (1.1); the `api.file` module is dissolved.

Acceptance: the API-only downstream fixture implements options, wizard, status and property using API/SPI only;
no M0 consumer imports a T0 package except through a named friend; the property sheet runs on `api.nodes`.

**W2b — API governance (after W2a).** `feature/api-governance`: `arch.xml`/`apichanges`/signature tests for
every **complete** T1/T2-FX/M module, the version baseline (1.0 + bump rule) and the spec-version guard; the
audit/guard implementation (`refactor/guardrails`); the exemption/friend register with owners and dates.
Incomplete modules stay `devel` and are not signed. `feature/language-conformance`: the **fake-language
fixture** (`LanguageId("text/x-nbfx-conformance")` with decoration, completion, structure, goto and usages) —
the CI proof of the core freeze ([Appendix I.4](appendix/I-language-soundness.md)).

**W2c — CJAP platform delivery (M0).** `refactor/cjap-*` + `feature/cjap-*`: the platform surface described
in §10.5, delivered after the W2a contracts and in parallel with W2b governance. The detailed task plan is
[`cjap-shell-ui-implementation.md`](cjap-shell-ui-implementation.md); the target API reference is
[`../reference/cjap-shell-ui.md`](../reference/cjap-shell-ui.md).

Branch slices, in dependency order:

1. `refactor/cjap-0-contracts` — ADR/decision record; module names; product metadata schema; API/SPI/
   implementation rules; compatibility/adapters; no behaviour change.
2. `refactor/cjap-layout` — `api.layout` model/builder/XML/validation; `DockRuntime`, regions/groups,
   content/state, legacy adapters; `platform.docking` rename; product layout provider; zero-content layout
   test.
3. `refactor/cjap-product-shell` — `api.product`; `ProductProvider`/`Product`; `ShellProvider`/`ShellFrame`;
   default shell; slots; window/decoration; embedded mode; product family/variant; NBM cluster/kit metadata;
   no feature packs.
4. `refactor/cjap-theme-design` — `api.theme`; `ThemeManager`; mode/accent; `ThemeTokens`; `ThemeScope`/
   `HostTheme`; `platform.design` neutral component kit; default shell/nodes use it; product restyle test.
5. `refactor/cjap-content` — `api.content`/`Document`/`EditorProvider`/sources/drop; dynamic views;
   `api.nodes` renderer; content-owned render/overlay contract; tasks/diagnostics; `platform.diagnostics`.
6. `refactor/cjap-window` — transfer/float/redock/presentations/focus; recursive groups, pinned/preview,
   per-content state; layout/content stores and migration; multi-window.
7. `refactor/cjap-services` — `api.settings`/`api.dialogs`/`api.output`/`api.workspace`; settings/notifications/
   exception/About/file chooser/close guard; `api.extensions` ownership/invalidation; app plugin/NBM/
   ServiceLoader policy; `platform.workspaces`.
8. `feature/cjap-build` — downstream template; extra clusters/fragments; NBM wrapper generator; product
   metadata/packaging; cluster/kit validation; update-center layout; compatibility matrix; no pack manifest.
9. `feature/cjap-conformance` — reference product; four scenario fixtures (§10.5.7); a11y/perf/leak;
   no-T0/no-platform-feel checks; docs/playbooks.

Acceptance: §10.5.1 and §10.5.10. W2b signs the CJAP API set after `refactor/cjap-theme-design` and before
`feature/cjap-conformance`; the reference product and scenarios are the gate, not the IDE.

Landed so far through #252, the CJAP-1 runtime layout bridge, the docking module shape and the product
descriptor/composition boundary: the shell/UI foundation slices covering the product/layout/content/shell
contracts, declarative shell regions/profiles/contributions/action references, DockRuntime and
content/view/editor adapters, transfer/drop routing, multi-window lifecycle/persistence and focus/window
commands. The neutral `default` layout and product `layoutId` selection from `LayoutRegistry` drive
`WindowComposition` with the legacy `WindowLayoutRegistry` as fallback; `api.docking` (1.0) owns the
policy/request contracts and `platform.docking` is the renamed workspace runtime; `platform.product` loads
and validates `product.yaml`, generates the API-only `ProductProvider`, resolves family/variant NBM
cluster/kit build plans, and publishes `Product` to the shell for identity/style/icons and
`ShellContext.product()`; `ShellEmbedding` embeds the composed shell root in a host-owned scene without
stage, theme or session takeover. The remaining T2 item is final API-surface cleanup (downstream
cluster/kit build validation/template wiring remains CJAP-7). CJAP-3 has completed: `api.theme`
owns the theme contracts and `platform.theme` implements `ThemeManager`, typed tokens, mode+accent and
`ThemeScope`; embedded `HostTheme` scopes, legacy call-site migration (public `NbfxTheme` internalized),
product theme-policy wiring, `@ThemeRegistration` discovery and the live main/detached/dialog/popup
theme matrix landed; `platform.design`'s neutral shared stylesheet/kit followed with live theme,
scope, property-sheet and product-restyle coverage; scoped status hosts landed with
`StatusScope`/`StatusHost`, scoped registration/loading and coexisting window/content bars;
overlays/HUD landed with `api.content` 1.7 `OverlayHost`/`OverlaySpec`/modes, the runtime window
overlay host in the OVERLAY region and `ShellFrame.overlays()`.

**W3a — AppShell chrome (landed).** The `feature/shell` branches are on `main`:

1. `refactor/shell-chrome-contract` — `ShellChrome`, `ShellChromeProvider`, narrow `ShellContext`, default
   provider; `ShellApplication` installs the chrome and reuses `AppState` toolbar persistence.
2. `refactor/menu-toolbar-builder` — layer-only `ShellMenuBar`/`ShellToolBars`, ordered `DynamicMenu.Factory`,
   `Command.getIcon()` as the icon source; no File/Edit/View/Window switch.
3. `refactor/shell-status-branding` — compose `platform.status.StatusBar` from registrations;
   `ShellBranding`, default `ApplicationMenu`.
4. `refactor/default-window-environment` — one `DefaultWindowEnvironment` plus ordered contributions; generic
   detached bars.
5. `refactor/ide-workbench-contributions` — `JavaFXLaunchApp` keeps only IDE contributions; `ActionBars` is
   gone; `ProjectState`/`ProjectBranding` own IDE state.
6. `feature/appshell-downstream-fixture` — the platform-only fixture; M0 grows it into the **API-only**
   downstream proof.

**W3b — AppShell services (M1).** Each service is a platform service, not an IDE service; the IDE contributes
through `ide.workbench`, and the AppShell conformance fixture grows with each branch. Order:
`feature/dialogs` (contract + implementation), `feature/output-api` (`api.output` was extracted with #171, with the console
service and its run actions; complete its contract, then Output window parity on it, each a step (the output kinds, their theme tokens and their use by Ant, Maven, Gradle and the
error stream of a build run as a process landed): ANSI SGR, hyperlinks, folds — hidden lines in the console text model, handles
in the side decorator —, find/filter bar, input, line limits, tool-contributed actions such as re-run with
parameters and tool settings, the Output options page), `feature/settings-ui`
(+ `api.settings`), `feature/search-api` (+ `platform.quicksearch`), `feature/execution` (process/PTY first),
`feature/templates`, `feature/credentials`, `feature/favorites`, `feature/indexing` (reuse
`parsing.api`/`parsing.indexing`; index-on-open with progress, cancellation and a memory budget —
[Appendix D.5](appendix/D-bridge-and-retirement-matrix.md#d5-the-indexing-workstream-currently-missing)).
`feature/terminal` stays M2 until the VT parser/library decision; process execution does not depend on it.

`feature/shell` acceptance: a platform-only `ShellApplication` shows menus, tool bars and a status bar from
registrations with no IDE class; `ShellChrome` exposes no concrete `MenuBar`/`ToolBarContainer`/`StatusBar`
in its product contract; the IDE menu/toolbar/status IDs and behaviour are unchanged; downstream adds chrome
through registrations, not by subclassing. The M0 shell-window contract removes the implementation package
from `public-packages` and lets `WindowPaneProvider` return a `WindowPaneHost`.

The detailed API/SPI contracts, layer-registration rules, use cases, UX interaction rules, test matrix and
per-phase acceptance criteria are in [`appshell-chrome.md`](appshell-chrome.md).

**W4 — IDE core.** `feature/project-model`, `feature/project-ui`,
`refactor/nodes-model` → `refactor/nodes-usages` → `refactor/nodes-navigator` →
`refactor/nodes-properties` → `refactor/nodes-misc` (the node/view consolidation;
[Appendix F.3](appendix/F-node-and-view-migration.md)), `feature/editor`,
`feature/navigation-search`, `feature/refactoring`, `feature/hints`, `feature/codegen`,
`feature/javadoc`, `feature/structure`, `feature/diff`, `feature/vcs`, `feature/localhistory`,
`feature/tests`, `feature/libraries`, `feature/tasklist-bookmarks`, `feature/plugins-ui`,
`feature/modulegraph`.

**W5 — Java tooling.** `feature/java-platforms`, `feature/projecttypes` (java/maven/gradle/ant),
`feature/java-editor`, `feature/debugger`, `feature/profiler`, `feature/java-tests-coverage`.

**W6 — JavaFX usage.** `feature/javafx-project`, `feature/fxml`, `feature/scenebuilder`.

**W7 — (withdrawn).** The front-end factory migration is void: §5.2 and
[Appendix E.7](appendix/E-contracts.md) publish **concrete FX factories** (one front end), so
`spike/front-end-component-factory` and `spi-factory-migration` are removed. Portability lives in the
toolkit-free `PanelModel`/`FieldModel`; revisit generics only if a second component toolkit appears.

**W8 — Upstream and retirement.** `chore/upstream-sync` (monthly pin/patch rebase, patch register, patch
budget, CI), `refactor/swing-retirement` (execute the retirement matrix of
[Appendix D.4](appendix/D-bridge-and-retirement-matrix.md); `check-packaging` asserts the absence),
`feature/plugin-api` (contract docs, sample plugin, trust), `feature/plugin-quickstart` (the skeleton plugin,
its NBM build and a view + a command — [Appendix E.6.1](appendix/E-contracts.md)).

**W12 — CI.** `feature/ci`: one workflow running, in order, the IDE cluster build, the **platform-only
build**, **all nbfx unit tests** (`ant test`, including the headless W0 scenario), the AppShell conformance
fixture, `check-purity` and `check-figures`, and publishing the freeze baseline. The all-tests gate landed
before W2 so a namespace or module rename cannot hide a broken module test. Acceptance: red on a planted
violation or failing test, green on the current tree — without it "green trunk" is an assertion (§9).

**W10 — Packaging and distribution.** `feature/packaging`: the **IDE image** is the primary artifact, built
from `nbbuild/netbeans` (M0), then OS bundles/installers (M4) carrying the `libs.*` natives and the licences
([Appendix G](appendix/G-licences-and-notices.md)); branding (icons, splash, about), first-run and the update
centers. The **platform distribution** is the secondary artifact: the platform cluster set as source and
prebuilt binary modules, with API docs and dependency metadata, and without IDE modules. **Decide jpackage
vs NBI here** (Decision 19). Acceptance: a clean machine installs, launches and passes
`check-licences`/`check-baseline`/`check-figures` on the IDE image; the platform artifact contains no IDE
modules and its conformance fixture runs against it.

**W11 — Language soundness.** Per [Appendix I](appendix/I-language-soundness.md): `spike/lang-groovy` (JVM,
no build, no server — the headline exercise of `api.language`), `spike/lang-php` (no build, interpreter +
dev server — decides `api.servers`), `spike/web-javaee` (a thin project-type + deploy slice). Time-boxed, after
`platform.editor` + `api.*` and before the M5 freeze; the deliverable is a **hole list + the smallest core API
fix**, and the core freeze (`check-languages`) is the acceptance. Each spike has a branch, a time box, an owner
and a **kill criterion**; spike code is deleted unless it survives as a real (optional) provider module. No
feature growth — the cut list kills a spike that becomes a language IDE.


**W9 — Upstream proposals.** Per [Appendix H](appendix/H-upstream-proposals.md), each with a tracked upstream
issue, a prototype in nbfx and a recorded fallback: `chore/upstream-module-tools` (the portable `nbbuild`
checks, H.6 — portable ant tasks under `nbfx-tools/`), `spike/progress-neutral-spi` (H.2),
`spike/java-source-headless` (H.1), `spike/actions-neutral-core` (H.3), `spike/nodes-icon-source` (H.4),
`spike/loaders-node-free` (H.4.1; `api.layer.LayerInstances` is its first slice, then
`refactor/layer-instances` migrates the remaining class-based readers; `UiReady` is a named service
and stays on `Lookups.forPath`),
`spike/runlevel-api` (H.7), `spike/maven-embedder-facade` (H.7), `spike/editor-model-spi` (H.5, last).
Order and the per-proposal credibility test are in [H.8](appendix/H-upstream-proposals.md).

## 12. Mirror and evidence

- **No hand-typed numbers.** Every count the plan states is generated by
  [`tools/Counts.java`](tools/Counts.java) into [`figures.md`](figures.md); `check-figures` fails when the file is
  stale. If a number is worth writing, it is worth deriving.
- The **archived** documents under `docs/plan/archive/` hold the research that justifies each workstream
  (NetBeans class/file references, counts, formats, licences). Consult them for evidence; do not treat
  them as the plan.
- `docs/architecture-rules.md` is a one-screen **index** of every rule and its normative source in this plan;
  it deliberately restates no rule detail. `docs/repo-and-build.md` documents the harness; `docs/MVP.md` is a
  historical draft.

## 13. Decisions (locked unless revised here)

1. **Deliverables/clusters**: the **IDE** is primary (`nbfx-libs` + `nbfx-platform` + `nbfx-ide` +
   `nbfx-java`, plus `nbfx-javafx` when it lands); the **platform** is secondary (`nbfx-libs` +
   `nbfx-platform`). Downward dependencies only; no `nbfx-api` cluster in the target.
2. **Module/package naming** per §3; packages are namespaced per §3, not equal to module code names; no
   split packages.
3. **API tiers** per §4; the published plugin API is JavaFX (T2-FX); models/backends are toolkit-free (M);
   the tier is module metadata, not a cluster.
4. **Registration annotations live in the owning `api.*` module** — no separate annotation modules.
5. **The `nbfx.api` split (landed) was a module-ownership migration**: same package names, consumer
   dependency updates only, topological order, **no shims**.
6. **Typed factories** for component-producing SPIs; model-first panels where possible; no `Object`.
7. **Nodes/property model** (`api.nodes`, M) drives every tree/table/sheet view; one property/editor model
   for sheet, outline columns and customizers.
8. **Execution/output/terminal** as platform services on `api.execution`/`api.output`/`api.terminal`; run
   defaults to the terminal; Maven builds run as processes.
9. **Tests and iterations**: every step has tests and guardrails; the module graph and audit are re-run per
   milestone; budgets are baselined and checked.
10. **Upstream first**: SPI generalisations are prototyped in nbfx and proposed to `apache/netbeans`; friend
    patches require an upstream issue (delete `0002`, retire `0003` with the Maven process, keep `0001` with
    a `RunLevel` proposal).
11. **Retirement is the deliverable**: a milestone is done when its Swing modules leave the distribution,
    asserted by the guard, per the matrix of
    [Appendix D.4](appendix/D-bridge-and-retirement-matrix.md). For every upstream UI API, the mechanism is
    *reimplement behind the API* when the API is provider-based (and the bridge carries the documented Swing
    exemption), *replace with an nbfx API* otherwise ([Appendix A.3](appendix/A-toolkit-policy.md)).
12. **Layer-path constants have one owner**, the module `api.layer` (T1) with the class `LayerPaths`; the
    writer/reader agreement is a contract test (§3.3). No "private constant per reader".
13. **The Java semantic layer is the only importer of `java.source`/`libs.javacapi`**, behind the `java.model`
    bridge; `javax.swing.text.Document` is banned everywhere
    ([Appendix B](appendix/B-java-source-isolation.md)).
14. **Upstream reuse edges are not layer edges**: an nbfx module depending on a NetBeans module is recorded
    with a justification and a retirement plan; the layer rule constrains nbfx → nbfx edges only.
15. **Project type ids and the `javafx.enabled` property match the NetBeans convention**
    (`org.netbeans.modules.java.j2seproject`); module renames never change them (§8).
16. **Compiler**: JDK `javac` by default, nb-javac only where the project's source level requires it; the
    choice is owned by `java.model` and recorded in the module metadata
    ([Appendix D.6](appendix/D-bridge-and-retirement-matrix.md)).
17. **Upstream agenda** per [Appendix H](appendix/H-upstream-proposals.md): additive-only, new module +
    compatibility wrapper, `ModuleAutoDeps` carries the move, the surface is frozen by `sigtest`, a prototype in
    nbfx is the first customer, and a fallback is recorded. **At least one accepted upstream change per
    milestone.**
18. **Baseline**: JDK 25, JavaFX 27, `javac.release=25`, FX on the classpath (unnamed module) with the
    `--add-exports` list centralised if that ever changes, agent-free profiling, Headless glass for tests (§8.1).
19. **Packaging**: build the IDE app image from `nbbuild/netbeans` at M0, and produce OS bundles/installers
    with **jpackage** at M4 unless a spike shows it cannot meet the requirement (then NBI). Also publish the
    **platform distribution** (platform clusters as source and binary modules, without IDE modules). Plugins
    are built as **NBMs** with the NetBeans `nbm` Ant harness (Appendix E.6.1).
20. **Language registry**: `api.language` (M) is the one registry; providers are scoped by `LanguageId`;
    syntax decoration is a provider, not a core branch; the neutral `ElementRef` (with a language-defined
    `handle()`) lives in `api.language` and the Java vocabulary moves to `java.elements`; an unregistered MIME
    resolves to **plain text** ([Appendix I](appendix/I-language-soundness.md)). The core must not branch on a
    language (`check-languages`). `api.language` ships `arch.xml category="devel"` and is **not frozen** until
    the conformance fixture and one real second language (Groovy) pass.
21. **Tier discipline**: an `api.*` module with a planned consumer is `M`/T2-FX from the start and published
    `devel` when its first consumer lands; no "proposed" tier, no `libs.*` before its step, no capability
    before a spike decides it (§17).
22. **QA placement**: IDE end-to-end scenarios live in the IDE cluster's test module (`ide.workbench` or a
    test-only IDE module); platform modules keep service tests, and the AppShell conformance fixture lives
    with the platform; `<test-dependency>` may cross layers, never run dependencies, never shipped; a
    test-only `nbfx-qa` cluster (`nbfx.test.fx`) is in the full config but not the product config; it holds
    shared test support and is never shipped (§10.3).
23. **Two deliverables, one AppShell, CJAP as the platform name**: the IDE is the primary deliverable; the
    platform (the AppShell plus platform services) is the secondary deliverable and is named **CJAP**.
    CJAP is not a separate specification, runtime or product. The AppShell is the platform's whole
    application framework, not just `platform.shell`. CJAP adds the product-facing surface: descriptor/
    identity, product-owned layout, replaceable shell/frame, theme/brand/design system, content/documents/
    sources, window/tab persistence and packaging. Downstream products assemble as NBM clusters/kits; they
    may also embed individual services or use a custom shell, but the platform does not define a second
    composition format or a product deliverable.
24. **APIs live in their domain cluster**: the `nbfx-api` cluster is dissolved; an API is a module tier, not a
    cluster; API modules may depend only on API modules in the same or a lower cluster (`check-api-isolation`).
25. **The AppShell boundary is structural**: no platform module may depend on an IDE/Java/JavaFX module; the
    services do not depend on the shell; IDE behaviour lives in `ide.workbench`. `check-appshell` asserts it.
26. **M0 is the foundation, the plugin contracts and CJAP; M1 is services, IDE core and product adoption.**
    The milestone dates are unchanged: M0 stays at 2026-12 and M1 at 2027-03. M0 includes the
    shell/window/workspace public surface, the complete plugin contracts for options, wizard, status and
    property/nodes, and **CJAP-0..CJAP-8** (§10.5): product descriptor/identity, layout/dock runtime, shell
    composition, theme/brand/design system, content/documents/sources, window/tab persistence,
    services/extensions, NBM composition/build and the reference product plus four scenario fixtures.
    Dialogs, output API, settings, search, execution, templates, credentials, favorites, indexing and the
    finished editor extraction are M1, as is IDE core and the remaining product/UI adoption waves; terminal
    is M2. One exception, by an explicit plan change: the first slice of the output contract (`api.output`:
    the console service and the run actions the Output window needs) landed with #171, so that the window did
    not grow a public API in its implementation module; the module stays `partial` and its completion stays
    M1. A module whose contract is incomplete is `partial`/`devel`, is not signed, and does not close M0. If
    the scope does not fit, the cut list or an explicit plan change applies; do not pre-emptively move the
    dates.
27. **T0 publishes nothing; friend packages are named and dated.** A T0 module may export an implementation
    package only through `<friend-packages>` to a named nbfx module, with an owner and a removal milestone.
    Shared packages are promoted to T1/T2-FX/M deliberately. A module is *landed* only when the type a
    consumer or plugin implements is in its exported API/SPI packages, a downstream fixture can implement it
    using API/SPI imports alone, and no M0 consumer imports a T0 package except through a named friend.
    `platform.editor` and `platform.docking` (formerly `platform.workspace`) are **extracted**, not promoted: their product-facing types
    move to API/SPI, and their internals remain T0 friend packages until the consumer migration completes.
28. **Project problems are replaced behind `ProjectProblemsImplementation`, not bridged.** The project problem
    alert and resolver UI are JavaFX in `ide.project.ui`; the upstream `ProjectProblems` model and
    `ProjectProblemsProvider` SPI are reused. The Swing `projectui`/`BrokenReferencesImpl` panels are not
    embedded and are retired with `projectui`. The project-root “Resolve Project Problems...” entry is a
    `FileContextMenuContributor` in the same module, next to the resolver it opens, not an
    `ide.project.actions` command; `ProjectProblemsNotifier` owns the open-project trigger when
    `projectui` is retired. Resolver-owned dialogs (Ant Library Manager, the variables customizer,
    file choosers, Maven's platform customizer) remain upstream Swing and are replaced one by one.
    This is the model for upstream UI APIs with a provider SPI: replace the implementation, keep the
    API.
29. **CJAP is the nbfx platform delivery, not a separate spec or product.** Its APIs are nbfx APIs and its
    releases are nbfx releases. No standalone CJAP specification/API/distribution/product is in scope.
30. **The product owns layout and visible shell.** `LayoutSpec`/`DockRuntime` are the layout model;
    `ShellProvider`/`ShellFrame` replace the default shell; `ShellContribution` slots extend the default
    shell. A product may use the runtime with a custom frame, or services-only with its own layout. The
    platform never requires a particular visual design.
31. **Theme, brand and design system are layered.** Theme = mode + accent + typed tokens; product
    brand/style persists across themes; `platform.design` is a neutral, replaceable default component kit.
    `ThemeScope`/`HostTheme` support embedded/scoped content; `NbfxTheme` is internal implementation.
32. **NBM modules/clusters/kits are the sole composition model for M0.** No CJAP feature-pack manifest,
    registry, installer or parallel dependency graph. Kit modules provide the plugin-dialog feature
    grouping. Feature packs are deferred and, if reintroduced, must stay a manifest above NBM.
33. **No new nbfx UI dependency on `DataObject`/`DataNode`/`openide.loaders`.** The platform keeps the
    compatibility bridge for NetBeans core/NBM plugins; a loader-free distribution is a separate project.
34. **Product identity is exactly one descriptor.** Product name/icon/version/About/packaging come from one
    source; duplicate providers fail. Product family/variant is build-time metadata selecting NBM clusters/
    kits, not a runtime composition graph.
35. **CJAP acceptance is scenario-based.** The M0 gate is a reference product plus four usage scenarios
    (live-data cockpit, architecture/knowledge workbench, document editor/vault, geospatial/EO workbench)
    on a platform-only distribution, with no T0 imports and no visible platform default feel. Product names
    are deliberately abstracted in the plan; the scenarios define the contracts.

## 14. Open questions

1. **Plugin API stability**: publish T2-FX at M0/M1 or at M5 (after the ecosystem hardening)? Proposed:
   publish the **complete** M0 contracts as *devel* (`arch.xml category="devel"`), keep `partial` modules
   unpublished, and freeze at M5.
2. **Multi-window/detached views**: M4 or earlier? (Proposed: M4.)
3. **Coverage licence**: JaCoCo is EPL-2.0 and already shipped by NetBeans; confirm the policy for a
   *published* nbfx feature before bundling.
4. **Async jobs model**: fold into `api.progress` or a separate `api.jobs`? (Proposed: `api.progress`.)
5. **FX editor core**: is `jfx.incubator.scene.control.richtext` (the current code area, in `libs.javafx`)
   acceptable long-term, given `platform.editor` also reaches into
   `com.sun.jfx.incubator…RichTextAreaSkinHelper`/`VFlow`/`CaretInfo` (non-public FX internals)? If not, the
   fallback is a `TextFlow`/`Skin` build; decide before M1 (Appendix B.7).
6. **Platform distribution form**: source cluster zip, NBM repository, or both? Proposed: both, generated
   from the same platform cluster set.
7. **Upstream dependency of the platform artifact**: bundle the required upstream NetBeans clusters, or
   reference a pinned Apache NetBeans platform release? Proposed: reference the pinned release and bundle
   only the nbfx clusters.
8. **Projects**: IDE-tier or platform-tier? Proposed: IDE-tier; the AppShell must start without projects,
   and downstream applications that need projects add the IDE cluster.
9. **Plugin API/manager placement**: platform API and manager with the UI in `ide.plugins`, or all in the
   IDE? Proposed: platform API/manager, IDE UI.
10. **AppShell conformance scope** — *resolved by Decision 26*: M0 covers the shell chrome, action context,
    options, wizards, status, property/nodes and the API-only downstream fixture; dialogs, output, settings,
    search, execution, templates, credentials, favorites and indexing join in M1; terminal joins in M2.

## 15. Appendices

| Appendix | Content |
|---|---|
| [A — Toolkit policy](appendix/A-toolkit-policy.md) | allowed/forbidden types per tier, the `java.awt`/`javax.swing` decision, the bridge-vs-replace table, the nb-javac rule, the exemption register, the guard mechanism |
| [B — Java source isolation](appendix/B-java-source-isolation.md) | the `java.source` audit, the existing seams, the `java.model` bridge, the module split, the policy and the migration steps |
| [C — Naming and rename table](appendix/C-naming-and-rename-table.md) | the rule per location, all 28 public `Fx*` types and their targets, `api.layer.LayerPaths`, the `refactor/api-naming` step |
| D — [Bridge and retirement matrix](appendix/D-bridge-and-retirement-matrix.md) | every upstream module (Swing API bridges, the 50 editor/Java modules (`figures.md`), the indexing dependency, the compiler choice) with mechanism, owner, milestone and exemptions, plus the retirement matrix per milestone |
| E — [Contracts](appendix/E-contracts.md) | threading per SPI, disposal/ownership + the leak test, accessibility, error/logging, the precise `Lookup` rule, the plugin allowlist, and the removal of the generic-`C` factories |
| F — [Node and view migration](appendix/F-node-and-view-migration.md) | the 25 tree/table/list view files, today's item models, the target `api.nodes` model, and the migration order |
| G — [Licences and notices](appendix/G-licences-and-notices.md) | JavaFX 27 (GPLv2+CE), async-profiler, JLine, jgit, JaCoCo; the NOTICE rules and the `check-licences` guard |
| H — [Upstream proposals](appendix/H-upstream-proposals.md) | the Swing-free API agenda for upstream NetBeans (`java.source`, `api.progress`, `openide.awt`, `openide.nodes`, the editor SPI, the `nbbuild` checks, the friend APIs) and where nbfx prototypes each one first |
| I — [Language soundness](appendix/I-language-soundness.md) | the second-implementation test: the four holes (core `switch`, unscoped providers, the Java-shaped `api.elements`, missing servers/build-less capabilities), the `api.language` design and core freeze, the Groovy/PHP/web spikes, and the measured reuse ratio across the other clusters |

## 16. Risks

Every entry has a **trigger**, so it is a decision rule, not a worry. Owners are filled before M0 (§10.4).

| Risk | Likelihood | Impact | Mitigation | Trigger |
|---|---|---|---|---|
| **R1** upstream refuses the `java.source` split (H.1) | medium | high | keep `java.model`, write the diff-apply path; time-boxed | no upstream decision by M1 |
| **R2** FX internals (`com.sun.jfx.*`) change or vanish in a JavaFX upgrade | medium | high | one adapter (`RichTextView`), pin FX 27, an upgrade spike per FX release | an FX 28 bump |
| **R3** the editor replacement (≈600 upstream files) overruns M1 | high | high | M1 editor scope = edit/highlight/complete/format/find; defer folding, macros, code templates | M1 mid-point slips one milestone |
| **R4** indexing memory/time on large projects | medium | medium | lazy indexing, budget in `check-budget`, degrade (no blocking) | first 10k-file project |
| **R5** pinned NetBeans submodule + friend patches drift | medium | medium | monthly `chore/upstream-sync`, patch budget, rebase CI | a patch fails to apply |
| **R6** JavaFX GPLv2+CE obligations conflict with the distribution | low | high | `check-licences`, NOTICE, exclude `javafx.web`, legal review before M0 ships | a clean-machine installer is produced |
| **R7** no third-party plugin authors appear | medium | high | publish the API as *devel* early, quickstart + sample, compatibility report | M5 with zero external plugins |
| **R8** Maven/Gradle project types need the embedder/friend patches | high | medium | process-based builds; Maven/Gradle are on the cut list (behind J2SE+Ant) | `0003` blocks an M2 step |
| **R9** FX threading/leak defects | high | medium | §E.1–E.3 contracts, leak test, green trunk | a leak test regression |
| **R10** startup/performance regression vs Swing | medium | high | budget baseline at M0, `check-budget` blocks | baseline recorded |
| **R11** settings/keymap data lost on module renames | medium | medium | round-trip test in `refactor/module-names`; code-names freeze at 1.0 | first code-name rename lands |
| **R12** JPDA/debugger integration (attach, sources, hot swap) underestimated | medium | medium | `java.debug` typed session services; M2 gate | debugger step slips |
| **R13** scope creep from the module catalogue | high | medium | Rule of Creation (§6.1), cut list (§10.2), owners before M0 | a new `api.*` module without a consumer #2 |
| **R14** a11y postponed and unfixable later | medium | medium | a11y is an M1 contract of `api.views` (E.3), checked in the shell | M1 exit |
| **R15** the API cluster move breaks the build or hides a new upward edge | medium | medium | cleanups first (`refactor/api-neutral`), then the move; `check-layers`/`check-api-isolation`; green-trunk rule | an API module gains an implementation or IDE dependency |
| **R16** AppShell scope grows beyond M0 | high | medium | Decision 26 fixes the M0/M1 line; the §6.6 inventory is the scope; the conformance fixture grows per service; a service branch that enters M0 is a plan change | a W3b service lands before M0 closes |
| **R17** generic chrome stays in `ide.workbench`, so downstream must build an own AppShell | high | high | `feature/shell` extracted `ShellChrome`/menu/toolbar/status/branding/window environment into `platform.shell`; the API-only platform fixture proves no subclass; `check-appshell` stays green | a downstream product depends on `ide.workbench` or copies `ActionBars` |
| **R18** published API modules are stubs while consumers use T0 packages | high | high | W2a contract completion (options, wizard, status, property/nodes) before W2b; the API-only downstream fixture is the gate; `partial` modules are not signed | a module is marked landed without an API-only consumer |
| **R19** friend packages become permanent hidden API | medium | high | every friend has an owner and removal milestone; `check-api` fails on an expired or undeclared friend; T0 publishes no packages | a friend entry survives its milestone |
| **R20** editor/workspace extraction overruns M0 | high | high | extract the SPI in M0, finish the consumer migration in M1; friend packages are the transition, not the destination; the cut list protects the M0 contracts | the M0 API-only fixture cannot compile without a T0 import |
| **R21** CJAP layout/dock runtime overruns M0 | high | high | #104 phase 0–2 first; keep the old `Docking`/`AppState` adapters until the new runtime passes the layout/content migration fixtures | CJAP-1 has no zero-content and old-session migration test |
| **R22** product shell/theme surface turns into a second UI toolkit | high | high | `ShellFrame` is only a visual adapter; `platform.design` is internal; public contract is slots/tokens/style classes, not control classes; custom shell value boundary (§10.5.3) | a product imports platform control internals or `DefaultShellChrome` |
| **R23** content render loop is broken by shell/theme layout | high | high | stable content node, token-based repaint, content-owned pulse, suspend/resume and frame-budget tests | a globe/map/canvas content loses state or node identity on theme/tab change |
| **R24** product family/variant becomes a parallel dependency graph | high | high | NBM modules/clusters/kits are the sole composition; product metadata is identity/packaging only; no feature packs | a `pack` manifest or product-side module graph appears in M0 |
| **R25** kit modules drift from module dependencies | medium | medium | kit modules are normal NBM modules; build validation checks their dependency closure and plugin-dialog visibility | a kit enables a module outside its declared feature |
| **R26** loader-free ambition forks NetBeans core | medium | high | keep `openide.loaders` as a compatibility bridge; no nbfx UI/API imports; loader-free is a separate project | a CJAP module requires `DataObject`/`DataNode` or a core fork |
| **R27** CJAP API published before product proof | high | high | W2b signs after CJAP-4; reference product + four scenario fixtures are the gate; no stable API before | an `api.*` CJAP module is signed while a scenario needs a T0 import |

## 17. Plan budget and freeze

The plan is a means, not a deliverable. It now has implementation behind it: W0, W1, W1.5, W1.6, W1.7 and
the AppShell chrome/declarative composition are on `main`. This re-scope records the API-contract gap and
moves service breadth to M1; it is the last review round before M0.

- **Budget ~1,700 lines.** This round integrates CJAP into M0, replaces speculation with the API-reality
  summary and keeps the measured baseline.
- **No new appendix without merging or removing one.**
- **No further review round** until the API-only downstream fixture passes or the platform distribution is
  produced; W0 and `feature/ci` have already met the earlier gate.
- **Delete speculation on sight**: a tier marked "proposed", a `libs.*` row for a library that is not bundled,
  an `api.*` module without a consumer #2, a capability (`servers`) before a spike decides it.
- The plan's purpose is to make the next step obvious; when it stops doing that, it is a cost.

## 18. Landed on main

The plan refers to `main`; this is what landed there after the plan was written. It is the only status list;
add a row when a PR lands and update the affected chapter in the same change.

| PR | What | Plan impact |
|---|---|---|
| #2–#50 | W0/W1 foundation: FX progress, navigator/structure, fast loop, guardrails, api-naming, api-split, cluster layout, module renames, layer contract test, signatures, RAT | W0/W1 closed; details in git history |
| #51–#63 | W1 completion: landed-status docs, launcher dependency cleanup, project registry, `java.model`/`SourceAnalysis`, editor split, usages split, object lifecycle cleanup, `check-languages`, annotation dissolution | W1 closed; `platform.editor`, `java.model`, `api.*` modules; `check-languages` |
| #66–#96 | W1.5 full test gate; W1.6 namespace moves; W1.7 platform boundary, platform-only delivery, AppShell foundation and conformance | W1.5/W1.6/W1.7 closed |
| #97–#110 | macOS module gating, `JdkCheck`, JDK dialog styling, bundle guard, installer workflow added/removed, plan chrome revision | build hygiene and release workflow; no architecture change |
| #112–#120 | AppShell chrome contract, detached chrome/actions/project state, declarative view areas/placement/layout, permanent panes, upstream lifecycle contributions, theme/OS light-dark | W3a chrome and declarative composition landed; `ActionBars` removed; `platform.theme` landed |
| #122–#126 | macOS appearance flag, theme CSS, `ant guards` | theme follow-up; CI guard aggregate |
| #140–#159 | shell/view/status/context fixes: dynamic view providers, tab view resolution, active component, open-views menu, shutdown coordinator, progress fill, primary-pane hiding, start-up views, duplicate positions, tests, KEYS, headers | W3a stabilised; no new API contract |
| #162 | options contract: `OptionsPanelController`/`OptionsDisplayer` in `api.options`; `platform.options` T0 | first W2a contract slice landed; §6.1/§6.1.1 options row |
| #163 | project problems UI: JavaFX `ProjectProblemsImplementation` in `ide.project.ui`, superseding `projectui`/`BrokenReferencesImpl`; project-root resolver entry, show-again preference and open-project notifier | §6.3 `ide.project.ui`, §8 preference, §10.3 tests, Appendix D.2/D.4, Decision 28 |
| #167 | common control styles: `controls.css` extracted from the shell's `styles.css` into `platform.theme` and added by `NbfxTheme` to every scene; dialogs stop copying the owner scene's stylesheets (#166) | theme follow-up; `appshell-chrome.md` §19 |
| #171 | Output window: pane-styled console tabs (a single console shows without its inner header, the Output tab titled after it), tool bar (re-run, stop), read-only `RichTextArea` console over a line model, NetBeans' context menu, console commands in the Keymap (`ActionIds.OUTPUT_*`). `api.output` extracted early: `OutputConsole` (consoles by id, apart from the name on their tab), `ConsolePanel`, `ConsoleRun`; `platform.output` T0; `ide.build`, `ide.debug`, `ide.workbench` on the API. `api.views` 1.8: `TabPaneActivation` and `ViewProvider.titleProperty()`; the pane tab styles in the theme's common control styles, for the inner tabs of Output, Search and Usages | §6.1 `api.output`, §6.2 `platform.output`, §6.6 Output, §11 W3b `feature/output-api`, Decision 26 |
| #172 | Coloured output: `OutputKind` and `ConsolePanel.append(String, OutputKind)` (`api.output` 1.1), `BuildOutput.Kind` and `BuildActionProvider.lineKind` (`project.ui.api` 1.1), `-nbfx-output-*` theme tokens; Ant coloured in-process and as a process, whose error stream is read apart and shown as errors | §6.2 `platform.output`, §11 W3b `feature/output-api` (kinds, tokens and Ant landed; Maven, Gradle and ANSI SGR remain, M1) |
| #173 | Coloured Maven and Gradle output, in-process and as a process: goals and tasks muted, the result green or red, errors red, Maven warnings orange, Gradle's standard error read apart and shown as errors; `MavenGoals.lineKind`, `GradleTasks.lineKind` (`java.maven`, `java.gradle` 1.1) | §11 W3b `feature/output-api` (output kinds complete for the three build tools; ANSI SGR and the later parity steps remain, M1) |
| #174 | property/nodes contract: `api.nodes` M property model, `api.property` editor/FX model, property sheet on the API, `platform.nodes` T0, `ide.workbench` migration; `api.layer.LayerInstances`/`LayerEntry` read the class-based layer entries without `DataObject`/`InstanceCookie`, and the remaining layer readers migrate in #176 | §6.1/§6.1.1/§6.2, §11 W2a `refactor/nodes-property-contract` |
| #175 | Maven projects run, as `mvn` processes: the build commands and the goals run from the Navigator start the wrapper or the IDE's Maven instead of the embedder, so a build can be stopped (the process tree is ended) and builds do not share the project system's embedder. A command follows the project's `nbactions.xml` as NetBeans' own resolver reads it (goals, properties, profiles, options, configuration, folder, reactor flags, environment, pre-action; a mapping without goals disables it); without a mapping, Run is the goal of the plugin the project builds with (`javafx:run`, `gluonfx:run`, `spring-boot:run`, `quarkus:dev`). `ide.build` gains `BuildProcesses`; the process fallback asks the project type before the marker files. The Project Files group of the project tree follows files created, deleted or renamed in the project folder | Decision 8 (Maven builds run as processes) landed for build commands and Navigator goals; the embedder stays for the project model |
| #176 | layer reader migration: `OptionsRegistry`, `StatusElementRegistry` and `ViewRegistry` read the class-based layer entries through `api.layer.LayerInstances`; `UiReady` remains the named-service exception; `ViewRegistry.find` creates only the requested provider | H.4.1, Appendix D.2.1, §11 W9 `spike/loaders-node-free` |
| #181 | wizard contract: `Wizard`/`WizardPanel`/`WizardEntry`/`WizardRegistry`/`WizardDisplayer` in `api.wizard`, `platform.wizard` as the T0 themed dialog, processor validation and `LayerInstances` discovery; `api.wizard` 1.1 with `apichanges`, the shell conformance and IDE wizards use the API | §6.1/§6.2, §11 W2a `refactor/wizard-contract` |
| #185 | status contract: `StatusElement`, `StatusElementSpec` and `StatusElementRegistry` in `api.status`; `platform.status` is the T0 renderer; the processor validates `StatusElement`; caret, line-separator, project, progress, message and git-branch elements use the API | §6.1/§6.2, §11 W2a `refactor/status-contract` |
| #186 | shell/window contract: new `api.shell` module with the shell API/SPI (`ShellWindow`, `WindowManager`, `PaneRole`, `WindowPaneHost`, chrome/branding/context/icon, window-environment capabilities, shutdown, `WindowPaneProvider`/`WindowPaneFactory`); `platform.shell` becomes a T0 implementation with friend-only packages; `WindowPaneProvider` returns `WindowPaneHost` and `NbfxTabPane`/`Docking`/`AppState` are internal | §6.1/§6.2, §11 W2a `refactor/shell-window-contract`, `appshell-chrome.md` §12/§15 |
| #187 | workspace public surface: `ViewSpec`/`ViewRegistry`/`ViewAreaRegistry` in `api.views` (1.9); `WindowSystem`/`WindowState`/`AreaState`/`WindowSink`/`WindowSystemListener` in `api.shell` with `DefaultWindowSystem` as the service; `platform.workspace` becomes T0 and friend-only for `platform.shell`/`ide.workbench` | §6.1/§6.2, §11 W2a `refactor/workspace-public-surface`, `appshell-chrome.md` §13/§16 |
| #188 | api.file dissolution: `FileSelectionContext` → `api.views`; `FileTypes`/`FileIconProvider` → `api.editor` (1.1); all consumers rewired and the `api.file` module removed | §6.1/§6.2, §11 W2a `refactor/api-file-dissolve` |
| #189 | editor SPI: the decoration/source/lex/breadcrumb/completion SPI moves to `api.editor` 1.2 and `org.netbeans.spi.nbfx.editor`; consumers compile against it; `platform.editor` becomes T0 with the code area/search/breadcrumb widgets internal; the language SPI is devel until W2b | §6.1/§6.2, §11 W2a `refactor/editor-spi` |

**Current status:** W0, W1, W1.5, W1.6, W1.7 and the W3a AppShell chrome/declarative composition are on
`main`. The shell builds menus, tool bars, status and detached windows from registrations, composes the
declarative panes/areas/layout, owns branding, the application menu and the window environment, and the theme
supports light/dark/OS mode. `ActionBars` is gone.

The **API split is complete at module level, not at contract level**. `api.dialogs`, `api.search` and
`api.project` are `partial` until W2a/W2b moves the implementable SPI out of `platform.*`; the options,
property/nodes, wizard, status, shell/window, workspace, api.file and editor contracts landed with #162,
#174, #181, #185, #186, #187, #188 and #189. All W2a contract slices have landed. M0 is **2026-12** (dates
unchanged) and now closes the M0 plugin contracts, the shell/window/workspace public surface, **CJAP-0..
CJAP-8** (the nbfx platform delivery), the reference product/four scenario fixtures and W2b governance for
the complete modules. M1 (2027-03) carries AppShell services, IDE core and the remaining product/UI
adoption. W2b and **W2c CJAP** are next.
The module and source counts are in [`figures.md`](figures.md), not in this table.
