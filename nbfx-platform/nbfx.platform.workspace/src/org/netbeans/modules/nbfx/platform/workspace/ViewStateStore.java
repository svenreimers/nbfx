/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.platform.workspace;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.netbeans.api.nbfx.shell.AreaState;
import org.netbeans.api.nbfx.shell.SessionState;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.api.nbfx.shell.WindowKind;
import org.netbeans.api.nbfx.shell.WindowState;
import org.netbeans.api.nbfx.shell.WindowSystem;
import org.openide.util.NbPreferences;

/**
 * Persistence of the window state - the nbfx analogue of the NetBeans {@code Windows2Local} folder.
 *
 * <p>NetBeans keeps the window-system configuration in two places and merges them: the <b>module
 * layer</b> ({@code Windows2/...} {@code *.wsmode} / {@code *.wswmgr} files generated from the build)
 * holds the defaults, and the <b>local folder</b> ({@code config/Windows2Local}) holds what the user
 * changed; on load the local (persisted) state overrides the module state, and stale modes/components
 * whose declaring module disappeared are pruned ({@code WindowManagerParser.acceptMode}...). This
 * store is the local folder for nbfx, overlaid on the layer-derived defaults computed by
 * {@link WindowSystem} from the view registrations.
 *
 * <p>The state is kept under the {@code org/netbeans/modules/nbfx/window} preferences node. Schema 2
 * stores a {@link SessionState} under the {@code session/windows/<hashed id>} child nodes, with each
 * window's own areas, view order, active view, geometry, profile, payloads and safe options
 * (visibility, title, decoration, close policy, resizability, remembered bounds). The pre-session
 * single-window layout is still written as a main-window backup and is migrated once on read, so
 * older builds can still read the file and one-time migration keeps the backup.
 *
 * <p>Writing replaces the previous snapshot wholesale; {@link #save(WindowState)} and
 * {@link #saveSession(SessionState)} are idempotent and safe to call repeatedly. The completion
 * marker is removed first and the schema is written last, so an interrupted write is read as
 * incomplete instead of hiding the backup. Unreadable state never fails: unreadable windows are
 * skipped, a missing active id falls back deterministically to the main window (then the first
 * window), an unknown future schema is read through the backup without being rewritten, and a
 * corrupt or incomplete session falls back to the legacy single-window state or the layer defaults.
 *
 * @since 1.0
 */
public final class ViewStateStore {

    private static final Logger LOG = Logger.getLogger(ViewStateStore.class.getName());

    /** The preferences path of this store; nothing collides with the session store of nbfx.ui. */
    static final String PREFERENCES_PATH = "org/netbeans/modules/nbfx/window"; // NOI18N

    /** Written marker so {@link #load()} can distinguish "no state yet" from an empty snapshot. */
    private static final String KEY_SCHEMA = "schema"; // NOI18N
    private static final String SCHEMA_LEGACY = "1"; // NOI18N
    private static final String SCHEMA_SESSION = "2"; // NOI18N

    private static final String KEY_X = "x"; // NOI18N
    private static final String KEY_Y = "y"; // NOI18N
    private static final String KEY_WIDTH = "width"; // NOI18N
    private static final String KEY_HEIGHT = "height"; // NOI18N
    private static final String KEY_MAXIMIZED = "maximized"; // NOI18N
    private static final String KEY_PROFILE = "profile"; // NOI18N

    private static final String KEY_ORDER = "order"; // NOI18N
    private static final String KEY_ACTIVE = "active"; // NOI18N
    private static final String KEY_DETACHED = "detached"; // NOI18N

    private static final String NODE_AREAS = "areas"; // NOI18N
    private static final String NODE_VIEWS = "views"; // NOI18N

