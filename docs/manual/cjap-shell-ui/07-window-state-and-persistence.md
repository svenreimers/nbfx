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
# 7. Window state and persistence

**Baseline:** `eda7ea7e96` (`main`).

## Behavior summary

Persistence at this baseline is split across three functioning owners plus one standalone store:

1. workspace `ViewStateStore` persists a schema-2 `SessionState` in preferences, with the legacy
   single-window snapshot retained as a MAIN backup;
2. shell `AppState` persists the pane/tab layout sidecar, versioned detached `WINDOW_OPTIONS` v1 /
   `GROUP_ID` / redock anchor, toolbar/editor settings (including `editor.indentation`), introduced
   views, project-tree hooks, custom-window v1 live-state descriptors plus payload/layout chunks,
   and remembered custom bounds;
3. `SessionRestorer` captures and restores that sidecar against live JavaFX panes/tabs (including
   `DOCUMENT` tabs via `SavedDocument`/`DocumentRestorer` and multiview `TabEntry.element`) and
   applies optional session-entry overrides; and
4. `ContentStateStore` stores opaque generic-content payloads but is not wired into shell lifecycle;
   it catches malformed Base64 during load and returns/skips that entry, while a missing payload key
   or empty payload decodes to an empty payload map.

`CustomWindowProvider` (since `api.shell` 1.20) recreates fresh content and current options during
custom-window restore. Its current options own title, icon, owner, modality, decoration,
profile/hint selection, close policy and resizability; the session/descriptor supplies geometry,
visibility and the remembered-bounds flag.

Status: **Implemented** for schema-2 session save/load/migration, sidecar save/restore, restored
MAIN profile, detached/custom window restore, v1 descriptor live-state writes and post-restore
baseline; **Partial** for a single atomic session transaction and generic-content persistence;
**Legacy** for the `AppState` pane/tab serialization; **Target only** for a public type named
`WindowStateStore` and a public `WindowSystem.snapshot()`.

## Ownership map

```mermaid
flowchart TD
    subgraph SHELL["ShellApplication / SessionRestorer (FX thread)"]
        SA["ShellApplication<br/>WindowSink + snapshotSession"]
        FC["FocusController<br/>active window id"]
        SR["SessionRestorer"]
        AS["AppState<br/>layout + custom sidecars"]
        SA --> FC
        SA --> SR
        SR -->|"pane/tab + custom capture/restore"| AS
        SA -->|"toolbar/settings; custom bounds"| AS
    end

    subgraph WS["WindowSystem (global service; FX-thread contract)"]
        WSI["DefaultWindowSystem"]
        SINK["WindowSink.snapshotSession / apply"]
        VS["workspace.ViewStateStore<br/>schema=2 SessionState"]
        WSI --> SINK
        WSI -->|"loadSession / saveSession / clear"| VS
        SA -.->|"implements"| SINK
    end

    subgraph CONTENT["Generic content (standalone)"]
        CM["DefaultContentManager"]
        CST["Content.saveState"]
        CS["ContentStateStore<br/>org/netbeans/modules/nbfx/content"]
        CST -. "explicit caller-mediated save; not wired" .-> CS
        CM -. "no store integration" .-> CS
    end

    subgraph TREE["Project tree SPI"]
        VSP["shell.ViewStateStore<br/>NONE by default"]
        IDE["IDE ProjectState"]
        SR -->|"captureExpansion writes"| VSP
        IDE -.->|"implements"| VSP
        IDE --> AS
    end

    VS -. "schema-2 session (no JavaFX)" .-> SR
    AS -. "sidecar: tabs/anchors/content" .-> SR
    SR -. "provider restore" .-> CWP["CustomWindowProvider"]
```

The two stores named `ViewStateStore` are different types in different modules. The workspace one
is the schema-2 session owner; the shell one is the per-project navigator SPI.

## Current state vocabularies

