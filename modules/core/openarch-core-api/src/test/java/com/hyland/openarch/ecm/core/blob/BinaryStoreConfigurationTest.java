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
package com.hyland.openarch.ecm.core.blob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BinaryStoreConfigurationTest {

    @TempDir
    Path directory;

    @Test
    void readsExistingXmlIncludingWhitespaceCommentsAndUnknownElements() throws Exception {
        var file = Files.writeString(directory.resolve("config.xml"), """
                <?xml version="1.0" encoding="UTF-8"?>
                <binary-store>
                  <!-- existing layout -->
                  <digest> SHA-256 </digest>
                  <depth> 3 </depth>
                  <future-setting>ignored</future-setting>
                </binary-store>
                """);
        assertThat(LocalBlobStoreConfiguration.readConfiguration(file))
                .isEqualTo(new BinaryStoreConfiguration("SHA-256", 3));
    }

    @Test
    void writesTheExistingXmlShapeAndRoundTripsPathsWithSpaces() throws Exception {
        var file = directory.resolve("config with spaces.xml");
        var configuration = new BinaryStoreConfiguration("MD5", 2);
        LocalBlobStoreConfiguration.writeConfiguration(file, configuration);
        assertThat(file).content().contains("<?xml", "<binary-store>", "<digest>MD5</digest>", "<depth>2</depth>");
        assertThat(LocalBlobStoreConfiguration.readConfiguration(file)).isEqualTo(configuration);
    }

    @Test
    void absentFieldsRetainThePreviousNullDigestAndZeroDepth() throws Exception {
        var file = Files.writeString(directory.resolve("config.xml"), "<binary-store/>");
        assertThat(LocalBlobStoreConfiguration.readConfiguration(file))
                .isEqualTo(new BinaryStoreConfiguration(null, 0));
    }

    @Test
    void missingFileCreatesDefaultsButExistingLayoutIsNotOverwritten() throws Exception {
        var configuration = new LocalBlobStoreConfiguration(Map.of(), directory);
        assertThat(configuration.layout)
                .isEqualTo(new BinaryStoreConfiguration(DigestConfiguration.DEFAULT_DIGEST_ALGORITHM, 2));
        var file = directory.resolve("binaries/config.xml");
        String existing = "<binary-store><digest>MD5</digest><depth>3</depth></binary-store>";
        Files.writeString(file, existing);
        assertThat(new LocalBlobStoreConfiguration(Map.of(), directory).layout)
                .isEqualTo(new BinaryStoreConfiguration("MD5", 3));
        assertThat(Files.readString(file)).isEqualTo(existing);
    }

    @Test
    void malformedXmlAndNumbersFailExplicitly() throws Exception {
        for (String xml : new String[] { "<binary-store>", "<binary-store><depth>bad</depth></binary-store>" }) {
            var file = Files.writeString(directory.resolve("config.xml"), xml);
            assertThatThrownBy(() -> LocalBlobStoreConfiguration.readConfiguration(file))
                    .isInstanceOf(IOException.class);
        }
    }

    @Test
    void externalEntitiesCannotSupplyConfigurationValues() throws Exception {
        var external = Files.writeString(directory.resolve("external.txt"), "MD5");
        var file = Files.writeString(directory.resolve("config.xml"), """
                <!DOCTYPE binary-store [<!ENTITY external SYSTEM "%s">]>
                <binary-store><digest>&external;</digest><depth>2</depth></binary-store>
                """.formatted(external.toUri()));
        assertThatThrownBy(() -> LocalBlobStoreConfiguration.readConfiguration(file)).isInstanceOf(IOException.class);
    }
}
