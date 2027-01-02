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
# 26. Testing, build, and conformance

**Baseline:** `08877bb6ad`.
This chapter inventories the tests and build targets that exist in the checkout. No fresh test pass counts are claimed; the documentation work did not execute the Ant build.

## 26.1 Headless JavaFX support

### Shared JVM properties

FX test modules load [`nbfx-tests/test-fx.properties`](../../../nbfx-tests/test-fx.properties) before `projectized.xml`:

```properties
test-unit-sys-prop.glass.platform=Headless
test-unit-sys-prop.prism.order=sw
test-unit-sys-prop.java.library.path=${basedir}/../../nbfx-libs/libs.nbfx.javafx/release/modules/lib
```

This uses the JDK's headless Glass platform and software Prism, with the pinned JavaFX native directory from `nbfx-libs/libs.nbfx.javafx`. It does not use Monocle. The properties are not inherited from a test dependency; each FX module loads the shared file.

`nbfx.platform.shell` also sets:

```properties
test-unit-sys-prop.java.util.prefs.PreferencesFactory=org.netbeans.junit.internal.MemoryPreferencesFactory
```

so shell tests do not modify the developer's real Java preferences. The module targets Java 25 (`javac.release=25`).

Whole-platform `NbModuleSuite` modules (`nbfx.ide.build`, `nbfx.ide.workbench`, and the Java Gradle/Maven/J2SE project modules) also load [`nbfx-tests/test-suite.properties`](../../../nbfx-tests/test-suite.properties) before `projectized.xml`: it sets `test-unit-sys-prop.nbfx.test=true` and raises the `NbEvents` log level to `WARNING`, keeping the shared suite setup in one definition.

### `JavaFxTestSupport`

[`JavaFxTestSupport.java`](../../../nbfx-tests/nbfx.test.fx/src/org/netbeans/modules/nbfx/test/fx/JavaFxTestSupport.java) is test-only support in the non-shipped `nbfx-qa` cluster:

- starts JavaFX once per test JVM with `Platform.startup`;
- sets `Platform.setImplicitExit(false)` so hiding the last window does not kill later tests;
- runs tasks through `Platform.runLater` and waits up to 30 seconds;
- rethrows `AssertionError` directly and wraps other failures in `AssertionError`;
- provides `hideWindows()` to avoid repaint errors during toolkit shutdown;
- automatically gives test windows the theme when `api.theme` and a `ThemeManager` service are on the test classpath: it watches `Window.getWindows()`, attaches the theme to each window's current/future `Scene`, falls back to `Lookup.getDefault()`, and logs one WARNING `The windows of tests are shown without the theme` while letting the test continue if theming fails. Where no theme API is present, windows are left untouched;
- `themed(Scene)` attaches the theme to a scene a test lays out without showing it in a window and returns the same scene; it is a no-op without the theme API;
- `windowsUnthemed()` returns an `AutoCloseable` `Unthemed` token that suppresses automatic theming JVM-wide (reference-counted, idempotent close) until closed; tests of theme installation or windows that must have no theme use it, for example `NbfxThemeInstallTest` in `@Before`/`@After` and `ShellEmbeddingTest.mountsInHostSceneWithoutInstallingTheme` in a try-with-resources.

`nbfx.test.fx` also holds `EscapeSequenceVectors`, shared escape-stripping vectors that keep the Output window and build-line classifier reading the same terminal sequences.

Headless support covers stages, scenes, tab panes, layout, and basic interaction logic. It is not a replacement for real display, multi-monitor, native-window, or OS-level drag/drop testing.

## 26.2 Build and test targets

Run from the repository root.

| Command | What it does |
|---|---|
| `ant bootstrap` | Initializes the pinned submodule, applies patches, generates cluster config, fetches/unpacks pinned JavaFX, creates overlay, writes git info |
| `ant build` | Bootstraps and builds the full `nbfx` cluster configuration |
| `ant platform-build` | Builds `nbfx-platform` configuration and invokes the platform-delivery guard wrapper |
| `ant test` | Bootstraps, builds test-only QA cluster, runs `test-unit` for every selected module with per-test output buffered and printed once after each suite, then checks JUnit XML |
| `ant test -Dtest.modules=nbfx-platform/*` | Restricts module discovery to platform modules |
| `ant test -Dtest.modules=nbfx-platform/nbfx.platform.shell -Dtest.show.output=true` | Streams test output while running to diagnose a hanging or noisy test; default is `false` |
| `ant platform-test` | Depends on `platform-build`, then runs tests for `nbfx-platform/*` |
| `ant appshell-conformance` | Depends on `platform-build`, selects `nbfx.platform.shell`, and requests `**/AppShellConformanceTest.class` |
| `ant module -Dmodule=nbfx-platform/nbfx.platform.shell -Dmodule.target=test-unit` | Fast loop for one already-built module; builds QA test support first |
| `ant check-purity` | Runs source/dependency/jar/packaging and specialized guards |
| `ant check-purity -Dnbfx.purity.strict=true` | Fails Ant when any purity count is nonzero |
| `ant check-api` | Checks governed exported packages/public top-level types against `docs/plan/api-snapshot.txt` |
| `ant guards` | Runs `check-purity`, `check-figures`, and `check-api`; does not build or test |
| `ant api-audit` | Writes read-only `build/api-audit.txt`; not a gate |
| `ant product-validate -Dproduct.descriptor=...` | Requires an already-built distribution; validates `product.yaml` through `platform.product.ProductDescriptorTool` |
| `ant product-generate -Dproduct.descriptor=... -Dproduct.output=... -Dproduct.package=... -Dproduct.class=...` | Requires an already-built distribution; generates an API-only `ProductProvider` Java source from `product.yaml` |

### `ant test` result handling

The target in [`build.xml`](../../../build.xml):

1. finds `build.xml` files under the overlaid `netbeans/nbfx-*/*` selected by `test.modules`;
2. writes the module list to `build/test-modules.txt`;
3. deletes stale `TEST-*.xml` so a failed build cannot look like a pass;
4. runs all module `test-unit` targets with `failonerror=false`, passing `test.show.output` (default `false`) so suite output is collected once rather than interleaved;
5. runs [`TestResults.java`](../../../nbfx-tests/tools/TestResults.java).

`TestResults` expects JUnit XML for every module containing a `*Test.java`. It uses regexes rather than an XML parser: it detects missing result files, a missing `<testsuite ...>` opener, reported failures/errors, and expected-versus-actual module result-count mismatches. It does not validate general XML well-formedness. It prints runtime counts; this manual deliberately does not freeze them.

No fresh pass counts are claimed for any target or module. Test additions in this checkout (including headless FX tests in `nbfx.api.views`, `nbfx.api.editor`, `nbfx.platform.shell`, `nbfx.platform.theme`, `nbfx.platform.product`, `nbfx.platform.nodes`, `nbfx.platform.execution`, `nbfx.platform.terminal`, `nbfx.platform.templates`, `nbfx.platform.wizard`, and `nbfx.ide.workbench`) are discovered by the same module `test-unit` targets and aggregated from JUnit XML. `check-api`/`api-snapshot.txt` and `apichanges.xml` reflect the current `api.shell 1.31`, `api.docking 1.0`, `api.theme 1.5`, `api.actions 2.11`, `api.views 1.14`, `api.editor 1.16`, `api.content 1.7`, `api.layer 1.13`, `api.layout 1.1`, `api.nodes 1.1`, `api.product 1.0`, `api.resources 1.0`, `api.execution 1.1`, `api.terminal 1.1`, `api.templates 1.0`, and `api.wizard 1.2` surface, with `platform.theme 1.4` internal and platform execution/terminal/templates/wizard implementations alongside. `product-validate`/`product-generate` require `ant build` first because `ProductDescriptorTool` runs from the built `platform.product`/`api.product`/`api.resources` module jars plus SnakeYAML jars; plain `ant test` does not invoke those Ant wrappers. `ProductDescriptorTool plan --variant` exists on the CLI but is not an Ant target.

### Conformance-filter caveat

