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
# 17 — Actions, menus, toolbars, and ribbons

**Baseline:** `08877bb6ad`.

| Area | Status |
|---|---|
| Register a `Command` once and place action refs on several surfaces | **Implemented** |
| Toggle commands (`selectedProperty`) as check menu items and toggle toolbar buttons | **Implemented**; UI state resets from the command after `run()` |
| Layer-backed registry, provider fallback, context resolution and scoped views | **Implemented**; `ContextSensitiveCommand` scoped views run with the explicit `ActionContext` |
| Profile/context/MIME/language filtering of action references | **Implemented**, with surface-specific readers; profile query `"all"` is a wildcard |
| Generic menu/toolbar/status renderers and dynamic menus | **Implemented**; includes the open-window list menu factory |
| File/folder context-menu contributions and New menu in trees | **Implemented**; `FileContextMenuContributor` (`api.actions` 2.11) supplies `itemsFor`, `itemsForFolders`, and `itemsToCreateIn`; Projects/Files trees place contributor items and the New menu |
| Toolbar arrangement, hiding, overflow menu, and narrow-window clipping | **Implemented** |
| Generic shell-region action Buttons | **Implemented** (plain buttons only; toggle commands remain plain there) |
| Built-in pane/window commands and Window-menu placements | **Implemented**; includes Close Other Windows and corrected Hide/Restore/Close shortcuts and positions |
| Editor line-edit and search-highlight command ids and Edit-menu placements | **Implemented** in the editor action provider/layer |
| Dedicated brand/ribbon renderers, recursive shell-region ribbon folders, command palette/keyboard-map surfaces | **Target only** |
| Window-scoped editor resolver and detached IDE bars | **Legacy**, now profile-aware; missing profile falls back to `ALL` (`"all"` wildcard) |

Related chapters: [shell regions](15-shell-regions-and-contributions.md),
[chrome profiles](16-chrome-profiles.md), [frame/context lookup](14-shell-provider-and-frame-contract.md),
and [status bars](18-branding-theming-status-and-overlays.md).

## 17.1 Registration is behavior; reference is placement

```mermaid
flowchart LR
    A[@ActionRegistration Command class] --> B[NbFx/Actions/id.instance]
    C[@ActionReference path profiles filters] --> D[NbFx/path/id.ref]
    E[CommandsProvider services] --> F[ActionRegistryImpl]
    B --> G[LayerInstances]
    G --> F
    F --> H[Canonical Command by id]
    D --> I[ActionLayerReader]
    I --> J[Filtered ActionRef list]
    J --> K[ShellContext.command / ActionRegistry.resolve]
    H --> K
    K --> L[Command.forContext surface Lookup]
    L --> M[Menu item / toolbar Button / generic region Button]
```

A command's behavior, text, enabled state and optional accelerator/icon live in the `Command`. A ref
supplies placement, ordering, optional display/filter/presentation metadata. Multiple refs can reuse
one canonical command; surfaces must not register a second copy of the behavior.

## 17.2 `Command` and registry signatures

### Command

```java
public interface Command {
    String getId();
    String getText();
    default KeyCombination getAccelerator() { return null; }
    default Node getIcon() { return null; }
    boolean isDisabled();
    ReadOnlyBooleanProperty disabledProperty();
    default ObservableValue<Boolean> selectedProperty() { return null; }
    void run();
    default Command forContext(Lookup context) { return this; }
    default void dispose() {}
}
```

`getIcon()` must return a **new** unparented node on each call. `run()` is invoked on the JavaFX
Application Thread and must surface failures rather than silently swallowing them. UI controls bind
`disable` to `disabledProperty()`; `RunnableCommand` also refuses to run while disabled.

`selectedProperty()` marks a toggle command. `null` (the default) keeps plain `MenuItem` and `Button`
controls. A non-null observable makes `ShellMenuBar` and `LayerMenuBuilder` build a `CheckMenuItem`
whose check mark follows the observable, and `ShellToolBars` build a `ToggleButton` whose pressed state
follows it. Controls **read** the property and never write it: `run()` is what toggles the underlying
state. After a click/fire, the menu item or toggle button resets its displayed selected state from the
command's current `selectedProperty()` value, so a command that refuses to change (for example a
locked toggle) does not leave the control showing the opposite of the command. Listeners are held
weakly by the command and strongly by the control's properties, so a command outliving a disposed
control is not retained by it. Toggle commands should return the same observable instance each call and
update it on the FX thread. The generic shell-region button renderer still creates a plain `Button`;
`DefaultShellRegionHost` does not consult `selectedProperty()`.

`AbstractCommand` manages id/text/accelerator/disabled state and starts disabled by default.
`RunnableCommand(id, text, accelerator, action)` starts enabled; its observable overload binds disabled
state. `ContextSensitiveCommand` observes the global `ActionContext`; `forContext` creates a scoped view
that observes the supplied lookup and is initially disabled until evaluated. Scoped views dispose their
listeners idempotently.

`ContextSensitiveCommand` execution has two context paths:

- `run()` on the base command uses the global `context()` lookup.
- The scoped view returned by `forContext(Lookup)` wraps the supplied lookup in an `ActionContext` (or
  uses it directly when it already is one), observes the same `observedTypes`, checks its own disabled
  state, and then calls the protected `run(ActionContext)` method with that explicit context.
- The protected `run(ActionContext)` defaults to calling `run()`; a subclass whose execution must act
  on the context that enabled the scoped view overrides `run(ActionContext)` and reads that parameter
  directly rather than the global `context()`, while `run()` should stay compatible for canonical use.
- Scoped constructor listener registration/refresh failures roll back already-added listeners before
  rethrowing; `dispose()` is idempotent and does not dispose the base command.

Note that the scoped `Command` view implements the interface directly and currently does not override
`selectedProperty()`; it returns the interface default `null`. Toggle state is therefore only read from
the base/scoped command implementation that overrides it, not through `ContextSensitiveCommand`'s
scoped wrapper.

### Registry

```java
public interface ActionRegistry {
    void register(Command command);
    Optional<Command> find(String id);
    default Optional<Command> resolve(String id, Lookup context) {
        return find(id).map(command -> command.forContext(context));
    }
    Collection<Command> getCommands();
}
```

The older `createScoped(String, ObservableValue<EditorDocument>)` method and
`CommandsProvider.createScoped` were removed in `api.actions` 2.9. Scoped resolution now always goes
through `resolve(id, liveLookup)` and `Command.forContext(liveLookup)`. The caller owns and disposes
non-canonical context views when its surface closes; canonical commands are never disposed by
callers. `Command.scopesToActiveDocument()` defaults to false and is overridden to true by
document-bound commands; focus-driven commands keep using the global action context.

`Command.getCategory()` (since 2.8) optionally groups commands in the toolbar customizer; null falls
back to menu/toolbar placement.

### Shell resolver precedence

```java
public interface ShellCommandResolver {
    Command resolve(String id);
    @Deprecated default Command resolve(String id, ObservableValue<Boolean> preferFile) {
        return resolve(id);
    }
    default void close() {}
}
```

