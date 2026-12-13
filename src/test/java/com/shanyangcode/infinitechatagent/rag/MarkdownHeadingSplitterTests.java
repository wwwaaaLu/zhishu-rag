package com.shanyangcode.infinitechatagent.rag;

import static org.assertj.core.api.Assertions.*;

import com.shanyangcode.infinitechatagent.rag.splitter.MarkdownHeadingSplitter;
import dev.langchain4j.data.document.*;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import org.junit.jupiter.api.Test;

class MarkdownHeadingSplitterTests {
  private final MarkdownHeadingSplitter splitter =
      new MarkdownHeadingSplitter(3, 1500, DocumentSplitters.recursive(1000, 100));

  @Test
  void splitsExactLevelAndPreservesMetadata() {
    var d =
        Document.from(
            "intro\r\n### One\r\nbody\r\n#### Child\r\nsub\r\n### Two\r\nend",
            Metadata.from("file_name", "a.md"));
    var parts = splitter.split(d);
    assertThat(parts).hasSize(3);
    assertThat(parts.get(1).text()).contains("#### Child");
    assertThat(parts.get(2).text()).startsWith("### Two");
    assertThat(parts)
        .allSatisfy(p -> assertThat(p.metadata().getString("file_name")).isEqualTo("a.md"));
    parts.get(0).metadata().put("test", "changed");
    assertThat(d.metadata().containsKey("test")).isFalse();
  }

  @Test
  void ignoresCodeFencesAndNonHeadings() {
    var parts =
        splitter.split(
            Document.from(
                "### Real\n"
                    + "```md\n"
                    + "### code\n"
                    + "```\n"
                    + "~~~\n"
                    + "### code2\n"
                    + "~~~\n"
                    + "###not-heading\n"
                    + "    ### indented\n"
                    + "### End\n"
                    + "text"));
    assertThat(parts).hasSize(2);
    assertThat(parts.get(0).text()).contains("### code2", "###not-heading", "    ### indented");
  }

  @Test
  void recursivelySplitsLongSectionsWithoutLosingText() {
    var parts = splitter.split(Document.from("### Long\n" + "中".repeat(3500)));
    assertThat(parts.size()).isGreaterThan(3);
    assertThat(parts).allSatisfy(p -> assertThat(p.text().length()).isLessThanOrEqualTo(1000));
    assertThat(
            parts.stream()
                .mapToInt(p -> (int) p.text().chars().filter(c -> c == '中').count())
                .sum())
        .isGreaterThanOrEqualTo(3500);
  }

  @Test
  void handlesEmptyInputAndRejectsInvalidLevel() {
    var empty = org.mockito.Mockito.mock(Document.class);
    org.mockito.Mockito.when(empty.text()).thenReturn(" ");
    assertThat(splitter.split(empty)).isEmpty();
    assertThatThrownBy(() -> new MarkdownHeadingSplitter(7, 1, null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
