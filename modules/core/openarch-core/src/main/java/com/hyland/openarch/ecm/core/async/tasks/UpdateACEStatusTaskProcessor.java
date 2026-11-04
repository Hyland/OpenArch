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
package com.hyland.openarch.ecm.core.async.tasks;

import static com.hyland.openarch.async.tasks.TaskStatus.State.COMPLETED;
import static java.util.Objects.requireNonNullElse;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.KEY_ACE_BEGIN;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.KEY_ACE_CREATOR;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.KEY_ACE_END;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.KEY_ACE_GRANT;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.KEY_ACE_PERMISSION;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.KEY_ACE_PRINCIPAL;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.KEY_ACE_STATUS;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_ACL;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_ID;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_CONTENT;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.IterableQueryResult;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.ACL;
import com.hyland.openarch.ecm.core.query.sql.model.FromClause;
import com.hyland.openarch.ecm.core.query.sql.model.Operand;
import com.hyland.openarch.ecm.core.query.sql.model.Predicates;
import com.hyland.openarch.ecm.core.query.sql.model.Reference;
import com.hyland.openarch.ecm.core.query.sql.model.SelectClause;
import com.hyland.openarch.ecm.core.query.sql.model.Statement;
import com.hyland.openarch.ecm.core.query.sql.model.WhereClause;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import com.hyland.openarch.runtime.transaction.TransactionRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.runtime.api.login.LoginContext;

public class UpdateACEStatusTaskProcessor implements TaskProcessor<RepositoryTask> {

    private static final Logger log = LoggerFactory.getLogger(UpdateACEStatusTaskProcessor.class);

    public static final String UPDATE_ACE_STATUS_TASK_NAME = "updateAceStatus";

    public static final String TIMEOUT_PROPERTY = "timeout";

    public static final int DEFAULT_BATCH_SIZE = 20;

    /** The correlated wildcard item of the ACL list, used to project fields of the same ACE. */
    protected static final String ITEM = "/*1/";

    protected static final String ACL_PRINCIPAL = SYS_ACL + ITEM + KEY_ACE_PRINCIPAL;

    protected static final String ACL_PERMISSION = SYS_ACL + ITEM + KEY_ACE_PERMISSION;

    protected static final String ACL_GRANT = SYS_ACL + ITEM + KEY_ACE_GRANT;

    protected static final String ACL_CREATOR = SYS_ACL + ITEM + KEY_ACE_CREATOR;

    protected static final String ACL_BEGIN = SYS_ACL + ITEM + KEY_ACE_BEGIN;

    protected static final String ACL_END = SYS_ACL + ITEM + KEY_ACE_END;

    protected static final String ACL_STATUS = SYS_ACL + ITEM + KEY_ACE_STATUS;

    /** The ACEs that have become effective, or have expired, by the given time. */
    protected static Statement query(Instant now) {
        List<Operand> projection = Stream.of(SYS_ID, ACL_PRINCIPAL, ACL_PERMISSION, ACL_GRANT, ACL_CREATOR, ACL_BEGIN,
                ACL_END).map(name -> (Operand) new Reference(name)).toList();
        return new Statement(new SelectClause(projection), new FromClause(List.of(SYS_CONTENT)),
                new WhereClause(Predicates.or( //
                        Predicates.and(Predicates.eq(ACL_STATUS, ACE.Status.PENDING.ordinal()),
                                Predicates.lte(ACL_BEGIN, now)),
                        Predicates.and(Predicates.eq(ACL_STATUS, ACE.Status.EFFECTIVE.ordinal()),
                                Predicates.lte(ACL_END, now)))));
    }

    protected int batchSize = DEFAULT_BATCH_SIZE;

    private final TaskProcessorServices services;

    protected UpdateACEStatusTaskProcessor() {
        services = null;
    }

    public UpdateACEStatusTaskProcessor(TaskProcessorServices services) {
        this.services = Objects.requireNonNull(services);
    }

    protected TaskService getTaskService() {
        return Objects.requireNonNull(services, "Task processor services are not configured").tasks().get();
    }