`ShellContext.command(id)` uses this order:

1. `ShellCommandResolver.resolve(id)`;
2. if that returns null, `ActionRegistry.find(id)`;
3. otherwise null.

It does **not** automatically call `ActionRegistry.resolve(id, actionLookup)`. The generic shell-region
Button path explicitly calls `forContext` after obtaining the command. Menu/toolbar builders use the
resolver's returned command directly, so a product resolver is the current way to scope those surfaces
to a window.

The application owns and closes the resolver. Surfaces must not close it or dispose a canonical
registry command.

### Built-in pane and window commands

`ShellCommandsProvider` registers these platform commands from `ActionIds`; the platform `Menus`
class supplies their Window-menu placements:

| Action id | Label | Shortcut | Enablement | Window-menu position |
|---|---|---|---:|---:|
| `MAXIMIZE_PANE` | Maximize Pane | Shortcut+Shift+M | focused pane supports `MAXIMIZABLE` | 62 |
| `MINIMIZE_PANE` | Minimize Group | Shortcut+Shift+Minus | focused pane supports `MINIMIZABLE` | 64 |
| `RESTORE_MINIMIZED` | Restore Minimized Groups | Shortcut+Alt+U | at least one user-minimized group | 66 |
| `NEXT_WINDOW` | Next Window | Shortcut+Alt+Period | at least two **showing** windows | 6 |
| `PREVIOUS_WINDOW` | Previous Window | Shortcut+Alt+Comma | at least two **showing** windows | 7 |
| `HIDE_WINDOW` | Hide Window | **none** | active window is not `MAIN` | 300 (separator before) |
| `CLOSE_WINDOW` | Close Window | Shortcut+Shift+F4 | active window is not `MAIN` | 310 |
| `CLOSE_OTHER_WINDOWS` | Close Other Windows | **none** | an open non-MAIN window other than the active window exists | 320 |

Maximize and Minimize act on `NbfxTabPane.focusedPane()`/`FocusState`; Restore Minimized is global
through `SlidingArea.restoreAllMinimized()` and does not depend on the focused pane. Hide/close/cycle
act through `ActiveWindowContext` and the matching `DockWindow`.

- `CLOSE_WINDOW` dispatches the window's close policy, so a custom `HIDE` policy hides it;
  `HIDE_WINDOW` always hides without closing content. `CLOSE_WINDOW` is `Shortcut+Shift+F4`, and
  `HIDE_WINDOW` deliberately has no shortcut so it does not steal Replace in Projects.
- `RESTORE_MINIMIZED` uses `Shortcut+Alt+U`.
- Next/Previous **enablement** is based on at least two **showing** windows when the context service is
  an `ActiveWindowContextService` (falling back to `openWindows()` otherwise). The cycle itself filters
  `manager.windows()` by `isShowing()`, wraps MAIN-first, and shows the selected handle; hidden open
  windows remain open but are skipped. If the active id is unknown/absent from that showing list,
  `cycle` starts at index 0 and then adds the step: Next returns the second showing window, while
  Previous wraps to the last showing window.
- `CLOSE_OTHER_WINDOWS` is enabled while `openWindows()` contains a non-MAIN id other than the active
  id (hidden open windows still count). Running it iterates `manager.windows()`, skips MAIN and the
  active window, calls `close()` on each other window, and stops only if `window.window().isShowing()`
  is still true after `close()` (close veto or cancelled confirmation). A HIDE-policy window that hides
  successfully stays live and the batch continues.
- `SELECT_EDITOR` uses `Shortcut+0`; `CLOSE_DOCUMENT` uses `Shortcut+W`; `CLOSE_ALL_DOCUMENTS` uses
  `Shortcut+Shift+W`; `CLOSE_OTHER_DOCUMENTS` has no shortcut. Shortcut labels render with the
  platform's shortcut modifier (Command on macOS).

`Window` menu placement summary (all by `Menus.java` unless noted): `SELECT_EDITOR` 5,
`NEXT_WINDOW` 6, `PREVIOUS_WINDOW` 7, dynamic **open-windows** list (window list) at 8 with
`separatorBefore=true`, dynamic **configure-window** submenu at 60 with `separatorBefore=true`,
`MAXIMIZE_PANE` 62, `MINIMIZE_PANE` 64, `RESTORE_MINIMIZED` 66, `RESET_WINDOWS` 70,
`CLOSE_DOCUMENT` 80 (`separatorBefore=true`), `CLOSE_ALL_DOCUMENTS` 90, `CLOSE_OTHER_DOCUMENTS` 100,
dynamic **open-views** at 90 (`separatorBefore=true` from its registration), `HIDE_WINDOW` 300
(`separatorBefore=true`), `CLOSE_WINDOW` 310, `CLOSE_OTHER_WINDOWS` 320.

`ActionIds` also defines editor action ids added for the Edit menu: `TOGGLE_SEARCH_HIGHLIGHT`
(`toggleSearchHighlight`), `SHIFT_LINE_LEFT` (`shiftLineLeft`), `SHIFT_LINE_RIGHT` (`shiftLineRight`),
`COMMENT_LINES` (`commentLines`) and `UNCOMMENT_LINES` (`uncommentLines`). Their Edit-menu placements
are `TOGGLE_SEARCH_HIGHLIGHT` 85 (between Find Previous 80 and Find 90), `SHIFT_LINE_LEFT` 200
(`separatorBefore=true`), `SHIFT_LINE_RIGHT` 210, `COMMENT_LINES` 220, and `UNCOMMENT_LINES` 230.
Undo/Redo are at 10/20; Cut/Copy/Paste at 30 (`separatorBefore=true`)/40/50; Find Selection at 60
(`separatorBefore=true`), Find Next 70, Find Previous 80, Find 90 (`separatorBefore=true`), Replace
100. The editor commands use live lookup binding through `ContextSensitiveCommand.forContext` and
`Command.scopesToActiveDocument()`; the removed `createScoped` APIs are not used.
`ToggleSearchHighlightCommand` returns a `selectedProperty()` for its check item or toolbar toggle
(accelerator Alt+Shift+H on non-macOS and Control+Shift+H on macOS), and the line commands use
Alt+Shift+Left/Right on non-macOS or Control+Shift+Left/Right on macOS (`EditorKeys.altShift`), while
Comment/Uncomment use Shortcut+Shift+C/U.

## 17.3 Registration annotation and generated action entry

```java
@ActionRegistration(
        id = "save",
        displayName = "#Save",
        iconName = "save.png",
        accelerator = "Shortcut+S",
        position = 10)
```

Defaults are empty display name/icon/accelerator and `position = Integer.MAX_VALUE`. The annotated type
must be a public, concrete, non-abstract class implementing `Command`, with an **explicitly declared
public no-argument constructor**; nested classes must be static. The processor rejects reliance on
Java's implicit default constructor.

The processor writes:

