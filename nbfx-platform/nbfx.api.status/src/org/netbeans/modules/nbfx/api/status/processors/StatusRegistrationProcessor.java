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
package org.netbeans.modules.nbfx.api.status.processors;

import org.netbeans.api.nbfx.layer.LayerPaths;
import org.netbeans.api.nbfx.status.StatusElement;
import org.netbeans.api.nbfx.status.StatusRegistration;
import java.util.Set;
import javax.annotation.processing.Processor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import org.openide.filesystems.annotations.LayerBuilder.File;
import org.openide.filesystems.annotations.LayerGeneratingProcessor;
import org.openide.filesystems.annotations.LayerGenerationException;
import org.openide.util.lookup.ServiceProvider;

/**
 * Generates the layer entry for {@link StatusRegistration}:
 * {@code NbFx/Status/<id>.instance} with the element's alignment and position.
 *
 * @since 1.0
 */
@ServiceProvider(service = Processor.class)
public class StatusRegistrationProcessor extends LayerGeneratingProcessor {

    @Override
    public Set<String> getSupportedAnnotationTypes() {
        return Set.of(StatusRegistration.class.getCanonicalName());
    }

    @Override
    protected boolean handleProcess(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv)
            throws LayerGenerationException {
        if (roundEnv.processingOver()) {
            return false;
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(StatusRegistration.class)) {
            StatusRegistration registration = element.getAnnotation(StatusRegistration.class);
            if (registration == null) {
                continue;
            }
            String target = registration.target();
            if (!target.isEmpty() && !isToken(target)) {
                throw new LayerGenerationException(
                        "@StatusRegistration target must be empty or an atomic token", element);
            }
            File file = layer(element).instanceFile(LayerPaths.STATUS, registration.id(), StatusElement.class);
            file.stringvalue("alignment", registration.alignment().name());
            file.intvalue("position", registration.position());
            file.stringvalue("scope", registration.scope().name());
            if (!target.isEmpty()) {
                file.stringvalue("target", target);
            }
            file.write();
        }
        return true;
    }

    private static boolean isToken(String value) {
        return value != null && !value.isBlank()
                && value.chars().noneMatch(character -> Character.isWhitespace(character)
                        || Character.isISOControl(character) || character == ',');
    }
}
