package com.menta.auth.infrastructure.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.menta.auth.application.dto.AdminPasswordResetCommand;
import com.menta.auth.application.dto.AdminPasswordResetResult;
import com.menta.auth.application.dto.PasswordResetDelivery;
import com.menta.auth.application.dto.PasswordResetKind;
import com.menta.auth.application.port.in.AdminPasswordResetUseCase;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class TransactionalAdminPasswordResetUseCaseTest {

    @Mock private AdminPasswordResetUseCase delegate;

    @Test
    void delegates_the_call_and_returns_its_result() {
        AdminPasswordResetCommand command =
            new AdminPasswordResetCommand(UUID.randomUUID(), UUID.randomUUID(), PasswordResetDelivery.EMAIL);
        AdminPasswordResetResult expected =
            AdminPasswordResetResult.emailed(PasswordResetKind.ACTIVATION, Instant.now());
        when(delegate.issue(command)).thenReturn(expected);

        AdminPasswordResetResult result = new TransactionalAdminPasswordResetUseCase(delegate).issue(command);

        assertThat(result).isSameAs(expected);
        verify(delegate).issue(command);
    }

    @Test
    void is_transactional_so_lock_token_outbox_and_audit_share_one_commit() throws NoSuchMethodException {
        Method method = TransactionalAdminPasswordResetUseCase.class.getMethod(
            "issue", AdminPasswordResetCommand.class
        );

        assertThat(method.isAnnotationPresent(Transactional.class)).isTrue();
    }
}
