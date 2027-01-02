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
# 23. Public API catalog

**Baseline:** `08877bb6ad` on `docs/cjap-shell-ui-manual`.
**Scope:** the public contracts actually present in this checkout, not the complete CJAP target.

## 23.1 How to read this catalog

The labels have the same meaning as in the [manual introduction](README.md):

- **Implemented** — present with direct implementation and test coverage.
- **Partial** — usable, but narrower than the CJAP target.
- **Legacy** — still public and used during migration.
- **Target only** — described by the ADR/reference but absent here.

Unless a row says otherwise:

- JavaFX scene/window mutation and Node creation happen on the JavaFX Application Thread (FX thread).
- Immutable records and pure resolvers may be used from any thread.
- A method documented as returning a list/snapshot returns an immutable list unless its own contract says otherwise.
- “Nullable” means the implementation actually accepts or returns `null`; it is not an invitation to invent a fallback.

Two package distinctions matter throughout:

| Concept | Baseline package | Target package |
|---|---|---|
| Logical layout area identity | `org.netbeans.api.nbfx.layout.PaneRole` | same |
| Legacy physical pane role | `org.netbeans.api.nbfx.shell.PaneRole` | removed/replaced |
| Docking request/decision/policy | `org.netbeans.api.nbfx.docking` (`api.docking 1.0`) | same (moved from `api.shell` in 1.29) |
| Neutral placement/mode | `org.netbeans.api.nbfx.content` | same |
| Theme API | `org.netbeans.api.nbfx.theme` (`api.theme 1.5`); `platform.theme` 1.4 is internal with no exported packages | same |
| Explorer model | `org.netbeans.api.nbfx.nodes` (`api.nodes 1.1`); `NodeView` in `api.views 1.14` | same/unified views |

**Version note:** the current API modules are `api.shell 1.31`, `api.docking 1.0`, `api.theme 1.5`, `api.actions 2.11`, `api.editor 1.16`, `api.content 1.7`, `api.layer 1.13`, `api.layout 1.1`, `api.nodes 1.1`, `api.views 1.14`, `api.product 1.0`, and `api.resources 1.0`, with adjacent platform APIs `api.execution 1.1`, `api.terminal 1.1`, `api.templates 1.0`, and `api.wizard 1.2`. Runtime modules include `platform.shell`, `platform.docking` (renamed from `platform.workspace`), `platform.content 1.3`, `platform.theme 1.4` (not exported), `platform.nodes`, `platform.execution`, `platform.terminal`, `platform.templates`, `platform.wizard`, and `platform.product` (build tooling only). `platform.shell` requires `api.shell 1.31`, `api.docking 1.0`, `api.theme 1.5`, `api.actions 2.8` (floor unchanged), `api.editor 1.16`, `api.views 1.13`, `api.layout 1.1`, `api.layer 1.11`, `api.content 1.6`, and `platform.docking`; execution, templates, and wizard modules are test-only dependencies for conformance. The platform shell classpath deliberately contains no `platform.product` classes or SnakeYAML; `AppShellConformanceTest.shellRuntimeHasNoProductYamlTooling` proves that boundary.

| API addition | Since |
|---|---|
| `WindowClosePolicy` | `api.shell 1.15` |
| `DockPolicySpec` / `DockPolicy.fromSpec` | originally `api.shell 1.16`; moved to `api.docking 1.0` |
| `WindowManager.canUndo` / `undo` / `canRedo` / `redo` | `api.shell 1.17` |
| `WindowManager.moveGroup` | `api.shell 1.18` |
| `DockWindow.dispose` | `api.shell 1.19` |
| `CustomWindowProvider` / `CustomWindowRestoration` | `api.shell 1.20` |
| `SessionState` / `SessionWindowState` | `api.shell 1.21` |
| `WindowSink.snapshotSession` | `api.shell 1.22` |
| `SessionWindowState` visibility and safe option components | `api.shell 1.23` |
| `WindowPane.capabilities` | `api.shell 1.24` |
| `ActiveWindowContext` | `api.shell 1.25` |
| `ActiveWindowContext.openWindows` | `api.shell 1.26` |
| `DockWindow.title` | `api.shell 1.27` |
| `ShellChromeProfile.customizableToolBar` | `api.shell 1.28` |
| Docking contracts moved to `api.docking`; `WindowManager` uses docking types | `api.shell 1.29` / `api.docking 1.0` |
| `ShellContext.product()` | `api.shell 1.30` |
| `ShellEmbedding` / `ShellEmbeddingProvider` | `api.shell 1.31` |
| `LayoutXml.readNode` / `writeNode` | `api.layout 1.1` |
| `ActionIds` pane/window commands (maximize through cycling) | `api.actions 2.2`–`2.6` |
| `ActionIds.CLOSE_OTHER_WINDOWS` | `api.actions 2.7` |
| `Command.getCategory` | `api.actions 2.8` |
| `Command.scopesToActiveDocument`; `ActionRegistry.createScoped`/`CommandsProvider.createScoped` removed | `api.actions 2.9` |
| `ActionIds.OUTPUT_FILTER` | `api.actions 2.10` |
| `FileContextMenuContributor.itemsToCreateIn` | `api.actions 2.11` |
| `ViewContent`, `ViewToolBar`, `ViewTabPane` | `api.views 1.10` / `1.12` |
| `ActiveComponent.LookupComponent` | `api.views 1.13` |
| `NodeView`, `NodeViewFactory`, `NodeContextMenuBuilder` | `api.views 1.14` |
| `ContentManager.activate`; `Content` no longer `AutoCloseable` | `api.content 1.6` |
| `ContentSource`, `SourceHandler`, `ContentManager.open(ContentSource)` | `api.content 1.7` |
| `LineNote` / `EditorDocument.setLineNotes` | `api.editor 1.15` |
| `EditorDocument.isSaveable` | `api.editor 1.16` |
| `MultiViews` and the multi-view SPI; `EditorSettings.indentation`; `ContentManager.openElement(..., Consumer)` | `api.editor 1.7`, `1.13`, `1.14` |
| `NodeModel`, `ChildrenModel`, `ChildFactory`, `ExplorerContext`, simple models | `api.nodes 1.1` |
| `ThemeManager`, `Theme`, `ThemeTokens`, `ThemeScope`, `HostTheme`, `ThemePolicy`, `ThemePolicyProvider` | `api.theme 1.0` |
| `ThemeManager.createScope(Parent, Theme)` | `api.theme 1.1` |
| `ThemeManager.install` / `dispose` / `isInstalled` / `mode` / `attach(DialogPane)` / `attachIfInstalled` / `SCENE_THEME_PROPERTY` | `api.theme 1.2` |
| `ThemeManager.configure` / `policy()`; product theme-policy wiring | `api.theme 1.3` |
| `@ThemeRegistration` / `ThemeRegistrations` | `api.theme 1.4` |
| `HostTheme.themeProperty` / `ThemePolicy.alternateDefaultTheme` | `api.theme 1.5` |
| `LayerPaths.THEMES` (`NbFx/Themes`) | `api.layer 1.13` |

See [current-to-target migration](27-current-to-target-migration.md) for the package moves and [theme manager, themes, and scopes](31-theme-manager-themes-and-scopes.md) for the theme contracts in practice.

## 23.2 Shell composition: application, provider, frame, context, window

### `ShellProvider` — Implemented

```java
@FunctionalInterface
public interface ShellProvider {
    ShellFrame create(ShellContext context, ShellChromeProfile profile);
}
```

- Called on the FX thread after runtime services and the selected profile are in `ShellContext.lookup()`.
- Zero providers select the neutral default frame; one selects the product frame; more than one fails before frame creation.
- The returned frame must be nonnull.
- There is no priority, superseding, or class-name selection.
- Source: [`ShellProvider.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProvider.java).

### `ShellFrame` — Implemented, but narrower than target

```java
public interface ShellFrame extends AutoCloseable {
    Node root();
    void setDockRoot(Node dockRoot);
    ShellRegionHost regions();
    @Override void close();
}
```

| Member | Contract and ownership |
|---|---|
| `root()` | Stable, nonnull frame root. The shell places it in the main scene. A provider must return an unparented root. |
| `setDockRoot(Node)` | Mounts the exact runtime-owned dock root. It does not transfer dock ownership to the frame. FX thread only. |
| `regions()` | Must return the exact runtime `ShellRegionHost` published in the context, not a replacement host. |
| `close()` | Releases frame-specific resources. The neutral frame is idempotent. The shell closes the frame during startup rollback and shutdown. |

**Absent:** `ShellFrame.overlays()`. It is deliberately deferred until `OverlayHost` exists in `api.content`.

Source: [`ShellFrame.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellFrame.java), [`DefaultShellFrame.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellFrame.java).

### `ShellContext` — Implemented, Legacy shape

```java
public record ShellContext(Lookup lookup) {
    public ActionRegistry actions();
    public ActionContext actionContext();
    public ShellWindow window();
    public Product product();          // @since 1.30, null on the neutral path
    public ShellChromeProfile profile();
    public Command command(String id);
    @Deprecated public Command command(String id, ObservableValue<Boolean> preferFile);
    public javafx.scene.Node icon(Command command, double size);
}
```

- `lookup` is required and nonnull.
- `actions()`, `actionContext()`, `product()`, and `window()` return `null` when absent. `window()` is normally absent before shell startup. `product()` reads the `Product` the shell resolved and published before frame creation; it is `null` when no `ProductProvider` is registered.
- `profile()` returns the lookup profile or `ShellChromeProfile.ALL`.
- `command(id)` consults `ShellCommandResolver` first, then `ActionRegistry.find(id)`, and returns `null` when unresolved.
- The two-argument `command` overload ignores `preferFile` and delegates to `command(id)`; it is deprecated.
- `icon(...)` returns a new Node or `null`. A command's own icon wins over `ShellIconProvider`.
- The target reference's multi-service `ShellContext(Product, ShellWindow, WindowManager, WindowSystem, ContentManager, ViewManager, ActionRegistry, ActionContext, ThemeManager, Lookup)` **does not exist** in this baseline; `product()` is exposed through the lookup-backed context instead.

Source: [`ShellContext.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellContext.java).

### `ShellWindow` — Legacy

```java
public interface ShellWindow {
    Stage stage();
    BorderPane root();
    TabPane mainPane();
    Node slidingArea();
    WindowManager windowManager();
}
```

This is the stable facade currently offered, but it still exposes JavaFX `Stage`, `BorderPane`, and `TabPane`. It does **not** expose the target `Window window()`, `Parent root()`, or `WindowSystem windowSystem()` members.

Source: [`ShellWindow.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellWindow.java).

### `ShellWindowProvider` — Implemented, process-wide limitation

```java
public interface ShellWindowProvider {
    ShellWindow window();
}
```

The runtime publishes one window through global lookup while the shell runs and clears it on stop. It returns `null` before start and after stop. This reflects the current one-shell-per-JVM model, not the target per-application `ShellRuntime` model.

Source: [`ShellWindowProvider.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellWindowProvider.java).

### `ShellEmbedding` and `ShellEmbeddingProvider` — Implemented, `@since 1.31`

```java
public interface ShellEmbedding extends AutoCloseable {
    Node root();
    ShellContext context();       // null after close
    List<String> stylesheets();   // component sheet, then resolved product sheets
    @Override void close();

    static ShellEmbedding open();
    static ShellEmbedding open(Lookup lookup);
}

@FunctionalInterface
public interface ShellEmbeddingProvider {
    ShellEmbedding open(Lookup lookup);
}
```

- `open`/`close` require the JavaFX Application Thread. The supplied lookup is the composition lookup; `ProxyLookup` over host services and `Lookup.getDefault()` is the usual layering.
- Exactly one `ShellEmbeddingProvider` service must exist. Zero/multiple providers, a null provider, or a provider returning null throw `IllegalStateException`.
- Embedded mode reuses the standalone composition pipeline (optional product, layout/pane composition, profile, regions/frame, content/window/policy services) but creates no `Stage`/`Scene`, does not install or apply the application theme, does not write `AppState`/sessions, and never exposes a MAIN handle through embedded `WindowManager.windows()`.
- Only one active shell runtime (standalone or embedded) is allowed per JVM; opening while another is active throws `IllegalStateException("An active shell runtime is already open")`.
- `root()` is the unparented embedded root. On attachment to a host `Scene`, the component stylesheet is inserted at index 0 only if absent; close removes only sheets the embedding inserted, keeping host-owned copies.
- `stylesheets()` is immutable: `NbfxTabPane.stylesheet()` first, then resolved product stylesheets in declaration order (missing resources logged/skipped).
- A `HostTheme` in the lookup applies host-owned explicit `ThemeScope`s to the embedded root, its custom and detached windows, shell dialogs, and popups owned by the embedded content; it follows `HostTheme.themeProperty()` live without touching host scene stylesheets or properties. A missing/null theme property, null initial theme value, or missing `ThemeManager` fails open and rolls back.
- Hiding a scoped custom/detached window, dialog, or popup closes its host scope; showing it again reapplies the current host theme. `close()` disposes all host-theme scopes.
- `close()` is idempotent, closes host-theme scopes, disposes non-MAIN embedded windows, closes open content without confirmation, closes frame/region host/toolbars, deregisters panes/runtime, removes inserted sheets, detaches root, clears `context()`, and releases the active runtime slot. See [embedded shell and host themes](30-embedded-shell-and-host-themes.md).

