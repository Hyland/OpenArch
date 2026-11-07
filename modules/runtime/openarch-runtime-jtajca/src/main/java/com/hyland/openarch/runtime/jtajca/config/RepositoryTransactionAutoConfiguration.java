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
package com.hyland.openarch.runtime.jtajca.config;

import javax.transaction.xa.XAException;

import jakarta.transaction.TransactionManager;
import jakarta.transaction.UserTransaction;

import org.apache.geronimo.transaction.manager.TransactionManagerImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.jta.JtaTransactionManager;
import org.springframework.transaction.jta.UserTransactionAdapter;

/**
 * Explicitly imported JTA infrastructure for isolated contexts. Does not install a process-global manager;
 * production imperative transaction facilities are configured separately.
 */
@AutoConfiguration
@ConditionalOnMissingBean(PlatformTransactionManager.class)
@EnableConfigurationProperties(RepositoryTransactionProperties.class)
public class RepositoryTransactionAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean({ TransactionManager.class, UserTransaction.class })
    public TransactionManagerImpl geronimoTransactionManager(RepositoryTransactionProperties properties)
            throws XAException {
        return new TransactionManagerImpl(properties.transactionTimeout());
    }

    @Bean
    @ConditionalOnMissingBean(UserTransaction.class)
    public UserTransaction userTransaction(TransactionManager transactionManager) {
        return new UserTransactionAdapter(transactionManager);
    }

    @Bean
    public JtaTransactionManager repositoryTransactionManager(UserTransaction userTransaction,
            ObjectProvider<TransactionManager> transactionManagers) {
        TransactionManager transactionManager = transactionManagers.getIfAvailable();
        return transactionManager == null ? new JtaTransactionManager(userTransaction)
                : new JtaTransactionManager(userTransaction, transactionManager);
    }
}
