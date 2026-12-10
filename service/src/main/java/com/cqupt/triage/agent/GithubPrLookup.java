package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Issue;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 用 GitHub timeline 查「这条 issue 是否已经被某个 PR 引用/覆盖」。
 *
 * <p>这是项目里唯一有外部副作用的工具，所以三件事必须做对：
 * 没配 token 就说没配（不静默返回「没有关联 PR」，那是假证据）、
 * 返回非 200 一律报错、结果按 issue 号缓存 —— 一次分诊最多调 1-2 次，
 * 但同一条 issue 重复分诊很常见，缓存能把 403 的概率压下去。</p>
 */
@Component
public class GithubPrLookup {

    private final AgentProperties props;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final java.util.Map<Long, String> cache = new java.util.concurrent.ConcurrentHashMap<>();

    public GithubPrLookup(AgentProperties props) {
        this.props = props;
    }

    public boolean available() {
        return props.githubEnabled();
    }

    public String lookup(long number) {
        if (!available()) {
            return "unavailable: GITHUB_TOKEN is not configured, so this lookup was skipped. "
                    + "Do not treat the absence of a linked PR as evidence.";
        }
        String cached = cache.get(number);
        if (cached != null) {
            return cached;
        }
        String result = fetch(number);
        cache.put(number, result);
        return result;
    }

    private String fetch(long number) {
        String url = "https://api.github.com/repos/" + props.repo() + "/issues/" + number + "/timeline";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("Authorization", "Bearer " + props.githubToken())
                    .GET()
                    .build();
            HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 404) {
                return "issue #" + number + " not found in " + props.repo();
            }
            if (resp.statusCode() == 403 || resp.statusCode() == 429) {
                return "lookup failed: GitHub rate limit (HTTP " + resp.statusCode() + ")";
            }
            if (resp.statusCode() != 200) {
                return "lookup failed: HTTP " + resp.statusCode();
            }
            return format(resp.body(), number);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "lookup failed: interrupted";
        } catch (Exception e) {
            return "lookup failed: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    @SuppressWarnings("unchecked")
    private String format(String json, long number) {
        List<String> pulls = new ArrayList<>();
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            List<java.util.Map<String, Object>> events = mapper.readValue(json, List.class);
            for (java.util.Map<String, Object> ev : events) {
                if (!"cross-referenced".equals(String.valueOf(ev.get("event")))) {
                    continue;
                }
                Object src = ev.get("source");
                if (!(src instanceof java.util.Map<?, ?> source)) {
                    continue;
                }
                Object issue = source.get("issue");
                if (!(issue instanceof java.util.Map<?, ?> ref)) {
                    continue;
                }
                Object pr = ref.get("pull_request");
                if (pr == null) {
                    continue;
                }
                pulls.add("PR #" + ref.get("number") + " [" + ref.get("state") + "] " + ref.get("title"));
            }
        } catch (Exception e) {
            return "lookup failed: could not parse timeline (" + e.getMessage() + ")";
        }
        if (pulls.isEmpty()) {
            return "no linked pull requests found for #" + number;
        }
        return "linked pull requests:\n- " + String.join("\n- ", pulls);
    }
}