| Type | Fields / purpose | Persistence status |
|---|---|---|
| `api.shell.WindowState` | One window: `areas`, main x/y/width/height, maximized, view payload map, profile id | Written/read as the state of a `SessionWindowState`. |
| `api.shell.AreaState` | Area id, view ids/order, active view, optional detach geometry, detached flag | Nested in one window's `WindowState`. |
| `api.shell.SessionState` | Active `WindowId` plus all `SessionWindowState`s; exactly one canonical MAIN | Written/read by schema-2 workspace `ViewStateStore`. |
| `api.shell.SessionWindowState` | Window id, `WindowKind`, `WindowState`, visible, title, decoration, close policy, resizable, rememberBounds (`@since` 1.21, options 1.23) | One schema-2 `session/windows/<sha256-hex>` entry. |
| `AppState.Layout` | Legacy panes, focused pane index, `DockTree`, maximized pane index | Serialized by `AppState`; restored by `SessionRestorer`. |
| `AppState.TabEntry` | Tab kind `EDITOR`/`VIEW`/`DOCUMENT`, id, optional editor split fields, optional `element` | One serialized tab field; `DOCUMENT` uses `SavedDocument` state, `element` uses an `@`-marked id. |
| `AppState.PaneLayout` | Role, bounds, tabs/order/active index, minimized anchor, pane kind, detached options, detached group id | One serialized pane line. |
| `AppState.PaneLayout.FloatingOptions` | Profile id, decoration, close policy, resizable, visible, optional redock anchor | Marked `WINDOW_OPTIONS\rv1\r...` field on a detached pane line; a future-version field is preserved verbatim. |
| `AppState.CustomWindowState` | Id, visibility, bounds, rememberBounds, legacy/current option fields, opaque payload, `LayoutNode` layout | v1 descriptor writes only visibility, bounds, rememberBounds and payload/layout chunk counts; presentation fields are not written and legacy fields are ignored on restore. |
| `api.content.ContentState` | `ContentId`, non-blank instance key, opaque string payload map | Written/read by standalone `ContentStateStore`. |
| `api.shell.WindowContentState` | Window id, optional `LayoutNode`, opaque payload | Returned by `WindowContent.saveState()`; custom windows persist it through `AppState`. |
| `api.editor.SavedDocument` / `spi.nbfx.editor.DocumentRestorer` | Restorer id + opaque state for a document that is the editor of no file | Stored in a `TabKind.DOCUMENT` entry; reopened through the matching `DocumentRestorer`. |
| `DockWindow.state()` | Per-handle `WindowState` snapshot | Aggregated by `ShellApplication.snapshotSession()`. |

## 1. Workspace `ViewStateStore` — schema-2 `SessionState`

Source: [`platform.workspace/.../ViewStateStore.java`](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/ViewStateStore.java).

### API and location

```java
public final class ViewStateStore {
    public ViewStateStore()
    public ViewStateStore(Preferences prefs)
    public boolean hasState()
    public Optional<String> loadProfileId()
    public Optional<WindowState> load()
    public Optional<SessionState> loadSession()
    public void save(WindowState state)
    public void saveSession(SessionState session)
    public void clear()
}
```

The default preferences node is:

```text
org/netbeans/modules/nbfx/window
```

This class is implementation/friend code, not a public product API. Storing a single
`WindowState` still works: `save(state)` wraps it with `SessionState.of(state)` and `load()` returns
the MAIN entry's state.

### Stored schema

| Preferences location | Keys / meaning |
|---|---|
| Root | `schema` (`"1"` legacy or `"2"` session), `session.complete` boolean, `session.active` window id |
| Root (legacy backup) | `x`, `y`, `width`, `height`, `maximized`, optional `profile`, `areas/*`, `views/*` |
| `session/windows/<sha256-hex>` | `id`, `kind`, `visible`, optional `title`, `decoration`, `closePolicy`, `resizable`, `rememberBounds`, plus that window's own geometry, profile, `areas/*`, `views/*` |
| `<window>/areas/<areaId>` | `order` (comma-separated view ids), optional `active`, `detached`; when detached: `x`, `y`, `width`, `height`. Also under the root for the legacy backup. |
| `<window>/views/<viewId>` | Direct key named by view id; value is the opaque per-view string payload. Also under the root for the legacy backup. |

`<sha256-hex>` is lowercase SHA-256 hex of the stable `WindowId` value, so long/non-filesystem ids
cannot collide with preference node rules. This differs from shell `AppState` custom-window
descriptor keys, which use unpadded Base64url of a SHA-256 digest (and legacy bounds keys use
Base64url of the raw id): the session store and sidecar deliberately mix these bounded key
encodings. The MAIN window is always `nbfx:window.main`; its schema-2 entry is also mirrored into
the root legacy keys as the backup.

### Write ordering and invariants

`saveSession(session)`:

1. refuses to overwrite a schema that is neither `"1"` nor `"2"` and returns without writing;
2. requires a non-empty session to contain MAIN;
3. removes `session.complete` first, so an interrupted write reads as incomplete rather than
   exposing a partial session;
4. removes stale `session/windows/*` children;
5. writes windows in stable id order, each in its own child node; a window that throws while
   writing is skipped and its node removed;
