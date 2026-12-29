# qyh-metro Specification

## Purpose

地铁进出站查询需要秒级时间戳和签名头。

从部署读取路径。上海时区同一时刻分别减 40 和 30 分钟。复用 SHA-256 管线，随机数字 nonce 使用安全随机数。禁止自动重试。

## Requirements

### Requirement: Signed metro records
Web SHALL sign one GET with server credentials and return only declared station fields.

#### Scenario: Missing time arguments
- **WHEN** both times are blank
- **THEN** use the interval from 40 to 30 minutes before the same instant in Shanghai

#### Scenario: Empty list
- **WHEN** the upstream reports success without records
- **THEN** return the legacy failure envelope rather than a successful empty page
