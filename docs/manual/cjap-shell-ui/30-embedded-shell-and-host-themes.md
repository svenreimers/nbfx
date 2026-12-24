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
# 30. Embedded shell and host themes

**Baseline:** `6d8f3767df` (`main`).

An embedded shell mounts the CJAP AppShell composition into a host-owned JavaFX root instead of
creating a `Stage` and `Scene`. It is intended for host applications that already own the window,
theme, and lifecycle.

## 30.1 Public contract

```java
// api.shell, since 1.31
public interface ShellEmbedding extends AutoCloseable {
    Node root();
    ShellContext context();       // null after close
    List<String> stylesheets();   // component sheet, then resolved product sheets
    @Override void close();
    static ShellEmbedding open();
    static ShellEmbedding open(Lookup lookup);
}
```

```java
// api.shell SPI
@FunctionalInterface
public interface ShellEmbeddingProvider {
    ShellEmbedding open(Lookup lookup);
}
```

`open` and `close` require the JavaFX Application Thread. The supplied lookup is the complete
composition lookup; a host that wants layer overrides typically supplies a `ProxyLookup` over its
services and `Lookup.getDefault()`.

Exactly one `ShellEmbeddingProvider` service must be available. Zero, multiple, null providers, or a
provider returning null fail with `IllegalStateException`. There is no priority or superseding
lookup for embedding providers; frame customization uses `ShellProvider` inside the embedding.

## 30.2 One active runtime per JVM

The platform allows only one active shell runtime per JVM, counting standalone and embedded shells
together.

- Opening while another runtime is active throws
  `IllegalStateException("An active shell runtime is already open")`.
- Closing clears the active slot, so a later standalone or embedded shell may open.
- Embedded and standalone runtimes cannot run concurrently in one JVM at this baseline.

## 30.3 What embedded mode composes

`EmbeddedShell` reuses the same composition pipeline as the standalone shell:

```text
supplied Lookup
  -> optional Product (ProductComposition)
  -> layout registry -> WindowCompositionResolver / LayoutComposition
  -> pane providers + DockRuntime
  -> profile selection (product policy / explicit profile / neutral)
  -> ShellRegionHost + ShellToolBars + ShellFrame (product or DefaultShellFrame)
  -> content manager + WindowManager + policy/action/theme services
  -> ShellEmbedding.root()
```

The embedding does **not**:

- create a `Stage` or `Scene`;
- set window title or icons;
- call `ThemeManager.install()` or attach the application theme to a scene;
- read or write `AppState` or restore/save a session;
- install a shutdown hook or call `Platform.exit`/`LifecycleManager.exit`;
- publish `ShellWindowProvider`;
- dispatch global `@OnUiReady` tasks or install the application menu;
- expose the host stage through `WindowManager.windows()` as the MAIN window.

The embedded `WindowManager` omits the MAIN window handle entirely. Floating and custom windows
created inside the embedding are its own stages and are disposed by `close()`.

## 30.4 Host mounting and stylesheets

The returned `root()` is unparented. The host may add it to any `Pane` or `Group`.

When the root is attached to a scene, the embedded shell inserts its component stylesheet at index
0 if it is not already present. It records the scene and removes **only sheets it inserted** on
close. If the host already put the component sheet in the scene, close keeps the host-owned copy.
If the host detaches the root before closing, insertion in the scene where it had mounted is still
tracked and removed.

`stylesheets()` returns an immutable list in this order:

1. `NbfxTabPane.stylesheet()` — component CSS;
2. product `style.stylesheets()` in declared order, with missing resources skipped/logged.

It deliberately does **not** include application theme, accent, controls, or token-default sheets;
the host owns those.

## 30.5 Host themes

A host may provide a `HostTheme` in the embedding lookup:

```java
@FunctionalInterface
public interface HostTheme {
    Theme theme(); // non-null
}
```

When present:

1. The shell resolves a `ThemeManager` from the embedding context lookup, then the global lookup.
2. It creates an **explicit** scope on the embedded root:
   `manager.createScope(root, hostTheme.theme())`.
3. The scope adds the theme's controls/tokens/theme/accent sheets and the
   `nbfx-theme-scope` class to the embedded root only.
