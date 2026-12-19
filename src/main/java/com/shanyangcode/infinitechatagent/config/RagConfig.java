package com.shanyangcode.infinitechatagent.config;

import com.shanyangcode.infinitechatagent.rag.retriever.*;
import com.shanyangcode.infinitechatagent.rag.splitter.MarkdownHeadingSplitter;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.scoring.ScoringModel;
import dev.langchain4j.rag.content.retriever.*;
import dev.langchain4j.store.embedding.*;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.*;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
public class RagConfig {
  @Bean
  public EmbeddingStoreIngestor embeddingStoreIngestor(
      EmbeddingModel model, EmbeddingStore<TextSegment> store) {
    return buildIngestor(model, store);
  }

  public static MarkdownHeadingSplitter documentSplitter() {
    return new MarkdownHeadingSplitter(3, 1500, DocumentSplitters.recursive(1000, 100));
  }

  public EmbeddingStoreIngestor buildIngestor(
      EmbeddingModel model, EmbeddingStore<TextSegment> store) {
    return EmbeddingStoreIngestor.builder()
        .documentSplitter(documentSplitter())
        .textSegmentTransformer(
            segment -> {
              String file = segment.metadata().getString("file_name");
              return TextSegment.from(
                  (file == null ? "" : file + "\n") + segment.text(), segment.metadata().copy());
            })
        .embeddingModel(model)
        .embeddingStore(store)
        .build();
  }

  @Bean
  public ContentRetriever vectorContentRetriever(
      EmbeddingModel model,
      EmbeddingStore<TextSegment> store,
      @Value("${rag.recall-top-n:20}") int topN,
      @Value("${rag.vector-min-score:0.25}") double minScore) {
    return EmbeddingStoreContentRetriever.builder()
        .embeddingModel(model)
        .embeddingStore(store)
        .maxResults(topN)
        .minScore(minScore)
        .build();
  }

  @Bean
  public HybridContentRetriever hybridContentRetriever(
      @Qualifier("vectorContentRetriever") ContentRetriever vector,
      ObjectProvider<PgBm25ContentRetriever> bm25,
      @Value("${rag.recall-top-n:20}") int topN,
      @Value("${rag.rrf-k:60}") double k) {
    PgBm25ContentRetriever sparse = bm25.getIfAvailable();
    return new HybridContentRetriever(vector, sparse, topN, k);
  }

  @Bean
  @Primary
  public TraceableRetriever contentRetriever(
      HybridContentRetriever hybrid,
      ObjectProvider<ScoringModel> scorer,
      @Value("${rag.rerank-top-k:5}") int topK,
      @Value("${rag.rerank-min-score:0.2}") double threshold) {
    ScoringModel model = scorer.getIfAvailable();
    return model == null
        ? (query, trace) -> hybrid.retrieve(query, trace).stream().limit(topK).toList()
        : new RerankingContentRetriever(hybrid, model, topK, threshold);
  }
}
