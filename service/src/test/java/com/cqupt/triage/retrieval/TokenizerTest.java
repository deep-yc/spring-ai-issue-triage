package com.cqupt.triage.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenizerTest {

    @Test
    void lowercasesAndDropsStopwords() {
        List<String> t = Tokenizer.tokenize("The Quick Brown Fox is jumping");
        assertTrue(t.contains("quick"));
        assertTrue(t.contains("jumping"));
        assertFalse(t.contains("the"));
        assertFalse(t.contains("is"));
    }

    @Test
    void dropsSingleLetterTokens() {
        List<String> t = Tokenizer.tokenize("a b c ok fine");
        assertFalse(t.contains("a"));
        assertTrue(t.contains("ok"));
        assertTrue(t.contains("fine"));
    }

    @Test
    void keepsChineseCharacters() {
        List<String> t = Tokenizer.tokenize("向量数据库");
        assertEquals(5, t.size());
        assertTrue(t.contains("向"));
    }

    @Test
    void handlesNullAndEmpty() {
        assertTrue(Tokenizer.tokenize(null).isEmpty());
        assertTrue(Tokenizer.tokenize("").isEmpty());
    }
}
