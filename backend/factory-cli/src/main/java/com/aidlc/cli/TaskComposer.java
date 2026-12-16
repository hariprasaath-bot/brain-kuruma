package com.aidlc.cli;

import com.aidlc.core.FileUtil;
import com.aidlc.core.pack.PackModel.AgentDef;
import com.aidlc.core.pack.PackModel.SkillDef;
import com.aidlc.core.run.RunSpec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Writes .aidlc/task.md: the harness-neutral task every harness is pointed at.
 * It carries the agent's role, the persona's prompt, gate feedback, inputs, outputs and skills.
 */
public final class TaskComposer {

    private TaskComposer() {
    }

    public static Path write(RunContext ctx) {
        RunSpec spec = ctx.spec();
        AgentDef agent = ctx.agent();
        String key = ctx.key();
        String phaseDir = "aidlc-docs/" + key + "/" + ctx.phase().id();
        StringBuilder md = new StringBuilder();

        md.append("# AIDLC task: ").append(key).append(" · ").append(ctx.phase().title())
                .append(" · ").append(agent.name()).append("\n\n");
        md.append("Story: **").append(nullToEmpty(spec.title())).append("**  \n");
        md.append("Requirement: `aidlc-docs/").append(key).append("/requirement.md`  \n");
        md.append("Your output folder: `").append(phaseDir).append("/`\n\n");

        md.append("## Your role\n\n").append(ctx.substitute(agent.prompt()).trim()).append("\n\n");

        md.append("## Request from the ").append(nullToEmpty(spec.persona())).append("\n\n");
        md.append(spec.prompt() == null || spec.prompt().isBlank() ? "_No extra instructions._" : spec.prompt().trim());
        md.append("\n\n");

        List<String> feedback = spec.feedback() == null ? List.of() : spec.feedback();
        if (!feedback.isEmpty()) {
            md.append("## Feedback from the last gate (address all of it)\n\n");
            feedback.forEach(f -> md.append("- ").append(f).append("\n"));
            md.append("\n");
        }

        md.append("## Inputs (read these first)\n\n");
        md.append("- `aidlc-docs/").append(key).append("/requirement.md`\n");
        md.append("- `aidlc-docs/").append(key).append("/state.json`\n");
        for (String input : agent.inputs()) {
            if (!input.equals("requirement.md")) {
                Path p = ctx.docsDir().resolve(input);
                md.append("- `aidlc-docs/").append(key).append("/").append(input).append("`")
                        .append(Files.exists(p) ? "" : " (missing)").append("\n");
            }
        }
        md.append("- `knowledge/` – team knowledge base (repository catalog, standards)\n\n");

        md.append("## Outputs (write exactly these)\n\n");
        for (String output : agent.outputs()) {
            md.append("- `").append(phaseDir).append("/").append(output).append("`\n");
        }
        Object type = spec.state() == null ? null : spec.state().get("type");
        boolean splitsEpic = "epic".equals(type) && ctx.phase().id().equals(ctx.pack().epicFlow().splitAfter());
        if (splitsEpic) {
            md.append("- `").append(phaseDir).append("/stories.json` (the story breakdown, see the split-epic skill)\n");
        }
        md.append("- `").append(phaseDir).append("/state-update.json`\n");
        md.append("- optional: `").append(phaseDir).append("/questions.md`\n\n");

        md.append("## Workspace facts\n\n");
        if ("epic".equals(type)) {
            md.append("- This workflow is an **epic**, not a single story. Design the whole epic.");
            if (splitsEpic) {
                md.append(" Then split it into ordered, independently deliverable stories with the **split-epic** skill:")
                        .append(" each story becomes its own workflow and they are built one at a time, in your order.");
            }
            md.append("\n");
        } else if (spec.state() != null && spec.state().get("epic") != null) {
            md.append("- This is story ").append(spec.state().get("storyOrder")).append(" of ").append(spec.state().get("storyCount"))
                    .append(" of epic ").append(spec.state().get("epic")).append(". `aidlc-docs/").append(key)
                    .append("/epic.md` is the whole epic; `sme/` and `architecture/` hold the epic's analysis and design.")
                    .append(" Deliver **only this story** (`requirement.md`); later stories cover the rest.\n");
            if (spec.baseBranch() != null) {
                md.append("- Earlier stories of the epic are already on `").append(spec.baseBranch())
                        .append("`. Build on it: create this story's branch from it, and diff against it (not `main`).\n");
            }
        }
        if (spec.repos() != null && !spec.repos().isEmpty()) {
            md.append("- Repositories already cloned in `repos/`: ");
            md.append(String.join(", ", spec.repos().stream().map(RunSpec.RepoRef::name).toList())).append("\n");
        } else {
            md.append("- No repositories are cloned yet. Use `knowledge/repos.yaml` to choose and clone them.\n");
        }
        if (spec.branch() != null) {
            md.append("- Feature branch: `").append(spec.branch()).append("` (base `")
                    .append(spec.baseBranch() == null ? "main" : spec.baseBranch()).append("`)\n");
        }
        if (spec.state() != null && spec.state().get("uatUrl") != null) {
            md.append("- UAT URL: ").append(spec.state().get("uatUrl")).append("\n");
        }
        md.append("- Git authentication is already configured through the environment.\n\n");

        List<SkillDef> skills = ctx.pack().skillsFor(agent);
        if (!skills.isEmpty()) {
            md.append("## Skills to follow\n\n");
            for (SkillDef skill : skills) {
                md.append("### Skill: ").append(skill.name()).append("\n\n")
                        .append(ctx.substitute(skill.body()).trim()).append("\n\n");
            }
        }
        Path file = ctx.workspace().resolve(".aidlc").resolve("task.md");
        FileUtil.write(file, md.toString());
        return file;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
