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

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.Test;
import org.netbeans.api.nbfx.layer.LayerPaths;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.XMLFileSystem;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Verifies the processor of {@code @ThemeRegistration} and the layer path its registry uses. */
public class ThemeRegistrationProcessorTest {

    private static final String PROCESSOR =
            "org.netbeans.modules.nbfx.platform.theme.processors.ThemeRegistrationProcessor";

    private static final String HEAD =
            "package demo;\n"
            + "import org.netbeans.api.nbfx.theme.ThemeMode;\n"
            + "import org.netbeans.api.nbfx.theme.ThemeRegistration;\n"
            + "import org.netbeans.api.nbfx.theme.ThemeRegistrations;\n";

    @Test
    public void generatesEntryWithThemeMetadata() throws Exception {
        String xml = ProcessorTestSupport.compile(PROCESSOR, Map.of(
                "demo/DemoTheme.java", HEAD
                        + "@ThemeRegistration(id = \"custom.ocean\", displayName = \"Ocean\",\n"
                        + "    mode = ThemeMode.DARK, stylesheet = \"ocean.css\")\n"
                        + "public final class DemoTheme {}\n"));

        assertTrue(xml, xml.contains("name=\"custom.ocean\""));
        assertLayerPath(xml, LayerPaths.THEMES);
        FileObject folder = folder(xml);
        FileObject file = folder.getFileObject("custom.ocean");
        assertNotNull("generated theme entry", file);
        assertEquals("demo.DemoTheme", file.getAttribute("owner"));
        assertEquals("ocean.css", file.getAttribute("stylesheet"));
        assertEquals("DARK", file.getAttribute("mode"));
        assertEquals("Ocean", file.getAttribute("displayName"));
    }

    @Test
    public void defaultsToLightAndSupportsRepeatableContainer() throws Exception {
        String xml = ProcessorTestSupport.compile(PROCESSOR, Map.of(
                "demo/DemoThemes.java", HEAD
                        + "@ThemeRegistrations({\n"
                        + "  @ThemeRegistration(id = \"custom-one\", stylesheet = \"one.css\"),\n"
                        + "  @ThemeRegistration(id = \"custom-two\", stylesheet = \"two.css\")\n"
                        + "})\n"
                        + "public final class DemoThemes {}\n"));

        assertLayerPath(xml, LayerPaths.THEMES);
        FileObject folder = folder(xml);
        for (String id : List.of("custom-one", "custom-two")) {
            FileObject file = folder.getFileObject(id);
            assertNotNull(id, file);
            assertEquals("demo.DemoThemes", file.getAttribute("owner"));
            assertEquals("LIGHT", file.getAttribute("mode"));
            Object displayName = file.getAttribute("displayName");
            assertTrue("blank display name", displayName == null || "".equals(displayName));
        }
        assertEquals("one.css", folder.getFileObject("custom-one").getAttribute("stylesheet"));
        assertEquals("two.css", folder.getFileObject("custom-two").getAttribute("stylesheet"));
    }

    @Test
    public void rejectsInvalidIdModeStylesheetAndDuplicates() throws Exception {
        assertRejected("file-safe atomic id", HEAD
                + "@ThemeRegistration(id = \"bad id\", stylesheet = \"ocean.css\")\n"
                + "public final class DemoTheme {}\n");
        assertRejected("file-safe atomic id", HEAD
                + "@ThemeRegistration(id = \"../ocean\", stylesheet = \"ocean.css\")\n"
                + "public final class DemoTheme {}\n");
        assertRejected("LIGHT or DARK", HEAD
                + "@ThemeRegistration(id = \"custom.ocean\", mode = ThemeMode.SYSTEM,\n"
                + "    stylesheet = \"ocean.css\")\n"
                + "public final class DemoTheme {}\n");
        assertRejected("class-relative stylesheet path", HEAD
                + "@ThemeRegistration(id = \"custom.ocean\", stylesheet = \" /ocean.css \")\n"
                + "public final class DemoTheme {}\n");
        assertRejected("class-relative stylesheet path", HEAD
                + "@ThemeRegistration(id = \"custom.ocean\", stylesheet = \"/ocean.css\")\n"
                + "public final class DemoTheme {}\n");
        assertRejected("class-relative stylesheet path", HEAD
                + "@ThemeRegistration(id = \"custom.ocean\", stylesheet = \"../ocean.css\")\n"
                + "public final class DemoTheme {}\n");
        assertRejected("class-relative stylesheet path", HEAD
                + "@ThemeRegistration(id = \"custom.ocean\", stylesheet = \"  \")\n"
                + "public final class DemoTheme {}\n");
        assertRejected("Duplicate @ThemeRegistration id", "demo/DemoThemes.java", HEAD
                + "@ThemeRegistrations({\n"
                + "  @ThemeRegistration(id = \"custom.ocean\", stylesheet = \"ocean.css\"),\n"
                + "  @ThemeRegistration(id = \"custom.ocean\", stylesheet = \"other.css\")\n"
                + "})\n"
                + "public final class DemoThemes {}\n");
    }