Sources: [`ShellEmbedding.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellEmbedding.java), [`ShellEmbeddingProvider.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/spi/nbfx/shell/ShellEmbeddingProvider.java), [`EmbeddedShell.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EmbeddedShell.java).

### `ActiveWindowContext` — Implemented, `@since 1.25` (open list `1.26`)

```java
public interface ActiveWindowContext {
    ObservableValue<WindowId> activeWindow();   // never null, @since 1.25
    ObservableValue<DockGroupId> activeGroup(); // null when no group has focus, @since 1.25
    ObservableList<WindowId> openWindows();     // read-only, MAIN first, @since 1.26
}
```

- Published as a global-lookup service by `ActiveWindowContextService`.
- Values change on the FX thread. The active window is never `null`; the service clamps a missing window to `SessionWindowState.MAIN_ID`.
- A window switch clears the old group **before** publishing the new window, so a listener may see `window`/`null` transiently but never the previous window's group.
- `openWindows()` is an unmodifiable observable list. It starts as `[MAIN]`, is updated when windows are created, shown, hidden, closed, redocked, or restored, and always contains at least MAIN while the shell runs. Hidden windows remain open and listed; the implementation also maintains an internal `showingWindows()` list so cycling and enablement can ignore hidden windows.
- The active content is **not** part of this contract; it remains `ActiveComponentContext`.
- The shell's internal `FocusController` owns the focus policy behind this service, but `FocusController` itself is package-private implementation, not public API. `FocusControllerTest`, `WindowManagerTest`, and `PaneFocusTest` cover the internal focus/active-window behavior.

Source: [`ActiveWindowContext.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java), [`ActiveWindowContextService.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ActiveWindowContextService.java).

### `ShellApplication` — Legacy composition root

`ShellApplication` is an implementation class, not a product API to subclass. Its `start(Stage)` is final. New products use `ShellProvider`, `ShellEmbedding`, or the neutral frame. Existing subclasses retain the legacy hooks `prepare`, pane creation, `decorate`, `sceneReady`, `started`, `restoreSession`, `captureSession`, and `stopping` until consumer migration.

The class owns a `DockRuntime`, but there is no public `ShellRuntime` type. Standalone startup now requires the `ThemeManager` service, installs/disposes it around the shell lifecycle, resolves an optional `Product`, configures the product theme policy before frame creation, selects the first-run composition through `WindowCompositionResolver`/`LayoutComposition`, and publishes `Product` in `ShellContext`. Docking/tab registries and the static `Docking` facade remain process-wide.

Source: [`ShellApplication.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java).

## 23.3 Shell regions and contributions

### Region identity and kind — Implemented

```java
public record ShellRegionId(String namespace, String name) {
    // BRAND, MENUBAR, TOOLBAR, RIBBON, DOCK, STATUS, OVERLAY
    public static ShellRegionId of(String value);
    public String value();
}

public record ShellRegionKind(String id) {
    // BRAND, MENUBAR, TOOLBAR, RIBBON, DOCK, STATUS, OVERLAY
    public static ShellRegionKind of(String value);
    public String value();
}
```

Built-ins accept case-insensitive short and canonical forms. Product ids/kinds require `namespace:name`; namespace and name match `[A-Za-z0-9][A-Za-z0-9._-]*`.

### `ShellRegionSpec` — Implemented

```java
public record ShellRegionSpec(
        ShellRegionId id,
        ShellRegionKind kind,
        int position,
        Set<String> profiles,
        AreaStyle style,
        boolean visibleByDefault)
```

- `id`, `kind`, `profiles`, and `style` are nonnull.
- Profiles are copied and must be nonblank atomic tokens: no whitespace, ISO control, or comma.
- Empty `profiles` means all profiles.
- `visibleByDefault` is independent of profile applicability.

### `ShellRegionRegistry` — Implemented

```java
public static List<ShellRegionSpec> discover();
public static Optional<ShellRegionSpec> find(ShellRegionId id);
public static List<ShellRegionSpec> forProfile(String profileId);
```

Discovery reads direct child folders under `NbFx/ShellRegions`, orders by position then canonical id, logs and skips malformed entries, and keeps the first duplicate canonical id. Folder names are read with `getNameExt()`, so dotted ids such as `com.acme:sidebar.pane` survive. `find(null)` throws; `forProfile(null/blank)` and `forProfile("all")` mean all profiles (the `all` wildcard), while every other profile id matches exact, case-sensitive tokens.

### `ShellRegionHost` — Implemented

```java
public interface ShellRegionHost {
    List<ShellRegionSpec> regions(ShellChromeProfile profile);
    Node mount(ShellRegionSpec region, ShellRegionContext context);
    void update(ShellRegionSpec region, Node mounted);
    void dispose(ShellRegionSpec region, Node mounted);
}
```

- The `ShellRegionHost` interface has no `close()` method. `regions(profile)` only reads/filters metadata and has no FX-thread check; `mount`, `update`, and `dispose` enforce the FX thread. The runtime implementation `DefaultShellRegionHost` implements `AutoCloseable`; its `close()` also enforces the FX thread and disposes its mounted regions.
- `regions` intersects region metadata with `profile.includeRegion(...)`.
- `mount` returns a stable wrapper Node. Updates replace contents, not wrapper identity.
- A region whose **kind** is `DOCK` mounts the exact runtime dock root, regardless of its id. It never loads ordinary contributions.
- `dispose` is idempotent for an already-disposed mount.
- The host owns mounted contribution/renderer/scoped-command disposal.

### `ShellRegionContext` and `ShellRegionRenderer` — Implemented

```java
public record ShellRegionContext(ShellContext shell) {
    public ShellChromeProfile profile();
}

public interface ShellRegionRenderer {
    ShellRegionKind kind();
    Node render(ShellRegionSpec region, ShellRegionContext context);
    default void dispose(ShellRegionSpec region, Node mounted);
}
```

`shell` is nonnull. Renderers create fresh unparented Nodes on the FX thread. The neutral frame currently supplies menu-bar, toolbar, and status renderers; brand/ribbon/overlay can receive ordinary contributions, but the full target renderer set is not present.

### `ShellContribution` — Implemented

```java
public interface ShellContribution {
    Node create(ShellContext context);
    default void dispose();
}
```

Each mount receives a fresh instance and Node. `create` must return a fresh, unparented Node on the FX thread. Ownership transfers to the shell when the Node is returned. Hiding/detaching does not imply disposal; the host calls `dispose()` when releasing the mount.

### Contribution metadata and registry — Implemented

```java
public record ShellContributionSpec(
        String id, ShellRegionId region, int position,
        Set<String> profiles, Class<? extends ShellContribution> type) {}

public record ShellContributionEntry(ShellContributionSpec spec, ShellContribution contribution) {}

public final class ShellContributionRegistry {
    public static List<ShellContributionSpec> discover();
    public static List<ShellContributionSpec> discover(ShellRegionId region, String profileId);
    public static List<ShellContributionEntry> load(ShellRegionId region, String profileId);
}
```

Discovery does not construct classes or Nodes. `load` filters before construction and returns fresh instances; the caller owns disposal. Direct `.instance` children only are read; region folders use `getNameExt()`, and a folder containing only action references does not shadow the real contribution folder. `DOCK` is skipped at discovery and rejected by the annotation processor. Null/blank profile and the `all` wildcard include every contribution; otherwise declared profiles must contain the exact case-sensitive token.

