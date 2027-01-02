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

**Baseline:** `08877bb6ad` (`main`).

The names below are directory/module short names. Their NetBeans code-name bases are
`org.netbeans.modules.nbfx.<name>`. “Direct nbfx dependencies” lists module dependencies, not
transitive or test dependencies.

## 3.1 Shell-relevant modules

| Module | Role | Direct nbfx dependencies relevant to shell | Status/version |
|---|---|---|---|
| `nbfx.api.shell` | Public shell/window/chrome/profile/window-system/embedding API | `api.actions`, `api.resources`, `api.layout`, `api.content`, `api.layer`, `api.views`, `api.docking`, `api.product` | **Implemented**, spec **1.31** |
| `nbfx.api.docking` | Public docking request/policy/decision/result/modifier contracts | `api.layout`, `api.content` | **Implemented**, spec **1.0** |
| `nbfx.api.theme` | Public theme, tokens, manager, scope, policy, observable `HostTheme` and `@ThemeRegistration` API | `api.resources`, `api.layer`, JavaFX | **Implemented**, spec **1.5** |
| `nbfx.platform.shell` | T0 composition/runtime/frame/chrome/window/content/embedding implementation | `api.shell 1.31`, `api.docking 1.0`, `api.actions 2.8 floor`, `api.editor 1.16`, `api.views 1.13`, `api.layout 1.1`, `api.content 1.6`, `api.theme 1.5`, `platform.theme 1.2`, `platform.docking`, `platform.content`, `api.layer 1.11`, `api.product 1.0` plus status/progress/launcher | **Implemented** |
| `nbfx.platform.docking` | T0 dock tree/area and pure `WindowSystem` implementation | `api.editor`, `api.actions`, `api.views`, `api.shell 1.23 floor`, `api.layer` | **Implemented**; renamed from `platform.workspace` |
| `nbfx.platform.content` | T0 content manager, source router, drop router, state store | `api.content 1.7`, `api.layer 1.12` | **Implemented**, spec **1.3** |
| `nbfx.platform.theme` | Internal theme engine/default manager, background token cache/watcher and registration reapply; no exported public packages | `api.theme 1.5`, `api.layer 1.13`, `api.views 1.5`, JavaFX | **Implemented**, spec **1.4** |
| `nbfx.platform.product` | T0 build tooling for `product.yaml`, variants, provider generation | `api.product 1.0`, `api.resources 1.0`, SnakeYAML engine | **Implemented tooling; not in shell runtime** |
| `nbfx.api.layout` | Pure layout/spec/builder/XML/annotation API | `api.resources`, `api.layer` | **Implemented**, spec **1.1** |
| `nbfx.api.content` | Generic content, manager, drop and source contracts | `api.layout`, `api.layer` | **Implemented**, spec **1.7** |
| `nbfx.api.views` | View contracts, registries, `ViewContent`, `ViewToolBar`/`ViewTabPane`, `NodeView` | `api.editor`, `api.content`, `api.layer`, `api.nodes` | **Implemented**, spec **1.14** |
| `nbfx.api.actions` | Commands, registry, references, action context, file/folder context-menu contributors | `api.editor`, `api.language`, `api.layer` | **Implemented**, spec **2.11** |
| `nbfx.api.editor` | Editor document, multimethod/multiview API/SPI, editor `ContentManager` | `api.language`, `api.progress`, `api.layer` (1.6 floor) | **Implemented/transitional**, spec **1.16** |
| `nbfx.api.nodes` | Toolkit-free explorer model | `api.resources` | **Implemented**, spec **1.1** |
| `nbfx.api.layer` | Typed layer paths/registries | foundation | **Implemented**, spec **1.13** |
| `nbfx.api.resources` | Neutral resource references | foundation | **Implemented** |
| `nbfx.api.product` | Immutable runtime product metadata | `api.resources` | **Implemented** |
| `nbfx.platform.nodes` | Default JavaFX `NodeView` renderer | `api.nodes 1.1`, `api.views 1.14`, `api.resources`, editor/actions/property/layer | **Implemented** initial renderer |
| `nbfx.api.execution` | Public process execution contract: `ExecutionService`, `ExecutionDescriptor`, `ExecutionHandle`, `ExecutionOutput` (pipe and pseudo-terminal modes) | none | **Implemented**, spec **1.1** |
| `nbfx.platform.execution` | T0 execution service on pipes and platform pseudo-terminals (JDK POSIX PTY on macOS/Linux, ConPTY on Windows) | `api.execution 1.1` | **Implemented**; no manifest spec |
| `nbfx.api.terminal` | Public terminal contract: `TerminalService` and `TerminalRun` | `api.execution 1.1` | **Implemented**, spec **1.1** |
| `nbfx.platform.terminal` | T0 headless VT emulator, Canvas terminal view, settings/options, menu/find/links, run-in-terminal service | `api.terminal 1.1`, `api.execution 1.1`, `api.editor 1.0`, `api.actions 2.10`, `api.options 1.1`, `api.theme 1.2`, `api.views 1.10`, JavaFX | **Implemented**; not on `platform.shell` path |
| `nbfx.api.templates` | Public template metadata/registry/creator contracts (`TemplateRegistry`, `TemplateCreator`, `Template`, `TemplateRequest`, `TemplateCategory`, `TemplateIds`) | none (OpenIDE filesystems only) | **Implemented**, spec **1.0** |
| `nbfx.platform.templates` | T0 template registry/creator over configuration `Templates` and upstream `FileBuilder`/FreeMarker | `api.templates 1.0` plus upstream `org.netbeans.api.templates 1.42` | **Implemented**; no manifest spec |
| `nbfx.api.wizard` | Public JavaFX wizard contract and registration: `Wizard`, `WizardPanel`, `WizardMessage`, `WizardDisplayer`, `WizardRegistry` | `api.layer 1.5`, JavaFX | **Implemented**, spec **1.2** |
| `nbfx.platform.wizard` | JavaFX wizard dialog implementation (`WizardDialog`, `WizardDisplayerImpl`) with steps, messages and dynamic pages | `api.wizard 1.2`, JavaFX | **Implemented**; no manifest spec |

