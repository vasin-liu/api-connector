# goldmsg-file-page Specification

## Purpose

文件分页需要隔离内部票据和登录返回的令牌。

复用登录前置流程。换算绝对到期时间，令牌在最终发送前仅写入固定路径的 _token，禁止作为请求头出站。拒绝令牌回显。

## Requirements

### Requirement: Goldmsg page query
Web SHALL authenticate with the deployment ticket and keep the session token internal.

#### Scenario: Valid page
- **WHEN** an authorized caller supplies a zero-based page and a millisecond time window
- **THEN** query the fixed file endpoint with a single encoded token and return projected records

#### Scenario: Bad grant
- **WHEN** a token is missing or expired
- **THEN** fail without sending the business request
