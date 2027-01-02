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

import java.util.ArrayList;
import java.util.List;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.scene.Node;
import org.junit.Test;
import org.netbeans.api.nbfx.content.Content;
import org.netbeans.api.nbfx.content.ContentId;
import org.netbeans.api.nbfx.content.ContentKind;
import org.netbeans.api.nbfx.content.ContentRequirements;
import org.netbeans.api.nbfx.content.ContentState;
import org.netbeans.api.nbfx.layout.ContentCapacity;
import org.netbeans.api.nbfx.layout.DockGroupId;
import org.netbeans.api.nbfx.layout.PresentationId;
import org.openide.util.Lookup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Contract checks for the public host and presentation-provider types. */
public class DockHostContractTest {

    @Test
    public void presentationContextValidatesItsInputs() {
        DockGroupId group = DockGroupId.of("product:editor.main");
        PresentationContext context = new PresentationContext(group,
                PresentationId.TABBED, ContentCapacity.MANY);
        assertEquals(group, context.group());
        assertEquals(PresentationId.TABBED, context.presentation());
        assertEquals(ContentCapacity.MANY, context.capacity());

        assertThrows(NullPointerException.class,
                () -> new PresentationContext(null, PresentationId.TABBED, ContentCapacity.MANY));
        assertThrows(NullPointerException.class,
                () -> new PresentationContext(group, null, ContentCapacity.MANY));
        assertThrows(NullPointerException.class,
                () -> new PresentationContext(group, PresentationId.TABBED, null));
    }

    @Test
    public void providerReturnsAHostForAnExtensiblePresentationId() {
        PresentationId custom = PresentationId.of("product:map");
        assertEquals("product", custom.namespace());
        FakeHost host = new FakeHost(ContentCapacity.MANY);
        PresentationProvider provider = new PresentationProvider() {
            @Override
            public PresentationId id() {
                return custom;
            }

            @Override
            public DockHost createHost(PresentationContext context) {
                assertEquals(custom, context.presentation());
                return host;
            }
        };
        assertSame(host, provider.createHost(new PresentationContext(
                DockGroupId.of("product:map.main"), custom, ContentCapacity.MANY)));
    }

    @Test
    public void hostDetachesWithoutClosingContentAndTracksEmptyState() {
        FakeHost host = new FakeHost(ContentCapacity.MANY);
        FakeContent content = new FakeContent("product:one");
        assertTrue(host.empty().getValue());
        host.add(content, -1);
        assertFalse(host.empty().getValue());
        assertEquals(List.of(content), host.content());
        host.add(new FakeContent("product:two"), 0);
        assertEquals(2, host.content().size());
        assertThrows(UnsupportedOperationException.class, () -> host.content().clear());

        assertSame(content, host.remove(content));
        assertFalse(content.closed);
        assertFalse(content.disposed);
        assertNull(host.remove(content));
        host.dispose();
        host.dispose();
        assertEquals(1, host.disposed);
        assertTrue(host.empty().getValue());
        assertSame(HostState.EMPTY, host.state());
    }

    private static final class FakeHost implements DockHost {
        final List<Content> contents = new ArrayList<>();
        final ReadOnlyBooleanWrapper empty = new ReadOnlyBooleanWrapper(true);
        final ContentCapacity capacity;
        int disposed;

        FakeHost(ContentCapacity capacity) {
            this.capacity = capacity;
        }

        @Override
        public Node node() {
            return null;
        }

        @Override
        public ContentCapacity capacity() {
            return capacity;
        }

        @Override
        public List<Content> content() {
            return List.copyOf(contents);
        }

        @Override
        public void add(Content content, int index) {
            contents.add(index < 0 || index >= contents.size() ? contents.size() : index, content);
            empty.set(false);
        }

        @Override
        public Content remove(Content content) {
            if (!contents.remove(content)) {
                return null;
            }
            empty.set(contents.isEmpty());
            return content;
        }

        @Override
        public javafx.beans.value.ObservableValue<Boolean> empty() {
            return empty.getReadOnlyProperty();
        }

        @Override
        public HostState state() {
            return contents.isEmpty() ? HostState.EMPTY : HostState.LOADING;
        }

        @Override
        public void dispose() {
            if (disposed > 0) {
                return;
            }
            disposed++;
            contents.clear();
            empty.set(true);
        }
    }

    private static final class FakeContent implements Content {
        final ContentId id = ContentId.of("product:one");
        boolean closed;
        boolean disposed;

        FakeContent(String ignored) {
        }

        @Override
        public ContentId id() {
            return id;
        }

        @Override
        public String instanceKey() {
            return "one";
        }

        @Override
        public ContentKind kind() {
            return ContentKind.VIEW;
        }

        @Override
        public String title() {
            return "One";
        }

        @Override
        public Node node() {
            return null;
        }

        @Override
        public ContentRequirements requirements() {
            return ContentRequirements.SESSION_ONLY;
        }

        @Override
        public boolean canClose() {
            return true;
        }

        @Override
        public void close() {
            closed = true;
        }

        @Override
        public ContentState saveState() {
            return ContentState.empty(id, instanceKey());
        }

        @Override
        public void dispose() {
            disposed = true;
        }

        @Override
        public Lookup getLookup() {
            return Lookup.EMPTY;
        }
    }
}
