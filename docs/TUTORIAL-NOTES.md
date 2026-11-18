# LangChain4j 官方教程落地笔记

对应教程入口：<https://docs.langchain4j.dev/category/tutorials>

本文件记录三件事：**① 章节与代码的映射关系**；**② 官方教程与本工程实际依赖的版本差异**；**③ 尚未确定、需要后续补充的值与功能（TODO）**。

---

## 一、章节覆盖矩阵

| # | 教程（Tutorial） | 官方链接 | 代码位置 | 主要端点 | 依赖外部 Key |
| --- | --- | --- | --- | --- | --- |
| 01 | Chat and Language Models | /tutorials/chat-and-language-models | `web/Chapter01ChatModelsController` + `config/ModelConfig` | `/api/chat-models` | 是 |
| 02 | Chat Memory | /tutorials/chat-memory | `web/Chapter02ChatMemoryController` + `memory/*` | `/api/chat-memory` | 是 |
| 03 | Model Parameters | /tutorials/model-parameters | `web/Chapter03ModelParametersController` | `/api/model-parameters` | 是 |
| 04 | Streaming | /tutorials/streaming | `web/Chapter04StreamingController` | `/api/streaming` | 是 |
| 05 | AI Services | /tutorials/ai-services | `web/Chapter05AiServicesController` + `assistant/*` | `/api/ai-services` | 是 |
| 06 | Tools (Function Calling) | /tutorials/tools | `web/Chapter06ToolsController` + `tools/*` | `/api/tools` | 是 |
| 07 | Structured Outputs | /tutorials/structured-outputs | `web/Chapter07StructuredOutputsController` | `/api/structured-outputs` | 是 |
| 08 | Guardrails | /tutorials/guardrails | `web/Chapter08GuardrailsController` + `guardrails/*` | `/api/guardrails` | 是 |
| 09 | Classification | /tutorials/classification | `web/Chapter09ClassificationController` | `/api/classification` | 是 |
| 10 | RAG | /tutorials/rag | `web/Chapter10RagController` + `rag/*` | `/api/rag` | 是 |
| 11 | Image Models | /tutorials/image-models | `web/Chapter11ImageModelsController` + `config/ImageConfig` | `/api/image-models` | 是（图像模型） |
| 12 | Observability | /tutorials/observability | `web/Chapter12ObservabilityController` + `observability/*` | `/api/observability` | 是 |
| 13 | Agents | /tutorials/agents | `web/Chapter13AgentsController` + `agent/*` | `/api/agents` | 是 |
| 14 | Skills | /tutorials/skills | `web/Chapter14SkillsController` | `/api/skills` | 是 |
| 15 | Model Routing | /tutorials/model-routing | `web/Chapter15ModelRoutingController` + `ModelConfig#routingChatModel` | `/api/model-routing` | 是 |
| 16 | MCP（客户端） | /tutorials/mcp | `web/Chapter16McpController` | `/api/mcp` | 是 |
| 17 | Testing and Evaluation（单元测试部分） | /tutorials/testing-and-evaluation | `test/Chapter17TestingTest`（MockChatModel） | — | 否 |
| 18 | Logging / 消息序列化 | /tutorials/logging | `web/Chapter18LoggingJsonController` | `/api/logging-json` | 部分 |
| 19 | Building a Java MCP Server | /tutorials/mcp-server | `web/Chapter19McpServerController` + `mcpserver/*` | `POST /mcp`、`GET /mcp/info` | 否 |
| 20 | Embedding & Vector Stores | /tutorials/vector-stores | `web/Chapter20VectorStoresController` + `support/HashingEmbeddingModel` | `/api/vector-stores` | 否（本地哈希向量） |
| 21 | Logging / JSON 编解码 | /tutorials/logging | `web/Chapter21LoggingJsonController` | `/api/logging-json` | 否 |
| 22 | Reactive（Reactor 集成） | /tutorials/reactive | `web/Chapter22ReactiveController` | `/api/reactive` | 是 |
| 23 | Decision Making | /tutorials/decision | `web/Chapter23DecisionController` + `config/DecisionConfig` | `/api/decision` | 是（默认关闭） |
| 24 | Evaluation | /tutorials/testing-and-evaluation | `web/Chapter24EvaluationController` | `/api/evaluation` | 部分 |

> 章节编号与官方导航顺序对齐；18/21 同源（logging），22/23/24 为后期补充的进阶教程章节。

---

## 二、版本差异与替代实现（重点）

### 2.1 Spring Boot 3.2.5 × starter 1.24.0-beta34

starter 默认装配 Spring `RestClient`，引用 Spring Boot **3.4+** 的 `ClientHttpRequestFactoryBuilder`，启动即 `NoClassDefFoundError`。

处理：`config/AssistantConfig` 提供同名 Bean `openAiChatModelHttpClientBuilder`（`JdkHttpClientBuilder`）；`config/ModelConfig` 中每个模型 Builder 再显式 `.httpClientBuilder(new JdkHttpClientBuilder())` 兜底。升级 Boot 3.4+ 后可全部删除。

