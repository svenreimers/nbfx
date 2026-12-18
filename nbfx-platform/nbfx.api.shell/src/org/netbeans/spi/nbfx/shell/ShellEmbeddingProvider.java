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
package org.netbeans.spi.nbfx.shell;

import org.netbeans.api.nbfx.shell.ShellEmbedding;
import org.openide.util.Lookup;

/**
 * Platform-runtime factory for embedded shell instances. The platform shell module registers one
 * no-argument implementation; exactly one provider is required and priorities or superseding are
 * not supported. Custom embedded shells still use a {@link org.netbeans.api.nbfx.shell.ShellProvider}
 * frame, not a second provider.
 *
 * @since 1.31
 */
@FunctionalInterface
public interface ShellEmbeddingProvider {

    /**
     * Creates the embedded shell over {@code lookup}. Called on the JavaFX Application Thread.
     *
     * @param lookup composition lookup
     * @return the embedded shell, never {@code null}
     */
    ShellEmbedding open(Lookup lookup);
}
