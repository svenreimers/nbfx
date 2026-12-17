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
# 3. Module map and dependencies

## Baseline module map

The names below are directory/module short names. Their NetBeans code-name bases are
`org.netbeans.modules.nbfx.<name>`. “Direct nbfx dependencies” lists module dependencies, not
transitive dependencies and not test dependencies.

| Module | Target tier / current role | Direct nbfx dependencies relevant to the shell | Status |
|---|---|---|---|
| `nbfx.api.shell` | T2-FX public shell/window/chrome/shutdown API and `org.netbeans.spi.nbfx.shell` SPI | `api.actions`, `api.resources`, `api.layout`, `api.content`, `api.layer`, `api.views` | **Implemented** (spec 1.27); some contracts remain transitional. |
| `nbfx.platform.shell` | T0 implementation/composition root | `api.layer` (1.11 floor), `api.actions` (2.7), `api.layout`, `api.resources`, `api.product`, `api.editor` (1.14), `api.views` (1.13), `api.shell` (1.27), `platform.workspace`, `api.progress`, `platform.status`, `platform.launcher`, `api.status`, `platform.theme`, `platform.content`, `api.content` (1.6) | **Implemented** (requires `api.shell` 1.27); contains legacy static/session integration plus multiview tabs and the Window-menu list. |
| `nbfx.platform.workspace` | T0 dock tree/area plus pure window-system orchestration | `api.editor`, `api.actions`, `api.views`, `api.shell` (1.23 floor), `api.layer` | **Implemented**; this is not the target `platform.docking` split. |
| `nbfx.platform.content` | T0 generic content manager/routing/store | `api.content` (1.6), `api.layer` | **Partial**; store is standalone. |
| `nbfx.api.layout` | M pure layout/value/XML/annotation API | `api.resources`, `api.layer` | **Implemented**; not the live startup schema. |
| `nbfx.api.content` | T2-FX content/id/state/drop/transfer API | `api.resources`, `api.layout`, `api.layer` | **Implemented** for the landed content vocabulary (spec 1.6). |
| `nbfx.api.views` | T2-FX legacy/new view contracts and registrations | `api.editor`, `api.content`, `api.layer` | **Implemented** with both `api.nbfx.view` and `api.nbfx.views` packages, plus `ViewToolBar`/`ViewTabPane` (spec 1.13). |
| `nbfx.api.actions` | T2-FX command/action API | `api.editor`, `api.language`, `api.layer` | **Implemented** (spec 2.7); current dependency direction differs from target. |
| `nbfx.api.product` | M immutable product metadata | `api.resources` | **Implemented**. |
| `nbfx.api.editor` | T2-FX editor/document/content bridge | `api.language`, `api.progress`, `api.layer` (1.6 floor) plus upstream lexer/filesystems | **Legacy** editor service remains beside generic content; spec 1.14, exports multiview API/SPI packages. |
| `nbfx.api.layer` | T1 typed layer support | Domain foundation | **Implemented** (spec 1.12). |
| `nbfx.api.resources` | M neutral resource references | Foundation | **Implemented**. |
| `nbfx.api.diff` | IDE API for unified/line diff model | None | **Implemented** (spec 1.1); exports `org.netbeans.api.nbfx.diff`. |
| `nbfx.api.vcs` | IDE API for VCS file-state/annotation SPIs | Upstream `org.openide.filesystems` | **Implemented** (spec 1.0); exports `org.netbeans.api.nbfx.vcs`. |
| `nbfx.ide.diff` | IDE diff implementation and view | `api.diff` (1.1), `api.editor` (1.11), `api.views` (1.9), FX wrapper | **Implemented**; friend package for `ide.vcs`/tests, not a public API. |
| `nbfx.platform.theme` | Current theme implementation; also exports an `org.netbeans.api.nbfx.theme` package | `api.layer`, `api.views` | **Legacy** relative to the target separate `api.theme` module. |
| `nbfx.platform.launcher` | Platform bootstrap and `AppProvider` selection | Upstream `core.startup`, modules, util, util.ui; ordering-only dependency on `defaults` | **Implemented**. |
| `nbfx.platform.status` / `nbfx.api.status` | Status renderer/API used by the default frame | Platform status implementation and API | **Implemented** for current shell status needs. |

