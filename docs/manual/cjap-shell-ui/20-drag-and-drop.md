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
# 20. Drag and drop

This chapter separates three mechanisms that share the word “drop” but are not one pipeline:

1. internal tab gestures reorder, split, or float JavaFX `Tab` objects;
2. external/domain gestures over `NbfxTabPane` may route through `DropHandler`;
3. navigator-owned file targets keep their own behavior and are explicitly excluded from pane routing.

Navigation: [previous: content, view, and editor lifecycle](19-content-view-and-editor-lifecycle.md) ·
[next: threading, focus, and accessibility](21-threading-focus-and-accessibility.md) · [manual home](README.md)

## 20.1 Current status

| Area | Status | Baseline behavior |
|---|---|---|
| Neutral transfer/target/request/decision/handler API | **Implemented** | Public `api.content` contracts with validation. |
| `DropRouter` discovery and deterministic first-accept routing | **Implemented** | Global services first, then layer handlers; target order is caller-supplied. |
| `@DropRegistration` layer generation | **Implemented** | Compile-time validation and `NbFx/DropHandlers` entries. |
| External drag routing over shell tab panes | **Implemented** | A package-private neutral adapter captures files/URIs/text/node data; internal navigator files now reach FILES handlers before legacy fallback. |
| Direct adapter routing tests | **Implemented** | `ExternalDropRoutingTest` constructs `ExternalDrop` and calls the routing method without a real `Dragboard`. |
| Internal tab reorder/split/float | **Implemented/Partial** | Internal gestures still move the same JavaFX `Tab`, but join/split/detach now prefer the policy-aware manager path and its undo edit; a direct `Tab`/`DockArea` fallback remains when no manager/content identity is available. |
| Pointer docking undo | **Implemented** | Pointer join, split/edge drop, tab detach/float and whole-group float record manager edits where the content identity is stable; `TabDropUndoTest` covers them. |
| File-open fallback | **Legacy** | Opens files through the editor-specific `ContentManager`. |
| Keyboard move alternative | **Implemented** | `TabMover` supports arrows/Enter and cancellation by Escape, mouse press, or window focus loss, with listener/drop-line cleanup; confirmed moves use the manager path when available. |
| Drop result accessible announcements | **Implemented** | Accepted/rejected external results update accessible text/help. |
| Pointer tab drags using `DockPolicy` | **Implemented for join/split/edge; detach uses manager float/undo** | Manager path evaluates `DefaultWindowManager.canDock`; refusals announce accessibly and return `setDropCompleted(false)`. External `DropRouter` remains separate; internal `tabDrag` is bypassed by external routing. |
| Internal tab-drag bypass in external routing | **Implemented** | `ExternalDrop.tabDrag` is detected from the private dragboard format; `routeExternalDrop` returns an unhandled, non-external route before target lookup or handler evaluation, so internal tab titles no longer leak to TEXT handlers. |
| Dock-rejection announcements and refused drop completion | **Implemented** | `DropAccessibility.dockRejected` announces policy/structural refusals prefixed "Move rejected"; refused detach/float/split handlers and overlay drops set `setDropCompleted(false)`. |
| Keyboard `TabMover` edge placement | **Implemented** | Pane-side candidates use `SPLIT_*` with that pane's group; whole-area edge candidates use `EDGE_*` targeting `PaneRole.MAIN`. |
| Overlay/window/global target integration in the shell | **Target only** | Vocabulary exists; pane routing supplies only CONTENT/GROUP/AREA. |
| Rich node adaptation, keyboard drop-handler invocation, Escape cancellation for external drops | **Target only** | Current node adaptation is a conservative JavaFX-node payload; external Escape semantics are not implemented. |
| Full RTL/high-contrast/reduced-motion drop feedback | **Target only** | Current feedback is CSS/pseudo-class based; see [chapter 21](21-threading-focus-and-accessibility.md). |

## 20.2 Public transfer and drop contracts

All types below are in `org.netbeans.api.nbfx.content` unless noted.

### Source vocabulary

```java
public interface TransferSource {
    TransferKind kind();
    Lookup data();
}
```

`data()` must be non-null, but may be `Lookup.EMPTY`.

[`TransferKind`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/TransferKind.java)
has built-ins `CONTENT`, `FILES`, `URIS`, `TEXT`, and `NODES`, with canonical values such as
`nbfx:files`. `TransferKind.of` accepts case-insensitive built-in short/canonical forms and namespaced
product kinds. Files and URIs are sources, not content kinds.

[`TransferMode`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/TransferMode.java)
is the closed enum `MOVE`, `COPY`, `LINK`.

### Targets

```java
public record DropTarget(DropTargetKind kind, String id) {
    public static DropTarget global();
}
```

[`DropTargetKind`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropTargetKind.java)
has `CONTENT`, `OVERLAY`, `GROUP`, `AREA`, `WINDOW`, and `GLOBAL`, plus namespaced product kinds.
The id is stable within its kind. `DropTarget.global()` is `GLOBAL` with an empty id. The record
rejects null kind/id but does not require a nonblank id for other target kinds.

Do not confuse this API record with
`org.netbeans.modules.nbfx.platform.docking.DropTarget<N>`, the internal pointer-docking record
`(pane, side)` used by `DockArea` and `TabMover`.

### Request

[`DropRequest`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropRequest.java)
is:

```java
public record DropRequest(
        TransferSource source,
        DropTarget target,
        Point2D location,
        TransferMode requestedMode,
        Lookup context) {}
```

- `source`, `target`, `requestedMode`, and `context` are required and non-null.
- `location` may be null for a keyboard-driven transfer that names its target/placement directly.
- For pointer drops the documented coordinate space is local to the target root.

