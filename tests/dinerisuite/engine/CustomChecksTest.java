package dinerisuite.engine;

import dinerisuite.core.HttpMessage;
import dinerisuite.core.HttpService;
import dinerisuite.core.LogEntry;
import dinerisuite.core.ScanTask;
import dinerisuite.core.SuiteContext;
import dinerisuite.extensions.ScriptLibraryPanel.Function;
import dinerisuite.script.ScriptLibrary;
import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

/** Tests the user's scan checks: what they see, what they may send, and that they pause and stop with the scan. */
public final class CustomChecksTest {

    private interface Body { void run() throws Exception; }

    private static void test(String name, Body body) {
        Harness.test(name, () -> {
            String home = System.getProperty("user.home");
            Path tmp = null;
            try {
                tmp = Files.createTempDirectory("dinerisuite-checks");
                System.setProperty("user.home", tmp.toString());
                body.run();
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                System.setProperty("user.home", home);
                if (tmp != null) try (java.util.stream.Stream<Path> all = Files.walk(tmp)) {
                    all.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                } catch (Exception ignored) { }
            }
        });
    }

    private static void save(String name, String text) throws Exception {
        Files.createDirectories(ScriptLibrary.folder(Function.SCAN_CHECK));
        Files.writeString(ScriptLibrary.folder(Function.SCAN_CHECK).resolve(name + ".java"), text);
    }

    private static HttpMessage message(String text) { return new HttpMessage(text.getBytes(StandardCharsets.ISO_8859_1)); }

    private static LogEntry page(HttpService on, String target) {
        LogEntry e = new LogEntry("crawl", on, message("GET " + target + " HTTP/1.1\r\nHost: " + on.host() + "\r\n\r\n"));
        e.setResponse(message("HTTP/1.1 200 OK\r\n\r\nbody"));
        return e;
    }

    private static final HttpService SITE = new HttpService("example.test", 80, false);

    private static ScanTask task() { return new ScanTask(ScanTask.Type.AUDIT, "t", "c"); }

    private static CustomChecks checks(SuiteContext ctx, ScanTask task, boolean active, HttpService... sites) {
        java.util.Set<String> urls = new java.util.HashSet<>();
        for (HttpService s : sites) urls.add(s.url());
        return new CustomChecks(ctx, task, e -> urls.contains(e.service().url()),
                (s, r) -> urls.contains(s.url()) ? null : "outside", active, 0).start();
    }

    private static String log(ScanTask t) { return String.join("\n", t.logLines()); }

