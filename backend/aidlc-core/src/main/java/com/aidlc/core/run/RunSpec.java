package com.aidlc.core.run;

import java.util.List;
import java.util.Map;

/**
 * Everything the Factory CLI needs for one agent run. The Workflow Manager writes it to
 * a JSON file and starts {@code factory-cli run --spec <file>}. Secrets are NOT in here:
 * they travel as environment variables (BYOM_API_KEY, JIRA_*, GITLAB_TOKEN).
 */
public record RunSpec(
        String runId,
        String workflowKey,
        String title,
        String phase,
        String agent,
        String harness,
        String persona,
        String prompt,
        List<String> feedback,
        String packDir,
        String inputsDir,
        String outDir,
        String workspaceRoot,
        String deploymentsDir,
        boolean keepWorkspace,
        ModelSpec model,
        Map<String, String> commands,
        List<RepoRef> repos,
        String branch,
        String baseBranch,
        Map<String, Object> state,
        JiraSpec jira,
        String gitlabBaseUrl,
        Map<String, String> harnessModels) {

    /** OpenAI-compatible endpoint chosen in "Bring your own model". */
    public record ModelSpec(String baseUrl, String model) {
        public boolean configured() {
            return baseUrl != null && !baseUrl.isBlank() && model != null && !model.isBlank();
        }
    }

    public record RepoRef(String name, String url, String defaultBranch) {
    }

    public record JiraSpec(String baseUrl, String authType, String email) {
        public boolean configured() {
            return baseUrl != null && !baseUrl.isBlank();
        }
    }

    /** Model the harness should use when no BYOM endpoint applies (e.g. opencode/big-pickle, sonnet). */
    public String harnessModel(String harnessId) {
        if (harnessModels == null) {
            return null;
        }
        String value = harnessModels.get(harnessId);
        return value == null || value.isBlank() ? null : value.trim();
    }

    public String command(String harnessId, String fallback) {
        if (commands == null) {
            return fallback;
        }
        String value = commands.get(harnessId);
        return value == null || value.isBlank() ? fallback : value;
    }
}
