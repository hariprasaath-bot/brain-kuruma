package com.aidlc.cli.harness;

import com.aidlc.cli.RunContext;
import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.mcp.McpRenderer;
import com.aidlc.core.pack.PackModel.RuleDef;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Cursor agent CLI. Compiles rules to .cursor/rules/*.mdc, the role to AGENTS.md, MCP to
 * .cursor/mcp.json and permissions to .cursor/cli.json, then runs
 * {@code cursor-agent -p --output-format stream-json --force}. Cursor routes model traffic
 * through its own service, so the BYOM endpoint cannot be injected.
 */
public class CursorAdapter extends CliHarnessAdapter {

    @Override
    public String id() {
        return "cursor";
    }

    @Override
    public List<String> compile(RunContext ctx) {
        List<String> written = new ArrayList<>();
        for (RuleDef rule : ctx.pack().rulesFor(ctx.agent())) {
            StringBuilder mdc = new StringBuilder("---\n");
            mdc.append("description: ").append(rule.title()).append("\n");
            boolean globs = "globs".equals(rule.applies()) && !rule.globs().isEmpty();
            mdc.append("globs: ").append(globs ? String.join(",", rule.globs()) : "").append("\n");
            mdc.append("alwaysApply: ").append(!globs).append("\n---\n\n");
            mdc.append(ctx.substitute(rule.body()).trim()).append("\n");
            String rel = ".cursor/rules/" + rule.id() + ".mdc";
            FileUtil.write(ctx.workspace().resolve(rel), mdc.toString());
            written.add(rel);
        }
        FileUtil.write(ctx.workspace().resolve("AGENTS.md"),
                "# " + ctx.agent().name() + "\n\n" + ctx.substitute(ctx.agent().prompt()).trim() + "\n");
        written.add("AGENTS.md");
        if (!ctx.pack().mcp().isEmpty()) {
            FileUtil.write(ctx.workspace().resolve(".cursor/mcp.json"), Json.pretty(McpRenderer.cursor(ctx.pack().mcp().values())));
            written.add(".cursor/mcp.json");
        }
        ObjectNode cli = Json.MAPPER.createObjectNode();
        ObjectNode permissions = cli.putObject("permissions");
        ArrayNode allow = permissions.putArray("allow");
        allow.add("Read(**)");
        ctx.agent().capabilities().write().forEach(p -> allow.add("Write(" + p + ")"));
        allowedCommands(ctx).forEach(c -> allow.add("Shell(" + c + ")"));
        permissions.putArray("deny").add("Shell(rm)").add("Shell(curl)");
        FileUtil.write(ctx.workspace().resolve(".cursor/cli.json"), Json.pretty(cli));
        written.add(".cursor/cli.json");
        return written;
    }

    @Override
    protected List<String> command(RunContext ctx) {
        List<String> cmd = new ArrayList<>();
        cmd.add(ctx.spec().command(id(), "cursor-agent"));
        cmd.addAll(List.of("-p", "--output-format", "stream-json", "--force"));
        if (ctx.spec().harnessModel(id()) != null) {
            cmd.addAll(List.of("--model", ctx.spec().harnessModel(id())));
        }
        cmd.add(RunContext.KICKOFF);
        return cmd;
    }

    /** Thinking arrives as many small deltas; they are joined and sent as one block. */
    private final StringBuilder thinking = new StringBuilder();

    private void flushThinking(RunContext ctx) {
        if (!thinking.isEmpty()) {
            ctx.sink().thinking(thinking.toString().trim());
            thinking.setLength(0);
        }
    }

    @Override
    protected void onEnd(RunContext ctx) {
        flushThinking(ctx);
    }

    /**
     * stream-json: system/init, thinking (delta/completed), assistant (message.content[].text),
     * tool_call (started/completed), result. Anything else is dropped unless AIDLC_DEBUG is set,
     * so the console never shows raw JSON.
     */
    @Override
    protected void onJson(RunContext ctx, JsonNode node) {
        String type = text(node, "type");
        if ("thinking".equals(type)) {
            String delta = text(node, "text");
            if (delta != null) {
                thinking.append(delta);
            }
            if ("completed".equals(text(node, "subtype"))) {
                flushThinking(ctx);
            }
            return;
        }
        flushThinking(ctx);
        if (type == null) {
            ctx.sink().raw(node.toString());
            return;
        }
        switch (type) {
            case "system" -> ctx.sink().info("cursor session started, model " + text(node, "model"));
            case "assistant" -> {
                ctx.sink().metrics().turn();
                for (JsonNode c : node.path("message").path("content")) {
                    if ("text".equals(text(c, "type"))) {
                        ctx.sink().text(text(c, "text"));
                    } else if ("thinking".equals(text(c, "type"))) {
                        ctx.sink().thinking(text(c, "thinking") != null ? text(c, "thinking") : text(c, "text"));
                    }
                }
            }
            case "tool_call" -> {
                String subtype = text(node, "subtype");
                JsonNode call = node.path("tool_call");
                String tool = "tool";
                String detail = null;
                Iterator<Map.Entry<String, JsonNode>> fields = call.fields();
                if (fields.hasNext()) {
                    Map.Entry<String, JsonNode> first = fields.next();
                    tool = first.getKey().replace("ToolCall", "");
                    detail = summarize(first.getValue().path("args"));
                }
                if ("started".equals(subtype)) {
                    ctx.sink().metrics().toolCall();
                }
                ctx.sink().tool(tool, detail, "started".equals(subtype) ? "started" : "completed");
            }
            case "result" -> {
                boolean error = node.path("is_error").asBoolean(false);
                if (error) {
                    ctx.sink().error("cursor reported an error: " + text(node, "result"));
                }
                ctx.sink().usage();
                resultReceived(ctx, error);
            }
            case "user" -> {
                // our own kickoff message echoed back
            }
            default -> {
                if (node.path("is_error").asBoolean(false) || node.has("error")) {
                    ctx.sink().error("cursor: " + (node.has("error") ? node.path("error").toString() : text(node, "result")));
                } else if (System.getenv("AIDLC_DEBUG") != null) {
                    ctx.sink().raw(node.toString());
                }
            }
        }
    }
}
