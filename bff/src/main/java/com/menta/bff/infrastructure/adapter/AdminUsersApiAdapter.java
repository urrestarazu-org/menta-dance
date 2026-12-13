package com.menta.bff.infrastructure.adapter;

import com.menta.bff.application.dto.CreateUserCommand;
import com.menta.bff.application.dto.IssuedPasswordReset;
import com.menta.bff.application.dto.PasswordResetDelivery;
import com.menta.bff.application.dto.PasswordResetKind;
import com.menta.bff.application.dto.UserDetail;
import com.menta.bff.application.dto.UserHistoryEntry;
import com.menta.bff.application.dto.UserListQuery;
import com.menta.bff.application.dto.UserPage;
import com.menta.bff.application.dto.UserRole;
import com.menta.bff.application.dto.UserStatus;
import com.menta.bff.application.dto.UserSummary;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.infrastructure.config.AuthProperties;
import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriBuilder;
import reactor.core.publisher.Mono;

/**
 * WebClient adapter for {@code GET} and {@code POST /api/v1/admin/users}, {@code GET /api/v1/admin/users/{userId}},
 * {@code PATCH /api/v1/admin/users/{userId}/role} and {@code POST /api/v1/admin/users/{userId}/password-reset} of
 * the Auth API.
 *
 * <p>The calls send {@code Authorization: Bearer <token>}. The token only ever travels in that header:
 * it is never put in a log line or an exception message, and neither are the request parameters (search
 * text typed by the administrator), the data of the account being created or the response (emails and
 * names, and the single-use password link, which is a credential). A 400 becomes an
 * {@link AdminUsersApiClient.InvalidRequestException}; every other outcome that is
 * not a usable answer (401, 403, 429, 5xx, an unexpected status, an unreadable or incomplete body, a transport
 * error, a timeout) becomes an {@link AdminUsersApiClient.ServiceUnavailableException}, as the other
 * authenticated adapters do: the page degrades the same way for all of them, and the API makes the real
 * authorization decision.
 * </p>
 *
 * <p>The creation, the role change and the password reset read one field of one error body: the {@code code} of
 * a 409 (and of the 404 of the role change and of the password reset), to tell the conflict the screen words from
 * any other. Every other error body is released unread.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer. Uses an explicit constructor because
 * {@code @Qualifier} cannot be carried by Lombok's {@code @RequiredArgsConstructor}.
 * </p>
 */
@Slf4j
@Component
public class AdminUsersApiAdapter implements AdminUsersApiClient {

    private static final String USERS_ENDPOINT = "/api/v1/admin/users";
    private static final String ROLE_ENDPOINT = USERS_ENDPOINT + "/{userId}/role";
    private static final String PROFILE_ENDPOINT = USERS_ENDPOINT + "/{userId}/profile";
    private static final String EMAIL_TAKEN_CODE = "EMAIL_ALREADY_REGISTERED";
    private static final String USER_NOT_FOUND_CODE = "USER_NOT_FOUND";
    private static final String LAST_ADMIN_CODE = "LAST_ADMIN_CANNOT_BE_DEMOTED";
    private static final String USER_ENDPOINT = USERS_ENDPOINT + "/{userId}";
    private static final String PASSWORD_RESET_ENDPOINT = USERS_ENDPOINT + "/{userId}/password-reset";
    private static final String USER_IS_DEMO_CODE = "USER_IS_DEMO";
    private static final String NOT_ELIGIBLE_CODE = "USER_NOT_ELIGIBLE_FOR_PASSWORD_RESET";

    private final WebClient webClient;
    private final AuthProperties properties;

    public AdminUsersApiAdapter(@Qualifier("webClient") WebClient webClient, AuthProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    @Override
    public UserPage listUsers(String accessToken, UserListQuery query) {
        try {
            UserPageWire wire = webClient.get()
                    .uri(uriBuilder -> buildUri(uriBuilder, query))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .exchangeToMono(this::read)
                    .timeout(properties.getTimeout())
                    .block();
            return toDomain(wire);
        } catch (InvalidRequestException | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, parameters) or the response may reach a log.
            log.warn("Auth API users list call failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Auth API unavailable", e);
        }
    }

    @Override
    public UserDetail getUser(String accessToken, String userId) {
        try {
            UserDetailWire wire = webClient.get()
                    .uri(USER_ENDPOINT, userId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .exchangeToMono(this::readUserDetail)
                    .timeout(properties.getTimeout())
                    .block();
            return toDetail(wire);
        } catch (UserNotFoundException | InvalidRequestException | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers) or the response (personal data) may reach a log.
            log.warn("Auth API user detail call failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Auth API unavailable", e);
        }
    }

