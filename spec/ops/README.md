# 运维

记录配置来源、脱敏检查、放量和按路由回退步骤。

[现行资料](../../docs/migration/migration-roadmap.md)

[批次启用与回退](batches.md)

## 暂缓的凭据入口

按用户 2026-12-28 确认，直接返回厂商令牌或密钥的接口暂缓迁移。保留原路由台账和未完成状态，不按退役或已迁移统计。仅依赖内部授权的业务查询继续实施。验证或注销令牌的接口需分别核对实际返回值，不能仅凭名称排除。

| 已核实入口 | 旧端返回内容 |
|---|---|
| GET /dataMarket/getToken | 数据市场客户端令牌 |
| POST /hikvision/cas/token | 海康 CAS 登录票据 |
| GET /gz/ucc/offlineAppToken | UCC AppTokenInfoDTO.id 为令牌 |
| GET /gz/ucc/offlineUserToken | UCC UserTokenInfoDTO.id 为令牌 |
| GET /gz/ucc/queryAppToken | UCC AppTokenInfoDTO.id 为令牌 |
| GET /gz/ucc/queryUserToken | UCC UserTokenInfoDTO.id 为令牌 |
| GET /gz/ucc/renewAppToken | UCC AppTokenInfoDTO.id 为令牌 |
| GET /gz/ucc/renewUserToken | UCC UserTokenInfoDTO.id 为令牌 |
| POST /trafficDaHua/videoService/accounts/authorize | TrafficDaHuaClient.login 返回 token |
| POST /publicService/doLogin | SSOLoginDTO.token |
| GET /netplatform/publicService/autoLogin 和 GET /publicService/autoLogin | PublicServiceClient.autoLogin 返回 x_auth_token Cookie 值 |
| GET /gz/ucc/zeroTrust | 返回含 tokenId 的可逆 Base64 包装 |
| POST /gz/ucc/tokenChangeNotice | UccTokenClient 返回 AppTokenInfo 或 UserTokenInfo |
| GET /pony/login | 厂商令牌 |
| GET /tuqiang/login | TuQiangLoginResp 访问和刷新令牌 |
| GET /xinshiqi/login | XinShiQiLoginResp 访问和刷新令牌 |
| POST /dahuaTcpl/login | DahuaLoginDTO 令牌 |
| POST /gz/unifyUSser/getAccessToken | 访问令牌、刷新令牌和密钥 |
| POST /qyh/supportVehicle/login | 厂商令牌和会话密钥 |
| POST /video-application-service/v1/getToken | 视频平台令牌 |

check_catalog.py 的 deferredCredentials 为 remaining 的子集。后续发现同类入口时，在核实控制器和返回对象后同步清单。

## 待集中确认

[逐条清单](../../docs/migration/pending-decisions.json)保留方法、路径和媒体类型条件。check_catalog.py 校验未覆盖路由必须且只能属于暂缓凭据或待决事项之一。确认后先更新规格和清单，再实施和验收。

| 类别 | 条数 | 旧端行为 | 建议与待确认项 |
|---|---:|---|---|
| 用户身份与委托 | 8 | 公服菜单和视图库轨迹转发 x_auth_token，设备查询优先使用当前登录名，海康 AutoSSO 由固定用户签发本地票据。 | 由统一身份服务提供可验证的用户与票据映射，确认是否退役固定用户入口。 |
| 代理平台与模型路由 | 15 | PciAgentPlatformSupport 支持服务登录、透传和按用户换票，还可能自动开户。LLMModel 按 code3rd 分派九个实现，未知值回落 TransBridge。 | 提供启用的模型、租户和目标清单，指定授权方式和自动开户权限。建议关闭自动开户和未知模型回落。 |
| 同步和落库归属 | 7 | 六条公服同步操作写本地业务数据，广州用户同步还会新增或更新公服账号。 | 确认由 DataSync 或原业务服务承接调度、去重与写入，接入层仅提供数据操作。 |
| 非 HTTP 传输 | 6 | FtpController 接收远程路径和本机路径，KafkaController 允许传入 topic 并通过消息生产者写入。 | 决定是否独立建设文件和消息适配器，并指定读写根目录、主题范围与投递确认规则。 |
| 动态目标与配置 | 3 | 两个代理查询接受调用方 URI，MeiYaController 临时替换令牌主机及实例参数。 | 提供固定 URI、参数及调用方白名单，建议配置变更仅走部署流程。 |
| 密钥与签名输出 | 4 | 公服加解密把调用方密钥放入 URL，IDPS 返回可用签名，信号免登返回携带签名的 URL。 | 确认是否退役、改用密钥引用或由独立身份服务提供短时票据。 |
| 设备凭据字段 | 1 | CameraDeviceNewDTO 与 LaneDeviceDTO 声明 account、password，旧版 listDevice 已独立验证。 | 确认调用方是否接受删除敏感字段，或指定受控的凭据引用。 |
| 交通大华会话管理 | 2 | 旧保活和注销操作无入参，作用于单一登录会话。新查询、新增、删除按独立权限和协议隔离会话，旧授权入口已暂缓。 | 决定是否随授权入口退役，或明确保活和注销应影响哪些会话，避免跨实例注销。 |
| 旧端无业务实现 | 2 | DococrController 固定返回暂不支持，IvspController 测试回调仅返回成功。 | 确认退役或定义文件处理、事件持久化、幂等和应答要求。 |
