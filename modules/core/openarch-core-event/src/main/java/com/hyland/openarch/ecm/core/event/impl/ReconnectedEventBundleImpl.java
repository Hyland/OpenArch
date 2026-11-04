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

package com.hyland.openarch.ecm.core.event.impl;

import java.io.Serializable;
import java.rmi.dgc.VMID;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentNotFoundException;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.event.DeletedDocumentModel;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventBundle;
import com.hyland.openarch.ecm.core.event.EventContext;
import com.hyland.openarch.ecm.core.event.LegacyEventRuntimeServices;
import com.hyland.openarch.ecm.core.event.ReconnectedEventBundle;
import com.hyland.openarch.runtime.api.login.LoginContext;

/**
 * Default implementation for an {@link EventBundle} that need to be reconnected to a usable Session.
 *
 * @author tiry
 */
public class ReconnectedEventBundleImpl implements ReconnectedEventBundle {

    private static final long serialVersionUID = 1L;

    protected EventBundle sourceEventBundle;

    /** Lister name or names. */
    protected String listenerName;

    protected transient List<Event> reconnectedEvents;

    protected transient LoginContext loginCtx;

    protected transient CoreSession reconnectedCoreSession;

    private transient CoreSessionAccess sessions;

    private boolean nativeSessionAccess;

    private static final Logger log = LogManager.getLogger(ReconnectedEventBundleImpl.class);

    protected ReconnectedEventBundleImpl() {
    }

    public ReconnectedEventBundleImpl(EventBundle sourceEventBundle) {
        this.sourceEventBundle = sourceEventBundle;
    }

    /** @since 5.6 */
    public ReconnectedEventBundleImpl(EventBundle sourceEventBundle, String listenerName) {
        this.sourceEventBundle = sourceEventBundle;
        this.listenerName = listenerName;
    }

    public ReconnectedEventBundleImpl(EventBundle sourceEventBundle, String listenerName, CoreSessionAccess sessions) {
        this(sourceEventBundle, listenerName);
        this.sessions = Objects.requireNonNull(sessions);
        nativeSessionAccess = true;
    }

    protected CoreSession getReconnectedCoreSession(String repoName, String originatingUserId) {
        if (reconnectedCoreSession == null) {
            if (nativeSessionAccess && sessions == null) {
                throw new IllegalStateException("Native event bundles must be reconnected with their receiving context");
            }
            loginCtx = sessions == null ? LegacyEventRuntimeServices.systemLogin() : sessions.loginSystem();
            try {
                reconnectedCoreSession = sessions == null
                        ? LegacyEventRuntimeServices.systemSession(repoName, originatingUserId)
                        : sessions.getSystemSession(repoName, originatingUserId);
            } catch (RuntimeException | Error e) {
                loginCtx.close();
                loginCtx = null;
                throw e;
            }
        } else {
            // Sanity Check
            if (repoName != null && !reconnectedCoreSession.getRepositoryName().equals(repoName)) {
                throw new IllegalStateException("Can no reconnected a Bundle tied to several Core instances !");
            }
        }
        return reconnectedCoreSession;
    }

