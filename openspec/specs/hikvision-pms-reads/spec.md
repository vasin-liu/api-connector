# hikvision-pms-reads Specification

## Purpose

旧海康 PMS 将应用标识放在 JSON 正文首字段，并对实际发送字节、路径和应用密钥计算令牌。停车场、车辆出入分页、增量过车三条旧查询需按此契约接入。

## Requirements

### Requirement: PMS signed JSON reads
Web SHALL send one signed POST per authorized parking information, vehicle page or incremental pass query with the same body bytes used to derive the token.

#### Scenario: Missing authorization or fields
- **WHEN** the caller lacks a gateway credential or required page or cursor fields
- **THEN** reject the call before contacting PMS

#### Scenario: Ordered request
- **WHEN** an authorized caller supplies a valid query
- **THEN** use the configured appkey first, omit unknown and null parameters, and sign the exact transmitted JSON for the fixed path

#### Scenario: Response projection
- **WHEN** PMS returns a result
- **THEN** retain the nested business code, error description and declared DTO fields including VehicleInOutRecords, rejecting malformed or credential-bearing responses