```text
NbFx/Actions/save.instance
  instanceClass = org.example.SaveCommand
  displayName   = "#Save"
  iconName      = "save.png"
  accelerator   = "Shortcut+S"
  position      = 10
```

Compilation rejects an invalid id, wrong/abstract/nonpublic type, missing public no-argument
constructor, or duplicate registration id within one compilation. Id validation rejects blank,
leading/trailing whitespace, `/`, `\`, `.`, `..` and ISO controls; it does not apply the stricter
atomic-token grammar used by profile/context filters.

**Baseline limitation:** `ActionRegistryImpl` loads the command instance and checks its id, but does not
apply the generated `displayName`, `iconName` or `accelerator` attributes to it. At runtime the
`Command` implementation's own `getText`, `getIcon` and `getAccelerator` are authoritative. Annotation
metadata alone does not replace those methods.

## 17.4 Reference annotation and `ActionRef`

```java
@ActionReference(
        id = "save",
        path = "Menus/File",
        position = 10,
        separatorBefore = false,
        displayName = "#Save",
        iconName = "save.png",
        contextType = "editor",
        languageId = "java",
        mimeType = "text/x-java",
        profiles = {"main"},
        presentationHints = {"iconOnly=true", "slot=primary"})
```

`@ActionReference` targets types and methods and is repeatable via `@ActionReferences`. Defaults are
`position = Integer.MAX_VALUE`, `separatorBefore = false`, and empty display/icon/context/language/
MIME/profiles/hints.

The processor writes `NbFx/<path>/<id>.ref` with `actionId = id`, position, separator, bundle-aware
display name and optional metadata. `path` must be a relative NbFx surface path: no leading/trailing
slash, backslash, empty segment, `.`/`..` or control character. Context/language/MIME/profile values
must be atomic tokens when present. Hints must be unique `key=value` entries with a key matching
`[A-Za-z0-9._-]+` and a nonblank value without control characters.

**Runtime reader gap:** generated layers normally satisfy that processor grammar, but
`ActionLayerReader` itself only requires a nonempty suffix after `hint.` and a string-typed attribute
value. It does not revalidate the processor's key regex, nonblank-value rule or control-character
rule, so hand-authored hint keys/values that violate those rules can still be retained at runtime.

```java
public record ActionRef(
        String actionId,
        int position,
        boolean separatorBefore,
        String displayName,
        String iconName,
        String contextType,
        String languageId,
        String mimeType,
        Set<String> profiles,
        Map<String, String> presentationHints) {

    public ActionRef(String actionId, int position, boolean separatorBefore) { ... }
}
```

The record defensively copies profiles/hints. `actionId` must be nonblank; profile ids must be atomic
tokens. Display name and icon name are optional strings. `ActionContextMetadata` is:

```java
public record ActionContextMetadata(
        String contextType, String mimeType, String languageId, String profileId) {}
```

Each metadata value is an exact, case-sensitive atomic token; null/blank becomes null (dimension
unavailable).

## 17.5 Reading and filtering references

```java
public static List<ActionRef> read(FileObject folder);
public static List<ActionRef> read(String layerPath);
public static List<ActionRef> readForMime(FileObject folder, String mimeType);
public static List<ActionRef> readForMime(String layerPath, String mimeType);
public static List<ActionRef> readForProfile(FileObject folder, String profileId);
public static List<ActionRef> readForProfile(String layerPath, String profileId);
public static List<ActionRef> readForContext(FileObject folder, Lookup context);
public static List<ActionRef> readForContext(String layerPath, Lookup context);
public static List<Submenu> readSubmenus(FileObject folder);
```

`ActionLayerReader` reads direct `.ref` data files only and sorts by `position`, then `actionId`. A
null folder or null layer path yields an empty list. `readForContext` requires a nonnull lookup; absent
metadata is treated as four unavailable dimensions.

| Reader | Filters applied |
|---|---|
| `read` | None. |
| `readForMime` | MIME, plus exclusion of context/language-restricted refs because those query dimensions are unavailable; profile is unrestricted. |
| `readForProfile` | Profile only; it deliberately does not broaden or evaluate MIME/language/context attributes. |
| `readForContext` | Context type **AND** MIME **AND** language **AND** profile. Profile ids within one ref are ORed. |

Matching rules:

- an empty declared filter accepts every value of that dimension;
- a restricted context/MIME/language ref is excluded when the corresponding query value is absent;
- values match exact, case-sensitive tokens;
- empty ref profile set means all profiles;
- null/blank profile query means all profiles;
- the literal profile query `"all"` is a wildcard for all profiles (`readForProfile(folder, "all")` and
  `readForContext` with `profileId="all"` include refs restricted to any profile, while retaining each
  ref's declared profile set);
- a nonblank profile query must be an atomic token or `readForProfile` throws `IllegalArgumentException`;
  dotted atomic tokens such as `product.main` are valid, while whitespace/comma/control characters are
  rejected;
- malformed refs (missing action id, wrong-typed attribute, invalid filter/profile token, empty hint
  suffix or wrong-typed hint value) are logged and skipped, never broadened;
- unrelated files and `.instance`/`.dynamic` entries are ignored by `read`.

`readSubmenus` recursively detects nested folders containing refs or dynamic sections and returns
folder display name (attribute or folder name), position and separator metadata. The generic menu
builders use this; the shell-region host does not.

## 17.6 Action resolution pipeline

```mermaid
sequenceDiagram
    participant Layer as ActionLayerReader
    participant Shell as ShellContext
    participant Resolver as ShellCommandResolver
    participant Registry as ActionRegistry
    participant Cmd as Command
    participant UI as JavaFX control

    Layer->>Layer: Read direct refs and apply surface filters
    loop each ActionRef
        UI->>Shell: command(ref.actionId)
        Shell->>Resolver: resolve(id)
        Resolver-->>Shell: scoped/canonical command or null
        alt resolver returned null
            Shell->>Registry: find(id)
            Registry-->>Shell: canonical command or empty
        end
        Shell-->>UI: command or null
        alt command present
            UI->>Cmd: forContext(surfaceLookup) when required
            Cmd-->>UI: canonical or scoped view
            UI->>UI: Bind disabled, install run handler, create icon
        else missing
            UI->>UI: Skip entry
        end
    end
```

Different surfaces bind context differently:

- `ShellMenuBar` and `ShellToolBars` call `context.command(id)` and use the result directly; if the
  command has a non-null `selectedProperty()` the menu item is a `CheckMenuItem` and the toolbar control
  is a `ToggleButton`, both resetting displayed selection from the command after running it.
- The generic shell-region host calls `context.command(id)`, then `canonical.forContext(actionLookup)`,
  and always creates a plain 16px `Button` (it does not render toggle state as a `ToggleButton`).
- `LayerMenuBuilder.buildOwned` uses `ActionRegistry.resolve(id, context)` and owns noncanonical views;
  its items also become `CheckMenuItem`s for commands with a non-null `selectedProperty()`.
- `LayerMenuBuilder.build` uses canonical `registry.find(id)` and `ActionLayerReader.read`, so it applies
  neither context nor profile filters; toggle commands still produce `CheckMenuItem`s there too.

## 17.7 Icons and presentation metadata

`ShellIconProvider` defines `MENU_SIZE = 16` and `TOOLBAR_SIZE = 24`:

```java
Node icon(String commandId, double size);