At this baseline, `nbfx.api.shell` has specification version `1.27`
([manifest.mf](../../../nbfx-platform/nbfx.api.shell/manifest.mf)). `nbfx.platform.shell` declares a
minimum `api.shell` dependency of `1.27`
([project.xml](../../../nbfx-platform/nbfx.platform.shell/nbproject/project.xml)). The shell also
requires `api.actions` `2.7`, `api.layout` `1.1`, `api.editor` `1.14`, `api.views` `1.13`,
`api.content` `1.6` and `api.layer` `1.12`. Workspace `platform.workspace` requires `api.shell`
`1.23`, the first version whose `SessionWindowState` carries all the safe per-window option
components it persists. Note the direct dependency floors: `platform.shell` requires `api.layer`
`1.11`, while `api.editor` requires `api.layer` `1.6` directly (the `api.layer` module itself is
specification version `1.12`). `DockPolicySpec`/`fromSpec` are since `1.16`; `DefaultWindowManager`
enforces registered `DockPolicy` services for programmatic move/attach/group move/float/redock, but
layout `policyId` resolution into specs is still not automatic.

Version landmarks relevant to this chapter:

| API | Version | Landed surface |
|---|---:|---|
| `api.shell` | 1.19 | `DockWindow.dispose()` unconditional window/content release. |
| `api.shell` | 1.20 | `CustomWindowProvider` custom-window restore SPI. |
| `api.shell` | 1.21 | `SessionState`, `SessionWindowState` (identity/kind/state). |
| `api.shell` | 1.22 | `WindowSink.snapshotSession()` all-window snapshot seam. |
| `api.shell` | 1.23 | safe `SessionWindowState` options: visibility, title, decoration, close policy, resizability, remembered bounds. |
| `api.shell` | 1.24 | `WindowPane.capabilities`. |
| `api.shell` | 1.25 | `ActiveWindowContext` active window/group. |
| `api.shell` | 1.26 | `ActiveWindowContext.openWindows()`. |
| `api.shell` | 1.27 | `DockWindow.title()`. |
| `api.actions` | 2.2–2.6 | pane maximize/minimize, restore-minimized, close/hide window, next/previous window command ids. |
| `api.actions` | 2.7 | `CLOSE_OTHER_WINDOWS` command id (and scoped Close Other Documents support). |
| `api.views` | 1.10–1.13 | `ViewToolBar`/`ViewTabPane`, view metadata registries, `ViewContent`, `ActiveComponent.LookupComponent`. |
| `api.content` | 1.3–1.6 | transfer/drop vocabulary, drop-handler registration path, content selection and manager-only close/activate. |
| `api.editor` | 1.5–1.14 | `SavedDocument`/`DocumentRestorer`, multiview element SPI, document/openElement additions, `EditorSettings.indentation()`. |
| `api.layer` | 1.1–1.12 | additional layer paths through registered drop handlers. |

Common external dependencies include the nbfx JavaFX wrapper library
(`org.netbeans.libs.nbfx.javafx`), `org.openide.util`, `org.openide.util.lookup`, and, where the
module uses files/layer data, `org.openide.filesystems`. The shell implementation additionally
uses upstream `org.netbeans.api.progress` and `org.openide.util.ui`.

Authoritative manifests:

