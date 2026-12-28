package com.menta.auth.infrastructure.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.menta.auth.application.dto.UpdateUserProfileCommand;
import com.menta.auth.application.dto.UserSummary;
import com.menta.auth.application.port.in.UpdateUserProfileUseCase;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.UserStatus;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class TransactionalUpdateUserProfileUseCaseTest {

    @Mock private UpdateUserProfileUseCase delegate;

    @Test
    void delegates_the_call_and_returns_its_result() {
        UpdateUserProfileCommand command =
            new UpdateUserProfileCommand(UUID.randomUUID(), UUID.randomUUID(), "Ada", "Lovelace");
        UserSummary expected = new UserSummary(
            "id", "a@example.com", "Ada", "Lovelace", Role.STUDENT, UserStatus.ACTIVE, false, Instant.now()
        );
        when(delegate.updateProfile(command)).thenReturn(expected);

        UserSummary result = new TransactionalUpdateUserProfileUseCase(delegate).updateProfile(command);

        assertThat(result).isSameAs(expected);
        verify(delegate).updateProfile(command);
    }

    @Test
    void is_transactional_so_the_update_and_its_audit_share_one_commit() throws NoSuchMethodException {
        Method method = TransactionalUpdateUserProfileUseCase.class.getMethod(
            "updateProfile", UpdateUserProfileCommand.class
        );

        assertThat(method.isAnnotationPresent(Transactional.class)).isTrue();
    }
}
