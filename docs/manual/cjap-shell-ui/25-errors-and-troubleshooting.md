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
# 25. Errors and troubleshooting

**Baseline:** `08877bb6ad`.
This chapter separates returned reason keys, thrown exceptions, logged-and-skipped metadata, and persistence fallback. Those are different failure contracts.

## 25.1 Diagnosis flow

```mermaid
flowchart TD
    A[Symptom] --> B{Startup, frame, or DOCK failure?}
    B -->|Yes| C[Check ShellProvider count, product/profile lookup,<br/>runtime host identity, exact dock-root mount]
    B -->|No| D{Dock/drop returned a rejection?}
    D -->|Yes| E[Read decision.reasonKey]
    E --> F[Check content registration/tab, target group/area,<br/>placement support, policy order]
    D -->|No| G{Operation threw?}
    G -->|Yes| H[Check FX thread, lifecycle phase,<br/>window kind/ownership/root attachment]
    G -->|No| I{State or chrome missing after restart?}
    I -->|Yes| J[Separate ViewStateStore schema 2/session,<br/>AppState/SessionRestorer sidecars, ContentStateStore,<br/>and layer-default sources]
    I -->|No| K[Inspect logger category and malformed layer entry]
    C --> L[Fix declaration/composition; rollback is automatic]
    F --> L
    H --> L
    J --> M[Reset only the owning store;<br/>do not assume resetLayout clears all session state]
    K --> M
```

There is no baseline public `DiagnosticsService`. Diagnostics are Java `java.util.logging` records, returned reason keys, layer paths, test XML, and the read-only `ant api-audit` report.

## 25.2 Docking reason keys

### Runtime-emitted keys

| Key | Emitted when | Typical check |
|---|---|---|
| `dock.request.invalid` | `canDock(null)`, null content, or null redock request | Construct a valid `DockRequest`; content/placement/mode are required by the record |
| `dock.content.missing` | Content is not open in `ContentManager`, has no resolvable tab, disappears before `dock`, or a floating pane is empty | Open/register the content and ensure it is a `ViewContent`, `EditorContent`, or `nbfx:view.<id>` tab |
| `dock.target.missing` | Target group/role/pane is absent; relative target is missing/foreign/self; split target is outside the dock area; no dock area exists; redock split target is the window itself; or a redock fallback has no usable destination | Check `groups()`, `primary(role)`, target group membership, and live `DockArea` |
| `dock.target.same` | `redock(window, request)` uses a group placement targeting the floating window's own group | Redock into a different live docked group |
| `dock.source.unrestorable` | `canDock`/`dock` would empty a single-tab source group whose lifecycle cannot be restored (for example an unsupported pane) | Dock the content without emptying that source, or use a restorable group |
| `dock.placement.unsupported` | Placement is `NEW_WINDOW` or otherwise not implemented for the operation, including `FLOAT` during `redock` | Use an implemented placement or `floatContent`/`createCustomWindow` |
| `dock.window.missing` | Redock handle is not a live `FloatingWindow` owned by this manager, or its stage/pane is gone | Use the exact handle from `windows()`; main/custom/foreign/stale handles cannot redock |
| `dock.window.mismatch` | `DockRequest.content` is not a tab in the supplied floating window, or the representative tab is gone | Supply a representative content id that belongs to that floating pane |

### Policy-composition key

| Key | Emitted when |
|---|---|
| `dock.policy.none` | `DockPolicy.anyOf()` is composed with zero policies |

### `DockPolicySpec` / `DockPolicy.fromSpec` keys

| Key | Emitted when |
|---|---|
| `dock.policy.kind` | `acceptedKinds` is nonempty and the resolved content kind is unknown or not accepted |
| `dock.policy.area` | `acceptedAreas` is nonempty, placement is not `FLOAT`/`NEW_WINDOW`, and the target area is unresolved or not in `acceptedAreas` |
| `dock.policy.placement` | The requested placement is not in nonempty `placements` |
| `dock.policy.mode` | The requested transfer mode is not in nonempty `modes` |
| `dock.policy.cross-area` | `allowCrossArea=false`, `sourceGroup` is present, the target area is nonnull, and the resolved source area is nonnull and differs from the target area; an unresolved source group (for example a floating group with no area) is not cross-area |
| `dock.policy.float` | `allowFloat=false` and placement is `FLOAT` or `NEW_WINDOW` |

Evaluation order is kind → area → placement → mode → cross-area → float → allow. Empty predicate sets are unrestricted. The explicit `targetArea` wins; otherwise `targetGroup` is resolved. Unknown content identity resolves to `null` and rejects with `dock.policy.kind` when a kind allow-list exists. An unresolved target area rejects with `dock.policy.area` when `acceptedAreas` is nonempty and the placement is not `FLOAT`/`NEW_WINDOW`; a floating/area-less group therefore fails a non-floating area allow-list, while floating placements skip the area predicate. With `allowCrossArea=false`, a nonnull target area and `sourceGroup` reject with `dock.policy.cross-area` only when the resolved source area is nonnull and differs from the target area; an unresolved source group (for example a floating group with no logical area) is not cross-area and is left to structural validation. A null resolver `Optional` is treated as empty. Structural validation in `WindowManager` remains authoritative for missing identities.

`DockPolicySpec`/`fromSpec` remain pure factories: the platform never synthesizes a spec from runtime content/group metadata. Executable `DockPolicy` services, including a product-registered `DockPolicy.fromSpec`, are already consulted by the manager for `dock`, `move`, `moveGroup`, `attach`, `floatContent`, `floatGroup`, `redock`, and pointer/keyboard drag, pane-move, and float gestures; refusals return a rejection where a result exists, ignore silent void moves, or throw `IllegalArgumentException("Floating is rejected by DockPolicy")` for programmatic float calls. All six contracts live in `org.netbeans.api.nbfx.docking` (`api.docking 1.0`); `WindowManager` imports them from there.

### Policy-supplied keys

`DockPolicy.evaluate` may return any nonblank reason key. The first rejecting policy wins. Keys such as `dock.policy.denied`, `dock.policy.first`, and `dock.policy.second` appear in tests as examples, not as a platform-defined enumeration.

### Important reason-key semantics

- `DockDecision.reject(null/blank)` throws `IllegalArgumentException("a rejected dock needs a reason key")`.
- `DockDecision.allow(...)` normalizes a null reason to `""`.
- `DockResult.accepted(...)` requires a nonnull target group.
- `canDock` first rejects null request/invalid content (`dock.request.invalid`), missing open content (`dock.content.missing`), then structural placement, then consults global `DockPolicy` services in lookup order. The first rejection wins; the last allowance can refine placement, after which structural validation runs again. Emptying a single-tab source that cannot be restored is rejected with `dock.source.unrestorable`.
- A policy can refine an allowed placement. Structural validation runs again after refinement.
- Null policies and null policy decisions are skipped by `DefaultWindowManager`, even though the public policy contract says decisions are nonnull.
- Programmatic `move`, `moveGroup`, `attach`, `floatContent`, and `floatGroup` build `INTO_GROUP`/`FLOAT` `MOVE` requests for policy evaluation; `floatContent`/`floatGroup` throw `IllegalArgumentException("Floating is rejected by DockPolicy")` when refused, and drag-out/float gestures return no window and announce the reason. `redock` evaluates policies for every tab and again for the redock request.
- Refused pointer/programmatic movements call `DropAccessibility.dockRejected` on a pane where available (`Move rejected: <key>.`); reason keys are not automatically localized by `DefaultWindowManager`, so callers present raw keys or their own localization.
- `DockModifier` is not interpreted. A modifier does not change a rejection or implement copy/new-window behavior.

### Role mapping and layout-composition failures

`DockRequest.targetArea`/`DockPolicySpec.acceptedAreas` use logical `org.netbeans.api.nbfx.layout.PaneRole`; runtime panes and `WindowManager.primary(PaneRole)` use legacy `org.netbeans.api.nbfx.shell.PaneRole`. Internal `DockRoles` converts between them against the active `WindowComposition`:

