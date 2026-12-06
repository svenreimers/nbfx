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

import java.util.Objects;

/**
 * Fresh product content and current default options supplied by a {@link CustomWindowProvider}.
 * The shell merges persisted safe options and visibility before the first show.
 *
 * @param options current product defaults; kind must be {@link WindowKind#CUSTOM}
 * @param content freshly created, unattached product content
 * @since 1.19
 */
public record CustomWindowRestoration(WindowOptions options, WindowContent content) {

    public CustomWindowRestoration {
        options = Objects.requireNonNull(options, "options");
        content = Objects.requireNonNull(content, "content");
        if (options.kind() != WindowKind.CUSTOM) {
            throw new IllegalArgumentException("Custom windows require WindowKind.CUSTOM");
        }
        if (options.closePolicy() == WindowClosePolicy.REDOCK) {
            throw new IllegalArgumentException("Custom windows cannot redock content");
        }
    }
}
