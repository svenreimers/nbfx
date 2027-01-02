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

**Baseline:** `08877bb6ad` (`main`).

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

The component sheet is also applied to shell-owned auxiliary scenes: custom windows and detached
`NbfxTabPane` stages add `NbfxTabPane.stylesheet()` to their own scene. This is independent of the
host scene insertion/removal above.

## 30.5 Host themes

A host may provide a `HostTheme` in the embedding lookup:

```java
public interface HostTheme {
    Theme theme(); // non-null
    default ReadOnlyObjectProperty<Theme> themeProperty() {
        // constant property holding theme(); override for live host changes
    }
}
```

The default `themeProperty()` is a constant property holding `theme()`, preserving snapshot hosts;
a live host overrides it and updates the property on the JavaFX Application Thread.

When present:

1. The shell resolves a `ThemeManager` from the embedding context lookup, then the global lookup,
   and reads `HostTheme.themeProperty()` and its initial theme value.
2. The host-theme support starts on the JavaFX Application Thread, listens for live
   `themeProperty()` changes, and tracks popup windows through `Window.getWindows()`.
3. It creates **explicit** `manager.createScope(root, theme)` scopes for all shell-owned scenes:
   - the embedded root itself;
   - custom windows created by the embedding (`applyTheme=false`): their scene root is scoped and
     associated with the stage; `hide()` closes the scope and `show()` reapplies the current host
     theme;
   - detached `NbfxTabPane` stages: their root is scoped and associated with the stage, and the
     stage's hidden cleanup closes the registration;
   - shell dialogs created through `ShellDialogSupport`: the `DialogPane` is scoped; the scope
     follows the dialog's scene/window and closes when the dialog hides;
   - popups owned by or relevant to those roots: a `PopupWindow` whose owner window is an owned
     host window or scoped popup, or whose owner node lies inside a registered root or scoped popup
     root, is scoped when shown and closed when hidden or removed from the window list. Host-owned
     popups with unrelated owners are left untouched.
4. Each scope adds the theme's controls/tokens/theme/accent sheets and the `nbfx-theme-scope`
   class to its root only; host scene stylesheets, scene classes, and
   `ThemeManager.SCENE_THEME_PROPERTY` stay untouched.
5. When `themeProperty()` changes, every active scope is updated live with
   `ThemeScope.setTheme(next)` on the FX thread. Changes made off the FX thread are marshalled with
   `Platform.runLater` when the toolkit is running; a change to `null` logs a warning and keeps the
   previous host theme.
6. Hiding a popup, dialog, custom window, or detached stage closes that scope/registration.
   Embedding `close()` and startup rollback close all remaining scopes and remove the
   theme-property, popup, dialog scene/window, and window listeners.

Failure rules:

- `HostTheme.themeProperty()` returns null → `IllegalStateException("HostTheme returned no theme property")`.
- The initial theme value is null (including the default property when `theme()` returns null) →
  `IllegalStateException("HostTheme returned a null theme")`.
- No `ThemeManager` service → `IllegalStateException("HostTheme requires a ThemeManager service; none is available")`.
- A later property change to null logs a warning and retains the previous host theme.
- Invalid theme resources fail the open cleanly; the runtime is rolled back, all host-theme scopes
  and listeners are closed, and no active embedding remains.

Without a `HostTheme`, the embedded root and shell-owned auxiliary scenes are **theme-neutral**: no
NBFX theme stylesheet is added, and the host may install its own theme or pass `stylesheets()` to its
own mechanism. Host-owned scenes, windows, and unrelated popups are never styled by the embedding.

Coverage is not limited to the embedded root: when a `HostTheme` is present, the live scopes above
cover the root, custom windows, detached `NbfxTabPane` stages, shell dialogs, and owned/relevant
popups. Host-owned scenes and popups remain under host control.

## 30.6 Product and profile behaviour in embedding

- A product in the supplied lookup is resolved and published through `ShellContext.product()`.
- Product static root classes apply to the embedded root; product stylesheets are returned by
  `stylesheets()`, not silently added to the host scene.
- Product layout and chrome profile policy select the embedded composition exactly as in standalone
  mode.
- `Product.themePolicyId()` is **not** configured against the application theme manager in embedded
  mode: the host owns the theme policy. A `HostTheme` is the explicit way to theme the embedded
  root and shell-owned auxiliary scenes; without one they stay theme-neutral.
- Without a product, neutral chrome profiles and neutral layout apply; `ShellBranding` static
  identity is not used to invent a stage title because no stage exists.

## 30.7 Close semantics

`close()` is idempotent and must run on the JavaFX Application Thread.

```mermaid
flowchart TD
    C[ShellEmbedding.close] --> I{Already closed?}
    I -- yes --> X[No-op]
    I -- no --> U[Unsubscribe scene/focus/theme/content listeners]
    U --> S[Close host-theme scopes and listeners]
    S --> W[Dispose all non-MAIN embedded windows]
    W --> O[Close every open content without confirmation]
    O --> F[Close ShellFrame]
    F --> H[Close ShellRegionHost and toolbars]
    H --> D[Deregister panes and dispose DockRuntime]
    D --> R[Remove inserted scene stylesheets]
    R --> N[Detach root and clear context]
```

Important consequences:

- When a `HostTheme` is active, `close()` (and startup rollback) closes all host-theme scopes and
  removes the theme-property, window, popup, and dialog listeners before disposing embedded
  windows.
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

The default `themeProperty()` holds the constant `theme()`; a live host overrides it with a
`ReadOnlyObjectProperty<Theme>` updated on the JavaFX Application Thread, and the embedding follows
that property across all host-theme scopes described above.

## 30.9 Errors and tests

| Condition | Result |
|---|---|
| Off-FX `open`/`close` | `IllegalStateException` with embedding message |
| Zero/multiple `ShellEmbeddingProvider` | `IllegalStateException` |
| Provider returns null embedding | `IllegalStateException` |
| Existing active runtime | `IllegalStateException("An active shell runtime is already open")` |
| Null `HostTheme.themeProperty()` | `IllegalStateException("HostTheme returned no theme property")` |
| Null initial host theme (`themeProperty()` default with null `theme()`) | `IllegalStateException("HostTheme returned a null theme")` |
| Host property changes to null later | Warning logged; previous host theme kept |
| HostTheme without ThemeManager | `IllegalStateException("HostTheme requires a ThemeManager service; none is available")` |
| Invalid embedded frame composition | Same strict root/host/DOCK validation and rollback as standalone |
| Invalid theme/scope startup | Rollback closes host-theme scopes/listeners and leaves no active embedding |

Primary test source:
[`ShellEmbeddingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellEmbeddingTest.java).
It covers mounting without theme installation, stylesheet insertion/removal and host-owned sheet
retention, MAIN-stage omission, product/frame composition, host-theme scoping and rollback,
FX-thread checks, idempotent close, and reopening after close. Its live-host-theme cases cover
`HostTheme.themeProperty()` updates on the embedded root and custom windows, hide/show detach and
reapply for custom windows, detached `NbfxTabPane` stages with the component stylesheet, shell
dialogs, owned/relevant popups, host-scene non-mutation, hide/close cleanup, and null/invalid host
theme rollback.
