package dinerisuite.script;

import dinerisuite.core.HttpClient;
import dinerisuite.core.HttpMessage;
import dinerisuite.core.HttpService;
import dinerisuite.core.Issue;
import dinerisuite.core.LogEntry;
import dinerisuite.core.SuiteContext;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.function.Consumer;

/** What a script may ask of the suite. */
public final class Utilities {

    /** The tool that requests sent by scripts are listed under. */
    public static final String TOOL = "extensions";

    /** Decides whether a script may send a request: the reason it may not, or null when it may. */
    public interface Gate { String refuse(HttpService service, HttpMessage request); }

    private final SuiteContext ctx;
    private final Consumer<String> output;
    private final Gate gate;
    private final String tool;

    /** @param ctx where sent requests are recorded, or null to record none */
    public Utilities(SuiteContext ctx, Consumer<String> output) { this(ctx, output, (service, request) -> null); }

    public Utilities(SuiteContext ctx, Consumer<String> output, Gate gate) { this(ctx, output, gate, TOOL); }

    /** @param tool the tool that sent requests are listed under */
    public Utilities(SuiteContext ctx, Consumer<String> output, Gate gate, String tool) {
        this.ctx = ctx;
        this.output = output;
        this.gate = gate;
        this.tool = tool;
    }

    /** For scripts that only look: filters and columns run once for every row, so they send nothing. */
    public static Utilities lookingOnly(Consumer<String> output) {
        return new Utilities(null, output, (service, request) -> "Filters and custom columns cannot send requests.");
    }

    /** Write a line to the script's output. */
    public void log(Object line) { output.accept(String.valueOf(line)); }

    /** Put text on the clipboard. */
    public void clipboard(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
    }

    /** Put bytes on the clipboard, as text with one character for each byte. */
    public void clipboard(byte[] bytes) { clipboard(new String(bytes, StandardCharsets.ISO_8859_1)); }

    /** Send a request, list it in the logger, and wait for the response. Redirects are not followed. */
    public HttpRequestResponse send(HttpService service, HttpMessage request) throws IOException {
        HttpMessage sent = request.copy();
        String refused = gate.refuse(service, sent);
        if (refused != null) throw new IOException(refused);
        LogEntry entry = ctx == null ? null : new LogEntry(tool, service, sent);
        long start = System.currentTimeMillis();
        HttpClient.Options options = new HttpClient.Options();
        options.followRedirects = false;
        HttpClient.Result result = new HttpClient().send(service, sent, options);
        if (entry != null) {
            entry.setDurationMillis(System.currentTimeMillis() - start);
            entry.setResponse(result.response);
            entry.setError(result.error);
            ctx.store().add(entry);
        }
        if (!result.ok()) throw new IOException(result.error);
        return new HttpRequestResponse(service, sent, result.response);
    }

    /** Start describing an issue, with the exchange as its evidence. */
    public Issue.Builder issue(String title, HttpRequestResponse evidence) {
        Issue.Builder b = Issue.builder(title).service(evidence.service());
        if (evidence.request() != null) b.path(evidence.request().path()).request(evidence.request().copy());
        if (evidence.response() != null) b.response(evidence.response().copy());
        return b;
    }

    public String base64Encode(byte[] bytes) { return Base64.getEncoder().encodeToString(bytes); }

    public byte[] base64Decode(String text) { return Base64.getMimeDecoder().decode(text); }

    public String urlEncode(String text) { return URLEncoder.encode(text, StandardCharsets.UTF_8); }

    public String urlDecode(String text) { return URLDecoder.decode(text, StandardCharsets.UTF_8); }

    public String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
