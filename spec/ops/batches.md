# 批次启用与回退

使用配套 JAR 和认证配置。单独运行前关闭 PILOT_ENABLED。下表前缀大写并加下划线后连接属性名。每个实例默认关闭，分别注入 ENABLED、BASE、TOKEN、TIMEOUT_MS，HTTPS 源站不带路径和尾斜线。默认超时 5000 毫秒。禁止记录请求串。

| 批次 | 前缀 | 认证 | 契约 |
|---|---|---|---|
| B3 | AUTONAVI | CLIENT_KEY、APP_SECRET | [17 条 POST](../../api-connector-web/src/main/resources/operations/autonavi.json) |
| B4 | GCI | APP_ID、API_KEY | [26 条默认和 7 条专用 POST](../../api-connector-web/src/main/resources/operations/gci.json) |

B3 与 GAODE 复用 sorted-query，独立装载密钥。认证配置 signedQuery 指定 key、timestamp、digest 和允许的 aliases。服务端按参数名排序拼接原始值，使用 HMAC-SHA256 小写十六进制摘要。页面 current 和 size 非正时使用 1 和 10。旧逻辑将 totalPage 赋给 total，pages 保持 0。现场复核 Jackson 属性名和全局错误处理。

B4 专用前缀为 GCICASEINFO、GCICASEARCHIVE、GCIVIOLATIONTYPE、GCIVIOLATIONBEHAVIOR、GCIVIOLATIONBEHAVIORDETAIL、GCIDOCUMENTTEMPLATE、GCITAXIVEHICLEOVERSPEED。各自启用，不回退到默认密钥。业务标识不可由请求覆盖。常规分页默认 1/1000，停车场默认 1/10 并转成字符串。核对日期过滤、字段大小写、空值及 countTotal 后再允许 DataSync 切流。

本地 HTTP 测试覆盖成功、业务失败、未授权、凭据隔离和调用次数。真实样本与生产流量另行验收。异常时先切回旧服务，核实游标和最后成功页，排空在途请求后关闭对应实例并重启。

## B5 至 B8

| 批次 | 配置前缀 | 约束 |
|---|---|---|
| B5 路口概览 11 条 | CROSSING | 六条上游 JSON POST。保留 crossId 兼容输入、beginTime、PageNum 到 pages、Pages 到 current。缺失 Data 或传输失败返回 502，避免旧版空集掩盖失败。 |
| B6 高德扩展 4 条 | GAODE | 与 B2 共用开关。数组按紧凑 JSON 签名，路径规划使用下划线参数和嵌套字段别名。坐标查询缺失 type 时为 2。 |
| B7 Navinfo 5 条 | NAVINFO | 仅看板查询。aroundJam 发送 areaId 并提取 result.list。 |
| B8 IDPS 15 条 | IDPS | 另配 ACCESS_KEY、SECRET_KEY。核对机器时区和时钟，数字请求 ID 为进程内单调值，跨实例唯一性待联调。旧服务忽略的 success=false 改为失败，避免返回假成功。 |

以上共用页首属性规则。B5、B7 上游无认证，仍需部署网关令牌。所有批次为本地候选。离线测试只校验签名、参数、响应和调用次数，不代表现场日期序列化、网关策略或业务容错已经等价。

## B9 信号优化和 B10 方纬读查询

OPTIMIZE 为四版推理和策略生成，SITESTATUS 为状态查询。SITEAPPLY 是有副作用的推送，单独开关、源站和令牌。仅使用本地桩做回归，不双发、不自动重试。结果不明确时先核实任务状态。UNIFY 覆盖 6 条方纬查询，独立于原 FANGWEI 调度。空路线不出站，路径编码、GeoJSON 坐标顺序和响应别名需纳入现场验收。

## B11 美亚资源查询

MEIYA 默认关闭。部署时分别配置 MEIYA_BASE 和 MEIYA_TOKEN_BASE 两个源站、入口 MEIYA_TOKEN、MEIYA_CLIENT_ID、MEIYA_CLIENT_SECRET、MEIYA_TASK_ID。MEIYA_AUTH_TYPE 默认 1。令牌源站只接受 HTTPS 或本机 127.0.0.1 HTTP 测试地址。禁止记录 Authorization 和三种零信任请求头。12 条资源列表及 1 条 GPS 查询需分别核对分页总数、字段过滤、坐标顺序和会话过期行为。回退时关闭该实例并恢复旧路由。

