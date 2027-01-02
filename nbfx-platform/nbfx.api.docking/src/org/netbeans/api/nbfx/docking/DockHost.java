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
package org.netbeans.api.nbfx.docking;

import java.util.List;
import javafx.beans.value.ObservableValue;
import javafx.scene.Node;
import org.netbeans.api.nbfx.content.Content;
import org.netbeans.api.nbfx.layout.ContentCapacity;

/**
 * One live host of a docking group: the presentation that shows and arranges the group's content.
 * Multi-group arrangements and content transfer are owned by the dock runtime behind
 * {@code WindowManager}; hosts never know other hosts.
 * <p>
 * A host presents content through the content's stable {@link Content#node()}; it may reparent that
 * node but must not recreate or close it. Host disposal detaches content and releases the host's
 * own resources only; {@link org.netbeans.api.nbfx.content.ContentManager} owns content close and
 * dispose.
 *
 * @since 1.1
 */
public interface DockHost {

    /** The root node of this host's presentation; the same node for the host's lifetime. */
    Node node();

    /** The maximum number of content instances this host accepts. */
    ContentCapacity capacity();

    /** An unmodifiable snapshot of the content currently shown by this host, in display order. */
    List<Content> content();

    /**
     * Adds {@code content} at {@code index}. A negative index appends the content. The host may
     * reparent the content's stable node but must not recreate or close the content.
     *
     * @param content the content to add
     * @param index the insertion position, or a negative value to append
     */
    void add(Content content, int index);

    /**
     * Removes {@code content} from this host without closing or disposing it.
     *
     * @param content the content to detach
     * @return the detached content, or {@code null} when this host did not hold it
     */
    Content remove(Content content);

    /** Whether this host currently holds no content. */
    ObservableValue<Boolean> empty();

    /** The current host lifecycle state. */
    HostState state();

    /**
     * Detaches all content and releases this host's resources. The host does not close or dispose
     * the content it held. Calling dispose more than once has no additional effect.
     */
    void dispose();
}
