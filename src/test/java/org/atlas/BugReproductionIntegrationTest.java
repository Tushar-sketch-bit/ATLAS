package org.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.Collections;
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
import org.atlas.auth.DuplicateEmailException;
import org.atlas.auth.SignupForm;
import org.atlas.auth.User;
import org.atlas.auth.UserRepository;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.NgoProfileRepository;
import org.atlas.profile.ProfileForm;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.atlas.result.ActionItemRepository;
import org.atlas.result.ResultService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Regression tests for concurrency, workflow, input-handling, stale-state, and UX fixes
 * in the multi-user ATLAS stack.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:atlas_repro;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class BugReproductionIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private NgoProfileRepository profileRepository;
    @Autowired private AnswerRepository answerRepository;
    @Autowired private ActionItemRepository actionItemRepository;
    @Autowired private AuthService authService;
    @Autowired private ProfileService profileService;
    @Autowired private AssessmentService assessmentService;
    @Autowired private ResultService resultService;

    @BeforeEach
    void cleanDb() {
        actionItemRepository.deleteAll();
        answerRepository.deleteAll();
        profileRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void concurrentDuplicateEmailSignupCreatesStrictlyOneAccount() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                SignupForm form = new SignupForm();
                form.setEmail("same-user@ngo.org");
                form.setPassword("secretPass123");
                form.setConfirmPassword("secretPass123");
                try {
                    authService.register(form);
                    return 1;
                } catch (DuplicateEmailException ex) {
                    return 0;
                }
            }));
        }

        ready.await();
        start.countDown();
        int created = 0;
        for (Future<Integer> f : futures) {
            created += f.get();
        }
        pool.shutdown();

        assertEquals(1, created, "Exactly one signup for the same email should succeed");
        assertEquals(1L, userRepository.count());
    }

    @Test
    void concurrentProfileSavesForSameOwnerCreateStrictlyOneRow() throws Exception {
        User owner = createUser("owner@ngo.org");
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                ProfileForm form = new ProfileForm();
                form.setName("NGO " + idx);
                form.setSize("1-5 staff");
                form.setLocation("Pune");
                form.setSector("education");
                form.setInternet(InternetQuality.WEAK);
                form.setSmartphones(SmartphoneAccess.FEW);
                profileService.save(owner.getId(), form);
                return null;
            }));
        }

        ready.await();
        start.countDown();
        for (Future<Void> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertEquals(1L, profileRepository.count(), "Strictly one NGO profile row per owner may exist");
    }

    @Test
    void changingFollowupOptionClearsStaleFollowupAnswer() {
        Long ownerId = createUser("lead@ngo.org").getId();

        ProblemForm pf = new ProblemForm();
        pf.setRootProblem("Attendance is messy");
        pf.setBranch("A");
        assessmentService.saveProblem(ownerId, pf);

        FollowupOptionsForm opts1 = new FollowupOptionsForm();
        opts1.setQ1Option("paper");
        opts1.setQ2Option("found_late");
        assessmentService.saveFollowupOptions(ownerId, "A", opts1);

        FollowupAnswersForm ans = new FollowupAnswersForm();
        ans.setQ1Followup("Coordinator types paper");
        ans.setQ2Followup("Checked monthly");
        ans.setTriedBefore("WhatsApp");
        ans.setGoal3Months("Clean Friday list");
        assessmentService.saveFollowupAnswers(ownerId, "A", ans);

        assertTrue(assessmentService.isFollowupComplete(ownerId));

        FollowupOptionsForm opts2 = new FollowupOptionsForm();
        opts2.setQ1Option("spreadsheet");
        opts2.setQ2Option("found_late");
        assessmentService.saveFollowupOptions(ownerId, "A", opts2);

        FollowupAnswersForm loaded = assessmentService.loadFollowupAnswersForm(ownerId, "A");
        assertTrue(loaded.getQ1Followup() == null || loaded.getQ1Followup().isBlank());
        assertEquals("Checked monthly", loaded.getQ2Followup());
        assertFalse(assessmentService.isFollowupComplete(ownerId));
    }

    @Test
    void invalidFollowupOptionReturns400Not500() throws Exception {
        MockHttpSession session = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "secretPass123");
        Long ownerId = userRepository.findByEmailIgnoreCase("lead@ngo.org").orElseThrow().getId();
        ProblemForm pf = new ProblemForm();
        pf.setRootProblem("Attendance");
        pf.setBranch("A");
        assessmentService.saveProblem(ownerId, pf);

        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem/followup", session);
        mockMvc.perform(post("/assessment/problem/followup/options")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("q1Option", "nonexistent")
                        .param("q2Option", "found_late"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void completingStep5RedirectsToResultsWhenAssessmentComplete() throws Exception {
        MockHttpSession session = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "secretPass123");
        Long ownerId = userRepository.findByEmailIgnoreCase("lead@ngo.org").orElseThrow().getId();
        seedCompleteProblemTree(ownerId);
        for (int s = 1; s <= 4; s++) {
            String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/" + s, session);
            mockMvc.perform(post("/assessment/step/" + s)
                            .session(session)
                            .param("_csrf", csrf)
                            .param("r1", "3").param("r2", "3").param("r3", "3"))
                    .andExpect(status().is3xxRedirection());
        }

        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/5", session);
        mockMvc.perform(post("/assessment/step/5")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("r1", "4").param("r2", "4").param("r3", "4"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/results"));
    }

    @Test
    void unknownTrackerAreaReturns400Not500() throws Exception {
        MockHttpSession session = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "secretPass123");
        Long ownerId = userRepository.findByEmailIgnoreCase("lead@ngo.org").orElseThrow().getId();
        seedCompleteAssessment(ownerId);

        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/tracker", session);
        mockMvc.perform(post("/tracker")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("area", "not-a-real-area")
                        .param("status", "IN_PROGRESS"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void themeRedirectBlocksBackslashOpenRedirect() throws Exception {
        MockHttpSession session = MockMvcTestHelper.newSession();
        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/login", session);
        MvcResult result = mockMvc.perform(post("/theme/toggle")
                        .session(session)
                        .param("_csrf", csrf)
                        .param("returnTo", "/\\evil.com"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        assertEquals("/", result.getResponse().getRedirectedUrl());
    }

    @Test
    void concurrentActionSyncCreatesStrictlyThreeActionsPerOwnerWithoutError() throws Exception {
        Long ownerId = createUser("sync@ngo.org").getId();
        seedCompleteAssessment(ownerId);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    resultService.calculateAndSyncActions(ownerId);
                } catch (Throwable t) {
                    errors.add(t);
                }
            }));
        }

        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertTrue(errors.isEmpty(), "Expected no concurrency errors, got: " + errors);
        assertEquals(3L, actionItemRepository.findByOwnerId(ownerId).size());
    }

    @Test
    void missingProfileDoesNotClaimReliableInternet() {
        Long ownerId = createUser("noprofile@ngo.org").getId();
        seedCompleteAssessment(ownerId);
        String surroundings = resultService.calculateAndSyncActions(ownerId)
                .getActions().get(0).getWhatFitsSurroundings();
        assertFalse(surroundings.toLowerCase().contains("generally reliable"));
    }

    @Test
    void incompleteFlashMessageIsVisibleOnProblemPage() throws Exception {
        MockHttpSession session = MockMvcTestHelper.signupAndLogin(mockMvc, "lead@ngo.org", "secretPass123");
        MvcResult redirect = mockMvc.perform(get("/results").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem"))
                .andReturn();

        String body = mockMvc.perform(get("/assessment/problem")
                        .session(session)
                        .flashAttrs(redirect.getFlashMap()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(body.contains("Please complete all assessment steps"));
    }

    @Test
    void loginHtmlCarriesDataThemeAttribute() throws Exception {
        String body = mockMvc.perform(get("/login")
                        .cookie(new Cookie("atlas_theme", "light")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(body.contains("<html lang=\"en\" data-theme=\"light\">"));
    }

    private User createUser(String email) {
        SignupForm sf = new SignupForm();
        sf.setEmail(email);
        sf.setPassword("secretPass123");
        sf.setConfirmPassword("secretPass123");
        return authService.register(sf);
    }

    private void seedCompleteProblemTree(Long ownerId) {
        ProblemForm pf = new ProblemForm();
        pf.setRootProblem("Attendance tracking");
        pf.setBranch("A");
        assessmentService.saveProblem(ownerId, pf);

        FollowupOptionsForm opts = new FollowupOptionsForm();
        opts.setQ1Option("paper");
        opts.setQ2Option("found_late");
        assessmentService.saveFollowupOptions(ownerId, "A", opts);

        FollowupAnswersForm ans = new FollowupAnswersForm();
        ans.setQ1Followup("Typed weekly");
        ans.setQ2Followup("Checked monthly");
        ans.setTriedBefore("Excel");
        ans.setGoal3Months("One clean sheet");
        assessmentService.saveFollowupAnswers(ownerId, "A", ans);
    }

    private void seedCompleteAssessment(Long ownerId) {
        seedCompleteProblemTree(ownerId);
        for (int s = 1; s <= 5; s++) {
            RatingStepForm rf = new RatingStepForm();
            rf.setR1(2);
            rf.setR2(2);
            rf.setR3(2);
            assessmentService.saveRatingStep(ownerId, s, rf);
        }
    }
}
