package org.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.ProblemForm;
import org.atlas.assessment.StepperModel;
import org.atlas.auth.AtlasUserPrincipal;
import org.atlas.auth.AuthService;
import org.atlas.auth.UserDetailsServiceImpl;
import org.atlas.profile.InternetQuality;
import org.atlas.profile.ProfileForm;
import org.atlas.profile.ProfileService;
import org.atlas.profile.SmartphoneAccess;
import org.atlas.result.ActionCardView;
import org.atlas.result.ActionPriority;
import org.atlas.result.ActionStatus;
import org.atlas.result.AreaScoreView;
import org.atlas.result.ResultService;
import org.atlas.result.ResultSummary;
import org.atlas.tracker.ActionItemSnapshot;
import org.atlas.tracker.TrackerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Verifies timeout configuration, bounded read retries, stale last-loaded fallback views
 * (HTTP 503 + "not current" + Retry), strict write failure behavior (no retry, no success,
 * no mock data), JSON error contracts, login outage separation, and logout snapshot clearing.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:atlas_fail;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class FailureTimeoutAndFallbackIntegrationTest {

    private static final Long OWNER_ID = 42L;

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;

    @Value("${spring.datasource.hikari.connection-timeout}")
    private long hikariConnectionTimeout;
    @Value("${spring.jpa.properties.jakarta.persistence.query.timeout}")
    private long jpaQueryTimeout;
    @Value("${spring.transaction.default-timeout}")
    private long txDefaultTimeout;

    @MockitoBean private AuthService authService;
    @MockitoBean private UserDetailsServiceImpl userDetailsService;
    @MockitoBean private ProfileService profileService;
    @MockitoBean private AssessmentService assessmentService;
    @MockitoBean private ResultService resultService;
    @MockitoBean private TrackerService trackerService;

    private String encodedPassword;

    @BeforeEach
    void setUpDefaults() {
        reset(authService, userDetailsService, profileService, assessmentService, resultService, trackerService);
        encodedPassword = passwordEncoder.encode("StrongPass123!");
        when(userDetailsService.loadUserByUsername("lead@ngo.org"))
                .thenAnswer(inv -> new AtlasUserPrincipal(
                        OWNER_ID,
                        "lead@ngo.org",
                        encodedPassword,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))
                ));
        when(assessmentService.buildStepper(eq(OWNER_ID), any())).thenReturn(
                new StepperModel(List.of(), 1, 8, 0, "Profile"));
        when(profileService.loadForm(OWNER_ID)).thenReturn(sampleProfile());
        when(resultService.findFirstIncompleteStep(OWNER_ID)).thenReturn(Optional.empty());
        when(resultService.calculateAndSyncActions(OWNER_ID)).thenReturn(sampleSummary());
        when(trackerService.loadTrackedActionSnapshots(OWNER_ID)).thenReturn(sampleTrackerItems());
    }

    @Test
    void timeoutPropertiesAreConfigured() {
        assertEquals(5000L, hikariConnectionTimeout);
        assertEquals(5000L, jpaQueryTimeout);
        assertEquals(10L, txDefaultTimeout);
    }

    @Test
    void transientReadFailureRetriesAndRecoversOnProfile() throws Exception {
        MockHttpSession session = MockMvcTestHelper.login(mockMvc, "lead@ngo.org", "StrongPass123!");
        when(profileService.loadForm(OWNER_ID))
                .thenThrow(new QueryTimeoutException("transient timeout"))
                .thenReturn(sampleProfile());

        String html = mockMvc.perform(get("/profile").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(html.contains("Udaan Learning Collective"));
        assertFalse(html.contains("may not be current"));
        verify(profileService, times(2)).loadForm(OWNER_ID);
    }

    @Test
    void failedReadShowsLastLoadedSnapshotWith503NotCurrentAndRetryAndClearsOnLogout() throws Exception {
        MockHttpSession session = MockMvcTestHelper.login(mockMvc, "lead@ngo.org", "StrongPass123!");

        mockMvc.perform(get("/profile").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/results").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/actions").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/tracker").session(session)).andExpect(status().isOk());

        when(profileService.loadForm(OWNER_ID)).thenThrow(new CannotGetJdbcConnectionException("db down"));
        when(resultService.findFirstIncompleteStep(OWNER_ID)).thenThrow(new CannotGetJdbcConnectionException("db down"));

        String staleProfile = mockMvc.perform(get("/profile").session(session))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        assertTrue(staleProfile.contains("Udaan Learning Collective"));
        assertTrue(staleProfile.contains("may not be current"));
        assertTrue(staleProfile.contains("Retry"));

        String staleResults = mockMvc.perform(get("/results").session(session))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        assertTrue(staleResults.contains("may not be current"));
        assertTrue(staleResults.contains("Retry"));

        String staleActions = mockMvc.perform(get("/actions").session(session))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        assertTrue(staleActions.contains("may not be current"));
        assertTrue(staleActions.contains("Write one standard process"));

        String staleTracker = mockMvc.perform(get("/tracker").session(session))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        assertTrue(staleTracker.contains("may not be current"));
        assertTrue(staleTracker.contains("Write one standard process"));

        String csrf = MockMvcTestHelper.extractCsrf(staleTracker);
        mockMvc.perform(post("/logout").session(session).param("_csrf", csrf))
                .andExpect(status().is3xxRedirection());

        MockHttpSession fresh = MockMvcTestHelper.login(mockMvc, "lead@ngo.org", "StrongPass123!");
        String errorHtml = mockMvc.perform(get("/profile").session(fresh))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        assertFalse(errorHtml.contains("Udaan Learning Collective"));
        assertTrue(errorHtml.contains("Database unavailable"));
        assertTrue(errorHtml.contains("Retry"));
    }

    @Test
    void failedWritesNeverRetryNeverShowSuccessAndReturn503() throws Exception {
        MockHttpSession signupSession = MockMvcTestHelper.newSession();
        String signupCsrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/signup", signupSession);
        when(authService.register(any())).thenThrow(new QueryTimeoutException("write timeout"));

        String signupErr = mockMvc.perform(post("/signup").session(signupSession).param("_csrf", signupCsrf)
                        .param("email", "secret@ngo.org")
                        .param("password", "SuperSecretPass123")
                        .param("confirmPassword", "SuperSecretPass123"))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        verify(authService, times(1)).register(any());
        assertTrue(signupErr.contains("Your changes were not saved"));
        assertFalse(signupErr.contains("secret@ngo.org"));
        assertFalse(signupErr.contains("SuperSecretPass123"));

        MockHttpSession session = MockMvcTestHelper.login(mockMvc, "lead@ngo.org", "StrongPass123!");
        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/profile", session);
        when(profileService.save(eq(OWNER_ID), any())).thenThrow(new CannotGetJdbcConnectionException("db down"));

        String profErr = mockMvc.perform(post("/profile").session(session).param("_csrf", csrf)
                        .param("name", "Udaan").param("size", "6-15 staff").param("location", "Wardha")
                        .param("sector", "education").param("internet", "WEAK").param("smartphones", "FEW"))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        verify(profileService, times(1)).save(eq(OWNER_ID), any());
        assertTrue(profErr.contains("Your changes were not saved"));
        assertFalse(profErr.contains("Profile saved"));

        when(assessmentService.loadProblemForm(OWNER_ID)).thenReturn(new ProblemForm());
        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/assessment/problem", session);
        doThrow(new QueryTimeoutException("write timeout")).when(assessmentService).saveProblem(eq(OWNER_ID), any());

        mockMvc.perform(post("/assessment/problem").session(session).param("_csrf", csrf)
                        .param("rootProblem", "Test problem").param("branch", "A"))
                .andExpect(status().isServiceUnavailable());
        verify(assessmentService, times(1)).saveProblem(eq(OWNER_ID), any());

        csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/tracker", session);
        when(trackerService.updateStatus(eq(OWNER_ID), any(), any(), any()))
                .thenThrow(new CannotGetJdbcConnectionException("db down"));
        String trackerErr = mockMvc.perform(post("/tracker").session(session).param("_csrf", csrf)
                        .param("area", "workflows").param("status", "COMPLETED"))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        verify(trackerService, times(1)).updateStatus(eq(OWNER_ID), any(), any(), any());
        assertTrue(trackerErr.contains("Your changes were not saved"));
        assertFalse(trackerErr.contains("Action status saved"));
    }

    @Test
    void jsonAcceptHeaderReceivesSafeStructuredErrorResponses() throws Exception {
        MockHttpSession session = MockMvcTestHelper.login(mockMvc, "lead@ngo.org", "StrongPass123!");
        when(profileService.loadForm(OWNER_ID)).thenThrow(new CannotGetJdbcConnectionException("JDBC secret stacktrace"));

        mockMvc.perform(get("/profile").session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Database unavailable"))
                .andExpect(jsonPath("$.errorRef").exists())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("JDBC"))));

        mockMvc.perform(get("/assessment/step/notanumber").session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/does-not-exist").session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        doThrow(new RuntimeException("sensitive internal detail")).when(profileService).loadForm(OWNER_ID);
        mockMvc.perform(get("/profile").session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("sensitive"))));
    }

    @Test
    void databaseOutageDuringLoginRedirectsToUnavailableAndLoginPageStillRenders() throws Exception {
        when(userDetailsService.loadUserByUsername("lead@ngo.org"))
                .thenThrow(new CannotGetJdbcConnectionException("db down"));

        MockHttpSession s = MockMvcTestHelper.newSession();
        String csrf = MockMvcTestHelper.fetchCsrf(mockMvc, "/login", s);
        mockMvc.perform(post("/login").session(s).param("_csrf", csrf)
                        .param("email", "lead@ngo.org").param("password", "StrongPass123!"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?unavailable"));

        String html = mockMvc.perform(get("/login?unavailable").session(s))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(html.contains("database is temporarily unavailable"));
        assertFalse(html.contains("Invalid email or password"));
    }

    private ProfileForm sampleProfile() {
        ProfileForm f = new ProfileForm();
        f.setName("Udaan Learning Collective");
        f.setSize("6-15 staff");
        f.setLocation("Wardha");
        f.setSector("education");
        f.setInternet(InternetQuality.WEAK);
        f.setSmartphones(SmartphoneAccess.FEW);
        f.setLanguages("Marathi, Hindi");
        return f;
    }

    private ResultSummary sampleSummary() {
        AreaScoreView score = new AreaScoreView(
                "workflows", "Workflows", 2.0, 25, false, true, "Stmt", 1, "Strongly disagree");
        ActionCardView card = new ActionCardView(
                "workflows", "Workflows", "Write one standard process", ActionPriority.HIGH,
                "Medium", ActionStatus.IN_PROGRESS, 25, false, true,
                "\"Stmt\" (1/5)", "Insight", "Weak internet", "Help");
        return new ResultSummary(List.of(score), List.of(card), "A. Enrolment and attendance", "workflows", false);
    }

    private List<ActionItemSnapshot> sampleTrackerItems() {
        return List.of(new ActionItemSnapshot(
                10L, "workflows", "Write one standard process", "Chosen branch",
                ActionPriority.HIGH, "Medium", ActionStatus.IN_PROGRESS));
    }
}
