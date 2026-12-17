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
# 6. WindowSystem lifecycle

## Behavior summary

`WindowSystem` is a small, phase-guarded orchestrator. It discovers view registrations, builds
layer-derived defaults, merges the persisted MAIN `WindowState`, calls a `WindowSink`, and persists
the sink's current all-window `SessionState` through schema 2. It does not itself mutate JavaFX or
restore detached/custom windows. No additional `DefaultWindowSystem` contract change is introduced
in this baseline beyond the `WindowSink.snapshotSession()` (`api.shell` 1.22) session-capture seam.
`SessionState`/`SessionWindowState` are `api.shell` 1.21 (option components 1.23),
`ActiveWindowContext.openWindows()` is 1.26, and the current shell API is 1.27.

Status: **Implemented** lifecycle/default merge/save/reset/listeners, schema-2 session
load/save, unreported-window retention, post-restore baseline and active-id fallback;
**Partial** integration with the running shell's pane/tab state;
**Legacy** for the sidecar pane/tab and custom-content paths;
**Target only** public `defaultState()`, `WindowSystem.snapshot()`, and the named
`WindowStateStore` type.

## Current public API

```java
public interface WindowSystem {
    void setSink(WindowSink sink);
    void init();
    void load();
    void show();
    void hide();
    void save();
    void resetLayout();
    void addWindowSystemListener(WindowSystemListener listener);
    void removeWindowSystemListener(WindowSystemListener listener);
}
```

There are no public lifecycle getters or phase enums. The implementation's `Phase` is private.

`WindowSystemListener` supplies four default no-op methods:

```java
default void loadStarted()
default void loadCompleted()
default void saveStarted()
default void saveCompleted()
```

`WindowSink` supplies the only live-shell seam:

```java
void apply(WindowState state);
WindowState snapshot();
default SessionState snapshotSession() { return SessionState.of(snapshot()); } // @since 1.22
void show();
void hide();
```

`snapshotSession()` defaults to wrapping `snapshot()` as the canonical MAIN entry. A shell that owns
detached/custom windows overrides it; `ShellApplication` reports every live `DockWindow` and the
focus controller's active id. `WindowSink.snapshot()`/`snapshotSession()` must not be confused with
a public `WindowSystem.snapshot()`; the latter still does not exist. The `SessionRestorer`
completion callback is a separate session seam: it runs when the restored layout is applied (not
when OS focus settles), logs callback exceptions, and focus is still requested afterwards.

## Phase machine

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> INIT: init()
    INIT --> LOADED: load() applies merged state
    LOADED --> SHOWN: show()
    SHOWN --> SHOWN: show() rejected
    LOADED --> LOADED: save(), resetLayout(), hide()
    SHOWN --> SHOWN: save(), resetLayout(), hide()

    note right of IDLE
        load/show/save/resetLayout rejected
        hide() is a no-op
        setSink/listeners allowed
    end note
    note right of INIT
        init/load/show/save/resetLayout rejected
        hide() is a no-op
    end note
    note right of LOADED
        init/load/show rejected
        save/resetLayout allowed
        hide does not change phase
    end note
    note right of SHOWN
        init/load/show rejected
        save/resetLayout allowed
        hide does not change phase
    end note
