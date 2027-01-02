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
# 31. Theme manager, themes, and scopes

**Baseline:** `08877bb6ad` (`main`).

Themes are a first-class AppShell service in **`api.theme` 1.5**
(`org.netbeans.api.nbfx.theme`), adding live host theme properties and paired policy defaults.
The older static `NbfxTheme` remains only as an internal engine inside the non-exported
`platform.theme` module, now at 1.4.

## 31.1 Public contracts

### 31.1.1 `Theme`

```java
public interface Theme {
    String id();
    String displayName();
    ThemeMode mode();              // LIGHT or DARK for a concrete theme
    String accentScheme();
    List<ResourceRef> stylesheets();
    ThemeTokens tokens();
}
```

### 31.1.2 `ThemeTokens`

An immutable typed snapshot over resolved `-nbfx-*` CSS custom properties:

- `values()` — immutable map of nonblank values;
- `value(id)` — raw string; null id fails;
- `color(id)` — `Color.web`, empty if missing/unparseable;
- `length(id)` — finite number, optional case-insensitive `px`; rejects exponents and other units;
- `number(id)` — finite decimal;
- `font(id)` — raw nonblank font string;
- `isEmpty()`;
- `ThemeTokens.empty()`, `ThemeTokens.of(Map<String,String>)`.

`of` rejects null maps/keys/values, blank or surrounding-whitespace keys, and blank values; values
are trimmed and defensively copied.

### 31.1.3 `ThemeManager`

```java
public interface ThemeManager {
    String SCENE_THEME_PROPERTY = "nbfx.theme.url"; // since 1.2

    ObservableValue<Theme> theme();
    List<Theme> themes();
    List<String> accentSchemes();
    ThemeMode mode();

    void setTheme(String id);
    void setMode(ThemeMode mode);
    void setAccentScheme(String id);

    void install();
    void dispose();
    boolean isInstalled();

    void attach(Window window);
    void attach(Scene scene);
    void attach(DialogPane dialogPane);
    default void attachIfInstalled(Scene scene);
    default void attachIfInstalled(DialogPane dialogPane);

    ThemeScope createScope(Parent root);
    ThemeScope createScope(Parent root, Theme theme); // since 1.1

    void configure(ThemePolicy policy);               // since 1.3
    Optional<ThemePolicy> policy();                   // since 1.3
}
```

All UI mutation, attach, install/dispose, and scope-creation methods require the JavaFX Application
Thread. Off-thread mutation throws `IllegalStateException` with a message identifying
`ThemeManager` or `ThemeScope`.

### 31.1.4 `ThemeScope` and `HostTheme`

```java
public interface ThemeScope extends AutoCloseable {
    Theme theme();
    ThemeTokens tokens();
    void setTheme(Theme theme);
    @Override void close();
}
```

Two kinds exist:

| Factory | Following behavior | Use |
|---|---|---|
| `createScope(root)` | Follows the manager's active theme live | Embedded/component subtree that tracks application theme |
| `createScope(root, theme)` | Explicit host-owned theme; updates only through `ThemeScope.setTheme(...)` and does **not** follow later manager changes | Host-owned styling of a subtree, embedded shell root and auxiliary host scopes |

Scopes add only their own stylesheets/classes to the supplied `Parent`, preserve host-owned sheets
and classes, remove only what they added on close, and reject `setTheme` after close with
`IllegalStateException("Theme scope is closed")`.

`HostTheme` supplies the host's active theme and, since 1.5, a live property:

```java
public interface HostTheme {
    Theme theme(); // must be non-null when consumed
    default ReadOnlyObjectProperty<Theme> themeProperty() {
        // constant property holding theme(); override for live host changes
    }
}
```

The default `themeProperty()` is a constant property holding `theme()`, so snapshot hosts keep
working; a live host overrides it and updates the property on the JavaFX Application Thread.
`ShellEmbedding` consumes it to create explicit host scopes across the embedded root and
shell-owned auxiliary scenes, updating every active scope via `ThemeScope.setTheme(...)` when the
property changes. See [chapter 30](30-embedded-shell-and-host-themes.md) for scope coverage and
errors. A null `themeProperty()` or null initial theme value fails embedded open with
`IllegalStateException`; a later change to null logs a warning and keeps the previous theme.