6. rewrites the legacy MAIN backup from the MAIN entry, or clears it when the session has no MAIN;
7. writes or removes `session.active`;
8. writes `session.complete=true`; and
9. writes `schema="2"` last.

The method is idempotent and replaces the previous snapshot; it does not explicitly flush and is not
synchronized. The completion marker plus last schema flip is what makes crash recovery
deterministic.

### Read, migration and unsupported schemas

`loadSession()`:

- returns empty when no `schema` key exists;
- for schema `"2"`, requires `session.complete` and both session nodes, then reads window children
  in sorted order;
- skips children without `id`/`kind`, invalid ids/kinds or duplicate ids;
- sorts the resulting windows by id;
- rejects a non-empty session with no MAIN (falls back to the backup);
- falls back from a missing/invalid active id to MAIN, then the first window in id order;
- falls back to the legacy backup when schema 2 is incomplete or invalid;
- for schema `"1"`, wraps the legacy `WindowState` as the canonical MAIN entry, calls
  `saveSession(...)`, and retains the legacy keys as the backup; and
- for an unknown future schema, reads only the retained legacy backup, logs, and never rewrites the
  future data.

`load()` is exactly `loadSession().flatMap(SessionState::main).map(SessionWindowState::state)`.

`loadProfileId()` is a narrow validated read used before frame creation. For a complete schema-2
session it reads the MAIN child's `profile`; otherwise it reads the root backup profile. A malformed
profile token is sanitized to `null` and logged; it does not abort the read or discard the rest of
the state.

### Corruption and fallback

| Condition | Read result |
|---|---|
| No `schema` key | Empty; layer/default MAIN applies. |
| Complete, valid schema 2 | `SessionState` with MAIN and any readable extra windows. |
| Missing `session.complete` / missing session nodes | Falls back to the legacy backup. |
| Invalid duplicate/unreadable window child | That entry is skipped; the rest is kept. |
| No MAIN among non-empty windows | Session rejected; backup/defaults apply. |
| Missing/invalid `session.active` | MAIN, then first window in identity order. |
| Missing option key | Product/default value (`visible=true`, null title/decoration/close policy/resizable/rememberBounds). |
| Invalid decoration/close policy | Parsed as `null`; the per-window fallback applies. |
| Title over 1024 chars or containing NUL | Truncated/cleaned before write. |
| Unknown future schema | Backup-only read; save refuses to overwrite. |
| `BackingStoreException` while enumerating | Empty/unreadable section; defaults/backup apply. |

`clear()` removes `session`, both legacy child nodes, all root geometry/profile keys,
`session.active`, `session.complete` and `schema`. It is best-effort and does not touch `AppState`
sidecars or `ContentStateStore`.

## 2. `AppState` — shell sidecars

Source: [`platform.shell/.../AppState.java`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/AppState.java).

`AppState` is an internal/friend implementation class. Its stable preferences node is:

```text
org/netbeans/modules/nbfx/session
```

It writes toolbar/editor settings (`editor.indentation` included), introduced views,
project-tree expansion/selection, the pane/tab layout sidecar, custom-window v1 descriptors plus
payloads/layouts, and remembered custom bounds. It does not write the schema-2 session.

### Legacy pane/tab layout and detached sidecars

The full layout is stored as one text value at:

```text
layout/session
```

The first line contains the guard, focused index, formatted `DockTree` and maximized index. Each
later line serializes one `PaneLayout`:

```text
ROLE[#KIND][@side@size@anchorLeaf@anchorSide@share@anchorPane@anchorFar]\t
x\ty\twidth\theight\tactiveIndex[\tWINDOW_OPTIONS...][\tGROUP_ID...]\ttab...
```

Top-level fields of a pane line (role/attributes, bounds, active index, optional markers and each
tab entry) are separated by `\t`. Subfields inside `WINDOW_OPTIONS`, `GROUP_ID` and a tab entry are
separated by `\r`.

For a `DETACHED` pane, two optional marked fields immediately follow the active index and precede
the tabs:

- `WINDOW_OPTIONS\rv1\r<profileId>\r<decoration>\r<closePolicy>\r<resizable>\r<visible>[\r<leafIndex>\r<farLeafIndex>\r<side>\r<share>]`
- `GROUP_ID\r<DockGroupId>`

Details:

- `WINDOW_OPTIONS` is recognized by its marker (`WINDOW_OPTIONS` or `WINDOW_OPTIONS\r...`), not by
  position alone; old readers skip unknown tab-like fields, and legacy version-less lines remain
  readable, serializing back as v1.
