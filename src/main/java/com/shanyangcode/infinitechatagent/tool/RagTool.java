package com.shanyangcode.infinitechatagent.tool;


import dev.langchain4j.agent.tool.Tool;
import com.shanyangcode.infinitechatagent.service.KnowledgeWriteService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "rag.knowledge-write-enabled", havingValue = "true")
@Slf4j
public class RagTool {

  @Resource
  private KnowledgeWriteService knowledgeWriteService;

  /** 定义工具方法。 大模型会根据 @Tool 的描述和参数名来决定何时调用。 */
  @Tool("当用户想要保存问答对、知识点或者向知识库添加新信息时调用此工具。将问题、答案和目标文件名作为参数。")
  public String addKnowledgeToRag(String question, String answer, String fileName) {
    return knowledgeWriteService.message(knowledgeWriteService.append(question, answer, fileName));
  }
}
