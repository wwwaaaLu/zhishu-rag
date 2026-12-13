package com.shanyangcode.infinitechatagent.job;

import com.shanyangcode.infinitechatagent.rag.retriever.PgBm25ContentRetriever;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;

/** Opt-in only: never drops data/indexes or installs an extension. */
public class PgBm25IndexInitializer implements CommandLineRunner {
  private final JdbcTemplate jdbc;
  private final String table;

  public PgBm25IndexInitializer(JdbcTemplate jdbc, String table) {
    this.jdbc = jdbc;
    this.table = PgBm25ContentRetriever.checkedTable(table);
  }

  @Override
  public void run(String... args) {
    String version =
        jdbc.queryForObject(
            "SELECT extversion FROM pg_extension WHERE extname = 'pg_search'", String.class);
    if (version == null || !version.matches("0\\.(2[89]|[3-9][0-9])\\..*"))
      throw new IllegalStateException(
          "pg_search 0.28+ is required; install/configure it explicitly before enabling BM25"
              + " initialization");
    jdbc.execute(
        "CREATE INDEX IF NOT EXISTS \""
            + table
            + "_bm25_idx\" ON \""
            + table
            + "\" USING paradedb (embedding_id, (text::pdb.chinese_compatible))");
  }
}
