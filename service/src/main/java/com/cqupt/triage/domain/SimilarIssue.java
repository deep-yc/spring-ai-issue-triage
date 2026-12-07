package com.cqupt.triage.domain;

/** 检索命中的相似 issue。 */
public record SimilarIssue(long number, String title, double score) {
}
