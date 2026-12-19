package com.shanyangcode.infinitechatagent.ai;

import com.shanyangcode.infinitechatagent.tool.EmailTool;
import com.shanyangcode.infinitechatagent.tool.RagTool;
import com.shanyangcode.infinitechatagent.tool.TimeTool;
import dev.langchain4j.community.store.memory.chat.redis.RedisChatMemoryStore;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.service.AiServices;
import jakarta.annotation.Resource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

@Configuration
public class AiChatService {

    @Resource
    private ChatModel chatModel;

    @Autowired
    private ObjectProvider<McpToolProvider> mcpToolProvider;

    @Resource
    private RedisChatMemoryStore redisChatMemoryStore;

    @Resource
    private ContentRetriever contentRetriever;

    @Autowired
    private ObjectProvider<RagTool> ragTool;

    @Autowired
    private ObjectProvider<EmailTool> emailTool;

    @Resource
    private StreamingChatModel streamingChatModel;

    @Bean
    public AiChat aiChat() {

        return create(contentRetriever);
    }

    public AiChat create(ContentRetriever retriever) {
        List<Object> tools = new ArrayList<>();
        tools.add(new TimeTool());
        ragTool.ifAvailable(tools::add);
        emailTool.ifAvailable(tools::add);

        var builder = AiServices.builder(AiChat.class)
                .chatModel(chatModel)
                .streamingChatModel(streamingChatModel)
                .contentRetriever(retriever)

                .chatMemoryProvider(memoryId -> MessageWindowChatMemory
                        .builder()
                        .id(memoryId)
                        .chatMemoryStore(redisChatMemoryStore)
                        .maxMessages(20)
                        .build())
                .tools(tools.toArray());
        mcpToolProvider.ifAvailable(builder::toolProvider);
        return builder.build();
    }

}