- [api.shell project.xml](../../../nbfx-platform/nbfx.api.shell/nbproject/project.xml)
- [platform.shell project.xml](../../../nbfx-platform/nbfx.platform.shell/nbproject/project.xml)
- [platform.workspace project.xml](../../../nbfx-platform/nbfx.platform.workspace/nbproject/project.xml)
- [platform.content project.xml](../../../nbfx-platform/nbfx.platform.content/nbproject/project.xml)
- [api.layout project.xml](../../../nbfx-platform/nbfx.api.layout/nbproject/project.xml)
- [api.content project.xml](../../../nbfx-platform/nbfx.api.content/nbproject/project.xml)
- [api.views project.xml](../../../nbfx-platform/nbfx.api.views/nbproject/project.xml)
- [api.actions project.xml](../../../nbfx-platform/nbfx.api.actions/nbproject/project.xml)
- [api.product project.xml](../../../nbfx-platform/nbfx.api.product/nbproject/project.xml)
- [api.editor project.xml](../../../nbfx-platform/nbfx.api.editor/nbproject/project.xml)
- [api.diff project.xml](../../../nbfx-ide/nbfx.api.diff/nbproject/project.xml)
- [api.vcs project.xml](../../../nbfx-ide/nbfx.api.vcs/nbproject/project.xml)
- [ide.diff project.xml](../../../nbfx-ide/nbfx.ide.diff/nbproject/project.xml)
- [platform.theme project.xml](../../../nbfx-platform/nbfx.platform.theme/nbproject/project.xml)
- [platform.launcher project.xml](../../../nbfx-platform/nbfx.platform.launcher/nbproject/project.xml)

## Actual dependency direction

Arrows point from a consumer to its dependency. Only the shell-related subgraph is shown.

```mermaid
flowchart LR
    subgraph API["API modules"]
        SHELL["api.shell"]
        LAYOUT["api.layout"]
        CONTENT["api.content"]
        VIEWS["api.views"]
        ACTIONS["api.actions"]
        PRODUCT["api.product"]
        EDITOR["api.editor"]
        LAYER["api.layer"]
        RESOURCES["api.resources"]
        PROGRESS["api.progress"]
        STATUS["api.status"]
    end

    subgraph IMPL["Implementation modules"]
        PSHELL["platform.shell"]
        PWORK["platform.workspace"]
        PCONTENT["platform.content"]
        PTHEME["platform.theme"]
        PLAUNCH["platform.launcher"]
        PSTATUS["platform.status"]
    end

    SHELL --> LAYOUT
    SHELL --> CONTENT
    SHELL --> VIEWS
    SHELL --> ACTIONS
    SHELL --> LAYER
    SHELL --> RESOURCES

    LAYOUT --> RESOURCES
    LAYOUT --> LAYER
    CONTENT --> LAYOUT
    CONTENT --> RESOURCES
    CONTENT --> LAYER
    VIEWS --> CONTENT
    VIEWS --> EDITOR
    VIEWS --> LAYER
    ACTIONS --> EDITOR
    ACTIONS --> LAYER
    PRODUCT --> RESOURCES

    PSHELL --> SHELL
    PSHELL --> LAYOUT
    PSHELL --> CONTENT
    PSHELL --> VIEWS
    PSHELL --> ACTIONS
    PSHELL --> PRODUCT
    PSHELL --> EDITOR
    PSHELL --> PROGRESS
    PSHELL --> STATUS
    PSHELL --> PWORK
    PSHELL --> PCONTENT
    PSHELL --> PTHEME
    PSHELL --> PLAUNCH
    PSHELL --> PSTATUS

    PWORK --> SHELL
    PWORK --> VIEWS
    PWORK --> EDITOR
    PWORK --> ACTIONS
    PWORK --> LAYER
    PCONTENT --> CONTENT
    PCONTENT --> LAYER
    PTHEME --> VIEWS
    PTHEME --> LAYER
```

