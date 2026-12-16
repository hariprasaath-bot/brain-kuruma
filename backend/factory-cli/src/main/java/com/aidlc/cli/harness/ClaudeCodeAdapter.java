package com.aidlc.cli.harness;

import com.aidlc.cli.RunContext;
import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.mcp.McpRenderer;
import com.aidlc.core.pack.PackModel.RuleDef;
import com.aidlc.core.pack.PackModel.SkillDef;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Claude Code. Compiles rules to CLAUDE.md, skills to .claude/skills, MCP to .mcp.json and
 * permissions to .claude/settings.json, then runs {@code claude -p --output-format stream-json}.
 */
public class ClaudeCodeAdapter extends CliHarnessAdapter {

    @Override
    public String id() {
        return "claude";
    }

    @Override
    public List<String> compile(RunContext ctx) {
        List<String> written = new ArrayList<>();
        StringBuilder claudeMd = new StringBuilder("# ").append(ctx.agent().name()).append("\n\n")
                .append(ctx.substitute(ctx.agent().prompt()).trim()).append("\n\n# Team rules\n\n");
        for (RuleDef rule : ctx.pack().rulesFor(ctx.agent())) {
            claudeMd.append("## ").append(rule.title()).append("\n\n");
            if ("globs".equals(rule.applies())) {
                claudeMd.append("_Applies to: ").append(String.join(", ", rule.globs())).append("_\n\n");
            }
            claudeMd.append(ctx.substitute(rule.body()).trim()).append("\n\n");
        }
        // Claude Code refuses some shell shapes without a human to approve them. Saying so up front
        // saves the agent a failed turn each time.
        claudeMd.append("""
                # Running commands here

                Nobody can approve a permission prompt in this run, so use command shapes that need none:
                - One command per Bash call: no `&&`, `;`, pipes or `cd` first.
                - Point tools at a folder instead of changing into it: `git -C repos/<name> status`, `mvn -q -f repos/<name>/pom.xml verify`.
                - Do not redirect output to files, least of all outside this workspace (`/tmp`). Read the command output directly.

                """);
        FileUtil.write(ctx.workspace().resolve("CLAUDE.md"), claudeMd.toString());
        written.add("CLAUDE.md");
        for (SkillDef skill : ctx.pack().skillsFor(ctx.agent())) {
            String rel = ".claude/skills/" + skill.id() + "/SKILL.md";
            FileUtil.write(ctx.workspace().resolve(rel), "---\nname: " + skill.id() + "\ndescription: "
                    + skill.description() + "\n---\n\n" + ctx.substitute(skill.body()));
            written.add(rel);
        }
        if (jiraConfigured(ctx)) {
            FileUtil.write(ctx.workspace().resolve(".mcp.json"), Json.pretty(McpRenderer.claude(ctx.pack().mcp().values())));
            written.add(".mcp.json");
        }
        // Permissions go on the command line (--allowedTools): Claude Code ignores a project's
        // .claude/settings.json until someone trusts the folder interactively, and workspaces are fresh.
        return written;
    }

    private List<String> allowedTools(RunContext ctx) {
        List<String> tools = new ArrayList<>(List.of("Read", "Glob", "Grep", "Edit", "Write", "TodoWrite"));
        allowedCommands(ctx).forEach(c -> tools.add("Bash(" + c + ":*)"));
        if (jiraConfigured(ctx)) {
            tools.add("mcp__jira");
        }
        return tools;
    }

    private static boolean jiraConfigured(RunContext ctx) {
        return ctx.spec().jira() != null && ctx.spec().jira().configured() && !ctx.pack().mcp().isEmpty();
    }

    @Override
    protected List<String> command(RunContext ctx) {
        List<String> cmd = new ArrayList<>();
        cmd.add(ctx.spec().command(id(), "claude"));
        cmd.addAll(List.of("-p", RunContext.KICKOFF, "--output-format", "stream-json", "--verbose",
                "--permission-mode", "acceptEdits", "--max-turns", "80",
                "--allowedTools", String.join(",", allowedTools(ctx))));
        if (jiraConfigured(ctx)) {
            cmd.addAll(List.of("--mcp-config", ".mcp.json"));
        }
        if (ctx.spec().harnessModel(id()) != null) {
            cmd.addAll(List.of("--model", ctx.spec().harnessModel(id())));
        }
        return cmd;
    }

    /** stream-json: system/init, assistant (text + tool_use + usage), user (tool_result), result. */
    @Override
    protected void onJson(RunContext ctx, JsonNode node) {
        String type = text(node, "type");
        if (type == null) {
            ctx.sink().raw(node.toString());
            return;
        }
        switch (type) {
            case "system" -> {
                if ("init".equals(text(node, "subtype"))) {
                    ctx.sink().info("Claude Code session started, model " + text(node, "model"));
                }
            }
            case "assistant" -> {
                JsonNode message = node.path("message");
                ctx.sink().metrics().turn();
                for (JsonNode c : message.path("content")) {
                    String ct = text(c, "type");
                    if ("text".equals(ct)) {
                        ctx.sink().text(text(c, "text"));
                    } else if ("tool_use".equals(ct)) {
                        ctx.sink().metrics().toolCall();
                        ctx.sink().tool(text(c, "name"), summarize(c.path("input")), "started");
                    }
                }
                JsonNode usage = message.path("usage");
                ctx.sink().metrics().tokens(inputTokens(usage), usage.path("output_tokens").asLong(0));
            }
            case "user" -> {
                for (JsonNode c : node.path("message").path("content")) {
                    if ("tool_result".equals(text(c, "type")) && c.path("is_error").asBoolean(false)) {
                        ctx.sink().metrics().failure();
                        ctx.sink().tool("tool_result", EventSinkText.of(c.path("content")), "failed");
                    }
                }
            }
            case "result" -> {
                JsonNode usage = node.path("usage");
                ctx.sink().metrics().atLeast(node.path("num_turns").asInt(0),
                        inputTokens(usage), usage.path("output_tokens").asLong(0),
                        node.path("total_cost_usd").asDouble(0));
                if (node.path("is_error").asBoolean(false)) {
                    ctx.sink().error("Claude Code ended with an error: " + text(node, "subtype"));
                }
                ctx.sink().usage();
            }
            default -> ctx.sink().raw(node.toString());
        }
    }

    /** Claude reports cached prompt tokens separately; count them as input. */
    private static long inputTokens(JsonNode usage) {
        return usage.path("input_tokens").asLong(0) + usage.path("cache_creation_input_tokens").asLong(0)
                + usage.path("cache_read_input_tokens").asLong(0);
    }

    /** tool_result content can be a string or a list of blocks. */
    static final class EventSinkText {
        private EventSinkText() {
        }

        static String of(JsonNode content) {
            if (content.isTextual()) {
                return content.asText();
            }
            StringBuilder sb = new StringBuilder();
            content.forEach(b -> sb.append(b.path("text").asText("")));
            return sb.toString();
        }
    }
}
