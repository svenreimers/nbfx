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
package org.netbeans.modules.nbfx.platform.product;

import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.netbeans.api.nbfx.product.AboutInfo;
import org.netbeans.api.nbfx.product.DesktopAssociation;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.product.ProductIcons;
import org.netbeans.api.nbfx.product.ProductIdentity;
import org.netbeans.api.nbfx.product.ProductStyle;
import org.netbeans.api.nbfx.resources.ResourceRef;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

/**
 * Loads the immutable {@code product.yaml} descriptor into a validated {@link Product}.
 * <p>
 * The descriptor is the single product metadata source. Resource paths are relative to the
 * product's module/owner id ({@link ProductIdentity#id()}), and every required policy/layout/shell
 * id is validated by the {@link Product} constructor. Unknown keys, duplicate keys, wrong types and
 * malformed values fail with the descriptor source name and key path.
 */
public final class ProductDescriptorLoader {

    /** The descriptor schema version understood by this loader. */
    public static final int SCHEMA_VERSION = 1;

    private static final Set<String> ROOT_KEYS = Set.of(
            "schema", "id", "name", "version", "vendor", "license", "website", "copyright",
            "defaults", "icons", "style", "about", "associations");
    private static final Set<String> DEFAULT_KEYS = Set.of(
            "theme", "layout", "shell", "chromeProfile");
    private static final Set<String> ICON_KEYS = Set.of("window", "aboutLogo", "installer");
    private static final Set<String> STYLE_KEYS = Set.of(
            "stylesheets", "tokenResources", "rootStyleClasses");
    private static final Set<String> ABOUT_KEYS = Set.of(
            "description", "credits", "notices", "support");
    private static final Set<String> ASSOCIATION_KEYS = Set.of(
            "extension", "mimeType", "uriScheme", "actionId");

    private ProductDescriptorLoader() {
    }

