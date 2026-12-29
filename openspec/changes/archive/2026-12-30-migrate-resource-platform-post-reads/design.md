## Context
ResourcePlatformController 保留旧拼写 semforoInfoPage，ResourcePlatformClient 对应路径为 semaforoInfoPage。前者使用 token 头，其他目录查询使用 x_auth_token。共享列表由 DataSharePlatPageVO 继承 BasePageVO，非正分页参数按 1 和 10 处理。

## Goals / Non-Goals
仅迁移两个读取，不改变共享配置，不转发输入中的身份头。

## Decisions
RES_TRAFFIC 发送已投影的关键字和长整型分页字段。RES_PLATFORM 复用已有会话，只有信号相位路径使用 token，省略空筛选，设备编号和区划数组用逗号连接。通过固定协议校验区分两种头。

## Risks / Trade-offs
在脱敏样本中核对坐标、字段大小写及缺失值。由网关单独恢复旧入口可回退。
