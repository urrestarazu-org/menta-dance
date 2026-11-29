package com.menta.bff.application.dto;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * The one check of a URL that comes from the API and ends up in an {@code src} of a page (a thumbnail, the signed URL
 * of a preview): only an absolute {@code https} URL with a host, no blanks or quote and angle characters, and a sane
 * length is kept.
 */
public final class SafeHttpsUrl {

    private static final int MAX_LENGTH = 2048;

    private SafeHttpsUrl() {
    }

    /** The URL when it is safe to render; else {@code null}. */
    public static String orNull(String url) {
        if (url == null || url.isBlank() || url.length() > MAX_LENGTH || url.chars().anyMatch(SafeHttpsUrl::unsafe)) {
            return null;
        }
        try {
            URI uri = new URI(url);
            boolean secure = "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
            return secure ? url : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private static boolean unsafe(int character) {
        return Character.isWhitespace(character) || "\"<>'".indexOf(character) >= 0;
    }
}