## B12 IDPS 拥堵成因明细

沿用 B8 的 IDPS 配置。明细接口和原有查询共用开关，启用前核对四个查询参数、五个明细字段和厂商错误码。上游失败但缺少有效数字错误码时返回 502。若仅回退此接口，在入口网关单独恢复旧路径。

## B13 IDPS 拥堵建议

单独传 page 或 page_size 时只将实际参数加入签名，返回分页对象。均不传时按每页 200 条返回合并列表。兼容聚合最多 500 页、100000 条，60 秒后不再发起下一页。缺失总数、总数变化、提前空页或超限会失败。上线前核对现场容量与空结果格式。DataSync 正常调度应显式指定分页并自行推进。与 B8 共用开关，单路回退通过网关恢复旧路径。

## 2026-12-27 离线核对

旧源码 4c16abd 的 427 条路径均已登记。B12 完成时 Maven 全量回归 403 项通过、1 项外部模拟器跳过。B13 增量构建中 IDPS 和目录测试 19 项通过。JAR 目录和台账一致，156 条候选、271 条待接入。迁移脚本 4 项通过，OpenSpec 严格校验 30 项通过。旧样本等价验收通过数仍为 0。

## B14 至 B19 的启用与回退

| 批次 | 部署前缀 | 核对内容 |
|---|---|---|
| B14 大数据监控 3 条 | MONITOR | CAT_ID 为默认分类。总况、趋势发 POST 表单，排行发 GET。保留 StatusCode 和 OpDesc，核对日期和空字段。 |
| B15 公共服务 2 条 | PUBLICREADS | 用户存在性和证件查询仅限授权调用。上游失败丢弃 Data。网关与代理禁止记录查询串。 |
| B16 海康 7 条 | HIKREAD | 独立配置 APP_KEY、APP_SECRET。核对资源类型、终端与设备默认分页、上海时区和订阅查看权限。只查询，不变更订阅。 |
| B17 路口事件 3 条 | CROSSING | 复用 B5 开关。最新事件默认第 1 页、每页 10 条，上游失败保留错误，避免空页假成功。 |
| B18 四维图新处置 1 条 | NAVPROCESS | 使用独立服务源站，默认 1000 毫秒。核对 yyyyMMdd、路段几何和中心点。 |
| B19 本地探针 1 条 | 无 | GET /healthz 无须令牌，只验证进程存活，不探测外部接口。 |

B14 至 B18 按入口恢复旧路由后再关闭独立实例。B17 与 B5 共用实例，单独回退 B17 时保留 CROSSING 开关。B19 随应用版本回退。

B19 离线核对结果为 172 条厂商入口和 1 条本地探针，剩余 254 条。完整构建 425 项通过、1 项外部模拟器跳过。JAR 核对通过，OpenSpec 36 项通过，真实样本验收仍为 0。

## B20 科拓停车

KEYTOP 默认关闭，另配 APP_ID 和 APP_SECRET。入出记录固定第一页、默认 1000 条，时间按 yyyy-MM-dd HH:mm:ss。核对现场时钟、跨实例请求号及车牌等敏感字段的日志脱敏。回退时关闭实例并恢复旧路径。23 项专项回归通过，打包核对为 174 条厂商入口、1 条本地探针，剩余 252 条。

## B21 至 B25

| 批次 | 前缀 | 启用与回退注意事项 |
|---|---|---|
| B21 数运事件 | SHUYUN、SHUYUNWRITE | 分别注入 APP_ID、APP_SECRET 和独立入口令牌。操作人配置 OPERATION_USER_ID、OPERATION_USER_NAME、OPERATION_USER_CODE、OPERATION_APP_CODE 默认依次为 1、idps、idps、jtdn。只读实例提供列表和分页。处置只启用写实例，结果未知先核对工单，不重放。 |
| B22 海康截图 | HIKMORE | APP_KEY、APP_SECRET 独立配置。可能触发设备截图，禁止双发、记录或自动访问返回的临时地址。 |
| B23 公共服务 | PUBLICMORE | hash 和 checkSign 使用固定 JSON null 请求体，禁止记录查询串。 |
| B24 高德 | GAODE | 复用已有签名实例，新增拥堵实时、历史、回放与城市流量。单独回退请按路径恢复旧网关转发。 |
| B25 地铁进出站 | METRO | PASS_ID、VENDOR_TOKEN、QUERY_PATH 均由部署提供。入口 TOKEN 与厂商令牌分离。默认上海时间前 40 至 30 分钟，空记录返回业务失败。 |