static Node icon(ShellContext context, Command command, double size) {
    Node own = command.getIcon();
    if (own != null || context == null) {
        return own;
    }
    ShellIconProvider provider = context.lookup().lookup(ShellIconProvider.class);
    return provider == null ? null : provider.icon(command.getId(), size);
}
```

The command's own icon wins; the provider is a fallback. Each call must produce a fresh node.

Baseline consumers differ:

| Surface | Uses `ActionRef.displayName`? | Uses `ActionRef.iconName`? | Uses hints/separator? | Toggle commands |
|---|---|---|---|---|
| `ShellMenuBar` static item | No; command text | No | Separator yes; hints no | `CheckMenuItem` from `selectedProperty()` |
| `ShellToolBars` button | No; command text/icon-only | No | Neither | `ToggleButton` from `selectedProperty()` |
| Generic shell-region Button | Yes | No; command/provider icon at 16px | Neither | Plain `Button` only |
| `LayerMenuBuilder` item | Yes | No icon is installed | Separator yes; hints no | `CheckMenuItem` from `selectedProperty()` |
| Dedicated ribbon | **Target only** | **Target only** | **Target only** | **Target only** |

`ActionRegistration.iconName` and `ActionReference.iconName` are retained metadata, but baseline
renderers do not resolve them. Implement `Command.getIcon()` or register a `ShellIconProvider` for
actual icons.

## 17.8 Menu bar behavior

`ShellMenuBar` builds from global `NbFx/Menus`, not from `ShellRegions/nbfx:menubar`.

1. Read direct top-level folders accepted by `profile.includeMenu(folder.getName())`.
2. Sort by integer `position` (default `Integer.MAX_VALUE`), then folder name.
3. Build each menu and omit it when it has no visible items.
4. Set `MenuBar.useSystemMenuBar(profile.useSystemMenuBar())`.

Within a menu:

- direct refs are read with `readForProfile(folder, profile.id())` (profile id `"all"` matches every
  ref's profile restriction); refs also pass `profile.includeMenuItem(menuFolderName, actionId)`;
- command resolution uses `context.command(actionId)`;
- a missing command produces no item;
- a command with `selectedProperty() != null` becomes a `CheckMenuItem` whose selected state follows the
  observable; firing it runs the command and then resets the check mark from the command's current
  value; other commands stay plain `MenuItem`s;
- the `MenuItem` uses command text, a 16px shell icon, bound disabled state and the command's own
  accelerator (if non-null);
- nested folders accepted by `includeMenu` become submenus; empty submenus are omitted;
- static refs, dynamic sections and submenus merge by position, then entry id;
- separators are inserted only before nonempty content and never doubled at the layout pass.

`ShellMenuBar` does not use `ActionRef.displayName`, `ActionRef.iconName`, MIME/language/context
filters, `KeyMap` accelerator overrides or presentation hints. `LayerMenuBuilder` is the separate API
that honors ref display names and `KeyMap` overrides for its own menu items; it also creates
`CheckMenuItem`s for toggles and resets them from `selectedProperty()` after running the command.

### Dynamic menu sections

A `.dynamic` file supplies `factory`, optional `position`, `separatorBefore` and `displayName`.
`ShellMenuBar`:

1. applies `includeMenuItem(parentMenuName, dynamicFileBaseName)`;
2. finds a `DynamicMenu.Factory` in the shell lookup by exact `factoryId()` (default: runtime class
   name);
3. calls `factory.create(context.lookup())`;
4. inserts the section's observable `MenuItem` list, or a submenu when `displayName` is nonempty;
5. on list changes, re-renders the changed section into its saved `EntryState.rendered` value, then
   calls `layout()`, which clears and rebuilds the whole `Menu.getItems()` list in model order and
   normalizes separators; unrelated entries reuse their cached `MenuItem` instances rather than being
   recreated;
6. omits an empty dynamic section/submenu without leaving a stale separator;
7. disposes every created `DynamicMenu` when the bar is disposed.

```java
public interface DynamicMenu {
    interface Factory {
        DynamicMenu create(Lookup context);
        default String factoryId() { return getClass().getName(); }
    }
    ObservableList<MenuItem> items();
    default void dispose() {}
}
```

Factories should be stateless; returned sections own their listeners. Missing factories and factory
`RuntimeException`s are reported and the section is omitted. Dynamic sections do not create scoped
`Command` views automatically; any commands/listeners they create remain the section's responsibility.

### Open-window list dynamic section

`WindowListMenuFactory` is a built-in `DynamicMenu.Factory` registered at
`Menus/Window/open-windows` with `position = 8`, `separatorBefore = true`. It reads the
`ActiveWindowContext` from the menu lookup (and `WindowManager` from the lookup or `Docking`), and
rebuilds its items from `context.openWindows()`:

- one `RadioMenuItem` per live window id whose handle is present in `manager.windows()`, using
  `DockWindow.title()` as text (mnemonic parsing disabled);
- the active window's item is selected in a fresh `ToggleGroup`;
- selecting an item calls `DockWindow.show()`;
- the section follows `openWindows()` list changes, `activeWindow()` changes, and each stage's
  `titleProperty()` changes (refreshing titles);
- `dispose()` removes listeners/subscriptions and clears the items.

Hidden windows remain in `openWindows()` and therefore in the list; selecting one activates/shows it.
The list does not include MAIN unless it is present in `openWindows()` (the service always keeps MAIN
first), and it is separate from `OpenViewsMenuFactory` (open views/tabs, Window menu position 90).

### File and folder context-menu contributors

`api.actions` exposes a JavaFX menu contribution seam for the Projects and Files trees. The trees
do not know about templates, wizards, search, VCS or other features; each feature module registers
a `@ServiceProvider(service = FileContextMenuContributor.class)` in the default lookup, and the
shared navigator menu asks every contributor when a menu opens. Contributors are queried in
`Lookup` order, and their items appear in the order returned; callers expect a fresh list of new
`MenuItem`s on every call.

```java
public interface FileContextMenuContributor {
    List<MenuItem> itemsFor(FileObject file);
    default List<MenuItem> itemsForFolders(List<FileObject> folders) { return List.of(); }
    default List<MenuItem> itemsToCreateIn(FileObject folder) { return List.of(); } // since 2.11
}
```

- `itemsFor(file)` contributes to a **file** node (never a folder), in its own section after
  `Delete`/`Rename` and before the terminal/file-manager items.
- `itemsForFolders(folders)` contributes to a single folder/package/project or a multi-selection of
  folders, in its own section before the terminal/file-manager items. It defaults to empty.
- `itemsToCreateIn(folder)` (since `api.actions` 2.11) contributes items that **create something in
  a folder**, like the New menu. It defaults to empty. A tree shows the returned items first on a
  node that stands for a folder to create in, followed by a separator; the tree needs no dependency
  on the feature that supplies them.

Placement rules in the shared Projects/Files navigator menu:

- `itemsToCreateIn` is asked only when the target folder exists, is a folder, can be written, and
  the clicked node is a place to create in (`Host.isPlaceToCreate`). For a **file** node it is asked
  for the file's parent folder, and the items appear after `Open` (when the file is openable) and
  before clipboard/Delete. For a **folder/package** node they appear first; on a nested subproject
  `Open Project` precedes them, and on a project tree root they precede `Save Project`/`Close
  Project`.
- Grouping nodes are not places to create in: the logical project view excludes the `Modules`,
  `Project Files`, `Libraries` and `Library` groups, and files listed under those groups do not
  offer creation. Read-only locations (for example a library archive) are also excluded.
- `itemsFor` and `itemsForFolders` are asked for every file/folder node as appropriate; folder
  contributions and multi-folder selections are shown before the terminal/file-manager items.

#### New menu in the Projects and Files trees

`NewFileMenuContributor` (`nbfx.project`) is the contributor that supplies the New menu; the trees
themselves still know nothing of templates or wizards. Its `itemsFor(file)` returns empty, while
`itemsToCreateIn(folder)` creates a `Menu` named `New` whose entries are evaluated lazily when the
menu is shown:

1. `Folder...` (`TemplateIds.FOLDER`) is always available first and can be created anywhere.
2. Templates used last (`NewFileRecents`, up to 20 stored ids, latest first) that the project has a
   use for and that have a New File page/applicability for this place.
3. Templates the project puts forward (`NewFileTemplates.privilegedIn`, for example Java Class,
   Java Package, Java Interface for a Maven module), in that order, filtered by the same rules.
4. No duplicates, and at most **15 entries total including Folder**.
5. A separator, then `Other...`, which opens the full New File chooser.

Each template entry shows its icon and opens that template's New File page on the clicked folder
(the page sequence then collects name/location/options and creates on Finish); nothing is created
directly by the New menu. `Other...` opens the chooser. Applicability comes from the registered
template metadata and `NewFilePageProvider.appliesTo`, so a template can be offered under Java
sources, under resources (for example FXML), or anywhere its provider allows. The chooser still
lists all templates. An unregistered template id in recents/privileged lists is skipped. This is
a tree/menu integration built on `api.actions` 2.11 and `api.templates`/`api.wizard`, not a change
to command registration or `ShellMenuBar`.

## 17.9 Toolbar behavior and persistence

`ShellToolBars` builds from global `NbFx/Toolbars`:

1. read direct folders accepted by `profile.includeToolBar(id)`;
2. sort by position then folder name;
3. read direct refs with `readForProfile`;
4. apply `profile.includeToolBarItem(toolbarId, actionId)`;
5. resolve through `context.command` and omit missing commands;
6. omit a bar with no buttons;
7. add a leading drag-handle `Label` only when `profile.movableToolBars()` is true.

The containing `ToolBar`—not each Button—receives `id = folder.getName()` and accessible text from the
folder's `displayName` (falling back to the folder name). The builder does not assign an explicit id or
accessible text to each action Button.

A toolbar button:

- is a `ToggleButton` when the command's `selectedProperty()` is non-null, otherwise a plain `Button`;
- has style class `toolbar-button` and `focusTraversable = false`;
- uses a 24px icon when available, otherwise command text;
- binds disabled state and runs the command;
- for toggles, initializes/shows pressed from the observable, follows observable changes via a weak
  listener held by the button, and resets pressed state from the command's current value after firing
  so a refused toggle does not stay flipped;
- has a tooltip containing command text and accelerator display text when present.

Toolbar builders do not apply action-ref MIME/language/context filters, display-name/icon overrides,
separators or presentation hints. There are no hardcoded fallback toolbars.

`ToolBarContainer` arranges bars in rows, supports drag reordering/new rows, tracks visibility and
serializes:

```text
arrangement: "file,clipboard;edit"
hidden ids: "debug,history"
```

Layout and narrow-window behavior:

- Bars are packed left-to-right within rows and rows top-to-bottom. A hidden bar takes zero width/height
  and is unmanaged; its user-chosen visibility is preserved across layout/room changes.
- When a visible bar would pass the row's right edge, it is given the remaining width (down to zero) so
  it never extends past the window. If the remaining width is at least the bar's `minWidth(-1)` (room
  for its content and overflow button), the bar keeps its full/partial width, its out-of-room items are
  accessible through the `ToolBar`'s overflow menu button at its end, and it stays enabled.
- If there is no room for even that minimum (zero width or less than `minWidth(-1)`), the bar and every
  following bar in that row get zero width, a `Rectangle` clip, and `disabled=true` so they are neither
  drawn nor reachable by mouse/keyboard (`setRoom`: no clip when in sight, clipped+disabled otherwise).
  This state is not persisted and does not change `visible` or hidden-toolbar ids.
- The first bar in a row before the overflow point keeps its whole width; layout is recomputed on
  resize without moving bars past the right edge. During a drag preview, resting/dragged bars are given
  room again for the prospective drop layout.
- Hiding/showing callbacks (`setOnVisibilityChanged`, `setOnArrangementChanged`) still fire for actual
  user visibility/arrangement changes; room clipping/disablement itself does not invoke them.

`AppState.initToolbars` restores arrangement and hidden ids, then tracks changes into the persisted
snapshot. A stored arrangement must reference every current toolbar exactly once; otherwise it is
rejected and the current arrangement remains. Reset makes all bars visible in their original order on
one row. `ViewMenuFactory` adds toolbar check items and a reset action to the View menu by looking up
the shared `ToolBarContainer` from the shell context.

The default/custom declarative frame paths share this container and persistence. A custom frame can
look it up but is not required to display it.

## 17.10 Generic shell-region Buttons

For every non-DOCK region, direct `.ref` children of `NbFx/ShellRegions/<region-id>` are rendered as
generic `Button`s by `DefaultShellRegionHost`. The wrapper is a `VBox` for ordinary regions (vertical
layout), but an `OVERLAY` region uses a `StackPane` (layered layout):

- full `readForContext` filtering is used, with the selected profile id merged into the lookup;
- `ShellContext.command` resolves the command, then `forContext` creates the surface view;
- button text is ref display name when nonblank, otherwise command text;
- icon comes from command/provider at 16px;
- disabled state binds to the scoped command;
- it is always a plain `Button`; `selectedProperty()` does not turn it into a toggle/check control in this host;
- noncanonical scoped views are disposed on update/dispose;
- missing commands and per-ref `RuntimeException`s are isolated;
- renderer output, contribution nodes and Buttons are ordered by position (renderer first).

This is the baseline “brand bar”/“ribbon” action surface: useful, but not a dedicated brand or ribbon
renderer. Nested folders beneath a shell region are not traversed.

## 17.11 Status actions versus status elements

The default STATUS region renderer creates a `StatusBar` from `StatusElementRegistry`, not from action
refs. Status elements are a separate contribution model with `init`, `getNode` and `dispose`; details
are in [chapter 18](18-branding-theming-status-and-overlays.md).

Direct action refs under `ShellRegions/nbfx:status` still become generic Buttons in the region wrapper,
alongside the rendered `StatusBar`. There is no baseline action-aware status renderer and no
`StatusScope`/area/group/content targeting.

## 17.12 Ribbon and brand limitations

**Target only:** dedicated ribbon hierarchy, ribbon tabs/groups/commands and a brand renderer.

What exists:

- `ShellRegionId.RIBBON`, `ShellRegionKind.RIBBON` and `ShellRegionRenderer` SPI;
- product-declared RIBBON/BRAND regions;
- direct `ShellContribution` nodes;
- direct action refs rendered as generic Buttons;
- arbitrary product-owned JavaFX layout inside a custom frame.

What does not exist:

- a neutral RIBBON declaration;
- a runtime RIBBON or BRAND renderer;
- recursive rendering of `ShellRegions/nbfx:ribbon/Home/Clipboard`;
- conversion of action refs into ribbon controls;
- a public hook that adds another renderer to the application-created runtime host.

The acceptance test that reads one ref from a nested ribbon folder proves reader/registry reuse, not a
working ribbon UI. Author nested ribbon metadata only with that limitation in mind.

## 17.13 Detached-window legacy path

**Legacy, profile-aware.** Floating windows do not construct declarative profile-driven frames.
`NbfxTabPane` creates a `BorderPane` containing the detached pane and asks `WindowEnvironment` for
optional top bars. The first nonnull `DetachedBarsProvider` wins; deprecated
`WindowEnvironmentContribution` is the fallback. The manager resolves the window's effective profile
once before show and passes it through `createDetachedBars`; `DefaultWindowEnvironment` publishes it as
the exclusive per-window `ShellChromeProfile` in `DetachedBarsContext.services`.

The IDE's `DetachedBars`:

- reads the selected effective profile from the context instead of always using `main`; when the
  context has no `ShellChromeProfile`, it falls back to `ShellChromeProfile.ALL` (id `"all"`);
- wraps it in `DetachedChromeProfile`, whose `id()` is the selected profile id and whose predicates
  intersect that profile with the legacy reduced File/Edit/View/Window/Help menus and
  file/clipboard/edit toolbars (`movableToolBars=false`, `useSystemMenuBar` delegates to selected);
- because the selected id is passed to `ActionLayerReader.readForProfile`, refs restricted to
  `floating-editor` or a product floating profile can match; with id `"all"`, the `"all"` wildcard
  includes refs restricted to *any* profile (the legacy menu/toolbar reduction still applies through
  `DetachedChromeProfile`'s predicates);
- builds `ShellMenuBar` and `ShellToolBars` with generic builders, so check menu items/toggle buttons
  for commands with `selectedProperty()` work in the detached chrome too;
- uses `IdeShellCommandResolver` bound to that window's selected document;
- collects window-scoped commands in `DetachedBarsContext.scopedCommands`;
- mirrors main toolbar visibility and disables drag handles;
- implements `DisposableChrome` to unbind visibility and dispose dynamic menus.

On a closing detached stage, the shell disposes collected scoped commands and calls
`DisposableChrome.dispose()`. There is no default detached StatusBar in this path, and custom windows
have no detached bars path. A full per-window declarative `ShellFrame`/region host is still target-only.

The main IDE resolver also honors layer ownership before provider-scoped variants, follows the main
pane's active document, and can dispatch Cut/Copy/Paste/Undo/Redo/Find to file or editor commands based
on navigator focus. The application closes its resolver; detached windows own their supplied command
sink.

## 17.14 Ownership and disposal matrix

| Resource | Owner | Release rule |
|---|---|---|
| Canonical layer/provider command | `ActionRegistry` | Not disposed by menu/toolbar/region removal. Registry has no public close in the baseline. |
| `ShellCommandResolver` and resolver-created main scoped commands | `ShellApplication` | Resolver closed once after frame/host cleanup; also on failed frame startup. |
| `ContextSensitiveCommand` global listeners | Canonical command | `Command.dispose()` by its owner. |
| `Command.forContext` view | Surface/build | Dispose when surface closes; host and `LayerMenuBuilder.Build` do this automatically. |
| Live `Command.forContext` view | Calling surface | Dispose when the surface closes; canonical commands are never disposed. |
| Toolbar customization model | `ToolBarItems` / `AppState` | Hold/release transaction on dialog cancel; arrangement, hidden, item, own-bar and small-icon state are persisted separately. See [chapter 32](32-toolbar-customization.md). |
| Detached-window scoped commands | Detached stage via command sink | Disposed on closing stage, including redock cleanup. |
| `DynamicMenu` section | `ShellMenuBar` | Disposed with the bar; factory itself is a service. The built-in open-window list unsubscribes its `ActiveWindowContext` and stage-title listeners on `dispose()`. |
| Toolbar arrangement/visibility snapshot | `AppState` | Saved on shell stop/shutdown hook; callbacks update its volatile snapshot; room clipping/disablement is transient and not persisted. |
| Generic region Button | Region host wrapper | Removed with wrapper; scoped command view separately disposed. |
| Toggle listener (menu/check/toolbar button) | Control properties (strong) + observable (weak) | Follows `Command.selectedProperty()`; after fire, control state resets from command's current value. |

`LayerMenuBuilder.Build` is `AutoCloseable`: closing it disposes each distinct noncanonical command view
once by identity. Canonical commands are never disposed. A failed owned build closes already-created
views before rethrowing.

## 17.15 Examples

### One command, several placements

```java
package org.example.product.actions;