Adjacent IDE modules include `api.diff 1.1`, `api.vcs 1.0`, `ide.diff`, `ide.vcs 1.13`, and
`ide.build 1.1`. The multiview API/SPI packages
`org.netbeans.api.nbfx.multiview` and `org.netbeans.spi.nbfx.multiview` are public exports of
`api.editor`.

## 3.2 Exact version floors

- `api.shell` manifest: **1.31**. `platform.shell` requires `api.shell` **1.31**, `api.docking`
  **1.0**, `api.actions` **2.8 floor** (the module itself is **2.11**), `api.editor` **1.16**,
  `api.views` **1.13**, `api.layout` **1.1**, `api.content` **1.6**, `api.theme` **1.5**, and
  `platform.theme` **1.2**. `platform.shell` therefore uses the live-host-theme API surface, while
  its `api.actions` requirement remains the lower 2.8 floor.
- `platform.shell` directly requires `api.layer` **1.11**; `api.layer` itself is **1.13**.
  `api.editor` directly requires `api.layer` **1.6**.
- `platform.docking` requires `api.shell` **1.23**.
- `api.theme` is **1.5**; `platform.theme` is **1.4**, requires `api.theme` **1.5**, `api.layer`
  **1.13** and `api.views` **1.5**, and exports no public packages.
- `api.content` is **1.7** and requires `api.layer` **1.12**; `platform.content` requires
  `api.content` **1.7** and `api.layer` **1.12**.
- `api.actions` is **2.11**; `api.views` is **1.14** and requires `api.nodes` **1.1**;
  `api.nodes` is **1.1**; `api.editor` is **1.16**; `api.layer` is **1.13**.
