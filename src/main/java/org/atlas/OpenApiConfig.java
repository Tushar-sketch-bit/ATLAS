package org.atlas;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.atlas.assessment.AssessmentController;
import org.atlas.auth.AuthController;
import org.atlas.profile.ProfileController;
import org.atlas.result.ResultController;
import org.atlas.tracker.TrackerController;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers ATLAS's HTML @Controller classes with Springdoc OpenAPI so all routes
 * appear in Swagger UI (/swagger-ui.html, protected behind Spring Security login).
 */
@Configuration
public class OpenApiConfig {

    static {
        SpringDocUtils.getConfig().addRestControllers(
                HomeController.class,
                AuthController.class,
                ProfileController.class,
                AssessmentController.class,
                ResultController.class,
                TrackerController.class
        );
    }

    @Bean
    public OpenAPI atlasOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("ATLAS Route Documentation")
                        .version("0.1.0-SNAPSHOT")
                        .description("""
                                Interactive route reference for the ATLAS grassroots NGO prototype.
                                All application routes return server-rendered Thymeleaf HTML or HTTP 302 redirects (PRG).
                                State-changing POST requests require a valid CSRF token (`_csrf`) and authenticated session,
                                except `/signup` and `/login`.
                                Each account owns separate NGO profile, diagnosis, action plan, and tracker data.
                                Sign out via `POST /logout` (Spring Security filter, requires CSRF token).
                                """));
    }
}
