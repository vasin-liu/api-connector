# hikvision-terminal-screenshot Specification

## Purpose

海康诱导屏截屏入口需要按旧 SDK 解码代理地址，普通设备列表投影无法返回临时图片 URL。

使用独立 hikmore 开关、网关令牌和 AppKey/AppSecret，启用前核对终端授权。仅传递三个字符串字段。固定调用一次，超时由用户确认终端状态。接受合法 UTF-8 的 HTTP(S) 地址，禁止嵌入用户信息。URL 含访问授权，禁止写日志、测试样本和台账。拒绝重复或缺失的 i 参数，业务失败丢弃数据。

## Requirements

### Requirement: Signed terminal screenshot lookup
The web host SHALL isolate the terminal screenshot route, issue at most one signed vendor call and only return a valid decoded HTTP(S) address on success.

#### Scenario: Gateway rejection
- **WHEN** the caller lacks authorization or omits an SDK request field
- **THEN** do not send any vendor request

#### Scenario: Decoded address
- **WHEN** the authorized query receives a successful proxy address with one Base64 i parameter
- **THEN** return its decoded URL without following it or recording it

#### Scenario: Failed query
- **WHEN** the vendor fails, returns malformed data or echoes signing secrets
- **THEN** return a failure without leaking vendor data or retrying
