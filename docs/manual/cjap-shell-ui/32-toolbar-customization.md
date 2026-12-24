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
# 32. Toolbar customization

**Baseline:** `6d8f3767df` (`main`).

Tool bars are no longer fixed rows built only from `NbFx/Toolbars`. The shell supports wrapping rows,
hidden bars, drag reordering, user-created bars, command editing, small icons, and persisted user
customization. The public hooks live in `ShellChromeProfile` and `Command`; the editable model and
dialog classes are implementation types in `platform.shell`.

## 32.1 Existing toolbar contract

`ShellChromeProfile` adds:

```java
default boolean customizableToolBar(String toolBarId) { return true; } // since 1.28
```

- `false` keeps that bar exactly as registered: its items cannot be edited and the bar is not offered
  for command editing.
- `includeToolBarItem(toolBarId, commandId)` is also consulted for user bars (`user.*`) before a
  command is offered.
- `includeToolBar(id)` still controls whether a bar is visible in that profile.
- `movableToolBars()` still controls the drag handle for registered bars.

A command shown on a toolbar must resolve and have an icon. `ShellIconProvider.icon(...)` uses the
command's own icon or the shell icon provider at 16/24 px. Commands without an icon are omitted from
tool bars and are logged once at INFO.

## 32.2 Editable model: registered vs user state

`ToolBarItems` separates two facts:

1. **registered items** — commands declared for a bar by `@ActionReference(path = "Toolbars/<id>")`;
2. **current items** — registered items plus user changes.

It also owns user bars with ids `user.1`, `user.2`, ....

Key behavior:

- `items(bar)` filters unavailable commands and normalizes separators: no leading/trailing
  separators and no repeated separators.
- Removing a registered command is a difference from the registered list; it remains remembered by
  id and returns when it becomes available again.
- If a module later registers a new command for an existing bar, it appears next to its registered
  neighbors while preserving user ordering.
- A command the user placed on a bar stays available even if it is not registered for that bar.
- Commands the user added and later removed are no longer offered as changed state.
- Own bars can be created, renamed (unique nonblank names), edited, and deleted; deleting a nonempty
  own bar asks for confirmation.
- `hold()` / `release(keep)` provides a transaction: `keep=true` retains edits, `keep=false` restores
  the pre-dialog snapshot.

Persistence in `AppState`:

| Preference key | Content |
|---|---|
| `toolbars.arrangement` | Row grouping in `a,b;c,d` form |
| `toolbars.hidden` | Hidden bar ids, comma-separated |
| `toolbars.items` | Registered ids and user-edited item lists per bar |
| `toolbars.own` | User-created bars and names |
| `toolbars.smallIcons` | Small toolbar icon preference |

Malformed persisted values are ignored/fall back without losing unrelated bars.

## 32.3 `ToolBarContainer` layout and interaction

`ToolBarContainer` is a `Region` containing all tool bar children plus internal drop-outline and
insertion-marker regions. Its public arrangement/visibility methods remain.

Behavior:

- Bars flow left to right and wrap onto new rows when a bar does not fit.
- The last bar in a row gets the remaining row width; its JavaFX `ToolBar` may show an overflow menu.
- Hidden bars and empty bars take no space (`managed=false`, size 0) but remain children/model
  entries so they can return.
- During customization, an empty bar receives the `toolbar-empty` placeholder region so its
  position can be targeted.
- The container clips to its bounds and uses top-left alignment; the whole dock area also clips and
  reports zero minimum size, so panes retain their own minimum sizes inside a smaller window.
- `getArrangement()` / `applyArrangement(String)` reject malformed, duplicate, unknown, or missing
  bar ids without changing the current rows.
- `getHiddenToolBarIds()` / `applyHiddenToolBarIds(String)` round-trip hidden state.
- `customizingProperty()` suppresses persistence callbacks while a dialog or drag edit is in
  progress, then commits once on success.

### Drag reordering

Bars expose a drag handle. Drag uses JavaFX move transfer and local data format
`application/x-nbfx-toolbar`. The container:

