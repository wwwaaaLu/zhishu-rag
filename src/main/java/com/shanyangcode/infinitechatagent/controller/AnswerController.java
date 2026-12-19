package com.shanyangcode.infinitechatagent.controller;

import com.shanyangcode.infinitechatagent.Monitor.MonitorContext;
import com.shanyangcode.infinitechatagent.Monitor.MonitorContextHolder;
import com.shanyangcode.infinitechatagent.ai.*;
import com.shanyangcode.infinitechatagent.model.dto.ChatRequest;
import com.shanyangcode.infinitechatagent.rag.retriever.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

@RestController
public class AnswerController {
  private final AiChatService factory;
  private final TraceableRetriever retriever;

  public AnswerController(AiChatService factory, TraceableRetriever retriever) {
    this.factory = factory;
    this.retriever = retriever;
  }

  public record Answer(String answer, RetrievalTrace.Report trace) {}

  private AiChat prepare(ChatRequest request, RetrievalTrace trace) {
    if (request.getSessionId() == null || request.getSessionId() <= 0
        || request.getPrompt() == null || request.getPrompt().isBlank() || request.getPrompt().length() > 8000)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的会话或问题");
    MonitorContextHolder.setContext(MonitorContext.builder()
        .userId(request.getUserId()).sessionId(request.getSessionId()).build());
    // Bind to this call, never to a shared session ID or a worker thread.
    return factory.create(query -> retriever.retrieve(query, trace));
  }

  @PostMapping("/answer")
  public Answer answer(@RequestBody ChatRequest request, HttpServletRequest http) {
    LocalAccess.check(http);
    RetrievalTrace trace = new RetrievalTrace();
    try {
      var result = prepare(request, trace).answer(request.getSessionId(), request.getPrompt());
      trace.selected(result.sources());
      if (result.toolExecutions() != null)
        result.toolExecutions().forEach(tool -> trace.tool(tool.request().name()));
      return new Answer(result.content(), trace.report());
    } finally {
      MonitorContextHolder.clearContext();
    }
  }

  @PostMapping(value = "/streamAnswer", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public Flux<Answer> stream(@RequestBody ChatRequest request, HttpServletRequest http) {
    LocalAccess.check(http);
    return Flux.create(sink -> {
      RetrievalTrace trace = new RetrievalTrace();
      try {
        prepare(request, trace).streamAnswer(request.getSessionId(), request.getPrompt())
            .onRetrieved(trace::selected)
            .onToolExecuted(tool -> trace.tool(tool.request().name()))
            .onPartialResponse(text -> sink.next(new Answer(text, null)))
            .onCompleteResponse(response -> {
              sink.next(new Answer(null, trace.report()));
              sink.complete();
            })
            .onError(error -> {
              sink.next(new Answer(null, null));
              sink.complete();
            }).start();
      } catch (RuntimeException ex) {
        sink.next(new Answer(null, null));
        sink.complete();
      } finally {
        MonitorContextHolder.clearContext();
      }
    });
  }
}