## 31.2 Theme policy

```java
public record ThemePolicy(
        String id,
        String defaultTheme,
        ThemeMode mode,
        boolean userSelectable,
        List<String> shippedAccents,
        String alternateDefaultTheme) { // null when no opposite-scheme default (since 1.5)

    // Preserves the five-argument form with alternateDefaultTheme == null.
    public ThemePolicy(String id, String defaultTheme, ThemeMode mode,
            boolean userSelectable, List<String> shippedAccents) {
        this(id, defaultTheme, mode, userSelectable, shippedAccents, null);
    }
}
```

`ThemePolicyProvider` has `ThemePolicy policy()` and:

```java
static Optional<ThemePolicy> resolve(String policyId, Lookup lookup);
```

Resolution rules:

- ids, defaults, and a non-null alternate default must be atomic identifiers (no whitespace,
  controls, or commas);
- an alternate default equal to `defaultTheme` is rejected by `ThemePolicy` construction with
  `IllegalArgumentException`;
- `null`/blank or duplicate matching providers fail deterministically;
- zero providers return `Optional.empty()`; the shell treats that as a startup error for a product
  naming that policy.

`DefaultThemeManager.configure(policy)` validates everything before changing state:

1. the default theme must be available;
2. every shipped accent must be a built-in accent (`default`, `teal`, `purple`, `amber`);
3. a concrete `LIGHT` or `DARK` mode must match the default theme's color scheme;
4. when `alternateDefaultTheme` is non-null it must be available (an unknown id throws
   `IllegalArgumentException` listing available themes) and must have the opposite color scheme
   from `defaultTheme` (a same-scheme alternate throws `IllegalArgumentException`);
5. an empty shipped-accents list allows only `default`;
6. fresh profiles start from the policy default matching the configured mode's scheme.

A rejected policy leaves the previous policy and active theme/accent/mode unchanged.

When no valid explicit user theme is preserved, the initial theme is selected for the active
scheme: a concrete `LIGHT` or `DARK` mode uses that scheme, while `SYSTEM` uses the live platform
`ColorScheme`. The manager chooses `defaultTheme` when its scheme matches, otherwise
`alternateDefaultTheme` when present and matching, otherwise `defaultTheme` (the engine then falls
back to the matching brand palette if needed).

While a policy is active with `SYSTEM` mode and the theme is still policy-seeded (no explicit user
theme), a live platform color-scheme change immediately selects the matching policy default; it
keeps the user's mode choice marker unchanged and does not mark the theme as a user choice.
`setMode(mode)` (including switching to `SYSTEM`) likewise selects the matching policy default
while the theme stays policy-seeded and the mode becomes a user choice; an explicit user theme is
never overwritten by either path. `configure` subscribes to the platform color-scheme property,
replacing any previous subscription, and `dispose()` removes it.

When `userSelectable=true`, explicit stored user choices are preserved if still valid. Policy-seeded
defaults are marked separately from user choices, so changing a product default later applies unless
the user explicitly chose a value. Legacy persisted selections without markers count as user
choices.

When `userSelectable=false`, the policy forces its defaults, clears user-choice markers, and rejects
`setTheme`, `setMode`, and `setAccentScheme` with `IllegalStateException`. A disallowed accent can
fail earlier with `IllegalArgumentException`.

## 31.3 Bundled themes, accents, and tokens

The runtime ships bundled themes:

- `light` — default;
- `dark`;
- `high-contrast`;
- `solarized-dark`.

`template` is a template and is excluded from selection. Registered themes and user overlays are
included after the bundled set, in stable order with the default first.

Accent schemes: `default`, `teal`, `purple`, `amber`. Non-default accents add light/dark CSS
overlays after the theme stylesheet. `ThemeManager.theme()` exposes the resolved concrete theme
with its current accent and effective mode (`SYSTEM` is resolved to `LIGHT` or `DARK`).

