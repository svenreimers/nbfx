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
package org.netbeans.modules.nbfx.platform.shell;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.netbeans.api.nbfx.editor.SavedDocument;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.LayoutNode;
import org.netbeans.api.nbfx.layout.LayoutXml;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.shell.WindowClosePolicy;
import org.netbeans.api.nbfx.shell.WindowDecoration;
import org.netbeans.api.nbfx.shell.WindowId;
import org.netbeans.modules.nbfx.platform.workspace.DockTree;
import org.netbeans.api.nbfx.views.PaneKind;
import org.netbeans.modules.nbfx.platform.workspace.DockTrees;

import org.netbeans.api.nbfx.editor.EditorSettings;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import javafx.geometry.Orientation;
import javafx.geometry.Rectangle2D;
import javafx.geometry.Side;
import javafx.stage.Screen;
import org.openide.util.NbPreferences;

/**
 * Single entry point for persisting and restoring application UI state via
 * {@link NbPreferences} (stored in the platform userdir). All preference access
 * routes through this helper; restore is best-effort and never blocks the app.
 *
 * <p>The split-divider position and other lightweight values are kept in a
 * {@code volatile} snapshot updated by FX-thread listeners, so {@link #save()}
 * can run from any thread (e.g. a JVM shutdown hook) without touching live
 * scene-graph nodes. {@code save()} is idempotent. The main-window geometry is
 * owned by the window system, not by this class.</p>
 */
public final class AppState {

    private static final Logger LOG = Logger.getLogger(AppState.class.getName());

    private static final String WINDOW_X = "window.x";
    private static final String WINDOW_Y = "window.y";
    private static final String WINDOW_WIDTH = "window.width";
    private static final String WINDOW_HEIGHT = "window.height";
    private static final String WINDOW_MAXIMIZED = "window.maximized";
    private static final String TOOLBARS = "toolbars.arrangement";
    private static final String TOOLBARS_HIDDEN = "toolbars.hidden";
    private static final String VIEW_SHOW_LINE_NUMBERS = "view.showLineNumbers";
    private static final String VIEW_SHOW_BREADCRUMBS = "view.showBreadcrumbs";
    /** The default views the user has been shown once; see {@link #getIntroducedViews()}. */
    private static final String VIEWS_INTRODUCED = "views.introduced";
    private static final String CUSTOM_WINDOW_BOUNDS_PREFIX = "custom.window.";
    private static final String CUSTOM_WINDOW_GENERATION_KEY = "custom.window.generation";
    private static final int CUSTOM_WINDOW_PAYLOAD_CHUNK = 4000;
    private static final int CUSTOM_WINDOW_MAX_PAYLOAD_CHUNKS = 10000;
    private static final int CUSTOM_WINDOW_MAX_LAYOUT_BYTES = 1_000_000;
    private static final int CUSTOM_WINDOW_MAX_LAYOUT_CHUNKS
            = (CUSTOM_WINDOW_MAX_LAYOUT_BYTES * 4 / 3) / CUSTOM_WINDOW_PAYLOAD_CHUNK + 2;
    private static final String LAYOUT_NODE = "layout";

    /**
     * Key under which the whole session's layout is stored inside {@link #LAYOUT_NODE}. The layout
     * spans every open project, since one window holds the tabs of all of them. Legacy per-project
     * keys are hexadecimal hashes, so they can never collide with this name.
     */
    private static final String LAYOUT_SESSION_KEY = "session";

    /** Legacy key of the project-independent layout, read once by the IDE migration. */
    private static final String LAYOUT_LEGACY_GLOBAL_KEY = "global";

    /** Field separator between a pane's attributes and its tabs within a serialized layout line. */
    private static final String FIELD_SEP = "\t";
    /** Field separator between the attributes of a single tab within a serialized pane field. */
    private static final String TAB_SEP = "\r";
    private static final String WINDOW_OPTIONS = "WINDOW_OPTIONS"; // NOI18N
    private static final String GROUP_ID = "GROUP_ID"; // NOI18N
    /** Separates a pane's role from how it is minimized, within the first field of its line. */
    private static final String MINIMIZED_SEP = "@";
    /** Separates a pane's role from its kind (an editor pane) within the first field of its line. */
    private static final String KIND_SEP = "#";
    /** Stands for an anchor <em>into</em> a leaf (no side) in a minimized pane's serialized form. */
    private static final String ANCHOR_INTO = "INTO";

    /** Default main-window size used when nothing is persisted. */
    public static final double DEFAULT_WIDTH = 1200;
    public static final double DEFAULT_HEIGHT = 800;

    /** Default detached-window size used when a persisted one is off-screen or invalid. */
    private static final double DEFAULT_DETACHED_WIDTH = 900;
    private static final double DEFAULT_DETACHED_HEIGHT = 650;

    /**
     * The most characters the id and the state of a document that is no file's may take in a
     * layout, which is kept as one preference with the tabs of every pane in it.
     */
    static final int MOST_DOCUMENT_STATE = 1024;

    private final Preferences prefs;

    // Snapshot of the current UI state, kept up to date on the FX thread.
    private volatile String toolbarArrangement = null;
    private volatile String toolbarHidden = null;
    private volatile boolean showLineNumbers = true;
    private volatile boolean showBreadcrumbs = true;
    private final AtomicBoolean saved = new AtomicBoolean();

    /**
     * Stable preferences path, independent of the module that owns this class, so the session
     * survives the code moving between modules (it started in {@code nbfx.launcher} and now lives
     * in {@code nbfx.ui}).
     */
    private static final String PREFS_PATH = "org/netbeans/modules/nbfx/session";
    private static final String TREE_EXPANDED_NODE = "tree.expanded";
    private static final String TREE_SELECTED_NODE = "tree.selected";

    public AppState() {
        this(stablePreferences());
    }

    private static Preferences stablePreferences() {
        return NbPreferences.root().node(PREFS_PATH);
    }

    public AppState(Preferences prefs) {
        this.prefs = prefs;
    }

    // --- Lifecycle wiring ---------------------------------------------------

    /**
     * Restores the persisted tool-bar arrangement onto the container and starts
     * tracking further user reorderings into the snapshot.
     */
    public void initToolbars(ToolBarContainer toolBars) {
        String stored = get(TOOLBARS, null);
        if (stored != null) {
            toolBars.applyArrangement(stored);
        }
        String hidden = get(TOOLBARS_HIDDEN, null);
        if (hidden != null) {
            toolBars.applyHiddenToolBarIds(hidden);
        }
        toolbarArrangement = toolBars.getArrangement();
        toolbarHidden = toolBars.getHiddenToolBarIds();
        toolBars.setOnArrangementChanged(() -> toolbarArrangement = toolBars.getArrangement());
        toolBars.setOnVisibilityChanged(() -> toolbarHidden = toolBars.getHiddenToolBarIds());
    }

    /**
     * Restores the persisted View settings into the shared {@link EditorSettings} (before editors
     * are opened, so they pick up the stored value) and starts tracking further changes into the
     * snapshot. A {@code null} settings instance (none registered) is ignored.
     */
    public void initViewSettings(EditorSettings settings) {
        if (settings == null) {
            return;
        }
        settings.showLineNumbers().set(getBoolean(VIEW_SHOW_LINE_NUMBERS, true));
        showLineNumbers = settings.showLineNumbers().get();
        settings.showLineNumbers().subscribe(nv -> showLineNumbers = nv);
        settings.showBreadcrumbs().set(getBoolean(VIEW_SHOW_BREADCRUMBS, true));
        showBreadcrumbs = settings.showBreadcrumbs().get();
        settings.showBreadcrumbs().subscribe(nv -> showBreadcrumbs = nv);
    }

    /**
     * Registers a JVM shutdown hook that persists the snapshot as a safety net
     * for exit paths that bypass the regular lifecycle.
     */
    public void installShutdownHook() {
        Runtime.getRuntime().addShutdownHook(new Thread(this::save, "nbfx-state-save"));
    }

    /** Persists the current snapshot. Idempotent and safe to call off the FX thread. */
    public void save() {
        if (!saved.compareAndSet(false, true)) {
            return;
        }
        try {
            if (toolbarArrangement != null) {
                prefs.put(TOOLBARS, toolbarArrangement);
            }
            if (toolbarHidden != null) {
                prefs.put(TOOLBARS_HIDDEN, toolbarHidden);
            }
            prefs.putBoolean(VIEW_SHOW_LINE_NUMBERS, showLineNumbers);
            prefs.putBoolean(VIEW_SHOW_BREADCRUMBS, showBreadcrumbs);
            flush();
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Failed to persist application state", ex);
        }
    }

    // --- Main window bounds (legacy) ----------------------------------------

