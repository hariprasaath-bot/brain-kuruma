package com.aidlc.wm.run;

import com.aidlc.core.CommandResolver;
import com.aidlc.wm.settings.Settings;
import com.aidlc.wm.settings.SettingsService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Which harness CLIs are installed on this machine. */
@Service
public class HarnessService {

    private final SettingsService settings;

    public HarnessService(SettingsService settings) {
        this.settings = settings;
    }

    public List<Map<String, Object>> list() {
        Settings.Harness h = settings.get().harness;
        boolean byom = !settings.get().byom.baseUrl.isBlank() && !settings.get().byom.model.isBlank();
        List<Map<String, Object>> result = new ArrayList<>();
        result.add(entry("opencode", "OpenCode", h.opencodeCommand, true,
                RunService.openCodeModelProblem(settings.get()) != null ? RunService.openCodeModelProblem(settings.get())
                        : byom ? "Uses your model: " + settings.get().byom.model
                        : "Uses " + h.opencodeModel + " (set Bring your own model to use your company's gateway)",
                "npm i -g opencode-ai"));
        result.add(entry("cursor", "Cursor agent CLI", h.cursorCommand, false,
                "Uses your Cursor account and models (no BYOM)", "Install the Cursor CLI (cursor-agent) and sign in"));
        result.add(entry("claude", "Claude Code", h.claudeCommand, false,
                "Uses your Claude account or ANTHROPIC_API_KEY (no BYOM)", "npm i -g @anthropic-ai/claude-code"));
        // The scripted simulator (factory-cli SimulatorAdapter) is not offered for now: every run uses a real agent.
        return result;
    }

    public Map<String, Object> get(String id) {
        return list().stream().filter(h -> h.get("id").equals(id)).findFirst().orElse(null);
    }

    public String command(String id) {
        Settings.Harness h = settings.get().harness;
        return switch (id) {
            case "opencode" -> h.opencodeCommand;
            case "cursor" -> h.cursorCommand;
            case "claude" -> h.claudeCommand;
            default -> null;
        };
    }

    private static Map<String, Object> entry(String id, String name, String command, boolean byom, String note, String install) {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean available = CommandResolver.find(command).isPresent();
        m.put("id", id);
        m.put("name", name);
        m.put("available", available);
        m.put("supportsByom", byom);
        m.put("note", available ? note : "`" + command + "` not found on PATH. " + install);
        return m;
    }
}
