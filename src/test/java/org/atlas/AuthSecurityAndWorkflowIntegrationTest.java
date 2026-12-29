package org.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.atlas.assessment.AnswerRepository;
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.FollowupAnswersForm;
import org.atlas.assessment.FollowupOptionsForm;
import org.atlas.assessment.ProblemForm;
import org.atlas.assessment.RatingStepForm;
import org.atlas.auth.AuthService;
import org.atlas.auth.SignupForm;
import org.atlas.auth.User;
import org.atlas.auth.UserRepository;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.NgoProfileRepository;
import org.atlas.profile.ProfileForm;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.atlas.result.ActionItemRepository;
import org.atlas.result.ActionStatus;
import org.atlas.result.ResultService;
import org.atlas.tracker.TrackerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Full-stack multi-user integration & E2E tests covering auth, CSRF, privacy,
 * workflows, zero-JS/zero-CDN, concurrency, and persistence across restart.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:atlas_e2e;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class AuthSecurityAndWorkflowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private NgoProfileRepository profileRepository;
    @Autowired private AnswerRepository answerRepository;
    @Autowired private ActionItemRepository actionItemRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDb() {
        actionItemRepository.deleteAll();
        answerRepository.deleteAll();
        profileRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void multiUserSignupLoginLogoutAndEntryScreenWorkEndToEnd() throws Exception {
        // Entry redirects to /login which displays both Log in and Sign up without workspace wording
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        String loginPage = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(loginPage.contains("Log in"));
        assertTrue(loginPage.contains("Sign up"));
        assertFalse(loginPage.toLowerCase().contains("workspace"));
        assertFalse(loginPage.toLowerCase().contains("sign-up is closed"));

        // Invalid, empty, weak, mismatched, and >72 UTF-8 byte signups rejected with 400
        MockHttpSession s = MockMvcTestHelper.newSession();
        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/signup", s);

        mockMvc.perform(post("/signup").session(s).param("_csrf", csrf)
                        .param("email", "").param("password", "").param("confirmPassword", ""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/signup").session(s).param("_csrf", csrf)
                        .param("email", "not-an-email").param("password", "short").param("confirmPassword", "diff"))
                .andExpect(status().isBadRequest());

        String emojiPass = "é".repeat(40);
        mockMvc.perform(post("/signup").session(s).param("_csrf", csrf)
                        .param("email", "lead@ngo.org").param("password", emojiPass).param("confirmPassword", emojiPass))
                .andExpect(status().isBadRequest());

        // Valid first signup stores BCrypt hash (never plaintext)
        mockMvc.perform(post("/signup").session(s).param("_csrf", csrf)
                        .param("email", "Lead@Udaan.ORG").param("password", "StrongPass123!").param("confirmPassword", "StrongPass123!"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        User stored = userRepository.findByEmailIgnoreCase("lead@udaan.org").orElseThrow();
        assertEquals("lead@udaan.org", stored.getEmail());
        assertNotEquals("StrongPass123!", stored.getPasswordHash());
        assertTrue(passwordEncoder.matches("StrongPass123!", stored.getPasswordHash()));

        // Duplicate email (case-insensitive) returns 409 Conflict with inline message
        String dupHtml = mockMvc.perform(post("/signup").session(s).param("_csrf", csrf)
                        .param("email", "LEAD@udaan.org").param("password", "StrongPass123!").param("confirmPassword", "StrongPass123!"))
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();
        assertTrue(dupHtml.contains("An account with this email already exists."));

        // Second distinct account succeeds
        mockMvc.perform(post("/signup").session(s).param("_csrf", csrf)
                        .param("email", "second@ngo.org").param("password", "StrongPass123!").param("confirmPassword", "StrongPass123!"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));
        assertEquals(2L, userRepository.count());

        // Wrong password returns /login?error
        String loginCsrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/login", s);
        mockMvc.perform(post("/login").session(s).param("_csrf", loginCsrf)
                        .param("email", "lead@udaan.org").param("password", "wrongPassword"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));

        // Login works with mixed case and whitespace
        MockHttpSession authed = MockMvcTestHelper.login(mockMvc, "  LEAD@udaan.org  ", "StrongPass123!");

        // Security & privacy headers present on authenticated pages
        mockMvc.perform(get("/profile").session(authed))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        // OpenAPI JSON accessible only when logged in
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/v3/api-docs").session(authed))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

        // Logout invalidates session, clears site data/cache, and redirects to /login?logout
        String profileCsrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/profile", authed);
        mockMvc.perform(post("/logout").session(authed).param("_csrf", profileCsrf))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(header().string("Clear-Site-Data", org.hamcrest.Matchers.containsString("cache")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        assertTrue(authed.isInvalid());
    }

    @Test
    void allStateChangingEndpointsRejectMissingCsrfToken() throws Exception {
        MockHttpSession authed = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "StrongPass123!");
        String[] postRoutes = {
                "/signup", "/login", "/logout", "/theme/toggle", "/profile",
                "/assessment/problem", "/assessment/problem/not-sure",
                "/assessment/problem/followup/options", "/assessment/problem/followup",
                "/assessment/step/1", "/tracker"
        };
        for (String route : postRoutes) {
            mockMvc.perform(post(route).session(authed))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void fullBranchAWorkflowWithBackSavePartialRebuildAndSummaryDownload() throws Exception {
        MockHttpSession session = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "StrongPass123!");

        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/profile", session);
        mockMvc.perform(post("/profile").session(session).param("_csrf", csrf)
                        .param("name", "").param("size", "").param("location", "")
                        .param("sector", "health").param("internet", "BROKEN").param("smartphones", "FEW"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/profile").session(session).param("_csrf", csrf)
                        .param("name", "A".repeat(151)).param("size", "6-15 staff").param("location", "Wardha")
                        .param("sector", "education").param("internet", "WEAK").param("smartphones", "FEW"))
                .andExpect(status().isBadRequest());

        String xssName = "Udaan <script>alert(1)</script>";
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/profile").session(session).param("_csrf", csrf)
                            .param("name", xssName).param("size", "6-15 staff").param("location", "Wardha")
                            .param("sector", "education").param("internet", "WEAK").param("smartphones", "FEW")
                            .param("languages", "Marathi, Hindi").param("direction", "next"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/assessment/problem"));
        }
        assertEquals(1L, profileRepository.count());

        String profileHtml = mockMvc.perform(get("/profile").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(profileHtml.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertFalse(profileHtml.contains("<script>alert(1)</script>"));
        assertNoScriptOrExternalCdn(profileHtml);

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem", session);
        mockMvc.perform(post("/assessment/problem").session(session).param("_csrf", csrf)
                        .param("rootProblem", "   ").param("branch", "Z"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/assessment/problem").session(session).param("_csrf", csrf)
                        .param("rootProblem", "Attendance gap <script>x</script>").param("branch", "A"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/followup"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem/followup", session);
        mockMvc.perform(post("/assessment/problem/followup").session(session).param("_csrf", csrf)
                        .param("q1Followup", "a").param("q2Followup", "b")
                        .param("triedBefore", "c").param("goal3Months", "d"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/followup?edit=options"));

        mockMvc.perform(post("/assessment/problem/followup/options").session(session).param("_csrf", csrf)
                        .param("q1Option", "paper").param("q2Option", "found_late"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/followup"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem/followup", session);
        mockMvc.perform(post("/assessment/problem/followup").session(session).param("_csrf", csrf)
                        .param("q1Followup", "Coordinator retypes").param("q2Followup", "Checked monthly")
                        .param("triedBefore", "WhatsApp photos").param("goal3Months", "One clean sheet"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/step/1"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/1", session);
        mockMvc.perform(post("/assessment/step/1").session(session).param("_csrf", csrf)
                        .param("r1", "0").param("r2", "6").param("r3", "3"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/assessment/step/1").session(session).param("_csrf", csrf)
                        .param("direction", "back").param("r1", "abc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/assessment/step/abc").session(session))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/assessment/step/1").session(session).param("_csrf", csrf)
                        .param("direction", "back").param("r1", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/followup"));
        String step1Reloaded = mockMvc.perform(get("/assessment/step/1").session(session))
                .andReturn().getResponse().getContentAsString();
        assertTrue(java.util.regex.Pattern.compile("id=\"tools\\.1-2\"[^>]*value=\"2\"[^>]*checked")
                .matcher(step1Reloaded).find());

        int[][] ratings = { {2, 2, 2}, {3, 3, 3}, {1, 2, 2}, {4, 4, 4}, {5, 4, 4} };
        for (int s = 1; s <= 4; s++) {
            csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/" + s, session);
            mockMvc.perform(post("/assessment/step/" + s).session(session).param("_csrf", csrf)
                            .param("r1", String.valueOf(ratings[s - 1][0]))
                            .param("r2", String.valueOf(ratings[s - 1][1]))
                            .param("r3", String.valueOf(ratings[s - 1][2])))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/assessment/step/" + (s + 1)));
        }

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/5", session);
        mockMvc.perform(post("/assessment/step/5").session(session).param("_csrf", csrf)
                        .param("r1", "5").param("r2", "4").param("r3", "4"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/results"));

        // POST /tracker works before visiting /results
        mockMvc.perform(post("/tracker").session(session).param("_csrf", csrf)
                        .param("area", "workflows").param("status", "IN_PROGRESS"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tracker?saved=workflows"));

        String resultsHtml = mockMvc.perform(get("/results").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertNoScriptOrExternalCdn(resultsHtml);
        assertTrue(resultsHtml.contains("Illustrative, not validated"));

        String actionsHtml = mockMvc.perform(get("/actions").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertNoScriptOrExternalCdn(actionsHtml);
        assertFalse(actionsHtml.contains("Milestone 4"));
        assertTrue(actionsHtml.contains("/tracker"));
        assertTrue(actionsHtml.contains("/summary/download"));

        String trackerHtml = mockMvc.perform(get("/tracker").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertNoScriptOrExternalCdn(trackerHtml);
        assertTrue(trackerHtml.contains("In progress"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/tracker", session);
        mockMvc.perform(post("/tracker").session(session).param("_csrf", csrf)
                        .param("area", "workflows").param("status", "INVALID_STATUS"))
                .andExpect(status().isBadRequest());

        MvcResult dl = mockMvc.perform(get("/summary/download").session(session))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("text/plain")))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("atlas-summary.txt")))
                .andReturn();
        String summaryText = dl.getResponse().getContentAsString();
        assertTrue(summaryText.contains(xssName));
        assertTrue(summaryText.contains("A. Enrolment and attendance"));
        assertTrue(summaryText.contains("[Paper]"));
        assertTrue(summaryText.contains("[Found late]"));
        assertTrue(summaryText.contains("needsDiscussion: false"));
        assertTrue(summaryText.contains("In progress"));
        assertTrue(summaryText.contains("One clean sheet"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/1", session);
        mockMvc.perform(post("/assessment/step/1").session(session).param("_csrf", csrf)
                        .param("r1", "5").param("r2", "5").param("r3", "5"))
                .andExpect(status().is3xxRedirection());
        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/5", session);
        mockMvc.perform(post("/assessment/step/5").session(session).param("_csrf", csrf)
                        .param("r1", "1").param("r2", "1").param("r3", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/results"));

        String rebuiltTracker = mockMvc.perform(get("/tracker").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(rebuiltTracker.contains("In progress"));
        assertTrue(rebuiltTracker.contains("challenges"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/tracker", session);
        mockMvc.perform(post("/tracker").session(session).param("_csrf", csrf)
                        .param("area", "tools").param("status", "COMPLETED"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsureWorkflowSetsNeedsDiscussionAndPropagatesLightThemeAcrossAllPages() throws Exception {
        MockHttpSession session = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "StrongPass123!");
        Cookie light = new Cookie("atlas_theme", "light");

        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem", session);
        mockMvc.perform(post("/assessment/problem").session(session).param("_csrf", csrf)
                        .param("rootProblem", "Unsure where to start").param("branch", "UNSURE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/not-sure"));

        mockMvc.perform(post("/assessment/problem/not-sure").session(session).param("_csrf", csrf)
                        .param("stopped", "Friday report stalled").param("whereKept", "Paper")
                        .param("whoChanges", "One lead").param("branch", "NONE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/followup"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem/followup", session);
        mockMvc.perform(post("/assessment/problem/followup").session(session).param("_csrf", csrf)
                        .param("triedBefore", "Spreadsheets").param("goal3Months", "Shared weekly view"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/step/1"));

        for (int s = 1; s <= 5; s++) {
            csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/" + s, session);
            mockMvc.perform(post("/assessment/step/" + s).session(session).param("_csrf", csrf)
                            .param("r1", "3").param("r2", "3").param("r3", "3"))
                    .andExpect(status().is3xxRedirection());
        }

        String[] pages = {
                "/profile", "/assessment/problem", "/assessment/problem/not-sure",
                "/assessment/problem/followup", "/assessment/step/1",
                "/results", "/actions", "/tracker"
        };
        for (String page : pages) {
            String html = mockMvc.perform(get(page).session(session).cookie(light))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertTrue(html.contains("<html lang=\"en\" data-theme=\"light\">"),
                    "Missing data-theme='light' on " + page);
        }

        String summary = mockMvc.perform(get("/summary/download").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(summary.contains("needsDiscussion: true"));
        assertTrue(summary.contains("Friday report stalled"));
    }

    @Test
    void wrongHttpMethodAndUnknownRouteReturnSafeErrorPages() throws Exception {
        MockHttpSession session = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "StrongPass123!");

        mockMvc.perform(delete("/profile").session(session))
                .andExpect(status().isForbidden());

        String notFoundHtml = mockMvc.perform(get("/does-not-exist").session(session))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        assertTrue(notFoundHtml.contains("Page not found"));
        assertTrue(notFoundHtml.contains("data-theme="));
    }

    @Test
    void concurrentDistinctSignupsAllSucceedAndStepSavesStayConsistent() throws Exception {
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<MockHttpSession> sessions = new ArrayList<>();
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            MockHttpSession s = MockMvcTestHelper.newSession();
            sessions.add(s);
            tokens.add(MockMvcTestHelper.fetchCsrf(mockMvc, "/signup", s));
        }

        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> redirects = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            redirects.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/signup")
                                .session(sessions.get(idx))
                                .param("_csrf", tokens.get(idx))
                                .param("email", "user" + idx + "@ngo.org")
                                .param("password", "StrongPass123!")
                                .param("confirmPassword", "StrongPass123!"))
                        .andReturn().getResponse().getRedirectedUrl();
            }));
        }
        ready.await();
        start.countDown();

        long registered = 0;
        for (Future<String> f : redirects) {
            if ("/login?registered".equals(f.get())) {
                registered++;
            }
        }
        assertEquals(threads, registered);
        assertEquals(threads, userRepository.count());

        MockHttpSession authed = MockMvcTestHelper.login(mockMvc, "user0@ngo.org", "StrongPass123!");
        String stepCsrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/1", authed);

        CountDownLatch ready2 = new CountDownLatch(threads);
        CountDownLatch start2 = new CountDownLatch(1);
        List<Future<Integer>> statuses = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            statuses.add(pool.submit(() -> {
                ready2.countDown();
                start2.await();
                return mockMvc.perform(post("/assessment/step/1")
                                .session(authed)
                                .param("_csrf", stepCsrf)
                                .param("r1", "3").param("r2", "4").param("r3", "2"))
                        .andReturn().getResponse().getStatus();
            }));
        }
        ready2.await();
        start2.countDown();
        for (Future<Integer> f : statuses) {
            assertEquals(302, f.get());
        }
        pool.shutdown();
        assertEquals(3L, answerRepository.count());
    }

    @Test
    void dataAndActionStatusesPersistPerOwnerAcrossContextRestart(@TempDir Path tempDir) {
        String dbUrl = "jdbc:h2:file:" + tempDir.resolve("atlas_restart").toAbsolutePath();
        String[] args = {
                "--server.port=0",
                "--spring.main.web-application-type=none",
                "--spring.datasource.url=" + dbUrl,
                "--spring.jpa.hibernate.ddl-auto=update"
        };

        Long ownerId;
        try (ConfigurableApplicationContext ctx1 = SpringApplication.run(AtlasApplication.class, args)) {
            AuthService auth = ctx1.getBean(AuthService.class);
            SignupForm sf = new SignupForm();
            sf.setEmail("persist@ngo.org");
            sf.setPassword("StrongPass123!");
            sf.setConfirmPassword("StrongPass123!");
            ownerId = auth.register(sf).getId();

            ProfileForm pf = new ProfileForm();
            pf.setName("Restart NGO");
            pf.setSize("1-5 staff");
            pf.setLocation("Jaipur");
            pf.setSector("education");
            pf.setInternet(InternetQuality.WEAK);
            pf.setSmartphones(SmartphoneAccess.FEW);
            ctx1.getBean(ProfileService.class).save(ownerId, pf);

            AssessmentService assessment = ctx1.getBean(AssessmentService.class);
            ProblemForm prob = new ProblemForm();
            prob.setRootProblem("Persistence check");
            prob.setBranch("A");
            assessment.saveProblem(ownerId, prob);

            FollowupOptionsForm opts = new FollowupOptionsForm();
            opts.setQ1Option("paper");
            opts.setQ2Option("found_late");
            assessment.saveFollowupOptions(ownerId, "A", opts);

            FollowupAnswersForm ans = new FollowupAnswersForm();
            ans.setQ1Followup("Typed weekly");
            ans.setQ2Followup("Checked monthly");
            ans.setTriedBefore("Excel");
            ans.setGoal3Months("One list");
            assessment.saveFollowupAnswers(ownerId, "A", ans);

            for (int s = 1; s <= 5; s++) {
                RatingStepForm rf = new RatingStepForm();
                rf.setR1(2);
                rf.setR2(2);
                rf.setR3(2);
                assessment.saveRatingStep(ownerId, s, rf);
            }

            ctx1.getBean(ResultService.class).calculateAndSyncActions(ownerId);
            ctx1.getBean(TrackerService.class).updateStatus(ownerId, null, "workflows", ActionStatus.COMPLETED);
        }

        try (ConfigurableApplicationContext ctx2 = SpringApplication.run(AtlasApplication.class, args)) {
            assertEquals(1L, ctx2.getBean(UserRepository.class).count());
            assertEquals("Restart NGO", ctx2.getBean(ProfileService.class).findProfile(ownerId).orElseThrow().getName());
            assertTrue(ctx2.getBean(AssessmentService.class).isAssessmentComplete(ownerId));
            assertEquals(ActionStatus.COMPLETED,
                    ctx2.getBean(ActionItemRepository.class).findByOwnerIdAndArea(ownerId, "workflows").orElseThrow().getStatus());
        }
    }

    private void assertNoScriptOrExternalCdn(String html) {
        assertFalse(html.contains("<script"), "ATLAS pages must remain zero-JavaScript");
        assertFalse(html.contains("cdn."), "ATLAS pages must not load external CDNs");
        assertFalse(html.contains("https://fonts."), "ATLAS pages must not load external fonts");
    }
}
