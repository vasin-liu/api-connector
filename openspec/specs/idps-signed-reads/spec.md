# idps-signed-reads Specification

## Purpose

IDPS 单次查询采用 AK/SK 头签名。

按编码后参数排序，时间戳精确到秒，独立数字请求 ID。业务失败明确返回错误，不将缺失 obj 伪装成成功。排除写操作、聚合、令牌和自动分页。

## Requirements

### Requirement: idps-signed-reads
Web SHALL authenticate single-request IDPS reads with the legacy canonical query and signed headers.

#### Scenario: Encoded parameters
- **WHEN** a query contains reserved characters
- **THEN** sign sorted RFC3986 components once and send the same values

#### Scenario: Failure
- **WHEN** success is false
- **THEN** return business failure without replay
