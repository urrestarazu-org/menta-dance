package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.dto.VideoPreview;
import com.menta.bff.application.port.out.VirtualVideoManagementApiClient.ServiceUnavailableException;
import com.menta.bff.application.port.out.VirtualVideoManagementApiClient.VideoManagementException;
import com.menta.bff.application.port.out.VirtualVideoManagementApiClient.VideoManagementException.Code;
import com.menta.bff.application.usecase.PreviewVideoUseCase;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Videos management (#865): the preview of a video of the library, {@code GET /gestion/videos/{videoId}/ver}. For
 * {@code ADMIN} and {@code INSTRUCTOR}; the Virtual API decides what can be watched. A refusal is worded from its
 * {@code code} and the API's body or {@code detail} never reaches the browser. The page is never cached.
 *
 * <p>The signed URL carries the CDN token: it goes to the {@code src} of the player and nowhere else: it is not
 * logged, it is not part of any message and the page is {@code no-store}.
 * </p>
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class ManagementVideoPreviewController {

    static final String NOT_PLAYABLE = "Este video todavía no se puede reproducir. Puede estar procesándose, "
            + "esperando el archivo o tener un problema; probá de nuevo más tarde.";

    private static final String PATH = VideoScreens.LIST_PATH + "/{videoId}/ver";
    private static final String VIEW = "gestion/videos/ver";
    private static final Pattern SIMPLE_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");

    private final PreviewVideoUseCase previewVideoUseCase;

    @GetMapping(PATH)
    public String preview(
            @PathVariable String videoId, HttpServletRequest request, HttpServletResponse response, Model model) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        if (!SIMPLE_ID.matcher(videoId).matches()) {
            return VideoScreens.notFound(model, response);
        }
        try {
            VideoPreview preview = previewVideoUseCase.execute(VideoScreens.accessToken(request), videoId);
            model.addAttribute("previewTitle", preview.title());
            model.addAttribute("streamUrl", preview.streamUrl());
            return VIEW;
        } catch (VideoManagementException e) {
            if (e.getCode() == Code.VIDEO_NOT_PLAYABLE) {
                return VideoScreens.problem(model, response, HttpStatus.CONFLICT, "Video no disponible", NOT_PLAYABLE);
            }
            log.warn("Video preview refused: {}", e.getMessage());
            return VideoScreens.refusalPage(e.getCode(), model, response)
                    .orElseGet(() -> VideoScreens.libraryDown(model, response));
        } catch (ServiceUnavailableException e) {
            log.warn("Video library unavailable while previewing: {}", e.getMessage());
            return VideoScreens.libraryDown(model, response);
        }
    }
}
