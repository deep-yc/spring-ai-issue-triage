package com.cqupt.triage.eval;

import java.util.ArrayList;
import java.util.List;

/**
 * 分类指标。与 Python 侧 score.py 的定义一致，
 * 目的是证明 Java 实现能复现同一组数字。
 */
public final class Metrics {

    public record ClassMetrics(String label, int support, double precision, double recall, double f1) {
    }

    public record Report(int n, double accuracy, double macroF1, List<ClassMetrics> perClass) {
    }

    private Metrics() {
    }

    public static Report compute(List<String> gold, List<String> pred, List<String> labels) {
        int n = Math.min(gold.size(), pred.size());
        int correct = 0;
        for (int i = 0; i < n; i++) {
            if (gold.get(i).equals(pred.get(i))) {
                correct++;
            }
        }

        List<ClassMetrics> per = new ArrayList<>(labels.size());
        double sumF1 = 0;
        for (String lab : labels) {
            int tp = 0;
            int fp = 0;
            int fn = 0;
            int support = 0;
            for (int i = 0; i < n; i++) {
                String g = gold.get(i);
                String p = pred.get(i);
                if (g.equals(lab)) {
                    support++;
                    if (p.equals(lab)) {
                        tp++;
                    } else {
                        fn++;
                    }
                } else if (p.equals(lab)) {
                    fp++;
                }
            }
            double precision = (tp + fp) == 0 ? 0 : (double) tp / (tp + fp);
            double recall = (tp + fn) == 0 ? 0 : (double) tp / (tp + fn);
            double f1 = (precision + recall) == 0 ? 0
                    : 2 * precision * recall / (precision + recall);
            per.add(new ClassMetrics(lab, support, precision, recall, f1));
            sumF1 += f1;
        }

        double macro = labels.isEmpty() ? 0 : sumF1 / labels.size();
        return new Report(n, n == 0 ? 0 : (double) correct / n, macro, per);
    }
}
