/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.api.repository;

import java.util.concurrent.Callable;

import com.hyland.openarch.ecm.core.api.CoreSession;

/**
 * A high-level repository descriptor, from which you get a {@link CoreSession} when calling {@code open}.
 * <p>
 * Returned by RepositoryManager and constructed by repository configuration.
 */
public class Repository {

    private String name;

    private String label;

    private Boolean isDefault;

    private Boolean headless;

    /**
     * Factory to used to create the low-level repository.
     */
    private Callable<Object> repositoryFactory;

    private PoolConfiguration poolConfig;

    public Repository() {
    }

    public Repository(String name, String label, Boolean isDefault, Boolean headless,
            Callable<Object> repositoryFactory, PoolConfiguration poolConfig) {
        this.name = name;
        this.label = label;
        this.isDefault = isDefault;
        this.headless = headless;
        this.repositoryFactory = repositoryFactory;
        this.poolConfig = poolConfig;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public void setDefault(Boolean isDefault) {
        this.isDefault = isDefault;
    }

    public String getName() {
        return name;
    }

    public String getLabel() {
        return label;
    }

    public Boolean getDefault() {
        return isDefault;
    }

    public boolean isDefault() {
        return Boolean.TRUE.equals(isDefault);
    }

    /** @since 11.2 */
    public boolean isHeadless() {
        return Boolean.TRUE.equals(headless);
    }

    public Callable<Object> getRepositoryFactory() {
        return repositoryFactory;
    }

    public PoolConfiguration getPoolConfig() {
        return poolConfig;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + " {name=" + name + ", label=" + label + '}';
    }

}
