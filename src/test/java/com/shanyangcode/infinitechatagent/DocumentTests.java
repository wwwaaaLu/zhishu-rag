package com.shanyangcode.infinitechatagent;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.shanyangcode.infinitechatagent.controller.DocumentController;
import com.shanyangcode.infinitechatagent.service.DocumentService;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.*;
import org.springframework.web.server.ResponseStatusException;

class DocumentTests {
  private final JdbcTemplate db = mock(JdbcTemplate.class);
  private final EmbeddingStoreIngestor ingest = mock(EmbeddingStoreIngestor.class);
  private final DocumentService service = new DocumentService(db, ingest, "test_vectors", true);

  private MockMultipartFile file(String name, String body) {
    return new MockMultipartFile("file", name, "text/plain", body.getBytes(StandardCharsets.UTF_8));
  }

  @Test void disabledDoesNotWrite() {
    var disabled = new DocumentService(db, ingest, "test_vectors", false);
    assertThatThrownBy(() -> disabled.upload(file("a.md","ok"))).isInstanceOf(ResponseStatusException.class);
    assertThatThrownBy(() -> disabled.delete(UUID.randomUUID())).isInstanceOf(ResponseStatusException.class);
    verifyNoInteractions(db, ingest);
  }

  @Test void readOnlyCatalogDoesNotCreateTables() {
    var disabled = new DocumentService(db, ingest, "test_vectors", false);
    when(db.queryForObject(startsWith("SELECT to_regclass"), eq(Boolean.class), anyString())).thenReturn(true);
    assertThat(disabled.list().enabled()).isFalse();
    verify(db, never()).execute(anyString());
    verify(db).query(startsWith("SELECT d.id"), any(org.springframework.jdbc.core.RowMapper.class));
  }

  @Test void rejectsBadInputsBeforeEmbedding() {
    for (var invalid : new MockMultipartFile[] {
        file("../a.md", "x"), file("a.exe", "x"), file("a.md","  "), file("a.txt","x".repeat(65537)),
        file("a.md","### heading\n".repeat(33)),
        new MockMultipartFile("file","a.md","text/plain",new byte[]{(byte)0xff})}) {
      assertThatThrownBy(() -> service.upload(invalid)).isInstanceOf(ResponseStatusException.class);
    }
    verifyNoInteractions(ingest);
  }

  @Test void duplicateNeverCallsModel() {
    when(db.update(startsWith("INSERT"), any(Object[].class))).thenThrow(new DuplicateKeyException("duplicate"));
    assertThatThrownBy(() -> service.upload(file("a.txt","text"))).hasMessageContaining("409");
    verifyNoInteractions(ingest);
  }

  @Test void failedIndexRemovesOnlyTaggedChunks() {
    doThrow(new IllegalStateException()).when(ingest).ingest(any(dev.langchain4j.data.document.Document.class));
    assertThatThrownBy(() -> service.upload(file("文档.md","text"))).hasMessageContaining("502");
    verify(db).update(startsWith("DELETE FROM"), anyString());
  }

  @Test void cannotDeleteLegacyByGuessingIds() {
    assertThatThrownBy(() -> service.delete(UUID.randomUUID())).hasMessageContaining("404");
    verify(db).queryForObject(startsWith("WITH removed"), eq(Integer.class), anyString());
  }

  @Test void localOnly() {
    var controller = new DocumentController(service);
    var request = new MockHttpServletRequest();
    request.addHeader("X-Zhishu-Local", "1");
    request.addHeader("Origin","https://example.org");
    assertThatThrownBy(() -> controller.checkLocal(request)).hasMessageContaining("403");
  }
}
