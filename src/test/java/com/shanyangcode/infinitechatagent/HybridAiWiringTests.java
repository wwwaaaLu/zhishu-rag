package com.shanyangcode.infinitechatagent;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.shanyangcode.infinitechatagent.ai.*;
import com.shanyangcode.infinitechatagent.config.RagConfig;
import com.shanyangcode.infinitechatagent.rag.retriever.*;
import dev.langchain4j.community.store.memory.chat.redis.RedisChatMemoryStore;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.*;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.scoring.ScoringModel;
import dev.langchain4j.rag.content.*;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.store.embedding.*;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class HybridAiWiringTests {
  @Test
  void aiServiceActuallyReceivesRerankedDenseAndSparseContext() {
    EmbeddingModel embed =
        segments ->
            Response.from(segments.stream().map(s -> Embedding.from(new float[] {1, 0})).toList());
    InMemoryEmbeddingStore<TextSegment> store = new InMemoryEmbeddingStore<>();
    store.add(Embedding.from(new float[] {1, 0}), TextSegment.from("dense-evidence"));
    PgBm25ContentRetriever bm25 = mock(PgBm25ContentRetriever.class);
    when(bm25.retrieve(any())).thenReturn(List.of(Content.from("sparse-evidence")));
    ScoringModel scorer = mock(ScoringModel.class);
    when(scorer.scoreAll(anyList(), anyString())).thenReturn(Response.from(List.of(.5, .9)));
    ChatModel chat = mock(ChatModel.class);
    when(chat.chat(any(ChatRequest.class)))
        .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("verified-answer")).build());
    Map<Object, List<?>> memoryData = new HashMap<>();
    RedisChatMemoryStore memory =
        mock(
            RedisChatMemoryStore.class,
            invocation -> {
              switch (invocation.getMethod().getName()) {
                case "getMessages":
                  return memoryData.getOrDefault(invocation.getArgument(0), List.of());
                case "updateMessages":
                  memoryData.put(
                      invocation.getArgument(0), new ArrayList<>(invocation.getArgument(1)));
                  return null;
                case "deleteMessages":
                  memoryData.remove(invocation.getArgument(0));
                  return null;
                default:
                  return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
              }
            });
    new ApplicationContextRunner()
        .withUserConfiguration(RagConfig.class, AiChatService.class)
        .withBean(EmbeddingModel.class, () -> embed)
        .withBean(EmbeddingStore.class, () -> store)
        .withBean(PgBm25ContentRetriever.class, () -> bm25)
        .withBean(ScoringModel.class, () -> scorer)
        .withBean(ChatModel.class, () -> chat)
        .withBean(StreamingChatModel.class, () -> mock(StreamingChatModel.class))
        .withBean(RedisChatMemoryStore.class, () -> memory)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context.getBean(ContentRetriever.class))
                  .isInstanceOf(RerankingContentRetriever.class);
              assertThat(context.getBean(AiChat.class).chat(91L, "question"))
                  .isEqualTo("verified-answer");
              var captured = org.mockito.ArgumentCaptor.forClass(ChatRequest.class);
              verify(chat).chat(captured.capture());
              String text = captured.getValue().messages().toString();
              assertThat(text).contains("知枢");
              assertThat(text).contains("sparse-evidence", "dense-evidence");
              assertThat(text.indexOf("sparse-evidence"))
                  .isLessThan(text.indexOf("dense-evidence"));
              verify(scorer).scoreAll(anyList(), eq("question"));
              verify(bm25).retrieve(any());
            });
  }
}
