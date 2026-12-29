# 声明式 HTTP 操作绑定

当前实现包含 356 条厂商操作及 2 条本地路由。配置以 [operations.json](src/main/resources/operations.json) 和 [application.properties](src/main/resources/application.properties) 为准。按[批次清单](../spec/ops/batches.md)选择实例及调用权限，核对[未迁移清单](../spec/ops/README.md)后再规划切换。下列示例保留初期试点的接入步骤。

[高德交通 16 条 POST 查询](../docs/migration/gaode-batch.md)由独立的 GAODE_ENABLED 开关控制，默认关闭。上游使用排序参数签名的 GET。部署属性和回退步骤见批次文档。

下表列出原有 5 条操作。另有 [22 条百度交通 GET](../docs/migration/traffic-batch.md)，默认关闭。operations.json 的 groups 引用各实例操作文件，启动时合并校验。在对应分组添加操作，新分组还需要登记资源路径。

| 兼容入口 | 必填参数（按校验顺序） | 协议 | data |
|---|---|---|---|
| GET /map/suggestion | query、region | [建议查询](src/main/resources/baidu-map-suggestion.yaml) | 地点数组 |
| GET /map/driving | origin、destination | [驾车路线](src/main/resources/baidu-map-driving.yaml) | 起点、终点和 routes 数组组成的对象 |
| POST /unify/signal/scheduleList | JSON 对象中的 siteCode | [方纬调度](src/main/resources/fangwei-schedule.yaml) | 调度数组 |
| POST /hikvision/park/remainSpaceNum | JSON 对象，parkSyscode 可选 | [海康停车](src/main/resources/hikvision-artemis-parking.yaml) | 车位统计数组 |
| POST /jiushi/getTrackList | JSON 对象，imei、beginTime、endTime | [九识轨迹](src/main/resources/jiushi-track.yaml) | 轨迹数组 |

## 认证配置

[operations.json](src/main/resources/operations.json) 中每个实例使用 prefix 和 profile 关联部署属性与[命名认证配置](src/main/resources/auth-profiles.json)。相同配置可以给多个实例使用，各自创建执行器、密钥存储和会话。所有环境属性名保持原样。旧版实例上的 secretRef、signingRef 和 session 已迁移，发布和回退时使用配套的完整 JAR。

| 配置名 | 认证材料 | 协议职责 |
|---|---|---|
| public-json | 无厂商密钥 | 仅发送声明的头 |
| map-key | ak | 请求参数引用编码后的 accessKey |
| parking-signature | app-key、app-secret | 原始正文、摘要、签名流水线及签名头 |
| track-session | app-id、app-key | 登录、提取令牌、有效期、Cookie 和挑战重放 |

credentials 的键对应 YAML 凭据名，property 相对于实例前缀，ref 必须匹配协议 valueRef。仅查询串凭据启用 queryEncoded。签名配置的 bindings 指定完整签名头模板，checks 用 JSON Pointer 核对关键流水线配置。配置文件只存引用，不存密钥值。

会话配置的 loginFields 把登录 JSON 字段映射到实例属性后缀。loginPath 与 businessPath 指向两个同源路径属性，tokenHeader 指定出站令牌头。协议 YAML 中 authentication 负责登录成功判断及令牌提取，ttlSecondsPath 指向正整数有效期，business 的首个挑战状态可选 401 或 403。只读 POST 最多重放一次。Cookie 开关须与协议一致。

session.identifiers 只列出公开登录标识字段，例如 appId。其他登录字段默认视为密钥，至少保留一个密钥字段。不要将密码或访问密钥列入 identifiers。宿主检查拟返回的文本值是否包含密钥。

业务参数使用 parameters[].rename 重命名过滤后的字段，response.fixed 可定义固定成功消息、失败消息及失败业务码。两者独立于认证配置。

新增同类会话操作参照测试资源 [fleet-profiles.json](src/test/resources/fleet-profiles.json)、[fleet.json](src/test/resources/fleet.json) 和 [fleet.yaml](src/test/resources/fleet.yaml)。该样例只在测试类路径上可用。它使用 user/password、$.auth.bearer、X-Fleet 和 403，无 Cookie。当前只支持一次 JSON 登录和一次只读查询的会话模板，新增认证交互类型仍需扩展校验和执行能力。

## 九识物联会话查询

