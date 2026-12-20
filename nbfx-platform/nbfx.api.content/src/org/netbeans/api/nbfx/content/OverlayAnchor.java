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
 * The owner level an overlay follows when content is moved, floated or redocked. An
 * {@link OverlayHost} is bound to one anchor scope; a specification with another anchor is
 * rejected by the host.
 *
 * @since 1.7
 */
public enum OverlayAnchor {

    /** The overlay follows one piece of content. */
    CONTENT,

    /** The overlay follows one physical dock group. */
    GROUP,

    /** The overlay follows one logical layout area. */
    AREA,

    /** The overlay is anchored to the shell window. */
    WINDOW
}
