package com.shanyangcode.infinitechatagent.rag.retriever;

import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import java.util.List;

@FunctionalInterface
public interface TraceableRetriever extends ContentRetriever {
  List<Content> retrieve(Query query, RetrievalTrace trace);

  @Override
  default List<Content> retrieve(Query query) {
    return retrieve(query, null);
  }
}
