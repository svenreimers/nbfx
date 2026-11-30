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
package org.netbeans.api.nbfx.shell;

/**
 * Recreates product-owned custom content during session restore. Register one provider through
 * {@code Lookup} (for example with {@code @ServiceProvider}); at most one provider may support a given
 * {@link WindowId}. Methods are called on the JavaFX Application Thread.
 *
 * @since 1.19
 */
public interface CustomWindowProvider {

    /** Whether this provider owns the stable custom-window identity. */
    boolean supports(WindowId id);

    /**
     * Creates fresh content and current default options for a persisted window. The content root must
     * be unattached; {@code state} contains the best-effort opaque payload and layout snapshot last
     * observed from {@link WindowContent#saveState()}. Either value may be {@code null} or stale, and
     * they may come from different saves, so implementations must tolerate that. The shell passes the
     * layout through unchanged and does not interpret it. The shell owns the returned content's host
     * lifecycle.
     */
    CustomWindowRestoration restore(WindowId id, WindowContentState state);
}