Sources: [`ShellRegionSpec.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellRegionSpec.java), [`ShellRegionRegistry.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellRegionRegistry.java), [`ShellRegionHost.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellRegionHost.java), [`ShellContributionRegistry.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellContributionRegistry.java), [`DefaultShellRegionHost.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java).

## 23.4 Chrome profiles

### `ShellChromeProfile` — Implemented with Legacy defaults

```java
public interface ShellChromeProfile {
    ShellChromeProfile ALL = ...;                 // id() == "all", includes every surface
    boolean includeMenu(String menuId);
    boolean includeMenuItem(String menuId, String itemId);
    boolean includeToolBar(String toolBarId);
    default boolean includeToolBarItem(String toolBarId, String itemId) { return true; }
    default boolean movableToolBars() { return true; }
    default boolean customizableToolBar(String toolBarId) { return true; } // @since 1.28
    default boolean useSystemMenuBar() { return true; }
    default String id() { return "main"; }
    default boolean includeRegion(ShellRegionId regionId) { return true; }
    static ShellChromeProfile all() { return ALL; }
}
```

`ALL.id()` is the stable id `all`. The shell treats null/blank and the literal `all` wildcard as "all profiles" in region, contribution, and action-reference filtering, while any declared profile id matches exact case-sensitive tokens. Legacy predicate profiles default to id `main` and remain inclusive for regions/toolbar items; `ShellProfileSpec` overrides `includeRegion` with its copied allow-list, where an empty set adds no restriction. `customizableToolBar(id)` (`@since 1.28`) lets a product keep a registered bar as-is: `false` excludes its commands from editing and the customization dialog; `includeToolBarItem` is also consulted for user bars (`user.*`). See [toolbar customization](32-toolbar-customization.md).

### `ShellProfileSpec` — Implemented

```java
public record ShellProfileSpec(
        String id,
        WindowKind windowKind,
        Set<ShellRegionId> regions,
        WindowDecoration decoration,
        boolean systemMenuBar) implements ShellChromeProfile
```

- `id` is a nonblank atomic token; `regions` is nonnull and defensively copied.
- `windowKind` and `decoration` are nullable.
- Empty `regions` means no profile-level restriction.
- Menu and toolbar predicates remain inclusive; `useSystemMenuBar()` returns the record field.

### Hint, registry, policy — Implemented

```java
public record ShellProfileHint(String profileId) {}

public final class ShellProfileRegistry {
    public static List<ShellProfileSpec> discover();
    public static Optional<ShellProfileSpec> find(String id);
}

public record ChromeProfilePolicy(
        String id, Map<WindowKind, String> defaultProfiles, String fallbackProfile) {}

@FunctionalInterface
public interface ChromeProfilePolicyProvider {
    ChromeProfilePolicy policy();
    static Optional<ChromeProfilePolicy> resolve(String policyId, Lookup lookup);
}
```

- `ShellProfileHint.profileId` is required and atomic.
- `ShellProfileRegistry.find(null/blank)` returns empty. Malformed folders are logged/skipped; valid profiles are sorted by id.
- `ChromeProfilePolicy` copies its map; keys and profile ids are nonnull, ids/fallback are required atomic tokens.
- `ChromeProfilePolicyProvider.resolve` requires a nonblank policy id and nonnull lookup. Zero matching providers returns empty; null providers/results or multiple matches throw `IllegalStateException`.

### `ShellProfileResolver` and selection — Implemented, main-window integration only

```java
public static ShellProfileSelection resolve(
        WindowOptions options, ShellProfileHint hint,
        ChromeProfilePolicy policy, List<ShellProfileSpec> profiles);

public static ShellProfileSelection resolve(
        WindowKind kind, ShellProfileHint hint,
        ChromeProfilePolicy policy, List<ShellProfileSpec> profiles);

public static ShellProfileSelection resolve(
        WindowKind kind, ShellChromeProfile explicitProfile, ShellProfileHint hint,
        ChromeProfilePolicy policy, List<ShellProfileSpec> profiles);

public record ShellProfileSelection(ShellChromeProfile profile, WindowDecoration decoration) {}
```

Selection precedence is explicit profile, hint, product default for the kind, policy fallback, then neutral fallback (`main`, `floating-editor`, or `presentation`). Unknown hint/policy ids fall through. Duplicate declared ids always throw `IllegalArgumentException`; a needed but missing neutral profile throws `IllegalStateException`. Effective decoration is options override, then `ShellProfileSpec.decoration`, then `NATIVE`.

The runtime currently applies this selection to the **main window before frame creation**. Floating/custom windows do not yet construct profile-driven frames.

Sources: [`ShellChromeProfile.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellChromeProfile.java), [`ShellProfileSpec.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileSpec.java), [`ShellProfileResolver.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileResolver.java), [`ShellProfileRegistry.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileRegistry.java), [`ChromeProfilePolicy.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicy.java), [`ChromeProfilePolicyProvider.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicyProvider.java).

## 23.5 WindowSystem, sink, state, and listeners

### `WindowSystem` — Implemented

```java
public interface WindowSystem {
    void setSink(WindowSink sink);
    void init();
    void load();
    void show();
    void hide();
    void save();
    void resetLayout();
    void addWindowSystemListener(WindowSystemListener listener);
    void removeWindowSystemListener(WindowSystemListener listener);
}
```

The interface requires FX-thread use. The implementation is synchronized and pure with respect to JavaFX; tests can drive it headlessly through a fake sink.

| Phase | Legal operations |
|---|---|
| `IDLE` | `setSink`, listener registration, `init` |
| `INIT` | `load`; `hide` is a no-op |
| `LOADED` | `show`, `hide`, `save`, `resetLayout` |
| `SHOWN` | `hide`, `save`, `resetLayout`; `show` cannot be repeated |

`init` discovers view registrations once and adds service-provided listeners. `load` merges persisted state over layer defaults. `resetLayout` clears the window-state store and reapplies defaults; it does not emit load/save listener callbacks.

### `WindowSink` — Implemented

```java
public interface WindowSink {
    void apply(WindowState state);
    WindowState snapshot();
    default SessionState snapshotSession() { return SessionState.of(snapshot()); } // @since 1.22
    void show();
    void hide();
}
```

The running shell implements this seam. `apply` receives merged defaults/persisted state. The interface intent is for `snapshot()` to reflect visible tabs, active tab, geometry, and per-view payloads, but the actual `ShellApplication` sink still returns no areas or `viewState` for the main window: only main-window geometry, maximized state, and profile id.

`snapshotSession()` is the all-window seam. Its default wraps `snapshot()` as a single canonical MAIN entry, so existing sinks stay compatible. `ShellApplication` overrides it to report every live window (main, floating, custom) plus the active window, while filtering reserved, duplicate, and non-canonical main ids and synthesizing MAIN when the live list omits it. A no-op sink is used before registration or in headless use.

### `WindowSystemListener` — Implemented

```java
public interface WindowSystemListener {
    default void loadStarted() {}
    default void loadCompleted() {}
    default void saveStarted() {}
    default void saveCompleted() {}
}
```

Callbacks are synchronous on the caller's thread. During load, defaults and persisted state are resolved and merged first; `loadStarted` then runs immediately before `sink.apply`, and `loadCompleted` follows successful application. Save callbacks surround snapshot/store. A thrown callback or sink/store exception prevents the corresponding completion callback.

### `WindowState` — Implemented, Legacy schema

```java
public record WindowState(
        List<AreaState> areas,
        double x, double y, double width, double height,
        boolean maximized,
        Map<String, String> viewState,
        String profileId) {

    public WindowState(List<AreaState> areas, double x, double y,
            double width, double height, boolean maximized,
            Map<String, String> viewState); // profileId = null

    public static WindowState empty();
}
```

- Collections are defensively copied and immutable.
- `profileId` is nullable; nonnull values must be atomic tokens.
- `empty()` uses `NaN` geometry and empty collections.
- This is still **whole-main-window/view-system state**, not the target one-window `WindowState` containing groups/content/geometry/profile. In schema 2 it is the main window's entry inside `SessionState`, not the whole session.

### `AreaState` — Implemented, Legacy schema

```java
public record AreaState(
        String areaId, List<String> viewIds, String activeViewId,
        double x, double y, double width, double height, boolean detached) {

    public static AreaState docked(String areaId, List<String> viewIds, String activeViewId);
}
```

`areaId` and `viewIds` are nonnull; `activeViewId` is nullable. `docked` uses `NaN` geometry and `detached=false`. Docked areas carry no geometry.

### `WindowContentState` — Implemented

```java
public record WindowContentState(
        WindowId windowId, LayoutNode layout, Map<String, String> payload) {
    public static WindowContentState empty(WindowId windowId, LayoutNode layout);
}
```

`windowId` and `payload` are nonnull; payload is copied. `layout` is nullable for custom content. The shell treats payload as opaque.

### `SessionState` — Implemented, `@since 1.21`

```java
public record SessionState(WindowId activeWindowId, List<SessionWindowState> windows) {
    public static SessionState empty();
    public static SessionState of(WindowState main);
    public Optional<SessionWindowState> main();
}
```

- Windows are sorted deterministically by `id().value()`; the stored list is immutable.
- Ids are unique. The record never holds JavaFX types.
- A non-empty session contains exactly **one** MAIN entry, and its id must be `SessionWindowState.MAIN_ID` (`nbfx:window.main`). A MAIN kind with another id, a non-MAIN entry using the reserved main id, a second MAIN, or a non-empty session without MAIN throws `IllegalArgumentException`.
- `activeWindowId` may be `null`; when nonnull it must name one of the windows, otherwise construction throws `IllegalArgumentException`.
- `empty()` has no windows and no active window. `of(main)` creates a one-window session with MAIN active. `main()` returns the MAIN entry or empty.
- Persistence reads a malformed session defensively: the store skips unreadable entries and falls back to the legacy main backup rather than exposing these constructor failures to startup.

### `SessionWindowState` — Implemented, `@since 1.21` (options `1.23`)

```java
public record SessionWindowState(
        WindowId id, WindowKind kind, WindowState state, boolean visible,
        String title, WindowDecoration decoration, WindowClosePolicy closePolicy,
        Boolean resizable, Boolean rememberBounds) {

    public static final WindowId MAIN_ID = WindowId.of("nbfx:window.main");
    public SessionWindowState(WindowId id, WindowKind kind, WindowState state); // visible=true, options null
    public static SessionWindowState main(WindowState state);
}
```

- `id`, `kind`, and `state` are required. The three-argument constructor means visible with product-owned option defaults.
- `visible` records whether the window was showing at capture.
- `title`, `decoration`, `closePolicy`, `resizable`, and `rememberBounds` are nullable override values; `null` means “keep the product's current/default value”. Icons, owners, and modality are not persisted.
- `main(state)` uses `MAIN_ID`, `WindowKind.MAIN`, and visible defaults.

Sources: [`WindowSystem.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSystem.java), [`WindowSink.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSink.java), [`WindowSystemListener.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSystemListener.java), [`WindowState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowState.java), [`AreaState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/AreaState.java), [`SessionState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionState.java), [`SessionWindowState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionWindowState.java), [`WindowContentState.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContentState.java), [`DefaultWindowSystem.java`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java), [`ViewStateStore.java`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/ViewStateStore.java).

## 23.6 WindowManager and docking vocabulary

### `WindowManager` — Implemented over Legacy tabs

```java
public interface WindowManager {
    List<DockGroupId> groups();
    Optional<DockGroupId> primary(PaneRole role);
    Optional<DockGroupId> groupOf(ContentId content);

    void select(ContentId content);
    void move(ContentId content, DockGroupId target, int index);
    void moveGroup(DockGroupId source, DockGroupId target, int index); // @since 1.18
    void attach(ContentId content, DockGroupId group, int index);
    void closeGroup(DockGroupId group);

    boolean canUndo(); // @since 1.17
    void undo();
    boolean canRedo();
    void redo();

    DockDecision canDock(DockRequest request);
    DockResult dock(DockRequest request);

    DockWindow floatContent(ContentId content, WindowOptions options);
    DockWindow floatGroup(DockGroupId group, WindowOptions options);
    DockResult redock(DockWindow window, DockRequest request);

    DockWindow createCustomWindow(WindowId id, WindowOptions options, WindowContent content);
    List<DockWindow> windows();
}
```

All scene-changing calls belong on the FX thread. `DockPolicy`, `DockRequest`, `DockDecision`, and `DockResult` in this interface belong to `org.netbeans.api.nbfx.docking`; `DockRequest.targetArea` and `DockPolicySpec.acceptedAreas` use logical `org.netbeans.api.nbfx.layout.PaneRole` values.

| Operation | Missing/unknown/policy behavior |
|---|---|
| `groups()` | Never null; includes live docked and detached pane groups in registry order. |
| `primary(role)` | `null` role returns empty. |
| `groupOf(content)` | Empty when content has no resolvable tab. |
| `select(content)` | Unknown/undocked content is ignored. |
| `move(content,target,index)` | Unknown content/target is ignored. If the content was selected, it stays selected in the target **without** activating or fronting that window; an unselected move leaves the target selection unchanged. A registered `DockPolicy` rejection ignores the move and announces the reason at the UI call site; the `INTO_GROUP` request is built with the target group's role. |
| `moveGroup(source,target,index)` | Moves every tab in source order; source and target must differ. Unknown/equal groups, an empty source, or a tab without a stable content id is ignored without mutation. Each content is checked against registered `DockPolicy` services; a rejection leaves the source untouched and announces the reason. A non-restorable source lifecycle is rejected without mutation. Successful movement is **one** undo gesture. |
| `attach(content,group,index)` | Unknown content/target is ignored; negative or out-of-range index appends; otherwise moves, selects, and fronts. Rejected by a registered `DockPolicy` when policy refuses the `INTO_GROUP` request; refused moves are ignored and announced. |
| `closeGroup(group)` | Unknown group is ignored; known group uses normal editor/view close confirmation and deferred cleanup. A successful close clears undo/redo history. |
| `canUndo`/`undo`/`canRedo`/`redo` | Undo/redo cover programmatic move, attach, dock, group move, float/redock, pane relocation, and custom/group edits recorded by the manager. `canUndo`/`canRedo` prune edits whose preconditions no longer hold; `undo()`/`redo()` are no-ops when nothing is applicable. `redo()` only restores the undo entry when its redo action succeeds. Undo/redo callback failures are logged as warnings. |
| `canDock/dock` | Return a nonnull decision/result; structural failures are reason-key rejections. `canDock` validates content open, placement, consults registered `DockPolicy` services in lookup order (including placement refinement and post-refinement structural validation), and rejects with `dock.source.unrestorable` when emptying a source group whose lifecycle cannot be restored. |
| `floatContent/floatGroup` | Throw `IllegalArgumentException` for invalid content/group/options, and `IllegalArgumentException("Floating is rejected by DockPolicy")` when any content's `FLOAT` request is refused. Pointer/drag float paths return no window and announce the policy reason. |
| `floatGroup` on MAIN | **Supported:** the main group's tabs are moved into a new floating window while the main pane stays in place and becomes empty. Floating an empty MAIN group throws `IllegalArgumentException("The main pane has no content to float")`. Undo returns only the tabs that are still open and reuses the main group when restoration applies. |
| `redock` | Returns `dock.window.missing`, `dock.window.mismatch`, `dock.target.same` (group placement targeting the floating window's own group), or another policy/structural rejection; custom/main/foreign handles are not redockable. Policies are consulted for every tab and again for the redock request; refusals announce the reason. |
| `createCustomWindow` | Throws for wrong kind, `REDOCK`, duplicate live id, null arguments, or an already-attached content root. Always shows the window, even when a stored descriptor says hidden; stored bounds are applied only when `rememberBounds` allows. |
| `windows()` | Main first when it has a live scene/window, then live floating windows, then custom windows; immutable snapshot. |

**Policy enforcement:** registered global `DockPolicy` services are consulted on programmatic `move`, `moveGroup`, `attach`, `dock`, `floatContent`, `floatGroup`, `redock`, and pointer/keyboard drag, pane-move, and float gestures. `DefaultWindowManager` skips null policies/decisions, stops at the first rejection, supports placement refinement, and revalidates structure after refinement. `DockPolicySpec`/`DockPolicy.fromSpec` remain pure APIs; products may register such a policy, but the platform does not construct one from product metadata or runtime content/group resolvers.

**Undo semantics:** one successful programmatic `move`, `attach`, or `dock` is one edit; `moveGroup` and keyboard pane-join are also one edit. Redo re-executes split/edge requests, so a removed target group is recreated. History is capped at 100 edits. A new edit clears redo. Floating a non-permanent single-tab group, floating the MAIN group, and operations whose source lifecycle can be restored record custom undo edits; non-main single-pane relocation, attach-to-empty specialization that cannot restore the source, and operations whose source lifecycle cannot be restored still **invalidate** history instead of recording partial edits. `redock`/custom create/close and `closeGroup` can clear history through their recorded or invalidating paths. Persistence/restore does not create undo history. The `WindowManager` interface expansion in `1.17`/`1.18` is binary- and source-incompatible for external implementers.

**Arbitrary-content limitation:** the implementation resolves tabs only for `ViewContent`, `EditorContent`, or the `nbfx:view.<id>` convention. A generic `Content` implementation accepted by `ContentManager` is not thereby dockable through `WindowManager`.

### `DockRequest` — Implemented in `api.docking 1.0`

```java
public record DockRequest(
        ContentId content,
        DockGroupId sourceGroup,
        org.netbeans.api.nbfx.layout.PaneRole targetArea,
        DockGroupId targetGroup,
        ContentId targetContent,
        DockPlacement placement,
        TransferMode mode,
        Set<DockModifier> modifiers) {

    public DockRequest(ContentId content, DockGroupId sourceGroup,
            org.netbeans.api.nbfx.layout.PaneRole targetArea,
            DockGroupId targetGroup, DockPlacement placement, TransferMode mode,
            Set<DockModifier> modifiers); // targetContent = null
}
```

`content`, `placement`, and `mode` are nonnull. Other target/source handles are nullable. Null modifiers become an empty set; otherwise modifiers are copied. `targetArea` is a logical layout-area role (`org.netbeans.api.nbfx.layout.PaneRole`), not the legacy runtime `api.shell.PaneRole`; the runtime maps between them through internal `DockRoles` and the active `WindowComposition`. The baseline runtime does not interpret `DockModifier` values or enforce copy/move semantics from `mode`.

### `DockDecision`, `DockResult`, `DockPolicy`, `DockPolicySpec` — Implemented in `api.docking`

```java
public record DockDecision(boolean allowed, DockPlacement placement, String reasonKey) {
    public static DockDecision allow(DockPlacement placement);
    public static DockDecision reject(String reasonKey);
}

public record DockResult(DockDecision decision, DockGroupId group) {
    public static DockResult accepted(DockDecision decision, DockGroupId group);
    public static DockResult rejected(DockDecision decision);
}

@FunctionalInterface
public interface DockPolicy {
    DockDecision evaluate(DockRequest request);
    static DockPolicy fromSpec(DockPolicySpec spec,
            Function<ContentId, Optional<ContentKind>> contentKinds,
            Function<DockGroupId, Optional<PaneRole>> groupAreas);
    static DockPolicy allOf(DockPolicy... policies);
    static DockPolicy anyOf(DockPolicy... policies);
}

public record DockPolicySpec(
        Set<ContentKind> acceptedKinds,
        Set<org.netbeans.api.nbfx.layout.PaneRole> acceptedAreas,
        Set<DockPlacement> placements,
        Set<TransferMode> modes,
        boolean allowCrossArea,
        boolean allowFloat) {
    public static DockPolicySpec allowAll();
}
```

A rejection requires a nonblank reason key. Acceptance normalizes a null reason to empty. An accepted result requires a target group. `allOf` returns the first rejection or the last allowance; `anyOf` returns the first allowance or first rejection, and `dock.policy.none` for an empty composition.

The runtime consults global-lookup `DockPolicy` services in order, skips null policies/decisions defensively, stops at the first rejection, and revalidates structure after placement refinement. `WindowManager` methods and their policy requests use the moved `api.docking` types.

`DockPolicySpec` defensively copies all four sets. Empty sets mean unrestricted, and `allowAll()` returns empty sets with both booleans true. `DockPolicy.fromSpec` evaluates in this order:

1. content kind → `dock.policy.kind`;
2. target area → `dock.policy.area`;
3. placement → `dock.policy.placement`;
4. transfer mode → `dock.policy.mode`;
5. cross-area movement → `dock.policy.cross-area`;
6. FLOAT/NEW_WINDOW permission → `dock.policy.float`;
7. otherwise allow the requested placement.

The target area is the explicit `request.targetArea()`, or the area resolved from `targetGroup`. Unknown content identity resolves to `null` and rejects with `dock.policy.kind` when `acceptedKinds` is nonempty. When `acceptedAreas` is nonempty and the placement is not `FLOAT`/`NEW_WINDOW`, an unresolved target area is rejected with `dock.policy.area` just like a non-accepted area; a floating or otherwise area-less group therefore does not pass a non-floating area allow-list. When `allowCrossArea` is false, a request with a `sourceGroup` and a nonnull target area rejects with `dock.policy.cross-area` only when the resolved source area is nonnull and differs from the target area; an unresolved source group (including a floating group with no logical area) is not treated as cross-area and is left to structural validation. A null resolver result is treated as empty. `WindowManager` structural validation remains authoritative for missing identities. `FLOAT`/`NEW_WINDOW` skip the area predicate and are governed by `allowFloat`.

`DockPolicySpec` and `fromSpec` are pure API and unit-tested; the platform does not construct a spec from runtime content-kind/group-area resolvers. Executable `DockPolicy` services (including a product-registered `DockPolicy.fromSpec`) are already enforced by `WindowManager` and the pointer/keyboard docking paths.

### Live layout composition and role mapping — internal bridge

`LayoutRegistry` (`api.layout 1.1`) is now live first-run input, not merely a model catalog. `WindowCompositionResolver` selects the product's `Product.layoutId()` from `LayoutRegistry` when a product is present, otherwise the registered neutral `default` layout (`PlatformLayout`); a missing product layout warns and falls back to `default`, and a layout that cannot compose warns and falls back to the legacy `WindowLayoutRegistry` tree/weights. `LayoutComposition` maps each declared `ViewArea` one-to-one to a declared `WindowPane` (explicit full-area or built-in short-name/legacy hosted-alias match, then kind fallback: `MAIN` to an editor pane, `SIDE` to an explorer pane, `BOTTOM` to an output pane), preserves pane position/capabilities, synthesizes a uniquely named uppercase id for an unmatched area, maps later groups and slots to docked startup placeholders (removed when still empty after startup), and rejects an editor-requiring area that cannot map to the editor pane. `WindowComposition` carries the resulting `layoutRoles` map; `DockRoles` maps logical `api.layout.PaneRole` values to/from the runtime `api.shell.PaneRole`. None of `WindowCompositionResolver`, `LayoutComposition`, `PlatformLayout`, `WindowComposition`'s role helpers, or `DockRoles` is public API—they live in friend package `org.netbeans.modules.nbfx.platform.shell`.

### Placements and modifiers — Implemented vocabulary, Partial execution

`DockPlacement` has `INTO_GROUP`, `BEFORE`, `AFTER`, `TAB_STRIP`, `SPLIT_LEFT/RIGHT/TOP/BOTTOM`, `EDGE_LEFT/RIGHT/TOP/BOTTOM`, `FLOAT`, and `NEW_WINDOW`.

- Existing groups, relative placement, split/edge, and `FLOAT` are implemented.
- `NEW_WINDOW` rejects with `dock.placement.unsupported`.
- `DockModifier` has `COPY`, `FLOAT`, and `NEW_WINDOW`, but the runtime does not consume the modifier set.

Complete reason keys are in [errors and troubleshooting](25-errors-and-troubleshooting.md#252-docking-reason-keys).

Sources: [`WindowManager.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowManager.java), [`DockRequest.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockRequest.java), [`DockDecision.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockDecision.java), [`DockResult.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockResult.java), [`DockPolicy.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockPolicy.java), [`DockPolicySpec.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockPolicySpec.java), [`DockPlacement.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DockPlacement.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java).

