package com.aidlc.core.mcp;

import com.aidlc.core.pack.PackModel.McpServerDef;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Collection;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the pack's neutral MCP server definitions (mcp/*.json) into each harness's format.
 * Secrets stay as environment references in every format, so nothing secret is written to disk.
 */
public final class McpRenderer {

    private static final Pattern ENV_REF = Pattern.compile("\\$\\{([A-Z0-9_]+)}");
    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private McpRenderer() {
    }

    /** OpenCode: the "mcp" object inside opencode.json. */
    public static ObjectNode openCode(Collection<McpServerDef> servers, boolean enabled) {
        ObjectNode mcp = F.objectNode();
        for (McpServerDef server : servers) {
            ObjectNode entry = mcp.putObject(server.id());
            entry.put("type", "local");
            ArrayNode command = entry.putArray("command");
            command.add(server.command());
            server.args().forEach(command::add);
            ObjectNode env = entry.putObject("environment");
            server.env().forEach((k, v) -> env.put(k, envRef(v, "{env:%s}")));
            entry.put("enabled", enabled);
        }
        return mcp;
    }

    /** Cursor: .cursor/mcp.json. */
    public static ObjectNode cursor(Collection<McpServerDef> servers) {
        return mcpServers(servers, "${env:%s}");
    }

    /** Claude Code: .mcp.json. */
    public static ObjectNode claude(Collection<McpServerDef> servers) {
        return mcpServers(servers, "${%s}");
    }

    private static ObjectNode mcpServers(Collection<McpServerDef> servers, String envFormat) {
        ObjectNode root = F.objectNode();
        ObjectNode list = root.putObject("mcpServers");
        for (McpServerDef server : servers) {
            ObjectNode entry = list.putObject(server.id());
            entry.put("command", server.command());
            ArrayNode args = entry.putArray("args");
            server.args().forEach(args::add);
            ObjectNode env = entry.putObject("env");
            for (Map.Entry<String, String> e : server.env().entrySet()) {
                env.put(e.getKey(), envRef(e.getValue(), envFormat));
            }
        }
        return root;
    }

    /** Rewrites ${NAME} to the harness's own env reference syntax. */
    static String envRef(String value, String format) {
        Matcher m = ENV_REF.matcher(value);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(String.format(format, m.group(1))));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
