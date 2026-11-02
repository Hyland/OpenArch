/*
 * (C) Copyright 2015-2026 Hyland (https://www.hyland.com/).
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

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.RepositoryException;

/**
 * Blob provider that can reference files on the filesystem.
 * <p>
 * This blob provider MUST be configured with a "root" property that specifies the minimum root path for all files:
 *
 * <pre>
 * <code>
 * &lt;blobprovider name="myfsblobprovider"&gt;
 *   &lt;class&gt;com.hyland.openarch.ecm.core.blob.FilesystemBlobProvider&lt;/class&gt;
 *   &lt;property name="root"&gt;/base/directory/for/files&lt;/property&gt;
 * &lt;/blobprovider&gt;
 * </code>
 * </pre>
 * <p>
 * A root of {@code /} may be used to allow any path.
 * <p>
 * Blobs are constructed through {@link FilesystemBlobProvider#createBlob}. The constructed blob's key, which will be
 * stored in the document database, contains a path relative to the root.
 *
 * @since 7.10
 */
public class FilesystemBlobProvider extends AbstractBlobProvider {

    public static final String ROOT_PROP = "root";

    /** The root ending with /, or an empty string. */
    protected String root;

    private final Path configuredRoot;

    public FilesystemBlobProvider() {
        configuredRoot = null;
    }

    public FilesystemBlobProvider(Path root) {
        configuredRoot = Objects.requireNonNull(root).toAbsolutePath().normalize();
    }

    @Override
    public void initialize(String blobProviderId, Map<String, String> properties) throws IOException {
        super.initialize(blobProviderId, properties);
        root = configuredRoot == null ? properties.get(ROOT_PROP) : configuredRoot.toString();
        if (configuredRoot != null && properties.containsKey(ROOT_PROP)
                && !Paths.get(properties.get(ROOT_PROP)).toAbsolutePath().normalize().equals(configuredRoot)) {
            throw new RepositoryException("Conflicting configured filesystem roots for " + blobProviderId);
        }
        if (StringUtils.isBlank(root)) {
            throw new RepositoryException(
                    "Missing property '" + ROOT_PROP + "' for " + getClass().getSimpleName() + ": " + blobProviderId);
        }
        if ("/".equals(root)) {
            root = "";
        } else if (!root.endsWith("/")) {
            root = root + "/";
        }
    }

    @Override
    public void close() {
        // nothing
    }

    @Override
    public Blob readBlob(BlobInfo blobInfo) throws IOException {
        return managedBlob(blobInfo);
    }

    protected String stripBlobKeyPrefix(String key) {
        int colon = key.indexOf(':');
        if (colon >= 0 && key.substring(0, colon).equals(getBlobProviderId())) {
            key = key.substring(colon + 1);
        }
        return key;
    }

    @Override
    public InputStream getStream(ManagedBlob blob) throws IOException {
        String key = stripBlobKeyPrefix(blob.getKey());
        // final sanity checks
        if (key.contains("..")) {
            throw new FileNotFoundException("Illegal path: " + key);
        }
        return Files.newInputStream(Paths.get(root + key));
    }

    @Override
    public File getFile(ManagedBlob blob) {
        String key = stripBlobKeyPrefix(blob.getKey());
        // final sanity checks
        if (key.contains("..")) {
            throw new IllegalArgumentException("Illegal path: " + key);
        }
        Path path = Paths.get(root + key);
        return Files.exists(path) ? path.toFile() : null;
    }

    @Override
    public boolean supportsUserUpdate() {
        return supportsUserUpdateDefaultFalse();
    }

    @Override
    public boolean supportsSync() {
        return supportsUserUpdate();
    }

    @Override
    public String writeBlob(Blob blob) throws IOException {
        throw new UnsupportedOperationException("Writing a blob is not supported");
    }

    /**
     * Creates a filesystem blob with the given information.
     * <p>
     * The passed {@link BlobInfo} contains information about the blob, and the key is a file path.
     *
     * @param blobInfo the blob info where the key is a file path
     * @return the blob
     */
    public ManagedBlob createBlob(BlobInfo blobInfo) throws IOException {
        String filePath = blobInfo.getKey();
        if (filePath.contains("..")) {
            throw new FileNotFoundException("Illegal path: " + filePath);
        }
        if (!filePath.startsWith(root)) {
            throw new FileNotFoundException("Path is not under configured root: " + filePath);
        }
        Path path = Paths.get(filePath);
        if (!Files.exists(path)) {
            throw new FileNotFoundException(filePath);
        }
        // dereference links
        while (Files.isSymbolicLink(path)) {
            // dereference if link
            path = Files.readSymbolicLink(path);
            if (!Files.exists(path)) {
                throw new FileNotFoundException(filePath);
            }
        }
        String relativePath = filePath.substring(root.length());
        long length = Files.size(path);
        blobInfo = new BlobInfo(blobInfo); // copy
        blobInfo.setKey(getBlobProviderId() + ":" + relativePath);
        blobInfo.setLength(Long.valueOf(length));
        if (blobInfo.getFilename() == null) {
            blobInfo.setFilename(Paths.get(filePath).getFileName().toString());
        }
        if (blobInfo.getDigest() == null) {
            try (InputStream in = Files.newInputStream(path)) {
                blobInfo.setDigest(DigestUtils.sha256Hex(in));
            }
        }
        return managedBlob(blobInfo);
    }

    private SimpleManagedBlob managedBlob(BlobInfo info) {
        return configuredRoot == null ? new SimpleManagedBlob(info)
                : new SimpleManagedBlob(getBlobProviderId(), info, this);
    }

}