    protected List<Event> getReconnectedEvents() {
        if (reconnectedEvents == null) {
            reconnectedEvents = new ArrayList<>();
            for (Event event : sourceEventBundle) {
                EventContext ctx = event.getContext();
                String repositoryName = ctx.getRepositoryName();
                CoreSession session;
                if (repositoryName == null) {
                    session = null;
                } else {
                    RepositoryPrincipal orig = ctx.getPrincipal();
                    session = getReconnectedCoreSession(repositoryName, orig.getActingId());
                }

                List<Object> newArgs = new ArrayList<>();
                for (Object arg : ctx.getArguments()) {
                    Object newArg = arg;
                    if (refetchDocumentModel(session, arg) && session.getPrincipal() != null) { // NOSONAR
                        DocumentModel oldDoc = (DocumentModel) arg;
                        DocumentRef ref = oldDoc.getRef();
                        if (ref != null) {
                            try {
                                if (session.exists(oldDoc.getRef())) {
                                    newArg = session.getDocument(oldDoc.getRef());
                                } else {
                                    // probably deleted doc
                                    newArg = new DeletedDocumentModel(oldDoc);
                                }
                            } catch (DocumentNotFoundException e) {
                                log.error("Can not refetch Doc with ref {}" , ref, e);
                            }
                        }
                    }
                    // XXX treat here other cases !!!!
                    newArgs.add(newArg);
                }

                EventContext newCtx = null;
                if (ctx instanceof DocumentEventContext) {
                    newCtx = new DocumentEventContext(session, ctx.getPrincipal(), (DocumentModel) newArgs.get(0),
                            (DocumentRef) newArgs.get(1));
                } else if (ctx instanceof GovernanceEventContext governanceEventContext) {
                    newCtx = new GovernanceEventContext(session, ctx.getPrincipal());
                    ((GovernanceEventContext) newCtx).setDeletedChildDocumentsData(
                            governanceEventContext.getDeletedChildDocumentsData());
                } else {
                    newCtx = new EventContextImpl(session, ctx.getPrincipal());
                    ((EventContextImpl) newCtx).setArgs(newArgs.toArray());
                }

                Map<String, Serializable> newProps = new HashMap<>();
                for (Entry<String, Serializable> prop : ctx.getProperties().entrySet()) {
                    Serializable propValue = prop.getValue();
                    if (refetchDocumentModel(session, propValue)) {
                        DocumentModel oldDoc = (DocumentModel) propValue;
                        DocumentRef oldRef = oldDoc.getRef();
                        try {
                            if (session.exists(oldRef)) { // NOSONAR
                                propValue = session.getDocument(oldRef);
                            } else {
                                log.warn("Listener %scannot refetch missing document: %s (%s)".formatted(
                                        listenerName == null ? "" : "'%s' ".formatted(listenerName), oldRef,
                                        oldDoc.getPathAsString()));
                            }
                        } catch (DocumentNotFoundException e) {
                            log.error("Can not refetch Doc with ref {} {}", oldRef, e);
                        }
                    }
                    // XXX treat here other cases !!!!
                    newProps.put(prop.getKey(), propValue);
                }
                newCtx.setProperties(newProps);
                Event newEvt = new EventImpl(event.getName(), newCtx, event.getFlags(), event.getTime());
                reconnectedEvents.add(newEvt);
            }
        }
        return reconnectedEvents;
    }

    protected boolean refetchDocumentModel(CoreSession session, Object eventProperty) {
        if (eventProperty instanceof DocumentModel doc && session != null) {
            return !Boolean.TRUE.equals(doc.getContextData(SKIP_REFETCH_DOCUMENT_CONTEXT_KEY));
        }
        return false;
    }

    @Override
    public String getName() {
        return sourceEventBundle.getName();
    }

    @Override
    public VMID getSourceVMID() {
        return sourceEventBundle.getSourceVMID();
    }

    @Override
    public boolean hasRemoteSource() {
        return sourceEventBundle.hasRemoteSource();
    }

    @Override
    public boolean isEmpty() {
        return sourceEventBundle.isEmpty();
    }

    @Override
    public Event peek() {
        return getReconnectedEvents().get(0);
    }

    @Override
    public void push(Event event) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int size() {
        return sourceEventBundle.size();
    }

    @Override
    public Iterator<Event> iterator() {
        return getReconnectedEvents().iterator();
    }

    @Override
    public void disconnect() {
        reconnectedCoreSession = null;
        reconnectedEvents = null;
        if (loginCtx != null) {
            loginCtx.close();
            loginCtx = null;
        }
    }

    @Override
    public boolean containsEventName(String eventName) {
        return sourceEventBundle.containsEventName(eventName);
    }

    public List<String> getEventNames() {
        List<String> eventNames = new ArrayList<>();
        for (Event event : sourceEventBundle) {
            eventNames.add(event.getName());
        }
        return eventNames;
    }
}
