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
# 22. Product integration recipes

These recipes use APIs available at baseline `08877bb6ad`. They deliberately call out where a recipe
is a current integration technique rather than the completed CJAP product model. Product code should
import public API/SPI and JavaFX types, not `org.netbeans.modules.nbfx.platform.*` implementation
types.

Navigation: [previous: threading, focus, and accessibility](21-threading-focus-and-accessibility.md) ·
[next: public API catalog](23-public-api-catalog.md) · [manual home](README.md)

## 22.1 Recipe status matrix

| Recipe | Status | What works now |
|---|---|---|
| Neutral default shell with no application subclass | **Implemented** | `ShellAppProvider` selects `ShellApplication`; zero `ShellProvider`s select `DefaultShellFrame`. |
| Product metadata through one `ProductProvider` | **Implemented** | Immutable validated metadata; duplicate/null/zero resolution rules. |
| Product-driven main chrome profile through `ChromeProfilePolicyProvider` | **Implemented** | Selected before frame creation, including a restored profile id; mandatory matching policy when a product exists. |
| Product identity/icons/style/theme/layout/shell ids | **Implemented** (shell id metadata) | Product metadata drives base title, window icons, scene stylesheets and root style classes; `themePolicyId` resolves and configures a `ThemePolicy` before frame creation; `layoutId` selects a `LayoutSpec` with neutral fallback; `chromeProfilePolicyId` selects the main profile; `shellId` remains metadata while `ShellProvider` count selects the frame. |
| Declarative region/contribution/profile/action registration | **Implemented** | Annotation processors emit layer metadata; default frame mounts applicable main-window regions. |
| Startup views through `@ViewRegistration` + `ViewProvider` service | **Legacy** | Existing view-area/window-system defaults and one-time introduction behavior. |
| API-only custom `ShellProvider`/`ShellFrame` | **Implemented** | Exactly one provider; runtime host and exact DOCK root required; rollback on invalid composition. |
| Profile-aware floating windows and detached bars | **Implemented** | Floating windows resolve the effective profile before show and pass it to `WindowEnvironment.createDetachedBars(..., profile)`. A whole MAIN group can be floated through `WindowManager.floatGroup` and undone. |
| Profile-driven frames for custom `WindowContent` windows | **Partial** | The custom window resolves profile/decoration, but custom content does not invoke `ShellProvider` or receive a framed `ShellFrame`. |
| Custom `WindowContent` window with bounds persistence and `DockWindow` lifecycle | **Implemented** | Stable id, remembered bounds, best-effort activation, HIDE/CLOSE_CONTENT policies, public `title()`, and `dispose()` that releases content regardless of policy and makes the id reusable. Custom REDOCK is rejected. Explicit `createCustomWindow` always shows; session restore alone preserves hidden state. |
| Custom-window content/session restore through `CustomWindowProvider` | **Implemented** | Shell captures `WindowContent.saveState()` payload/layout in v1 sidecars and recreates live custom windows through exactly one provider per stable id. Provider's current options own title/icon/decoration/close policy/profile/resizability; session contributes only geometry, visibility and rememberBounds semantics. |
| Schema-2 all-window session, visibility and safe options | **Implemented** | `ViewStateStore` saves/loads `SessionState`; `WindowSink.snapshotSession()` reports MAIN/floating/custom windows; legacy schema-1 migrates to schema-2 and retains a backup. |
| Async product session restore (`restoreProductSession`) | **Implemented** | Products can defer restore until project/state loading finishes, then call `restoreWindowSession(...)` which still reads versioned session, restores layout, captures baseline and completes startup layout. |
| Save/reset main window state through `WindowSystem` | **Implemented** | `save` writes the all-window session; `resetLayout` clears workspace state and offers defaults to the sink, whose shell adapter applies MAIN geometry only. |
| Pane capabilities, pane commands and window commands/cycling | **Implemented** | `WindowPane` capabilities gate maximize/minimize; Restore Minimized follows minimized availability (Alt+U); Close Other Windows, Close/Hide (Hide has no accelerator), showing-only next/previous cycling are built in with unique accelerators. |
| Focus/action context observation | **Implemented** | `ActiveWindowContext` exposes active window/group/open windows; global context carries `WindowId`/`DockGroupId`; custom content publishes `LookupComponent`. Active generic content follows active-pane selection. |
| Views, editor tabs, multi-view elements and split editors | **Implemented** | `ViewContent` is `SESSION_ONLY` with deterministic `_hex` id (not fully injective); `ViewToolBar`/`ViewTabPane` keep view sizes; `@MultiViewElementRegistration`/`MultiViewElement` and `ContentManager.openElement` power multi-view tabs; fileless `DOCUMENT` restore uses `SavedDocument`/`DocumentRestorer`. |
| Theme tokens, WCAG contrast, common controls | **Implemented** | Accent-text/on-accent, changed-file neutral and diff tokens; AA-tested bundled themes; themed table headers/spinners/`TextArea` scrollbars/selected tabs; test recipes below. |
| Live host theming in an embedded shell | **Implemented** | `HostTheme.themeProperty()` (`api.theme` 1.5) drives explicit scopes on the embedded root, custom/floating windows, detached stages, shell dialogs and popups owned by shell windows/nodes; scopes follow live changes and close/reapply with lifecycle. `platform.theme` 1.4 caches parsed tokens in the background and watches user theme changes. |
| Execution, terminal, templates, wizards, and New menu | **Implemented** | Platform services `api.execution` 1.1/`platform.execution`, `api.terminal` 1.1/`platform.terminal`, `api.templates` 1.0/`platform.templates`, and `api.wizard` 1.2/`platform.wizard`; `api.actions` 2.11 `FileContextMenuContributor.itemsToCreateIn` lets `NewFileMenuContributor` supply the trees' New menu. |
| Standalone layout-node XML snapshots | **Implemented** | `LayoutXml.readNode`/`writeNode` round-trip a `LayoutNode` without registry resolution. |
| Generic content persistence/source routing | **Target only** | `ContentStateStore` is not wired; generic manager accepts ready-made content only. |

## 22.2 Default and custom composition at a glance

```mermaid
flowchart TD
    subgraph Product[NBM product modules]
        PV[ProductProvider\noptional but exactly one if present]
        CPP[ChromeProfilePolicyProvider\nrequired when ProductProvider exists]
        SP[ShellProvider\nzero or one]
        CWP[CustomWindowProvider\none per stable custom id]
        REG[Region / contribution / profile / action / view annotations]
        SV[ViewProvider services]
    end

    Launcher[Platform launcher] --> APP[ShellAppProvider -> ShellApplication]
    PV --> SEL[Main profile selection]
    CPP --> SEL
    REG --> LAYER[NbFx layer + global Lookup]
    SV --> LAYER
    APP --> CM[Per-shell generic ContentManager + WindowManager]
    APP --> CTX[ShellContext lookup]
    LAYER --> CTX
    SP --> CHOICE{ShellProvider count}
    CHOICE -->|0| DEF[DefaultShellFrame]
    CHOICE -->|1| CUST[Product ShellProvider.create context, profile]
    CUST --> FRAME[Product ShellFrame]
    SEL --> DEF
    SEL --> FRAME
    CTX --> HOST[Runtime ShellRegionHost]
    DEF --> HOST
    FRAME --> HOST
    HOST --> DOCK[Exact runtime DOCK root = SlidingArea]
    CM --> TABS[View/editor tabs and dock operations]
    DOCK --> TABS
    CM --> CREATE[WindowManager.createCustomWindow]
    APP --> SESS[AppState sidecars + schema-2 ViewStateStore]
    SESS --> RESTORE[Deferred restore: windows, visibility, safe options]
    RESTORE --> CWP
    CWP --> CREATE
    CREATE --> POLICY{WindowClosePolicy}
    POLICY -->|HIDE| HIDE[Keep window and content live]
    POLICY -->|REDOCK| REJECT[Reject custom REDOCK, floating anchors first]
    POLICY -->|CLOSE_CONTENT| CLOSE[Dispose content and remove window]
```

Important composition rules:

- Zero product providers is valid for the shell's neutral path. Calling `ProductProvider.resolve()`
  itself with zero providers is an error; the shell special-cases zero before calling it.
- One product provider requires exactly one matching chrome policy. There is no priority or fallback
  policy provider.
- With the neutral `ShellApplication` class, zero shell-frame providers select the neutral frame; one
  selects the product frame; more than one fails before frame creation. A subclass with zero providers
  uses the **Legacy** chrome path instead.
- A custom frame is a visual adapter. Runtime services, region lifecycle, and dock ownership remain
  shell-owned.
- Custom `WindowContent` is a separate window recipe, not a custom main `ShellFrame`. Its
  `WindowClosePolicy` controls hide versus content disposal; custom `REDOCK` is rejected. Persisted
  custom windows come back only through a `CustomWindowProvider` that supports their stable id.
  `DockWindow.dispose()` force-closes/releases content even for a HIDE-policy window (so its id can be
  reused), while `DockWindow.close()` follows the configured policy.
- A custom window provider owns presentation: on restore its current `WindowOptions` title, icon,
  decoration, close policy, profile and resizability win; persisted session/sidecar only contributes
  geometry, visibility and remembered-bounds behavior.
- Explicit `createCustomWindow` always creates a visible window; a persisted hidden flag applies only
  when restoring through `CustomWindowProvider`. A restored hidden custom window is instantiated but
  not shown until `show()`.
- Floating `REDOCK` is anchor-first: the saved original split/share position wins when it still
  resolves against the current dock tree; otherwise the normal home/MAIN fallback applies. The MAIN
  group itself can be floated as a whole via `WindowManager.floatGroup(mainGroupId, options)`; the
  MAIN pane is emptied, its tabs live in the floating group, and the operation is undoable.

## 22.3 Recipe: neutral default shell

For a platform-only product that accepts the neutral appearance:

1. depend on the platform shell/content/views/actions API modules needed by the product;
2. include the platform shell implementation in the product cluster;
3. register views, actions, contributions, and other services through NBM lookup/annotations;
4. do not register a `ShellProvider` unless a custom frame is intended;
5. do not register a `ProductProvider` merely to obtain default chrome. Zero providers is the neutral
   path.

