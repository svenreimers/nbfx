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
import java.util.Optional;
import org.junit.Test;
import org.netbeans.api.nbfx.product.AboutInfo;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.product.ProductIdentity;
import org.netbeans.api.nbfx.product.ProductIcons;
import org.netbeans.api.nbfx.product.ProductProvider;
import org.netbeans.api.nbfx.product.ProductStyle;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Optional runtime product resolution with exactly-one provider semantics. */
public class ProductCompositionTest {

    @Test
    public void resolvesZeroOrOneProduct() {
        assertEquals(Optional.empty(), ProductComposition.resolve(Lookup.EMPTY));

        Product product = sample();
        assertSame(product, ProductComposition.resolve(
                Lookups.fixed((ProductProvider) () -> product)).orElseThrow());
    }

    @Test
    public void rejectsDuplicateProvidersAndNullProducts() {
        Product product = sample();
        ProductProvider first = () -> product;
        ProductProvider second = () -> product;
        IllegalStateException duplicate = assertThrows(IllegalStateException.class,
                () -> ProductComposition.resolve(Lookups.fixed(first, second)));
        assertTrue(duplicate.getMessage(), duplicate.getMessage().contains("found 2"));

        ProductProvider invalid = () -> null;
        IllegalStateException nullProduct = assertThrows(IllegalStateException.class,
                () -> ProductComposition.resolve(Lookups.fixed(invalid)));
        assertTrue(nullProduct.getMessage(), nullProduct.getMessage().contains("returned null"));
    }

    private static Product sample() {
        return new Product(
                new ProductIdentity("example", "Example", "1.0", null, null, null, null),
                new ProductIcons(List.of(), null, List.of()),
                new ProductStyle(List.of(), List.of(), List.of()),
                "theme.default", "example.default", "shell.default", "chrome.default",
                List.of(), new AboutInfo("", List.of(), List.of(), null));
    }
}
