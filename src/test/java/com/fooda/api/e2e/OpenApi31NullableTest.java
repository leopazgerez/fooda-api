package com.fooda.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fooda.api.TestcontainersConfiguration;

/** Production publishes OpenAPI 3.1: nullables must be expressed with the "null" type, not `nullable`. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.version=openapi_3_1")
@Import(TestcontainersConfiguration.class)
class OpenApi31NullableTest {

    @LocalServerPort int port;

    @Test
    void listedNullablesAcceptNullIn31AndOthersDoNot() throws Exception {
        String body = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        JsonNode doc = new ObjectMapper().readTree(body);
        assertThat(doc.path("openapi").asText()).startsWith("3.1");
        JsonNode schemas = doc.path("components").path("schemas");

        JsonNode closedOn = schemas.path("MonthlyResponse").path("properties").path("closedOn");
        assertThat(closedOn.toString()).contains("\"null\"");
        JsonNode payback = schemas.path("DashboardResponse").path("properties").path("payback");
        assertThat(payback.path("anyOf").toString()).contains("\"null\"").contains("$ref");
        assertThat(schemas.path("MonthlyResponse").path("properties").path("month").toString()).doesNotContain("null");
        assertThat(body).doesNotContain("\"nullable\"");
    }
}
