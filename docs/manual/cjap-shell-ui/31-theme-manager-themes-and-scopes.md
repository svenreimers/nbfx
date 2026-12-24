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

**Baseline:** `6d8f3767df` (`main`).

Themes are now a first-class AppShell service in the new **`api.theme` 1.4** module
(`org.netbeans.api.nbfx.theme`). The older static `NbfxTheme` remains only as an internal engine
inside the non-exported `platform.theme` module.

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
| `createScope(root, theme)` | Explicit host-owned theme; does **not** follow later manager changes | Host-owned styling of a subtree, embedded shell root |

Scopes add only their own stylesheets/classes to the supplied `Parent`, preserve host-owned sheets
and classes, remove only what they added on close, and reject `setTheme` after close with
`IllegalStateException("Theme scope is closed")`.

`HostTheme` is a one-method capability:

```java
public interface HostTheme {
    Theme theme(); // must be non-null when consumed
}
```

It is consumed by `ShellEmbedding` to apply an explicit host scope to the embedded root.

## 31.2 Theme policy

```java
public record ThemePolicy(
        String id,
        String defaultTheme,
        ThemeMode mode,
        boolean userSelectable,
        List<String> shippedAccents) {}
```

`ThemePolicyProvider` has `ThemePolicy policy()` and:

```java
static Optional<ThemePolicy> resolve(String policyId, Lookup lookup);
```

Resolution rules:

- ids/defaults must be atomic identifiers (no whitespace, controls, or commas);
- `null`/blank or duplicate matching providers fail deterministically;
- zero providers return `Optional.empty()`; the shell treats that as a startup error for a product
  naming that policy.

`DefaultThemeManager.configure(policy)` validates before changing state:

1. the default theme must be available;
2. every shipped accent must be a built-in accent (`default`, `teal`, `purple`, `amber`);
3. a concrete `LIGHT` or `DARK` mode must match the default theme's color scheme;
4. an empty shipped-accents list allows only `default`;
5. fresh profiles start from policy defaults.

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
or blank declarations are logged and skipped. The built-in CSS keeps text/fill contrast at WCAG AA
4.5:1 for every bundled theme/accent combination, enforced by `ThemeContrastTest`.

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
with warnings, excludes ids colliding with bundled themes, and invalidates its cache when
`NbFx/Themes` changes.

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
new-window attachment. `dispose()` removes listeners/attachments, clears any active policy, and
leaves existing component styles intact. Editor/output/popup components no longer self-install;
they call `attachIfInstalled(...)` and follow `SCENE_THEME_PROPERTY` only when a manager is installed.

Embedded shells do not install a manager and remain host-themed; see chapter 30.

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
- [`ThemeRegistryTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistryTest.java)
- [`ThemeResourcesTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/ThemeResourcesTest.java)
- [`NbfxThemeInstallTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeInstallTest.java)
- [`ThemeContrastTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeContrastTest.java)
- [`ThemeTokensTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeTokensTest.java),
  [`ThemePolicyTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemePolicyTest.java),
  [`ThemeRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeRegistrationProcessorTest.java)

| Failure | Result |
|---|---|
| Missing ThemeManager in standalone shell | Startup `IllegalStateException` |
| Unknown theme id | `IllegalArgumentException` listing available ids |
| Unknown/disallowed accent | `IllegalArgumentException` |
| Mutation under fixed policy | `IllegalStateException` |
| Off-FX manager/scope mutation | `IllegalStateException` |
| Invalid `ThemeRegistration` | Compile-time processor error |
| Malformed registration/layer entry | Runtime registry logs and skips |
| Missing theme resource/classloader | Logged/skipped; scope rolls back only its own changes |
| HostTheme null or without ThemeManager | Embedded open fails and rolls back |
