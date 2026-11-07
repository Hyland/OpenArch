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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.dataformat.xml.XmlMapper;
import tools.jackson.dataformat.xml.XmlWriteFeature;

/**
 * Configuration for the local storage of files.
 *
 * @since 11.1
 */
public class LocalBlobStoreConfiguration extends PropertyBasedConfiguration {

    /** In the initialization properties, the property for the store path. */
    public static final String PROP_PATH = "path";

    public static final Pattern WINDOWS_ABSOLUTE_PATH = Pattern.compile("[a-zA-Z]:[/\\\\].*");

    public static final String DEFAULT_PATH = "binaries";

    public static final String DATA = "data";

    public static final String TMP = "tmp";

    public static final String CONFIG_FILE = "config.xml";

    public final Path storageDir;

    public final Path tmpDir;

    private static final XmlMapper XML_MAPPER = XmlMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(XmlWriteFeature.WRITE_XML_DECLARATION)
            .build();

    public final BinaryStoreConfiguration layout;

    public final DigestConfiguration digestConfiguration;

    private final Path dataDirectory;

    /** Uses an explicit data directory and already-resolved properties. */
    public LocalBlobStoreConfiguration(Map<String, String> properties, Path dataDirectory) throws IOException {
        super(properties);
        this.dataDirectory = Objects.requireNonNull(dataDirectory);
        Path base = getStorageBase();
        storageDir = base.resolve(DATA);
        tmpDir = base.resolve(TMP);
        Files.createDirectories(storageDir);
        Files.createDirectories(tmpDir);
        layout = getConfiguration(base.resolve(CONFIG_FILE), true);
        digestConfiguration = new DigestConfiguration(properties);
    }

    /**
     * Gets the storage base to use, based on the properties.
     */
    public Path getStorageBase() {
        String path = getProperty(PROP_PATH, DEFAULT_PATH);
        path = path.trim();
        Path base;
        if (path.startsWith("/") || path.startsWith("\\") || path.contains("://") || path.contains(":\\")
                || WINDOWS_ABSOLUTE_PATH.matcher(path).matches()) {
            // absolute
            base = Paths.get(path);
        } else {
            // relative
            base = dataDirectory.resolve(path).normalize();
        }
        // take namespace into account
        String namespace = getProperty(BlobProviderDescriptor.NAMESPACE);
        if (StringUtils.isNotBlank(namespace)) {
            base = base.resolveSibling(base.getFileName() + "_" + namespace.trim());
        }
        return base;
    }

    public static final int DEFAULT_DEPTH = 2;

    /**
     * Gets existing layout metadata or creates a default one.
     */
    public BinaryStoreConfiguration getConfiguration(Path configFile, boolean create) throws IOException {
        if (Files.exists(configFile)) { // NOSONAR (squid:S3725)
            return readConfiguration(configFile);
        }
        var configuration = new BinaryStoreConfiguration(DigestConfiguration.DEFAULT_DIGEST_ALGORITHM, DEFAULT_DEPTH);
        if (create) {
            writeConfiguration(configFile, configuration);
        }
        return configuration;
    }

    public static BinaryStoreConfiguration readConfiguration(Path file) throws IOException {
        try (var stream = Files.newInputStream(file)) {
            return XML_MAPPER.readValue(stream, BinaryStoreConfiguration.class);
        } catch (JacksonException e) {
            throw new IOException("Cannot read binary-store configuration " + file, e);
        }
    }

    public static void writeConfiguration(Path file, BinaryStoreConfiguration configuration) throws IOException {
        try (var stream = Files.newOutputStream(file)) {
            XML_MAPPER.writeValue(stream, configuration);
        } catch (JacksonException e) {
            throw new IOException("Cannot write binary-store configuration " + file, e);
        }
    }

}
