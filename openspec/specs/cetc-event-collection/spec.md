# cetc-event-collection Specification

## Purpose

事件采集需要将动态告警字段按已验证的 SM4 协议发送。

复用已有引擎管线，固定路径，一次写入，任何未知结果禁止重放。错误消息不得包含密钥或加密信封。

## Requirements

### Requirement: CETC event submission
Web SHALL encrypt the projected event using the deployment secret and send a single data envelope.

#### Scenario: Valid event
- **WHEN** seven required fields are present
- **THEN** submit one encrypted event and return the normalized code and message

#### Scenario: Unknown outcome
- **WHEN** the connection drops after sending
- **THEN** report failure without replay