    private static final String NODE_SESSION = "session"; // NOI18N
    private static final String NODE_SESSION_WINDOWS = "windows"; // NOI18N
    private static final String KEY_SESSION_ACTIVE = "session.active"; // NOI18N
    private static final String KEY_SESSION_COMPLETE = "session.complete"; // NOI18N
    private static final String KEY_ID = "id"; // NOI18N
    private static final String KEY_KIND = "kind"; // NOI18N
    private static final String KEY_VISIBLE = "visible"; // NOI18N
    private static final String KEY_TITLE = "title"; // NOI18N
    private static final String KEY_DECORATION = "decoration"; // NOI18N
    private static final String KEY_CLOSE_POLICY = "closePolicy"; // NOI18N
    private static final String KEY_RESIZABLE = "resizable"; // NOI18N
    private static final String KEY_REMEMBER_BOUNDS = "rememberBounds"; // NOI18N

    /** The order list delimiter inside the single {@link #KEY_ORDER} preference value. */
    private static final String ORDER_SEPARATOR = ","; // NOI18N

    private final Preferences prefs;

    /** A store using the default {@value #PREFERENCES_PATH} preferences node. */
    public ViewStateStore() {
        this(NbPreferences.root().node(PREFERENCES_PATH));
    }

    /**
     * A store over the given preferences node.
     *
     * @param prefs the node to persist into
     */
    public ViewStateStore(Preferences prefs) {
        this.prefs = prefs;
    }

    /** Whether any state has been persisted yet. */
    public boolean hasState() {
        return prefs.get(KEY_SCHEMA, null) != null;
    }

    /** Loads only the persisted chrome-profile id, without restoring areas or view payloads. */
    public Optional<String> loadProfileId() {
        if (!hasState()) {
            return Optional.empty();
        }
        if (SCHEMA_SESSION.equals(prefs.get(KEY_SCHEMA, null))
                && prefs.getBoolean(KEY_SESSION_COMPLETE, false)) {
            Preferences mainNode = mainWindowNode();
            if (mainNode != null) {
                return Optional.ofNullable(sanitizeProfile(mainNode.get(KEY_PROFILE, null)));
            }
            // A corrupt session falls through to the retained legacy backup.
        }
        return Optional.ofNullable(sanitizeProfile(prefs.get(KEY_PROFILE, null)));
    }

    /**
     * Loads the persisted main-window snapshot, if any. A corrupt or partial snapshot never fails:
     * unreadable parts simply fall back to their defaults (NetBeans falls back to the module's
     * original file when a {@code Windows2Local} setting is broken).
     *
     * @return the persisted main-window snapshot, or empty when nothing has been saved yet
     */
    public Optional<WindowState> load() {
        return loadSession().flatMap(SessionState::main).map(SessionWindowState::state);
    }

    /**
     * Loads the persisted all-window session. A legacy single-window snapshot is read once, wrapped
     * as the canonical main entry and written back in the versioned form while its legacy backup is
     * retained.
     *
     * @return the session, or empty when nothing has been saved yet
     */
    public Optional<SessionState> loadSession() {
        if (!hasState()) {
            return Optional.empty();
        }
        String schema = prefs.get(KEY_SCHEMA, null);
        if (SCHEMA_SESSION.equals(schema)) {
            Optional<SessionState> session = readSession();
            if (session.isPresent()) {
                return session;
            }
            LOG.warning("Ignoring unreadable session state; falling back to the legacy backup");
        } else if (!SCHEMA_LEGACY.equals(schema)) {
            // Never rewrite a schema this build does not understand: preserve newer data and use
            // the retained legacy backup only for this read.
            LOG.warning("Ignoring unsupported window-state schema '" + schema + "'; preserving it");
            return hasLegacyState()
                    ? Optional.of(SessionState.of(readWindowState(prefs)))
                    : Optional.empty();
        }
        if (!hasLegacyState()) {
            return Optional.empty();
        }
        SessionState migrated = SessionState.of(readWindowState(prefs));
        try {
            saveSession(migrated);
        } catch (RuntimeException ex) {
            LOG.warning("Unable to rewrite the legacy window state in the session format: "
                    + ex.getMessage());
        }
        return Optional.of(migrated);
    }

