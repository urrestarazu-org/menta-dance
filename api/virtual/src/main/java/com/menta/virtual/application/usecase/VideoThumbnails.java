package com.menta.virtual.application.usecase;

import com.menta.virtual.application.dto.LibraryVideo;
import com.menta.virtual.application.port.out.BunnyNetSignatureService;
import com.menta.virtual.application.port.out.Clock;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns the thumbnail URL the library reports for a video into one the browser can load (ADR-0049, #868).
 *
 * <p>With CDN token authentication on, Bunny's own thumbnail URL ({@code https://<pullzone>/<videoId>/thumbnail.jpg})
 * is unsigned and the CDN answers 403, so every thumbnail of a listing would be a broken image. The library adapter
 * stays a raw read; the use cases sign here, after paging, so a listing signs at most one page of thumbnails and
 * never the walk of the whole library.</p>
 *
 * <p>Only the <em>file name</em> (last path segment) of Bunny's URL is used, decoded and checked against
 * {@value #FILE_NAME_PATTERN}. The host and the path prefix Bunny sent are ignored: the signed URL always uses the
 * configured pull zone host and the video's own id, so a foreign host or a traversal can never reach the browser.
 * Anything without a usable file name, and any signer failure, becomes a {@code null} thumbnail: a broken thumbnail
 * must never break the screen. Nothing is logged on success, and a failure logs (DEBUG) only the video id and the
 * exception class, never a URL, a token or a message that could carry them.</p>
 */
final class VideoThumbnails {

    /**
     * How long a signed thumbnail URL lives: one hour, deliberately shorter than the four hours of a video stream
     * ({@link GetPublicLessonStreamUseCaseImpl#SIGNED_URL_TTL}). A thumbnail is loaded as soon as the screen is
     * rendered, a listing signs up to a hundred of them per request, and each reload issues a fresh token anyway, so
     * a long life only widens the window in which a copied URL keeps working without making the screen faster.
     */
    static final Duration THUMBNAIL_TTL = Duration.ofHours(1);

    private static final Logger LOG = LoggerFactory.getLogger(VideoThumbnails.class);

    /** Conservative whitelist for the file name taken from Bunny's URL (the real one is {@code thumbnail.jpg}). */
    static final String FILE_NAME_PATTERN = "[A-Za-z0-9_-][A-Za-z0-9._-]{0,127}";
    private static final Pattern FILE_NAME = Pattern.compile(FILE_NAME_PATTERN);

    private final BunnyNetSignatureService signer;
    private final Clock clock;

    VideoThumbnails(BunnyNetSignatureService signer, Clock clock) {
        this.signer = signer;
        this.clock = clock;
    }

    /** The same video with its {@code thumbnailUrl} replaced by a signed one, or {@code null} when none is usable. */
    LibraryVideo sign(LibraryVideo video) {
        return withThumbnail(video, signedUrlOf(video));
    }

    private String signedUrlOf(LibraryVideo video) {
        String fileName = fileNameOf(video.thumbnailUrl());
        if (fileName == null) {
            return null;
        }
        long expires = clock.now().plus(THUMBNAIL_TTL).getEpochSecond();
        try {
            return signer.generateSignedFileUrl(video.videoId(), fileName, expires);
        } catch (IllegalArgumentException | IllegalStateException failure) {
            // DEBUG on purpose: the adapter already warns once per rejected call, and a page signs up to a hundred
            // thumbnails. Class only: the message may name the value that failed, never log it.
            LOG.debug("Thumbnail of video {} could not be signed: {}", video.videoId(),
                failure.getClass().getSimpleName());
            return null;
        }
    }

    /** The decoded last path segment of {@code url}, or {@code null} when it is absent or outside the whitelist. */
    private static String fileNameOf(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String rawPath;
        try {
            rawPath = new URI(url.strip()).getRawPath();
        } catch (URISyntaxException malformedUri) {
            return null;
        }
        if (rawPath == null) {
            return null;
        }
        String rawName = rawPath.substring(rawPath.lastIndexOf('/') + 1);
        String name;
        try {
            name = URLDecoder.decode(rawName, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformedEscape) {
            return null;
        }
        return FILE_NAME.matcher(name).matches() ? name : null;
    }

    private static LibraryVideo withThumbnail(LibraryVideo video, String thumbnailUrl) {
        return new LibraryVideo(
            video.videoId(), video.title(), video.status(), video.durationSeconds(), thumbnailUrl,
            video.hasMp4Fallback(), video.availableResolutions()
        );
    }
}