Adjacent IDE modules (outside the platform-only subgraph) add `api.diff 1.1` (no nbfx module
dependencies), `api.vcs 1.0` (`org.openide.filesystems`), and `ide.diff` depending on `api.diff 1.1`,
`api.editor 1.11`, `api.views 1.9` and the JavaFX wrapper; `ide.diff` exports only a friend package
(`org.netbeans.modules.nbfx.ide.diff`) to `ide.vcs`/tests. The multiview API/SPI packages
`org.netbeans.api.nbfx.multiview` and `org.netbeans.spi.nbfx.multiview` are public exports of
`api.editor`, not separate modules.

Important consequences:

- API modules do not depend on implementation modules.
- `platform.shell` depends on `platform.workspace`. The workspace module's complete direct nbfx
  API dependency list is `api.editor`, `api.actions`, `api.views`, `api.shell`, and `api.layer`
  (`org.netbeans.modules.nbfx.api.*`); its `project.xml` has no `api.lifecycle` dependency. Within
  the platform implementation subgraph, `platform.shell` is its only direct implementation-module
  consumer, so there is no implementation cycle.
- `api.content` does not depend on `api.theme` at this baseline. The target adds that edge.
- `api.views` currently depends on `api.editor`; the target module map places `NodeView` in
  `api.views` and treats editor as a separate content consumer.
- `api.actions` currently depends on editor/language APIs; the target action module is narrower.
- `platform.shell` owns `DefaultContentManager` by constructing
  `platform.content.DefaultContentManager`, and publishes it through the shell lookup.

## Public packages and friend access

| Module | Exported/public packages | Friend-only implementation access |
|---|---|---|
| `api.shell` | `org.netbeans.api.nbfx.shell`, `org.netbeans.api.nbfx.shell.shutdown`, `org.netbeans.spi.nbfx.shell` | None; these are API/SPI. |
| `api.layout` | `org.netbeans.api.nbfx.layout` | None. |
| `api.content` | `org.netbeans.api.nbfx.content` | None. |
| `api.views` | `org.netbeans.api.nbfx.view`, `org.netbeans.api.nbfx.views`, `org.netbeans.api.nbfx.icons` | None. |
| `api.editor` | `org.netbeans.api.nbfx.editor`, `org.netbeans.api.nbfx.breadcrumbs`, `org.netbeans.api.nbfx.completion`, `org.netbeans.api.nbfx.css`, `org.netbeans.api.nbfx.multiview`, `org.netbeans.spi.nbfx.editor`, `org.netbeans.spi.nbfx.multiview` | None; the multiview element SPI/API packages are public here. |
| `api.diff` | `org.netbeans.api.nbfx.diff` | None. |
| `api.vcs` | `org.netbeans.api.nbfx.vcs` | None. |
| `ide.diff` | No public package | `org.netbeans.modules.nbfx.ide.diff` is friend-only for `ide.vcs` and tests. |
| `platform.shell` | No general public package in `project.xml` | `org.netbeans.modules.nbfx.platform.shell` is a friend package for `nbfx.ide.workbench`, `nbfx.project.ui`, and `nbfx.java.navigation`. |
| `platform.workspace` | No general public package in `project.xml` | `org.netbeans.modules.nbfx.platform.workspace` is a friend package for `platform.shell` and `ide.workbench`. |
| `platform.content` | No general public package in `project.xml` | `org.netbeans.modules.nbfx.platform.content` is a friend package for `platform.shell`. |
| `platform.theme` | Both `org.netbeans.api.nbfx.theme` and `org.netbeans.modules.nbfx.platform.theme` | The implementation package is currently exported, unlike the target separation. |
| `platform.launcher` | `org.netbeans.modules.nbfx.platform.launcher` | None declared. |

Product code should import API/SPI only. A class being `public` in Java does not make its package
available to arbitrary NBM consumers. In particular, `ShellApplication`, `Docking`,
`DockRuntime`, `NbfxTabPane`, `AppState`, and `SessionRestorer` are implementation/friend types,
not the target product API.