## 23.7 Window handles, options, and content

### `WindowId` — Implemented

```java
public record WindowId(String namespace, String name) {
    public static WindowId of(String value);
    public String value();
}
```

Both components are nonnull and jointly parsed as a namespaced id. `value()` is `namespace:name`.

### `WindowKind` and `WindowDecoration` — Implemented

```java
public enum WindowKind { MAIN, FLOATING, CUSTOM }
public enum WindowDecoration { NATIVE, UNDECORATED }
```

### `WindowClosePolicy` — Implemented, `@since 1.15`

```java
public enum WindowClosePolicy {
    HIDE,
    REDOCK,
    CLOSE_CONTENT
}
```

- `HIDE` hides the window while keeping its content live and managed.
- `REDOCK` returns floating content to the dock. Close is anchor-first: when the retained whole-group split/share anchor is still usable, the whole floating pane reattaches there; otherwise each tab resolves its own home, with MAIN fallback. It is invalid for custom product windows.
- `CLOSE_CONTENT` uses the normal close lifecycle. It is the actual baseline default.

### `WindowOptions` — Implemented, 12-component record, compatibility constructor, and builder

```java
public record WindowOptions(
        WindowKind kind,
        ShellChromeProfile profile,
        String title,
        ResourceRef icon,
        Window owner,
        boolean modal,
        double width,
        double height,
        boolean resizable,
        boolean rememberBounds,
        WindowDecoration decoration,
        WindowClosePolicy closePolicy) {

    public WindowOptions(WindowKind kind, ShellChromeProfile profile, String title,
            ResourceRef icon, Window owner, boolean modal, double width, double height,
            boolean resizable, boolean rememberBounds, WindowDecoration decoration);
    public static Builder builder(WindowKind kind);
    // Builder: profile, title, icon, owner, modal, size(w,h), resizable,
    //          rememberBounds, decoration, closePolicy, build
}
```

- `kind` and `closePolicy` are nonnull. A null `closePolicy` throws `NullPointerException("closePolicy")`.
- Width/height must be finite and strictly positive.
- Profile, title, icon, owner, and decoration are nullable.
- There are no record-level defaults for modality, resizability, or bounds persistence. Callers must supply every component.
- The 11-argument compatibility constructor supplies `WindowClosePolicy.CLOSE_CONTENT`.
- `WindowOptions.builder(kind)` is a convenience over the record: `kind` is required; defaults are `modal=false`, `900×650`, `resizable=true`, `rememberBounds=false`, `closePolicy=CLOSE_CONTENT`, with profile/title/icon/owner/decoration null. `size(w,h)` replaces width and height; `closePolicy` rejects null; `build()` applies the record validation.
- The runtime's internal default floating options use the 11-argument constructor: `FLOATING`, null profile/title/icon/owner/decoration, nonmodal, `600×400`, resizable, `rememberBounds=false`, and therefore `CLOSE_CONTENT`.
- The API change is source-compatible through the overload and builder; the record component addition is declared binary-incompatible in `apichanges.xml`; downstream binaries should be recompiled and signature baselines reset with the domain change.

### `DockWindow` — Implemented, Partial state semantics

```java
public interface DockWindow {
    WindowId id();
    default String title();                 // @since 1.27, falls back to id().value()
    WindowKind kind();
    Window window();
    LayoutNode layout();
    WindowContent content();
    void show();
    void hide();
    void close();
    default void dispose() { close(); }     // @since 1.19
    WindowState state();
}
```

- `title()` returns the current display title for window lists/switchers and never blank: default `id().value()`; main/floating/custom handles use the stage title, then options title, then id.
- `layout()` is nullable for custom content without a layout.
- `show()` calls `WindowActivation.show`: `stage.show()`, `stage.toFront()`, then `stage.requestFocus()` for main, floating, and custom handles. `MainDockWindow.hide()` routes through `close()` because hiding the last stage would end the application.
- `hide()` preserves content and handle liveness. `MainDockWindow.close()` fires `WINDOW_CLOSE_REQUEST` instead of directly closing the stage, so a close-request veto keeps the main stage showing.
- `close()` is policy-dependent for floating/custom windows: `HIDE` leaves the handle live and re-showable; floating `REDOCK` tries the retained whole-group anchor first, then per-tab home/MAIN fallback, and closes the window; custom `REDOCK` is rejected at creation; `CLOSE_CONTENT` closes through the applicable lifecycle. Floating `CLOSE_CONTENT` asks `CloseConfirmation` (shared text is confirmed once across tabs/clones). Custom `CLOSE_CONTENT` closes `WindowContent` directly, logging failures, with no dirty-content veto.
- `dispose()` releases a window regardless of `HIDE`: the default calls `close()`; floating dispose checks ownership and confirmation then closes the pane unconditionally; custom dispose bypasses `HIDE`/`REDOCK`, calls `WindowContent.close()` once even if it throws, logs `Cannot close content for custom window <id>`, and removes/clears the stored descriptor. A refused confirmation leaves the window live.
- The current `state()` is a legacy view/geometry snapshot, not the target complete per-window state.
- The main handle id is `nbfx:window.main`; floating ids derive from the group id.

