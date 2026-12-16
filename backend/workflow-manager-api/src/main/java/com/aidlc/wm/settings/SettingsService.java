package com.aidlc.wm.settings;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.wm.config.AppPaths;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Reads and writes data/settings.json. Secrets are write-only through the API: the GET shape
 * says only whether each one is set.
 */
@Service
public class SettingsService {

    private final Path file;
    private final AppPaths paths;
    private Settings settings;

    public SettingsService(AppPaths paths) throws Exception {
        this.paths = paths;
        this.file = paths.dataDir().resolve("settings.json");
        this.settings = Files.exists(file) ? Json.MAPPER.readValue(file.toFile(), Settings.class) : new Settings();
        if (!java.util.Set.of("opencode", "cursor", "claude").contains(this.settings.harness.defaultHarness)) {
            this.settings.harness.defaultHarness = "opencode"; // e.g. "simulator", which is no longer offered
        }
    }

    public synchronized Settings get() {
        return settings;
    }

    public String workspaceRoot() {
        String root = settings.workspace.root;
        return root == null || root.isBlank() ? paths.defaultWorkspaceRoot().toString() : root;
    }

    public synchronized ObjectNode view() {
        ObjectNode root = Json.MAPPER.createObjectNode();
        ObjectNode byom = root.putObject("byom");
        byom.put("baseUrl", settings.byom.baseUrl);
        byom.put("model", settings.byom.model);
        byom.put("apiKeySet", notBlank(settings.byom.apiKey));
        ObjectNode jira = root.putObject("jira");
        jira.put("baseUrl", settings.jira.baseUrl);
        jira.put("authType", settings.jira.authType);
        jira.put("email", settings.jira.email);
        jira.put("tokenSet", notBlank(settings.jira.token));
        ObjectNode gitlab = root.putObject("gitlab");
        gitlab.put("baseUrl", settings.gitlab.baseUrl);
        gitlab.put("tokenSet", notBlank(settings.gitlab.token));
        ObjectNode harness = root.putObject("harness");
        harness.put("default", settings.harness.defaultHarness);
        harness.put("opencodeCommand", settings.harness.opencodeCommand);
        harness.put("cursorCommand", settings.harness.cursorCommand);
        harness.put("claudeCommand", settings.harness.claudeCommand);
        harness.put("opencodeModel", settings.harness.opencodeModel);
        harness.put("cursorModel", settings.harness.cursorModel);
        harness.put("claudeModel", settings.harness.claudeModel);
        ObjectNode workspace = root.putObject("workspace");
        workspace.put("root", workspaceRoot());
        workspace.put("keepWorkspace", settings.workspace.keepWorkspace);
        return root;
    }

    /** Apply the PUT body. Missing or empty secrets keep the stored value. */
    public synchronized ObjectNode update(JsonNode body) {
        JsonNode b = body.path("byom");
        settings.byom.baseUrl = text(b, "baseUrl", settings.byom.baseUrl).replaceAll("/+$", "");
        settings.byom.model = text(b, "model", settings.byom.model);
        settings.byom.apiKey = secret(b, "apiKey", settings.byom.apiKey);
        JsonNode j = body.path("jira");
        settings.jira.baseUrl = text(j, "baseUrl", settings.jira.baseUrl).replaceAll("/+$", "");
        settings.jira.authType = text(j, "authType", settings.jira.authType);
        settings.jira.email = text(j, "email", settings.jira.email);
        settings.jira.token = secret(j, "token", settings.jira.token);
        JsonNode g = body.path("gitlab");
        settings.gitlab.baseUrl = text(g, "baseUrl", settings.gitlab.baseUrl).replaceAll("/+$", "");
        settings.gitlab.token = secret(g, "token", settings.gitlab.token);
        JsonNode h = body.path("harness");
        settings.harness.defaultHarness = text(h, "default", settings.harness.defaultHarness);
        settings.harness.opencodeCommand = text(h, "opencodeCommand", settings.harness.opencodeCommand);
        settings.harness.cursorCommand = text(h, "cursorCommand", settings.harness.cursorCommand);
        settings.harness.claudeCommand = text(h, "claudeCommand", settings.harness.claudeCommand);
        settings.harness.opencodeModel = text(h, "opencodeModel", settings.harness.opencodeModel);
        settings.harness.cursorModel = text(h, "cursorModel", settings.harness.cursorModel);
        settings.harness.claudeModel = text(h, "claudeModel", settings.harness.claudeModel);
        JsonNode w = body.path("workspace");
        settings.workspace.root = text(w, "root", settings.workspace.root);
        if (w.has("keepWorkspace")) {
            settings.workspace.keepWorkspace = w.path("keepWorkspace").asBoolean(false);
        }
        FileUtil.write(file, Json.pretty(settings));
        return view();
    }

    /** Secrets for the Factory CLI process environment. Never written to a spec or a workspace. */
    public synchronized Map<String, String> secretEnv() {
        Map<String, String> env = new java.util.LinkedHashMap<>();
        env.put("BYOM_API_KEY", notBlank(settings.byom.apiKey) ? settings.byom.apiKey : "not-needed");
        if (notBlank(settings.jira.baseUrl)) {
            env.put("JIRA_URL", settings.jira.baseUrl);
            if ("server".equals(settings.jira.authType)) {
                env.put("JIRA_PERSONAL_TOKEN", settings.jira.token);
            } else {
                env.put("JIRA_USERNAME", settings.jira.email);
                env.put("JIRA_API_TOKEN", settings.jira.token);
            }
        }
        if (notBlank(settings.gitlab.token)) {
            env.put("GITLAB_TOKEN", settings.gitlab.token);
        }
        return env;
    }

    private static String text(JsonNode node, String field, String fallback) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? (fallback == null ? "" : fallback) : v.asText().trim();
    }

    private static String secret(JsonNode node, String field, String stored) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() || v.asText().isBlank() ? stored : v.asText().trim();
    }

    static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
