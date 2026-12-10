package com.cqupt.triage.agent;

import com.cqupt.triage.llm.ChatTurn;

import java.util.List;
import java.util.Map;

/**
 * 带工具的对话模型。
 *
 * <p>抽成接口不是为了「可替换」，是为了<b>可测</b>：Agent 循环的全部行为
 * （提前停、步数上限、工具报错、参数非法、强制收口）都能用假模型覆盖，
 * 不需要网络和 key。真实实现只有 {@code OpenAiToolChatModel} 一个。</p>
 *
 * <p>{@code forcedTool} 非空时下发的 {@code tool_choice} 会锁定到该函数
 * （OpenAI 兼容端点的 {@code {"type":"function",...}} 形式）。
 * 这是循环的刹车：轮到最后一回合，模型没有「继续查」这个选项。</p>
 */
@FunctionalInterface
public interface ToolChatModel {

    ChatTurn call(List<Map<String, Object>> messages, List<Map<String, Object>> tools, String forcedTool);

    default ChatTurn call(List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
        return call(messages, tools, null);
    }
}