```

`hide()` is deliberately not a terminal phase. A hidden `LOADED` or `SHOWN` system can still save
or reset, and there is no public transition back to `IDLE` or `INIT`.

## Operation matrix

| Operation | Required phase | Effects | Failure/notification behavior |
|---|---|---|---|
| `setSink(sink)` | Any | Performs an unsynchronized write to the `volatile` sink field; overrides any previous explicit/test sink. | Null throws `NullPointerException`. No phase guard or listener callbacks. |
| `init()` | `IDLE` only | Discovers global-lookup `WindowSystemListener`s, snapshots `registrations.get()`, enters `INIT`. | Any other phase throws `IllegalStateException`. Supplier/listener discovery failures propagate. |
| `load()` | `INIT` only | Loads the session, merges only MAIN over defaults, records preserved non-MAIN windows/active id, notifies, applies MAIN through sink, enters `LOADED`. | Wrong phase throws. Listener/apply failure aborts before phase change where applicable. |
| `show()` | `LOADED` only | Calls `sink.show()`, enters `SHOWN`. | Wrong phase or sink failure throws; phase changes only after sink success. |
| `hide()` | Any | In `IDLE`/`INIT`, does nothing. In `LOADED`/`SHOWN`, calls `sink.hide()`. | Sink failure propagates; phase is unchanged. |
| `save()` | `LOADED` or `SHOWN` | `saveStarted` → `sink.snapshotSession()` → merge retained windows → `store.saveSession(...)` → `saveCompleted`. | Earlier/later phase throws. Listener/store/snapshot failures propagate; no completed callback on failure. An empty first report may skip the store write, but both `saveStarted` and `saveCompleted` still fire. |
| `captureSessionBaseline()` | Any (implementation method) | Re-reads `sink.snapshotSession()` and marks those ids as the post-restore baseline and preserved non-MAIN set. | Not on the public `WindowSystem` interface; null/main semantics follow the sink. |
| `resetLayout()` | `LOADED` or `SHOWN` | Clears persisted session/backup, resets retention state, applies freshly computed defaults. Phase unchanged. | Earlier phase throws. No load/save listener callbacks. Sink failure propagates after clear. |
| `addWindowSystemListener(listener)` | Any | Adds listener; null rejected. | Duplicate adds are allowed. |
| `removeWindowSystemListener(listener)` | Any | Removes the first matching occurrence. | Null is not explicitly rejected; usually a no-op. |

The lifecycle methods (`init`, `load`, `show`, `hide`, `save`, `resetLayout`) and public listener
methods (`addWindowSystemListener`, `removeWindowSystemListener`) are `synchronized` on the
`DefaultWindowSystem` instance. `setSink` is not synchronized; it publishes through the
`volatile` sink field. The API nevertheless requires callers to use the FX thread in a running
shell; synchronization is not permission to mutate JavaFX from a worker.

## Sink resolution

The service constructor uses:

```java
ViewRegistry::discover
new ViewStateStore()
null sink
Lookup.getDefault()
```

For each sink operation, resolution is:

1. the sink explicitly supplied to the constructor or `setSink(...)`;
2. otherwise `Lookup.getDefault().lookup(WindowSink.class)`;
3. otherwise a shared no-op sink whose `snapshot()` returns `WindowState.empty()`.

The no-op sink makes headless lifecycle execution safe, but it also means a missing shell adapter
can silently discard save state. `ShellApplication.start()` explicitly registers itself before
`init()`/`load()`/`show()`.

## Initialization

`init()`:

1. requires `IDLE`;
2. iterates `services.lookupAll(WindowSystemListener.class)` and adds each listener only if the
   list does not already contain it;
3. takes `List.copyOf(registrations.get())`;
4. sets `discovered` and enters `INIT`.

Explicit listeners added before `init()` remain in insertion order. Lookup-discovered listeners
are appended in lookup order. Explicit duplicate additions are not de-duplicated. Notification
uses a snapshot array, so listener-driven add/remove calls do not modify the iteration in progress.

Registration discovery happens once. A later layer/view change is not rediscovered by `load()` or
`resetLayout()` on the same `WindowSystem` instance.

## Load: defaults, persisted state, and merge

### Default construction

`defaultAreas()` starts with the five legacy `ViewArea.defaults()` in this exact order:

1. `editor`;
2. `explorer`;
3. `navigator`;
4. `properties`;
5. `output`.

Registrations for other area ids are appended in first-discovery order. Within each area,
`ViewSpec`s are sorted by:

```text
position ascending, then id ascending
```

A registration is attached at startup only when:

```java
(openAtStartup || navigator) && persistenceType != PersistenceType.NEVER
```

`PersistenceType.ONLY_OPENED` is not special-cased here; like `ALWAYS`, it is persistable. Only
`NEVER` is excluded from startup attachment, payload defaults, and merge pruning.

Each area becomes `AreaState.docked(areaId, attachedIds, firstIdOrNull)`. Docked geometry is
`NaN`; `detached` is false.

`defaultViewPayloads()` gives every discovered registration whose persistence type is not `NEVER`
an empty-string payload. It does not limit payload defaults to startup views.

The default `WindowState` is therefore:

```java
new WindowState(
    defaultAreas(),
    Double.NaN, Double.NaN, Double.NaN, Double.NaN,
    false,
    defaultViewPayloads())
