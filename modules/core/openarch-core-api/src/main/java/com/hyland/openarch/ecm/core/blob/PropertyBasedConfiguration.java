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
package com.hyland.openarch.ecm.core.blob;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;

/**
 * Basic configuration based on properties.
 *
 * @since 11.1
 */
public class PropertyBasedConfiguration {

    private static final Logger log = LogManager.getLogger(PropertyBasedConfiguration.class);

    public final String systemPropertyPrefix;

    public final Map<String, String> properties;

    protected final Function<String, String> deploymentProperties;

    public PropertyBasedConfiguration(String systemPropertyPrefix, Map<String, String> properties) {
        this(systemPropertyPrefix, properties, LegacyCoreApiRuntimeServices::property);
    }

    public PropertyBasedConfiguration(String systemPropertyPrefix, Map<String, String> properties,
            Function<String, String> deploymentProperties) {
        this.systemPropertyPrefix = systemPropertyPrefix;
        this.properties = properties;
        this.deploymentProperties = Objects.requireNonNull(deploymentProperties);
    }

    /** Gets a string property. */
    public String getProperty(String propertyName) {
        return getProperty(propertyName, null);
    }

    /** Gets a string property, or the given default if undefined or blank. */
    public String getProperty(String propertyName, String defaultValue) {
        String propValue = properties.get(propertyName);
        if (isNotBlank(propValue)) {
            return propValue;
        }
        if (systemPropertyPrefix != null) {
            propValue = deploymentProperties.apply(systemPropertyPrefix + "." + propertyName);
            if (isNotBlank(propValue)) {
                return propValue;
            }
        }
        return defaultValue;
    }

    /** Gets a long property, or -1 if undefined or blank. */
    public long getLongProperty(String key) {
        String s = getProperty(key);
        long value = -1;
        if (!isBlank(s)) {
            try {
                value = Long.parseLong(s.trim());
            } catch (NumberFormatException e) {
                log.error("Cannot parse long {}: {}", key, s);
            }
        }
        return value;
    }

    /** Gets an integer property, or -1 if undefined or blank. */
    public int getIntProperty(String key) {
        return getIntProperty(key, -1);
    }

    /**
     * Gets an integer property, or the given default if undefined or blank.
     */
    public int getIntProperty(String key, int defaultValue) {
        String s = getProperty(key);
        if (!isBlank(s)) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException e) {
                log.error("Cannot parse integer {}: {}", key, s);
            }
        }
        return defaultValue;
    }

    /** Gets a boolean property. */
    public boolean getBooleanProperty(String key) {
        return Boolean.parseBoolean(getProperty(key));
    }

}
