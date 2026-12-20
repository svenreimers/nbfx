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
package org.netbeans.api.nbfx.content;

/**
 * How a hosted overlay participates in pointer input, keyboard focus and the action context.
 *
 * @since 1.7
 */
public enum OverlayInputMode {

    /**
     * Pointer input passes through the overlay to the content below; the overlay cannot take
     * keyboard focus and its descendants cannot be interactive. It inherits the owner's action
     * context.
     */
    PASS_THROUGH,

    /**
     * An informational HUD layer: pointer input passes through to the content below, it cannot
     * take keyboard focus and its descendants cannot be interactive. It inherits the owner's
     * action context.
     */
    HUD,

    /**
     * An interactive overlay: it receives pointer input, participates in focus traversal when
     * marked focusable, and contributes its lookup to the action context while active.
     */
    INTERACTIVE
}
