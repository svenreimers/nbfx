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
# 18. Branding, theming, status, and overlays

**Baseline:** `08877bb6ad` (`main`).

This chapter covers the application-level appearance around content: product/branding metadata,
theme ownership, window status, detached-window chrome, and overlay placeholders. Theme API details
now live in [chapter 31](31-theme-manager-themes-and-scopes.md).

## 18.1 Status

| Area | Status | Baseline |
|---|---|---|
| Product identity/icons/styles/root classes | **Implemented** | Applied by `ProductAppearance` when a `Product` is present |
| `ShellBranding` | **Legacy** | Behavioural hooks plus fallback identity when no product exists |
| `ThemeManager`, `ThemeTokens`, `ThemeScope`, live `HostTheme`, paired theme policies, `@ThemeRegistration` | **Implemented** | Public API in `api.theme` 1.5; runtime internal in `platform.theme` 1.4 |
| Background token snapshots and cache invalidation | **Implemented** | Parsed tokens are cached by theme/accent/mode/sheets; layer and user-theme changes invalidate and reapply |
| Live host theme scopes in embedded shells | **Implemented** | Follows `HostTheme.themeProperty()` across the embedded root, custom and detached windows, shell dialogs, and owned/relevant popups |
| WCAG AA contrast and themed controls | **Implemented** | Bundled themes, accent overlays, table headers, spinners and text checks are tested |
| Window status bar + registered status elements | **Implemented** | Window-level status |
| `StatusScope` area/group/content hosts | **Target only** | Not implemented |
| Minimal undecorated floating-window chrome | **Implemented** | Dragging, close, conditional resize for FLOATING stages only |
| Visual `OVERLAY` region | **Partial** | A visual shell slot; not the anchored HUD model |
| Anchored `OverlayHost`/`ShellFrame.overlays()` | **Target only** | Not implemented in this baseline |

## 18.2 Product and branding appearance

With a product, `ProductAppearance` applies:

- `identity().name()` as the base stage title;
- `icons().windowIcons()` as stage icons;
- `style().stylesheets()` after theme attachment;
- `style().rootStyleClasses()` to the shell root.

Resources resolve through the product module's loader; missing resources are logged/skipped. The
product's `themePolicyId()` is configured on `ThemeManager` before frame creation. `shellId` remains
metadata; provider count selects `ShellFrame`.

Without a product, `ShellBranding` supplies the static application identity and style hooks. With a
product, branding remains a behavioural overlay: `titleProperty()` can override/restore the base
title, minimum width/height are applied, `emptyEditorText` is available, and `dispose()` runs at
shutdown. The initial value of `titleProperty()` is not applied at startup.

## 18.3 Theme lifecycle

The standalone shell requires a `ThemeManager` service. It calls `install()` before `prepare()`,
attaches the main scene, configures a product theme policy before frame creation, and calls
`dispose()` during stop or startup rollback.

With a product policy, a policy-seeded `SYSTEM` theme follows live OS color-scheme changes and
selects the policy's matching `defaultTheme` or `alternateDefaultTheme`; explicit mode switches pick
the matching policy default too, while an explicit user theme choice is not overwritten. Parsed
token snapshots are cached in the background and invalidated when token/theme registrations or user
`nbfx-themes` overlays/sidecars change; a theme-registration change also reapplies the active theme
live.

`NbfxTheme` is now an internal adapter in the non-exported `platform.theme` package. New code uses
`api.theme.ThemeManager` and `ThemeScope`; the old static `NbfxTheme` methods are not product API.
See [chapter 31](31-theme-manager-themes-and-scopes.md) for contracts, scopes, token parsing,
background token caching and invalidation, accent schemes, declarative themes, paired policy
semantics, live OS-scheme following, errors, and migration.

Editor, output, popup and dialog components call `ThemeManager.attachIfInstalled(...)` and follow
`ThemeManager.SCENE_THEME_PROPERTY`. Embedded shells remain host-themed unless a `HostTheme` provides
live scopes; those scopes follow `HostTheme.themeProperty()` across the embedded root, custom and
detached windows, shell dialogs, and owned/relevant popups without touching host-owned scenes or
popups; see [chapter 30](30-embedded-shell-and-host-themes.md).

## 18.4 Contrast and control styling

The bundled themes are `light`, `dark`, `high-contrast`, and `solarized-dark`; `template` is not
selectable. Supported accents are `default`, `teal`, `purple`, and `amber`, implemented by theme
overlays under `accents/light` and `accents/dark`.

Key guarantees:

- text and fill token pairs meet WCAG AA 4.5:1 in every bundled theme/accent combination;
- `-nbfx-accent-text` is separate from the accent fill and `-nbfx-on-accent` is the text on fill;
- changed-file neutral and diff tokens have light/dark/solarized overrides;
- error-stripe occurrence marks remain hue-distinct from search/warning/error marks;
- table/tree-table column headers, tree disclosure arrows, text-area scrollbars, and spinner
  chevrons are fully themed;
- malformed CSS declarations are logged/skipped during token extraction rather than aborting token
  collection.

Primary tests: `ThemeContrastTest`, `ThemeSpinnerTest`, `ThemeTableHeaderTest`,
`NbfxThemeTest`, and `NbfxThemeInstallTest` under
`nbfx.platform.theme/test/unit/src`, plus `ThemeManagerTest`, `DefaultThemeTokensTest`,
`ThemeRegistrationParityTest`, and `ThemePolicyTest` for live policy/token behavior,
caching/invalidation, validator parity, and paired policy validation.

## 18.5 Detached and custom window chrome

`DetachedWindowChrome` is installed only for **FLOATING** windows with `UNDECORATED` decoration. It
adds an accessible title label, close button (fires `WINDOW_CLOSE_REQUEST`), primary-button drag
handling, and right/bottom resize regions when the window is resizable. `ThemeManager` attaches to
the floating scene when the shell applies themes.

Undecorated custom windows get the normal stage style but no detached title-bar chrome. Embedded
shells pass `applyTheme=false`, so their windows/dialogs are not attached to the application theme
manager. Instead, a `HostTheme` gives the embedding explicit host scopes covering the embedded root,
custom windows (hide detaches the scope and show reapplies the current host theme), detached
`NbfxTabPane` stages (whose scenes now also receive `NbfxTabPane.stylesheet()`), shell dialogs, and
popups owned by or relevant to those roots; host-owned scenes and unrelated popups stay untouched.
See [chapter 30](30-embedded-shell-and-host-themes.md).

## 18.6 Status bar

`StatusElementRegistry` discovers declarative contributions and `StatusBar` renders the window-level
bar. Ordering uses registration position and id. Live status messages are transient window text;
the target `StatusScope` model for independent area/group/content hosts is not implemented.

## 18.7 Overlays

`ShellRegionKind.OVERLAY` is a visual region managed by the shell region host. It can display
contributions, and the default frame mounts it in a non-pick-on-bounds stack.

This is not the target overlay system. `OverlayHost`, anchor kinds, input modes
(`PASS_THROUGH`/`HUD`/`INTERACTIVE`), persisted overlay state, and `ShellFrame.overlays()` remain
target-only.
