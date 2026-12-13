package com.shanyangcode.infinitechatagent;

import com.shanyangcode.infinitechatagent.ai.AiChat;
import com.shanyangcode.infinitechatagent.controller.AiChatController;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Flux;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Offline MVC slice: no Redis, database, model API, SMTP or MCP connection is opened.
@org.springframework.context.annotation.Import(com.shanyangcode.infinitechatagent.service.KnowledgeWriteService.class)
@WebMvcTest(AiChatController.class)
@ContextConfiguration(classes = InfiniteChatAgentApplication.class)
@TestPropertySource(properties = {
        "rag.docs-path=${java.io.tmpdir}",
        "rag.knowledge-write-enabled=false"
})
class InfiniteChatAgentApplicationTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AiChat aiChat;

    @MockitoBean
    private EmbeddingStoreIngestor ingestor;

    @Test
    void bundledPagesAreServedWithoutTheExcludedImageDependencies() throws Exception {
        for (String page : new String[]{"gpt.html", "qwen.html"}) {
            mvc.perform(get("/api/" + page).contextPath("/api"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                    .andExpect(content().string(not(containsString("./ai.png"))))
                    .andExpect(content().string(not(containsString("./user.png"))));
        }
    }

    @Test
    void chatDelegatesTheRequestedSessionToTheModelService() throws Exception {
        when(aiChat.chat(101L, "hello")).thenReturn("offline reply");
        mvc.perform(post("/api/chat").contextPath("/api")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":101,\"userId\":7,\"prompt\":\"hello\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string("offline reply"));
        verify(aiChat).chat(101L, "hello");
    }

    @Test
    void streamChatCompletesAnEventStream() throws Exception {
        when(aiChat.streamChat(101L, "hello")).thenReturn(Flux.just("offline", " reply"));
        var result = mvc.perform(post("/api/streamChat").contextPath("/api")
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":101,\"userId\":7,\"prompt\":\"hello\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("offline")))
                .andExpect(content().string(containsString("reply")));
        verify(aiChat).streamChat(101L, "hello");
    }

    @Test
    void knowledgeWritesAreRejectedByDefaultBeforeAnyIngestion() throws Exception {
        mvc.perform(post("/api/insert").contextPath("/api")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"q\",\"answer\":\"a\",\"sourceName\":\"sample.md\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(ingestor);
    }
}
