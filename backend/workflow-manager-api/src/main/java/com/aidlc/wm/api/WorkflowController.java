package com.aidlc.wm.api;

import com.aidlc.core.FileUtil;
import com.aidlc.wm.jira.JiraClient;
import com.aidlc.wm.run.Run;
import com.aidlc.wm.run.RunService;
import com.aidlc.wm.workflow.Workflow;
import com.aidlc.wm.workflow.WorkflowService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class WorkflowController {

    private final WorkflowService workflows;
    private final RunService runs;
    private final JiraClient jira;

    public WorkflowController(WorkflowService workflows, RunService runs, JiraClient jira) {
        this.workflows = workflows;
        this.runs = runs;
        this.jira = jira;
    }

    public record CreateRequest(String jiraKey, String title, String requirement, String persona, String type) {
    }

    public record RunRequest(String agentId, String harness, String prompt, String persona) {
    }

    public record DecisionRequest(String persona, String comment) {
    }

    public record AssignRequest(String email, String persona) {
    }

    @PostMapping("/workflows/{key}/assignee")
    public Workflow assign(@PathVariable String key, @RequestBody AssignRequest body) {
        return workflows.reassign(key, body.email(), body.persona());
    }

    @GetMapping("/workflows")
    public List<Workflow> list() {
        return workflows.list();
    }

    @PostMapping("/workflows")
    public Workflow create(@RequestBody CreateRequest body) {
        return workflows.create(body.jiraKey(), body.title(), body.requirement(), body.persona(), body.type());
    }

    @GetMapping("/jira/{key}")
    public Map<String, Object> jira(@PathVariable String key) {
        return jira.issue(key.trim().toUpperCase());
    }

    @GetMapping("/workflows/{key}")
    public Workflow get(@PathVariable String key) {
        return workflows.get(key);
    }

    @PostMapping("/workflows/{key}/phases/{phaseId}/runs")
    public Run run(@PathVariable String key, @PathVariable String phaseId, @RequestBody RunRequest body) {
        if (body.agentId() == null || body.agentId().isBlank()) {
            throw ApiException.badRequest("agentId is required");
        }
        return runs.start(key, phaseId, body.agentId(), body.harness(), body.prompt(), body.persona());
    }

    @PostMapping("/workflows/{key}/phases/{phaseId}/approve")
    public Workflow approve(@PathVariable String key, @PathVariable String phaseId, @RequestBody DecisionRequest body) {
        return workflows.approve(key, phaseId, body.persona(), body.comment());
    }

    @PostMapping("/workflows/{key}/phases/{phaseId}/approve-without-run")
    public Workflow approveWithoutRun(@PathVariable String key, @PathVariable String phaseId, @RequestBody DecisionRequest body) {
        return workflows.approveWithoutRun(key, phaseId, body.persona(), body.comment());
    }

    @PostMapping("/workflows/{key}/phases/{phaseId}/request-changes")
    public Workflow requestChanges(@PathVariable String key, @PathVariable String phaseId, @RequestBody DecisionRequest body) {
        return workflows.requestChanges(key, phaseId, body.persona(), body.comment());
    }

    @GetMapping("/workflows/{key}/runs")
    public List<Run> runs(@PathVariable String key) {
        return runs.forWorkflow(key);
    }

    @GetMapping("/workflows/{key}/artifacts")
    public List<Map<String, Object>> artifacts(@PathVariable String key) throws Exception {
        workflows.get(key);
        Path docs = workflows.docsDir(key);
        List<Map<String, Object>> result = new ArrayList<>();
        for (String rel : FileUtil.listFiles(docs)) {
            if (rel.equals("state.json")) {
                continue;
            }
            Path file = docs.resolve(rel);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("phase", rel.contains("/") ? rel.substring(0, rel.indexOf('/')) : "requirement");
            m.put("path", rel);
            m.put("size", Files.size(file));
            m.put("updatedAt", Files.getLastModifiedTime(file).toInstant().toString());
            result.add(m);
        }
        return result;
    }

    @GetMapping("/workflows/{key}/artifacts/content")
    public Map<String, Object> artifact(@PathVariable String key, @RequestParam String path) {
        workflows.get(key);
        Path file = FileUtil.safeResolve(workflows.docsDir(key), path);
        if (!Files.isRegularFile(file)) {
            throw ApiException.notFound("No artifact " + path);
        }
        return Map.of("path", path, "content", FileUtil.read(file));
    }

    /**
     * An artifact as a file, so an HTML mock renders with its own stylesheet and images. Agents
     * wrote it, so its CSP allows no scripts, forms or network calls, and only same-origin styles
     * and images. (No CSP "sandbox": that makes the page's origin opaque and blocks its own CSS.)
     */
    @GetMapping("/workflows/{key}/files/{*path}")
    public org.springframework.http.ResponseEntity<byte[]> file(@PathVariable String key, @PathVariable String path) throws Exception {
        workflows.get(key);
        String rel = path.startsWith("/") ? path.substring(1) : path;
        Path file = FileUtil.safeResolve(workflows.docsDir(key), rel);
        if (!Files.isRegularFile(file)) {
            throw ApiException.notFound("No artifact " + rel);
        }
        String type = switch (rel.substring(rel.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT)) {
            case "html", "htm" -> "text/html; charset=utf-8";
            case "css" -> "text/css; charset=utf-8";
            case "svg" -> "image/svg+xml";
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "json" -> "application/json; charset=utf-8";
            case "md", "txt" -> "text/plain; charset=utf-8";
            default -> "application/octet-stream";
        };
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Type", type)
                .header("Content-Security-Policy",
                        "default-src 'self' data:; style-src 'self' 'unsafe-inline' data:; img-src 'self' data:; font-src 'self' data:; "
                                + "script-src 'none'; connect-src 'none'; form-action 'none'; base-uri 'none'; object-src 'none'; frame-ancestors 'self'")
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "no-store")
                .body(Files.readAllBytes(file));
    }
}
