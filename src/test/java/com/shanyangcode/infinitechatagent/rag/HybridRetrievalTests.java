package com.shanyangcode.infinitechatagent.rag;

import static org.assertj.core.api.Assertions.*;

import com.shanyangcode.infinitechatagent.rag.retriever.*;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.scoring.ScoringModel;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.query.Query;
import java.util.*;
import org.junit.jupiter.api.Test;

class HybridRetrievalTests {
  private final Content a = Content.from("a"), b = Content.from("b"), c = Content.from("c");

  @Test
  void rrfActuallyCombinesRoutesAndDeduplicatesWithinEach() {
    var r = new HybridContentRetriever(q -> List.of(a, a, b), q -> List.of(b, c), 5, 60);
    assertThat(r.retrieve(Query.from("q"))).containsExactly(b, a, c);
  }

  @Test
  void tiesAreStableAndTopNIsEnforced() {
    var r = new HybridContentRetriever(q -> List.of(a, b), q -> List.of(c), 2, 60);
    assertThat(r.retrieve(Query.from("q"))).containsExactly(a, c);
  }

  @Test
  void emptyQueryDoesNotInvokeEitherRoute() {
    var r =
        new HybridContentRetriever(
            q -> {
              throw new AssertionError();
            },
            q -> {
              throw new AssertionError();
            },
            5,
            60);
    assertThat(r.retrieve(blankQuery())).isEmpty();
  }

  @Test
  void vectorFailureStillUsesBm25() {
    var r =
        new HybridContentRetriever(
            q -> {
              throw new IllegalStateException();
            },
            q -> List.of(b),
            5,
            60);
    assertThat(r.retrieve(Query.from("q"))).containsExactly(b);
  }

  @Test
  void bm25FailureStillUsesVector() {
    var r =
        new HybridContentRetriever(
            q -> List.of(a),
            q -> {
              throw new IllegalStateException();
            },
            5,
            60);
    assertThat(r.retrieve(Query.from("q"))).containsExactly(a);
  }

  @Test
  void bothFailuresAreNotMisrepresentedAsNoMatches() {
    var r =
        new HybridContentRetriever(
            q -> {
              throw new IllegalStateException();
            },
            q -> {
              throw new IllegalStateException();
            },
            5,
            60);
    assertThatThrownBy(() -> r.retrieve(Query.from("q"))).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void emptyRoutesAreValid() {
    assertThat(
            new HybridContentRetriever(q -> List.of(), q -> List.of(), 5, 60)
                .retrieve(Query.from("q")))
        .isEmpty();
  }

  @Test
  void rerankChangesOrderAndAppliesTopK() {
    ScoringModel s = (segments, q) -> Response.from(List.of(.1, .9, .5));
    var r = new RerankingContentRetriever(q -> List.of(a, b, c), s, 2, .2);
    assertThat(r.retrieve(Query.from("q"))).containsExactly(b, c);
  }

  @Test
  void rerankExceptionFallsBackToFusedOrder() {
    ScoringModel s =
        (segments, q) -> {
          throw new IllegalStateException();
        };
    assertThat(
            new RerankingContentRetriever(q -> List.of(b, a, c), s, 2, .2)
                .retrieve(Query.from("q")))
        .containsExactly(b, a);
  }

  @Test
  void malformedOrNonFiniteScoresFallBack() {
    for (var scores : List.of(List.of(.8), List.of(Double.NaN, .5))) {
      ScoringModel s = (segments, q) -> Response.from(scores);
      assertThat(
              new RerankingContentRetriever(q -> List.of(a, b), s, 2, .2).retrieve(Query.from("q")))
          .containsExactly(a, b);
    }
  }

  @Test
  void zeroOrOneCandidateDoesNotCallScorer() {
    ScoringModel s =
        (segments, q) -> {
          throw new AssertionError();
        };
    assertThat(new RerankingContentRetriever(q -> List.of(), s, 2, .2).retrieve(Query.from("q")))
        .isEmpty();
    assertThat(new RerankingContentRetriever(q -> List.of(a), s, 2, .2).retrieve(Query.from("q")))
        .containsExactly(a);
  }

  @Test
  void allBelowThresholdKeepsHighestRankedCandidates() {
    ScoringModel s = (segments, q) -> Response.from(List.of(.1, .15));
    assertThat(
            new RerankingContentRetriever(q -> List.of(a, b), s, 1, .9).retrieve(Query.from("q")))
        .containsExactly(b);
  }

  private Query blankQuery() {
    Query q = org.mockito.Mockito.mock(Query.class);
    org.mockito.Mockito.when(q.text()).thenReturn(" ");
    return q;
  }
}
