# 引擎能力与迁移缺口

逐操作初筛见 [inventory.json](inventory.json) 的 `gap`、`delegates` 和 `protocolEvidence`。测试名是同厂商可供核对的样例，不能推断该厂商的每个接口均采用同一种协议。未追踪到具体实现的操作保留待核实状态。下表记录基线时的源码审阅，最新测试和候选覆盖见[迁移报告](README.md)。

| 范围 | 现有证据 | 迁移前需验证 |
|---|---|---|
| 百度地图 suggestion | BaiduMapController 接收 query、region 并调用 invokeService.suggestion(...).toResult() | 实例 BAIDU_MAP 提供 ak，Web 保留 Result、参数校验和异常语义，检查 URI 编码及脱敏 |
| 高德、IDPS | GaodeTrafficProtocolTest、IdpsAkskProtocolTest 有排序、时间戳及重签样例 | 对照实际签名原文与参数编码，不能默认业务操作允许重放 |
| 海康 | TrafficHikvisionArtemisProtocolTest、TrafficHikvisionArtemisPostProtocolTest、TrafficHikvisionPmsProtocolTest | 分开验证 Artemis HMAC、POST 正文摘要和 PMS MD5，按实例确认协议版本 |
| 华为、大华、TCPL | HuaweiIvsProtocolTest、TrafficDaHuaProtocolTest、TrafficDahuaTcplProtocolTest | Cookie 路径、挑战值或公钥登录、会话隔离、失效并发刷新 |
| CETC、数云 | TrafficCetcProtocolTest、TrafficShuyunProtocolTest | 核对 SM4 加密方向、填充和正文，SM3 排序及时间单位 |
| Keytop、Qyh、Yuhaoban | TrafficKeytopProtocolTest、TrafficQyhGpsProtocolTest、TrafficQyhMetroProtocolTest、TrafficYuhaobanProtocolTest | 分别比对 MD5、令牌缓存、SHA256，核对同一厂商的协议分支 |
| multipart 与 SSE | consumes / produces 条件见快照 | 验证流式首包、取消、资源关闭和上传边界；无等价证据时保留专用适配 |
| FTP、Kafka、调度 | FtpController、KafkaController、AgentCronController、SchedulePlanController | 单独核对非 HTTP 依赖、投递与调度副作用，明确业务宿主和 Java 适配边界 |

上述协议测试位于 [Runtime 测试目录](../../api-connector-runtime/src/test/java/com/suntek/apiconnector/runtime/protocol)。优先补协议定义及契约样例。只有当多个厂商出现同类缺口，且既有配置或适配器均无法安全表达时，才提出核心引擎变更。未知副作用、失败语义和未核实调用方均阻塞生产切流。
