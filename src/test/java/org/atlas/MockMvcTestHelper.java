package org.atlas;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Dependency-free MockMvc helper that uses real HTML CSRF tokens and real form login
 * sessions so tests avoid adding spring-security-test to pom.xml.
 */
public final class MockMvcTestHelper {

    private static final Pattern CSRF_INPUT = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");
    private static final Pattern CSRF_INPUT_REVERSED = Pattern.compile("value=\"([^\"]+)\"[^>]*name=\"_csrf\"");

    private MockMvcTestHelper() {
    }

    public static String extractCsrf(String html) {
        Matcher m1 = CSRF_INPUT.matcher(html);
        if (m1.find()) {
            return m1.group(1);
        }
        Matcher m2 = CSRF_INPUT_REVERSED.matcher(html);
        if (m2.find()) {
            return m2.group(1);
        }
        throw new IllegalStateException("No _csrf hidden input found in HTML response");
    }

    public static MockHttpSession newSession() {
        return new MockHttpSession();
    }

    public static String fetchCsrf(MockMvc mockMvc, String path, MockHttpSession session) throws Exception {
        MvcResult result = mockMvc.perform(get(path).session(session))
                .andReturn();
        return extractCsrf(result.getResponse().getContentAsString());
    }

    public static MockHttpSession signupAndLogin(MockMvc mockMvc, String email, String password) throws Exception {
        MockHttpSession signupSession = new MockHttpSession();
        String signupCsrf = fetchCsrf(mockMvc, "/signup", signupSession);
        mockMvc.perform(post("/signup")
                        .session(signupSession)
                        .param("_csrf", signupCsrf)
                        .param("email", email)
                        .param("password", password)
                        .param("confirmPassword", password))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        return login(mockMvc, email, password);
    }

    public static MockHttpSession login(MockMvc mockMvc, String email, String password) throws Exception {
        MockHttpSession loginSession = new MockHttpSession();
        String loginCsrf = fetchCsrf(mockMvc, "/login", loginSession);
        mockMvc.perform(post("/login")
                        .session(loginSession)
                        .param("_csrf", loginCsrf)
                        .param("email", email)
                        .param("password", password))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile"));
        return loginSession;
    }
}