    /**
     * Overwrites the persisted snapshot with the given main-window state. The state is stored as the
     * canonical main entry of a session and retained as the legacy single-window backup.
     *
     * @param state the main-window snapshot
     */
    public void save(WindowState state) {
        saveSession(SessionState.of(state));
    }

    /**
     * Overwrites the persisted snapshot with the given all-window session.
     *
     * @param session the session snapshot
     */
    public void saveSession(SessionState session) {
        Objects.requireNonNull(session, "session");
        String currentSchema = prefs.get(KEY_SCHEMA, null);
        if (currentSchema != null && !SCHEMA_LEGACY.equals(currentSchema)
                && !SCHEMA_SESSION.equals(currentSchema)) {
            LOG.warning("Refusing to overwrite unsupported window-state schema '" + currentSchema + "'");
            return;
        }
        if (!session.windows().isEmpty() && session.main().isEmpty()) {
            throw new IllegalArgumentException("A session with windows must contain the main window");
        }
        // Invalidate completion first so a crash leaves an unreadable session rather than a
        // partial one, then write windows, backup, completion marker and finally the schema.
        prefs.remove(KEY_SESSION_COMPLETE);
        Preferences windowsNode = prefs.node(NODE_SESSION).node(NODE_SESSION_WINDOWS);
        try {
            for (String stale : windowsNode.childrenNames()) {
                windowsNode.node(stale).removeNode();
            }
        } catch (BackingStoreException ex) {
            // Best effort: leftover window nodes are pruned by the next complete write.
        }
        List<SessionWindowState> ordered = session.windows().stream()
                .sorted(Comparator.comparing(window -> window.id().value()))
                .toList();
        for (SessionWindowState window : ordered) {
            Preferences windowNode = windowsNode.node(nodeName(window.id()));
            try {
                windowNode.put(KEY_ID, window.id().value());
                windowNode.put(KEY_KIND, window.kind().name());
                writeSessionWindow(windowNode, window);
            } catch (RuntimeException ex) {
                LOG.warning("Skipping unwritable persisted window " + window.id() + ": "
                        + ex.getMessage());
                try {
                    windowNode.removeNode();
                } catch (BackingStoreException ignored) {
                    // Best effort: the next complete write replaces the session.
                }
            }
        }
        if (session.main().isPresent()) {
            writeWindowState(prefs, session.main().orElseThrow().state());
        } else {
            clearLegacyState();
        }
        if (session.activeWindowId() != null) {
            prefs.put(KEY_SESSION_ACTIVE, session.activeWindowId().value());
        } else {
            prefs.remove(KEY_SESSION_ACTIVE);
        }
        prefs.putBoolean(KEY_SESSION_COMPLETE, true);
        prefs.put(KEY_SCHEMA, SCHEMA_SESSION);
    }

    private void clearLegacyState() {
        try {
            prefs.node(NODE_AREAS).removeNode();
            prefs.node(NODE_VIEWS).removeNode();
            prefs.remove(KEY_X);
            prefs.remove(KEY_Y);
            prefs.remove(KEY_WIDTH);
            prefs.remove(KEY_HEIGHT);
            prefs.remove(KEY_MAXIMIZED);
            prefs.remove(KEY_PROFILE);
        } catch (BackingStoreException ex) {
            // Best effort.
        }
    }

    /** Drops all persisted state, so the next {@link WindowSystem#load()} rebuilds the layer defaults. */
    public void clear() {
        try {
            prefs.node(NODE_AREAS).removeNode();
            prefs.node(NODE_VIEWS).removeNode();
            prefs.node(NODE_SESSION).removeNode();
            prefs.remove(KEY_X);
            prefs.remove(KEY_Y);
            prefs.remove(KEY_WIDTH);
            prefs.remove(KEY_HEIGHT);
            prefs.remove(KEY_MAXIMIZED);
            prefs.remove(KEY_PROFILE);
            prefs.remove(KEY_SESSION_ACTIVE);
            prefs.remove(KEY_SESSION_COMPLETE);
            prefs.remove(KEY_SCHEMA);
        } catch (BackingStoreException ex) {
            // Best effort.
        }
    }