默认关闭。单独运行时设置 PILOT_ENABLED=false 和 JIUSHI_ENABLED=true。部署环境注入 JIUSHI_TOKEN（入站 Bearer 令牌）、JIUSHI_APP_ID 和 JIUSHI_APP_KEY。JIUSHI_BASE 使用 HTTPS 源地址，本地桩可用 http://127.0.0.1 加端口。JIUSHI_LOGIN_PATH 和 JIUSHI_TRACK_PATH 为不同的同源绝对路径，无查询串、片段或尾斜杠。旧服务未提供固定路径。JIUSHI_TIMEOUT_MS 默认 5000，覆盖登录和查询。不要在日志中记录登录体、token 或 Cookie。

请求示例为 `{"imei":"vehicle","beginTime":"from","endTime":"to"}`。宿主把 beginTime 转为 startTime，忽略未声明字段。首次查询先登录，按 data.expiresAfter 正整数秒缓存 data.token。每个实例在本进程独立共享登录和 Cookie，重启后重新登录。只读查询收到 HTTP 401 后允许刷新并重放一次。业务 success=false 映射为业务码 500 和“服务错误”，不透传上游诊断。

回退先将该路径切回旧服务，再关闭 JIUSHI_ENABLED 并重启。上线前按[旧契约](../docs/migration/session-vendor.md)核对同源路径、时间格式、空值、Cookie 范围和真实过期信号。当前不支持跨进程共享会话。

## 海康 Artemis 停车查询

默认关闭。仅启用海康时设置 PILOT_ENABLED=false、ARTEMIS_ENABLED=true。使用部署环境注入以下配置，不在命令行、日志或协议文件中写入真实密钥。

| 环境变量 | 用途 |
|---|---|
| ARTEMIS_BASE | HTTPS 网关源地址，不含 /artemis、查询或末尾斜杠。本地桩可使用 http://127.0.0.1 加端口 |
| ARTEMIS_TOKEN | 入站 Bearer 令牌，独立于两个厂商凭据 |
| ARTEMIS_APP_KEY | 对应 credentials.accessKey，原样用于 X-Ca-Key |
| ARTEMIS_APP_SECRET | 对应 credentials.secretKey，仅用于运行时 HMAC |
| ARTEMIS_TIMEOUT_MS | 默认 5000 毫秒，运行时另有 15 秒执行限制 |

旧服务 4c16abd 的 RemainSpaceNumVO 仅含 parkSyscode。提交 application/json，例如 `{"parkSyscode":"P001"}`。未传该字段时发送空对象，联调前确认现场查询范围。实例配置决定目标和凭据，调用方不能覆盖签名头。复用同一协议的第二个实例须使用独立前缀、实例名、入口路径和调用令牌。

宿主只序列化一次过滤后的对象，协议从同一 bodyJson 生成正文和 Content-MD5。签名实例仅放行 Accept、Content-Type、Content-MD5 和协议指定的 X-Ca 系列头。厂商 HTTP 401、503 映射为 502，超时映射为 504，不自动重发。HTTP 200 内的业务码 0 表示成功。

**现场验收前保持关闭。** 本配置沿用[停车协议试点](../docs/design/v2.7-protocols/hikvision-artemis-parking.md)，增加内部取消标识。旧 SDK 1.1.3 的 application/json、签名头名称大小写及可选摘要与本配置存在差异。核实网关接受带 charset 的 Content-Type、签名原文、摘要及时间偏差，再核对 DTO 字段和空值。回退时先将该路径切回旧服务，再停用 ARTEMIS_ENABLED 并重启。

## 方纬试点

默认关闭。启用时设置 FANGWEI_ENABLED=true、FANGWEI_BASE（HTTPS 源地址或本机 HTTP 桩）、FANGWEI_TOKEN（独立调用令牌）。只跑方纬时设置 PILOT_ENABLED=false。两实例各自读取同前缀的超时配置，默认 5000 毫秒。方纬该操作无上游 AK。回退时先把此路由切回旧服务，再关闭方纬实例并重启。

使用 Content-Type application/json 和 Authorization Bearer 令牌提交，例如 `{"siteCode":"S1","dayTime":"12"}`。siteCode 在试点强制非空值（不接受 null），可选 dayTime、timeInterval。三者均为字符串，其他字段不发送。原 Controller 的实际缺参行为仍需现场核对，详见[源码依据](../docs/migration/second-vendor-post.md)。

## 映射规则