```

The source-compatible constructor leaves `profileId == null`.

### Merge rules

If `store.loadSession()` is empty, defaults are applied unchanged. Otherwise the MAIN entry's
`WindowState` is merged over the defaults; non-MAIN entries are retained in memory for the next save.
`merge(persisted, defaults)` uses these rules:

| Field | Rule |
|---|---|
| Areas | Iterate **default** areas only. A persisted area absent from defaults is dropped. If duplicate persisted area ids exist, the last one wins in the lookup map. |
| View order | For a persisted default area, remove ids that are unregistered or `PersistenceType.NEVER`. Kept order and duplicates are preserved. |
| Active view | Keep persisted active only if it occurs in the kept list; otherwise use first kept or `null`. |
| Detached area | Preserve `detached=true` and the persisted x/y/width/height values. There is no screen/bounds validation in the merge. |
| Docked area | Recreate with `AreaState.docked`, discarding any persisted geometry. |
| View payloads | Start with defaults, then overlay persisted entries only for registered, non-`NEVER` views. Unknown/never-persisting payloads are dropped. |
| Main x/y | Use persisted values when they are not NaN (`value == value` test); otherwise defaults. This test does not reject infinities. |
| Main width/height | Use persisted values only when `> 0`; otherwise defaults. This test does not reject positive infinity. |
| Maximized | Persisted boolean always wins, including `false`. |
| Profile id | Persisted non-null id wins; otherwise default (normally null). Blank ids are normalized to null by the store. |

There is no union of newly registered startup views into an already-persisted area. The separate
legacy `SessionRestorer.openStartupViews()` path handles “introduced default view” behavior for its
own layout model.

### Actual callback order

Despite the listener Javadoc saying `loadStarted()` runs before state is resolved, the
implementation resolves defaults, loads persisted state, and merges **before** calling
`loadStarted()`:

```text
defaultAreas/defaultViewPayloads
  → store.loadSession + merge (MAIN only)
  → retain non-MAIN windows + loaded active id
  → loadStarted()
  → sink.apply(merged MAIN)
  → phase = LOADED
  → loadCompleted()
```

Tests assert that no state has been applied at `loadStarted`, not that disk/preferences resolution
has not occurred. Save callbacks are symmetrical with the implementation: `saveStarted()` precedes
`sink.snapshotSession()` and the store write, and `saveCompleted()` runs after the save attempt,
whether or not a store write occurred (including the empty-first-report case where
`preservingUnreportedWindows` returns `null` and `store.saveSession(...)` is skipped). No
`saveCompleted()` fires if capture or the store write throws.

### Session retention and the post-restore baseline

`load()` records:

- `preservedWindows` — loaded non-MAIN session entries;
- `preservedActiveWindowId` — the loaded active id;
- `loadedSessionPresent` — whether any session was loaded;
- `lastReportedWindowIds = {}` — no window has been reported by this sink yet.

`save()` then applies these rules:

| Condition | Save behavior |
|---|---|
| Sink reports an empty session and a session was loaded with no prior report | No write (`null` merged result); the stored session is not wiped. |
| Sink reports a window id that was previously reported | A later absence means the window was closed and is **not** resurrected. |
| Sink omits a loaded non-MAIN window that was never reported | That window is preserved from `preservedWindows`. |
| Sink reports only the default MAIN shape and a non-MAIN active id was loaded and still exists | The loaded active id is retained. |
| Sink reports a normal non-empty session | The reported active id wins unless the default-MAIN-shape rule above applies. |

After `SessionRestorer` completes, the shell calls the implementation method
`captureSessionBaseline()`. It snapshots the restored live windows, replaces `preservedWindows`
with the current non-MAIN set, and records every restored id in `lastReportedWindowIds`. From then
on, a restored window closed before the first regular save is authoritatively closed instead of
being preserved as a not-yet-reported entry.

## Save

`save()` is valid in `LOADED` and `SHOWN` and may be repeated:

```text
saveStarted()
  → sink.snapshotSession()
  → preservingUnreportedWindows(...)
  → store.saveSession(merged)   (skipped when merged == null: empty first report)
  → saveCompleted()             (still fires when the write was skipped)
```

It writes only the persisted side; it never rewrites layer/view defaults. A non-null store write
replaces the prior snapshot and updates the in-memory preserved non-MAIN set; the phase remains
unchanged.

A listener exception, sink exception, or preferences exception propagates. `saveCompleted()` is
not called if capture/write fails. In the empty-first-report case where the merged result is `null`,
no store write occurs, yet `saveStarted()` and `saveCompleted()` both fire. A `saveCompleted()`
exception occurs after the write/skip and phase change considerations do not apply because save
does not change phase.

## Reset layout

`resetLayout()` is valid in `LOADED` and `SHOWN`:

```text
store.clear()
  → preservedWindows = []
  → lastReportedWindowIds = {}
  → preservedActiveWindowId = null
  → loadedSessionPresent = false
  → apply(defaultAreasAndPayloads())
