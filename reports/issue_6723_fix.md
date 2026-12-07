# #6723 修复方案：缺失 primitive 工具参数时抛裸 IllegalArgumentException

- Issue：<https://github.com/spring-projects/spring-ai/issues/6723>
- 状态：open / 无人认领 / 2 条评论（其中一条指出了更深的问题）
- 代码基线：`spring-ai-model/src/main/java/org/springframework/ai/tool/method/MethodToolCallback.java` @ main

---

## 一、根因

模型省略了一个 **primitive 形参**（`boolean` / `int` / `long`）时，执行链是：

```java
// 1) buildMethodArguments：缺参数 → get 返回 null
Object rawArgument = toolInputArguments.get(parameter.getName());
return buildTypedArgument(rawArgument, parameter.getParameterizedType());

// 2) buildTypedArgument：value == null 直接返回 null
if (value == null) { return null; }

// 3) callMethod：null 传给 primitive 形参
result = this.toolMethod.invoke(this.toolObject, methodArguments);
//    → Method.invoke 抛 IllegalArgumentException（argument type mismatch）
//    注意：这不是 InvocationTargetException，方法体根本没进去
```

而 `callMethod` 只接了两种异常：

```java
} catch (IllegalAccessException ex) {
	throw new IllegalStateException(...);
} catch (InvocationTargetException ex) {
	throw new ToolExecutionException(this.toolDefinition, ex.getCause());
}
```

**`IllegalArgumentException` 直接漏出去**，既不是 `ToolExecutionException`，也没有可读信息
（只有 `argument type mismatch`），上层无法把它当成「单次工具调用失败」处理，
整轮对话被打断。

## 二、补丁

### 改动 1：`buildMethodArguments` —— 缺 primitive 参数时提前失败，给出可读信息

```diff
@@ buildMethodArguments
 			Object rawArgument = toolInputArguments.get(parameter.getName());
+			if (rawArgument == null && parameter.getType().isPrimitive()) {
+				throw new ToolExecutionException(this.toolDefinition, new IllegalArgumentException(
+						"Missing required parameter '" + parameter.getName() + "' of type '"
+								+ parameter.getType().getSimpleName() + "' for tool '"
+								+ this.toolDefinition.name() + "'"));
+			}
 			return buildTypedArgument(rawArgument, parameter.getParameterizedType());
```

### 改动 2：`callMethod` —— 兜底把 IllegalArgumentException 也包成 ToolExecutionException

```diff
@@ callMethod
 		} catch (InvocationTargetException ex) {
 			throw new ToolExecutionException(this.toolDefinition, ex.getCause());
+		} catch (IllegalArgumentException ex) {
+			throw new ToolExecutionException(this.toolDefinition, ex);
 		}
```

两处互补：改动 1 解决「缺 primitive 参数」这个具体场景并给出人话，改动 2 兜住其它
参数类型不匹配的情况。

### 影响面

- 合法调用：行为完全不变
- 非法调用：从「裸 IllegalArgumentException 打断整轮」变成「ToolExecutionException，
  上层可降级为单次工具失败」
- 不改变任何公开 API 签名

## 三、回归测试

加到已有的 `MethodToolCallbackExceptionHandlingTest`：

```java
@Test
void whenRequiredPrimitiveParameterIsMissingThenThrowsToolExecutionException() throws Exception {
    Method method = PrimitiveParamTool.class.getDeclaredMethod("setEnabled", boolean.class);
    ToolDefinition definition = ToolDefinition.builder()
            .name("setEnabled")
            .description("enable or disable")
            .inputSchema("""
                    {"type":"object","properties":{"enabled":{"type":"boolean"}},"required":["enabled"]}""")
            .build();
    MethodToolCallback callback = MethodToolCallback.builder()
            .toolDefinition(definition)
            .toolMethod(method)
            .toolObject(new PrimitiveParamTool())
            .build();

    ToolExecutionException ex = assertThrows(ToolExecutionException.class, () -> callback.call("{}"));

    assertThat(ex.getMessage()).contains("enabled");
}

static class PrimitiveParamTool {
    public String setEnabled(boolean enabled) {
        return "enabled=" + enabled;
    }
}
```

运行：

```bash
./mvnw -pl spring-ai-model -am -Dtest=MethodToolCallbackExceptionHandlingTest test
```

## 四、PR 描述草稿（英文）

```markdown
### Problem

When the model omits an argument for a `@Tool` method parameter whose type is a
primitive (`boolean`, `int`, `long`, ...), `MethodToolCallback` resolves it to
`null` and passes it to `Method.invoke`. Reflection cannot unbox `null`, so
`invoke` throws a raw `IllegalArgumentException` ("argument type mismatch").

`callMethod` only handles `IllegalAccessException` and `InvocationTargetException`,
so this exception escapes as a plain `IllegalArgumentException`, bypassing
`ToolExecutionException`. Callers that expect `ToolExecutionException` to fail a
single tool call cannot catch it, and the whole conversation turn dies.

Fixes #6723

### Changes

- `buildMethodArguments` fails fast with a `ToolExecutionException` naming the
  missing parameter when a primitive parameter has no argument.
- `callMethod` additionally wraps `IllegalArgumentException` into
  `ToolExecutionException` as a safety net for other argument mismatches.

No public API change. Valid calls behave exactly as before.

### Testing

- Added a regression test to `MethodToolCallbackExceptionHandlingTest`.
- `./mvnw -pl spring-ai-model -am -Dtest=MethodToolCallbackExceptionHandlingTest test`
```

## 五、提交步骤

```bash
# 1. 在 GitHub 网页 fork spring-projects/spring-ai 到自己的账号
# 2. 克隆自己的 fork（完整克隆，别用 partial）
git clone https://github.com/<你>/spring-ai.git
cd spring-ai
git remote add upstream https://github.com/spring-projects/spring-ai.git

# 3. 建分支
git checkout -b fix/6723-missing-primitive-tool-param

# 4. 应用改动（改 MethodToolCallback.java + 加测试）

# 5. 本地验证（只构建受影响模块）
./mvnw -pl spring-ai-model -am -DskipTests install
./mvnw -pl spring-ai-model -Dtest=MethodToolCallbackExceptionHandlingTest test

# 6. 提交
git add -A
git commit -m "Wrap missing primitive tool parameters into ToolExecutionException

Fixes #6723"

# 7. 推送并开 PR
git push origin fix/6723-missing-primitive-tool-param
```

## 六、需要人工再确认的两件事

1. **评论里提的「更深的问题」**：@michaelboyles 说「required 推断逻辑只用于生成 schema，
   没有用于调用前校验」。本补丁只解决 primitive 这一种，如果要覆盖「对象类型参数缺失」，
   需要把 required 信息在调用期也用上——那是更大的改动，建议先按这个最小补丁提，
   review 时再讨论。
2. **重新确认没人在做**：提之前在 issue 下留言「I'd like to take this」，
   并再扫一遍评论看有没有新认领。