    private boolean hasLegacyState() {
        try {
            return prefs.get(KEY_X, null) != null || prefs.get(KEY_PROFILE, null) != null
                    || prefs.nodeExists(NODE_AREAS);
        } catch (BackingStoreException ex) {
            return prefs.get(KEY_X, null) != null || prefs.get(KEY_PROFILE, null) != null;
        }
    }

    private Optional<SessionState> readSession() {
        if (!prefs.getBoolean(KEY_SESSION_COMPLETE, false)) {
            return Optional.empty();
        }
        if (!nodeExists(prefs, NODE_SESSION)
                || !nodeExists(prefs, NODE_SESSION + "/" + NODE_SESSION_WINDOWS)) {
            return Optional.empty();
        }
        Preferences windowsNode = prefs.node(NODE_SESSION).node(NODE_SESSION_WINDOWS);
        String[] children;
        try {
            children = windowsNode.childrenNames();
        } catch (BackingStoreException ex) {
            return Optional.empty();
        }
        java.util.Arrays.sort(children);
        List<SessionWindowState> windows = new ArrayList<>();
        Set<WindowId> ids = new HashSet<>();
        for (String child : children) {
            Preferences node = windowsNode.node(child);
            String idValue = node.get(KEY_ID, null);
            String kindValue = node.get(KEY_KIND, null);
            if (idValue == null || kindValue == null) {
                LOG.warning("Skipping incomplete persisted window entry '" + child + "'");
                continue;
            }
            WindowId id;
            WindowKind kind;
            try {
                id = WindowId.of(idValue);
                kind = WindowKind.valueOf(kindValue);
            } catch (IllegalArgumentException ex) {
                LOG.warning("Skipping invalid persisted window entry '" + child + "': "
                        + ex.getMessage());
                continue;
            }
            if (!ids.add(id)) {
                LOG.warning("Skipping duplicate persisted window id " + id);
                continue;
            }
            try {
                windows.add(readSessionWindow(id, kind, node));
            } catch (RuntimeException ex) {
                LOG.warning("Skipping unreadable persisted window " + id + ": " + ex.getMessage());
            }
        }
        windows.sort(Comparator.comparing(window -> window.id().value()));
        if (children.length > 0 && windows.stream()
                .noneMatch(window -> window.kind() == WindowKind.MAIN)) {
            LOG.warning("Ignoring persisted session without a main window");
            return Optional.empty();
        }
        WindowId active = parseActive(windows);
        try {
            return Optional.of(new SessionState(active, windows));
        } catch (IllegalArgumentException ex) {
            LOG.warning("Ignoring invalid persisted session: " + ex.getMessage());
            return Optional.empty();
        }
    }

    private static boolean nodeExists(Preferences node, String name) {
        try {
            return node.nodeExists(name);
        } catch (BackingStoreException ex) {
            return false;
        }
    }

    private Preferences mainWindowNode() {
        String path = NODE_SESSION + "/" + NODE_SESSION_WINDOWS + "/"
                + nodeName(SessionWindowState.MAIN_ID);
        return nodeExists(prefs, path) ? prefs.node(path) : null;
    }

    private WindowId parseActive(List<SessionWindowState> windows) {
        Set<WindowId> ids = new HashSet<>();
        for (SessionWindowState window : windows) {
            ids.add(window.id());
        }
        String value = prefs.get(KEY_SESSION_ACTIVE, null);
        if (value != null) {
            try {
                WindowId active = WindowId.of(value);
                if (ids.contains(active)) {
                    return active;
                }
            } catch (IllegalArgumentException ex) {
                LOG.warning("Ignoring invalid persisted active window: " + ex.getMessage());
            }
        }
        return windows.stream().filter(window -> window.kind() == WindowKind.MAIN)
                .map(SessionWindowState::id).findFirst()
                .orElseGet(() -> ids.stream().sorted(Comparator.comparing(WindowId::value))
                        .findFirst().orElse(null));
    }