No product `Application` subclass is required: [`ShellAppProvider`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellAppProvider.java)
returns `ShellApplication.class`. A product may supply a higher-priority `AppProvider` only when it
needs a different JavaFX application composition root; that is not required for a custom frame.

Minimal startup view:

```java
package example.views;

import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.view.ViewProvider;
import org.netbeans.api.nbfx.views.DockLocation;
import org.netbeans.api.nbfx.views.ViewRegistration;
import org.openide.util.NbBundle;
import org.openide.util.lookup.ServiceProvider;

@ViewRegistration(
        id = "example.welcome",
        displayName = "#example.welcome",
        location = DockLocation.LEFT,
        position = 100,
        openAtStartup = true)
@ServiceProvider(service = ViewProvider.class)
public final class WelcomeView implements ViewProvider {

    private StackPane view;

    @Override public String getId() { return "example.welcome"; }

    @Override public String getTitle() {
        return NbBundle.getMessage(WelcomeView.class, "example.welcome");
    }

    @Override public StackPane getView() {
        // ViewProvider services may be constructed before a tab is shown;
        // create the JavaFX node lazily when the FX-owned view path asks for it.
        if (view == null) {
            view = new StackPane(new Label(getTitle()));
        }
        return view;
    }
}
```

Add `example/views/Bundle.properties` in that package:

```properties
example.welcome=Welcome
```

`ViewProvider` is in `org.netbeans.api.nbfx.view`; `ViewRegistration` is in
`org.netbeans.api.nbfx.views`. The provider must be a public no-argument service so restored view ids
can resolve it.

Startup behavior is **Legacy**, with an important sink gap:

- `DefaultWindowSystem.defaultAreas()` computes attached view ids for `openAtStartup == true` or
  `navigator == true`, except `PersistenceType.NEVER`;
- the current `ShellApplication` `WindowSink.apply` consumes only geometry/maximized state and ignores
  those computed areas/view payloads, so the live neutral shell does not attach navigator-only views
  through that path;
- live neutral startup instead opens `openAtStartup` views through
  `SessionRestorer.openStartupViews` when the legacy layout is empty, when a persisted layout cannot be
  restored because no global editor `ContentManager` exists, and after a persisted layout is applied
  when an `openAtStartup` default is newly introduced;
- `SessionRestorer.openStartupViews` does not open navigator-only registrations;
- an introduced id omitted from persisted state is treated as user-closed and stays closed;
- `ViewManager.show` logs and does nothing if no pane can host the view.

For deterministic on-demand opening, resolve `ViewManager` from global lookup on FX and call
`show(provider)` or `show(provider, area, position)`. `@OnUiReady` runs before the shell's deferred
session restore, so a view shown only there may subsequently be removed by a persisted layout that
omits it. Prefer startup registration or a user action for a persistent default.

## 22.4 Recipe: `ProductProvider` + `ChromeProfilePolicyProvider`

A product provider is optional, but once registered it changes startup validation: its
`chromeProfilePolicyId` must resolve to exactly one policy and its `themePolicyId` must resolve to
exactly one `ThemePolicyProvider`. The following is a complete metadata/policy/theme-policy set
using current constructors. Put the three public service classes in separate compilation units
(`ExampleProductProvider.java`, `ExampleChromePolicyProvider.java`, and
`ExampleThemePolicyProvider.java`).

```java
package example.product;

import java.net.URI;
import java.util.List;
import java.util.Map;
import org.netbeans.api.nbfx.product.*;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicy;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicyProvider;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.api.nbfx.theme.ThemePolicyProvider;
import org.openide.util.lookup.ServiceProvider;

@ServiceProvider(service = ProductProvider.class)
public final class ExampleProductProvider implements ProductProvider {

    private static final Product PRODUCT = new Product(
            new ProductIdentity("example", "Example", "1.0", null, null, null, null),
            new ProductIcons(List.of(), null, List.of()),
            new ProductStyle(List.of(), List.of(), List.of()),
            "theme.default",       // resolves ExampleThemePolicyProvider before frame creation
            "example.default",     // selects LayoutRegistry LayoutSpec when registered; neutral fallback otherwise
            "shell.default",       // metadata; ShellProvider count selects the actual frame
            "example.chrome",      // consumed by ShellApplication.selectMainProfile
            List.of(),
            new AboutInfo("", List.of(), List.of(), null));

    @Override public Product product() { return PRODUCT; }
}

@ServiceProvider(service = ChromeProfilePolicyProvider.class)
public final class ExampleChromePolicyProvider implements ChromeProfilePolicyProvider {

    private static final ChromeProfilePolicy POLICY = new ChromeProfilePolicy(
            "example.chrome",
            Map.of(WindowKind.MAIN, "example.main",
                   WindowKind.FLOATING, "floating-editor",
                   WindowKind.CUSTOM, "presentation"),
            "main");

    @Override public ChromeProfilePolicy policy() { return POLICY; }
}

@ServiceProvider(service = ThemePolicyProvider.class)
public final class ExampleThemePolicyProvider implements ThemePolicyProvider {

    // api.theme 1.5 optional alternateDefaultTheme pairs light/dark policy defaults.
    private static final ThemePolicy POLICY = new ThemePolicy(
            "theme.default", "light", ThemeMode.SYSTEM, true,
            List.of("default", "teal"), "dark");

    @Override public ThemePolicy policy() { return POLICY; }
}
```

Current validation/selection facts:

- `ProductIdentity.id/name/version` and all four `Product` policy/layout/shell/profile ids are required.
  Ids must be nonblank and have no surrounding whitespace; product ids are not all required to use
  typed-id grammar.
- Optional blank text becomes null. Website/support URIs must be absolute. Lists are defensively
  copied. `AboutInfo.description` is required but may be empty.
- Exactly one `ProductProvider` is required by `ProductProvider.resolve`; duplicate providers or a
  null product throw `IllegalStateException`. The shell allows zero for neutral operation but rejects
  more than one.
- `ChromeProfilePolicyProvider.resolve` returns empty when no id matches, but the shell turns that
  into startup failure. Null provider results or multiple matching providers fail.
- Selection precedence is explicit `ShellChromeProfile`, `ShellProfileHint`, product default for the
  window kind, policy fallback, neutral fallback. Unknown declared ids fall through; duplicate
  declared profile ids and a missing neutral fallback fail.
- Main profile is published in `ShellContext.lookup()` before `ShellProvider.create`, and effective
  `NATIVE`/`UNDECORATED` style is applied before the stage is shown. A valid persisted profile id is
  tried after explicit profile/startup hint and before product policy; unknown ids fall through.
- Runtime product effects: `identity().name()` is the base stage title; `icons().windowIcons()` are
  stage icons; `style().stylesheets()` are appended after theme attachment; `style().rootStyleClasses()`
  are added to the shell root. Missing product stylesheet/icon resources are logged and skipped.
  `themePolicyId()` resolves exactly one `ThemePolicyProvider` and configures `ThemeManager` before
  layout/profile/frame creation; a missing or invalid provider/policy aborts startup.
  `ThemePolicy.alternateDefaultTheme` (since `api.theme` 1.5) must be a different available theme
  with the opposite color scheme; with `SYSTEM` or a concrete mode the manager selects the matching
  default and follows live OS scheme changes while the theme remains policy-seeded. `layoutId()`
  selects the `LayoutSpec` in `LayoutRegistry` (missing/invalid falls back to neutral `default`).
- `shellId()` is carried metadata; `ShellProvider` count still selects the actual frame. `aboutLogo`,
  `AboutInfo` beyond metadata exposure, `tokenResources`, `installerIcons`, `associations`, and
  `ShellBranding` behavioural hooks (live title, minimum size, empty-editor text) remain separate.
  Legacy `ShellBranding` supplies static identity only when no product is present.

## 22.5 Recipe: region, contribution, profile, and action registration

The following declaration adds a product brand region and a main profile that also selects neutral
menu/toolbar/dock/status slots. Declaration classes emit metadata only and are not instantiated.

```java
package example.chrome;

import org.netbeans.api.nbfx.shell.ShellProfileRegistration;
import org.netbeans.api.nbfx.shell.ShellRegionRegistration;

@ShellRegionRegistration(
        id = "example:brand",
        kind = "brand",
        position = 5,
        profiles = {"example.main"},
        styleClass = "example-brand")
@ShellProfileRegistration(
        id = "example.main",
        windowKind = "MAIN",
        regions = {"example:brand", "nbfx:menubar", "nbfx:toolbar",
                   "nbfx:dock", "nbfx:status"},
        decoration = "NATIVE",
        systemMenuBar = true)
public final class ExampleChromeDeclaration {
    private ExampleChromeDeclaration() { }
}
```

Region applicability is intersected: the region's `profiles` must include the selected profile, and
the profile's region allow-list must include the region. An empty allow-list means no additional
restriction. `DOCK` remains runtime-owned.

Add a fresh per-mount contribution:

```java
package example.chrome;

import javafx.scene.Node;
import javafx.scene.control.Label;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellContribution;
import org.netbeans.api.nbfx.shell.ShellContributionRegistration;
import org.openide.util.NbBundle;

@ShellContributionRegistration(
        region = "example:brand",
        position = 10,
        profiles = {"example.main"})
public final class BrandContribution implements ShellContribution {

    @Override public Node create(ShellContext context) {
        Label label = new Label(NbBundle.getMessage(BrandContribution.class, "example.brand"));
        label.getStyleClass().add("example-brand-label");
        return label; // fresh and unparented for this mount
    }

    @Override public void dispose() {
        // Release resources owned by this contribution instance.
    }
}
```

Register one action and place references to it in several surfaces:

```java
package example.actions;

import org.netbeans.api.nbfx.actions.ActionReference;
import org.netbeans.api.nbfx.actions.ActionRegistration;
import org.netbeans.api.nbfx.actions.RunnableCommand;
import org.netbeans.api.nbfx.views.MenuRegistration;
import org.netbeans.api.nbfx.views.ToolbarRegistration;
import org.openide.util.NbBundle;

@MenuRegistration(id = "Example", position = 500)
@ToolbarRegistration(id = "example", displayName = "#example.toolbar", position = 500)
@ActionRegistration(id = "example.hello", displayName = "#example.hello")
@ActionReference(id = "example.hello", path = "Menus/Example", position = 10,
        profiles = {"example.main"})
@ActionReference(id = "example.hello", path = "Toolbars/example", position = 10,
        profiles = {"example.main"})
@ActionReference(id = "example.hello", path = "ShellRegions/example:brand", position = 20,
        profiles = {"example.main"})
public final class HelloCommand extends RunnableCommand {

    public HelloCommand() {
        super("example.hello", NbBundle.getMessage(HelloCommand.class, "example.hello"),
                null, () -> System.out.println("Hello"));
    }
}
```

