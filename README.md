---
AIGC:
    Label: "1"
    ContentProducer: 001191440300708461136T1XGW3
    ProduceID: 10a52d2968df4dc2f94f8fb6c1555f25_60795899e37411f1a768525400cd780f
    ReservedCode1: IsUzQdibUwwHI91gruRJOpcxpX/xADhde0VaGnXKBkQt5lguEsq59t0+X1ZmDBa0Lmj93jJjohXWIBHrVaUjSVOJjbLnTKzw52gU+eWgl/EkfTrFjGByP7WDa4wNUArS0YjKIxeH+R07hM+FdPRA+rWrQf3qPFJ/y8Cmf/1MLuP0YvSSsDr2jisynrI=
    ContentPropagator: 001191440300708461136T1XGW3
    PropagateID: 10a52d2968df4dc2f94f8fb6c1555f25_60795899e37411f1a768525400cd780f
    ReservedCode2: IsUzQdibUwwHI91gruRJOpcxpX/xADhde0VaGnXKBkQt5lguEsq59t0+X1ZmDBa0Lmj93jJjohXWIBHrVaUjSVOJjbLnTKzw52gU+eWgl/EkfTrFjGByP7WDa4wNUArS0YjKIxeH+R07hM+FdPRA+rWrQf3qPFJ/y8Cmf/1MLuP0YvSSsDr2jisynrI=
---

# atlas-langchain4j

LangChain4j 学习 / 实验工程骨架，隶属于 Caissa Atlas 工程群。

**定位**：只是一个可编译、可启动、可对话的最小骨架，用于验证 LangChain4j 的接入方式与后续实验（AiServices、Tools、RAG、Memory 等）。刻意保持精简，不包含数据库、鉴权、业务逻辑。

## 技术栈版本

| 组件 | 版本 / 坐标 |
| --- | --- |
| JDK | 17 |
| Spring Boot | 3.2.5（`spring-boot-starter-parent`） |
| 构建 | Maven 单模块 |
| 本项目坐标 | `com.caissa.atlas:atlas-langchain4j:0.0.1-SNAPSHOT` |
| 根包名 | `com.caissa.atlas.langchain4j` |
| LangChain4j BOM | `dev.langchain4j:langchain4j-bom:1.24.0` |
| LangChain4j Starter | `dev.langchain4j:langchain4j-spring-boot-starter:1.24.0-beta34` |
| OpenAI 兼容 Starter | `dev.langchain4j:langchain4j-open-ai-spring-boot-starter:1.24.0-beta34` |

> 说明：LangChain4j 的 Spring Boot starter 官方只发布 beta 版本，`1.24.0-beta34` 与 core `1.24.0` 配套；**不要**把 starter 改成 `1.24.0` 稳定版，否则依赖解析会失败。

## 版本适配说明（必读）

`1.24.0-beta34` 的 starter 默认用 **Spring RestClient** 装配 HTTP 客户端，而该装配引用
`org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder`（Spring Boot **3.4+** 才提供），
与本工程指定的 Spring Boot 3.2.5 不兼容，启动会直接抛 `NoClassDefFoundError`。

处理方式：不改任何版本号，由 `AssistantConfig` 提供一个**同名** Bean 覆盖它。

```java
@Bean
public HttpClientBuilder openAiChatModelHttpClientBuilder() {
    return new JdkHttpClientBuilder();   // dev.langchain4j:langchain4j-http-client-jdk
}
```

依据：自动配置中该 Bean 声明为 `@ConditionalOnMissingBean(name = "openAiChatModelHttpClientBuilder")`，
且 `openAiChatModel` 以 `@Qualifier("openAiChatModelHttpClientBuilder")` 注入，
所以同名 Bean 会让自动配置的 RestClient 分支自动让位，改用 JDK HttpClient。

> 如果后续把 Spring Boot 升到 3.4+，可以删掉这个 Bean 与 `langchain4j-http-client-jdk` 依赖，回到 starter 默认实现。

## 模型接入方式

统一走 **OpenAI 兼容协议**（`langchain4j-open-ai-spring-boot-starter`），因此不绑定具体厂商：只要厂商提供 OpenAI 兼容端点，改 `base-url` + `model-name` 即可切换。

已接入的常见厂商端点：

| 厂商 | base-url | 示例 model-name |
| --- | --- | --- |
| DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` |
| 通义千问（DashScope 兼容模式） | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen-plus` |
| 智谱 GLM | `https://open.bigmodel.cn/api/paas/v4` | `glm-4-flash` |

## 配置 Key

配置项集中在 `src/main/resources/application.yml` 的 `langchain4j.open-ai.chat-model.*`，**key 一律通过环境变量注入，配置文件中没有任何明文密钥**：

| 环境变量 | 含义 | 默认值 |
| --- | --- | --- |
| `LLM_BASE_URL` | OpenAI 兼容端点 | `https://api.deepseek.com/v1` |
| `LLM_API_KEY` | 厂商 API Key | 空 |
| `LLM_MODEL_NAME` | 模型名 | `deepseek-chat` |
| `LLM_TEMPERATURE` | 采样温度 | `0.7` |

推荐用环境变量启动：

```bash
export LLM_BASE_URL=https://api.deepseek.com/v1
export LLM_API_KEY=sk-xxxx
export LLM_MODEL_NAME=deepseek-chat
```

