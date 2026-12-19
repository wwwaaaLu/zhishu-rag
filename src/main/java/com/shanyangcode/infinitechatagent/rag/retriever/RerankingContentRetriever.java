package com.shanyangcode.infinitechatagent.rag.retriever;

import dev.langchain4j.model.scoring.ScoringModel;
import dev.langchain4j.rag.content.*;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Two-stage retrieval adapted from the teaching document; invalid scores also trigger fallback. */
public class RerankingContentRetriever implements TraceableRetriever {
  private static final Logger LOG = LoggerFactory.getLogger(RerankingContentRetriever.class);
  private final ContentRetriever base;
  private final ScoringModel scorer;
  private final int topK;
  private final double threshold;

  public RerankingContentRetriever(
      ContentRetriever base, ScoringModel scorer, int topK, double threshold) {
    this.base = Objects.requireNonNull(base);
    this.scorer = Objects.requireNonNull(scorer);
    if (topK < 1 || !Double.isFinite(threshold))
      throw new IllegalArgumentException("Invalid rerank settings");
    this.topK = topK;
    this.threshold = threshold;
  }

  @Override
  public List<Content> retrieve(Query query, RetrievalTrace trace) {
    List<Content> candidates = base instanceof HybridContentRetriever hybrid
        ? hybrid.retrieve(query, trace) : base.retrieve(query);
    if (trace != null) trace.rerank = "skipped";
    if (candidates == null || candidates.isEmpty()) return List.of();
    if (candidates.size() == 1) return List.copyOf(candidates);
    try {
      List<Double> scores =
          scorer
              .scoreAll(candidates.stream().map(Content::textSegment).toList(), query.text())
              .content();
      if (scores == null
          || scores.size() != candidates.size()
          || scores.stream().anyMatch(s -> s == null || !Double.isFinite(s)))
        throw new IllegalStateException("Incomplete rerank scores");
      List<Integer> order = new ArrayList<>();
      for (int i = 0; i < candidates.size(); i++) order.add(i);
      order.sort(Comparator.<Integer>comparingDouble(scores::get).reversed());
      List<Content> filtered =
          order.stream()
              .filter(i -> scores.get(i) >= threshold)
              .limit(topK)
              .map(candidates::get)
              .toList();
      if (trace != null) {
        trace.rerank = filtered.isEmpty() ? "below" : "applied";
        trace.threshold = threshold;
        for (int i = 0; i < candidates.size(); i++)
          trace.row(candidates.get(i)).score = scores.get(i);
      }
      return filtered.isEmpty()
          ? order.stream().limit(topK).map(candidates::get).toList()
          : filtered;
    } catch (RuntimeException e) {
      if (trace != null) trace.rerank = "fallback";
      LOG.warn("Rerank failed; returning fused candidates ({})", e.getClass().getSimpleName());
      return List.copyOf(candidates.subList(0, Math.min(topK, candidates.size())));
    }
  }
}
