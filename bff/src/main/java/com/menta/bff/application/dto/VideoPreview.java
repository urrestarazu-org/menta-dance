package com.menta.bff.application.dto;

/**
 * What the preview page of a library video needs (#865): the title and the signed URL the player plays.
 *
 * <p>The URL carries the CDN token, so it is the one secret of this record: {@link #toString()} leaves it out, and it
 * must only ever reach the {@code src} of the {@code <video>} of the preview page: never a log, an exception message or
 * any other text. A blank title reads as {@code "Sin título"}.
 * </p>
 *
 * @param title     title of the video in the library
 * @param streamUrl absolute {@code https} URL signed by the API, valid for a few hours
 */
public record VideoPreview(String title, String streamUrl) {

    private static final String NO_TITLE = "Sin título";

    public VideoPreview {
        title = title == null || title.isBlank() ? NO_TITLE : title;
    }

    @Override
    public String toString() {
        return "VideoPreview[title=" + title + ", streamUrl=<signed>]";
    }
}
