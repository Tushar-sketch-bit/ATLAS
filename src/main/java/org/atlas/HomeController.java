package org.atlas;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@Tag(name = "Home", description = "Entry redirect route")
public class HomeController {

    /**
     * Entry route: always directs visitors to /login (which shows both Log in and Sign up).
     * Any existing authenticated session is cleared by SessionPolicyFilter before reaching here.
     */
    @Operation(summary = "Entry redirect", description = "Redirects to /login, where both Log in and Sign up are available.")
    @ApiResponse(responseCode = "302", description = "Redirect to /login")
    @GetMapping("/")
    public String home() {
        return "redirect:/login";
    }
}
