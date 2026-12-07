package com.cqupt.triage.llm;

import com.cqupt.triage.domain.Label;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LabelParserTest {

    @Test
    void parsesPlainJson() {
        assertEquals(Label.BUG, LabelParser.parse("{\"label\": \"bug\"}"));
    }

    @Test
    void parsesMarkdownFencedJson() {
        String raw = "```json\n{\"label\": \"enhancement\"}\n```";
        assertEquals(Label.ENHANCEMENT, LabelParser.parse(raw));
    }

    @Test
    void fallsBackToBareWord() {
        assertEquals(Label.DOCUMENTATION, LabelParser.parse("I think this is documentation"));
    }

    @Test
    void returnsUnknownOnGarbage() {
        assertEquals(Label.UNKNOWN, LabelParser.parse("no idea"));
        assertEquals(Label.UNKNOWN, LabelParser.parse(""));
        assertEquals(Label.UNKNOWN, LabelParser.parse(null));
    }
}
