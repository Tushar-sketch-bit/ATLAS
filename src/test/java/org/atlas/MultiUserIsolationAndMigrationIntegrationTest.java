package org.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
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
import org.atlas.profile.NgoProfile;
import org.atlas.profile.NgoProfileRepository;
import org.atlas.profile.ProfileForm;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.atlas.result.ActionItem;
import org.atlas.result.ActionItemRepository;
import org.atlas.result.ActionStatus;
import org.atlas.result.ResultService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Verifies strict multi-user data isolation (including tampered IDs),
 * duplicate email rejection, login-on-reopen/reload behavior, clean logout,
 * and non-destructive legacy database migration from the backed-up H2 file.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:atlas_multiuser;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class MultiUserIsolationAndMigrationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private NgoProfileRepository profileRepository;
    @Autowired private AnswerRepository answerRepository;
    @Autowired private ActionItemRepository actionItemRepository;

    @BeforeEach
    void cleanDb() {
        actionItemRepository.deleteAll();
        answerRepository.deleteAll();
        profileRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void twoUsersAreCompletelyIsolatedEvenWhenTamperingWithIds() throws Exception {
        MockHttpSession alice = MockMvcTestHelper.signupAndLogin(mockMvc, "alice@ngo.org", "AlicePass123!");
        MockHttpSession bob = MockMvcTestHelper.signupAndLogin(mockMvc, "bob@ngo.org", "BobPass12345!");

        Long aliceId = userRepository.findByEmailIgnoreCase("alice@ngo.org").orElseThrow().getId();
        Long bobId = userRepository.findByEmailIgnoreCase("bob@ngo.org").orElseThrow().getId();
        assertNotEquals(aliceId, bobId);

        // Alice completes profile, Branch A assessment, and marks 'workflows' COMPLETED
        completeUserFlow(alice, "Alice Literacy Foundation", "Alice private attendance issue", "A", "paper", "found_late", 2);
        String aliceTrackerCsrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/tracker", alice);
        ActionItem aliceWorkflow = actionItemRepository.findByOwnerIdAndArea(aliceId, "workflows").orElseThrow();
        mockMvc.perform(post("/tracker").session(alice).param("_csrf", aliceTrackerCsrf)
                        .param("actionId", String.valueOf(aliceWorkflow.getId()))
                        .param("area", "workflows")
                        .param("status", "COMPLETED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tracker?saved=workflows"));

        NgoProfile aliceProfile = profileRepository.findByOwnerId(aliceId).orElseThrow();

        // Bob must NOT see Alice's profile, results, actions, tracker, or summary — even with Alice's IDs in query params
        String bobEmptyProfile = mockMvc.perform(get("/profile")
                        .session(bob)
                        .param("userId", String.valueOf(aliceId))
                        .param("ownerId", String.valueOf(aliceId))
                        .param("id", String.valueOf(aliceProfile.getId())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(bobEmptyProfile.contains("Alice Literacy Foundation"));

        mockMvc.perform(get("/results").session(bob).param("userId", String.valueOf(aliceId)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem"));
        mockMvc.perform(get("/actions").session(bob).param("ownerId", String.valueOf(aliceId)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem"));
        mockMvc.perform(get("/tracker").session(bob).param("userId", String.valueOf(aliceId)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem"));
        mockMvc.perform(get("/summary/download").session(bob).param("userId", String.valueOf(aliceId)))
                .andExpect(status().is3xxRedirection());

        // Bob completes his own profile, Branch D assessment (same questionIds & overlapping areas), status IN_PROGRESS
        completeUserFlow(bob, "Bob Learning Trust", "Bob private donor report issue", "D", "many_files", "everyone", 3);
        mockMvc.perform(get("/tracker").session(bob)).andExpect(status().isOk());
        // Attempt to tamper Alice's userId/ownerId/profile id during Bob's profile save
        String bobProfCsrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/profile", bob);
        mockMvc.perform(post("/profile").session(bob).param("_csrf", bobProfCsrf)
                        .param("userId", String.valueOf(aliceId))
                        .param("ownerId", String.valueOf(aliceId))
                        .param("id", String.valueOf(aliceProfile.getId()))
                        .param("name", "Bob Learning Trust")
                        .param("size", "6-15 staff")
                        .param("location", "Nagpur")
                        .param("sector", "education")
                        .param("internet", "GOOD")
                        .param("smartphones", "MOST"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile?saved"));

        // Alice's profile is untouched; Bob has his own separate profile row
        assertEquals(2L, profileRepository.count());
        assertEquals("Alice Literacy Foundation", profileRepository.findByOwnerId(aliceId).orElseThrow().getName());
        assertEquals("Bob Learning Trust", profileRepository.findByOwnerId(bobId).orElseThrow().getName());

        // Tampered actionId pointing to Alice's ActionItem is rejected with 403 Forbidden
        ActionItem bobWorkflow = actionItemRepository.findByOwnerIdAndArea(bobId, "workflows").orElseThrow();
        String bobTrackerCsrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/tracker", bob);
        mockMvc.perform(post("/tracker").session(bob).param("_csrf", bobTrackerCsrf)
                        .param("actionId", String.valueOf(aliceWorkflow.getId()))
                        .param("area", "workflows")
                        .param("status", "NOT_STARTED"))
                .andExpect(status().isForbidden());

        // Alice's action remains COMPLETED; Bob can update only his own action
        assertEquals(ActionStatus.COMPLETED, actionItemRepository.findById(aliceWorkflow.getId()).orElseThrow().getStatus());
        mockMvc.perform(post("/tracker").session(bob).param("_csrf", bobTrackerCsrf)
                        .param("actionId", String.valueOf(bobWorkflow.getId()))
                        .param("area", "workflows")
                        .param("status", "IN_PROGRESS"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tracker?saved=workflows"));

        assertEquals(ActionStatus.COMPLETED, actionItemRepository.findById(aliceWorkflow.getId()).orElseThrow().getStatus());
        assertEquals(ActionStatus.IN_PROGRESS, actionItemRepository.findById(bobWorkflow.getId()).orElseThrow().getStatus());

        // Summary exports contain strictly each user's own data
        String aliceSummary = mockMvc.perform(get("/summary/download").session(alice))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(aliceSummary.contains("Alice Literacy Foundation"));
        assertTrue(aliceSummary.contains("Alice private attendance issue"));
        assertFalse(aliceSummary.contains("Bob Learning Trust"));
        assertFalse(aliceSummary.contains("Bob private donor report issue"));

        String bobSummary = mockMvc.perform(get("/summary/download").session(bob))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(bobSummary.contains("Bob Learning Trust"));
        assertTrue(bobSummary.contains("Bob private donor report issue"));
        assertFalse(bobSummary.contains("Alice Literacy Foundation"));
        assertFalse(bobSummary.contains("Alice private attendance issue"));
    }

    @Test
    void reloadReopenAndLogoutAllRequireFreshLogin() throws Exception {
        // 1. Reopening '/' logs out an authenticated session
        MockHttpSession s1 = MockMvcTestHelper.signupAndLogin(mockMvc, "reload@ngo.org", "StrongPass123!");
        mockMvc.perform(get("/").session(s1))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(header().string("Clear-Site-Data", org.hamcrest.Matchers.containsString("cache")));
        assertTrue(s1.isInvalid());

        // 2. Chromium POST /login -> 302 /profile carrying Cache-Control: max-age=0 works once,
        //    then a subsequent browser reload (Cache-Control: max-age=0) logs out and redirects to /login
        MockHttpSession s2 = MockMvcTestHelper.login(mockMvc, "reload@ngo.org", "StrongPass123!");
        mockMvc.perform(get("/profile").session(s2)
                        .header("Cache-Control", "max-age=0")
                        .header("Sec-Fetch-Site", "same-origin"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/profile").session(s2).header("Cache-Control", "max-age=0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        assertTrue(s2.isInvalid());

        // 3. Hard reload (Pragma: no-cache) after landing on /profile logs out and redirects to /login
        MockHttpSession s3 = MockMvcTestHelper.login(mockMvc, "reload@ngo.org", "StrongPass123!");
        mockMvc.perform(get("/profile").session(s3)).andExpect(status().isOk());
        mockMvc.perform(get("/profile").session(s3).header("Pragma", "no-cache"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        assertTrue(s3.isInvalid());

        // 4. Direct tab/bookmark open (Sec-Fetch-Site: none) after landing logs out and redirects to /login
        MockHttpSession s4 = MockMvcTestHelper.login(mockMvc, "reload@ngo.org", "StrongPass123!");
        mockMvc.perform(get("/profile").session(s4)).andExpect(status().isOk());
        mockMvc.perform(get("/profile").session(s4).header("Sec-Fetch-Site", "none"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        assertTrue(s4.isInvalid());

        // 5. Navigating to /login invalidates any existing session
        MockHttpSession s5 = MockMvcTestHelper.login(mockMvc, "reload@ngo.org", "StrongPass123!");
        mockMvc.perform(get("/login").session(s5))
                .andExpect(status().isOk());
        assertTrue(s5.isInvalid());

        // 6. Logout clears session, cookies, cache/storage, and subsequent GET redirects to /login
        MockHttpSession s6 = MockMvcTestHelper.login(mockMvc, "reload@ngo.org", "StrongPass123!");
        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/profile", s6);
        mockMvc.perform(post("/logout").session(s6).param("_csrf", csrf))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(header().string("Clear-Site-Data", org.hamcrest.Matchers.containsString("storage")));
        assertTrue(s6.isInvalid());
    }

    @Test
    void migratesLegacyBackupDatabasePreservingExistingDataAndIsolatingNewAccount(@TempDir Path tempDir) throws Exception {
        Path backup = Path.of("d:\\ATLAS\\data\\atlas.mv.db.bak-20261229-144218");
        assertTrue(Files.exists(backup), "Backup H2 file must exist before migration test");

        Path tempDbFile = tempDir.resolve("atlas_migrated.mv.db");
        Files.copy(backup, tempDbFile);
        String dbUrl = "jdbc:h2:file:" + tempDir.resolve("atlas_migrated").toAbsolutePath();

        String[] args = {
                "--server.port=0",
                "--spring.main.web-application-type=none",
                "--spring.datasource.url=" + dbUrl,
                "--spring.jpa.hibernate.ddl-auto=update"
        };

        try (ConfigurableApplicationContext ctx = SpringApplication.run(AtlasApplication.class, args)) {
            UserRepository users = ctx.getBean(UserRepository.class);
            NgoProfileRepository profiles = ctx.getBean(NgoProfileRepository.class);
            AnswerRepository answers = ctx.getBean(AnswerRepository.class);
            ActionItemRepository actions = ctx.getBean(ActionItemRepository.class);
            AuthService auth = ctx.getBean(AuthService.class);
            ProfileService profileService = ctx.getBean(ProfileService.class);
            AssessmentService assessmentService = ctx.getBean(AssessmentService.class);
            ResultService resultService = ctx.getBean(ResultService.class);

            // Original data is preserved and owned by the original account
            assertEquals(1L, users.count());
            User legacyUser = users.findAll().get(0);
            Long legacyId = legacyUser.getId();
            assertEquals(1L, profiles.count());
            assertEquals(27L, answers.count());
            assertEquals(3L, actions.count());
            assertTrue(profiles.findByOwnerId(legacyId).isPresent());
            assertEquals(27, answers.findByOwnerId(legacyId).size());
            assertEquals(3, actions.findByOwnerId(legacyId).size());

            // A second user can sign up and write overlapping question_ids / areas with zero collision
            SignupForm sf = new SignupForm();
            sf.setEmail("second-user@ngo.org");
            sf.setPassword("SecondPass123!");
            sf.setConfirmPassword("SecondPass123!");
            Long secondId = auth.register(sf).getId();

            ProfileForm pf = new ProfileForm();
            pf.setName("Second NGO");
            pf.setSize("1-5 staff");
            pf.setLocation("Mysuru");
            pf.setSector("education");
            pf.setInternet(InternetQuality.GOOD);
            pf.setSmartphones(SmartphoneAccess.MOST);
            profileService.save(secondId, pf);

            ProblemForm prob = new ProblemForm();
            prob.setRootProblem("Second NGO problem");
            prob.setBranch("A");
            assessmentService.saveProblem(secondId, prob);

            FollowupOptionsForm opts = new FollowupOptionsForm();
            opts.setQ1Option("paper");
            opts.setQ2Option("found_late");
            assessmentService.saveFollowupOptions(secondId, "A", opts);

            FollowupAnswersForm ans = new FollowupAnswersForm();
            ans.setQ1Followup("Paper intake");
            ans.setQ2Followup("Weekly check");
            ans.setTriedBefore("Manual log");
            ans.setGoal3Months("Simple form");
            assessmentService.saveFollowupAnswers(secondId, "A", ans);

            for (int s = 1; s <= 5; s++) {
                RatingStepForm rf = new RatingStepForm();
                rf.setR1(3);
                rf.setR2(3);
                rf.setR3(3);
                assessmentService.saveRatingStep(secondId, s, rf);
            }
            resultService.calculateAndSyncActions(secondId);

            assertEquals(2L, users.count());
            assertEquals(2L, profiles.count());
            assertEquals(27, answers.findByOwnerId(legacyId).size());
            assertEquals(3, actions.findByOwnerId(legacyId).size());
            assertEquals(3, actions.findByOwnerId(secondId).size());
        }
    }

    private void completeUserFlow(MockHttpSession session,
                                  String ngoName,
                                  String rootProblem,
                                  String branch,
                                  String q1Opt,
                                  String q2Opt,
                                  int rating) throws Exception {
        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/profile", session);
        mockMvc.perform(post("/profile").session(session).param("_csrf", csrf)
                        .param("name", ngoName)
                        .param("size", "6-15 staff")
                        .param("location", "Pune")
                        .param("sector", "education")
                        .param("internet", "WEAK")
                        .param("smartphones", "FEW")
                        .param("direction", "next"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem", session);
        mockMvc.perform(post("/assessment/problem").session(session).param("_csrf", csrf)
                        .param("rootProblem", rootProblem)
                        .param("branch", branch))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/followup"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem/followup", session);
        mockMvc.perform(post("/assessment/problem/followup/options").session(session).param("_csrf", csrf)
                        .param("q1Option", q1Opt)
                        .param("q2Option", q2Opt))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/problem/followup"));

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem/followup", session);
        mockMvc.perform(post("/assessment/problem/followup").session(session).param("_csrf", csrf)
                        .param("q1Followup", "Follow-up 1 for " + ngoName)
                        .param("q2Followup", "Follow-up 2 for " + ngoName)
                        .param("triedBefore", "Tried Excel")
                        .param("goal3Months", "Goal for " + ngoName))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/assessment/step/1"));

        String r = String.valueOf(rating);
        for (int s = 1; s <= 5; s++) {
            csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/step/" + s, session);
            mockMvc.perform(post("/assessment/step/" + s).session(session).param("_csrf", csrf)
                            .param("r1", r).param("r2", r).param("r3", r))
                    .andExpect(status().is3xxRedirection());
        }
    }
}