不便使用环境变量时，用本地 profile 覆盖（模板见 `src/main/resources/application-local.yml.example`）：

```bash
cp src/main/resources/application-local.yml.example src/main/resources/application-local.yml
# 填入真实值后：
export SPRING_PROFILES_ACTIVE=local
```

`application-local.yml` 已被 `.gitignore` 忽略，不会被提交。

## 启动

```bash
cd /Users/zhengjie/git/atlas/atlas-langchain4j
mvn spring-boot:run
```

本机没有独立 `mvn` 命令时，使用 IDEA 内置 Maven：

```bash
"/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" spring-boot:run
```

仅编译验证：

```bash
"/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" -q -DskipTests compile
```

服务默认端口 `8081`（见 `server.port`）。

### 私服不可达时的编译方式

本机全局 `~/.m2/settings.xml` 配置的私服（`http://47.95.248.240:8080/...`）返回 502 时，
上述命令会在解析 parent POM 时失败。此时用仓库内自带的备选仓库配置（只影响本次命令，不改全局配置）：

```bash
"/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" \
  -s .mvn/settings-public.xml -q -DskipTests compile
```

私服恢复后，直接使用不带 `-s` 的原始命令即可。

## 接口

`POST /api/chat`

```bash
curl -X POST http://localhost:8081/api/chat \
  -H "Content-Type: application/json" \
  -d '{"message":"用一句话解释什么是 LangChain4j"}'
```

响应：

```json
{ "reply": "..." }
```

`message` 为空时返回 400。

## 切换到其他厂商

只改配置，不动代码：

```bash
# 通义千问
export LLM_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
export LLM_API_KEY=sk-xxxx
export LLM_MODEL_NAME=qwen-plus

# 智谱 GLM
export LLM_BASE_URL=https://open.bigmodel.cn/api/paas/v4
export LLM_API_KEY=xxxx
export LLM_MODEL_NAME=glm-4-flash
```

## 目录结构

```
atlas-langchain4j/
├── pom.xml
├── README.md
├── .gitignore
├── .mvn/settings-public.xml                   # 私服不可达时的备选仓库配置（需显式 -s 使用）
└── src/main/
    ├── java/com/caissa/atlas/langchain4j/
    │   ├── AtlasLangchain4jApplication.java   # 启动类
    │   ├── assistant/ChatAssistant.java       # AiServices 声明式接口（@SystemMessage 人设）
    │   ├── config/AssistantConfig.java        # AiServices Bean 装配 + HTTP 客户端适配
    │   └── web/                               # ChatController + 请求/响应 record
    └── resources/
        ├── application.yml
        └── application-local.yml.example
```

## 教程章节覆盖

已按官方教程 <https://docs.langchain4j.dev/category/tutorials> 逐篇落地，共 24 章，每章一个独立 `ChapterNN*Controller`，端点统一挂在 `/api/**`（MCP Server 为 `/mcp`）。

| 章节 | 主题 | 端点 |
| --- | --- | --- |
| 01 | Chat and Language Models | `/api/chat-models` |
| 02 | Chat Memory | `/api/chat-memory` |
| 03 | Model Parameters | `/api/model-parameters` |
| 04 | Streaming | `/api/streaming` |
| 05 | AI Services | `/api/ai-services` |
| 06 | Tools（Function Calling） | `/api/tools` |
| 07 | Structured Outputs | `/api/structured-outputs` |
| 08 | Guardrails | `/api/guardrails` |
| 09 | Classification | `/api/classification` |
| 10 | RAG | `/api/rag` |
| 11 | Image Models | `/api/image-models` |
| 12 | Observability | `/api/observability` |
| 13 | Agents | `/api/agents` |
| 14 | Skills | `/api/skills` |
| 15 | Model Routing | `/api/model-routing` |
| 16 | MCP 客户端 | `/api/mcp` |
| 17 | Testing（MockChatModel 单测） | `mvn test` |
| 18 | Logging / 消息序列化 | `/api/logging-json` |
| 19 | Java MCP Server | `POST /mcp` |
| 20 | Embedding & Vector Stores | `/api/vector-stores` |
| 21 | Logging / JSON 编解码 | `/api/logging-json` |
| 22 | Reactive（Reactor） | `/api/reactive` |
| 23 | Decision Making | `/api/decision` |
| 24 | Evaluation | `/api/evaluation` |

教程与代码的逐条映射、版本差异处理、**待补充项清单**见 [docs/TUTORIAL-NOTES.md](docs/TUTORIAL-NOTES.md)。

### 无需 API Key 即可验证的章节

- 第 19 章 MCP Server：`GET /mcp/info`、`POST /mcp`（`initialize` / `tools/list` / `tools/call`）
- 第 20 章 向量库：`POST /api/vector-stores/ingest` → `POST /api/vector-stores/search`
- 第 21 章 JSON 编解码：`POST /api/logging-json/json-roundtrip`
- 第 24 章 评估（确定性指标）：`POST /api/evaluation/run-cases`

## 后续可扩展方向

- Tool Calling：在 `ChatAssistant` 上加 `@Tool` 方法或 `AiServices.tools(...)`
- 多轮记忆：`MessageWindowChatMemory`
- RAG：`langchain4j-easy-rag` + 向量库
- 流式输出：接口返回 `TokenStream`，配合 SSE
*（内容由AI生成，仅供参考）*