    protected LoginContext loginUserOrSystem(String username) throws javax.security.auth.login.LoginException {
        return Objects.requireNonNull(services, "Task processor services are not configured").sessions()
                .loginUserOrSystem(username);
    }

    protected CoreSession getSession(String repositoryName) {
        return Objects.requireNonNull(services, "Task processor services are not configured").sessions()
                .getSession(repositoryName);
    }

    @Override
    public String getName() {
        return UPDATE_ACE_STATUS_TASK_NAME;
    }

    @Override
    public Class<RepositoryTask> getTaskClass() {
        return RepositoryTask.class;
    }

    @Override
    public void process(RepositoryTask task) {
        Duration batchTimeout = Duration.ofSeconds(
                requireNonNullElse((Long) task.getProperties().get(TIMEOUT_PROPERTY), 0L));
        int timeout = (int) requireNonNullElse(batchTimeout, Duration.ZERO).toSeconds();
        var asyncTasksService = getTaskService();
        var status = asyncTasksService.getStatus(task.getTaskId());

        TransactionHelper.startTransaction();
        var ok = false;
        try {
            String username = task.getUsername();
            String repository = task.getRepository();
            try (var __ = loginUserOrSystem(username)) {
                CoreSession session = repository == null ? null : getSession(repository);
                if (session != null) {
                    var updatedACECount = executeTask(session);
                    status.addProcessed(updatedACECount);
                }
            }
            // Update the status of the indexing task
            status.setState(COMPLETED);
            asyncTasksService.setStatus(status);
            ok = true;
        } catch (Exception e) {
            throw new RepositoryException(e);
        } finally {
            if (TransactionHelper.isTransactionActiveOrMarkedRollback()) {
                if (!ok) {
                    log.trace("{} is suspending, rollbacking", task.getTaskId());
                    TransactionHelper.setTransactionRollbackOnly();
                }
                TransactionHelper.commitOrRollbackTransaction();
            }
        }

    }

    private int executeTask(CoreSession session) {
        IterableQueryResult result = session.queryAndFetch(query(Instant.now()));
        Map<String, List<ACE>> docIdsToACEs = new HashMap<>();
        try {
            for (Map<String, Object> map : result) {
                String docId = (String) map.get(SYS_ID);
                List<ACE> aces = docIdsToACEs.computeIfAbsent(docId, k -> new ArrayList<>());
                String principal = (String) map.get(ACL_PRINCIPAL);
                String permission = (String) map.get(ACL_PERMISSION);
                Boolean grant = (Boolean) map.get(ACL_GRANT);
                String creator = (String) map.get(ACL_CREATOR);
                Instant begin = (Instant) map.get(ACL_BEGIN);
                Instant end = (Instant) map.get(ACL_END);
                ACE ace = ACE.builder()
                             .principal(principal)
                             .permission(permission)
                             .isGranted(grant)
                             .creator(creator)
                             .begin(begin)
                             .end(end)
                             .build();
                aces.add(ace);
            }
        } finally {
            result.close();
        }

        int aclUpdatedCount = 0;
        for (Map.Entry<String, List<ACE>> entry : docIdsToACEs.entrySet()) {
            try {
                DocumentRef ref = new IdRef(entry.getKey());
                DocumentModel doc = session.getDocument(ref);
                ACL acl = doc.getLocalACL();
                // re-set the ACL to actually write the new status
                doc.setACL(acl, true);
                session.save();
                aclUpdatedCount++;
                if (aclUpdatedCount % batchSize == 0) {
                    if (TransactionHelper.isTransactionActiveOrMarkedRollback()) {
                        TransactionHelper.commitOrRollbackTransaction();
                    }
                    TransactionHelper.startTransaction();
                }
            } catch (TransactionRuntimeException e) {
                if (e.getMessage().contains("Transaction timeout")) {
                    batchSize = 1;
                }
                throw e;
            }
        }
        return aclUpdatedCount;
    }

}
