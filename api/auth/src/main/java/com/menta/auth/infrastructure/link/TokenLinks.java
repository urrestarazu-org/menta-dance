package com.menta.auth.infrastructure.link;

/**
 * Normalizes the configured public base URL and link paths of the token links, so the emailed links and the ones
 * handed over by an administrator (#911) are built by the same rules and come out identical:
 * {@code <base without trailing slash><path with leading and trailing slash><raw token>}.
 */
public final class TokenLinks {

    private TokenLinks() {
    }

    /**
     * Returns the base URL without a trailing slash.
     *
     * @param value the configured base URL
     * @param name what the value is, for the error message
     * @throws IllegalArgumentException when the value is null or blank
     */
    public static String baseUrl(String value, String name) {
        String base = requiredValue(value, name);
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    /**
     * Returns the trimmed path with exactly one leading and one trailing slash added when missing.
     *
     * @param value the configured link path
     * @param name what the value is, for the error message
     * @throws IllegalArgumentException when the value is null or blank
     */
    public static String linkPath(String value, String name) {
        String path = requiredValue(value, name).trim();
        path = path.startsWith("/") ? path : "/" + path;
        return path.endsWith("/") ? path : path + "/";
    }

    /**
     * Returns the value unchanged when it is present.
     *
     * @throws IllegalArgumentException when the value is null or blank
     */
    public static String requiredValue(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " cannot be blank");
        }
        return value;
    }
}