`example/chrome/Bundle.properties`:

```properties
example.brand=Example
```

`example/actions/Bundle.properties`:

```properties
example.toolbar=Example
example.hello=Hello
```

The action processor emits one `NbFx/Actions/example.hello.instance` and separate `.ref` entries.
References use paths relative to `NbFx`; do not prepend `NbFx/` in the annotation. Menu/toolbar folders
must also be declared, as above, for the default renderers to discover them.

Lifecycle/error behavior:

- Region/contribution/profile metadata is validated at compile time. Missing bundle keys or invalid
  profile/region tokens are processor errors where applicable.
- The runtime host creates contribution nodes and action buttons on FX. Null or already-parented
  contribution results are rejected; renderer/contribution failures are logged and isolated.
- Contribution instances and scoped command views are disposed when the mount is updated/disposed.
  Hiding a region does not itself imply disposal.
- `DOCK` rejects ordinary contributions and mounts the exact runtime dock node.
- The default frame requires exactly one applicable DOCK region. It arranges top regions in
  position/id order, status at the bottom, and overlay in a non-pick-on-bounds layer.

See [chapter 15](15-shell-regions-and-contributions.md),
[chapter 16](16-chrome-profiles.md), [chapter 17](17-actions-menus-toolbars-and-ribbons.md), and
[chapter 24](24-annotations-and-layer-schema.md) for details.

## 22.6 Recipe: API-only custom `ShellProvider` and `ShellFrame`

Use this instead of subclassing `ShellApplication` to obtain chrome. The provider is a public
no-argument NBM service; exactly one may be present.

```java
package example.shell;

import org.netbeans.api.nbfx.shell.ShellChromeProfile;
import org.netbeans.api.nbfx.shell.ShellContext;
import org.netbeans.api.nbfx.shell.ShellFrame;
import org.netbeans.api.nbfx.shell.ShellProvider;
import org.openide.util.lookup.ServiceProvider;

@ServiceProvider(service = ShellProvider.class)
public final class ExampleShellProvider implements ShellProvider {

    @Override public ShellFrame create(ShellContext context, ShellChromeProfile profile) {
        return new ExampleFrame(context, profile);
    }
}
```

The frame below uses only public shell API and JavaFX. It obtains the **runtime host from context**,
mounts applicable non-DOCK regions, and mounts the **exact node passed to `setDockRoot`** through the
DOCK region.

```java
package example.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javafx.scene.Node;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.netbeans.api.nbfx.shell.*;

public final class ExampleFrame implements ShellFrame {

    private final ShellContext context;
    private final ShellRegionHost host;
    private final StackPane root = new StackPane();
    private final BorderPane body = new BorderPane();
    private final VBox top = new VBox();
    private final StackPane overlays = new StackPane();
    private final List<Mounted> mounted = new ArrayList<>();

    private ShellRegionSpec dock;
    private Node dockNode;
    private boolean closed;

    public ExampleFrame(ShellContext context, ShellChromeProfile profile) {
        this.context = Objects.requireNonNull(context, "context");
        this.host = Objects.requireNonNull(
                context.lookup().lookup(ShellRegionHost.class), "runtime ShellRegionHost");
        overlays.setPickOnBounds(false);
        body.setTop(top);
        root.getChildren().addAll(body, overlays);

        ShellRegionContext regionContext = new ShellRegionContext(context);
        for (ShellRegionSpec region : host.regions(profile)) {
            if (region.kind().equals(ShellRegionKind.DOCK)) {
                continue;
            }
            Node node = host.mount(region, regionContext);
            mounted.add(new Mounted(region, node));
            if (region.kind().equals(ShellRegionKind.STATUS)) {
                body.setBottom(node);
            } else if (region.kind().equals(ShellRegionKind.OVERLAY)) {
                overlays.getChildren().add(node);
            } else {
                top.getChildren().add(node);
            }
        }
    }

    @Override public Node root() {
        return root; // stable and initially unparented
    }

    @Override public void setDockRoot(Node dockRoot) {
        if (closed) {
            throw new IllegalStateException("Shell frame is closed");
        }
        Objects.requireNonNull(dockRoot, "dockRoot");
        if (dockNode == dockRoot) {
            return;
        }
        ShellRegionSpec region = host.regions(context.profile()).stream()
                .filter(spec -> spec.kind().equals(ShellRegionKind.DOCK))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Custom shell requires DOCK"));
        Node node = host.mount(region, new ShellRegionContext(context));
        if (node != dockRoot) {
            host.dispose(region, node);
            throw new IllegalStateException("Runtime DOCK root mismatch");
        }
        dock = region;
        dockNode = node;
        mounted.add(new Mounted(region, node));
        body.setCenter(node);
    }

    @Override public ShellRegionHost regions() {
        return host; // must be the same runtime host, not a product-created replacement
    }

    @Override public void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (Mounted entry : mounted) {
            host.dispose(entry.region(), entry.node());
        }
        mounted.clear();
        top.getChildren().clear();
        overlays.getChildren().clear();
        body.setCenter(null);
        body.setBottom(null);
        dock = null;
        dockNode = null;
    }

    private record Mounted(ShellRegionSpec region, Node node) { }
}
```

Runtime acceptance checks are strict:

| Failure | Result |
|---|---|
| More than one `ShellProvider` | `IllegalStateException` before any provider is called. |
| Provider returns null | `IllegalStateException("ShellProvider returned null")`. |
| `frame.root()` null | `NullPointerException` from `Objects.requireNonNull`. |
| Root already has a parent | `IllegalStateException("ShellFrame root must be unparented")`. |
| `frame.regions()` is not the runtime host | `IllegalStateException`; rollback closes frame/host/resolver. |
| Runtime dock not beneath frame root, or not mounted as DOCK | `IllegalStateException("ShellFrame did not mount the runtime DOCK root")`. |
| Raw dock attached without host DOCK mount | Rejected even though the node is in the scene graph. |

`setDockRoot` is called once by the shell after provider creation. The frame must not retain or
replace the dock root as owned content. On failure, startup closes the created frame and runtime
region host and closes the shell command resolver. On normal stop, the shell closes the frame, then
the runtime region host. The public `ShellRegionHost` interface exposes `regions`, `mount`, `update`,
and `dispose`, with **no `close()`**; the concrete runtime `DefaultShellRegionHost` additionally
implements `AutoCloseable` and its `close()` disposes all mounts on FX, which is what the shell calls.
A product frame therefore disposes its own mounts in `close()` and does not call a host `close()`
method (it is not available on the `ShellRegionHost` API).

A custom frame is still composed by `ShellApplication`; `ShellProvider` does not replace startup,
content management, window management, shutdown, or focus bridging.

## 22.7 Recipe: custom `WindowContent` window

A custom window hosts arbitrary product content. It does **not** use the main `ShellProvider` or build
a profile-driven frame.

```java
package example.windows;

import java.util.Map;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.shell.*;
import org.openide.util.Lookup;

public final class InspectorContent implements WindowContent {

    private final WindowId id;
    private final TextField text;
    private final StackPane root;
    private final Lookup lookup;

    /** Pass a live selection lookup, or Lookup.EMPTY to keep the previous global selection. */
    public InspectorContent(WindowId id, Lookup lookup) {
        this(id, lookup, "Inspector");
    }

    public InspectorContent(WindowId id, Lookup lookup, String initialText) {
        this.id = id;
        this.lookup = lookup;
        this.text = new TextField(initialText);
        this.root = new StackPane(text);
    }

    @Override public StackPane root() { return root; }
    @Override public Lookup lookup() { return lookup; }

    @Override public WindowContentState saveState() {
        // Called by the shell during session capture, on the FX thread.
        // Use a LayoutNode instead of null if the content owns a layout snapshot.
        return new WindowContentState(id, null, Map.of("text", text.getText()));
    }

    @Override public void close() {
        // Release host resources only. Generic Content close/dispose, if any,
        // remains owned by the generic ContentManager.
        root.getChildren().clear();
    }
}
```

Create it on FX through the running shell's `WindowManager`:

```java
WindowManager windows = shellWindow.windowManager();
WindowId id = WindowId.of("example:window.inspector");
WindowOptions options = new WindowOptions(
        WindowKind.CUSTOM,
        null,           // optional profile; custom content is not a ShellProvider frame
        "Inspector",
        null,           // optional ResourceRef icon
        shellWindow.stage(),
        false,
        500, 350,
        true,           // resizable
        true,           // remember bounds by stable WindowId
        null);          // decoration; 11-arg constructor defaults to CLOSE_CONTENT

DockWindow window = windows.createCustomWindow(id, options,
        new InspectorContent(id, Lookup.EMPTY));
```

The canonical record constructor takes a twelfth `WindowClosePolicy` argument. To keep the window and
content live when the user closes it, use this as an alternative to the preceding options construction:

```java
WindowOptions hideOptions = new WindowOptions(
        WindowKind.CUSTOM,
        null,
        "Inspector",
        null,
        shellWindow.stage(),
        false,
        500, 350,
        true,
        true,
        null,
        WindowClosePolicy.HIDE);

DockWindow hiddenOnClose = windows.createCustomWindow(
        id, hideOptions, new InspectorContent(id, Lookup.EMPTY));
```

`closePolicy` itself is nonnull; the 11-argument compatibility constructor supplies
`WindowClosePolicy.CLOSE_CONTENT`.

Current behavior:

- `kind` must be `CUSTOM`; wrong kind, custom `REDOCK`, duplicate live id, null arguments, or an
  already-attached root throw `IllegalArgumentException`/`NullPointerException`.
- A non-`Parent` root is wrapped in a `StackPane`. A root with a scene or parent is rejected.
- Owner, modality, title, icon, decoration, resizability, position, and dimensions are applied before
  show. Missing/invalid icon resources log and keep the default icon.
