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
package org.traffichunter.titan.bootstrap.environment.property.sub;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * YAML binding for the {@code auth} block under {@code stomp}. Its presence turns
 * CONNECT authentication on.
 */
public class AuthProperty {

    private List<User> users = new ArrayList<>();

    public List<User> getUsers() {
        return users;
    }

    public void setUsers(@Nullable List<User> users) {
        this.users = users == null ? new ArrayList<>() : users;
    }

    public static class User {

        private @Nullable String login;
        private @Nullable String passcode;

        public @Nullable String getLogin() {
            return login;
        }

        public void setLogin(@Nullable String login) {
            this.login = login;
        }

        public @Nullable String getPasscode() {
            return passcode;
        }

        public void setPasscode(@Nullable String passcode) {
            this.passcode = passcode;
        }
    }
}
