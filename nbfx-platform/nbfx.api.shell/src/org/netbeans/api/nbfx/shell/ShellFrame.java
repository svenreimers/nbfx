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

import javafx.scene.Node;
import org.netbeans.api.nbfx.content.OverlayHost;

/**
 * One product shell frame. Runtime services and region lifecycle remain platform-owned; the frame is
 * the visual adapter and root.
 *
 * @since 1.3
 */
public interface ShellFrame extends AutoCloseable {

    /** The stable frame root. */
    Node root();

    /** Mounts the runtime-owned dock root without transferring its ownership. */
    void setDockRoot(Node dockRoot);

    /** The runtime-owned declarative region host. */
    ShellRegionHost regions();

    /**
     * The window-level overlay host for anchored HUD layers and palettes. Custom frames obtain the
     * runtime host from their shell context lookup and return it; the default implementation
     * returns {@link OverlayHost#NONE} for compatibility.
     *
     * @return the window overlay host, never {@code null}
     * @since 1.32
     */
    default OverlayHost overlays() {
        return OverlayHost.NONE;
    }

    /** Releases frame-specific resources. */
    @Override
    void close();
}