- A future-version field (for example `WINDOW_OPTIONS\rv2\r...`) is parsed as unknown, retained as
  `PaneLayout.preservedWindowOptions`, and written back verbatim on the next save so a newer build's
  options are not downgraded to v1.
- Missing/malformed profile ids become `null`; ids containing whitespace, control characters or a
  comma are rejected.
- Missing/malformed decoration becomes `null`; missing/malformed close policy becomes
  `CLOSE_CONTENT`; missing/malformed resizable/visible default to `true`.
- A redock anchor is read only when the field has the exact part count: 10 `\r`-separated parts for
  the legacy version-less form, or 11 for `v1` (the `v1` marker plus 10); its indices, side and
  share must also be valid (`0 < share < 1`). Otherwise the anchor is `null` and close falls back to
  the home/MAIN path.
- `GROUP_ID` records the physical detached pane identity (`GROUP_ID\r<value>`). Legacy/malformed/
  duplicate/colliding ids allocate a fresh id during restore; saved ids are reserved before startup
  shaping.
- Detached editor kind is inferred only for an all-editor legacy group; mixed legacy groups keep the
  view default.
- Minimized panes use the older `@side@size@anchorLeaf@anchorSide@share@anchorPane@anchorFar`
  encoding and the same restoring anchors.
- Tab entries use `\r` between subfields: `EDITOR\r<absolutePath>\r<top>\r<caretParagraph>\r<caretColumn>`
  with optional `\r<orientation>\r<splitTop>\r<splitCaretParagraph>\r<splitCaretColumn>`; `VIEW\r<providerId>\r0\r0\r0`;
  or `DOCUMENT\r<id>\r0\r0\r0` (a document that is the editor of no file, saved as
  `restorerId:base64url(state)` from `SavedDocument`). A tab entry may carry a trailing `\r@<element>`
  field with the multiview element id it showed (validated to `[\w.$-]+`); tabs without it restore
  with their default element. Tabs with no stable id are skipped, and active indexes are only
  upper-clamped.
- Document restore uses the matching `DocumentRestorer` for `SavedDocument.restorerId()`; restore
  failures are logged. Malformed document entries are skipped.

Capture writes the layout with nothing maximized, prunes skipped leaves from the dock tree, and
writes it immediately. It does not capture `ContentState` payloads, generic content order, or a
target active-window id; those are session/focus concerns.

### Custom-window descriptors, payloads and layouts

`AppState.CustomWindowState` is now:

```java
public record CustomWindowState(
        WindowId id, boolean visible, WindowBounds bounds, boolean rememberBounds,
        String profileId, String title, WindowDecoration decoration,
        WindowClosePolicy closePolicy, Boolean resizable,
        Map<String, String> contentState, LayoutNode layout) {}
```

The current descriptor key base is the 32-byte URL-safe Base64 SHA-256 digest of the window id
(43 characters, unpadded):

```text
custom.window.<base64url(sha256(id))>.session
custom.window.<base64url(sha256(id))>.id
custom.window.<base64url(sha256(id))>.payload.<8-hex-generation>.<chunk>
custom.window.<base64url(sha256(id))>.layout.<8-hex-generation>.<chunk>
```

Legacy keys (`custom.window.<encodeWindowId(id)>` for bounds `.x/.y/.width/.height`, and
`custom.window.<encodeWindowId(id)>.session` for the old descriptor) use `encodeWindowId`:
unpadded Base64url of the **raw** id only when
`"custom.window.".length() + encoded.length() + ".height".length() <= 80`; for longer ids it uses
the first 48 lowercase hex characters of SHA-256(id), so both bounds and legacy `.session` keys stay
within the 80-character Preferences key limit. These legacy keys/descriptors remain readable.

The current descriptor is **v1** and holds only live state:

```text
v1\t<visible>\t<x>\t<y>\t<width>\t<height>\t<rememberBounds>\t<payloadGeneration>:<payloadChunks>\t<layoutChunks>
```

Title, decoration, profile, close policy and resizability are product-owned presentation fields:
they are no longer written. Legacy 6/12/13-field descriptors remain readable for compatibility (the
historic fields may parse into the record) but presentation fields are ignored when restoring;
the provider's current options own them. Future `v<N>` descriptors are skipped on read and preserved
verbatim (with their `.id`/payload/layout chunks) during pruning.

