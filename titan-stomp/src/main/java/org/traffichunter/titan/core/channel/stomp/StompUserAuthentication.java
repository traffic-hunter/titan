/*
 * Copyright 2025 traffic-hunter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traffichunter.titan.core.channel.stomp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import org.traffichunter.titan.core.util.secure.auth.authentication.Authentication;
import org.traffichunter.titan.core.util.secure.auth.authentication.Credentials;
import org.traffichunter.titan.core.util.secure.auth.authentication.UsernamePasswordCredentials;

/**
 * Checks the {@code login} and {@code passcode} of a CONNECT against a fixed list of users.
 *
 * @author yun
 */
public final class StompUserAuthentication implements Authentication {

    private final Map<String, byte[]> passcodes = new HashMap<>();

    /**
     * @param users passcode by login
     */
    public StompUserAuthentication(Map<String, String> users) {
        if (users.isEmpty()) {
            throw new IllegalArgumentException("users cannot be empty");
        }
        users.forEach((login, passcode) -> {
            if (login.isBlank() || passcode.isBlank()) {
                throw new IllegalArgumentException("login and passcode cannot be blank");
            }
            passcodes.put(login, passcode.getBytes(StandardCharsets.UTF_8));
        });
    }

    @Override
    public boolean authenticate(Credentials credentials) {
        if (!(credentials instanceof UsernamePasswordCredentials user)) {
            return false;
        }
        byte[] given = user.getPassword().getBytes(StandardCharsets.UTF_8);
        byte[] expected = passcodes.get(user.getUsername());
        // An unknown login is compared as well, so the answer takes as long either way.
        boolean matches = MessageDigest.isEqual(expected == null ? given : expected, given);
        return expected != null && matches;
    }
}
