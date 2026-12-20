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

import org.netbeans.api.nbfx.layer.LayerPaths;
import java.io.StringWriter;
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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * Verifies the status registration processor and the layer path its reader uses.
 *
 * @since 1.0
 */
public class StatusRegistrationProcessorTest {

    private static final String SOURCE =
            "package demo;\n"
            + "import org.netbeans.api.nbfx.status.*;\n"
            + "@StatusRegistration(id = \"demo.status\", alignment = StatusAlignment.RIGHT, position = 5)\n"
            + "public class DemoStatus implements StatusElement {\n"
            + "    public String getId() { return \"demo.status\"; }\n"
            + "    public javafx.scene.Node getNode() { return null; }\n"
            + "}\n";

    @Test
    public void generatesLayerFragments() throws Exception {
        String xml = ProcessorTestSupport.compile(
                "org.netbeans.modules.nbfx.api.status.processors.StatusRegistrationProcessor",
                Map.of("demo/DemoStatus.java", SOURCE));

        assertTrue(xml, xml.contains("name=\"demo.status.instance\""));
        assertTrue(xml, xml.contains("alignment\" stringvalue=\"RIGHT\""));
        assertTrue(xml, xml.contains("intvalue=\"5\""));
        assertTrue(xml, xml.contains("scope\" stringvalue=\"WINDOW\""));
        assertTrue(xml, !xml.contains("target\""));
        assertLayerPath(xml, LayerPaths.STATUS);
    }

    @Test
    public void writesScopeAndTargetMetadata() throws Exception {
        String source =
                "package demo;\n"
                + "import org.netbeans.api.nbfx.status.*;\n"
                + "@StatusRegistration(id = \"demo.content\", alignment = StatusAlignment.LEFT,"
                + " scope = StatusScope.CONTENT, target = \"acme:doc\")\n"
                + "public class DemoContentStatus implements StatusElement {\n"
                + "    public String getId() { return \"demo.content\"; }\n"
                + "    public javafx.scene.Node getNode() { return null; }\n"
                + "}\n";
        String xml = ProcessorTestSupport.compile(
                "org.netbeans.modules.nbfx.api.status.processors.StatusRegistrationProcessor",
                Map.of("demo/DemoContentStatus.java", source));

        assertTrue(xml, xml.contains("name=\"demo.content.instance\""));
        assertTrue(xml, xml.contains("scope\" stringvalue=\"CONTENT\""));
        assertTrue(xml, xml.contains("target\" stringvalue=\"acme:doc\""));
    }

    @Test
    public void rejectsInvalidTarget() throws Exception {
        String source =
                "package demo;\n"
                + "import org.netbeans.api.nbfx.status.*;\n"
                + "@StatusRegistration(id = \"demo.bad-target\", scope = StatusScope.AREA,"
                + " target = \"bad target\")\n"
                + "public class BadTargetStatus implements StatusElement {\n"
                + "    public String getId() { return \"demo.bad-target\"; }\n"
                + "    public javafx.scene.Node getNode() { return null; }\n"
                + "}\n";
        AssertionError rejected = assertThrows(AssertionError.class, () ->
                ProcessorTestSupport.compile(
                        "org.netbeans.modules.nbfx.api.status.processors.StatusRegistrationProcessor",
                        Map.of("demo/BadTargetStatus.java", source)));
        assertTrue(rejected.getMessage(), rejected.getMessage().contains("target"));
    }

    @Test
    public void rejectsClassWithoutStatusElement() throws Exception {
        String bad =
                "package demo;\n"
                + "import org.netbeans.api.nbfx.status.*;\n"
                + "@StatusRegistration(id = \"demo.bad\", alignment = StatusAlignment.LEFT)\n"
                + "public class Bad {}\n";
        AssertionError rejected = assertThrows(AssertionError.class, () ->
                ProcessorTestSupport.compile(
                        "org.netbeans.modules.nbfx.api.status.processors.StatusRegistrationProcessor",
                        Map.of("demo/Bad.java", bad)));
        assertTrue(rejected.getMessage(), rejected.getMessage().contains("StatusElement"));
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

        static String compile(String processors, Map<String, String> sources) throws Exception {
            Path dir = Files.createTempDirectory("nbfx-status-processor-test");
            List<Path> files = new ArrayList<>();
            for (Map.Entry<String, String> source : sources.entrySet()) {
                Path file = dir.resolve(source.getKey());
                Files.createDirectories(file.getParent());
                Files.writeString(file, source.getValue());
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
                    compiler.getStandardFileManager(diagnostics, null, null)) {
                Iterable<? extends JavaFileObject> units =
                        fileManager.getJavaFileObjectsFromPaths(files);
                success = Boolean.TRUE.equals(compiler.getTask(output, fileManager, diagnostics,
                        List.of("-classpath", classpath, "-processorpath", classpath,
                                "-processor", processors, "-d", out.toString()),
                        null, units).call());
            }
            assertTrue("compilation failed: " + output + diagnostics.getDiagnostics(), success);
            Path layer = out.resolve("META-INF/generated-layer.xml");
            assertTrue("generated layer missing", Files.exists(layer));
            return Files.readString(layer);
        }
    }
}