Test dependencies may cross layers for test classpaths; they are not shipped runtime edges. For
example, `platform.shell` tests depend on FX test support and several platform implementations.

## Package-level reality

```text
org.netbeans.api.nbfx.shell
  ShellApplication-facing API:
    ShellContext, ShellWindow, ShellProvider, ShellFrame, ShellRegionHost,
    ShellChromeProfile/ShellProfileSpec/ShellProfileResolver,
    WindowManager, DockWindow, WindowOptions, WindowClosePolicy, WindowContent,
    CustomWindowProvider, CustomWindowRestoration, WindowContentState,
    DockPolicySpec, DockPolicy.fromSpec,
    WindowSystem, WindowSink, WindowState, AreaState,
    SessionState, SessionWindowState, ActiveWindowContext,
    shutdown/*

org.netbeans.spi.nbfx.shell
  Declarative pane/host SPI:
    WindowPane (7 components incl. capabilities), WindowPaneProvider,
    WindowPaneHost, WindowPaneContext

org.netbeans.api.nbfx.layout
  Pure CJAP layout model:
    PaneRole, ViewArea (+Builder), ViewAreaCapability, DockGroupSpec (+Builder),
    LayoutSpec, LayoutNode, LayoutBuilder, LayoutXml (incl. readNode/writeNode),
    PresentationId (incl. HEADERLESS), registration annotations

org.netbeans.api.nbfx.content
  Generic content and transfer:
    Content, ContentId, ContentState, ContentManager, ContentFactory,
    DockPlacement, DropRequest/Decision/Handler

org.netbeans.api.nbfx.multiview / org.netbeans.spi.nbfx.multiview
  Multiview editor-tab API/SPI (exported by api.editor):
    MultiViews, MultiViewDescription, MultiViewElement, MultiViewElementCallback,
    MultiViewElementRegistration

org.netbeans.api.nbfx.diff / org.netbeans.api.nbfx.vcs
  IDE diff and VCS model/SPI APIs (api.diff 1.1 / api.vcs 1.0):
    Diff, DiffOptions, DiffResult, UnifiedDiff, Difference,
    VcsFileState, VcsAnnotator

org.netbeans.modules.nbfx.platform.shell
  Live composition and legacy shell:
    ShellApplication, DefaultWindowManager, DockRuntime, Docking,
    FocusController, ActiveWindowContextService, WindowChromeProfiles,
    PaneCapabilities, DetachedWindowChrome, WindowActivation, ExternalDrop,
    FileDragAndDrop.localFilesFrom, NbfxTabPane, SlidingArea,
    MultiViewTab, SourceElement, WindowListMenuFactory,
    MainDockWindow, FloatingWindow, CustomWindow,
    AppState, SessionRestorer, DefaultShellRegionHost, frames/chrome

org.netbeans.modules.nbfx.platform.workspace
  Dock tree/area and window-system orchestration:
    DockArea, DockTree, DockTrees, WindowLayoutRegistry,
    DefaultWindowSystem, workspace.ViewStateStore (schema 2 SessionState)

org.netbeans.modules.nbfx.platform.content
  DefaultContentManager, DropRouter, ContentStateStore
```

Public vs implementation: `SessionState`, `SessionWindowState`, `ActiveWindowContext`,
`CustomWindowProvider`, `CustomWindowRestoration`, `DockWindow` and `WindowOptions` are public
API. `FocusController`, `WindowChromeProfiles`, `PaneCapabilities`, `MultiViewTab` and
`DetachedWindowChrome` are package-private implementation types; products observe focus through
`ActiveWindowContext`, not by importing them. `WindowListMenuFactory` (and `SourceElement`) are
`public` classes, but they live in `platform.shell`'s friend-only package, which is not exported
as product API.

Two especially important package splits remain:

1. `PaneRole` exists in both `api.shell` and `api.layout`; the live shell uses the former.
2. `ViewArea` exists in both `api.views` and `api.layout`; `WindowSystem` defaults use the former,
   while the pure CJAP layout API uses the latter.