```

It does not transition phase, call `loadStarted/loadCompleted`, rediscover registrations, or call
`DockRuntime.resetLayout()`. The workspace store removes both the schema-2 session and the legacy
backup. In the running shell, the sink currently applies geometry only, so this is not a complete
visible pane/tab reset. The legacy `AppState` session layout and custom-window sidecars are not
cleared by this operation; only a subsequent shell capture controls those.

## `ShellApplication` as the real sink

The contract says `apply` attaches/detaches tabs and restores area/detach geometry. The running
shell currently implements a narrower adapter:

### `apply(WindowState)`

- returns immediately if `stage == null`;
- reads x/y/width/height/maximized;
- if width is not positive, replaces all four geometry values and maximized from legacy
  `AppState.persistedWindowBounds()`;
- sets stage width/height;
- sets x/y only when both are non-NaN and `AppState.isVisibleOnAnyScreen(...)` is true;
- logs an off-screen-position message otherwise, but does not explicitly compute a centered
  position;
- updates remembered restore width/height and sets stage maximized;
- **ignores `areas`, `viewState`, and `profileId`.**

### `snapshot()`

- determines maximization with `isMaximized()`;
- while maximized, uses remembered restore x/y/width/height; otherwise live stage geometry;
- returns:

```java
new WindowState(
    List.of(), x, y, width, height, maximized,
    Map.of(), profileId)
```

The shell's own singular `snapshot()` keeps no area/view data, and `apply` still ignores areas.
The all-window `snapshotSession()` does persist per-area view-tab ids and the active view for
MAIN/FLOATING through `DockWindow.state()`; editor tabs, full legacy tab order, content payloads
and detached anchors do not round-trip through this path. The main profile id is the effective one
selected at startup, including a valid restored id.

### `snapshotSession()`

`ShellApplication.snapshotSession()` builds a `SessionState` from:

- `WindowManager.windows()` — every live MAIN, FLOATING and CUSTOM handle;
- its own `snapshot()` for a synthesized missing MAIN entry;
- `FocusController.activeWindowId()` for the active id.

For each handle it records id, kind, `WindowState`, stage visibility, and the retained safe
`WindowOptions` (title, decoration, close policy, resizability, remembered bounds). It filters
reserved ids, non-canonical MAIN ids and duplicates instead of failing the save; the first valid
MAIN wins and a missing MAIN is synthesized. If the preferred active id is absent it falls back to
MAIN.

### Maximized detection

`isMaximized()` returns false when `stage.isMaximized()` is false. Otherwise it returns true for
NaN geometry or no screen containing the stage rectangle. For the first intersecting screen, it
requires `stageWidth >= visualWidth - 4` and `stageHeight >= visualHeight - 4`. There is no upper
bound, so an oversized window also satisfies the test. This is a heuristic, not an OS window-state
query.

## `WindowState` and `AreaState` current shape

```java
public record WindowState(
    List<AreaState> areas,
    double x, double y, double width, double height,
    boolean maximized,
    Map<String, String> viewState,
    String profileId) {}

public record AreaState(
    String areaId,
    List<String> viewIds,
    String activeViewId,
    double x, double y, double width, double height,
    boolean detached) {}
```

Both records defensively copy their collections. `WindowState` validates a non-null profile id
with `ShellTokens.require`. `WindowState.empty()` has no areas, NaN geometry, `false`, empty maps,
and no profile.

The all-window layer is:

```java
public record SessionState(WindowId activeWindowId, List<SessionWindowState> windows) {}

public record SessionWindowState(
        WindowId id,
        WindowKind kind,
        WindowState state,
        boolean visible,
        String title,
        WindowDecoration decoration,
        WindowClosePolicy closePolicy,
        Boolean resizable,
        Boolean rememberBounds) {}