`appshell-conformance` passes `test.includes=**/AppShellConformanceTest.class` to `test`, but `test` does not explicitly forward that property in its `<subant>` call. The target definitely selects the shell module; do not assume a class-only run without checking the produced JUnit XML. This is a build-harness uncertainty, not a source behavior claim.

### Platform delivery caveat

`platform-build` invokes `check-platform-delivery`, but that wrapper uses `failonerror=false`, stores the exit result, and only echoes a count. It does not itself fail on a nonzero guard result. Read `[platform] ...` output. The aggregate `check-purity` target can fail on the count when strict mode is enabled.

Sources: [`build.xml`](../../../build.xml), [`check-purity.xml`](../../../check-purity.xml), [`test-suite.properties`](../../../nbfx-tests/test-suite.properties), [`JavaFxTestSupport.java`](../../../nbfx-tests/nbfx.test.fx/src/org/netbeans/modules/nbfx/test/fx/JavaFxTestSupport.java), [`EscapeSequenceVectors.java`](../../../nbfx-tests/nbfx.test.fx/src/org/netbeans/modules/nbfx/test/fx/EscapeSequenceVectors.java), [`TestResults.java`](../../../nbfx-tests/tools/TestResults.java), [`nbfx.platform.shell/build.xml`](../../../nbfx-platform/nbfx.platform.shell/build.xml), [`nbfx.platform.shell/nbproject/project.properties`](../../../nbfx-platform/nbfx.platform.shell/nbproject/project.properties).

## 26.3 `AppShellConformanceTest`

Source: [`AppShellConformanceTest.java`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppShellConformanceTest.java).

| Test | What it proves |
|---|---|
| `noIdeModulesOnThePlatformClasspath` | `org.netbeans.modules.nbfx.ide.workbench.JavaFXLaunchApp` cannot be loaded; `ShellApplication` is present; `ShellAppProvider` selects it |
| `shellRuntimeHasNoProductYamlTooling` | `platform.product.ProductDescriptorLoader` and SnakeYAML `org.snakeyaml.engine.v2.api.Load` are absent from the shell runtime classpath; product YAML tooling stays build-time |
| `defaultShellApplicationStarts` | Default shell starts; frame/status/main pane/sliding area exist; generated custom pane/area are instantiated; keep-when-empty works; `ViewManager` places registered, unregistered, and unknown-area views with fallback |
| `actionRegistryWorksWithoutIdeModules` | A programmatically registered `RunnableCommand` resolves and runs without IDE modules |
| `propertySheetOutputProgressAndWizardsWork` | Properties provider contract works; Properties view is registered; output console and wizard registry/displayer exist. The body does not contain a separate progress-behavior assertion despite the method name. |
| `theOutputContractWorksWithItsApiAlone` | API-only Output contract from a background thread: console identity by id, run/input/rerun/tool hooks, kinded append with escape stripping, links, writers, clear, and FX delivery |
| `theTemplatesContractWorksWithItsApiAlone` | API-only template registry and creator: built-in folder and empty-file templates, categories offered without a project, folder/file creation, and refusal to overwrite an existing name |
| `theExecutionContractWorksWithItsApiAlone` | API-only execution service: starts the running JDK's `java --version` on pipes, collects complete output lines, observes `onExit`, waits for exit 0, and sees a stopped handle |

`@After` hides all windows. The fixture is stronger than a normal module test because it asserts a classpath boundary, but it is not a full CJAP target conformance suite: it does not exercise `LayoutSpec` runtime construction, `WindowStateStore`, per-window frame composition, owner-window close propagation, full close-policy veto semantics, production construction of `DockPolicySpec` from runtime content/group resolvers, real `TabMover` focus-loss delivery, `OverlayHost`, or arbitrary content docking. Dedicated unit coverage in the platform modules now covers `SessionState`/schema 2, `WindowClosePolicy`, custom/detached restore, undo/redo, pane capabilities, internal `FocusController` and `ActiveWindowContext`, executable `DockPolicy` enforcement (programmatic and pointer), MAIN-group float, multi-view editor tabs and Source toolbar, `ViewToolBar`/`ViewTabPane`, `ContentManager.activate` and manager-only close, Window-menu commands/window list, static theme contrast/install isolation, paired policy defaults/live OS scheme following, background token caching/user-theme edit invalidation, and live host-theme scoping of embedded child scenes.

Related guard: [`PlatformDeliveryGuard.java`](../../../nbfx-tests/tools/PlatformDeliveryGuard.java) rejects `nbfx-ide`/`nbfx-java` cluster selections and jar-name prefixes in the platform cluster and requires the shell jar. It is a configuration/packaging check, not a recursive class dependency analysis.

## 26.4 Behavior-to-test coverage map

```mermaid
flowchart LR
    subgraph Models
      L[LayoutSpec / XML / ids]
      C[Content / transfer values]
      P[Product / resource values]
    end
    subgraph Layer
      LR[Layout processors]
      SR[Shell region/profile/contribution processors]
      AR[Action processors/readers]
      DR[Drop processor]
      VR[Legacy view/pane/layout processors]
    end
    subgraph Runtime
      WS[WindowSystem / session schema 2]
      DK[DockArea / floating / redock / undo]
      WM[WindowManager / policy enforcement / MAIN float]
      SH[Shell frame / region host / chrome profiles]
      CM[ContentManager / activation / drop routing]
      AC[Actions / menus / toolbars / window list / commands]
      FC[Focus / ActiveWindowContext / pane focus]
      PC[Pane capabilities]
      MV[Multi-view editor tabs / Source toolbar]
      VT[ViewToolBar / ViewTabPane]
      TH[Theme contrast / install isolation / live host scopes / status]
    end
    subgraph Delivery
      CF[AppShellConformanceTest]
      IDE[IDE shell integration]
      G[Purity / API / layer guards]
    end

    L --> LR
    C --> DR
    P --> CF
    LR --> L
    SR --> SH
    AR --> AC
    DR --> CM
    VR --> WS
    WS --> DK
    DK --> WM
    SH --> CF
    CM --> WM
    AC --> SH
    FC --> AC
    PC --> AC
    MV --> AC
    VT --> DK
    TH --> CF
    WM --> CF
    WS --> IDE
    SH --> IDE
    G --> CF
```

Target-only or still-unwired behaviors have no complete baseline test node: `ShellRuntime`, the target public `DockHost`, complete per-window frame/profile composition, owner-window close propagation, full close-policy veto semantics, production `DockPolicySpec` resolver construction, a public focus model, and `OverlayHost`. Dedicated unit coverage in the platform modules covers the landed docking API split/module rename, `LayoutRegistry`/`LayoutComposition` first-run composition and `DockRoles`, schema-2 session persistence, custom/detached restore, undo/redo, pane capabilities, internal `FocusController`, executable `DockPolicy` rejection/refinement on programmatic and pointer paths, MAIN-group float, window commands/window list, content activation and source routing, `api.theme`/`ThemeManager`/scopes/product policies/registered themes, embedded shell composition/host theming, toolbar customization, explorer models and default `NodeView`, multi-view tabs/Source toolbar, `ViewToolBar`/`ViewTabPane`, and theme contrast/install isolation. `WindowClosePolicy` itself also has unit coverage. Tests remain headless and do not establish real OS focus, native windows, or physical drag/drop. `ShellEmbeddingTest` now proves live `HostTheme` scoping on the embedded root, custom/detached windows, shell dialogs, and popups owned by embedded content, plus hide/close cleanup and host-scene non-mutation; arbitrary host-created windows/dialogs/popups outside the embedding's ownership are still not covered.

## 26.5 Real unit tests and what they prove

Paths below are under each module's `test/unit/src`. Support classes such as `ShellProcessorTestSupport`, `LayoutProcessorTestSupport`, `MemoryPreferences`, and fixtures (`PlatformChromeFixture`, `CustomPaneFixture`, `RegisteredViewFixture`, `RecordingBranding`, `TestModuleInfo`, `UiReadyFixture`) are not themselves test suites.

### `nbfx.api.shell`

