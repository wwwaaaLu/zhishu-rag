package com.shanyangcode.infinitechatagent.rag;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.shanyangcode.infinitechatagent.job.PgBm25IndexInitializer;
import com.shanyangcode.infinitechatagent.rag.retriever.PgBm25ContentRetriever;
import dev.langchain4j.rag.query.Query;
import java.sql.ResultSet;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.*;

class PgBm25Tests {
  @Test
  void bindsQueryAndLimitAndRetainsSourceMetadata() throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    ResultSet rs = mock(ResultSet.class);
    when(rs.getString("text")).thenReturn("doc.md\nBM25 result");
    when(rs.getString("metadata")).thenReturn("{\"file_name\":\"doc.md\"}");
    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenAnswer(
            i -> {
              String sql = i.getArgument(0);
              assertThat(sql).contains("pdb.score", "|||", "LIMIT ?");
              assertThat(sql).doesNotContain("x' OR 1=1");
              Object[] args = (Object[]) i.getRawArguments()[2];
              assertThat(args).containsExactly("x' OR 1=1", 20);
              RowMapper<?> mapper = i.getArgument(1);
              return List.of(mapper.mapRow(rs, 0));
            });
    var result =
        new PgBm25ContentRetriever(jdbc, "agent_embedding", 20).retrieve(Query.from("x' OR 1=1"));
    assertThat(result).hasSize(1);
    assertThat(result.get(0).textSegment().metadata().getString("file_name")).isEqualTo("doc.md");
  }

  @Test
  void blankInputDoesNotQueryDatabase() {
    JdbcTemplate j = mock(JdbcTemplate.class);
    assertThat(new PgBm25ContentRetriever(j, "agent_embedding", 20).retrieve(blankQuery()))
        .isEmpty();
    verifyNoInteractions(j);
  }

  @Test
  void invalidIdentifierRejectedBeforeSql() {
    assertThatThrownBy(
            () -> new PgBm25ContentRetriever(mock(JdbcTemplate.class), "x;DROP TABLE t", 20))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void queryFailureIsVisibleToHybridFallback() {
    JdbcTemplate j = mock(JdbcTemplate.class);
    when(j.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenThrow(new IllegalStateException());
    assertThatThrownBy(
            () -> new PgBm25ContentRetriever(j, "agent_embedding", 20).retrieve(Query.from("q")))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void indexInitializationNeverDropsOrInstallsExtensions() {
    JdbcTemplate j = mock(JdbcTemplate.class);
    when(j.queryForObject(anyString(), eq(String.class))).thenReturn("0.28.0");
    new PgBm25IndexInitializer(j, "agent_embedding").run();
    var c = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(j).execute(c.capture());
    assertThat(c.getValue())
        .contains("CREATE INDEX IF NOT EXISTS", "USING paradedb", "chinese_compatible")
        .doesNotContain("DROP", "CREATE EXTENSION");
  }

  @Test
  void missingExtensionStopsExplicitInitialization() {
    JdbcTemplate j = mock(JdbcTemplate.class);
    assertThatThrownBy(() -> new PgBm25IndexInitializer(j, "agent_embedding").run())
        .isInstanceOf(IllegalStateException.class);
    verify(j, never()).execute(anyString());
  }

  private Query blankQuery() {
    Query q = org.mockito.Mockito.mock(Query.class);
    org.mockito.Mockito.when(q.text()).thenReturn(" ");
    return q;
  }
}
