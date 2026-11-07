/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.storage.dbs;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_ID;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_IS_FOLDERISH;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_NAME;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_PARENT_ID;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_PATH;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_PATH_DEPTH;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSVER_IS_CHECKED_IN;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSVER_IS_VERSION;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSGOV_HAS_LEGAL_HOLD;
import static com.hyland.openarch.ecm.core.api.CoreSession.RETAIN_UNTIL_INDETERMINATE;
import static com.hyland.openarch.ecm.core.schema.MixinNames.SYS_FOLDERISH;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FOLDER;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE;

import java.time.Instant;
import java.util.Set;
import java.util.Objects;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.model.WriteResult;
import com.hyland.openarch.ecm.core.schema.DocumentType;
import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.config.CoreModelTestConfiguration;
import com.hyland.openarch.ecm.core.schema.types.Field;
import com.hyland.openarch.ecm.core.schema.types.FieldCharacteristics;
import com.hyland.openarch.ecm.core.schema.types.FieldCharacteristics.ValueSource;
import com.hyland.openarch.ecm.core.schema.types.SchemaImpl;
import com.hyland.openarch.ecm.core.schema.types.primitives.BooleanType;
import com.hyland.openarch.ecm.core.schema.types.primitives.StringType;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.security.SecurityPolicyService;
import com.hyland.openarch.ecm.core.storage.State;

@SpringJUnitConfig(TestDBSDocument.DocumentModelConfiguration.class)
public class TestDBSDocument {
    @Inject
    private TypeService typeService;

    private SchemaManager schemaManager;

    private DBSSession dbsSession;

    private SecurityService securityService;

    private SecurityPolicyService securityPolicyService;

    @Configuration(proxyBeanMethods = false)
    @Import(CoreModelTestConfiguration.class)
    static class DocumentModelConfiguration {

        @Bean
        ContentModelResource documentTypesPatch() {
            return new ContentModelResource("dbs-document-test",
                    Objects.requireNonNull(getClass().getResource("/model/test-dbsdocument-types.patch.json")), true);
        }
    }

    @BeforeEach
    public void setUp() {
        schemaManager = typeService.getDefaultSchemaManager();
        securityService = mock(SecurityService.class);
        securityPolicyService = mock(SecurityPolicyService.class);
        dbsSession = mock(DBSSession.class);
        var services = mock(DBSRepositoryServices.class);
        when(services.security()).thenReturn(securityService);
        when(dbsSession.getServices()).thenReturn(services);
        when(dbsSession.getSchemaManager()).thenReturn(schemaManager);
        when(dbsSession.getRepositoryName()).thenReturn("test");
        when(securityService.getSecurityPolicyService("test")).thenReturn(securityPolicyService);
    }

    @Test
    public void testFlagIsFolderish() {
        //create and test a dbsDocument from type folder
        DocumentType type = schemaManager.getDocumentType(SYS_FOLDER);
        boolean isFolder = new DBSDocument(getFolderDBSDocumentState(type), type, dbsSession, false).isFolder();
        assertTrue(isFolder);

        //create and test a dbsDocument from type file
        type = schemaManager.getDocumentType(SYS_FILE);
        isFolder = new DBSDocument(getFolderDBSDocumentState(type), type, dbsSession, false).isFolder();
        assertFalse(isFolder);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = { false, true })
    void indeterminateRetentionUsesLegalHoldWithoutAnIrreversibleBlobDeadline(boolean held) {
        var blobs = mock(DocumentBlobService.class);
        when(dbsSession.getServices().blobs()).thenReturn(blobs);
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        var state = getFolderDBSDocumentState(type);
        state.put(SYSGOV_HAS_LEGAL_HOLD, held);
        var doc = new DBSDocument(state, type, dbsSession, false);

        doc.setRetainUntil(RETAIN_UNTIL_INDETERMINATE);

        assertEquals(RETAIN_UNTIL_INDETERMINATE, doc.getRetainUntil());
        if (held) {
            verifyNoInteractions(blobs);
        } else {
            verify(blobs).notifySetLegalHold(doc, true);
        }
        verifyNoMoreInteractions(blobs);
        clearInvocations(blobs);

        Instant deadline = Instant.now().plusSeconds(60);
        doc.setRetainUntil(deadline);

        assertEquals(deadline, doc.getRetainUntil());
        verify(blobs).notifySetRetainUntil(doc, deadline);
        if (!held) {
            verify(blobs).notifySetLegalHold(doc, false);
        }
        verifyNoMoreInteractions(blobs);
        assertEquals(held, doc.hasLegalHold());
    }

