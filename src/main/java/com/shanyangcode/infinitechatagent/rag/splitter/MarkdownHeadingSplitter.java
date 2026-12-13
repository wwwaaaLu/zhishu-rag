package com.shanyangcode.infinitechatagent.rag.splitter;

import dev.langchain4j.data.document.*;
import dev.langchain4j.data.segment.TextSegment;
import java.util.*;
import java.util.regex.Pattern;

/** Adapted from the teaching document's heading splitter, with fence and boundary handling. */
public class MarkdownHeadingSplitter implements DocumentSplitter {
  private final Pattern heading;
  private final int maxChars;
  private final DocumentSplitter subSplitter;

  public MarkdownHeadingSplitter(int level, int maxChars, DocumentSplitter subSplitter) {
    if (level < 1 || level > 6 || maxChars > 0 && subSplitter == null)
      throw new IllegalArgumentException("Invalid heading splitter configuration");
    this.heading = Pattern.compile("^ {0,3}" + "#".repeat(level) + "(?:[ \\t]+.*|$)");
    this.maxChars = maxChars;
    this.subSplitter = subSplitter;
  }

  @Override
  public List<TextSegment> split(Document document) {
    List<TextSegment> out = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    char fence = 0;
    int fenceLength = 0;
    for (String line : document.text().replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
      String trimmed = line.stripLeading();
      int indent = line.length() - trimmed.length();
      char marker = trimmed.isEmpty() ? 0 : trimmed.charAt(0);
      int count = 0;
      if (indent <= 3 && (marker == '`' || marker == '~'))
        while (count < trimmed.length() && trimmed.charAt(count) == marker) count++;
      boolean delimiter = count >= 3;
      if (fence == 0 && !delimiter && heading.matcher(line).matches() && current.length() > 0) {
        flush(current, document, out);
        current.setLength(0);
      }
      current.append(line).append('\n');
      if (delimiter) {
        if (fence == 0) {
          fence = marker;
          fenceLength = count;
        } else if (marker == fence && count >= fenceLength && trimmed.substring(count).isBlank()) {
          fence = 0;
          fenceLength = 0;
        }
      }
    }
    flush(current, document, out);
    for (int i = 0; i < out.size(); i++) out.get(i).metadata().put("index", i);
    return List.copyOf(out);
  }

  private void flush(StringBuilder text, Document doc, List<TextSegment> out) {
    String content = text.toString().strip();
    if (content.isEmpty()) return;
    if (maxChars > 0 && content.length() > maxChars) {
      for (var segment : subSplitter.split(Document.from(content, doc.metadata().copy())))
        out.add(TextSegment.from(segment.text(), segment.metadata().copy()));
    } else out.add(TextSegment.from(content, doc.metadata().copy()));
  }
}
