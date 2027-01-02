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
package org.netbeans.api.nbfx.docking;

import org.netbeans.api.nbfx.layout.PresentationId;

/**
 * Creates the presentation host for a dock group. Built-in providers exist for the
 * {@code nbfx} presentation ids; products register providers for additional presentation ids.
 * <p>
 * Providers are discovered as services in the JavaFX/platform lookup by the dock runtime and are
 * called on the JavaFX Application Thread.
 *
 * @since 1.1
 */
public interface PresentationProvider {

    /** The presentation identity this provider creates hosts for. */
    PresentationId id();

    /**
     * Creates a host for {@code context}. The host starts empty; the dock runtime adds group
     * content afterwards.
     *
     * @param context the group and presentation to create the host for
     * @return a new host, never {@code null}
     */
    DockHost createHost(PresentationContext context);
}