### 2.2 RoutingChatModel 必须显式提供 router

`1.24.0` 的 `RoutingChatModel.Builder#build()` 会强校验 `router`，缺失直接 `IllegalArgumentException: router cannot be null`。当前实现按 `RoutingChatModel.ROUTE_ATTRIBUTE` 读取调用方通过 `ChatRequestOptions#listenerAttributes` 传入的路由键，缺省回落 `default`。

### 2.3 官方 MCP Java SDK 与本工程不兼容

`io.modelcontextprotocol.sdk:mcp:2.x` 要求 Reactor 3.9.0-RC1 / Servlet 6.1 / Jackson 2.22，与 Boot 3.2.5（Reactor 3.6.x / Servlet 6.0 / Jackson 2.17）冲突。

处理：`mcpserver/McpJsonRpcHandler` 手写最小 JSON-RPC 2.0 实现，覆盖 `initialize` / `notifications/*` / `tools/list` / `tools/call` / `ping`，协议行为与官方一致。已用 LangChain4j 官方 MCP 客户端（`/api/mcp/connect-http`）实测连通。

### 2.4 langchain4j-evals 无 1.24.0 版本

评估能力改为自实现：`Chapter24EvaluationController` 提供确定性指标（exactMatch / containsAll / forbiddenFree）与 LLM-as-judge 两类评估。

### 2.5 声明式 DecisionServices 不在 core

`dev.langchain4j.service.decision.*` 位于 agentic 模块（beta），本工程使用 core 的底层 API：`DecisionRequest` + `YesNoQuestion` / `ChoiceQuestion` / `ScaleQuestion` / `CommentQuestion`。

### 2.6 向量化模型

为保证无 Key 也能跑通，`support/HashingEmbeddingModel` 用特征哈希生成固定维度向量（语义能力弱，仅演示链路）。生产替换为 `OpenAiEmbeddingModel` 或本地 `bge` 即可。

---

## 三、待补充清单（TODO / 不确定值）

| 优先级 | 项 | 现状 | 需要补充的内容 |
| --- | --- | --- | --- |
| P0 | 真实模型 Key | `LLM_API_KEY` 为空，`/api/chat` 返回 `AuthenticationException` | 设置 `LLM_API_KEY`（DeepSeek / 通义 / 智谱任一 OpenAI 兼容 Key） |
| P0 | 图像模型端点与尺寸 | `config/ImageConfig` 依赖 `IMAGE_*` 环境变量，未验证真实出图 | 确认厂商端点、`model-name`、支持尺寸（1024x1024 / 1024x1792 等） |
| P1 | Embedding 生产替换 | 当前哈希向量 | 接 `OpenAiEmbeddingModel` 后，`Chapter20` 的 `score` 阈值需重新标定 |
| P1 | Decision 章节默认关闭 | `langchain4j.experimental.decision.enabled=false` | 打开开关后跑一遍 3 种题型，确认 YesNo/Choice/Scale 的解析分支 |
| P1 | RAG 文档来源 | 演示用内置示例文档 | 换成真实知识库语料（PDF/Markdown 切分参数需调） |
| P2 | MCP stdio 模式 | `McpStdioServerMain` 已实现未自动化测试 | 在 Claude Desktop / IDEA MCP 插件里手工接一次 |
| P2 | Observability 后端 | 内存聚合指标 | 接 Micrometer + Prometheus 或 OpenTelemetry |
| P2 | 评估用例集 | 3 条内置用例 | 扩充为真实业务回归集，进 CI 门禁（`mvn test` 已含 Mock 测试） |
| P3 | 流式 + 工具调用组合 | 已实现，未压测 | 补长响应场景的背压与超时观测 |

---

## 四、快速验证脚本

```bash
# 1) 编译
"/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" -q -DskipTests compile

# 2) 单元测试（MockChatModel，无需 Key）
"/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" -q test

# 3) 启动
export LLM_API_KEY=sk-xxxx
"/Applications/IntelliJ IDEA.app/Contents/plugins/maven/lib/maven3/bin/mvn" spring-boot:run
```

| 验证项 | 命令 | 预期 |
| --- | --- | --- |
| MCP Server 握手 | `curl -s localhost:8081/mcp/info` | 返回 tools 列表与连接方式 |
| MCP 协议闭环 | `curl -s -XPOST localhost:8081/mcp -H 'Content-Type: application/json' -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'` | 返回 3 个工具 |
| MCP 客户端接入 | `curl -s -XPOST localhost:8081/api/mcp/connect-http -H 'Content-Type: application/json' -d '{"url":"http://localhost:8081/mcp"}'` | 返回 tools 列表 |
| 向量库 | `curl -s -XPOST localhost:8081/api/vector-stores/ingest -H 'Content-Type: application/json' -d '{"tenant":"t1"}'` | `ingested: 3` |
| 评估器 | `curl -s -XPOST localhost:8081/api/evaluation/run-cases -H 'Content-Type: application/json' -d '{"answers":{"c1":"每秒 1000 请求","c2":"5000 元","c3":"3 次"}}'` | `passRate: 100.0` |
