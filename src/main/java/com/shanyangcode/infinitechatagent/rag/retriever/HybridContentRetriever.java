package com.shanyangcode.infinitechatagent.rag.retriever;

import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** RRF from the teaching document; duplicates contribute at most once per route. */
public class HybridContentRetriever implements ContentRetriever {
  private static final Logger LOG = LoggerFactory.getLogger(HybridContentRetriever.class);
  private final ContentRetriever vector, bm25;
  private final int topN;
  private final double k;

  public HybridContentRetriever(
      ContentRetriever vector, ContentRetriever bm25, int topN, double k) {
    this.vector = Objects.requireNonNull(vector);
    this.bm25 = Objects.requireNonNull(bm25);
    if (topN < 1 || !Double.isFinite(k) || k <= 0)
      throw new IllegalArgumentException("Invalid RRF settings");
    this.topN = topN;
    this.k = k;
  }

  @Override
  public List<Content> retrieve(Query query) {
    if (query.text() == null || query.text().isBlank()) return List.of();
    List<Content> dense = List.of(), sparse = List.of();
    int failures = 0;
    try {
      dense = vector.retrieve(query);
    } catch (RuntimeException e) {
      failures++;
      LOG.warn("Vector recall failed ({})", e.getClass().getSimpleName());
    }
    try {
      sparse = bm25.retrieve(query);
    } catch (RuntimeException e) {
      failures++;
      LOG.warn("BM25 recall failed ({})", e.getClass().getSimpleName());
    }
    if (failures == 2) throw new IllegalStateException("Both retrieval routes failed");
    Map<String, Double> scores = new LinkedHashMap<>();
    Map<String, Content> contents = new LinkedHashMap<>();
    accumulate(dense, scores, contents);
    accumulate(sparse, scores, contents);
    return scores.entrySet().stream()
        .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
        .limit(topN)
        .map(e -> contents.get(e.getKey()))
        .toList();
  }

  private void accumulate(
      List<Content> hits, Map<String, Double> scores, Map<String, Content> contents) {
    if (hits == null) return;
    Set<String> seen = new HashSet<>();
    int rank = 0;
    for (Content c : hits) {
      if (c == null || c.textSegment() == null || c.textSegment().text().isBlank()) continue;
      // Ingestion prefixes file_name in text in both routes; this key matches the same stored
      // chunk.
      String key = c.textSegment().text();
      if (!seen.add(key)) continue;
      rank++;
      contents.putIfAbsent(key, c);
      scores.merge(key, 1.0 / (k + rank), Double::sum);
    }
  }
}
