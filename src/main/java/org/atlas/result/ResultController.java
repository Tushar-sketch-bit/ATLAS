package org.atlas.result;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.atlas.auth.CurrentUserService;
import org.atlas.common.ReadRetryHelper;
import org.atlas.common.SnapshotCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.TransactionException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@Tag(name = "Results & Actions", description = "Illustrative area scores and the 3 prioritized starting actions scoped to the signed-in account")
public class ResultController {

    private static final Logger log = LoggerFactory.getLogger(ResultController.class);

    private final ResultService resultService;
    private final CurrentUserService currentUserService;
    private final ReadRetryHelper readRetryHelper;
    private final SnapshotCache snapshotCache;

    public ResultController(ResultService resultService,
                            CurrentUserService currentUserService,
                            ReadRetryHelper readRetryHelper,
                            SnapshotCache snapshotCache) {
        this.resultService = resultService;
        this.currentUserService = currentUserService;
        this.readRetryHelper = readRetryHelper;
        this.snapshotCache = snapshotCache;
    }

    @Operation(summary = "Show illustrative area scores", description = "Gated until the problem tree and all 5 rating pages are complete for the signed-in user.")
    @ApiResponse(responseCode = "200", description = "Results HTML page")
    @ApiResponse(responseCode = "302", description = "Redirect to first incomplete assessment step")
    @ApiResponse(responseCode = "503", description = "Database unavailable (shows last loaded snapshot if available in session)")
    @GetMapping("/results")
    public String showResults(Model model,
                              RedirectAttributes redirectAttributes,
                              HttpServletRequest request,
                              HttpServletResponse response) {
        return loadResultView(
                "result/results",
                "/results",
                "Please complete all assessment steps before viewing your results.",
                model,
                redirectAttributes,
                request,
                response
        );
    }

    @Operation(summary = "Show 3 prioritized action cards", description = "Gated until the assessment is complete for the signed-in user.")
    @ApiResponse(responseCode = "200", description = "Actions HTML page")
    @ApiResponse(responseCode = "302", description = "Redirect to first incomplete assessment step")
    @ApiResponse(responseCode = "503", description = "Database unavailable (shows last loaded snapshot if available in session)")
    @GetMapping("/actions")
    public String showActions(Model model,
                              RedirectAttributes redirectAttributes,
                              HttpServletRequest request,
                              HttpServletResponse response) {
        return loadResultView(
                "result/actions",
                "/actions",
                "Please complete all assessment steps before viewing your starting actions.",
                model,
                redirectAttributes,
                request,
                response
        );
    }

    private String loadResultView(String viewName,
                                  String path,
                                  String incompletePrompt,
                                  Model model,
                                  RedirectAttributes redirectAttributes,
                                  HttpServletRequest request,
                                  HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        try {
            Optional<String> incomplete = readRetryHelper.execute(
                    "result.findFirstIncompleteStep", () -> resultService.findFirstIncompleteStep(ownerId));
            if (incomplete.isPresent()) {
                redirectAttributes.addFlashAttribute("incompleteMessage", incompletePrompt);
                return "redirect:" + incomplete.get();
            }

            ResultSummary summary = resultService.calculateAndSyncActions(ownerId);
            snapshotCache.saveResults(request, ownerId, summary);
            model.addAttribute("summary", summary);
            return viewName;
        } catch (DataAccessException | PersistenceException | TransactionException ex) {
            Optional<ResultSummary> lastLoaded = snapshotCache.loadResults(request, ownerId);
            if (lastLoaded.isPresent()) {
                log.warn("Serving stale result snapshot on {} after database failure ({})",
                        path, ex.getClass().getSimpleName());
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                model.addAttribute("summary", lastLoaded.get());
                model.addAttribute("staleData", true);
                model.addAttribute("staleMessage",
                        "Could not refresh your results from the database. Showing the last loaded data, which may not be current.");
                model.addAttribute("retryUrl", path);
                return viewName;
            }
            throw ex;
        }
    }
}
