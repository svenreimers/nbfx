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
# 19. Content, view, and editor lifecycle

This chapter describes the content lifecycle at baseline `6d8f3767df`. The important distinction is
between the **generic content model**, the **per-shell generic manager**, and the older
**editor-tab manager** that happens to have the same simple class name. It also covers multi-view
editor tabs, the `SourceElement`, splits, and fileless document restoration.

Navigation: [previous: branding, theming, status, and overlays](18-branding-theming-status-and-overlays.md) ·
[next: drag and drop](20-drag-and-drop.md) · [manual home](README.md)

## 19.1 Current status

| Area | Status | Baseline behavior |
|---|---|---|
| Generic `Content`, identity, state, requirements, and factory contracts | **Implemented** | Public immutable/value contracts and tests exist. `Content` is no longer `AutoCloseable`; lifecycle methods stay explicit. |
| `DefaultContentManager` open set, close veto, close/dispose, active value, activation | **Implemented** | Lock-based per-shell manager (`Object lock`, not `synchronized` methods) with `open`, `close`, `find`, `openContent`, `activate`, and observable `activeContent`. |
| One generic manager per `ShellApplication`, published in its lookup | **Implemented** | Shell constructs it, passes same instance to `DefaultWindowManager`, and publishes `activate`/selection synchronization from the active pane bridge. |
| `ViewContent` and internal `EditorContent` adapters | **Implemented** | Both are `SESSION_ONLY`; `ViewContent` has a public deterministic (not fully injective) `_hex` id encoder and public getters/constructor. |
| Editor file/tab operations and element opening through `org.netbeans.api.nbfx.editor.ContentManager` | **Implemented/Legacy naming** | File-oriented interface now has `openElement` overloads, `openDocument`, and `opensDocuments`, and supports closing/arriving deduplication. |
| Multi-view editor tabs (`MultiViews` API, `MultiViewElement`/`MultiViewDescription`/callback/registration SPI, processor, `MultiViewTab`, `SourceElement`) | **Implemented** | Registered elements are lazily created per tab, show their own toolbar, follow showing/hidden/active lifecycle, and support tabs that save the selected element. |
| Editor split tabs (`EditorSplit`) | **Implemented** | Clone split only for documents that can be cloned (file-backed); split remembers which half last held keyboard focus and returns focus there. |
| Fileless `DOCUMENT` tab persistence (`SavedDocument`, `DocumentRestorer`, `TabKind.DOCUMENT`) | **Implemented** | `EditorDocument.getSavedState()` drives persistence and restore; restorer opens through `openDocument`; tab is re-matched by saved state. |
| `CloseConfirmation` shared-content suppression | **Implemented** | Symmetric `sharesContentWith` checks suppress duplicate prompts across clones, file editors and diff documents. |
| Manager-driven source routing and generic `ContentFactory` discovery in the shell | **Partial** | `ContentSource`, `SourceHandler`, `SourceRouter`, and `ContentManager.open(ContentSource)` are landed in `api.content 1.7`/`platform.content`, with `DefaultContentManager` opening returned contents. No production handler or shell/editor call-site wiring exists yet; see [content sources](33-content-sources-and-routing.md). |
| Automatic generic `ContentStateStore` session integration | **Target only** | The store works and skips corrupt entries, but the shell does not save/restore generic `ContentState` through it. |
| Custom-window `WindowContent.saveState()` and session sidecars | **Implemented** | Session capture reads each live custom-window content state; payload/layout are stored in custom-window sidecars and restored through a product provider. |

## 19.2 Generic content contracts

The public type is
[`org.netbeans.api.nbfx.content.Content`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/Content.java):

```java
public interface Content extends Lookup.Provider {
    ContentId id();
    String instanceKey();
    ContentKind kind();
    String title();
    Node node();
    ContentRequirements requirements();
    boolean canClose();
    void close();
    ContentState saveState();
    void dispose();
}
```

`Content` extends only `Lookup.Provider` (no `AutoCloseable`); `getLookup()` is inherited. Lifecycle
remains explicit through `close()`/`dispose()`.

| Member | Current contract |
|---|---|
| `id()` | Stable `ContentId`; the manager indexes the open set by this value. |
| `instanceKey()` | Stable, nonblank discriminator within an identity. Store keys include it, although the manager's open set is keyed by `id()` only. |
| `kind()` | Extensible `ContentKind` (`EDITOR`, `VIEW`, `OUTPUT`, `TERMINAL`, `CANVAS`, or namespaced product kind). |
| `title()` | Already-localized user-visible title. |
| `node()` | Stable JavaFX node. Hosts reparent the same node on move/float/redock and on multi-view/presentation changes; never recreate content for a presentation change. |
| `getLookup()` | Content/action context. |
| `requirements()` | Host/store hints; see the enforcement gap below. |
| `canClose()` | Close veto; checked before the manager removes content. |
| `close()` | Releases editing resources but preserves what `saveState()` needs. Not final disposal. |
| `saveState()` | Non-null recreation state; callable after `close()` and before `dispose()`. |
| `dispose()` | Final resource release; node must not be used afterwards. |

Removing a node from a host is **not** content close. `ContentManager` owns close/dispose; a host must
not call them merely because a node was detached.

### Identity, kind, state, requirements

- [`ContentId`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentId.java)
  is a record with `namespace` and `name`, both matching `[A-Za-z0-9][A-Za-z0-9._-]*`. The complete
  input is trimmed before parsing; internal whitespace and other punctuation are rejected with
  `IllegalArgumentException`.
- [`ContentKind.of`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentKind.java)
  accepts case-insensitive built-in short/canonical forms; product kinds must be namespaced.
- [`ContentState`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentState.java)
  requires a non-null id, a nonblank instance key, and a non-null payload; payload is defensively
  copied with `Map.copyOf`.
- [`ContentRequirements`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentRequirements.java):

| Constant | `closable` | `persistable` |
|---|---:|---:|
| `DEFAULT` | `true` | `true` |
| `SESSION_ONLY` | `true` | `false` |
| `FIXED` | `false` | `false` |

`DefaultContentManager.close` checks `content.canClose()` but does not itself inspect
`requirements().closable()` or `requirements().persistable()`. `ViewContent` and `EditorContent` now
return `SESSION_ONLY` so future persistence does not treat their empty adapter payload as editor
state; they remain closable. A product declaring `FIXED` must still make `canClose()` return `false`
if it wants close vetoed. Session persistence of editors uses window layout plus
`EditorDocument.getSavedState()` for fileless documents, not generic `ContentRequirements`.

### Factory contract

[`ContentFactory`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentFactory.java)
supports `create(ContentState)` and `capture(Content)` and `ContentCreationException` has checked
failure semantics. The generic shell manager still accepts ready-made content only; no shell code
discovers factories or calls `capture`/`create` automatically.

## 19.3 The two `ContentManager` interfaces

Do not resolve both by an ambiguous import.