    public void run() {
        Harness.suite("custom scan checks");

        test("an enabled check reports issues under the scan, once for each request", () -> {
            save("Finds", "return List.of(utilities.issue(\"Found \" + base.request().path(), base).high().build());");
            save("Off", "return List.of(utilities.issue(\"Should not run\", base).build());");
            ScriptLibrary.setEnabled("Off", false);
            SuiteContext ctx = new SuiteContext();
            ScanTask task = task();
            CustomChecks c = checks(ctx, task, true, SITE);
            CustomChecks.offer(page(SITE, "/a?x=1"));
            CustomChecks.offer(page(SITE, "/a?x=2"));
            CustomChecks.offer(page(SITE, "/b"));
            CustomChecks.offer(page(new HttpService("other.test", 80, false), "/c"));
            c.finish();
            c.close();
            Expect.equal(ctx.issues().stream().map(i -> i.title()).sorted().toList(), java.util.List.of("Found /a", "Found /b"), "issues");
            Expect.isTrue(ctx.issues().stream().allMatch(i -> i.foundBy("Scan " + task.number)), "found by the scan");
            Expect.equal(c.found(), 2, "counted");
            CustomChecks.offer(page(SITE, "/late"));
            Thread.sleep(200);
            Expect.equal(ctx.issues().size(), 2, "nothing after it is closed");
        });

        test("a broken check is named in the scan's log and the others still run", () -> {
            save("Broken", "return nonsense;");
            save("Throws", "throw new IllegalStateException(\"no\");");
            save("Nothing", "return null;");
            save("No address", "return List.of(Issue.builder(\"x\").build());");
            save("Works", "return List.of(utilities.issue(\"Works\", base).build());");
            SuiteContext ctx = new SuiteContext();
            ScanTask task = task();
            CustomChecks c = checks(ctx, task, true, SITE);
            for (int i = 0; i < 6; i++) CustomChecks.offer(page(SITE, "/" + i));
            c.finish();
            c.close();
            String log = log(task);
            Expect.isTrue(log.contains("Custom check Broken was left out: Line 1"), log);
            Expect.isTrue(log.contains("Throws, line 1: java.lang.IllegalStateException: no"), log);
            Expect.isTrue(log.contains("Custom check Throws failed on 6 requests in all"), log);
            Expect.isTrue(log.contains("names no address"), log);
            Expect.equal(c.found(), 6, "the working check saw every request");
        });

        test("a check may send inside the scan, not outside it, and not in a passive scan", () -> {
            AtomicInteger hits = new AtomicInteger();
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", x -> { hits.incrementAndGet(); x.sendResponseHeaders(200, 2); x.getResponseBody().write("ok".getBytes()); x.close(); });
            server.start();
            try {
                HttpService local = new HttpService("127.0.0.1", server.getAddress().getPort(), false);
                save("Sends", "HttpRequestResponse r = utilities.send(base.service(), base.request());\nutilities.log(\"got \" + r.response().statusCode());\nreturn List.of();");
                SuiteContext ctx = new SuiteContext();
                ScanTask active = task();
                CustomChecks c = checks(ctx, active, true, local);
                c.take(page(local, "/a"));
                c.finish();
                c.close();
                Expect.equal(hits.get(), 1, "sent");
                Expect.equal(active.requests(), 1, "counted as the scan's");
                Expect.isTrue(log(active).contains("got 200"), log(active));
                Expect.isTrue(ctx.store().all().stream().anyMatch(e -> "audit".equals(e.tool())), "listed as audit traffic");

                ScanTask passive = task();
                CustomChecks p = checks(ctx, passive, false, local);
                p.take(page(local, "/a"));
                p.finish();
                p.close();
                Expect.isTrue(log(passive).contains("A passive scan sends no requests"), log(passive));

                save("Sends", "utilities.send(new HttpService(\"127.0.0.1\", " + local.port() + ", true), base.request());\nreturn List.of();");
                ScanTask outside = task();
                CustomChecks o = checks(ctx, outside, true, local);
                o.take(page(local, "/a"));
                o.finish();
                o.close();
                Expect.isTrue(log(outside).contains("outside"), log(outside));
                Expect.equal(hits.get(), 1, "nothing more was sent");
            } finally {
                server.stop(0);
            }
        });

        test("checks wait while the scan is paused and end when it is stopped", () -> {
            save("Finds", "return List.of(utilities.issue(\"Found \" + base.request().path(), base).build());");
            SuiteContext ctx = new SuiteContext();
            ScanTask task = task();
            task.setState(ScanTask.State.PAUSED);
            CustomChecks c = checks(ctx, task, true, SITE);
            c.take(page(SITE, "/a"));
            Thread.sleep(1200);
            Expect.equal(c.found(), 0, "nothing while paused");
            task.setState(ScanTask.State.RUNNING);
            c.finish();
            Expect.equal(c.found(), 1, "after it is resumed");
            task.setState(ScanTask.State.PAUSED);
            c.take(page(SITE, "/b"));
            task.cancel();
            long start = System.currentTimeMillis();
            c.finish();
            c.close();
            Expect.isTrue(System.currentTimeMillis() - start < 2000, "a stopped scan does not wait");
            Expect.equal(c.found(), 1, "and runs nothing more");
        });

        test("a check cut short by a pause runs again", () -> {
            save("Slow", "Thread.sleep(700);\ntry { utilities.send(base.service(), base.request()); } catch (java.io.IOException e) { if (e.getMessage().contains(\"paused\")) return List.of(); }\n"
                    + "return List.of(utilities.issue(\"Found\", base).build());");
            SuiteContext ctx = new SuiteContext();
            ScanTask task = task();
            HttpService closed = new HttpService("127.0.0.1", 1, false);
            CustomChecks c = checks(ctx, task, true, closed);
            c.take(page(closed, "/a"));
            Thread.sleep(300);
            task.setState(ScanTask.State.PAUSED);
            Thread.sleep(1500);
            Expect.equal(c.found(), 0, "not while paused");
            task.setState(ScanTask.State.RUNNING);
            c.finish();
            c.close();
            Expect.equal(c.found(), 1, "it finished the job afterwards");
        });
    }
}