### Decision and handler

[`DropDecision`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropDecision.java)
is:

```java
public record DropDecision(
        boolean allowed,
        TransferMode effect,
        String reasonKey,
        DockPlacement placement) {}
```

Validation:

- Accepted decisions require a non-null effect; null `reasonKey` becomes `""`.
- Rejected decisions require a nonblank reason key. The static `reject` factories set effect to null.
- `placement` is optional for an accepted decision and may be supplied on a rejection to explain the
  intended destination. The record constructor does not clear a non-null effect on rejection or force
  a placement on acceptance; the static factories express the normal shapes.

Helpers:

```java
DropDecision.allow(TransferMode.COPY, DockPlacement.INTO_GROUP);
DropDecision.reject("drop.file.unsupported");
DropDecision.reject("drop.area.readonly", DockPlacement.INTO_GROUP);
```

[`DockPlacement`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DockPlacement.java)
is shared with docking: `INTO_GROUP`, `BEFORE`, `AFTER`, `TAB_STRIP`, split/edge placements, `FLOAT`,
and `NEW_WINDOW`.

[`DropHandler`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropHandler.java)
is:

```java
public interface DropHandler {
    DropTarget target();
    Set<TransferKind> sourceKinds();
    DropDecision evaluate(DropRequest request);
    void perform(DropRequest request, DropDecision accepted);
}
```

`evaluate` must be pure and may run repeatedly during hover. `perform` runs once for an accepted
decision and must use that decision's effect and placement unchanged. Empty `sourceKinds()` means the
handler accepts no source; it is not a wildcard. There is no handler disposal method.

## 20.3 `@DropRegistration`: actual schema

The current annotation is **not** the shorter target sketch `@DropRegistration(target = ..., sources =
...)`.

```java
@DropRegistration(
        targetKind = "group",
        targetId = "nbfx:main",
        sources = {"files", "uris"},
        position = 42)
public final class DemoDropHandler implements DropHandler {
    public DemoDropHandler() { }
    // target(), sourceKinds(), evaluate(), perform()
}
```

[`DropRegistration`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropRegistration.java)
is source-retained, type-targeted, and repeatable through `@DropRegistrations`.

Processor requirements in
[`DropRegistrationProcessor`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/modules/nbfx/api/content/processors/DropRegistrationProcessor.java):

- Annotated element must be a public, concrete, non-abstract class implementing `DropHandler`.
- A nested class must be static. An explicit constructor, if any, must be public and no-argument; an
  implicit default constructor is accepted.
- `targetKind` is canonicalized through `DropTargetKind.of`; invalid values fail compilation.
- `targetId` must be nonblank and is trimmed.
- Every `sources` entry is canonicalized through `TransferKind.of`, deduplicated, and sorted. Empty or
  invalid sources fail compilation.
- Duplicate registrations of the same class/target-kind/target-id in one compilation fail. Different
  source lists do not make that key distinct.
- `position` defaults to `Integer.MAX_VALUE`.

Each registration emits an instance file under `NbFx/DropHandlers` with this logical schema:

```xml
<file name="demo-DemoDropHandler-nbfx-group-nbfx-main.instance"
      instanceClass="demo.DemoDropHandler">
    <attr name="position" intvalue="42"/>
    <attr name="targetKind" stringvalue="nbfx:group"/>
    <attr name="targetId" stringvalue="nbfx:main"/>
    <attr name="sources" stringvalue="nbfx:files,nbfx:uris"/>
</file>
```

The filename is sanitized; the significant routing metadata is the attributes and the instance class.
The processor does not verify that the handler's runtime `target()`/`sourceKinds()` methods agree
with the annotation. `DropRouter` uses the runtime methods.

**Registration limitation:** the processor rejects blank `targetId`, so an annotation cannot directly
declare `DropTarget.global()` (whose id is empty). A global fallback can be supplied by a global
`DropHandler` service or hand-authored layer metadata.

## 20.4 `DropRouter` discovery and routing algorithm

[`DropRouter`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DropRouter.java)
is an implementation-package utility, not public product API.

### Discovery

```text
discover()
  LinkedHashSet handlers
  add Lookup.getDefault().lookupAll(DropHandler.class)
  add Lookups.forPath("NbFx/DropHandlers").lookupAll(DropHandler.class)
  return immutable snapshot
```

Global services therefore precede layer handlers, and identity/equality duplicates are removed while
preserving first occurrence. Discovery happens on each shell routing attempt; there is no router
cache, invalidation model, or disposal pass.

### Resolution

```mermaid
flowchart TD
    A[resolveDetailed source, targets, location, mode, context, handlers] --> B{Validate arguments}
    B -->|null required argument| X[NullPointerException]
    B --> C[firstRejection = null]
    C --> D[Next target in caller priority order]
    D -->|no more targets| Z[Reject firstRejection or drop.no-handler]
    D --> E[Build DropRequest for target]
    E --> F[Next handler in supplied order]
    F -->|no more handlers| D
    F --> G{Non-null, exact target, source kind contained?}
    G -->|no| F
    G --> H[handler.evaluate request once]
    H --> I{Accepted?}
    I -->|yes| Y[ResolvedDrop handler + request + decision]
    I -->|no, first rejection| C
    I -->|no, later rejection| F
```

`resolve(...)` returns only the accepted `Optional<ResolvedDrop>`. `resolveDetailed(...)` returns a
`Resolution` containing exactly one of:

