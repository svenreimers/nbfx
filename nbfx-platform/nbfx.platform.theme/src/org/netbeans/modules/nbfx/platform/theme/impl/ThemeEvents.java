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
package org.netbeans.modules.nbfx.platform.theme.impl;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Internal notification that the legacy theme engine's effective theme or mode changed. The
 * ThemeManager listens here so the static NbfxTheme adapter and the new observable stay in sync.
 */
public final class ThemeEvents {

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private ThemeEvents() {
    }

    public static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    public static void fire() {
        for (Runnable listener : LISTENERS) {
            listener.run();
        }
    }
}
