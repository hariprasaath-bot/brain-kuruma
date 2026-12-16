package com.aidlc.core.pack;

import java.util.List;
import java.util.Map;

/** The records that make up an AIDLC pack. */
public final class PackModel {

    private PackModel() {
    }

    public record Persona(String id, String name, String description, String color,
                          List<String> agents, List<String> approves) {
    }

    public record Phase(String id, String title, String group, String persona, String approver,
                       List<String> agents, List<String> outputs, String description) {
        public boolean hasAgents() {
            return agents != null && !agents.isEmpty();
        }
    }

    /** Neutral agent definition: agents/<id>.md. */
    public record AgentDef(String id, String name, String description, String persona, String phase,
                           String model, String icon, Capabilities capabilities, List<String> skills,
                           List<String> rules, List<String> inputs, List<String> outputs,
                           String prompt, String path) {
    }

    public record Capabilities(boolean read, List<String> write, List<String> bash, List<String> mcp) {
        public static Capabilities none() {
            return new Capabilities(true, List.of(), List.of(), List.of());
        }
    }

    /** rules/<id>.md. applies: always | globs | on-request. */
    public record RuleDef(String id, String title, String applies, List<String> globs, String body, String path) {
    }

    /** skills/<id>/SKILL.md (Agent Skills format). */
    public record SkillDef(String id, String name, String description, String body, String path) {
    }

    public record KnowledgeDoc(String id, String title, List<String> personas, String path) {
    }

    public record McpServerDef(String id, String description, String command, List<String> args,
                               Map<String, String> env, String path) {
    }
}
