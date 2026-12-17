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
# 16 — Chrome profiles

**Baseline:** `eda7ea7e96`.

| Area | Status |
|---|---|
| Legacy predicate `ShellChromeProfile` and inclusive defaults | **Legacy**, still supported |
| Declarative `ShellProfileSpec`, registry, annotations and neutral profiles | **Implemented** |
| Pure explicit → hint → product default → policy fallback → neutral resolver | **Implemented** |
| Main-window publication, decoration and profile-aware action reads | **Implemented** |
| Product policy discovery through `Product`/`ChromeProfilePolicyProvider` | **Implemented** for MAIN and secondary windows |
| Optional `WindowState.profileId` persistence and restored MAIN selection | **Implemented** |
| Secondary FLOATING/CUSTOM profile selection, decoration and detached bars | **Implemented** |
| `WindowOptions.closePolicy` values and persistence for floating/custom stages | **Implemented**; lifecycle is covered in [chapter 12](12-floating-and-redocking.md) and [chapter 13](13-main-custom-and-multiwindow-handles.md) |
| Full per-window declarative `ShellFrame`/region composition | **Target only** |

Related chapters: [frame contract](14-shell-provider-and-frame-contract.md),
[region/profile intersection](15-shell-regions-and-contributions.md),
[action filtering](17-actions-menus-toolbars-and-ribbons.md), and
[window state](07-window-state-and-persistence.md).

## 16.1 Two profile models share one interface

### Legacy predicate profile

```java
public interface ShellChromeProfile {
    ShellChromeProfile ALL = ...;
    boolean includeMenu(String menuId);
    boolean includeMenuItem(String menuId, String itemId);
    boolean includeToolBar(String toolBarId);

    default boolean includeToolBarItem(String toolBarId, String itemId) { return true; }
    default boolean movableToolBars() { return true; }
    default boolean useSystemMenuBar() { return true; }
    default String id() { return "main"; }
    default boolean includeRegion(ShellRegionId regionId) { return true; }

    static ShellChromeProfile all() { return ALL; }
}
```

The first three methods are abstract. Every added default is inclusive, so existing implementations
remain source-compatible. `ALL` includes every registered menu, item, toolbar and region and reports
its stable id as `"all"` (`ShellChromeProfile.ALL.id().equals("all")`). The literal profile query
`"all"` is accepted as an all-profiles wildcard by `ActionLayerReader`, `ShellRegionRegistry.forProfile`,
and `ShellContributionRegistry.discover/load`, so restricted action refs/regions/contributions are
still included when the selected profile id is `"all"`. A legacy profile that wants declarative
filtering under its own identity should override `id()` with a stable, nonblank atomic token; the
interface itself does not validate a custom implementation's return value.

Legacy predicates still affect menu/toolbar builders directly. Declarative profile metadata adds a
second filter based on the selected profile id.

### Declarative profile

```java
public record ShellProfileSpec(
        String id,
        WindowKind windowKind,
        Set<ShellRegionId> regions,
        WindowDecoration decoration,
        boolean systemMenuBar) implements ShellChromeProfile {}
```

- `id` is required and must be a nonblank atomic token; dotted ids inside a longer token (`acme.a`, `product.main`) are valid.
- `windowKind` and `decoration` are optional (`null` when absent).
- `regions` is defensively copied; empty means no additional region restriction. Region ids are `ShellRegionId` values: built-ins accept short/canonical case-insensitive forms; product ids use `namespace:name` where each part matches `[A-Za-z0-9][A-Za-z0-9._-]*`, so dotted product names (`acme:panel.main`) are valid.
- `includeMenu`, `includeMenuItem` and `includeToolBar` always return `true`.
- `includeToolBarItem` inherits `true`; `movableToolBars()` inherits `true`.
- `useSystemMenuBar()` returns the record's boolean value.

`ShellProfileSpec.windowKind()` is metadata. The resolver does **not** scan profiles by `windowKind`;
it uses an explicit product policy map or its fixed neutral fallback map.

## 16.2 Declarative profile schema and registry

```java
@ShellProfileRegistration(
        id = "product:main",
        windowKind = "MAIN",
        regions = {"BRAND", "MENUBAR", "TOOLBAR", "DOCK", "STATUS"},
        decoration = "NATIVE",
        systemMenuBar = true)
```

The annotation is source-retained and repeatable through `@ShellProfileRegistrations`. Defaults are:
empty/absent `windowKind`, empty `regions`, empty/absent `decoration`, and `systemMenuBar = true`.
The processor canonicalizes region ids, uppercases valid enum values and writes:

```text
NbFx/ShellProfiles/<id>/
  windowKind      = "MAIN"          # optional string
  regions         = "nbfx:brand,..." # optional comma-separated string
  decoration      = "NATIVE"        # optional string
  systemMenuBar   = true            # boolean
```

Annotation and profile-folder ids use the shared atomic-token rule: nonblank with no whitespace,
comma or ISO control characters. The annotation processor additionally rejects `/`, `\`, and the exact
ids `.` and `..` to keep folder names file-safe. Dots inside a longer id (for example `acme.a`,
`acme.b`, `product.main`) are accepted, as are other punctuation tokens allowed by the layer folder
name; `ShellProfileRegistry` reads the folder name with the same atomic-token rule. Duplicate ids
within one compilation are errors. Across modules, normal layer merging applies; the resolver rejects
duplicate ids in the discovered list rather than choosing one silently.

```java
public final class ShellProfileRegistry {
    public static List<ShellProfileSpec> discover();
    public static Optional<ShellProfileSpec> find(String id);
}
```

Discovery behavior:

- only direct folders below `NbFx/ShellProfiles` are profiles;
- the folder name is the profile id; there is no separate `id` attribute;
- valid profiles are returned in stable-id order;
- `windowKind` accepts `MAIN`, `FLOATING`, `CUSTOM` case-insensitively;
- `decoration` accepts `NATIVE`, `UNDECORATED` case-insensitively;
- `regions` accepts comma/whitespace-separated built-in short/canonical or namespaced ids;
- absent `regions` means no restriction; absent `systemMenuBar` means `true`;
- absent `windowKind`/`decoration` means `null`;
- wrong-typed attributes, invalid enum values, invalid region ids and invalid profile tokens make only
  that folder malformed; it is logged and skipped;
- `find(null)` or `find("")`/blank returns `Optional.empty()`;
- a missing profiles folder yields an empty list.

The registry itself does not select a profile or instantiate profile classes.

## 16.3 Neutral profiles

The platform generates exactly these neutral profiles:

| Id | `windowKind` | Region allow-list | Decoration | System menu bar |
|---|---|---|---|---|
| `main` | `MAIN` | BRAND, MENUBAR, TOOLBAR, DOCK, STATUS, OVERLAY | `NATIVE` | `true` |
| `floating-editor` | `FLOATING` | TOOLBAR, DOCK, STATUS, OVERLAY | `NATIVE` | `true` |
| `floating-tool` | `FLOATING` | TOOLBAR, DOCK, STATUS, OVERLAY | `NATIVE` | `false` |
| `presentation` | `CUSTOM` | DOCK, OVERLAY | `UNDECORATED` | `false` |

The neutral region declarations themselves have empty profile sets, so product-defined profiles can
reuse them. Neutral profiles narrow those reusable slots. `floating-tool` exists as metadata but is
not the resolver's neutral fallback for `FLOATING`; that fallback is `floating-editor`. Both
`floating-editor` and `main` use the native system menu bar (`systemMenuBar=true`); `floating-tool`
and `presentation` keep `false`.

All declarative profiles inherit `movableToolBars() == true`. The detached IDE window uses a separate
legacy predicate profile that disables drag handles; see
[chapter 17](17-actions-menus-toolbars-and-ribbons.md).

## 16.4 Product policy and provider

```java
public record ChromeProfilePolicy(
        String id,
        Map<WindowKind, String> defaultProfiles,
        String fallbackProfile) {
    // id/fallback are required atomic tokens; map is defensively copied;
    // every supplied key/value is nonnull and every profile value is an atomic token.
}

@FunctionalInterface
public interface ChromeProfilePolicyProvider {
    ChromeProfilePolicy policy();