Descriptor validation rejects the **whole descriptor** for a malformed/unsupported version prefix
(for example `v9` or `v` without a tab), an unexpected field count (only 8 for current v1, or legacy
6/12/13 are accepted), or a non-finite/non-positive width or height. Other malformed individual
fields fall back selectively: `visible` is false only for literal `false` (otherwise true),
`rememberBounds` is true only for literal `true`, malformed legacy Base64 profile/title decodes to
`null`, unknown decoration/close-policy enums become `null`, malformed resizable becomes `null`,
malformed payload references/Base64 yield an empty payload map, and malformed/oversized layout
becomes `null` while retaining the descriptor's other fields.

Other write rules:

- call `WindowContent.saveState()` while the live window/content still exists;
- persist the opaque payload map and the optional `LayoutNode` returned by `saveState()`;
- assign a monotonically increasing generation from `custom.window.generation`;
- write payload and layout chunks first, then the `.id` key and the `.session` descriptor that names
  the generation and chunk counts;
- switch to the new generation only after complete writes, so a failed write leaves the previous
  good descriptor/payload readable;
- preserve the previous payload/layout when a content `saveState()` fails;
- bound payloads to 4000-character chunks and 10,000 chunks, and layouts to 1,000,000 bytes;
- drop an unusable/oversized layout while preserving the rest of the descriptor;
- prune descriptors/chunks for closed windows (a `HIDE`-hidden window stays live and its descriptor
  is preserved) and preserve unresolved descriptors whose provider was missing; and
- treat a strict descriptor snapshot read failure as “snapshot unavailable” and skip pruning rather
  than silently deleting the user's windows;
- preserve every stored descriptor that is not live when capture happens before any restore
  (`customWindowsRestored == false`), so a product has not yet had a chance to recreate them.

Layouts are encoded with `LayoutXml.writeNode`/`readNode`; malformed or oversized XML becomes
`null` without losing the descriptor's other fields. `AppState` does not interpret the layout; it
passes it unchanged to the custom provider.

Bounds-only keys remain at:

```text
custom.window.<encodeWindowId(WindowId.value())>
```

with `.x`, `.y`, `.width`, `.height` (raw-id Base64url when the resulting `.height` key fits in 80
characters; otherwise first-48-hex SHA-256). New descriptor-backed bounds use the same safe clamp
rules: non-positive size falls back to `900 × 650`, and NaN/off-screen positions center on a screen.
`saveCustomWindowBounds` validates and flushes immediately; descriptor writes use a full generation
switch instead of a single-key flush.

`createCustomWindow` reconciles the descriptor:

- **always shows** an explicitly created window (`visible = true`), ignoring a stored hidden flag;
- uses saved geometry only when the current options request `rememberBounds` and a stored
  descriptor/legacy bounds matches the remembered-bounds rule;
- removes the stored descriptor on a non-`HIDE` close or `dispose()`, while a `HIDE` close/hide
  keeps the handle, content and descriptor (saving bounds) so the window can restore hidden; and
- prunes ids that are no longer live at the next capture.

### Other `AppState` values

- `toolbars.arrangement`, `toolbars.hidden`, `view.showLineNumbers`, `view.showBreadcrumbs`,
  `editor.indentation` (one-shot `save()`; no layout/custom/session writes).
- `views.introduced` — startup views the user has seen; lets a persisted layout keep a closed view
  closed while still introducing new defaults.
- `tree.expanded/<hex project-path hash>` and `tree.selected/<hex project-path hash>` — project tree
  state with a guard line for collisions.
- `layout/session` and the custom-window keys described above.

## 3. What is session vs sidecar

| Data | Owner at this baseline |
|---|---|
| Window id/kind, active window | `SessionState` (schema 2), keyed by lowercase SHA-256 hex of the window id. |
| Per-window geometry, profile, view-tab ids/order, active view and view payloads | `SessionWindowState.state()` (schema 2), from `DockWindow.state()`. |
| MAIN/FLOATING visibility, title, decoration, close policy, resizability, remembered bounds | `SessionWindowState` safe options (schema 2), with sidecar fallback. For CUSTOM entries only geometry, visibility and remember-bounds are applied during restore; session title/decoration/closePolicy/resizable are ignored in favor of provider current options. |
| Pane tree/dividers, full legacy tab order, editor paths/caret/split, document tabs and selected multiview element | `AppState` `layout/session`; document tabs use `SavedDocument`/`DocumentRestorer`. |
| Detached group id, redock anchor, per-stage visibility/profile/decoration/close policy/resizable | `AppState` marked `WINDOW_OPTIONS` v1 fields, with session overrides; future-version fields preserved. |
| Custom-window content payload and `LayoutNode` | `AppState` v1 descriptor/generation chunks; legacy boundaries and invalid `REDOCK` best-effort handled. |
| Custom-window presentation (title, decoration, profile, close policy, resizable) | Provider's current options on restore; not persisted in the current v1 descriptor. |
| Custom-window geometry, visibility, remember-bounds | Session entry overrides descriptor; provider current `rememberBounds` also gates remembered geometry. |
| Editor view settings including `editor.indentation` | `AppState` one-shot save snapshot. |
| Generic content payloads | `ContentStateStore`, standalone and not wired. |
| Icons, owners, modality | Product-owned; not persisted. |
| Undo/redo history | Memory only; not persisted. |

