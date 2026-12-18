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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.netbeans.api.nbfx.product.Product;

/**
 * Immutable build-time metadata for one product variant. A variant selects existing NBM clusters
 * and kit modules for its distribution and carries the effective product metadata (base metadata
 * merged with the variant's overrides). It does not define modules, dependencies or a parallel
 * composition graph.
 *
 * @param id stable variant id, unique within its family
 * @param name display name for the variant
 * @param product effective runtime product metadata for this variant
 * @param clusters selected NBM cluster ids in declaration order
 * @param kits selected NBM kit module code names in declaration order
 */
public record ProductVariant(
        String id,
        String name,
        Product product,
        List<String> clusters,
        List<String> kits) {

    private static final Pattern CLUSTER = Pattern.compile(
            "nb\\.cluster\\.[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final Pattern KIT_MODULE = Pattern.compile(
            "[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*");

    public ProductVariant {
        id = requireId(id, "variant.id");
        name = ProductFamily.requireText(name, "variant.name");
        product = Objects.requireNonNull(product, "product");
        clusters = copyDistinct(clusters, "clusters");
        kits = copyDistinct(kits, "kits");
        if (clusters.isEmpty()) {
            throw new IllegalArgumentException("variant must select at least one NBM cluster");
        }
        for (String cluster : clusters) {
            requireCluster(cluster);
        }
        for (String kit : kits) {
            requireKit(kit);
        }
    }

    static String requireId(String value, String field) {
        String text = ProductFamily.requireText(value, field);
        if (!text.equals(text.trim())) {
            throw new IllegalArgumentException(field + " must not have surrounding whitespace");
        }
        if (text.chars().anyMatch(character -> Character.isWhitespace(character)
                || Character.isISOControl(character) || character == ',')) {
            throw new IllegalArgumentException(field + " must be an atomic id token");
        }
        return text;
    }

    static String requireCluster(String value) {
        Objects.requireNonNull(value, "cluster");
        if (!CLUSTER.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "must be an NBM cluster id such as nb.cluster.nbfx-platform");
        }
        return value;
    }

    static String requireKit(String value) {
        Objects.requireNonNull(value, "kit");
        if (!KIT_MODULE.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "must be an NBM module code name such as org.example.product.kit");
        }
        return value;
    }

    private static List<String> copyDistinct(List<String> values, String field) {
        Objects.requireNonNull(values, field);
        Set<String> seen = new HashSet<>();
        for (String value : values) {
            Objects.requireNonNull(value, field + " entry");
            if (value.isBlank()) {
                throw new IllegalArgumentException(field + " entries must not be blank");
            }
            if (!seen.add(value)) {
                throw new IllegalArgumentException("duplicate entry in " + field + ": " + value);
            }
        }
        return List.copyOf(values);
    }
}