    private WindowState readWindowState(Preferences node) {
        List<AreaState> areas = new ArrayList<>();
        if (nodeExists(node, NODE_AREAS)) {
            Preferences areasNode = node.node(NODE_AREAS);
            try {
                for (String areaId : areasNode.childrenNames()) {
                    Preferences areaNode = areasNode.node(areaId);
                    List<String> viewIds = readOrder(areaNode);
                    String active = readActive(areaNode, viewIds);
                    boolean detached = areaNode.getBoolean(KEY_DETACHED, false);
                    double x = areaNode.getDouble(KEY_X, Double.NaN);
                    double y = areaNode.getDouble(KEY_Y, Double.NaN);
                    double width = areaNode.getDouble(KEY_WIDTH, Double.NaN);
                    double height = areaNode.getDouble(KEY_HEIGHT, Double.NaN);
                    areas.add(new AreaState(areaId, viewIds, active, x, y, width, height, detached));
                }
            } catch (BackingStoreException ex) {
                // Fall back to the defaults; nothing persisted can be read.
            }
        }
        Map<String, String> viewState = new LinkedHashMap<>();
        if (nodeExists(node, NODE_VIEWS)) {
            Preferences viewsNode = node.node(NODE_VIEWS);
            try {
                for (String viewId : viewsNode.keys()) {
                    viewState.put(viewId, viewsNode.get(viewId, ""));
                }
            } catch (BackingStoreException ex) {
                // Fall back to the defaults.
            }
        }
        double x = node.getDouble(KEY_X, Double.NaN);
        double y = node.getDouble(KEY_Y, Double.NaN);
        double width = node.getDouble(KEY_WIDTH, Double.NaN);
        double height = node.getDouble(KEY_HEIGHT, Double.NaN);
        boolean maximized = node.getBoolean(KEY_MAXIMIZED, false);
        String profileId = sanitizeProfile(node.get(KEY_PROFILE, null));
        return new WindowState(areas, x, y, width, height, maximized, viewState, profileId);
    }

    private String sanitizeProfile(String profileId) {
        // A missing or blank profile key is the pre-profile format; the restore then uses the
        // default profile selection rather than a recorded id.
        if (profileId == null || profileId.isBlank()) {
            return null;
        }
        try {
            // Reuse the public state validation without weakening the persisted schema.
            new WindowState(List.of(), Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    false, Map.of(), profileId);
        } catch (IllegalArgumentException ex) {
            LOG.warning("Ignoring invalid persisted shell profile id: " + ex.getMessage());
            return null;
        }
        return profileId;
    }

    private SessionWindowState readSessionWindow(WindowId id, WindowKind kind, Preferences node) {
        return new SessionWindowState(id, kind, readWindowState(node),
                readVisible(node), node.get(KEY_TITLE, null),
                parseEnum(WindowDecoration.class, node.get(KEY_DECORATION, null)),
                parseEnum(WindowClosePolicy.class, node.get(KEY_CLOSE_POLICY, null)),
                readTriState(node, KEY_RESIZABLE), readTriState(node, KEY_REMEMBER_BOUNDS));
    }

    private void writeSessionWindow(Preferences node, SessionWindowState window) {
        writeWindowState(node, window.state());
        node.putBoolean(KEY_VISIBLE, window.visible());
        putNullable(node, KEY_TITLE, sanitizeTitle(window.title()));
        putNullable(node, KEY_DECORATION,
                window.decoration() == null ? null : window.decoration().name());
        putNullable(node, KEY_CLOSE_POLICY,
                window.closePolicy() == null ? null : window.closePolicy().name());
        putTriState(node, KEY_RESIZABLE, window.resizable());
        putTriState(node, KEY_REMEMBER_BOUNDS, window.rememberBounds());
    }