| Concern | `org.netbeans.api.nbfx.content.ContentManager` | `org.netbeans.api.nbfx.editor.ContentManager` |
|---|---|---|
| Status | Generic lifecycle manager | Legacy-named editor-tab facade, now with multiview and fileless-document operations |
| Main input | Ready-made `Content` | `FileObject`, `EditorDocument` |
| Open | `open(Content)` | `openFile(FileObject, Node)`, `openFile(FileObject, int, int)`, `openElement(FileObject, String)`, `openElement(FileObject, String, Consumer<Boolean>)`, `openDocument(EditorDocument, Node)` |
| Capability query | — | `opensDocuments()` reports whether `openDocument` is supported |
| Close | `close(Content)` with `canClose()` veto | `closeDocument`, `closeFile`, `closeAll`, delete-file/folder helpers |
| Query | `find(ContentId)`, `openContent()`, `activeContent()` | main-pane documents, active file/document, `documentForFile`, `mainPaneActiveDocument()` |
| Other | `activate(ContentId)` | clone, range selection, focus, multiview element selection, file deletion |
| Runtime implementation | Per-shell `DefaultContentManager` | Global `@ServiceProvider` `ContentManagerService` |

The complete legacy/editor signature is in
[`api.editor.ContentManager`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/api/nbfx/editor/ContentManager.java).
`ContentManagerService` creates/opens the main `NbfxTabPane`, registers documents with `EditorContext`,
installs `MultiViewTab` when registered elements warrant it, and restores fileless documents through
`DocumentRestorer`. It does not implement the generic interface.

```java
org.netbeans.api.nbfx.content.ContentManager lifecycle =
        shellLookup.lookup(org.netbeans.api.nbfx.content.ContentManager.class);
org.netbeans.api.nbfx.editor.ContentManager editors =
        Lookup.getDefault().lookup(org.netbeans.api.nbfx.editor.ContentManager.class);
```

The generic manager is per-shell; editor manager is resolved from global lookup.

## 19.4 Per-shell ownership and active-pane synchronization

`ShellApplication` owns one `DefaultContentManager` field and one `DefaultWindowManager` built with
that manager. Its default `shellLookup()` contains:

```text
Lookups.fixed(this ShellApplication/ShellWindow, WindowManager, generic ContentManager)
    + Lookup.getDefault()
```

`DefaultContentManager` is lock-based:

```java
private final Object lock = new Object();
private final Map<ContentId, Content> open = new LinkedHashMap<>();
private final ReadOnlyObjectWrapper<Content> active = new ReadOnlyObjectWrapper<>();
```

Open/close/find/openContent/activate mutate the map under `lock`; JavaFX property updates
(`active.set(...)`) occur outside the lock after new state is decided. It is not implemented with
`synchronized` method monitors, so callbacks/listeners cannot hold the manager lock.

### Selection synchronization (stale gap removed)

The previous gap where selecting another tab did not update `activeContent()` is closed:

- `ShellApplication.installActiveComponentBridge` listens to pane selection/focus changes via
  `NbfxTabPane.addActivePaneListener`.
- For a changed pane it calls `ActiveComponents.publish(components, pane)` and then
  `activateContent(pane)`.
- `activateContent(pane)` takes the pane's selected tab and calls
  `NbfxTabPane.contentIdForTab(tab).ifPresent(contentManager::activate)`.
- `NbfxTabPane.contentIdForTab` derives the view id through `ViewContent.contentId(viewId)` and the
  editor identity through `new EditorContent(document).id()`, both matching identities the adapters
  open with.
- Focus-owner changes inside the dock area re-publish the focused pane, so selecting a split half or
  clicking another pane also updates active component/content.
- `DefaultWindowManager.select`/tab selection and `NbfxTabPane.selectTabAndMoveToFront` trigger the
  same active-pane notification path.

Consequences: selecting tab B activates its content; closing the active tab advances to the
remaining active/open content per manager rules; `activeContent()` no longer stays at the first
opened content after a user tab switch. The manager still has no close-all/dispose method; shell
`stop()` removes lifecycle listeners and does not close arbitrary generic content.

```mermaid
sequenceDiagram
    participant Launcher
    participant Shell as ShellApplication
    participant CM as DefaultContentManager
    participant WM as DefaultWindowManager
    participant Tabs as NbfxTabPane
    participant View as ViewContent/MultiViewTab
    participant Editor as EditorContent

    Launcher->>Shell: start(Stage) on FX
    Shell->>Shell: bind view/editor lifecycles; theme install
    Shell->>Tabs: tab selected/focused
    Tabs->>View: ViewTabs.create -> notifyViewOpened
    View-->>CM: open(new ViewContent(view))
    Tabs->>Editor: createTab -> notifyEditorOpened
    Editor-->>CM: open(new EditorContent(document))
    Tabs->>Shell: active pane listener
    Shell->>CM: activate(contentIdForTab(selected))
    Note over CM: lock map update; active property set outside lock
    Tabs->>Tabs: close tab / deferred close
    Tabs-->>CM: close(ViewContent/EditorContent)
    CM->>View: close() -> viewClosed
    CM->>Editor: close() -> EditorContext.unregister
    CM->>View: dispose() (adapter no-op)
    CM->>Editor: dispose() (adapter no-op)
```

## 19.5 `DefaultContentManager` algorithms

Implementation:
[`DefaultContentManager`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManager.java).

### Open

```text
open(content)
  requireNonNull(content)
  synchronized(lock):
    if open contains content.id(): return
    put(id, content) in LinkedHashMap insertion order
    if active.get() == null: remember content to activate
  outside lock: if remembered, active.set(content)
```

- First content becomes active; later opens do not steal active status.
- Duplicate identity is ignored even with a different instance key/provider instance; the ignored
  object was never registered, so closing original cannot affect it.
- `open` creates no tab, attaches no node, and performs no source/factory routing.

### Activate

```text
activate(id)
  if id == null: clear active to null if not already null
  synchronized(lock):
    if open.get(id) == null or active.get() == selected: return
  outside lock: active.set(selected)
```

Activating an unknown id is ignored. Activating `null` is an explicit way to publish no active
content. Active changes publish through `activeContent()`'s read-only observable.

### Close

```text
close(content)
  if content == null or !content.canClose(): return
  synchronized(lock):
    if open.get(content.id()) != content: return
    remove id
    if active.get() == content:
      nextActive = first remaining LinkedHashMap value, or null
  outside lock:
    if content was active or nextActive != null: active.set(nextActive)
  try content.close() finally content.dispose()
```

- Identity comparison of registered value prevents a stale adapter from closing a replacement.
- `canClose()` is evaluated before lock/removal; if `canClose()` throws, state is unchanged.
- Removal and active advancement occur before `close()`/`dispose()`. `dispose()` runs in `finally`
  even if `close()` throws; if both throw, the `finally` exception replaces the close exception.
- Active fallback is open insertion order. Closing a non-active item leaves active unchanged.
- The manager does not detach `content.node()` from a scene graph; hosts own removal.