| Situation | Result / diagnostic |
|---|---|
| Layout-backed composition has a `layoutRoles` mapping | `DockRoles.runtimeRole`/`layoutRole` use the mapped pane/area role; neutral layout maps `nbfx:editor` ↔ `MAIN` and `nbfx:explorer` ↔ `SIDE` |
| No layout mapping / legacy composition | runtime `MAIN` ↔ layout `MAIN`, runtime `NAVIGATOR` ↔ layout `SIDE`; layout `CENTER`/`nbfx:editor` → runtime `MAIN`; `nbfx:explorer` → runtime `NAVIGATOR`; other non-null layout roles map to an uppercase sanitized runtime role id when valid, else `null` |
| Unknown/unmapped role produces `null` | No role conversion is invented; structural validation rejects the request with `dock.target.missing` or the operation ignores the unknown role |
| Layout XML/package `#key` missing or invalid | Annotation processor fails compilation with `LayerGenerationException`; runtime `LayoutRegistry` logs `Cannot read layout ...`/`Cannot read layout area ...`/`Cannot read dock group ...` and skips |
| Product layout id absent or malformed | Warning `Product layout '<id>' is not registered; falling back to the neutral layout`; neutral `default` layout is tried |
| Selected layout cannot compose (no areas, editor area without a `MAIN` pane, missing group/area, unsupported node) | Warning `Cannot apply layout <id>; falling back to the declared composition`; `IllegalArgumentException("Layout has no areas: <id>")`, `"Layout area <id> requires an editor pane, but <pane> is not MAIN"`, `"Layout references missing group <id>"`, `"Layout group area has no pane <area>"`, or `"Unsupported layout node <node>"` is logged and the legacy `WindowLayouts` tree/weights are used |
| Legacy fallback tree also missing/malformed | Logged by `WindowLayoutRegistry`; first-run composition uses a `null` tree/empty starting shape and pane defaults |

Sources: [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java), [`DockRoles.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DockRoles.java), [`LayoutComposition.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/LayoutComposition.java), [`WindowCompositionResolver.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowCompositionResolver.java), [`DockDecision.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockDecision.java), [`DockPolicy.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockPolicy.java), [`DockPolicySpec.java`](../../../nbfx-platform/nbfx.api.docking/src/org/netbeans/api/nbfx/docking/DockPolicySpec.java).

## 25.3 Drop reason keys and announcements

| Key | Origin | Meaning |
|---|---|---|
| `drop.no-handler` | `DropRouter` / tab-pane routing | Within one `resolveDetailed` attempt, used when no handler accepts and no real matching rejection was recorded, including no handlers/targets. Cross-source shell routing may retain an earlier synthetic `drop.no-handler`, masking a later real rejection. |
| `drop.open.failed` | `NbfxTabPane` legacy file-open fallback | Openable files were dropped, but no editor `ContentManager` was available |
| Handler-defined key | `DropHandler.evaluate` | First matching rejection is retained when no handler accepts |

`DropAccessibility` localizes `drop.no-handler` and `drop.open.failed`; other keys are announced verbatim. Accepted drops and legacy file-open success announce acceptance. Navigator-owned targets remain silent. Internal tab drags are bypassed before routing regardless of adapted payload (including title TEXT): `NbfxTabPane.routeExternalDrop` returns no route when `drop.tabDrag()` (or `withinDropTarget()`) before any handler is evaluated, so internal tab drags are never routed or announced.

### Drop failure containment gaps

- `DropRouter` does not catch exceptions from `handler.evaluate`; a throwing handler can abort routing.
- `NbfxTabPane` does not wrap `handler.perform`; acceptance announcement and drop-completed state occur only after it returns.
- The baseline tab-pane route supplies content/group/area targets only. Overlay/window/global routing is available to direct `DropRouter` callers but not wired here.
- There is no external-drop Escape-cancel/restore path equivalent to the target contract.

Sources: [`DropRouter.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DropRouter.java), [`DropAccessibility.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibility.java), [`NbfxTabPane.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java).

## 25.4 WindowSystem phase errors

`DefaultWindowSystem` has phases `IDLE → INIT → LOADED → SHOWN`.

| Call | Illegal state message/rule |
|---|---|
| `init()` twice | `init() already called; phase=<phase>` |
| `load()` before `init()` | `load() requires phase INIT but is IDLE` |
| `show()` before `load()` | `show() requires phase LOADED but is INIT` |
| `show()` after shown | `show() requires phase LOADED but is SHOWN` |
| `save()` before loaded | `save() requires phase LOADED or SHOWN but is <phase>` |
| `resetLayout()` before loaded | `resetLayout() requires phase LOADED or SHOWN but is <phase>` |
| `hide()` in `IDLE`/`INIT` | No-op, not an exception |
| `setSink(null)` | `NullPointerException` from `Objects.requireNonNull` |
| `addWindowSystemListener(null)` | `NullPointerException` |

Additional behavior:

- `setSink` can replace the sink in any phase; the shell calls it before `init`.
- If no sink was set, the system tries global lookup, then a no-op sink.
- `loadCompleted` is not called if applying the state throws; phase remains `INIT`.
- `saveCompleted` is not called if snapshot/store throws; phase is unchanged.
- Listener exceptions propagate because callbacks are not isolated.
- `resetLayout` emits no load/save callbacks.

Source: [`DefaultWindowSystem.java`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java).

## 25.5 Provider, product, theme-policy, and profile errors

