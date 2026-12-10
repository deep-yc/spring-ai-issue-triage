package com.cqupt.triage.agent;

import com.cqupt.triage.domain.Label;
import com.cqupt.triage.domain.SimilarIssue;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * 级联闸门：什么时候值得为一条 issue 多花 2-4 次模型调用。
 *
 * <p><b>为什么不全量走 Agent：</b>Agent 每次多 2-4 次调用，成本是 one-shot 的数倍，
 * 而 one-shot 在 83% 的样本上已经是稳的。真正需要查证的只有三类：</p>
 * <ol>
 *   <li>模型自己没解析出标签（UNKNOWN）—— 不动手就是空转；</li>
 *   <li>检索一条都没命中 —— 没有候选，重复判定只能靠工具去找；</li>
 *   <li>检索命中且标题高度重合 / 报告人自己说「这是重复」—— 最贵也最容易错的判断。</li>
 * </ol>
 *
 * <p>每个升级都必须留下 reason，报告里按 reason 分组看准确率 ——
 * 否则「级联」就退化成「随机抽样重跑」。</p>
 */
@Component
public class EscalationPolicy {

    /** 报告人自己暗示重复时，正文里常见的说法（中英各留几种真实写法，不做语义猜测）。 */
    private static final List<String> DUPLICATE_MARKERS = List.of(
            "duplicate", "duplicated", "same as #", "already reported", "already been reported",
            "重复", "已有人", "有人提过", "已经提过", "同一个问题", "同样的问题");

    private final AgentProperties props;

    public EscalationPolicy(AgentProperties props) {
        this.props = props;
    }

    public record Decision(boolean escalate, String reason) {
        static Decision no(String reason) {
            return new Decision(false, reason);
        }

        static Decision yes(String reason) {
            return new Decision(true, reason);
        }
    }

    public Decision decide(Label label, List<SimilarIssue> hits, String title, String body) {
        if (!props.agentEnabled()) {
            return Decision.no("agent disabled");
        }
        if (props.alwaysEscalate()) {
            return Decision.yes("mode=always");
        }
        if (label == Label.UNKNOWN) {
            return Decision.yes("label unresolved");
        }
        if (hits.isEmpty()) {
            return Decision.yes("no retrieval hits");
        }
        double overlap = TitleOverlap.max(title, hits.stream().map(SimilarIssue::title).toList());
        if (overlap >= props.duplicateTitleOverlap()) {
            return Decision.yes(String.format(Locale.ROOT, "near-duplicate title (%.2f)", overlap));
        }
        String lower = (body == null ? "" : body).toLowerCase(Locale.ROOT);
        for (String marker : DUPLICATE_MARKERS) {
            if (lower.contains(marker)) {
                return Decision.yes("reporter hints duplicate: " + marker);
            }
        }
        return Decision.no("confident one-shot");
    }
}
