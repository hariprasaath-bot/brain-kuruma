package com.aidlc.wm.monitoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the (simulated) monitoring agent finds for each kind of signal. The wording follows the
 * incident-triage skill: signal, impact, evidence, root cause with confidence, mitigation, fix,
 * plan and a story draft. Every name comes from the app's {@link Profile}, so the text fits the
 * app's own domain (block rules, indicators, orders...).
 */
final class TriageScenarios {

    private TriageScenarios() {
    }

    /**
     * How the app talks about itself. entity: the main domain class (BlockRule); noun: what people
     * call it (block rule); field/method: a value that can be missing and the method reading it;
     * source: where records come from; dependency/call: a downstream system and the call to it
     * (for a UI, dependency is the API host behind its proxy); pkg: the Java package.
     */
    record Profile(String entity, String noun, String field, String method, String source,
                   String dependency, String call, String pkg) {
    }

    /** What the agent knows when it starts: the app, the rule and the traffic since the signal started. */
    record Context(String app, String stack, String endpoint, Profile p, String environment,
                   String ruleTitle, double value, double threshold, String unit,
                   long requests, long errors5xx, String topCodes, long windowSeconds) {

        boolean ui() {
            String s = stack == null ? "" : stack.toLowerCase(Locale.ROOT);
            return s.contains("html") || s.contains("angular") || s.contains("react") || s.contains("vue");
        }
    }

    record Step(String kind, String text) {
    }

    record Scenario(List<Step> steps, List<String> logs, String summary, String rootCause, String confidence,
                    String impact, String mitigation, List<String> fix, List<String> acceptance, List<String> plan,
                    String storyTitle) {
    }

    static Scenario build(String signal, Context c) {
        return switch (signal) {
            case "http-5xx" -> c.ui() ? uiErrors(c) : serverErrors(c);
            case "memory" -> c.ui() ? uiMemory(c) : memoryLeak(c);
            case "cpu" -> c.ui() ? uiCpu(c) : hotEndpoint(c);
            case "latency" -> c.ui() ? uiLatency(c) : slowDependency(c);
            case "health" -> c.ui() ? uiDown(c) : crashLoop(c);
            default -> generic(c);
        };
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static String an(String noun) {
        return ("aeiou".indexOf(noun.isEmpty() ? 'x' : Character.toLowerCase(noun.charAt(0))) >= 0 ? "an " : "a ") + noun;
    }

    private static String plural(String noun) {
        return noun.endsWith("s") ? noun : noun.endsWith("y") ? noun.substring(0, noun.length() - 1) + "ies" : noun + "s";
    }

    private static String signalLine(Context c) {
        if (c.unit() == null || c.unit().isEmpty()) {
            return c.ruleTitle() + " on " + c.app() + " (" + c.environment() + ").";
        }
        return c.ruleTitle() + " on " + c.app() + ": " + fmt(c.value()) + c.unit() + " against a threshold of "
                + fmt(c.threshold()) + c.unit() + ", for three checks in a row.";
    }

    private static String trafficLine(Context c) {
        return String.format(Locale.ROOT, "%,d requests since the signal started %d s ago, %,d of them answered 5xx. Status codes: %s.",
                c.requests(), c.windowSeconds(), c.errors5xx(), c.topCodes());
    }

    private static List<Step> steps(Context c, String metrics, String logs, String changes, String code, String cause) {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("signal", signalLine(c)));
        steps.add(new Step("metrics", trafficLine(c) + " " + metrics));
        steps.add(new Step("logs", logs));
        steps.add(new Step("changes", changes));
        steps.add(new Step("code", code));
        steps.add(new Step("cause", cause));
        steps.add(new Step("plan", "Drafted a fix plan and a story for the factory. Waiting for you to decide."));
        return steps;
    }

    // ---- Services --------------------------------------------------------------------------

