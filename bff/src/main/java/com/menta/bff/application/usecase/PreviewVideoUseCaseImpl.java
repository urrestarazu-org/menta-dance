package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.VideoPreview;
import com.menta.bff.application.port.out.VirtualVideoManagementApiClient;
import lombok.RequiredArgsConstructor;

/** Implementation of {@link PreviewVideoUseCase}. */
@RequiredArgsConstructor
public class PreviewVideoUseCaseImpl implements PreviewVideoUseCase {

    private final VirtualVideoManagementApiClient videoApiClient;

    @Override
    public VideoPreview execute(String accessToken, String videoId) {
        String token = VideoSupport.token(accessToken);
        return videoApiClient.previewVideo(token, VideoSupport.videoId(videoId));
    }
}
