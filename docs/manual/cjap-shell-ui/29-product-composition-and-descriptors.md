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
# 29. Product composition and descriptors

**Baseline:** `6d8f3767df` (`main`).

This chapter covers two related but deliberately separated layers:

1. **Runtime product composition** in `platform.shell`, where an optional `Product` selects and
   describes the standalone shell; and
2. **Build-time product tooling** in `platform.product`, which validates `product.yaml`, describes
   product-family variants, plans cluster/kit selections, and generates a `ProductProvider` source.

The runtime shell never loads YAML or SnakeYAML. `AppShellConformanceTest` proves that the product
tooling and SnakeYAML classes are absent from the shell runtime path.

## 29.1 Runtime composition

### 29.1.1 Product presence and lookup

`ProductComposition.resolve(Lookup)` applies these rules:

| Providers found | Result |
|---|---|
| Zero | `Optional.empty()` — neutral platform shell remains valid |
| One | `ProductProvider.resolve(lookup)`; a null product fails |
| More than one | `IllegalStateException` naming the provider count |

`ProductProvider.resolve()` itself still requires exactly one provider; the shell special-cases zero
for the neutral path. There is no priority, superseding, or provider-by-class-name selection.

The resolved `Product` is published in the shell lookup and exposed through:

```java
// api.shell, since 1.30
ShellContext.product(); // Product, or null in a neutral shell
```

Publication happens after `prepare()` and before layout resolution, profile selection, region/frame
creation, and `ShellProvider.create(...)`.

### 29.1.2 What the product controls

| Product element | Runtime effect |
|---|---|
| `identity().name()` | Base stage title when a product is present |
| `icons().windowIcons()` | Stage icons; resolved through the owning module loader |
| `style().stylesheets()` | Appended to the main scene after theme attachment |
| `style().rootStyleClasses()` | Added to the shell root; blank tokens skipped |
| `themePolicyId()` | Resolves exactly one `ThemePolicyProvider`; configures `ThemeManager` before frame creation |
| `layoutId()` | Selects a `LayoutSpec` in `LayoutRegistry`; missing/invalid falls back as below |
| `chromeProfilePolicyId()` | Selects the main chrome profile policy |
| `shellId()` | Carried metadata; it does not currently select a `ShellProvider` |

Still carried but not applied by the standalone runtime at this baseline: `aboutLogo`, `AboutInfo`
contents beyond metadata exposure, `tokenResources`, `installerIcons`, `associations`, and the
remaining identity fields. Behavioural branding hooks such as live title, minimum window size,
empty-editor text, and branding disposal remain in `ShellBranding`.

Missing product resources (stylesheet, icon, or module) are logged and skipped; they do not abort
startup. Missing a required product *service* (theme or chrome policy provider) does abort startup
before the frame is shown.

### 29.1.3 Product and branding precedence

```mermaid
flowchart TD
    P[Product resolved] --> S[Product static identity: title, icons, styles, root classes]
    B[ShellBranding available] --> L[Branding behavioural hooks: live title, min size, empty text]
    S --> R[Effective shell appearance]
    L --> R
    B -.->|without Product| S2[Branding also supplies static identity]
    S2 --> R
```

With a product, product metadata owns static identity. `ShellBranding` still supplies its optional
behavioural hooks and `titleProperty()`: a later non-null live value overrides the base title; a
subsequent null restores the base. The initial observable value is not applied as a startup
override.

### 29.1.4 Product layout selection

`WindowCompositionResolver` resolves the first-run composition in this order:

1. Product present: `LayoutRegistry.find(product.layoutId())`.
2. Missing product layout: log a warning and try the neutral `LayoutRegistry.find("default")`.
3. No product: select neutral `default`.
4. If a `LayoutSpec` is selected, convert it with `LayoutComposition.compose(spec, paneRegistry)`.
5. If composition throws at runtime, log and fall back to the legacy `WindowLayoutRegistry` tree
   and legacy view-area weights.
6. No legacy tree means a `null` tree, which the runtime handles as an empty starting composition.

The neutral layout is registered by `PlatformLayout` as a real `@LayoutRegistration(id = "default")`:
areas `nbfx:explorer` (side/start, weight 0.3, empty policy hide) and `nbfx:editor` (main/center,
weight 1.0, keep), with persistent explorer/editor groups and an explicit 0.3 divider. The old
`PlatformWindowLayout` `WindowLayoutRegistration` remains only as a compatibility fallback.

### 29.1.5 `LayoutComposition` matching

`LayoutComposition` creates one permanent `WindowPane` per declared layout area, maps declared panes
one-to-one to areas in deterministic order, synthesizes missing panes, and turns the `LayoutNode`
tree into `WindowComposition` and `DockTree`.

Important rules:

- Editor-requiring areas (`ViewAreaKind.MAIN`, or an area with an editor group) only match
  `PaneKind.EDITOR` panes; other areas only match `PaneKind.VIEW` panes.