- `show()` uses `WindowActivation`: deiconify if OS-iconified, then `show`, `toFront`, then
  `requestFocus`. This is best-effort window activation, not tab/logical-context selection. Focus is
  then published through `ActiveWindowContext`.
- `DockWindow.title()` returns the current display title (stage title, or configured title/id
  fallback) and never returns blank; it is suitable for window lists/switchers. Implementations:
  `MainDockWindow.title()` uses the stage title with `WindowId` fallback; `FloatingWindow` and
  `CustomWindow` use the current stage title, then configured title, then id.
- `DockWindow.dispose()` releases the window and its content regardless of `WindowClosePolicy`. On a
  HIDE-policy custom window `close()` just hides and keeps content live/enumerated, while `dispose()`
  closes content, removes the window from the manager, and makes the stable id reusable. `dispose()`
  is idempotent; after close/dispose a `show()` throws `IllegalStateException`.
- **Explicit create is always visible:** `createCustomWindow(...)` ignores any persisted hidden flag
  and shows the new window (unless the stage cannot show). Only `DefaultWindowManager.restoreCustomWindows`
  through a `CustomWindowProvider` honors persisted `visible=false` by recreating the window without
  showing it. This prevents a user having closed a window from resurrecting it hidden when product
  code explicitly creates it again.
- `layout()` is null. `state()` contains geometry and the profile id. `WindowContent.saveState()` is
  called by shell/session capture, not by `CustomWindow` itself; its payload and optional layout are
  persisted in the custom-window sidecar (`AppState`, v1 format with legacy 12-field compatibility).
- `lookup()` is read when the content becomes active. A live lookup can follow later selection changes;
  an empty lookup keeps the previous selection-bearing global context instead of blanking it. Custom
  content is published as `ActiveComponent.LookupComponent`.
- `HIDE`: native close requests and `DockWindow.close()` hide the window but keep it live/enumerated;
  `WindowContent.close()` is not called and `show()` can reactivate it. Use `dispose()` for final
  release.
- `REDOCK`: rejected by `createCustomWindow` with `IllegalArgumentException("Custom windows cannot
  redock content")`; the public redock operation accepts floating windows only. Floating `REDOCK` is
  anchor-first before its home/MAIN fallback.
- `CLOSE_CONTENT` (the 11-argument default): native/programmatic `close()` disposes `WindowContent`
  once, removes the window, and prevents re-showing. A closed `show()` throws `IllegalStateException`.
- `rememberBounds` saves on hide/close and restores by `WindowId`, overriding constructor dimensions
  and clamping to visible screens. On restored custom windows, provider options own presentation and
  only session geometry/visibility/rememberBounds affect the result; a hidden persisted window is
  recreated without being shown.
- `WindowOptions.profile` does not invoke `ShellProvider` for this window. The resolved profile and
  explicit decoration still apply to the custom stage.
- In an embedded shell with a `HostTheme`, the custom window scene participates in the live
  host-theme scope matrix (see [chapter 13](13-main-custom-and-multiwindow-handles.md),
  [chapter 18](18-branding-theming-status-and-overlays.md), and
  [chapter 30](30-embedded-shell-and-host-themes.md)); `show()` reapplies the current host theme and
  hide/dispose release the scope.

