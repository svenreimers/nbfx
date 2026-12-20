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

import javafx.scene.Node;
import javafx.scene.control.Label;
import org.netbeans.api.nbfx.status.StatusAlignment;
import org.netbeans.api.nbfx.status.StatusElement;
import org.netbeans.api.nbfx.status.StatusRegistration;
import org.netbeans.api.nbfx.status.StatusScope;

/** A content-local status element: only its content host loads it, not the window status bar. */
@StatusRegistration(id = "conformance.content.status", alignment = StatusAlignment.RIGHT,
        position = 520, scope = StatusScope.CONTENT, target = "nbfx:conformance.content")
public final class PlatformContentStatusFixture implements StatusElement {

    private final Label status = new Label("Content Status");

    @Override
    public String getId() {
        return "conformance.content.status";
    }

    @Override
    public Node getNode() {
        return status;
    }
}