独立实例可按路径恢复旧路由后关闭。上述查询和处置只在环回桩验证，未访问生产服务。

B24 干净构建 439 项通过，1 项外部模拟器跳过。B25 专项回归 18 项通过。JAR 核对 185 条厂商操作、1 条本地探针，剩余 241 条。OpenSpec 42 项通过，真实样本等价验收通过 0 条。

## B26 广州统一目录

DIRECTORY 配置 CLIENT_ID、CLIENT_SECRET、LOGIN_PATH、DATA_PATH。两个路径都为同一源站下的绝对路径，不带查询参数或尾斜线。只启用组织、用户的全量和增量查询。SSO 只发送 Basic 空表单，业务路径只接受 Bearer，均禁止记录。现场需核对路径前缀、过期时间和增量 after、limit 边界。回退时恢复四条旧路由并关闭 DIRECTORY。完整构建 445 项通过，跳过 1 项外部模拟器。JAR 核对 190 条入口，剩余 237 条。

## B27 至 B29 大华车辆、分页和设备读取

VEHICLES 默认关闭，部署时提供 USERNAME、PASSWORD、BASE 和独立入口 TOKEN。19 条查询仅验证无 method 的 MD5 挑战、web 客户端和 V1.0。其他挑战停止，须先确认现场版本。设备详情过滤 password，树深度超过 64 则失败，核对调用方依赖后再启用。旧路由按路径恢复后关闭实例。B29 专项验证 30 项通过，JAR 已核对 209 条入口，剩余 218 条。

## B30 至 B34 的实例和回退

以下实例除 GAODE 复用既有配置外均默认关闭。任何写入结果不明确时先核实上游状态，禁止双发。回退时关闭对应写入口，核对在途请求后恢复旧网关。

| 批次 | 前缀 | 启用前核对 |
|---|---|---|
| B30 大华收藏和删除 | VEHICLEINSERT、VEHICLEDELETE | 分别提供 USERNAME、PASSWORD 与不同的 TOKEN。沿用 B27 登录限制。删除须提供非空记录列表，HTTP 200 空响应保留旧成功语义，非零业务码明确失败。 |
| B31 海康订阅与取消 | HIKSUBSCRIBE、HIKUNSUBSCRIBE | 分别注入 APP_KEY、APP_SECRET 和入口令牌。订阅时额外提供完整 EVENT_DEST，只接受严格匹配的回调地址。 |
| B32 高德开放平台和状态 | GAODEOPEN、GAODE | 前者使用 AK，后者用部署端 clientKey 绑定 pubname。核对 GZIP 展开后容量限制和分路回退。 |
| B33 花都地图 | HDMAP | 注入 VENDOR_TOKEN。核对 childUriList 域名、数据集、数字 ID 与 .json 后缀。禁止跨源详情地址。 |
| B34 自定义区域和信号控制 | AREACREATE、SIGNALCONTROL | 分别使用独立源站与入口令牌。核对区域默认 subjectId、操作人及旧 flag=false 代表成功的约定。不得用真实信号设备做自动化验证。 |

## B35 至 B40 部署核对

各前缀独立注入 BASE 和入口 TOKEN，默认关闭。写请求禁止双发，在途结果不明时先核对上游记录，再切回旧入口。

| 批次 | 前缀 | 启用前核对 |
|---|---|---|
| B35 高德网格和创建 | GAODEGRID、GAODECREATE | 注入 APP_SECRET，核对签名和正文共用的服务端 CLIENT_KEY。创建实例单独授权。 |
| B36 海康 PMS | HIKPMS | APP_KEY、APP_SECRET。核对嵌套业务码，图片接口另行处理。 |
| B37 小马智行 | PONY | USERNAME、PASSWORD。会话 23 小时，登录凭据仅用于内部授权。 |
| B38 资源目录与交通 | RESPLATFORM、RESTRAFFIC | 前者注入 USER_ID、APP_SECRET，目录会话 24 小时。交通查询不携带目录令牌。 |
| B39 共享列表和信号相位 | RESPLATFORM、RESTRAFFIC | 共享列表无上游令牌。信号相位使用 token 头，目录查询保留 x_auth_token。 |
| B40 科达特权车 | KEDAQUERY、KEDAADD、KEDAEDIT、KEDADELETE | 各自注入 USERNAME、PASSWORD。编辑和删除需网关允许带正文的 PUT、DELETE。固定 1 秒会话按旧端最短刷新间隔保守处理，未动态采用 expires_in，启用前核对登录频率限制。 |

