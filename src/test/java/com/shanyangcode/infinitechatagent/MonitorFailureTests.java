package com.shanyangcode.infinitechatagent;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.shanyangcode.infinitechatagent.Monitor.*;
import com.shanyangcode.infinitechatagent.ai.AiChat;
import com.shanyangcode.infinitechatagent.controller.AiChatController;
import com.shanyangcode.infinitechatagent.model.dto.ChatRequest;
import dev.langchain4j.model.chat.listener.*;
import dev.langchain4j.model.output.TokenUsage;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

class MonitorFailureTests {
  @AfterEach
  void clear() {
    MonitorContextHolder.clearContext();
  }

  private ChatRequest request() {
    ChatRequest q = new ChatRequest();
    q.setUserId(7L);
    q.setSessionId(9L);
    q.setPrompt("q");
    return q;
  }

  @Test
  void normalChatFailureCannotLeakThreadLocal() {
    var ai = mock(AiChat.class);
    when(ai.chat(9L, "q")).thenThrow(new IllegalStateException());
    var c = new AiChatController();
    ReflectionTestUtils.setField(c, "aiChat", ai);
    assertThatThrownBy(() -> c.chat(request())).isInstanceOf(IllegalStateException.class);
    assertThat(MonitorContextHolder.getContext()).isNull();
  }

  @Test
  void streamFactoryFailureCannotLeakThreadLocal() {
    var ai = mock(AiChat.class);
    when(ai.streamChat(9L, "q")).thenThrow(new IllegalStateException());
    var c = new AiChatController();
    ReflectionTestUtils.setField(c, "aiChat", ai);
    assertThatThrownBy(() -> c.streamChat(request()).blockLast())
        .isInstanceOf(IllegalStateException.class);
    assertThat(MonitorContextHolder.getContext()).isNull();
  }

  @Test
  void streamErrorSignalCleansUpContext() {
    var ai = mock(AiChat.class);
    when(ai.streamChat(9L, "q")).thenReturn(Flux.error(new IllegalStateException()));
    var c = new AiChatController();
    ReflectionTestUtils.setField(c, "aiChat", ai);
    assertThatThrownBy(() -> c.streamChat(request()).blockLast())
        .isInstanceOf(IllegalStateException.class);
    assertThat(MonitorContextHolder.getContext()).isNull();
  }

  @Test
  void listenerRecordsRequestLatencyAndTokensWithNullableIdentity() {
    var collector = mock(AiModelMetricsCollector.class);
    var listener = new AiModelMonitorListener();
    ReflectionTestUtils.setField(listener, "aiModelMetricsCollector", collector);
    Map<Object, Object> attributes = new HashMap<>();
    var req = mock(ChatModelRequestContext.class, RETURNS_DEEP_STUBS);
    when(req.attributes()).thenReturn(attributes);
    when(req.chatRequest().modelName()).thenReturn("test-model");
    MonitorContextHolder.setContext(MonitorContext.builder().build());
    listener.onRequest(req);
    MonitorContextHolder.clearContext();
    var response = mock(ChatModelResponseContext.class, RETURNS_DEEP_STUBS);
    when(response.attributes()).thenReturn(attributes);
    when(response.chatResponse().metadata().modelName()).thenReturn("test-model");
    when(response.chatResponse().metadata().tokenUsage()).thenReturn(new TokenUsage(3, 5));
    listener.onResponse(response);
    verify(collector).recordRequest("unknown", "unknown", "test-model", "started");
    verify(collector).recordRequest("unknown", "unknown", "test-model", "success");
    verify(collector).recordTokenUsage("unknown", "unknown", "test-model", "total", 8);
    verify(collector).recordResponseTime(eq("unknown"), eq("unknown"), eq("test-model"), any());
  }

  @Test
  void errorCallbackUsesCapturedContextAfterCallerIsGone() {
    var collector = mock(AiModelMetricsCollector.class);
    var listener = new AiModelMonitorListener();
    ReflectionTestUtils.setField(listener, "aiModelMetricsCollector", collector);
    Map<Object, Object> attributes = new HashMap<>();
    var req = mock(ChatModelRequestContext.class, RETURNS_DEEP_STUBS);
    when(req.attributes()).thenReturn(attributes);
    when(req.chatRequest().modelName()).thenReturn("test-model");
    MonitorContextHolder.setContext(MonitorContext.builder().userId(7L).sessionId(9L).build());
    listener.onRequest(req);
    MonitorContextHolder.clearContext();
    var error = mock(ChatModelErrorContext.class, RETURNS_DEEP_STUBS);
    when(error.attributes()).thenReturn(attributes);
    when(error.chatRequest().modelName()).thenReturn("test-model");
    when(error.error()).thenReturn(new IllegalStateException("synthetic"));
    listener.onError(error);
    verify(collector).recordError("7", "9", "test-model", "synthetic");
  }
}
