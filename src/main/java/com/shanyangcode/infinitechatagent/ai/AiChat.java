package com.shanyangcode.infinitechatagent.ai;

import com.shanyangcode.infinitechatagent.guardrail.SafeInputGuardrail;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.guardrail.InputGuardrails;
import reactor.core.publisher.Flux;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.TokenStream;


@InputGuardrails({SafeInputGuardrail.class})
public interface AiChat {

    @SystemMessage(fromResource = "system-prompt/chat-bot.txt")
    Result<String> answer(@MemoryId Long sessionId, @UserMessage String prompt);

    @SystemMessage(fromResource = "system-prompt/chat-bot.txt")
    TokenStream streamAnswer(@MemoryId Long sessionId, @UserMessage String prompt);

    @SystemMessage(fromResource = "system-prompt/chat-bot.txt")
    String chat(@MemoryId Long sessionId, @UserMessage String prompt);


    @SystemMessage(fromResource = "system-prompt/chat-bot.txt")
    Flux<String> streamChat(@MemoryId Long sessionId, @UserMessage String prompt);
}