    static Optional<ChromeProfilePolicy> resolve(String policyId, Lookup lookup);
}
```

A product registers one public no-argument provider, normally with
`@ServiceProvider(service = ChromeProfilePolicyProvider.class)`. `Product.chromeProfilePolicyId()`
carries the stable policy id; it does not carry a live policy or shell object.

`ChromeProfilePolicyProvider.resolve` rules:

1. `policyId` must be a nonblank atomic token; `lookup` must be nonnull.
2. Every provider is inspected. A null provider or a provider returning null policy is an
   `IllegalStateException`, even if that provider would not match the requested id.
3. Valid providers whose policy id does not match are ignored.
4. Zero matching providers returns `Optional.empty()`.
5. More than one matching provider throws `IllegalStateException`; priority/superseding is unsupported.

### Product presence at startup and secondary-window creation

`ShellApplication.selectMainProfile` permits a neutral application with **zero** `ProductProvider`
services. If a product is present:

- more than one `ProductProvider` fails with `IllegalStateException`;
- exactly one is resolved with `ProductProvider.resolve`, which also rejects a null product;
- the product's `chromeProfilePolicyId` must resolve to exactly one matching policy provider;
- a missing matching policy fails startup rather than silently using neutral defaults.

The same `WindowChromeProfiles.productPolicy` adapter is used when resolving a secondary
FLOATING/CUSTOM window, so a present product must supply a valid policy there too. Policy resolution
happens before explicit/hint precedence is evaluated. Therefore an explicit profile does not bypass a
missing or duplicate product policy. Calling `ProductProvider.resolve(Lookup.EMPTY)` directly still
fails because that API requires exactly one product; it is the shell's optional-product runtime logic
that permits zero.

`Product.shellId()`, `layoutId()`, `themePolicyId()`, icons and style are not used to select the
`ShellProvider` in this baseline.

## 16.5 Selection precedence and decoration

```java
public static ShellProfileSelection resolve(
        WindowOptions options, ShellProfileHint hint,
        ChromeProfilePolicy policy, List<ShellProfileSpec> profiles);

public static ShellProfileSelection resolve(
        WindowKind kind, ShellProfileHint hint,
        ChromeProfilePolicy policy, List<ShellProfileSpec> profiles);

public static ShellProfileSelection resolve(
        WindowKind kind, ShellChromeProfile explicitProfile,
        ShellProfileHint hint, ChromeProfilePolicy policy,
        List<ShellProfileSpec> profiles);
```

`ShellProfileHint` is `record ShellProfileHint(String profileId)` and requires an atomic token.
`ShellProfileSelection` is `record ShellProfileSelection(ShellChromeProfile profile,
WindowDecoration decoration)` with both components nonnull.

```mermaid
flowchart TD
    A[Build declared profile map; reject duplicate ids] --> B{Explicit profile object?}
    B -->|yes| S[Select explicit object; declaration not required]
    B -->|no| C{Hint id resolves?}
    C -->|yes| H[Select hinted profile]
    C -->|no/absent| D{Policy default for WindowKind resolves?}
    D -->|yes| P[Select product default]
    D -->|no/absent| E{Policy fallback resolves?}
    E -->|yes| F[Select policy fallback]
    E -->|no/absent| G{Neutral fallback exists?}
    G -->|yes| N[Select main / floating-editor / presentation]
    G -->|no| X[IllegalStateException]
    S --> Z[Resolve decoration]
    H --> Z
    P --> Z
    F --> Z
    N --> Z
    Z --> O{WindowOptions decoration override?}
    O -->|yes| D1[Use override]
    O -->|no| D2{Selected ShellProfileSpec has decoration?}
    D2 -->|yes| D3[Use profile decoration]
    D2 -->|no| D4[Use NATIVE]
```

The neutral fallback map is:

```text
MAIN     -> main
FLOATING -> floating-editor
CUSTOM   -> presentation
```

Unknown hint ids, unknown product-default ids and unknown policy-fallback ids fall through to the
next source. An explicit profile object is authoritative and need not appear in the layer. Duplicate
ids in the supplied declared list are rejected before selection. A missing neutral fallback fails only
when selection reaches that fallback.

MAIN startup inserts the **restored** persisted profile as an explicit selection only after an
explicit startup profile and a declared startup hint have failed to win, and before product policy.
A malformed restored profile token is rejected/logged by `ViewStateStore` and treated as absent;
well-formed unknown/undeclared restored ids fall through selection silently. Secondary FLOATING/CUSTOM
windows call the same pure resolver with the live `WindowOptions`; their explicit `options.profile()`
is authoritative, then the content lookup's `ShellProfileHint`, then product policy default/fallback,
then the neutral map.
For restored custom windows, the live `WindowOptions` come from the provider's current options, not
from the persisted custom sidecar/session profile.

`WindowOptions.builder(WindowKind)` can build the same options record fluently (defaults: 900×650,
resizable=true, modal=false, rememberBounds=false, closePolicy=CLOSE_CONTENT, null profile/title/icon/
owner/decoration); `build()` applies the same dimensions/kind/policy validation. The 11-argument
compatibility constructor and builder both default to `CLOSE_CONTENT`.

Decoration precedence is:

1. explicit `WindowOptions.decoration()`;
2. selected `ShellProfileSpec.decoration()`;
3. `NATIVE` (including legacy predicate profiles).

For secondary windows, the resolved decoration is written back into the effective `WindowOptions`
used for stage configuration and `WindowState.profileId()` reports the selected effective id.

### `WindowOptions`

```java
public enum WindowClosePolicy {
    HIDE, REDOCK, CLOSE_CONTENT
}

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

    // Source-compatible 11-argument constructor:
    public WindowOptions(WindowKind kind, ShellChromeProfile profile, String title,
            ResourceRef icon, Window owner, boolean modal, double width, double height,
            boolean resizable, boolean rememberBounds, WindowDecoration decoration) {
        this(kind, profile, title, icon, owner, modal, width, height, resizable,
                rememberBounds, decoration, WindowClosePolicy.CLOSE_CONTENT);
    }
}
```

`kind` and `closePolicy` are nonnull; a null policy throws `NullPointerException`. Width/height must be
finite and strictly positive. The compatibility constructor defaults to `CLOSE_CONTENT`, not the
target's floating `REDOCK` default. `closePolicy` controls stage close behavior, not chrome selection;
it is persisted for floating/custom windows in the session and sidecars (custom `REDOCK` is sanitized
out because custom windows cannot redock content).

For `DockPlacement.FLOAT`, `DefaultWindowManager` creates the 11-argument options:

```java
new WindowOptions(WindowKind.FLOATING, null, null, null, null,
        false, 600, 400, true, false, null,
        WindowClosePolicy.CLOSE_CONTENT);
