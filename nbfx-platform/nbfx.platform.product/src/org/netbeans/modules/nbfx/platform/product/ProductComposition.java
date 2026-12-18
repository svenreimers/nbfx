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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.product.ProductProvider;
import org.openide.util.Lookup;

/**
 * Resolves the optional product of a distribution. The neutral platform path has no product; a
 * product-native distribution has exactly one {@link ProductProvider}. Duplicate providers and null
 * products remain startup errors through {@link ProductProvider#resolve(Lookup)}.
 */
public final class ProductComposition {

    private ProductComposition() {
    }

    /**
     * Resolves zero or one product from {@code lookup}.
     *
     * @param lookup lookup containing product providers
     * @return the product, or empty for the neutral platform path
     * @throws IllegalStateException when there is more than one provider or the single provider
     *         returns null
     */
    public static Optional<Product> resolve(Lookup lookup) {
        Objects.requireNonNull(lookup, "lookup");
        List<ProductProvider> providers = new ArrayList<>(
                lookup.lookupAll(ProductProvider.class));
        if (providers.isEmpty()) {
            return Optional.empty();
        }
        if (providers.size() > 1) {
            throw new IllegalStateException("Exactly one ProductProvider is allowed; found "
                    + providers.size());
        }
        return Optional.of(ProductProvider.resolve(lookup));
    }
}
