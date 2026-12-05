package dinerisuite.script;

import dinerisuite.core.HttpMessage;
import dinerisuite.core.HttpService;

/**
 * The exchange a script is given. Its messages are copies, made when they are
 * first asked for, so a script that changes one never changes a record.
 */
public final class HttpRequestResponse {

    private final HttpService service;
    private final HttpMessage originalRequest, originalResponse;
    private HttpMessage request, response;

    public HttpRequestResponse(HttpService service, HttpMessage request, HttpMessage response) {
        this.service = service;
        this.originalRequest = request;
        this.originalResponse = response;
    }

    /** Where the request goes, or null when that is not known. */
    public HttpService service() { return service; }

    /** The request, or null when there is none. */
    public HttpMessage request() {
        if (request == null && originalRequest != null) request = originalRequest.copy();
        return request;
    }

    /** The response, or null when there is none yet. */
    public HttpMessage response() {
        if (response == null && originalResponse != null) response = originalResponse.copy();
        return response;
    }

    /** The request's address, or an empty string when it is not known. */
    public String url() {
        return service == null || originalRequest == null ? "" : service.url() + originalRequest.requestTarget();
    }

    /** Whether the script changed its copy of the request. */
    public boolean requestChanged() { return changed(request, originalRequest); }

    /** Whether the script changed its copy of the response. */
    public boolean responseChanged() { return changed(response, originalResponse); }

    private static boolean changed(HttpMessage copy, HttpMessage original) {
        return copy != null && !java.util.Arrays.equals(copy.raw(), original.raw());
    }
}