- `api.execution` is **1.1**; `platform.execution` requires `api.execution` **1.1**.
  `api.terminal` is **1.1** and requires `api.execution` **1.1**; `platform.terminal` requires
  `api.terminal` **1.1**, `api.execution` **1.1**, `api.editor` **1.0**, `api.actions` **2.10**,
  `api.options` **1.1**, `api.theme` **1.2**, `api.views` **1.10** and JavaFX **1.0**.
- `api.templates` is **1.0** and uses OpenIDE filesystems only; `platform.templates` requires
  `api.templates` **1.0** and upstream `org.netbeans.api.templates` **1.42** (its `FileBuilder` and
  FreeMarker support).
- `api.wizard` is **1.2** and requires `api.layer` **1.5** and JavaFX **1.0**;
  `platform.wizard` requires `api.wizard` **1.2** and JavaFX **1.0**.
- `platform.product` is build-time tooling. `platform.shell` does **not** depend on it; the
  conformance fixture verifies product tooling and SnakeYAML are not on the shell runtime path.
  Likewise `platform.shell` does not depend on execution, terminal, templates or wizard modules.

## 3.3 Landed version landmarks

| API | Version | Landed surface |
|---|---:|---|
| `api.shell` | 1.19 | `DockWindow.dispose()` |
| `api.shell` | 1.20 | `CustomWindowProvider` / `CustomWindowRestoration` |
| `api.shell` | 1.21 | `SessionState`, `SessionWindowState` |
| `api.shell` | 1.22 | `WindowSink.snapshotSession()` |
| `api.shell` | 1.23 | Safe per-window session options |
| `api.shell` | 1.24 | `WindowPane.capabilities` |
| `api.shell` | 1.25 | `ActiveWindowContext` (`openWindows` in 1.26) |
| `api.shell` | 1.27 | `DockWindow.title()` |
| `api.shell` | 1.28 | `ShellChromeProfile.customizableToolBar` |
| `api.shell` | 1.29 | Docking contracts moved to `api.docking` |
| `api.shell` | 1.30 | `ShellContext.product()` |
| `api.shell` | 1.31 | `ShellEmbedding`, `ShellEmbeddingProvider` |
| `api.docking` | 1.0 | `DockDecision`, `DockModifier`, `DockPolicy`, `DockPolicySpec`, `DockRequest`, `DockResult` |
| `api.theme` | 1.0–1.4 | Theme/manager/tokens/scope, explicit host scope, install/policy, `@ThemeRegistration` |
| `api.theme` | 1.5 | Observable `HostTheme.themeProperty()` (constant snapshot default) and paired `ThemePolicy.alternateDefaultTheme` / live OS-scheme following while policy-seeded; `platform.theme` 1.4 adds background token cache, user-theme watcher and registration reapply |
| `api.actions` | 2.8–2.10 | `getCategory`, `scopesToActiveDocument`, removal of `createScoped`, `OUTPUT_FILTER` |
| `api.actions` | 2.11 | `FileContextMenuContributor.itemsToCreateIn(FileObject)` for New menus in file/folder trees |
| `api.execution` | 1.0–1.1 | `ExecutionService`/descriptor/handle/output; 1.1 adds PTY execution (`withPty`, `withoutPty`, `isPty`, PTY sizes, `resize`, `isPtySupported`) |
| `api.terminal` | 1.0–1.1 | `TerminalService.isSupported()`/`open(Path)`; 1.1 adds `run(id,title,again)`, `runsPrograms()` and `TerminalRun` |
| `api.templates` | 1.0 | `TemplateRegistry`, `TemplateCreator`, `Template`, `TemplateCategory`, `TemplateRequest`, `TemplateIds` |
| `api.wizard` | 1.2 | `Wizard.getSteps()`, re-queried `getPages()`, `WizardPanel` change listener/message/finishable/initial focus, `WizardMessage` |
| `api.content` | 1.7 | `ContentSource`, `SourceHandler`, `ContentManager.open(ContentSource)` |
| `api.editor` | 1.15–1.16 | `LineNote`/`setLineNotes`, `isSaveable()` |
| `api.views` | 1.14 | `NodeView`, `NodeContextMenuBuilder`, `NodeViewFactory` |
| `api.nodes` | 1.1 | `NodeModel`, `ChildrenModel`, `ChildFactory`, `ExplorerContext`, simple models |
| `api.layer` | 1.13 | `LayerPaths.THEMES` |

