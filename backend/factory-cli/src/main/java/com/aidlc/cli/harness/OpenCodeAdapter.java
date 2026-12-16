package com.aidlc.cli.harness;

import com.aidlc.cli.RunContext;
import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.mcp.McpRenderer;
import com.aidlc.core.pack.PackModel.AgentDef;
import com.aidlc.core.run.RunSpec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * OpenCode (opencode.ai). Compiles the pack to opencode.json + .opencode/agent/<id>.md and runs
 * {@code opencode run --format json --agent <id>}. Bring-your-own-model is injected as an
 * OpenAI-compatible provider "byom" whose API key is read from the BYOM_API_KEY environment variable.
 */
public class OpenCodeAdapter extends CliHarnessAdapter {

    @Override
    public String id() {
        return "opencode";
    }

    @Override
    public List<String> compile(RunContext ctx) {
        List<String> written = new ArrayList<>(writePlainRules(ctx));
        RunSpec.ModelSpec model = ctx.spec().model();
        AgentDef agent = ctx.agent();

        ObjectNode config = Json.MAPPER.createObjectNode();
        config.put("$schema", "https://opencode.ai/config.json");
        config.put("autoupdate", false);
        config.put("share", "disabled");
        config.putArray("instructions").add(".aidlc/rules/*.md");
        String own = ctx.spec().harnessModel(id());
        if (model != null && model.configured()) {
            config.put("model", "byom/" + model.model());
            ObjectNode provider = config.putObject("provider").putObject("byom");
            provider.put("npm", "@ai-sdk/openai-compatible");
            provider.put("name", "Bring your own model");
            ObjectNode options = provider.putObject("options");
            options.put("baseURL", model.baseUrl());
            options.put("apiKey", "{env:BYOM_API_KEY}");
            provider.putObject("models").putObject(model.model()).put("name", model.model());
        } else if (own != null) {
            config.put("model", own);
        }
        boolean jira = ctx.spec().jira() != null && ctx.spec().jira().configured();
        if (!ctx.pack().mcp().isEmpty()) {
            config.set("mcp", McpRenderer.openCode(ctx.pack().mcp().values(), jira));
        }
        ObjectNode permission = config.putObject("permission");
        permission.put("edit", "allow");
        permission.put("webfetch", "deny");
        // opencode applies the LAST matching rule, so the catch-all goes first.
        ObjectNode bash = permission.putObject("bash");
        bash.put("*", "deny");
        for (String cmd : allowedCommands(ctx)) {
            bash.put(cmd, "allow");
            bash.put(cmd + " *", "allow");
        }
        // Headless runs cannot answer "ask": opencode auto-rejects and ends the session. Say allow
        // or deny for everything. Agents stay in their workspace; the only outside folder they may
        // touch is where local (file://) demo remotes live.
        ObjectNode external = permission.putObject("external_directory");
        external.put("*", "deny");
        String samples = ctx.pack().home().resolve("samples").toAbsolutePath().toString();
        external.put(samples + java.io.File.separator + "*", "allow");
        external.put(samples.replace('\\', '/') + "/*", "allow");
        permission.put("doom_loop", "deny");
        // The agents' prompts name their skills; OpenCode loads them with its skill tool from
        // .opencode/skill/<id>/SKILL.md. Allow it explicitly: a headless "ask" ends the run.
        permission.put("skill", "allow");
        FileUtil.write(ctx.workspace().resolve("opencode.json"), Json.pretty(config));
        written.add("opencode.json");

        StringBuilder agentMd = new StringBuilder("---\n");
        agentMd.append("description: ").append(oneLine(agent.description())).append("\n");
        agentMd.append("mode: primary\n");
        String agentModel = model != null && model.configured() ? "byom/" + model.model() : ctx.spec().harnessModel(id());
        if (agentModel != null) {
            agentMd.append("model: ").append(agentModel).append("\n");
        }
        agentMd.append("---\n\n").append(ctx.substitute(agent.prompt()).trim()).append("\n");
        String rel = ".opencode/agent/" + agent.id() + ".md";
        FileUtil.write(ctx.workspace().resolve(rel), agentMd.toString());
        written.add(rel);
        written.addAll(writeSkills(ctx, ".opencode/skill"));
        return written;
    }

    @Override
    protected List<String> command(RunContext ctx) {
        List<String> cmd = new ArrayList<>();
        cmd.add(ctx.spec().command(id(), "opencode"));
        cmd.addAll(List.of("run", "--format", "json", "--agent", ctx.agent().id()));
        if (System.getenv("AIDLC_DEBUG") != null) {
            cmd.add("--print-logs");
        }
        RunSpec.ModelSpec model = ctx.spec().model();
        if (model != null && model.configured()) {
            cmd.addAll(List.of("--model", "byom/" + model.model()));
        } else if (ctx.spec().harnessModel(id()) != null) {
            cmd.addAll(List.of("--model", ctx.spec().harnessModel(id())));
        }
        cmd.add(RunContext.KICKOFF);
        return cmd;
    }

    /**
     * opencode run --format json prints events such as
     * {"type":"text","part":{"text":...}}, {"type":"tool_use","part":{"tool":...,"state":{...}}},
     * {"type":"step_start"}, {"type":"step_finish","part":{"tokens":{...},"cost":...}}, {"type":"error"}.
     */
    @Override
    protected void onJson(RunContext ctx, JsonNode node) {
        String type = text(node, "type");
        JsonNode part = node.path("part");
        if (type == null) {
            ctx.sink().raw(node.toString());
            return;
        }
        switch (type) {
            case "text" -> ctx.sink().text(text(part, "text"));
            case "reasoning" -> ctx.sink().thinking(text(part, "text"));
            case "tool_use", "tool" -> {
                JsonNode state = part.path("state");
                String status = text(state, "status");
                String detail = text(state, "title");
                if (detail == null) {
                    detail = summarize(state.path("input"));
                }
                ctx.sink().metrics().toolCall();
                boolean failed = "error".equals(status);
                if (failed) {
                    ctx.sink().metrics().failure();
                }
                ctx.sink().tool(text(part, "tool"), detail, failed ? "failed" : "completed");
            }
            case "step_start" -> ctx.sink().metrics().turn();
            case "step_finish" -> {
                JsonNode tokens = part.path("tokens");
                ctx.sink().metrics().tokens(tokens.path("input").asLong(0), tokens.path("output").asLong(0));
                ctx.sink().metrics().cost(part.path("cost").asDouble(0));
                ctx.sink().usage();
            }
            case "error" -> ctx.sink().error("opencode: " + node.path("error").toString());
            default -> ctx.sink().raw(node.toString());
        }
    }

    private static String oneLine(String value) {
        return value == null ? "" : value.replace("\n", " ").replace(":", " -");
    }
}
