package com.fooda.api.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/** Real HTTP client; every response goes through the OpenAPI contract check. */
final class Api {

    record Response(int status, JsonNode json, String raw, String contentType) {
        Response(int status, JsonNode json, String raw) {
            this(status, json, raw, "application/json");
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private final int port;
    private final OpenApiContract contract;
    private String token;

    Api(int port) {
        this.port = port;
        this.contract = OpenApiContract.forPort(port);
    }

    void bearer(String accessToken) {
        this.token = accessToken;
    }

    Response call(String method, String path, Object body) {
        try {
            HttpRequest.BodyPublisher publisher = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : JSON.writeValueAsString(body));
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .method(method, publisher).header("Accept", "application/json");
            if (body != null) b.header("Content-Type", "application/json");
            if (token != null) b.header("Authorization", "Bearer " + token);
            HttpResponse<String> res = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
            String raw = res.body() == null ? "" : res.body();
            JsonNode json = raw.isBlank() ? null : tryParse(raw);
            Response r = new Response(res.statusCode(), json, raw,
                    res.headers().firstValue("Content-Type").orElse("application/json"));
            contract.check(method, path, r);
            return r;
        } catch (java.io.IOException | InterruptedException e) {
            throw new IllegalStateException(method + " " + path, e);
        }
    }

    private static JsonNode tryParse(String raw) {
        try {
            return JSON.readTree(raw);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    Response get(String path) { return call("GET", path, null); }
    Response post(String path, Object body) { return call("POST", path, body); }
    Response put(String path, Object body) { return call("PUT", path, body); }
    Response patch(String path, Object body) { return call("PATCH", path, body); }
    Response delete(String path) { return call("DELETE", path, null); }
}
