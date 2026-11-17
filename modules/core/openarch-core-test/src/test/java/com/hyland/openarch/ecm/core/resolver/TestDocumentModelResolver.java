/*
 * (C) Copyright 2014-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static com.hyland.openarch.ecm.core.model.DocumentModelResolver.PARAM_STORE;
import static com.hyland.openarch.ecm.core.model.DocumentModelResolver.STORE_ID_ONLY;
import static com.hyland.openarch.ecm.core.model.DocumentModelResolver.STORE_PATH_ONLY;
import static com.hyland.openarch.ecm.core.model.DocumentModelResolver.STORE_REPO_AND_ID;
import static com.hyland.openarch.ecm.core.model.DocumentModelResolver.STORE_REPO_AND_PATH;
import static com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver.NAME_KEY;
import static com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver.VALIDATION_PARAMETER_KEY;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ContextConfiguration;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.ACL;
import com.hyland.openarch.ecm.core.api.validation.DocumentValidationService;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.ecm.core.model.DocumentModelResolver;
import com.hyland.openarch.ecm.core.model.DocumentModelResolver.MODE;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import java.util.Objects;

@ContextConfiguration(classes = TestDocumentModelResolver.ResolverModel.class)
public class TestDocumentModelResolver extends SpringRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class ResolverModel {
        @Bean
        ContentModelResource resolverSchemas() {
            return model("test-document-resolver-contrib-schemas.json");
        }

        @Bean
        ContentModelResource resolverTypes() {
            return model("test-document-resolver-contrib-types.json");
        }

        private static ContentModelResource model(String name) {
            return new ContentModelResource(name,
                    Objects.requireNonNull(TestDocumentModelResolver.class.getResource("/model/" + name)), false);
        }
    }

    protected static final String REPO_AND_ID_XPATH = "dr_docRepoAndIdRef";

    protected static final String REPO_AND_PATH_XPATH = "dr_docRepoAndPathRef";

    @Inject
    protected DocumentValidationService validator;

    @Inject
    protected LoginService loginService;

    protected DocumentModel doc;

    protected String repoAndIdRef;

    protected String idOnlyRef;

    protected String repoAndPathRef;

    protected String pathOnlyRef;

    @BeforeEach
    public void setup() throws Exception {
        doc = session.createDocumentModel("/", "doc1", "TestResolver");
        doc.create();
        repoAndIdRef = doc.getRepositoryName() + ":" + doc.getId();
        idOnlyRef = doc.getId();
        repoAndPathRef = doc.getRepositoryName() + ":" + doc.getPathAsString();
        pathOnlyRef = doc.getPathAsString();
        session.save();
    }

    @Test
    public void supportedClasses() throws Exception {
        List<Class<?>> classes = new DocumentModelResolver(() -> sessions).getManagedClasses();
        assertEquals(1, classes.size());
        assertTrue(classes.contains(DocumentModel.class));
    }

    @Test
    public void testLifecycleNoConfigurationFetch() {
        assertThrows(IllegalStateException.class, () -> new DocumentModelResolver(() -> sessions).fetch("/doc1"));
    }

    @Test
    public void testLifecycleNoConfigurationFetchCast() {
        assertThrows(IllegalStateException.class,
                () -> new DocumentModelResolver(() -> sessions).fetch(DocumentModel.class, repoAndIdRef));
    }

    @Test
    public void testLifecycleNoConfigurationGetReference() {
        assertThrows(IllegalStateException.class, () -> new DocumentModelResolver(() -> sessions).getReference(doc));
    }

    @Test
    public void testLifecycleNoConfigurationGetParameters() {
        assertThrows(IllegalStateException.class, () -> new DocumentModelResolver(() -> sessions).getParameters());
    }

    @Test
    public void testLifecycleNoConfigurationGetConstraintErrorMessage() {
        assertThrows(IllegalStateException.class,
                () -> new DocumentModelResolver(() -> sessions).getConstraintErrorMessage(null, Locale.ENGLISH));
    }

    @Test
    public void testLifecycleConfigurationTwice() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        dmrr.configure(parameters);
        assertThrows(IllegalStateException.class, () -> dmrr.configure(parameters));
    }

    @Test
    public void testConfigurationDefaultIdRef() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertEquals(MODE.REPO_AND_ID_REF, dmrr.getMode());
        Map<String, Object> outputParameters = dmrr.getParameters();
        assertEquals(STORE_REPO_AND_ID, outputParameters.get(PARAM_STORE));
    }

    @Test
    public void testConfigurationIdRef() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        HashMap<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_ID);
        dmrr.configure(parameters);
        assertEquals(MODE.REPO_AND_ID_REF, dmrr.getMode());
        Map<String, Object> outputParameters = dmrr.getParameters();
        assertEquals(STORE_REPO_AND_ID, outputParameters.get(PARAM_STORE));
    }

    @Test
    public void testConfigurationPathRef() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        HashMap<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        assertEquals(MODE.REPO_AND_PATH_REF, dmrr.getMode());
        Map<String, Object> outputParameters = dmrr.getParameters();
        assertEquals(STORE_REPO_AND_PATH, outputParameters.get(PARAM_STORE));
    }

    @Test
    public void testValidateGoodIdRefWithDefaultConf() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertTrue(dmrr.validate(repoAndIdRef));
        assertTrue(dmrr.validate(idOnlyRef));
    }

    @Test
    public void testValidateGoodIdRefWithIdRefMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_ID);
        dmrr.configure(parameters);
        assertTrue(dmrr.validate(repoAndIdRef));
        assertTrue(dmrr.validate(idOnlyRef));
    }

    @Test
    public void testValidateIdRefFailedWithBadValue() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertFalse(dmrr.validate("BAD uuid !"));
    }

    @Test
    public void testValidateIdRefFailedWithPathMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        assertFalse(dmrr.validate(repoAndIdRef));
        assertFalse(dmrr.validate(idOnlyRef));
    }

    @Test
    public void testValidateGoodPathRefWithDefaultConf() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertFalse(dmrr.validate(repoAndPathRef));
        assertFalse(dmrr.validate(pathOnlyRef));
    }

    @Test
    public void testValidateGoodPathRefWithPathMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        assertTrue(dmrr.validate(repoAndPathRef));
        assertTrue(dmrr.validate(pathOnlyRef));
    }

    @Test
    public void testValidatePathRedFailedWithBadValue() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertFalse(dmrr.validate("test:BAD path !"));
    }

    @Test
    public void testValidatePathRedFailedWithBadRepository() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertFalse(dmrr.validate("badrepo:" + doc.getPathAsString()));
    }

    @Test
    public void testValidatePathRefFailedWithIdMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_ID);
        dmrr.configure(parameters);
        assertFalse(dmrr.validate(repoAndPathRef));
        assertFalse(dmrr.validate(pathOnlyRef));
    }

    @Test
    public void testValidateInvalidValueWhenDisablingValidation() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(VALIDATION_PARAMETER_KEY, Boolean.FALSE.toString());
        dmrr.configure(parameters);
        assertTrue(dmrr.validate("invalid ID or REF"));
    }

    @Test
    public void testFetchGoodIdRefWithDefaultConf() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());

        Object entity = dmrr.fetch(repoAndIdRef);
        assertTrue(entity instanceof DocumentModel);
        assertEquals("doc1", ((DocumentModel) entity).getName());

        entity = dmrr.fetch(idOnlyRef);
        assertTrue(entity instanceof DocumentModel);
        assertEquals("doc1", ((DocumentModel) entity).getName());
    }

    @Test
    public void testFetchGoodIdRefWithIdRef() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_ID);
        dmrr.configure(parameters);

        Object entity = dmrr.fetch(repoAndIdRef);
        assertTrue(entity instanceof DocumentModel);
        assertEquals("doc1", ((DocumentModel) entity).getName());

        entity = dmrr.fetch(idOnlyRef);
        assertTrue(entity instanceof DocumentModel);
        assertEquals("doc1", ((DocumentModel) entity).getName());
    }

    @Test
    public void testFetchIdRefFailedWithBadValue() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertNull(dmrr.fetch("test:BAD value !"));
    }

    @Test
    public void testFetchIdRefFailedWithBadRepository() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertNull(dmrr.fetch("badrepo:" + doc.getId()));
    }

    @Test
    public void testFetchIdRefFailedWithPathMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        assertNull(dmrr.fetch(repoAndIdRef));
        assertNull(dmrr.fetch(idOnlyRef));
    }

    @Test
    public void testFetchGoodPathRefWithDefaultConf() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertNull(dmrr.fetch(repoAndPathRef));
        assertNull(dmrr.fetch(pathOnlyRef));
    }

    @Test
    public void testFetchGoodPathRefWithPathMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);

        Object entity = dmrr.fetch(repoAndPathRef);
        assertTrue(entity instanceof DocumentModel);
        assertEquals("doc1", ((DocumentModel) entity).getName());

        entity = dmrr.fetch(pathOnlyRef);
        assertTrue(entity instanceof DocumentModel);
        assertEquals("doc1", ((DocumentModel) entity).getName());
    }

    @Test
    public void testFetchPathRefFailedWithBadValue() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        assertNull(dmrr.fetch("test:BAD value !"));
    }

    @Test
    public void testFetchPathRefFailedWithBadRepository() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        assertNull(dmrr.fetch("badrepo:" + doc.getPathAsString()));
    }

    @Test
    public void testFetchPathRefFailedWithIdMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_ID);
        dmrr.configure(parameters);
        assertNull(dmrr.fetch(repoAndPathRef));
        assertNull(dmrr.fetch(pathOnlyRef));
    }

    @Test
    public void testFetchCastDocumentModelIdMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        Map<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_ID);
        dmrr.configure(parameters);

        DocumentModel document = dmrr.fetch(DocumentModel.class, repoAndIdRef);
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        document = dmrr.fetch(DocumentModel.class, idOnlyRef);
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        assertNull(dmrr.fetch(DocumentModel.class, repoAndPathRef));
        assertNull(dmrr.fetch(DocumentModel.class, pathOnlyRef));
        assertNull(dmrr.fetch(DocumentModel.class, "test:uuid1234567890"));
        assertNull(dmrr.fetch(DocumentModel.class, "badrepo:" + doc.getId()));
    }

    @Test
    public void testFetchCastDocumentModelPathMode() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        HashMap<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        DocumentModel document = dmrr.fetch(DocumentModel.class, repoAndPathRef);
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        document = dmrr.fetch(DocumentModel.class, pathOnlyRef);
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        assertNull(dmrr.fetch(DocumentModel.class, repoAndIdRef));
        assertNull(dmrr.fetch(DocumentModel.class, idOnlyRef));
        assertNull(dmrr.fetch(DocumentModel.class, "test:/doc/toto"));
        assertNull(dmrr.fetch(DocumentModel.class, "badrepo:" + doc.getPathAsString()));
    }

    @Test
    public void testFetchCastDoesntSupportDocumentType() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertNull(dmrr.fetch(InternalDocument.class, repoAndIdRef));
        assertNull(dmrr.fetch(InternalDocument.class, idOnlyRef));
    }

    @Test
    public void testFetchCastDoesntSupportStupidTypes() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertNull(dmrr.fetch(List.class, repoAndIdRef));
        assertNull(dmrr.fetch(List.class, idOnlyRef));
    }

    @Test
    public void testGetReferenceRepoAndId() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        HashMap<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_ID);
        dmrr.configure(parameters);
        assertEquals(repoAndIdRef, dmrr.getReference(doc));
    }

    @Test
    public void testGetReferenceRepoAndPath() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        HashMap<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_REPO_AND_PATH);
        dmrr.configure(parameters);
        assertEquals(repoAndPathRef, dmrr.getReference(doc));
    }

    @Test
    public void testGetReferenceIdOnly() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        HashMap<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_ID_ONLY);
        dmrr.configure(parameters);
        assertEquals(idOnlyRef, dmrr.getReference(doc));
    }

    @Test
    public void testGetReferencePathOnly() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        HashMap<String, String> parameters = new HashMap<>();
        parameters.put(PARAM_STORE, STORE_PATH_ONLY);
        dmrr.configure(parameters);
        assertEquals(pathOnlyRef, dmrr.getReference(doc));
    }

    @Test
    public void testGetReferenceInvalid() {
        DocumentModelResolver dmrr = new DocumentModelResolver(() -> sessions);
        dmrr.configure(new HashMap<>());
        assertNull(dmrr.getReference("nothing"));
    }

    @Test
    public void testConfigurationIsLoaded() {
        DocumentModelResolver idResolver = (DocumentModelResolver) session.getSchemaManager()
                                                                          .getField(REPO_AND_ID_XPATH)
                                                                          .getType()
                                                                          .getObjectResolver();
        assertEquals(MODE.REPO_AND_ID_REF, idResolver.getMode());
        assertEquals(STORE_REPO_AND_ID, idResolver.getParameters().get(PARAM_STORE));
        DocumentModelResolver pathResolver = (DocumentModelResolver) session.getSchemaManager()
                                                                            .getField(REPO_AND_PATH_XPATH)
                                                                            .getType()
                                                                            .getObjectResolver();
        assertEquals(MODE.REPO_AND_PATH_REF, pathResolver.getMode());
        assertEquals(STORE_REPO_AND_PATH, pathResolver.getParameters().get(PARAM_STORE));
    }

    @Test
    public void testNullValueReturnNull() {
        assertNull(doc.getObjectResolver(REPO_AND_ID_XPATH).fetch());
        assertNull(doc.getObjectResolver(REPO_AND_ID_XPATH).fetch(DocumentModel.class));
        assertNull(doc.getObjectResolver(REPO_AND_PATH_XPATH).fetch());
        assertNull(doc.getObjectResolver(REPO_AND_PATH_XPATH).fetch(DocumentModel.class));
    }

    @Test
    public void testBadValuesValidationFailed() {
        doc.setPropertyValue(REPO_AND_ID_XPATH, "BAD id !");
        assertNull(doc.getObjectResolver(REPO_AND_ID_XPATH).fetch());
        assertFalse(doc.getObjectResolver(REPO_AND_ID_XPATH).validate());
        doc.setPropertyValue(REPO_AND_PATH_XPATH, "BAD path !");
        assertNull(doc.getObjectResolver(REPO_AND_PATH_XPATH).fetch());
        assertFalse(doc.getObjectResolver(REPO_AND_PATH_XPATH).validate());
        assertEquals(2, validator.validate(doc).numberOfViolations());
        TransactionHelper.setTransactionRollbackOnly();
    }

    @Test
    public void testIdRefCorrectValues() {
        doTestIdRefCorrectValues(REPO_AND_ID_XPATH, repoAndIdRef);
        // doTestIdRefCorrectValues(REPO_AND_ID_XPATH, idOnlyRef);
    }

    protected void doTestIdRefCorrectValues(String xpath, String ref) {
        doc.setPropertyValue(xpath, ref);
        DocumentModel document = (DocumentModel) doc.getObjectResolver(xpath).fetch();
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        document = doc.getObjectResolver(xpath).fetch(DocumentModel.class);
        assertNotNull(document);
        assertEquals("doc1", document.getName());
    }

    @Test
    public void testIdRefDoesntSupportPath() {
        doTestIdRefDoesntSupportPath(repoAndPathRef);
        doTestIdRefDoesntSupportPath(pathOnlyRef);
        TransactionHelper.setTransactionRollbackOnly();
    }

    protected void doTestIdRefDoesntSupportPath(String ref) {
        doc.setPropertyValue(REPO_AND_ID_XPATH, ref);
        assertNull(doc.getObjectResolver(REPO_AND_ID_XPATH).fetch());
    }

    @Test
    public void testPathRefCorrectValues() {
        doTestPathRefCorrectValues(REPO_AND_PATH_XPATH, repoAndPathRef);
        doTestPathRefCorrectValues(REPO_AND_PATH_XPATH, pathOnlyRef);
    }

    protected void doTestPathRefCorrectValues(String xpath, String ref) {
        doc.setPropertyValue(xpath, ref);
        DocumentModel document = (DocumentModel) doc.getObjectResolver(xpath).fetch();
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        document = doc.getObjectResolver(xpath).fetch(DocumentModel.class);
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        document = (DocumentModel) doc.getObjectResolver(xpath).fetch();
        assertNotNull(document);
        assertEquals("doc1", document.getName());
        document = doc.getObjectResolver(xpath).fetch(DocumentModel.class);
        assertNotNull(document);
        assertEquals("doc1", document.getName());
    }

    @Test
    public void testPathRefFieldDoesntSupportId() {
        doTestPathRefFieldDoesntSupportId(repoAndIdRef);
        doTestPathRefFieldDoesntSupportId(idOnlyRef);
        TransactionHelper.setTransactionRollbackOnly();
    }

    protected void doTestPathRefFieldDoesntSupportId(String ref) {
        doc.setPropertyValue(REPO_AND_PATH_XPATH, ref);
        assertNull(doc.getObjectResolver(REPO_AND_PATH_XPATH).fetch());
    }

    @Test
    public void testTranslation() {
        DocumentModelResolver iddmrr = new DocumentModelResolver(() -> sessions);
        iddmrr.configure(Map.of(NAME_KEY, "documentResolver", PARAM_STORE, STORE_REPO_AND_ID));
        checkMessage("document \"abc123\" not found.", iddmrr);
        DocumentModelResolver pathdmrr = new DocumentModelResolver(() -> sessions);
        pathdmrr.configure(Map.of(NAME_KEY, "documentResolver", PARAM_STORE, STORE_REPO_AND_PATH));
        checkMessage("\"abc123\" is not a valid document path.", pathdmrr);
        DocumentModelResolver pathdmrr2 = new DocumentModelResolver(() -> sessions);
        pathdmrr2.configure(Map.of(NAME_KEY, "myResolver", PARAM_STORE, STORE_REPO_AND_PATH));
        checkMessage("myResolver cannot resolve reference abc123", pathdmrr2);
    }

    @Test
    public void testUserWithNoAccessToDocument() {
        String userid = "foo";
        DocumentModelResolver resolver = new DocumentModelResolver(() -> sessions);
        Map<String, String> params = Collections.singletonMap(PARAM_STORE, STORE_REPO_AND_ID);
        resolver.configure(params);

        DocumentModel adminDoc = resolver.fetch(DocumentModel.class, repoAndIdRef);
        assertNotNull(adminDoc);
        adminDoc = resolver.fetch(DocumentModel.class, idOnlyRef);
        assertNotNull(adminDoc);

        try (var __ = loginService.loginPrincipal(new UserPrincipal(userid))) {
            DocumentModel doc = resolver.fetch(DocumentModel.class, repoAndIdRef);
            assertNull(doc);
            doc = resolver.fetch(DocumentModel.class, idOnlyRef);
            assertNull(doc);
        }
    }

    @Test
    public void testFetchWithReadPermission() {
        // document bob can not Read
        DocumentModel barDoc = session.createDocumentModel("/", "bar", "TestResolver");
        barDoc.create();
        ACL acl = barDoc.getLocalACL();
        barDoc.setACL(acl, true);
        // document bob can Read
        DocumentModel fooDoc = session.createDocumentModel("/", "foo", "TestResolver");
        fooDoc.setPropertyValue(REPO_AND_ID_XPATH, barDoc.getRepositoryName() + ":" + barDoc.getId());
        fooDoc.create();
        acl = fooDoc.getLocalACL();
        acl.add(ACE.builder().user("bob").permission("Read").build());
        fooDoc.setACL(acl, true);
        session.save();
        nextTransaction();

        CoreSession bobSession = getCoreSession("bob");
        DocumentModel resolvedDoc = (DocumentModel) fooDoc.getObjectResolver(REPO_AND_ID_XPATH).fetch(bobSession);
        // bob cannot read the referenced document
        assertNull(resolvedDoc);
    }

    private void checkMessage(String expected, DocumentModelResolver dmrr) {
        assertEquals(expected, dmrr.getConstraintErrorMessage("abc123", Locale.ENGLISH));
    }

}