B38 完成后全量构建共 509 项，508 通过，1 项 Artemis 主机模拟测试跳过。B39、B40 合并后定向回归 21 项通过，JAR 目录核对为 252 条配置和 1 条本地路由。尚无旧样本通过等价验证。

## B41 IDPS 路段和区域指数

复用 IDPS 入口、ACCESS_KEY 和 SECRET_KEY。每次查询顺序发出三次独立签名请求。按时间合并，保留 congestionIndexe 字段和三位小数公里值。任一分支失败即停止，避免旧实现返回不完整数据。回退时只切回两个指数入口。

B40 全量构建 514 项通过，1 项 Artemis 主机模拟测试跳过。B41 定向回归 21 项通过。JAR 核对 254 条配置和 1 条本地路由，剩余 172 条。旧样本等价仍待验证。

## B42 至 B43 分页和路段查询

- B42 全运会无人机用 QYHUAV_BASE、QYHUAV_TOKEN。上游不带入口凭据，非正分页参数按旧端取 1 和 10，时间戳按上海时间输出。
- B43 交通基座用 TRAFFICGEO_BASE、TRAFFICGEO_TOKEN、TRAFFICGEO_ACCESS_KEY、TRAFFICGEO_SECRET_KEY。独立于 IDPS 和百度交通的部署凭据。只允许固定坐标查询。

两实例默认关闭。按入口单独切回旧服务。B43 定向回归 10 项通过，JAR 目录 256 条配置加 1 条本地路由，剩余 170 条。未验证生产等价。

## B44 美亚交通卡口

TRAFFICMEIYA_BASE 固定源站，TRAFFICMEIYA_TOKEN 只用于入口，TRAFFICMEIYA_APP_ID 仅供内部 keyCheck 授权。不得在网关或 HTTP 日志记录授权请求串。独立于美亚大数据实例。会话暂按 30 分钟配置，实际有效期需现场核对。上游失败时不重放，关闭实例并切回旧入口。

B43 完成后全量构建共 519 项，518 项通过，Artemis 主机模拟测试跳过。

B44 定向 16 项通过，JAR 核对 258 条配置和 1 条本地路由。168 条未覆盖，含暂缓的凭据入口。

## B45 视频平台

VIDEOREAD 负责目录和录像查询，VIDEOPLAY 管理播放、进度及同一会话内的控制。VIDEOPRESET、VIDEOPTZ、VIDEOPLAN 分别隔离预置位、云台和方案加载。各前缀分别提供 BASE、TOKEN、APP_ID、APP_SECRET。DIGEST 默认 MD5，可按现场配置 SHA-256，不自动降级为明文。10 分钟后重新登录，不支持旧后台保活。切流前核对长播放会话，控制操作不得双发，关闭实例并确认在途结果后回退。

本地 12 条视频契约和 4 项目录、认证回归通过。打包目录共 270 条配置、1 条本地路由。getToken 按用户要求暂缓。

## B46 IVSP 事件

IVSPREAD 用于计数和分页，IVSPSUBSCRIBE 和 IVSPCANCEL 独立授权。各前缀独立提供 BASE、TOKEN、APP_ID、APP_SECRET 和摘要模式 DIGEST。会话四小时。订阅必须配置 MASTER，可选 STANDBY，须与请求逐字匹配。回退先停用相应实例并核实当前订阅，禁止双发。旧 receive 仅返回成功，不计入迁移。

本地 20 项回归通过，JAR 目录核对 274 条配置和 1 条本地路由。

## B47 全运会保障分页

QYHVEHICLE 和 QYHTASK 分别注入 BASE、TOKEN、APP_ID 和 API_KEY，不复用赛事车辆登录会话。核对 plan_date 和双层分页。网关禁止记录请求串。分实例关闭并切回旧网关。本地回归 38 项通过，打包目录 276 条配置和 1 条本地路由。

## B48 番禺智慧泊车

