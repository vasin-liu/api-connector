## Context
QyhController 绑定表单或查询参数，QyhGameVehicleGpsClient 将 plateNo 放入 JSON 并签名。
## Goals / Non-Goals
保持查询和首层 Result 契约，不暴露登录、签名和密钥。
## Decisions
复用引擎 SM3、SM4 和会话流程。未登录探测在本地触发认证，只有带签名的查询上网。固定同源双路径，两组应用参数单独配置。会话缓存一分钟，401 最多重放一次读取。
## Risks / Trade-offs
需现场确认路径、令牌期限和日期格式。默认关闭，回退关闭 qyhgps.enabled。
