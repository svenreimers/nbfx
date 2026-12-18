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
package org.netbeans.api.nbfx.theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.openide.util.Lookup;

/**
 * Supplies an immutable product theme policy through NBM service lookup. Products register one
 * public no-argument implementation with
 * {@code @ServiceProvider(service = ThemePolicyProvider.class)}. Priorities and superseding are
 * unsupported.
 *
 * @since 1.0
 */
@FunctionalInterface
public interface ThemePolicyProvider {

    /** Returns the provider's nonnull immutable policy. */
    ThemePolicy policy();

    /**
     * Resolves exactly one policy with {@code policyId}. Zero matching providers yields empty; a
     * null policy/provider or multiple matching providers is an error.
     *
     * @param policyId stable policy id named by product metadata
     * @param lookup lookup containing policy providers
     * @return the matching policy, if registered
     */
    static Optional<ThemePolicy> resolve(String policyId, Lookup lookup) {
        Objects.requireNonNull(policyId, "policyId");
        if (policyId.isBlank()) {
            throw new IllegalArgumentException("policyId must not be blank");
        }
        Objects.requireNonNull(lookup, "lookup");
        List<ThemePolicy> matches = new ArrayList<>();
        for (ThemePolicyProvider provider : lookup.lookupAll(ThemePolicyProvider.class)) {
            if (provider == null) {
                throw new IllegalStateException("ThemePolicyProvider lookup contains null");
            }
            ThemePolicy policy = provider.policy();
            if (policy == null) {
                throw new IllegalStateException("ThemePolicyProvider "
                        + provider.getClass().getName() + " returned null");
            }
            if (policy.id().equals(policyId)) {
                matches.add(policy);
            }
        }
        if (matches.size() > 1) {
            throw new IllegalStateException("Exactly one ThemePolicyProvider is allowed for "
                    + policyId + "; found " + matches.size());
        }
        return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
    }
}