    private static String sanitizeTitle(String title) {
        if (title == null) {
            return null;
        }
        String clean = title.replace("\u0000", "");
        return clean.length() > 1024 ? clean.substring(0, 1024) : clean;
    }

    private static void putNullable(Preferences node, String key, String value) {
        if (value == null) {
            node.remove(key);
        } else {
            node.put(key, value);
        }
    }

    private static void putTriState(Preferences node, String key, Boolean value) {
        if (value == null) {
            node.remove(key);
        } else {
            node.putBoolean(key, value);
        }
    }

    private static boolean readVisible(Preferences node) {
        Boolean visible = readTriState(node, KEY_VISIBLE);
        return visible == null || visible;
    }

    private static Boolean readTriState(Preferences node, String key) {
        String value = node.get(key, null);
        return "true".equals(value) ? Boolean.TRUE
                : "false".equals(value) ? Boolean.FALSE : null;
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            LOG.warning("Ignoring invalid persisted " + type.getSimpleName() + ": " + value);
            return null;
        }
    }

    private void writeWindowState(Preferences node, WindowState state) {
        node.putDouble(KEY_X, state.x());
        node.putDouble(KEY_Y, state.y());
        node.putDouble(KEY_WIDTH, state.width());
        node.putDouble(KEY_HEIGHT, state.height());
        node.putBoolean(KEY_MAXIMIZED, state.maximized());
        if (state.profileId() != null) {
            node.put(KEY_PROFILE, state.profileId());
        } else {
            node.remove(KEY_PROFILE);
        }
        Preferences areasNode = node.node(NODE_AREAS);
        Preferences viewsNode = node.node(NODE_VIEWS);
        try {
            for (String stale : areasNode.childrenNames()) {
                areasNode.node(stale).removeNode();
            }
            for (String stale : viewsNode.keys()) {
                viewsNode.remove(stale);
            }
        } catch (BackingStoreException ex) {
            // Best effort: leftover keys are harmless.
        }
        for (AreaState area : state.areas()) {
            Preferences areaNode = areasNode.node(area.areaId());
            areaNode.put(KEY_ORDER, encodeOrder(area.viewIds()));
            areaNode.putBoolean(KEY_DETACHED, area.detached());
            if (area.activeViewId() != null) {
                areaNode.put(KEY_ACTIVE, area.activeViewId());
            } else {
                areaNode.remove(KEY_ACTIVE);
            }
            if (area.detached()) {
                areaNode.putDouble(KEY_X, area.x());
                areaNode.putDouble(KEY_Y, area.y());
                areaNode.putDouble(KEY_WIDTH, area.width());
                areaNode.putDouble(KEY_HEIGHT, area.height());
            }
        }
        for (Map.Entry<String, String> entry : state.viewState().entrySet()) {
            viewsNode.put(entry.getKey(), entry.getValue());
        }
    }

    /** The stable child-node name: SHA-256 of the window id, lowercase hex. */
    private static String nodeName(WindowId id) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(id.value().getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                name.append(Character.forDigit((value >> 4) & 0xF, 16));
                name.append(Character.forDigit(value & 0xF, 16));
            }
            return name.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private static List<String> readOrder(Preferences areaNode) {
        String encoded = areaNode.get(KEY_ORDER, "");
        if (encoded.isEmpty()) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        for (String id : encoded.split(ORDER_SEPARATOR)) {
            ids.add(id);
            if (ids.size() >= 1024) {
                break;
            }
        }
        return ids;
    }

    private static String readActive(Preferences areaNode, List<String> viewIds) {
        String active = areaNode.get(KEY_ACTIVE, null);
        if (active != null && viewIds.contains(active)) {
            return active;
        }
        return viewIds.isEmpty() ? null : viewIds.get(0);
    }

    private static String encodeOrder(List<String> viewIds) {
        if (viewIds.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < viewIds.size(); i++) {
            if (i > 0) {
                sb.append(ORDER_SEPARATOR);
            }
            sb.append(viewIds.get(i));
        }
        return sb.toString();
    }
}