| Test file | Proven behavior |
|---|---|
| [`ShellProfileResolverTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileResolverTest.java) | Explicit/hint/policy/neutral precedence, decoration override, unknown hint fallback, duplicate ids, missing neutral profile |
| [`ShellProfileRegistryTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileRegistryTest.java) | Profile discovery, dotted profile folder ids via `getNameExt()`, malformed-folder isolation |
| [`ShellProfileApiTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileApiTest.java) | Immutable allow-list, inclusive empty/legacy profiles, `ALL` id `all`, `WindowOptions.builder`, policy copy, window dimension validation |
| [`ChromeProfilePolicyProviderTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ChromeProfilePolicyProviderTest.java) | Named policy resolution, no-provider result, duplicate/null/invalid provider failure |
| [`ShellRegionTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellRegionTest.java) | Built-in canonicalization, namespaced product ids, malformed rejection, profile-set copy |
| [`ShellRegionRegistryTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellRegionRegistryTest.java) | Direct-folder discovery, profile filtering, dotted region folder ids, duplicate canonical id handling |
| [`ShellContributionRegistryTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellContributionRegistryTest.java) | Metadata-only discovery, fresh filtered instances, malformed/nested/wrong-type skips |
| [`ShellFrameApiTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellFrameApiTest.java) | Legacy profile defaults, stable id override, required region context, optional renderer disposal |
| [`DockWindowContractTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/DockWindowContractTest.java) | Window id canonical form/namespace requirement, 11-argument `WindowOptions` default `CLOSE_CONTENT`, null close-policy rejection, opaque content-state copy |
| [`PaneRoleTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/PaneRoleTest.java) | Legacy role canonicality, word validation, MAIN editor kind, product-role equality |
| [`ShellRegionRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellRegionRegistrationProcessorTest.java) | Region metadata generation/equality, repeatable container, product kinds, invalid/duplicate rejection, service discovery |
| [`ShellContributionRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellContributionRegistrationProcessorTest.java) | Direct instance generation, DOCK rejection, profile/constructor/type/duplicate checks, service discovery |
| [`ShellProfileRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileRegistrationProcessorTest.java) | Repeatable profile folders, file-safe/enum/id validation, duplicate rejection, service discovery |

### `nbfx.api.docking`

The docking policy test moved here with the contracts from `api.shell`; the implementation tests moved from `platform.workspace` to `platform.docking`.

| Test file | Proven behavior |
|---|---|
| [`DockPolicyTest`](../../../nbfx-platform/nbfx.api.docking/test/unit/src/org/netbeans/api/nbfx/docking/DockPolicyTest.java) | `allOf`/`anyOf` ordering, short-circuiting, placement refinement, empty-policy reason, `DockPolicySpec` kind/area/placement/mode/cross-area/float gates, area-less/floating target rejected by non-floating area allow-list and skipped for FLOAT/NEW_WINDOW, unresolved source group not cross-area, defensive set copies |

### `nbfx.api.theme`

| Test file | Proven behavior |
|---|---|
| [`ThemeTokensTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeTokensTest.java) | Defensive copy/trim, blank validation, typed `color`/`length`/`number`/`font` parsing, strict pixel length parsing, empty tokens, equality/foreign implementations |
| [`ThemePolicyTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemePolicyTest.java) | Policy id/default/accent validation/copies, duplicate accent rejection, five-argument/default-null `alternateDefaultTheme`, paired value copy, alternate same-as-default/whitespace rejection, exactly-one provider resolution/no-provider/duplicate/null errors |
| [`ThemeRegistrationTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeRegistrationTest.java) | Annotation source/repeatable/type contract |
| [`ThemeRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeRegistrationProcessorTest.java) | Generated `NbFx/Themes/<id>` metadata, default LIGHT, repeatable container, discoverable processor, invalid/reserved/duplicate id, SYSTEM/invalid mode, invalid/missing stylesheet, bad display name rejection |
| [`ThemeTokenRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.theme/test/unit/src/org/netbeans/api/nbfx/theme/ThemeTokenRegistrationProcessorTest.java) | Processor discovered from `api.theme` and generates `NbFx/ThemeTokens/<id>` entry |

### `nbfx.api.layout`