    /**
     * The main-window geometry as the session store used to keep it. Ownership has moved to the
     * window system ({@code WindowState} persisted by {@code ViewStateStore}); this is read once,
     * by the shell's {@code WindowSink}, to migrate users whose geometry still lives here.
     *
     * @return the stored bounds, with the default size when none was ever written
     */
    public WindowBounds persistedWindowBounds() {
        double width = getDouble(WINDOW_WIDTH, DEFAULT_WIDTH);
        double height = getDouble(WINDOW_HEIGHT, DEFAULT_HEIGHT);
        if (width <= 0 || height <= 0) {
            width = DEFAULT_WIDTH;
            height = DEFAULT_HEIGHT;
        }
        return new WindowBounds(getDouble(WINDOW_X, Double.NaN), getDouble(WINDOW_Y, Double.NaN),
                width, height, prefs.getBoolean(WINDOW_MAXIMIZED, false));
    }

    /** A main-window geometry snapshot: position ({@code NaN} when unknown), size and maximized flag. */
    public record WindowBounds(double x, double y, double width, double height, boolean maximized) {}

    /** A live custom window's persisted visibility, safe options, geometry, layout and opaque content. */
    public record CustomWindowState(WindowId id, boolean visible, WindowBounds bounds, boolean rememberBounds,
            String profileId, String title, WindowDecoration decoration, WindowClosePolicy closePolicy,
            Boolean resizable, Map<String, String> contentState, LayoutNode layout) {

        /** Compatibility constructor for descriptors written before automatic content restoration. */
        public CustomWindowState(WindowId id, boolean visible, WindowBounds bounds, boolean rememberBounds) {
            this(id, visible, bounds, rememberBounds, null, null, null, null, null, Map.of(), null);
        }

        /** Compatibility constructor for descriptors written before layout persistence. */
        public CustomWindowState(WindowId id, boolean visible, WindowBounds bounds, boolean rememberBounds,
                String profileId, String title, WindowDecoration decoration, WindowClosePolicy closePolicy,
                Boolean resizable, Map<String, String> contentState) {
            this(id, visible, bounds, rememberBounds, profileId, title, decoration, closePolicy,
                    resizable, contentState, null);
        }

        public CustomWindowState {
            id = Objects.requireNonNull(id, "id");
            bounds = Objects.requireNonNull(bounds, "bounds");
            if (closePolicy == WindowClosePolicy.REDOCK) {
                closePolicy = null;
            }
            contentState = Map.copyOf(Objects.requireNonNull(contentState, "contentState"));
            if (!Double.isFinite(bounds.width()) || !Double.isFinite(bounds.height())
                    || bounds.width() <= 0 || bounds.height() <= 0) {
                throw new IllegalArgumentException("Custom window bounds must have a finite positive size");
            }
        }
    }

    /** Returns remembered bounds for a custom window, or {@code null} when none were stored. */
    public WindowBounds customWindowBounds(WindowId id) {
        WindowBounds bounds = customWindowBounds(customSessionBase(id));
        return bounds != null ? bounds : customWindowBounds(customWindowKey(id));
    }

