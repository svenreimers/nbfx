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
package org.netbeans.api.nbfx.status;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.nbfx.layer.LayerInstances;
import org.netbeans.api.nbfx.layer.LayerPaths;
import org.netbeans.api.nbfx.layer.LayerRegistration;
import org.openide.util.Lookup;

/**
 * Discovers the {@link StatusElement}s registered under {@code NbFx/Status} in the module layer.
 * <p>
 * The layer entry is authoritative for the id, alignment, position, scope and target; the element
 * supplies the node and lifecycle. Discovery ({@link #discover()}) reads metadata only and never
 * creates an element. {@link #load(StatusHost)} instantiates and initializes the elements for one
 * status host; a new call creates fresh elements, so each window, area, group or content can own and
 * dispose its own set.
 *
 * @since 1.2
 */
public final class StatusElementRegistry {

    private static final Logger LOG = Logger.getLogger(StatusElementRegistry.class.getName());

    private StatusElementRegistry() {
    }

    /**
     * Discovers and orders all registered status elements without creating them. Reads the
     * configuration filesystem, so it must be called once the platform is initialized; it does not
     * touch the JavaFX toolkit.
     *
     * @return the registrations, ordered by slot, position and id
     */
    public static List<StatusElementSpec> discover() {
        return read(LayerInstances.registrations(LayerPaths.STATUS, StatusElement.class));
    }

    /**
     * Discovers the registered status elements applicable to {@code host}: elements of the same
     * scope whose target is empty or equals the host target.
     *
     * @param host the status host
     * @return the matching registrations, ordered by slot, position and id
     * @since 1.3
     */
    public static List<StatusElementSpec> discover(StatusHost host) {
        Objects.requireNonNull(host, "host");
        return select(discover(), host);
    }

    /**
     * Instantiates and orders the registered status elements for the generic window host,
     * initializing each with the global lookup.
     *
     * @return the elements, ordered by slot, position and id
     */
    public static List<StatusElementEntry> load() {
        return load(StatusHost.window());
    }

    /**
     * Instantiates and orders the registered status elements for {@code host}, initializing each
     * with the global lookup.
     *
     * @param host the status host
     * @return the elements, ordered by slot, position and id
     * @since 1.3
     */
    public static List<StatusElementEntry> load(StatusHost host) {
        return load(host, List.of(), Lookup.getDefault());
    }

    /**
     * Instantiates and orders the registered status elements for the generic window host,
     * initializing each with {@code services}.
     *
     * @param services the shell lookup passed to each element
     * @return the elements, ordered by slot, position and id
     */
    public static List<StatusElementEntry> load(Lookup services) {
        return load(StatusHost.window(), List.of(), services);
    }

    /**
     * Instantiates and orders the registered status elements for {@code host}, initializing each
     * with {@code services}.
     *
     * @param host     the status host
     * @param services the shell or host lookup passed to each element
     * @return the elements, ordered by slot, position and id
     * @since 1.3
     */
    public static List<StatusElementEntry> load(StatusHost host, Lookup services) {
        return load(host, List.of(), services);
    }

    /**
     * Instantiates the registered status elements matching the generic window host and merges
     * {@code additional} (elements a window creates programmatically and keeps a reference to),
     * initializing every element with {@code services}.
     *
     * @param additional extra elements to include
     * @param services   the shell lookup passed to each element
     * @return all elements, ordered by slot, position and id
     */
    public static List<StatusElementEntry> load(List<StatusElement> additional, Lookup services) {
        return load(StatusHost.window(), additional, services);
    }

    /**
     * Instantiates the registered status elements matching {@code host} and merges
     * {@code additional} (elements a host creates programmatically and keeps a reference to),
     * initializing every element with {@code host} and {@code services}.
     *
     * @param host       the status host
     * @param additional extra elements to include
     * @param services   the shell or host lookup passed to each element
     * @return all elements, ordered by slot, position and id
     * @since 1.3
     */
    public static List<StatusElementEntry> load(StatusHost host, List<StatusElement> additional,
            Lookup services) {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(additional, "additional");
        Objects.requireNonNull(services, "services");
        List<StatusElementEntry> elements = new ArrayList<>();
        for (StatusElement element : additional) {
            element.init(host, services);
            elements.add(new StatusElementEntry(element.getId(), element.alignment(),
                    element.position(), element));
        }
        for (StatusElementSpec spec : select(discover(), host)) {
            StatusElement element = instantiate(spec);
            if (element == null) {
                continue;
            }
            element.init(host, services);
            elements.add(new StatusElementEntry(spec.id(), spec.alignment(), spec.position(),
                    element));
        }
        return sortEntries(elements);
    }

