package com.shanyangcode.infinitechatagent.rag;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shanyangcode.infinitechatagent.rag.scoring.DashScopeScoringModel;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.data.segment.TextSegment;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;

class DashScopeScoringTests {
  private HttpServer server;
  private volatile String response;
  private volatile int status;
  private volatile String request, auth;

  @BeforeEach
  void start() throws Exception {
    status = 200;
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/rerank",
        e -> {
          request = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          auth = e.getRequestHeaders().getFirst("Authorization");
          byte[] b = response.getBytes(StandardCharsets.UTF_8);
          e.sendResponseHeaders(status, b.length);
          e.getResponseBody().write(b);
          e.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private DashScopeScoringModel model() {
    return new DashScopeScoringModel(
        URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/rerank"),
        "local-fixture",
        "qwen3-rerank",
        Duration.ofSeconds(2));
  }

  @Test
  void sendsActualProtocolAndMapsIndicesBackToInputOrder() throws Exception {
    response =
        "{\"output\":{\"results\":[{\"index\":1,\"relevance_score\":0.9},{\"index\":0,\"relevance_score\":0.2}]}}";
    assertThat(
            model()
                .scoreAll(
                    List.of(TextSegment.from("first"), TextSegment.from("second")), "question")
                .content())
        .containsExactly(.2, .9);
    var json = new ObjectMapper().readTree(request);
    assertThat(json.path("input").path("documents").size()).isEqualTo(2);
    assertThat(json.path("model").asText()).isEqualTo("qwen3-rerank");
    assertThat(json.path("parameters").path("top_n").asInt()).isEqualTo(2);
    assertThat(auth).isEqualTo("Bearer local-fixture");
  }

  @Test
  void httpErrorsAreSanitized() {
    status = 500;
    response = "sensitive-provider-body";
    assertThatThrownBy(() -> model().scoreAll(List.of(TextSegment.from("a")), "q"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageNotContaining(response);
  }

  @Test
  void incompleteOrDuplicateResultsAreRejected() {
    for (String result :
        List.of(
            "[]",
            "[{\"index\":0,\"relevance_score\":0.5},{\"index\":0,\"relevance_score\":0.8}]")) {
      response = "{\"output\":{\"results\":" + result + "}}";
      assertThatThrownBy(
              () -> model().scoreAll(List.of(TextSegment.from("a"), TextSegment.from("b")), "q"))
          .isInstanceOf(IllegalStateException.class);
    }
  }

  @Test
  void missingKeyCannotSendARequest() {
    var m =
        new DashScopeScoringModel(
            URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/rerank"),
            "",
            "m",
            Duration.ofSeconds(1));
    assertThatThrownBy(() -> m.scoreAll(List.of(TextSegment.from("a")), "q"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(request).isNull();
  }
}
