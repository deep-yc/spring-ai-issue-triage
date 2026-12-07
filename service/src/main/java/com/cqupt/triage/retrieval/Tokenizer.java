package com.cqupt.triage.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 与 Python 侧 retrieval_eval.py 的 tokenize 保持一致：
 * 小写、取 [a-z][a-z0-9_]+ 的词、去掉停用词、加上单个中文字。
 */
public final class Tokenizer {

    private static final Pattern WORD = Pattern.compile("[a-z][a-z0-9_]{1,}");
    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff]");

    private static final Set<String> STOP = Set.of(
            "the", "a", "an", "and", "or", "of", "to", "in", "for", "on", "with",
            "is", "are", "was", "were", "be", "been", "it", "this", "that",
            "i", "we", "you", "he", "she", "they", "my", "our", "your",
            "its", "not", "no", "do", "does", "did", "can", "could", "would",
            "should", "will", "shall", "may", "might", "must", "have", "has", "had",
            "if", "then", "than", "as", "at", "by", "from",
            "so", "such", "any", "all", "some", "more", "most", "other",
            "into", "out", "up", "down", "over", "under", "again",
            "when", "where", "why", "how", "what", "which", "who", "whom", "whose",
            "there", "here"
    );

    private Tokenizer() {
    }

    public static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        String lower = text.toLowerCase();
        Matcher w = WORD.matcher(lower);
        while (w.find()) {
            String t = w.group();
            if (!STOP.contains(t)) {
                out.add(t);
            }
        }
        Matcher c = CJK.matcher(lower);
        while (c.find()) {
            out.add(c.group());
        }
        return out;
    }
}
