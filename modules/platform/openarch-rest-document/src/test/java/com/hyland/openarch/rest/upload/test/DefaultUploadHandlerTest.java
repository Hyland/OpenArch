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
package com.hyland.openarch.rest.upload.test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.ecm.core.transientstore.SimpleTransientStore;
import com.hyland.openarch.ecm.core.transientstore.TransientStorageComponent;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStore;
import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.handler.DefaultUploadHandler;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.api.login.LoginService;

@Import(NativeUploadTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
public class DefaultUploadHandlerTest extends NativeRepositoryTest implements UploadHandlerContract {

    @Autowired
    UploadHandler handler;

    @Autowired
    LoginService logins;

    @Autowired
    TransientStorageComponent stores;

    @Override
    public UploadHandler uploadHandler() {
        return handler;
    }

    @Override
    public LoginService uploadLogins() {
        return logins;
    }

    @Override
    public TransientStorageComponent uploadStores() {
        return stores;
    }

    @Override
    @BeforeEach
    public void checkCurrentUser() {
        UploadHandlerContract.super.checkCurrentUser();
    }

    @Override
    @AfterEach
    public void cleanupTransientStore() {
        UploadHandlerContract.super.cleanupTransientStore();
    }

    @Test
    public void testHandler() {
        assertTrue(handler instanceof DefaultUploadHandler);
        TransientStore store = handler.getTransientStore();
        assertTrue(store instanceof SimpleTransientStore);
    }

    @Test
    public void testTokenRenewal() {
        Upload newUpload = handler.newUpload();
        String id = newUpload.getId();
        assertThrows(UnsupportedOperationException.class, () -> handler.renewCredentials(id));
    }

}
