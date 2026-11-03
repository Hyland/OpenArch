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

package com.hyland.openarch.ecm.core.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import org.apache.commons.lang3.mutable.MutableBoolean;
import org.apache.commons.lang3.mutable.MutableObject;
import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.PathRef;
import com.hyland.openarch.ecm.core.schema.types.resolver.AbstractObjectResolver;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver;

/**
 * This {@link ObjectResolver} allows to manage integrity for fields containing {@link DocumentModel} references (id or
 * path).
 * <p>
 * Resolved references must be either a path or an id, default mode is id. Storing path keep link with place in the
 * Document hierarchy no matter which Document is referenced. Storing id track the Document no matter where the Document
 * is stored.
 * </p>
 * <p>
 * All references, id or path, are prefixed with the document expected repository name. For example :
 * </p>
 * <ul>
 * <li>default:352c21bc-f908-4507-af99-411d3d84ee7d</li>
 * <li>test:/path/to/my/doc</li>
 * </ul>
 * <p>
 * The {@link #fetch(Object)} method returns {@link DocumentModel}. The {@link #fetch(Class, Object)} returns
 * {@link DocumentModel} or specific document adapter.
 * </p>
 * <p>
 * To use it, put the following code in your schema XSD :
 * </p>
 *
 * <pre>
 * {@code
 * <!-- default resolver is an id based resolver -->
 * <xs:simpleType name="favoriteDocument1">
 *   <xs:restriction base="xs:string" ref:resolver="documentResolver" />
 * </xs:simpleType>
 *
 * <!-- store id -->
 * <xs:simpleType name="favoriteDocument2">
 *   <xs:restriction base="xs:string" ref:resolver="documentResolver" ref:store="id" />
 * </xs:simpleType>
 *
 * <!-- store path -->
 * <xs:simpleType name="bestDocumentRepositoryPlace">
 *   <xs:restriction base="xs:string" ref:resolver="documentResolver" ref:store="path" />
 * </xs:simpleType>
 * }
 * </pre>
 *
 * @since 7.1
 */
public class DocumentModelResolver extends AbstractObjectResolver implements ObjectResolver {

    private static final long serialVersionUID = 1L;

    public static final String PARAM_STORE = "store";

    public static final String STORE_REPO_AND_PATH = "path";

    /** Since 10.2 */
    public static final String STORE_PATH_ONLY = "pathOnly";

    public static final String STORE_REPO_AND_ID = "id";

    /** Since 10.2 */
    public static final String STORE_ID_ONLY = "idOnly";

    public enum MODE {
        /** Reference is a path prefixed with a repository. */
        REPO_AND_PATH_REF,
        /** Reference is an id prefixed with a repository. */
        REPO_AND_ID_REF,
        /** Reference is a path. */
        PATH_ONLY_REF,
        /** Reference is an id. */
        ID_ONLY_REF,
    }

    protected static final String MESSAGES_BUNDLE = "core_messages";

    private MODE mode = MODE.REPO_AND_ID_REF;

    private final Supplier<CoreSessionAccess> sessions;

    public DocumentModelResolver() {
        sessions = null;
    }

    public DocumentModelResolver(Supplier<CoreSessionAccess> sessions) {
        this.sessions = Objects.requireNonNull(sessions);
    }

    private CoreSession openSession(String repositoryName) {
        return sessions == null ? CoreInstance.getCoreSession(repositoryName)
                : sessions.get().getSession(repositoryName);
    }

    public MODE getMode() {
        return mode;
    }

    private List<Class<?>> managedClasses = null;

    @Override
    public List<Class<?>> getManagedClasses() {
        if (managedClasses == null) {
            managedClasses = new ArrayList<>();
            managedClasses.add(DocumentModel.class);
        }
        return managedClasses;
    }

    @Override
    public void configure(Map<String, String> parameters) throws IllegalStateException {
        super.configure(parameters);
        String store = parameters.get(PARAM_STORE);
        if (store == null) {
            store = ""; // use default
        }
        switch (store) {
        case STORE_PATH_ONLY:
            mode = MODE.PATH_ONLY_REF;
            break;
        case STORE_ID_ONLY:
            mode = MODE.ID_ONLY_REF;
            break;
        case STORE_REPO_AND_PATH:
            mode = MODE.REPO_AND_PATH_REF;
            break;
        case STORE_REPO_AND_ID:
        default:
            mode = MODE.REPO_AND_ID_REF;
            store = STORE_REPO_AND_ID;
            break;
        }
        this.parameters.put(PARAM_STORE, store);
    }