4. Host scene stylesheets, scene classes, and `ThemeManager.SCENE_THEME_PROPERTY` are untouched.
5. On close, the scope is closed and its sheets/class are removed from the root.

Failure rules:

- `HostTheme.theme()` returns null → `IllegalStateException("HostTheme returned a null theme")`.
- No `ThemeManager` service → `IllegalStateException("HostTheme requires a ThemeManager service; none is available")`.
- Invalid theme resources fail the open cleanly; the runtime is rolled back and no active embedding
  remains.

Without a `HostTheme`, the embedded root is **theme-neutral**: no NBFX theme stylesheet is added,
and the host may install its own theme or pass `stylesheets()` to its own mechanism.

Current limitation: dialogs, popups, floating windows, and custom windows created by the embedding
have their own scenes. The explicit host scope applies only to the embedded root; those separate
scenes are not yet automatically covered by the host scope. Components call
`ThemeManager.attachIfInstalled(...)` on ordinary standalone paths, but an embedded host must
manage those windows or provide application-level theme installation if it wants them themed.

## 30.6 Product and profile behaviour in embedding

- A product in the supplied lookup is resolved and published through `ShellContext.product()`.
- Product static root classes apply to the embedded root; product stylesheets are returned by
  `stylesheets()`, not silently added to the host scene.
- Product layout and chrome profile policy select the embedded composition exactly as in standalone
  mode.
- `Product.themePolicyId()` is **not** configured against the application theme manager in embedded
  mode: the host owns the theme policy. A `HostTheme` is the explicit way to theme the embedded
  root.
- Without a product, neutral chrome profiles and neutral layout apply; `ShellBranding` static
  identity is not used to invent a stage title because no stage exists.

## 30.7 Close semantics

`close()` is idempotent and must run on the JavaFX Application Thread.

```mermaid
flowchart TD
    C[ShellEmbedding.close] --> I{Already closed?}
    I -- yes --> X[No-op]
    I -- no --> U[Unsubscribe scene/focus/theme/content listeners]
    U --> S[Close explicit theme scope if any]
    S --> W[Dispose all non-MAIN embedded windows]
    W --> O[Close every open content without confirmation]
    O --> F[Close ShellFrame]
    F --> H[Close ShellRegionHost and toolbars]
    H --> D[Deregister panes and dispose DockRuntime]
    D --> R[Remove inserted scene stylesheets]
    R --> N[Detach root and clear context]
```

Important consequences:

- `close()` calls `WindowManager.windows()`-owned windows' `dispose()` path, including windows whose
  close policy is `HIDE`.
- Open generic content is closed through `ContentManager.close(...)`. Unlike the standalone
  interactive shutdown, the embedding does not show unsaved-work confirmation; the host is
  responsible for confirming before it calls `close()`.
- Cleanup failures are logged so later cleanup still runs. The active runtime slot is cleared even
  when a cleanup step fails.
- `context()` becomes null after close; `root()` should no longer be mounted after close.

## 30.8 Minimal host example

```java
// JavaFX thread
Lookup hostServices = new ProxyLookup(
        Lookups.fixed(new HostThemeImpl()),
        Lookup.getDefault());

ShellEmbedding shell = ShellEmbedding.open(hostServices);
StackPane hostRoot = new StackPane(shell.root());
hostRoot.getStylesheets().addAll(shell.stylesheets());

// Later, after user confirmation:
shell.close();
```

## 30.9 Errors and tests

| Condition | Result |
|---|---|
| Off-FX `open`/`close` | `IllegalStateException` with embedding message |
| Zero/multiple `ShellEmbeddingProvider` | `IllegalStateException` |
| Provider returns null embedding | `IllegalStateException` |
| Existing active runtime | `IllegalStateException("An active shell runtime is already open")` |
| Null `HostTheme.theme()` | `IllegalStateException` |
| HostTheme without ThemeManager | `IllegalStateException` |
| Invalid embedded frame composition | Same strict root/host/DOCK validation and rollback as standalone |
| Invalid theme/scope startup | Rollback leaves no active embedding |

Primary test source:
[`ShellEmbeddingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellEmbeddingTest.java).
It covers mounting without theme installation, stylesheet insertion/removal and host-owned sheet
retention, MAIN-stage omission, product/frame composition, host-theme scoping and rollback,
FX-thread checks, idempotent close, and reopening after close.
