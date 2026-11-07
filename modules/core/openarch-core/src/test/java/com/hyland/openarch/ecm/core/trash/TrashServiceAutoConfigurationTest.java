package com.hyland.openarch.ecm.core.trash;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.config.TrashServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.EventService;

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
            assertThat(service).isExactlyInstanceOf(LegacyTrashServiceImpl.class);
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
}
