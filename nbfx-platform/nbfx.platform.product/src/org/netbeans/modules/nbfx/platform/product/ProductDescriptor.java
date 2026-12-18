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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.netbeans.api.nbfx.product.Product;

/**
 * A parsed product descriptor: the base product metadata and, optionally, its family and build-time
 * variant selections. Single-product descriptors have no family and no variants.
 *
 * @param product base product metadata
 * @param family product family metadata, or {@code null} for a single-product descriptor
 * @param variants variant metadata in declaration order; empty for a single-product descriptor
 */
public record ProductDescriptor(Product product, ProductFamily family, List<ProductVariant> variants) {

    public ProductDescriptor {
        product = Objects.requireNonNull(product, "product");
        variants = List.copyOf(Objects.requireNonNull(variants, "variants"));
        if ((family == null) != variants.isEmpty()) {
            throw new IllegalArgumentException("family and variants must be defined together");
        }
        String duplicate = variants.stream()
                .collect(Collectors.groupingBy(ProductVariant::id, Collectors.counting()))
                .entrySet().stream()
                .filter(entry -> entry.getValue() > 1)
                .map(entry -> entry.getKey())
                .findFirst().orElse(null);
        if (duplicate != null) {
            throw new IllegalArgumentException("Duplicate variant id '" + duplicate + "'");
        }
    }

    /** Whether this descriptor declares a product family with variants. */
    public boolean hasVariants() {
        return !variants.isEmpty();
    }

    /** Finds a variant by its stable id. */
    public Optional<ProductVariant> findVariant(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return variants.stream().filter(variant -> variant.id().equals(id)).findFirst();
    }

    /**
     * Resolves a required variant id with an actionable failure listing the available ids.
     *
     * @param id variant id to select
     * @return the selected variant
     * @throws IllegalArgumentException when the descriptor has no variants or the id is unknown
     */
    public ProductVariant requireVariant(String id) {
        Objects.requireNonNull(id, "id");
        if (!hasVariants()) {
            throw new IllegalArgumentException("descriptor defines no variants");
        }
        return findVariant(id).orElseThrow(() -> new IllegalArgumentException(
                "Unknown variant '" + id + "' (available: "
                        + variants.stream().map(ProductVariant::id)
                                .collect(Collectors.joining(", ")) + ")"));
    }
}