    private static Scenario serverErrors(Context c) {
        Profile p = c.p();
        String e = p.entity(), n = p.noun(), ns = plural(n), ep = c.endpoint(), f = p.field(), m = p.method();
        List<String> logs = List.of(
                "ERROR o.a.c.c.C.[dispatcherServlet] Servlet.service() threw exception",
                "java.lang.NullPointerException: Cannot invoke \"" + m + "()\" because \"this." + f + "\" is null",
                "    at " + p.pkg() + ".domain." + e + "." + m + "(" + e + ".java:41)",
                "    at " + p.pkg() + ".service." + e + "Service.toView(" + e + "Service.java:88)",
                "    at " + p.pkg() + ".api." + e + "Controller.get(" + e + "Controller.java:33)",
                "WARN  GET " + ep + "/1187 -> 500 in 14 ms",
                "WARN  GET " + ep + " -> 500 in 22 ms",
                "INFO  " + p.source() + ": imported 312 " + ns + " (validation: skipped)");
        return new Scenario(
                steps(c,
                        "Errors are on GET " + ep + "/{id} and GET " + ep + ". Writes are fine.",
                        "Grouped the logs (simulated): almost every 500 is the same NullPointerException in "
                                + e + "." + m + "(), and every failing id was created by " + p.source() + ".",
                        "No deployment of " + c.app() + " in the last 24 hours. " + capital(p.source()) + " loaded 312 " + ns
                                + " at 02:00, just before the errors started. Data changed, not code.",
                        "Read " + e + "." + m + "(): it uses " + f + " with no null check. The REST API validates "
                                + f + " with @NotNull, but " + p.source() + " writes " + ns
                                + " straight to the store and skips validation.",
                        "Root cause found (High confidence): " + ns + " from " + p.source() + " with no " + f + " make " + m + "() throw."),
                logs,
                "Reads of " + ns + " created by " + p.source() + " fail with 500, because those " + ns + " have no " + f + ".",
                capital(ns) + " from " + p.source() + " can have a null " + f + ". Reading one calls " + e + "." + m
                        + "(), which throws a NullPointerException that the API answers with 500.",
                "High: every error has the same stack trace, and every failing id came from " + p.source() + ".",
                "About " + fmt(c.value()) + "% of " + n + " reads fail; people can't open the affected " + ns + ".",
                "Quarantine the " + ns + " with no " + f + ", or re-run " + p.source() + " with validation on.",
                List.of("Validate " + ns + " in " + e + "Service, so every path rejects a missing " + f + ", not just the REST API.",
                        "Answer " + an(n) + " with bad data with a clear 422 instead of a NullPointerException.",
                        "Make " + p.source() + " report the records it rejects."),
                List.of("GET " + ep + "/{id} never answers 500 for " + an(n) + " with no " + f + ".",
                        capital(p.source()) + " rejects records with no " + f + " and lists them in its report.",
                        "A test covers " + an(n) + " with a null " + f + ", through the API and through " + p.source() + ".",
                        "With the same traffic, the 5xx rule stays quiet for 24 hours after release."),
                List.of("Write a failing test: read " + an(n) + " with a null " + f + " through GET " + ep + "/{id}.",
                        "Move validation into " + e + "Service and map the error to 422 in the exception handler.",
                        "Add the check and the rejected-records report to " + p.source() + ".",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch the 5xx rate on " + c.app() + " for 24 hours."),
                "Fix 500 errors when reading " + ns + " with no " + f);
    }

    private static Scenario memoryLeak(Context c) {
        Profile p = c.p();
        String e = p.entity(), n = p.noun(), ns = plural(n);
        List<String> logs = List.of(
                "WARN  [GC] Pause Young (G1 Evacuation Pause) 868M->851M(1024M) 94.211ms",
                "WARN  [GC] Pause Full (G1 Compaction Pause) 1010M->992M(1024M) 1840.502ms",
                "WARN  GC overhead: 34% of time spent in GC over the last 60 s",
                "INFO  " + e + "Service: 412,880 " + ns + " held in memory",
                "WARN  Heap after GC is 97% of max; only 2% was freed",
                "ERROR java.lang.OutOfMemoryError: Java heap space (on instance 2, 03:12)");
        return new Scenario(
                steps(c,
                        "Heap grows steadily and garbage collection frees almost nothing. Latency rises as GC pauses get longer.",
                        "Grouped the logs (simulated): long full-GC pauses, GC overhead above 30%, and one OutOfMemoryError on instance 2.",
                        "No deployment in the last 24 hours. Traffic is normal, so the growth is not load; " + p.source() + " keeps adding " + ns + ".",
                        "Read " + e + "Service: it caches every " + n + " in a ConcurrentHashMap that is never trimmed, even after a "
                                + n + " expires. The heap grows with every new " + n + ".",
                        "Root cause found (High confidence): an unbounded in-memory cache in " + e + "Service."),
                logs,
                c.app() + " is running out of memory because every " + n + " stays in the heap.",
                e + "Service caches every " + n + " in an in-memory map that is never trimmed. Heap use grows with "
                        + "each new " + n + ", garbage collection can't free it, and the JVM ends in OutOfMemoryError.",
                "High: the heap after GC only grows, and the map size matches the " + n + " count.",
                "GC pauses of up to 1.8 s make requests slow; when the heap is full the instance crashes and restarts.",
                "Rolling restart of " + c.app() + " buys a few hours. Raising -Xmx only delays it.",
                List.of("Bound the " + n + " cache (size and time-to-live) and keep the full set in the database.",
                        "Evict " + ns + " when they expire.",
                        "Start the JVM with -XX:+HeapDumpOnOutOfMemoryError, and alert on heap-after-GC, not only heap used."),
                List.of("Heap after GC stays flat during a 1-hour load test that adds " + ns + " every second.",
                        "Expired " + ns + " leave memory.",
                        "The JVM writes a heap dump on OutOfMemoryError.",
                        "With the same traffic, the memory rule stays quiet for 24 hours after release."),
                List.of("Reproduce: a load test that adds " + ns + " for an hour and records heap after GC.",
                        "Replace the unbounded map with a bounded cache backed by the repository.",
                        "Add the JVM flags and the heap-after-GC alert.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch memory on " + c.app() + " for 24 hours."),
                "Stop " + c.app() + " running out of memory: bound the " + n + " cache");
    }

    private static Scenario hotEndpoint(Context c) {
        Profile p = c.p();
        String e = p.entity(), n = p.noun(), ns = plural(n), ep = c.endpoint();
        List<String> logs = List.of(
                "WARN  Slow request: GET " + ep + " took 2,140 ms (182,480 rows)",
                "WARN  Slow request: GET " + ep + " took 1,980 ms (182,481 rows)",
                "WARN  Tomcat thread pool busy: 188 of 200 threads",
                "INFO  GET " + ep + " called 41 times a second (portal polling)",
                "INFO  " + e + "Service.findAll sorted 182,480 items");
        return new Scenario(
                steps(c,
                        "CPU went over 85% on both instances, while request count is normal. GET " + ep + " is 9% of requests but 80% of CPU time.",
                        "Grouped the logs (simulated): slow-request warnings, all for GET " + ep + ", each returning more than 180,000 rows.",
                        "No deployment. The " + n + " count has doubled this month, and the portal polls the list every 5 seconds per open tab.",
                        "Read " + e + "Service.findAll(): it copies and sorts every " + n + " on each call, and the controller returns them all. There is no paging.",
                        "Root cause found (High confidence): GET " + ep + " returns and sorts the whole list on every call."),
                logs,
                "CPU is high because GET " + ep + " returns and sorts every " + n + " on each call.",
                "GET " + ep + " has no paging: " + e + "Service.findAll() copies and sorts every " + n
                        + " on each call. The portal polls it every few seconds, so CPU grows with the number of " + ns + ".",
                "High: CPU time follows the calls to GET " + ep + ", and each call returns the full list.",
                "Slow screens for analysts; if the thread pool fills up, other requests queue too.",
                "Scale out " + c.app() + " to 4 instances for now, and slow the portal's polling.",
                List.of("Page GET " + ep + " (page and size, default 50) and sort and filter in the database, not in memory.",
                        "Let the portal fetch only the page it shows, and poll less often.",
                        "Alert on p95 latency per endpoint, not only per app."),
                List.of("GET " + ep + " returns at most 50 " + ns + " by default, with page and size parameters.",
                        "p95 of GET " + ep + " stays under 200 ms with 1,000,000 " + ns + ".",
                        "The portal list still works, with paging controls.",
                        "With the same traffic, the CPU rule stays quiet for 24 hours after release."),
                List.of("Write a performance test with 1,000,000 " + ns + " against GET " + ep + ".",
                        "Add paging to the endpoint and the service; sort and filter in the database.",
                        "Update the portal list to request pages.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch CPU on " + c.app() + " for 24 hours."),
                "Add paging to GET " + ep + " to bring CPU down");
    }

    private static Scenario slowDependency(Context c) {
        Profile p = c.p();
        String n = p.noun(), ns = plural(n), dep = p.dependency(), call = p.call();
        List<String> logs = List.of(
                "WARN  HTTP call to " + dep + " " + call + " took 2,870 ms",
                "WARN  HTTP call to " + dep + " " + call + " took 3,120 ms",
                "WARN  Tomcat thread pool busy: 200 of 200 threads, 64 requests queued",
                "ERROR POST " + c.endpoint() + " -> 504 after 30,000 ms",
                "INFO  " + dep + " status: degraded performance since 09:40");
        return new Scenario(
                steps(c,
                        "p95 latency is over 1.5 s on every endpoint, even GET ones that don't call anything. A few requests time out with 504.",
                        "Grouped the logs (simulated): calls to " + dep + " take about 3 s, and the Tomcat thread pool is full.",
                        "No deployment of " + c.app() + ". " + dep + " reports degraded performance since 09:40.",
                        "Read the client for " + dep + ": " + call + " has no timeout and runs on the request thread, so each slow call holds a thread.",
                        "Root cause found (Medium confidence): a slow dependency with no timeout fills the thread pool."),
                logs,
                c.app() + " is slow because calls to " + dep + " take 3 s and have no timeout.",
                dep + " is slow, and " + c.app() + " calls it with no timeout on the request thread. "
                        + "Slow calls hold all 200 threads, so every other request queues behind them.",
                "Medium: the timing matches " + dep + "'s slowdown; a thread dump during the next spike would confirm it.",
                "Every endpoint is slow, not just the ones that call " + dep + "; retries may send the same " + n + " twice.",
                "Ask the " + dep + " team for an ETA; temporarily raise the thread pool.",
                List.of("Set connect and read timeouts (for example 800 ms and 2 s) on the " + dep + " client.",
                        "Add a circuit breaker and move the call to a queue, so a slow " + dep + " fails fast instead of holding threads.",
                        "Make the call idempotent, so a retry never applies the same " + n + " twice."),
                List.of("A call to " + dep + " never takes longer than its timeout.",
                        "When " + dep + " is down, other endpoints keep their normal latency.",
                        "Sending the same " + n + " twice has the same effect as once.",
                        "With the same traffic, the latency rule stays quiet for 24 hours after release."),
                List.of("Write a test with a slow fake " + dep + " and measure other endpoints.",
                        "Add timeouts, a circuit breaker and an idempotency key to the " + dep + " client.",
                        "Show a clear '" + dep + " unavailable' state for the " + ns + " it affects.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch p95 latency on " + c.app() + " for 24 hours."),
                "Protect " + c.app() + " from a slow " + dep + " with timeouts and a circuit breaker");
    }

    private static Scenario crashLoop(Context c) {
        List<String> logs = List.of(
                "WARN  readiness probe failed: GET /actuator/health -> connection refused",
                "ERROR container " + c.app() + "-2 exited with code 137 (OOMKilled)",
                "ERROR container " + c.app() + "-1 exited with code 137 (OOMKilled)",
                "INFO  JVM started with -Xmx1024m; container memory limit 768Mi",
                "WARN  Back-off restarting failed container (restart 6)");
        return new Scenario(
                steps(c,
                        "Both instances stopped answering at the same time. Every request gets 503 from the load balancer.",
                        "Grouped the logs (simulated): both containers were killed with exit code 137 (out of memory) and keep restarting.",
                        "Yesterday's infrastructure change lowered the container memory limit from 1.5 Gi to 768 Mi. The JVM still asks for a 1 Gi heap.",
                        "Read the deployment config: -Xmx1024m is hard-coded, so the JVM can grow past the container limit and the kernel kills it.",
                        "Root cause found (High confidence): the heap size is larger than the container memory limit."),
                logs,
                c.app() + " is down: its containers are killed for using more memory than the new limit allows.",
                "The container memory limit was lowered to 768 Mi, but the JVM is started with -Xmx1024m. "
                        + "Once the heap passes the limit, the kernel kills the container (exit 137) and it restarts in a loop.",
                "High: exit code 137 on both instances, starting right after the limit change.",
                "Full outage: every request to " + c.app() + " fails with 503.",
                "Put the container memory limit back to 1.5 Gi now; that brings the service back.",
                List.of("Size the heap from the container: -XX:MaxRAMPercentage=75 instead of a fixed -Xmx.",
                        "Add a startup probe so slow starts aren't killed by the readiness probe.",
                        "Check JVM settings against container limits in the deploy pipeline."),
                List.of("The JVM heap is at most 75% of the container memory limit, whatever the limit is.",
                        "Deploying with a limit smaller than the minimum heap fails in the pipeline, not in production.",
                        c.app() + " starts and stays healthy with a 768 Mi limit under normal traffic.",
                        "The health rule stays quiet for 24 hours after release."),
                List.of("Reproduce locally: run the container with a 768 Mi limit and a 1 Gi heap.",
                        "Replace -Xmx with MaxRAMPercentage and add the startup probe.",
                        "Add a pipeline check of JVM flags against container limits.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch health and memory on " + c.app() + " for 24 hours."),
                "Size the " + c.app() + " heap from its container limit to stop the crash loop");
    }

    // ---- UIs (static sites, single-page apps) -----------------------------------------------

    private static Scenario uiErrors(Context c) {
        String backend = c.p().dependency();
        String host = backend.contains(":") ? backend.substring(0, backend.indexOf(':')) : backend;
        String api = c.endpoint();
        List<String> logs = List.of(
                "ERROR [proxy] connect() failed (111: Connection refused) while connecting to upstream, upstream: \"http://" + host + ":8081/api/\"",
                "WARN  GET " + api + " -> 502 in 3 ms",
                "WARN  GET " + api + "/1042 -> 502 in 2 ms",
                "INFO  GET /index.html -> 200 in 1 ms",
                "INFO  config: upstream " + host + ":8081 (unchanged since release 41)");
        return new Scenario(
                steps(c,
                        "Static files load fine; every /api call through the site's proxy fails. The pages open but show no data.",
                        "Grouped the logs (simulated): the proxy can't connect to its upstream at " + host + ":8081.",
                        host + " moved to " + backend + " in this morning's release; the proxy config of " + c.app() + " still points to port 8081.",
                        "Read the proxy config in " + c.app() + ": the upstream host and port are hard-coded.",
                        "Root cause found (High confidence): the proxy points to " + host + "'s old port."),
                logs,
                "Screens in " + c.app() + " show no data because its proxy sends API calls to the wrong port.",
                host + " moved to " + backend + ", but " + c.app() + "'s proxy config hard-codes port 8081, so every /api call gets 502.",
                "High: connection refused on the old port, starting with the " + host + " release.",
                "The portal opens, but every list and details screen is empty or shows an error.",
                "Point the proxy at " + backend + " and reload it.",
                List.of("Read the API address from the environment instead of hard-coding it.",
                        "Add a smoke test after each release that loads one screen with data.",
                        "Alert on 5xx from the proxy separately from static files."),
                List.of("The API address comes from configuration per environment.",
                        "A post-release smoke test fails if a screen can't load its data.",
                        "The 5xx rule stays quiet for 24 hours after release."),
                List.of("Move the upstream address into environment config.",
                        "Add the smoke test to the deploy pipeline.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch 5xx on " + c.app() + " for 24 hours."),
                "Read the API address of " + c.app() + " from configuration");
    }

    private static Scenario uiMemory(Context c) {
        return simpleUi(c, "Memory of the web server grows steadily while traffic is flat.",
                List.of("WARN  /var/log/nginx/access.log is 1.9 GB (tmpfs)", "WARN  container memory 112Mi of 128Mi",
                        "INFO  logrotate: not installed in image"),
                "access logs are written to an in-memory filesystem and never rotated, so they fill the container's memory.",
                "Ship access logs to stdout instead of a file, or rotate them.",
                "Write access logs of " + c.app() + " to stdout");
    }

    private static Scenario uiCpu(Context c) {
        return simpleUi(c, "CPU of the web server is high for normal traffic.",
                List.of("WARN  gzip: compressing main.js (4.8 MB) on every request", "INFO  Cache-Control: no-store on /assets/*",
                        "INFO  412 requests a second for /assets/main.js"),
                "assets are sent with no-store, so browsers download them on every screen, and the server compresses the 4.8 MB bundle each time.",
                "Serve pre-compressed assets with long cache headers, and split the bundle.",
                "Cache and pre-compress the static assets of " + c.app());
    }

    private static Scenario uiLatency(Context c) {
        return simpleUi(c, "Screens load slowly; the HTML is fast but assets take seconds.",
                List.of("WARN  CDN cache hit ratio 4%", "INFO  asset URLs carry ?v=<timestamp> on every build",
                        "WARN  GET /assets/main.js -> 200 in 2,410 ms"),
                "every build adds a new timestamp to asset URLs, so the CDN cache is always cold.",
                "Use content hashes in file names instead of a timestamp query string.",
                "Use content-hashed asset names in " + c.app() + " so the CDN can cache them");
    }

    private static Scenario uiDown(Context c) {
        return simpleUi(c, "The health check of the site fails: GET / answers 404.",
                List.of("ERROR open() \"/usr/share/nginx/html/index.html\" failed (2: No such file or directory)",
                        "INFO  image built from release 42: 0 files copied to /usr/share/nginx/html"),
                "the last image was built without the site files: the build step copied an empty folder.",
                "Fail the image build when the site folder is empty, and smoke-test the image before release.",
                "Stop releasing an empty " + c.app() + " image");
    }

    private static Scenario simpleUi(Context c, String metrics, List<String> logs, String cause, String fix, String title) {
        return new Scenario(
                steps(c, metrics,
                        "Grouped the logs (simulated): " + logs.get(0).replaceFirst("^\\w+\\s+", "") + ".",
                        "No code change to " + c.app() + " in the last 24 hours; the change is in how it is built or served.",
                        "Read the web server and build config of " + c.app() + ".",
                        "Root cause found (Medium confidence): " + cause),
                logs, c.ruleTitle() + " on " + c.app() + ": " + cause, capital(cause),
                "Medium: it explains the symptoms; checking the config in the running container would confirm it.",
                "Analysts using " + c.app() + " see slow or broken screens.",
                "Roll back to the previous image if it gets worse.",
                List.of(fix, "Add a check to the release pipeline so this can't ship again."),
                List.of("The cause above is fixed and covered by a pipeline check.",
                        "The " + c.ruleTitle().toLowerCase(Locale.ROOT) + " rule stays quiet for 24 hours after release."),
                List.of("Reproduce it with the current image.", "Apply the fix and add the pipeline check.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch " + c.app() + " for 24 hours."),
                title);
    }

    private static Scenario generic(Context c) {
        return simpleUi(c, "The metric moved without a matching change in traffic.", List.of("INFO  no matching log lines"),
                "not determined; more data is needed.", "Collect more data before changing anything.",
                "Investigate " + c.ruleTitle().toLowerCase(Locale.ROOT) + " on " + c.app());
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
