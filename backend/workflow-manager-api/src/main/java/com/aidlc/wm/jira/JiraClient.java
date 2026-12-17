package com.aidlc.wm.jira;

import com.aidlc.core.Json;
import com.aidlc.wm.api.ApiException;
import com.aidlc.wm.settings.Settings;
import com.aidlc.wm.settings.SettingsService;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Jira REST v2: read the story, post progress comments. Jira Cloud uses email + API token (basic),
 * Jira Server/Data Center uses a personal access token (bearer).
 */
@Component
public class JiraClient {

    private static final Logger log = LoggerFactory.getLogger(JiraClient.class);
    private static final Pattern KEY = Pattern.compile("[A-Z][A-Z0-9_]+-\\d+");

    private final SettingsService settings;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public JiraClient(SettingsService settings) {
        this.settings = settings;
    }

    public boolean configured() {
        return settings.get().jira.configured();
    }

    public static boolean validKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    public String browseUrl(String key) {
        String base = settings.get().jira.baseUrl;
        return base == null || base.isBlank() ? null : base + "/browse/" + key;
    }

    public Map<String, Object> issue(String key) {
        if (!configured()) {
            throw ApiException.badRequest("Jira is not configured. Add it in Settings, or create the workflow in demo mode.");
        }
        if (!validKey(key)) {
            throw ApiException.badRequest("Not a Jira key: " + key);
        }
        HttpResponse<String> response = send(request("/rest/api/2/issue/" + key + "?fields="
                + URLEncoder.encode("summary,description,status,issuetype", StandardCharsets.UTF_8)).GET().build());
        if (response.statusCode() == 404) {
            throw ApiException.notFound("Jira issue " + key + " not found");
        }
        if (response.statusCode() != 200) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Jira answered HTTP " + response.statusCode());
        }
        try {
            JsonNode fields = Json.MAPPER.readTree(response.body()).path("fields");
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("key", key);
            result.put("title", fields.path("summary").asText(""));
            JsonNode description = fields.path("description");
            result.put("description", description.isTextual() ? description.asText() : adfToText(description));
            result.put("status", fields.path("status").path("name").asText(""));
            result.put("type", fields.path("issuetype").path("name").asText(""));
            result.put("url", browseUrl(key));
            return result;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Cannot read the Jira response: " + e.getMessage());
        }
    }

    /**
     * Creates an issue and returns its key. Tries the Bug type first and falls back to Task,
     * since not every project has bugs.
     */
    public String createIssue(String projectKey, String summary, String description) {
        if (!configured()) {
            throw ApiException.badRequest("Jira is not configured");
        }
        String last = "";
        for (String type : java.util.List.of("Bug", "Task")) {
            try {
                String json = Json.MAPPER.writeValueAsString(Map.of("fields", Map.of(
                        "project", Map.of("key", projectKey),
                        "summary", summary.length() > 250 ? summary.substring(0, 250) : summary,
                        "description", description,
                        "issuetype", Map.of("name", type))));
                HttpResponse<String> response = send(request("/rest/api/2/issue")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)).build());
                if (response.statusCode() == 201 || response.statusCode() == 200) {
                    return Json.MAPPER.readTree(response.body()).path("key").asText();
                }
                last = "HTTP " + response.statusCode() + ": " + response.body().substring(0, Math.min(300, response.body().length()));
                if (response.statusCode() != 400) {
                    break;
                }
            } catch (ApiException e) {
                throw e;
            } catch (Exception e) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Cannot create the Jira issue: " + e.getMessage());
            }
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "Jira didn't create the issue in " + projectKey + " (" + last + ")");
    }

    /** Best effort: a failed comment never blocks the workflow. */
    public void commentAsync(String key, String body) {
        if (!configured() || !validKey(key)) {
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                String json = Json.MAPPER.writeValueAsString(Map.of("body", body));
                HttpResponse<String> response = send(request("/rest/api/2/issue/" + key + "/comment")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)).build());
                if (response.statusCode() >= 300) {
                    log.warn("Jira comment on {} failed: HTTP {}", key, response.statusCode());
                }
            } catch (Exception e) {
                log.warn("Jira comment on {} failed: {}", key, e.getMessage());
            }
        });
    }

    public Map<String, Object> test() {
        if (!configured()) {
            return Map.of("ok", false, "message", "Set the Jira URL and token first");
        }
        try {
            HttpResponse<String> response = send(request("/rest/api/2/myself").GET().build());
            if (response.statusCode() == 200) {
                JsonNode me = Json.MAPPER.readTree(response.body());
                return Map.of("ok", true, "message", "Connected as " + me.path("displayName").asText("?"));
            }
            return Map.of("ok", false, "message", "HTTP " + response.statusCode());
        } catch (ApiException e) {
            return Map.of("ok", false, "message", e.getMessage());
        } catch (Exception e) {
            return Map.of("ok", false, "message", e.getMessage());
        }
    }

    private HttpRequest.Builder request(String path) {
        Settings.Jira jira = settings.get().jira;
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(jira.baseUrl + path))
                .timeout(Duration.ofSeconds(15)).header("Accept", "application/json");
        if ("server".equals(jira.authType)) {
            builder.header("Authorization", "Bearer " + jira.token);
        } else {
            String basic = Base64.getEncoder().encodeToString((jira.email + ":" + jira.token).getBytes(StandardCharsets.UTF_8));
            builder.header("Authorization", "Basic " + basic);
        }
        return builder;
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Cannot reach Jira: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " " + e.getMessage()));
        }
    }

    /** Minimal Atlassian Document Format to text (in case a v3-style body comes back). */
    private static String adfToText(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (node.has("text")) {
            sb.append(node.get("text").asText());
        }
        for (JsonNode child : node.path("content")) {
            sb.append(adfToText(child));
        }
        String type = node.path("type").asText();
        if (type.equals("paragraph") || type.equals("heading") || type.equals("listItem")) {
            sb.append("\n");
        }
        return sb.toString();
    }
}