PYZHBC_BASE、TOKEN、APP_ID、APP_SECRET、VERSION 分别按前缀部署。禁止记录授权头及查询串。服务端按旧协议生成时间戳和签名。会话缓存一分钟，要求上游 expire 至少 160 秒，否则不调用业务。禁用实例回退旧服务。9 项回归通过，打包目录 280 条配置和 1 条本地路由。

## B49 PCI 流量算法

PCITIME、PCISHORT、PCIPEAK 独立配置 BASE 和 TOKEN，高峰额外配置 VENDOR_TOKEN。保留旧端分割日期的 Period 天分量及跨日高峰默认工作日逻辑，跨月需对照样本。各实例可独立关闭回退。7 项回归通过，JAR 核对 283 条配置和 1 条本地路由。

## B50 警翼信息查询

JINGYI_BASE、JINGYI_TOKEN、JINGYI_APP_SECRET 独立配置。确认 unitcode 和视频时间筛选格式，不记录查询串和个人信息。关闭实例回退旧端。定向 7 项通过，JAR 目录 286 条配置和 1 条本地路由。

## B51 长春基础路网

CHANGCHUN_BASE、CHANGCHUN_TOKEN 独立配置。确认上游非空 data 才表示成功，旧端空集带 200 时显式改报 500。停用实例回退旧网关。打包目录 287 条配置和 1 条本地路由。

B51 全量构建共 550 项，549 通过，1 项 Artemis 主机模拟测试跳过。

## B52 OMOF 摄像机和设备

OMOFCAMERA、OMOFRAW、OMOFSHARE 分别注入 BASE、TOKEN、APP_ID、APP_SECRET。后两者必须配置 FIELDS 逗号分隔的标量字段白名单，后者另需 TYPES 单段路径别名白名单。禁止列入密码及账号字段。类型化接口排除设备账号和口令。切流前须与调用方确认字段差异和时区。59 分钟会话。停用对应实例回退。

## B53 新石器车辆

XINSHIQI_BASE、XINSHIQI_TOKEN、XINSHIQI_CLIENT_ID、XINSHIQI_CLIENT_SECRET、XINSHIQI_X_FROM 由部署提供。要求授权和业务在同一源站。缓存一分钟，授权至少有效 60 秒。getTrackList 按旧端仅查询 VIN 数组最新状态，无法补拉历史轨迹。停用实例回退。网关禁止记录请求串。

B52、B53 分别完成 8 项和 12 项定向回归，合并 JAR 核对 292 条配置和 1 条本地路由，134 条未覆盖。

## B54 途强定位

TUQIANG_BASE、TUQIANG_API_PATH、TUQIANG_TOKEN、TUQIANG_APP_KEY、TUQIANG_APP_SECRET、TUQIANG_ACCOUNT 和 TUQIANG_PASSWORD 独立注入。API_PATH 仅接受固定相对路径。授权和业务共用该路径，签名按上海时间生成，令牌缓存一分钟。旧登录入口暂缓。禁用实例回退。11 项定向回归通过，打包目录 294 条配置和 1 条本地路由。

## B55 芯跃智联轨迹

XINYUE_BASE、XINYUE_TOKEN、XINYUE_APP_KEY、XINYUE_APP_SECRET 独立配置。按发出的 UTF-8 正文签名，不记录位置和签名头。禁用实例回退。12 项定向回归通过，JAR 核对 295 条配置和 1 条本地路由。

## B56 非机动车查询和写入

NVLOOKUP、NVLEARNING、NVSYNC 各自使用 BASE 和 TOKEN。按旧端约定将学习和处理时间转换为八位年月日。禁记查询串和个人信息，回退时先停用写入并核对结果。8 项回归通过，JAR 核对 298 条配置和 1 条本地路由。

## B57 海康图片读取

启用 hikimage 或 pmsimage 前配置固定源站、app-key、app-secret，PMS 另配令牌地址。关闭对应实例回退。图片按格式标记检查，缓冲后限制 16 MiB，实际文件大小及格式待样本确认。18 项定向测试通过，JAR 核验覆盖 302/427。

## B58 单文本向量化

配置 embedding.base、token 和 model（默认 TransEmbedding），按需开启 embedding.enabled，关闭回退。仅取首条记录的有限数值向量，空结果失败，不重放。3 项定向测试通过，JAR 核验覆盖 303/427。模型与旧样本仍待核对。

## B59 保障车辆 GPS

