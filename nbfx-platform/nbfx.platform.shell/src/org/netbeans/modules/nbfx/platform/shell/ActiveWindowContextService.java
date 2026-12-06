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

import java.util.List;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.shell.ActiveWindowContext;
import org.netbeans.api.nbfx.shell.SessionWindowState;
import org.netbeans.api.nbfx.shell.WindowId;
import org.openide.util.lookup.ServiceProvider;

/** Default service publishing the shell focus policy to products. */
@ServiceProvider(service = ActiveWindowContext.class)
public final class ActiveWindowContextService implements ActiveWindowContext {

    private final ObjectProperty<WindowId> activeWindow =
            new SimpleObjectProperty<>(this, "activeWindow", SessionWindowState.MAIN_ID);
    private final ObjectProperty<DockGroupId> activeGroup =
            new SimpleObjectProperty<>(this, "activeGroup");
    private final ObservableList<WindowId> openWindows =
            FXCollections.observableArrayList(SessionWindowState.MAIN_ID);
    private final ObservableList<WindowId> openWindowsView =
            FXCollections.unmodifiableObservableList(openWindows);

    @Override
    public ObservableValue<WindowId> activeWindow() {
        return activeWindow;
    }

    @Override
    public ObservableValue<DockGroupId> activeGroup() {
        return activeGroup;
    }

    @Override
    public ObservableList<WindowId> openWindows() {
        return openWindowsView;
    }

    void setActiveWindow(WindowId window) {
        activeWindow.set(window == null ? SessionWindowState.MAIN_ID : window);
    }

    void setActiveGroup(DockGroupId group) {
        activeGroup.set(group);
    }

    void setOpenWindows(List<WindowId> windows) {
        openWindows.setAll(windows == null || windows.isEmpty()
                ? List.of(SessionWindowState.MAIN_ID) : windows);
    }
}
