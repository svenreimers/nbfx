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

/** Shared validation for atomic status host/registration targets. */
final class StatusTokens {

    private StatusTokens() {
    }

    /** Normalizes a target, allowing empty or requiring a single atomic token. */
    static String target(String value) {
        if (value == null) {
            return "";
        }
        if (!value.isEmpty() && !isToken(value)) {
            throw new IllegalArgumentException(
                    "Status target must be empty or an atomic token: " + value);
        }
        return value;
    }

    static boolean isToken(String value) {
        return value != null && !value.isBlank()
                && value.chars().noneMatch(character -> Character.isWhitespace(character)
                        || Character.isISOControl(character) || character == ',');
    }
}
