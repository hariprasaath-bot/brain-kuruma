package com.aidlc.wm.monitoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the (simulated) monitoring agent finds for each kind of signal. The wording follows the
 * incident-triage skill: signal, impact, evidence, root cause with confidence, mitigation, fix,
 * plan and a story draft. Names come from the app's catalog entry, so the text fits the app.
 */
final class TriageScenarios {

    private TriageScenarios() {
    }

    /** What the agent knows when it starts: the app, the rule and the last five minutes. */
    record Context(String app, String stack, String endpoint, String entity, String environment,
                   String ruleTitle, double value, double threshold, String unit,
                   long requests, long errors5xx, String topCodes, long windowSeconds) {

        boolean ui() {
            String s = stack == null ? "" : stack.toLowerCase(Locale.ROOT);
            return s.contains("html") || s.contains("angular") || s.contains("react") || s.contains("vue");
        }

        String lower() {
            return entity.toLowerCase(Locale.ROOT);
        }
    }

    record Step(String kind, String text) {
    }

    record Scenario(List<Step> steps, List<String> logs, String summary, String rootCause, String confidence,
                    String impact, String mitigation, List<String> fix, List<String> acceptance, List<String> plan,
                    String storyTitle) {
    }

    static Scenario build(String signal, Context c) {
        Scenario s = switch (signal) {
            case "http-5xx" -> c.ui() ? uiErrors(c) : serverErrors(c);
            case "memory" -> c.ui() ? uiMemory(c) : memoryLeak(c);
            case "cpu" -> c.ui() ? uiCpu(c) : hotEndpoint(c);
            case "latency" -> c.ui() ? uiLatency(c) : slowDependency(c);
            case "health" -> c.ui() ? uiDown(c) : crashLoop(c);
            default -> generic(c);
        };
        return s;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.1f", v);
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
        String e = c.entity(), l = c.lower(), ep = c.endpoint();
        List<String> logs = List.of(
                "ERROR o.a.c.c.C.[dispatcherServlet] Servlet.service() threw exception",
                "java.lang.NullPointerException: Cannot invoke \"java.math.BigDecimal.multiply(java.math.BigDecimal)\" because \"this.unitPrice\" is null",
                "    at " + pkg(c) + ".domain." + e + "Item.total(" + e + "Item.java:13)",
                "    at " + pkg(c) + ".domain." + e + ".total(" + e + ".java:17)",
                "    at " + pkg(c) + ".api." + e + "Controller.get(" + e + "Controller.java:33)",
                "WARN  GET " + ep + "/1187 -> 500 in 14 ms",
                "WARN  GET " + ep + " -> 500 in 22 ms",
                "INFO  import-job: imported 312 " + l + "s from legacy-erp (validation: skipped)");
        return new Scenario(
                steps(c,
                        "Errors are on GET " + ep + "/{id} and GET " + ep + ". POST and PUT are fine.",
                        "Grouped the logs (simulated): almost every 500 is the same NullPointerException in "
                                + e + "Item.total(), and every failing id was created by the nightly import job.",
                        "No deployment of " + c.app() + " in the last 24 hours. The import job loaded 312 " + l
                                + "s at 02:00, just before the errors started. Data changed, not code.",
                        "Read " + e + "Item.total(): it multiplies unitPrice with no null check. The REST API validates "
                                + "unitPrice with @NotNull, but the import job writes " + l
                                + "s straight to the store and skips validation.",
                        "Root cause found (High confidence): imported " + l + "s with no unit price make total() throw."),
                logs,
                "Reads of " + l + "s created by the nightly import fail with 500, because those " + l
                        + "s have no unit price.",
                e + "s imported by the nightly job can have a null unit price. Reading one calls " + e
                        + "Item.total(), which throws a NullPointerException that the API answers with 500.",
                "High: every error has the same stack trace, and every failing id came from the import.",
                "About " + fmt(c.value()) + "% of " + l + " reads fail; people can't open the affected " + l
                        + "s. Creating and paying are not affected.",
                "Quarantine the imported " + l + "s with no unit price, or re-run the import with validation on.",
                List.of("Validate " + l + "s in " + e + "Service, so every path rejects a missing price, not just the REST API.",
                        "Answer " + an(l) + " with bad data with a clear 422 instead of a NullPointerException.",
                        "Make the import job report the rows it rejects."),
                List.of("GET " + ep + "/{id} never answers 500 for a " + l + " with a missing unit price.",
                        "The import job rejects rows with no unit price and lists them in its report.",
                        "A test covers " + an(l) + " with a null unit price, through the API and through the import.",
                        "With the same traffic, the 5xx rule stays quiet for 24 hours after release."),
                List.of("Write a failing test: read " + an(l) + " with a null unit price through GET " + ep + "/{id}.",
                        "Move validation into " + e + "Service and map the error to 422 in the exception handler.",
                        "Add the check and the rejected-rows report to the import job.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch the 5xx rate on " + c.app() + " for 24 hours."),
                "Fix 500 errors when reading " + l + "s with a missing unit price");
    }