1. removes the dragged bar from target calculation and shows a placeholder;
2. computes an insertion target at a row, gap, or new-row position;
3. previews neighbors shifted out of the way and draws a drop outline;
4. commits target/order only on drop;
5. restores all style classes/children on cancel or invalid target.

`barAt(x,y)` and new-row thresholds are package-private implementation details. There is no public
drag protocol outside the shell.

## 32.4 Menus and dialog

### View > Toolbars and toolbar context menu

`ToolBarMenu` builds items from a container:

- one `CheckMenuItem` per bar bound to its visibility;
- `Small Toolbar Icons` toggle (only when backed by `ShellToolBars` customization state);
- `Reset Toolbars`;
- `Customize Toolbars...` when the bar model is customizable.

`ViewMenuFactory` rebuilds the View > Toolbars menu as bars are added/removed and removes the
submenu when no bars exist. Detached windows use the main container's menu when their bars follow
the main window.

### Customize Toolbars dialog

`ToolBarCustomizer` opens a non-modal dialog owned by the relevant window with:

- searchable command tree grouped by `Command.getCategory()` (fallback: menu/toolbar placement, then
  `Other`);
- add command, add separator, remove, move up/down, reset bar, reset all;
- create/rename/delete user bars;
- drag commands from the tree onto bars;
- live drag editing of buttons within a bar, across bars, or off a bar to remove;
- OK and Cancel: OK keeps, Cancel restores via `hold/release(false)`.

Rollback behavior is strict: if dialog creation/show/drag application fails, the previous model,
arrangement, hidden ids, default order, listeners, and marker regions are restored and the original
failure is rethrown with cleanup failures suppressed.

## 32.5 ShellToolBars and profiles

`ShellToolBars` creates each window's tool bar container from layer folders plus user item state.

- It follows a main container's `ToolBarItems`, small-icon setting, and visibility when used in a
  detached window.
- A profile may exclude a bar (`includeToolBar=false`), exclude a command from a bar
  (`includeToolBarItem=false`), or disable customization for a bar
  (`customizableToolBar=false`).
- An excluded command is not offered in the customizer for that window/profile.
- A bar that becomes empty is skipped unless the window is customizing, so it keeps a target.
- Commands resolve against the shell context; missing commands or commands without icons are
  omitted.
- Icons are rendered at 24 px normally and 16 px with Small Toolbar Icons, preserving image aspect
  ratio or scaling vector drawings down.
- Toggle commands (`Command.selectedProperty() != null`) use `ToggleButton`; click runs the command
  and then resets the button to the command's reported state.

Menus rendered for the system menu bar use 16 px icons.

## 32.6 User workflow

```mermaid
flowchart TD
    A[View > Toolbars > Customize...] --> B[Snapshot model with hold]
    B --> C{Edit commands/bars/drag}
    C --> D[OK?]
    D -- yes --> E[release true: persist arrangement/hidden/items/own/small icons]
    D -- cancel --> F[release false: restore snapshot]
    D -- failure --> G[Restore + suppress cleanup, rethrow original]
```

1. Open the dialog; current customizations are held.
2. Search/add/remove/reorder commands, create or rename own bars, drag buttons.
3. OK commits all changes; Cancel rolls everything back.
4. The View > Toolbars menu and context menu immediately reflect new bars/hidden state.
5. Restart restores arrangement, hidden bars, user items, own bars, and small-icon choice.

## 32.7 Tests

- [`ToolBarItemsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ToolBarItemsTest.java)
  — registered vs changed items, own bars, hold/release, availability changes.
- [`ToolBarCustomizerTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ToolBarCustomizerTest.java)
  — categories, icons, add/remove/move/reset, drag, own bars, rollback, duplicate names, detached
  ownership/profile restrictions.
- [`ShellToolBarsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBarsTest.java)
  — wrapping, hidden/empty bars, drag preview/drop, key tooltips, toggles, profile filters, small
  icons.
- [`ViewMenuFactory`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ViewMenuFactory.java)
  and `ToolBarMenu` integration are covered through the same shell tests and `MenusTest`.
