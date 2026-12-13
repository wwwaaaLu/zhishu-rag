package com.shanyangcode.infinitechatagent.rag.scoring;

import com.fasterxml.jackson.databind.*;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.scoring.ScoringModel;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

/** DashScope rerank protocol adapter for the existing LangChain4j 1.1 scoring interface. */
public class DashScopeScoringModel implements ScoringModel {
  private final URI endpoint;
  private final String apiKey, model;
  private final Duration timeout;
  private final HttpClient client;
  private final ObjectMapper json = new ObjectMapper();

  public DashScopeScoringModel(URI endpoint, String apiKey, String model, Duration timeout) {
    Objects.requireNonNull(endpoint);
    boolean loopback = Set.of("127.0.0.1", "localhost", "[::1]").contains(endpoint.getHost());
    if (!"https".equals(endpoint.getScheme()) && !("http".equals(endpoint.getScheme()) && loopback)
        || endpoint.getUserInfo() != null
        || endpoint.getQuery() != null
        || endpoint.getFragment() != null)
      throw new IllegalArgumentException("Use HTTPS for rerank (HTTP is limited to local tests)");
    if (timeout == null || timeout.isNegative() || timeout.isZero())
      throw new IllegalArgumentException("Invalid rerank timeout");
    this.endpoint = endpoint;
    this.apiKey = apiKey;
    this.model = Objects.requireNonNull(model);
    this.timeout = timeout;
    this.client =
        HttpClient.newBuilder()
            .connectTimeout(timeout)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
  }

  @Override
  public Response<List<Double>> scoreAll(List<TextSegment> segments, String query) {
    if (segments.isEmpty()) return Response.from(List.of());
    if (apiKey == null || apiKey.isBlank())
      throw new IllegalStateException("Rerank API key is not configured");
    try {
      String body =
          json.writeValueAsString(
              Map.of(
                  "model",
                  model,
                  "input",
                  Map.of(
                      "query",
                      query,
                      "documents",
                      segments.stream().map(TextSegment::text).toList()),
                  "parameters",
                  Map.of("top_n", segments.size(), "return_documents", false)));
      HttpRequest request =
          HttpRequest.newBuilder(endpoint)
              .timeout(timeout)
              .header("Authorization", "Bearer " + apiKey)
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString(body))
              .build();
      var response = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() != 200)
        throw new IllegalStateException("Rerank HTTP status " + response.statusCode());
      JsonNode results = json.readTree(response.body()).path("output").path("results");
      if (!results.isArray() || results.size() != segments.size())
        throw new IllegalStateException("Incomplete rerank response");
      Double[] scores = new Double[segments.size()];
      for (JsonNode result : results) {
        JsonNode indexNode = result.path("index"), scoreNode = result.path("relevance_score");
        if (!indexNode.isIntegralNumber() || !indexNode.canConvertToInt() || !scoreNode.isNumber())
          throw new IllegalStateException("Invalid rerank result");
        int index = indexNode.asInt();
        double score = scoreNode.asDouble();
        if (index < 0
            || index >= scores.length
            || scores[index] != null
            || !Double.isFinite(score)
            || score < 0
            || score > 1) throw new IllegalStateException("Invalid rerank result");
        scores[index] = score;
      }
      return Response.from(List.of(scores));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Rerank interrupted");
    } catch (java.io.IOException e) {
      throw new IllegalStateException("Rerank transport or JSON failure");
    }
  }
}
