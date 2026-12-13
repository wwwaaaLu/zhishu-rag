package com.shanyangcode.infinitechatagent.rag.retriever;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** Same embedding table as pgvector; ParadeDB pg_search 0.28+ SQL API, not Postgres ts_rank. */
public class PgBm25ContentRetriever implements ContentRetriever {
  private final JdbcTemplate jdbc;
  private final String table;
  private final int topN;
  private final ObjectMapper json = new ObjectMapper();

  public static String checkedTable(String table) {
    if (table == null || !table.matches("[a-z_][a-z0-9_]{0,44}"))
      throw new IllegalArgumentException(
          "pgvector.table must be a simple lower-case identifier (max 45 chars)");
    return table;
  }

  public PgBm25ContentRetriever(JdbcTemplate jdbc, String table, int topN) {
    this.jdbc = Objects.requireNonNull(jdbc);
    this.table = checkedTable(table);
    if (topN < 1) throw new IllegalArgumentException("topN must be positive");
    this.topN = topN;
  }

  @Override
  public List<Content> retrieve(Query query) {
    if (query.text() == null || query.text().isBlank()) return List.of();
    String sql =
        "SELECT text, metadata, pdb.score(embedding_id) AS score FROM \""
            + table
            + "\" WHERE text ||| ? ORDER BY score DESC, embedding_id ASC LIMIT ?";
    return jdbc.query(
        sql,
        (rs, row) -> {
          String metadata = rs.getString("metadata");
          try {
            Map<String, Object> map =
                metadata == null
                    ? Map.of()
                    : json.readValue(metadata, new TypeReference<Map<String, Object>>() {});
            return Content.from(TextSegment.from(rs.getString("text"), Metadata.from(map)));
          } catch (java.io.IOException e) {
            throw new IllegalStateException("Invalid stored metadata", e);
          }
        },
        new Object[] {query.text(), topN});
  }
}
