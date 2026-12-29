package org.atlas.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ThemeControllerTest {

    private final ThemeController controller = new ThemeController();

    @Test
    void togglesDarkToLightWithHardenedCookieAttributes() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSecure(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String view = controller.toggleTheme("/assessment/step/2?saved=1", request, response);

        assertEquals("redirect:/assessment/step/2?saved=1", view);
        Cookie cookie = response.getCookie(ThemeController.COOKIE_NAME);
        assertNotNull(cookie);
        assertEquals(ThemeController.LIGHT, cookie.getValue());
        assertTrue(cookie.isHttpOnly());
        assertFalse(cookie.getSecure());
        assertEquals("Lax", cookie.getAttribute("SameSite"));
        assertEquals("/", cookie.getPath());
    }

    @Test
    void togglesLightToDarkAndMarksCookieSecureOverHttps() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSecure(true);
        request.setCookies(new Cookie(ThemeController.COOKIE_NAME, ThemeController.LIGHT));
        MockHttpServletResponse response = new MockHttpServletResponse();

        String view = controller.toggleTheme("/results", request, response);

        assertEquals("redirect:/results", view);
        Cookie cookie = response.getCookie(ThemeController.COOKIE_NAME);
        assertNotNull(cookie);
        assertEquals(ThemeController.DARK, cookie.getValue());
        assertTrue(cookie.getSecure());
    }

    @Test
    void blocksOpenRedirectsAndControlCharacters() {
        String[] malicious = {
                "",
                "   ",
                "http://evil.com",
                "https://evil.com/phish",
                "//evil.com",
                "/\\evil.com",
                "/profile\r\nSet-Cookie: evil=1",
                "/profile\u0000",
                "profile"
        };

        for (String target : malicious) {
            assertEquals("/", ThemeController.sanitizeLocalPath(target),
                    "Should sanitize unsafe redirect: " + target);
        }
    }
}
