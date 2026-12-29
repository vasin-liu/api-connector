## Context
YuhaobanClient 默认 v2 使用毫秒时间戳与十位随机数。v1.2 使用秒、短随机数和签名。
## Goals / Non-Goals
识别用户对象和嵌套业务包装，不签发令牌或转发入站 Authorization。
## Decisions
用户票据为单次请求私有值，按内部调用 ID 在发送时取出，退出时清理，不进入引擎输入。固定出站地址和空对象。响应仅投影声明字段，拒绝凭据回显。版本只能由部署选择。
## Risks / Trade-offs
需核对现场版本和业务错误码。关闭 yhb.enabled 回退。