The session is layout/geometry/options-level. It stores view-tab ids and the active view per area
for MAIN/FLOATING (via `DockWindow.state()`); it never stores editor `Tab` objects, the full legacy
tab order or editor caret/split state, content payloads, redock anchors, JavaFX windows, icons or
owners.

## 4. Restore flow

### MAIN startup

1. `ShellApplication.start` reserves persisted detached ids.
2. It reads `stateStore.loadProfileId()` and selects the MAIN profile before frame creation.
3. `WindowSystem.load()` reads `loadSession()`, merges only MAIN over layer defaults, and applies
   main geometry through the sink.
4. `ShellApplication.restoreWindowSession(...)` reads the session again (logging read failure as
   `null`) and calls `SessionRestorer.restoreSession(callback, session)`.
5. The restore completion callback runs when the layout is applied (not when OS focus settles),
   captures the post-restore baseline and then invokes an optional product `done` consumer; callback
   exceptions are logged and focus is still requested separately.

### Detached windows

1. The sidecar layout's dock tree is rebuilt. Redock-anchor indices were computed and pruned at
   capture time; startup does **not** prune or remap them.
2. `reserveDetachedGroupIds(...)` runs again before replacement panes are created.
3. `applySession(layout, session)` maps a FLOATING entry by expected `WindowId` or by area/group id
   and overrides finite geometry plus profile/decoration/close policy/resizability/visibility.
4. A missing session entry keeps the sidecar values. A pre-options entry (no session option
   components) keeps sidecar visibility/decoration/close-policy/resizability while finite session
   geometry still applies; a non-null session `profileId` still overrides the sidecar profile id.
5. Restore resolves the saved `GROUP_ID` (first usable occurrence wins), recreates tabs/selection,
   restores minimization, and uses a stored redock anchor only when the exact recorded tree shape
   was reproduced (otherwise it forgets the anchor), then adopts the pane into `WindowManager`.
6. Hidden windows are configured/adopted without showing or activating them; a persisted focus
   target that is hidden falls back to MAIN.

```mermaid
sequenceDiagram
    participant S as ShellApplication
    participant V as ViewStateStore
    participant R as SessionRestorer
    participant A as AppState
    participant M as DefaultWindowManager
    participant P as CustomWindowProvider

    S->>V: loadSession()
    V-->>S: SessionState (MAIN + FLOATING + CUSTOM)
    S->>R: restoreSession(callback, session)
    R->>A: getSessionLayout()
    R->>R: reserve ids; applySession(layout, session)
    R->>R: recreate panes/tabs/anchors/visibility
    R->>M: adopt restored detached panes
    R->>M: restoreCustomWindows(appState, session)
    M->>A: customWindowStates()
    M->>P: restore(id, payload + layout)
    P-->>M: CustomWindowRestoration(content, current options)
    M->>M: apply session geometry/visibility/remember-bounds; keep current presentation; show if visible
    R-->>S: callback(document) when layout applied (exceptions logged; focus still requested)
    S->>S: captureSessionBaseline()
```

### Custom windows

`DefaultWindowManager.restoreCustomWindows`:

1. reads descriptors; a read failure preserves the stored session;
2. applies only the CUSTOM session entry's geometry, visibility and remember-bounds over the
   sidecar; session title, decoration, closePolicy and resizable are not applied, and legacy
   presentation fields from the descriptor are also ignored on restore;
3. skips an id that is already live;
4. selects exactly one `CustomWindowProvider` whose `supports(id)` is true;
5. skips missing/ambiguous providers and retains the descriptor as unresolved;
6. passes a `WindowContentState(id, layout, payload)` unchanged to the provider;
7. treats the provider's `CustomWindowRestoration.options()` as current product defaults:
   title, icon, owner, modality, decoration, profile/hint resolution, close policy and resizability
   own presentation; stored geometry is used only when the descriptor/session remember-bounds and
   current `rememberBounds` allow it, and visibility comes from the session/descriptor;