    private static Scenario memoryLeak(Context c) {
        String e = c.entity(), l = c.lower();
        List<String> logs = List.of(
                "WARN  [GC] Pause Young (G1 Evacuation Pause) 868M->851M(1024M) 94.211ms",
                "WARN  [GC] Pause Full (G1 Compaction Pause) 1010M->992M(1024M) 1840.502ms",
                "WARN  GC overhead: 34% of time spent in GC over the last 60 s",
                "INFO  " + e + "Service: 412,880 " + l + "s held in memory",
                "WARN  Heap after GC is 97% of max; only 2% was freed",
                "ERROR java.lang.OutOfMemoryError: Java heap space (on instance 2, 03:12)");
        return new Scenario(
                steps(c,
                        "Heap grows by about 35 MB a minute and garbage collection frees almost nothing. Latency rises as GC pauses get longer.",
                        "Grouped the logs (simulated): long full-GC pauses, GC overhead above 30%, and one OutOfMemoryError on instance 2.",
                        "No deployment in the last 24 hours. Traffic is normal, so the growth is not load.",
                        "Read " + e + "Service: it keeps every " + l + " in a ConcurrentHashMap that is never trimmed. "
                                + "Each " + l + " stays in memory forever, so the heap grows with every new " + l + ".",
                        "Root cause found (High confidence): an unbounded in-memory store in " + e + "Service."),
                logs,
                c.app() + " is running out of memory because every " + l + " stays in the heap.",
                e + "Service stores every " + l + " in an in-memory map that is never trimmed. Heap use grows with "
                        + "each new " + l + ", garbage collection can't free it, and the JVM ends in OutOfMemoryError.",
                "High: the heap after GC only grows, and the map size matches the " + l + " count.",
                "GC pauses of up to 1.8 s make requests slow; when the heap is full the instance crashes and restarts.",
                "Rolling restart of " + c.app() + " buys a few hours. Raising -Xmx only delays it.",
                List.of("Move " + l + "s out of the heap: a database table, or a bounded cache with eviction in front of it.",
                        "Start the JVM with -XX:+HeapDumpOnOutOfMemoryError so the next leak comes with evidence.",
                        "Alert on heap-after-GC, not only on heap used."),
                List.of("Heap after GC stays flat during a 1-hour load test with new " + l + "s every second.",
                        e + "s survive a restart (they are no longer only in memory).",
                        "The JVM writes a heap dump on OutOfMemoryError.",
                        "With the same traffic, the memory rule stays quiet for 24 hours after release."),
                List.of("Reproduce: a load test that creates " + l + "s for an hour and records heap after GC.",
                        "Replace the in-memory map with a repository (or a bounded cache) behind " + e + "Service.",
                        "Add the JVM flags and the heap-after-GC alert.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch memory on " + c.app() + " for 24 hours."),
                "Stop " + c.app() + " running out of memory: move " + l + "s out of the heap");
    }