## 3.4 Dependency graph

```mermaid
flowchart LR
    subgraph API["API modules"]
        SHELL["api.shell"]
        DOCKAPI["api.docking"]
        THEMEAPI["api.theme"]
        LAYOUT["api.layout"]
        CONTENT["api.content"]
        VIEWS["api.views"]
        ACTIONS["api.actions"]
        PRODUCT["api.product"]
        EDITOR["api.editor"]
        NODES["api.nodes"]
        LAYER["api.layer"]
        RESOURCES["api.resources"]
    end
    subgraph IMPL["Implementation modules"]
        PSHELL["platform.shell"]
        PDOCK["platform.docking"]
        PCONTENT["platform.content"]
        PTHEME["platform.theme"]
        PNODES["platform.nodes"]
        PEXEC["platform.execution"]
        PTERM["platform.terminal"]
        PTPL["platform.templates"]
        PWIZ["platform.wizard"]
    end
    subgraph EXT["Landed extension APIs"]
        EXECAPI["api.execution"]
        TERMAPI["api.terminal"]
        TPLAPI["api.templates"]
        WIZAPI["api.wizard"]
    end

    SHELL --> DOCKAPI
    SHELL --> PRODUCT
    SHELL --> LAYOUT
    SHELL --> CONTENT
    SHELL --> VIEWS
    SHELL --> ACTIONS
    SHELL --> LAYER
    SHELL --> RESOURCES
    DOCKAPI --> LAYOUT
    DOCKAPI --> CONTENT
    THEMEAPI --> RESOURCES
    THEMEAPI --> LAYER
    VIEWS --> NODES
    VIEWS --> EDITOR
    VIEWS --> CONTENT
    NODES --> RESOURCES
    EDITOR --> LAYER
    ACTIONS --> EDITOR
    PRODUCT --> RESOURCES

    PSHELL --> SHELL
    PSHELL --> DOCKAPI
    PSHELL --> THEMEAPI
    PSHELL --> PDOCK
    PSHELL --> PCONTENT
    PSHELL --> PTHEME
    PSHELL --> PNODES
    PDOCK --> SHELL
    PCONTENT --> CONTENT
    PTHEME --> THEMEAPI
    PNODES --> VIEWS
    PNODES --> NODES
    PEXEC --> EXECAPI
    TERMAPI --> EXECAPI
    PTERM --> TERMAPI
    PTERM --> EXECAPI
    PTERM --> EDITOR
    PTERM --> ACTIONS
    PTERM --> THEMEAPI
    PTERM --> VIEWS
    PTPL --> TPLAPI
    PWIZ --> WIZAPI
    WIZAPI --> LAYER
```

Important boundaries:

- API modules do not depend on implementation modules.
- `platform.shell` depends on `platform.docking`; `platform.docking` does not depend back on
  `platform.shell`.
- `platform.theme` exports no public package. Products compile against `api.theme` **1.5** and
  resolve `ThemeManager` by service lookup; `platform.theme` **1.4** requires `api.theme` 1.5.
