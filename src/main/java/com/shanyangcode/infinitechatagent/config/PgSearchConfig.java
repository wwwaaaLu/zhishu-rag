package com.shanyangcode.infinitechatagent.config;

import com.shanyangcode.infinitechatagent.job.PgBm25IndexInitializer;
import com.shanyangcode.infinitechatagent.rag.retriever.PgBm25ContentRetriever;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Configuration(proxyBeanMethods = false)
public class PgSearchConfig {
  @Bean
  public JdbcTemplate pgSearchJdbcTemplate(
      @Value("${pgvector.host}") String host,
      @Value("${pgvector.port}") int port,
      @Value("${pgvector.database}") String database,
      @Value("${pgvector.user}") String user,
      @Value("${pgvector.password}") String password) {
    DriverManagerDataSource ds =
        new DriverManagerDataSource(
            "jdbc:postgresql://"
                + host
                + ":"
                + port
                + "/"
                + database
                + "?connectTimeout=5&socketTimeout=10",
            user,
            password);
    JdbcTemplate jdbc = new JdbcTemplate(ds);
    jdbc.setQueryTimeout(10);
    return jdbc;
  }

  @Bean
  @ConditionalOnProperty(name = "rag.bm25.enabled", havingValue = "true", matchIfMissing = true)
  public PgBm25ContentRetriever bm25ContentRetriever(
      @Qualifier("pgSearchJdbcTemplate") JdbcTemplate jdbc,
      @Value("${pgvector.table}") String table,
      @Value("${rag.recall-top-n:20}") int topN) {
    return new PgBm25ContentRetriever(jdbc, table, topN);
  }

  @Bean
  @Order(20)
  @DependsOn("initEmbeddingStore")
  @ConditionalOnProperty(name = {"rag.bm25.enabled", "rag.bm25.initialize-index"}, havingValue = "true")
  public PgBm25IndexInitializer pgBm25IndexInitializer(
      @Qualifier("pgSearchJdbcTemplate") JdbcTemplate jdbc,
      @Value("${pgvector.table}") String table) {
    return new PgBm25IndexInitializer(jdbc, table);
  }
}