- method 支持 GET 和 POST。parameters 的 source 默认为 QUERY，也支持 PATH、HEADER、BODY。name 对应请求参数名、路径占位符名、请求头名或 JSON Pointer。variable 对应协议 execution 变量。出站 URI 分量编码一次，HEADER 保留原值。普通实例仅允许协议设置 Content-Type、X-Trace、X-Api-Key。签名实例使用上文的专用头集合。内部 X-Internal-Call 不外发。
- POST 限 1 MiB 且要求一个 BODY 对象。空指针选整个对象。fields 可选取字符串字段，required 列出必需的非 null 字段。省略 fields 会发送选中对象的全部字段，仅用于允许完整透传的契约。普通实例用 input.object 指定对象并通过 codec.json 编码。显式绑定缺失时停止调用。Artemis 使用前述 bodyJson。
- response 的 status、message、data、fallback 使用 JSON Pointer。success 为带类型的可接受值数组，如 ["200",200]。data 缺失或为 null 时尝试 fallback。defaultMessage 处理成功消息缺失或空串。enrich 在成功时用请求对象中的字段覆盖列表项字段。错误消息缺失或状态类型异常时返回 502。
- 启动时核对协议 ID、实例凭据引用、方法、输入变量、请求体管线和重放设置。禁用的实例也会校验资源。仅会话模板允许在声明的认证挑战后重放一次。

## 新增同类操作

1. 在 operations.json 选择实例，指定独立属性前缀和 profile，配置该前缀下的 base、timeout-ms、token 以及 profile 引用的属性。
2. 添加协议 YAML，匹配 definition.id、凭据引用与 business 流程。禁止由请求覆盖目标地址或凭据。
3. 在 operations 注册唯一 path、id、instance 和 protocol。parameters 按顺序声明入参 name、引擎变量 variable 和空值提示 label。保留变量为 baseUrl、callId、accessKey。
4. 配置 response 和 projection，后者用对象选择字段，单元素数组描述列表，true 透传字段值。
5. 增加独立上游桩和预期响应，重建 JAR。重复方法与路径、未知实例或保留变量会阻止启动。厂商实际字段类型与业务语义需单独验证。

驾车查询依据旧仓库 4c16abd 的 BaiduMapInvokeService、DirectionDrivingDTO 和 DrivingRoute。只追加实例 ak，不继承建议查询的 city_limit 和 output。坐标直接传入，例如 origin=23,113。未核对线上数值转换、空字段及实际网关前缀。

## 构建与启动

JDK 21，从仓库根目录执行。Windows 上若默认 JDK 为 8，先设置 `$env:JAVA_HOME = mise where java@zulu-21`。

```powershell
.\mvnw.cmd -s .mvn/settings-jdk21.xml -pl api-connector-web -am package
java -jar api-connector-web/target/api-connector-web-1.0.0-SNAPSHOT.jar
```

百度启用时通过部署环境注入 PILOT_TOKEN 和 PILOT_AK，两者必填且不同。前者由可信网关注入 Authorization 的 Bearer 令牌，网关应覆盖外部同名头并限制调用方。后者仅用于 BAIDU_MAP 实例。保持回环监听，默认端口 8080。默认上游为 https://api.map.baidu.com，真实查询可能计费。离线验证只运行构建，测试自带本地桩。自建桩时设置 PILOT_BASE 为 http://127.0.0.1 加端口，使用合成凭据，地址不带路径或尾斜线。可用 PILOT_TIMEOUT_MS 设置 1 至 60000 毫秒，默认 5000。

## 验收与回退

- 未携带凭证访问 GET /map/suggestion 应返回 401。授权后 query 和 region 必填。缺参返回 HTTP 400，空字符串按旧样例返回 HTTP 200 和业务码 400。
- [协议定义](src/main/resources/baidu-map-suggestion.yaml) 固定路径、参数和凭据来源，禁止自动重放。厂商业务错误保留消息，非法响应及传输失败返回 502，超时返回 504。不要记录请求串或凭据。
- PilotTest 经两个回环端口核对[四组建议查询推导样例](../docs/migration/cases.json)和驾车独立桩，OperationExecutorTest 验证执行线程中断会关闭在途连接。客户端断开是否触发 Servlet 线程中断需另测。
- 正式放行前按[迁移计划](../docs/migration/migration-roadmap.md)核对旧服务实际响应、DTO 嵌套字段、异常处理、网关头和调用方。尚未切流。灰度异常时将该路径切回旧服务，确认旧调用恢复，待在途请求结束后停止候选实例，禁止双发。