To survive a restart, register a `CustomWindowProvider` for the stable id and recreate content from the
received `WindowContentState`; see [the custom-window restore recipe](#228-recipe-restore-custom-windows).

## 22.8 Recipe: restore custom windows

Custom-window restore is a two-part contract: the shell persists the window descriptor and opaque
content state, and the product supplies a `CustomWindowProvider` that recreates content for the same
stable `WindowId`.

```mermaid
sequenceDiagram
    participant Shell as ShellApplication
    participant WM as DefaultWindowManager
    participant Content as WindowContent
    participant Store as AppState and ViewStateStore
    participant Provider as CustomWindowProvider

    Shell->>WM: captureCustomWindows
    WM->>Content: saveState()
    Content-->>WM: payload + optional LayoutNode
    WM->>Store: custom sidecar + schema-2 session entry
    Note over Shell: next launch, after MAIN layout restore
    Shell->>Store: load session + custom sidecars
    Shell->>WM: restoreCustomWindows(session)
    WM->>Provider: supports(id) and restore(id, state)
    Provider-->>WM: CustomWindowRestoration(current options, fresh content)
    WM->>WM: provider options own presentation; session applies geometry/visibility/rememberBounds; show only if visible
```

```java
package example.windows;

import org.netbeans.api.nbfx.shell.*;
import org.openide.util.Lookup;
import org.openide.util.lookup.ServiceProvider;

@ServiceProvider(service = CustomWindowProvider.class)
public final class InspectorWindowProvider implements CustomWindowProvider {

    static final WindowId ID = WindowId.of("example:window.inspector");

    @Override
    public boolean supports(WindowId id) {
        return ID.equals(id);
    }

    @Override
    public CustomWindowRestoration restore(WindowId id, WindowContentState state) {
        // Payload/layout may come from different saves; be defensive.
        String text = state.payload().getOrDefault("text", "Inspector");
        WindowOptions defaults = new WindowOptions(
                WindowKind.CUSTOM, null, "Inspector", null, null, false,
                500, 350, true, true, null, WindowClosePolicy.HIDE);
        return new CustomWindowRestoration(defaults,
                new InspectorContent(id, Lookup.EMPTY, text));
    }
}
```

Rules and failure behavior:

- Register exactly one provider per stable id. Zero or multiple matching providers leave the
  persisted descriptor unresolved and do not delete it; the next launch can try again.
- `restore` runs on FX and must return unattached content with `WindowKind.CUSTOM` options and a
  non-`REDOCK` close policy. The shell owns the returned content's host lifecycle and closes returned
  content on failure.
- **The provider owns presentation; persistence owns geometry/visibility/rememberBounds.** The
  `WindowOptions` returned by `restore` drive title, icon, decoration, close policy, profile, owner,
  modality and resizability. The persisted session entry contributes geometry (x/y/width/height when
  finite and positive), visibility, and remembered-bounds semantics (only restore bounds when both the
  persisted `rememberBounds` and provider's current `rememberBounds` are true); it does not override
  product presentation with stale title/decoration/closePolicy fields. The product's current defaults
  remain authoritative if product declarations changed between releases.
- The floating layout sidecar keeps tabs and redock anchors; the custom-window sidecar keeps the
  content payload/layout. A hidden window is recreated without being shown. An explicit
  `createCustomWindow(...)` call is not a restore: it always creates a visible window, even if a
  hidden descriptor from an earlier session exists.
- A provider/restore failure closes any returned content, keeps the descriptor unresolved and logs;
  malformed or oversized payload/layout falls back to the previous good value.
- **Custom-window sidecars are v1:** `AppState` writes `v1`-versioned custom-window records plus
  hashed chunked payload/layout sidecars; reading still accepts the legacy 12-field session record
  (no layout) and 6-field record, and older missing-option entries default visibly. Schema 2 in
  `ViewStateStore` stores each window's `WindowState`, visibility and safe options under
  `session/windows/<hashed id>`. A legacy schema-1 main snapshot is migrated once and retained as a
  backup; an unknown future schema is read through that backup and not overwritten.

`WindowContentState.layout` can carry a `LayoutNode` directly. If the product wants its own serialized
form inside the opaque payload, `LayoutXml.readNode`/`writeNode` round-trip a standalone subtree:

```java
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.layout.LayoutXml;
import org.netbeans.api.nbfx.shell.WindowContentState;
import org.netbeans.api.nbfx.shell.WindowId;

static WindowContentState saveSubtree(WindowId id, LayoutNode subtree) throws java.io.IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    LayoutXml.writeNode(subtree, out);
    return new WindowContentState(id, null,
            Map.of("layoutXml", out.toString(StandardCharsets.UTF_8)));
}

static LayoutNode loadSubtree(WindowContentState state) throws java.io.IOException {
    String xml = state.payload().get("layoutXml");
    if (xml == null) {
        return null;
    }
    try (ByteArrayInputStream in = new ByteArrayInputStream(
            xml.getBytes(StandardCharsets.UTF_8))) {
        return LayoutXml.readNode(in);
    }
}
```

The standalone form rejects a `Slot` root, duplicate group/slot references, excessive depth/count/size
and malformed XML; unknown namespaced ids are preserved for the caller.

### Async product session restore: `restoreProductSession` / `restoreWindowSession`

`ShellApplication.start` ends with `Platform.runLater(this::restoreSession)`. The default
`restoreSession()` calls `restoreProductSession()`, which immediately calls `restoreWindowSession()`.
A product that must load project metadata, remote state, or other product services first overrides
`restoreProductSession()` (on FX) and calls the final `restoreWindowSession` method once ready:

```java
public final class ExampleApplication extends ShellApplication {
    @Override
    protected void restoreProductSession() {
        loadProductStateAsync().whenComplete((state, error) -> Platform.runLater(() -> {
            if (error != null) {
                LOG.log(Level.WARNING, "Product state failed to load; restoring layout anyway", error);
            }
            restoreWindowSession(); // final; reads schema-2 session, restores, captures baseline
        }));
    }
}
```

`restoreWindowSession()` and `restoreWindowSession(Consumer<EditorDocument> done)` are final helper
overloads that:

1. load the versioned `SessionState` from `ViewStateStore` (logging and continuing with null on
   read failure);
2. call `SessionRestorer.restoreSession(..., session)`, which restores editors/views, splits,
   multi-view element selection, detached/floating windows, custom windows and focus;
3. capture the post-restore baseline on `DefaultWindowSystem` before invoking `done` with the focused
   document;
4. complete the startup layout through the dock runtime (`completeStartupLayout`).

A deferred override must not call `SessionRestorer.restoreSession` itself unless it reproduces these
steps, and must call `restoreWindowSession` on the FX thread. The default immediate path remains
correct for products with synchronous startup.

## 22.9 Recipe: pane capabilities, window commands and focus context

Pane capabilities come from the `WindowPane` declaration. `@PaneRegistration` covers
id/kind/area/lifecycle but has no capability attribute; `capabilities` is read from the
`NbFx/WindowPanes/<id>` layer entry (authored directly, or added to the entry generated from the
annotation):

```xml
<folder name="NbFx">
    <folder name="WindowPanes">
        <file name="TOOLS">
            <attr name="kind" stringvalue="VIEW"/>
            <attr name="displayName" stringvalue="Tools"/>
            <attr name="area" stringvalue="explorer"/>
            <attr name="position" intvalue="30"/>
            <attr name="capabilities"
                  stringvalue="CLOSABLE MOVABLE REORDERABLE DETACHABLE ACCEPTS_DROPS"/>
        </file>
    </folder>
</folder>
```

An empty capability set keeps the neutral role/kind defaults: MAIN/editor panes are splittable,
detachable, closable, movable/reorderable, drop-accepting, and maximize but do not minimize; docked
view panes additionally minimize; detached panes do not maximize or minimize, but **do default to
`DETACHABLE`** (a tab can still be floated out) alongside `CLOSABLE`, `MOVABLE`, `REORDERABLE`, and
`ACCEPTS_DROPS`; slide panes are close-only. A non-empty declared set replaces those defaults.
Maximize Pane and Minimize Pane check the focused pane's resolved capabilities; Restore Minimized is
**not** capability-gated and is enabled solely by the sliding area's minimized availability.

The platform registers these built-in commands (`ActionIds`): `MAXIMIZE_PANE`, `MINIMIZE_PANE`,
`RESTORE_MINIMIZED`, `CLOSE_WINDOW`, `HIDE_WINDOW`, `NEXT_WINDOW`, `PREVIOUS_WINDOW`,
`CLOSE_OTHER_WINDOWS`, plus editor/document commands (`SELECT_EDITOR`, `CLOSE_DOCUMENT`,
`CLOSE_ALL_DOCUMENTS`, `CLOSE_OTHER_DOCUMENTS`). Add ordinary action references to expose window
commands in a product menu/toolbar:

```java
import org.netbeans.api.nbfx.actions.ActionIds;
import org.netbeans.api.nbfx.actions.ActionReference;

@ActionReference(id = ActionIds.NEXT_WINDOW, path = "Menus/Window", position = 10,
        profiles = {"example.main"})
@ActionReference(id = ActionIds.PREVIOUS_WINDOW, path = "Menus/Window", position = 20,
        profiles = {"example.main"})
@ActionReference(id = ActionIds.CLOSE_WINDOW, path = "Menus/Window", position = 30,
        profiles = {"example.main"})
@ActionReference(id = ActionIds.HIDE_WINDOW, path = "Menus/Window", position = 40,
        profiles = {"example.main"})
@ActionReference(id = ActionIds.CLOSE_OTHER_WINDOWS, path = "Menus/Window", position = 50,
        profiles = {"example.main"})
public final class WindowMenuActions {
    private WindowMenuActions() { }
}
```

Exact command behavior and shortcuts at this baseline:

| Command | Accelerator | Enablement and behavior |
|---|---|---|
| `MAXIMIZE_PANE` | `Ctrl/Cmd+Shift+M` | Enabled when focused pane supports MAXIMIZABLE; maximizes/restores focused pane. |
| `MINIMIZE_PANE` | `Ctrl/Cmd+Shift+Minus` | Enabled when focused pane supports MINIMIZABLE; minimizes focused group. |
| `RESTORE_MINIMIZED` | `Ctrl/Cmd+Alt+U` | Not capability-gated; enabled only when `SlidingArea.minimizedAvailable()` (user-minimized groups, excluding maximize-suppressed panes); restores every user-minimized group without moving keyboard focus. |
| `HIDE_WINDOW` | none | Deliberately has no accelerator (does not steal Replace in Projects). Enabled only when active window is a detached/custom window, not MAIN; hides without closing content. |
| `CLOSE_WINDOW` | `Ctrl/Cmd+Shift+F4` | Enabled only for active detached/custom window (not MAIN); closes with policy/confirmation. |
| `CLOSE_OTHER_WINDOWS` | none | Enabled when any open non-main window other than the active one exists; closes each such handle in order. If a window refuses (remains showing, e.g. confirmation canceled or HIDE policy), the loop stops. |
| `NEXT_WINDOW` / `PREVIOUS_WINDOW` | `Ctrl/Cmd+Alt+Period` / `Ctrl/Cmd+Alt+Comma` | Enabled only when at least two windows are **showing** (internal `showingWindows()` count; hidden windows do not count). Cycles only currently showing windows with wrap-around and calls `show()` on the target. |
| `SELECT_EDITOR` | `Ctrl/Cmd+0` | Focuses active editor. |
| `CLOSE_DOCUMENT` / `CLOSE_OTHER_DOCUMENTS` | `Ctrl/Cmd+W` / none | Canonical and window-scoped `Command.forContext(Lookup)`/`resolve` variants; scoped Close Document uses that window's active document and is disabled without one. Close Other Documents disabled with fewer than two open documents. |
| `CLOSE_ALL_DOCUMENTS` | `Ctrl/Cmd+Shift+W` | Global close-all; no scoped variant. |

All registered command providers are tested for duplicate accelerators; product-added shortcuts must
avoid these. The commands observe `ActiveWindowContext` and call the matching
`DockWindow.show()`/close/hide. Public `ActiveWindowContext.openWindows()` retains hidden live windows;
the showing-only subset is internal to the service for cycling. To activate a known custom window
from product code, keep the `WindowManager` from the shell integration and resolve the handle by id:

```java
void showInspector(WindowManager windows) {
    WindowId id = WindowId.of("example:window.inspector");
    windows.windows().stream()
            .filter(window -> id.equals(window.id()))
            .findFirst()
            .ifPresent(DockWindow::show); // FX thread; deiconifies + best-effort activation
}
```

### Recipe: float the MAIN group

`WindowManager.floatGroup(groupId, options)` accepts the MAIN pane's group id as well as docked
groups. Floated MAIN tabs move into a new floating window preserving the same `Tab`/content instances;
the MAIN pane is left empty (it remains a permanent empty drop/home target), and the manager records an
undo edit that moves the tabs back into MAIN and closes/unregisters the temporary floating pane.
Policies are checked per tab (`DockPolicy` may reject the float); floating an empty MAIN pane throws
`IllegalArgumentException("The main pane has no content to float")`. `floatContentAtForGesture` and
`floatGroupAtForGesture` are the pointer/keyboard gesture entry points that use the same path.

```java
// FX thread. Start with at least one tab in MAIN.
DockGroupId mainGroup = windows.primary(PaneRole.MAIN).orElseThrow();
WindowOptions options = new WindowOptions(
        WindowKind.FLOATING, null, "Editors", null, null, false,
        900, 650, true, false, null, WindowClosePolicy.REDOCK);
DockWindow floated = windows.floatGroup(mainGroup, options);
// windows.canUndo() is true when the edit was recorded; windows.undo() moves tabs back to MAIN.
```

For focus-aware actions, read the global context on FX:

```java
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.shell.WindowId;
import org.openide.util.Lookup;
import org.openide.util.Utilities;

Lookup context = Utilities.actionsGlobalContext();
WindowId activeWindow = context.lookup(WindowId.class);
DockGroupId activeGroup = context.lookup(DockGroupId.class); // may be null
```

`ActiveWindowContext` is the observable alternative when a component needs to react to window/group
changes. Custom window content can publish its own selection by returning a non-empty live lookup from
`WindowContent.lookup()`; an empty lookup deliberately keeps the previous selection.

## 22.10 Recipe: startup and on-demand views

Use `@ViewRegistration` for default/restorable tabs and `ViewManager` for user actions:

```java
ViewManager views = Lookup.getDefault().lookup(ViewManager.class);
ViewProvider provider = ViewRegistry.provider("example.welcome");
if (views != null && provider != null) {
    views.show(provider); // FX thread; selects/focuses and fronts its window
}
```

For explicit placement:

```java
ViewArea area = ViewAreaRegistry.find("explorer").orElse(null);
views.show(provider, area, 0);
```

Current contracts and caveats:

- `ViewManager.show` is global, not per-shell. It finds an existing tab by provider id across panes.
- A view with several live instances must use distinct provider ids; `ViewContent` and tab lookup both
  key by id. `ViewContent` is `SESSION_ONLY` and its `contentId(String)` encoder is deterministic (not fully injective): safe
  id characters `[A-Za-z0-9._-]` stay, other code points become `_<lowercase hex>` and `_` itself
  becomes `_5f` (for example `a/b` -> `nbfx:view.a_2fb`, `a_2fb` -> `nbfx:view.a_5f2fb`). Use this
  public encoder if a product needs the matching content id for activation or drop targets rather
  than concatenating raw view ids.
- `ViewContent` exposes `new ViewContent(view)`, `view()`, `requirements() == SESSION_ONLY`, `close()`
  calling `view.viewClosed()`, and no-op `dispose()`. The provider owns its node and resources. Its
  empty `saveState()` is not generic content persistence.
- `openAtStartup`/`navigator` and persistence are the legacy view-area model, not a `LayoutSpec`
  startup contract. See [chapter 19](19-content-view-and-editor-lifecycle.md).
- `@OnUiReady` tasks run on FX after the main window is shown but before deferred session restore.
  They are suitable for UI initialization, not for forcing a view to survive a contradictory saved
  layout.

### Recipe: `ViewToolBar` and `ViewTabPane` minimum sizing

Use `ViewToolBar` for a view's toolbar and `ViewTabPane` for nested tabs when the view's minimum size
should be driven by what the view actually shows, rather than clipping it inside a narrow dock pane:

```java
import javafx.geometry.Orientation;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TextField;
import org.netbeans.api.nbfx.view.ViewTabPane;
import org.netbeans.api.nbfx.view.ViewToolBar;

// Buttons and fields that must stay get minimum room. Put labels/status text that may give way last.
TextField filter = new TextField();
filter.setPrefWidth(120);
ViewToolBar toolBar = new ViewToolBar(new Button("Refresh"), filter,
        new Label("long status text that may move to the overflow menu"));

ViewTabPane tabs = new ViewTabPane();
tabs.getTabs().addAll(
        new Tab("Details", detailsPane),
        new Tab("Properties", propertiesPane));
// In a SplitPane, the divider stops where the selected tab's content needs room, including header.
```

`ViewToolBar` is a `ToolBar` whose `minWidth`/`minHeight` are computed from managed items up to the
last staying control (`ButtonBase`, or any control that is neither a `Label` nor a `Separator`),
plus the space for the overflow menu when trailing labels/regions/separators may overflow. A
separator stays only when a staying control follows; content after the last staying control gives
way, and a bar with nothing staying has no special minimum. Unmanaged items are ignored; items merely
marked invisible still reserve room as the skin lays them out. Set `minWidth(0)`/`minHeight(0)` on a
bar that should give up buttons before shrinking the view. `ViewTabPane` follows the selected tab and
content changes, includes header thickness on the side it is on (zero when the header is hidden), and
re-measures content that needs different room after layout (`ViewTabPaneTest`, `ViewToolBarTest`).

### Recipe: multi-view editor tab elements

Register an element for one or more MIME types; the editor tab gets the selection bar and source
toolbar automatically once more than one element (including the built-in Source) is registered:

```java
package example.editor;

import javafx.scene.Node;
import javafx.scene.control.Label;
import org.netbeans.api.nbfx.editor.EditorDocument;
import org.netbeans.spi.nbfx.multiview.MultiViewElement;
import org.netbeans.spi.nbfx.multiview.MultiViewElementCallback;
import org.netbeans.spi.nbfx.multiview.MultiViewElementRegistration;
import org.openide.util.Lookup;

@MultiViewElementRegistration(
        mimeType = "text/x-java",
        id = "example.outline",
        displayName = "Outline",
        position = 2000)
public final class OutlineElement implements MultiViewElement {

    private final EditorDocument document;
    private final Label label = new Label("Outline");
    private MultiViewElementCallback callback;

    public OutlineElement(Lookup context) {
        this.document = context.lookup(EditorDocument.class);
    }

    @Override public Node getNode() { return label; }
    @Override public Lookup getLookup() {
        return org.openide.util.lookup.Lookups.fixed("outline selection");
    }
    @Override public void setMultiViewCallback(MultiViewElementCallback callback) {
        this.callback = callback;
    }
    @Override public void componentOpened() { /* subscribe */ }
    @Override public void componentClosed() { /* unsubscribe */ }
    @Override public void componentShowing() { /* refresh from document */ }
    @Override public void componentActivated() { }
    @Override public void requestFocus() { label.requestFocus(); }
}
```

Key rules for product code:

- Constructor takes `Lookup` (preferred) or no arguments and is public; the class is public and
  concrete. `@MultiViewElementRegistration` requires nonempty MIME types (`""` = every file) and a
  display name; ids default to binary name and are stored with the tab.
- `MultiViews.descriptions(fileOrMime)` reads metadata lazily sorted by position then id with
  `+suffix` base MIME inheritance; reading does not construct elements. Elements are created only on
  first show via the tab context (`EditorDocument` and, when file-backed, `FileObject`) and receive
  callback/opened/showing/hidden/activated/deactivated/closed notifications on FX.
- The tab's active document/handlers see a stand-in document while a non-Source element is shown; it
  shares file/title/modified/save with the real document, has no editing actions/caret, and combines
  the element's lookup first, then the stand-in, then document non-document entries. The Source
  element (id `source`, position 1000) shows the editor/split and provides Find/Highlight/Indent/
  Comment tools whose buttons act on the split half with/remembered keyboard focus.
- To open/select an element through the editor API:

```java
org.netbeans.api.nbfx.editor.ContentManager editors =
        Lookup.getDefault().lookup(org.netbeans.api.nbfx.editor.ContentManager.class);
FileObject file = /* ... */;
boolean onItsWay = editors.openElement(file, "example.outline");
editors.openElement(file, "example.outline", shown -> {
    // told once: true if the tab exists and shows the element, false for missing/refused/failed tab
});
```

`openElement` deduplicates multiple requests in one FX pulse to one tab showing the last requested
element; `openFile(file,start,end)` selects Source and selects the range; `openDocument`/
`opensDocuments` and `SavedDocument`/`DocumentRestorer` support fileless document tabs.

### Recipe: theme tokens, contrast and stock controls

Product CSS should use semantic `-nbfx-*` tokens rather than hard-coding colors, and provide defaults
or theme overrides according to the contrast contract:

```css
.product-link { -fx-text-fill: -nbfx-accent-text; }
.product-selected { -fx-background-color: -nbfx-accent; -fx-text-fill: -nbfx-on-accent; }
.product-changed { -fx-text-fill: -nbfx-neutral-modified; } /* on -nbfx-neutral unfocused selection */
.product-error { -fx-text-fill: -nbfx-editor-text-error; }
```

- `-nbfx-accent` is a fill (selected rows, focus, drop targets) with `-nbfx-on-accent` text on it;
  `-nbfx-accent-text` is the accent-as-text token for surfaces and reads in both light/dark themes.
  Never use `-nbfx-accent` directly as `-fx-text-fill`/`-fx-fill`; `ThemeContrastTest` scans platform
  and IDE CSS for that misuse. `-nbfx-accent-hover` stays on the side away from its text.
- Changed-file neutral tokens (`-nbfx-neutral-added/modified/deleted/conflicted`) are for text on
  `-nbfx-neutral` (unfocused selected row), while diff outlines/fills use `-nbfx-diff-*` and
  `-nbfx-diff-*-bg`; default values live in `impl/defaults.css`, dark/solarized/light/template themes
  override where needed.
- Bundled themes are tested for WCAG AA 4.5:1 across surface/hover/neutral/canvas/chrome/accent
  pairs, including `-nbfx-editor-text-error` on `-nbfx-editor-bg`; editor stripe occurrence marks are
  tested for hue separation from search/warning/error marks rather than contrast. Run the theme tests
  after changing tokens or component CSS.
- `impl/controls.css` provides themed headers for `TableView`/`TreeTableView`, right-aligned spinner
  editors with stacked same-width chevron buttons, `TextArea` scrollbar tracks/thumbs matching view
  scrollbars, and selected-tab accent styling; use `-fx-text-fill: -nbfx-on-accent` on custom
  selection fills and `-nbfx-text`/`-nbfx-text-strong` for plain labels/headers.
- Theme token snapshots are prefetched and cached in the background by `platform.theme`, keyed by
  theme id, accent scheme, dark flag and the active token stylesheet list; a daemon watcher on the
  user `<userdir>/nbfx-themes` folder invalidates them when an overlay `.css` or sidecar
  `.properties` changes, and token/theme layer invalidation clears the derived cache. Token
  parsing is never done on the FX thread.

### Recipe: live host theme in an embedded shell

An embedded shell never installs the application `ThemeManager`. To make it follow a host-owned
theme, publish a `HostTheme` whose `themeProperty()` changes when the host switches themes (make
changes on the FX thread):

```java
package example.host;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import org.netbeans.api.nbfx.theme.HostTheme;
import org.netbeans.api.nbfx.theme.Theme;

public final class HostThemeBean implements HostTheme {
    private final ReadOnlyObjectWrapper<Theme> active;

    public HostThemeBean(Theme initial) {
        if (initial == null) throw new IllegalArgumentException("initial theme");
        active = new ReadOnlyObjectWrapper<>(this, "theme", initial);
    }

    @Override public Theme theme() { return active.get(); }
    @Override public ReadOnlyObjectProperty<Theme> themeProperty() {
        return active.getReadOnlyProperty();
    }

    /** Call on the JavaFX Application Thread when the host switches themes. */
    public void setTheme(Theme next) {
        if (next == null) throw new IllegalArgumentException("theme");
        active.set(next);
    }
}
```

```java
// JavaFX thread; hostServices includes HostThemeBean plus the normal services.
ShellEmbedding shell = ShellEmbedding.open(new ProxyLookup(
        Lookups.fixed(hostTheme), Lookup.getDefault()));
hostRoot.getChildren().add(shell.root());
hostTheme.setTheme(nextTheme); // every active embedded scope updates
```

Behavior and boundaries:

- The initial `HostTheme.theme()`/`themeProperty().get()` must be non-null and a `ThemeManager`
  must be resolvable, otherwise `ShellEmbedding.open` fails and rolls back. The default
  `themeProperty()` is a constant property holding `theme()`, so snapshot hosts keep working.
- Explicit scopes cover the embedded root, custom and floating windows, detached stages, shell
  dialogs, and popups whose owner window is an embedded shell window or whose owner node lies in a
  scoped root. A change to `themeProperty()` updates every active scope through
  `ThemeScope.setTheme`; a null later value is logged while the previous theme is kept.
- Scopes release on hide/dispose and reapply the current host theme on show; embedding close
  releases all scopes, popup listeners and theme-property listeners. Host scene stylesheets,
  classes and `ThemeManager.SCENE_THEME_PROPERTY` are never modified. Without a `HostTheme`, the
  embedded shell remains theme-neutral.
- `ThemePolicy` defaults can pair a light and dark theme through `alternateDefaultTheme`; the
  manager uses the default matching `SYSTEM` or the selected concrete mode and follows live OS
  scheme changes until the user explicitly chooses a theme. See [chapter 18](18-branding-theming-status-and-overlays.md),
  [chapter 30](30-embedded-shell-and-host-themes.md), and
  [chapter 31](31-theme-manager-themes-and-scopes.md).

## 22.11 Recipe: save and reset layout

Resolve `WindowSystem` from global lookup and call it on FX after the shell has loaded:

```java
WindowSystem windowSystem = Lookup.getDefault().lookup(WindowSystem.class);
if (windowSystem != null) {
    windowSystem.save();       // Legal in LOADED or SHOWN; may be repeated.
    windowSystem.resetLayout(); // Legal in LOADED or SHOWN; clears workspace window state.
}
```

Current `DefaultWindowSystem` behavior:

- `init` discovers view registrations once; `load` merges persisted state over defaults; `show` makes
  the main window visible.
- `save` calls `WindowSink.snapshotSession()` and writes the schema-2 all-window `SessionState` into
  the workspace `ViewStateStore`; listeners surround the operation. Custom-window payload/layout
  sidecars are captured separately by `captureSession()`/`AppState`.
- `resetLayout` clears the workspace store (including the schema-2 session) and passes a newly
  computed default MAIN `WindowState` (layer-derived areas/startup view ids and view payloads) to
  `WindowSink.apply`. It does not rerun `init` or recreate custom/floating windows.
- the current `ShellApplication` sink applies only MAIN geometry/maximized state, with legacy bounds
  as a fallback; it ignores `WindowState.areas()` and view payloads. Therefore this call does not
  reset the live pane/tab layout, and it does not clear the separate `AppState`/`SessionRestorer`
  layout or custom-window sidecars.
- normal startup restores the session and custom/floating windows; `resetLayout` is not a restore.
- Calls before `load`, duplicate `init`, and duplicate `load` throw `IllegalStateException`.

Reset scope is limited:

- it does not clear toolbar arrangement/hidden state, editor view settings, introduced-view markers,
  custom-window bounds/descriptors, or product-owned content payloads;
- it does not recreate custom/floating windows or apply a complete `SessionState` to the live shell;
- generic `ContentStateStore` is not involved;
- the neutral platform menu contains a `resetWindows` reference, but the platform-only shell does not
  provide the IDE's reset command implementation. A product must wire an action to the API above if
  it wants a neutral Reset command.

For a product-owned save/reset command, implement `Command`, resolve `WindowSystem` at execution time,
and report errors to the user rather than failing silently. Keep UI work on FX.

## 22.12 Recipe: testing a product integration

### Pure API tests

Use explicit lookups to test product/profile validation without JavaFX:

```java
ProductProvider provider = new ExampleProductProvider();
Product resolved = ProductProvider.resolve(Lookups.fixed(provider));
assertEquals("example.chrome", resolved.chromeProfilePolicyId());

ChromeProfilePolicy policy = ChromeProfilePolicyProvider.resolve(
        resolved.chromeProfilePolicyId(),
        Lookups.fixed(new ExampleChromePolicyProvider())).orElseThrow();
assertEquals("example.main", policy.defaultProfiles().get(WindowKind.MAIN));
```

`ProductProviderTest`, `ProductTest`, and `ShellProfileResolverTest` show the validation/precedence
patterns. Registration processor tests compile sample sources and inspect the generated layer; they
are the right place to verify annotation schema.

### Headless content tests

`DefaultContentManagerTest` demonstrates manager lifecycle without a toolkit. Do not start a shell
just to test duplicate identity, veto, active fallback, or close/dispose ordering.

### JavaFX integration tests

The existing fixture style is:

1. initialize/use `JavaFxTestSupport.onFx`;
2. start `ShellApplication` (or a test-only lookup fixture) on FX with a `Stage`;
3. assert runtime host/frame/view/window behavior;
4. hide remaining windows in `@After` rather than exiting the shared toolkit.

A test-only subclass may inject services because the public product path is NBM service lookup:

```java
private static final class Fixture extends ShellApplication {
    private final Lookup extra;

    Fixture(Lookup extra) { this.extra = extra; }

    @Override protected Lookup shellLookup() {
        return new ProxyLookup(extra, super.shellLookup());
    }

    ShellFrame frame() { return getShellFrame(); }
    Lookup lookup() { return shellLookup(); }
}
```

```java
JavaFxTestSupport.onFx(() -> {
    Lookup services = Lookups.fixed(
            new ExampleShellProvider(),
            new ExampleProductProvider(),
            new ExampleChromePolicyProvider(),
            new ExampleThemePolicyProvider());
    Fixture application = new Fixture(services);
    application.start(new Stage());

    assertNotNull(application.frame());
    assertSame(application.windowManager(),
            application.lookup().lookup(WindowManager.class));
    return null;
});
```

This subclass is a **Legacy test seam**, not the recommended product architecture. Product classes
register the same services with `@ServiceProvider` and run the neutral `ShellApplication`.

Test checklist:

- zero/one/many `ShellProvider`; null/parented root; wrong host; omitted/raw DOCK; rollback;
- profile published before provider creation and decoration applied before show;
- contribution fresh-node/unparented rules, update/dispose, per-reference action failure isolation;
- startup view first run, persisted omission, newly introduced default, and missing host pane;
- custom window duplicate id, attached root, HIDE versus CLOSE_CONTENT/dispose, REDOCK rejection,
  activation, `DockWindow.title()` nonblank, one-time content close, remembered bounds, explicit
  create always visible, and hidden restore only through provider;
- `WindowContent.saveState()` capture, v1 sidecar payload/layout round-trip, legacy 12-field compat,
  hidden restore, missing/ambiguous provider retention, provider presentation ownership (session
  geometry/visibility/rememberBounds only), and schema-2 option/visibility override;
- async restore override of `restoreProductSession()` calling `restoreWindowSession()` after product
  state loads, baseline capture, and startup layout completion;
- MAIN group float/undo, Close Other Windows batching/veto, Restore Minimized Alt+U, Hide no
  accelerator, and showing-only window cycling;
- `ViewContent` `SESSION_ONLY`/deterministic id (not fully injective), `ViewToolBar`/`ViewTabPane` minimum sizing, multi-view
  registration/openElement/lifecycle persistence, and theme token/contrast/table/spinner tests;
- live `HostTheme` scopes on embedded root/custom/floating windows/detached stages/dialogs/owned
  popups, hide/show/close scope lifecycle, invalid host-theme rollback, paired `ThemePolicy`
  defaults with live OS scheme changes, background token cache/reuse, user-theme watcher
  invalidation, registration reapply, and processor/runtime validator parity;
- `FileContextMenuContributor.itemsToCreateIn` placement in Projects/Files trees, exclusion of
  grouping nodes and unwritable folders, and New menu order/limit/lazy population;
- all-window `snapshotSession()` (active id, reserved/duplicate filtering, synthesized MAIN) and the
  post-restore baseline;
- pane capability defaults/declared override, Close/Hide gating and window-cycling wrap;
- active window/group publication order, MAIN fallback, and `LookupComponent`/empty-lookup context;
- `WindowSystem` lifecycle guards and reset scope;
- FX-thread rejection for frame/region lifecycle and no worker-thread scene mutation;
- generic content veto/dispose and tab close deferred past a same-pulse move;
- internal pointer join/split/detach undo and policy rejection without direct fallback;
- external drop target/source order, legacy fallback, first rejection, and announcements.

## 22.13 Integration errors and recovery

| Error | Current outcome | Product response |
|---|---|---|
| Zero product providers | Neutral main profile/frame | Valid; do not call `ProductProvider.resolve()` expecting a default. |
| Multiple product providers | Startup `IllegalStateException` | Ship exactly one product metadata provider. |
| Product returns null | `ProductProvider.resolve`/startup error | Fix provider; no silent neutral fallback. |
| Product chrome-profile policy id has no match | Startup `IllegalStateException` | Register exactly one matching `ChromeProfilePolicyProvider`. |
| Product theme policy id has no match | Startup `IllegalStateException` | Register exactly one matching `ThemePolicyProvider`. |
| Multiple matching policy providers | Startup `IllegalStateException` | Remove duplicate/superseding registrations; priority is unsupported. |
| Duplicate declared profile id / missing neutral fallback | Resolver failure | Use unique profile ids and retain neutral profiles in the distribution. |
| Multiple shell providers | Failure before frame creation | Register one custom provider or none. |
| Invalid frame/root/host/DOCK | Rollback closes created frame/host/resolver | Correct composition; do not attach a raw dock node. |
| Missing view host pane | `ViewManager` logs and returns | Register the pane/area or choose an available default location. |
| Invalid view/action/drop registration | Compile-time processor error | Fix annotation/type/token/constructor; do not work around with runtime reflection. |
| Duplicate custom window id / attached root / wrong kind / custom REDOCK policy | `IllegalArgumentException` | Use a fresh stable id/root, `WindowKind.CUSTOM`, and HIDE or CLOSE_CONTENT. |
| HIDE custom window closed and id reused accidentally | `close()` only hides; `show()` still works; id is not reusable | Call `DockWindow.dispose()` for forced release/reuse; explicit `createCustomWindow` always shows. |
| Provider changes presentation title/decoration/profile | Restored window uses provider's current options; old persisted title/decoration does not override | Treat `CustomWindowProvider.restore` options as authoritative; persist only geometry/visibility/rememberBounds. |
| Async `restoreProductSession` never calls `restoreWindowSession` | Windows/tabs remain at startup defaults; startup layout completion waits | Call `restoreWindowSession()` (or `restoreWindowSession(Consumer)`) on FX once product state is available. |
| Missing or ambiguous `CustomWindowProvider` | Window is skipped, descriptor retained, warning logged | Register exactly one provider for the id; do not delete the persisted descriptor as a workaround. |
| `HostTheme` returns null theme/property or no `ThemeManager` exists | Embedded `open` fails with `IllegalStateException` and rolls back | Return non-null theme/property and provide a `ThemeManager` service; later null property updates are logged and keep the previous theme. |
| Invalid `ThemePolicy` default/alternate | Configuration fails with `IllegalArgumentException` before mutation | Use available themes, make the alternate differ from the default and have the opposite color scheme. |
| Provider returns wrong kind/REDOCK or attached content | Restoration fails, returned content is closed, descriptor retained | Return CUSTOM + HIDE/CLOSE_CONTENT and fresh unattached content. |
| Corrupt/unsupported saved window schema | Read falls back to legacy/backup or defaults; unsupported future schema is not overwritten | Keep the store intact; diagnose the warning instead of clearing preferences blindly. |
| Save/reset before load | `IllegalStateException` | Run after shell startup/load on FX. |
| Background shutdown timeout/failure | Logged; FX callback still schedules exit | Make cleanup bounded/idempotent; do not rely on UI work during shutdown. |

## 22.14 Source and test map

### Composition and metadata

- [`ShellAppProvider`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellAppProvider.java),
  [`ShellApplication`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java)
- [`ProductProvider`](../../../nbfx-platform/nbfx.api.product/src/org/netbeans/api/nbfx/product/ProductProvider.java),
  [`Product`](../../../nbfx-platform/nbfx.api.product/src/org/netbeans/api/nbfx/product/Product.java),
  [`ProductIdentity`](../../../nbfx-platform/nbfx.api.product/src/org/netbeans/api/nbfx/product/ProductIdentity.java)
- [`ChromeProfilePolicyProvider`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicyProvider.java),
  [`ChromeProfilePolicy`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicy.java),
  [`ShellProfileResolver`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileResolver.java)

### Frame, chrome, actions, and views

- [`ShellProvider`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProvider.java),
  [`ShellFrame`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellFrame.java),
  [`ShellContext`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellContext.java),
  [`ShellRegionHost`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellRegionHost.java)
- [`DefaultShellFrame`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellFrame.java),
  [`DefaultShellRegionHost`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java)
- [`ShellRegionRegistration`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellRegionRegistration.java),
  [`ShellContributionRegistration`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellContributionRegistration.java),
  [`ShellProfileRegistration`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileRegistration.java)
- [`ActionRegistration`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionRegistration.java),
  [`ActionReference`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionReference.java),
  [`RunnableCommand`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/RunnableCommand.java),
  [`FileContextMenuContributor`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/FileContextMenuContributor.java)
- [`ThemeManager`](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemeManager.java),
  [`HostTheme`](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/HostTheme.java),
  [`ThemeScope`](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemeScope.java),
  [`ThemePolicy`](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemePolicy.java),
  [`HostThemeSupport`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/HostThemeSupport.java),
  [`DefaultThemeTokens`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokens.java),
  [`ThemeRegistry`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistry.java)
- [`ExecutionService`](../../../nbfx-platform/nbfx.api.execution/src/org/netbeans/api/nbfx/execution/ExecutionService.java),
  [`TerminalService`](../../../nbfx-platform/nbfx.api.terminal/src/org/netbeans/api/nbfx/terminal/TerminalService.java),
  [`TemplateRegistry`](../../../nbfx-platform/nbfx.api.templates/src/org/netbeans/api/nbfx/templates/TemplateRegistry.java),
  [`TemplateCreator`](../../../nbfx-platform/nbfx.api.templates/src/org/netbeans/api/nbfx/templates/TemplateCreator.java),
  [`Wizard`](../../../nbfx-platform/nbfx.api.wizard/src/org/netbeans/api/nbfx/wizard/Wizard.java),
  [`WizardPanel`](../../../nbfx-platform/nbfx.api.wizard/src/org/netbeans/api/nbfx/wizard/WizardPanel.java),
  [`NewFileMenuContributor`](../../../nbfx-ide/nbfx.project/src/org/netbeans/modules/nbfx/project/NewFileMenuContributor.java),
  [`NewFileMenu`](../../../nbfx-ide/nbfx.project/src/org/netbeans/modules/nbfx/project/NewFileMenu.java)
- [`ViewRegistration`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/views/ViewRegistration.java),
  [`ViewProvider`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewProvider.java),
  [`ViewManager`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewManager.java),
  [`ViewManagerService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ViewManagerService.java)

### Windows and persistence

- [`WindowManager`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowManager.java),
  [`WindowOptions`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java),
  [`WindowClosePolicy`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java),
  [`WindowContent`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContent.java),
  [`WindowContentState`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContentState.java),
  [`ViewContent`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/views/ViewContent.java),
  [`ViewToolBar`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewToolBar.java),
  [`ViewTabPane`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewTabPane.java),
  [`MultiViewElement`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElement.java),
  [`MultiViewElementRegistration`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElementRegistration.java),
  [`MultiViews`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/api/nbfx/multiview/MultiViews.java),
  [`CustomWindowProvider`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/CustomWindowProvider.java),
  [`CustomWindowRestoration`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/CustomWindowRestoration.java),
  [`WindowSink`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSink.java),
  [`SessionState`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionState.java),
  [`SessionWindowState`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/SessionWindowState.java),
  [`DockWindow`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/DockWindow.java),
  [`ActiveWindowContext`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java)
- [`CustomWindow`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java),
  [`WindowActivation`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowActivation.java),
  [`DefaultWindowManager`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java)
  (custom capture/restore, focus wiring), [`ShellCommandsProvider`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProvider.java),
  [`PaneCapabilities`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilities.java)
- [`WindowSystem`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSystem.java),
  [`DefaultWindowSystem`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java),
  [`ViewStateStore`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/ViewStateStore.java),
  [`LayoutXml`](../../../nbfx-platform/nbfx.api.layout/src/org/netbeans/api/nbfx/layout/LayoutXml.java),
  [`LayoutNode`](../../../nbfx-platform/nbfx.api.layout/src/org/netbeans/api/nbfx/layout/LayoutNode.java)

### Tests

- [`AppShellConformanceTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppShellConformanceTest.java)
  proves the default shell starts without IDE modules or an application subclass.
- [`PlatformChromeFixtureTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PlatformChromeFixtureTest.java)
  and [`PlatformChromeFixture`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PlatformChromeFixture.java)
  cover annotated menu/toolbar/action/status integration.
- [`CustomShellProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomShellProviderTest.java)
  covers API-only frame composition and rollback.
- [`ShellProfileStartupTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileStartupTest.java)
  and [`ShellProfileSelectionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileSelectionTest.java)
  cover product policy, publication, precedence, and decoration.
- [`ProductTest`](../../../nbfx-platform/nbfx.api.product/test/unit/src/org/netbeans/api/nbfx/product/ProductTest.java)
  and [`ProductProviderTest`](../../../nbfx-platform/nbfx.api.product/test/unit/src/org/netbeans/api/nbfx/product/ProductProviderTest.java)
  cover metadata validation and exactly-one resolution.
- [`CustomWindowTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java)
  covers enumeration, default content close/dispose, title, HIDE, custom REDOCK rejection,
  duplicate/attached roots, explicit create visibility, and remembered bounds.
- [`ContentManagerServiceTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ContentManagerServiceTest.java),
  [`MultiViewTabTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java),
  [`ViewContentTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/ViewContentTest.java),
  [`ViewToolBarTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/view/ViewToolBarTest.java),
  [`ViewTabPaneTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/view/ViewTabPaneTest.java)
  cover view adapters, view sizing, multi-view elements/lifecycles, selected element persistence, and
  fileless document restore.
- [`ThemeContrastTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeContrastTest.java),
  [`ThemeTableHeaderTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeTableHeaderTest.java),
  [`ThemeSpinnerTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeSpinnerTest.java),
  [`NbfxThemeInstallTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeInstallTest.java),
  [`ThemeManagerTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeManagerTest.java),
  [`DefaultThemeTokensTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokensTest.java),
  [`ThemeRegistrationParityTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistrationParityTest.java)
  cover token contrast, table headers, spinner controls, theme lifecycle failure isolation, live
  host/paired policy behavior, background token caching/watcher invalidation, and validator parity.
- [`ShellEmbeddingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellEmbeddingTest.java)
  covers live host-theme scopes for the embedded root, custom windows, detached stages, shell
  dialogs and owned popups, custom host stylesheet resolution, and invalid-host-theme rollback.
- [`NewFileMenuTest`](../../../nbfx-ide/nbfx.project/test/unit/src/org/netbeans/modules/nbfx/project/NewFileMenuTest.java)
  and [`NavigatorCreateItemsTest`](../../../nbfx-java/nbfx.java.navigation/test/unit/src/org/netbeans/modules/nbfx/java/navigation/NavigatorCreateItemsTest.java)
  cover New menu entries/limit/laziness and tree placement/group exclusions through
  `FileContextMenuContributor.itemsToCreateIn`.
- [`PaneFocusTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneFocusTest.java),
  [`SplitHighlightTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SplitHighlightTest.java),
  [`ShellToolBarsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBarsTest.java)
  cover view focus targets/one speaking pane, split-half focus, and clipped/overflow toolbars.
- [`CustomWindowStateTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java)
  covers payload/layout generations, pruning, safe options, hidden restore and invalid REDOCK fallback.
- [`ShellSessionSnapshotTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java)
  covers all-window snapshot filtering, synthesized MAIN, active fallback and safe options.
- [`SessionRestorerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java)
  covers hidden/restored windows, identity reservation, anchor-first redock and focus fallback.
- [`WindowManagerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java)
  covers floating HIDE/REDOCK/CLOSE_CONTENT behavior, and
  [`WindowActivationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java)
  covers show/toFront requests.
- [`FocusControllerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java)
  and [`NbfxGlobalContextProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProviderTest.java)
  cover active window/group publication and `LookupComponent`/global context.
- [`ShellCommandsProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java)
  and [`PaneCapabilitiesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java)
  cover command gating/cycling and capability defaults.
- [`TabDropUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabDropUndoTest.java)
  covers pointer join/split/detach undo.
- [`FxWindowSystemTest`](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/FxWindowSystemTest.java)
  covers save/reset/lifecycle guards, session baseline and default fallback.
- [`LayoutXmlTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/LayoutXmlTest.java)
  covers standalone `readNode`/`writeNode` round-trips, bounds and root validation.

## 22.15 Current vs target

The [target product reference](../../reference/cjap-shell-ui.md#5-product-metadata) expects one product
metadata source to drive identity, theme, layout, shell, profiles, packaging, and associations. The
baseline resolves the optional product and applies static identity/icons/styles/root classes,
configures the matching `ThemePolicy` before frame creation, and selects the product `LayoutSpec`
through `LayoutRegistry` with neutral fallback; `shellId` remains metadata and
about/token resources/installer icons/associations remain outside the standalone runtime.

The [target frame reference](../../reference/cjap-shell-ui.md#9-shell-frame-and-declarative-chrome)
expects a custom shell to use the runtime region host and exact DOCK root; that part is implemented and
covered. The baseline also has profile-aware floating chrome and MAIN group float/undo, provider-based
custom-window restore where provider current options own presentation and session/sidecars supply only
geometry/visibility/rememberBounds plus v1 payload/layout, explicit create visibility, schema-2
session/visibility/options, async `restoreProductSession`/`restoreWindowSession`, pane capabilities,
Close Other Windows/Hide/Restore-Minimized/showing-only window cycling, split/view focus policy,
`ViewContent` `SESSION_ONLY` with deterministic id (not fully injective)s, `ViewToolBar`/`ViewTabPane` sizing, multi-view editor
elements, live observable host-theme scopes for embedded roots/windows/dialogs/owned popups, cached
theme tokens with watcher/registration invalidation, and WCAG-AA-tested theme tokens/controls. The
execution, terminal, template and wizard services and the trees' New menu integration through
`api.actions` 2.11 are landed extension services. Per-window `ShellProvider` frames for custom
content, anchored overlays, generic content/source persistence, and the public three-fact
focus/overlay precedence model remain **Target only** or **Partial** as shown in the matrix.

Next: [23. Public API catalog](23-public-api-catalog.md).