Token sheets are resolved from component token providers and theme/default stylesheets; malformed
or blank declarations are logged and skipped. Parsed snapshots are cached in the background:
`DefaultThemeTokens` keys `CompletableFuture<ThemeTokens>` snapshots by
`(themeId, accentScheme, dark, tokenStylesheetList)`. `DefaultTheme` prefetches on construction and
`tokens()` returns the cached snapshot; parsing runs on an executor (the common fork-join pool by
default) off the caller/FX thread. A load failure logs a warning and returns `ThemeTokens.empty()`.

Cache invalidation covers all runtime changes:

- `ThemeTokenRegistry` changes clear the token-sheet cache and all parsed snapshots;
- `ThemeRegistry` changes clear theme registration state, invalidate parsed snapshots, and reapply
  the active theme on the FX thread (queued with `Platform.runLater` when called off the FX thread,
  or logged and skipped if the toolkit is not running), so a removed selected registered theme
  drops its stale sheet immediately and a newly added one is picked up;
- a daemon watcher (`nbfx-theme-watcher`) watches the user `nbfx-themes` folder for created,
  modified, or deleted `.css`/`.properties` files (and overflow), invalidates all snapshots, and
  retargets if the user theme folder changes; watcher setup failures are logged at fine level.

The built-in CSS keeps text/fill contrast at WCAG AA 4.5:1 for every bundled theme/accent
combination, enforced by `ThemeContrastTest`.

## 31.4 Declarative registered themes

```java
@ThemeRegistration(
        id = "product:ocean",
        displayName = "Ocean",
        mode = ThemeMode.DARK,
        stylesheet = "product-ocean.css")
public final class OceanThemeDeclaration {}
```

`@ThemeRegistration` is source-retained, repeatable, and writes `NbFx/Themes/<id>` with attributes
`owner`, `stylesheet`, `mode`, and `displayName`.

Compile-time checks:

- id is file-safe and atomic; `template` is reserved;
- `mode` must be `LIGHT` or `DARK` (`SYSTEM` is rejected);
- the stylesheet path is class-relative, safe, and exists on the compilation classpath;
- display name must not contain control characters;
- duplicate ids in one compilation are rejected.

Cross-module duplicate ids are resolved by layer order at runtime; the editor/processor does not
enumerate all modules. The runtime `ThemeRegistry` validates each entry, skips malformed entries
with warnings, excludes ids colliding with bundled themes, and when `NbFx/Themes` changes clears
its cache, invalidates token snapshots, and reapplies the active theme live (on the FX thread when
available), so removed registered themes lose their stale stylesheet immediately and new ones are
picked up. `ThemeRegistrationSupport` and the compile-time `ThemeRegistrationProcessor` keep
separate copies of the validation rules; `ThemeRegistrationParityTest` reflects both and asserts
they agree on ids, stylesheet paths, and display names, including null, blank, and control-character
inputs.

A user overlay at `<userdir>/nbfx-themes/<id>.css` overrides only the stylesheet for that id; the
registered mode and display name remain authoritative. Theme resources resolve through the owning
module loader (`ModuleResources` rules).

## 31.5 Runtime ownership and lifecycle

Standalone `ShellApplication`:

1. resolves `ThemeManager`; a missing service is a startup error;
2. calls `themeManager.install()` before `prepare()`;
3. resolves product and configures `ThemePolicy` before the main frame is created;
4. attaches the main scene with `themeManager.attach(scene)`;
5. on stop or startup failure calls `themeManager.dispose()` and clears the product.

`ThemeManager.install()` is idempotent and owns application-wide OS color-scheme following and
new-window attachment. `dispose()` removes listeners/attachments, unsubscribes the policy
color-scheme listener, clears any active policy, and leaves existing component styles intact. The
background token cache and daemon user-theme watcher are runtime-owned and need no explicit
application disposal. Editor/output/popup components no longer self-install; they call
`attachIfInstalled(...)` and follow `SCENE_THEME_PROPERTY` only when a manager is installed.

