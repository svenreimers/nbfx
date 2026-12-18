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
package org.netbeans.modules.nbfx.platform.theme;

import java.io.IOException;
import java.net.URL;
import java.util.List;
import org.junit.Test;
import org.netbeans.api.nbfx.layer.LayerPaths;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileSystem;
import org.openide.filesystems.FileUtil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Discovery and defensive validation of declaratively registered themes. */
public class ThemeRegistryTest {

    private static final String CSS = "registered-theme.css";

    @Test
    public void readsValidEntriesAndSkipsMalformedReservedAndCollidingOnes() throws Exception {
        FileSystem fileSystem = FileUtil.createMemoryFileSystem();
        FileObject folder = fileSystem.getRoot().createFolder("Themes");

        URL expected = ThemeRegistryTest.class.getResource(CSS);
        assertNotNull("test stylesheet on classpath", expected);
        entry(folder, "custom.registered", ThemeRegistryTest.class.getName(), CSS, "DARK",
                "Custom Registered");
        entry(folder, "custom.blank", ThemeRegistryTest.class.getName(), CSS, "light", "  ");
        folder.createFolder("not-a-file");

        folder.createData("template");
        setAttributes(folder.getFileObject("template"));
        FileObject bundled = folder.createData("dark");
        setAttributes(bundled);
        FileObject noOwner = folder.createData("missing-owner");
        noOwner.setAttribute("stylesheet", CSS);
        noOwner.setAttribute("mode", "LIGHT");
        entry(folder, "unknown-owner", "no.such.Owner", CSS, "LIGHT", "Unknown");
        entry(folder, "bad-path", ThemeRegistryTest.class.getName(), "../" + CSS, "LIGHT", "Bad");
        entry(folder, "missing-resource", ThemeRegistryTest.class.getName(), "missing.css",
                "LIGHT", "Missing");
        FileObject noMode = folder.createData("missing-mode");
        noMode.setAttribute("owner", ThemeRegistryTest.class.getName());
        noMode.setAttribute("stylesheet", CSS);
        entry(folder, "system-mode", ThemeRegistryTest.class.getName(), CSS, "SYSTEM", "System");
        entry(folder, "bogus-mode", ThemeRegistryTest.class.getName(), CSS, "BOGUS", "Bogus");
        FileObject wrongMode = folder.createData("wrong-mode");
        wrongMode.setAttribute("owner", ThemeRegistryTest.class.getName());
        wrongMode.setAttribute("stylesheet", CSS);
        wrongMode.setAttribute("mode", 1);
        FileObject wrongName = folder.createData("wrong-name");
        wrongName.setAttribute("owner", ThemeRegistryTest.class.getName());
        wrongName.setAttribute("stylesheet", CSS);
        wrongName.setAttribute("mode", "LIGHT");
        wrongName.setAttribute("displayName", Boolean.TRUE);

        List<ThemeRegistry.RegisteredTheme> themes = ThemeRegistry.read(folder);
        assertEquals(List.of("custom.blank", "custom.registered"),
                themes.stream().map(ThemeRegistry.RegisteredTheme::id).toList());

        ThemeRegistry.RegisteredTheme blank = themes.get(0);
        assertEquals("Custom Blank", blank.displayName());
        assertEquals(ThemeMode.LIGHT, blank.mode());
        assertEquals(expected.toExternalForm(), blank.stylesheet().toExternalForm());

        ThemeRegistry.RegisteredTheme registered = themes.get(1);
        assertEquals("Custom Registered", registered.displayName());
        assertEquals(ThemeMode.DARK, registered.mode());
        assertEquals(expected.toExternalForm(), registered.stylesheet().toExternalForm());

        assertTrue(ThemeRegistry.find(null).isEmpty());
        assertTrue(ThemeRegistry.find(" ").isEmpty());
    }

    @Test
    public void configRootDiscoveryCachesAndInvalidatesOnLayerChanges() throws Exception {
        FileObject folder = FileUtil.createFolder(FileUtil.getConfigRoot(), LayerPaths.THEMES);
        String id = "custom-registry-" + System.nanoTime();
        FileObject file = null;
        try {
            ThemeRegistry.themes();
            file = folder.createData(id);
            setAttributes(file);
            ThemeRegistry.RegisteredTheme registered = ThemeRegistry.find(id).orElseThrow();
            assertEquals("Registered", registered.displayName());
            assertEquals(ThemeMode.LIGHT, registered.mode());
            assertEquals(ThemeRegistryTest.class.getResource(CSS).toExternalForm(),
                    registered.stylesheet().toExternalForm());
            assertTrue(ThemeRegistry.isStylesheet(registered.stylesheet().toExternalForm()));
            assertFalse(ThemeRegistry.isStylesheet("file:/not/registered.css"));

            file.setAttribute("displayName", "Updated");
            assertEquals("Updated", ThemeRegistry.find(id).orElseThrow().displayName());

            file.delete();
            file = null;
            assertTrue(ThemeRegistry.find(id).isEmpty());
        } finally {
            if (file != null) {
                file.delete();
            }
        }
    }

    private static void setAttributes(FileObject file) throws IOException {
        file.setAttribute("owner", ThemeRegistryTest.class.getName());
        file.setAttribute("stylesheet", CSS);
        file.setAttribute("mode", "LIGHT");
        file.setAttribute("displayName", "Registered");
    }

    private static void entry(FileObject folder, String id, String owner, String stylesheet,
            String mode, String displayName) throws IOException {
        FileObject file = folder.createData(id);
        file.setAttribute("owner", owner);
        file.setAttribute("stylesheet", stylesheet);
        file.setAttribute("mode", mode);
        file.setAttribute("displayName", displayName);
    }
}
