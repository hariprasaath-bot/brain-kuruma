package com.aidlc.wm.monitoring;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.wm.api.ApiException;
import com.aidlc.wm.config.AppPaths;
import com.aidlc.wm.jira.JiraClient;
import com.aidlc.wm.pack.PackService;
import com.aidlc.wm.workflow.Workflow;
import com.aidlc.wm.workflow.WorkflowService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * The Monitoring page's backend. For every app in monitoring.yaml (or, without that list, in
 * knowledge/repos.yaml) it simulates telemetry
 * (request rate, status codes, latency, CPU, memory, health), and runs the monitoring agent:
 * each tick it checks the rules in monitoring.yaml, opens an incident when one fires, triages it
 * (simulated, step by step) and waits for a person to turn the proposal into a Jira story.
 */
@Service
public class MonitoringService implements InitializingBean, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(MonitoringService.class);
    private static final Pattern PROJECT = Pattern.compile("[A-Z][A-Z0-9_]+");
    public static final List<String> FAULTS = List.of("http-5xx", "memory", "cpu", "latency", "health");

    private final PackService packs;
    private final AppPaths paths;
    private final JiraClient jira;
    private final WorkflowService workflows;
    private final Random random = new Random();
    private final Map<String, AppSim> apps = new LinkedHashMap<>();
    private final List<Incident> incidents = new ArrayList<>();
    private final Deque<Map<String, Object>> events = new ArrayDeque<>();
    private ScheduledExecutorService ticker;
    private Config config;
    private String lastCheckAt;

    public MonitoringService(PackService packs, AppPaths paths, JiraClient jira, WorkflowService workflows) {
        this.packs = packs;
        this.paths = paths;
        this.jira = jira;
        this.workflows = workflows;
    }

    // ---- Config ------------------------------------------------------------------------------

    record Rule(String id, String title, String metric, double above, String unit, int forPoints, String severity) {
    }

    /** apps: the `apps` list of monitoring.yaml, or null to use knowledge/repos.yaml. */
    record Config(String environment, int tickSeconds, int windowPoints, String agent, List<String> exclude,
                  List<Rule> rules, JsonNode apps) {

        String appSource() {
            return apps == null ? "knowledge/repos.yaml" : "monitoring.yaml";
        }
    }

    private Config readConfig() {
        Path file = paths.packDir().resolve("monitoring.yaml");
        try {
            JsonNode root = Files.exists(file) ? Json.YAML.readTree(file.toFile()) : Json.MAPPER.createObjectNode();
            List<Rule> rules = new ArrayList<>();
            for (JsonNode r : root.path("rules")) {
                rules.add(new Rule(r.path("id").asText(), r.path("title").asText(r.path("id").asText()),
                        r.path("metric").asText(), r.path("above").asDouble(), r.path("unit").asText(""),
                        Math.max(1, r.path("forPoints").asInt(3)), r.path("severity").asText("serious")));
            }
            List<String> exclude = new ArrayList<>();
            root.path("exclude").forEach(n -> exclude.add(n.asText()));
            return new Config(root.path("environment").asText("production"),
                    Math.max(1, root.path("tickSeconds").asInt(5)), Math.max(10, root.path("windowPoints").asInt(60)),
                    root.path("agent").asText("monitor"), exclude, rules,
                    root.path("apps").isArray() && !root.path("apps").isEmpty() ? root.path("apps") : null);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    // ---- Apps and telemetry -------------------------------------------------------------------

    /** One point of telemetry, every tick. Counts are requests in that tick. */
    static class Sample {
        long t;
        double rpm;
        int c2xx, c3xx, c4xx, c5xx;
        Map<Integer, Integer> codes = new TreeMap<>();
        double p95Ms, cpuPct, memMb, memMaxMb;
        boolean down;

        int total() {
            return c2xx + c3xx + c4xx + c5xx;
        }

        double errorRate() {
            return total() == 0 ? 0 : 100.0 * c5xx / total();
        }

        double memoryPct() {
            return 100.0 * memMb / memMaxMb;
        }

        double metric(String name) {
            return switch (name) {
                case "errorRate" -> errorRate();
                case "memoryPct" -> memoryPct();
                case "cpuPct" -> cpuPct;
                case "p95Ms" -> p95Ms;
                case "down" -> down ? 1 : 0;
                case "rpm" -> rpm;
                default -> 0;
            };
        }
    }

    record LogLine(long t, String level, String text) {
    }

    static class AppSim {
        String name, stack, url, notes, endpoint;
        TriageScenarios.Profile profile;
        boolean ui;
        double baseRpm, baseP95, baseCpu, memMax, memLow, memHigh, mem;
        int instances = 2;
        long tick;
        String fault;
        long faultSince;
        String faultBy;
        final Deque<Sample> history = new ArrayDeque<>();
        final Deque<LogLine> logs = new ArrayDeque<>();
        int faultLog;
    }

    private void syncApps() {
        JsonNode list = config.apps();
        if (list == null) {
            Path catalog = paths.packDir().resolve("knowledge").resolve("repos.yaml");
            try {
                list = Files.exists(catalog) ? Json.YAML.readTree(catalog.toFile()).path("repos") : Json.MAPPER.createArrayNode();
            } catch (Exception e) {
                log.warn("Cannot read {}: {}", catalog, e.getMessage());
                return;
            }
        }
        List<String> seen = new ArrayList<>();
        for (JsonNode node : list) {
            String name = node.path("name").asText("");
            if (name.isBlank() || config.exclude().contains(name)) {
                continue;
            }
            seen.add(name);
            AppSim fresh = newApp(name, node);
            AppSim app = apps.get(name);
            if (app == null || !app.stack.equals(fresh.stack)) {
                apps.put(name, fresh);
                prefill(fresh);
            } else {
                // keep the telemetry, take the latest description
                app.notes = fresh.notes;
                app.url = fresh.url;
                app.endpoint = fresh.endpoint;
                app.profile = fresh.profile;
            }
        }
        apps.keySet().removeIf(name -> !seen.contains(name));
    }

    private AppSim newApp(String name, JsonNode repo) {
        AppSim a = new AppSim();
        a.name = name;
        a.stack = repo.path("stack").asText("");
        a.url = repo.path("url").asText("");
        a.notes = repo.path("notes").asText("");
        String s = a.stack.toLowerCase(Locale.ROOT);
        a.ui = s.contains("html") || s.contains("angular") || s.contains("react") || s.contains("vue");
        a.endpoint = "/api";
        for (JsonNode own : repo.path("owns")) {
            if (own.asText().startsWith("/")) {
                a.endpoint = own.asText();
                break;
            }
        }
        a.endpoint = repo.path("endpoint").asText(a.endpoint);
        String last = a.endpoint.substring(a.endpoint.lastIndexOf('/') + 1);
        if (last.isBlank() || "api".equals(last)) {
            last = name.replaceAll("^(demo-)?", "").replaceAll("-(service|ui|api)$", "");
            last = last.contains("-") ? last.substring(0, last.indexOf('-')) : last;
        }
        String singular = last.endsWith("s") ? last.substring(0, last.length() - 1) : last;
        String entity = repo.path("entity").asText(singular.isEmpty() ? "Item" : Character.toUpperCase(singular.charAt(0)) + singular.substring(1));
        String noun = repo.path("noun").asText(entity.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT));
        a.profile = new TriageScenarios.Profile(entity, noun,
                repo.path("field").asText("unitPrice"),
                repo.path("method").asText("total"),
                repo.path("source").asText("the nightly import job"),
                repo.path("dependency").asText(a.ui ? "the API:8080" : "payment-gateway"),
                repo.path("call").asText("POST /charges"),
                repo.path("package").asText("com.example." + noun.replace(" ", "") + "s"));
        int seed = Math.abs(name.hashCode());
        a.baseRpm = a.ui ? 260 + seed % 120 : 520 + seed % 260;
        a.baseP95 = a.ui ? 45 + seed % 30 : 160 + seed % 80;
        a.baseCpu = a.ui ? 8 + seed % 6 : 22 + seed % 10;
        a.memMax = a.ui ? 128 : 1024;
        a.memLow = a.memMax * (a.ui ? 0.38 : 0.36);
        a.memHigh = a.memMax * (a.ui ? 0.46 : 0.58);
        a.mem = a.memLow;
        return a;
    }

    /** Fill the history so the charts aren't empty after a restart. */
    private void prefill(AppSim app) {
        long now = System.currentTimeMillis();
        for (int i = config.windowPoints(); i > 0; i--) {
            step(app, now - (long) i * config.tickSeconds() * 1000L, false);
        }
    }

    private double gauss() {
        return Math.max(-2.5, Math.min(2.5, random.nextGaussian()));
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private void step(AppSim a, long t, boolean live) {
        a.tick++;
        String f = a.fault;
        double i = f == null ? 0 : Math.min(1, (a.tick - a.faultSince) / 3.0);
        Sample s = new Sample();
        s.t = t;
        s.rpm = Math.max(1, a.baseRpm * (1 + 0.08 * Math.sin(a.tick / 9.0) + 0.04 * gauss()));
        double share5 = Math.max(0, 0.0012 + 0.0008 * gauss());
        double share4 = Math.max(0.004, 0.02 + 0.004 * gauss());
        double share3 = a.ui ? 0.12 : 0.01;
        s.p95Ms = a.baseP95 * (1 + 0.1 * gauss());
        s.cpuPct = a.baseCpu * (s.rpm / a.baseRpm) + 2.5 * gauss();
        a.mem += a.memMax * 0.006 * (0.6 + random.nextDouble());
        if (a.mem > a.memHigh && !"memory".equals(f)) {
            a.mem = a.memLow + a.memMax * 0.02 * random.nextDouble(); // garbage collection; a leak frees nothing
        }
        int fiveHundredCode = 500;
        if (f != null) {
            switch (f) {
                case "http-5xx" -> {
                    share5 = Math.max(share5, 0.17 * i + 0.02 * gauss() * i);
                    s.p95Ms += 60 * i;
                    fiveHundredCode = a.ui ? 502 : 500;
                }
                case "memory" -> {
                    a.mem = Math.min(a.memMax * 0.975, a.mem + a.memMax * 0.06);
                    s.cpuPct += 14 * i;
                    s.p95Ms += 320 * i;
                }
                case "cpu" -> {
                    s.cpuPct = lerp(s.cpuPct, 92 + 2 * gauss(), i);
                    s.p95Ms = lerp(s.p95Ms, 1050 + 90 * gauss(), i);
                }
                case "latency" -> {
                    s.p95Ms = lerp(s.p95Ms, 2700 + 220 * gauss(), i);
                    share5 = Math.max(share5, 0.02 * i);
                    fiveHundredCode = 504;
                }
                case "health" -> {
                    share5 = Math.max(share5, i);
                    s.cpuPct = lerp(s.cpuPct, 2, i);
                    a.mem = lerp(a.mem, a.memMax * 0.12, i);
                    s.p95Ms = lerp(s.p95Ms, 4, i);
                    fiveHundredCode = 503;
                    s.down = i >= 0.66;
                }
                default -> {
                }
            }
        }
        s.cpuPct = Math.max(0.5, Math.min(99.5, s.cpuPct));
        s.p95Ms = Math.max(1, s.p95Ms);
        s.memMb = Math.max(1, a.mem);
        s.memMaxMb = a.memMax;
        int total = (int) Math.round(s.rpm * config.tickSeconds() / 60.0);
        s.c5xx = (int) Math.round(total * Math.min(1, share5));
        s.c4xx = Math.min(total - s.c5xx, (int) Math.round(total * share4));
        s.c3xx = Math.min(total - s.c5xx - s.c4xx, (int) Math.round(total * share3));
        s.c2xx = total - s.c5xx - s.c4xx - s.c3xx;
        split(s.codes, s.c2xx, a.ui ? new int[]{200} : new int[]{200, 201, 204}, a.ui ? new double[]{1} : new double[]{0.82, 0.14, 0.04});
        split(s.codes, s.c3xx, new int[]{304}, new double[]{1});
        split(s.codes, s.c4xx, new int[]{400, 404, 409}, new double[]{0.3, 0.55, 0.15});
        split(s.codes, s.c5xx, new int[]{fiveHundredCode, 503}, fiveHundredCode == 503 ? new double[]{1, 0} : new double[]{0.9, 0.1});
        a.history.addLast(s);
        while (a.history.size() > config.windowPoints()) {
            a.history.removeFirst();
        }
        logLines(a, s, live);
    }

    private static void split(Map<Integer, Integer> codes, int count, int[] keys, double[] weights) {
        int left = count;
        for (int k = 0; k < keys.length; k++) {
            int n = k == keys.length - 1 ? left : (int) Math.round(count * weights[k]);
            n = Math.min(n, left);
            if (n > 0) {
                codes.merge(keys[k], n, Integer::sum);
            }
            left -= n;
        }
    }

    private void logLines(AppSim a, Sample s, boolean live) {
        String path = a.ui ? "/index.html" : a.endpoint;
        addLog(a, s.t, "INFO", String.format(Locale.ROOT, "%d requests in %ds, p95 %.0f ms", s.total(), config.tickSeconds(), s.p95Ms));
        if (random.nextInt(3) == 0) {
            addLog(a, s.t, "INFO", "GET " + path + " -> 200 in " + Math.round(s.p95Ms / 3) + " ms");
        }
        if (s.c4xx > 0 && random.nextInt(4) == 0) {
            addLog(a, s.t, "WARN", "GET " + (a.ui ? "/favicon.png" : a.endpoint + "/99999") + " -> 404");
        }
        if (a.fault != null && live) {
            Incident.Triage preview = previewLogs(a);
            if (preview != null && !preview.logs.isEmpty()) {
                for (int k = 0; k < 2; k++) {
                    String line = preview.logs.get(a.faultLog++ % preview.logs.size());
                    String level = line.startsWith("ERROR") ? "ERROR" : line.startsWith("WARN") ? "WARN" : line.startsWith(" ") ? "ERROR" : "INFO";
                    addLog(a, s.t, level, line.replaceFirst("^(ERROR|WARN|INFO)\\s+", ""));
                }
            }
        }
    }

    private Incident.Triage previewLogs(AppSim a) {
        TriageScenarios.Scenario sc = TriageScenarios.build(a.fault, context(a, ruleFor(a.fault), 0));
        Incident.Triage t = new Incident.Triage();
        t.logs.addAll(sc.logs());
        return t;
    }

    private static void addLog(AppSim a, long t, String level, String text) {
        a.logs.addLast(new LogLine(t, level, text));
        while (a.logs.size() > 200) {
            a.logs.removeFirst();
        }
    }

    // ---- The monitoring agent ----------------------------------------------------------------

    @Override
    public void afterPropertiesSet() {
        config = readConfig();
        loadIncidents();
        synchronized (this) {
            syncApps();
        }
        event("info", null, null, "Monitoring agent started: watching " + apps.size() + " apps in " + config.environment() + ".");
        ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "monitoring-agent");
            thread.setDaemon(true);
            return thread;
        });
        ticker.scheduleAtFixedRate(this::tick, config.tickSeconds(), config.tickSeconds(), TimeUnit.SECONDS);
    }

    @Override
    public void destroy() {
        if (ticker != null) {
            ticker.shutdownNow();
        }
    }

    private void tick() {
        try {
            synchronized (this) {
                config = readConfig();
                syncApps();
                long now = System.currentTimeMillis();
                for (AppSim app : apps.values()) {
                    step(app, now, true);
                    evaluate(app);
                }
                lastCheckAt = Instant.now().toString();
            }
        } catch (Exception e) {
            log.warn("Monitoring tick failed: {}", e.getMessage(), e);
        }
    }

    private boolean breached(AppSim app, Rule rule) {
        if (app.history.size() < rule.forPoints()) {
            return false;
        }
        List<Sample> list = new ArrayList<>(app.history);
        for (int k = list.size() - rule.forPoints(); k < list.size(); k++) {
            if (list.get(k).metric(rule.metric()) <= rule.above()) {
                return false;
            }
        }
        return true;
    }

    private void evaluate(AppSim app) {
        Sample last = app.history.peekLast();
        boolean down = last != null && last.down;
        for (Rule rule : config.rules()) {
            boolean firing = breached(app, rule);
            if (down && !"down".equals(rule.metric())) {
                firing = false; // when the app is down, triage the outage, not its symptoms
            }
            Incident current = latest(app.name, rule.id());
            boolean active = current != null && (current.open() || current.firing);
            double value = last == null ? 0 : last.metric(rule.metric());
            if (active) {
                if (firing) {
                    current.peak = Math.max(current.peak, value);
                    current.quietPoints = 0;
                } else if (current.firing && ++current.quietPoints >= 6) {
                    current.firing = false;
                    current.recoveredAt = Instant.now().toString();
                    current.updatedAt = current.recoveredAt;
                    event("recovered", current.id, app.name, rule.title() + " on " + app.name + " is back to normal.");
                    save();
                }
            } else if (firing) {
                open(app, rule, value);
            }
        }
    }

    private Incident latest(String app, String ruleId) {
        for (int k = incidents.size() - 1; k >= 0; k--) {
            Incident inc = incidents.get(k);
            if (inc.app.equals(app) && inc.ruleId.equals(ruleId)) {
                return inc;
            }
        }
        return null;
    }

    private void open(AppSim app, Rule rule, double value) {
        Incident inc = new Incident();
        inc.id = "INC-" + (incidents.stream().mapToInt(x -> Integer.parseInt(x.id.substring(4))).max().orElse(0) + 1);
        inc.app = app.name;
        inc.ruleId = rule.id();
        inc.title = rule.title();
        inc.severity = rule.severity();
        inc.status = Incident.TRIAGING;
        inc.openedAt = Instant.now().toString();
        inc.updatedAt = inc.openedAt;
        inc.metric = rule.metric();
        inc.unit = rule.unit();
        inc.threshold = rule.above();
        inc.value = value;
        inc.peak = value;
        incidents.add(inc);
        event("incident", inc.id, app.name, "Opened " + inc.id + ": " + rule.title().toLowerCase(Locale.ROOT) + " on " + app.name
                + " (" + display(value, rule.unit()) + "). Starting triage.");
        save();
        triage(inc, app, rule);
    }

    private static String display(double v, String unit) {
        if (unit == null || unit.isEmpty()) {
            return v > 0 ? "failing" : "ok";
        }
        return String.format(Locale.ROOT, v >= 100 ? "%.0f%s" : "%.1f%s", v, "ms".equals(unit) ? " ms" : unit);
    }

    private Rule ruleFor(String fault) {
        return config.rules().stream().filter(r -> r.id().equals(fault)).findFirst()
                .orElse(new Rule(fault, fault, "", 0, "", 3, "serious"));
    }

    private TriageScenarios.Context context(AppSim app, Rule rule, double value) {
        // Count since the signal started: the run of samples at the end over the threshold.
        List<Sample> all = new ArrayList<>(app.history);
        int from = all.size();
        while (from > 0 && !rule.metric().isEmpty() && all.get(from - 1).metric(rule.metric()) > rule.above()) {
            from--;
        }
        if (all.size() - from < Math.max(1, rule.forPoints())) {
            from = Math.max(0, all.size() - Math.max(rule.forPoints(), 12));
        }
        List<Sample> window = all.subList(from, all.size());
        long requests = 0, errors = 0;
        Map<Integer, Integer> codes = new TreeMap<>();
        for (Sample s : window) {
            requests += s.total();
            errors += s.c5xx;
            s.codes.forEach((k, v) -> codes.merge(k, v, Integer::sum));
        }
        String top = codes.entrySet().stream().sorted(Map.Entry.<Integer, Integer>comparingByValue().reversed()).limit(5)
                .map(e -> String.format(Locale.ROOT, "%d x%,d", e.getKey(), e.getValue()))
                .reduce((a, b) -> a + ", " + b).orElse("none");
        return new TriageScenarios.Context(app.name, app.stack, app.endpoint, app.profile, config.environment(),
                rule.title(), value, rule.above(), rule.unit(), requests, errors, top,
                (long) window.size() * config.tickSeconds());
    }

    private void triage(Incident inc, AppSim app, Rule rule) {
        TriageScenarios.Scenario sc;
        synchronized (this) {
            sc = TriageScenarios.build(rule.id(), context(app, rule, inc.value));
            inc.status = Incident.TRIAGING;
            inc.triage = new Incident.Triage();
            inc.triage.agent = config.agent();
            inc.triage.startedAt = Instant.now().toString();
        }
        Thread.ofVirtual().name("triage-" + inc.id).start(() -> {
            try {
                for (TriageScenarios.Step step : sc.steps()) {
                    Thread.sleep(1300 + random.nextInt(900));
                    synchronized (this) {
                        if (!incidents.contains(inc)) {
                            return; // reset while triaging
                        }
                        inc.triage.steps.add(new Incident.Step(Instant.now().toString(), step.kind(), step.text()));
                        if ("logs".equals(step.kind())) {
                            inc.triage.logs.addAll(sc.logs());
                        }
                        inc.updatedAt = Instant.now().toString();
                    }
                }
                synchronized (this) {
                    Incident.Triage t = inc.triage;
                    t.summary = sc.summary();
                    t.rootCause = sc.rootCause();
                    t.confidence = sc.confidence();
                    t.impact = sc.impact();
                    t.mitigation = sc.mitigation();
                    t.fix = new ArrayList<>(sc.fix());
                    t.acceptance = new ArrayList<>(sc.acceptance());
                    t.plan = new ArrayList<>(sc.plan());
                    t.storyTitle = sc.storyTitle();
                    t.storyRequirement = storyRequirement(inc, sc);
                    t.finishedAt = Instant.now().toString();
                    inc.status = Incident.AWAITING_DECISION;
                    inc.updatedAt = t.finishedAt;
                    event("triage", inc.id, inc.app, "Triaged " + inc.id + ": " + sc.summary() + " Proposed a story; waiting for a decision.");
                    save();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private String storyRequirement(Incident inc, TriageScenarios.Scenario sc) {
        StringBuilder md = new StringBuilder();
        md.append("## Background\n\nThe monitoring agent opened **").append(inc.id).append("** on **").append(inc.app)
                .append("** (").append(config.environment()).append(") at ").append(inc.openedAt.substring(0, 16).replace('T', ' ')).append(" UTC: ")
                .append(inc.title.toLowerCase(Locale.ROOT)).append(" (").append(display(inc.value, inc.unit));
        if (inc.unit != null && !inc.unit.isEmpty()) {
            md.append(" against a threshold of ").append(display(inc.threshold, inc.unit));
        }
        md.append(").\n\n## What we saw\n\n");
        for (TriageScenarios.Step step : sc.steps()) {
            if (List.of("metrics", "logs", "changes", "code").contains(step.kind())) {
                md.append("- ").append(step.text()).append('\n');
            }
        }
        md.append("\n```\n");
        sc.logs().forEach(l -> md.append(l).append('\n'));
        md.append("```\n\n## Root cause\n\n").append(sc.rootCause()).append("\n\nConfidence: ").append(sc.confidence())
                .append("\n\n## Impact\n\n").append(sc.impact())
                .append("\n\n## Proposed fix\n\n");
        sc.fix().forEach(f -> md.append("- ").append(f).append('\n'));
        md.append("\n## Acceptance criteria\n\n");
        sc.acceptance().forEach(a -> md.append("- ").append(a).append('\n'));
        md.append("\n## Plan\n\n");
        for (int k = 0; k < sc.plan().size(); k++) {
            md.append(k + 1).append(". ").append(sc.plan().get(k)).append('\n');
        }
        md.append("\nMitigation until this ships: ").append(sc.mitigation()).append('\n');
        return md.toString();
    }

    // ---- Actions ----------------------------------------------------------------------------

    public synchronized Map<String, Object> setFault(String appName, String fault, String persona) {
        AppSim app = app(appName);
        String f = fault == null || fault.isBlank() ? null : fault.trim();
        if (f != null && !FAULTS.contains(f)) {
            throw ApiException.badRequest("Unknown problem: " + f + ". Use one of " + FAULTS);
        }
        if (f == null && app.fault != null) {
            event("info", null, app.name, "Simulation: " + label(app.fault) + " on " + app.name + " stopped.");
            if ("memory".equals(app.fault) || "health".equals(app.fault)) {
                app.mem = app.memLow; // restarted
            }
        } else if (f != null) {
            event("info", null, app.name, "Simulation: " + label(f) + " started on " + app.name + ".");
        }
        app.fault = f;
        app.faultSince = app.tick;
        app.faultBy = persona;
        app.faultLog = 0;
        return summary(app, true);
    }

    private static String label(String fault) {
        return switch (fault) {
            case "http-5xx" -> "a spike of 5xx errors";
            case "memory" -> "a memory leak";
            case "cpu" -> "high CPU";
            case "latency" -> "slow responses";
            case "health" -> "an outage";
            default -> fault;
        };
    }

    public synchronized Incident retriage(String id) {
        Incident inc = incident(id);
        if (!Incident.AWAITING_DECISION.equals(inc.status) && !Incident.DISMISSED.equals(inc.status)) {
            throw ApiException.conflict(inc.id + " is " + inc.status.replace('_', ' ') + "; it can't be triaged again now");
        }
        AppSim app = app(inc.app);
        inc.dismissReason = null;
        inc.closedAt = null;
        event("triage", inc.id, inc.app, "Triaging " + inc.id + " again.");
        triage(inc, app, ruleFor(inc.ruleId));
        save();
        return inc;
    }

    public synchronized Incident dismiss(String id, String persona, String reason) {
        Incident inc = incident(id);
        if (!Incident.AWAITING_DECISION.equals(inc.status)) {
            throw ApiException.conflict(inc.id + " is " + inc.status.replace('_', ' '));
        }
        inc.status = Incident.DISMISSED;
        inc.decidedBy = persona;
        inc.dismissReason = reason == null || reason.isBlank() ? null : reason.trim();
        inc.closedAt = Instant.now().toString();
        inc.updatedAt = inc.closedAt;
        event("info", inc.id, inc.app, inc.id + " dismissed" + (inc.dismissReason == null ? "." : ": " + inc.dismissReason));
        save();
        return inc;
    }

    /**
     * Turns the agent's proposal into a story. With Jira configured, the issue is created in the
     * given project and the factory workflow reads it; otherwise the workflow is created in demo
     * mode with the next free key in that project.
     */
    public Incident createStory(String id, String projectKey, String title, String requirement, String persona) {
        Incident inc;
        synchronized (this) {
            inc = incident(id);
            if (!Incident.AWAITING_DECISION.equals(inc.status)) {
                throw ApiException.conflict(inc.id + " is " + inc.status.replace('_', ' ') + "; only a triaged incident can become a story");
            }
        }
        String project = projectKey == null ? "" : projectKey.trim().toUpperCase(Locale.ROOT);
        if (!PROJECT.matcher(project).matches()) {
            throw ApiException.badRequest("Enter a Jira project key, like DEMO");
        }
        String storyTitle = title == null || title.isBlank() ? inc.triage.storyTitle : title.trim();
        String body = requirement == null || requirement.isBlank() ? inc.triage.storyRequirement : requirement.trim();
        Workflow wf;
        String jiraUrl = null;
        if (jira.configured()) {
            String key = jira.createIssue(project, storyTitle, body + "\n\nCreated by the AIDLC monitoring agent from " + inc.id + ".");
            jiraUrl = jira.browseUrl(key);
            wf = workflows.create(key, null, null, persona);
        } else {
            String key = workflows.nextFreeKey(project);
            wf = workflows.create(key, storyTitle, "# " + key + ": " + storyTitle + "\n\n" + body, persona);
        }
        synchronized (this) {
            inc.status = Incident.STORY_CREATED;
            inc.storyKey = wf.key;
            inc.storyUrl = "/workflows/" + wf.key;
            inc.jiraUrl = jiraUrl;
            inc.decidedBy = persona;
            inc.closedAt = Instant.now().toString();
            inc.updatedAt = inc.closedAt;
            event("story", inc.id, inc.app, "Story " + wf.key + " created from " + inc.id
                    + (jiraUrl == null ? " (demo mode, not in Jira)." : " in Jira."));
            save();
        }
        return inc;
    }

    /** For Reset demo: forget incidents and simulated problems. */
    public synchronized int reset() {
        int removed = incidents.size();
        incidents.clear();
        events.clear();
        apps.clear();
        syncApps();
        save();
        event("info", null, null, "Reset: incidents cleared and every app back to normal.");
        return removed;
    }

    // ---- Views ------------------------------------------------------------------------------

    public synchronized Map<String, Object> overview() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("environment", config.environment());
        result.put("tickSeconds", config.tickSeconds());
        result.put("simulated", true);
        result.put("appSource", config.appSource());
        result.put("faults", FAULTS);
        result.put("jiraConfigured", jira.configured());
        Map<String, Object> agent = new LinkedHashMap<>();
        var def = packs.pack().agents().get(config.agent());
        agent.put("id", config.agent());
        agent.put("name", def == null ? "Monitoring agent" : def.name());
        agent.put("description", def == null ? "" : def.description());
        agent.put("persona", def == null ? "devops" : def.persona());
        List<String> triaging = incidents.stream().filter(i -> Incident.TRIAGING.equals(i.status)).map(i -> i.id).toList();
        agent.put("status", triaging.isEmpty() ? "watching" : "triaging");
        agent.put("triaging", triaging);
        agent.put("lastCheckAt", lastCheckAt);
        agent.put("appsWatched", apps.size());
        agent.put("rules", config.rules());
        agent.put("events", new ArrayList<>(events));
        result.put("agent", agent);
        result.put("apps", apps.values().stream().map(a -> summary(a, false)).toList());
        List<Incident> list = new ArrayList<>(incidents);
        list.sort(Comparator.comparing((Incident i) -> i.openedAt).reversed());
        result.put("incidents", list);
        return result;
    }

    public synchronized Map<String, Object> appDetail(String name) {
        return summary(app(name), true);
    }

    public synchronized Incident get(String id) {
        return incident(id);
    }

    private Map<String, Object> summary(AppSim a, boolean detail) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", a.name);
        m.put("stack", a.stack);
        m.put("kind", a.ui ? "ui" : "service");
        m.put("notes", a.notes);
        m.put("endpoint", a.endpoint);
        m.put("fault", a.fault);
        Sample last = a.history.peekLast();
        boolean degraded = config.rules().stream().anyMatch(r -> !"down".equals(r.metric()) && breached(a, r));
        String health = last != null && last.down ? "DOWN" : degraded ? "DEGRADED" : "UP";
        m.put("health", health);
        int up = last != null && last.down ? 0 : a.instances;
        m.put("instances", a.instances);
        m.put("instancesUp", up);
        Map<String, Object> check = new LinkedHashMap<>();
        check.put("path", a.ui ? "GET /" : "GET /actuator/health");
        check.put("code", last != null && last.down ? 503 : 200);
        check.put("status", health);
        check.put("ms", last == null ? 0 : last.down ? 5000 : Math.round(Math.max(2, last.p95Ms / 12)));
        check.put("at", last == null ? null : Instant.ofEpochMilli(last.t).toString());
        m.put("healthCheck", check);
        if (last != null) {
            Map<String, Object> now = new LinkedHashMap<>();
            now.put("rpm", Math.round(last.rpm));
            now.put("errorRate", round(last.errorRate(), 2));
            now.put("p95Ms", Math.round(last.p95Ms));
            now.put("cpuPct", round(last.cpuPct, 1));
            now.put("memMb", Math.round(last.memMb));
            now.put("memMaxMb", Math.round(last.memMaxMb));
            now.put("memoryPct", round(last.memoryPct(), 1));
            m.put("now", now);
        }
        Map<String, List<Object>> series = new LinkedHashMap<>();
        for (String key : List.of("t", "rpm", "errorRate", "p95Ms", "cpuPct", "memoryPct", "c2xx", "c3xx", "c4xx", "c5xx")) {
            series.put(key, new ArrayList<>());
        }
        for (Sample s : a.history) {
            series.get("t").add(s.t);
            series.get("rpm").add(Math.round(s.rpm));
            series.get("errorRate").add(round(s.errorRate(), 2));
            series.get("p95Ms").add(Math.round(s.p95Ms));
            series.get("cpuPct").add(round(s.cpuPct, 1));
            series.get("memoryPct").add(round(s.memoryPct(), 1));
            series.get("c2xx").add(s.c2xx);
            series.get("c3xx").add(s.c3xx);
            series.get("c4xx").add(s.c4xx);
            series.get("c5xx").add(s.c5xx);
        }
        m.put("series", series);
        m.put("openIncidents", incidents.stream().filter(i -> i.app.equals(a.name) && (i.open() || i.firing)).map(i -> i.id).toList());
        if (detail) {
            Map<Integer, Integer> codes = new TreeMap<>();
            a.history.forEach(s -> s.codes.forEach((k, v) -> codes.merge(k, v, Integer::sum)));
            List<Map<String, Object>> codeList = new ArrayList<>();
            codes.forEach((k, v) -> codeList.add(Map.of("code", k, "count", v, "class", (k / 100) + "xx")));
            m.put("codes", codeList);
            List<Map<String, Object>> logs = new ArrayList<>();
            a.logs.forEach(l -> logs.add(Map.of("t", l.t(), "level", l.level(), "text", l.text())));
            m.put("logs", logs);
        }
        return m;
    }

    private static double round(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }

    private AppSim app(String name) {
        AppSim app = apps.get(name);
        if (app == null) {
            throw ApiException.notFound("No app " + name + " in " + config.appSource());
        }
        return app;
    }

    private Incident incident(String id) {
        return incidents.stream().filter(i -> i.id.equalsIgnoreCase(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("No incident " + id));
    }

    private void event(String kind, String incidentId, String app, String text) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("at", Instant.now().toString());
        e.put("kind", kind);
        e.put("incident", incidentId);
        e.put("app", app);
        e.put("text", text);
        events.addFirst(e);
        while (events.size() > 40) {
            events.removeLast();
        }
    }

    // ---- Storage ----------------------------------------------------------------------------

    private Path file() {
        return paths.dataDir().resolve("monitoring").resolve("incidents.json");
    }

    private void loadIncidents() {
        Path file = file();
        if (!Files.exists(file)) {
            return;
        }
        try {
            List<Incident> loaded = Json.MAPPER.readValue(file.toFile(), new TypeReference<List<Incident>>() { });
            for (Incident inc : loaded) {
                if (Incident.TRIAGING.equals(inc.status)) {
                    inc.status = Incident.DISMISSED; // the API stopped mid-triage
                    inc.dismissReason = "Triage was interrupted by a restart. Run it again.";
                }
                inc.firing = false; // telemetry restarts clean
            }
            incidents.addAll(loaded);
        } catch (Exception e) {
            log.warn("Cannot read {}: {}", file, e.getMessage());
        }
    }

    private synchronized void save() {
        try {
            FileUtil.write(file(), Json.pretty(incidents));
        } catch (Exception e) {
            log.warn("Cannot save incidents: {}", e.getMessage());
        }
    }
}
