package com.shanyangcode.infinitechatagent.service;

import com.shanyangcode.infinitechatagent.config.RagConfig;
import com.shanyangcode.infinitechatagent.rag.retriever.PgBm25ContentRetriever;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentService {
  public record Item(String id, String name, Integer bytes, int chunks, String status, Long created) {}
  public record Library(boolean enabled, List<Item> items) {}
  private final JdbcTemplate jdbc;
  private final EmbeddingStoreIngestor ingestor;
  private final String vectors;
  private final String documents;
  private final boolean enabled;
  private final Set<String> pending = ConcurrentHashMap.newKeySet();
  private boolean initialized;

  public DocumentService(@Qualifier("pgSearchJdbcTemplate") JdbcTemplate jdbc,
      EmbeddingStoreIngestor ingestor, @Value("${pgvector.table}") String table,
      @Value("${rag.documents-enabled:false}") boolean enabled) {
    this.jdbc = jdbc;
    this.ingestor = ingestor;
    this.vectors = "\"" + PgBm25ContentRetriever.checkedTable(table) + "\"";
    this.documents = "\"" + table + "_documents\"";
    this.enabled = enabled;
  }

  private synchronized void initialize() {
    if (!enabled) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "文档管理未开启");
    if (initialized) return;
    jdbc.execute("CREATE TABLE IF NOT EXISTS " + documents
        + " (id text PRIMARY KEY, name text NOT NULL UNIQUE, body bytea NOT NULL,"
        + " expected integer NOT NULL, created bigint NOT NULL, ready boolean NOT NULL DEFAULT false)");
    initialized = true;
  }

  public Library list() {
    List<Item> items = new ArrayList<>();
    if (enabled) initialize();
    if (enabled || Boolean.TRUE.equals(jdbc.queryForObject(
        "SELECT to_regclass(?) IS NOT NULL", Boolean.class, documents))) {
      items.addAll(jdbc.query(
          "SELECT d.id,d.name,octet_length(d.body) AS bytes,d.created,d.ready,d.expected,"
              + " coalesce(c.n,0) AS n FROM " + documents + " d LEFT JOIN "
              + "(SELECT metadata->>'zhishu_id' AS id,count(*) AS n FROM " + vectors
              + " GROUP BY 1) c ON c.id=d.id ORDER BY d.created DESC",
          (rs, row) -> {
            String id = rs.getString("id");
            int count = rs.getInt("n");
            boolean complete = rs.getBoolean("ready") && count == rs.getInt("expected");
            String status = pending.contains(id) ? "processing" : complete ? "ready" : "failed";
            return new Item(id, rs.getString("name"), rs.getInt("bytes"), count, status, rs.getLong("created"));
          }));
    }
    items.addAll(jdbc.query(
        "SELECT metadata->>'file_name' AS name,count(*) AS n FROM " + vectors
            + " WHERE (metadata->>'zhishu_id') IS NULL AND (metadata->>'file_name') IS NOT NULL"
            + " GROUP BY 1 ORDER BY 1",
        (rs, row) -> new Item(null, rs.getString("name"), null, rs.getInt("n"), "legacy", null)));
    return new Library(enabled, items);
  }

  public Item upload(MultipartFile file) {
    initialize();
    String name = file.getOriginalFilename();
    if (name == null || !name.equals(name.strip()) || name.startsWith(".")
        || !name.matches("(?i)[^\\\\/:*?\"<>|\\p{Cntrl}]{1,120}\\.(md|txt)"))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "仅接受无路径的 .md 或 .txt 文件名");
    if (file.getSize() > 65536)
      throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "文件不能超过 64 KB");
    byte[] bytes;
    String text;
    try {
      bytes = file.getBytes();
      text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().replaceFirst("^\uFEFF", "");
    } catch (IOException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请上传 UTF-8 编码的文本");
    }
    if (text.isBlank() || text.indexOf(0) >= 0)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文档为空或含有二进制内容");
    String id = UUID.randomUUID().toString();
    Metadata metadata = Metadata.from("file_name", name);
    metadata.put("zhishu_id", id);
    Document doc = Document.from(text, metadata);
    int expected = RagConfig.documentSplitter().split(doc).size();
    if (expected < 1 || expected > 32)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请将文档拆分为每份 1 至 32 个片段");
    long now = System.currentTimeMillis();
    pending.add(id);
    try {
      try {
        jdbc.update("INSERT INTO " + documents + " (id,name,body,expected,created) VALUES (?,?,?,?,?)",
            id, name, bytes, expected, now);
      } catch (DuplicateKeyException e) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "已有同名文档，请先核对列表");
      }
      try {
        ingestor.ingest(doc);
        Integer count = jdbc.queryForObject("SELECT count(*) FROM " + vectors
            + " WHERE metadata->>'zhishu_id'=?", Integer.class, id);
        if (!Objects.equals(count, expected)) throw new IllegalStateException("Incomplete index");
        jdbc.update("UPDATE " + documents + " SET ready=true WHERE id=?", id);
        return new Item(id, name, bytes.length, count, "ready", now);
      } catch (RuntimeException e) {
        jdbc.update("DELETE FROM " + vectors + " WHERE metadata->>'zhishu_id'=?", id);
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "向量化失败，原文已保留。请检查模型配置后删除失败记录再上传。");
      }
    } finally {
      pending.remove(id);
    }
  }

  public void delete(UUID documentId) {
    initialize();
    String id = documentId.toString();
    if (pending.contains(id)) throw new ResponseStatusException(HttpStatus.CONFLICT, "文档仍在处理中");
    // One PostgreSQL statement: a missing catalog ID can never delete any vectors.
    Integer removed = jdbc.queryForObject(
        "WITH removed AS (DELETE FROM " + documents + " WHERE id=? RETURNING id),"
            + " chunks AS (DELETE FROM " + vectors + " WHERE metadata->>'zhishu_id' IN (SELECT id FROM removed))"
            + " SELECT count(*) FROM removed", Integer.class, id);
    if (!Objects.equals(removed, 1)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "文档不存在或已删除");
  }
}