8. resolves the effective profile/options, creates the stage, and shows only a visible window;
9. closes the returned content and stage if a post-provider step fails; and
10. keeps unresolved descriptors across later captures.

A `REDOCK` close policy is never applied to a custom window; current provider options (or the
product default) are kept. An explicit `createCustomWindow` always shows, while session restore is
the only path that honors stored hidden state. Capture before any restore preserves all stored
descriptors that are not live.

### Baseline

After the restore callback runs, `captureSessionBaseline()` marks all restored window ids as
reported. A restored window closed before the next regular save is therefore treated as closed and
is not retained as “not yet reported.” See [WindowSystem lifecycle](06-window-system-lifecycle.md).

## 5. Defaults, corruption, and missing data

| Data | Missing/corrupt behavior |
|---|---|
| Session schema | No schema → defaults. Incomplete schema 2 → legacy backup. Unknown future schema → backup-only read, never rewritten. |
| Session window entry | Unreadable/duplicate entry skipped; a session with no MAIN is rejected. |
| Active window | Fallback to MAIN, then first window in identity order. |
| Safe options | Missing/malformed value → product/default (`visible=true`, other options `null`). |
| Main geometry | Width not `> 0` in merged MAIN → legacy `AppState` bounds, ultimately `1200 × 800`. NaN x/y → default position. Off-screen → not applied. |
| Profile id | Missing/blank/invalid → `null`; startup falls through to hint/product/policy/neutral. |
| Legacy layout | Missing/blank/malformed-to-empty → `Layout.EMPTY`; startup views open. Individual bad pane/tab lines are skipped. |
| `WINDOW_OPTIONS` | v1 missing/malformed fields fall back per field; malformed anchors are dropped; future versions are preserved verbatim. |
| `GROUP_ID` | Missing/malformed/duplicate/colliding → fresh detached id. |
| Detached bounds | NaN/off-screen → centering; invalid size → `900 × 650`. |
| Custom descriptor | Whole descriptor rejected for bad version prefix, unexpected field count or non-finite/non-positive width/height; individual malformed fields fall back (visibility shown, rememberBounds false unless literal true, legacy presentation decoded or null, payload empty/layout null). Legacy presentation fields are ignored on restore; future `v<N>` descriptors are preserved but unresolved; missing provider keeps descriptor unresolved. |
| Custom option ownership | Current provider options own title/icon/owner/modality/decoration/profile/close policy/resizability; session supplies geometry, visibility and remember-bounds. |
| Custom payload | Oversized/failed save keeps the previous good payload; strict read failure skips pruning; malformed payload chunks/decode yields an empty map. |
| Custom layout | Malformed/oversized → `null`, descriptor preserved; encode failure keeps the previous layout. |
| Editor file | Missing path/file is logged/skipped during restore. |
| Document tab | `SavedDocument` without a matching `DocumentRestorer` is skipped; restore exceptions are logged. |
| Multiview element | Missing/unknown `TabEntry.element` falls back to the tab's default element during restore. |
| Pane role | Missing live target → tabs move to editor/default-view fallback. |
| Recorded dock tree | Tree not accepted or leaf/pane mismatch → warning and fallback tree. |
| Content payload (`ContentStateStore`) | Missing `id`/`instance`/blank instance or invalid id → empty load. Missing `payload` key defaults to `""` and decodes to an empty map; an explicitly empty payload also decodes to empty. Malformed Base64 in a payload part throws inside decode, is caught by `read`, and makes that entry unreadable (`Optional.empty` from `load`, omitted by `loadAll`) rather than propagating. Malformed payload text entries (empty or lacking `=`) are skipped during decode, yielding an empty/partial map. |

## 6. Reset scope

`WindowSystem.resetLayout()`:

- clears the workspace schema-2 session, the legacy backup, the completion marker and the active id;
- clears in-memory preserved-window/active state;
- reapplies the MAIN layer defaults through the sink; and
- leaves `AppState` sidecars, custom descriptors/payloads, remembered custom bounds and
  `ContentStateStore` untouched.

A subsequent shell capture rewrites the sidecars and custom descriptors for whatever is live. The
focus controller is only reset on shell `stop()`, not by `resetLayout()`.

## 7. Threading, ownership, and disposal