Embedded shells do not install a manager and remain host-themed; an optional `HostTheme` applies
live scopes through `themeProperty()` to the embedded root and shell-owned windows, dialogs, and
popups; see chapter 30.

`NbfxTheme` is internal implementation state. New code must not import it. Its former public API
maps as follows:

| Old | New |
|---|---|
| `NbfxTheme.install()/dispose()` | `ThemeManager.install()/dispose()` |
| `NbfxTheme.apply(Scene/DialogPane)` | `ThemeManager.attach(...)` or `attachIfInstalled(...)` |
| `NbfxTheme.setTheme/setMode/themes/mode` | `ThemeManager.setTheme/setMode/themes()/mode()` |
| scoped styling | `ThemeManager.createScope(...)` |

## 31.6 View > Theme menu

`ThemeMenuFactory` builds the menu from `ThemeManager`: Follow System/Light/Dark mode items,
theme items, and the Accent submenu using the manager's accent list. Under a fixed
(`userSelectable=false`) policy all mode/theme/accent choices are disabled.

## 31.7 Tests and failure rules

Key tests:

- [`ThemeManagerTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeManagerTest.java)
  — paired policy defaults following live OS scheme and mode switches without becoming a user
  theme choice, invalid alternate-policy validation, and editing user theme files refreshing
  cached tokens.
- [`ThemeRegistryTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistryTest.java)
- [`ThemeResourcesTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/ThemeResourcesTest.java)
- [`DefaultThemeTokensTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokensTest.java)
  — background executor loading, cache reuse by theme/accent/mode/token-sheet key, and invalidation.
- [`ThemeRegistrationParityTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistrationParityTest.java)
  — compile-time processor/runtime validator parity.
- [`NbfxThemeInstallTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeInstallTest.java)
- [`ThemeContrastTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeContrastTest.java)
- [`ThemeTokensTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeTokensTest.java),
  [`ThemePolicyTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemePolicyTest.java)
  — five/six-argument policy construction and alternate validation,
  [`ThemeRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeRegistrationProcessorTest.java)

`ShellEmbeddingTest` in [chapter 30](30-embedded-shell-and-host-themes.md) covers live
`HostTheme.themeProperty()` propagation and cleanup.

| Failure | Result |
|---|---|
| Missing ThemeManager in standalone shell | Startup `IllegalStateException` |
| Unknown theme id | `IllegalArgumentException` listing available ids |
| Unknown/disallowed accent | `IllegalArgumentException` |
| Unknown alternate default theme | `IllegalArgumentException` from `configure` listing available ids; no state change |
| Alternate default with the same scheme as default | `IllegalArgumentException` from `configure` (same id is also rejected by `ThemePolicy`); no state change |
| Non-atomic/blank alternate default id | `IllegalArgumentException` from `ThemePolicy` construction |
| Mutation under fixed policy | `IllegalStateException` |
| Off-FX manager/scope mutation | `IllegalStateException` |
| Invalid `ThemeRegistration` | Compile-time processor error |
| Malformed registration/layer entry | Runtime registry logs and skips; registration changes invalidate caches and reapply live |
| Missing theme resource/classloader | Logged/skipped; scope rolls back only its own changes |
| Token snapshot parse/load failure | Warning logged; `ThemeTokens.empty()` returned |
| `HostTheme.themeProperty()` null | `IllegalStateException("HostTheme returned no theme property")`; embedded open rolls back |
| Null initial host theme (`themeProperty()` value or default `theme()`) | `IllegalStateException("HostTheme returned a null theme")`; embedded open rolls back |
| Host theme property changes to null later | Warning logged; previous host theme kept |
| HostTheme without ThemeManager | `IllegalStateException("HostTheme requires a ThemeManager service; none is available")`; embedded open rolls back |
| Embedded open failure after host scopes start | Rollback closes all host-theme scopes/listeners and leaves no active embedding |
