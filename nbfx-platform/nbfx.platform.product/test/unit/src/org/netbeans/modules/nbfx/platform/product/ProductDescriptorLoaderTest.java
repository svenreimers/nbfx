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
package org.netbeans.modules.nbfx.platform.product;

import java.io.StringReader;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.Test;
import org.netbeans.api.nbfx.product.AboutInfo;
import org.netbeans.api.nbfx.product.DesktopAssociation;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.product.ProductIdentity;
import org.netbeans.api.nbfx.product.ProductIcons;
import org.netbeans.api.nbfx.product.ProductStyle;
import org.netbeans.api.nbfx.resources.ResourceRef;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Descriptor schema loading, validation and diagnostics. */
public class ProductDescriptorLoaderTest {

    private static final String FULL = """
            schema: 1
            id: com.example.notes
            name: Notes
            version: "1.2.3"
            vendor: Example Corp
            license: Apache-2.0
            website: https://example.com/notes
            copyright: Copyright 2026 Example Corp
            defaults:
              theme: notes.theme
              layout: notes.layout
              shell: notes.shell
              chromeProfile: notes.chrome
            icons:
              window: [icons/window-32.png, icons/window-64.png]
              aboutLogo: icons/about.svg
              installer: [icons/installer.png]
            style:
              stylesheets: [styles/product.css]
              tokenResources: [styles/tokens.json]
              rootStyleClasses: [notes-product, dark-capable]
            about:
              description: Notes for teams
              credits: [Example Corp, Contributors]
              notices: [about/NOTICE.txt]
              support: https://example.com/support
            associations:
              - extension: notes
                mimeType: text/x-notes
                uriScheme: notes
                actionId: notes.open
              - mimeType: text/plain
                actionId: notes.import
            """;

    @Test
    public void loadsCompleteDescriptorIntoImmutableProduct() throws Exception {
        Product product = ProductDescriptorLoader.load(new StringReader(FULL), "product.yaml");

        assertEquals(new ProductIdentity("com.example.notes", "Notes", "1.2.3",
                "Example Corp", "Apache-2.0", URI.create("https://example.com/notes"),
                "Copyright 2026 Example Corp"), product.identity());
        assertEquals(ResourceRef.of("com.example.notes", "icons/window-32.png"),
                product.icons().windowIcons().get(0));
        assertEquals(ResourceRef.of("com.example.notes", "icons/window-64.png"),
                product.icons().windowIcons().get(1));
        assertEquals(ResourceRef.of("com.example.notes", "icons/about.svg"),
                product.icons().aboutLogo());
        assertEquals(ResourceRef.of("com.example.notes", "icons/installer.png"),
                product.icons().installerIcons().getFirst());
        assertEquals(new ProductStyle(
                List.of(ResourceRef.of("com.example.notes", "styles/product.css")),
                List.of(ResourceRef.of("com.example.notes", "styles/tokens.json")),
                List.of("notes-product", "dark-capable")), product.style());
        assertEquals("notes.theme", product.themePolicyId());
        assertEquals("notes.layout", product.layoutId());
        assertEquals("notes.shell", product.shellId());
        assertEquals("notes.chrome", product.chromeProfilePolicyId());
        assertEquals(new AboutInfo("Notes for teams", List.of("Example Corp", "Contributors"),
                List.of(ResourceRef.of("com.example.notes", "about/NOTICE.txt")),
                URI.create("https://example.com/support")), product.about());
        assertEquals(List.of(
                new DesktopAssociation("notes", "text/x-notes", "notes", "notes.open"),
                new DesktopAssociation(null, "text/plain", null, "notes.import")),
                product.associations());
    }

    @Test
    public void optionalSectionsAndTextDefaultToEmpty() throws Exception {
        Product product = ProductDescriptorLoader.load(new StringReader("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                vendor: " "
                defaults:
                  theme: theme.default
                  layout: example.default
                  shell: shell.default
                  chromeProfile: chrome.default
                """), "minimal.yaml");

        assertNull(product.identity().vendor());
        assertTrue(product.icons().windowIcons().isEmpty());
        assertNull(product.icons().aboutLogo());
        assertTrue(product.style().stylesheets().isEmpty());
        assertTrue(product.style().rootStyleClasses().isEmpty());
        assertEquals("", product.about().description());
        assertTrue(product.about().credits().isEmpty());
        assertTrue(product.associations().isEmpty());
    }

    @Test
    public void loadsDescriptorFromFile() throws Exception {
        Path file = Files.createTempFile("product-", ".yaml");
        try {
            Files.writeString(file, FULL);
            Product product = ProductDescriptorLoader.load(file);
            assertEquals("com.example.notes", product.identity().id());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    public void reportsMissingAndUnsupportedSchema() {
        assertFailure("""
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$.schema", "is required");
        assertFailure("""
                schema: 2
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$.schema", "unsupported schema 2");
        assertFailure("""
                schema: "1"
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$.schema", "must be the integer 1");
    }

    @Test
    public void rejectsUnknownKeysWrongTypesAndDuplicateKeys() {
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                nmae: Typo
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$", "unknown key 'nmae'");
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: 1.0
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$.version", "must be a string");
        assertFailure("""
                schema: 1
                id: example
                name: Example
                name: Other
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$", "invalid YAML");
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c}
                """, "$.defaults.chromeProfile", "is required");
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                style:
                  rootStyleClasses: ["two words"]
                """, "$.style.rootStyleClasses[0]", "CSS style class token");
    }

    @Test
    public void rejectsInvalidUrisResourcesAndAssociations() {
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                website: relative/path
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$.website", "absolute URI");
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                icons:
                  window: ["../escape.png"]
                """, "$.icons.window[0]", "path");
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                associations:
                  - extension: example
                """, "$.associations[0].actionId", "is required");
        assertFailure("""
                schema: 1
                id: example
                name: Example
                version: "1.0"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                associations:
                  - actionId: open
                """, "$.associations[0]", "extension");
    }

    @Test
    public void rejectsEmptyAndMultiDocumentSources() {
        assertFailure("", "$", "descriptor is empty");
        assertFailure("""
                schema: 1
                id: one
                name: One
                version: "1"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                ---
                schema: 1
                id: two
                name: Two
                version: "2"
                defaults: {theme: a, layout: b, shell: c, chromeProfile: d}
                """, "$", "only one YAML document");
    }

    private static void assertFailure(String yaml, String path, String expected) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> ProductDescriptorLoader.load(new StringReader(yaml), "product.yaml"));
        String message = failure.getMessage();
        assertTrue(message, message.startsWith("product.yaml: "));
        assertTrue(message, message.contains(path));
        assertTrue(message, message.contains(expected));
    }
}
