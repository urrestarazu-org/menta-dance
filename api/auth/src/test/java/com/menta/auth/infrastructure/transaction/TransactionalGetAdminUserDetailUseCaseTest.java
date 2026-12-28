package com.menta.auth.infrastructure.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.menta.auth.application.dto.AdminUserDetail;
import com.menta.auth.application.port.in.GetAdminUserDetailUseCase;
import com.menta.auth.domain.model.Role;
import com.menta.auth.domain.model.UserStatus;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class TransactionalGetAdminUserDetailUseCaseTest {

    @Mock private GetAdminUserDetailUseCase delegate;

    @Test
    void delegates_the_call_and_returns_its_result() {
        UUID id = UUID.randomUUID();
        AdminUserDetail expected = new AdminUserDetail(id.toString(), "a@example.com", null, null, Role.ADMIN,
            UserStatus.ACTIVE, false, false, Instant.now(), List.of());
        when(delegate.get(id)).thenReturn(expected);

        assertThat(new TransactionalGetAdminUserDetailUseCase(delegate).get(id)).isSameAs(expected);
    }

    @Test
    void reads_in_one_read_only_transaction() throws NoSuchMethodException {
        Method method = TransactionalGetAdminUserDetailUseCase.class.getMethod("get", UUID.class);

        assertThat(method.getAnnotation(Transactional.class).readOnly()).isTrue();
    }
}