    @Override
    public boolean validate(Object value) {
        return validate(value, null);
    }

    @Override
    public boolean validate(Object value, Object context) {
        if (!validation) {
            return true;
        }
        MutableBoolean validated = new MutableBoolean();
        resolve(value, context, (session, docRef) -> {
            if (session.exists(docRef)) {
                validated.setTrue();
            }
        });
        return validated.isTrue();
    }

    @Override
    public Object fetch(Object value) {
        return fetch(value, null);
    }

    @Override
    public Object fetch(Object value, Object context) {
        MutableObject<DocumentModel> docHolder = new MutableObject<>();
        resolve(value, context, (session, docRef) -> {
            if (session.exists(docRef)) {
                DocumentModel doc = session.getDocument(docRef);
                docHolder.setValue(doc);
            }
        });
        return docHolder.getValue();
    }

    /**
     * Resolves the value (in the context) into a session and docRef, and passes them to the resolver.
     * <p>
     * The resolver is not called if the value cannot be resolved.
     */
    protected void resolve(Object value, Object context, BiConsumer<CoreSession, DocumentRef> resolver) {
        checkConfig();
        if (!(value instanceof String)) {
            return;
        }
        REF ref = REF.fromValue((String) value);
        if (ref == null) {
            return;
        }
        CoreSession session;
        if (ref.repo != null) {
            // we have an explicit repository name
            if (context != null && ref.repo.equals(((CoreSession) context).getRepositoryName())) {
                // if it's the same repository as the context session, use it directly
                session = (CoreSession) context;
            } else {
                // otherwise open a new one
                session = openSession(ref.repo);
            }
        } else {
            // use session from context
            session = (CoreSession) context;
            if (session == null) {
                // use the default repository if none is provided in the context
                session = openSession(null);
            }
        }
        DocumentRef docRef;
        switch (mode) {
        case ID_ONLY_REF:
        case REPO_AND_ID_REF:
            docRef = new IdRef(ref.ref);
            break;
        case PATH_ONLY_REF:
        case REPO_AND_PATH_REF:
            docRef = new PathRef(ref.ref);
            break;
        default:
            // unknown ref type
            return;
        }
        resolver.accept(session, docRef);
    }

    @Override
    public <T> T fetch(Class<T> type, Object value) throws IllegalStateException {
        checkConfig();
        DocumentModel doc = (DocumentModel) fetch(value);
        if (doc != null) {
            if (type.isInstance(doc)) {
                return type.cast(doc);
            }
        }
        return null;
    }

    @Override
    public Object getReference(Object entity) throws IllegalStateException {
        checkConfig();
        if (entity instanceof DocumentModel doc) {
            switch (mode) {
            case ID_ONLY_REF:
                return doc.getId();
            case PATH_ONLY_REF:
                return doc.getPath().toString();
            case REPO_AND_ID_REF:
                return doc.getRepositoryName() + ":" + doc.getId();
            case REPO_AND_PATH_REF:
                return doc.getRepositoryName() + ":" + doc.getPath().toString();
            }
        }
        return null;
    }

    @Override
    public String getConstraintErrorMessage(Object invalidValue, Locale locale) {
        checkConfig();
        switch (mode) {
        case ID_ONLY_REF:
        case REPO_AND_ID_REF:
            return getConstraintErrorMessage(MESSAGES_BUNDLE, "id", invalidValue, locale);
        case PATH_ONLY_REF:
        case REPO_AND_PATH_REF:
            return getConstraintErrorMessage(MESSAGES_BUNDLE, "path", invalidValue, locale);
        default:
            return getDefaultConstrainErrorMessage(invalidValue);
        }
    }

    protected static final class REF {

        protected String repo;

        protected String ref;

        protected REF() {
        }

        protected static REF fromValue(String value) {
            String[] split = value.split(":");
            if (split.length == 1) {
                REF ref = new REF();
                ref.repo = null; // caller will use context session, or the default repo
                ref.ref = split[0];
                return ref;
            }
            if (split.length == 2) {
                REF ref = new REF();
                ref.repo = split[0];
                ref.ref = split[1];
                return ref;
            }
            return null;
        }

    }

}
