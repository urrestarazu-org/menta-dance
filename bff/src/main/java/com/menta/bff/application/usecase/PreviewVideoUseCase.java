package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.VideoPreview;

/**
 * Use case that asks for the temporary URL to watch a video of the library (#865).
 *
 * <p>Part of Clean Architecture application layer. Which videos can be watched is the API's: its refusals reach the
 * caller as {@code VirtualVideoManagementApiClient.VideoManagementException} (a video that cannot be played now is
 * {@code VIDEO_NOT_PLAYABLE}). The URL of the answer carries the CDN token and must never be logged.
 * </p>
 */
public interface PreviewVideoUseCase {

    /**
     * Asks for the preview.
     *
     * @param accessToken caller's access token
     * @param videoId     identifier as it came in the URL; one that is not a simple identifier is a video that
     *                    does not exist ({@code VIDEO_NOT_FOUND}, without calling the API)
     * @return the title and the signed URL
     */
    VideoPreview execute(String accessToken, String videoId);
}