| Concern | Rule |
|---|---|
| `WindowSystem` store access | Called by the FX-thread lifecycle; `ViewStateStore` itself is not synchronized. |
| `SessionRestorer` | FX thread only; capture while windows still show; restore may queue further FX work and invokes its callback once when the layout is applied (not focus-settled); callback exceptions are logged and focus is still requested. |
| `AppState.save()` | Safe off the FX thread because it reads volatile snapshots; one-shot per instance. |
| Layout/custom/tree writes | Flush immediately and are called from FX-thread shell/product code in current paths. Custom descriptor writes switch generations only after complete chunks; future-version descriptors/fields are preserved. |
| `ContentStateStore` | Synchronized and JavaFX-free; safe for explicit caller use from any thread. |
| Content state lifetime | `Content.saveState()` is documented as callable before disposal; the custom-window capture calls it, generic content manager/shutdown does not. |
| Store ownership | No store closes content, windows, or scene nodes. No shell resource is disposed by a persistence write. |
| Transactions | No transaction spans the schema-2 session, legacy pane/tab sidecar, custom descriptors, generic content payloads and shutdown participants. |
| Undo history | Bounded in memory; new structural edits/`closeGroup` clear it; not persisted or restored. |

## 8. Test evidence

- [FxWindowSystemTest](../../../nbfx-platform/nbfx.platform.workspace/test/unit/src/org/netbeans/modules/nbfx/platform/workspace/FxWindowSystemTest.java)
  covers schema-2 multi-window round-trip, safe options, legacy migration, backup fallback,
  unsupported-schema refusal, active-id fallback, retention, empty-report and baseline behavior.
- [ShellSessionSnapshotTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellSessionSnapshotTest.java)
  covers the shell's all-live-window report, MAIN synthesis, id filtering and safe options.
- [AppStateLayoutTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateLayoutTest.java)
  covers pane serialization, minimized anchors, editor kind, old formats, `DOCUMENT` tabs, multiview
  element ids, versioned `WINDOW_OPTIONS` and preservation of future-version option fields.
- [AppStateEditorSettingsTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/AppStateEditorSettingsTest.java)
  covers persisted and clamped `editor.indentation`.
- [SessionRestorerTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/SessionRestorerTest.java)
  covers detached session geometry/options, stable ids/anchors, callback timing/exceptions and
  fallback of view tabs from a removed pane role. It does not cover a full editor round-trip.
- [CustomWindowStateTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowStateTest.java)
  covers descriptor pruning, v1 live-state writes, ignored presentation fields, safe options/payload,
  hashed long ids, generation switching, layout round-trip/oversize/malformed fallback, future-version
  preservation, session overrides, unresolved descriptors and strict-read preservation.
- [CustomWindowTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/CustomWindowTest.java)
  covers provider restore with current options, session visibility/geometry, explicit-create always
  showing, remembered bounds and custom close/hide behavior.
- [MultiViewTabTest](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/MultiViewTabTest.java)
  covers element lifecycle/selection, Source tool bar and selected element persistence.
- [ContentStateStoreTest](../../../nbfx-platform/nbfx.platform.content/test/unit/src/org/netbeans/modules/nbfx/platform/content/ContentStateStoreTest.java)
  covers opaque payload round-trip, instance separation, replacement and clear.

No direct test was found for a complete `ShellApplication` capture/save/stop/restart cycle, a full
`SessionRestorer` editor round-trip, or shutdown integration with `ContentStateStore`.

## 9. Current versus target

The [target persistence contract](../../reference/cjap-shell-ui.md#19-persistence) requires:

- `WindowStateStore` owning one `SessionState` with all windows and active window;
- `WindowState` containing groups/tree/dividers/content order/active/geometry/profile/decoration;
- `ContentStateStore` owning only per-content payloads;
- no JavaFX types persisted;
- one-time migration with backup, deterministic corruption fallback and diagnostics; and
- `DockWindow.state()` plus `WindowSystem.snapshot()` as the capture surface.

The baseline now has schema-2 `SessionState` persistence, a completion marker, one-time migration
with a retained backup, unsupported-schema preservation, safe per-window options, detached/custom
restore with provider-owned presentation and v1 live-state descriptors, multiview/document tab
sidecars and a session-aware sink. The remaining gaps are the named public `WindowStateStore` and
public `WindowSystem.snapshot()`, a single atomic transaction across session and sidecars, content
payload persistence through `ContentStateStore`, persisted undo history, and removal of the legacy
`AppState` pane/tab serialization.

Related: [startup](04-appshell-startup.md), [shutdown](05-appshell-shutdown.md),
[WindowSystem lifecycle](06-window-system-lifecycle.md), and
[architecture overview](02-architecture-overview.md).
