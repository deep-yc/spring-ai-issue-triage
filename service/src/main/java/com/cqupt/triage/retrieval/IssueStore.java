package com.cqupt.triage.retrieval;

import com.cqupt.triage.config.DataProperties;
import com.cqupt.triage.domain.Issue;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 启动时把 jsonl 读进内存。3027 条 issue 约 30 MB，常驻没问题。 */
@Component
public class IssueStore {

    private final List<Issue> issues;
    private final List<Issue> fewShot;

    /** Agent 的 get_issue 要按编号取原文，线性扫 3027 条×每步一次不值得。 */
    private final Map<Long, Issue> byNumber;

    public IssueStore(DataProperties props, ObjectMapper mapper) throws IOException {
        this.issues = load(Path.of(props.issuesPath()), mapper);
        this.fewShot = load(Path.of(props.fewshotPath()), mapper);
        issues.sort(Comparator.comparing(Issue::createdAt));
        Map<Long, Issue> index = new HashMap<>(issues.size() * 2);
        for (Issue issue : issues) {
            index.putIfAbsent(issue.number(), issue);
        }
        this.byNumber = Map.copyOf(index);
    }

    private List<Issue> load(Path path, ObjectMapper mapper) throws IOException {
        if (!Files.exists(path)) {
            throw new IllegalStateException("Data file not found: " + path.toAbsolutePath()
                    + "  (run: python scripts/fetch_issues.py --repo spring-projects/spring-ai --out data/issues.jsonl)");
        }
        List<Issue> out = new ArrayList<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            try {
                out.add(mapper.readValue(line, Issue.class));
            } catch (IOException ignored) {
                // 单行损坏不影响整体
            }
        }
        return out;
    }

    public List<Issue> all() {
        return issues;
    }

    public List<Issue> fewShot() {
        return fewShot;
    }

    public Optional<Issue> byNumber(long number) {
        return Optional.ofNullable(byNumber.get(number));
    }
}
