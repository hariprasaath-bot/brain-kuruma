package com.aidlc.wm.api;

import com.aidlc.core.Json;
import com.aidlc.core.mcp.McpRenderer;
import com.aidlc.core.pack.Pack;
import com.aidlc.wm.jira.JiraClient;
import com.aidlc.wm.pack.PackService;
import com.aidlc.wm.settings.ModelClient;
import com.aidlc.wm.settings.Settings;
import com.aidlc.wm.settings.SettingsService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class SettingsController {

    private final SettingsService settings;
    private final ModelClient models;
    private final JiraClient jira;
    private final PackService packs;

    public SettingsController(SettingsService settings, ModelClient models, JiraClient jira, PackService packs) {
        this.settings = settings;
        this.models = models;
        this.jira = jira;
        this.packs = packs;
    }

    @GetMapping("/settings")
    public ObjectNode get() {
        return settings.view();
    }

    @PutMapping("/settings")
    public ObjectNode put(@RequestBody JsonNode body) {
        return settings.update(body);
    }

    @PostMapping("/settings/test-model")
    public Map<String, Object> testModel() {
        return models.test(settings.get().byom);
    }

    @PostMapping("/settings/test-jira")
    public Map<String, Object> testJira() {
        return jira.test();
    }

    /** What the Factory CLI writes into a workspace for MCP (and, for OpenCode, the BYOM provider). */
    @GetMapping("/mcp/preview")
    public Map<String, Object> mcpPreview(@RequestParam(defaultValue = "opencode") String harness) {
        Pack pack = packs.pack();
        Settings s = settings.get();
        return switch (harness) {
            case "opencode" -> {
                ObjectNode config = Json.MAPPER.createObjectNode();
                config.put("$schema", "https://opencode.ai/config.json");
                if (!s.byom.baseUrl.isBlank() && !s.byom.model.isBlank()) {
                    config.put("model", "byom/" + s.byom.model);
                    ObjectNode provider = config.putObject("provider").putObject("byom");
                    provider.put("npm", "@ai-sdk/openai-compatible");
                    provider.put("name", "Bring your own model");
                    ObjectNode options = provider.putObject("options");
                    options.put("baseURL", s.byom.baseUrl);
                    options.put("apiKey", "{env:BYOM_API_KEY}");
                    provider.putObject("models").putObject(s.byom.model).put("name", s.byom.model);
                }
                config.set("mcp", McpRenderer.openCode(pack.mcp().values(), s.jira.configured()));
                yield Map.of("harness", harness, "file", "opencode.json", "content", Json.pretty(config));
            }
            case "cursor" -> Map.of("harness", harness, "file", ".cursor/mcp.json",
                    "content", Json.pretty(McpRenderer.cursor(pack.mcp().values())));
            case "claude" -> Map.of("harness", harness, "file", ".mcp.json",
                    "content", Json.pretty(McpRenderer.claude(pack.mcp().values())));
            default -> Map.of("harness", harness, "file", "(none)",
                    "content", "This harness does not use MCP servers.");
        };
    }
}