```

Those raw defaults are then run through `WindowChromeProfiles.effective`, so the stored handle receives
the resolved floating profile and decoration while keeping the `CLOSE_CONTENT` close policy. Re-floating
an already floating pane activates the existing handle without re-resolving the profile, restyling it,
or adding an undo edit.

## 16.6 Region/profile intersection

There are two independent filters:

```mermaid
flowchart LR
    R[All declared regions] --> A[ShellRegionRegistry.forProfile selected.id]
    A --> B[Drop regions whose nonempty profiles exclude selected.id]
    B --> C[DefaultShellRegionHost.regions profile]
    C --> D[Drop regions rejected by profile.includeRegion id]
    D --> E[Effective region list in position/id order]
```

- A null/blank registry query **or the literal query `"all"`** means all profiles in
  `ShellRegionRegistry.forProfile` and `ShellContributionRegistry.discover/load`, but the runtime host
  requires an actual profile object.
- Empty region/contribution profile metadata means all profiles.
- Nonempty region/contribution profile ids match exact, case-sensitive atomic tokens.
- Empty `ShellProfileSpec.regions()` means all profile-applicable regions.
- A nonempty spec allow-list intersects with, rather than replaces, region metadata.
- Legacy `includeRegion` defaults to `true`; a legacy profile can override it; `ShellChromeProfile.ALL`
  has id `"all"` and includes all.
- DOCK remains runtime-owned but must survive both filters for the main frame to start.

## 16.7 MAIN startup and secondary-window application

### 16.7.1 MAIN: restored profile before frame creation

The declarative default/custom frame path does the following:

1. Read `ViewStateStore.loadProfileId()` narrowly **before** profile publication, decoration, and
   `ShellProvider`/frame creation. Malformed persisted tokens are ignored without discarding the rest
   of the state.
2. Resolve at most one explicit `ShellChromeProfile` and at most one `ShellProfileHint` from the
   startup shell lookup. More than one of either type fails. Having one of each is allowed; explicit
   wins.
3. Resolve optional product/policy as described above.
4. Choose the restored declared profile only when no explicit profile and no valid declared hint won.
   The pure resolver then applies: explicit/restored → hint → product default → policy fallback →
   neutral `main`.
5. Save `selection.profile().id()` as the main shell's `profileId`.
6. Apply `selection.decoration()` to the stage before it is shown.
7. Publish the selected profile in the frame lookup before creating the runtime host or calling the
   provider.
8. Construct the host, publish it and the shared toolbar container, then create the frame.
9. Build menu/toolbar content with `ActionLayerReader.readForProfile(..., profile.id())` plus legacy
   predicates.
10. Merge the selected profile id into `ActionContextMetadata` for direct shell-region action refs.

`NATIVE` maps to `StageStyle.DECORATED`; `UNDECORATED` maps to `StageStyle.UNDECORATED`. The helper
calls `Stage.initStyle` only when the current style differs. JavaFX requires this before the stage is
shown. Because the restored id is read before frame creation, a persisted MAIN profile no longer
causes a decorated/undecorated flash or a post-creation style change.

### 16.7.2 FLOATING/CUSTOM: resolve once before show

`WindowChromeProfiles.effective(options, contentLookup, serviceLookup)` is the shared runtime adapter
for non-MAIN windows:

1. Reject null options.
2. Find at most one `ShellProfileHint` in the content lookup; more than one fails.
3. Resolve the optional product policy from the service lookup.
4. Call `ShellProfileResolver.resolve(options, hint, policy, ShellProfileRegistry.discover())`.
5. Return a new `WindowOptions` with the selected profile, resolved decoration, and the original
   title/icon/owner/modal/size/resizable/rememberBounds/closePolicy.

The window manager calls this **once**, before detaching/mutating anything and before `Stage.show()`:

- `floatContent` uses the content's lookup;
- `floatGroup` uses the selected tab's content lookup;
- `createCustomWindow` uses `WindowContent.lookup()`;
- `restoreCustomWindows` merges only geometry/visibility/rememberBounds from custom descriptors/session, builds `WindowOptions` from the provider's **current** options, and resolves the effective profile/decoration from that profile plus the restored content's lookup and shell services.

Neutral defaults are `floating-editor` + `NATIVE` (+ `systemMenuBar=true`) for FLOATING and
`presentation` + `UNDECORATED` for CUSTOM. Explicit profile/decoration and content hints retain
documented precedence. The effective profile is retained in `FloatingWindow`/`CustomWindow` state and
passed to detached bars.

Persistence differs by window kind:

- **Floating/detached:** the detached-pane sidecar stores the effective floating profile, decoration,
  close policy, resizability/visibility and redock anchor; session schema 2 safe options override the
  sidecar. Session restore resolves the effective profile before showing the stage.
- **Custom:** the custom sidecar writes only live state (visibility, bounds, rememberBounds, opaque
  payload/layout); its compatibility presentation fields are not written and are ignored on read. Old
  6/12/13-field descriptors are still parsed, but session/sidecar profile/title/decoration/closePolicy/
  resizable values do not override the provider's current options. Future `vN` custom descriptors are
  preserved across saves without being applied.

Already-floating calls do not re-resolve or restyle the stage. Custom restore's provider-current
presentation rule is detailed in [chapter 13](13-main-custom-and-multiwindow-handles.md#137-custom-window-persistence-and-provider-restoration).

### 16.7.3 Secondary-window limits

Secondary windows now get profile selection, decoration and detached bars, but still not a complete
per-window declarative shell:

- `FloatingWindow`/`CustomWindow` do not instantiate a per-window `ShellFrame`;
- no per-window `ShellRegionHost` or DOCK region is mounted for them;
- custom windows have no detached bars path;
- the IDE's detached chrome intersects the selected profile with its legacy reduced surface, so its
  stable id is the selected floating/product id rather than `main`; when no selected profile is
  supplied it falls back to `ShellChromeProfile.ALL` with id `"all"` (which is also a wildcard for
  action-ref profile filtering, while the reduced legacy menu/toolbar surface still applies);
- custom sidecar/session presentation is not applied; the provider's current options own profile,
  title, decoration, close policy and resizability (detached/floating sidecar/session options still
  apply);
- `WindowOptions.rememberBounds` remains ignored for floating windows (implemented for custom
  windows);
- MAIN close does not cascade to owned windows.

Thus the resolver's multi-kind API and runtime profile application are **Implemented**, while full
per-window declarative frame composition is **Target only**.

## 16.8 Action filtering by profile

The selected profile id affects action placement independently of command enablement:

- menu and toolbar builders use `ActionLayerReader.readForProfile` and then apply legacy
  `includeMenu`/`includeMenuItem`/`includeToolBar`/`includeToolBarItem` predicates;
- direct shell-region refs use `readForContext` with the selected profile merged into
  `ActionContextMetadata`;
- null/blank profile queries mean all profiles;
- the literal query `"all"` is a wildcard meaning all profiles: `ActionLayerReader.readForProfile(folder, "all")` and `readForContext` with `ActionContextMetadata.profileId == "all"` include refs restricted to any profile set, as well as unrestricted refs; the ref's own declared profile set is still retained on `ActionRef`; the same `"all"` wildcard applies to `ShellRegionRegistry.forProfile` and `ShellContributionRegistry.discover/load`;
- nonblank ids other than `"all"` are exact and case-sensitive; dotted profile tokens are allowed;
- an action ref with an empty profile set applies to every profile;
- for `readForContext` consumers (direct shell regions and owned context-menu builds), missing
  MIME/language/context metadata excludes refs restricted on those dimensions; menu/toolbar builders
  use profile-only reads and do not evaluate those dimensions;
- malformed nonblank profile query tokens are rejected (including whitespace/comma/invalid tokens), while malformed layer refs are logged/skipped.

Detached floating windows now build menus/toolbars with the **selected effective profile id** and its
legacy predicates, instead of inheriting `main`. The IDE narrows that selected profile with its
reduced File/Edit/View/Window/Help surface; action refs restricted to `floating-editor` (or a product
floating profile) can therefore match a floating IDE window. Custom windows still have no detached
bars or per-window region host in this baseline.

Command resolution and scoped disposal are separate steps; see
[chapter 17](17-actions-menus-toolbars-and-ribbons.md).

## 16.9 `profileId` persistence and restore

`WindowState` has:

```java
public record WindowState(
        List<AreaState> areas, double x, double y, double width, double height,
        boolean maximized, Map<String, String> viewState, String profileId) {

    public WindowState(List<AreaState> areas, double x, double y, double width, double height,
            boolean maximized, Map<String, String> viewState) {
        this(areas, x, y, width, height, maximized, viewState, null);
    }
}
```

A nonnull `profileId` must be an atomic token; null means not recorded. The older constructor remains
source-compatible and writes no profile.

A persisted nonblank but malformed profile token fails this validation during `ViewStateStore`
sanitization, is logged as a warning, and is treated as absent; a well-formed but unknown/undeclared
id passes validation and falls through profile selection silently to product policy/neutral fallback.

`ViewStateStore` persists the value under the `profile` preference key at
`org/netbeans/modules/nbfx/window`, including inside session schema 2's per-window node:

- saving a nonnull id writes it; saving null removes the key;
- a missing or blank key loads as null (pre-profile format); dotted atomic tokens are valid profile ids;
- `DefaultWindowSystem.merge` keeps a nonnull persisted id, otherwise takes the id from defaults;
- `loadProfileId()` reads the MAIN id narrowly before the frame is created;
- the main shell snapshot and `MainDockWindow.state()` expose the selected id;
- floating/custom snapshots expose the **effective** profile id, not only an explicitly supplied one; a raw already-floating pane adopted with `defaultFloatingOptions()` can report `null` because no effective profile was resolved for it;
- the **detached-pane sidecar** stores the effective floating profile/decoration/close policy/resizability/visibility and session schema 2 overrides the presentation options;
- the **custom sidecar** writes only live state (visibility, bounds, rememberBounds, opaque payload/layout); its compatibility profile/title/decoration/closePolicy/resizable fields parse for old descriptors but are not written or applied. A custom provider's current `WindowOptions` supply the profile and presentation during restore; session schema 2 custom entry contributes only geometry/visibility/rememberBounds.

At MAIN startup, a restored declared id is inserted between a valid startup hint and product policy.
Well-formed unknown/undeclared ids fall through silently without failing; a malformed persisted token
is logged by `ViewStateStore` and treated as absent. This is now a real frame-selection input, not
just a state round-trip. For secondary windows, the id is resolved and applied once before the stage
is shown (except raw unregistered already-floating adoption, whose default options can report `null`).

## 16.10 Examples

### Declarative product profiles

```java
@ShellProfileRegistrations({
    @ShellProfileRegistration(
            id = "product:main", windowKind = "MAIN",
            regions = {"BRAND", "MENUBAR", "TOOLBAR", "DOCK", "STATUS"},
            decoration = "NATIVE", systemMenuBar = true),
    @ShellProfileRegistration(
            id = "product:presentation", windowKind = "CUSTOM",
            regions = {"DOCK", "OVERLAY"},
            decoration = "UNDECORATED", systemMenuBar = false)
})
public final class ProductProfiles {
}
```

If the MAIN allow-list omits DOCK, the default frame cannot start. If it includes a product region,
that region must also pass its own `profiles` metadata.

### Product policy provider

```java
package org.example.product.shell;

