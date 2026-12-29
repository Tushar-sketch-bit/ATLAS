package org.atlas.tracker;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.atlas.auth.CurrentUserService;
import org.atlas.common.ReadRetryHelper;
import org.atlas.common.SnapshotCache;
import org.atlas.result.ActionStatus;
import org.atlas.result.ResultService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.TransactionException;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@Tag(name = "Tracker & Summary", description = "Action status tracker and plain-text summary download scoped to the signed-in account")
public class TrackerController {

    private static final Logger log = LoggerFactory.getLogger(TrackerController.class);

    private final TrackerService trackerService;
    private final ResultService resultService;
    private final CurrentUserService currentUserService;
    private final ReadRetryHelper readRetryHelper;
    private final SnapshotCache snapshotCache;

    public TrackerController(TrackerService trackerService,
                             ResultService resultService,
                             CurrentUserService currentUserService,
                             ReadRetryHelper readRetryHelper,
                             SnapshotCache snapshotCache) {
        this.trackerService = trackerService;
        this.resultService = resultService;
        this.currentUserService = currentUserService;
        this.readRetryHelper = readRetryHelper;
        this.snapshotCache = snapshotCache;
    }

    @Operation(summary = "Show action tracker", description = "Displays the signed-in user's 3 prioritized actions with a status dropdown and Save button per action.")
    @ApiResponse(responseCode = "200", description = "Tracker HTML page")
    @ApiResponse(responseCode = "302", description = "Redirect to first incomplete assessment step")
    @ApiResponse(responseCode = "503", description = "Database unavailable (shows last loaded snapshot if available in session)")
    @GetMapping("/tracker")
    public String showTracker(Model model,
                              RedirectAttributes redirectAttributes,
                              HttpServletRequest request,
                              HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        try {
            Optional<String> incomplete = readRetryHelper.execute(
                    "tracker.findFirstIncompleteStep", () -> resultService.findFirstIncompleteStep(ownerId));
            if (incomplete.isPresent()) {
                redirectAttributes.addFlashAttribute("incompleteMessage",
                        "Please complete all assessment steps before using the tracker.");
                return "redirect:" + incomplete.get();
            }

            List<ActionItemSnapshot> actions = trackerService.loadTrackedActionSnapshots(ownerId);
            snapshotCache.saveTracker(request, ownerId, actions);
            model.addAttribute("actions", actions);
            model.addAttribute("statuses", ActionStatus.values());
            return "tracker/tracker";
        } catch (DataAccessException | PersistenceException | TransactionException ex) {
            Optional<List<ActionItemSnapshot>> lastLoaded = snapshotCache.loadTracker(request, ownerId);
            if (lastLoaded.isPresent()) {
                log.warn("Serving stale tracker snapshot after database failure ({})", ex.getClass().getSimpleName());
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                model.addAttribute("actions", lastLoaded.get());
                model.addAttribute("statuses", ActionStatus.values());
                model.addAttribute("staleData", true);
                model.addAttribute("staleMessage",
                        "Could not refresh your action tracker from the database. Showing the last loaded data, which may not be current.");
                model.addAttribute("retryUrl", "/tracker");
                return "tracker/tracker";
            }
            throw ex;
        }
    }

    @Operation(summary = "Update one action status", description = "Persists NOT_STARTED, IN_PROGRESS, or COMPLETED for an action owned by the signed-in user.")
    @ApiResponse(responseCode = "302", description = "Redirect to /tracker?saved")
    @ApiResponse(responseCode = "400", description = "Invalid action area or status")
    @ApiResponse(responseCode = "403", description = "Action belongs to a different account")
    @PostMapping("/tracker")
    public String updateStatus(@Valid @ModelAttribute TrackerStatusForm form,
                               BindingResult bindingResult,
                               Model model,
                               RedirectAttributes redirectAttributes,
                               HttpServletResponse response) {
        Long ownerId = currentUserService.requireCurrentUserId();
        Optional<String> incomplete = readRetryHelper.execute(
                "tracker.findFirstIncompleteStep", () -> resultService.findFirstIncompleteStep(ownerId));
        if (incomplete.isPresent()) {
            redirectAttributes.addFlashAttribute("incompleteMessage",
                    "Please complete all assessment steps before using the tracker.");
            return "redirect:" + incomplete.get();
        }

        if (bindingResult.hasErrors()) {
            return renderBadRequest(ownerId, model, response, "Please choose a valid action and status.");
        }

        try {
            trackerService.updateStatus(ownerId, form.getActionId(), form.getArea(), form.getStatus());
        } catch (IllegalArgumentException ex) {
            log.warn("Tracker update rejected for invalid action area.");
            return renderBadRequest(ownerId, model, response, "That action is not in your current starting plan.");
        }

        redirectAttributes.addAttribute("saved", form.getArea().trim());
        return "redirect:/tracker";
    }

    @Operation(summary = "Download plain-text summary", description = "Returns atlas-summary.txt containing only the signed-in user's profile, diagnosis, scores, actions, statuses, and needsDiscussion.")
    @ApiResponse(responseCode = "200", description = "Plain-text summary file")
    @ApiResponse(responseCode = "302", description = "Redirect to first incomplete assessment step")
    @GetMapping(value = "/summary/download", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<byte[]> downloadSummary() {
        Long ownerId = currentUserService.requireCurrentUserId();
        Optional<String> incomplete = readRetryHelper.execute(
                "summary.findFirstIncompleteStep", () -> resultService.findFirstIncompleteStep(ownerId));
        if (incomplete.isPresent()) {
            return ResponseEntity.status(302)
                    .header(HttpHeaders.LOCATION, incomplete.get())
                    .build();
        }

        byte[] content = trackerService.buildPlainTextSummary(ownerId).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"atlas-summary.txt\"")
                .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
                .body(content);
    }

    private String renderBadRequest(Long ownerId, Model model, HttpServletResponse response, String message) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        model.addAttribute("actions", trackerService.loadTrackedActionSnapshots(ownerId));
        model.addAttribute("statuses", ActionStatus.values());
        model.addAttribute("errorMessage", message);
        return "tracker/tracker";
    }
}
