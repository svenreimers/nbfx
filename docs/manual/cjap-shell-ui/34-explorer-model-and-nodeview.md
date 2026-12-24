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
# 34. Explorer model and NodeView

**Baseline:** `6d8f3767df` (`main`).

The toolkit-free explorer model landed in `api.nodes` 1.1, the renderer contract in
`api.views` 1.14, and the first JavaFX implementation in `platform.nodes`.

## 34.1 Model contracts (`api.nodes`)

```java
public interface NodeModel extends Lookup.Provider {
    String id();
    String displayName();
    default ResourceRef icon() { return null; }
    default ChildrenModel children() { return ChildrenModel.empty(); }
    @Override default Lookup getLookup() { return Lookup.EMPTY; }
}

public interface ChildrenModel {
    List<NodeModel> children(); // immutable snapshot
    void addChangeListener(Runnable listener);
    void removeChangeListener(Runnable listener);
    static ChildrenModel empty();
}

@FunctionalInterface
public interface ChildFactory {
    ChildrenModel create(NodeModel parent);
}
```

`api.nodes` depends only on `api.resources` and `org.openide.util.lookup`. It has no JavaFX,
`DataObject`, `DataNode`, or action-array dependency.

### `ExplorerContext`

```java
public record ExplorerContext(
        List<NodeModel> selected,
        Lookup mergedLookup,
        NodeModel focusOwner) {
    public static ExplorerContext empty();
}
```

Validation:

- `selected`, `mergedLookup` are non-null; selection nodes are non-null;
- selected nodes must have unique ids;
- `focusOwner` may be null;
- collections are defensively copied.

### Convenience implementations

- `SimpleNodeModel` provides leaf and full constructors. Null `children` becomes
  `ChildrenModel.empty()`, null lookup becomes `Lookup.EMPTY`; id and display name must be non-null
  and non-blank.
- `SimpleChildrenModel` owns a mutable child list, publishes immutable snapshots, and notifies
  listeners on the calling thread only when the list actually changes. Listener failures are logged
  and remaining listeners still run.
- `ChildrenModel.empty()` is a shared immutable model.

## 34.2 View contract (`api.views`)

```java
public interface NodeView {
    enum Kind { TREE, LIST, TREE_TABLE, TABLE }

    Node node();
    void setRoot(NodeModel root);
    ExplorerContext selection();
    void setContextMenuBuilder(NodeContextMenuBuilder builder);
    default void dispose() {}
}

@FunctionalInterface
public interface NodeContextMenuBuilder {
    List<MenuItem> itemsFor(ExplorerContext context);
}

public interface NodeViewFactory {
    NodeView create(NodeView.Kind kind);
    static NodeViewFactory defaultFactory();
}
```

- `setRoot(null)` clears the view.
- Tree kinds display the root row; list/table kinds display the root's children.
- `selection()` returns the current selection context and merged lookup.
- `dispose()` is idempotent; a disposed view rejects later mutation.
- `NodeViewFactory.defaultFactory()` resolves the global service and fails with
  `IllegalStateException("No NodeViewFactory service is available")` if none is registered.
- `WindowLayoutRegistration` remains in `api.views`, but its semantics now describe the legacy
  fallback tree only; the primary layout is registered as a `LayoutSpec` in `api.layout`.

## 34.3 Default JavaFX renderer (`platform.nodes`)

`DefaultNodeViewFactory` is the global `NodeViewFactory` service; it returns package-private
`DefaultNodeView` instances.

Controls used:

| `Kind` | JavaFX control |
|---|---|
| `TREE` | `TreeView<NodeModel>` |
| `LIST` | `ListView<NodeModel>` |
| `TREE_TABLE` | `TreeTableView<NodeModel>` |
| `TABLE` | `TableView<NodeModel>` |

Common behavior:

- one display column named `Name` for table/tree-table;
- labels use `displayName`; icons use `ResourceRef` resolved through the owning module loader, at
  16 px, with dark variants resolved by `ThemedImageView` naming;
- missing module/resource logs at FINE and shows a plain label;
- multiple selection is enabled;
- selection changes build an `ExplorerContext` with selected models, a merged lookup (selected
  lookups followed by focus lookup, identity-deduplicated), and a focus owner from the control focus
  model, falling back to the first selected model when the control has focus;
- context menus are requested through `NodeContextMenuBuilder`; an exception is logged and yields an
  empty menu;
- all mutation/selection/context operations require the JavaFX Application Thread;
- `setRoot` replaces subscriptions; `dispose` releases listeners, selection, and menu state.

Tree/tree-table lazy expansion:

- collapsed branches show a placeholder child;
- expanding a node creates/attaches its `ChildrenModel` view and subscribes to child-list changes;
- child updates preserve expanded node ids and selected ids;
- list/table refreshes preserve selection by node id.

Limitations at this baseline:

- no custom cell factories, badges, drag-and-drop, inline rename, grouping, filtering, or sorting;
- no layer-backed context-menu contribution model yet;
- the default renderer is not yet wired into all existing explorer panels; products can use
  `NodeViewFactory.defaultFactory()` and migrate incrementally.

## 34.4 Example model and view

```java
SimpleNodeModel root = new SimpleNodeModel(
        "workspace", "Workspace",
        null,
        new SimpleChildrenModel(List.of(
                new SimpleNodeModel("a", "Alpha"),
                new SimpleNodeModel("b", "Beta"))),
        Lookup.EMPTY);

NodeView view = NodeViewFactory.defaultFactory().create(NodeView.Kind.TREE);
view.setRoot(root);

view.setContextMenuBuilder(context -> List.of(
        new MenuItem("Inspect " + context.selected().size() + " selected")));

// Later:
ExplorerContext current = view.selection();
view.dispose();
```

For dynamically changing children, keep a `SimpleChildrenModel` and call `setChildren(...)`; the view
preserves expansion/selection by node id.

## 34.5 Tests

- [`ExplorerModelTest`](../../../nbfx-platform/nbfx.api.nodes/test/unit/src/org/netbeans/api/nbfx/nodes/ExplorerModelTest.java)
  — simple models, snapshots, listener isolation, context validation.
- [`NodeViewContractTest`](../../../nbfx-platform/nbfx.api.views/test/unit/src/org/netbeans/api/nbfx/views/NodeViewContractTest.java)
  — factory/service contract and default methods.
- [`DefaultNodeViewTest`](../../../nbfx-platform/nbfx.platform.nodes/test/unit/src/org/netbeans/modules/nbfx/platform/nodes/DefaultNodeViewTest.java)
  — four control kinds, lazy expansion, selection/lookup/context menu, focus owner, themed icons,
  missing resources, disposal.
