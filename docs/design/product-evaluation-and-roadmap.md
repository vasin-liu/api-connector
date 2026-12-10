# api-connector V2.7 产品评估与优化建议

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
