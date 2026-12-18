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
package org.netbeans.modules.nbfx.platform.theme.processors;

import java.util.HashSet;
import java.util.Set;
import javax.annotation.processing.Processor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import org.netbeans.api.nbfx.layer.LayerPaths;
import org.netbeans.api.nbfx.theme.ThemeMode;
import org.netbeans.api.nbfx.theme.ThemeRegistration;
import org.netbeans.api.nbfx.theme.ThemeRegistrations;
import org.netbeans.modules.nbfx.platform.theme.ThemeRegistrationSupport;
import org.openide.filesystems.annotations.LayerBuilder;
import org.openide.filesystems.annotations.LayerGeneratingProcessor;
import org.openide.filesystems.annotations.LayerGenerationException;
import org.openide.util.lookup.ServiceProvider;

/**
 * Writes one {@code NbFx/Themes/<id>} entry per {@link ThemeRegistration} with the owner class,
 * class-relative stylesheet resource, concrete mode and display name.
 *
 * @since 1.3
 */
@ServiceProvider(service = Processor.class)
public class ThemeRegistrationProcessor extends LayerGeneratingProcessor {

    private final Set<String> emittedIds = new HashSet<>();

    @Override
    public Set<String> getSupportedAnnotationTypes() {
        return Set.of(
                ThemeRegistration.class.getCanonicalName(),
                ThemeRegistrations.class.getCanonicalName());
    }

    @Override
    protected boolean handleProcess(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv)
            throws LayerGenerationException {
        if (roundEnv.processingOver()) {
            return false;
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(ThemeRegistration.class)) {
            ThemeRegistration registration = element.getAnnotation(ThemeRegistration.class);
            if (registration != null) {
                register(element, registration);
            }
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(ThemeRegistrations.class)) {
            ThemeRegistrations registrations = element.getAnnotation(ThemeRegistrations.class);
            if (registrations != null) {
                for (ThemeRegistration registration : registrations.value()) {
                    register(element, registration);
                }
            }
        }
        return true;
    }

    private void register(Element element, ThemeRegistration registration)
            throws LayerGenerationException {
        String id = registration.id();
        if (!ThemeRegistrationSupport.isValidId(id)) {
            throw new LayerGenerationException(
                    "@ThemeRegistration requires a file-safe atomic id", element);
        }
        ThemeMode mode = registration.mode();
        if (mode == null || mode == ThemeMode.SYSTEM) {
            throw new LayerGenerationException(
                    "@ThemeRegistration mode must be LIGHT or DARK", element);
        }
        String stylesheet = registration.stylesheet();
        if (!ThemeRegistrationSupport.isValidStylesheet(stylesheet)) {
            throw new LayerGenerationException(
                    "@ThemeRegistration requires a class-relative stylesheet path", element);
        }
        if (!emittedIds.add(id)) {
            throw new LayerGenerationException("Duplicate @ThemeRegistration id: " + id, element);
        }
        String owner = processingEnv.getElementUtils()
                .getBinaryName((TypeElement) element).toString();
        LayerBuilder.File file = layer(element).file(LayerPaths.THEMES + "/" + id);
        file.stringvalue("owner", owner);
        file.stringvalue("stylesheet", stylesheet);
        file.stringvalue("mode", mode.name());
        file.stringvalue("displayName", registration.displayName());
        file.write();
    }
}
