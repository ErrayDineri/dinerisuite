package dinerisuite.script;

import dinerisuite.core.HttpMessage;
import dinerisuite.core.HttpService;
import dinerisuite.core.Issue;
import dinerisuite.extensions.ScriptLibraryPanel.Function;
import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Tests compiling and running scripts, and that one can neither change a record nor hold up the suite. */
public final class ScriptTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    private final HttpMessage request = message("GET /a?b=1 HTTP/1.1\r\nHost: example.test\r\n\r\n");
    private final HttpMessage response = message("HTTP/1.1 200 OK\r\nServer: test\r\n\r\nhello");
    private final HttpRequestResponse exchange = exchange();
    private final List<String> output = new ArrayList<>();
    private final Utilities utilities = new Utilities(null, output::add);

    private static HttpMessage message(String text) {
        return new HttpMessage(text.getBytes(StandardCharsets.ISO_8859_1));
    }

    private HttpRequestResponse exchange() {
        return new HttpRequestResponse(new HttpService("example.test", 443, true), request, response);
    }

    private Object run(Function f, String text, HttpRequestResponse on) throws ScriptException {
        Script s = ScriptCompiler.compile("test", f, text);
        try { return s.run(on, utilities, LIMIT); } finally { s.close(); }
    }

    private interface Failing { void run() throws Exception; }

    private static String failure(Failing f) {
        try { f.run(); } catch (ScriptException e) { return e.getMessage(); } catch (Exception e) { throw new RuntimeException(e); }
        return "nothing failed";
    }

    private interface Body { void run() throws Exception; }

    private static void test(String name, Body body) {
        Harness.test(name, () -> {
            try { body.run(); } catch (RuntimeException | Error e) { throw e; } catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    public void run() {
        Harness.suite("scripts");

        test("each function runs and gives its result", () -> {
            Expect.equal(run(Function.FILTER, "return requestResponse.response().statusCode() == 200;", exchange), true, "filter");
            Expect.equal(run(Function.TABLE_COLUMN, "return requestResponse.request().path();", exchange), "/a", "column");
            run(Function.CUSTOM_ACTION, "utilities.log(requestResponse.url());", exchange);
            Expect.equal(output.getLast(), exchange.url(), "action");
            Object found = run(Function.SCAN_CHECK, "return List.of(utilities.issue(\"Found\", base).low().build());", exchange);
            Issue issue = (Issue) ((List<?>) found).getFirst();
            Expect.equal(issue.title(), "Found", "scan check");
            Expect.equal(issue.severity(), Issue.Severity.LOW, "severity");
        });

        test("imports and comments may be used", () -> {
            String text = "// a comment\nimport java.time.Year;\nreturn Year.of(2000).isLeap() + \" \" + List.of(1).size();";
            Expect.equal(run(Function.TABLE_COLUMN, text, exchange), "true 1", "result");
        });

        test("a mistake is reported at its line", () -> {
            String message = failure(() -> ScriptCompiler.compile("bad", Function.FILTER, "int a = 1;\nimport java.time.Year;\nreturn missing;"));
            Expect.isTrue(message.startsWith("Line 3: "), message);
        });

        test("a failure while running is reported at its line", () -> {
            String message = failure(() -> run(Function.FILTER, "String s = null;\n\nreturn s.isEmpty();", exchange));
            Expect.isTrue(message.startsWith("test, line 3: java.lang.NullPointerException"), message);
        });

        test("a script that never ends is stopped and not run again", () -> {
            for (String loop : new String[] { "while (true) Thread.sleep(50);", "while (Math.abs(1) == 1) { }\nreturn true;" }) {
                Script s = ScriptCompiler.compile("loop", Function.FILTER, loop);
                long start = System.currentTimeMillis();
                String first = failure(() -> s.run(exchange, utilities, Duration.ofMillis(300)));
                Expect.isTrue(first.contains("did not finish in 300 ms"), first);
                Expect.isTrue(System.currentTimeMillis() - start < 3000, "it returned soon after the limit");
                Expect.isTrue(s.stuck(), "it is marked");
                String second = failure(() -> s.run(exchange, utilities, LIMIT));
                Expect.isTrue(second.contains("stopped"), second);
            }
        });

        test("calls that wait their turn do not use up their time", () -> {
            Script s = ScriptCompiler.compile("slow", Function.FILTER, "Thread.sleep(250);\nreturn true;");
            List<Throwable> problems = java.util.Collections.synchronizedList(new ArrayList<>());
            List<Thread> threads = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                Thread t = new Thread(() -> {
                    try { s.run(exchange, utilities, Duration.ofMillis(900)); } catch (ScriptException e) { problems.add(e); }
                });
                threads.add(t);
                t.start();
            }
            for (Thread t : threads) t.join();
            s.close();
            Expect.isTrue(problems.isEmpty(), String.valueOf(problems));
        });

        test("a script changes its copy, never the record", () -> {
            HttpRequestResponse on = exchange();
            byte[] before = request.raw().clone();
            run(Function.CUSTOM_ACTION, "requestResponse.request().setHeader(\"X-Test\", \"1\");", on);
            Expect.isTrue(on.requestChanged(), "the copy changed");
            Expect.isTrue(!on.responseChanged(), "the response did not");
            Expect.equal(on.request().header("X-Test"), "1", "the header is on the copy");
            Expect.isTrue(java.util.Arrays.equals(before, request.raw()), "the record is as it was");
            run(Function.CUSTOM_ACTION, "requestResponse.response().raw()[0] = 'X';", on);
            Expect.isTrue(response.startLine().startsWith("HTTP"), "writing to the bytes does not reach the record");
        });

        test("missing messages are null", () -> {
            HttpRequestResponse none = new HttpRequestResponse(null, request, null);
            Expect.equal(run(Function.FILTER, "return requestResponse.response() == null;", none), true, "response");
            Expect.equal(none.url(), "", "address");
        });

        test("helpers encode, decode and hash", () -> {
            Expect.equal(run(Function.TABLE_COLUMN, "return utilities.base64Encode(\"hi\".getBytes());", exchange), "aGk=", "base64");
            Expect.equal(utilities.urlDecode(utilities.urlEncode("a b&c")), "a b&c", "url");
            Expect.equal(utilities.sha256(new byte[0]).substring(0, 8), "e3b0c442", "sha-256");
        });

        test("a saved script is compiled again only when it changes", () -> {
            Path folder = Files.createTempDirectory("scripts");
            Path file = folder.resolve("one.java");
            Files.writeString(file, "return 1;");
            Files.writeString(folder.resolve("Another.java"), "return 2;");
            List<ScriptLibrary.Saved> saved = ScriptLibrary.list(Function.TABLE_COLUMN, folder);
            Expect.equal(saved.stream().map(ScriptLibrary.Saved::name).toList(), List.of("Another", "one"), "names");
            Script first = ScriptLibrary.load(saved.get(1));
            Expect.isTrue(first == ScriptLibrary.load(saved.get(1)), "kept");
            Files.writeString(file, "return 3;");
            Script changed = ScriptLibrary.load(saved.get(1));
            Expect.isTrue(first != changed, "made afresh");
            Expect.equal(changed.run(exchange, utilities, LIMIT), 3, "the new text runs");
        });
    }
}
