package com.shanyangcode.infinitechatagent.config;

import com.shanyangcode.infinitechatagent.rag.scoring.DashScopeScoringModel;
import dev.langchain4j.model.scoring.ScoringModel;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "rag.rerank.enabled", havingValue = "true", matchIfMissing = true)
public class RerankModelConfig {
  @Bean
  public ScoringModel scoringModel(
      @Value(
              "${rag.rerank.endpoint:https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank}")
          String endpoint,
      @Value("${RERANK_API_KEY:${DASHSCOPE_API_KEY:}}") String key,
      @Value("${rag.rerank.model-name:qwen3-rerank}") String model,
      @Value("${rag.rerank.timeout-seconds:15}") long seconds) {
    return new DashScopeScoringModel(URI.create(endpoint), key, model, Duration.ofSeconds(seconds));
  }
}