    private WindowBounds customWindowBounds(String key) {
        double width = getDouble(key + ".width", Double.NaN);
        double height = getDouble(key + ".height", Double.NaN);
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) {
            return null;
        }
        return new WindowBounds(getDouble(key + ".x", Double.NaN),
                getDouble(key + ".y", Double.NaN), width, height, false);
    }

    /** Remembers bounds for a custom window and flushes them immediately. */
    public void saveCustomWindowBounds(WindowId id, double x, double y, double width, double height) {
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) {
            return;
        }
        String key = customSessionBase(id);
        try {
            prefs.putDouble(key + ".x", x);
            prefs.putDouble(key + ".y", y);
            prefs.putDouble(key + ".width", width);
            prefs.putDouble(key + ".height", height);
            flush();
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Failed to remember custom-window bounds for " + id, ex);
        }
    }

    /** Returns the persisted session descriptor for a live custom window, or {@code null}. */
    public CustomWindowState customWindowState(WindowId id) {
        String key = customSessionKey(id);
        String raw = getStrict(key, null);
        if (raw != null) {
            return parseCustomWindowState(id, key, raw);
        }
        key = customWindowKey(id) + ".session";
        raw = getStrict(key, null);
        return raw == null ? null : parseCustomWindowState(id, key, raw);
    }

    /** Returns all valid live custom-window descriptors in stable identity order. */
    public List<CustomWindowState> customWindowStates() {
        Map<WindowId, CustomWindowState> states = new LinkedHashMap<>();
        try {
            for (String key : prefs.keys()) {
                if (!key.startsWith(CUSTOM_WINDOW_BOUNDS_PREFIX) || !key.endsWith(".session")) {
                    continue;
                }
                String base = key.substring(0, key.length() - ".session".length());
                String storedId = getStrict(base + ".id", "");
                WindowId id = null;
                if (!storedId.isBlank()) {
                    try {
                        id = WindowId.of(storedId);
                    } catch (IllegalArgumentException ex) {
                        // A malformed hashed descriptor is ignored; legacy keys are tried below.
                    }
                }
                if (id == null) {
                    String encoded = key.substring(CUSTOM_WINDOW_BOUNDS_PREFIX.length(),
                            key.length() - ".session".length());
                    id = decodeWindowId(encoded);
                    if (id == null || !encodeWindowId(id).equals(encoded)) {
                        continue;
                    }
                }
                String raw = getStrict(key, null);
                CustomWindowState state = raw == null ? null : parseCustomWindowState(id, key, raw);
                if (state != null && (key.equals(customSessionKey(id)) || !states.containsKey(id))) {
                    states.put(id, state);
                }
            }
        } catch (BackingStoreException | RuntimeException ex) {
            throw new IllegalStateException("Cannot read custom-window session", ex);
        }
        return states.values().stream().sorted(Comparator.comparing(state -> state.id().value())).toList();
    }

    /** Replaces the live custom-window descriptors, pruning windows closed before capture. */
    public void saveCustomWindows(Collection<CustomWindowState> windows) {
        Map<WindowId, CustomWindowState> states = new LinkedHashMap<>();
        if (windows != null) {
            for (CustomWindowState state : windows) {
                if (state != null) {
                    states.put(state.id(), state);
                }
            }
        }
        try {
            List<String> existingKeys = Arrays.asList(prefs.keys());
            Set<String> liveKeys = new LinkedHashSet<>();
            Set<String> liveIdKeys = new LinkedHashSet<>();
            Set<String> livePayloadPrefixes = new LinkedHashSet<>();
            Set<String> liveLayoutPrefixes = new LinkedHashSet<>();
            for (Map.Entry<WindowId, CustomWindowState> entry : states.entrySet()) {
                CustomWindowState state = entry.getValue();
                String payload = encodePayload(state.contentState());
                int chunks = (payload.length() + CUSTOM_WINDOW_PAYLOAD_CHUNK - 1)
                        / CUSTOM_WINDOW_PAYLOAD_CHUNK;
                if (chunks > CUSTOM_WINDOW_MAX_PAYLOAD_CHUNKS) {
                    CustomWindowState previous = customWindowState(state.id());
                    LOG.warning("Custom-window payload is too large to persist: " + state.id());
                    state = withSafePayload(state, previous);
                    entry.setValue(state);
                    payload = encodePayload(state.contentState());
                    chunks = (payload.length() + CUSTOM_WINDOW_PAYLOAD_CHUNK - 1)
                            / CUSTOM_WINDOW_PAYLOAD_CHUNK;
                }
                String layout = encodeLayout(state.layout(), state.id());
                if (state.layout() != null && !isPersistableLayout(layout)) {
                    CustomWindowState previous = customWindowState(state.id());
                    LOG.warning("Custom-window layout is too large to persist: " + state.id());
                    state = withSafeLayout(state, previous);
                    entry.setValue(state);
                    layout = encodeLayout(state.layout(), state.id());
                    if (state.layout() != null && !isPersistableLayout(layout)) {
                        LOG.warning("Dropping unusable custom-window layout: " + state.id());
                        state = withDroppedLayout(state);
                        entry.setValue(state);
                        layout = "";
                    }
                }
                int layoutChunks = layoutChunkCount(layout);
                String base = customSessionBase(state.id());
                String key = base + ".session";
                String idKey = base + ".id";
                int generation = nextCustomWindowGeneration();
                String payloadPrefix = payloadPrefix(base, generation);
                String layoutPrefix = layoutPrefix(base, generation);
                for (int i = 0; i < chunks; i++) {
                    prefs.put(payloadPrefix + i, payload.substring(
                            i * CUSTOM_WINDOW_PAYLOAD_CHUNK,
                            Math.min(payload.length(), (i + 1) * CUSTOM_WINDOW_PAYLOAD_CHUNK)));
                }
                for (int i = 0; i < layoutChunks; i++) {
                    prefs.put(layoutPrefix + i, layout.substring(
                            i * CUSTOM_WINDOW_PAYLOAD_CHUNK,
                            Math.min(layout.length(), (i + 1) * CUSTOM_WINDOW_PAYLOAD_CHUNK)));
                }
                prefs.put(idKey, state.id().value());
                prefs.put(key, serializeCustomWindowState(state, generation, chunks, layoutChunks));
                liveKeys.add(key);
                liveIdKeys.add(idKey);
                livePayloadPrefixes.add(payloadPrefix);
                liveLayoutPrefixes.add(layoutPrefix);
            }
            for (String key : existingKeys) {
                if (key.startsWith(CUSTOM_WINDOW_BOUNDS_PREFIX) && key.endsWith(".session")
                        && !liveKeys.contains(key)) {
                    prefs.remove(key);
                } else if (key.startsWith(CUSTOM_WINDOW_BOUNDS_PREFIX) && key.endsWith(".id")
                        && !liveIdKeys.contains(key)) {
                    prefs.remove(key);
                } else if (key.startsWith(CUSTOM_WINDOW_BOUNDS_PREFIX) && key.contains(".payload.")
                        && livePayloadPrefixes.stream().noneMatch(key::startsWith)) {
                    prefs.remove(key);
                } else if (key.startsWith(CUSTOM_WINDOW_BOUNDS_PREFIX) && key.contains(".layout.")
                        && liveLayoutPrefixes.stream().noneMatch(key::startsWith)) {
                    prefs.remove(key);
                }
            }
            flush();
        } catch (BackingStoreException | RuntimeException ex) {
            LOG.log(Level.WARNING, "Failed to persist custom-window session", ex);
        }
    }

    private int nextCustomWindowGeneration() {
        int next = prefs.getInt(CUSTOM_WINDOW_GENERATION_KEY, 0) + 1;
        prefs.putInt(CUSTOM_WINDOW_GENERATION_KEY, next);
        flush();
        return next;
    }

    /** Removes a closed custom window so it cannot be restored on the next launch. */
    public void removeCustomWindowState(WindowId id) {
        Set<String> bases = Set.of(customSessionBase(id), customWindowKey(id));
        try {
            List<String> keys = Arrays.asList(prefs.keys());
            for (String key : keys) {
                if (bases.stream().anyMatch(base -> key.equals(base + ".session") || key.equals(base + ".id")
                        || key.startsWith(base + ".payload.") || key.startsWith(base + ".layout."))) {
                    prefs.remove(key);
                }
            }
        } catch (BackingStoreException | RuntimeException ex) {
            LOG.log(Level.WARNING, "Failed to remove custom-window payload", ex);
        }
        flush();
    }

    private CustomWindowState parseCustomWindowState(WindowId id, String key, String raw) {
        String[] fields = raw.split("\t", -1);
        if (fields.length != 6 && fields.length != 12 && fields.length != 13) {
            return null;
        }
        double width = parseDouble(fields, 3);
        double height = parseDouble(fields, 4);
        if (!Double.isFinite(width) || !Double.isFinite(height) || width <= 0 || height <= 0) {
            return null;
        }
        boolean visible = !"false".equals(fields[0]);
        boolean rememberBounds = "true".equals(fields[5]);
        if (fields.length == 6) {
            return new CustomWindowState(id, visible,
                    new WindowBounds(parseDouble(fields, 1), parseDouble(fields, 2), width, height, false),
                    rememberBounds);
        }
        WindowDecoration decoration = parseEnum(WindowDecoration.class, fields[8]);
        WindowClosePolicy closePolicy = parseEnum(WindowClosePolicy.class, fields[9]);
        String profileId = decodeNullableToken(fields[6]);
        if (profileId != null && profileId.isBlank()) {
            profileId = null;
        }
        return new CustomWindowState(id, visible,
                new WindowBounds(parseDouble(fields, 1), parseDouble(fields, 2), width, height, false),
                rememberBounds, profileId, decodeNullableToken(fields[7]), decoration,
                closePolicy, "true".equals(fields[10]) ? Boolean.TRUE
                        : "false".equals(fields[10]) ? Boolean.FALSE : null,
                decodePayload(key, fields[11]),
                fields.length == 13 ? decodeLayout(key, fields[11], fields[12]) : null);
    }

    static CustomWindowState withSafePayload(CustomWindowState current, CustomWindowState previous) {
        Map<String, String> payload = previous == null ? Map.of() : previous.contentState();
        return new CustomWindowState(current.id(), current.visible(), current.bounds(),
                current.rememberBounds(), current.profileId(), current.title(), current.decoration(),
                current.closePolicy(), current.resizable(), payload, current.layout());
    }

    static CustomWindowState withSafeLayout(CustomWindowState current, CustomWindowState previous) {
        LayoutNode layout = previous == null ? null : previous.layout();
        return new CustomWindowState(current.id(), current.visible(), current.bounds(),
                current.rememberBounds(), current.profileId(), current.title(), current.decoration(),
                current.closePolicy(), current.resizable(), current.contentState(), layout);
    }

    private static CustomWindowState withDroppedLayout(CustomWindowState current) {
        return new CustomWindowState(current.id(), current.visible(), current.bounds(),
                current.rememberBounds(), current.profileId(), current.title(), current.decoration(),
                current.closePolicy(), current.resizable(), current.contentState(), null);
    }

    private static String serializeCustomWindowState(CustomWindowState state, int generation,
            int payloadChunks, int layoutChunks) {
        WindowBounds bounds = state.bounds();
        return String.join("\t", Boolean.toString(state.visible()), Double.toString(bounds.x()),
                Double.toString(bounds.y()), Double.toString(bounds.width()), Double.toString(bounds.height()),
                Boolean.toString(state.rememberBounds()), encodeNullableToken(state.profileId()),
                encodeNullableToken(state.title()), state.decoration() == null ? "" : state.decoration().name(),
                state.closePolicy() == null ? "" : state.closePolicy().name(),
                state.resizable() == null ? "" : state.resizable().toString(),
                generation + ":" + payloadChunks, Integer.toString(layoutChunks));
    }

    private static String encodeToken(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String encodeNullableToken(String value) {
        return value == null ? "~" : encodeToken(value);
    }

    private static String decodeNullableToken(String value) {
        if ("~".equals(value)) {
            return null;
        }
        return value.isEmpty() ? "" : decodeBase64(value);
    }

    private static String decodeBase64(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new String(Base64.getUrlDecoder().decode(value),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String encodePayload(Map<String, String> payload) {
        StringBuilder text = new StringBuilder();
        payload.keySet().stream().sorted().forEach(key -> text.append(encodeToken(key)).append('\t')
                .append(encodeToken(payload.get(key))).append('\n'));
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private Map<String, String> decodePayload(String key, String payloadReference) {
        String[] reference = payloadReference.split(":", -1);
        final int generation;
        final int chunks;
        try {
            generation = reference.length == 2 ? Integer.parseInt(reference[0]) : 0;
            chunks = Integer.parseInt(reference[reference.length - 1]);
        } catch (NumberFormatException ex) {
            return Map.of();
        }
        if (chunks < 0 || chunks > CUSTOM_WINDOW_MAX_PAYLOAD_CHUNKS) {
            return Map.of();
        }
        String base = key.substring(0, key.length() - ".session".length());
        String prefix = payloadPrefix(base, generation);
        StringBuilder encoded = new StringBuilder();
        try {
            for (int i = 0; i < chunks; i++) {
                String chunk = getStrict(prefix + i, null);
                if (chunk == null) {
                    return Map.of();
                }
                encoded.append(chunk);
            }
            String text = new String(Base64.getUrlDecoder().decode(encoded.toString()),
                    StandardCharsets.UTF_8);
            Map<String, String> payload = new LinkedHashMap<>();
            for (String line : text.split("\n")) {
                String[] parts = line.split("\t", -1);
                if (parts.length != 2) {
                    return Map.of();
                }
                String itemKey = parts[0].isEmpty() ? "" : decodeBase64(parts[0]);
                String item = parts[1].isEmpty() ? "" : decodeBase64(parts[1]);
                if (itemKey == null || item == null) {
                    return Map.of();
                }
                payload.put(itemKey, item);
            }
            return payload;
        } catch (IllegalArgumentException ex) {
            return Map.of();
        } catch (RuntimeException ex) {
            throw ex;
        }
    }

    private LayoutNode decodeLayout(String key, String payloadReference, String layoutChunksValue) {
        String[] reference = payloadReference.split(":", -1);
        final int generation;
        final int chunks;
        try {
            generation = reference.length >= 2 ? Integer.parseInt(reference[0]) : 0;
            chunks = Integer.parseInt(layoutChunksValue);
        } catch (NumberFormatException ex) {
            return null;
        }
        if (chunks <= 0 || chunks > CUSTOM_WINDOW_MAX_LAYOUT_CHUNKS) {
            return null;
        }
        String base = key.substring(0, key.length() - ".session".length());
        String prefix = layoutPrefix(base, generation);
        StringBuilder encoded = new StringBuilder();
        try {
            for (int i = 0; i < chunks; i++) {
                String chunk = getStrict(prefix + i, null);
                if (chunk == null) {
                    return null;
                }
                encoded.append(chunk);
            }
            if (!isPersistableLayout(encoded.toString())) {
                LOG.log(Level.WARNING, "Ignoring oversized custom-window layout for {0}", key);
                return null;
            }
            byte[] xml = Base64.getUrlDecoder().decode(encoded.toString());
            if (xml.length > CUSTOM_WINDOW_MAX_LAYOUT_BYTES) {
                LOG.log(Level.WARNING, "Ignoring oversized custom-window layout for {0}", key);
                return null;
            }
            return LayoutXml.readNode(new ByteArrayInputStream(xml));
        } catch (IOException | IllegalArgumentException ex) {
            LOG.log(Level.WARNING, "Ignoring malformed custom-window layout for " + key, ex);
            return null;
        }
    }

    private static String encodeLayout(LayoutNode layout, WindowId id) {
        if (layout == null) {
            return "";
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            LayoutXml.writeNode(layout, out);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
        } catch (IOException | RuntimeException ex) {
            LOG.log(Level.WARNING, "Cannot persist custom-window layout for " + id, ex);
            return "";
        }
    }

    private static int layoutChunkCount(String encodedLayout) {
        if (encodedLayout == null || encodedLayout.isEmpty()) {
            return 0;
        }
        return (encodedLayout.length() + CUSTOM_WINDOW_PAYLOAD_CHUNK - 1) / CUSTOM_WINDOW_PAYLOAD_CHUNK;
    }

    private static boolean isPersistableLayout(String encodedLayout) {
        return encodedLayout != null && !encodedLayout.isEmpty()
                && encodedLayout.length() <= CUSTOM_WINDOW_MAX_LAYOUT_BYTES / 3 * 4 + 4
                && layoutChunkCount(encodedLayout) <= CUSTOM_WINDOW_MAX_LAYOUT_CHUNKS;
    }

    private static String payloadPrefix(String baseKey, int generation) {
        return baseKey + ".payload." + String.format(Locale.ROOT, "%08x", generation) + ".";
    }

    private static String layoutPrefix(String baseKey, int generation) {
        return baseKey + ".layout." + String.format(Locale.ROOT, "%08x", generation) + ".";
    }

    private static String customSessionKey(WindowId id) {
        return customSessionBase(id) + ".session";
    }

    private static String customSessionBase(WindowId id) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(id.value().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String hash = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    java.util.Arrays.copyOf(digest, 32));
            return CUSTOM_WINDOW_BOUNDS_PREFIX + hash;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String customWindowKey(WindowId id) {
        return CUSTOM_WINDOW_BOUNDS_PREFIX + encodeWindowId(id);
    }

    private static String encodeWindowId(WindowId id) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(id.value().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static WindowId decodeWindowId(String encoded) {
        try {
            return WindowId.of(new String(Base64.getUrlDecoder().decode(encoded),
                    java.nio.charset.StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * The ids of the views registered to open at start-up that have already been introduced: docked
     * once at their default location. A default view added by a newer version is missing from a
     * persisted layout exactly like one the user closed, so this records which is which: a view not
     * listed here has never been offered and is docked once, then listed.
     */
    public Set<String> getIntroducedViews() {
        String raw = get(VIEWS_INTRODUCED, "");
        Set<String> ids = new LinkedHashSet<>();
        for (String id : raw.split("\n")) {
            if (!id.isBlank()) {
                ids.add(id);
            }
        }
        return ids;
    }

    /** Records {@code ids} as introduced (see {@link #getIntroducedViews()}); persisted immediately. */
    public void setIntroducedViews(Set<String> ids) {
        if (ids == null || ids.isEmpty()) {
            prefs.remove(VIEWS_INTRODUCED);
        } else {
            prefs.put(VIEWS_INTRODUCED, String.join("\n", ids));
        }
        flush();
    }

    // --- helpers ------------------------------------------------------------

    private double getDouble(String key, double def) {
        try {
            return prefs.getDouble(key, def);
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private String get(String key, String def) {
        try {
            return prefs.get(key, def);
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private String getStrict(String key, String def) {
        try {
            return prefs.get(key, def);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Cannot read preference " + key, ex);
        }
    }

    private boolean getBoolean(String key, boolean def) {
        try {
            return prefs.getBoolean(key, def);
        } catch (RuntimeException ex) {
            return def;
        }
    }

    /**
     * Whether a window at {@code (x, y)} of size {@code w x h} intersects some screen's visual
     * bounds. Used to drop a stored position that is no longer on any attached screen.
     */
    public static boolean isVisibleOnAnyScreen(double x, double y, double w, double h) {
        Rectangle2D window = new Rectangle2D(x, y, Math.max(1, w), Math.max(1, h));
        for (Screen screen : Screen.getScreens()) {
            if (screen.getVisualBounds().intersects(window)) {
                return true;
            }
        }
        return false;
    }

    private static Rectangle2D screenUnion() {
        Rectangle2D union = null;
        for (Screen screen : Screen.getScreens()) {
            Rectangle2D bounds = screen.getVisualBounds();
            union = union == null ? bounds : union(union, bounds);
        }
        return union == null ? Screen.getPrimary().getVisualBounds() : union;
    }

    private static Rectangle2D union(Rectangle2D first, Rectangle2D second) {
        double minX = Math.min(first.getMinX(), second.getMinX());
        double minY = Math.min(first.getMinY(), second.getMinY());
        double maxX = Math.max(first.getMaxX(), second.getMaxX());
        double maxY = Math.max(first.getMaxY(), second.getMaxY());
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    private void flush() {
        try {
            prefs.flush();
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Could not flush preferences", ex);
        }
    }

    private static String expansionKey(String projectPath) {
        return Integer.toHexString(projectPath.hashCode());
    }

    /** Removes the persisted navigator tree state of {@code projectPath}. */
    public void clearProjectState(String projectPath) {
        if (projectPath == null) {
            return;
        }
        String key = expansionKey(projectPath);
        prefs.node(TREE_EXPANDED_NODE).remove(key);
        prefs.node(TREE_SELECTED_NODE).remove(key);
        flush();
    }

    /** The persisted expanded-node identifiers of {@code projectPath}. */
    public List<String> getExpandedNodes(String projectPath) {
        String[] lines = projectLines(TREE_EXPANDED_NODE, projectPath, 1);
        List<String> list = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            if (!lines[i].isBlank()) {
                list.add(lines[i]);
            }
        }
        return list;
    }

    /** Persists the expanded-node identifiers of {@code projectPath}. */
    public void setExpandedNodes(String projectPath, List<String> nodes) {
        if (projectPath == null) {
            return;
        }
        Preferences node = prefs.node(TREE_EXPANDED_NODE);
        String key = expansionKey(projectPath);
        if (nodes == null || nodes.isEmpty()) {
            node.remove(key);
        } else {
            node.put(key, projectPath + "\n" + String.join("\n", nodes));
        }
        flush();
    }

    /** The persisted selected-node identifier of {@code projectPath}, or {@code null}. */
    public String getSelectedNode(String projectPath) {
        String[] lines = projectLines(TREE_SELECTED_NODE, projectPath, 2);
        return lines.length < 2 || lines[1].isBlank() ? null : lines[1];
    }

    /** Persists the selected-node identifier of {@code projectPath}. */
    public void setSelectedNode(String projectPath, String nodeId) {
        if (projectPath == null) {
            return;
        }
        Preferences node = prefs.node(TREE_SELECTED_NODE);
        String key = expansionKey(projectPath);
        if (nodeId == null || nodeId.isBlank()) {
            node.remove(key);
        } else {
            node.put(key, projectPath + "\n" + nodeId);
        }
        flush();
    }

    private String[] projectLines(String childNode, String projectPath, int minLines) {
        if (projectPath == null) {
            return new String[0];
        }
        String raw = prefs.node(childNode).get(expansionKey(projectPath), "");
        if (raw.isBlank()) {
            return new String[0];
        }
        String[] lines = raw.split("\n", -1);
        if (lines.length < minLines || !projectPath.equals(lines[0])) {
            return new String[0];
        }
        return lines;
    }

    // --- Window layout (panes + their tabs) ---------------------------------

    /** The kind of content a persisted tab holds. */
    public enum TabKind { EDITOR, VIEW, DOCUMENT }

    /**
     * A persisted tab. For {@link TabKind#EDITOR} the {@code id} is an absolute file path and the
     * scroll/caret fields are meaningful; for {@link TabKind#VIEW} the {@code id} is the view
     * provider identifier and the remaining fields are unused; for {@link TabKind#DOCUMENT} - a
     * document that is the editor of no file - the {@code id} is its saved state as
     * {@link TabEntry#document} writes it, and the remaining fields are unused.
     */
    public record TabEntry(TabKind kind, String id, int topParagraph, int caretParagraph, int caretColumn,
                           SplitEntry split) {

        /** An entry without a split. */
        public TabEntry(TabKind kind, String id, int topParagraph, int caretParagraph, int caretColumn) {
            this(kind, id, topParagraph, caretParagraph, caretColumn, null);
        }

        static TabEntry view(String providerId) {
            return new TabEntry(TabKind.VIEW, providerId, 0, 0, 0);
        }

        /**
         * The entry of a document saved as {@code saved}: the id of its restorer, a colon, and its
         * state in Base64, as the state may hold the characters that separate the fields.
         */
        static TabEntry document(SavedDocument saved) {
            return new TabEntry(TabKind.DOCUMENT, saved.restorerId() + ":" + Base64.getUrlEncoder()
                    .withoutPadding().encodeToString(saved.state().getBytes(StandardCharsets.UTF_8)), 0, 0, 0);
        }

        /** What a {@link TabKind#DOCUMENT} entry was saved from, or {@code null} when it cannot be read. */
        SavedDocument saved() {
            int colon = id.indexOf(':');
            if (kind != TabKind.DOCUMENT || colon <= 0) {
                return null;
            }
            try {
                return new SavedDocument(id.substring(0, colon),
                        new String(Base64.getUrlDecoder().decode(id.substring(colon + 1)), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
    }

    /**
     * The split of a persisted editor tab (see {@link org.netbeans.modules.nbfx.platform.shell.EditorSplit}):
     * its orientation and the scroll/caret of the editor in its second half.
     */
    public record SplitEntry(Orientation orientation, int topParagraph, int caretParagraph, int caretColumn) {
    }

    /**
     * A persisted pane: its {@link org.netbeans.api.nbfx.shell.PaneRole role},
     * its bounds (only meaningful, and only valid, for a detached pane), its tabs in order, the
     * index of the selected one ({@code -1} when the pane is empty), the physical group identity of a
     * detached pane, and, for a pane minimized to a sliding side of the main window, how it is
     * {@linkplain Minimized minimized} ({@code null} for a pane that is showing or detached).
     * <p>
     * Tabs of both kinds may appear in any pane, since the user can drag them freely between panes.
     */
    public record PaneLayout(PaneRole role, double x, double y, double width, double height,
                      List<TabEntry> tabs, int activeIndex, Minimized minimized, PaneKind kind,
                      FloatingOptions floatingOptions, DockGroupId groupId) {

        public PaneLayout {
            kind = kind != null ? kind : defaultKind(role);
            floatingOptions = role == PaneRole.DETACHED ? floatingOptions : null;
            groupId = role == PaneRole.DETACHED ? groupId : null;
        }

        /** A pane that is showing, or detached: not minimized; of the kind its role implies. */
        public PaneLayout(PaneRole role, double x, double y, double width, double height,
                          List<TabEntry> tabs, int activeIndex) {
            this(role, x, y, width, height, tabs, activeIndex, null, null);
        }

        /** A pane of the kind its role implies. */
        public PaneLayout(PaneRole role, double x, double y, double width, double height,
                          List<TabEntry> tabs, int activeIndex, Minimized minimized) {
            this(role, x, y, width, height, tabs, activeIndex, minimized, null);
        }

        /** Compatibility constructor for layouts written before floating options were persisted. */
        public PaneLayout(PaneRole role, double x, double y, double width, double height,
                          List<TabEntry> tabs, int activeIndex, Minimized minimized, PaneKind kind) {
            this(role, x, y, width, height, tabs, activeIndex, minimized, kind, null);
        }

        /** Compatibility constructor for layouts written before detached identities were persisted. */
        public PaneLayout(PaneRole role, double x, double y, double width, double height,
                          List<TabEntry> tabs, int activeIndex, Minimized minimized, PaneKind kind,
                          FloatingOptions floatingOptions) {
            this(role, x, y, width, height, tabs, activeIndex, minimized, kind, floatingOptions, null);
        }

        /** The kind a pane of {@code role} is unless the layout says otherwise: the editor pane an editor pane. */
        static PaneKind defaultKind(PaneRole role) {
            return role.defaultKind();
        }

        /** This pane of {@code kind} (an editor group split off the editor pane, say). */
        public PaneLayout withKind(PaneKind kind) {
            return new PaneLayout(role, x, y, width, height, tabs, activeIndex, minimized, kind,
                    floatingOptions, groupId);
        }

        /**
         * Persisted detached-window options that do not contain live scene-graph objects. Missing
         * legacy visibility metadata reads as {@code true}.
         */
        public record FloatingOptions(String profileId, WindowDecoration decoration,
                WindowClosePolicy closePolicy, boolean resizable, boolean visible, RedockAnchor redockAnchor) {

            /** Compatibility constructor for options written before visibility was persisted. */
            public FloatingOptions(String profileId, WindowDecoration decoration,
                    WindowClosePolicy closePolicy, boolean resizable) {
                this(profileId, decoration, closePolicy, resizable, true, null);
            }

            /** Compatibility constructor for options written before redock anchors were persisted. */
            public FloatingOptions(String profileId, WindowDecoration decoration,
                    WindowClosePolicy closePolicy, boolean resizable, boolean visible) {
                this(profileId, decoration, closePolicy, resizable, visible, null);
            }

            public FloatingOptions {
                if (profileId != null && (profileId.isBlank() || profileId.codePoints().anyMatch(
                        character -> Character.isWhitespace(character)
                                || Character.isISOControl(character) || character == ','))) {
                    profileId = null;
                }
                closePolicy = closePolicy == null ? WindowClosePolicy.CLOSE_CONTENT : closePolicy;
            }

            FloatingOptions withRedockAnchor(RedockAnchor anchor) {
                return new FloatingOptions(profileId, decoration, closePolicy, resizable, visible, anchor);
            }

            /**
             * A whole-group float's former position, indexed into the persisted pruned dock tree.
             * A missing legacy anchor reads as {@code null}; single-content floats have none.
             */
            public record RedockAnchor(int leafIndex, int farLeafIndex, Side side, double share) {

                public RedockAnchor {
                    if (leafIndex < 0 || farLeafIndex < 0) {
                        throw new IllegalArgumentException("Negative redock anchor index");
                    }
                    Objects.requireNonNull(side, "side");
                    if (!Double.isFinite(share) || share <= 0 || share >= 1) {
                        throw new IllegalArgumentException("Redock anchor share must be between 0 and 1");
                    }
                }
            }
        }

        /** This detached pane with the supplied effective window options. */
        public PaneLayout withFloatingOptions(FloatingOptions options) {
            return new PaneLayout(role, x, y, width, height, tabs, activeIndex, minimized, kind,
                    options, groupId);
        }

        /** This detached pane with its persisted physical group identity. */
        PaneLayout withGroupId(DockGroupId groupId) {
            return new PaneLayout(role, x, y, width, height, tabs, activeIndex, minimized, kind,
                    floatingOptions, groupId);
        }

        /**
         * How a pane is minimized to a sliding side (see
         * {@link org.netbeans.modules.nbfx.platform.shell.SlidingArea}): the {@code side} it slides from,
         * its slide-in {@code size} (a width for the left and right sides, a height for the bottom),
         * and where it goes back when restored - next to the dock area's leaf at {@code anchorIndex}
         * (its depth-first index in the layout's {@link Layout#dock() tree}; the neighbour it went
         * back next to being the smallest split from that leaf to the one at {@code anchorFar}, the
         * same leaf for a single pane) or next to the minimized pane at {@code anchorPane} (its index
         * in the layout's {@link Layout#panes() panes}), one of the two being {@link #NO_ANCHOR} - on
         * {@code anchorSide}, or into it when the side is {@code null}, with {@code anchorShare} of
         * its space.
         */
        public record Minimized(Side side, double size, int anchorIndex, Side anchorSide, double anchorShare,
                                int anchorPane, int anchorFar) {

            /** The anchor index of a pane that has nowhere in particular to go back to. */
            public static final int NO_ANCHOR = -1;

            public Minimized {
                Objects.requireNonNull(side, "side");
            }

            /** A state anchored at a leaf of the tree, or nowhere. */
            public Minimized(Side side, double size, int anchorIndex, Side anchorSide, double anchorShare) {
                this(side, size, anchorIndex, anchorSide, anchorShare, NO_ANCHOR, NO_ANCHOR);
            }

            /** A state anchored at a leaf of the tree or next to a minimized pane. */
            public Minimized(Side side, double size, int anchorIndex, Side anchorSide, double anchorShare,
                             int anchorPane) {
                this(side, size, anchorIndex, anchorSide, anchorShare, anchorPane, NO_ANCHOR);
            }

            /** Whether the pane goes back at a leaf of the tree, or next to another minimized pane. */
            public boolean hasAnchor() {
                return anchorIndex >= 0 || anchorPane >= 0;
            }

            /** This state anchored at the leaves {@code index}..{@code far} and the minimized pane {@code pane} ({@link #NO_ANCHOR}: not). */
            Minimized withAnchor(int index, int far, int pane) {
                boolean anchored = index >= 0 || pane >= 0;
                return new Minimized(side, size, index, anchored ? anchorSide : null, anchorShare, pane,
                        index >= 0 ? far : NO_ANCHOR);
            }
        }

        static PaneLayout docked(PaneRole role, List<TabEntry> tabs, int activeIndex) {
            return new PaneLayout(role, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    tabs, activeIndex);
        }

        /** Whether the pane is minimized to a sliding side. */
        public boolean isMinimized() {
            return minimized != null;
        }

        /** This pane minimized as {@code state} says ({@code null} for showing). */
        public PaneLayout withMinimized(Minimized state) {
            return new PaneLayout(role, x, y, width, height, tabs, activeIndex, state, kind,
                    floatingOptions, groupId);
        }

        /** This pane with its editor tabs removed, and {@code activeIndex} adjusted accordingly. */
        PaneLayout withoutEditors() {
            List<TabEntry> kept = new ArrayList<>();
            int active = -1;
            for (int i = 0; i < tabs.size(); i++) {
                if (tabs.get(i).kind() == TabKind.VIEW) {
                    if (i == activeIndex) {
                        active = kept.size();
                    }
                    kept.add(tabs.get(i));
                }
            }
            return new PaneLayout(role, x, y, width, height, kept,
                    active >= 0 ? active : (kept.isEmpty() ? -1 : 0), minimized, kind,
                    floatingOptions, groupId);
        }
    }

    /**
     * The full window layout: every pane - the dock area's in the depth-first order of its
     * {@link DockTree}, then any permanent pane hidden for being empty or minimized, then the
     * minimized docked panes and the detached panes - the index into {@code panes} of the pane that
     * held focus ({@code -1} when unknown), the shape of the dock area ({@code null} when
     * unknown, in which case the docked panes are stacked), and the index of the pane that was
     * maximized ({@code -1} for none). The tree's leaves are matched to the docked panes by
     * {@link #leafPanes(DockTree)}; a minimized pane is not in the tree. The layout is the one the
     * window shows with nothing maximized: the maximized pane is maximized again once it is applied.
     */
    public record Layout(List<PaneLayout> panes, int focusedIndex, DockTree dock, int maximizedIndex) {

        static final Layout EMPTY = new Layout(List.of(), -1);

        public Layout {
            panes = List.copyOf(panes);
        }

        public Layout(List<PaneLayout> panes, int focusedIndex) {
            this(panes, focusedIndex, null);
        }

        public Layout(List<PaneLayout> panes, int focusedIndex, DockTree dock) {
            this(panes, focusedIndex, dock, -1);
        }

        /** The pane that was maximized, or {@code null} when none was. */
        PaneLayout maximizedPane() {
            return maximizedIndex >= 0 && maximizedIndex < panes.size() ? panes.get(maximizedIndex) : null;
        }

        Layout(List<PaneLayout> panes) {
            this(panes, -1);
        }

        /** The panes of the dock area (neither detached nor minimized), in the order they were persisted. */
        public List<PaneLayout> dockedPanes() {
            return panes.stream()
                    .filter(pane -> pane.role() != PaneRole.DETACHED && !pane.isMinimized())
                    .toList();
        }

        /**
         * The pane each leaf of {@code tree} stands for, in the tree's depth-first order: a permanent
         * leaf's pane is the one playing its role, the docked leaves take the {@code DOCKED} panes in
         * order. Returns {@code null} when the tree does not fit these panes: a permanent leaf with no
         * pane, or a different number of docked leaves and panes.
         */
        public List<PaneLayout> leafPanes(DockTree tree) {
            List<PaneLayout> docked = dockedPanes();
            List<PaneLayout> spare = new ArrayList<>(
                    docked.stream().filter(pane -> pane.role() == PaneRole.DOCKED).toList());
            List<PaneLayout> result = new ArrayList<>();
            for (DockTree.Leaf leaf : tree.leaves()) {
                PaneLayout pane;
                if (leaf.isPrimary()) {
                    pane = docked.stream().filter(p -> p.role().name().equals(leaf.primary())).findFirst().orElse(null);
                } else {
                    pane = spare.isEmpty() ? null : spare.removeFirst();
                }
                if (pane == null) {
                    return null;
                }
                result.add(pane);
            }
            return spare.isEmpty() ? result : null;
        }

        public boolean isEmpty() {
            return panes.isEmpty();
        }

        /** The pane whose window had focus, or {@code null} when that is unknown. */
        PaneLayout focusedPane() {
            return focusedIndex >= 0 && focusedIndex < panes.size() ? panes.get(focusedIndex) : null;
        }

        /**
         * This layout reduced to what can be applied before any project has loaded: editor tabs
         * (whose files belong to the projects being reopened) are dropped, and detached, bottom or
         * minimized panes left without any tab are dropped with them.
         */
        Layout withoutEditors() {
            List<PaneLayout> kept = new ArrayList<>();
            Set<PaneLayout> dropped = Collections.newSetFromMap(new IdentityHashMap<>());
            int focused = -1;
            int maximized = -1;
            for (int i = 0; i < panes.size(); i++) {
                PaneLayout stripped = panes.get(i).withoutEditors();
                if (stripped.tabs().isEmpty() && !stripped.role().isPermanent()) {
                    dropped.add(panes.get(i));
                    continue;
                }
                // Dropping panes shifts the positions the focus and maximized indexes refer to.
                if (i == focusedIndex) {
                    focused = kept.size();
                }
                if (i == maximizedIndex) {
                    maximized = kept.size();
                }
                kept.add(stripped);
            }
            // A dropped docked pane leaves the area's tree as well, and the leaves after it move up,
            // as do the panes of the list: the anchors of the minimized panes follow, or are forgotten
            // with a dropped leaf or pane.
            DockTree pruned = null;
            List<PaneLayout> leafPanes = dock == null ? null : leafPanes(dock);
            if (leafPanes != null) {
                pruned = dock.retainLeaves(i -> !dropped.contains(leafPanes.get(i)));
            }
            for (int i = 0; i < kept.size(); i++) {
                PaneLayout pane = kept.get(i);
                PaneLayout remapped = pane;
                if (pane.isMinimized() && pane.minimized().hasAnchor()) {
                    int leaf = pane.minimized().anchorIndex();
                    int remappedLeaf = remapLeaf(leaf, leafPanes, dropped);
                    int remappedFar = remapLeaf(pane.minimized().anchorFar(), leafPanes, dropped);
                    int anchorPane = pane.minimized().anchorPane();
                    int remappedPane = PaneLayout.Minimized.NO_ANCHOR;
                    if (anchorPane >= 0 && anchorPane < panes.size() && !dropped.contains(panes.get(anchorPane))) {
                        remappedPane = 0;
                        for (int j = 0; j < anchorPane; j++) {
                            if (!dropped.contains(panes.get(j))) {
                                remappedPane++;
                            }
                        }
                    }
                    remapped = pane.withMinimized(pane.minimized().withAnchor(remappedLeaf, remappedFar, remappedPane));
                }
                if (pane.floatingOptions() != null && pane.floatingOptions().redockAnchor() != null) {
                    PaneLayout.FloatingOptions.RedockAnchor anchor = pane.floatingOptions().redockAnchor();
                    int leaf = remapLeaf(anchor.leafIndex(), leafPanes, dropped);
                    int far = remapLeaf(anchor.farLeafIndex(), leafPanes, dropped);
                    PaneLayout.FloatingOptions.RedockAnchor remappedAnchor = leaf >= 0 && far >= 0
                            ? new PaneLayout.FloatingOptions.RedockAnchor(
                                    leaf, far, anchor.side(), anchor.share()) : null;
                    remapped = remapped.withFloatingOptions(
                            pane.floatingOptions().withRedockAnchor(remappedAnchor));
                }
                kept.set(i, remapped);
            }
            return new Layout(kept, focused, pruned, maximized);
        }

        /** {@code leaf}'s index among the leaves that are not {@code dropped}, or {@link PaneLayout.Minimized#NO_ANCHOR}. */
        private static int remapLeaf(int leaf, List<PaneLayout> leafPanes, Set<PaneLayout> dropped) {
            if (leaf < 0 || leafPanes == null || leaf >= leafPanes.size() || dropped.contains(leafPanes.get(leaf))) {
                return PaneLayout.Minimized.NO_ANCHOR;
            }
            int remapped = 0;
            for (int j = 0; j < leaf; j++) {
                if (!dropped.contains(leafPanes.get(j))) {
                    remapped++;
                }
            }
            return remapped;
        }
    }

    /**
     * The layout of the whole session - every pane, its tabs and the windows they live in, across
     * all the projects that were open - or {@link Layout#EMPTY} when none is stored.
     */
    Layout getSessionLayout() {
        return readLayout(LAYOUT_SESSION_KEY, "");
    }

    /** Persists the layout of the whole session. */
    void setSessionLayout(Layout layout) {
        writeLayout(LAYOUT_SESSION_KEY, "", layout);
    }

    /** Whether a session layout has already been written. */
    public boolean hasSessionLayout() {
        return !prefs.node(LAYOUT_NODE).get(LAYOUT_SESSION_KEY, "").isBlank();
    }

    /** Whether any legacy per-project layout is still stored. */
    public boolean hasLegacyLayouts() {
        try {
            return prefs.node(LAYOUT_NODE).keys().length > 0;
        } catch (BackingStoreException ex) {
            return false;
        }
    }

    /** Reads the legacy layout of {@code projectPath}, falling back to the global legacy layout. */
    public Layout readLegacyLayout(String projectPath) {
        Layout layout = projectPath == null ? Layout.EMPTY
                : readLayout(expansionKey(projectPath), projectPath);
        return layout.isEmpty() ? readLayout(LAYOUT_LEGACY_GLOBAL_KEY, "") : layout;
    }

    /** Removes the legacy layout keys. */
    public void clearLegacyLayouts() {
        try {
            Preferences node = prefs.node(LAYOUT_NODE);
            for (String key : node.keys()) {
                node.remove(key);
            }
        } catch (BackingStoreException ex) {
            LOG.log(Level.WARNING, "Could not clear legacy layouts", ex);
        }
    }

    /** Installs the migrated session layout and persists it. */
    public void migrateSessionLayout(Layout layout) {
        setSessionLayout(layout);
    }

    private Layout readLayout(String key, String guard) {
        String raw = prefs.node(LAYOUT_NODE).get(key, "");
        if (raw.isBlank()) {
            return Layout.EMPTY;
        }
        String[] lines = raw.split("\n", -1);
        if (lines.length < 2) {
            return Layout.EMPTY;
        }
        // Line 0 is the guard (empty for the session layout, the project path for a legacy
        // per-project one) followed by the index of the focused pane and the tree of the dock area.
        // Layouts written before the focus index carry the guard alone; those written before docking
        // carry no tree, and the two per-column trees of an early docking version fail to parse.
        String[] header = lines[0].split(FIELD_SEP, -1);
        if (!guard.equals(header[0])) {
            return Layout.EMPTY;
        }
        List<PaneLayout> panes = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            PaneLayout pane = parsePane(lines[i]);
            if (pane != null) {
                panes.add(pane);
            }
        }
        if (panes.isEmpty()) {
            return Layout.EMPTY;
        }
        int focused = header.length > 1 ? Math.min(parseInt(header, 1), panes.size() - 1) : -1;
        DockTree dock = header.length > 2 ? DockTrees.parse(header[2]) : null;
        int maximized = header.length > 3 ? Math.min(parseInt(header, 3), panes.size() - 1) : -1;
        return new Layout(panes, Math.max(focused, -1), dock, Math.max(maximized, -1));
    }

    private void writeLayout(String key, String guard, Layout layout) {
        Preferences node = prefs.node(LAYOUT_NODE);
        if (layout == null || layout.isEmpty()) {
            node.remove(key);
        } else {
            StringBuilder sb = new StringBuilder(guard)
                    .append(FIELD_SEP).append(layout.focusedIndex())
                    .append(FIELD_SEP).append(layout.dock() == null ? "" : DockTrees.format(layout.dock()))
                    .append(FIELD_SEP).append(layout.maximizedIndex());
            for (PaneLayout pane : layout.panes()) {
                sb.append('\n').append(serialize(pane));
            }
            try {
                node.put(key, sb.toString());
            } catch (IllegalArgumentException ex) {
                // More than a preference holds: the layout kept before stays, and quitting goes on.
                LOG.log(Level.WARNING, "The layout is too long to be kept (" + sb.length() + " characters)", ex);
            }
        }
        flush();
    }

    /**
     * One line per pane: the role - followed by {@code #EDITOR} for a non-default editor pane kind,
     * and, for a minimized pane, by {@code @side@size@anchorLeaf@anchorSide@share@anchorPane@anchorFar} - then
     * the bounds, the active index, optional detached-window metadata and the tabs, tab-separated.
     */
    static String serialize(PaneLayout pane) {
        StringBuilder sb = new StringBuilder(pane.role().name());
        if (pane.kind() != PaneLayout.defaultKind(pane.role())) {
            sb.append(KIND_SEP).append(pane.kind().name());
        }
        PaneLayout.Minimized minimized = pane.minimized();
        if (minimized != null) {
            sb.append(MINIMIZED_SEP).append(minimized.side().name())
                    .append(MINIMIZED_SEP).append(minimized.size())
                    .append(MINIMIZED_SEP).append(minimized.anchorIndex())
                    .append(MINIMIZED_SEP).append(minimized.anchorSide() == null ? ANCHOR_INTO : minimized.anchorSide().name())
                    .append(MINIMIZED_SEP).append(minimized.anchorShare())
                    .append(MINIMIZED_SEP).append(minimized.anchorPane())
                    .append(MINIMIZED_SEP).append(minimized.anchorFar());
        }
        sb.append(FIELD_SEP).append(pane.x())
                .append(FIELD_SEP).append(pane.y())
                .append(FIELD_SEP).append(pane.width())
                .append(FIELD_SEP).append(pane.height())
                .append(FIELD_SEP).append(pane.activeIndex());
        if (pane.role() == PaneRole.DETACHED && pane.floatingOptions() != null) {
            PaneLayout.FloatingOptions options = pane.floatingOptions();
            sb.append(FIELD_SEP).append(WINDOW_OPTIONS)
                    .append(TAB_SEP).append(options.profileId() == null ? "" : options.profileId())
                    .append(TAB_SEP).append(options.decoration() == null ? "" : options.decoration().name())
                    .append(TAB_SEP).append(options.closePolicy().name())
                    .append(TAB_SEP).append(options.resizable())
                    .append(TAB_SEP).append(options.visible());
            if (options.redockAnchor() != null) {
                PaneLayout.FloatingOptions.RedockAnchor anchor = options.redockAnchor();
                sb.append(TAB_SEP).append(anchor.leafIndex())
                        .append(TAB_SEP).append(anchor.farLeafIndex())
                        .append(TAB_SEP).append(anchor.side().name())
                        .append(TAB_SEP).append(anchor.share());
            }
        }
        if (pane.role() == PaneRole.DETACHED && pane.groupId() != null) {
            sb.append(FIELD_SEP).append(GROUP_ID).append(TAB_SEP).append(pane.groupId().value());
        }
        for (TabEntry tab : pane.tabs()) {
            sb.append(FIELD_SEP).append(tab.kind().name())
                    .append(TAB_SEP).append(tab.id())
                    .append(TAB_SEP).append(tab.topParagraph())
                    .append(TAB_SEP).append(tab.caretParagraph())
                    .append(TAB_SEP).append(tab.caretColumn());
            if (tab.split() != null) {
                sb.append(TAB_SEP).append(tab.split().orientation().name())
                        .append(TAB_SEP).append(tab.split().topParagraph())
                        .append(TAB_SEP).append(tab.split().caretParagraph())
                        .append(TAB_SEP).append(tab.split().caretColumn());
            }
        }
        return sb.toString();
    }

    /** Parses one serialized pane line, returning {@code null} if it is malformed or unknown. */
    static PaneLayout parsePane(String line) {
        if (line.isBlank()) {
            return null;
        }
        String[] f = line.split(FIELD_SEP, -1);
        if (f.length < 6) {
            return null;
        }
        String[] head = f[0].split(MINIMIZED_SEP, -1);
        String[] roleAndKind = head[0].split(KIND_SEP, -1);
        if (roleAndKind[0].isBlank()) {
            return null;
        }
        String roleName = roleAndKind[0].trim();
        if (!roleName.matches("\\w+")) {
            return null;
        }
        PaneRole role = PaneRole.of(roleName);
        PaneKind kind = roleAndKind.length > 1 ? parseEnum(PaneKind.class, roleAndKind[1]) : null;
        PaneLayout.Minimized minimized = parseMinimized(role, head);
        int tabStart = 6;
        PaneLayout.FloatingOptions floatingOptions = null;
        if (role == PaneRole.DETACHED && f.length > tabStart && isWindowOptions(f[tabStart])) {
            floatingOptions = parseFloatingOptions(f[tabStart]);
            tabStart++;
        }
        DockGroupId groupId = null;
        if (role == PaneRole.DETACHED && f.length > tabStart && isGroupId(f[tabStart])) {
            groupId = parseGroupId(f[tabStart++]);
        }
        List<TabEntry> tabs = new ArrayList<>();
        for (int i = tabStart; i < f.length; i++) {
            TabEntry tab = parseTab(f[i]);
            if (tab != null) {
                tabs.add(tab);
            }
        }
        if (kind == null && role == PaneRole.DETACHED && !tabs.isEmpty()
                && tabs.stream().allMatch(tab -> tab.kind() == TabKind.EDITOR)) {
            // Older capture code omitted detached kind. Infer editor behavior only for an
            // all-editor group; mixed legacy groups conservatively retain their view default.
            kind = PaneKind.EDITOR;
        }
        int active = Math.min(parseInt(f, 5), tabs.size() - 1);
        if (tabs.isEmpty() && !role.isPermanent()) {
            // A detached or docked pane exists only for its tabs; without any it would restore as an
            // empty window or an empty split.
            return null;
        }
        return new PaneLayout(role, parseDouble(f, 1), parseDouble(f, 2),
                parseDouble(f, 3), parseDouble(f, 4), tabs, active, minimized, kind,
                floatingOptions, groupId);
    }

    private static boolean isWindowOptions(String field) {
        return WINDOW_OPTIONS.equals(field) || field.startsWith(WINDOW_OPTIONS + TAB_SEP);
    }

    private static boolean isGroupId(String field) {
        return GROUP_ID.equals(field) || field.startsWith(GROUP_ID + TAB_SEP);
    }

    private static DockGroupId parseGroupId(String field) {
        String[] parts = field.split(TAB_SEP, -1);
        if (parts.length != 2 || parts[1].isBlank()) {
            return null;
        }
        try {
            return DockGroupId.of(parts[1]);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static PaneLayout.FloatingOptions parseFloatingOptions(String field) {
        String[] parts = field.split(TAB_SEP, -1);
        String profileId = parts.length > 1 ? validProfileId(parts[1]) : null;
        WindowDecoration decoration = parts.length > 2
                ? parseEnum(WindowDecoration.class, parts[2]) : null;
        WindowClosePolicy closePolicy = parts.length > 3
                ? parseEnum(WindowClosePolicy.class, parts[3]) : null;
        boolean resizable = parts.length <= 4 || !"false".equals(parts[4]);
        boolean visible = parts.length <= 5 || !"false".equals(parts[5]);
        PaneLayout.FloatingOptions.RedockAnchor anchor = parseRedockAnchor(parts);
        return new PaneLayout.FloatingOptions(profileId, decoration, closePolicy, resizable, visible, anchor);
    }

    private static PaneLayout.FloatingOptions.RedockAnchor parseRedockAnchor(String[] parts) {
        if (parts.length != 10) {
            return null;
        }
        final int leaf;
        final int far;
        final double share;
        try {
            leaf = Integer.parseInt(parts[6].trim());
            far = Integer.parseInt(parts[7].trim());
            share = Double.parseDouble(parts[9].trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        Side side = parseEnum(Side.class, parts[8]);
        if (leaf < 0 || far < 0 || side == null
                || !Double.isFinite(share) || share <= 0 || share >= 1) {
            return null;
        }
        return new PaneLayout.FloatingOptions.RedockAnchor(leaf, far, side, share);
    }

    private static String validProfileId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        boolean valid = value.codePoints().noneMatch(character -> Character.isWhitespace(character)
                || Character.isISOControl(character) || character == ',');
        return valid ? value : null;
    }

    /**
     * The minimized state in the first field of a pane line
     * ({@code ROLE@side@size@anchorLeaf@anchorSide@share@anchorPane}, the anchor fields being
     * optional), or {@code null} for a pane that is not minimized - the editor and detached panes
     * never are.
     */
    private static PaneLayout.Minimized parseMinimized(PaneRole role, String[] head) {
        if (head.length < 3 || role.isMain() || role == PaneRole.DETACHED) {
            return null;
        }
        Side side = parseEnum(Side.class, head[1]);
        if (side == null) {
            return null;
        }
        int leaf = head.length > 3 ? parseInt(head, 3) : PaneLayout.Minimized.NO_ANCHOR;
        int pane = head.length > 6 ? parseInt(head, 6) : PaneLayout.Minimized.NO_ANCHOR;
        int far = head.length > 7 ? parseInt(head, 7) : PaneLayout.Minimized.NO_ANCHOR;
        boolean into = head.length > 4 && ANCHOR_INTO.equals(head[4].trim());
        Side anchorSide = head.length > 4 && !into ? parseEnum(Side.class, head[4]) : null;
        if (anchorSide == null && !into) {
            leaf = PaneLayout.Minimized.NO_ANCHOR;
            pane = PaneLayout.Minimized.NO_ANCHOR;
        }
        boolean anchored = leaf >= 0 || pane >= 0;
        return new PaneLayout.Minimized(side, parseDouble(head, 2), Math.max(leaf, -1),
                anchored ? anchorSide : null, parseDouble(head, 5), Math.max(pane, -1),
                leaf >= 0 ? Math.max(far, -1) : PaneLayout.Minimized.NO_ANCHOR);
    }

    /** Parses one serialized tab field, returning {@code null} if it is malformed or unknown. */
    private static TabEntry parseTab(String field) {
        if (field.isBlank()) {
            return null;
        }
        String[] p = field.split(TAB_SEP, -1);
        // Navigator tabs were persisted as NAVIGATOR before views generalised them.
        TabKind kind = p.length < 2 ? null
                : "NAVIGATOR".equals(p[0].trim()) ? TabKind.VIEW : parseEnum(TabKind.class, p[0]);
        if (kind == null || p[1].isBlank()) {
            return null;
        }
        Orientation orientation = p.length > 5 ? parseEnum(Orientation.class, p[5]) : null;
        SplitEntry split = orientation == null ? null
                : new SplitEntry(orientation, parseInt(p, 6), parseInt(p, 7), parseInt(p, 8));
        return new TabEntry(kind, p[1], parseInt(p, 2), parseInt(p, 3), parseInt(p, 4), split);
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String name) {
        try {
            return Enum.valueOf(type, name.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static int parseInt(String[] parts, int index) {
        if (index >= parts.length) {
            return 0;
        }
        try {
            return Integer.parseInt(parts[index].trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static double parseDouble(String[] parts, int index) {
        if (index >= parts.length) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(parts[index].trim());
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    // --- Detached-window geometry ------------------------------------------

    /** Returns valid {@code {x, y, width, height}}, centering on an attached screen if off-screen. */
    static double[] clampBounds(double x, double y, double width, double height) {
        Rectangle2D vb = screenUnion();
        double maxWidth = Math.max(1, vb.getWidth());
        double maxHeight = Math.max(1, vb.getHeight());
        double w = Double.isFinite(width) && width > 0
                ? Math.min(width, maxWidth) : Math.min(DEFAULT_DETACHED_WIDTH, maxWidth);
        double h = Double.isFinite(height) && height > 0
                ? Math.min(height, maxHeight) : Math.min(DEFAULT_DETACHED_HEIGHT, maxHeight);
        if (!Double.isFinite(x) || !Double.isFinite(y) || !isVisibleOnAnyScreen(x, y, w, h)) {
            x = vb.getMinX() + (vb.getWidth() - w) / 2;
            y = vb.getMinY() + (vb.getHeight() - h) / 2;
            if (!isVisibleOnAnyScreen(x, y, w, h)) {
                Rectangle2D fallback = Screen.getPrimary().getVisualBounds();
                x = fallback.getMinX() + (fallback.getWidth() - w) / 2;
                y = fallback.getMinY() + (fallback.getHeight() - h) / 2;
            }
        }
        return new double[]{x, y, w, h};
    }

}
