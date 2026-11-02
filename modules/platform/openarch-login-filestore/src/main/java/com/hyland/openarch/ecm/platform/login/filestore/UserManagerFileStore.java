/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.hyland.openarch.ecm.platform.login.filestore;

import java.util.List;
import java.util.Objects;

import com.hyland.openarch.ecm.core.api.RepositoryGroup;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.platform.login.filestore.store.UserStore;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.ecm.platform.usermanager.UserManagerDescriptor;
import com.hyland.openarch.runtime.springboot.framework.ApplicationContextHelper;

/**
 * File-based {@link UserManager} store.
 * <p>
 * Users and groups are defined in a YAML file loaded at application startup (see
 * {@link UserStoreLoader}). The store is held in memory as an immutable snapshot for the lifetime of
 * the application; restarting the service reloads the file.
 * </p>
 * <p>
 * Principal resolution supports two lookup strategies:
 * <ol>
 *   <li>By UUID — used when the caller already has the user's stable identifier (e.g. when
 *       resolving document creators/contributors from stored metadata).</li>
 *   <li>By username (fallback) — required by the HTTP Basic Auth flow, where Spring Security
 *       stores the login name rather than the UUID on the {@code SecurityContext}.</li>
 * </ol>
 * </p>
 * <p>
 * Native contexts inject the loader. The no-argument construction path retains the legacy
 * {@link ApplicationContextHelper} lookup until XML registration is retired.
 * </p>
 */
public class UserManagerFileStore implements UserManager {

    private static final long serialVersionUID = 1L;

    private transient UserStoreLoader loader;

    public UserManagerFileStore() {
    }

    public UserManagerFileStore(UserStoreLoader loader) {
        this.loader = Objects.requireNonNull(loader);
    }

    private UserStoreLoader getLoader() {
        if (loader == null) {
            loader = ApplicationContextHelper.getApplicationContext().getBean(UserStoreLoader.class);
        }
        return loader;
    }

    @Override
    public RepositoryPrincipal getPrincipal(String userid) {
        if (userid == null || userid.isBlank()) {
            return null;
        }
        UserStore store = getLoader().getStore();
        // Primary lookup by UUID
        RepositoryPrincipal principal = store.findById(userid);
        if (principal != null) {
            return principal;
        }
        // Fallback to username lookup: required for HTTP Basic Auth where the SecurityContext
        // principal name is the login username, not the UUID.
        return store.findByUsername(userid);
    }

    @Override
    public List<RepositoryPrincipal> getPrincipals(List<String> userIds) {
        UserStore store = getLoader().getStore();
        return userIds.stream()
                      .filter(id -> id != null && !id.isBlank())
                      .map(store::findById)
                      .filter(p -> p != null)
                      .toList();
    }

    @Override
    public List<RepositoryPrincipal> searchPrincipalsByName(String name) {
        return getLoader().getStore().searchPrincipalsByName(name);
    }

    @Override
    public RepositoryGroup getGroup(String groupId) {
        return getLoader().getStore().findGroupById(groupId);
    }

    @Override
    public List<RepositoryGroup> getGroups(List<String> groupIds) {
        UserStore store = getLoader().getStore();
        return groupIds.stream()
                       .filter(id -> id != null && !id.isBlank())
                       .map(store::findGroupById)
                       .filter(g -> g != null)
                       .toList();
    }

    @Override
    public List<RepositoryGroup> searchGroupsByName(String groupName) {
        return getLoader().getStore().searchGroupsByName(groupName);
    }

    @Override
    public List<String> getAdministratorsGroups() {
        return getLoader().getStore().getAdministratorsGroups();
    }

    @Override
    public void setConfiguration(UserManagerDescriptor descriptor) {
        // The file-based store does not require dynamic reconfiguration.
    }
}
