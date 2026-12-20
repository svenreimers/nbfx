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
package org.netbeans.api.nbfx.status;

/**
 * The scope of a status host and of the {@link StatusElement}s registered for it. A status element
 * is loaded only by hosts of its scope whose target matches the registration's target.
 *
 * @since 1.3
 */
public enum StatusScope {

    /** A window status bar: the shell main window, a floating window or a custom window. */
    WINDOW,

    /** A status bar local to a logical layout/view area. */
    AREA,

    /** A status bar local to a physical dock group. */
    GROUP,

    /** A status bar local to one piece of content. */
    CONTENT
}