Coverage: [`DefaultContentManagerTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManagerTest.java)
covers first-open activation, `activate`/null activation, duplicate suppression, close/dispose, veto,
active advancement, and last-content clearing. `ShellContentManagerTest` and lifecycle tests cover shell wiring.

## 19.6 `ContentStateStore`

[`ContentStateStore`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/ContentStateStore.java)
is a public implementation-package persistence class (not yet constructed by the shell):

- Default preferences path `org/netbeans/modules/nbfx/content`; constructor taking a `Preferences`
  node is package-private for tests.
- Child node name is lowercase SHA-256 hex of `id.value() + '\u0000' + instanceKey`.
- Each node stores canonical id, instance key, and URL-safe unpadded Base64 payload entries separated
  by newlines with key/value separated by `=`.
- `save` replaces complete payload idempotently. `load` returns `Optional.empty()` for a missing
  node or unreadable/corrupt entry. `loadAll` returns an immutable snapshot, skipping malformed
  entries. `remove` and `clear` are best-effort and swallow `BackingStoreException`.
- All methods are synchronized, but none calls `Preferences.flush()`.
- **Malformed decode is skipped:** `read` requires stored id, nonblank instance key, a valid
  `ContentId`, and a decodable Base64 payload. `IllegalArgumentException` from Base64 decoding is
  caught and converted to `Optional.empty()`, so one corrupt entry cannot fail `load`/`loadAll` or
  block other entries. Blank payload decodes to an empty map.

The store still only holds opaque per-content payloads; tab order, group membership, and window
placement remain window-state concerns. Tests:
[`ContentStateStoreTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/ContentStateStoreTest.java).

## 19.7 `ViewContent`: public view adapter

[`ViewContent`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/views/ViewContent.java)
is a public final adapter implementing `Content`, with public constructor, public `view()` accessor,
and public static `contentId(String)`.

| Adapter result | Rule |
|---|---|
| Construction | `public ViewContent(ViewProvider view)`, rejects null view; `public ViewProvider view()` returns it. |
| `instanceKey()` | `view.getId()`, or `"view"` when null/blank. |
| `id()` | `contentId(instanceKey())` — `nbfx:view.<encoded viewId>`. |
| `kind()` | `ContentKind.VIEW`. |
| `title()` | `view.getTitle()`. |
| `node()` | `view.getView()`. |
| `getLookup()` | `view.getLookup()`, default `Lookup.EMPTY` in `ViewProvider`. |
| `requirements()` | `ContentRequirements.SESSION_ONLY`. |
| `canClose()` | Always `true`. |
| `close()` | Calls `view.viewClosed()`. |
| `saveState()` | `ContentState.empty(id(), instanceKey())`. |
| `dispose()` | No-op; view owns its resources. |

### Deterministic `_hex` content id encoding

`ViewContent.contentId(String viewId)` produces `nbfx:view.` followed by a deterministic `_hex`
encoding:

- `A-Z`, `a-z`, `0-9`, `.`, and `-` are kept as-is.
- Every other Unicode code point is written as `_` followed by its lowercase, unpadded hexadecimal
  value.
- The escape has no delimiter, so the encoding is **not strictly injective**: `a/b` and
  `a` followed by Unicode U+02FB both map to `nbfx:view.a_2fb`. Distinct raw ids can therefore share
  one content id and the first open content wins. The `findTab` scan compares encoded ids, so it has
  the same limitation.

Examples:

```text
"navigator"   -> nbfx:view.navigator
"a/b:c d"     -> nbfx:view.a_2fb_3ac_20d   (instanceKey remains "a/b:c d")
"a/b"         -> nbfx:view.a_2fb
"a_2fb"       -> nbfx:view.a_5f2fb         (distinct)
blank id      -> nbfx:view.view
```

This encoding replaces earlier lossy sanitization and is used both for content identity and for
drag-and-drop content target matching in [chapter 20](20-drag-and-drop.md). It also guarantees
`ContentId.of` cannot throw for arbitrary view ids when computing a target id.