- `resolved`: accepted handler/request/decision; or
- `rejection`: the **first** rejected decision in target-then-handler order, or
  `DropDecision.reject("drop.no-handler")` if no matching handler rejected.

Handlers with a null target/source-kind result can throw; the router does not isolate handler
exceptions. Null handlers, null targets in the target list, and null decisions are skipped. A handler
with the wrong target or source kind is not evaluated.

`ResolvedDrop` itself rejects a non-allowed decision, and `Resolution` rejects missing/double outcomes
or an allowed “rejection.”

**Coordinate limitation:** `resolveDetailed` requires non-null `location`, even though `DropRequest`
allows null for keyboard transfers. It also reuses the same point for every target without converting
between target roots. A custom caller must perform target-specific coordinate conversion itself.

## 20.5 Internal tab drags: separate legacy pipeline

An internal drag starts only from a tab header whose graphic is a `Label`:

1. `NbfxTabPane` generates a UUID, stores the `Tab` in a process-wide drag registry, and sets
   `tabDragInProgress`.
2. It shows one near-transparent `Stage` per screen to catch drops outside the application and prevent
   click-through.
3. It starts a JavaFX `MOVE` drag with private data format `application/x-nbfx-tab-id` and a string
   title; a snapshot is used as the drag view when available.
4. Pane event filters recognize the private format before content controls can consume it.
5. Over a pane tab strip, `TabDropIndicator` computes an insertion index and shows a placeholder tab.
6. Near a dock edge, `DockArea.dropTargetAt` chooses a split/edge target and draws a drop line.
7. A **join/reorder** drop calls `applyJoinDrop`. When `Docking.windowManager()` exists, the dragged
   tab has a stable `ContentId` and the target is an `NbfxTabPane`, it uses
   `WindowManager.attach(content, targetGroup, index)`. A same-pane drop at the current position only
   selects the content and creates no edit; a real move records the manager's undo edit. If any of
   those preconditions is missing, the direct `Tab`/`DockArea` fallback moves the same tab.
