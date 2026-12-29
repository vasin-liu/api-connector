# 九识物联轨迹查询的会话契约

静态取证基于 suntek-system `4c16abd0f037ecfe12cd0f070336a6f7c5aa8d30` 和 suntek-common `fdc791ebba1ca740b1372c957176b3d748139483`。下列类位于 system-thirdpart 和 system-sdk 的 `com.suntek.system.thirdpart` 包。未使用现场账号、车辆标识或生产网关。

| 环节 | 旧代码依据与行为 |
|---|---|
| 对外调用 | `controller/JiuShiController.java` 和 `provider/JiuShiProvider.java` 暴露 POST /jiushi/getTrackList，JSON 请求体为 JiuShiTrackListQO。 |
| 实例配置 | `client/shenzhen/jiushi/JiuShiInvokeService.java` 使用 JIUSHIWULIAN。JiuShiExtendParam 提供 appId、appKey、tokenUrl 和 gpsQueryUrl。URL 没有固定默认值。 |
| 登录 | `client/shenzhen/jiushi/JiuShiClient.java` 的 login 向 tokenUrl POST JSON，字段为 appId、appKey。返回 success 为 true 时取 data.token 和 data.expiresAfter。JiuShiLoginResp 定义 expiresAfter 为整数秒。旧代码将其乘 1000 后与本机时间相加。 |
| 查询 | 同一客户端的 batchGetVehicleLastInfo 向 gpsQueryUrl POST JSON，token 头携带登录所得值。请求体按 imei → imei、beginTime → startTime、endTime → endTime 转换，均为字符串。 |
| 上游地址 | `client/base/BaseClient.java` 的 postHttpRequest 以 JSON 序列化参数。旧部署可配置完整 URL 或拼接实例 host。切换前应核对两端同源要求及路径前缀。 |
| 结果 | `model/dto/jiushi/JiuShiTrackObject.java` 仅声明 imei、speed、time、lat、lon。成功时 JiuShiClient 返回 Result.success(data)，失败时返回 Result.fail()。 |

common-core 的 `com.suntek.common.core.base.Result` 与 `exception.SystemErrorType` 表明成功时业务码为字符串 200、消息为“处理成功”。失败使用 SERVER_ERROR，对应字符串 500 和“服务错误”。上游 message 不参与此映射。HTTP 状态需与业务码分开核对。

## 联调关注点

旧客户端明确依赖 token 头及秒级有效期。单凭源码无法确定现场是否设置 Cookie、过期时是否返回 HTTP 401、业务码是否有特殊失效值。首次切流前用受控环境核实，避免将普通业务失败、网络超时或 5xx 当成重新登录信号。并发登录合并及 Cookie 管理属于候选实现的能力，均需按实例隔离。旧 DTO 未声明非空限制，入参缺失和空值处理应实测。保留原路由，回退时停止新实例接收请求并等待在途查询结束。
