/*
 * 单文件压测工具（JDK 21 虚拟线程 + java.net.http）。
 *
 * 用法（不需要编译，直接跑）：
 *     java scripts/LoadTest.java <url> <并发数> <持续秒数>
 *
 * 例：
 *     java scripts/LoadTest.java "http://localhost:8080/api/similar?q=ollama%20timeout&k=5" 32 10
 *
 * 为什么用 Java 而不是 Python：Python 的 GIL + urllib 没有 keep-alive，
 * 压到几百 QPS 时客户端自己就成了瓶颈，测出来的是 Python 的性能不是服务端的。
 */

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

public class LoadTest {

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("用法: java scripts/LoadTest.java <url> <并发数> <持续秒数>");
            System.exit(2);
        }
        String url = args[0];
        int concurrency = Integer.parseInt(args[1]);
        int seconds = Integer.parseInt(args[2]);

        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();

        List<Long> latencies = Collections.synchronizedList(new ArrayList<>());
        AtomicLong errors = new AtomicLong();
        AtomicLong total = new AtomicLong();
        long deadline = System.nanoTime() + seconds * 1_000_000_000L;

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < concurrency; i++) {
                executor.submit(() -> {
                    while (System.nanoTime() < deadline) {
                        long t0 = System.nanoTime();
                        try {
                            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                                    .timeout(Duration.ofSeconds(10))
                                    .GET()
                                    .build();
                            HttpResponse<Void> resp =
                                    client.send(req, HttpResponse.BodyHandlers.discarding());
                            if (resp.statusCode() >= 400) {
                                errors.incrementAndGet();
                            }
                        } catch (Exception e) {
                            errors.incrementAndGet();
                        }
                        latencies.add((System.nanoTime() - t0) / 1_000_000L);
                        total.incrementAndGet();
                    }
                    return null;
                });
            }
        }

        List<Long> sorted = new ArrayList<>(latencies);
        sorted.sort(Long::compare);
        long wallNanos = seconds * 1_000_000_000L;
        double qps = total.get() / (wallNanos / 1e9);

        System.out.printf("%-6s %-8s %-10s %-8s %-8s %-8s %-8s%n",
                "并发", "请求数", "QPS", "P50(ms)", "P95(ms)", "P99(ms)", "错误");
        System.out.printf("%-6d %-8d %-10.1f %-8d %-8d %-8d %-8d%n",
                concurrency,
                total.get(),
                qps,
                pct(sorted, 0.50),
                pct(sorted, 0.95),
                pct(sorted, 0.99),
                errors.get());
    }

    private static long pct(List<Long> sorted, double p) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int idx = (int) Math.ceil(p * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }
}