| Failure | Exception/message | Consequence |
|---|---|---|
| More than one `ShellProvider` | `IllegalStateException: Exactly one ShellProvider is allowed; found N` | Fails before provider/frame creation |
| Provider returns null | `IllegalStateException: ShellProvider returned null` | Frame rollback |
| Standalone `ThemeManager` service absent | `IllegalStateException: ThemeManager service is required by the shell` | Startup aborts before `prepare`/frame |
| More than one `ProductProvider` in shell composition | `IllegalStateException: Exactly one ProductProvider is allowed; found N` | Startup aborts before theme-policy/frame work |
| `ProductProvider.resolve` with zero/multiple providers | `IllegalStateException: Exactly one ProductProvider is required; found N[: provider classes]` | Direct `resolve` fails; shell composition special-cases zero as neutral |
| Product provider returns null | `IllegalStateException: ProductProvider <class> returned null` | Product resolution fails |
| Null provider in lookup | `IllegalStateException: ProductProvider lookup contains null` (also Chrome/Theme policy providers) | Resolution fails |
| Product theme-policy id has no matching `ThemePolicyProvider` | `IllegalStateException: No ThemePolicyProvider for product policy <id>` | Startup fails; installed theme is disposed/rolled back |
| Multiple/null `ThemePolicyProvider` results | `IllegalStateException: Exactly one ThemePolicyProvider is allowed for <id>; found N` / `ThemePolicyProvider <class> returned null` | Policy resolution fails before frame |
| Invalid `ThemePolicy` | `IllegalArgumentException`: `Unknown default theme '<id>' ...`, `Unknown accent scheme '<accent>' ...`, `Default theme '<id>' has <LIGHT/DARK> color scheme but theme policy '<id>' selects <mode> mode`, `Unknown alternate default theme '<id>' in theme policy '<id>' (available: ...)`, `Alternate default theme '<id>' has <LIGHT/DARK> color scheme but policy '<id>' default theme '<id>' also has <LIGHT/DARK>`; record validation adds `themePolicy.alternateDefaultTheme must differ from themePolicy.defaultTheme` and atomic-id/non-blank errors | `ThemePolicy` construction or `ThemeManager.configure` fails before state mutation |
| Product policy configured while manager uninstalled/off FX | Off-FX `IllegalStateException: ThemeManager UI mutation requires the JavaFX Application Thread`; missing manager as above | No frame created; startup rollback disposes manager |
| Product policy id has no matching `ChromeProfilePolicyProvider` | `IllegalStateException: No ChromeProfilePolicyProvider for product policy <id>` | Main profile selection fails |
| Null policy provider/result | `IllegalStateException: ChromeProfilePolicyProvider lookup contains null` / `ChromeProfilePolicyProvider <class> returned null` | Policy resolution fails |
| Multiple matching Chrome policy providers | `IllegalStateException: Exactly one ChromeProfilePolicyProvider is allowed for <id>; found N` | Policy resolution fails |
| More than one explicit `ShellChromeProfile` | `IllegalStateException: At most one ShellChromeProfile is allowed; found N` | Ambiguous startup lookup fails |
| More than one `ShellProfileHint` | `IllegalStateException: At most one ShellProfileHint is allowed; found N` | Ambiguous startup lookup fails |
| Duplicate declared profile ids | `IllegalArgumentException: Duplicate shell profile id: <id>` | Resolver fails even if another source would be selected |
| Required neutral profile absent | `IllegalStateException: No neutral shell profile for <kind>` | Fallback fails |
| Invalid policy id/lookup | Null/blank policy id or null lookup | `IllegalArgumentException`/`NullPointerException` |
| Product layout id absent | Warning `Product layout '<id>' is not registered; falling back to the neutral layout` | Neutral `default` layout used |
| Product resource module absent/disabled/path missing | Warnings `Module not found for resource <module>/<path>`, `Module is disabled for resource ...`, `Cannot access module class loader for ...`, `Resource not found in module ...` | Resource skipped; startup continues |
| Product window icon cannot load | Warning `Cannot load product window icon <module>/<path>` | Icon skipped; other icons/title remain |
| Missing `product.yaml`/invalid descriptor | Build-time tool exits 1 and prints source/key diagnostic; see [product descriptor tooling errors](#2514-product-descriptor-tooling-errors) | Product module not generated/validated |

`ProductProvider.resolve(Lookup)` itself requires exactly one provider. Shell startup permits zero product providers and uses neutral defaults; it does not call `resolve` in that case. With a product, `ShellApplication` configures `ThemePolicy` before frame creation and rolls back `ThemeManager.dispose()` if policy resolution/configuration fails.

Sources: [`ShellApplication.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java), [`ProductProvider.java`](../../../nbfx-platform/nbfx.api.product/src/org/netbeans/api/nbfx/product/ProductProvider.java), [`ProductComposition.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ProductComposition.java), [`WindowThemePolicy.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowThemePolicy.java), [`ThemePolicyProvider.java`](../../../nbfx-platform/nbfx.api.theme/src/org/netbeans/api/nbfx/theme/ThemePolicyProvider.java), [`ChromeProfilePolicyProvider.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicyProvider.java), [`ShellProfileResolver.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellProfileResolver.java).

## 25.6 Frame, region-host, DOCK, and embedding errors

| Failure | Exception/message | Notes |
|---|---|---|
| Default frame has zero or multiple DOCK regions | `IllegalStateException: Default shell requires exactly one DOCK region; found N` | Counted by kind, not id |
| Custom frame returns wrong host | `IllegalStateException: ShellFrame must use the runtime ShellRegionHost` | Identity comparison |
| Custom frame root is parented | `IllegalStateException: ShellFrame root must be unparented` | Null root throws NPE `ShellFrame root` |
| Runtime dock root not beneath frame root or not host-mounted | `IllegalStateException: ShellFrame did not mount the runtime DOCK root` | Raw attachment is insufficient |
| Frame supplies a different dock root | `IllegalStateException: Dock root does not match the runtime host` | Neutral frame guard |
| Frame sets a second different dock root | `IllegalStateException: Dock root is already mounted` | Same root is a no-op |
| Frame operation after close/off FX thread | `IllegalStateException: Shell frame is closed` or FX-thread message | Close is idempotent on FX thread |
| Duplicate renderer kind | `IllegalArgumentException: Duplicate renderer for <kind>` | Host construction fails |
| Region id already mounted | `IllegalStateException: Shell region already mounted: <id>` | One mount per region id |
| DOCK region but no runtime root | `IllegalStateException: DOCK region requires a runtime dock root` | Structural failure |
| Runtime root already mounted | `IllegalStateException: Runtime dock root is already mounted` | Structural failure |
| Update Node is not mounted for region | `IllegalArgumentException: Node is not mounted for region <id>` | Wrong Node/id |
| Region kind changes during update | `IllegalArgumentException: shell region kind cannot change during update` | Recreate mount instead |
| Region operation off FX thread | `IllegalStateException: Shell region lifecycle requires the JavaFX Application Thread` | Enforced by host |
| Second TOOLBAR region | Renderer throws `IllegalStateException`, but `DefaultShellRegionHost` catches/logs it as `Cannot render shell region <id>`; the wrapper mounts without toolbar renderer output | Neutral renderer limitation; not an escaping exception |
| No primary pane after composition | `IllegalStateException: The shell has no primary pane` | Composition/startup fails and rolls back |
| `ShellEmbeddingProvider` count != 1 | `IllegalStateException: Exactly one ShellEmbeddingProvider is required; found N` | `ShellEmbedding.open` fails before composition |
| Null/missing embedding provider result | `IllegalStateException: ShellEmbeddingProvider lookup contains null` / `ShellEmbeddingProvider returned null` | Open fails |
| Another standalone/embedded runtime active | `IllegalStateException: An active shell runtime is already open` | Only one active runtime per JVM |
| Off-FX `ShellEmbedding.open`/`close` | `IllegalStateException: Shell embedding requires the JavaFX Application Thread` / `Shell embedding close requires the JavaFX Application Thread` | FX guard in embedded implementation |
| `HostTheme` returns no theme property | `IllegalStateException: HostTheme returned no theme property` | Embedded open rolls back and clears active runtime |
| Initial `HostTheme` theme property value is null | `IllegalStateException: HostTheme returned a null theme` | Embedded open rolls back and clears active runtime |
| `HostTheme` present without `ThemeManager` | `IllegalStateException: HostTheme requires a ThemeManager service; none is available` | Embedded open rolls back |
| Host theme changes while embedded scopes are live | Explicit scopes on root, custom/detached windows, shell dialogs, and owned popups update via `ThemeScope.setTheme`; host scene stylesheets/properties are untouched. A later null property value is logged and ignored; see [theme and token failures](#theme-and-token-failures) | Scopes remain open until owner hide/close or embedding close |
| Invalid embedded frame/DOCK/theme startup | Same structural exceptions as standalone plus `IllegalStateException("... requires the JavaFX Application Thread")`; cleanup failures logged | `rollback()` closes frame/region host, unregisters panes/runtime and retains no active embedding |
| Reusing embedding after close | `context()` returns `null`; `close()` is idempotent; `root()` must not be mounted again, and no active runtime slot remains after cleanup | Host owns lifecycle after close |

Startup rollback closes the frame, closes the region host, and closes the shell command resolver. Frame-close failures are logged and contained; resolver-close failures are also logged and contained by `closeShellResolver()`. `regionHost.close()` is not wrapped, however, so a failure there can mask the original startup exception. Embedded `close()` runs the full cleanup sequence (unsubscribe scene/focus, close all host-theme scopes, dispose non-MAIN windows, close content without confirmation, close frame/region host/toolbars, unregister panes, dispose dock runtime, remove only inserted sheets, detach root, clear context, release active runtime) with per-step exceptions logged.

Sources: [`DefaultShellFrame.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellFrame.java), [`DefaultShellRegionHost.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java), [`ShellApplication.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java), [`ShellEmbedding.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellEmbedding.java), [`EmbeddedShell.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EmbeddedShell.java).

## 25.7 Floating and custom-window errors

| Failure | Behavior |
|---|---|
| Float options null | `NullPointerException("options")` |
| Float options kind is not `FLOATING` | `IllegalArgumentException: Floating windows require WindowKind.FLOATING` |
| Float content not docked | `IllegalArgumentException: Content is not docked` |
| Float unknown group | `IllegalArgumentException: Unknown dock group: <id>` |
| Float MAIN pane (group float is supported) | Main-group float moves its tabs into a new floating window and leaves the main pane empty; floating an empty MAIN group throws `IllegalArgumentException: The main pane has no content to float` |
| Float refused by a registered `DockPolicy` | Programmatic `floatContent`/`floatGroup` throw `IllegalArgumentException: Floating is rejected by DockPolicy`; drag/gesture float returns no window and announces the policy reason |
| Float group outside live dock area | `IllegalArgumentException: Dock group is not in the dock area: <id>` |
| Detached pane already has a stage | `IllegalArgumentException: Pane is already in a window` |
| Floating pane has no stage during registration | `IllegalStateException: Floating pane has no stage` |
| Show a closed floating/custom handle | `IllegalStateException: Window is closed` |
| Custom options kind is not `CUSTOM` | `IllegalArgumentException: Custom windows require WindowKind.CUSTOM` |
| Custom options use `REDOCK` | `IllegalArgumentException: Custom windows cannot redock content` |
| Null `closePolicy` in the 12-argument `WindowOptions` constructor | `NullPointerException("closePolicy")`; the 11-argument constructor supplies `CLOSE_CONTENT` |
| Duplicate live custom id | `IllegalArgumentException: Custom window already exists: <id>` |
| Custom root is parented or in a scene | `IllegalArgumentException: Custom window content root is already attached` |
| Custom root null | `NullPointerException("content root")` |
| Close floating handle owned by another manager | `IllegalArgumentException: Window belongs to another manager` |
| Invalid window dimensions | `IllegalArgumentException: window dimensions must be finite and positive` |
| `CustomWindowRestoration` null options/content | `NullPointerException("options")` / `NullPointerException("content")` |
| Restoration options kind is not `CUSTOM` | `IllegalArgumentException: Custom windows require WindowKind.CUSTOM` |
| Restoration options use `REDOCK` | `IllegalArgumentException: Custom windows cannot redock content` |
| No provider supports a persisted custom id | Logged `Skipping custom window <id>: no provider`; startup continues, descriptor retained |
| More than one provider supports an id | Logged `Skipping custom window <id>: ambiguous providers`; startup continues |
| Provider `supports`/discovery throws | Logged `Custom-window provider failed for <id>` or `Cannot discover custom-window providers for <id>` and contained; the affected custom window is unresolved and its descriptor retained |
| Provider `restore` returns null/invalid content or throws | Logged `Cannot restore custom window <id>`; any returned content is closed best-effort (close failure suppressed); descriptor retained |
| Custom content close/save-bounds/dispose fails | Logged `Cannot close content for custom window <id>` / `Cannot save bounds for custom window <id>`; window/descriptor cleanup still completes |
| Custom content `WindowContent.saveState()` throws during capture | Logged `Cannot save custom-window content state for <id>`; last good payload/layout kept |
| Custom descriptor snapshot/read fails | Logged and the stored session is preserved (not treated as empty); `Cannot read custom-window session` / `Cannot read custom-window descriptors; preserving session` |
| Persisted custom session entry is invalid | Logged `Ignoring invalid session entry for <id>`; the stored sidecar state is used |
| Persisted custom close policy is `REDOCK` | Ignored/cleared in favor of the provider's current close policy; custom windows cannot redock |

Custom restore ownership is **provider-first for presentation**: the provider's current `WindowOptions` own profile, title, decoration, close policy, resizability, icon, owner, and modality. The persisted session entry supplies visibility and geometry (when remembered bounds allow; non-finite/non-positive geometry falls back), and the sidecar supplies the content payload/layout. A pre-options session entry keeps the sidecar visibility. A missing session entry keeps the sidecar state. `rememberBounds=false` is not overridden by a session entry. An **explicit** `createCustomWindow` is always visible (even with stored `visible=false`); only automatic restore preserves hidden visibility.

`hide()` keeps a handle live. Close behavior is policy-dependent:

- `HIDE` consumes the native floating/custom close request, hides the window, and leaves the handle managed and re-showable.
- `REDOCK` is floating-only. It first tries the retained whole-group anchor when usable (same tree shape/leaves, both anchor leaves still present, pane not already docked/minimized/set aside) and reattaches the whole floating pane there. Only on the fallback path does it preflight every tab's home destination, falling back to MAIN; if any fallback destination is missing or is the floating window itself, the method returns silently without moving tabs. On a native close request the event has already been consumed, so the window remains open with no error or reason key. The per-tab preflight does **not** apply to a successful anchor reattach.
- `CLOSE_CONTENT` is the 11-argument/default policy. Floating close uses `CloseConfirmation`, which asks once per shared editor text even when a split/diff tab and the file's editor both show it, then the existing lifecycle. Custom close directly closes `WindowContent`; it does not provide a uniform dirty-content veto.
- Main-window `close()` fires `WINDOW_CLOSE_REQUEST` (and `hide()` routes through `close()` so hiding the last stage cannot bypass shutdown/veto); a veto keeps the stage showing. It does not use `WindowClosePolicy`.
- `DockWindow.dispose()` bypasses `HIDE`/`REDOCK`: floating dispose verifies manager ownership and close confirmation then closes the pane; custom dispose closes content and removes the descriptor; a refused confirmation leaves the window live. `MainDockWindow` uses the default `dispose()` -> `close()`.

A custom `CLOSE_CONTENT`/`dispose()` window calls `WindowContent.close()` once even if that call throws (the failure is logged as `Cannot close content for custom window <id>`), then removes itself from enumeration.

Sources: [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java), [`WindowClosePolicy.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowClosePolicy.java), [`WindowOptions.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowOptions.java), [`CustomWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CustomWindow.java), [`FloatingWindow.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FloatingWindow.java), [`NbfxTabPane.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java).

## 25.8 Stale state, corruption, and reset

### Persistence owners in this baseline

| Owner | Preferences path/data | What it owns | What it does not own |
|---|---|---|---|
| `ViewStateStore` | `org/netbeans/modules/nbfx/window`, schema `2` (`1` is the retained legacy backup) | `SessionState` under `session/windows/<hashed-id>`: every window id/kind/visibility, main geometry/maximized/profile, legacy `AreaState` order/active/detach geometry, view payload strings, and safe session-window options (title, decoration, close policy, resizability, remembered bounds). The pre-session single-window snapshot remains the main-window backup. | Full dock tree/groups/dividers, editor tabs, arbitrary content payloads, provider-owned icons/owners/modality, monitor model |
| `AppState` + `SessionRestorer` | `org/netbeans/modules/nbfx/session` | Toolbar arrangement, editor/view settings, introduced views, legacy pane/tab layout, minimized/maximized/detached layout, custom-window bounds + content sidecars (layout/payload), project tree state. `SessionRestorer` adopts/redocks detached panes and drives custom restore through providers. | `WindowStateStore` naming/ownership; target complete per-window group/content state |
| `ContentStateStore` | `org/netbeans/modules/nbfx/content` | Opaque payload keyed by `ContentId` + instance key | Order, group membership, window placement; still not wired into production shell |
| Layer registrations | `NbFx/...` | Defaults and declarative metadata | User changes |

### Persistence diagnosis flow

```mermaid
flowchart TD
    A[State is wrong after restart or reset] --> B{Which data is wrong?}
    B -->|Session/window state / main geometry / profile| C[ViewStateStore schema 2<br/>org/netbeans/modules/nbfx/window]
    B -->|Pane tree / editor tabs / minimized / detached / custom sidecars| D[AppState + SessionRestorer<br/>org/netbeans/modules/nbfx/session]
    B -->|Opaque per-content payload| E[ContentStateStore<br/>org/netbeans/modules/nbfx/content]
    B -->|First-run declarations| F[NbFx layer defaults]
    C --> G{Readable and current?}
    D --> G
    E --> G
    G -->|Yes| H[Check merge/pruning, active fallback,<br/>screen bounds, and restore timing]
    G -->|No| I[Use documented fallback;<br/>preserve backup before migration]
    F --> J[Check generated layer and reader defaults]
    H --> K[Reset only the owning store]
    I --> K
    J --> K
```

### `ViewStateStore` / `DefaultWindowSystem` merge

On load:

1. No `schema` marker means no persisted state; defaults apply.
2. Persisted areas override matching defaults by area id.
3. Persisted areas not in defaults are dropped.
4. View ids that are unregistered or `PersistenceType.NEVER` are pruned.
5. Missing/foreign active view falls back to the first kept view or `null`.
6. Persisted view payloads override defaults only for registered, non-`NEVER` views.
7. Nonpositive persisted width/height fall back to defaults; `NaN` x/y fall back; maximized is copied.
8. Missing/blank profile key means no recorded profile.

### Session invariants and fallback (schema 2)

- A non-empty persisted session must contain exactly one MAIN entry with id `nbfx:window.main`. `SessionState` enforces unique ids, kind/id agreement, one MAIN, and an active id that names an entry. `saveSession` also rejects a non-empty session without MAIN with `IllegalArgumentException: A session with windows must contain the main window`.
- Read-side is deliberately more forgiving than the record constructor: unreadable window entries are skipped, a missing active id falls back to MAIN (then the first window), a corrupt/partial `session.complete=false` session falls back to the retained legacy backup, and a malformed option value falls back to the default rather than aborting the session.
- A `schema` value this build does not know (for example `99`) is **never rewritten**. The store logs `Ignoring unsupported window-state schema '<value>'; preserving it`, reads the retained legacy backup for this run, and refuses a later save with `Refusing to overwrite unsupported window-state schema '<value>'`.
- An interrupted write removes `session.complete` first, then writes windows, the legacy backup, the completion marker, and finally `schema=2`; the next read treats an incomplete session as unreadable and falls back.
- On the write side, unreported detached/custom windows are not dropped merely because a sink has not reported them yet; a window that was reported and later disappears is treated as closed. An empty first report does not wipe a stored session; after the post-restore baseline, an empty report is authoritative.
- `resetLayout()` clears the store and reapplies layer defaults, but does not clear `AppState`/`SessionRestorer` sidecars or `ContentStateStore`.

### Shell geometry fallback

`ShellApplication.apply(WindowState)` uses legacy `AppState.persistedWindowBounds()` when state width/height is nonpositive. A stored position that intersects no screen is ignored and logged at INFO: `Stored window position is off-screen; centering instead`.

### Legacy session restore

`SessionRestorer` is separate from `ViewStateStore`:

- Missing files are skipped with `Skipping restore of missing file: <path>`.
- A registered view without a `ViewProvider` logs a warning.
- An unregistered pane moves its tabs to editor/default-view fallback rather than dropping them.
- An incompatible recorded dock tree logs a warning and stacks panes over the default shape.
- A recorded redock anchor is used only when the target split shape still matches; otherwise the pane falls back to its content home/main destination.
- Hidden restored windows are adopted without being shown; focus restore waits for a real fallback stage focus and a hidden persisted focus falls back to the main document.
- No editor `ContentManager` logs `No ContentManager found; cannot restore the window layout`; platform-only startup views still open.
- Missing/unknown view area can fall back to a pane through `ViewManager`.
- Saved detached identities are reserved before product `prepare()` runs, so product-created panes cannot collide with a stored `DockGroupId`.
- A persisted custom-window `REDOCK` policy is invalid for custom windows; restore ignores it and keeps the product/sidecar policy.

### Reset boundaries

| Operation | Clears/applies | Does not clear |
|---|---|---|
| `WindowSystem.resetLayout()` | Clears `ViewStateStore` (session schema 2 and legacy backup); applies layer-derived default areas/payloads | `AppState` session layout, toolbars, editor settings, custom sidecars/bounds, `ContentStateStore` |
| `DockRuntime.resetLayout()` | Applies declared/default `DockTree` if accepted | Persistence; method is explicitly incomplete |
| `AppState.clearLegacyLayouts()` | Removes legacy layout keys under its layout node | Current session key is also a key there; callers must understand scope |
| `ContentStateStore.clear()` | Removes all content payload child nodes | Window/layout state |

There is no single baseline “reset all UI state” operation.

### `ContentStateStore` corruption handling

`load` ignores missing id/instance fields and invalid `ContentId` values. Malformed Base64 payloads are now caught per entry: the entry is treated as unreadable and `load` returns empty (and `loadAll` skips it) rather than letting `IllegalArgumentException` escape. Payload keys/values and instance keys are URL-safe Base64-encoded inside the preference value, so tabs/newlines/Unicode cannot corrupt the map format; `save` replaces the payload wholesale and `loadAll` falls back to whatever was readable on `BackingStoreException`.

### Custom-window descriptor versions and v1 compatibility

- Current custom-window sidecars are `v1` descriptors written as `v1	<visible>	<x>	<y>	<width>	<height>	<rememberBounds>	<generation>:<payloadChunks>	<layoutChunks>`. They deliberately do **not** persist presentation options (profile, title, decoration, close policy, resizability); the provider's current options own those and the session supplies visibility/geometry.
- Legacy pre-v1 descriptor shapes still parse: 6 fields (visibility, bounds, remembered-bounds), 12 fields, and 13 fields with encoded option fields are read for compatibility; option fields from old 12/13-field descriptors are ignored in favor of provider options. Payload and layout are chunked and generation-keyed so they survive many saves.
- A descriptor starting with an unknown version such as `v9` is ignored on read (that custom window is not restored) but **preserved** on the next save along with its `.id`, `.payload.*`, and `.layout.*` keys so a newer build is not downgraded. Malformed field counts, non-finite/non-positive bounds, or invalid option fields fall back/skip without losing a valid stored descriptor; malformed payload/layout falls back to the prior generation/null.
- Detached-pane sidecar `WINDOW_OPTIONS` uses its own `v1` token; a future `vN` options field is kept verbatim on read/rewrite (`preservedWindowOptions`) while its contents are ignored for the running build. A session `SessionWindowState` persists safe option overrides independently for all windows; for custom restore those do not override provider-owned presentation.

Sources: [`ViewStateStore.java`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/ViewStateStore.java), [`DefaultWindowSystem.java`](../../../nbfx-platform/nbfx.platform.docking/src/org/netbeans/modules/nbfx/platform/docking/DefaultWindowSystem.java), [`AppState.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java), [`SessionRestorer.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorer.java), [`ContentStateStore.java`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/ContentStateStore.java), [`DockRuntime.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DockRuntime.java).

## 25.9 Session, focus, and undo failures

### Session snapshot and restore

| Failure | Behavior |
|---|---|
| Live window list omits MAIN | `snapshotSession()` synthesizes a MAIN entry from the main snapshot |
| Non-canonical MAIN id | Logged and skipped; MAIN is synthesized |
| Reserved `nbfx:window.main` on a non-MAIN window | Logged and skipped |
| Duplicate window id | Logged; first occurrence kept |
| Preferred active window no longer exists | Active falls back to `nbfx:window.main` |
| Custom session entry invalid | Logged; sidecar values used |
| Custom provider missing/ambiguous/failing | Custom window skipped, descriptor retained, startup continues |
| Custom restore fails after content creation | Returned content closed best-effort; descriptor retained |

`ActiveWindowContextService` clamps a null active window to MAIN and replaces an empty open-window list with `[MAIN]`; `openWindows()` is read-only.

### Focus fallback

`FocusController` is package-private. Its policy is:

- start with MAIN active and no group;
- a focused window becomes active and clears the previous group before publishing the new window;
- hiding/closing the **active** window clears the group and falls back to MAIN;
- hiding/closing a non-active window leaves the active window/group unchanged;
- a pane/tab focus sets the active group; no active pane clears it;
- teardown resets MAIN/no group and publishes `[MAIN]`.

`NbfxGlobalContextProvider` republishes the proxy context when either the active window or active group changes, and adds the current `WindowId`/`DockGroupId` to a `ProxyLookup` over the active content's lookup. A removed focused docked pane triggers the same fallback path.

### Undo/redo failures

| Situation | Behavior |
|---|---|
| No applicable edit | `canUndo()`/`canRedo()` return false after pruning stale entries; `undo()`/`redo()` are no-ops |
| Undo/redo precondition disappears | Entry is pruned; no exception |
| Redo action returns false/rejects | Redo entry is discarded and the edit is **not** pushed back onto undo |
| New edit after undo | Redo stack cleared |
| `closeGroup`, `createCustomWindow`, or a non-recordable single-pane relocation | Undo and redo stacks cleared |
| Split/edge redo after target group disposal | Redo re-executes the request and recreates the target group |
| History growth | Capped at 100 edits per stack |

No undo/redo failure is reported as a docking reason key; failures are silent no-ops or invalidated history by design.

## 25.10 Window chrome, command, and layout-node failures

### Window chrome/profile resolution

`WindowChromeProfiles.effective` runs before floating/custom mutation and can fail the operation before any window is created:

| Failure | Exception |
|---|---|
| Null options | `NullPointerException("options")` |
| More than one `ProductProvider` | `IllegalStateException: Exactly one ProductProvider is allowed; found N` |
| Product policy provider absent | `IllegalStateException: No ChromeProfilePolicyProvider for product policy <id>` |
| More than one `ShellProfileHint` | `IllegalStateException: At most one ShellProfileHint is allowed; found N` |
| Duplicate declared profile ids | `IllegalArgumentException: Duplicate shell profile id: <id>` |
| Missing neutral fallback | `IllegalStateException: No neutral shell profile for <kind>` |

Unknown hint/policy ids fall through rather than force a failure. A profile-resolution failure precedes the float/custom mutation, so the live window list is unchanged.

### Shell command no-op and disabled cases

| Command condition | Result |
|---|---|
| `MAXIMIZE_PANE` with no focused pane or no `MAXIMIZABLE` | Disabled; if invoked, silently does nothing |
| `MINIMIZE_PANE` with no focused pane or no `MINIMIZABLE` | Disabled; if invoked, silently does nothing |
| `RESTORE_MINIMIZED` with nothing minimized | Disabled |
| `CLOSE_WINDOW`/`HIDE_WINDOW` when MAIN is active or no detached/custom window is active | Disabled; if invoked, no-op |
| `NEXT_WINDOW`/`PREVIOUS_WINDOW` with fewer than two showing windows | Disabled; cycle filters `manager.windows()` to showing windows, returns `null`, and does nothing (hidden windows do not count) |
| `ActiveWindowContext`/`WindowManager` absent during cycling | No-op |
| Active window id not found among showing windows | Cycle starts at index 0 and then applies the step (with at least two showing windows, Next selects index 1 and Previous selects the last index), rather than doing nothing |

### Standalone layout-node errors

| Failure | Result |
|---|---|
| Malformed XML/DTD/entity | `IOException` (`Invalid layout XML...`) |
| Root not `<layout-node>` or wrong version | `IllegalArgumentException` at `/layout-node` or `/layout-node/@version` |
| `slot` root | `IllegalArgumentException` at `/layout-node/slot[1]` |
| Duplicate group ref or slot id | `IllegalArgumentException` at the second occurrence path |
| Depth > 256 | `IllegalArgumentException` containing `maximum node depth` |
| Node count > 10,000 | `IllegalArgumentException` containing `maximum node count` |
| Input/output > 1,000,000 bytes | `IOException` containing `maximum size` |
| `writeNode` with `Slot` root or invalid tree | `IllegalArgumentException`; nothing written |

These are authoring/persistence errors, not layer-registration skips. See [annotations and layer schema](24-annotations-and-layer-schema.md#standalone-layout-node-snapshots-apilayout-11).

Sources: [`FocusController.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FocusController.java), [`NbfxGlobalContextProvider.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProvider.java), [`DefaultWindowManager.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java), [`WindowChromeProfiles.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfiles.java), [`ShellCommandsProvider.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProvider.java), [`LayoutXml.java`](../../../nbfx-platform/nbfx.api.layout/src/org/netbeans/api/nbfx/layout/LayoutXml.java).

## 25.11 Contribution, renderer, action, icon, status, and theme failures

### Region contents

| Failure | Behavior |
|---|---|
| Renderer throws `RuntimeException` | Logs `Cannot render shell region <id>`; region can still mount without renderer output |
| Contribution supplier throws `RuntimeException` | Logs `Cannot load shell contributions for <id>`; continues with none |
| Contribution returns null | Logs `Cannot create shell contribution <id>` and disposes that contribution |
| Contribution returns parented Node | Same isolation; `region content must be unparented` is the cause |
| Contribution throws `RuntimeException` | Same isolation and disposal |
| Renderer/contribution throws `Error` | Not caught by the per-entry handlers; outer mount cleanup runs and the Error is rethrown |
| Scoped command returns null | Per-action failure is logged and any owned scoped view is disposed |
| Action icon/resolution/binding fails | Per-action failure is logged; other action Nodes remain |
| Renderer/contribution/scoped-command disposal throws `RuntimeException` | Logged; remaining disposal continues |

Mounted wrapper identity remains stable across successful updates. Updates dispose old contents before creating replacements.

### Icons

| Path | Failure behavior |
|---|---|
| `ShellContext.icon` / command icon | Command's own icon wins; no provider/icon returns null |
| Shell action icon provider throws | Caught by per-action region-host isolation |
| Window `ResourceRef` icon missing | Logs `Window icon resource not found: <path>` and keeps default icon |
| Window image cannot be loaded | Logs `Cannot load window icon: <path>` and keeps window opening |
| View tab icon resource missing | `ViewTabs` logs `Icon resource not found: <name>` and returns no icon |
| View icon URL exists but `Image` construction fails | Not caught in `ViewTabs`; tab creation can fail |

### Actions and status

- `ActionRegistryImpl` disposes and ignores a layer command whose `getId()` differs from the layer file id.
- Layer registrations override provider commands with the same id.
- `LayerMenuBuilder` logs `No command registered for action reference: <id>` for unknown commands. `ShellMenuBar` and `ShellToolBars` silently omit missing commands.
- Wrong-typed/malformed action-reference attributes are logged/skipped rather than broadened.
- `StatusElementRegistry` logs and skips reflection failures. Unknown alignment logs and falls back to `LEFT`.
- `StatusBar` skips a null element Node. Its `dispose()` does not isolate element disposal exceptions.

### Theme and token failures

| Failure | Behavior |
|---|---|
| Missing `ThemeManager` service in standalone shell | `IllegalStateException: ThemeManager service is required by the shell`; startup aborts before `prepare` |
| Off-FX `ThemeManager`/`ThemeScope` mutation, attach, install, dispose, or scope creation | `IllegalStateException: ThemeManager UI mutation requires the JavaFX Application Thread` or `ThemeScope requires the JavaFX Application Thread` / `ThemeScope UI mutation requires the JavaFX Application Thread` |
| Unknown theme id | `IllegalArgumentException: Unknown theme '<id>' (available: ...)` |
| Unknown accent, accent outside shipped policy set, or disallowed accent | `IllegalArgumentException: Accent scheme '<id>' is not available [(for product policy '<id>')] (available: ...)` |
| Mutation under fixed product policy (`userSelectable=false`) | `IllegalStateException: The product theme policy '<id>' does not allow changing the theme|mode|accent scheme`; fixed policy also enforces defaults and clears user-choice markers |
| Invalid product policy configuration | `IllegalArgumentException` for unknown default theme/accent or mismatched concrete mode; validation finishes before any state mutation |
| `ThemeScope.setTheme` after close | `IllegalStateException("Theme scope is closed")`; `close()` itself is idempotent |
| Host `Theme` invalid/missing resource | `ThemeScopeImpl` logs `Theme resource not found: <ref>` and skips missing sheet; null `theme.stylesheets()`/`theme.tokens()` or construction failure rolls back scope-owned class/sheets and propagates; `ShellEmbedding` rolls back open |
| `HostTheme` null theme/property / no `ThemeManager` | `IllegalStateException("HostTheme returned no theme property")`, `IllegalStateException("HostTheme returned a null theme")`, or `IllegalStateException("HostTheme requires a ThemeManager service; none is available")`; embedded open fails and leaves no active runtime |
| `HostTheme.themeProperty()` changes to null | WARNING `HostTheme property changed to null; keeping <theme-id>`; existing scopes keep the previous theme |
| Host theme property changes off the FX thread | Change is deferred to the FX thread; if scheduling fails, WARNING `Cannot apply host theme change without the FX thread` |
| One live host-theme scope update fails | WARNING `Cannot update host theme scope to <theme-id>`; other scopes and the embedding continue. Popup scoping failure logs `Cannot scope host theme to popup <popup>`; scope-close failure logs `Cannot close host theme scope` |
| Host theme support already closed/off FX at scope registration | `IllegalStateException("Host theme support is closed")` / `IllegalStateException("Host theme scopes require the JavaFX Application Thread")` |
| Background token load fails | WARNING `Cannot load theme tokens for <theme-id> (<accent>, dark=<boolean>)`; `Theme.tokens()` returns empty tokens rather than failing the UI |
| User theme folder token watcher cannot start or close | FINE `Cannot locate the user theme folder` / `Cannot watch user theme folder <folder>` / `Cannot close user theme watcher`; token cache continues without live invalidation |
| Reapply after `NbFx/Themes` registration change fails | WARNING `Cannot reapply theme after a registration change`; if no JavaFX toolkit is running, deferral failure is logged at FINE `Theme registration changed without a running JavaFX toolkit` |
| Malformed `@ThemeRegistration` at build | Compilation fails with `LayerGenerationException` for invalid/reserved id, duplicate in-compilation id, `SYSTEM` or invalid mode, invalid/missing stylesheet resource, control chars in display name |
| Invalid registered theme entry at runtime | `ThemeRegistry` logs `Ignoring theme registration ...` (`invalid`, `template`, bundled collision, missing owner/stylesheet/mode, `SYSTEM`, bad display name, cannot load owner, cannot resolve stylesheet) and skips that entry; others continue and a layer change invalidates registry/token caches and reapplies the active theme |
| Missing/invalid theme-token registration | Logs and skips incomplete entry/unknown owner/unresolved resource; provider exceptions/null lists/blank/missing resources isolated; wrong-typed order defaults to 0 |
| Malformed CSS / token declaration | CSS parse problems are reported by JavaFX CSS machinery; malformed token declarations are logged and ignored rather than breaking theme/scope |
| Missing user directory / theme folder failure / invalid `netbeans.user` | Warns once `No user directory is available; using the bundled themes only` or logs folder error; bundled themes remain; user folder listing failure at FINE |
| Missing selected/default bundled theme stylesheet | Styled URL may be absent; common controls/token defaults remain; registered theme missing sheet logs/skips |
| One window fails to theme (runtime/linkage/assertion error) | Logs `Cannot theme the window <window>; the others are themed`; other windows continue and theme stays installed |
| Window-list iteration/listener failure during internal install (first notification or partly shown) | Install rolls back listeners and remains uninstalled; next call retries; windows reached before failure keep theme |
| Error walking window list later | Logged; theme stays installed; unreached windows are themed when next applied |
| Install/dispose off FX thread deferred step | Runs only if that installation is still current; disposed/reinstalled steps do nothing and do not reinstall |
| Removing a listener throws during `dispose()` | Other listener still removed, tracked scenes cleared, failure propagates once; next install starts fresh |

The default `ThemeManager` is `DefaultThemeManager` over the internal static `NbfxTheme` engine. `install()`/`dispose()` are idempotent; `dispose()` removes listeners (attempting both even if one fails), unsubscribes from the OS color-scheme property, clears the active product policy, and forgets tracked scenes. `ThemeManagerTest` covers policy seeding/preservation/fixed enforcement/invalid-policy rollback, paired `alternateDefaultTheme` selection and live OS scheme following without overwriting explicit user themes, registered-theme discovery/removal cleanup and reapply, background token caching and user-theme edit invalidation, typed tokens, live mode/accent, scopes (manager-following and explicit), FX guards, and menu constraints. `ThemeRegistrationParityTest` holds compile-time and runtime registration validators to the same decisions; `DefaultThemeTokensTest` covers background parsing/cache keys/invalidation. `ThemeRegistryTest` covers malformed/reserved/bundled collisions and cache invalidation; `ThemeResourcesTest` covers owning-module resources; `NbfxThemeInstallTest`, `ThemeContrastTest`, `ThemeTableHeaderTest`, and `ThemeSpinnerTest` retain contrast/header/spinner/install-isolation coverage. Live host-theme scoping now covers the embedded root, the embedding's custom and detached windows, shell dialogs, and popups owned by embedded content, with hide/close cleanup and re-show reapplication (`ShellEmbeddingTest`). Remaining limitation: host-created windows/dialogs/popups outside the embedding's ownership are not scoped, and the internal static engine is still process-wide behind the manager.

Sources: [`DefaultShellRegionHost.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java), [`ShellIconProvider.java`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellIconProvider.java), [`ViewTabs.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ViewTabs.java), [`ActionRegistryImpl.java`](../../../nbfx-platform/nbfx.platform.actions/src/org/netbeans/modules/nbfx/platform/actions/ActionRegistryImpl.java), [`StatusElementRegistry.java`](../../../nbfx-platform/nbfx.api.status/src/org/netbeans/api/nbfx/status/StatusElementRegistry.java), [`DefaultThemeManager.java`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeManager.java), [`DefaultThemeTokens.java`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokens.java), [`ThemeScopeImpl.java`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/impl/ThemeScopeImpl.java), [`ThemeRegistry.java`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistry.java), [`ThemeTokenRegistry.java`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/ThemeTokenRegistry.java), [`NbfxTheme.java`](../../../nbfx-platform/nbfx.platform.theme/src/org/netbeans/modules/nbfx/platform/theme/NbfxTheme.java), [`HostThemeSupport.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/HostThemeSupport.java).

## 25.12 Layer and processor diagnostics

Use the generated layer and logger path to identify the owning declaration.

| Symptom | Likely source | Diagnostic |
|---|---|---|
| Region absent | Invalid id/kind/type/profile/style/visibility | `Cannot read shell region <path>: ...` |
| Duplicate region | Two folders canonicalize to same id | `Duplicate shell region id ... at ...` |
| Profile absent | Wrong-typed/invalid enum/region/token | `Cannot read shell profile <path>: ...` |
| Contribution absent | Bad metadata/class/constructor | `Cannot read shell contribution ...` or `LayerInstances` warn-once |
| Layout absent | XML/model error or file/id mismatch | `Cannot read layout ...` or `Layout file ... declares id ...` |
| Standalone group absent | Unknown owning area | `Cannot read dock group ...: unknown area ...` |
| Action reference absent | Missing id/wrong type/bad token/hint | `Cannot read action reference ...` |
| Legacy pane absent | Invalid role/kind/editor restriction | `Ignoring pane ...` / `Pane ...` warnings |
| Window layout ignored | Malformed tree or unknown permanent roles | `Malformed window layout tree` / `Ignoring window layout ...` |
| Custom window not restored | No/ambiguous/failing provider, invalid provider content | `Skipping custom window ...` / `Cannot restore custom window ...` / `Ignoring invalid session entry ...` |
| Custom descriptor unreadable/too large | Malformed v1/future/newer descriptor or oversized payload/layout | `Ignoring malformed custom-window layout ...` / `Dropping unusable custom-window layout ...` / future `vN` preserved on save |
| Content payload unreadable | Malformed Base64/state in `ContentStateStore` | `load`/`loadAll` skip the entry (empty/omitted) rather than throwing |
| Session ignored | Incomplete or unreadable schema 2 | `Ignoring unreadable session state; falling back to the legacy backup` |
| Future state ignored but preserved | Unknown schema | `Ignoring unsupported window-state schema ...` / `Refusing to overwrite ...` |
| Docking move/float/redock rejected | Registered `DockPolicy` or invalid target | Reason key in decision/announcement; `dock.target.same` for redock to own group; `dock.source.unrestorable` when source cannot be restored |
| Pane command disabled | Declared/neutral capabilities lack it | Check `NbFx/WindowPanes/<id>` `capabilities` and `PaneCapabilities` defaults |
| Undo unavailable | No applicable edit or history invalidated | Check whether the last operation was a non-recordable single-pane relocation or a close/create path that cleared history |
| Active window/group wrong | Focus fallback or publisher state | Check `FocusController` logs and `ActiveWindowContext` values |
| Standalone node rejected | Version/root/duplicate/limit/XML | Read the `IllegalArgumentException` XPath prefix or `IOException` message |
| View startup tab absent | No provider service | `View <id> is registered but has no ViewProvider service` |
| No place to show view | No pane for location/area | `No pane to show the view <id> in` |

Annotation errors happen earlier and fail compilation; runtime skips cannot fix them. See the complete attribute tables in [annotations and layer schema](24-annotations-and-layer-schema.md).

## 25.13 Useful diagnostics and commands

| Need | Command/source |
|---|---|
| See all current Ant targets | `ant help` |
| Read effective cluster/JavaFX configuration | `ant print-config` |
| Inspect exported/public type reality | `ant api-audit` (writes `build/api-audit.txt`; not a gate) |
| Check API type snapshot | `ant check-api` |
| Run source/dependency/layer/AppShell guards | `ant check-purity` or `ant guards` |
| Run platform unit tests | `ant platform-test` |
| Run AppShell fixture target | `ant appshell-conformance` |
| Validate a `product.yaml` descriptor (after `ant build`) | `ant product-validate -Dproduct.descriptor=/path/product.yaml` |
| Generate API-only `ProductProvider` source | `ant product-generate -Dproduct.descriptor=... -Dproduct.output=... -Dproduct.package=... -Dproduct.class=...` |
| Inspect a module's JUnit XML | `netbeans/**/build/test/unit/results/TEST-*.xml` |
| Inspect generated layer | Module `build/classes/META-INF/generated-layer.xml` or the test compilation's layer file |
| Inspect user preferences | Platform userdir preferences under the paths listed above |
| Enable detailed dock layout logging | `Docking.LOG_LAYOUT` is a package-private constant currently `false`; it is not a runtime switch |
| Inspect session capture | `SessionRestorer` logs pane count/focused index at INFO and focus detail at FINE |
| Inspect UI-ready failures | `UiReady` logs `UI-ready task failed: <task>` and continues |
| Inspect theme registration discovery | `ThemeRegistry.themes()` cache invalidates on `NbFx/Themes` changes, clears token caches, and reapplies the active theme on the FX thread; check warnings `Ignoring theme registration ...` / `Cannot reapply theme after a registration change` |
| Inspect token cache/user-theme edits | `NbFx/Themes` or user-folder `.css`/`.properties` changes clear `DefaultThemeTokens` cache; check WARNING `Cannot load theme tokens for ...` and FINE watcher messages |
| Inspect embedded host-theme scopes | `HostThemeSupport` scopes embedded root/custom/detached windows/shell dialogs/owned popups; check warnings for null property changes, scope updates, popup scoping, or close |
| Inspect product layout fallback | Logger `WindowCompositionResolver` warnings `Product layout '<id>' is not registered` / `Cannot apply layout <id>` |
| Inspect explorer view failures | Logger `DefaultNodeView`: `Node context-menu builder failed`, `Cannot load node icon <url>`, FINE `Node icon resource not found: ...` |

`ant check-purity` defaults to report-only (`nbfx.purity.strict=false`). Use `-Dnbfx.purity.strict=true` when a nonzero guard count must fail Ant. The standalone `check-platform-delivery` wrapper currently records the guard result but does not itself fail on a nonzero result; inspect its output rather than assuming the wrapper enforced it.

## 25.14 Product descriptor tooling errors

`platform.product` is build tooling; errors occur in `ant product-validate`/`ant product-generate` or `ProductDescriptorTool` CLI rather than shell startup. Validation diagnostics start with the descriptor source name and a JSONPath-like location:

| Failure | Message/result |
|---|---|
| Tool modules not built | Ant fails `Product tool modules are not built; run 'ant build' first` |
| Missing Ant property | `Set -Dproduct.descriptor=/path/to/product.yaml`; generate also requires `product.output`/`product.package`/`product.class` |
| Missing/wrong/unsupported schema | `<source>: $.schema: is required` / `must be the integer 1` / `unsupported schema <n> (expected 1)` |
| Unknown key/wrong type | `<source>: $.<path>: unknown key '<key>'` / `must be a mapping` / `must be a string` / `must be a list` |
| Duplicate key / multiple docs / empty | YAML engine duplicate-key error, `<source>: $: only one YAML document is allowed`, `descriptor is empty` |
| Numeric unquoted version | `<source>: $.version: must be a string; quote numeric versions (e.g. version: "1.2")` |
| Product id not module code-name base | `<source>: $.id: must be a NetBeans module code-name base such as org.example.notes; it identifies the module that owns product resources` |
| Family/variants shape | `$.family: is required when variants are defined`, `$.variants: at least one variant is required when family is defined`, duplicate variant/cluster/kit ids, unknown variant message listing available ids |
| Invalid cluster/kit | `must select at least one NBM cluster`, `must be an NBM cluster id such as nb.cluster.nbfx-platform`, `must be an NBM module code name such as org.example.product.kit` |
| Invalid URI/ResourceRef/association | source/key path plus `must be a valid absolute URI: ...`, `must be a module-relative path string`, or ResourceRef validation message |
| Invalid generator names | `packageName is not a valid Java package: <name>` / `className is not a valid Java class name: <name>` |
| CLI usage error | Exit code 2 with usage text on stderr; validation/IO errors exit 1 and print message |

`plan` is part of the CLI (`ProductDescriptorTool plan <product.yaml> --variant <id>`) and prints escaped `family`, `variant`, `product.*`, `clusters`, `kits` properties; it is not an Ant target in this baseline.

## 25.15 Content source and router errors

| Failure | Behavior |
|---|---|
| Null `ContentSource.kind`/`data` | `NullPointerException("kind")` / `NullPointerException("data")` |
| Null array/element in `ContentSource.of(kind, Object...)` | `NullPointerException("data")` / `NullPointerException("data[i]")` |
| Null `source`/`handlers` to `SourceRouter.open` | `NullPointerException("source")` / `NullPointerException("handlers")` |
| `SourceRouter.open` finds no matching handler | Returns `Optional.empty()`; `DefaultContentManager.open(ContentSource)` throws `ContentCreationException("No source handler for <kind>")` |
| Manager does not implement source open | Default interface method throws `UnsupportedOperationException("open(ContentSource) is not supported")` |
| Handler throws `ContentCreationException` | Propagates unchanged; no fallback to a lower-priority handler |
| Handler `sourceKinds()` throws runtime error | Wrapped `ContentCreationException("Source handler <class> failed while declaring source kinds for <kind>: <detail>")` |
| Handler `canHandle()` throws runtime error | Wrapped `... failed while checking the source for <kind>: <detail>` |
| `sourceKinds()` returns null or excludes source kind | Treated as no match; routing continues to next handler |
| Handler `open()` throws runtime error | Wrapped `... failed while opening the source for <kind>: <detail>` with original cause |
| Handler returns null/empty list | `ContentCreationException("Source handler <class> returned no content for <kind>")`; nothing opened |
| Handler returns null content / null id / duplicate id | `... returned a null content`, `... returned a content without an id`, `... returned duplicate content id <id>`; nothing opened |
| `content.id()` throws runtime error | Wrapped `... failed while returning a content for <kind>: <detail>` |
| `ResolvedSource` construction invalid | Null handler/contents `NullPointerException`; null content `IllegalArgumentException("resolved source contains a null content")`; empty `IllegalArgumentException("resolved source needs at least one content")` |
| Manager already has a returned content id | Ordinary duplicate-id rule ignores that content; call succeeds without rolling back other returned contents (no transaction) |
| `DefaultContentManager` sources fail/handler partially creates | Handler owns created content until returned; manager only opens validated result; no fallback after matching failure |

Source routing is not connected to shell/editor open call sites or `DropRouter` at this baseline ([content sources and routing](33-content-sources-and-routing.md)).

## 25.16 Explorer model and NodeView errors

| Failure | Behavior |
|---|---|
| No `NodeViewFactory` service | `IllegalStateException("No NodeViewFactory service is available")` from `NodeViewFactory.defaultFactory()` |
| NodeView mutation/selection off FX thread | `IllegalStateException("NodeView requires the JavaFX Application Thread")` |
| NodeView after `dispose()` | Mutation throws `IllegalStateException("NodeView is disposed")`; `dispose()` itself idempotent |
| Unknown `NodeView.Kind`/null kind | Null kind `NullPointerException("kind")`; unreachable unknown kind `IllegalStateException("Unknown NodeView kind: <kind>")` |
| Context-menu builder returns null/empty or throws | Null/empty yields no items; runtime exception logged `Node context-menu builder failed` and yields an empty menu |
| Node icon owning module missing/disabled or resource missing | Resolver returns null; `DefaultNodeView` logs FINE `Node icon resource not found: <module>/<path>` and renders no icon |
| Node icon image fails to load | Logs WARNING `Cannot load node icon <url>` and renders no icon; failed images are remembered in a missing cache |
| `ExplorerContext` duplicate selected id | `IllegalArgumentException("duplicate selected node id: <id>")` |
| `ExplorerContext` null selected/lookup/selected node/id | `NullPointerException` with field name (`selected`, `selected node`, `selected node id`, `mergedLookup`) |
| `SimpleNodeModel` blank id/display name | `IllegalArgumentException("id must not be blank")` / `IllegalArgumentException("displayName must not be blank")`; null throws NPE field name |
| `SimpleChildrenModel` null list/child/listener | `NullPointerException("children")` / `("child")` / `("listener")`; `SimpleNodeModel` nullable icon stays null and null children/lookup become `ChildrenModel.empty()`/`Lookup.EMPTY` |
| `SimpleChildrenModel` listener throws | Logs WARNING `Explorer children listener failed`; remaining listeners still run; change notification only when snapshot differs |
| `EmptyChildren` null listener | `NullPointerException("listener")` |

Limitations remain: no custom cell factories/badges/DnD/inline rename/grouping/filtering/sorting, no layer-backed context-menu contributions, and the default renderer is not wired into every explorer panel ([explorer and NodeView](34-explorer-model-and-nodeview.md)).

## 25.17 Toolbar customization errors

| Situation | Behavior |
|---|---|
| Command has no icon on a tool bar | Omitted from tool bar; `ShellToolBars` logs INFO `The command <id> has no icon, and is on no tool bar`; customizer omits it too |
| Profile excludes bar/command or sets `customizableToolBar=false` | Excluded bar/command is not shown/offered for that window; `false` keeps bar as registered and not offered for editing |
| Malformed persisted toolbar preference (`toolbars.*`) | Ignored/falls back to defaults without discarding unrelated bars |
| `ToolBarContainer.applyArrangement`/`applyHiddenToolBarIds` with malformed/unknown/duplicate/missing bar ids | Rejected without changing current arrangement/hidden state; persisted values round-trip on success |
| Dialog setup/show or drag-edit application fails | `ToolBarCustomizer` restores model/arrangement/hidden ids/default order/listeners/markers and rethrows original failure with cleanup failures suppressed (Cancel uses `hold`/`release(false)`) |
| Deleting/renaming own bar invalid or duplicate name | Nonblank unique-name rule rejects empty/duplicate; delete of nonempty bar asks confirmation |
| Customizer command tree missing category | Falls back to menu/toolbar placement then `Other`; command with no category still offered under fallback; duplicate display names distinguished without mouse |
| `ToolBarItems` observes availability changes | Removed registered command stays remembered and returns when available again; user-added command remains available even if not registered for that bar; changed commands removed after user removal no longer treated as changes |
| Detached window toolbars follow main container | Detached window uses main container's model/menu with its profile filters; profile restrictions still exclude commands not offered there |

Persistence keys: `toolbars.arrangement`, `toolbars.hidden`, `toolbars.items`, `toolbars.own`, `toolbars.smallIcons` in `AppState`; see [toolbar customization](32-toolbar-customization.md).

See [testing, build, and conformance](26-testing-build-and-conformance.md) for exact test selection semantics and guard coverage.
