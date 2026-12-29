# 产品评估与迁移路线

2026-12-30 复核。现有引擎和 Web 宿主已覆盖 358 条本地候选，保留独立 DataSync 的方向。下一阶段以可复现的旧样本等价、运行指标和回退演练决定是否放量。当前[剩余 69 条](../../spec/ops/README.md)涉及凭据边界、身份委托、业务归属及非 HTTP 传输等事项。

生产需求已由 system-thirdpart 承载。继续投入的依据是集中维护协议、降低重复接入成本，同时保持现有调用方兼容。实际节省的工时、事故率和迁移成本仍需测量。职责见[产品架构](product-architecture.md)。

## 执行顺序与退出条件

| 阶段 | 交付 | 进入下一阶段的条件 |
|---|---|---|
| V2.7 基线 | [首个 OpenSpec 变更](../../openspec/changes/archive/2026-12-30-baseline-thirdpart-migration/proposal.md)、路由台账、引擎差距、DataSync 能力核对 | 每条路由有去向，首批只读操作有样例、验收及回退方案 |
| V2.8 兼容试点 | Spring Boot Web 宿主、实例与凭据绑定、首个厂商协议包 | 原调用方式通过成功、空值和失败契约测试，完成真实传输验证及回滚演练 |
| V2.9 同步试点 | 标准查询入口和 DataSync 主动拉取 | 全量与增量均能中断恢复，校验主键集合、重复、窗口边界及迟到数据 |
| V3.0 分批替换 | 按厂商和调用方灰度，逐批记录差异 | 全部存量操作通过兼容验收，确认旧服务无剩余调用及依赖后下线 |
| 后续治理 | 按运维反馈评估控制台 | 有明确的实例管理、版本审计或诊断需求再立项 |

每批切流前确定旧服务错误率、延迟和业务结果基线，记录观察周期、阈值及负责人。超阈值或出现未解释的数据差异立即回切，核对在途请求和同步水位。禁止对有副作用或计费的操作双发。只读对比也需核对限额。每批记录接入工时、引擎改动和故障定位时间，决定下一批先补能力还是复用协议包。

## 历史评估（已过期）

以下为独立 Runtime 试点阶段的原始评估，仅保留技术依据和资料链接。优先级与投入决策以上表为准。

## 投入判断

建议继续投入，下一阶段以真实宿主试点为目标。产品适合反复对接交通行业厂商、需要处理签名、会话和重试的 Java 团队。进程内运行时和 `ApiClient.execute` / `cancel` 的边界合理。只有少量普通 JSON 接口的宿主，引入协议定义和编译过程的收益较小。[项目定位](../../README.md)

Artemis 测试已经用查询参数排序、字符串拼接和 HMAC 表达厂商签名规则，并验证交给传输层的请求、签名变化和密钥脱敏。仓库也覆盖了请求可能已经生效、但响应未知时的重放行为。现有证据支持继续验证协议复用和故障诊断的价值，真实链路可靠性和交付节省仍待试点衡量。[Artemis 测试](../../api-connector-runtime/src/test/java/com/suntek/apiconnector/runtime/protocol/TrafficHikvisionArtemisProtocolTest.java) · [重放策略测试](../../api-connector-runtime/src/test/java/com/suntek/apiconnector/runtime/flow/ReplayPolicyUnknownOutcomeTest.java)

## 竞品与开源实践

| 对照 | 对产品的启示 |
|---|---|
| OpenFeign | 接口声明和拦截器让普通 HTTP 接入起步很快。以团队现有的 Feign 接入方式为基线，重点比较同厂商第二个接口、协议变更和故障定位。[OpenFeign](https://github.com/OpenFeign/feign) |
| Apache Camel | CLI 支持运行和测试路由，测试可随项目导出进入 Maven 和 CI。借鉴独立验证入口，降低协议定义的学习和调试成本。[Camel 测试插件](https://camel.apache.org/manual/camel-jbang-test.html) · [项目导出](https://camel.apache.org/manual/camel-jbang-projects.html) |
| WireMock 和 OpenTelemetry | 在 HTTP 边界验证请求，沿用宿主的遥测工具。运行时补充签名步骤、会话刷新和重放决策。[WireMock 请求匹配](https://wiremock.org/docs/request-matching/) · [OpenTelemetry HTTP 约定](https://opentelemetry.io/docs/specs/semconv/http/http-spans/) |
| OpenAPI Overlay | 将补充元数据与上游接口描述分开维护，便于后续审阅厂商接口变化。[OpenAPI Overlay](https://spec.openapis.org/overlay/latest.html) |

以上对照来自官方资料，反映的是工具能力和工程实践。产品投入回报以试点数据为准。

## 优化优先级

1. **P0 · 交付可独立验证的协议包，打通真实调用链。** 以 Artemis 为首例，提供定义、固定时钟、测试凭据、已知正确的签名和预期请求、失败样例，以及可在本地和 CI 运行的验证入口。签名不一致时报告首个差异阶段。保留现有 `FakeTransport` 快测，让生产拟用的 HTTP 客户端通过本地测试服务验证实际路径、编码和请求体，再接入厂商联调环境验证成功、超时、取消和未知结果下的重放行为。[HTTP 传输契约](../../api-connector-transport/src/main/java/com/suntek/apiconnector/transport/HttpTransport.java)
2. **P1 · 让宿主能看清每次发送及其原因。** 用一次执行关联鉴权、业务调用和重发。复用宿主已有的 HTTP 插桩，补充 `planId`、步骤和重放决策，诊断输出复用现有脱敏能力。用凭据过期后刷新、有副作用的请求发送后超时两种场景验收。
3. **P2 · 根据厂商文档质量决定是否引入 OpenAPI。** 供应商持续提供可用文档时，先导入所选操作的方法、路径和参数，再补充签名、会话和重放规则。经历实际文档升级后，再决定是否使用 Overlay。若主要输入是 PDF 和抓包样例，优先完善协议样例验证。

`PipelineExecutor` 现有的集中分派可继续使用。下次新增同类操作时，记录参数读取、校验和执行分派需要同步改动的位置。重复成本稳定出现后，再提取共享逻辑。[执行分派](../../api-connector-runtime/src/main/java/com/suntek/apiconnector/runtime/pipeline/PipelineExecutor.java#L91)

## 试点验收与后续决策

选一个签名密集协议和一个会话密集协议，由未参与引擎开发的工程师完成首次接入、同厂商第二个接口接入和一次规则变更。与复杂度相近的历史接入或现有 Feign 方案比较，记录交付工时、引擎核心改动次数，以及定位到具体协议步骤所需的时间。

若第二个接口和后续变更明显省时，且接入工程师能够独立定位故障，就扩大协议库。若每家仍需修改引擎，先收窄支持场景并降低定义编写和调试成本。

本评估基于仓库静态抽查和开源项目官方资料。构建、厂商联调和工时比较尚未执行。
