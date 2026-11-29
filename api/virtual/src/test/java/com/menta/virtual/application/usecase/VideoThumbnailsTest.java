package com.menta.virtual.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.menta.virtual.application.dto.LibraryVideo;
import com.menta.virtual.application.dto.LibraryVideoStatus;
import com.menta.virtual.application.port.out.BunnyNetSignatureService;
import com.menta.virtual.application.port.out.Clock;
import com.menta.virtual.infrastructure.cdn.CapturedLogs;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class VideoThumbnailsTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");
    private static final long EXPIRES = NOW.plus(Duration.ofHours(1)).getEpochSecond();
    private static final String SIGNED = "https://vz-test.b-cdn.net/guid-1/thumbnail.jpg?token=HS256-x&expires=1";

    private final BunnyNetSignatureService signer = mock(BunnyNetSignatureService.class);
    private final Clock clock = () -> NOW;
    private final VideoThumbnails thumbnails = new VideoThumbnails(signer, clock);

    private static LibraryVideo video(String thumbnailUrl) {
        return new LibraryVideo("guid-1", "Tango", LibraryVideoStatus.FINISHED, 60, thumbnailUrl, true,
            List.of("360p", "720p"));
    }

    @Test
    void the_thumbnail_ttl_is_one_hour_shorter_than_the_four_hours_of_the_video() {
        assertThat(VideoThumbnails.THUMBNAIL_TTL).isEqualTo(Duration.ofHours(1));
        assertThat(VideoThumbnails.THUMBNAIL_TTL).isLessThan(GetPublicLessonStreamUseCaseImpl.SIGNED_URL_TTL);
    }

    @Test
    void signs_the_file_of_bunnys_url_for_one_hour_from_the_clock_and_keeps_every_other_field() {
        when(signer.generateSignedFileUrl("guid-1", "thumbnail.jpg", EXPIRES)).thenReturn(SIGNED);

        LibraryVideo result = thumbnails.sign(video("https://vz-test.b-cdn.net/guid-1/thumbnail.jpg"));

        assertThat(result).isEqualTo(new LibraryVideo(
            "guid-1", "Tango", LibraryVideoStatus.FINISHED, 60, SIGNED, true, List.of("360p", "720p")));
    }

    @Test
    void a_query_string_and_a_fragment_of_bunnys_url_are_ignored() {
        when(signer.generateSignedFileUrl("guid-1", "thumbnail.jpg", EXPIRES)).thenReturn(SIGNED);

        assertThat(thumbnails.sign(video("https://vz-test.b-cdn.net/guid-1/thumbnail.jpg?v=123#x")).thumbnailUrl())
            .isEqualTo(SIGNED);
    }

    @Test
    void the_host_and_the_path_prefix_bunny_sent_never_reach_the_signer() {
        when(signer.generateSignedFileUrl("guid-1", "thumbnail_9.jpg", EXPIRES)).thenReturn(SIGNED);

        LibraryVideo result = thumbnails.sign(video("https://evil.example/other-id/deep/er/thumbnail_9.jpg"));

        assertThat(result.thumbnailUrl()).isEqualTo(SIGNED).doesNotContain("evil.example");
        verify(signer).generateSignedFileUrl("guid-1", "thumbnail_9.jpg", EXPIRES);
    }

    @Test
    void a_percent_encoded_file_name_is_decoded_before_it_is_validated() {
        when(signer.generateSignedFileUrl("guid-1", "thumb-1.jpg", EXPIRES)).thenReturn(SIGNED);

        assertThat(thumbnails.sign(video("https://cdn/guid-1/thumb%2D1.jpg")).thumbnailUrl()).isEqualTo(SIGNED);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    void a_missing_or_blank_thumbnail_stays_null_and_nothing_is_signed(String thumbnailUrl) {
        assertThat(thumbnails.sign(video(thumbnailUrl)).thumbnailUrl()).isNull();
        verifyNoInteractions(signer);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://exa mple.com/a/thumbnail.jpg",       // not a URI at all
        "mailto:someone@example.com",                  // opaque URI: no path
        "https://cdn/guid-1/",                         // no file name
        "https://cdn",                                 // no path
        "https://cdn/guid-1/.hidden.jpg",              // starts with a dot
        "https://cdn/guid-1/..",                       // traversal
        "https://cdn/guid-1/%2e%2e",                   // encoded traversal
        "https://cdn/guid-1/a%2Fb.jpg",                // encoded separator inside the segment
        "https://cdn/guid-1/a%5Cb.jpg",                // encoded backslash
        "https://cdn/guid-1/with%20space.jpg",         // outside the whitelist
        "https://cdn/guid-1/thumb%00.jpg",             // control character
        "https://cdn/guid-1/%zz.jpg",                  // malformed escape
        "https://cdn/guid-1/ñ.jpg",                    // non-ASCII
        "https://cdn/guid-1/thumb+1.jpg"               // plus is not whitelisted
    })
    void a_url_without_a_usable_file_name_becomes_null_and_nothing_is_signed(String thumbnailUrl) {
        assertThat(thumbnails.sign(video(thumbnailUrl)).thumbnailUrl()).isNull();
        verify(signer, never()).generateSignedFileUrl(anyString(), anyString(), anyLong());
    }

    @Test
    void a_file_name_longer_than_128_characters_becomes_null_and_128_is_accepted() {
        String max = "a".repeat(124) + ".jpg";
        when(signer.generateSignedFileUrl("guid-1", max, EXPIRES)).thenReturn(SIGNED);

        assertThat(thumbnails.sign(video("https://cdn/guid-1/" + max)).thumbnailUrl()).isEqualTo(SIGNED);
        assertThat(thumbnails.sign(video("https://cdn/guid-1/a" + max)).thumbnailUrl()).isNull();
    }

    @ParameterizedTest
    @ValueSource(classes = {IllegalArgumentException.class, IllegalStateException.class})
    void a_signer_failure_leaves_a_null_thumbnail_and_logs_nothing_secret(Class<? extends RuntimeException> failure)
        throws Exception {
        when(signer.generateSignedFileUrl(eq("guid-1"), anyString(), anyLong()))
            .thenThrow(failure.getConstructor(String.class).newInstance("SECRET-KEY-VALUE"));

        try (CapturedLogs logs = CapturedLogs.of(VideoThumbnails.class)) {
            LibraryVideo result = thumbnails.sign(video("https://cdn/guid-1/thumbnail.jpg"));

            assertThat(result.thumbnailUrl()).isNull();
            assertThat(result.title()).isEqualTo("Tango");
            assertThat(logs.text())
                .doesNotContain("SECRET-KEY-VALUE")
                .doesNotContain("token")
                .doesNotContain("https://")
                .doesNotContain("thumbnail.jpg");
        }
    }

    @Test
    void a_successful_signature_logs_nothing() {
        when(signer.generateSignedFileUrl("guid-1", "thumbnail.jpg", EXPIRES)).thenReturn(SIGNED);

        try (CapturedLogs logs = CapturedLogs.of(VideoThumbnails.class)) {
            thumbnails.sign(video("https://cdn/guid-1/thumbnail.jpg"));

            assertThat(logs.events()).isEmpty();
        }
    }
}