import org.netbeans.api.nbfx.actions.ActionReference;
import org.netbeans.api.nbfx.actions.ActionReferences;
import org.netbeans.api.nbfx.actions.ActionRegistration;
import org.netbeans.api.nbfx.actions.RunnableCommand;
import org.openide.util.NbBundle;

@ActionRegistration(id = "product.save", displayName = "#Save",
        iconName = "save.png", accelerator = "Shortcut+S", position = 10)
public final class ProductSaveCommand extends RunnableCommand {

    public ProductSaveCommand() {
        super("product.save", NbBundle.getMessage(ProductSaveCommand.class, "Save"),
                new javafx.scene.input.KeyCombination(
                        javafx.scene.input.KeyCode.S,
                        javafx.scene.input.KeyCombination.SHORTCUT_DOWN),
                () -> {
                    // Product save behavior. Runs only while enabled.
                });
    }
}

@ActionReferences({
    @ActionReference(id = "product.save", path = "Menus/File", position = 10),
    @ActionReference(id = "product.save", path = "Toolbars/main", position = 10),
    @ActionReference(id = "product.save", path = "ShellRegions/nbfx:brand",
            position = 20, profiles = {"main"})
})
public final class ProductSavePlacements {
}
```

The command id must match `Command.getId()`. To get an icon at runtime, override `getIcon()` or supply
a `ShellIconProvider`; the annotation's `iconName` alone is not consumed by these renderers.

### Owned context menu build

```java
ActionRegistry registry = context.lookup().lookup(ActionRegistry.class);
LayerMenuBuilder builder = new LayerMenuBuilder(registry);
Lookup surfaceContext = new ProxyLookup(
        Lookups.singleton(new ActionContextMetadata(
                "editor", "text/x-java", "java", context.profile().id())),
        context.lookup());