8. A **split/edge** drop calls `applySplitDrop`. The manager path builds a `DockRequest` from the
   source group, target group/area and side-derived placement (`SPLIT_*` for a pane edge with the
   pane's group, `EDGE_*` for the whole-area edge with target area `MAIN` and null group), requests
   `MOVE` and calls `WindowManager.dock`. `DefaultWindowManager.canDock` evaluates `DockPolicy`; a
   rejection returns without mutating the layout, announces the rejection through
   `DropAccessibility.dockRejected`, and makes `applySplitDrop` return `false` so the drag handler
   sets `setDropCompleted(false)`. An accepted split is an undoable edit. Without a stable content
   identity/manager the direct `DockArea` split runs.
9. Drop on a screen overlay floats the tab into a detached pane whose top-left is the drop point
   minus `(450, 20)`. The normal manager path (`floatContentAtForGesture`) uses the manager's
   `600 x 400` default size and records the float as an undoable edit; the direct `floatTab` fallback
   uses `900 x 650`. If capability/policy/drag-out refuses the float, `detachTabToWindowAt` returns
   `false`, `TabDragOverlays.completeDrop` returns `false`, and the overlay's drop handler calls
   `setDropCompleted(false)` rather than claiming success.
10. Group moves/context-menu floating and the keyboard `TabMover` use
    `moveGroupForGesture`/`movePaneForGesture` when a `DefaultWindowManager` and stable group/content
    identities are available; otherwise they fall back to the direct tab movement/reparenting.
11. Drag done hides overlays/indicators, clears the tab's registry entries, and closes emptied
    detached windows. Window close is deferred while dragging because closing a native view mid-drag
    can crash Cocoa.
12. Internal tab drags are recognized by the private `application/x-nbfx-tab-id` dragboard content.
    The external adapter records `tabDrag = true`; `routeExternalDrop` bypasses the external router
    entirely for such drags (and for navigator-owned targets), returning no resolution and
    `external=false`, so no `DropHandler.evaluate` or `perform` runs.

A same-pane no-op reorder is suppressed when the computed index is the current index or immediately
after it. A detached pane is not split by pointer drag. A pane's only tab dragged within itself has
no split target.

This path still uses internal `Tab` and workspace `DropTarget` objects. It does **not** create a
neutral `TransferSource.CONTENT` or call `DropRouter`. It now consults `DefaultWindowManager` policy
and undo for gestures that have stable content/group identities; those manager rules are documented
in [chapter 10](10-docking-requests-and-policies.md). The direct `Tab`/`DockArea` mutation remains the
fallback for manager-less or identity-less fixtures and legacy hosts.

The external adapter's `tabDrag` flag now causes a full bypass in `routeExternalDrop`: no external
target lookup or handler evaluation occurs, so even a labeled internal tab drag cannot be offered to
TEXT handlers. See section 20.6 for the adapter and test details.

## 20.6 External DropRouter pipeline over a tab pane

The external pipeline remains separate from pointer-gesture manager/undo work: an internal pointer
join/split/detach never enters `routeExternalDrop` (and the adapter's `tabDrag` flag is also an early
bypass), while OS/domain drags resolve handlers as described below with deterministic encoded content ids
and encoded-equality target matching.

`NbfxTabPane.addFileDropHandlers` installs event filters for non-slide panes. The sliding panel has no
pane drop handlers because a dropped tab/file would be lost when the panel hides.

```mermaid
sequenceDiagram
    participant OS as External/domain Dragboard
    participant Pane as NbfxTabPane event filter
    participant Route as tryRouteExternalDrop
    participant Router as DropRouter
    participant H as DropHandler
    participant Legacy as editor ContentManager
    participant A11y as DropAccessibility

    OS->>Pane: DRAG_OVER / DRAG_DROPPED
    Pane->>Route: tryRouteExternalDrop
    Route->>Route: ExternalDrop.from + DropRouter.discover (eager)
    Route->>Route: navigator-owned target OR tabDrag? -> silent no-op
    Route->>Route: CONTENT if resolvable (encoded ContentId equality), then GROUP, then AREA
    Route->>Route: null/empty handlers -> drop.no-handler
    Route->>Router: FILES, then URIS, then TEXT, then NODES
    Router->>H: evaluate matching target/source once
    H-->>Router: decision
    Router-->>Route: first accepted or first rejection
    alt accepted on DRAG_OVER
        Route-->>Pane: effect MOVE/COPY/LINK
        Pane->>Pane: highlight content tab or whole pane
    else accepted on DRAG_DROPPED
        Pane->>H: perform(request, accepted decision)
        Pane->>A11y: accepted
        Pane->>OS: setDropCompleted(true)
    else no acceptance
        Pane->>Legacy: resolve openable FileObjects
        alt legacy files available and editor manager exists
            Pane->>Legacy: openFileInto for each file
            Pane->>A11y: accepted
            Pane->>OS: setDropCompleted(true)
        else external payload but no fallback
            Pane->>A11y: rejected(retained rejection or drop.open.failed)
        end
    end
```

### Neutral drag adapter and file extraction

[`ExternalDrop`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ExternalDrop.java)
is a package-private record in `platform.shell`, not product API:

```java
record ExternalDrop(
        List<File> files,
        String url,
        String text,
        Node gestureSource,
        Node pickedNode,
        Point2D location,
        boolean withinDropTarget,
        boolean tabDrag) {}
```

Its compact constructor converts null files to an empty list and defensively copies with
`List.copyOf`. `ExternalDrop.from(pane, event)` captures:

| Field | Source |
|---|---|
| `files` | `FileDragAndDrop.localFilesFrom(event.getDragboard())` |
| `url` | Dragboard URL when `hasUrl()` |
| `text` | Dragboard string when `hasString()` |
| `gestureSource` | Event gesture source when it is a JavaFX `Node`, otherwise null |
| `pickedNode` | Intersected node from `event.getPickResult()`, otherwise null |
| `location` | Pane-local scene coordinates, falling back to event-local x/y |
| `withinDropTarget` | Whether the event target is inside a node marked by `FileDragAndDrop.markDropTarget` |
| `tabDrag` | Whether the dragboard carries a known private nbfx tab id |

`hasPayload()` is exactly:

```text
nonempty files
    OR nonnull/nonblank URL
    OR nonnull/nonempty text (whitespace-only text counts)
    OR nonnull gestureSource when tabDrag is false
```

[`FileDragAndDrop.localFilesFrom`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FileDragAndDrop.java)
first checks whether the private `application/x-nbfx-files` content is a string. If so, it splits
that string on newlines, skips blank entries, and creates `File` objects. Those private paths **win**
over `Dragboard.getFiles()` even when standard files are also present. Only when the private content
is not a string does it fall back to `hasFiles()`/`getFiles()`. It returns an immutable list and does
not normalize paths or require the files to exist.

This fixes the previous internal-navigator gap: private navigator file drags now produce a nonempty
FILES source and can reach FILES handlers. The legacy `filesFrom`/cached `FileObject` resolution uses
the same extraction before converting to `FileObject`.

### Production routing order

`tryRouteExternalDrop` is a one-line composition:

```java
return routeExternalDrop(pane, ExternalDrop.from(pane, event), DropRouter.discover());
```

Java evaluates the adapter and handler discovery before entering `routeExternalDrop`. Therefore
payload parsing, coordinate conversion, owned-target inspection, and global/layer handler discovery
happen **eagerly even for a navigator-owned no-op**. Only then does routing:

1. return a non-external no-op for `withinDropTarget` or `drop.tabDrag()` (no target lookup,
   no handler evaluation, `external=false`);
2. build CONTENT/GROUP/AREA targets from the captured picked node;
3. return synthetic `drop.no-handler` for an empty target list or null/empty handler list;
4. try FILES, URIS, TEXT, then NODES with requested mode `COPY` and context `Lookup.EMPTY`.

`DropRouter.resolveDetailed` itself rejects a null handler collection, but the shell routing method
checks null/empty first and returns its own `drop.no-handler` route. Handler `evaluate` exceptions and
later `perform` exceptions are not caught by this pipeline.

### Target order

For an `NbfxTabPane`, `dropTargetsFor` supplies at most:

1. `CONTENT` — only when the pick result is a real tab header and a content id can be resolved;
2. `GROUP` — always, using `NbfxTabPane.groupId().value()`;
3. `AREA` — always, using `NbfxTabPane.role().name()` such as `MAIN`.

There is no `OVERLAY`, `WINDOW`, or `GLOBAL` target in this shell-produced list. A plain JavaFX
`TabPane` produces an empty list and therefore no external routing.

Content ids are derived as follows:

- View tabs: `ViewContent.contentId(viewId)` — the public deterministic `_hex` encoder used by
  `ViewContent.id()` (chapter 19): safe `[A-Za-z0-9.-]` characters stay, other code points become
  `_<lowercase hex>`, including `_` becoming `_5f`. `a/b` and `a_2fb` remain distinct, but the
  variable-length undelimited hex is **not strictly injective**: crafted ids such as `a/b` and
  `a`+U+02FB share `nbfx:view.a_2fb`. Construction never throws for arbitrary ids, but colliding ids
  share content identity.
- Editor tabs: `new EditorContent(document).id()` directly from the stable per-document adapter.
  `NbfxTabPane.contentIdForTab` derives both adapter identities directly; it does **not** resolve the
  generic `ContentManager` through global lookup, so standard editor tabs contribute CONTENT targets
  even though the per-shell manager is not globally published. It also means content ids are stable
  even before any manager lookup/open call.
- **Content target matching by encoded equality:** `dropTargetsFor` builds the CONTENT target with
  `id.value()` from `contentIdForTab`, and `showRoutedDropHighlight` finds the matching tab by
  comparing each candidate tab's `contentIdForTab(tab).map(ContentId::value)` with the request
  target's `id()` string. `DefaultWindowManager.findTab(ContentId)` similarly first looks up the
  content manager and then falls back to comparing `ViewContent.contentId(viewId).equals(contentId)`
  for view tabs. Thus both sides use the same encoded `ContentId` value; there is no raw view-id
  string comparison and no globally published generic manager requirement.
- An older limitation claiming raw view ids were concatenated and could throw on invalid characters
  no longer applies; the only remaining non-match is an element/tab without a resolvable content id
  (for example a plain non-view/non-editor tab), which simply contributes no CONTENT target.

### Source order and payload adaptation

The shell tries sources in this exact order, stopping at the first accepted handler:

| Order | `TransferKind` | Detection | `TransferSource.data()` | Requested mode/context |
|---:|---|---|---|---|
| 1 | `FILES` | Nonempty `ExternalDrop.files()` from `localFilesFrom` | `Lookups.fixed` of the immutable `File` list | `COPY`, `Lookup.EMPTY` |
| 2 | `URIS` | Nonnull, nonblank adapted URL | Lookup containing the URL string | `COPY`, `Lookup.EMPTY` |
| 3 | `TEXT` | Nonnull, nonempty adapted text; whitespace counts | Lookup containing the text | `COPY`, `Lookup.EMPTY` |
| 4 | `NODES` | Nonnull gesture-source `Node` and `tabDrag == false` | Lookup containing the source node, then nonblank URL/nonempty text if present | `COPY`, `Lookup.EMPTY` |

The location is `tabPane.sceneToLocal(event.getSceneX(), event.getSceneY())`, with event-local
coordinates as a fallback. The router receives one tab-pane-local point for all targets.

Important limitations:

- The shell always requests `COPY`; it does not translate JavaFX modifier keys into neutral MOVE/LINK.
- `context` is always `Lookup.EMPTY`; selected content, shell services, and action metadata are not
  supplied to the handler.
- Internal navigator file drags use private format `application/x-nbfx-files`; `localFilesFrom`
  extracts those newline-separated paths, so they reach FILES handlers as well as the legacy
  file-open fallback.
- **Internal tab drags bypass external routing:** the adapter marks `tabDrag` when the dragboard
  carries `NbfxTabPane.TAB_DATA_FORMAT` and has a registered dragged tab. `routeExternalDrop` returns
  immediately for `tabDrag` with no resolution and `external=false`, before targets/handler
  evaluations, even if the dragboard also carries a title string (`Dragboard` text). The title text
  therefore cannot reach TEXT (or any other) external handler. `ExternalDrop.hasPayload()` still
  excludes the gesture node when `tabDrag` is true, but the early bypass is the operative rule.
- A real internal tab drag is handled by `NbfxTabPane`'s own drag handlers (`applyJoinDrop`,
  `applySplitDrop`, `detachTabToWindowAt`, manager `floatContentAtForGesture`), not by `DropRouter`.