    /** Selects the specs matching {@code host}, preserving stable order. */
    static List<StatusElementSpec> select(List<StatusElementSpec> specs, StatusHost host) {
        Objects.requireNonNull(specs, "specs");
        Objects.requireNonNull(host, "host");
        List<StatusElementSpec> selected = new ArrayList<>();
        for (StatusElementSpec spec : specs) {
            if (spec.scope() == host.scope()
                    && (spec.target().isEmpty() || spec.target().equals(host.target()))) {
                selected.add(spec);
            }
        }
        return sort(selected);
    }

    /** Reads the registrations of {@code registrations} into metadata specs. */
    static List<StatusElementSpec> read(
            Iterable<LayerRegistration<StatusElement>> registrations) {
        List<StatusElementSpec> elements = new ArrayList<>();
        for (LayerRegistration<StatusElement> registration : registrations) {
            StatusAlignment alignment = parseAlignment(
                    registration.attribute("alignment"), StatusAlignment.LEFT);
            int position = parsePosition(registration.attribute("position"), 0);
            Object scopeAttribute = registration.attribute("scope");
            StatusScope scope = parseScope(scopeAttribute);
            if (scope == null) {
                LOG.warning("Ignoring status element " + registration.id()
                        + " with unknown scope: " + scopeAttribute);
                continue;
            }
            String target = parseTarget(registration.attribute("target"));
            if (target == null) {
                LOG.warning("Ignoring status element " + registration.id()
                        + " with invalid target: " + registration.attribute("target"));
                continue;
            }
            elements.add(new StatusElementSpec(registration.id(), alignment, position,
                    registration.type(), scope, target));
        }
        return sort(elements);
    }

    /** Orders elements by slot, then position, then id, so the layout is stable. */
    static List<StatusElementSpec> sort(List<StatusElementSpec> elements) {
        List<StatusElementSpec> sorted = new ArrayList<>(elements);
        sorted.sort(Comparator
                .comparingInt((StatusElementSpec element) -> element.alignment().ordinal())
                .thenComparingInt(StatusElementSpec::position)
                .thenComparing(StatusElementSpec::id));
        return List.copyOf(sorted);
    }

    private static List<StatusElementEntry> sortEntries(List<StatusElementEntry> elements) {
        List<StatusElementEntry> sorted = new ArrayList<>(elements);
        sorted.sort(Comparator
                .comparingInt((StatusElementEntry element) -> element.alignment().ordinal())
                .thenComparingInt(StatusElementEntry::position)
                .thenComparing(StatusElementEntry::id));
        return List.copyOf(sorted);
    }

    private static StatusElement instantiate(StatusElementSpec spec) {
        try {
            return spec.type().getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | LinkageError | SecurityException ex) {
            LOG.log(Level.WARNING, "Cannot create status element " + spec.type().getName()
                    + " for " + spec.id(), ex);
            return null;
        }
    }

    private static StatusScope parseScope(Object value) {
        if (value == null) {
            return StatusScope.WINDOW;
        }
        if (value instanceof String name) {
            try {
                return StatusScope.valueOf(name);
            } catch (IllegalArgumentException ex) {
                LOG.warning("Unknown status scope: " + name);
            }
        }
        return null;
    }

    private static String parseTarget(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof String target && (target.isEmpty() || StatusTokens.isToken(target))) {
            return target;
        }
        return null;
    }

    private static StatusAlignment parseAlignment(Object value, StatusAlignment fallback) {
        if (value instanceof String name) {
            try {
                return StatusAlignment.valueOf(name);
            } catch (IllegalArgumentException ex) {
                LOG.warning("Unknown status alignment: " + name);
            }
        }
        return fallback;
    }

    private static int parsePosition(Object value, int fallback) {
        return value instanceof Integer position ? position : fallback;
    }
}