### `WindowContent` — Implemented

```java
public interface WindowContent extends AutoCloseable {
    Node root();
    Lookup lookup();
    WindowContentState saveState();
    @Override default void close();
}
```

`root()` must be nonnull and unparented when creating a custom window. `lookup()` is read when content becomes active: custom-window focus publishes `ActiveComponent.LookupComponent`, while floating windows use the selected tab's document/view lookup; an empty lookup keeps the previous selection-bearing context. `saveState()` is expected to describe the current content; throwing it during capture is logged and keeps the previous payload/layout. `close()` releases host resources only; it is not a substitute for content-manager close/dispose. `WindowContent` still extends `AutoCloseable`, unlike `api.content.Content`.

### `CustomWindowProvider` / `CustomWindowRestoration` — Implemented, `@since 1.20`

```java
public interface CustomWindowProvider {
    boolean supports(WindowId id);
    CustomWindowRestoration restore(WindowId id, WindowContentState state);
}

public record CustomWindowRestoration(WindowOptions options, WindowContent content) {
    // options and content required; options.kind must be CUSTOM; REDOCK is rejected
}
```

- Register providers in `Lookup` (for example with `@ServiceProvider`); at most one provider may support a given `WindowId`. `supports` is the ownership probe; provider discovery/support failures are logged and treated as no provider for that id.
- Restore runs on the FX thread. `state` contains the best-effort opaque payload and layout snapshot; either may be `null` or stale, and they may come from different saves.
- The shell passes the layout through unchanged and owns the returned content's host lifecycle. A provider returning fresh content must return an unattached root.
- `CustomWindowRestoration` throws `NullPointerException` for a null option/content, `IllegalArgumentException` when `options.kind() != CUSTOM`, and `IllegalArgumentException` when `options.closePolicy() == REDOCK`.
- **Provider ownership:** the provider's current `options` own the static presentation — profile, title, decoration, close policy, resizability, icon, owner, modality. Persisted state contributes visibility on restore and geometry only when remembered bounds apply; stored title/decoration/profile/close-policy/resizability do not override the provider (a session option-free pre-options entry keeps sidecar visibility). `createCustomWindow` is an explicit product action and always shows the window, even if persisted state says hidden; only automatic restore preserves `visible=false`.
- Current custom sidecars are v1 descriptors storing visibility, bounds, remembered-bounds flag, payload chunk counts and layout chunk count; option fields are no longer written. Legacy 6/12/13-field v1 descriptors still parse for compatibility (option fields are ignored in favor of provider options); unknown `vN` descriptors are skipped on read and preserved along with their id/payload/layout keys on later saves.
- Zero supporting providers, ambiguous providers, a throwing `supports`/`restore`, or an invalid restoration skip that custom window without failing startup; content returned by a failed restoration is closed best-effort (close failures suppressed) and the stored descriptor is preserved for a later attempt. A persisted custom `REDOCK` value is ignored/cleared because custom windows cannot redock.

### `WindowPane` SPI — Legacy with optional capabilities, `@since 1.24` (capabilities)

```java
public record WindowPane(
        String id, String displayName, PaneKind kind, String area,
        boolean keepWhenEmpty, int position, Set<ViewAreaCapability> capabilities) {

    public WindowPane(String id, String displayName, PaneKind kind, String area,
            boolean keepWhenEmpty, int position); // capabilities = empty
    public PaneRole role();
}
```

