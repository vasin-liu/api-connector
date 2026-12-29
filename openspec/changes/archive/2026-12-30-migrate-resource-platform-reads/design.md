## Context
ResourcePlatformController 经 ResourcePlatformInvokeService 调用 ResourcePlatformClient。目录业务使用 x_auth_token，登录在 /device-viid/viid/login 接受 password 和 userId 查询参数，BaseClient 将 null 请求体序列化为 JSON null。目录 Query 将三个入参以首字母大写的键发送 JSON 对象。traffic-data-serv 四条查询没有业务凭据。

## Goals / Non-Goals
保留 11 条 GET 入口及默认分页。不迁移文件字节流、设备转换和更新接口。部署只使用独立固定源站和明确设置的访问令牌。

## Decisions
RES_PLATFORM 用部署用户 ID 和旧客户端兼容的密码摘要登录。登录前置、会话 24 小时、401 最多重登一次，失败冷却 5 秒，其他异常不重放。仅查询固定路径可使用会话密钥。通过引擎的 QUERY 和 HEADER 密钥槽传输。RES_TRAFFIC 独立开关，不登录且不发送业务令牌。按 DTO 处理目录树递归、大小写、数据类型和分页。数据行保留动态字段。

## Risks / Trade-offs
上游非成功状态拒绝数据，即使旧客户端仅提取 data。部署时禁止记录 URL 查询内容、敏感头和结果。生产前核对脱敏样本的大小写、时间、分页和空值。回退时独立关闭实例并恢复旧路径。