qyhgps 配置 base、token、sys-id、username、agreed-key 及 token/gps 两组 app-id、api-key。限定同源标准路径和至少 60 秒有效期，开启 enabled 前核对。关闭回退。纯 POST 参数不再要求 JSON。8 项定向测试通过，JAR 核验 304/427。登录入口继续暂缓。

## B60 统一信控路口

utcssite 配置 base、token 并按需开启 enabled，关闭回退。三条计划查询仅支持有实际实现的 xinKong。静态车道使用 siteCode 单参数。7 项定向测试通过，JAR 核验 308/427。

## B61 统一信控相位指标

utcsphase 配置 base、token 并按需开启 enabled，关闭回退。仅接受 xinKong，保留本地时间字符串，statTime 为十四位数字。7 项定向测试通过，JAR 核验 309/427。日期序列化待样本核对。

## B62 统一信控方案详情

utcsplan 配置 base、token、enabled，关闭回退。先后读取计划与阶段，按车道展开。8 项定向测试通过，JAR 核验 310/427，含内部阶段协议。

## B63 运行计划

timetable.base 指向统一信控，weekly-base 指向云创，配置 token 和 enabled。云创未配置时返回 503，关闭 enabled 回退。10 项定向测试通过，JAR 核验 311/427。待核实旧样本的周分组顺序和时段格式。

## B64 华为源编码和 B65 视图库结构化查询

huawei-sources 配置 token、codes（按旧部署顺序用逗号分隔编码）。viewreads 配置 base 和 token。两者独立开启 enabled，关闭回退。视图库沿用旧 DTO 的 StorageTime 与 ShotTime 交叉映射。全量 clean package 共 578 项，577 通过，ArtemisHostSimulatorTest 跳过。JAR 核验 315/427，含两条本地路由，暂缓凭据类共 15 条。

## B66 文档识别

ocrurl、ocrbase64 独立配置 base、token、enabled。链接识别另设 file-origin 为不带路径的 HTTPS 源站，文件服务须限制跳转。JSON 请求上限 1 MiB。关闭实例回退。9 项定向测试通过，JAR 核验 317/427。

## B67 高新兴文件分页

goldmsg 配置 base、token、ticket 和 enabled，关闭回退。固定登录与文件路径，expiryTime 按毫秒绝对时间换算，页码从 0 开始。6 项定向测试通过，JAR 核验 318/427。上线前核对日期字段序列化与下载链接。

## B68 资源共享更新

resshare 独立配置 base 和写入 token，开启 enabled 前校验调用范围，关闭回退。明确拒绝返回 false，断连不重放，需核实写入结果。5 项定向测试通过，JAR 核验 319/427。

## B69 广州停车查询

gzparkinside、gzparkoutside、gzparkgames 分别配置 base、token、target-url，前两者还需 app-key 和 app-secret，关闭各自 enabled 回退。路内外默认每页 100000，全运会 100。7 项定向测试通过，JAR 核验 322/427。

## B70 广州登录与天气预报

gzgwlogin 和 gzgwforecast 分别配置 base、token、account、password 和 enabled。登录仅返回布尔值，不缓存票据。预报按上海时区筛选，禁用 DTD 和外部实体。关闭各实例回退。7 项测试通过，JAR 核验 324/427。现场需核对日期格式和空列表包装。

## B71 花都设备状态

huadu 配置 base、token、enabled。保留 transno、source 和设备状态列表，非正分页恢复默认值。关闭实例回退。5 项测试通过，JAR 核验 325/427。

## B72 视频融合分页

fusionpage 配置 base、token 和 enabled，默认超时 500 ms，关闭回退。投影 fusedParam 对象，不访问视频地址。4 项定向测试通过，JAR 核验 326/427。

## B73 IDPS 虚拟停车场

复用 idps 配置和空查询签名，保留旧字段 parkPeroid。按网关路径回退。22 项定向测试通过，JAR 核验 327/427。

## B74 百度路段预测

agits 配置 base、token、client-id、client-secret，关闭 enabled 回退。令牌提前 60 秒过期，过短授权失败，不返回令牌。6 项定向测试通过，JAR 核验 328/427。

## B75 中电科事件上报

cetc 配置 base、token、app-secret（UTF-8 十六字节），关闭 enabled 回退。SM4 密文信封，未知结果不重放。9 项测试通过，JAR 核验 329/427。

## B76 迪科违法上报

