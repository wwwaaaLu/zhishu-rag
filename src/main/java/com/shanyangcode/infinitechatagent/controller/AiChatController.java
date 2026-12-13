package com.shanyangcode.infinitechatagent.controller;

import com.shanyangcode.infinitechatagent.Monitor.MonitorContext;
import com.shanyangcode.infinitechatagent.Monitor.MonitorContextHolder;
import com.shanyangcode.infinitechatagent.ai.AiChat;
import com.shanyangcode.infinitechatagent.service.KnowledgeWriteService;
import com.shanyangcode.infinitechatagent.model.dto.ChatRequest;
import com.shanyangcode.infinitechatagent.model.dto.KnowledgeRequest;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

@RestController
@Slf4j
public class AiChatController {

  @Resource private AiChat aiChat;

  @Resource
  private KnowledgeWriteService knowledgeWriteService;

  @Value("${rag.knowledge-write-enabled:false}")
  private boolean knowledgeWriteEnabled;


  @PostMapping("/chat")
  public String chat(@RequestBody ChatRequest chatRequest) {
    MonitorContextHolder.setContext(
        MonitorContext.builder()
            .userId(chatRequest.getUserId())
            .sessionId(chatRequest.getSessionId())
            .build());
    try {
      return aiChat.chat(chatRequest.getSessionId(), chatRequest.getPrompt());
    } finally {
      MonitorContextHolder.clearContext();
    }
  }


  @PostMapping("/streamChat")
  public Flux<String> streamChat(@RequestBody ChatRequest chatRequest) {
    MonitorContext context =
        MonitorContext.builder()
            .userId(chatRequest.getUserId())
            .sessionId(chatRequest.getSessionId())
            .build();

    return Flux.defer(
        () -> {
          MonitorContextHolder.setContext(context);
          try {
            return aiChat
                .streamChat(chatRequest.getSessionId(), chatRequest.getPrompt())
                .doFinally(signal -> MonitorContextHolder.clearContext());
          } catch (RuntimeException e) {
            MonitorContextHolder.clearContext();
            throw e;
          }
        });
  }

  @PostMapping("/insert")
  public String insertKnowledge(@RequestBody KnowledgeRequest knowledgeRequest) {
    if (!knowledgeWriteEnabled) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Knowledge writes are disabled");
    }
    return knowledgeWriteService.message(
        knowledgeWriteService.append(
            knowledgeRequest.getQuestion(),
            knowledgeRequest.getAnswer(),
            knowledgeRequest.getSourceName()));
  }
}
