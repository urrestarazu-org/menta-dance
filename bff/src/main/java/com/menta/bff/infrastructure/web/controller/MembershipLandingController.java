package com.menta.bff.infrastructure.web.controller;

import com.menta.bff.application.usecase.GetMembershipLandingViewUseCase;
import com.menta.bff.application.usecase.MembershipLandingView;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Temporary membership landing "Membresía Full Pass Menta" (#685), served at {@code /membresia} and linked from
 * the site footer (#950). It is always available: retiring it means deleting this route and the footer link.
 *
 * <p>Part of Clean Architecture infrastructure layer.
 * </p>
 */
@Controller
public class MembershipLandingController {

    private final GetMembershipLandingViewUseCase membershipLandingViewUseCase;

    public MembershipLandingController(GetMembershipLandingViewUseCase membershipLandingViewUseCase) {
        this.membershipLandingViewUseCase = membershipLandingViewUseCase;
    }

    @GetMapping("/membresia")
    public String membership(Model model) {
        MembershipLandingView landing = membershipLandingViewUseCase.execute();
        model.addAttribute("priceRows", landing.priceRows());
        model.addAttribute("salesClosed", landing.salesClosed());
        model.addAttribute("serverNow", landing.serverNow());
        return "membership-landing";
    }
}
