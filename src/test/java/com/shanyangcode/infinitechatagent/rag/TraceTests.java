package com.shanyangcode.infinitechatagent.rag;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.shanyangcode.infinitechatagent.rag.retriever.*;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.scoring.ScoringModel;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.query.Query;
import java.util.List;
import org.junit.jupiter.api.Test;

class TraceTests {
  private final Content a = Content.from("a");
  private final Content b = Content.from("b");
  private final HybridContentRetriever hybrid =
      new HybridContentRetriever(q -> List.of(a,a,b), q -> List.of(b,a), 2, 60);
  private final ScoringModel scorer = mock(ScoringModel.class);
  private final TraceableRetriever ranker = new RerankingContentRetriever(hybrid, scorer, 2, .5);
  private final RetrievalTrace trace = new RetrievalTrace();

  @Test void recordsActualDeduplicatedRanksWithoutRepeatingScoring() {
    when(scorer.scoreAll(anyList(),anyString())).thenReturn(Response.from(List.of(.1,.9)));
    var hits = ranker.retrieve(Query.from("q"), trace);
    trace.selected(hits);
    var report = trace.report();
    assertThat(report.rerank()).isEqualTo("applied");
    var row = report.rows().get(1);
    assertThat(row.vectorRank).isEqualTo(2);
    assertThat(row.bm25Rank).isEqualTo(1);
    assertThat(row.rrf).isEqualTo(1.0/61+1.0/62);
    assertThat(row.score).isEqualTo(.9);
    assertThat(row.selected).isEqualTo(1);
    assertThat(report.rows().get(0).selected).isNull();
    verify(scorer).scoreAll(anyList(),anyString());
  }

  @Test void handlesStringMetadataWithoutReturningLocalPaths() {
    var metadata = dev.langchain4j.data.document.Metadata.from("file_name", "/local/docs/report.md");
    metadata.put("index", "3");
    trace.selected(List.of(Content.from(dev.langchain4j.data.segment.TextSegment.from("text", metadata))));
    var row = trace.report().rows().get(0);
    assertThat(row.file).isEqualTo("report.md");
    assertThat(row.index).isEqualTo(3);
  }

  @Test void failuresAreNotShownAsZeroScores() {
    when(scorer.scoreAll(anyList(),anyString())).thenThrow(new IllegalStateException());
    assertThat(ranker.retrieve(Query.from("q"), trace)).containsExactly(a,b);
    assertThat(trace.report().rerank()).isEqualTo("fallback");
    assertThat(trace.report().rows()).allMatch(r -> r.score == null);
  }

  @Test void distinguishDisabledFailedAndSkipped() {
    var denseOnly = new HybridContentRetriever(q -> List.of(a), null, 1, 60);
    new RerankingContentRetriever(denseOnly,scorer,1,.5).retrieve(Query.from("q"),trace);
    assertThat(trace.report().bm25()).isEqualTo("disabled");
    assertThat(trace.report().rerank()).isEqualTo("skipped");
    var other = new RetrievalTrace();
    new HybridContentRetriever(q -> {throw new IllegalStateException();}, q -> List.of(b), 1, 60)
        .retrieve(Query.from("q"),other);
    assertThat(other.report().vector()).isEqualTo("failed");
    assertThat(trace.report().rows().get(0).text).isEqualTo("a");
    verifyNoInteractions(scorer);
  }

  @Test void belowThresholdKeepsOrderOfActualScores() {
    when(scorer.scoreAll(anyList(),anyString())).thenReturn(Response.from(List.of(.1,.2)));
    assertThat(ranker.retrieve(Query.from("q"), trace)).containsExactly(b,a);
    assertThat(trace.report().rerank()).isEqualTo("below");
  }
}
