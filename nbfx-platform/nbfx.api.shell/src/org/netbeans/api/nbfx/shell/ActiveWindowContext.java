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

import javafx.beans.value.ObservableValue;
import javafx.collections.ObservableList;
import org.netbeans.api.nbfx.layout.DockGroupId;

/**
 * The shell's current window/group focus, published for products that build window-scoped actions
 * or context. The active window is never {@code null}; the active group may be {@code null} when no
 * dock group has focus. The active content itself is published separately through
 * {@code ActiveComponentContext}.
 *
 * <p>
 * Values update on the JavaFX Application Thread and are obtained from the global
 * {@code Lookup}. A window switch clears the group before publishing the new window, so the pair can
 * be transiently {@code window}/{@code null} but never carries the previous window's group.
 *
 * @since 1.24
 */
public interface ActiveWindowContext {

    /**
     * The active window; never {@code null}.
     *
     * @return the observable active window
     */
    ObservableValue<WindowId> activeWindow();

    /**
     * The active dock group, or {@code null} when no group has focus.
     *
     * @return the observable active group
     */
    ObservableValue<DockGroupId> activeGroup();

    /**
     * The live windows, MAIN first, in a stable order. The list is read-only and always contains at
     * least MAIN while a shell is running.
     *
     * @return the observable open-window list
     * @since 1.25
     */
    ObservableList<WindowId> openWindows();
}