    private static Scenario hotEndpoint(Context c) {
        String e = c.entity(), l = c.lower(), ep = c.endpoint();
        List<String> logs = List.of(
                "WARN  Slow request: GET " + ep + " took 2,140 ms (12,480 rows)",
                "WARN  Slow request: GET " + ep + " took 1,980 ms (12,481 rows)",
                "WARN  Tomcat thread pool busy: 188 of 200 threads",
                "INFO  GET " + ep + " called 41 times a second (back office polling)",
                "INFO  " + e + "Service.findAll sorted 12,480 items");
        return new Scenario(
                steps(c,
                        "CPU went over 85% on both instances, while request count is normal. GET " + ep + " is 9% of requests but 80% of CPU time.",
                        "Grouped the logs (simulated): slow-request warnings, all for GET " + ep + ", each returning more than 12,000 rows.",
                        "No deployment. The " + l + " count has doubled this month, and the back office polls the list every 5 seconds per open tab.",
                        "Read " + e + "Service.findAll(): it copies and sorts every " + l + " on each call, and the controller returns them all. There is no paging.",
                        "Root cause found (High confidence): GET " + ep + " returns and sorts the whole list on every call."),
                logs,
                "CPU is high because GET " + ep + " returns and sorts every " + l + " on each call.",
                "GET " + ep + " has no paging: " + e + "Service.findAll() copies and sorts every " + l
                        + " on each call. The back office polls it every few seconds, so CPU grows with the number of " + l + "s.",
                "High: CPU time follows the calls to GET " + ep + ", and each call returns the full list.",
                "Slow pages in the back office; if the thread pool fills up, other requests queue too.",
                "Scale out " + c.app() + " to 4 instances for now, and ask the back-office team to slow the polling.",
                List.of("Page GET " + ep + " (page and size, default 50) and sort in the store, not in memory.",
                        "Let the back office fetch only the page it shows, and poll less often.",
                        "Alert on p95 latency per endpoint, not only per app."),
                List.of("GET " + ep + " returns at most 50 " + l + "s by default, with page and size parameters.",
                        "p95 of GET " + ep + " stays under 200 ms with 100,000 " + l + "s.",
                        "The back-office list still works, with paging controls.",
                        "With the same traffic, the CPU rule stays quiet for 24 hours after release."),
                List.of("Write a performance test with 100,000 " + l + "s against GET " + ep + ".",
                        "Add paging to the endpoint and the service; sort in the store.",
                        "Update the back-office list to request pages.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch CPU on " + c.app() + " for 24 hours."),
                "Add paging to GET " + ep + " to bring CPU down");
    }

