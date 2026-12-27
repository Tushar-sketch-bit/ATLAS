package org.atlas.assessment;

import java.util.List;
import java.util.Map;

/**
 * POJO mapping for src/main/resources/content/education.json.
 * Keeps all questions, branches, and action rules outside Java code.
 */
public class EducationContent {

    private String sector;
    private List<ScaleOption> scale;
    private List<String> tieOrder;
    private String rootQuestion;
    private List<TextPrompt> unsureQuestions;
    private EndingQuestions endingQuestions;
    private List<Branch> branches;
    private List<RatingStep> ratingSteps;
    private Map<String, ActionRule> actions;

    public String getSector() {
        return sector;
    }

    public void setSector(String sector) {
        this.sector = sector;
    }

    public List<ScaleOption> getScale() {
        return scale;
    }

    public void setScale(List<ScaleOption> scale) {
        this.scale = scale;
    }

    public List<String> getTieOrder() {
        return tieOrder;
    }

    public void setTieOrder(List<String> tieOrder) {
        this.tieOrder = tieOrder;
    }

    public String getRootQuestion() {
        return rootQuestion;
    }

    public void setRootQuestion(String rootQuestion) {
        this.rootQuestion = rootQuestion;
    }

    public List<TextPrompt> getUnsureQuestions() {
        return unsureQuestions;
    }

    public void setUnsureQuestions(List<TextPrompt> unsureQuestions) {
        this.unsureQuestions = unsureQuestions;
    }

    public EndingQuestions getEndingQuestions() {
        return endingQuestions;
    }

    public void setEndingQuestions(EndingQuestions endingQuestions) {
        this.endingQuestions = endingQuestions;
    }

    public List<Branch> getBranches() {
        return branches;
    }

    public void setBranches(List<Branch> branches) {
        this.branches = branches;
    }

    public List<RatingStep> getRatingSteps() {
        return ratingSteps;
    }

    public void setRatingSteps(List<RatingStep> ratingSteps) {
        this.ratingSteps = ratingSteps;
    }

    public Map<String, ActionRule> getActions() {
        return actions;
    }

    public void setActions(Map<String, ActionRule> actions) {
        this.actions = actions;
    }

    public static class ScaleOption {
        private int value;
        private String label;
        private String shortLabel;

        public int getValue() {
            return value;
        }

        public void setValue(int value) {
            this.value = value;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getShortLabel() {
            return shortLabel;
        }

        public void setShortLabel(String shortLabel) {
            this.shortLabel = shortLabel;
        }
    }

    public static class TextPrompt {
        private String id;
        private String prompt;
        private String placeholder;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getPrompt() {
            return prompt;
        }

        public void setPrompt(String prompt) {
            this.prompt = prompt;
        }

        public String getPlaceholder() {
            return placeholder;
        }

        public void setPlaceholder(String placeholder) {
            this.placeholder = placeholder;
        }
    }

    public static class EndingQuestions {
        private TextPrompt triedBefore;
        private TextPrompt goal3Months;

        public TextPrompt getTriedBefore() {
            return triedBefore;
        }

        public void setTriedBefore(TextPrompt triedBefore) {
            this.triedBefore = triedBefore;
        }

        public TextPrompt getGoal3Months() {
            return goal3Months;
        }

        public void setGoal3Months(TextPrompt goal3Months) {
            this.goal3Months = goal3Months;
        }
    }

    public static class Branch {
        private String code;
        private String label;
        private String description;
        private String area;
        private BranchQuestion q1;
        private BranchQuestion q2;

        public String getCode() {
            return code;
        }

        public void setCode(String code) {
            this.code = code;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public String getArea() {
            return area;
        }

        public void setArea(String area) {
            this.area = area;
        }

        public BranchQuestion getQ1() {
            return q1;
        }

        public void setQ1(BranchQuestion q1) {
            this.q1 = q1;
        }

        public BranchQuestion getQ2() {
            return q2;
        }

        public void setQ2(BranchQuestion q2) {
            this.q2 = q2;
        }
    }

    public static class BranchQuestion {
        private String prompt;
        private List<BranchOption> options;

        public String getPrompt() {
            return prompt;
        }

        public void setPrompt(String prompt) {
            this.prompt = prompt;
        }

        public List<BranchOption> getOptions() {
            return options;
        }

        public void setOptions(List<BranchOption> options) {
            this.options = options;
        }
    }

    public static class BranchOption {
        private String value;
        private String label;
        private String followUp;

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getFollowUp() {
            return followUp;
        }

        public void setFollowUp(String followUp) {
            this.followUp = followUp;
        }
    }

    public static class RatingStep {
        private int step;
        private String area;
        private String title;
        private String subtitle;
        private List<RatingQuestion> questions;

        public int getStep() {
            return step;
        }

        public void setStep(int step) {
            this.step = step;
        }

        public String getArea() {
            return area;
        }

        public void setArea(String area) {
            this.area = area;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public String getSubtitle() {
            return subtitle;
        }

        public void setSubtitle(String subtitle) {
            this.subtitle = subtitle;
        }

        public List<RatingQuestion> getQuestions() {
            return questions;
        }

        public void setQuestions(List<RatingQuestion> questions) {
            this.questions = questions;
        }
    }

    public static class RatingQuestion {
        private String id;
        private String text;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getText() {
            return text;
        }

        public void setText(String text) {
            this.text = text;
        }
    }

    public static class ActionRule {
        private String area;
        private String label;
        private String title;
        private String effort;
        private String weakInternetAdjustment;
        private String unknownInsight;
        private String howWeHelp;

        public String getArea() {
            return area;
        }

        public void setArea(String area) {
            this.area = area;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public String getEffort() {
            return effort;
        }

        public void setEffort(String effort) {
            this.effort = effort;
        }

        public String getWeakInternetAdjustment() {
            return weakInternetAdjustment;
        }

        public void setWeakInternetAdjustment(String weakInternetAdjustment) {
            this.weakInternetAdjustment = weakInternetAdjustment;
        }

        public String getUnknownInsight() {
            return unknownInsight;
        }

        public void setUnknownInsight(String unknownInsight) {
            this.unknownInsight = unknownInsight;
        }

        public String getHowWeHelp() {
            return howWeHelp;
        }

        public void setHowWeHelp(String howWeHelp) {
            this.howWeHelp = howWeHelp;
        }
    }
}
