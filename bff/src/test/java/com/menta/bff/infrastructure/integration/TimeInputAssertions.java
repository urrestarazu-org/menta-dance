package com.menta.bff.infrastructure.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Assertions on the start-time input of the management forms (#886): a browser draws {@code type="time"} with the
 * system locale (12 hours, a.m./p.m.) and HTML cannot force 24 hours, so the field is a text input that asks for
 * {@code HH:mm} through its attributes.
 */
final class TimeInputAssertions {

    /** The HTML pattern of a 24-hour {@code HH:mm} time, as the template writes it. */
    static final String PATTERN = "([01]\\d|2[0-3]):[0-5]\\d";

    private TimeInputAssertions() {
    }

    /**
     * The opening tag of the {@code <input>} with the given id.
     *
     * @param html the rendered page, or a section of it
     * @param id   the input's id
     * @return the tag, attributes included
     */
    static String inputTag(String html, String id) {
        Matcher matcher = Pattern.compile("<input\\b[^>]*\\bid=\"" + Pattern.quote(id) + "\"[^>]*>").matcher(html);
        assertThat(matcher.find()).as("an <input> with id %s", id).isTrue();
        return matcher.group();
    }

    /**
     * Asserts that the input is a 24-hour text field: no {@code type="time"}, a numeric keyboard, the
     * {@code HH:mm} pattern, the example placeholder and no autocomplete.
     *
     * @param html the rendered page, or a section of it
     * @param id   the input's id
     * @return the input's tag, for further assertions
     */
    static String assertTwentyFourHourInput(String html, String id) {
        String tag = inputTag(html, id);
        assertThat(tag).contains("type=\"text\"").doesNotContain("type=\"time\"")
                .contains("inputmode=\"numeric\"").contains("pattern=\"" + PATTERN + "\"")
                .contains("placeholder=\"19:30\"").contains("autocomplete=\"off\"")
                .contains("required").contains("aria-describedby=\"" + id + "-help\"");
        assertThat(html).containsPattern("<label[^>]*for=\"" + id + "\"");
        return tag;
    }
}