    /**
     * Loads a descriptor file.
     *
     * @param path path to the descriptor
     * @return the validated product
     * @throws IOException when the file cannot be read
     * @throws IllegalArgumentException when the descriptor is malformed
     */
    public static Product load(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return load(reader, path.toString());
        }
    }

    /**
     * Loads a descriptor from a reader.
     *
     * @param reader descriptor source
     * @param sourceName source name used in diagnostics
     * @return the validated product
     * @throws IOException when the reader fails
     * @throws IllegalArgumentException when the descriptor is malformed
     */
    public static Product load(Reader reader, String sourceName) throws IOException {
        Objects.requireNonNull(reader, "reader");
        String source = sourceName == null || sourceName.isBlank()
                ? "<descriptor>" : sourceName;
        Object document = readDocument(reader, source);
        Map<String, Object> root = mapping(document, source, "$", ROOT_KEYS);
        Object schemaValue = required(root, "schema", source, "$.schema");
        if (!(schemaValue instanceof Integer schema)) {
            throw error(source, "$.schema", "must be the integer " + SCHEMA_VERSION);
        }
        if (schema != SCHEMA_VERSION) {
            throw error(source, "$.schema", "unsupported schema " + schema + " (expected "
                    + SCHEMA_VERSION + ")");
        }

        ProductIdentity identity = identity(root, source);
        String module = identity.id();
        ProductIcons icons = icons(root, module, source);
        ProductStyle style = style(root, module, source);

        Map<String, Object> defaults = mapping(
                required(root, "defaults", source, "$.defaults"),
                source, "$.defaults", DEFAULT_KEYS);
        String theme = requiredString(defaults, "theme", source, "$.defaults.theme");
        String layout = requiredString(defaults, "layout", source, "$.defaults.layout");
        String shell = requiredString(defaults, "shell", source, "$.defaults.shell");
        String chromeProfile = requiredString(
                defaults, "chromeProfile", source, "$.defaults.chromeProfile");

        AboutInfo about = about(root, module, source);
        List<DesktopAssociation> associations = associations(root, source);

        try {
            return new Product(identity, icons, style, theme, layout, shell, chromeProfile,
                    associations, about);
        } catch (IllegalArgumentException ex) {
            throw error(source, "$", ex.getMessage(), ex);
        }
    }

    private static Object readDocument(Reader reader, String source) throws IOException {
        LoadSettings settings = LoadSettings.builder()
                .setLabel(source)
                .setAllowDuplicateKeys(false)
                .setAllowRecursiveKeys(false)
                .setMaxAliasesForCollections(0)
                .setParseComments(false)
                .build();
        Load load = new Load(settings);
        try {
            List<Object> documents = new ArrayList<>();
            for (Object document : load.loadAllFromReader(reader)) {
                documents.add(document);
            }
            if (documents.isEmpty() || documents.getFirst() == null) {
                throw error(source, "$", "descriptor is empty");
            }
            if (documents.size() > 1) {
                throw error(source, "$", "only one YAML document is allowed");
            }
            return documents.getFirst();
        } catch (YamlEngineException ex) {
            throw error(source, "$", "invalid YAML: " + ex.getMessage(), ex);
        }
    }

    private static ProductIdentity identity(Map<String, Object> root, String source) {
        String id = requiredString(root, "id", source, "$.id");
        String name = requiredString(root, "name", source, "$.name");
        String version = requiredString(root, "version", source, "$.version");
        String vendor = optionalString(root, "vendor", source, "$.vendor");
        String license = optionalString(root, "license", source, "$.license");
        URI website = optionalUri(root, "website", source, "$.website");
        String copyright = optionalString(root, "copyright", source, "$.copyright");
        try {
            return new ProductIdentity(id, name, version, vendor, license, website, copyright);
        } catch (IllegalArgumentException ex) {
            throw error(source, "$", ex.getMessage(), ex);
        }
    }

    private static ProductIcons icons(Map<String, Object> root, String module, String source) {
        Map<String, Object> icons = optionalMapping(
                root, "icons", source, "$.icons", ICON_KEYS);
        List<ResourceRef> window = resourceList(
                icons, "window", module, source, "$.icons.window");
        ResourceRef aboutLogo = optionalResource(
                icons, "aboutLogo", module, source, "$.icons.aboutLogo");
        List<ResourceRef> installer = resourceList(
                icons, "installer", module, source, "$.icons.installer");
        return new ProductIcons(window, aboutLogo, installer);
    }

    private static ProductStyle style(Map<String, Object> root, String module, String source) {
        Map<String, Object> style = optionalMapping(
                root, "style", source, "$.style", STYLE_KEYS);
        List<ResourceRef> stylesheets = resourceList(
                style, "stylesheets", module, source, "$.style.stylesheets");
        List<ResourceRef> tokens = resourceList(
                style, "tokenResources", module, source, "$.style.tokenResources");
        List<String> rootClasses = stringList(
                style, "rootStyleClasses", source, "$.style.rootStyleClasses");
        for (int i = 0; i < rootClasses.size(); i++) {
            String value = rootClasses.get(i);
            if (value.isBlank() || value.chars().anyMatch(Character::isWhitespace)) {
                throw error(source, "$.style.rootStyleClasses[" + i + "]",
                        "must be a non-blank CSS style class token");
            }
        }
        return new ProductStyle(stylesheets, tokens, rootClasses);
    }

    private static AboutInfo about(Map<String, Object> root, String module, String source) {
        Map<String, Object> about = optionalMapping(
                root, "about", source, "$.about", ABOUT_KEYS);
        String description = optionalString(
                about, "description", source, "$.about.description");
        List<String> credits = stringList(about, "credits", source, "$.about.credits");
        List<ResourceRef> notices = resourceList(
                about, "notices", module, source, "$.about.notices");
        URI support = optionalUri(about, "support", source, "$.about.support");
        return new AboutInfo(description == null ? "" : description, credits, notices, support);
    }

    private static List<DesktopAssociation> associations(Map<String, Object> root,
            String source) {
        List<?> values = optionalList(root, "associations", source, "$.associations");
        List<DesktopAssociation> result = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            String path = "$.associations[" + i + "]";
            Map<String, Object> entry = mapping(values.get(i), source, path, ASSOCIATION_KEYS);
            String extension = optionalString(entry, "extension", source, path + ".extension");
            String mimeType = optionalString(entry, "mimeType", source, path + ".mimeType");
            String uriScheme = optionalString(entry, "uriScheme", source, path + ".uriScheme");
            String actionId = requiredString(
                    entry, "actionId", source, path + ".actionId");
            try {
                result.add(new DesktopAssociation(extension, mimeType, uriScheme, actionId));
            } catch (IllegalArgumentException ex) {
                throw error(source, path, ex.getMessage(), ex);
            }
        }
        return List.copyOf(result);
    }

    private static Map<String, Object> optionalMapping(Map<String, Object> map, String key,
            String source, String path, Set<String> allowed) {
        if (!map.containsKey(key) || map.get(key) == null) {
            return Map.of();
        }
        return mapping(map.get(key), source, path, allowed);
    }

    private static Map<String, Object> mapping(Object value, String source, String path,
            Set<String> allowed) {
        if (!(value instanceof Map<?, ?> raw)) {
            throw error(source, path, "must be a mapping");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw error(source, path, "mapping keys must be strings");
            }
            if (!allowed.contains(key)) {
                throw error(source, path, "unknown key '" + key + "'");
            }
            result.put(key, entry.getValue());
        }
        return result;
    }

    private static List<?> optionalList(Map<String, Object> map, String key, String source,
            String path) {
        if (!map.containsKey(key) || map.get(key) == null) {
            return List.of();
        }
        Object value = map.get(key);
        if (!(value instanceof List<?> list)) {
            throw error(source, path, "must be a list");
        }
        return list;
    }

    private static List<String> stringList(Map<String, Object> map, String key, String source,
            String path) {
        List<?> values = optionalList(map, key, source, path);
        List<String> result = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            Object value = values.get(i);
            if (!(value instanceof String text)) {
                throw error(source, path + "[" + i + "]", "must be a string");
            }
            result.add(text);
        }
        return List.copyOf(result);
    }

    private static List<ResourceRef> resourceList(Map<String, Object> map, String key,
            String module, String source, String path) {
        List<?> values = optionalList(map, key, source, path);
        List<ResourceRef> result = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            result.add(resource(values.get(i), module, source, path + "[" + i + "]"));
        }
        return List.copyOf(result);
    }

    private static ResourceRef optionalResource(Map<String, Object> map, String key,
            String module, String source, String path) {
        if (!map.containsKey(key) || map.get(key) == null) {
            return null;
        }
        return resource(map.get(key), module, source, path);
    }

    private static ResourceRef resource(Object value, String module, String source, String path) {
        if (!(value instanceof String text)) {
            throw error(source, path, "must be a module-relative path string");
        }
        try {
            return ResourceRef.of(module, text);
        } catch (IllegalArgumentException ex) {
            throw error(source, path, ex.getMessage(), ex);
        }
    }

    private static Object required(Map<String, Object> map, String key, String source,
            String path) {
        if (!map.containsKey(key) || map.get(key) == null) {
            throw error(source, path, "is required");
        }
        return map.get(key);
    }

    private static String requiredString(Map<String, Object> map, String key, String source,
            String path) {
        Object value = required(map, key, source, path);
        if (!(value instanceof String text)) {
            throw error(source, path, "must be a string");
        }
        if (text.isBlank()) {
            throw error(source, path, "must not be blank");
        }
        return text;
    }

    private static String optionalString(Map<String, Object> map, String key, String source,
            String path) {
        if (!map.containsKey(key) || map.get(key) == null) {
            return null;
        }
        Object value = map.get(key);
        if (!(value instanceof String text)) {
            throw error(source, path, "must be a string");
        }
        return text.isBlank() ? null : text;
    }

    private static URI optionalUri(Map<String, Object> map, String key, String source,
            String path) {
        String text = optionalString(map, key, source, path);
        if (text == null) {
            return null;
        }
        try {
            URI uri = URI.create(text);
            if (!uri.isAbsolute()) {
                throw error(source, path, "must be an absolute URI");
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            if (ex instanceof DescriptorException) {
                throw ex;
            }
            throw error(source, path, "must be a valid absolute URI: " + ex.getMessage(), ex);
        }
    }

    private static DescriptorException error(String source, String path, String message) {
        return new DescriptorException(source + ": " + path + ": " + message);
    }

    private static DescriptorException error(String source, String path, String message,
            Throwable cause) {
        return new DescriptorException(source + ": " + path + ": " + message, cause);
    }

    /** A descriptor validation failure; an {@link IllegalArgumentException}. */
    public static final class DescriptorException extends IllegalArgumentException {

        private static final long serialVersionUID = 1L;

        DescriptorException(String message) {
            super(message);
        }

        DescriptorException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
