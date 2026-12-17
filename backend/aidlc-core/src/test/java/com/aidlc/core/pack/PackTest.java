package com.aidlc.core.pack;

import com.aidlc.core.mcp.McpRenderer;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PackTest {

    private static final Path PACK = Path.of("..", "..", "aidlc-pack");

    @Test
    void loadsTheRealPack() {
        Pack pack = Pack.load(PACK);

        assertThat(pack.personas()).extracting(PackModel.Persona::id)
                .containsExactly("product-owner", "architect", "ux-engineer", "developer", "devops", "qa");
        assertThat(pack.phases()).extracting(PackModel.Phase::id)
                .containsExactly("requirement", "sme", "ux", "architecture", "dev-plan", "dev-build", "dev-review",
                        "uat-deploy", "qa-verify", "ready", "prod-deploy");
        assertThat(pack.agents()).containsKeys("sme", "architect", "planner", "builder", "reviewer", "deployer", "qa");
        assertThat(pack.agent("builder").orElseThrow().capabilities().bash()).contains("git", "mvn");
        assertThat(pack.skills()).containsKeys("repo-discovery", "sme-analysis", "coverage-check");
        assertThat(pack.mcp()).containsKey("jira");
    }

    @Test
    void everyAgentReferencesExistingSkillsAndRules() {
        Pack pack = Pack.load(PACK);
        pack.agents().values().forEach(agent -> {
            assertThat(pack.skills().keySet()).as(agent.id() + " skills").containsAll(agent.skills());
            assertThat(pack.rules().keySet()).as(agent.id() + " rules").containsAll(agent.rules());
            if (!"operations".equals(agent.phase())) { // operations agents (monitor) run outside the lifecycle
                assertThat(pack.phase(agent.phase())).as(agent.id() + " phase").isPresent();
            }
        });
    }

    @Test
    void alwaysRulesAreIncludedForEveryAgent() {
        Pack pack = Pack.load(PACK);
        var rules = pack.rulesFor(pack.agent("qa").orElseThrow());
        assertThat(rules).extracting(PackModel.RuleDef::id).contains("core", "artifacts-and-state", "security");
    }

    @Test
    void rendersMcpPerHarnessWithEnvReferencesOnly() {
        Pack pack = Pack.load(PACK);
        String openCode = McpRenderer.openCode(pack.mcp().values(), true).toString();
        String cursor = McpRenderer.cursor(pack.mcp().values()).toString();
        String claude = McpRenderer.claude(pack.mcp().values()).toString();

        assertThat(openCode).contains("{env:JIRA_URL}").contains("\"type\":\"local\"");
        assertThat(cursor).contains("${env:JIRA_API_TOKEN}");
        assertThat(claude).contains("${JIRA_API_TOKEN}").doesNotContain("${env:");
    }

    @Test
    void substitutesHomeAndKey() {
        Pack pack = Pack.load(PACK);
        String text = pack.substitute("file:///{aidlc_home}/x and aidlc-docs/{key}", "DEMO-1");
        assertThat(text).doesNotContain("{aidlc_home}").endsWith("aidlc-docs/DEMO-1").startsWith("file:///");
        assertThat(text).doesNotContain("file:////");
    }

    @Test
    void uxIsConditionalAndProdDeployIsAPlaceholder() {
        Pack pack = Pack.load(PACK);
        PackModel.Phase ux = pack.phases().stream().filter(p -> p.id().equals("ux")).findFirst().orElseThrow();
        assertThat(ux.conditional()).isTrue();
        assertThat(ux.when()).isEqualTo("uiChange");
        assertThat(ux.persona()).isEqualTo("ux-engineer");
        assertThat(pack.agents()).containsKey("ux-designer");
        PackModel.Phase prod = pack.phases().get(pack.phases().size() - 1);
        assertThat(prod.id()).isEqualTo("prod-deploy");
        assertThat(prod.placeholder()).isTrue();
        assertThat(prod.hasAgents()).isFalse();
    }

    @Test
    void loadsTheEpicFlow() {
        Pack pack = Pack.load(PACK);
        assertThat(pack.epicFlow().phases()).containsExactly("requirement", "sme", "ux", "architecture");
        assertThat(pack.epicFlow().splitAfter()).isEqualTo("architecture");
        assertThat(pack.epicFlow().storyStartsAt()).isEqualTo("dev-plan");
        assertThat(pack.phases()).extracting(PackModel.Phase::id).contains(pack.epicFlow().storyStartsAt());
        assertThat(pack.skillsFor(pack.agent("architect").orElseThrow()))
                .extracting(PackModel.SkillDef::id).contains("split-epic");
    }
}
