package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.dto.UserRole;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The state of the users list the administrator came from (role filter, search text and page), carried through the
 * detail page of an account and its forms so «Volver a usuarios» returns to the same place.
 *
 * <p>The values come from query parameters and hidden fields, so they are validated like the list does and are
 * expanded as URI variables, which are encoded strictly: whatever the client sent can neither add a parameter or a
 * fragment nor change the path. The addresses built here are always the fixed list path or the detail path of a
 * canonical UUID, never a URL from the client.
 * </p>
 *
 * @param role the role filter, or {@code null}
 * @param text the search text, or {@code null}
 * @param page the page index, or {@code null}
 */
public record ManagementUsersListState(UserRole role, String text, Integer page) {

    static final String LIST_PATH = "/gestion/usuarios";
    /** The search box allows no more; a longer text did not come from it. */
    private static final int MAX_TEXT_LENGTH = 100;
    private static final Pattern UUID_FORMAT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    /**
     * Validates the state as submitted: an unknown role, a blank or overlong text and a page that is not a
     * non-negative number are dropped.
     */
    static ManagementUsersListState of(String filterRole, String text, String page) {
        String cleanText = text == null ? "" : text.strip();
        return new ManagementUsersListState(parseRole(filterRole),
                cleanText.isEmpty() || cleanText.length() > MAX_TEXT_LENGTH ? null : cleanText, parsePage(page));
    }

    /** The list's address: the fixed list path with at most the {@code role}, {@code q} and {@code page} parameters. */
    public String listUrl() {
        return withState(UriComponentsBuilder.fromPath(LIST_PATH), "role", new HashMap<>());
    }

    /**
     * The detail page of an account with this state, as {@code filterRole}, {@code q} and {@code page}. An id that is
     * not a canonical UUID has no detail page, so it yields the list's address instead.
     */
    public String detailUrl(String id) {
        if (id == null || !UUID_FORMAT.matcher(id).matches()) {
            return listUrl();
        }
        Map<String, Object> variables = new HashMap<>();
        variables.put("id", id);
        return withState(UriComponentsBuilder.fromPath(LIST_PATH + "/{id}"), "filterRole", variables);
    }

    /** The edit page of an account's name (#917) with this state; a non-UUID id yields the list. */
    public String editUrl(String id) {
        if (id == null || !UUID_FORMAT.matcher(id).matches()) {
            return listUrl();
        }
        Map<String, Object> variables = new HashMap<>();
        variables.put("id", id);
        return withState(UriComponentsBuilder.fromPath(LIST_PATH + "/{id}/editar"), "filterRole", variables);
    }

    /** The trial grant page of an account (#371) with this state; a non-UUID id yields the list. */
    public String trialUrl(String id) {
        if (id == null || !UUID_FORMAT.matcher(id).matches()) {
            return listUrl();
        }
        Map<String, Object> variables = new HashMap<>();
        variables.put("id", id);
        return withState(UriComponentsBuilder.fromPath(LIST_PATH + "/{id}/suscripciones/prueba"), "filterRole",
                variables);
    }

    /**
     * The cancellation page of a subscription of an account (#371) with this state. Both ids are expanded as single
     * encoded path segments; when either is not a canonical UUID it yields the list.
     */
    public String cancelSubscriptionUrl(String id, String subscriptionId) {
        if (id == null || !UUID_FORMAT.matcher(id).matches()
                || subscriptionId == null || !UUID_FORMAT.matcher(subscriptionId).matches()) {
            return listUrl();
        }
        Map<String, Object> variables = new HashMap<>();
        variables.put("id", id);
        variables.put("subscriptionId", subscriptionId);
        return withState(UriComponentsBuilder.fromPath(LIST_PATH + "/{id}/suscripciones/{subscriptionId}/anular"),
                "filterRole", variables);
    }

    /** The role filter for a hidden field: its name, or empty. */
    public String filterRoleValue() {
        return role == null ? "" : role.name();
    }

    private String withState(UriComponentsBuilder builder, String roleParameter, Map<String, Object> variables) {
        if (role != null) {
            builder.queryParam(roleParameter, "{role}");
            variables.put("role", role.name());
        }
        if (text != null) {
            builder.queryParam("q", "{q}");
            variables.put("q", text);
        }
        if (page != null) {
            builder.queryParam("page", "{page}");
            variables.put("page", page);
        }
        return builder.encode().build(variables).toString();
    }

    private static UserRole parseRole(String value) {
        try {
            return value == null ? null : UserRole.valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Integer parsePage(String value) {
        try {
            int index = value == null ? -1 : Integer.parseInt(value);
            return index < 0 ? null : index;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
