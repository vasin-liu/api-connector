# netplatform-video-urls Specification

## Purpose

联网平台实时和录像地址查询需要不同的路径参数。

参数逐段编码，拒绝路径控制字符和缺失段。失败显式返回，禁止伪造空 DTO。

## Requirements

### Requirement: Netplatform playback lookup
Web SHALL send only the required path segments to the configured origin and return streamUrl on success.

#### Scenario: History
- **WHEN** a device and time window are supplied
- **THEN** issue one playback lookup using the fixed platform prefix

#### Scenario: Invalid address
- **WHEN** the platform returns no URL or embeds user information
- **THEN** return failure without forwarding that address