- `platform.product` is tooling only and is not a runtime dependency of the shell.
- `platform.shell` does not depend on execution, terminal, templates or wizard modules. Those are
  stick-on platform services consumed by IDE/product modules: `platform.execution` implements
  `api.execution` 1.1, `platform.terminal` implements `api.terminal` 1.1 on `api.execution` 1.1,
  `platform.templates` implements `api.templates` 1.0 on upstream NetBeans `FileBuilder`, and
  `platform.wizard` implements `api.wizard` 1.2. `java.navigation` reaches the New menu only
  through `api.actions` 2.11 `FileContextMenuContributor.itemsToCreateIn`.
- Existing `api.views -> api.editor`, `api.actions -> api.editor/language`, and duplicated
  `PaneRole`/`ViewArea` types remain transitional relative to the long-term target map.

## 3.5 Public packages and friend access

| Module | Public packages / access |
|---|---|
| `api.shell` | `org.netbeans.api.nbfx.shell`, `org.netbeans.api.nbfx.shell.shutdown`, `org.netbeans.spi.nbfx.shell` |
| `api.docking` | `org.netbeans.api.nbfx.docking` |
| `api.theme` | `org.netbeans.api.nbfx.theme` |
| `api.layout` | `org.netbeans.api.nbfx.layout` |
| `api.content` | `org.netbeans.api.nbfx.content` |
| `api.views` | `org.netbeans.api.nbfx.view`, `org.netbeans.api.nbfx.views`, `org.netbeans.api.nbfx.icons` |
| `api.actions` | `org.netbeans.api.nbfx.actions` |
| `api.nodes` | `org.netbeans.api.nbfx.nodes` |
| `api.execution` | `org.netbeans.api.nbfx.execution` |
| `api.terminal` | `org.netbeans.api.nbfx.terminal` |
| `api.templates` | `org.netbeans.api.nbfx.templates` |
| `api.wizard` | `org.netbeans.api.nbfx.wizard` |
| `api.editor` | editor, breadcrumbs, completion, css, multiview API/SPI packages |
| `platform.shell` | No public package; friend package for IDE workbench/project UI/java navigation |
| `platform.docking` | No public package; friend for `platform.shell` and `ide.workbench` |
| `platform.content` | No public package; friend for `platform.shell` |
| `platform.theme` | No public package |
| `platform.product` | No public package; build tooling only |
| `platform.nodes` | No public package; default `NodeViewFactory` service implementation |
| `platform.execution` | No public package; `ExecutionService` provider on pipes and platform PTYs |
| `platform.terminal` | No public package; Terminal view provider, surrounding commands/options and `TerminalService` provider |
| `platform.templates` | No public package; `TemplateRegistry`/`TemplateCreator` service provider |
| `platform.wizard` | No public package; `WizardDisplayer` and dialog implementation |

A class being `public` inside a friend/internal package does not make it product API. In particular
`ShellApplication`, `DefaultWindowManager`, `DockRuntime`, `NbfxTabPane`, `AppState`,
`SessionRestorer`, `DefaultShellRegionHost`, `MultiViewTab`, `SourceElement`, `HostThemeSupport`,
`NbfxTheme`, and `ToolBarCustomizer` are implementation types.

## 3.6 Package-level reality