- `TabDragOverlays.completeDrop(tab, x, y)` returns false when no drop handler is installed or the
  handler predicate rejects; the overlay `DRAG_DROPPED` handler sets `setDropCompleted(false)` for an
  unknown dragboard tab id or refused drop, so a refused drag-out never reports completion.
- NODES is not a `NodeModel`/selection adapter. It exposes the JavaFX gesture-source node plus any
  URL/text. Multi-selection order and domain-node semantics are not reconstructed.
- A drag carrying files and text can evaluate FILES handlers first, then URIS/TEXT/NODES handlers if
  all FILES handlers reject. The earliest non-null resolution rejection is retained. Because
  `resolveDetailed` always returns a rejection, including synthetic `drop.no-handler` when no handler
  matches, a FILES attempt with no matching handler can mask a later real URIS/TEXT/NODES rejection.

### Navigator-owned targets

`FileDragAndDrop.markDropTarget(node)` marks a node/ancestor as owning file drops. If the event target
is within such a node, `routeExternalDrop` and `openableFilesOf` leave the gesture alone. This lets
navigator trees import files into their own folders instead of the editor pane opening them. The
adapter and handler discovery have already run before this no-op, as described above.

The private internal file format deliberately prevents dropping nbfx navigator files into another
application. External Finder/Explorer files use the standard JavaFX file list when no private string
payload is present.

## 20.7 Acceptance, rejection, and legacy fallback

### Handler acceptance

On DRAG_OVER, an accepted decision:

- maps neutral MOVE/COPY/LINK to the corresponding single JavaFX transfer mode;
- highlights the matching tab for CONTENT or the whole pane for GROUP/AREA;
- consumes the event so content controls do not swallow it.

On DRAG_DROPPED, routing runs again. The shell calls:

```java
drop.handler().perform(drop.request(), drop.decision());
```

then announces acceptance and sets drop completed. The decision from the drop-time evaluation is
authoritative; a hover decision is not cached. Because `perform` returns void, the shell announces
acceptance even if the handler's implementation does nothing. An exception from `evaluate` or
`perform` is not caught by this pipeline, so announcement/completion may not occur.