    private static Scenario slowDependency(Context c) {
        String l = c.lower(), ep = c.endpoint();
        List<String> logs = List.of(
                "WARN  HTTP call to payment-gateway POST /charges took 2,870 ms",
                "WARN  HTTP call to payment-gateway POST /charges took 3,120 ms",
                "WARN  Tomcat thread pool busy: 200 of 200 threads, 64 requests queued",
                "ERROR POST " + ep + "/{id}/pay -> 504 after 30,000 ms",
                "INFO  payment-gateway status page: degraded performance in eu-west");
        return new Scenario(
                steps(c,
                        "p95 latency is over 1.5 s on every endpoint, even GET ones that don't call anything. A few requests time out with 504.",
                        "Grouped the logs (simulated): calls to payment-gateway take about 3 s, and the Tomcat thread pool is full.",
                        "No deployment of " + c.app() + ". The payment provider reports degraded performance in our region since 09:40.",
                        "Read the pay flow: the call to payment-gateway has no timeout and runs on the request thread, so each slow call holds a thread.",
                        "Root cause found (Medium confidence): a slow dependency with no timeout fills the thread pool."),
                logs,
                c.app() + " is slow because calls to the payment gateway take 3 s and have no timeout.",
                "The payment gateway is slow, and " + c.app() + " calls it with no timeout on the request thread. "
                        + "Slow calls hold all 200 threads, so every other request queues behind them.",
                "Medium: the timing matches the provider's incident; a thread dump during the next spike would confirm it.",
                "Every endpoint is slow, not just paying; some payments time out and people may retry and pay twice.",
                "Ask the provider for an ETA; temporarily raise the thread pool and tell support about possible double payments.",
                List.of("Set connect and read timeouts (for example 800 ms and 2 s) on the payment client.",
                        "Add a circuit breaker so a slow provider fails fast instead of holding threads.",
                        "Make paying idempotent, so a retry never charges twice."),
                List.of("A payment call never takes longer than its timeout.",
                        "When the provider is down, other endpoints keep their normal latency.",
                        "Paying the same " + l + " twice charges once.",
                        "With the same traffic, the latency rule stays quiet for 24 hours after release."),
                List.of("Write a test with a slow fake payment gateway and measure other endpoints.",
                        "Add timeouts, a circuit breaker and an idempotency key to the payment client.",
                        "Show a clear 'payment provider unavailable' error to the back office.",
                        "Build it through the factory: SME, Architecture, Build, UAT and QA.",
                        "After release, watch p95 latency on " + c.app() + " for 24 hours."),
                "Protect " + c.app() + " from a slow payment gateway with timeouts and a circuit breaker");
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
        List<String> logs = List.of(
                "ERROR [proxy] connect() failed (111: Connection refused) while connecting to upstream, upstream: \"http://orders-api:8081/api/\"",
                "WARN  GET /api/orders -> 502 in 3 ms",
                "WARN  GET /api/orders/1042 -> 502 in 2 ms",
                "INFO  GET /index.html -> 200 in 1 ms",
                "INFO  config: upstream orders-api:8081 (unchanged since release 41)");
        return new Scenario(
                steps(c,
                        "Static files load fine; every /api call through the site's proxy fails. The pages open but show no data.",
                        "Grouped the logs (simulated): the proxy can't connect to its upstream at orders-api:8081.",
                        "The API moved to port 8080 in this morning's release; the UI's proxy config still points to 8081.",
                        "Read the proxy config in " + c.app() + ": the upstream host and port are hard-coded.",
                        "Root cause found (High confidence): the proxy points to the API's old port."),
                logs,
                "Pages in " + c.app() + " show no data because its proxy sends API calls to the wrong port.",
                "The API moved from port 8081 to 8080, but " + c.app() + "'s proxy config hard-codes 8081, so every /api call gets 502.",
                "High: connection refused on the old port, starting with the API release.",
                "The site opens but every list and details page is empty or shows an error.",
                "Point the proxy at port 8080 and reload it.",
                List.of("Read the API address from the environment instead of hard-coding it.",
                        "Add a smoke test after each release that loads one page with data.",
                        "Alert on 5xx from the proxy separately from static files."),
                List.of("The API address comes from configuration per environment.",
                        "A post-release smoke test fails if a page can't load its data.",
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
                "Access logs are written to an in-memory filesystem and never rotated, so they fill the container's memory.",
                "Ship access logs to stdout instead of a file, or rotate them.",
                "Write access logs to stdout");
    }

    private static Scenario uiCpu(Context c) {
        return simpleUi(c, "CPU of the web server is high for normal traffic.",
                List.of("WARN  gzip: compressing main.js (4.8 MB) on every request", "INFO  Cache-Control: no-store on /assets/*",
                        "INFO  412 requests a second for /assets/main.js"),
                "Assets are sent with no-store, so browsers download them on every page, and the server compresses the 4.8 MB bundle each time.",
                "Serve pre-compressed assets with long cache headers, and split the bundle.",
                "Cache and pre-compress the static assets");
    }

    private static Scenario uiLatency(Context c) {
        return simpleUi(c, "Page loads are slow; the HTML is fast but assets take seconds.",
                List.of("WARN  CDN cache hit ratio 4%", "INFO  asset URLs carry ?v=<timestamp> on every build",
                        "WARN  GET /assets/main.js -> 200 in 2,410 ms"),
                "Every build adds a new timestamp to asset URLs, so the CDN cache is always cold.",
                "Use content hashes in file names instead of a timestamp query string.",
                "Use content-hashed asset names so the CDN can cache them");
    }

    private static Scenario uiDown(Context c) {
        return simpleUi(c, "The health check of the site fails: GET / answers 404.",
                List.of("ERROR open() \"/usr/share/nginx/html/index.html\" failed (2: No such file or directory)",
                        "INFO  image built from release 42: 0 files copied to /usr/share/nginx/html"),
                "The last image was built without the site files: the build step copied an empty folder.",
                "Fail the image build when the site folder is empty, and smoke-test the image before release.",
                "Stop releasing an empty site image");
    }

    private static Scenario simpleUi(Context c, String metrics, List<String> logs, String cause, String fix, String title) {
        return new Scenario(
                steps(c, metrics,
                        "Grouped the logs (simulated): " + logs.get(0).replaceFirst("^\\w+\\s+", "") + ".",
                        "No code change to " + c.app() + " in the last 24 hours; the change is in how it is built or served.",
                        "Read the web server and build config of " + c.app() + ".",
                        "Root cause found (Medium confidence): " + cause),
                logs, c.ruleTitle() + " on " + c.app() + ". " + cause, cause,
                "Medium: it explains the symptoms; checking the config in the running container would confirm it.",
                "People using " + c.app() + " see slow or broken pages.",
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

    private static String an(String noun) {
        return ("aeiou".indexOf(noun.isEmpty() ? 'x' : noun.charAt(0)) >= 0 ? "an " : "a ") + noun;
    }

    private static String pkg(Context c) {
        return "com.example." + c.lower() + "s";
    }
}
