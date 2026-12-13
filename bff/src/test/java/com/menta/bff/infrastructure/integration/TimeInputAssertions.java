package com.menta.bff.infrastructure.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Assertions on the start-time selector of the management forms (#886, #910): a browser draws {@code type="time"}
 * with the system locale (12 hours, a.m./p.m.) and HTML cannot force 24 hours, and a {@code <datalist>} is
 * filtered by Chrome with the prefilled value, so the field is a {@code <select>} with an option every 15 minutes
 * from 06:00 to 23:45.
 */
final class TimeInputAssertions {

    private static final Pattern OPTION = Pattern.compile("<option\\b([^>]*)>");
    private static final Pattern VALUE = Pattern.compile("\\bvalue=\"([^\"]*)\"");

    private TimeInputAssertions() {
    }

    /** The 72 values of the grid: 06:00, 06:15 ... 23:45. */
    static List<String> gridValues() {
        List<String> values = new ArrayList<>();
        for (int minute = 6 * 60; minute < 24 * 60; minute += 15) {
            values.add("%02d:%02d".formatted(minute / 60, minute % 60));
        }
        return values;
    }

    /**
     * The {@code <select>} with the given id, from its opening tag to its closing one.
     *
     * @param html the rendered page, or a section of it
     * @param id   the select's id
     * @return the element, options included
     */
    static String selectElement(String html, String id) {
        Matcher matcher = Pattern.compile("(?s)<select\\b[^>]*\\bid=\"" + Pattern.quote(id) + "\"[^>]*>.*?</select>")
                .matcher(html);
        assertThat(matcher.find()).as("a <select> with id %s", id).isTrue();
        return matcher.group();
    }

    /** The values of every option of the element, in order, the extra and the placeholder ones included. */
    static List<String> optionValues(String select) {
        List<String> values = new ArrayList<>();
        Matcher option = OPTION.matcher(select);
        while (option.find()) {
            Matcher value = VALUE.matcher(option.group(1));
            assertThat(value.find()).as("option %s has a value", option.group()).isTrue();
            values.add(value.group(1));
        }
        return values;
    }

    /**
     * The value the browser would submit: the selected option, or the first one when none is.
     *
     * @param select the element returned by {@link #selectElement} or {@link #assertTimeSelect}
     * @return the value, empty for the placeholder
     */
    static String selectedValue(String select) {
        Matcher option = OPTION.matcher(select);
        String first = null;
        while (option.find()) {
            Matcher value = VALUE.matcher(option.group(1));
            assertThat(value.find()).isTrue();
            first = first == null ? value.group(1) : first;
            if (Pattern.compile("\\bselected\\b").matcher(option.group(1)).find()) {
                return value.group(1);
            }
        }
        assertThat(first).as("the select has options").isNotNull();
        return first;
    }

    /**
     * Asserts that the field is a required 24-hour selector: a labelled {@code <select>}, never
     * {@code type="time"} or a {@code <datalist>}, with every quarter of an hour from 06:00 to 23:45 in order.
     *
     * @param html the rendered page, or a section of it
     * @param id   the select's id
     * @return the element, for further assertions
     */
    static String assertTimeSelect(String html, String id) {
        String select = selectElement(html, id);
        String opening = select.substring(0, select.indexOf('>') + 1);
        assertThat(opening).contains("required").contains("aria-describedby=\"" + id + "-help\"")
                .doesNotContain("type=\"time\"");
        assertThat(html).doesNotContain("type=\"time\"").doesNotContain("<datalist");
        assertThat(html).containsPattern("<label[^>]*for=\"" + id + "\"");
        List<String> grid = gridValues();
        List<String> onGrid = new ArrayList<>(optionValues(select));
        onGrid.retainAll(grid);
        assertThat(onGrid).containsExactlyElementsOf(grid);
        return select;
    }
}
