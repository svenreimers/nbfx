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
package org.netbeans.api.nbfx.theme;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Contract of the declarative theme annotations. */
public class ThemeRegistrationTest {

    @Test
    public void registrationIsSourceRepeatableTypeAnnotation() throws Exception {
        assertTrue(ThemeRegistration.class.isAnnotation());
        assertEquals(RetentionPolicy.SOURCE,
                ThemeRegistration.class.getAnnotation(Retention.class).value());
        assertArrayEquals(new ElementType[] {ElementType.TYPE},
                ThemeRegistration.class.getAnnotation(Target.class).value());
        assertEquals(ThemeRegistrations.class,
                ThemeRegistration.class.getAnnotation(Repeatable.class).value());
        assertEquals(ThemeMode.LIGHT,
                ThemeRegistration.class.getMethod("mode").getDefaultValue());
        assertEquals("",
                ThemeRegistration.class.getMethod("displayName").getDefaultValue());
        assertEquals(RetentionPolicy.SOURCE,
                ThemeRegistrations.class.getAnnotation(Retention.class).value());
        assertArrayEquals(new ElementType[] {ElementType.TYPE},
                ThemeRegistrations.class.getAnnotation(Target.class).value());
    }
}
