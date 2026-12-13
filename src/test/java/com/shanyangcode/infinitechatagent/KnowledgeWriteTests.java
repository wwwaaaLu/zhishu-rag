package com.shanyangcode.infinitechatagent;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.shanyangcode.infinitechatagent.config.RagConfig;
import com.shanyangcode.infinitechatagent.controller.AiChatController;
import com.shanyangcode.infinitechatagent.model.dto.KnowledgeRequest;
import com.shanyangcode.infinitechatagent.rag.retriever.HybridContentRetriever;
import com.shanyangcode.infinitechatagent.service.KnowledgeWriteService;
import com.shanyangcode.infinitechatagent.tool.RagTool;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.rag.content.retriever.*;
import dev.langchain4j.rag.query.Query;
import dev.langchain4j.store.embedding.*;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

class KnowledgeWriteTests {
  @TempDir Path dir;

  private KnowledgeWriteService service(EmbeddingStoreIngestor ingestor) {
    return new KnowledgeWriteService(ingestor, dir.toString());
  }

  @Test
  void httpAppendCanBeRetrievedThroughTheNewChain() throws Exception {
    EmbeddingModel model =
        segments ->
            Response.from(segments.stream().map(s -> Embedding.from(new float[] {1, 0})).toList());
    InMemoryEmbeddingStore<TextSegment> store = new InMemoryEmbeddingStore<>();
    var ingest = new RagConfig().buildIngestor(model, store);
    var controller = new AiChatController();
    ReflectionTestUtils.setField(controller, "knowledgeWriteService", service(ingest));
    ReflectionTestUtils.setField(controller, "knowledgeWriteEnabled", true);
    KnowledgeRequest req = new KnowledgeRequest();
    req.setQuestion("new identifier?");
    req.setAnswer("DELTA-59");
    req.setSourceName("fresh.md");
    assertThat(controller.insertKnowledge(req)).contains("插入成功");
    assertThat(Files.readString(dir.resolve("fresh.md"))).contains("### Q：", "DELTA-59");
    var vector =
        EmbeddingStoreContentRetriever.builder()
            .embeddingStore(store)
            .embeddingModel(model)
            .build();
    var hybrid = new HybridContentRetriever(vector, q -> List.of(), 20, 60);
    assertThat(hybrid.retrieve(Query.from("new identifier")))
        .anySatisfy(c -> assertThat(c.textSegment().text()).contains("DELTA-59"));
  }

  @Test
  void toolUsesTheSameWritePipeline() throws Exception {
    var ingestor = mock(EmbeddingStoreIngestor.class);
    var tool = new RagTool();
    ReflectionTestUtils.setField(tool, "knowledgeWriteService", service(ingestor));
    assertThat(tool.addKnowledgeToRag("q", "a", "tool-doc")).contains("成功");
    assertThat(Files.readString(dir.resolve("tool-doc.md"))).contains("q", "a");
    verify(ingestor).ingest(any(dev.langchain4j.data.document.Document.class));
  }

  @Test
  void vectorFailureReportsPartialSuccessForHttpAndTool() throws Exception {
    var ingestor = mock(EmbeddingStoreIngestor.class);
    doThrow(new IllegalStateException("private-provider-detail"))
        .when(ingestor)
        .ingest(any(dev.langchain4j.data.document.Document.class));
    var controller = new AiChatController();
    ReflectionTestUtils.setField(controller, "knowledgeWriteService", service(ingestor));
    ReflectionTestUtils.setField(controller, "knowledgeWriteEnabled", true);
    KnowledgeRequest req = new KnowledgeRequest();
    req.setQuestion("q");
    req.setAnswer("a");
    req.setSourceName("partial.md");
    assertThat(controller.insertKnowledge(req))
        .contains("部分成功", "文件已写入", "向量库更新失败")
        .doesNotContain("private-provider-detail");
    var tool = new RagTool();
    ReflectionTestUtils.setField(tool, "knowledgeWriteService", service(ingestor));
    assertThat(tool.addKnowledgeToRag("q2", "a2", "tool-partial.md"))
        .contains("部分成功")
        .doesNotContain("private-provider-detail");
    assertThat(Files.readString(dir.resolve("partial.md"))).contains("q");
  }

  @Test
  void fileFailureNeverCallsEmbedding() throws Exception {
    var ingestor = mock(EmbeddingStoreIngestor.class);
    Path file = dir.resolve("not-directory");
    Files.writeString(file, "x");
    assertThat(
            new KnowledgeWriteService(ingestor, file.toString()).append("q", "a", "x.md").status())
        .isEqualTo(KnowledgeWriteService.Status.FILE_FAILED);
    verifyNoInteractions(ingestor);
  }

  @Test
  void traversalAndAbsolutePathsAreRejectedBeforeWriting() {
    var i = mock(EmbeddingStoreIngestor.class);
    for (String n : List.of("../escape.md", "/absolute.md", "a/b.md", "a\\b.md")) {
      assertThat(service(i).append("q", "a", n).status())
          .isEqualTo(KnowledgeWriteService.Status.INVALID_INPUT);
    }
    verifyNoInteractions(i);
  }

  @Test
  void defaultsToMarkdownAndAppendsRatherThanOverwrites() throws Exception {
    var i = mock(EmbeddingStoreIngestor.class);
    var s = service(i);
    s.append("first", "a", null);
    s.append("second", "b", null);
    assertThat(Files.readString(dir.resolve("InfiniteChat.md"))).contains("first", "second");
  }
}