```

`SessionState` sorts windows by id, rejects duplicate ids, requires the MAIN kind and the canonical
`nbfx:window.main` id to agree, allows at most one MAIN, requires a non-empty session to contain
MAIN, and requires a non-null active id to name a member. `SessionWindowState` is always visible in
its three-argument form and leaves the safe options `null` to mean “keep the product default”.
These types contain no JavaFX types.

`WindowState`/`AreaState` carry view-tab ids, their order and the active view per area for
MAIN/FLOATING, supplied by `DockWindow.state()`. They do not contain editor `Tab` objects, the full
legacy tab order or editor caret/split state, content payloads, detached redock anchors, arbitrary
`ContentId` instances, or a `DockTree`/dividers/group tree; those remain in sidecars.

## Error and recovery rules

| Condition | Result |
|---|---|
| `load` before `init` | `IllegalStateException`. |
| `init` twice or `load` twice | `IllegalStateException`; there is no reinitialize/reload operation. |
| `show` before load or twice | `IllegalStateException`. |
| `save`/`resetLayout` before load | `IllegalStateException`. |
| `hide` before load | Silent no-op. |
| Missing explicit/global sink | No-op sink; load/show/save/reset still execute. |
| Missing persisted schema | `ViewStateStore.loadSession()` returns empty; defaults apply. |
| Partial/corrupt persisted values | Readable pieces are retained; merge falls back per field/area/view. Unreadable session entries are skipped. |
| Invalid nonblank persisted profile token | Sanitized to `null` and logged; startup falls through to the normal selection path instead of aborting. Blank/missing profile remains null. |
| Incomplete schema-2 write | The completion marker is absent, so the session is unreadable and the retained legacy backup is used. |
| Unknown future schema | Read through the legacy backup only; saves refuse to overwrite it. |
| Missing/duplicate/invalid MAIN entry | A session without a unique MAIN is rejected on save/read; saved snapshots synthesize a missing MAIN. |
| Missing active id | Falls back to MAIN, then the first window in identity order. |
| Stale area/view ids | Pruned by merge, not by the shell sink. |
| Listener throws | Propagates; later callbacks/listeners are not guaranteed. |
| Sink `apply`/`show`/`hide`/`snapshot`/`snapshotSession` throws | Propagates; phase changes only where the implementation has already completed them. |

## Isolated lifecycle example

This is useful in a headless harness, not inside an already-started shell (whose `WindowSystem`
is already `SHOWN`):

```java
WindowSystem ws = Lookup.getDefault().lookup(WindowSystem.class);
if (ws != null) {
    ws.setSink(mySink); // non-null WindowSink
    ws.init();
    ws.load();
    ws.show();
    ws.save();          // repeatable while LOADED/SHOWN
    ws.resetLayout();   // clears persisted state, reapplies defaults
    ws.hide();          // phase stays SHOWN
}
```

In `ShellApplication`, the equivalent sequence is already executed during `start()`. Products
should not call `init/load/show` again on the global service.

## Source evidence

- [WindowSystem.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSystem.java)
- [WindowSink.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSink.java)
- [WindowSystemListener.java](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/WindowSystemListener.java)
- [DefaultWindowSystem.java](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/DefaultWindowSystem.java)
- [workspace ViewStateStore.java](../../../nbfx-platform/nbfx.platform.workspace/src/org/netbeans/modules/nbfx/platform/workspace/ViewStateStore.java)
- [ShellApplication.java](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellApplication.java)

## Test evidence

[FxWindowSystemTest](../../../nbfx-platform/nbfx.platform.workspace/test/unit/src/org/netbeans/modules/nbfx/platform/workspace/FxWindowSystemTest.java)
covers:

- first-load defaults and startup-tab selection;
- persisted order/active/geometry override;
- stale view and stale-area pruning;
- `NEVER` persistence filtering;
- save/reload round-trip, MAIN profile-id round-trip, `loadProfileId()` without payload reads;
- missing/malformed profile key and corrupt/partial fallback;
- schema-2 multi-window/session-option round-trip and legacy migration;
- unreported-window retention, authoritative close after report, empty first report no-op, and the
  post-restore baseline;
- unsupported-schema refusal/preservation, incomplete-session backup, MAIN invariant, active-id
  fallback, reset, lifecycle guards, and lookup/explicit listener notification order.

Those tests use `RecordingSink`; they prove the session seam but not that `ShellApplication` applies
area/tab state. `ShellSessionSnapshotTest` covers the shell's live-window report.

## Current versus target

The target `WindowSystem` is expected to load/save/reset a complete per-application session and
expose `snapshot()` returning `SessionState`, with `WindowStateStore` as the owner. The baseline now
persists and retains a complete session, but the public `WindowSystem` interface still exposes no
snapshot method and the store is named `ViewStateStore`. Detached/custom window read-side
restoration still runs through the shell `SessionRestorer`, not `WindowSystem` itself. See
[window state and persistence](07-window-state-and-persistence.md) for the actual storage split.

Related: [startup](04-appshell-startup.md), [shutdown](05-appshell-shutdown.md), and
[architecture overview](02-architecture-overview.md).