Tests: [`ViewContentTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/ViewContentTest.java)
covers metadata, `SESSION_ONLY`, close/saveState, unsafe ids, escape-prefix collisions, and blank id.

## 19.8 `EditorContent`: internal editor adapter

[`EditorContent`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorContent.java)
is package-private.

| Adapter result | Rule |
|---|---|
| Identity | Stable per `EditorDocument` object via synchronized weak map + atomic sequence. |
| Shape | `nbfx:editor.<sanitized file path or "untitled">-<sequence>`. |
| Instance key | `<file path or "untitled">#<sequence>`. |
| Clones | Different document objects get different identities, including clones of one file. |
| `kind()` | `ContentKind.EDITOR`. |
| Title/node/lookup | Delegated to document. |
| `requirements()` | `ContentRequirements.SESSION_ONLY` (adapter's empty payload must not be restored as document state). |
| `canClose()` | Always `true`; tab close-request already performed Save/Discard/Cancel confirmation. |
| `close()` | Looks up global `EditorContext`; unregisters only if it contains document. |
| `saveState()` | `ContentState.empty(id, instanceKey)`. |
| `dispose()` | No-op; `EditorContext.unregister` disposes document. |

The weak map avoids pinning documents. Identity is process-local; file editors restore through file
path layout entries, while fileless editors restore through `SavedDocument`/`DocumentRestorer`
(section 19.14). Tests:
[`EditorContentTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/EditorContentTest.java).

## 19.9 Multi-view API, SPI, and registration

Multi-view support lets one editor tab expose multiple views of the same document (for example
Source, History, Design) with a button strip and an element-specific toolbar.

### Public registry: `MultiViews`

[`MultiViews`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/api/nbfx/multiview/MultiViews.java)
lives in `org.netbeans.api.nbfx.multiview`:

```java
public static List<MultiViewDescription> descriptions(FileObject file);
public static List<MultiViewDescription> descriptions(String mimeType);
```

- `descriptions(FileObject)` requires a non-null file and delegates to its MIME type.
- `descriptions(String)` requires non-null mimeType; empty string requests registrations under root
  `NbFx/MultiViews` for every type.
- Inheritance order is: exact MIME type, base type when the type has a `+suffix` (for example
  `text/x-fxml+xml` also inherits `text/xml`), then empty type for all files.
- Registrations are keyed by id; nearest type's registration wins when same id appears in multiple
  inherited folders. Results are sorted by ascending `position`, then id.
- Reading metadata does not instantiate elements. Layer entries become `MultiViewDescription`
  implementations whose `createElement(Lookup)` prefers the public `(Lookup)` constructor, then the
  public no-arg constructor. Missing constructors/reflection/linkage/runtime failures log and return
  `null` so the tab can continue with other elements.
- `descriptions` caches per MIME type after installing a config-root file-change listener under
  `NbFx/MultiViews`; any create/delete/change/rename/attribute change invalidates cache. If listener
  cannot be installed, calls read layer each time.

### SPI contracts

[`MultiViewDescription`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewDescription.java):

```java
public interface MultiViewDescription {
    String getId();                              // stable, saved with the tab
    String getDisplayName();                     // localized button text
    default String getIconBase() { return ""; }  // resource path, or empty
    MultiViewElement createElement(Lookup context); // tab context: EditorDocument (+ FileObject if file-backed)
}
```

[`MultiViewElement`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElement.java)
extends `Lookup.Provider`:

```java
public interface MultiViewElement extends Lookup.Provider {
    Node getNode();
    default Node getToolBar() { return null; }
    @Override default Lookup getLookup() { return Lookup.EMPTY; }
    default void componentOpened() {}
    default void componentClosed() {}
    default void componentShowing() {}
    default void componentHidden() {}
    default void componentActivated() {}
    default void componentDeactivated() {}
    default void setMultiViewCallback(MultiViewElementCallback callback) {}
    default void requestFocus() { getNode().requestFocus(); }
}
```

All element methods run on JavaFX Application Thread. An element owns its nodes; the tab places and
removes them. `requestFocus()` should focus the element's primary control; default requests element node.

[`MultiViewElementCallback`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElementCallback.java):

```java
void requestActive();     // select element + front/focus tab
void requestVisible();    // select element without fronting/focusing
boolean isSelectedElement();
```

### Registration annotation and processor

[`@MultiViewElementRegistration`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElementRegistration.java)
is source-retained, `TYPE`-targeted:

```java
@MultiViewElementRegistration(
        mimeType = {"", "text/x-java"},
        id = "demo.history",           // default: binary name
        displayName = "#demo.history",
        iconBase = "org/example/history.png",
        position = 5000)
public final class DemoHistory implements MultiViewElement { ... }
```

Processor rules in
[`MultiViewElementRegistrationProcessor`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/modules/nbfx/api/editor/processors/MultiViewElementRegistrationProcessor.java):

- annotated element must be a public, non-abstract class implementing `MultiViewElement`; nested
  classes must be static;
- must have a public constructor taking a `Lookup` or a public no-arg constructor;
- `mimeType` cannot be empty; each type matches a strict `type/subtype` grammar of letters, digits,
  `_ . + -` starting/ending alphanumeric (empty string allowed for every-file registration);
  duplicate types in one annotation are deduplicated;
- explicit `id` limited to `[\w.-]+`; default id uses binary name (including `$` for nested classes);
- writes `NbFx/MultiViews/<mimeType>/<id>.instance`, or `NbFx/MultiViews/<id>.instance` for empty
  type, with `instanceClass`, bundled/localized `displayName`, optional validated `iconBase`, and
  integer `position`.

Tests:
[`MultiViewsTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/api/nbfx/multiview/MultiViewsTest.java)
covers ordering, inheritance, nearest-id precedence, context constructor preference, lazy creation,
failure-as-null, cache invalidation, and missing layer;
[`MultiViewElementRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/api/nbfx/multiview/MultiViewElementRegistrationProcessorTest.java)
covers generated attributes, duplicate MIME types, default ids/constructors, and rejection cases.

## 19.10 `SourceElement`

[`SourceElement`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SourceElement.java)
is registered for `mimeType = ""`, id `source`, position `1000`, localized display name
`MultiView.source` ("Source"), with no icon by design.

- Constructed with a tab context containing an `EditorDocument`; holds a `StackPane` with style class
  `multiview-source` around `document.getNode()`. `present(Node)` swaps in document editor or split
  `SplitPane` while keeping same holder.
- `getToolBar()` lazily creates a `ToolBar` with style class `multiview-source-tool-bar`, `minWidth
  0`, groups separated by vertical separators:
  1. Find Selection, Find Previous Occurrence, Find Next Occurrence, Toggle Highlight Search;
  2. Shift Line Left, Shift Line Right;
  3. Comment, Uncomment.
- Buttons carry tool icons, accessible text, a tooltip combining localized action name with command
  accelerator when `ActionRegistry` has one (`SourceElement.withKeys`), style class
  `multiview-tool-button`, and `focusTraversable = false` so mouse press does not steal keyboard
  from editor.
- Highlight toggle is bidirectionally bound to `document.searchHighlightProperty()`. Shift buttons
  are disabled when `document.editableProperty()` is false. Comment/Uncomment are disabled unless
  document currently `canComment()`; that check is refreshed when toolbar is shown or mouse enters
  it, and their disable binding still follows `editableProperty()`.
- `actOn(Supplier<EditorDocument>)` lets a split tab route toolbar actions to half that currently
  holds/remembered keyboard focus (`EditorSplit.focusedDocumentOf(tab)`); without supplier toolbar
  acts on tab's document.
- `requestFocus()` focuses acted document (focused/last focused split half or main document), not
  always the first editor node.
- `componentClosed()` unsubscribes hover listener, unbinds highlight, and unbinds disable properties
  for shift/comment/uncomment buttons; subsequent close is harmless.

Tests in `MultiViewTabTest` cover toolbar items/tooltips/accessibility, comment-availability updates,
split routing, enablement cleanup on `componentClosed`, and narrow-tab overflow.

## 19.11 `MultiViewTab`: elements of an editor tab

[`MultiViewTab`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTab.java)
is package-private and attached to a `Tab` via properties. It is used by
`ContentManagerService.createTab` only when `wanted(descriptions)` is true: more than one description
and a description with id `source`. With zero/one effective element (or only Source) the tab is a
plain editor tab whose content is `document.getNode()`.

### UI structure

- Root `BorderPane` style class `multiview`, top bar `HBox` (`multiview-bar`, accessible role
  `TOOL_BAR`) with:
  - `HBox` (`multiview-buttons`, `minWidth = USE_PREF_SIZE`) containing one `ToggleButton` per
    description, all in one `ToggleGroup` and assigned accessible role `RADIO_BUTTON` (radio choice,
    not independent toggles);
  - `StackPane` tool-bar host (`multiview-tool-bar`, `minWidth 0`) clipped to its own width/height by
    a `Rectangle` binding, taking remaining width;
  - each selection button has `minWidth = USE_PREF_SIZE` so buttons stay whole in narrow tabs; button
    icons are loaded once per `iconBase` (missing resources cached as absent and logged once);
  - CSS gives one fixed bar height (`2.308em`, 30px at default 13px font and scaling with font),
    selected/hover/disabled/focus-visible styles; `:focus-visible` draws accent border for keyboard
    navigation; disabled buttons stay visible but muted.
- Center is a `StackPane` (`multiview-content`) holding selected element's `getNode()`.

### Element lifecycle

Each description has an `Entry` with button, lazily-created `MultiViewElement`, optional stand-in
document, and `opened`/`showing`/`active`/`failed` flags. Entries implement
`MultiViewElementCallback`.

1. Creating an element happens only when it is first selected/shown. Registry's
   `description.createElement(context)` runs with context containing `EditorDocument` and, for
   file-backed documents, `FileObject`. `setMultiViewCallback(entry)` and `componentOpened()` are
   called once after creation.
2. If `createElement` returns null or a runtime exception occurs, `fail` marks entry failed,
   disables its button, and closes any element that had been opened. `getNode()`/`getToolBar()`
   failures during selection and `getLookup()` failures during creation are likewise isolated: log,
   disable button, call `componentClosed` if it was opened, and leave another element selected.
   Failed entries are not retried.
3. `componentShowing` is driven by `tab.getTabPane() != null && tab.isSelected()`: the selected
   element is shown when its tab is selected in a pane, regardless of scene/window visibility;
   `componentHidden` when another element is selected, the tab is no longer selected, or the tab
   leaves its pane. `refresh()` is triggered by `tab.selectedProperty()`, `tab.tabPaneProperty()`,
   and `ActiveComponentContext`. `componentActivated`/`componentDeactivated` follow
   `ActiveComponentContext` when tab/element is active `EditorComponent` (including split halves).
   Callback exceptions are logged and do not break tab.
4. `getToolBar()` requested when selecting and again after each `componentShowing` (so elements that
   only provide controls once shown work); toolbar lookup updated beside selection buttons. Toolbar
   height clipped to fixed bar height.
5. On tab disposal (`MultiViewTab.dispose(tab)` from `NbfxTabPane.unregisterIfClosed` before document
   closure), selected element is hidden/deactivated, tab listeners unsubscribed, every opened element
   told `componentClosed` once, content/toolbars cleared, and tab property removed. If active
   `EditorDocument` was a stand-in belonging to this tab, editor active document is cleared.
6. `selectFirst(first)` tries requested id first, then first creatable entry; unknown/failed ids fall
   back to first usable element. `selectSource()` selects `source`; `presentSource(Node)` creates
   Source if needed and swaps in split/editor node, returning false if tab has no Source.

### `ElementDocument` stand-in

While a non-Source element is shown, `NbfxTabPane.focusedDocumentOf(tab)` and
`MultiViewTab.elementDocument()` return an `ElementDocument` stand-in rather than underlying editor
document. This keeps action context and toolbar/menu enablement tied to what is visible:

- same `FileObject` (may be null for fileless documents), title, modified state/property, and
  `save()` delegates to real document; `lineSeparator` read/write delegates;
- `undo`/`redo`/`copy`/`cut`/`paste` are no-ops; `canUndoProperty`, `canRedoProperty`,
  `hasSelectionProperty`, `editableProperty` always false; `caretInfoProperty` empty;
  `requestFocus()` delegates to element;
- `sharesContentWith` recognizes itself and delegates to real document;
- lookup is `ProxyLookup(element.getLookup(), Lookups.fixed(standIn), Lookups.exclude(document.getLookup(), EditorDocument.class))`:
  element-specific selection first, then stand-in as active `EditorDocument`, then document's
  non-document entries (including `FileObject`). Original `EditorDocument` is excluded so lookups
  resolve to stand-in.
- On return to Source stand-in cleared and focused document resolves normally to real editor/split
  half. `elementDocumentProperty()` publishes stand-in change so
  `ContentManagerService.mainPaneActiveDocument()` and `NbfxTabPane.focusedDocumentOf` follow.
- `mainPaneActiveDocument` for multiview tab maps selected tab through
  `elementDocumentProperty().orElse(document)`.

### Session persistence of selected element

`SessionRestorer.entryFor` captures `MultiViewTab.of(tab).selectedId()` in persisted tab entry
(`TabEntry.showing`/element field, serialized with `@` prefix, validated against `[\w.$-]+`). On
restore, after any split restoration, `SessionRestorer.restoreViews` calls
`MultiViewTab.of(tab).select(entry.element())`; element no longer registered or creatable is ignored
and tab keeps default/fallback selection. Tabs restored from older state with no element field select
normal first element.

### API/wiring notes

- `MultiViewTab` is not public product API; products implement `MultiViewElement`/register with
  `@MultiViewElementRegistration`, and use `ContentManager.openElement` to pick an element.
- `SourceElement` is public only because it implements SPI and is registered; products should not
  instantiate it except in tests.
- `NbfxTabPane.contentIdForTab` uses `ViewContent.contentId` for views and `EditorContent` for
  editors; multi-view tabs still have one content identity per document, not per element.

Tests: [`MultiViewTabTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java)
covers bar creation/lazy elements and fallback selection, Source toolbar behavior and narrow
overflow, element lifecycle/failure isolation/callback failures, stand-in document behavior and
lookups, split routing/focus memory, radio-role buttons/icons/missing-icon log-once, late toolbar,
split stays in Source, `openElement` interactions, saved/restored element ids, and
`ContentManagerService` element opening edge cases.
[`SplitHighlightTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SplitHighlightTest.java)
covers Source highlight binding in split with real editor documents.

## 19.12 `EditorSplit`: split editor tabs

[`EditorSplit`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorSplit.java)
splits an editor tab into a `SplitPane` holding document editor and `document.cloneDocument()` clone.
Clone is private to tab (not registered as separate open document, not independently closable,
disposed with split/tab). Focus moves set active document so actions/status/menus follow focused half.

Key contracts:

- `canClone(EditorDocument)` is `document != null && document.getFileObject() != null`. A document
  that is editor of no file (diff/fileless) cannot be cloned/split; `canSplit(tab)` delegates to
  `canClone(NbfxTabPane.documentOf(tab))`.
- `split(tab, orientation)` reorients existing split; otherwise clones and presents a `SplitPane` in
  tab content or through `MultiViewTab.presentSource` (creating/selecting Source if tab shows another
  element). If clone cannot be created or content cannot be presented, no split is kept and clone is
  disposed. Opening split selects Source for multi-view tabs.
- Focus subscriptions update `lastInSecond[0]`: focusing second half records it, focusing first
  clears it. `focusedDocumentOf(tab)` returns clone when `lastInSecond` true, else tab's document,
  even while neither half currently has focus (for example after switching to another element view
  and back). This is split half memory used by `SourceElement`, commands, and
  `NbfxTabPane.focusedDocumentOf`.
- `clear(tab)` disposes clone/split, restores `document.getNode()`, and if clone had focus makes
  document active and requests focus.
- `dispose(tab)` releases split resources when tab closes. `secondOf`, `orientationOf`, `isSplit`
  expose split state.
- Restoring split recreates orientation and restores scroll/caret of second clone from `SplitEntry`.

Tests: `MultiViewTabTest` split/focus-memory cases, `MultiViewTabTest.aSplitStaysInTheSourceAndShowsIt`,
and `SplitHighlightTest`.

## 19.13 `CloseConfirmation`: symmetric shared-content handling

[`CloseConfirmation`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CloseConfirmation.java)
prompts Save / Discard / Cancel for unsaved documents before closing tabs/windows.

- `unsavedOf(List<EditorDocument> closing)` ignores unmodified documents and documents sharing
  content with another document already counted in same closing batch or still open outside batch
  (`EditorContexts.documentsSnapshot()`).
- Shared content is checked **symmetrically**:
  `document.sharesContentWith(other) || other.sharesContentWith(document)`. This handles a file
  editor that knows its clones and a diff document that knows template editor but is not known back
  by it; result is independent of closing-list order. Closing one clone/diff while another remains
  open never prompts; closing last visible view of shared unsaved content prompts once.
- `saveAllowed` true only if every listed unsaved document is editable; locked/non-editable documents
  omit Save and show Discard/Cancel. `saveAll` reports per-document I/O failures in error alert and
  returns `false` to abort closing.
- Tests: [`CloseConfirmationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CloseConfirmationTest.java)
  verifies symmetric one-prompt behavior in both closing orders and with unrelated modified document.

## 19.14 `ContentManagerService`: editor API, element opening, dedup, and fileless restore

[`ContentManagerService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ContentManagerService.java)
is global `org.netbeans.api.nbfx.editor.ContentManager` service. It owns main pane created in
constructor and implements:

- file open: `openFile(FileObject, Node)`, `openFile(FileObject, int, int)`;
- multiview element open:
  `openElement(FileObject, String)` and
  `openElement(FileObject, String, Consumer<Boolean> shown)`;
- document open: `openDocument(EditorDocument, Node)` and `opensDocuments()` returning `true`;
- clone, close file/document/all, delete file/folder, selection/focus/document lookups.

### `openElement`

- `openElement(file, id)` returns whether file's tab shows that element or is on its way to.
  Consumer overload is told once whether tab exists and shows requested element, allowing callers to
  fall back when tab cannot be created.
- Null/non-data file, null element id, missing/zero registered elements, tab without multi-view
  elements, or id absent from tab's registered set returns `false`/tells `false`.
- Non-closing existing tab brought to front after `MultiViewTab.select(id)` succeeds; if element is
  not present/failed returns false and leaves tab untouched.
- A tab already watched as `NbfxTabPane.isClosing(tab)` is ignored and file opens a fresh tab.
- For file with no tab:
  - descriptions read via `MultiViews.descriptions(file)`;
  - tab needs `MultiViewTab.wanted(descriptions)` and `MultiViewTab.has(descriptions, id)`;
  - if file already in global `ARRIVING_FILES` map (tab creation deferred to later FX pulse), stored
    requested element updated to newest id and callback queued in global `ASKED`;
  - otherwise callback queued and `attachTabOf(file, id, ...)` starts document/tab creation;
  - `attachTabOf` records file/element in `ARRIVING_FILES` before creating document; on failure it
    removes arriving entry and rethrows, so future attempts can retry.
- Multiple calls in one pulse (through `openFile`, range open, or `openElement`, across possibly two
  `ContentManagerService` instances) deduplicate to **one tab** for file because `ARRIVING_FILES` is
  static/global across services, and tab shows **last requested element**.
- When deferred tab step runs (`attachNewTab`), it reads pending element, creates tab and
  `MultiViewTab` with that element, attaches it to `editorHome`, removes `ARRIVING_FILES` in `finally`,
  and answers every queued consumer with whether tab exists and `selectedId()` equals element id.
  Each consumer invoked in own try/catch; one throwing consumer does not stop others. A tab-creation
  failure also answers all waiters `false`. Callback can be invoked on same FX call for already-open
  or missing-element case.
- A range open (`openFile(file, start, end)`) selects Source in existing multiview tab; if file is
  arriving, it overwrites pending element to `SourceElement.ID` and schedules `selectRange` on
  arriving tab. A plain `openFile` leaves existing/arriving tab's requested element alone. For
  arriving tab without range, selecting later is done through created document; callers waiting on
  element selection are told based on actual selected id.

### `openDocument` and `opensDocuments`

- `opensDocuments()` returns `true` on `ContentManagerService`; `openDocument(document, graphic)`
  creates or fronts a tab for a document, including documents with no file (diff/history).
- `NbfxTabPane.findTab(document)` finds existing tab by document identity. A closing tab is ignored so
  document opens in fresh tab rather than fronting tab about to disappear.
- `NbfxTabPane.arriving(document, true/false)` is global identity set shared by all panes/editor
  areas. If document is not currently arriving, `openDocument` marks it arriving and schedules
  `attachNewTab`; repeated calls while arriving/failed-in-progress do not create duplicate tabs.
  Exceptions during attachment reset arriving marker and let caller retry.
- `letGoOf(document, tab, context)` cleans up a tab/document whose creation/attachment failed:
  if tab was never in pane, disposes its `MultiViewTab` and document or releases editor content; if
  tab made it into a pane before failure, removes it and lets normal pane cleanup release
  content/document; otherwise `EditorContext.unregister`/`releaseEditorContent` or direct
  `document.dispose()` ensures exactly-once release. If pane already holds/cleans it later, document
  is not disposed here.

### Fileless `DOCUMENT` restore and `DocumentRestorer`

`EditorDocument.getSavedState()` default returns `null`; fileless document implementations override it
with a
[`SavedDocument`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/api/nbfx/editor/SavedDocument.java)
record `(restorerId, state)`. Both fields non-null; `restorerId` matches `[\w.-]+`.

At session capture, `SessionRestorer.entryFor(tab)`:

- for editors with file path, writes normal `EDITOR` entry (path, caret/scroll, optional split, and
  selected multi-view element);
- for document with no file path, calls `documentEntry(document)` which asks
  `document.getSavedState()`. Null/throw/oversized states (restorerId + state exceeding
  `AppState.MOST_DOCUMENT_STATE`) log and are excluded rather than failing whole layout;
- writes `TabKind.DOCUMENT` entry whose `id` encodes `<restorerId>:<URL-safe Base64 of state>` (so
  separators inside product state survive). `TabEntry.saved()` decodes back to `SavedDocument`,
  returning null for malformed entries.

At restore, `SessionRestorer.openEditors`:

1. for each `TabKind.DOCUMENT` entry, calls `restoreDocument(entry)` which finds global
   `DocumentRestorer` service whose `id()` matches `saved.restorerId()` and invokes
   `restorer.restore(saved.state())` (exceptions logged, not fatal). Restorer opens document through
   `ContentManager.openDocument(document, ...)`, which creates a tab; document must return same
   `SavedDocument` from `getSavedState()`;
2. after tabs arrive, `resolveTabs` matches `DOCUMENT` entries to existing tabs via
   `documentTab(entry, claimed, taken)` comparing `saved.equals(document.getSavedState())`, skipping
   claimed/already-taken tabs; unmatched DOCUMENT entries dropped;
3. `editorTab` for ordinary file paths clones when layout lists more editor tabs of a file than
   exist; `restoreViews` restores per-document scroll/caret, split clones, and selected multi-view
   element; `openStartupViews`, views cleanup, custom windows, and focus restoration follow.

[`DocumentRestorer`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/editor/DocumentRestorer.java)
is SPI:

```java
public interface DocumentRestorer {
    String id();          // [\w.-]+
    void restore(String state); // FX thread; open via ContentManager.openDocument before returning
}
```

Tests:
[`ContentManagerServiceTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ContentManagerServiceTest.java)
covers fileless document dedup across panes/services, closing-vs-reopen handling, attachment failure
cleanup (`letGoOf`), clone failures, and `SavedDocument`/`SessionRestorer.documentEntry` malformed or
oversized state handling; `MultiViewTabTest` covers `openElement`/`openFile`/closing/arriving and
multiview dedup interactions; `SessionRestorerTest` covers tab restore, selected element, splits,
detached windows, custom windows, and content snapshot round-trips.

## 19.15 View/editor lifecycle bindings and window-close hooks

`ShellApplication` binds two package-private `NbfxTabPane` lifecycle interfaces in `start()` and
unbinds them in `stop()` and when `prepare()` throws. Later startup failures during composition/frame/
scene setup generally do not unbind the listeners in `start()` itself.

### View tabs

1. `ViewTabs.create(view, tooltip)` stores provider/id on tab and calls `notifyViewOpened(view)`.
2. Shell listener calls `contentManager.open(new ViewContent(view))`.
3. Moving/reordering tab removes/re-adds it without calling `ViewTabs.create`.
4. On real close, pane defers `unregisterIfClosed` by one FX pulse. If tab is still attached to any
   registered pane, nothing closes (protects same-pulse moves).
5. Per-tab `nbfx.tabClosed` marker (`NbfxTabPane.TAB_CLOSED_KEY`) makes close publication one-shot.
6. Shell reconstructs `ViewContent`, finds by id, and closes original `Content`; if none open, it
   directly calls `view.viewClosed()`. With no lifecycle listener at all, `NbfxTabPane.closed` calls
   `view.viewClosed()`.

### Editor tabs

1. `ContentManagerService.createTab` installs optional `MultiViewTab`, registers document with
   `EditorContext`, and calls `notifyEditorOpened(document)`.
2. Shell listener calls `contentManager.open(new EditorContent(document))`.
3. Normal tab close runs `CloseConfirmation.confirmClose`; Cancel consumes close request so removal
   and manager close do not happen.
4. After deferred removal, shell reconstructs `EditorContent` and closes registered adapter; if none
   exists it falls back to global `EditorContext.unregister(document)`.
5. Editor split/multiview cleanup runs in `NbfxTabPane.unregisterIfClosed` before document release:
   `EditorSplit.dispose(tab)`, `MultiViewTab.dispose(tab)`, then editor-close lifecycle (or context
   unregister if no listener/arriving state). `isShownOrArriving` prevents a tab that was just closed
   from disposing a document already on its way to a replacement tab.

### Window-close lifecycle variants

Lifecycle interfaces expose window-specific callbacks whose defaults delegate to normal close
callbacks:

```java
interface ViewLifecycle {
    void viewOpened(ViewProvider view);
    void viewClosed(ViewProvider view);
    default void viewWindowClosed(ViewProvider view) { viewClosed(view); }
}
interface EditorLifecycle {
    void editorOpened(EditorDocument document);
    void editorClosed(EditorDocument document);
    default void editorWindowClosed(EditorDocument document) { editorClosed(document); }
}
```

- `NbfxTabPane.notifyViewWindowClosed(view)` dispatches `viewWindowClosed`, falling back to
  `view.viewClosed()` if no lifecycle is bound.
- `NbfxTabPane.releaseEditorContent(document)` dispatches `editorWindowClosed`, falling back to
  `EditorContext.unregister(document)` if no lifecycle is bound. It is called by
  `ContentManagerService.letGoOf` when a document/tab cannot be attached and its content must be
  released.
- `ShellApplication`'s view lifecycle overrides `viewWindowClosed` to run same
  `closeViewContent(view)` path as `viewClosed`; editor lifecycle overrides `editorWindowClosed` to
  run `closeEditorContent(document)` directly without arriving guard.
- Normal detached-window close cleanup (`NbfxTabPane.registerCloseOnLastTabRemoved`) clears tabs and
  runs `closingTabs.forEach(NbfxTabPane::unregisterIfClosed)`, so ordinary tab close notifications
  publish view/editor closure once;
  `SessionRestorerTest.restoredWindowClosePublishesContentLifecycleOnce` covers this.

### Close/veto/disposal boundaries

| Path | Confirmation/veto | Who closes/disposes |
|---|---|---|
| Generic `DefaultContentManager.close` | `Content.canClose()` | Manager calls `close()` then `dispose()` in `finally`. |
| View tab close | Adapter `canClose()` always true | Shell lifecycle closes `ViewContent`; view releases resources in `viewClosed()`. |
| Editor tab close | `CloseConfirmation` before removal | Lifecycle unregisters through `EditorContext`, which disposes document. |
| Detached window close — `HIDE` | Native/programmatic close consumed; hide | Window, pane, tabs, content stay live/managed; no generic close. |
| Detached window close — `REDOCK` | Consumed; anchor-first whole group redock | Content preserved; no manager close. |
| Detached window close — `CLOSE_CONTENT` | `CloseConfirmation` when dirty editors are in tabs | Window cleanup removes tabs and dispatches normal view/editor close lifecycle; multiview/split resources disposed; editor documents unregistered/disposed. |
| Fileless invalid/failed attach | No prompt | `letGoOf`/`releaseEditorContent` disposes once. |
| Shell `stop()` | Quit confirmation earlier | Lifecycle listeners removed; panes disposed; no generic close-all pass. |

## 19.16 Custom-window content state and action context

A `WindowContent` is not generic `Content`; it has its own host lifecycle and persistence hook:

```java
public interface WindowContent extends AutoCloseable {
    Node root();
    Lookup lookup();
    WindowContentState saveState();
    @Override default void close() {}
}
```

`lookup()` is read when custom window's content becomes active; non-empty lookup is published as
`ActiveComponent.LookupComponent` and remembered by `NbfxGlobalContextProvider`; empty lookup is a
follower and does not blank previous selection-bearing context. On window focus it publishes
`new LookupComponent(content.lookup())`; on `WINDOW_HIDDEN`, it republishes current pane only when this
custom component is still active, so background close does not steal context from another focused
window. Global context also carries active `WindowId` and `DockGroupId` (see
[chapter 21](21-threading-focus-and-accessibility.md)).

During session capture, `DefaultWindowManager.captureCustomWindows` reads every live custom window's
`WindowContentState` (payload + optional `LayoutNode`) and stores it in custom-window sidecar
(`AppState`) with hashed keys, generation-tagged chunks, and strict reads. A throwing/null
`saveState()` keeps previous good payload and logs; oversized payload/layout falls back to previous
persistable value; unresolved descriptors retained so temporarily missing provider does not delete
window; only explicit non-`HIDE` close removes descriptor. Restoration goes through exactly one
`CustomWindowProvider` per id: provider current options own presentation, while session entry/sidecar
contribute geometry, visibility, and remembered-bounds semantics; hidden windows recreated without
showing. See [chapter 22](22-product-integration-recipes.md) for provider recipe.

## 19.17 Threading, accessibility, and errors

- **Threading:** shell and pane calls/mutations are FX-thread work. `DefaultContentManager` uses its
  internal lock and sets JavaFX properties outside it, allowing headless tests from any thread and
  avoiding callbacks while holding lock; live product code still calls it on FX and observes
  properties on FX. `ContentStateStore` is synchronized and JavaFX-free. `MultiViews` metadata reads
  are safe from any thread; `createElement`, `MultiViewTab`, `SourceElement`, custom-window
  `saveState()`/`lookup()`/provider `restore` run on FX.
- **Accessibility:** multiview selector buttons are one radio group with `RADIO_BUTTON` role,
  accessible text/graphics, focus-visible outline, and disabled state retained rather than hidden;
  Source toolbar buttons expose accessible text and tooltips with shortcuts but stay out of Tab
  order so keyboard focus remains in editor content. Tab titles/tooltips, close button tooltips, and
  drag/drop announcements covered later. Custom/generic content nodes remain responsible for own
  accessible names/roles/keyboard traversal.
- **Errors:** null generic `open` throws NPE; null/unknown/stale close no-op; veto silent;
  `canClose()` exceptions happen before mutation; `close()`/`dispose()` exceptions occur after state
  changes with dispose still attempted in `finally`. Multiview element creation/callback/getNode/
  toolbar/lookup failures logged/isolated and disabled entry not retried. `openElement` failures told
  to callbacks and arriving state cleared. Malformed `SavedDocument` entries and malformed
  `ContentStateStore` entries skipped without failing whole restore/load.

## 19.18 Copyable generic-content example

This compiles against generic API and shows explicit lifecycle ownership; `open(content)` alone does
not create a tab.

```java
package example.content;

import java.util.Map;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import org.netbeans.api.nbfx.content.*;
import org.openide.util.Lookup;

public final class NoteContent implements Content {
    private final ContentId id = ContentId.of("example:note");
    private final String instanceKey;
    private final StackPane node = new StackPane(new Label("Note"));
    private boolean modified;

    public NoteContent(String instanceKey) {
        if (instanceKey == null || instanceKey.isBlank()) {
            throw new IllegalArgumentException("instanceKey must not be blank");
        }
        this.instanceKey = instanceKey;
    }

    @Override public ContentId id() { return id; }
    @Override public String instanceKey() { return instanceKey; }
    @Override public ContentKind kind() { return ContentKind.of("example:note"); }
    @Override public String title() { return "Note " + instanceKey; }
    @Override public StackPane node() { return node; }
    @Override public Lookup getLookup() { return Lookup.EMPTY; }
    @Override public ContentRequirements requirements() { return ContentRequirements.SESSION_ONLY; }
    @Override public boolean canClose() { return !modified; }
    @Override public void close() { modified = false; }
    @Override public ContentState saveState() {
        return new ContentState(id, instanceKey, Map.of("title", title()));
    }
    @Override public void dispose() { node.getChildren().clear(); }
}
```

```java
ContentManager manager = shellLookup.lookup(ContentManager.class);
NoteContent note = new NoteContent("draft-1");
manager.open(note);                 // does not create a tab
manager.activate(note.id());        // explicit activation; null clears active
manager.find(note.id()).orElseThrow();
manager.close(note);                // close() then dispose(), unless canClose() vetoes
```

For views use `ViewProvider`/`ViewManager.show`; for file/editor tabs use editor `ContentManager` and
optionally `@MultiViewElementRegistration` as described above.

## 19.19 Source and test map

### Implementing source

- Generic content API:
  [`Content`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/Content.java),
  [`ContentManager`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentManager.java),
  [`ContentFactory`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentFactory.java),
  [`ContentId`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentId.java),
  [`ContentKind`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentKind.java),
  [`ContentState`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentState.java),
  [`ContentRequirements`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/ContentRequirements.java)
- Generic implementation:
  [`DefaultContentManager`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManager.java),
  [`ContentStateStore`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/ContentStateStore.java)
- Shell/view/editor wiring:
  [`ShellApplication`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java),
  [`NbfxTabPane`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java),
  [`ContentManagerService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ContentManagerService.java),
  [`EditorContent`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorContent.java),
  [`EditorSplit`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorSplit.java),
  [`CloseConfirmation`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/CloseConfirmation.java)
- Adapter and multi-view API/SPI:
  [`ViewContent`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/views/ViewContent.java),
  [`ViewProvider`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ViewProvider.java),
  [`MultiViews`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/api/nbfx/multiview/MultiViews.java),
  [`MultiViewDescription`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewDescription.java),
  [`MultiViewElement`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElement.java),
  [`MultiViewElementCallback`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElementCallback.java),
  [`MultiViewElementRegistration`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/multiview/MultiViewElementRegistration.java),
  [`MultiViewElementRegistrationProcessor`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/modules/nbfx/api/editor/processors/MultiViewElementRegistrationProcessor.java)
- Multi-view tab and Source:
  [`MultiViewTab`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTab.java),
  [`SourceElement`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SourceElement.java)
- Editor APIs/persistence:
  [`EditorDocument`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/api/nbfx/editor/EditorDocument.java),
  [`SavedDocument`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/api/nbfx/editor/SavedDocument.java),
  [`DocumentRestorer`](../../../nbfx-platform/nbfx.api.editor/src/org/netbeans/spi/nbfx/editor/DocumentRestorer.java),
  [`EditorContextService`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/EditorContextService.java),
  [`SessionRestorer`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorer.java),
  [`AppState`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java)
- Custom windows:
  [`WindowContent`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContent.java),
  [`WindowContentState`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowContentState.java),
  [`CustomWindowProvider`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/CustomWindowProvider.java),
  [`CustomWindowRestoration`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/CustomWindowRestoration.java),
  [`ActiveComponent`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/view/ActiveComponent.java)

### Tests

- [`DefaultContentManagerTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/DefaultContentManagerTest.java)
- [`ContentStateStoreTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/ContentStateStoreTest.java)
- [`ShellContentManagerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellContentManagerTest.java)
- [`ViewContentTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/ViewContentTest.java)
- [`EditorContentTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/EditorContentTest.java)
- [`MultiViewsTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/api/nbfx/multiview/MultiViewsTest.java),
  [`MultiViewElementRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.editor/test/unit/src/org/netbeans/api/nbfx/multiview/MultiViewElementRegistrationProcessorTest.java)
- [`MultiViewTabTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java)
- [`SplitHighlightTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SplitHighlightTest.java)
- [`ViewContentLifecycleTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ViewContentLifecycleTest.java),
  [`EditorContentLifecycleTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/EditorContentLifecycleTest.java)
- [`ContentManagerServiceTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ContentManagerServiceTest.java)
- [`CloseConfirmationTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CloseConfirmationTest.java)
- [`SessionRestorerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java),
  [`CustomWindowStateTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java)
- [`NbfxGlobalContextProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxGlobalContextProviderTest.java)

## 19.20 Current vs target

The baseline now has a lock-based generic manager with explicit activation and shell active-pane
synchronization, `SESSION_ONLY` view/editor adapters with public `_hex` view id encoding (note: the
variable-length `_` + hex form is not strictly injective; see chapter 9), a content-source API and
`SourceRouter`, and a full multi-view editor-tab subsystem (registry, annotation processor, lazy
elements, callbacks, Source toolbar, stand-in documents, split-aware focus, element persistence).
It also has fileless `DOCUMENT` restore via `SavedDocument`/`DocumentRestorer`, symmetric
shared-content prompts, and robust editor open/arriving/cleanup deduplication.

Still **Target only**:

- shell/editor call-site migration to `ContentSource` and production `SourceHandler`
  implementations;
- automatic generic `ContentStateStore`/`ContentFactory` session save/restore in the shell;
- a generic shell close-all/dispose pass for arbitrary open `Content` on shutdown;
- product-defined per-window shell frames for custom content (separate from multi-view elements).

Next: [20. Drag and drop](20-drag-and-drop.md).
