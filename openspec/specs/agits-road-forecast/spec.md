# agits-road-forecast Specification

## Purpose

百度路段预测需要客户端授权和 JSON 到查询参数的映射。

固定两条路径，令牌提前 60 秒过期。单次认证失败不发业务请求。401 最多刷新一次。凭据和令牌不得回显。

## Requirements

### Requirement: Road forecast grant
Web SHALL obtain a client credentials grant internally and query the fixed forecast endpoint.

#### Scenario: Authorized read
- **WHEN** a valid forecast request arrives
- **THEN** encode supported fields once and use the cached bearer until sixty seconds before expiry

#### Scenario: Invalid grant
- **WHEN** the grant lacks a usable lifetime or token
- **THEN** fail without sending a forecast request