```text
org.netbeans.api.nbfx.shell
  WindowManager, DockWindow, WindowOptions, WindowClosePolicy, WindowContent,
  CustomWindowProvider, CustomWindowRestoration, WindowContentState,
  WindowSystem, WindowSink, WindowState, SessionState, SessionWindowState,
  ActiveWindowContext, ShellProvider, ShellFrame, ShellRegionHost,
  ShellChromeProfile, ShellProfileSpec/Resolver, ShellContext, ShellEmbedding,
  ShellEmbeddingProvider, shutdown/*

org.netbeans.api.nbfx.docking
  DockRequest, DockDecision, DockResult, DockModifier, DockPolicy, DockPolicySpec

org.netbeans.api.nbfx.theme
  Theme, ThemeManager, ThemeMode, ThemeTokens, ThemeScope, HostTheme,
  ThemePolicy, ThemePolicyProvider, ThemeRegistration(s),
  ThemeToken, ThemeTokenProvider, ThemeTokenRegistration(s), ThemeTokenType

org.netbeans.api.nbfx.execution
  ExecutionService, ExecutionDescriptor, ExecutionHandle, ExecutionOutput

org.netbeans.api.nbfx.terminal
  TerminalService, TerminalRun

org.netbeans.api.nbfx.templates
  TemplateRegistry, TemplateCreator, Template, TemplateRequest, TemplateCategory, TemplateIds

org.netbeans.api.nbfx.wizard
  Wizard, WizardPanel, WizardMessage, WizardDisplayer, WizardRegistry, WizardEntry,
  WizardRegistration

org.netbeans.modules.nbfx.platform.shell
  ShellApplication, EmbeddedShell, DefaultWindowManager, DockRuntime, Docking,
  LayoutComposition, WindowCompositionResolver, ProductComposition, ProductAppearance,
  WindowThemePolicy, FocusController, ActiveWindowContextService,
  DefaultShellFrame, DefaultShellRegionHost, ToolBarContainer, ToolBarItems,
  ToolBarCustomizer, ToolBarMenu, ToolBarEdit, ToolBarCommands,
  NbfxTabPane, SlidingArea, MultiViewTab, SourceElement, WindowListMenuFactory,
  MainDockWindow, FloatingWindow, CustomWindow, AppState, SessionRestorer,
  HostThemeSupport

org.netbeans.modules.nbfx.platform.docking
  DockArea, DockTree, DockTrees, WindowLayoutRegistry, ViewStateStore,
  DefaultWindowSystem, DockHost, DropTarget, PlatformWindowLayout

org.netbeans.modules.nbfx.platform.content
  DefaultContentManager, SourceRouter, DropRouter, ContentStateStore

org.netbeans.modules.nbfx.platform.theme
  NbfxTheme, ThemeRegistry, ThemeTokenRegistry, ThemeRegistrationSupport,
  ThemeMenuFactory, impl/* (DefaultThemeManager, ThemeScopeImpl, DefaultThemeTokens)

org.netbeans.modules.nbfx.platform.execution
  ProcessExecutionService, ProcessExecution, Posix, PtyExecution, ConPty, ConPtyExecution

org.netbeans.modules.nbfx.platform.terminal
  DefaultTerminalService, DefaultTerminalRun, TerminalViewProvider, TerminalPane,
  TerminalSession, TerminalEmulator, VtParser, TerminalScreen, TerminalView,
  TerminalSettings, TerminalOptionsPanel, TerminalCommandsProvider

org.netbeans.modules.nbfx.platform.templates
  TemplateService

org.netbeans.modules.nbfx.platform.wizard
  WizardDialog, WizardDisplayerImpl
```

## 3.7 Current versus target

Landed in this baseline: `api.docking`, `api.theme` 1.5 (`HostTheme.themeProperty()`,
paired `ThemePolicy.alternateDefaultTheme`), `platform.theme` 1.4 internalization with background
token cache/watcher and registration reapply, `api.nodes`/`NodeView`, content-source API, product
descriptors/composition, embedded shell with live host-theme scopes, `api.actions` 2.11 file/folder
context-menu creation items, tool bar customization, and the execution, terminal, template and
wizard API/implementation module pairs. Still absent or transitional:

- target named `WindowStateStore` (schema-2 session still in
  `platform.docking.ViewStateStore`);
- target fully clean module graph (remaining editor/language edges from actions/views and duplicate
  layout/legacy view types);
- production source routing into shell/editor open call sites;
- full per-window `ShellFrame`/region-host chrome and public three-fact focus controller;
- `platform.design` as a separate kit module.

Related: [architecture](02-architecture-overview.md), [startup](04-appshell-startup.md),
[persistence](07-window-state-and-persistence.md), [API catalog](23-public-api-catalog.md), and
[product composition](29-product-composition-and-descriptors.md).