### Rejection

A handler rejection does not immediately terminate the gesture. The router continues to other
handlers/targets/source kinds. If none accepts, the shell tries the legacy file fallback. Thus an
openable file may still open even though a FILES handler rejected it; the handler rejection is only
announced if there is no successful fallback.

If the target list or handler list is empty, shell routing returns synthetic `drop.no-handler`
without evaluating a handler. Otherwise, if no handler matches or all reject, `resolveDetailed`
supplies a rejection for that source attempt. Across source attempts, the shell retains the earliest
non-null result; this may be a synthetic `drop.no-handler` from an earlier FILES/URI/TEXT attempt even
when a later source has a more specific real rejection. There is no visual rejection reason on hover;
feedback is primarily the absence of an accepted highlight plus the post-drop announcement.

### Internal dock rejections and completion

Internal pointer/keyboard docking does not use `DropRouter`, but its policy/structural failures are
both silent-safe and announced:

- `DefaultWindowManager` calls `DropAccessibility.dockRejected(pane, reasonKey)` on refused
  `dock`/`redock`/`floatContent`/`floatGroup`/gesture paths, choosing a visible source/target/fallback
  pane when available. `dockRejected` announces `Move rejected: <localized-or-raw reason>.` using
  the same accessible-text/help mechanism; `dock.content.missing`, `dock.target.missing`, and
  `dock.placement.unsupported` have built-in messages, other reason keys are shown verbatim.
- A refused split returns `false` from `applySplitDrop`; the internal `DRAG_DROPPED` filter then
  calls `setDropCompleted(false)`.
- A refused detach/float (capability or `DockPolicy`, including a slide pane) returns `false` from
  `detachTabToWindowAt`/`floatContentAtForGesture`; overlay `completeDrop` returns `false` and the
  overlay drop handler calls `setDropCompleted(false)`. `TabDragOverlays.completeDrop` is false when
  no drop handler is installed or its predicate rejects, and an unknown drag-tab id also sets
  completion false.
- Accepted manager operations still record undo/redo as described in chapter 10; a rejected policy
  route never falls back to direct unrecorded mutation.

### Legacy file-open fallback

`openableFilesOf`:

1. requires a file payload;
2. excludes navigator-owned targets;
3. resolves/caches `FileObject`s on the pane;
4. keeps only `FileTypes.isOpenable` files.

Folders, binary/unopenable files, and unresolved paths are omitted. If at least one file remains and
the global editor `ContentManager` exists, each is opened through `openFileInto`:

- an already-open file is revealed/selected and is not moved by `openFileInto`;
- for a new file, the editor manager chooses its initial pane with
  `NbfxTabPane.editorHome(mainPane, editorContext)`: the active document's eligible showing pane when
  available, otherwise a fallback docked editor pane when the main pane is not in the dock area, and
  finally the main pane;
- `openFileInto` queues a later FX pulse and moves/selects the new tab in the drop pane only if the
  created tab is not already there;
- the pane announces acceptance and sets drop completed when the manager exists.

If the editor manager is missing, the reason is `drop.open.failed`. If it exists but cannot create a
particular editor (for example no `EditorService`), `openFile` logs and returns; the drop pipeline has
no per-file success result and may still announce acceptance. Unopenable members of a mixed file list
are silently skipped.

## 20.8 Highlighting and accessible announcements

### Visual feedback

[`TabDropIndicator`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/TabDropIndicator.java)
provides:

| Gesture/target | Feedback |
|---|---|
| Internal tab joining a pane | `:drop-target` pane pseudo-class and temporary non-closable `nbfx-placeholder-tab` at the insertion index |
| Internal split/edge | Pane highlight is cleared; `DockArea` draws the split/edge line |
| Accepted CONTENT handler | Adds `nbfx-drop-content-target` to the exact tab header |
| Accepted GROUP/AREA handler or legacy file | `:drop-target` on the pane, no placeholder |
| Exit/drag done/drop | Hides line/header class and removes placeholder |

CONTENT highlighting is available for both view and editor tab headers. `TabDropIndicator.tabAt`
accepts normal JavaFX editor headers, and `contentIdForTab` resolves editor content without a global
manager lookup.

The placeholder uses a scaled transparent snapshot of the dragged tab label when available. Header
lookup is based on JavaFX skin style classes (`tab`, `tab-container`, `headers-region`) and excludes
placeholder tabs. Skin changes can therefore affect hit-testing.

### Screen-reader result announcements

[`DropAccessibility`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibility.java)
uses JavaFX accessible-attribute notifications, not a dedicated ARIA live region:

- If the pane has no accessible text, the result becomes `accessibleText` and `TEXT` is notified.
- Otherwise the existing accessible text is preserved, the result becomes `accessibleHelp`, and `HELP`
  is notified.
- Accepted: `Drop accepted.`
- Rejected: `Drop rejected: <reason>.`
- `drop.no-handler` becomes `no handler accepts this item`.
- `drop.open.failed` becomes `no content host is available`.
- Dock rejection (`dockRejected`, internal pointer/keyboard moves): `Move rejected: <reason>.` with
  built-in text for `dock.content.missing`, `dock.target.missing`, and
  `dock.placement.unsupported`; other reason keys verbatim.
- Any other reason key is inserted verbatim; there is no bundle lookup for product reason keys.