- `capabilities` is copied and nonnull. An empty set means “use the neutral role/kind defaults”; it is not “no operations”.
- Defaults: `MAIN`/editor panes maximize but do not minimize; docked `VIEW` panes also minimize; detached panes can move/reorder/close/accept drops but do not maximize/minimize; slide panes are close-only.
- A declared non-empty set is authoritative and replaces the role/kind defaults, so it can add or remove operations relative to those defaults. Unknown layer tokens are ignored before this set is built.
- The runtime reads this from `NbFx/WindowPanes/<id>` (`capabilities` is hand-authored; `@PaneRegistration` cannot generate it). See [annotations and layer schema](24-annotations-and-layer-schema.md#249-legacy-view-view-area-pane-and-window-layout-schemas).

### Current window ownership

- Floating windows preserve pane/content identity across show/hide/redock.
- `HIDE` keeps floating/custom handles enumerated and content live; a later `show()` reactivates them.
- `CLOSE_CONTENT` custom close calls `WindowContent.close()` exactly once even if it throws (failure logged) and removes the window from enumeration. Floating `CLOSE_CONTENT` asks `CloseConfirmation`, deduplicating editors that share text, and uses the existing editor/view close lifecycle.
- `REDOCK` close is implemented only for floating windows and does not use `WindowManager.redock(DockRequest)`. It first checks the retained whole-group anchor (same tree shape/leaves, both anchor leaves present, pane not already docked/minimized/set aside) and reattaches the pane there. Only when the anchor is unusable does it preflight per-tab home destinations with MAIN fallback; policies are consulted on the resulting move.
- `rememberBounds` is honored for custom windows through `AppState`; floating windows continue to use detached-pane layout persistence.
- A custom window's `WindowOptions.profile` is resolved to the effective profile/decoration before show and applied to its stage (decoration, title/icon when supplied, resizability); it is retained for `state().profileId()`. Custom windows do **not** use legacy detached bars or `DetachedWindowChrome`, and they still do **not** build a full profile-driven frame/region host. Those detached surfaces are floating-window only.

Sources: [`WindowId.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowId.java), [`WindowOptions.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java), [`WindowClosePolicy.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java), [`DockWindow.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockWindow.java), [`WindowContent.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContent.java), [`CustomWindowProvider.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/CustomWindowProvider.java), [`CustomWindowRestoration.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/CustomWindowRestoration.java), [`WindowPane.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/spi/nbfx/shell/WindowPane.java), [`WindowActivation.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java), [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`CustomWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java), [`MainDockWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindow.java).

## 23.8 Content and drop APIs

### Content identity, kind, state, requirements — Implemented

```java
public record ContentId(String namespace, String name) {
    public static ContentId of(String value);
    public String value();
}

public final class ContentKind {
    // EDITOR, VIEW, OUTPUT, TERMINAL, CANVAS
    public static ContentKind of(String value);
    public String value();
}

public record ContentState(ContentId id, String instanceKey, Map<String, String> payload) {
    public static ContentState empty(ContentId id, String instanceKey);
}

public record ContentRequirements(boolean closable, boolean persistable) {
    public static final ContentRequirements DEFAULT;      // true, true
    public static final ContentRequirements SESSION_ONLY; // true, false
    public static final ContentRequirements FIXED;        // false, false
}
```

`ContentState.id` and `instanceKey` are nonnull; the key must not be blank; payload is copied. Product kinds require namespaced ids.

### `Content` and `ContentFactory` — Implemented, manager-driven close (`api.content 1.6`)

```java
public interface Content extends Lookup.Provider { // no longer AutoCloseable
    ContentId id();
    String instanceKey();
    ContentKind kind();
    String title();
    Node node();
    ContentRequirements requirements();
    boolean canClose();
    void close();
    ContentState saveState();
    void dispose();
}

public interface ContentFactory {
    Content create(ContentState state) throws ContentCreationException;
    ContentState capture(Content content);
}
```

`node()` is stable across host moves. Host removal never closes content. `Content` does **not** extend `AutoCloseable`: close stays a manager-driven operation, so a try-with-resources block cannot bypass the manager. The manager calls `close()` only after `canClose()` succeeds. In the baseline `DefaultContentManager`, hosts detach first, then `close()` is followed immediately by `dispose()` in a `finally` block; it does not defer disposal until a later last-host notification. `saveState()` remains callable after close but before disposal. `ContentRequirements` exposes `DEFAULT` (closable/persistable), `SESSION_ONLY` (closable, not persisted), and `FIXED` (neither closable nor persisted); `ViewContent` and `EditorContent` both report `SESSION_ONLY`.

### `ContentManager` — Implemented, ready-made content and source routing

```java
public interface ContentManager {
    default void open(ContentSource source) throws ContentCreationException; // @since 1.7
    void open(Content content);
    void close(Content content);
    Optional<Content> find(ContentId id);
    List<Content> openContent();
    default void activate(ContentId id); // @since api.content 1.6
    ObservableValue<Content> activeContent();
}
```

`DefaultContentManager`:

- keeps content by `ContentId` in open order;
- ignores a second content with an already-open id;
- makes the first open content active;
- closes/disposes in `finally`, or leaves content open when `canClose()` is false;
- advances active content to the first remaining open item, or `null`;
- implements `activate(id)`: selects the open content with that id, ignores unknown ids, and clears the active content for `null` (the default method on the interface is a no-op for implementations that do not track selection);
- implements `open(ContentSource)` by routing through `SourceRouter` with discovered `SourceHandler` services, then calling `open(content)` for each returned content; if no handler matches it throws `ContentCreationException("No source handler for <kind>")`; duplicates are ignored by the ordinary open rule;
- guards its open map with an `Object lock` using `synchronized (lock)` blocks (not synchronized methods), so headless tests can drive it from any thread; shell mutations are FX-thread operations.

The default `ContentManager.open(ContentSource)` throws `UnsupportedOperationException("open(ContentSource) is not supported")` so existing manager implementations remain source-compatible. Source routing is landed and unit-tested but shell/editor open call sites still use the editor `ContentManager.openFile/openElement` APIs; see [content sources and routing](33-content-sources-and-routing.md). The shell publishes the selected tab's content id to `ContentManager.activate`; custom windows publish `ActiveComponent.LookupComponent` separately. `ContentStateStore` exists and is synchronized, but no production shell code constructs or wires it. It is not yet the target session persistence owner. Unreadable entries, invalid ids, and malformed Base64 payloads now return empty/skip rather than escaping as `IllegalArgumentException`.

### `ContentSource`, `SourceHandler`, and `SourceRouter` — Implemented, `api.content 1.7`

```java
public record ContentSource(TransferKind kind, Lookup data) {
    public static ContentSource of(TransferKind kind, Lookup data);
    public static ContentSource of(TransferKind kind, Object... data);
}

public interface SourceHandler {
    Set<TransferKind> sourceKinds();
    default int priority() { return 0; }
    default boolean canHandle(ContentSource source) { return true; }
    List<Content> open(ContentSource source) throws ContentCreationException;
}
```

`ContentSource` is the neutral source-to-content request; `kind` and `data` are required. `of(kind, Object...)` rejects null arrays/elements and wraps values in `Lookups.fixed(...)`, so files, URIs, text, content/node values or product-defined kinds use the same source contract without requiring a `FileObject`. `SourceHandler` declares accepted source kinds, higher-priority-first routing (`priority()` descending, then implementation class name), optional `canHandle` narrowing called only after the kind matches, and an `open` returning a nonempty list of non-null contents with unique non-null ids. A `ContentCreationException` thrown by a handler propagates unchanged; other runtime failures and invalid results are wrapped in `ContentCreationException` naming the handler, failure stage and source kind.

`org.netbeans.modules.nbfx.platform.content.SourceRouter` is the public implementation-package utility (in the module's friend package, not a governed public API package):

```java
public final class SourceRouter {
    public record ResolvedSource(SourceHandler handler, List<Content> contents) {}
    public static List<SourceHandler> discover();
    public static Optional<ResolvedSource> open(ContentSource source) throws ContentCreationException;
    public static Optional<ResolvedSource> open(ContentSource source,
            Collection<? extends SourceHandler> handlers) throws ContentCreationException;
}
```

It discovers global `SourceHandler` services deterministically, skips null handlers, treats a null `sourceKinds()` set as no match, selects the first matching accepted handler, calls it once, validates the returned contents, and returns empty when none matches. There is no fallback to a lower-priority handler after a matching handler fails. The source pipeline is separate from `DropRouter` drag-and-drop routing.

Sources: [`ContentSource.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentSource.java), [`SourceHandler.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/SourceHandler.java), [`ContentManager.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentManager.java), [`ContentFactory.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentFactory.java), [`DefaultContentManager.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManager.java), [`SourceRouter.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/SourceRouter.java), [`ContentStateStore.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/ContentStateStore.java), [`DropHandler.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropHandler.java), [`DropRouter.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DropRouter.java).

### Transfer and drop contracts — Implemented vocabulary, Partial routing

```java
public interface TransferSource {
    TransferKind kind();
    Lookup data();
}

public record DropTarget(DropTargetKind kind, String id) {
    public static DropTarget global();
}

public record DropRequest(
        TransferSource source, DropTarget target, Point2D location,
        TransferMode requestedMode, Lookup context) {}

public record DropDecision(
        boolean allowed, TransferMode effect, String reasonKey, DockPlacement placement) {
    public static DropDecision allow(TransferMode effect, DockPlacement placement);
    public static DropDecision reject(String reasonKey);
    public static DropDecision reject(String reasonKey, DockPlacement placement);
}

public interface DropHandler {
    DropTarget target();
    Set<TransferKind> sourceKinds();
    DropDecision evaluate(DropRequest request);
    void perform(DropRequest request, DropDecision accepted);
}
```

- `DropRequest.source`, `target`, `requestedMode`, and `context` are nonnull; location is nullable for keyboard transfer.
- Accepted drops require a nonnull effect and normalize reason to empty. Rejected drops require a reason key.
- `DropHandler.evaluate` is pure and may run repeatedly; `perform` runs once and must honor the accepted decision.
- Built-in transfer kinds are `CONTENT`, `FILES`, `URIS`, `TEXT`, and `NODES`; modes are `MOVE`, `COPY`, and `LINK`.
- Built-in target kinds are `CONTENT`, `OVERLAY`, `GROUP`, `AREA`, `WINDOW`, and `GLOBAL`.

`DropRouter` is an internal `platform.content` utility, not public API. It discovers global services plus `NbFx/DropHandlers`, tries caller-ordered targets, and retains the first rejection when nothing accepts. Although `DropRequest.location` is nullable for a future keyboard transfer, both `DropRouter.resolve` and `resolveDetailed` currently require a nonnull location. The shell's tab-pane integration tries content (when under a tab), group, then area. Internal tab drags are bypassed before routing regardless of adapted payload (including title TEXT), so they are never routed or announced; navigator-owned targets are also bypassed. The tab-pane route does not supply overlay/window/global targets or an explicit Escape-cancel path.

The JavaFX-event adapter is also internal: [`ExternalDrop.from(TabPane, DragEvent)`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ExternalDrop.java) captures a neutral payload record, while [`FileDragAndDrop.localFilesFrom(Dragboard)`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FileDragAndDrop.java) parses either the private newline-separated `application/x-nbfx-files` format or standard dragboard files. `NbfxTabPane.routeExternalDrop` consumes that record; none of these implementation types is public API.

Sources: [`DropHandler.java`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropHandler.java), [`DropRouter.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DropRouter.java).

## 23.9 Adjacent public contracts used by the shell

### Actions

```java
public interface ActionRegistry {
    void register(Command command);
    Optional<Command> find(String id);
    default Optional<Command> resolve(String id, Lookup context);
    Collection<Command> getCommands();
}

public final class ActionLayerReader {
    public static List<ActionRef> read(FileObject folder);
    public static List<ActionRef> read(String layerPath);
    public static List<ActionRef> readForMime(FileObject folder, String mimeType);
    public static List<ActionRef> readForMime(String layerPath, String mimeType);
    public static List<ActionRef> readForProfile(FileObject folder, String profileId);
    public static List<ActionRef> readForProfile(String layerPath, String profileId);
    public static List<ActionRef> readForContext(FileObject folder, Lookup context);
    public static List<ActionRef> readForContext(String layerPath, Lookup context);
    public static List<Submenu> readSubmenus(FileObject folder);
}
```

Layer commands override provider commands with the same id. Context dimensions are ANDed; profile ids are ORed. Null/blank profile and the `all` wildcard mean all profiles; every other profile id matches exact tokens, while missing MIME/language/context excludes references restricted on those dimensions.

`Command` adds `getCategory()` (`@since 2.8`, default `null`), `scopesToActiveDocument()` (`@since 2.9`, default `false`), and `forContext(Lookup)` (`@since 2.0`, default returns `this`). `ActionRegistry.createScoped(String, ObservableValue<EditorDocument>)` and `CommandsProvider.createScoped(...)` were **removed** in `api.actions 2.9` (incompatible deletion): scoped command views are now resolved through `ActionRegistry.resolve(String, Lookup)` and `Command.forContext(Lookup)` using a live lookup, with `scopesToActiveDocument()` opting document-bound window commands into the window's active document while focus-driven commands keep the global context. `Command.getCategory()` names the grouping used by the toolbar customizer (falling back to menu/toolbar placement).

### `FileContextMenuContributor` — Legacy, extended in `api.actions 2.11`

```java
public interface FileContextMenuContributor {
    List<MenuItem> itemsFor(FileObject file);
    default List<MenuItem> itemsForFolders(List<FileObject> folders) { return List.of(); }
    default List<MenuItem> itemsToCreateIn(FileObject folder) { return List.of(); } // @since 2.11
}
```

- `itemsFor(file)` contributes items for a file (never a folder); `itemsForFolders(folders)` contributes items for a selection of folders (a package, a folder, a project root, or several selected together). Both expect a fresh list of new items on every call and default to empty where not implemented.
- `itemsToCreateIn(folder)` (`@since 2.11`) contributes items that create something in `folder`, as a New menu does; the default returns an empty list. A tree shows these items first on a node that stands for a folder to create in — a folder, a package, or a project — and on a file for the folder it is in; it does not show them on a node that only groups others (for example a project's Libraries). A fresh list of new items is expected on every call.
- The Projects and Files navigator views ask registered contributors on the JavaFX thread each time a menu opens, in Lookup order: file items after Delete; folder items before terminal/file-manager items; create-in items first. The project New File contributor supplies the trees' New menu through `itemsToCreateIn`, so the trees know nothing of templates or wizards.
- `FileContextMenuContributor` and `ElementContextMenuContributor` remain **Legacy**; the target direction is layer references and `NodeContextMenuBuilder`.

### `ActionIds` — Implemented, `api.actions 2.10` (module 2.11)

`ActionIds` holds the stable ids of the built-in platform commands (added through `api.actions 2.10`; the module is `api.actions 2.11`). The window/pane set added through the C3 slices is:

| Constant | Value | Command behavior and default accelerator |
|---|---|---|
| `MAXIMIZE_PANE` | `maximizePane` | Toggles maximize for the focused pane's selected tab; disabled when the pane has no `MAXIMIZABLE` capability. `Shortcut+Shift+M`. |
| `MINIMIZE_PANE` | `minimizePane` | Minimizes the focused group; disabled without `MINIMIZABLE`. `Shortcut+Shift+Minus`. |
| `RESTORE_MINIMIZED` | `restoreMinimized` | Restores all minimized groups; disabled when no user-minimized group exists. `Shortcut+Alt+U`. |
| `CLOSE_WINDOW` | `closeWindow` | Closes the active detached/custom window through its policy; disabled for MAIN or no active detached window. `Shortcut+Shift+F4`. |
| `HIDE_WINDOW` | `hideWindow` | Hides the active detached/custom window; same enablement. No accelerator (must not collide with Replace in Projects). |
| `NEXT_WINDOW` | `nextWindow` | Activates the next **showing** window, cycling MAIN/detached/custom; disabled with fewer than two showing windows. `Shortcut+Alt+Period`. |
| `PREVIOUS_WINDOW` | `previousWindow` | Activates the previous showing window; same enablement. `Shortcut+Alt+Comma`. |
| `CLOSE_OTHER_WINDOWS` | `closeOtherWindows` | Closes every detached/custom window except the active one; disabled when no other non-MAIN window is open. Stops the batch if a close is vetoed or the window stays showing. No accelerator. |

Earlier/doc ids remain: `SAVE`, `SAVE_ALL`, `UNDO`, `REDO`, `COPY`, `CUT`, `PASTE`, `SELECT_EDITOR` (`Shortcut+0`), `RESET_WINDOWS`, `CLOSE_DOCUMENT` (`Shortcut+W`), `CLOSE_ALL_DOCUMENTS` (`Shortcut+Shift+W`), `CLOSE_OTHER_DOCUMENTS` (no accelerator), `TOGGLE_SEARCH_HIGHLIGHT`, `SHIFT_LINE_LEFT`, `SHIFT_LINE_RIGHT`, `COMMENT_LINES`, `UNCOMMENT_LINES`, `FIND`, `FIND_NEXT`, `FIND_PREVIOUS`, `FIND_SELECTION`, `REPLACE`, `SELECT_OPTIONS`, `SELECT_PROPERTIES`, `SELECT_OUTPUT`, `OUTPUT_FILTER` (`outputFilter`, `@since 2.10`), `OUTPUT_WRAP_TEXT`, `OUTPUT_LARGER_FONT`, `OUTPUT_SMALLER_FONT`, `OUTPUT_SAVE_AS`, `OUTPUT_CLEAR`, `OUTPUT_CLOSE`, and `SHOW_PROGRESS`. IDE-only ids live in `IdeActionIds`. `ShellCommandsProviderTest.registeredCommandsDoNotShareAccelerators` guards cross-provider accelerator uniqueness.

The `Command` contract includes `selectedProperty()` (`@since 1.2`), returning an `ObservableValue<Boolean>` for a toggling command such as Toggle Highlight Search, or `null` for non-toggling commands. `LayerMenuBuilder` builds a check item and `ShellToolBars` a pressed-looking toggle button from it; `run()` toggles the value. `ActionRegistry.resolve(String, Lookup)` (`@since 2.0`) and `Command.forContext(Lookup)` bind a command to a context snapshot. The Window menu also registers `WindowListMenuFactory` (`Menus/Window/open-windows`, position 8, separator before) listing open windows from `ActiveWindowContext.openWindows()` as radio items with live `DockWindow.title()` values; hidden windows stay in the list, while cycling and Next/Previous enablement use showing windows.

### Active component and lookup content

`ActiveComponent` is a sealed interface with `ViewComponent(ViewProvider)`, `EditorComponent(EditorDocument)`, and, since `api.views 1.13`, `LookupComponent(Lookup)`. `LookupComponent` is for custom-window content that is neither a view nor an editor tab; its required lookup is the action context, and a focused custom window publishes it. `NbfxGlobalContextProvider` follows these values and augments the proxy context with the active `WindowId` and `DockGroupId` from `ActiveWindowContext` so window-scoped actions can match; an empty lookup keeps the previous selection-bearing context.

### Views, editor, and multi-view contracts

All of the following are present in the checkout and public (`api.views 1.14`, `api.editor 1.16`):

- **`ViewContent`** (`api.views 1.12`) implements `Content` as a stateless adapter over `ViewProvider`: `id()`, `instanceKey()` (view id or `view` when blank), `kind()==VIEW`, `title()`, `node()`, lookup delegation, `requirements()==ContentRequirements.SESSION_ONLY`, `canClose()==true`, `close()` calling `view.viewClosed()`, `saveState()` as an empty state, and no-op `dispose()`. `ViewContent.contentId(String)` is a deterministic (not fully injective) mapping: `[A-Za-z0-9.-]` stay, every other code point including `_` becomes `_` plus lowercase hex, under `nbfx:view.`. Thus `a/b` and `a_2fb` get distinct ids.
- **`ViewToolBar`** (`api.views 1.10`) extends `ToolBar`: its minimum size counts the items up to the last button or non-Label/non-Separator Control, plus the overflow menu only when trailing items give way. Labels/separators after the last staying control do not keep the view wide; a plain `ToolBar` still gives up buttons. Unmanaged items are ignored; invisible-but-managed items still count. Arranges horizontally or vertically.
- **`ViewTabPane`** (`api.views 1.10`) extends `TabPane`: its minimum width/height follows the selected tab's content minimum (with header/insets counted on the matching side, zero header when hidden) and re-measures when the selected content changes or grows after layout.
- **`TabPaneActivation.markActiveOnFocus(TabPane)`** (`api.views 1.8`) adds the `nbfx-tab-pane` style class and drives the `active` pseudo-class from the scene focus owner (including when a focused tab is replaced or the pane leaves the scene). `ViewProvider.titleProperty()` (`api.views 1.8`) is the observable tab title; `ThemedImageView` (`api.views 1.7`) picks dark/light icons.
- **`ToolIcons`** (`api.views`, editor glyphs `@since 1.11`) exposes shared 16px icons `REFRESH`, `STOP`, `PREVIOUS_MATCH`, `NEXT_MATCH`, `EXPAND_TREE`, `COLLAPSE_TREE`, `LOGICAL_VIEW`, `FILE_VIEW`, `PREVIEW`, `EDIT_PARAMETERS`, `FOLDER`, plus editor glyphs `FIND_SELECTION`, `FIND_PREVIOUS`, `FIND_NEXT`, `TOGGLE_HIGHLIGHT`, `SHIFT_LINE_LEFT`, `SHIFT_LINE_RIGHT`, `COMMENT`, and `UNCOMMENT`; `image(name)` caches and `view(name)` returns a fresh `ImageView`.
- **Views placement types** (`api.views 1.4`): `ViewArea` and `DockLocation` live in `org.netbeans.api.nbfx.views`; the duplicate `ViewLocation` enum is removed. `ViewRegistration.location()` uses `DockLocation`, and `ViewSpec.location()` derives from its area.
- **Multi-view APIs:** `org.netbeans.api.nbfx.multiview.MultiViews` (`api.editor 1.7`) reads `NbFx/MultiViews` into `MultiViewDescription` values without creating elements; `descriptions(FileObject)`/`descriptions(String)` inherit MIME suffix types (`text/x-fxml+xml` → `text/xml` → every type), keep the nearest registration per id, sort by position then id, create elements lazily on first show with a `Lookup` or no-arg constructor, and cache until the layer changes. The SPI `org.netbeans.spi.nbfx.multiview` defines `MultiViewElement` (`getNode`, optional `getToolBar`, optional `getLookup`, lifecycle `componentOpened/Closed/Showing/Hidden/Activated/Deactivated`, `setMultiViewCallback`, `requestFocus`), `MultiViewElementCallback` (`requestActive`, `requestVisible`, `isSelectedElement`), `MultiViewDescription` (`getId`, `getDisplayName`, `getIconBase`, `createElement(Lookup)`), and source-retained `@MultiViewElementRegistration(mimeType, id, displayName, iconBase, position)` whose processor writes `NbFx/MultiViews/<mimeType>/<id>.instance` (or directly under `NbFx/MultiViews` for `mimeType=""`).
- **Editor document/multi-view APIs:** `org.netbeans.api.nbfx.editor.ContentManager` adds `openElement(FileObject, String)` (`@since 1.8`) and `openElement(FileObject, String, Consumer<Boolean>)` (`@since 1.13`, tells the caller when the answer is known), plus `openDocument(EditorDocument, Node)` (`@since 1.4`) and `opensDocuments()` (`@since 1.6`). `SavedDocument(restorerId, state)` (`@since 1.5`; id grammar `[\w.-]+`, both nonnull) and the `org.netbeans.spi.nbfx.editor.DocumentRestorer` SPIs (`id()`, `restore(String state)` on FX thread) restore documents that are the editor of no file. `EditorDocument` adds `getSavedState()` (`@since 1.5`), `getFileObject()` nullable for non-file documents, `LineBand`/`setLineBands` and `topParagraphProperty`/`scrollToParagraph` (`@since 1.4`), clone/share-content and clone-document hooks, `getMarks()` (`@since 1.10`; `EditorMark`/`EditorMarks` are `@since 1.10`, `EditorMarks.isAnalyzing()` `@since 1.12`), `showErrorStripeProperty()` (`@since 1.11`), line actions `shiftLeft/shiftRight/canComment/comment/uncomment/searchHighlightProperty` (`@since 1.9`), `setLineNotes(List<LineNote>)` (`@since 1.15`, default no-op; one note per line is shown), `isSaveable()` (`@since 1.16`, default `editableProperty().get()`), and `EditorSettings.indentation()` (`@since 1.14`, default 4, range 1–8) beside `showLineNumbers()`/`showBreadcrumbs()`.
- **`LineNote`** (`api.editor 1.15`): `record LineNote(int line, String text, String tooltip, Runnable action)`. `line` is zero-based and must be `>= 0`; `text` is required and line breaks are replaced by a space; `tooltip` and `action` may be `null`; a nonnull action runs on the FX thread. `EditorDocument.setLineNotes` is a default no-op so non-code documents need no change; the editor renders notes in their own gutter column up to the available width, keeping notes with their lines as text edits move them, and `setLineNotes(List.of())` removes the column.
- **`isSaveable()`** (`api.editor 1.16`) separates “has unsaved changes and can be saved” from “takes edits”: close confirmation offers Save only when every unsaved document is saveable, so a changed-but-read-only or merge document is offered discard rather than impossible save. Default delegates to `editableProperty().get()`.
- **`ContentStateStore` storage behavior:** keyed by `ContentId` + instance key under `org/netbeans/modules/nbfx/content`; payload map is encoded as newline-separated URL-safe Base64 parts; malformed Base64 is now caught per entry and returns empty/skips rather than escaping.

### Explorer model and `NodeView`

`api.nodes 1.1` adds the toolkit-free explorer contracts and `api.views 1.14` adds the JavaFX `NodeView` contract; `platform.nodes` supplies the default renderer (see [explorer model and NodeView](34-explorer-model-and-nodeview.md)):

```java
public interface NodeModel extends Lookup.Provider {
    String id();
    String displayName();
    default ResourceRef icon() { return null; }
    default ChildrenModel children() { return ChildrenModel.empty(); }
    default Lookup getLookup() { return Lookup.EMPTY; }
}

public interface ChildrenModel {
    List<NodeModel> children();                  // immutable snapshot
    void addChangeListener(Runnable listener);
    void removeChangeListener(Runnable listener);
    static ChildrenModel empty();
}

@FunctionalInterface public interface ChildFactory { ChildrenModel create(NodeModel parent); }

public record ExplorerContext(List<NodeModel> selected, Lookup mergedLookup, NodeModel focusOwner) {
    public ExplorerContext { /* nonnull copies, unique selected node ids */ }
    public static ExplorerContext empty();
}

public interface NodeView {
    enum Kind { TREE, LIST, TREE_TABLE, TABLE }
    Node node();
    void setRoot(NodeModel root);
    ExplorerContext selection();
    void setContextMenuBuilder(NodeContextMenuBuilder builder);
    default void dispose() {}
}

@FunctionalInterface public interface NodeContextMenuBuilder {
    List<MenuItem> itemsFor(ExplorerContext context);
}

public interface NodeViewFactory {
    NodeView create(NodeView.Kind kind);
    static NodeViewFactory defaultFactory();
}
```

- `SimpleNodeModel`, `SimpleChildrenModel`, and `ChildrenModel.empty()` are convenience implementations. `SimpleNodeModel` requires nonnull nonblank `id`/`displayName`, treats null children/lookup as empty, and optionally carries `icon`; `SimpleChildrenModel.setChildren` publishes immutable snapshots and notifies listeners only on real changes (failing listeners are logged and remaining listeners still run).
- `ExplorerContext` copies selection/merged lookup, requires nonnull selected nodes and a nonnull merged lookup, rejects duplicate selected node ids (`IllegalArgumentException("duplicate selected node id: <id>")`), allows a null `focusOwner`, and `empty()` has no selection, `Lookup.EMPTY`, and no focus.
- `NodeView` kinds map to `TreeView`, `ListView`, `TreeTableView`, and `TableView` in the default renderer. Tree kinds show the root row; list/table kinds show root children; `setRoot(null)` clears. Selection changes produce an `ExplorerContext` with selected models, merged selected/focus lookup (identity-deduplicated, selection lookups first) and focus owner (control focus model, falling back to first selected model when focused). `setContextMenuBuilder` installs a builder invoked on the FX thread; a throwing builder logs and yields no items. All mutation/selection reads require the FX thread; a disposed view rejects later mutation (`IllegalStateException("NodeView is disposed")`); `dispose()` is idempotent.
- `NodeViewFactory.defaultFactory()` resolves the global `NodeViewFactory` service and throws `IllegalStateException("No NodeViewFactory service is available")` when absent. The default implementation in `platform.nodes` supplies one `Name` column, 16 px owner-module icons with dark variants via `ThemedImageView`, lazy tree expansion with child-model subscriptions preserving expanded/selected ids, and logs missing icons at FINE. It has no custom cell factories, badges, drag-and-drop, inline rename, grouping/filtering/sorting, or layer-backed context-menu contributions yet, and is not wired into all existing explorer panels.

### Layout registry and live composition

`LayoutRegistry` (`api.layout 1.1`) is the live first-run catalog reader, not only a pure model registry:

```java
public final class LayoutRegistry {
    public static List<LayoutSpec> discover();
    public static Optional<LayoutSpec> find(String id);
    public static List<ViewArea> areas();
    public static Optional<ViewArea> findArea(String id);
    public static List<DockGroupSpec> groups();
    public static Optional<DockGroupSpec> findGroup(String id);
}
```

`find`/`findArea`/`findGroup` return empty for null/blank/invalid ids; malformed entries are logged and skipped. `WindowCompositionResolver` resolves the product's `Product.layoutId()` or the neutral `PlatformLayout` (`@LayoutRegistration(id = "default")`, areas `nbfx:explorer` and `nbfx:editor`) from this registry, converts the selected `LayoutSpec` through internal `LayoutComposition` into `WindowComposition`/`DockTree`, and falls back to the legacy `NbFx/WindowLayouts` tree and area weights only when no layout resolves or composition fails. `DockRoles` translates between logical `api.layout.PaneRole` values and the runtime `api.shell.PaneRole` used by legacy panes. See [layout and window composition](08-layout-and-window-composition.md) and [product composition](29-product-composition-and-descriptors.md).

### Layout XML node snapshots

`LayoutXml.readNode(InputStream)` and `writeNode(LayoutNode, OutputStream)` (both `api.layout 1.1`) read/write a standalone `<layout-node version="1">` snapshot without `LayoutSpec`, area, or group declarations. They are authoring/persistence helpers, not a new layer path.

- Exactly one root child; root must be `group` or `split`, never `slot`.
- `group ref`, `slot id/area/side`, and `split orientation/dividers` use the same grammar as a layout tree.
- Unknown namespaced ids are preserved; no registry resolution occurs.
- Only node version `1` is accepted. Duplicate group refs/slot ids, malformed XML, DTD/entity use, or an invalid node model fail with `IOException` (XML) or `IllegalArgumentException` beginning at an XPath-like path.
- Limits: depth 256, count 10,000, input/output 1,000,000 bytes. `readNode` bounds and rejects larger input; `writeNode` rejects a larger serialization. `writeNode` also rejects a `Slot` root.

### Product metadata and descriptor tooling

`ProductProvider`, `Product`, `ProductIdentity`, `ProductIcons`, `ProductStyle`, `AboutInfo`, and `DesktopAssociation` are implemented immutable API values (`api.product 1.0`). `Product` carries `identity`, `icons`, `style`, `themePolicyId`, `layoutId`, `shellId`, `chromeProfilePolicyId`, `associations`, and `about`. `ProductProvider.resolve(Lookup)` requires exactly one nonnull product; shell `ProductComposition.resolve(Lookup)` special-cases zero providers as the neutral path and rejects multiple providers. Validation: nonnull required fields; identity `id` and product `themePolicyId`/`layoutId`/`shellId`/`chromeProfilePolicyId` are trimmed, nonblank atomic tokens (no whitespace, ISO control, or comma); required names/versions nonblank; optional text null/blank normalized to `null`; `website`/`support` URIs must be absolute; `DesktopAssociation` requires `actionId` plus at least one of extension/MIME/URI scheme; list components are copied with `List.copyOf` (null lists rejected). In the standalone shell a resolved product is published in `ShellContext.product()` and drives base title, window icons, stylesheets, root style classes, `themePolicyId` (via `ThemePolicyProvider`/`ThemeManager.configure` before frame creation), `layoutId` (via `LayoutRegistry`), and `chromeProfilePolicyId` (via `ChromeProfilePolicyProvider`). `shellId` is carried metadata and does not select a `ShellProvider`; `about`, `tokenResources`, `installerIcons`, `associations`, and remaining identity fields are not yet applied by the runtime.

`product.yaml` is **build-time input**, not a layer file: `platform.product` is internal T0 build tooling with no exported packages and no runtime dependency from `platform.shell`. `ProductDescriptorLoader` strictly validates schema-1 YAML (`schema`, required `id`/`name`/`version`, `defaults.theme/layout/shell/chromeProfile`, optional `style`, `icons`, `about`, `associations`, `family`/`variants`) and `ProductProviderGenerator` emits an API-only `ProductProvider` source; `ProductDescriptorTool` exposes `validate`, `generate --variant`, and `plan --variant` for build scripts (`ant product-validate` and `ant product-generate`). The `id` must match the owning NetBeans module code-name base; variants select nonempty NBM `clusters`, optional `kits`, and may replace product sections. SnakeYAML classes are absent from the shell runtime classpath. See [product composition and descriptors](29-product-composition-and-descriptors.md).

`ResourceRef(module, path)` (`api.resources 1.0`) requires nonnull module/path; module nonblank; path nonblank, trimmed, slash-separated, no leading `/`, no backslash, no NUL, and no empty/`.`/`..` segments. These rules are also enforced when `LayoutXml` parses `<stylesheet>`/`<themeOverlay>` references and when product resources are parsed.

### Theme APIs and internal theme engine

`api.theme 1.5` (`org.netbeans.api.nbfx.theme`) is the public theme module; `platform.theme 1.4` contains the implementation and bundles themes but exports **no public packages** (`NbfxTheme`, `ThemeMenuFactory`, `ThemeTokenRegistry`, `ThemeRegistry`, `DefaultThemeTokens`, and the `impl` classes are internal).

```java
public interface Theme {
    String id();
    String displayName();
    ThemeMode mode();                 // effective LIGHT/DARK
    String accentScheme();
    List<ResourceRef> stylesheets();
    ThemeTokens tokens();
}

public interface ThemeTokens {
    Map<String, String> values();
    Optional<String> value(String id);
    Optional<Color> color(String id);
    Optional<Double> length(String id);
    Optional<Double> number(String id);
    Optional<String> font(String id);
    default boolean isEmpty();
    static ThemeTokens empty();
    static ThemeTokens of(Map<String, String> values);
}

public interface ThemeManager {
    String SCENE_THEME_PROPERTY = "nbfx.theme.url"; // since 1.2
    ObservableValue<Theme> theme();
    List<Theme> themes();
    List<String> accentSchemes();
    ThemeMode mode();                               // since 1.2
    void configure(ThemePolicy policy);             // since 1.3
    Optional<ThemePolicy> policy();                  // since 1.3
    void setTheme(String id);
    void setMode(ThemeMode mode);
    void setAccentScheme(String id);
    void install();                                 // since 1.2
    void dispose();                                 // since 1.2
    boolean isInstalled();                          // since 1.2
    void attach(Window window);
    void attach(Scene scene);
    void attach(DialogPane dialogPane);             // since 1.2
    default void attachIfInstalled(Scene scene);     // since 1.2
    default void attachIfInstalled(DialogPane dialogPane); // since 1.2
    ThemeScope createScope(Parent root);
    ThemeScope createScope(Parent root, Theme theme); // since 1.1
}

public interface ThemeScope extends AutoCloseable {
    Theme theme();
    ThemeTokens tokens();
    void setTheme(Theme theme);
    @Override void close();
}

public record ThemePolicy(String id, String defaultTheme, ThemeMode mode,
        boolean userSelectable, List<String> shippedAccents, String alternateDefaultTheme) {
    public ThemePolicy(String id, String defaultTheme, ThemeMode mode,
            boolean userSelectable, List<String> shippedAccents); // alternateDefaultTheme = null
}
public interface ThemePolicyProvider { ThemePolicy policy(); /* static resolve */ }
public interface HostTheme {
    Theme theme();
    default ReadOnlyObjectProperty<Theme> themeProperty(); // since 1.5; constant holding theme()
}
```

- All `ThemeManager` UI mutation/attach/install/dispose/scope creation and `ThemeScope` mutation/close methods require the FX thread and throw `IllegalStateException` off it. `ThemeScope.setTheme` after close throws `IllegalStateException("Theme scope is closed")`.
- Manager-following scopes (`createScope(root)`) follow live manager theme/accent changes and are expected to be closed; explicit scopes (`createScope(root, theme)`) are host-owned and independent of later manager changes. Scopes add only their own stylesheets/classes, preserve host-owned ones, and remove only what they added on close.
- `ThemeMode` is `SYSTEM`, `LIGHT`, or `DARK`; `Theme` instances report the effective concrete mode. Bundled selectable themes are `light` (default), `dark`, `high-contrast`, and `solarized-dark`; `template` is a non-selectable template. Accents are `default`, `teal`, `purple`, `amber`. Registered themes (`@ThemeRegistration`/`@ThemeRegistrations`, `@since 1.4`, repeatable source-retained; processor writes `NbFx/Themes/<id>` with `owner`, `stylesheet`, `mode`, `displayName`) join discovery and selection; `mode` must be concrete (not `SYSTEM`), `displayName` is literal (blank derives from id), stylesheet is class-relative and checked on the compile classpath, `template`/bundled ids are reserved, and duplicates fail within one compilation while cross-module collisions resolve by layer order at runtime. A `NbFx/Themes` layer change invalidates the registry and token caches and reapplies the active theme on the FX thread.
- `ThemePolicy`/`ThemePolicyProvider` (`@since 1.0`; `resolve(policyId, lookup)` returns empty for zero matches and rejects null/duplicate providers) configure product defaults. The six-component record keeps the five-argument constructor (`alternateDefaultTheme=null`); the optional `alternateDefaultTheme` (`@since 1.5`) supplies the opposite-color-scheme default and must be a trimmed atomic id distinct from `defaultTheme`, with the opposite color scheme validated by `ThemeManager.configure`.
- `DefaultThemeManager.configure(policy)` validates the default theme, shipped accents, concrete-mode/default color-scheme match, unknown alternate default, and alternate/default same-scheme conflicts before mutation; seeds fresh profiles without marking policy defaults as user selections; preserves valid explicit user choices when `userSelectable=true`; and enforces defaults while rejecting `setTheme`/`setMode`/`setAccentScheme` when `userSelectable=false`. For `SYSTEM` or an explicit concrete mode it selects the policy default matching the active scheme (`defaultTheme` or the matching `alternateDefaultTheme`); with neither matching it falls back to `defaultTheme`/brand palette. The manager follows live OS scheme changes while a policy is active, mode is `SYSTEM`, and the user has not explicitly chosen a theme; an explicit user theme is not overwritten. `setMode` also reselects the matching policy default while the theme remains policy-seeded.
- `HostTheme.themeProperty()` (`@since 1.5`) returns a nonnull observable view of the host theme (default: a constant property holding `theme()`). The embedded shell's internal `HostThemeSupport` applies explicit `ThemeScope`s to the embedded root and shell-owned child scenes, updates them when the property changes on the FX thread (or defers via `Platform.runLater`), and closes scopes on hide/close. The host scene's stylesheets and properties remain untouched.
- Token snapshots are parsed and cached in the background (`DefaultThemeTokens`, keyed by theme, accent, dark mode, and token stylesheet list) with a daemon `WatchService` on the user theme folder (`.css`/`.properties` create/modify/delete/overflow invalidates the cache). Theme/token layer registration changes clear derived token caches; a changed `NbFx/Themes` registry reapplies the active theme on the FX thread (or defers until the toolkit is available) so removed/added registered themes take effect. See [theme manager, themes, and scopes](31-theme-manager-themes-and-scopes.md) and [embedded shell and host themes](30-embedded-shell-and-host-themes.md).
- Standalone `ShellApplication` requires a `ThemeManager` service, calls `install()` before `prepare()`, configures product `ThemePolicy` before frame creation, attaches the main scene, and calls `dispose()` on shutdown/rollback. Embedded shells never install or apply the application theme; a lookup `HostTheme` scopes the embedded root and its own windows/dialogs/owned popups only (see [embedded shell and host themes](30-embedded-shell-and-host-themes.md)).
- The public token types `ThemeToken`, `ThemeTokenProvider`, `ThemeTokenRegistration`, `ThemeTokenRegistrations`, `ThemeTokenType`, and `ThemeMode` also live in `api.theme` (`@since 1.0`). `@ThemeTokenRegistration` still writes `NbFx/ThemeTokens/<id>`.
- Internal bundled themes retain WCAG 2.1 AA 4.5:1 contrast for checked text/fill pairs, table/tree-table headers and spinner styling, and per-window install failure isolation. See [theme manager, themes, and scopes](31-theme-manager-themes-and-scopes.md) and [errors and troubleshooting](25-errors-and-troubleshooting.md#2511-contribution-renderer-action-icon-status-and-theme-failures).

### Shutdown and UI-ready

`ShutdownCoordinator`, `ShutdownParticipant`, `ShutdownImpact`, and `ShutdownSelection` exist under `api.shell.shutdown`. Impact/confirmation run on the FX thread; normal participant shutdown runs off it. The coordinator implementation must be idempotent. `@OnUiReady(position=...)` registers a `Runnable` at `NbFx/UIReady`; tasks run on the FX thread after the window is shown.

## 23.10 Deprecations, Legacy APIs, and target deletions

| API | Baseline status | Migration direction |
|---|---|---|
| `ShellContext.command(String, ObservableValue<Boolean>)` | **Legacy**, `@Deprecated` | Use `command(String)`; resolver owns dispatch. |
| `ShellCommandResolver.resolve(String, ObservableValue<Boolean>)` | **Legacy**, `@Deprecated` | Use `resolve(String)`. |
| `WindowEnvironmentContribution` | **Legacy**, `@Deprecated` | Use focused `DetachedBarsProvider`, `TabHomeResolver`, `ProjectSwitcher`, `NavigatorRevealState`, and `NavigatorRevealer`. |
| `StatusAlignment.CENTER` | **Legacy**, `@Deprecated` | Use `FILL`; renderer treats both as fill. |
| `Docking.DEFAULT_NAVIGATOR_SHARE` | **Legacy**, `@Deprecated` | Derive from `ViewArea.EXPLORER.weight()`. |
| `ShellBranding` | **Legacy** | Replace with `Product`/identity/style. |
| `ShellChromeProvider` / `ShellChrome` | **Legacy** | Replace with `ShellProvider`/`ShellFrame` and declarative contributions/renderers. |
| `ShellWindow.mainPane()` / concrete root types | **Legacy** | Target facade exposes `Window`, `Parent`, `WindowManager`, `WindowSystem`. |
| `api.shell.PaneRole` (`MAIN`, `NAVIGATOR`, `DOCKED`, `DETACHED`, `SLIDE`) | **Legacy** | Replace with `api.layout.PaneRole` plus group/window state. |
| `WindowPane*` SPI and `WindowPaneHost` | **Legacy** | Replace pane construction with layout/group/host model. |
| Duplicate `org.netbeans.api.nbfx.view` package | **Legacy** | Consolidate under the target `views` package. |
| `AppState`, `SessionRestorer`, static `Docking` | **Legacy implementation** | Replace with `ShellRuntime`/`DockRuntime` and stores; delete public exposure after migration. |
| Internal `NbfxTheme` / `ThemeMenuFactory` / `ThemeTokenRegistry` (`platform.theme`, no exports) | **Legacy implementation** | `api.theme.ThemeManager`/`ThemeScope` are the public facade; remove the static engine behind them. |
| `ActionRegistry.createScoped` / `CommandsProvider.createScoped` | **Removed** in `api.actions 2.9` | Resolve through `ActionRegistry.resolve(id, Lookup)` / `Command.forContext(Lookup)`; implement `Command.scopesToActiveDocument()` where a window's active document is preferred. |
| `FileContextMenuContributor`, `ElementContextMenuContributor` | **Legacy** (`itemsToCreateIn` added in `api.actions 2.11`) | Replace with layer references and `NodeContextMenuBuilder`. |

## 23.11 Explicitly absent target APIs

Do not compile against or document these as available in this baseline:

- `ShellRuntime`
- the target public `DockHost` contract. `api.docking 1.0` and its request/decision/policy contracts now exist; the implementation `DockHost` remains internal to `platform.docking`.
- `WindowStateStore`
- a **public** `FocusController` type. The baseline has a package-private `FocusController` implementation inside `nbfx.platform.shell`; it is not in any exported package.
- `OverlayHost`, `OverlaySpec`, `OverlayAnchor`, `OverlayInputMode`, `OverlayContent`
- `ShellFrame.overlays()`
- target `ViewManager`/`ViewRegistry` module/package shape
- target `DiagnosticsService`/event model
- `Workspace`/`WorkspaceService` target contracts
- a public runtime API in `platform.product` (it is build tooling only) or a `NbFx/Products` layer schema

`api.docking` (`DockPolicy`, `DockPolicySpec`, `DockRequest`, `DockDecision`, `DockResult`, `DockModifier`), `api.theme` (`ThemeManager`, `Theme`, `ThemeTokens`, `ThemeScope`, `HostTheme`, `ThemePolicy`), `api.content` (`ContentSource`, `SourceHandler`), `api.nodes` (`NodeModel`, `ChildrenModel`, `ChildFactory`, `ExplorerContext`), and `api.views` (`NodeView`, `NodeViewFactory`, `NodeContextMenuBuilder`) are present and public in this baseline, not absent.

For sequencing and deletion gates, continue with [current-to-target migration](27-current-to-target-migration.md). For every annotation and generated layer attribute, use [annotations and layer schema](24-annotations-and-layer-schema.md).
