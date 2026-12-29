package org.atlas.tracker;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.atlas.assessment.AssessmentService;
import org.atlas.assessment.ContentService;
import org.atlas.assessment.EducationContent;
import org.atlas.profile.NgoProfile;
import org.atlas.profile.ProfileService;
import org.atlas.result.ActionItem;
import org.atlas.result.ActionItemRepository;
import org.atlas.result.ActionStatus;
import org.atlas.result.AreaScoreView;
import org.atlas.result.ResultService;
import org.atlas.result.ResultSummary;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages action status tracking and plain-text summary generation,
 * strictly isolated per owner account.
 */
@Service
public class TrackerService {

    private final ActionItemRepository actionItemRepository;
    private final ResultService resultService;
    private final ProfileService profileService;
    private final AssessmentService assessmentService;
    private final ContentService contentService;

    public TrackerService(ActionItemRepository actionItemRepository,
                          ResultService resultService,
                          ProfileService profileService,
                          AssessmentService assessmentService,
                          ContentService contentService) {
        this.actionItemRepository = actionItemRepository;
        this.resultService = resultService;
        this.profileService = profileService;
        this.assessmentService = assessmentService;
        this.contentService = contentService;
    }

    public List<ActionItemSnapshot> loadTrackedActionSnapshots(Long ownerId) {
        return loadTrackedActions(ownerId).stream()
                .map(ActionItemSnapshot::fromEntity)
                .toList();
    }

    @Transactional
    public List<ActionItem> loadTrackedActions(Long ownerId) {
        resultService.calculateAndSyncActions(ownerId);
        return actionItemRepository.findByOwnerId(ownerId).stream()
                .sorted(Comparator.comparingInt(item -> item.getPriority().ordinal()))
                .toList();
    }

    /**
     * Syncs actions for the owner first. If an actionId is supplied by the form, verifies
     * ownership strictly before allowing any update (rejecting tampered cross-user IDs).
     */
    @Transactional
    public ActionItem updateStatus(Long ownerId, Long actionId, String area, ActionStatus status) {
        if (ownerId == null || area == null || area.isBlank() || status == null) {
            throw new IllegalArgumentException("Owner, area, and status are required.");
        }
        String normalizedArea = area.trim();

        if (actionId != null) {
            ActionItem owned = actionItemRepository.findByIdAndOwnerId(actionId, ownerId)
                    .orElseThrow(() -> new AccessDeniedException("You do not have permission to update this action."));
            if (!owned.getArea().equals(normalizedArea)) {
                throw new IllegalArgumentException("Action identifier does not match the specified area.");
            }
        }

        resultService.calculateAndSyncActions(ownerId);
        ActionItem item = actionItemRepository.findByOwnerIdAndArea(ownerId, normalizedArea)
                .orElseThrow(() -> new IllegalArgumentException("Action not found for area: " + normalizedArea));
        item.setStatus(status);
        ActionItem saved = actionItemRepository.save(item);
        actionItemRepository.flush();
        return saved;
    }

