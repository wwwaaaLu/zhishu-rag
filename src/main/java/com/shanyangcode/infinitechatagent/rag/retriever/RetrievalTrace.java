package com.shanyangcode.infinitechatagent.rag.retriever;

import dev.langchain4j.rag.content.Content;
import java.util.*;

/** One instance per invocation. Never attach diagnostics to Redis messages or model prompts. */
public final class RetrievalTrace {
  public static final class Row {
    public String file;
    public String text;
    public Integer index, vectorRank, bm25Rank, fusionRank, selected;
    public Double rrf, score;
  }

  public record Report(String vector, String bm25, double k, String rerank, Double threshold,
                       List<Row> rows, List<String> tools) {}

  private final Map<String, Row> rows = new LinkedHashMap<>();
  private final List<String> tools = new ArrayList<>();
  String vector = "unavailable", bm25 = "unavailable", rerank = "disabled";
  double k;
  Double threshold;

  void start(double k, boolean sparse) {
    this.k = k;
    vector = "ok";
    bm25 = sparse ? "ok" : "disabled";
  }

  Row row(Content content) {
    var segment = content.textSegment();
    return rows.computeIfAbsent(segment.text(), text -> {
      Row row = new Row();
      Object file = segment.metadata().toMap().get("file_name");
      row.file = file instanceof String name ? name.replaceFirst("^.*[/\\\\]", "") : "未知来源";
      Object index = segment.metadata().toMap().get("index");
      // pgvector can return numeric metadata as strings.
      if (index != null && index.toString().matches("[0-9]{1,9}"))
        row.index = Integer.parseInt(index.toString());
      row.text = text.codePointCount(0, text.length()) > 140
          ? text.substring(0, text.offsetByCodePoints(0, 140)) + "…" : text;
      return row;
    });
  }

  void hit(Content content, boolean dense, int rank) {
    if (dense) row(content).vectorRank = rank;
    else row(content).bm25Rank = rank;
  }

  void fused(List<Content> fused, Map<String, Double> scores) {
    rows.forEach((key, value) -> value.rrf = scores.get(key));
    for (int i = 0; i < fused.size(); i++) row(fused.get(i)).fusionRank = i + 1;
  }

  public void selected(List<Content> sources) {
    if (sources == null) return;
    for (int i = 0; i < sources.size(); i++) {
      Content source = sources.get(i);
      Row row = row(source);
      row.selected = i + 1;
      row.text = source.textSegment().text();
    }
  }

  public void tool(String name) { tools.add(name); }

  public Report report() {
    return new Report(vector, bm25, k, rerank, threshold, List.copyOf(rows.values()), List.copyOf(tools));
  }
}
