package com.hyland.openarch.ecm.core.trash;

import static org.assertj.core.api.Assertions.assertThat;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_IS_TRASHED;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.config.TrashServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

class TrashServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TrashServiceAutoConfiguration.class));

    @Test
    void nativeOwnershipDoesNotNeedFrameworkOrEagerTaskAcquisition() {
        runner.withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
              .withBean(EventService.class, () -> mock(EventService.class))
              .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class)).run(context -> {
                  assertThat(context).hasNotFailed().hasSingleBean(TrashService.class);
                  assertThat(context.getBean(TrashService.class)).isExactlyInstanceOf(TrashServiceImpl.class);
                  assertThat(context).doesNotHaveBean("legacyTrashServiceBinding");
              });
    }

    @Test
    void compatibilityOwnershipAndBindingAreDeferredUntilFirstConsumer() {
        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            assertThat(context).hasNotFailed();
            var binding = (LegacyServiceBinding<?>) context.getBean("legacyTrashServiceBinding");
            assertThat(binding.serviceType()).isEqualTo(TrashService.class);
            assertThat(context.getBeanFactory().containsSingleton("legacyTrashService")).isFalse();
            var service = (TrashService) binding.resolve();
            assertThat(service).isExactlyInstanceOf(TrashServiceImpl.class);
            assertThat(context.getBean(TrashService.class)).isSameAs(service);
            var session = mock(CoreSession.class);
            var document = mock(DocumentModel.class);
            var reference = new IdRef("document");
            when(session.getDocument(reference)).thenReturn(document);
            when(document.isTrashed()).thenReturn(true);
            assertThat(service.isTrashed(session, reference)).isTrue();
        });
    }

    @Test
    void applicationOverridesAreBoundWithoutCreatingCompatibilityDefaults() {
        var service = mock(TrashService.class);
        runner.withPropertyValues("openarch.runtime.mode=legacy")
              .withBean(TrashService.class, () -> service).run(context -> {
                  assertThat(context).hasNotFailed().hasSingleBean(TrashService.class);
                  assertThat(context).doesNotHaveBean("legacyTrashService");
                  var binding = (LegacyServiceBinding<?>) context.getBean("legacyTrashServiceBinding");
                  assertThat(binding.resolve()).isSameAs(service);
              });
    }

    @Test
    void compatibilityWritesUseTheSpringSessionOwnerAndRestoreTheCaller() {
        var fixture = new NativeTrashServiceTest.Fixture();
        when(fixture.session.hasChildren(fixture.ref)).thenReturn(true);
        var logins = new LoginServiceImpl(name -> () -> name);
        try (var runtime = mockStatic(Framework.class)) {
            runtime.when(() -> Framework.getService(EventService.class)).thenReturn(fixture.events);
            runtime.when(() -> Framework.getService(TaskService.class)).thenReturn(fixture.tasks);
            runtime.when(() -> Framework.getService(LoginService.class)).thenReturn(logins);
            runner.withPropertyValues("openarch.runtime.mode=legacy")
                  .withBean(CoreSessionService.class, () -> fixture.sessions).run(context -> {
                      var service = context.getBean(TrashService.class);
                      runtime.verifyNoInteractions();
                      verifyNoInteractions(fixture.events, fixture.tasks);
                      try (var caller = new LoginContext(fixture.principal)) {
                          service.trashDocuments(List.of(fixture.document));
                          verify(fixture.systemDocument).setPropertyValue(SYS_IS_TRASHED, true);
                          verify(fixture.events).fireEvent(argThat(event ->
                                  event.getContext().getPrincipal() == fixture.principal));
                          verify(fixture.tasks).submitTask(any());
                          assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
                      }
                      assertThat(LoginContext.getCurrentPrincipal()).isNull();
                  });
        }
    }
}