try (LayerMenuBuilder.Build build = builder.buildOwned("Menus/File", surfaceContext)) {
    menu.getItems().setAll(build.items());
}
```

Call this on the JavaFX Application Thread. Keep the menu detached/no longer in use before closing the
build, because closing disposes the command views that its items observe.

### Dynamic section factory

```java
@ServiceProvider(service = DynamicMenu.Factory.class)
@DynamicMenuRegistration(path = "Menus/View", id = "product-recent",
        position = 20, separatorBefore = true)
public final class ProductRecentFactory implements DynamicMenu.Factory {

    @Override
    public DynamicMenu create(Lookup context) {
        javafx.collections.ObservableList<javafx.scene.control.MenuItem> items =
                javafx.collections.FXCollections.observableArrayList();
        // Populate and observe product state here.
        return new DynamicMenu() {
            @Override public javafx.collections.ObservableList<javafx.scene.control.MenuItem> items() {
                return items;
            }
            @Override public void dispose() {
                // Remove product listeners.
            }
        };
    }
}
```

The parent menu must exist under `NbFx/Menus`; dynamic registration supplies a section of that menu,
not a new menu root.

## 17.16 Errors, isolation and threading

| Condition | Result |
|---|---|
| Invalid registration/ref annotation values or duplicate registration ids in one compilation | Compilation error from the annotation processor. |
| Malformed `.ref` attribute/token/hint | Logged and skipped by `ActionLayerReader`. |
| Missing command | Entry omitted; `LayerMenuBuilder` logs a warning, shell-region host skips silently. |
| Resolver throws | Propagates to its caller; generic region host catches per ref, menu/toolbar construction can fail. |
| `forContext` returns null | Registry resolve yields empty; shell-region host logs/isolates the ref. |
| Scoped view creation throws | Host disposes any owned view; owned menu build rolls back created views and rethrows. |
| Layer action id differs from `Command.getId()` | Logged, command disposed, entry ignored. |
| Wrong layer implementation type or constructor failure | Logged/skipped by `LayerInstances`. |
| Provider/layer duplicate id | Layer command overrides provider command. |
| Invalid nonblank `readForProfile` query | `IllegalArgumentException`; `"all"` is valid and matches all profiles. |
| Invalid/missing `ShellMenuBar` toggle observable | Non-null `selectedProperty` creates check/toggle control; command is responsible for stable observable and FX-thread updates. |
| `ContextSensitiveCommand` scoped creation listener failure | Already-added listeners rolled back before rethrow; base command disposable separately. |
| `ToolBar` with no room in its row | Given zero width, rectangular clip, and disabled state; not shown/reachable until room returns; user visibility preserved. |
| JavaFX control/node creation or command execution off FX thread | Contract violation; callers must use the FX thread. |

Metadata reads do not require the JavaFX toolkit. Menu/toolbar/status/region node creation, icon
creation, `DynamicMenu` list-to-control updates and command execution belong on the JavaFX Application
Thread. Do not perform blocking I/O there.

## 17.17 Current versus target

| Target reference | Baseline |
|---|---|
| Register once, reference from menu/toolbar/ribbon/brand/context/palette/keyboard map | **Partial.** Registration/ref reuse works; palette/keyboard-map placement and ribbon/brand renderers are not implemented. |
| `ActionRegistry.resolve(id, Lookup)` | **Implemented.** |
| `Command.selectedProperty` toggles | **Implemented** as `CheckMenuItem` in `ShellMenuBar`/`LayerMenuBuilder` and `ToggleButton` in `ShellToolBars`; state resets from command after firing; generic region buttons remain plain. |
| `ContextSensitiveCommand` scoped explicit-context execution | **Implemented** via protected `run(ActionContext)`. |
| Layer commands override provider fallback | **Implemented.** |
| Context/MIME/language/profile filters | **Implemented** in `readForContext`; menu/toolbar builders intentionally use profile-only reads; `"all"` is a wildcard profile query for action refs as well as region/contribution registries. |
| Context-aware `buildOwned` with scoped disposal | **Implemented.** |
| Icon/display/presentation overrides on every surface | **Partial.** Metadata is retained, but consumption varies and icon overrides are not resolved. |
| Built-in pane/window commands | **Implemented.** Maximize/Minimize/Restore(Alt+U)/Next/Previous(showing-only)/Hide(no shortcut, 300 sep)/Close(310)/Close Other(320) are registered with labels, shortcuts, enablement and Window-menu positions; editor line/toggle ActionIds are placed in Edit. |
| File/folder context menus and New menu | **Implemented.** `FileContextMenuContributor.itemsFor`, `itemsForFolders`, and `itemsToCreateIn` (2.11) feed the shared navigator menu; trees place New first and remain free of template/wizard dependencies. |
| Window list menu and toolbar overflow/room clipping | **Implemented.** `WindowListMenuFactory` at Window position 8; `ToolBarContainer` allocates overflow to the first overflowing bar and clips/disables bars with no room. |
| Dedicated ribbon/brand renderers | **Target only.** |
| MAIN/FLOATING/CUSTOM declarative chrome | **Partial.** MAIN uses the selected profile; floating bars use the selected effective profile intersected with the IDE reduced surface (missing profile falls back to `ALL`/`"all"` wildcard); custom windows have no bars/`ShellFrame`. Detached IDE bars remain **Legacy**. |

## 17.18 Sources and tests

### Implementation

- [`Command`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/Command.java)
- [`AbstractCommand`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/AbstractCommand.java)
- [`RunnableCommand`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/RunnableCommand.java)
- [`ContextSensitiveCommand`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ContextSensitiveCommand.java)
- [`ActionRegistry`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionRegistry.java)
- [`FileContextMenuContributor`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/FileContextMenuContributor.java)
- [`NavigatorContextMenuFactory`](../../../nbfx-java/nbfx.java.navigation/src/org/netbeans/modules/nbfx/java/navigation/NavigatorContextMenuFactory.java)
- [`NavigatorHosts`](../../../nbfx-java/nbfx.java.navigation/src/org/netbeans/modules/nbfx/java/navigation/NavigatorHosts.java)
- [`NewFileMenuContributor`](../../../nbfx-ide/nbfx.project/src/org/netbeans/modules/nbfx/project/NewFileMenuContributor.java)
- [`NewFileMenu`](../../../nbfx-ide/nbfx.project/src/org/netbeans/modules/nbfx/project/NewFileMenu.java)
- [`ActionRegistryImpl`](../../../nbfx-platform/nbfx.platform.actions/src/org/netbeans/modules/nbfx/platform/actions/ActionRegistryImpl.java)
- [`ToolBarItems`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ToolBarItems.java)
- [`ToolBarCustomizer`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ToolBarCustomizer.java)
- [`ToolBarMenu`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ToolBarMenu.java)
- [`ToolBarEdit`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ToolBarEdit.java)
- [`ActionRegistrationProcessor`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/modules/nbfx/api/actions/processors/ActionRegistrationProcessor.java)
- [`ActionRef`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionRef.java)
- [`ActionReference`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionReference.java)
- [`ActionLayerReader`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionLayerReader.java)
- [`ActionContextMetadata`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionContextMetadata.java)
- [`LayerMenuBuilder`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/LayerMenuBuilder.java)
- [`ShellCommandResolver`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellCommandResolver.java)
- [`ShellIconProvider`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellIconProvider.java)
- [`ShellMenuBar`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellMenuBar.java)
- [`ShellToolBars`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBars.java)
- [`ToolBarContainer`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ToolBarContainer.java)
- [`ViewMenuFactory`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ViewMenuFactory.java)
- [`DefaultShellRegionHost`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHost.java)
- [`ShellCommandsProvider`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProvider.java)
- [`ActionIds`](../../../nbfx-platform/nbfx.api.actions/src/org/netbeans/api/nbfx/actions/ActionIds.java)
- [`Menus`](../../../nbfx-platform/nbfx.platform.menus/src/org/netbeans/modules/nbfx/platform/menus/Menus.java)
- [`WindowListMenuFactory`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowListMenuFactory.java)
- [`ActiveWindowContext`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ActiveWindowContext.java)
- [`WindowChromeProfiles`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeProfiles.java)
- [`DetachedChromeProfile`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/DetachedChromeProfile.java)
- [`DetachedBars`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/DetachedBars.java)
- [`DynamicMenu`](../../../nbfx-platform/nbfx.api.views/src/org/netbeans/api/nbfx/views/DynamicMenu.java)
- [`IdeShellCommandResolver`](../../../nbfx-ide/nbfx.ide.workbench/src/org/netbeans/modules/nbfx/ide/workbench/IdeShellCommandResolver.java)
- [`NbfxTabPane`](../../../nbfx-platform/nbfx.platform.shell/src/org/netbeans/modules/nbfx/platform/shell/NbfxTabPane.java)
- [`ShellChromeProfile`](../../../nbfx-platform/nbfx.api.shell/src/org/netbeans/api/nbfx/shell/ShellChromeProfile.java) — `ALL.id()` is `"all"`.
- [`EditorCommandsProvider`](../../../nbfx-ide/nbfx.editor.actions/src/org/netbeans/modules/nbfx/editor/actions/EditorCommandsProvider.java), [`ToggleSearchHighlightCommand`](../../../nbfx-ide/nbfx.editor.actions/src/org/netbeans/modules/nbfx/editor/actions/ToggleSearchHighlightCommand.java) — editor line/toggle command ids and scoped variants.

### Tests

- [`ActionRegistrationProcessorTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/ActionRegistrationProcessorTest.java)
- [`ActionLayerReaderTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/ActionLayerReaderTest.java) — ordering, context/profile filters, `"all"` wildcard, malformed queries/attributes.
- [`LayerMenuBuilderTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/LayerMenuBuilderTest.java) — toggle command becomes `CheckMenuItem`, follows observable, resets from command; owned scoped disposal.
- [`ContextSensitiveCommandTest`](../../../nbfx-platform/nbfx.api.actions/test/unit/src/org/netbeans/api/nbfx/actions/ContextSensitiveCommandTest.java) — observed context refresh, scoped view runs with explicit `ActionContext`, constructor listener rollback.
- [`ActionRegistryImplTest`](../../../nbfx-platform/nbfx.platform.actions/test/unit/src/org/netbeans/modules/nbfx/platform/actions/ActionRegistryImplTest.java)
- [`NavigatorCreateItemsTest`](../../../nbfx-java/nbfx.java.navigation/test/unit/src/org/netbeans/modules/nbfx/java/navigation/NavigatorCreateItemsTest.java) — New/create items placement on Projects and Files tree nodes, parent-folder use for files, exclusion of grouping nodes, and contributor lookup.
- [`NewFileMenuTest`](../../../nbfx-ide/nbfx.project/test/unit/src/org/netbeans/modules/nbfx/project/NewFileMenuTest.java) — Folder, recents, privileged-template deduplication/filtering/limit, lazy menu population, icons, and template/Other actions.
- [`ActionSurfaceAcceptanceTest`](../../../nbfx-platform/nbfx.platform.actions/test/unit/src/org/netbeans/modules/nbfx/platform/actions/ActionSurfaceAcceptanceTest.java)
- [`ShellMenuBarTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellMenuBarTest.java) — dynamic sections, submenus, profile filtering, open-window list registration (position 8/separator), configure-window registration.
- [`ShellToolBarsTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellToolBarsTest.java) — profile filtering, overflow menu in narrow window, toggle `ToggleButton` follows/reset from command, no-room bar clipped/disabled and visibility preserved.
- [`ShellCommandsProviderTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/ShellCommandsProviderTest.java) — pane/window command shortcuts (Hide none, Restore Alt+U, Close Shift+F4), Close Other enablement, showing-only cycling, open-window list read-only, no shared accelerators.
- [`MenusTest`](../../../nbfx-platform/nbfx.platform.menus/test/unit/src/org/netbeans/modules/nbfx/platform/menus/MenusTest.java) — editor line/toggle Edit-menu placements and separator.
- [`LineCommandsTest`](../../../nbfx-ide/nbfx.editor.actions/test/unit/src/org/netbeans/modules/nbfx/editor/actions/LineCommandsTest.java) — line command ids/actions, highlight `selectedProperty`, scoped editor command variants.
- [`WindowChromeRuntimeTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/WindowChromeRuntimeTest.java) — effective profile passed to detached bars and retained across undo/redo.
- [`DefaultShellRegionHostTest`](../../../nbfx-platform/nbfx.platform.shell/test/unit/src/org/netbeans/modules/nbfx/platform/shell/DefaultShellRegionHostTest.java)
- [`DetachedBarsTest`](../../../nbfx-ide/nbfx.ide.workbench/test/unit/src/org/netbeans/modules/nbfx/ide/workbench/DetachedBarsTest.java) — selected detached profile id/intersection, static action-reference profile filtering, reduced legacy surface, toolbar visibility mirroring.
- [`ShellProfileApiTest`](../../../nbfx-platform/nbfx.api.shell/test/unit/src/org/netbeans/api/nbfx/shell/ShellProfileApiTest.java) — `ShellChromeProfile.ALL.id()` is `"all"`; `WindowOptions.builder` parity.

Continue with [chapter 18 — branding, theming, status, and overlays](18-branding-theming-status-and-overlays.md).