    @Transactional
    public String buildPlainTextSummary(Long ownerId) {
        ResultSummary summary = resultService.calculateAndSyncActions(ownerId);
        List<ActionItem> items = actionItemRepository.findByOwnerId(ownerId).stream()
                .sorted(Comparator.comparingInt(item -> item.getPriority().ordinal()))
                .toList();
        NgoProfile profile = profileService.findProfile(ownerId).orElse(null);

        StringBuilder out = new StringBuilder();
        out.append("ATLAS — DIGITAL READINESS SUMMARY\n");
        out.append("Note: All scores and guidance are illustrative, not validated.\n");
        out.append("================================================================\n\n");

        // 1. NGO Profile
        out.append("1. NGO PROFILE\n");
        out.append("----------------------------------------------------------------\n");
        if (profile == null) {
            out.append("No profile saved.\n");
        } else {
            appendLine(out, "Name", profile.getName());
            appendLine(out, "Size", profile.getSize());
            appendLine(out, "Location", profile.getLocation());
            appendLine(out, "Sector", profile.getSector());
            appendLine(out, "Focus areas", valueOrDash(profile.getFocusAreas()));
            appendLine(out, "Languages", valueOrDash(profile.getLanguages()));
            appendLine(out, "Internet", profile.getInternet() != null ? profile.getInternet().getLabel() : "-");
            appendLine(out, "Smartphones", profile.getSmartphones() != null ? profile.getSmartphones().getLabel() : "-");
            appendLine(out, "Tech support", valueOrDash(profile.getTechSupport()));
            appendLine(out, "Donor reports", valueOrDash(profile.getDonorReports()));
        }
        out.append("\n");

        // 2. Problem tree & follow-ups
        out.append("2. PROBLEM TREE & FOLLOW-UPS\n");
        out.append("----------------------------------------------------------------\n");
        appendLine(out, "Problem statement", assessmentService.getText(ownerId, AssessmentService.Q_ROOT_PROBLEM).orElse("-"));
        appendLine(out, "Selected branch", summary.getSelectedBranchLabel());
        appendLine(out, "needsDiscussion", String.valueOf(summary.isNeedsDiscussion()));

        Optional<String> unsureStopped = assessmentService.getText(ownerId, AssessmentService.Q_UNSURE_STOPPED);
        if (unsureStopped.isPresent()) {
            appendLine(out, "Last week (where work stopped)", unsureStopped.get());
            appendLine(out, "Where info is kept", assessmentService.getText(ownerId, AssessmentService.Q_UNSURE_WHERE).orElse("-"));
            appendLine(out, "Who changes it", assessmentService.getText(ownerId, AssessmentService.Q_UNSURE_WHO).orElse("-"));
        }

        String branchCode = assessmentService.getSelectedBranchCode(ownerId);
        Optional<EducationContent.Branch> branchOpt = contentService.findBranch(branchCode);
        if (branchOpt.isPresent()) {
            EducationContent.Branch branch = branchOpt.get();
            String q1Raw = assessmentService.getText(ownerId, AssessmentService.q1OptionKey(branchCode)).orElse("-");
            String q1Label = contentService.findOption(branch.getQ1(), q1Raw)
                    .map(EducationContent.BranchOption::getLabel)
                    .orElse(q1Raw);
            String q1Ans = assessmentService.getText(ownerId, AssessmentService.q1FollowupKey(branchCode)).orElse("-");
            String q2Raw = assessmentService.getText(ownerId, AssessmentService.q2OptionKey(branchCode)).orElse("-");
            String q2Label = contentService.findOption(branch.getQ2(), q2Raw)
                    .map(EducationContent.BranchOption::getLabel)
                    .orElse(q2Raw);
            String q2Ans = assessmentService.getText(ownerId, AssessmentService.q2FollowupKey(branchCode)).orElse("-");
            appendLine(out, branch.getQ1().getPrompt() + " [" + q1Label + "]", q1Ans);
            appendLine(out, branch.getQ2().getPrompt() + " [" + q2Label + "]", q2Ans);
        }

        appendLine(out, "What you tried before", assessmentService.getText(ownerId, AssessmentService.Q_TRIED_BEFORE).orElse("-"));
        appendLine(out, "Wanted result in 3 months", assessmentService.getText(ownerId, AssessmentService.Q_GOAL_3MONTHS).orElse("-"));
        out.append("\n");

        // 3. Area scores
        out.append("3. AREA SCORES (Illustrative, not validated)\n");
        out.append("----------------------------------------------------------------\n");
        for (AreaScoreView score : summary.getScores()) {
            out.append(String.format("- %s: %d/100 (%s)%s%n",
                    score.getLabel(),
                    score.getScore(),
                    score.getStatusLabel(),
                    score.isPriorityBranch() ? " [Chosen branch]" : ""));
        }
        out.append("\n");

        // 4. Three prioritized actions & statuses
        out.append("4. THREE PRIORITIZED ACTIONS\n");
        out.append("----------------------------------------------------------------\n");
        int index = 1;
        for (ActionItem item : items) {
            out.append(String.format("%d. [%s] %s (%s)%n",
                    index++,
                    item.getPriority().getLabel(),
                    item.getTitle(),
                    item.getArea()));
            out.append("   Effort: ").append(item.getEffort())
                    .append(" | Status: ").append(item.getStatus().getLabel()).append("\n");
            out.append("   Why: ").append(item.getReason()).append("\n\n");
        }

        return out.toString();
    }

    private void appendLine(StringBuilder out, String label, String value) {
        out.append(label).append(": ").append(value).append("\n");
    }

    private String valueOrDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