    @Test
    public void ordinaryFieldHasDefaultCharacteristicsAndUsesStoredValue() {
        SchemaImpl schema = new SchemaImpl("custom", "custom");
        Field field = schema.addField("flag", BooleanType.INSTANCE, null, null);
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        DBSDocument doc = new DBSDocument(getFolderDBSDocumentState(type), type, dbsSession, false);
        State state = new State();
        state.put("custom_flag", Boolean.TRUE);

        assertFalse(field.isRepositoryManaged());
        assertSame(FieldCharacteristics.DEFAULT, field.getCharacteristics());
        assertTrue((Boolean) doc.getValueField(state, field, null, null));
    }

    @Test
    public void exceptionalSourceControlsManagedFallback() {
        SchemaImpl schema = new SchemaImpl("system", "sys");
        FieldCharacteristics computed = new FieldCharacteristics(true, ValueSource.COMPUTED, false, false, false, null,
                null, null, null, null);
        Field computedField = schema.addField("unknownComputed", StringType.INSTANCE, null, null, computed);
        FieldCharacteristics query = new FieldCharacteristics(true, ValueSource.QUERY_VIRTUAL, false, false, false,
                null, null, null, null, null);
        Field queryField = schema.addField("unknownQuery", StringType.INSTANCE, null, null, query);
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        DBSDocument doc = new DBSDocument(getFolderDBSDocumentState(type), type, dbsSession, false);
        State state = new State();
        state.put(queryField.getName(), "stored");

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> doc.getValueField(state, computedField, null, null));
        assertEquals("No computed system value handler for: sys_unknownComputed", e.getMessage());
        assertNull(doc.getValueField(state, queryField, null, null));
    }

    @Test
    public void pathAndDepthCoverRootPlacelessAndNestedDocuments() {
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        DBSDocument root = newDocument(type, "root", null, "");
        DBSDocument placeless = newDocument(type, "placeless-id", null, "placeless");
        DBSDocument firstLevel = newDocument(type, "first-id", "root", "first");
        DBSDocument nested = newDocument(type, "nested-id", "first-id", "nested");
        when(dbsSession.getDocument("root", true)).thenReturn(root);
        when(dbsSession.getDocument("first-id", true)).thenReturn(firstLevel);

        assertPath(root, "/", 0);
        assertPath(placeless, "placeless", 1);
        assertPath(firstLevel, "/first", 2);
        assertPath(nested, "/first/nested", 3);
    }

    private DBSDocument newDocument(DocumentType type, String id, String parentId, String name) {
        DBSDocumentState state = new DBSDocumentState();
        state.put(SYS_ID, id);
        if (parentId != null) {
            state.put(SYS_PARENT_ID, parentId);
        }
        state.put(SYS_NAME, name);
        return new DBSDocument(state, type, dbsSession, false);
    }

    private static void assertPath(InternalDocument doc, String path, int depth) {
        assertEquals(path, doc.getPath());
        assertEquals(path, doc.getValue(SYS_PATH));
        assertEquals(depth, doc.getValue(SYS_PATH_DEPTH));
    }

    @Test
    public void ignoredSystemOwnedWriteHasNoWriteSideEffects() {
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        DBSDocumentState state = getFolderDBSDocumentState(type);
        state.put(SYSVER_IS_CHECKED_IN, Boolean.TRUE);
        DBSDocument doc = new DBSDocument(state, type, dbsSession, false);
        clearInvocations(dbsSession);

        WriteResult result = doc.setValue(SYS_NAME, "ignored", null);

        assertSame(WriteResult.EMPTY, result);
        verifyNoInteractions(dbsSession);
    }

    @Test
    void autoCheckoutUsesTheReceivingSessionFactory() {
        var factory = mock(CoreSessionService.class);
        var facade = mock(CoreSession.class);
        var principal = new SystemPrincipal();
        when(dbsSession.getServices().coreSessions()).thenReturn(() -> factory);
        when(factory.createCoreSession("test", principal)).thenReturn(facade);
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        DBSDocumentState state = getFolderDBSDocumentState(type);
        state.put(SYS_ID, "auto-checkout");
        state.put(SYSVER_IS_CHECKED_IN, true);
        var document = new DBSDocument(state, type, dbsSession, false);
        when(securityPolicyService.hasPermission(document, principal, WRITE)).thenReturn(true);

        document.setValue(SYS_TITLE, "changed", principal);

        verify(factory).createCoreSession("test", principal);
        verify(facade).checkOut(new IdRef(document.getId()));
    }

    @Test
    public void ignoredSameValueVersionWriteHasNoWriteSideEffects() {
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        DBSDocumentState state = getFolderDBSDocumentState(type);
        state.put(SYS_TITLE, "title");
        state.put(SYSVER_IS_VERSION, Boolean.TRUE);
        DBSDocument doc = new DBSDocument(state, type, dbsSession, true);
        clearInvocations(dbsSession);

        WriteResult result = doc.setValue(SYS_TITLE, "title", null);

        assertSame(WriteResult.EMPTY, result);
        verifyNoInteractions(dbsSession);
    }

    private DBSDocumentState getFolderDBSDocumentState(DocumentType type) {
        DBSDocumentState docState = new DBSDocumentState();
        if (type != null && type.isFolder()) {
            docState.put(SYS_IS_FOLDERISH, Boolean.TRUE);
        }
        return docState;
    }

    @Test
    public void testFlagIsFolderishUpdatedAfterMixinChangeOnFile() {
        DocumentType type = schemaManager.getDocumentType(SYS_FILE);
        DBSDocument doc = new DBSDocument(getFolderDBSDocumentState(type), type, dbsSession, false);
        // initially file is not folderish
        assertFalse(doc.isFolder());
        // add a SysFolderish mixin
        doc.setPrimaryTypeAndMixinTypes(null, Set.of(SYS_FOLDERISH));
        assertTrue(doc.isFolder());
        // remove it, it's not folderish anymore
        doc.setPrimaryTypeAndMixinTypes(null, Set.of());
        assertFalse(doc.isFolder());
    }

    @Test
    public void testFlagIsFolderishUpdatedAfterMixinChangeOnFolder() {
        DocumentType type = schemaManager.getDocumentType(SYS_FOLDER);
        DBSDocument doc = new DBSDocument(getFolderDBSDocumentState(type), type, dbsSession, false);
        // a folder is already folderish from its primary type mixins
        assertTrue(doc.isFolder());
        // add a SysFolderish mixin
        doc.setPrimaryTypeAndMixinTypes(null, Set.of(SYS_FOLDERISH));
        assertTrue(doc.isFolder());
        // remove it, it's still folderish
        doc.setPrimaryTypeAndMixinTypes(null, Set.of());
        assertTrue(doc.isFolder());
    }

    @Test
    public void legalHoldDocumentIsUnderRetention() {
        DBSDocument doc = mock(DBSDocument.class);
        when(doc.hasLegalHold()).thenReturn(true);
        when(doc.isUnderRetentionOrLegalHold()).thenCallRealMethod();
        assertTrue(doc.isUnderRetentionOrLegalHold());
    }

    @Test
    public void markingADocumentAsRecordDoesNotBringItUnderRetention() {
        DBSDocument doc = mock(DBSDocument.class);
        when(doc.isRecord()).thenReturn(true);
        when(doc.isUnderRetentionOrLegalHold()).thenCallRealMethod();
        assertFalse(doc.isUnderRetentionOrLegalHold());
    }

    @Test
    public void retainedDocumentShouldBeRecordAndHaveValidRetainUntilDate() {
        DBSDocument doc = mock(DBSDocument.class);
        when(doc.isRecord()).thenReturn(true);
        Instant retainUntil = Instant.now().plusSeconds(1);
        when(doc.getRetainUntil()).thenReturn(retainUntil);

        when(doc.isUnderRetentionOrLegalHold()).thenCallRealMethod();

        assertTrue(doc.isUnderRetentionOrLegalHold());
    }

    @Test
    public void documentWouldNotBeRetainedOnceRetainUntilExpires() {
        DBSDocument doc = mock(DBSDocument.class);
        when(doc.isRecord()).thenReturn(true);
        Instant retainUntil = Instant.now();
        retainUntil = retainUntil.minusSeconds(1);
        when(doc.getRetainUntil()).thenReturn(retainUntil);

        when(doc.isUnderRetentionOrLegalHold()).thenCallRealMethod();

        assertFalse(doc.isUnderRetentionOrLegalHold());
    }

}
