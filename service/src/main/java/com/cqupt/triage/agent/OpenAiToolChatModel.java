package com.cqupt.triage.agent;

import com.cqupt.triage.llm.ChatTurn;
import com.cqupt.triage.llm.LlmClient;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 把 {@link LlmClient} 的 OpenAI 兼容调用适配成 {@link ToolChatModel}。生产环境唯一的实现。 */
@Component
public class OpenAiToolChatModel implements ToolChatModel {

    private final LlmClient llm;
    private final AgentProperties props;

    public OpenAiToolChatModel(LlmClient llm, AgentProperties props) {
        this.llm = llm;
        this.props = props;
    }

    @Override
    public ChatTurn call(List<Map<String, Object>> messages, List<Map<String, Object>> tools,
                         String forcedTool) {
        return llm.chatWithTools(messages, tools, props.maxTokens(), forcedTool);
    }
}
