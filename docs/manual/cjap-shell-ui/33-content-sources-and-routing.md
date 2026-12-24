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
# 33. Content sources and routing

**Baseline:** `6d8f3767df` (`main`).

`api.content` 1.7 adds a neutral source-to-content routing contract. It is intentionally separate from
drag-and-drop routing: `DropRouter` routes drop gestures to `DropHandler`s, while `SourceRouter`
routes a `ContentSource` to a handler that produces ready-to-open `Content` instances.

## 33.1 Public contracts

```java
public record ContentSource(TransferKind kind, Lookup data) {
    public static ContentSource of(TransferKind kind, Lookup data);
    public static ContentSource of(TransferKind kind, Object... data);
}

public interface SourceHandler {
    Set<TransferKind> sourceKinds();
    default int priority() { return 0; }
    default boolean canHandle(ContentSource source) { return true; }
    List<Content> open(ContentSource source) throws ContentCreationException;
}

public interface ContentManager {
    // existing methods ...
    default void open(ContentSource source) throws ContentCreationException {
        throw new UnsupportedOperationException("open(ContentSource) is not supported");
    }
}
```

Rules:

- `ContentSource.kind` and `data` are non-null. `of(kind, Object...)` rejects null arrays/elements
  and wraps values in `Lookups.fixed(...)`; no `FileObject` is required.
- `SourceHandler.sourceKinds()` must be non-null; an empty set accepts no source.
- Higher `priority()` runs first. Equal priority breaks by implementation class name.
- `canHandle` is called only after the source kind matches, and defaults to `true`.
- `open` must return a non-empty list of non-null contents with non-null unique `ContentId`s.
- `ContentManager.open(ContentSource)` is a default method for source compatibility; custom
  managers that do not implement it throw `UnsupportedOperationException`.

## 33.2 Routing algorithm

`SourceRouter` is a public utility in the `platform.content` implementation package:

```java
static List<SourceHandler> discover();
static Optional<ResolvedSource> open(ContentSource source);
static Optional<ResolvedSource> open(ContentSource source,
        Collection<? extends SourceHandler> handlers);

public record ResolvedSource(SourceHandler handler, List<Content> contents) {}
```

Routing:

1. Discover handlers from `Lookup.getDefault().lookupAll(SourceHandler.class)` (or use the supplied
   collection).
2. Skip null handlers.
3. Sort by priority descending, then implementation class name ascending.
4. Select the first handler whose `sourceKinds()` contains the source kind and whose `canHandle`
   returns true.
5. Call that handler exactly once.
6. Validate the returned list/content ids and return a `ResolvedSource`.
7. If no handler matches, return `Optional.empty()`.

There is no fallback after a matching handler fails; otherwise a partially populated source could be
opened twice or split between handlers.

### Failure containment

- A `ContentCreationException` thrown by a handler propagates unchanged.
- Runtime failures from `sourceKinds()`, `canHandle()`, `open()`, or validation are wrapped in
  `ContentCreationException` with the handler class, failure stage, source kind, and cause.
- Null/empty lists, null contents, null ids, and duplicate content ids in one handler result are
  rejected as invalid and open nothing.

## 33.3 `DefaultContentManager.open(ContentSource)`

The per-shell manager discovers handlers on each call by default; tests can inject a handler
supplier.

```text
open(ContentSource source)
  -> SourceRouter.open(source)
       empty -> ContentCreationException("No source handler for <kind>")
       present -> for each Content in order:
                    open(content) // existing duplicate-id rule
```

The first returned content becomes active if the manager had no active content. Duplicate ids are
ignored exactly as for ordinary `open(Content)`; if all returned ids are already open, the call
succeeds without changing state. It does not roll back already-opened contents if a later item in
the same returned list collides: duplicates are simply ignored by the existing manager rule.

## 33.4 Relationship to drag and drop and the shell

```mermaid
flowchart LR
    subgraph Drag[Gesture path]
      EV[DragEvent] --> DR[ExternalDrop]
      DR --> DROP[DropRouter]
      DROP --> DH[DropHandler]
      DH --> CONTENT[Content already created]
    end
    subgraph Source[Content source path]
      CS[ContentSource] --> SR[SourceRouter]
      SR --> SH[SourceHandler]
      SH --> NEW[New Content list]
      NEW --> CM[ContentManager.open]
    end
```

These pipelines are not connected at this baseline:

- `DropRouter` routes files/URIs/text/nodes between UI targets and invokes `DropHandler.perform`.
- `SourceRouter` turns a source object into new `Content` instances.
- The shell/editor open call sites still use the editor `ContentManager.openFile/openElement` APIs.
- No production `SourceHandler` implementations exist outside tests yet.

This means the API is landed and testable, but file-open and drop gestures do not automatically call
`SourceRouter` until the follow-up call-site migration.

## 33.5 Example handler

```java
public final class TextSourceHandler implements SourceHandler {
    @Override
    public Set<TransferKind> sourceKinds() {
        return Set.of(TransferKind.TEXT);
    }

    @Override
    public int priority() {
        return 100;
    }

    @Override
    public boolean canHandle(ContentSource source) {
        return source.data().lookup(String.class) != null;
    }

    @Override
    public List<Content> open(ContentSource source) throws ContentCreationException {
        String text = source.data().lookup(String.class);
        if (text == null) {
            throw new ContentCreationException("missing text");
        }
        return List.of(new MyTextContent(new ContentId("example:text"), text));
    }
}
```

Register the implementation as a global `SourceHandler` service. The handler owns created content
resources; `ContentManager.close`/`dispose` remains the lifecycle owner after opening.

## 33.6 Tests and boundaries

- [`SourceContractTest`](../../../nbfx-platform/nbfx.api.content/test/unit/src/org/netbeans/api/nbfx/content/SourceContractTest.java)
  — source factories, null checks, handler defaults, default `ContentManager` rejection.
- [`SourceRouterTest`](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/SourceRouterTest.java)
  — kind matching, priority/class tie-breaking, multi-content results, duplicate/null id rejection,
  handler failure wrapping, discovery and no-match behavior.
- The shell `Content` lifecycle remains unchanged; see chapter 19.

Remaining work explicitly outside the landed API: editor/file-open source migration, async source
cancellation, document type/provider adaptation, and making `DropHandler`/`SourceHandler` cooperate
on one gesture.