| Test file | Proven behavior |
|---|---|
| [`LayoutIdTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/LayoutIdTest.java) | Built-in short forms, namespaced id round trips, malformed rejection |
| [`LayoutSpecTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/LayoutSpecTest.java) | Zero-content layout, nested splits, references, duplicate identities, defensive copies, divider endpoints/range/order, normalization/idempotence |
| [`LayoutXmlTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/LayoutXmlTest.java) | Deterministic round trips, inheritance, includes/ownership/depth/cycles, grammar/path diagnostics, unsafe XML/version rejection, literal `#key` preservation, rejected `style` attribute and Java-literal/hex-float numbers; standalone `readNode`/`writeNode` round trip, unknown namespaced ids, slot-root/duplicate/version rejection, deep-node support, and depth/count/byte limits |
| [`LayoutRegistryTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/LayoutRegistryTest.java) | Valid catalog reads, malformed skips, unknown-area group skips, dotted area folder ids via `getNameExt()` |
| [`LayoutRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/LayoutRegistrationProcessorTest.java) | Self-contained resource, compile-time `#key` resolution against source `Bundle.properties`, repeatable container, XML/id/duplicate/UTF-8/file-id validation |
| [`ViewAreaRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/ViewAreaRegistrationProcessorTest.java) | Area metadata equality, bundle checks, defaults/canonicalization/repeatability, invalid weight/id/duplicates |
| [`DockGroupRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.layout/test/unit/src/org/netbeans/api/nbfx/layout/DockGroupRegistrationProcessorTest.java) | Group metadata, inherited presentation/policy, repeatability/canonical area, invalid/duplicate ids |

### `nbfx.api.nodes`

| Test file | Proven behavior |
|---|---|
| [`ExplorerModelTest`](../../../nbfx-platform/nbfx.api.nodes/test/unit/src/org/netbeans/api/nbfx/nodes/ExplorerModelTest.java) | Node defaults/metadata/simple model, children snapshot immutability and change-only notification, failing listener isolation, `ChildFactory` headless tree, `ExplorerContext` copy/validation/duplicate-id rejection |

### `nbfx.api.content`

| Test file | Proven behavior |
|---|---|
| [`ContentVocabularyTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/ContentVocabularyTest.java) | Content id/kind values, namespace requirement, state payload copy/instance-key requirement |
| [`ContentContractTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/ContentContractTest.java) | Factory round trip, neutral/`SESSION_ONLY`/`FIXED` requirements, manager-driven `Content` contract (no `AutoCloseable`) |
| [`SourceContractTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/SourceContractTest.java) | `ContentSource` kind/lookup factories and null checks, `SourceHandler` default priority/acceptance, default `ContentManager.open(ContentSource)` unsupported rejection, file-free base content |
| [`TransferVocabularyTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/TransferVocabularyTest.java) | Transfer kind parsing, MOVE/COPY/LINK, all neutral placements |
| [`TransferContractTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/TransferContractTest.java) | Drop target/global fallback, target-kind parsing, decision effect/reason validation, request metadata |
| [`DropRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/DropRegistrationProcessorTest.java) | Handler layer generation, canonical source/target metadata, invalid sources/duplicates, service discovery |

### `nbfx.platform.content`

| Test file | Proven behavior |
|---|---|
| [`DefaultContentManagerTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManagerTest.java) | First-open active, id lookup, duplicate suppression, close/dispose, veto, active advancement/clear, `activate(id)`/`activate(null)` selection |
| [`ContentStateStoreTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/ContentStateStoreTest.java) | Opaque payload round trip, distinct instance keys, replacement, clear |
| [`DropRouterTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/DropRouterTest.java) | Target-priority routing, URI/text/node sources, first rejection without reevaluation, no-handler key, wrong target/source skips |
| [`SourceRouterTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/SourceRouterTest.java) | Source-kind routing, priority/class-name tie-breaking, `canHandle` filter, multi-content manager open, deterministic discovery, no-match empty, null/empty/duplicate handler-result rejection, runtime-failure wrapping (including predicate), exception pass-through |

### `nbfx.platform.product`

| Test file | Proven behavior |
|---|---|
| [`ProductDescriptorLoaderTest`](../../../nbfx-platform/nbfx.platform.product/test/unit/src/org/netbeans/modules/nbfx/platform/product/ProductDescriptorLoaderTest.java) | Complete descriptor to immutable `Product`, optional sections/empty defaults, file loading, missing/unsupported schema, unknown/wrong-type/duplicate keys, invalid URI/resource/association, non-module id, unquoted numeric version hint, empty/multi-document rejection with source/key diagnostics |
| [`ProductVariantDescriptorTest`](../../../nbfx-platform/nbfx.platform.product/test/unit/src/org/netbeans/modules/nbfx/platform/product/ProductVariantDescriptorTest.java) | Family/variant inheritance and whole-section replacement, id override resource-owner scoping, bad family/variant/cluster/kit shapes, `ProductDescriptorTool plan`/generate variant selection and properties escaping, CLI error diagnostics |
| [`ProductProviderGeneratorTest`](../../../nbfx-platform/nbfx.platform.product/test/unit/src/org/netbeans/modules/nbfx/platform/product/ProductProviderGeneratorTest.java) | Generated API-only `ProductProvider` source compiles and returns equal `Product`, invalid package/class names rejected, tool validates/generates output files |

### `nbfx.platform.docking`

Tests below moved from `nbfx.platform.workspace` with the module rename; their package is now `org.netbeans.modules.nbfx.platform.docking`.

| Test file | Proven behavior |
|---|---|
| [`FxWindowSystemTest`](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/FxWindowSystemTest.java) | Layer defaults, persisted override, stale/never pruning, geometry, save/reload, profile id, corrupt partial fallback, reset, phase guards, listener notification/discovery; schema 2 session round trip and safe options, legacy migration, incomplete/corrupt session fallback, unsupported future schema preservation, missing-active fallback, unreported/closed detached-window reconciliation, and main-only reset |
| [`DockAreaTest`](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/DockAreaTest.java) | Minimize/restore anchors, empty-pane lifecycle, keep-when-empty, tree application, maximize set-aside, main-row semantics, detach/redock validation |
| [`DockTreesTest`](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/DockTreesTest.java) | Derived/explicit dividers, flexible remainder, equal shares |
| [`WindowLayoutRegistryTest`](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/WindowLayoutRegistryTest.java) | Declared legacy tree read and empty-divider weight derivation |
| [`WindowEnvironmentTest`](../../../nbfx-platform/nbfx.platform.docking/test/unit/src/org/netbeans/modules/nbfx/platform/docking/WindowEnvironmentTest.java) | Safe default environment behavior |

### `nbfx.platform.shell`

| Test file | Proven behavior |
|---|---|
| [`WindowManagerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java) | Group/content operations, move selection preservation, unique group ids, close lifecycle, policy rejection (including restricted-policy float/redock/move routes and a11y announcements), into/before/after/split/edge/FLOAT, float/redock, hide/show/close, window enumeration, native floating close with `HIDE` and `REDOCK`, hidden redock/fallback without revealing MAIN, failed hidden redock keeping content live, group redock preserving the original split anchor, MAIN-group float as tabs in a new window, undo of MAIN float returning only still-open tabs, and separation of open versus showing windows for the window list |
| [`CustomWindowTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java) | Custom create/enumerate/close, `HIDE` close remaining managed, custom `REDOCK` rejection, remembered bounds across managers, explicit create showing a hidden stored window, provider-based automatic restore where provider options own presentation while persisted visibility/geometry apply, failed content saves preserving the last good payload, failed provider content closing/descriptor retention, missing/ambiguous-provider containment, invalid persisted `REDOCK` falling back to provider policy, product-created windows winning over restore, and long-id cleanup |
| [`DockUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockUndoTest.java) | Move/attach/split undo-redo, history invalidation by new edits/close/non-recordable relocation, group move as one gesture, root-only and minimized/floating group restore, root-only veto when other minimized content exists, float/split/edge/redock undo, pane-relocation and policy-refined undo, and rejected redo not restoring history |
| [`TabDropUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabDropUndoTest.java) | Pointer join/split/detach/group-float and context new-group/collapse actions record manager edits; policy refinement and stable content identity; no edit for a same-pane no-op drop |
| [`TabMoverUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabMoverUndoTest.java) | Confirmed keyboard content move and keyboard pane-join each record one undo edit |
| [`FocusControllerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/FocusControllerTest.java) | Starts on MAIN, follows focused window, clears the group before switching window, falls back to MAIN only when the active window disappears, publishes active window/group, clears/follows groups, keeps pane focus before/surviving floating window focus, and ignores an unavailable non-active window |
| [`PaneCapabilitiesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneCapabilitiesTest.java) | Neutral MAIN/editor, docked-view, detached, slide, and null-pane defaults; declared capabilities override defaults; empty declared set keeps defaults; detached editor panes do not maximize; MAIN pane can float as a group |
| [`SlidingRestoreTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SlidingRestoreTest.java) | Restore-all clears minimized availability; removing the focused docked pane publishes a fallback; maximize-only minimized panes do not enable restore-all |
| [`TabMoverTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabMoverTest.java) | Escape and explicit `cancelActive()` end keyboard move mode without changing the tab's pane |
| [`CloseConfirmationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CloseConfirmationTest.java) | Editors/diff tabs sharing one text are confirmed about once regardless of close order; independent texts are confirmed separately; Save offered only when every unsaved document `isSaveable()` distinguishes editable/changed-without-typing from locked documents |
| [`WindowActivationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowActivationTest.java) | `WindowActivation.show` shows the stage and calls `toFront()`; it does not assert `requestFocus()` |
| [`MainDockWindowTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MainDockWindowTest.java) | `MainDockWindow.close()` fires `WINDOW_CLOSE_REQUEST` and honors a close-request veto (stage remains showing) |
| [`PaneFocusTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PaneFocusTest.java) | Keyboard target selection for a view's content (tree/list/textfield, skipping hidden/disabled, null for presentational content); a view requested while another window/focus owner is active keeps keyboard when its window returns; one pane speaks as active on refocus |
| [`SplitHighlightTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SplitHighlightTest.java) | Search highlight toggled with a split clone focused updates both halves from Source toolbar and menu; bar button reflects shared document setting |
| [`TabPaneMinimumSizeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabPaneMinimumSizeTest.java) | Docked pane divider stops at selected tab content's least width/height, counts pane header on its side, re-measures when tab content changes/grows, handles content-bias, slide panel has no least size, and detached pane follows nothing |
| [`ExternalDropRoutingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ExternalDropRoutingTest.java) | Neutral `ExternalDrop` records route FILES/URIS/TEXT/NODES, preserve source priority/rejection, and ignore tab drags/navigator-owned targets |
| [`DefaultShellRegionHostTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHostTest.java) | Renamed from `ShellRegionHostImplTest`; stable wrappers, update/dispose, null/parented/failing contribution isolation, DOCK ownership, profile intersection, FX guard, duplicate roots/kind changes, overlay bounds/a11y, scoped actions with resolver-merged context, default-frame arrangement, toolbar container update/second-toolbar containment, legacy chrome ownership, off-FX frame close not poisoning disposal |
| [`CustomShellProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomShellProviderTest.java) | Runtime host/default services, duplicate-provider failure, omitted/raw DOCK rollback |
| [`ShellEmbeddingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellEmbeddingTest.java) | Embedded open without theme install (using `JavaFxTestSupport.windowsUnthemed()`), unparented root, stylesheet insertion/removal and host-owned retention, MAIN-stage absence, custom window dispose, active-runtime exclusion/reopen, product/frame composition, host-theme explicit scope and module resource resolution, invalid host-theme/property rollback, FX open/close guards, idempotent close; `liveHostThemeUpdatesRootAndCustomWindowScopes` covers root/custom-window scope and live theme switching, host-scene non-mutation, hide closing and show reapplying scope, embedding close cleanup; `liveHostThemeScopesDetachedStagesDialogsAndPopups` covers detached stages (including shell component sheet), shell dialogs, owned popups, live switching, hide/close scope cleanup, and host-scene non-mutation |
| [`ProductCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ProductCompositionTest.java) | Zero/one product resolution, duplicate providers and null products rejected |
| [`ShellProductCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProductCompositionTest.java) | Product drives title/style/icons/context, theme policy configured before frame creation, missing ThemePolicyProvider deterministic startup failure and theme-install rollback, missing product resources skipped |
| [`ShellProductBrandingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProductBrandingTest.java) | Product owns static identity/title/style/icons/min-size hooks; branding still owns behavioral hooks/live title/base restore/disposal |
| [`ShellBrandingOnlyTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellBrandingOnlyTest.java) | Branding-only path supplies title/style/icons/hooks without product |
| [`ModuleResourcesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ModuleResourcesTest.java) | Owner-module classloader resolution, missing module/disabled module/missing path returns null |
| [`ShellProfileStartupTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileStartupTest.java) | Product profile published before provider creation |
| [`ShellProfileSelectionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellProfileSelectionTest.java) | Neutral/hint/policy/explicit precedence, missing/duplicate product policy failure, pre-show decoration |
| [`ShellSmokeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSmokeTest.java) | Checks `ShellAppProvider` and manually builds tab panes, a dock area, and a view tab without IDE modules; full `ShellApplication` startup is covered by `AppShellConformanceTest` |
| [`ShellChromeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellChromeTest.java) | Empty chrome safety, default chrome creation, context lookup retention |
| [`ShellWindowProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellWindowProviderTest.java) | Provider/context expose the same window |
| [`ShellContentManagerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellContentManagerTest.java) | Per-shell content manager publication in lookup |
| [`ViewContentLifecycleTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ViewContentLifecycleTest.java) | View tabs publish open/close to content manager |
| [`EditorContentLifecycleTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/EditorContentLifecycleTest.java) | Editor tabs publish open/close to content manager |
| [`EditorContentTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/EditorContentTest.java) | Stable/distinct editor identities, adapter delegation, empty state, harmless close without context |
| [`ContentManagerServiceTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ContentManagerServiceTest.java) | Non-file editor documents: duplicate requests before/as tab is created coalesce to one tab; close/reopen does not dispose a live document; failed attach/dispose cleanup once; two editor areas coalesce; clone/tab failures cleaned; malformed/oversized `SavedDocument` ignored during restore |
| [`MultiViewTabTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java) | Editor-tab multi-view bar and lazy element creation; element open/show/active/close lifecycle; Source toolbar acting on the focused split half; document context fallback to file; failure isolation; toolbar overflow and fixed bar height; element buttons/icons; split staying in Source; `openElement` callback for new/already-open/coalesced/failed tabs; closing-tab races; missing icon logging; saved selected element; element request-active focus |
| [`NbfxTabPaneFloatTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPaneFloatTest.java) | Source-kind preservation, content preservation on redock/close, pre-show/hidden stage configuration, non-activating selection, detached-bars profile before show, stable/unique detached identity, slide drag-out not completed, normal close unregister |
| [`DockRuntimeIsolationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockRuntimeIsolationTest.java) | Separate runtime areas/panes, static-facade non-replacement on direct construction, isolated dispose, zero-content reset shape |
| [`DockingCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockingCompositionTest.java) | Area/lifecycle lookups use resolved composition |
| [`WindowCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowCompositionTest.java) | Role/area pane resolution, fallback role, weight-derived dividers, editor exclusion/order |
| [`WindowCompositionResolverTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowCompositionResolverTest.java) | Neutral layout without product, product layout by id, missing product layout fallback to neutral, legacy fallback when no layout/composition applies, duplicate product providers fail |
| [`LayoutCompositionTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/LayoutCompositionTest.java) | Neutral layout pane matching/retained extras, product kind fallback and synthesized ids, explicit match precedence over fallback, matched metadata/position/capability inheritance, extra group/slot placeholders, zero-content layout, unique valid ids, product local name not claiming editor, editor-area-without-MAIN rejection |
| [`DockRolesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DockRolesTest.java) | Layout-backed logical/runtime role mapping, neutral fallback mapping, unmapped legacy roles returning null |
| [`WindowPaneRegistryTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowPaneRegistryTest.java) | Product/platform pane discovery, reserved-role and editor-pane restrictions |
| [`WindowPaneProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowPaneProviderTest.java) | Wrong-role rejection, host factory context, priority selection |
| [`CustomPaneRegistrationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomPaneRegistrationTest.java) | Generated custom pane/area layer registration |
| [`SessionRestorerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java) | Restored view tabs move to the default view pane; effective floating options captured, hidden windows adopted/recaptured/redocked, hidden last-tab close releases resources, neutral visibility without a manager, persisted options applied before content hints, unknown profile fallback, undecorated chrome, pre-show profile resolution, one-window redock anchors, focus fallback, unique restored identities, saved identity reservation before dock shaping, redocked/floated capture, and session overrides for geometry/options |
| [`ShellIdentityReservationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellIdentityReservationTest.java) | A saved detached `DockGroupId` is reserved before product `prepare()` can allocate a pane |
| [`ShellSessionSnapshotTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java) | Session snapshot includes all live windows and keeps active, synthesizes missing MAIN, filters reserved/duplicate/non-canonical entries, captures safe options, and falls back to MAIN for a missing preferred active window |
| [`CustomWindowStateTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java) | Custom session round trip/pruning, safe options + payload, bounded keys/chunked long payloads, layout round trip/generations, malformed/oversized layout/payload fallback, legacy descriptor compat, sidecar cleanup, session-over-sidecar options, missing/infinite/invalid `REDOCK` entries, and snapshot-read failure handling |
| [`WindowChromeProfilesTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfilesTest.java) | Neutral/explicit profile resolution, content hint over product policy, unknown ids falling through, duplicate product/hint failure, and missing policy provider failure |
| [`WindowChromeRuntimeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeRuntimeTest.java) | Float resolves profile once and keeps it through undo/redo; effective profile reaches detached bars; mixed-group creation profile persists across selection change; float group uses the selected content hint; custom windows use effective profile/decoration; profile failure precedes float mutation |
| [`AppStateLayoutTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateLayoutTest.java) | Corrupt role handling, minimized/anchor/editor-kind round trips, pre-sliding compatibility, pruned-anchor remapping, saved non-file document state with arbitrary characters, detached floating-options/group-id/anchor round trips, malformed fallback, and preservation of newer `vN` detached options |
| [`AppStateEditorSettingsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateEditorSettingsTest.java) | Editor indentation persists with the session and is restored on the next run within the declared range |
| [`ShellMenuBarTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellMenuBarTest.java) | Dynamic sections, localized range updates/separators, submenus, profile/action-reference filtering, Configure Window separator, open-window list registration/separator, toggling command check items |
| [`ShellToolBarsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBarsTest.java) | Toolbar/item profile filters, drag handles, action-reference profiles, empty-bar skip, narrow-bar overflow to menu while still keyboard-reachable, toggling command shown pressed, wrapped rows/no-room line below, hidden bars leaving no gap, row height, drag preview/insertion, tooltips, small icons |
| [`ToolBarItemsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ToolBarItemsTest.java) | Registered vs user-edited items, per-bar persistence, late registered commands positioning, removal/return availability, separator normalization, invalid/unknown persisted bar state isolated, hold/release snapshot |
| [`ToolBarCustomizerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ToolBarCustomizerTest.java) | Category grouping/search/icons, add/remove/move/reset, own bar create/rename/delete/duplicates, drag on/off/between bars, empty-bar placeholder, OK/Cancel rollback, dialog failure rollback with suppressed cleanup, profile restrictions and detached-window ownership, no-icon exclusion, categoryless fallback |
| [`ShellCommandsProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java) | Document-scoped close/close-others commands; maximize/minimize/restore-minimized shortcuts and initial enablement; close/hide window enablement and accelerator choices; next/previous cycling wraps and follows showing-window count; open-window list starts at MAIN and is read-only; Close Other Windows enablement follows open/active windows; registered commands have no duplicate accelerators |
| [`ShellBrandingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellBrandingTest.java) | Priority selection, empty appearance defaults, deterministic ties |
| [`ShellIconProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellIconProviderTest.java) | Command icon precedence, provider fallback, null result |
| [`ViewTabsTitleTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ViewTabsTitleTest.java) | View title display and live title following |
| [`ViewManagerServiceTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ViewManagerServiceTest.java) | Open-view reporting/listener and kind filtering |
| [`NbfxGlobalContextProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProviderTest.java) | Active view/editor/navigator precedence and selection retention; global context carries active window/group; arbitrary `LookupComponent` content follows its lookup; empty lookup keeps the last selection |
| [`DefaultWindowEnvironmentTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowEnvironmentTest.java) | Late contribution discovery and detached window scope |
| [`WindowEnvironmentCapabilityTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowEnvironmentCapabilityTest.java) | Focused capability composition, tab-home precedence, detached bars context |
| [`DropAccessibilityTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibilityTest.java) | Accepted/rejected announcements and raw policy-key fallback |
| [`UiReadyTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/UiReadyTest.java) | Annotated UI-ready task dispatch |
| [`PlatformShellRegionsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PlatformShellRegionsTest.java) | Required neutral regions and exactly one DOCK |
| [`PlatformChromeFixtureTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/PlatformChromeFixtureTest.java) | Default shell shows generated platform contributions |
| [`AppShellConformanceTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppShellConformanceTest.java) | Platform-only classpath/startup/services fixture described above, including API-only output, template, and execution contract checks |

### Actions, views, editor, product, resources, layer, status, and theme

| Module / test | Proven behavior |
|---|---|
| [`ActionRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/ActionRegistrationProcessorTest.java) | One command with references across menu/toolbar/context/shell surfaces; metadata/hints; wrong type/duplicate rejection |
| [`ActionLayerReaderTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/ActionLayerReaderTest.java) | Ordering/ties, submenus, MIME/context/language/profile filters, null/blank/`all` profile wildcard, wrong-type isolation |
| [`LayerMenuBuilderTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/LayerMenuBuilderTest.java) | Ordered/nested items, unknown refs, context overrides, toggling command check item driven by `selectedProperty()`, canonical versus owned scoped commands, disposal/rollback |
| [`ContextSensitiveCommandTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/ContextSensitiveCommandTest.java) | Observed context changes, direct evaluation, explicit snapshot, listener rollback on failure |
| [`ActionRegistryImplTest`](../../../nbfx-platform/nbfx.platform.actions/test/unit/src/org/netbeans/modules/nbfx/platform/actions/ActionRegistryImplTest.java) | Layer-only loading, scoped document tracking, layer override/mismatch skip, provider fallback |
| [`ActionSurfaceAcceptanceTest`](../../../nbfx-platform/nbfx.platform.actions/test/unit/src/org/netbeans/modules/nbfx/platform/actions/ActionSurfaceAcceptanceTest.java) | Same command resolves from menu, toolbar, ribbon, and brand surface |
| [`ViewAreaTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/view/ViewAreaTest.java) | Legacy defaults with `views.DockLocation`, case-insensitive id lookup, location mapping, weight bounds |
| [`ViewRegistryTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/ViewRegistryTest.java) | Bottom area, metadata/order/window-system attributes, removed-location/layer fallback, find behavior |
| [`ViewAreaRegistryTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/ViewAreaRegistryTest.java) | Invalid weight skip, custom/default override |
| [`ViewContentTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/ViewContentTest.java) | Metadata/lifecycle adapter, `SESSION_ONLY` requirements, injective `contentId` escaping including escape-prefix collisions, blank-id fallback |
| [`ViewTabPaneTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/view/ViewTabPaneTest.java) | View inner-tab minimum width/height from selected content plus header, hidden header, side/orientation, content-bias, content growth re-measure, detached pane stops |
| [`ViewToolBarTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/view/ViewToolBarTest.java) | View toolbar minimum size keeps buttons and drops trailing labels/spacers, menu room only when overflow exists, controls count at bar size, hidden/managed rules, separators, vertical bar behavior |
| [`ViewsProcessorTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/ViewsProcessorTest.java) | View/area/pane/window-layout/dynamic-menu generation, wrong SPI rejection |
| [`NodeViewContractTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/NodeViewContractTest.java) | Four `NodeView.Kind` values, default context-menu builder functional contract, default factory discovery through platform service, default `dispose`/interface shape |
| [`TabPaneActivationTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/TabPaneActivationTest.java) | Style class and `active` pseudo-class follow scene focus owner, including tab replacement, pane leaving/re-entering scene, and moving between marked panes |
| [`NavigatorRevealerTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/view/NavigatorRevealerTest.java) | Indexed reveal does not fall back to unindexed provider |
| [`ThemedImageViewTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/icons/ThemedImageViewTest.java) | Dark icon name placement with/without extension |
| [`MultiViewsTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/api/nbfx/multiview/MultiViewsTest.java) | Layer registry ordering across exact/base/every-type MIME inheritance, nearest duplicate id wins, metadata-only descriptions, `Lookup`/no-arg construction and failure null, cache invalidation after layer change |
| [`MultiViewElementRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/api/nbfx/multiview/MultiViewElementRegistrationProcessorTest.java) | Per-MIME entries under `NbFx/MultiViews`, duplicate MIME dedup, default class id/display bundle/optional icon/position, rejects non-element/uncreatable/missing/invalid MIME and invalid ids |
| [`EditorSettingsTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/api/nbfx/editor/EditorSettingsTest.java) | Indentation clamped to `MIN_INDENTATION`–`MAX_INDENTATION` (`1`–`8`), default 4 |
| [`DecoratorMarksTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/spi/nbfx/editor/DecoratorMarksTest.java) | Marks model for diagnostics/occurrences/search: ordering, line queries, analyzing flag/listener, mark invalidation on text edits and following line moves |
| `nbfx.platform.editor` tests (`CodeEditorBandsTest`, `GutterGlyphsTest`, `EditorSettingsImpl`/close suites) | Line bands, top-of-view scroll, `LineNote` gutter column width/one-note-per-line/lifecycle/following edits and line breaks-to-spaces, diagnostic/to-note gutter glyphs; save/close behavior distinguishes `isSaveable()` in merge/conflict scenarios (`nbfx.ide.diff`/`nbfx.ide.vcs` suites) |
| [`ProductTest`](../../../nbfx-platform/nbfx.api.product/test/unit/src/org/netbeans/api/nbfx/product/ProductTest.java) | Defensive copies, identity/URI/token validation, required DesktopAssociation discriminator, default ids/desktop associations |
| [`ProductProviderTest`](../../../nbfx-platform/nbfx.api.product/test/unit/src/org/netbeans/api/nbfx/product/ProductProviderTest.java) | Exactly-one resolution, missing/duplicate/null failure, no priority |
| [`ResourceRefTest`](../../../nbfx-platform/nbfx.api.resources/test/unit/src/org/netbeans/api/nbfx/resources/ResourceRefTest.java) | Module/path storage and blank/absolute/backslash/NUL/dot-segment rejection |
| [`LayerInstancesTest`](../../../nbfx-platform/nbfx.api.layer/test/unit/src/org/netbeans/api/nbfx/layer/LayerInstancesTest.java) | Position ordering, wrong/missing/factory skips, metadata retention, no instantiation during discovery, warn-once |
| [`StatusElementRegistryTest`](../../../nbfx-platform/nbfx.api.status/test/unit/src/org/netbeans/api/nbfx/status/StatusElementRegistryTest.java) | Slot/position/id ordering, shell lookup initialization, layer attributes |
| [`StatusRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.status/test/unit/src/org/netbeans/api/nbfx/status/StatusRegistrationProcessorTest.java) | Status fragment generation and wrong SPI rejection |
| [`StatusMessageTest`](../../../nbfx-platform/nbfx.platform.status/test/unit/src/org/netbeans/modules/nbfx/platform/status/StatusMessageTest.java) | Current transient message and listener notification/clear |
| [`MenusTest`](../../../nbfx-platform/nbfx.platform.menus/test/unit/src/org/netbeans/modules/nbfx/platform/menus/MenusTest.java) | Generated top-level menu bundle titles |
| [`NbfxThemeTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeTest.java) | Bundled schemes/names/resources, platform defaults, common stylesheet order, token default coverage |
| [`ThemeManagerTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeManagerTest.java) | Registered theme discovery/application/scopes/policies, removal cleanup/reapply, manager observables/modes/accents, install/dispose/attachIfInstalled, product policy seeding/preservation/fixed enforcement/invalid rollback, SYSTEM mode, paired `alternateDefaultTheme` defaults following OS scheme and concrete modes without becoming user choices, explicit user theme preserved across OS changes, editing a user theme invalidating cached tokens, menu constraints, malformed token isolation, manager-following/explicit scopes and host resource preservation, FX guards |
| [`ThemeRegistrationParityTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistrationParityTest.java) | Compile-time `ThemeRegistrationProcessor` validators and runtime `ThemeRegistrationSupport` validators agree for ids, stylesheet paths, display names, blanks, control characters, and nulls |
| [`DefaultThemeTokensTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/DefaultThemeTokensTest.java) | Token parsing runs on the background executor, cache hits reuse the same future keyed by theme/accent/mode, different accents have separate entries, and `invalidateAll()` forces a fresh parse |
| [`ThemeRegistryTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeRegistryTest.java) | Valid registered theme metadata, blank display-name derivation, malformed/reserved/bundled-collision skips, lookup cache invalidation on add/attribute-change/delete |
| [`ThemeResourcesTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/impl/ThemeResourcesTest.java) | Built-in theme resources resolve through `platform.theme`, external registered resources through owning module |
| [`NbfxThemeInstallTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/NbfxThemeInstallTest.java) | Idempotent install, first-notification/mid-install rollback, off-FX deferred install identity/dispose behavior, per-window failure isolation (including `Error`), dispose listener-failure cleanup; opts out of automatic test-window theming with `JavaFxTestSupport.windowsUnthemed()` |
| [`ThemeContrastTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeContrastTest.java) | Every bundled theme text/fill pair at WCAG AA 4.5:1, accent-as-text/hover rules, occurrence mark hue distinct from search/warning/error, tooltip/neutral/diff tab pairs, WCAG contrast helper |
| [`ThemeTableHeaderTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeTableHeaderTest.java) | Table/tree-table column headers use theme canvas/border/text/regular font in light and dark themes |
| [`ThemeSpinnerTest`](../../../nbfx-platform/nbfx.platform.theme/test/unit/src/org/netbeans/modules/nbfx/platform/theme/ThemeSpinnerTest.java) | Spinner number right-aligned with themed chevron placement/color/shape at varied heights |

### `nbfx.platform.nodes`

| Test file | Proven behavior |
|---|---|
| [`DefaultNodeViewTest`](../../../nbfx-platform/nbfx.platform.nodes/test/unit/src/org/netbeans/modules/nbfx/platform/nodes/DefaultNodeViewTest.java) | Tree/list/table/tree-table controls, one Name column, lazy tree expansion and child updates preserving selection/expansion, multiple selection and `ExplorerContext` lookup/focus owner, factory service discovery, owner-module icon resolution and dark variants, missing-resource skip, context-menu builder failure isolation, disposal/FX guards |

### Adjacent execution, terminal, templates, and wizard suites

These platform modules are adjacent to the shell and are test dependencies of the shell conformance fixture; their suites run through the same `test-unit` discovery when those modules are selected.

| Module / test | Proven behavior |
|---|---|
| [`ExecutionDescriptorTest`](../../../nbfx-platform/nbfx.api.execution/test/unit/src/org/netbeans/api/nbfx/execution/ExecutionDescriptorTest.java) | Immutable execution descriptors, command/directory validation, environment/merged-error/PTY options, immutable copies, equality/hash |
| [`ProcessExecutionServiceTest`](../../../nbfx-platform/nbfx.platform.execution/test/unit/src/org/netbeans/modules/nbfx/platform/execution/ProcessExecutionServiceTest.java) | Process start/output/end callbacks on pipes, environment/working directory/exit value, input writing/closure, stopping process trees, start errors |
| [`PtyExecutionTest`](../../../nbfx-platform/nbfx.platform.execution/test/unit/src/org/netbeans/modules/nbfx/platform/execution/PtyExecutionTest.java), [`ConPtyExecutionTest`](../../../nbfx-platform/nbfx.platform.execution/test/unit/src/org/netbeans/modules/nbfx/platform/execution/ConPtyExecutionTest.java) | POSIX pseudo-terminal and Windows ConPTY execution behavior, quoting/arguments, terminal size/resize, typed input, interrupt, stop, failure |
| [`TerminalEmulatorTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/TerminalEmulatorTest.java), [`TerminalSessionTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/TerminalSessionTest.java) | VT parsing/emulation, screen/cursor/scrollback/colors, key/input/report sequences, terminal session lifecycle and working directory |
| [`TerminalLinksTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/TerminalLinksTest.java), [`TerminalViewTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/TerminalViewTest.java), [`TerminalPaneTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/TerminalPaneTest.java) | Address/file links and wrapped paths, terminal view rendering/input/selection/find/resize/mouse/links, pane tabs/new/close/title/context-menu/options |
| [`WorkingDirectoryTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/WorkingDirectoryTest.java), [`TerminalSettingsTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/TerminalSettingsTest.java), [`KeyEncoderTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/KeyEncoderTest.java), [`MouseEncoderTest`](../../../nbfx-platform/nbfx.platform.terminal/test/unit/src/org/netbeans/modules/nbfx/platform/terminal/MouseEncoderTest.java) | OSC 7/process working-directory discovery, persisted terminal settings/font/colors/history, key/modifier encoding, mouse report encoding |
| [`TemplateContractTest`](../../../nbfx-platform/nbfx.api.templates/test/unit/src/org/netbeans/api/nbfx/templates/TemplateContractTest.java) | Template name/extension, project kind matching, recursive category filtering, immutable requests |
| [`TemplateServiceTest`](../../../nbfx-platform/nbfx.platform.templates/test/unit/src/org/netbeans/modules/nbfx/platform/templates/TemplateServiceTest.java) | Platform template registry/categories and creation from templates, name conflicts, folder/file creation, freemarker parameters |
| [`WizardRegistryTest`](../../../nbfx-platform/nbfx.api.wizard/test/unit/src/org/netbeans/api/nbfx/wizard/WizardRegistryTest.java), [`WizardRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.wizard/test/unit/src/org/netbeans/api/nbfx/wizard/WizardRegistrationProcessorTest.java), [`WizardDefaultsTest`](../../../nbfx-platform/nbfx.api.wizard/test/unit/src/org/netbeans/api/nbfx/wizard/WizardDefaultsTest.java) | Wizard metadata discovery/order/fresh instances, registration generation/validation, default panel/wizard contract methods and `WizardMessage` factory values |
| [`WizardDialogTest`](../../../nbfx-platform/nbfx.platform.wizard/test/unit/src/org/netbeans/modules/nbfx/platform/wizard/WizardDialogTest.java) | Follows validity as input changes, message/step display, dependent pages recomputed, Finish executes only when Finish closes the dialog, initial text focus/selection |

### IDE workbench integration

| Test file | Proven behavior |
|---|---|
| [`AppChromeTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/AppChromeTest.java) | IDE main window uses generic layer/contribution chrome and registered commands have no duplicate accelerators |
| [`SessionRestoreIdePathsTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/SessionRestoreIdePathsTest.java) | IDE restores its versioned window session when no projects are open, project folders are gone, or project restore is aborted |
| [`DetachedBarsTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/DetachedBarsTest.java) | Detached profile/menu/toolbar narrowing, static action-reference profile filtering, drag-handle suppression, and View-menu toolbar toggles |
| [`NavigatorPaneProviderTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/NavigatorPaneProviderTest.java) | First-run navigator provider tab attachment |
| [`ProjectStateTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/ProjectStateTest.java) | Legacy single-project migration, shared tree state, recents/project/tree round trip |
| [`IdeShellCommandResolverTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/IdeShellCommandResolverTest.java) | Scoped command caching/disposal and registry fallback |
| [`ScenarioTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/ScenarioTest.java) | Headless open/edit/build/run/commit scenario |

## 26.6 Purity, API, layer, and delivery guards

| Guard | Enforces | Important limit |
|---|---|---|
| `check-sources` | No forbidden Swing/AWT/legacy OpenIDE/window imports in nbfx main sources, with two named exclusions | Textual import scan |
| `check-java-source` | Java semantic API imports only in policy-allowed modules | Policy-based |
| `check-dependencies` | No forbidden module dependencies, with two named IDE bridge exclusions | XML textual scan |
| `check-jars` | No `javax/swing/` or `java/awt/` classes bundled in nbfx jars | Built-artifact scan |
| `check-packaging` | No `core.windows` jar/locale jar in selected clusters | File-name/path scan |
| `NamingGuard` | Public naming conventions | Static source analysis |
| `NamespaceGuard` | Namespace/package split rules | Static source analysis |
| `BaselineGuard` | Repository baseline constraints | Static source analysis |
| `LoggingGuard` | Logging conventions | Static source analysis |
| `LanguageGuard` | Language registry boundaries | Static source analysis |
| `LayerGuard --layers` | No upward cluster edges; permits declared `java → javafx` sibling edge | Module dependency graph only |
| `LayerGuard --api` | `nbfx.api.*` modules do not depend on implementation modules (except libs) | Does not prove target acyclic domain graph |
| `AppShellGuard` | Platform main sources contain no IDE/project/Java/parsing imports; `api.shell` also excludes editor/platform implementation imports | Textual source scan; tests excluded from main-source rule |
| `BundleGuard` | Bundle-key conventions | Static source analysis |
| `PlatformDeliveryGuard` | Platform config has no nbfx IDE/Java clusters; platform jar names have no IDE/Java prefix; shell jar exists | Jar names, not class dependency closure |
| `check-figures` | Generated plan figures match tree | Documentation count guard |
| `check-api` | Exported packages/public top-level types match `docs/plan/api-snapshot.txt` | Type-level only; not method signatures or binary compatibility |

`ApiSnapshot` explicitly states that method compatibility is handled by `apichanges.xml` until sigtest is enabled. The current snapshot includes Legacy shell APIs and the static theme implementation; it is not the final CJAP API freeze.

Sources: [`check-purity.xml`](../../../check-purity.xml), [`LayerGuard.java`](../../../nbfx-tests/tools/LayerGuard.java), [`AppShellGuard.java`](../../../nbfx-tests/tools/AppShellGuard.java), [`PlatformDeliveryGuard.java`](../../../nbfx-tests/tools/PlatformDeliveryGuard.java), [`ApiSnapshot.java`](../../../docs/plan/tools/ApiSnapshot.java), [`api-snapshot.txt`](../../../docs/plan/api-snapshot.txt).

## 26.7 Coverage gaps and non-claims

The baseline tests do **not** establish the following target behaviors:

- `ShellRuntime` per-application ownership or removal of process-wide registries/facades; embedded and standalone shells cannot run concurrently in one JVM.
- Full target live-dock construction: first-run `LayoutSpec` composition through `LayoutRegistry`/`LayoutComposition` and `DockRoles` is covered, but the current runtime maps layout areas onto the legacy permanent-pane model, treats extra groups/slots as startup placeholders, and still falls back to legacy `WindowLayouts`/`ViewArea` weights for unresolvable/uncomposable layouts. Standalone area/group catalogs are read independently by `LayoutRegistry`.
- A public/renamed `WindowStateStore` owner separate from `ViewStateStore`, a one-time migration beyond the current schema-1 backup path, or production `ContentStateStore` wiring. `SessionState`/schema 2 itself round-trips and migrates the legacy main backup defensively.
- Complete MAIN/FLOATING/CUSTOM per-window **frame** composition: floating/custom profile/decoration/option resolution and restore are covered, but each window does not yet build its own declarative frame/region host/theme attachment.
- `WindowClosePolicy` exists and has unit coverage, including persisted safe close policy and `CloseConfirmation` deduplication of shared editor text/saveability, but owner-window close propagation, complete dirty-content veto behavior for floating `REDOCK`/custom `CLOSE_CONTENT`, and the target default floating `REDOCK` remain incomplete. The actual 11-argument/default policy is `CLOSE_CONTENT`; custom `CLOSE_CONTENT` still directly closes `WindowContent`; floating `REDOCK` bypasses normal dirty confirmation.
- Close-policy edge cases not proved by tests: native custom-window close/programmatic-close races, multi-tab `REDOCK` with mixed home targets beyond the covered fallback/anchor cases, and every no-destination path. `MainDockWindowTest` covers main close-request veto, not full OS shutdown interaction.
- `WindowActivation.show` calls `requestFocus()` in source, but `WindowActivationTest` proves only show/`toFront`; actual OS focus acquisition is not established. `TabMover` listens for window focus loss, but `TabMoverTest` proves only Escape/explicit cancellation, not real focus-loss delivery.
- `ExternalDropRoutingTest` constructs neutral records directly. It does not prove `ExternalDrop.from(DragEvent)`, real `Dragboard` behavior, private `application/x-nbfx-files` precedence or returned-list immutability in `FileDragAndDrop.localFilesFrom`, whitespace-only TEXT, a tab drag carrying title TEXT, an earlier synthetic `drop.no-handler` masking a later real rejection, discovery order, or end-to-end JavaFX drag/drop.
- Production construction/wiring of `DockPolicySpec` resolvers from runtime content kinds and group roles. Registered `DockPolicy` services (including product-provided `fromSpec` policies) are enforced on programmatic and pointer/keyboard paths; tests cover rejection/refinement, refusal, and accessibility announcements, not a platform-built spec.
- A **public** focus model or full three-fact (OS activation + logical selection + keyboard focus) restoration across every window/overlay transition. The internal `FocusController`, `ActiveWindowContext` observables, `PaneFocusTest` keyboard targeting, and fallback paths are covered headlessly; real OS activation is not.
- Multi-view/toolbar tests are headless: they do not prove real OS drag/drop, native window focus, or end-to-end target `ViewManager` integration; `MultiViewTabTest` exercises the shell's editor-tab host and Source toolbar. Toolbar customization tests cover model/dialog/drag semantics without physical OS dragboards.
- `OverlayHost`, anchored HUD lifecycle, pass-through/HUD/interactive input rules, or `ShellFrame.overlays()`.
- Arbitrary `Content` docking independent of view/editor tab adapters.
- Production target ordering and end-to-end drop routing, global fallback wiring, Escape cancel, or handler exception containment. Source priority is covered by `ExternalDropRoutingTest`, and target priority by `DropRouterTest`.
- Host-theme scoping beyond the embedding's ownership: `ShellEmbeddingTest` proves live `HostTheme` scoping for the embedded root, custom/detached windows, shell dialogs, and popups owned by embedded content, including hide/close cleanup and host-scene non-mutation, but not arbitrary host-created windows/dialogs/popups. The internal `NbfxTheme` static engine remains behind `ThemeManager`.
- Production source-routing wiring: `SourceContractTest`/`SourceRouterTest` prove `ContentSource`/`SourceHandler`/`SourceRouter` and default manager routing, but no production `SourceHandler` exists and shell/editor open call sites still use editor `ContentManager.openFile`/`openElement`; source routing is not connected to `DropRouter`.
- Explorer/NodeView production integration: `DefaultNodeViewTest`/`NodeViewContractTest` cover headless model/renderer behavior, but not custom cell factories, badges, drag-and-drop, inline rename, grouping/filtering/sorting, layer-backed context menus, or migration of every explorer panel.
- Target status scopes beyond the window status bar.
- Workspace/settings/diagnostics/plugin lifecycle and multiple simultaneous product runtimes.
- Full target a11y, RTL, high-contrast, reduced-motion, performance, leak, or multi-monitor acceptance. The high-contrast theme's contrast tokens are covered; target multi-monitor/native geometry is not.

The target test matrix in the [implementation plan](../../plan/cjap-shell-ui-implementation.md) remains a requirement list, not evidence that those tests exist here.

Continue with [current-to-target migration](27-current-to-target-migration.md) for sequencing, or [glossary and source index](28-glossary-and-source-index.md) for the complete file map.
