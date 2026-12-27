package org.atlas.result;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@Tag(name = "Results & Actions", description = "Illustrative area scores and the 3 prioritized starting actions (requires completed assessment)")
public class ResultController {

    private final ResultService resultService;

    public ResultController(ResultService resultService) {
        this.resultService = resultService;
    }

    @Operation(summary = "Show illustrative area scores", description = "Gated until the problem tree and all 5 rating pages are complete. Syncs the 3 ActionItem rows while preserving existing statuses.")
    @ApiResponse(responseCode = "200", description = "Results HTML page")
    @ApiResponse(responseCode = "302", description = "Redirect to first incomplete assessment step")
    @GetMapping("/results")
    public String showResults(Model model, RedirectAttributes redirectAttributes) {
        Optional<String> incomplete = resultService.findFirstIncompleteStep();
        if (incomplete.isPresent()) {
            redirectAttributes.addFlashAttribute("incompleteMessage",
                    "Please complete all assessment steps before viewing your results.");
            return "redirect:" + incomplete.get();
        }

        ResultSummary summary = resultService.calculateAndSyncActions();
        model.addAttribute("summary", summary);
        return "result/results";
    }

    @Operation(summary = "Show 3 prioritized action cards", description = "Gated until the assessment is complete. Displays High, Medium, and Low actions with 4 context blocks each.")
    @ApiResponse(responseCode = "200", description = "Actions HTML page")
    @ApiResponse(responseCode = "302", description = "Redirect to first incomplete assessment step")
    @GetMapping("/actions")
    public String showActions(Model model, RedirectAttributes redirectAttributes) {
        Optional<String> incomplete = resultService.findFirstIncompleteStep();
        if (incomplete.isPresent()) {
            redirectAttributes.addFlashAttribute("incompleteMessage",
                    "Please complete all assessment steps before viewing your starting actions.");
            return "redirect:" + incomplete.get();
        }

        ResultSummary summary = resultService.calculateAndSyncActions();
        model.addAttribute("summary", summary);
        return "result/actions";
    }
}