Navigator-owned drop targets are silent. Internal tab drags are bypassed before external routing and
therefore never announced by `DropAccessibility` (their handled internal drop is silent). A
no-handler gesture is announced only when routing marks it external. The implementation test is
[`DropAccessibilityTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibilityTest.java),
covering accepted/rejected text, existing-text preservation via `accessibleHelp`, raw policy reason
insertion, and dock rejection localization (`Move rejected: dock.policy.denied.` / target missing).

## 20.9 Keyboard move alternative

[`TabMover`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/TabMover.java)
is launched by the tab context menu's Move/Move Group commands. It is a move UI, not an external
`DropHandler` keyboard protocol.

```text
Start: install scene key/mouse filters and window-focus listener; focus window; show first candidate
Arrow keys: choose nearest candidate in that direction
Enter: perform join/move/split, then run full cleanup
Escape, mouse press, or window focus loss: cancel without moving and run full cleanup
Cleanup: remove key/mouse filters and focus listener, hide drop line/frame, clear active mover
```

Candidates include joining each other pane, splitting beside eligible panes, and docking along the
four area edges when more than one leaf exists. Moving a single-tab pane avoids a meaningless
self-split. Moving a detached group either joins its tabs into another pane or creates a new main-area
pane and closes the detached window. Confirming a move prefers the manager path
(`move`/`dock`/`moveGroupForGesture`/`movePaneForGesture`), so policy and undo apply; only a missing
manager/content identity uses the direct `moveTab`/`dock` fallback.

**Edge placement:** a candidate next to an existing pane carries `new DropTarget<>(pane, side)`
(`pane` non-null, `isArea() == false`) and its manager `DockRequest` uses `SPLIT_LEFT`,
`SPLIT_RIGHT`, `SPLIT_TOP`, or `SPLIT_BOTTOM` with the target pane's group id and
`targetArea == null`. A candidate along the whole dock area carries `new DropTarget<>(null, side)`
(`isArea() == true`) and maps to `EDGE_LEFT/RIGHT/TOP/BOTTOM`, `targetArea = PaneRole.MAIN`, and
`targetGroup == null`. Joining a pane uses `manager.move(contentId, targetGroup, targetIndex)`;
splitting uses `manager.dock(...)`. The direct fallback uses `NbfxTabPane.moveTab` for joins or
`NbfxTabPane.dock` for split/edge targets. The move is confirmed only if the manager operation ran;
a `DockPolicy` rejection does not fall back to direct mutation.

[`TabMoverTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabMoverTest.java)
covers Escape cancellation and explicit `cancelActive()`, including the invariant that the tab stays
in its original pane. It does **not** assert window-focus-loss cancellation or listener cleanup.
[`TabMoverUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabMoverUndoTest.java)
covers confirmed keyboard tab/group moves recording one undo edit and undo restoration; pointer
join/split/edge/detach manager undo is covered by
[`TabDropUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabDropUndoTest.java).

## 20.10 Copyable handler example

This handler matches the runtime GROUP id for the standard main pane. It uses the actual annotation
schema and preserves the accepted decision.

```java
package example.drop;

import java.io.File;
import java.util.Collection;
import java.util.Set;
import javafx.scene.control.Label;
import org.netbeans.api.nbfx.content.*;
import org.openide.util.Lookup;

@DropRegistration(
        targetKind = "group",
        targetId = "nbfx:main",
        sources = {"files", "uris"},
        position = 100)
public final class ImportDropHandler implements DropHandler {

    private static final DropTarget TARGET =
            new DropTarget(DropTargetKind.GROUP, "nbfx:main");

    @Override public DropTarget target() { return TARGET; }

    @Override public Set<TransferKind> sourceKinds() {
        return Set.of(TransferKind.FILES, TransferKind.URIS);
    }

    @Override public DropDecision evaluate(DropRequest request) {
        if (request.source().kind() == TransferKind.FILES) {
            Collection<File> files = request.source().data().lookupAll(File.class);
            if (files.isEmpty()) {
                return DropDecision.reject("example.drop.noFiles",
                        DockPlacement.INTO_GROUP);
            }
        } else if (request.source().data().lookup(String.class) == null) {
            return DropDecision.reject("example.drop.noUri",
                    DockPlacement.INTO_GROUP);
        }
        return DropDecision.allow(request.requestedMode(), DockPlacement.INTO_GROUP);
    }

    @Override public void perform(DropRequest request, DropDecision accepted) {
        // Use accepted.effect() and accepted.placement(); do not recompute another effect.
        // UI mutation belongs on the FX thread. Blocking import work belongs off it.
        String summary = accepted.effect() + " into " + accepted.placement();
        System.out.println(summary + ": " + request.source().data().lookupAll(Object.class));
    }
}
```

The shell will display `example.drop.noFiles`/`example.drop.noUri` verbatim in a rejection
announcement. `DropAccessibility` is package-private and `final`, with static package-private methods,
so products cannot extend or call it. Only `drop.no-handler` and `drop.open.failed` receive platform
bundle localization; products can use those recognized keys for standard localized copy. Localizing
arbitrary product reason keys requires a platform change and is **Target only**.

A custom host can call `DropRouter` directly, but must supply a non-null point even for a keyboard
transfer and must convert coordinates for each target root. `DropRouter` and `DefaultContentManager`
are implementation types, so this is an internal/custom-host technique rather than an API-only
product recipe.

## 20.11 Errors and ownership checklist

- **Compile time:** invalid handler type/constructor, invalid target/source token, empty sources, blank
  target id, or duplicate class/target registration fails annotation processing.
- **Routing time:** null required `DropRouter` arguments throw `NullPointerException`; shell routing
  separately converts a null/empty handler list to `drop.no-handler`. No matching handler yields the
  same synthetic reason, and handler exceptions are not isolated.
