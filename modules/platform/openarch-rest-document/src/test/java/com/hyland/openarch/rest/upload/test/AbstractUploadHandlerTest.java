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
package com.hyland.openarch.rest.upload.test;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import com.hyland.openarch.ecm.core.transientstore.TransientStorageComponent;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.mockito.RuntimeInject;
import com.hyland.openarch.runtime.springboot.junit.RuntimeSpringBootTest;
import com.hyland.openarch.runtime.test.runner.Deploy;
import com.hyland.openarch.runtime.test.runner.Features;

@Features(UploadFeature.class)
@Deploy("com.hyland.openarch.springboot.rest.document.test:OSGI-INF/test-store-contrib.xml")
public abstract class AbstractUploadHandlerTest extends RuntimeSpringBootTest implements UploadHandlerContract {

    @Autowired
    protected UploadHandler handler;

    @RuntimeInject
    LoginService loginService;

    @Override
    public UploadHandler uploadHandler() {
        return handler;
    }

    @Override
    public LoginService uploadLogins() {
        return loginService;
    }

    @Override
    public TransientStorageComponent uploadStores() {
        return (TransientStorageComponent) Framework.getService(TransientStoreService.class);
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
}
