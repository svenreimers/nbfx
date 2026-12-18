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

import java.util.Objects;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.theme.ThemeManager;
import org.netbeans.api.nbfx.theme.ThemePolicy;
import org.netbeans.api.nbfx.theme.ThemePolicyProvider;
import org.openide.util.Lookup;

/** Resolves and configures the standalone shell's product theme policy. */
final class WindowThemePolicy {

    private WindowThemePolicy() {
    }

    static ThemePolicy productPolicy(Lookup lookup, Product product) {
        Objects.requireNonNull(lookup, "lookup");
        if (product == null) {
            return null;
        }
        String policyId = product.themePolicyId();
        return ThemePolicyProvider.resolve(policyId, lookup).orElseThrow(
                () -> new IllegalStateException("No ThemePolicyProvider for product policy "
                        + policyId));
    }

    static void configure(ThemeManager manager, Lookup lookup, Product product) {
        Objects.requireNonNull(manager, "manager");
        ThemePolicy policy = productPolicy(lookup, product);
        if (policy != null) {
            manager.configure(policy);
        }
    }
}