dike 配置 base、token、enabled，关闭回退。写入未知结果禁止重放。按 DTO 校验非空项，成功码 0 或 200 仍需旧样本确认。6 项定向测试通过，JAR 核验 330/427。

## B77 UCC 核验和分页

uccreads 配置 base、token、enabled，关闭回退。部署网关禁记查询串，核对证书信任链。令牌核验只返回布尔值。人员固定 size=1，组织按默认 start=0 和 size=1000。6 项测试通过，JAR 核验 334/427。

## B78 联网平台播放地址

netvideo 配置 base、token 和 enabled。只查询地址，禁止用户名密码嵌入 URL，关闭回退。8 项定向测试通过，JAR 核验 336/427。

## B79 禹好办用户查询

默认关闭。配置 yhb.base、token、app-id、version，v1.2 另需 app-secret。YhbTest 两版本与关联测试共 6 项通过，JAR 337/427。待现场脱敏样本比对。

## B80 黄埔政务短信

默认关闭。配置 hpgovsms.base、token、app-id、app-secret。HpSmsTest 及关联测试 7 项通过，JAR 338/427。仅本地桩，未知结果禁止重发。

## B81 公服票据查询

默认关闭。配置 publicsso.base、token，禁记查询串。PublicSsoTest 及关联测试 8 项通过，JAR 340/427。校验业务拒绝保留内层 code、message。

## B82 公服密码写入

默认关闭。分别配置 publicmodify 和 publicreset 的 base、token，使用独立权限，禁止记录请求参数。仅 POST，禁止未知结果重发。PublicPasswordTest 和关联测试 10 项通过，JAR 342/427。仅 PUT 的现场保持关闭。

## B83 资源表下载

复用 resplatform，保留 MIME 和附件名，按实际长度返回。ResPlatformBatchTest 和关联测试 18 项通过，JAR 343/427。此前 B82 全量构建 605 项，604 通过、1 跳过。

## B84 资源设备列表

复用 resplatform，七类别名，pageNum 与 ts 透传。ResPlatformBatchTest 和关联测试 19 项通过，JAR 344/427。日期序列化待实样核对。

## B85 视图库档案详情

复用 viewreads，按档案标识与可选 supplierCode 查询，不转发 Cookie。ViewReadsTest 和关联测试 21 项通过，JAR 345/427。无类型列表仅接收标量，待实样核对。

## B86 美亚档案检索

identitysearch 默认关闭。复用 meiya 的 base、token、token-base、client-id、client-secret、task-id、auth-type 配置结构，独立配置 image-origin、client-ip、user-id-number、user-name，按需配置 top-number、threshold、algorithm-id、repository-id（列表逗号分隔）。Web 引入 hutool-core 5.8.44 复用旧证件分类。IdentitySearchTest 和关联测试 18 项通过，JAR 348/427。仅合成样本。

## B87 华为 IVS 多源会话

huawei-ivs.enabled 默认关闭。huawei-sources.codes 逗号分隔，各源分别配置 huawei-ivs.<code>.base、token、timeout-ms、user、password。正常验证 TLS，按源串行复用会话，注销清除。HuaweiIvsTest 和关联测试 6 项通过，JAR 351/427。待现场验证证书、Cookie 生存期和 RTSP 参数。

## B88 IDPS 当前用户

独立配置 idpsuser.base、token，默认关闭。两个别名共用固定查询，禁记查询串。IdpsUserTest 与关联测试 6 项通过，JAR 353/427。

## B89 公服账户新增和更新

独立配置 publicinsert、publicupdate 的 base、token，默认关闭。仅 POST，未知结果禁止重发。PublicUserTest 与关联测试 7 项通过，JAR 355/427。现场比对时区及 PUT 版本。

## B90 公服操作日志

publiclog.base、token，默认关闭。3 个工作线程，队列上限 128，满载返回 503，true 表示受理。PublicLogTest 与关联测试 6 项通过，JAR 356/427。

## B91 PCI 检索流与 B92 大华 TCPL 保活

分别配置 pcistream 与 tcplalive 的 base、token，默认关闭。pcistream.authorization 为完整部署授权头，事件上限 1 MiB，流超时 5 分钟。TCPL 仅对指定主体发一次 PUT，按旧端 HTTP 完成语义返回，不签发票据。PciStreamTest、TcplAliveTest 和关联测试 6 项通过，JAR 358/427。
