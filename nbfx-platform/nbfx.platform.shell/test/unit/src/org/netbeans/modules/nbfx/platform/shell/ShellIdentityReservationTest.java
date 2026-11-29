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
import java.util.concurrent.atomic.AtomicReference;
import javafx.stage.Stage;
import org.junit.Test;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.shell.PaneRole;
import org.netbeans.api.nbfx.views.PaneKind;
import org.netbeans.modules.nbfx.platform.shell.AppState.Layout;
import org.netbeans.modules.nbfx.platform.shell.AppState.PaneLayout;
import org.netbeans.modules.nbfx.platform.shell.AppState.TabEntry;
import org.netbeans.modules.nbfx.test.fx.JavaFxTestSupport;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

/** Saved detached identities are reserved before product startup code can allocate dock groups. */
public class ShellIdentityReservationTest {

    @Test
    public void startReservesIdentitiesBeforeProductPreparation() throws InterruptedException {
        JavaFxTestSupport.onFx(() -> {
            NbfxTabPane probe = new NbfxTabPane(PaneRole.DOCKED);
            int next = Integer.parseInt(probe.groupId().name().substring(
                    probe.groupId().name().lastIndexOf('.') + 1)) + 1;
            NbfxTabPane.unregister(probe);
            DockGroupId stored = DockGroupId.of("nbfx:docked." + next);
            AtomicReference<DockGroupId> early = new AtomicReference<>();
            ShellApplication shell = new ShellApplication() {
                @Override
                protected void prepare() {
                    NbfxTabPane pane = new NbfxTabPane(PaneRole.DOCKED);
                    early.set(pane.groupId());
                    NbfxTabPane.unregister(pane);
                    throw new StopStart();
                }
            };
            PaneLayout detached = new PaneLayout(PaneRole.DETACHED, 100, 200, 640, 480,
                    List.of(TabEntry.view("identity.startup.floating")), 0, null,
                    PaneKind.VIEW, null, stored);
            shell.getAppState().setSessionLayout(new Layout(List.of(detached), -1));
            Stage stage = new Stage();
            try {
                assertThrows(StopStart.class, () -> shell.start(stage));
                assertFalse("product preparation must not allocate the saved detached id",
                        stored.equals(early.get()));
            } finally {
                stage.close();
                shell.getAppState().setSessionLayout(Layout.EMPTY);
                shell.getAppState().save();
            }
            return null;
        });
    }

    private static final class StopStart extends RuntimeException {
    }
}