    @Override
    public void createUser(String accessToken, CreateUserCommand command) {
        CreateUserWire body = new CreateUserWire(
                command.email(), command.firstName(), command.lastName(), command.role().name());
        try {
            webClient.post()
                    .uri(USERS_ENDPOINT)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .exchangeToMono(this::readCreation)
                    .timeout(properties.getTimeout())
                    .block();
        } catch (EmailAlreadyRegisteredException | InvalidRequestException | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, body) or the response may reach a log.
            log.warn("Auth API user creation call failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Auth API unavailable", e);
        }
    }

    @Override
    public UserSummary changeRole(String accessToken, String userId, UserRole role) {
        try {
            UserWire wire = webClient.patch()
                    .uri(ROLE_ENDPOINT, userId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(new ChangeRoleWire(role.name()))
                    .exchangeToMono(this::readRoleChange)
                    .timeout(properties.getTimeout())
                    .block();
            return toDomain(wire);
        } catch (UserNotFoundException | LastAdminCannotBeDemotedException | InvalidRequestException
                 | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, body) or the response may reach a log.
            log.warn("Auth API role change call failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Auth API unavailable", e);
        }
    }

    @Override
    public UserSummary updateProfile(String accessToken, String userId, String firstName, String lastName) {
        try {
            UserWire wire = webClient.patch()
                    .uri(PROFILE_ENDPOINT, userId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(new UpdateProfileWire(firstName, lastName))
                    .exchangeToMono(this::readProfileChange)
                    .timeout(properties.getTimeout())
                    .block();
            return toDomain(wire);
        } catch (UserNotFoundException | UserIsDemoException | InvalidRequestException
                 | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, names) or the response may reach a log.
            log.warn("Auth API profile change call failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Auth API unavailable", e);
        }
    }

    @Override
    public IssuedPasswordReset issuePasswordReset(String accessToken, String userId, PasswordResetDelivery delivery) {
        try {
            PasswordResetWire wire = webClient.post()
                    .uri(PASSWORD_RESET_ENDPOINT, userId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(new PasswordResetRequestWire(delivery.name()))
                    .exchangeToMono(response -> readPasswordReset(response, delivery))
                    .timeout(properties.getTimeout())
                    .block();
            return toIssued(wire, delivery);
        } catch (UserNotFoundException | UserIsDemoException | UserNotEligibleForPasswordResetException
                 | InvalidRequestException | ServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Class name only: nothing from the request (headers, body) or the response (the link) may reach a log.
            log.warn("Auth API password reset call failed: {}", e.getClass().getSimpleName());
            throw new ServiceUnavailableException("Auth API unavailable", e);
        }
    }

    /**
     * Builds the query string with URI variables, which are encoded strictly: a literal query parameter
     * would let {@code +}, {@code &} or {@code =} typed in the search box change what the API receives.
     */
    private static URI buildUri(UriBuilder uriBuilder, UserListQuery query) {
        Map<String, Object> variables = new HashMap<>();
        uriBuilder.path(USERS_ENDPOINT).queryParam("page", "{page}").queryParam("size", "{size}");
        variables.put("page", query.page());
        variables.put("size", query.size());
        if (query.role() != null) {
            uriBuilder.queryParam("role", "{role}");
            variables.put("role", query.role().name());
        }
        if (query.text() != null) {
            uriBuilder.queryParam("q", "{q}");
            variables.put("q", query.text());
        }
        return uriBuilder.build(variables);
    }

    private Mono<UserPageWire> read(ClientResponse response) {
        int status = response.statusCode().value();
        if (response.statusCode().is2xxSuccessful()) {
            return response.bodyToMono(UserPageWire.class);
        }
        // The error body is never read: only the status decides, and nothing of it may travel on.
        return response.releaseBody().then(Mono.error(status == 400
                ? new InvalidRequestException("Auth API rejected the users query")
                : unavailable("answered " + status)));
    }

    /** Only a 201 is success, and its body is not read; the error bodies are released, bar the code of a 409. */
    private Mono<Void> readCreation(ClientResponse response) {
        int status = response.statusCode().value();
        if (status == HttpStatus.CREATED.value()) {
            return response.releaseBody();
        }
        if (status == HttpStatus.CONFLICT.value()) {
            return failWhenCodeIs(response, EMAIL_TAKEN_CODE,
                    new EmailAlreadyRegisteredException("Auth API: the email already has an account"));
        }
        return response.releaseBody().then(Mono.error(status == HttpStatus.BAD_REQUEST.value()
                ? new InvalidRequestException("Auth API rejected the account data")
                : unavailable("answered " + status)));
    }

    /** Only a 200 is success; the typed failures need their code, any other error body is released unread. */
    private Mono<UserWire> readRoleChange(ClientResponse response) {
        int status = response.statusCode().value();
        if (status == HttpStatus.OK.value()) {
            return response.bodyToMono(UserWire.class);
        }
        if (status == HttpStatus.NOT_FOUND.value()) {
            return failWhenCodeIs(response, USER_NOT_FOUND_CODE,
                    new UserNotFoundException("Auth API: the account does not exist"));
        }
        if (status == HttpStatus.CONFLICT.value()) {
            return failWhenCodeIs(response, LAST_ADMIN_CODE,
                    new LastAdminCannotBeDemotedException("Auth API: the last active administrator"));
        }
        return response.releaseBody().then(Mono.error(status == HttpStatus.BAD_REQUEST.value()
                ? new InvalidRequestException("Auth API rejected the role change")
                : unavailable("answered " + status)));
    }

    /** Only a 200 is success; the typed failures need their code, any other error body is released unread. */
    private Mono<UserWire> readProfileChange(ClientResponse response) {
        int status = response.statusCode().value();
        if (status == HttpStatus.OK.value()) {
            return response.bodyToMono(UserWire.class);
        }
        if (status == HttpStatus.NOT_FOUND.value()) {
            return failWhenCodeIs(response, USER_NOT_FOUND_CODE,
                    new UserNotFoundException("Auth API: the account does not exist"));
        }
        if (status == HttpStatus.CONFLICT.value()) {
            return failWhenCodeIs(response, USER_IS_DEMO_CODE, new UserIsDemoException("Auth API: demo account"));
        }
        return response.releaseBody().then(Mono.error(status == HttpStatus.BAD_REQUEST.value()
                ? new InvalidRequestException("Auth API rejected the profile change")
                : unavailable("answered " + status)));
    }

    /** Only a 200 is success; a 404 needs its code, any other error body is released unread. */
    private Mono<UserDetailWire> readUserDetail(ClientResponse response) {
        int status = response.statusCode().value();
        if (status == HttpStatus.OK.value()) {
            return response.bodyToMono(UserDetailWire.class);
        }
        if (status == HttpStatus.NOT_FOUND.value()) {
            return failWhenCodeIs(response, USER_NOT_FOUND_CODE,
                    new UserNotFoundException("Auth API: the account does not exist"));
        }
        return response.releaseBody().then(Mono.error(status == HttpStatus.BAD_REQUEST.value()
                ? new InvalidRequestException("Auth API rejected the user detail request")
                : unavailable("answered " + status)));
    }

    private static UserDetail toDetail(UserDetailWire wire) {
        if (wire == null || wire.id() == null || wire.email() == null || wire.role() == null
                || wire.status() == null || wire.demo() == null || wire.mustSetPassword() == null
                || wire.createdAt() == null || wire.history() == null) {
            throw unavailable("user detail is incomplete");
        }
        List<UserHistoryEntry> history = wire.history().stream().map(AdminUsersApiAdapter::toHistoryEntry).toList();
        return new UserDetail(wire.id(), wire.email(), wire.firstName(), wire.lastName(), wire.role(), wire.status(),
                wire.demo(), wire.mustSetPassword(), wire.createdAt(), history);
    }

    private static UserHistoryEntry toHistoryEntry(HistoryEntryWire entry) {
        if (entry == null || entry.action() == null || entry.action().isBlank() || entry.occurredAt() == null) {
            throw unavailable("user history entry is incomplete");
        }
        return new UserHistoryEntry(entry.action(), entry.previousValue(), entry.newValue(), entry.actorEmail(),
                entry.occurredAt());
    }

    /**
     * Only the status that matches the delivery is success: {@code 200} for {@code LINK}, {@code 202} for
     * {@code EMAIL}. The typed failures need their code; any other error body is released unread.
     */
    private Mono<PasswordResetWire> readPasswordReset(ClientResponse response, PasswordResetDelivery delivery) {
        int status = response.statusCode().value();
        int expected = delivery == PasswordResetDelivery.LINK ? HttpStatus.OK.value() : HttpStatus.ACCEPTED.value();
        if (status == expected) {
            return response.bodyToMono(PasswordResetWire.class);
        }
        if (status == HttpStatus.NOT_FOUND.value()) {
            return failWhenCodeIs(response, USER_NOT_FOUND_CODE,
                    new UserNotFoundException("Auth API: the account does not exist"));
        }
        if (status == HttpStatus.CONFLICT.value()) {
            return response.bodyToMono(ProblemWire.class)
                    .flatMap(problem -> Mono.<PasswordResetWire>error(passwordResetConflict(problem.code())))
                    .switchIfEmpty(Mono.error(unavailable("answered 409 without a body")));
        }
        return response.releaseBody().then(Mono.error(status == HttpStatus.BAD_REQUEST.value()
                ? new InvalidRequestException("Auth API rejected the password reset")
                : unavailable("answered " + status)));
    }

    private static RuntimeException passwordResetConflict(String code) {
        if (USER_IS_DEMO_CODE.equals(code)) {
            return new UserIsDemoException("Auth API: demo account");
        }
        if (NOT_ELIGIBLE_CODE.equals(code)) {
            return new UserNotEligibleForPasswordResetException("Auth API: the account status does not allow it");
        }
        return unavailable("answered 409");
    }

    /**
     * The answer must carry the requested delivery, a kind and an expiry; a link answer must carry an absolute
     * {@code http(s)} link. The link never travels in the exception message.
     */
    private static IssuedPasswordReset toIssued(PasswordResetWire wire, PasswordResetDelivery delivery) {
        if (wire == null || wire.delivery() != delivery || wire.kind() == null || wire.expiresAt() == null) {
            throw unavailable("password reset answer is incomplete");
        }
        if (delivery == PasswordResetDelivery.EMAIL) {
            return new IssuedPasswordReset(delivery, wire.kind(), null, wire.expiresAt());
        }
        if (!isAbsoluteHttpLink(wire.link())) {
            throw unavailable("password reset answer has no usable link");
        }
        return new IssuedPasswordReset(delivery, wire.kind(), wire.link(), wire.expiresAt());
    }

    private static boolean isAbsoluteHttpLink(String link) {
        if (link == null || link.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(link);
            return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Fails with {@code typed} when the error body carries {@code expectedCode}, and as unavailable for any
     * other code, a body without one or no usable body. It reads nothing else of the body.
     */
    private static <T> Mono<T> failWhenCodeIs(ClientResponse response, String expectedCode, RuntimeException typed) {
        int status = response.statusCode().value();
        return response.bodyToMono(ProblemWire.class)
                .flatMap(problem -> Mono.<T>error(expectedCode.equals(problem.code())
                        ? typed
                        : unavailable("answered " + status)))
                .switchIfEmpty(Mono.error(unavailable("answered " + status + " without a body")));
    }

    private static UserPage toDomain(UserPageWire wire) {
        if (wire == null || wire.items() == null || wire.page() == null || wire.size() == null
                || wire.totalElements() == null || wire.totalPages() == null) {
            throw unavailable("users page is incomplete");
        }
        List<UserSummary> items = wire.items().stream().map(AdminUsersApiAdapter::toDomain).toList();
        return new UserPage(items, wire.page(), wire.size(), wire.totalElements(), wire.totalPages());
    }

    private static UserSummary toDomain(UserWire user) {
        if (user == null || user.id() == null || user.email() == null || user.role() == null
                || user.status() == null || user.createdAt() == null) {
            throw unavailable("user item is incomplete");
        }
        return new UserSummary(user.id(), user.email(), user.firstName(), user.lastName(), user.role(),
                user.status(), user.createdAt());
    }

    private static ServiceUnavailableException unavailable(String reason) {
        return new ServiceUnavailableException("Auth API unavailable: " + reason);
    }

    /** Wire shape of the response: only the fields the BFF shows are read. */
    private record UserPageWire(
            List<UserWire> items, Integer page, Integer size, Long totalElements, Integer totalPages) {
    }

    /** Request body of the creation, as {@code CreateUserRequest} in {@code auth-v1.yaml} names it. */
    private record CreateUserWire(String email, String firstName, String lastName, String role) {
    }

    /** Request body of the role change, as {@code ChangeUserRoleRequest} in {@code auth-v1.yaml} names it. */
    private record ChangeRoleWire(String role) {
    }

    /** Request body of the name change, as {@code UpdateUserProfileRequest} in {@code auth-v1.yaml} names it. */
    private record UpdateProfileWire(String firstName, String lastName) {

        @Override
        public String toString() {
            return "UpdateProfileWire[firstName=***, lastName=***]";
        }
    }

    /** Request body of the password reset, as {@code AdminPasswordResetRequest} in {@code auth-v1.yaml} names it. */
    private record PasswordResetRequestWire(String delivery) {
    }

    /** Response of the password reset. Its {@code toString} never prints the link. */
    private record PasswordResetWire(
            PasswordResetDelivery delivery, PasswordResetKind kind, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "PasswordResetWire[delivery=" + delivery + ", kind=" + kind + "]";
        }
    }

    /** Response of the user detail: only the fields the BFF shows are read. */
    private record UserDetailWire(
            String id,
            String email,
            String firstName,
            String lastName,
            UserRole role,
            UserStatus status,
            Boolean demo,
            Boolean mustSetPassword,
            Instant createdAt,
            List<HistoryEntryWire> history) {
    }

    private record HistoryEntryWire(
            String action, String previousValue, String newValue, String actorEmail, Instant occurredAt) {
    }

    /** The only field read from an error body. */
    private record ProblemWire(String code) {
    }

    private record UserWire(
            String id,
            String email,
            String firstName,
            String lastName,
            UserRole role,
            UserStatus status,
            Instant createdAt) {
    }
}