3. `ViewAreaCapability` is declared in `api.layout` but is also consumed by the live
   `WindowPane.capabilities` set and `PaneCapabilities`; live enforcement does not imply the pure
   `api.layout.ViewArea.capabilities` field drives the dock.
4. `WindowState` is one window, `SessionWindowState` wraps one window plus options, and
   `SessionState` adds the active id and the MAIN invariant; they are distinct records, not
   aliases.

## Target module map and gaps

The ADR's target direction is:

```text
api.resources (M)       → none
api.product (M)         → api.resources
api.layout (M)          → api.resources, api.layer
api.theme (T2-FX)       → api.resources, api.layer, JavaFX
api.content (T2-FX)     → api.layout, api.theme, api.resources
api.docking (T2-FX)     → api.layout, api.content
api.views (T2-FX)       → api.layout, api.content, api.theme, api.nodes
api.actions (T2-FX)     → api.layer, JavaFX
api.nodes (M)           → api.resources, api.layer
api.editor (T2-FX)      → api.content, api.layout, api.theme
api.shell (T2-FX)       → api.product, api.layout, api.content, api.views,
                          api.actions, api.theme, api.docking, api.resources
api.plugins (T1)        → api.layer, api.resources
```

Target-only module boundaries not present at this baseline:

| Target module | Status | Current nearest reality |
|---|---|---|
| `api.theme` | **Target only** | Theme API package is exported from `platform.theme`. |
| `api.docking` | **Target only** | `DockPolicySpec` and executable docking contracts now live in `api.shell`; moving them to `api.docking` and wiring layout policy ids remain target work. Dock implementation remains in `platform.workspace`/`platform.shell`. |
| `platform.docking` | **Target only** | `DockArea`/`DockTree` are in `platform.workspace`; `DockRuntime` is in `platform.shell`. |
| `platform.shell.default` | **Target only** | `DefaultShellFrame` and renderers are inside `platform.shell`. |
| `platform.design` | **Target only** | Current CSS/control kit is not a separate design-system module. |
| `api.plugins` / `platform.plugins` | **Target only** | NBM lookup/layer discovery exists; no target contribution ownership/invalidation module. |
| `ShellRuntime` owner | **Target only** | `ShellApplication` plus global/static collaborators currently fills this role; `FocusController` and `ActiveWindowContext` are wired inside it. |
| `WindowStateStore` | **Target only** | Workspace `ViewStateStore` now persists schema-2 `SessionState`, but the named public store/role is still absent; shell `AppState` keeps sidecars. |
| `SessionState` | **Implemented** | Public `api.shell` records (1.21; options 1.23) and schema-2 workspace persistence; public `WindowSystem.snapshot()` is still absent. |
| `api.diff` / `api.vcs` / `ide.diff` | **Implemented** (IDE building blocks) | Real IDE-side modules with public diff and VCS APIs; they are separate from the platform shell's core layout/docking target map. |

The target also deletes `ShellBranding`, `ShellChromeProvider`, public `Docking`, public
`AppState`/`SessionRestorer`, and editor-specific transitional surfaces after consumer migration.
At this baseline those types/packages remain for compatibility or friend-internal use.

## Current versus target

Use the actual manifests for build changes at this baseline. Do not add a dependency on a target
module name that does not exist. The architectural direction is still valid: pure model modules
remain JavaFX-free, APIs stay above implementations, and platform must not depend on IDE modules.
The remaining work is to split the current combined modules and migrate consumers, not to invent
parallel APIs in product code.

Related chapters: [architecture overview](02-architecture-overview.md),
[startup](04-appshell-startup.md), [shutdown](05-appshell-shutdown.md),
[WindowSystem lifecycle](06-window-system-lifecycle.md), and
[window state and persistence](07-window-state-and-persistence.md).