- Explicit match rank prefers full area id, then pane id / short area name, then a hosted-area
  alias such as `explorer` for `nbfx:explorer`.
- Fallback matches `MAIN` areas to editor/main panes, `SIDE` to explorer panes, and `BOTTOM` to
  output panes.
- Unmatched areas get generated uppercase ids such as `PRODUCT_RIGHT`, disambiguated with `_2`,
  `_3`, and preserve kind/order/capabilities.
- The first group of an area becomes `DockTree.primary`; later groups and `Slot`s start as docked
  placeholders. Empty additional placeholders are removed by `completeStartupLayout()`.
- Missing groups/areas, an editor requirement that cannot map to `MAIN`, and unsupported layout nodes
  fail composition and trigger the documented legacy fallback.

The composed `WindowComposition` now carries a `layoutRoles` map. `DockRoles` maps between the
logical `api.layout.PaneRole` used by docking policies and the legacy runtime `api.shell.PaneRole`.

## 29.2 Build-time product descriptors

### 29.2.1 Module boundary

`platform.product` is T0 build tooling. It publishes no runtime API and is not a dependency of
`platform.shell`. Product modules depend on `api.product` and `api.resources` only.

The main classes are internal:

- `ProductDescriptor` / `ProductDescriptorLoader` — strict schema-1 YAML reader;
- `ProductFamily` / `ProductVariant` — variant and cluster/kit selection metadata;
- `ProductProviderGenerator` — generates a public no-arg `ProductProvider`;
- `ProductDescriptorTool` — `validate`, `generate`, and `plan` CLI.

### 29.2.2 `product.yaml` schema

Required top-level fields:

```yaml
schema: 1
id: org.example.notes
name: Notes
version: "1.0"
defaults:
  theme: light
  layout: example.default
  shell: shell.default
  chromeProfile: example.chrome
```

Optional sections: `style`, `icons`, `about`, `associations`, and `family` with `variants`.
Validation is strict:

- unknown or duplicate keys fail with source and key path;
- `schema` must be the supported integer version;
- `id` must match the owning NetBeans module code-name base;
- `version` is a string and may need quoting so YAML does not turn it into a number;
- `style.rootStyleClasses` entries are single CSS class tokens;
- variant objects select one family plus non-empty `clusters` and optional `kits`;
- a variant can override product fields; replaced sections are whole replacements, not deep merges;
- duplicate variant ids and malformed cluster/kit lists fail.

### 29.2.3 Variant and generator flow

```mermaid
flowchart LR
    Y[product.yaml] --> L[ProductDescriptorLoader]
    L --> D[ProductDescriptor + variants]
    D --> V[validate]
    D --> P[plan --variant]
    D --> G[ProductProviderGenerator]
    G --> S[Generated @ServiceProvider ProductProvider.java]
    S --> M[NBM product module]
    M -.->|runtime| R[ProductProvider service]
    R --> C[ProductComposition in shell]
```

Generated code imports only `api.product`, `api.resources`, and the lookup annotation API; it does
not reference `platform.product` or SnakeYAML.

The Ant wrappers require an already-built distribution:

```text
ant product-validate -Dproduct.descriptor=path/product.yaml
ant product-generate -Dproduct.descriptor=path/product.yaml \
    -Dproduct.output=... -Dproduct.package=... -Dproduct.class=...
```

`ProductDescriptorTool plan` exists in the CLI but is not an Ant target at this baseline.

## 29.3 Runtime examples

### Neutral shell

Do not register a `ProductProvider`. The shell runs with neutral title, neutral chrome policy, and
the neutral `PlatformLayout`.

### Product-backed shell

Register exactly one public `ProductProvider` and exactly one matching
`ChromeProfilePolicyProvider` and `ThemePolicyProvider`. The provider's layout id must resolve in
`LayoutRegistry` to use a product layout; otherwise startup logs the fallback and uses the neutral
`default` layout.

## 29.4 Tests and failure map

Key tests:

- [`ProductCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ProductCompositionTest.java)
- [`ShellProductCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProductCompositionTest.java)
- [`ShellProductBrandingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProductBrandingTest.java)
- [`LayoutCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/LayoutCompositionTest.java)
- [`WindowCompositionResolverTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowCompositionResolverTest.java)
- `ProductDescriptorLoaderTest`, `ProductVariantDescriptorTest`, and
  `ProductProviderGeneratorTest` under `nbfx.platform.product/test/unit/src`.

| Failure | Result |
|---|---|
| Multiple product providers | Startup error before composition |
| Product provider returns null | Startup error |
| Missing/multiple theme policy provider | Startup error before frame; theme install rolled back |
| Missing chrome policy provider | Startup failure during profile selection |
| Product layout absent | Warning; neutral `default` layout used |
| Product layout composition fails | Warning; legacy tree/weights used |
| Missing product stylesheet/icon/module resource | Logged and skipped |
| Malformed `product.yaml` | Descriptor tool fails with source/key detail |
