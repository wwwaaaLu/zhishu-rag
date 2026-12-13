package com.shanyangcode.infinitechatagent.service;

import dev.langchain4j.data.document.*;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** One append/ingest path shared by HTTP and @Tool; reports the committed stage. */
@Service
public class KnowledgeWriteService {
  public enum Status {
    SUCCESS,
    FILE_FAILED,
    VECTOR_FAILED,
    INVALID_INPUT
  }

  public record Result(Status status, String sourceName) {}

  private final EmbeddingStoreIngestor ingestor;
  private final Path root;

  public KnowledgeWriteService(
      EmbeddingStoreIngestor ingestor, @Value("${rag.docs-path}") String docsPath) {
    this.ingestor = ingestor;
    this.root = Path.of(docsPath).toAbsolutePath().normalize();
  }

  public synchronized Result append(String question, String answer, String name) {
    if (question == null || question.isBlank() || answer == null || answer.isBlank())
      return new Result(Status.INVALID_INPUT, name);
    if (name == null || name.isBlank()) name = "InfiniteChat.md";
    if (!name.endsWith(".md")) name += ".md";
    if (name.length() > 200
        || name.indexOf(0) >= 0
        || name.contains("/")
        || name.contains("\\")
        || name.contains(":")
        || name.startsWith(".")) return new Result(Status.INVALID_INPUT, name);
    Path target = root.resolve(name).normalize();
    if (!target.startsWith(root)) return new Result(Status.INVALID_INPUT, name);
    String content = "### Q：" + question + "\n\nA：" + answer;
    try {
      Files.createDirectories(root);
      if (Files.isSymbolicLink(target) || Files.isSymbolicLink(root))
        return new Result(Status.INVALID_INPUT, name);
      Files.writeString(
          target,
          "\n\n" + content,
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE,
          StandardOpenOption.APPEND);
    } catch (IOException e) {
      return new Result(Status.FILE_FAILED, name);
    }
    try {
      ingestor.ingest(Document.from(content, Metadata.from("file_name", name)));
      return new Result(Status.SUCCESS, name);
    } catch (RuntimeException e) {
      return new Result(Status.VECTOR_FAILED, name);
    }
  }

  public String message(Result result) {
    return switch (result.status()) {
      case SUCCESS -> "插入成功：已同步至 " + result.sourceName() + " 及向量数据库";
      case FILE_FAILED -> "插入失败：无法写入本地文件";
      case VECTOR_FAILED -> "插入部分成功：文件已写入，但向量库更新失败";
      case INVALID_INPUT -> "插入失败：问题、答案或 Markdown 文件名无效";
    };
  }
}