    private static void assertRejected(String expected, String source) throws Exception {
        assertRejected(expected, "demo/DemoTheme.java", source);
    }

    private static void assertRejected(String expected, String path, String source)
            throws Exception {
        String diagnostics = ProcessorTestSupport.compileFailure(PROCESSOR,
                Map.of(path, source));
        assertTrue("expected '" + expected + "' in:\n" + diagnostics,
                diagnostics.contains(expected));
    }

    private static FileObject folder(String xml) throws Exception {
        Path layer = Files.createTempFile("nbfx-theme-layer-", ".xml");
        try {
            Files.writeString(layer, xml, StandardCharsets.UTF_8);
            XMLFileSystem fileSystem = new XMLFileSystem(layer.toUri().toURL());
            FileObject folder = fileSystem.findResource(LayerPaths.THEMES);
            assertNotNull("theme folder in generated layer:\n" + xml, folder);
            return folder;
        } finally {
            Files.deleteIfExists(layer);
        }
    }

    private static void assertLayerPath(String xml, String path) {
        for (String segment : path.split("/")) {
            assertTrue("layer path " + path + " missing segment " + segment + " in:\n" + xml,
                    xml.contains("name=\"" + segment + "\""));
        }
    }

    private static final class ProcessorTestSupport {

        private ProcessorTestSupport() {
        }

        static String compile(String processor, Map<String, String> sources) throws Exception {
            return compile(processor, sources, true).layerXml();
        }

        static String compileFailure(String processor, Map<String, String> sources)
                throws Exception {
            return compile(processor, sources, false).diagnostics();
        }

        private static Result compile(String processor, Map<String, String> sources,
                boolean expectSuccess) throws Exception {
            Path dir = Files.createTempDirectory("nbfx-theme-processor-test");
            List<Path> files = new ArrayList<>();
            for (Map.Entry<String, String> source : sources.entrySet()) {
                Path file = dir.resolve(source.getKey());
                Files.createDirectories(file.getParent());
                Files.writeString(file, source.getValue(), StandardCharsets.UTF_8);
                files.add(file);
            }
            Path out = dir.resolve("out");
            Files.createDirectories(out);
            JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
            assertNotNull("no system Java compiler", compiler);
            String classpath = System.getProperty("java.class.path");
            DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
            StringWriter output = new StringWriter();
            boolean success;
            try (StandardJavaFileManager fileManager =
                    compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
                List<Path> javaFiles = files.stream()
                        .filter(path -> path.getFileName().toString().endsWith(".java"))
                        .toList();
                Iterable<? extends JavaFileObject> units =
                        fileManager.getJavaFileObjectsFromPaths(javaFiles);
                success = Boolean.TRUE.equals(compiler.getTask(output, fileManager, diagnostics,
                        List.of("-classpath", classpath, "-processorpath", classpath,
                                "-sourcepath", dir.toString(), "-processor", processor,
                                "-d", out.toString()),
                        null, units).call());
            }
            String diagnosticText = output.toString() + diagnostics.getDiagnostics();
            assertTrue("unexpected compiler result: " + diagnosticText,
                    success == expectSuccess);
            Path layer = out.resolve("META-INF/generated-layer.xml");
            if (expectSuccess) {
                assertTrue("generated layer missing", Files.exists(layer));
                assertFalse("unwritten layer builder warning: " + diagnosticText,
                        diagnosticText.contains("was never written"));
                return new Result(Files.readString(layer), diagnosticText);
            }
            return new Result(null, diagnosticText);
        }

        private record Result(String layerXml, String diagnostics) {
        }
    }
}
