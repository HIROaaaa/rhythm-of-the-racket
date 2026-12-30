package io.github.hiroaaaa.ballsports.folios.api.ai;

import io.github.hiroaaaa.ballsports.folios.api.Experimental;
import java.util.Optional;

/** Bounded, strict parser for the two-field response. Reject duplicate fields and trailing data. */
@Experimental
public final class LlmDecisionParser {
    public static final class Decision {
        public final int index;
        public final String dialogue;
        private Decision(int index, String dialogue) {
            this.index = index;
            this.dialogue = dialogue;
        }
    }

    private final String text;
    private int pos;
    private LlmDecisionParser(String text) { this.text = text; }

    public static Optional<Decision> parse(String text, int choices) {
        if (text == null || text.length() > 4096 || choices < 1) return Optional.empty();
        try {
            return Optional.of(new LlmDecisionParser(text).read(choices));
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
            return Optional.empty();
        }
    }

    private Decision read(int choices) {
        expect('{');
        int index = -1;
        String dialogue = null;
        do {
            String key = string();
            expect(':');
            if (key.equals("actionIndex") && index == -1) {
                space();
                int start = pos;
                while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') pos++;
                if (pos - start > 1 && text.charAt(start) == '0') throw new IllegalArgumentException();
                index = Integer.parseInt(text.substring(start, pos));
            } else if (key.equals("dialogue") && dialogue == null) {
                dialogue = clean(string());
            } else throw new IllegalArgumentException();
        } while (consume(','));
        expect('}');
        space();
        if (pos != text.length() || index < 0 || index >= choices) throw new IllegalArgumentException();
        return new Decision(index, dialogue == null ? "" : dialogue);
    }

    private String string() {
        expect('"');
        StringBuilder value = new StringBuilder();
        while (true) {
            char c = text.charAt(pos++);
            if (c == '"') return value.toString();
            if (c < 32) throw new IllegalArgumentException();
            if (c == '\\') {
                c = text.charAt(pos++);
                if (c == 'u') {
                    String hex = text.substring(pos, pos + 4);
                    if (!hex.matches("[a-fA-F0-9]{4}")) throw new IllegalArgumentException();
                    c = (char) Integer.parseInt(hex, 16);
                    pos += 4;
                } else if ("bfnrt".indexOf(c) >= 0) c = ' ';
                else if ("\"\\/".indexOf(c) < 0) throw new IllegalArgumentException();
            }
            value.append(c);
        }
    }

    private static String clean(String value) {
        String plain = value.replaceAll("§.|[\\p{C}§<>]", "").replaceAll("\\s+", " ").trim();
        int n = Math.min(48, plain.codePointCount(0, plain.length()));
        return plain.substring(0, plain.offsetByCodePoints(0, n));
    }

    private void space() {
        while (pos < text.length() && " \t\r\n".indexOf(text.charAt(pos)) >= 0) pos++;
    }

    private boolean consume(char c) {
        space();
        if (pos >= text.length() || text.charAt(pos) != c) return false;
        pos++;
        return true;
    }

    private void expect(char c) {
        if (!consume(c)) throw new IllegalArgumentException();
    }
}
