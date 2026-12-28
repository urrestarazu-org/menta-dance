package com.menta.bff.infrastructure.integration;

import java.util.regex.Pattern;

/** Helpers to isolate the shared site header and footer of a rendered page. */
final class SiteChrome {

    private SiteChrome() {
    }

    /** The {@code <header>} element of the page, or an empty string when it has none. */
    static String header(String html) {
        return section(html, "<header", "</header>");
    }

    /** The {@code <footer>} element of the page, or an empty string when it has none. */
    static String footer(String html) {
        return section(html, "<footer", "</footer>");
    }

    /** How many times {@code fragment} appears in {@code text}. */
    static long occurrences(String text, String fragment) {
        return Pattern.compile(Pattern.quote(fragment)).matcher(text).results().count();
    }

    private static String section(String html, String open, String close) {
        int start = html.indexOf(open);
        int end = html.indexOf(close);
        if (start < 0 || end < start) {
            return "";
        }
        return html.substring(start, end + close.length());
    }
}
