package com.autoparts.erp.ai.rag.application;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Splits extracted knowledge text into bounded, overlapping chunks.
 *
 * <p>Character-based sizing is an approximation, not a model-tokenizer count.
 * The tokenCount field is retained for compatibility with the current schema.</p>
 */
@Component
public class KnowledgeChunker {

    private static final int MAX_CHARS = 1_800;
    private static final int OVERLAP_CHARS = 180;

    public List<Chunk> chunk(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }

        String normalized = normalize(text);
        List<Chunk> chunks = new ArrayList<>();
        String sectionTitle = "General";
        StringBuilder current = new StringBuilder();

        for (String paragraph : normalized.split("\\n\\s*\\n")) {
            String value = paragraph.strip();
            if (value.isEmpty()) {
                continue;
            }

            if (isHeading(value)) {
                flush(chunks, sectionTitle, current);
                sectionTitle = headingText(value);
                continue;
            }

            if (value.length() > MAX_CHARS) {
                flush(chunks, sectionTitle, current);
                appendOversizedParagraph(chunks, sectionTitle, value);
                continue;
            }

            int requiredLength = current.length() + (current.isEmpty() ? 0 : 2) + value.length();
            if (requiredLength > MAX_CHARS) {
                String previous = current.toString();
                flush(chunks, sectionTitle, current);
                current.append(tail(previous, OVERLAP_CHARS));
            }

            if (!current.isEmpty()) {
                current.append("\n\n");
            }
            current.append(value);
        }

        flush(chunks, sectionTitle, current);
        return List.copyOf(chunks);
    }

    private static void appendOversizedParagraph(
            List<Chunk> chunks,
            String sectionTitle,
            String paragraph
    ) {
        int start = 0;
        while (start < paragraph.length()) {
            int end = Math.min(paragraph.length(), start + MAX_CHARS);
            if (end < paragraph.length()) {
                int boundary = findBoundary(paragraph, start, end);
                if (boundary > start + (MAX_CHARS / 2)) {
                    end = boundary;
                }
            }

            String piece = paragraph.substring(start, end).strip();
            if (!piece.isEmpty()) {
                chunks.add(toChunk(sectionTitle, piece));
            }
            if (end >= paragraph.length()) {
                break;
            }
            start = Math.max(start + 1, end - OVERLAP_CHARS);
        }
    }

    private static int findBoundary(String text, int start, int end) {
        int newline = text.lastIndexOf('\n', end);
        if (newline > start) {
            return newline;
        }
        int sentence = Math.max(
                text.lastIndexOf(". ", end),
                Math.max(text.lastIndexOf("? ", end), text.lastIndexOf("! ", end))
        );
        if (sentence > start) {
            return sentence + 1;
        }
        int whitespace = text.lastIndexOf(' ', end);
        return whitespace > start ? whitespace : end;
    }

    private static void flush(List<Chunk> chunks, String sectionTitle, StringBuilder current) {
        String value = current.toString().strip();
        if (!value.isEmpty()) {
            chunks.add(toChunk(sectionTitle, value));
        }
        current.setLength(0);
    }

    private static Chunk toChunk(String sectionTitle, String content) {
        // Approximate estimate only; replace with the selected model tokenizer if available.
        int estimatedTokens = Math.max(1, (content.length() + 3) / 4);
        return new Chunk(sectionTitle, content, estimatedTokens);
    }

    private static String normalize(String text) {
        return text.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace('\u0000', ' ')
                .strip();
    }

    private static boolean isHeading(String paragraph) {
        return paragraph.startsWith("#");
    }

    private static String headingText(String heading) {
        String value = heading.replaceFirst("^#{1,6}\\s*", "").strip();
        return value.isEmpty() ? "General" : value;
    }

    private static String tail(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        int start = value.length() - maxLength;
        int boundary = value.indexOf(' ', start);
        return value.substring(boundary >= 0 ? boundary + 1 : start).strip();
    }

    public record Chunk(String sectionTitle, String content, int tokenCount) {
        public Chunk {
            sectionTitle = Objects.requireNonNullElse(sectionTitle, "General").strip();
            content = Objects.requireNonNullElse(content, "").strip();
            if (sectionTitle.isEmpty()) {
                sectionTitle = "General";
            }
            if (content.isEmpty()) {
                throw new IllegalArgumentException("Chunk content must not be blank");
            }
            if (content.length() > MAX_CHARS) {
                throw new IllegalArgumentException("Chunk exceeds maximum character length");
            }
            if (tokenCount < 1) {
                throw new IllegalArgumentException("tokenCount must be positive");
            }
        }
    }
}