- **Construction time:** deriving a CONTENT target id never throws for an arbitrary view id because
  `ViewContent.contentId` is total and deterministic but not strictly injective for crafted Unicode
  ids; a tab with no resolvable view/editor identity simply skips CONTENT targeting.
  contributes no CONTENT target.
- **Drop time:** a handler's `perform` owns its mutation and error reporting. The shell does not roll
  back partial work or verify completion. Internal refused drag-out/split/detach paths must return
  false and report `setDropCompleted(false)`; `DockPolicy` refusal announces `Move rejected: ...`.
- **Ownership:** internal tab moves preserve the same `Tab`/node. External handlers own their source
  data interpretation and must honor MOVE/COPY/LINK. The shell does not remove a source after a
  handler accepts.
- **Disposal:** discovered handlers have no lifecycle/disposal hook. Per-target caches for resolved
  files live in node properties; drag registry entries are cleared on drag done. Screen-overlay
  stages are created lazily per screen and hidden after a drag, not disposed, and the static overlay
  drop handler remains installed for the process lifetime.

## 20.12 Source and test map

### Implementing source

- [`TransferKind`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/TransferKind.java),
  [`TransferMode`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/TransferMode.java),
  [`TransferSource`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/TransferSource.java)
- [`DropTargetKind`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropTargetKind.java),
  [`DropTarget`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropTarget.java),
  [`DropRequest`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropRequest.java),
  [`DropDecision`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropDecision.java),
  [`DropHandler`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropHandler.java)
- [`DropRegistration`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/api/nbfx/content/DropRegistration.java),
  [`DropRegistrationProcessor`](../../../nbfx-platform/nbfx.api.content/src/org/netbeans/modules/nbfx/api/content/processors/DropRegistrationProcessor.java)
- [`DropRouter`](../../../nbfx-platform/nbfx.platform.content/src/org/netbeans/modules/nbfx/platform/content/DropRouter.java)
- [`NbfxTabPane`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java)
  (internal drag handlers and `routeExternalDrop`),
  [`ExternalDrop`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ExternalDrop.java),
  [`FileDragAndDrop`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/FileDragAndDrop.java)
- [`TabDropIndicator`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/TabDropIndicator.java),
  [`TabDragOverlays`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/TabDragOverlays.java),
  [`TabMover`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/TabMover.java),
  [`TabContextMenu`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/TabContextMenu.java),
  [`DefaultWindowManager`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultWindowManager.java)
  (policy gate, `attach`/`move`/`dock` undo edits and gesture entry points)
- [`DropAccessibility`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibility.java)

### Tests

- [`DropRouterTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/DropRouterTest.java)
  covers priority, all source kinds, authoritative effect, first rejection, no-handler reason, and
  wrong-kind skipping.
- [`DropRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/DropRegistrationProcessorTest.java)
  covers generated attributes, invalid sources, duplicate registration, and processor discovery.
- [`DropAccessibilityTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DropAccessibilityTest.java)
  covers accepted/rejected/dock-rejected announcements, built-in reason localization, and preservation
  of existing accessible text via `accessibleHelp`.
- [`ExternalDropRoutingTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ExternalDropRoutingTest.java)
  directly constructs the neutral adapter and checks FILES/URIS/TEXT/NODES routing, source priority,
  rejection retention, and tab-drag/navigator-owned no-ops (tabDrag resolved null, external false, zero
  evaluations).
- [`TabMoverTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabMoverTest.java)
  covers Escape and explicit cancellation, not window focus loss; `TabMoverUndoTest` covers confirmed
  keyboard moves/undo.
- [`TabDropUndoTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/TabDropUndoTest.java)
  covers pointer join/split/detach manager paths and undo/redo, context-menu group/float edits, policy
  rejection without fallback, and selection restoration.
- [`NbfxTabPaneFloatTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPaneFloatTest.java)
  covers refused slide-pane drag-out and `TabDragOverlays.completeDrop` returning false.
- [`WindowManagerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowManagerTest.java)
  covers policy-refused float/group moves announcing `dock.policy.*` and refused drag-out not
  reporting completion.

`ExternalDropRoutingTest` does not exercise a real `Dragboard`, `ExternalDrop.from`, private
`application/x-nbfx-files` parsing, handler `perform`, the legacy fallback, highlighting, or
screen-overlay floating. There is still no dedicated end-to-end JavaFX dragboard integration test for
those paths.

## 20.13 Current vs target

The [target drag-and-drop reference](../../reference/cjap-shell-ui.md#18-drag-and-drop) requires
internal content/group drags to use docking policy, external/domain drags to route through
content/overlay/group/area/global handlers, Escape cancellation, ordered multi-selection, non-color
rejection reasons, and keyboard/command equivalents for every operation.

The baseline has the neutral contracts, a testable drag adapter, deterministic handler routing, pane
integration, file fallback, visual feedback, dock/result announcements, and a keyboard move UI with
focus-loss cancellation and explicit split-vs-edge placement. Internal pointer join/split/edge/float
gestures use the policy-aware manager and its undo edits when content/group identity is stable, with a
direct `Tab`/`DockArea` fallback for manager-less hosts. Internal tab drags bypass external routing
entirely, and view content targets use the injective `ViewContent.contentId` encoding with encoded
`ContentId` equality on both sides. Remaining gaps are the full target
content/overlay/group/area/global chain, complete node/Escape/keyboard-drop/localization semantics,
and end-to-end real `Dragboard` coverage. Standard editor tabs contribute CONTENT targets through
their direct `EditorContent` identity without requiring a globally published manager.

Next: [21. Threading, focus, and accessibility](21-threading-focus-and-accessibility.md).