import java.util.Map;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicy;
import org.netbeans.api.nbfx.shell.ChromeProfilePolicyProvider;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.openide.util.lookup.ServiceProvider;

@ServiceProvider(service = ChromeProfilePolicyProvider.class)
public final class ProductChromePolicyProvider implements ChromeProfilePolicyProvider {

    private final ChromeProfilePolicy policy = new ChromeProfilePolicy(
            "product:chrome",
            Map.of(
                    WindowKind.MAIN, "product:main",
                    WindowKind.FLOATING, "floating-editor",
                    WindowKind.CUSTOM, "product:presentation"),
            "main");

    public ProductChromePolicyProvider() {
    }

    @Override
    public ChromeProfilePolicy policy() {
        return policy;
    }
}
```

The product descriptor's `chromeProfilePolicyId()` must be `"product:chrome"`. Unknown default/fallback
ids are permitted by the value object but fall through during resolution.

### Legacy predicate profile

```java
ShellChromeProfile compact = new ShellChromeProfile() {
    @Override public boolean includeMenu(String menuId) {
        return !"Help".equals(menuId);
    }
    @Override public boolean includeMenuItem(String menuId, String itemId) {
        return true;
    }
    @Override public boolean includeToolBar(String toolBarId) {
        return !"debug".equals(toolBarId);
    }
    @Override public String id() {
        return "compact";
    }
};
```

This remains a **Legacy** profile. It can be supplied as the one explicit startup profile and can
participate in declarative region/action filtering under id `compact`.

## 16.11 Errors and validation summary

| Condition | Result |
|---|---|
| Null `WindowOptions`, null kind, null `closePolicy`, or null profile list | `NullPointerException` |
| Nonpositive/nonfinite width or height | `IllegalArgumentException` |
| Null element in declared profile list | `NullPointerException` |
| Duplicate declared profile id | `IllegalArgumentException("Duplicate shell profile id: ...")` |
| Neutral fallback needed but absent | `IllegalStateException("No neutral shell profile for ...")` |
| Invalid `ShellProfileSpec.id`, hint id, policy id/value/fallback | `IllegalArgumentException` |
| Dotted profile/region id (`acme.a`, `acme:panel.main`) | Accepted; exact `.`/`..`, slash/backslash in profile annotation ids and whitespace/comma/control characters are rejected |
| Null policy provider or null policy result | `IllegalStateException` |
| Duplicate matching policy providers | `IllegalStateException` |
| Product present but named policy absent | `IllegalStateException` |
| Multiple product providers | `IllegalStateException` |
| Multiple explicit profiles or hints in startup lookup | `IllegalStateException("At most one ... is allowed")` |
| Unknown hint/default/fallback id | Falls through silently; not an error by itself |
| Malformed persisted profile token | Warning logged by `ViewStateStore`; treated as absent |
| Malformed profile folder | Logged and skipped; other profiles still load |
| Main profile filters out all DOCK-kind regions | Default frame fails its exactly-one-DOCK check |
| Invalid `"all"` profile query | Valid wildcard; matches every profile-restricted ref |
| `WindowOptions` builder with null kind/policy or invalid size | `NullPointerException` for null kind/policy; `IllegalArgumentException` for nonfinite/nonpositive size |

## 16.12 Threading and ownership

- Profile records are immutable snapshots and may be shared read-only.
- `ShellProfileResolver` is pure: no global lookup, filesystem or JavaFX window operations.
- `ShellProfileRegistry` reads the configuration filesystem and does not require the JavaFX toolkit,
  but it performs no live subscription/change notification.
- Main profile publication, stage decoration, frame creation and menu/toolbar construction occur on
  the JavaFX Application Thread.
- `WindowState`/preferences persistence is outside the scene graph; see
  [chapter 7](07-window-state-and-persistence.md). Do not mutate stage style after showing.

## 16.13 Current versus target

| Target reference | Baseline |
|---|---|
| Neutral and declarative profiles with region allow-lists | **Implemented.** Neutral `floating-editor` uses `systemMenuBar=true`; dotted profile ids and dotted namespaced region names are accepted. |
| Explicit → hint → product default → policy fallback → neutral precedence | **Implemented** in the pure resolver, MAIN startup (with restored id) and secondary FLOATING/CUSTOM windows. |
| Mandatory named product policy for a present product | **Implemented.** No product uses neutral defaults. |
| Selected profile published before provider/frame creation | **Implemented** for MAIN; secondary windows resolve and apply before show. |
| Native/undecorated applied before showing | **Implemented** for MAIN and for floating/custom stages, including undecorated floating chrome. |
| `WindowClosePolicy` on floating/custom stages | **Implemented.** Custom rejects REDOCK and both floating/custom override `dispose()` to bypass HIDE/REDOCK; MAIN still has no policy cascade. Detached close policy/profile are persisted; custom presentation is provider-current. |
| MAIN/FLOATING/CUSTOM each select different chrome | **Partial.** Each kind selects an effective profile and decoration; floating windows get profile-aware detached bars, but full per-window `ShellFrame`/region composition is target-only. |
| Content/group hints automatically choose floating/custom chrome | **Implemented.** Content lookup hints feed the one-time secondary resolution. |
| Restored `WindowState.profileId` selects the next frame before creation | **Implemented** for MAIN; floating detached options restore through sidecar/session options, while custom restore uses provider current profile (persisted custom profile ignored). |
| Legacy predicate profiles and `ShellChromeProfile.ALL` | **Legacy**, intentionally still valid; `ALL.id()` is `"all"` and `"all"` is an action/region/contribution profile wildcard. |

## 16.14 Sources and tests

### Implementation

- [`ShellChromeProfile`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellChromeProfile.java)
- [`ShellProfileSpec`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileSpec.java)
- [`ShellProfileRegistry`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileRegistry.java)
- [`ShellProfileRegistrationProcessor`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/modules/nbfx/api/shell/processors/ShellProfileRegistrationProcessor.java)
- [`PlatformShellProfiles`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PlatformShellProfiles.java)
- [`ShellProfileHint`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileHint.java)
- [`ChromeProfilePolicy`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicy.java)
- [`ChromeProfilePolicyProvider`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicyProvider.java)
- [`ShellProfileResolver`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileResolver.java)
- [`ShellProfileSelection`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileSelection.java)
- [`WindowOptions`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java)
- [`WindowClosePolicy`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java)
- [`WindowState`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowState.java)
- [`ShellApplication`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java)
- [`DefaultWindowManager`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java)
- [`ViewStateStore`](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/ViewStateStore.java)
- [`DefaultWindowSystem`](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/DefaultWindowSystem.java)
- [`ProductProvider`](../../../nbfx-platform/nbfx.api.product/src/org/netbeans/api/nbfx/product/ProductProvider.java)

### Tests

- [`ShellProfileApiTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileApiTest.java) — immutable specs, `ALL.id() == "all"`, `ALL` inclusive region/action filters, `WindowOptions.builder` parity and dimension validation.
- [`ShellProfileRegistryTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileRegistryTest.java) — profile discovery, dotted profile ids (`acme.a`, `acme.b`), malformed-entry isolation.
- [`ShellProfileResolverTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileResolverTest.java)
- [`ShellProfileRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileRegistrationProcessorTest.java)
- [`ChromeProfilePolicyProviderTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicyProviderTest.java)
- [`ShellProfileSelectionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileSelectionTest.java)
- [`ShellProfileStartupTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileStartupTest.java)
- [`WindowChromeProfilesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfilesTest.java) — explicit/hint/product/neutral effective options, `WindowOptions.builder`, and ambiguity failures.
- [`WindowChromeRuntimeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeRuntimeTest.java) — one-time float resolution, undo/redo retention, detached bars, mixed groups, custom windows, failure before mutation.
- [`NbfxTabPaneFloatTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPaneFloatTest.java) — detached bars receive the profile before configuration/show.
- [`SessionRestorerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java) — restored detached options/session overrides; custom provider current options win over sidecar/session presentation.
- [`CustomWindowTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java) — restored custom window uses provider current title/profile/close policy and geometry/visibility from persistence.
- [`CustomWindowStateTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java) — custom descriptor writes live state only (profile/title/decoration/close policy/resizability not persisted or applied), legacy/future descriptor preservation, session merge only geometry/visibility/rememberBounds.
- [`DefaultShellRegionHostTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHostTest.java) — runtime host (renamed `DefaultShellRegionHost`) region/profile dispatch and lifecycle.
- [`DetachedBarsTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/DetachedBarsTest.java) — detached IDE chrome intersection/profile filtering and legacy surface.
- [`ActionLayerReaderTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/ActionLayerReaderTest.java) — `"all"` profile wildcard and malformed-query rejection.
- [`PlatformShellProfiles`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/PlatformShellProfiles.java) — neutral profiles including `floating-editor` `systemMenuBar=true`.
- [`ShellTokens`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellTokens.java), [`ShellIds`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellIds.java) — atomic-token and namespaced dotted-id validation.
- [`FxWindowSystemTest`](../../../nbfx-platform/nbfx.platform.workspace/test/unit/src/org/netbeans/modules/nbfx/platform/workspace/FxWindowSystemTest.java)
- [`DockWindowContractTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockWindowContractTest.java) — 11-argument `WindowOptions` defaults to `CLOSE_CONTENT`; null close policy is rejected.

Continue with [chapter 17 — actions, menus, toolbars, and ribbons](17-actions-menus-toolbars-and-ribbons.md).
