# gaode-open-and-state-reads Specification

## Purpose

高德开放平台与交通服务使用独立密钥。区域路况以 GZIP 返回，事件接口还需按旧枚举增加类型名称。

开放平台采用独立默认关闭实例。仅允许正半径，省略缺失和空值。路况 pubname 限定为部署端公钥别名，防止凭据注入。解压上限 32 MiB，校验数据结构，错误 JSON 和损坏压缩流均视为上游失败。未知事件编号不采纳上游伪造的类型名。

## Requirements

### Requirement: Map reads
Web SHALL isolate open-platform credentials and support the legacy signed event and compressed traffic routes.

#### Scenario: Platform query
- **WHEN** a caller requests POIs or traffic within a rectangle
- **THEN** send only declared GET parameters and the configured access key to the fixed endpoint

#### Scenario: Road state
- **WHEN** the upstream returns a GZIP response
- **THEN** decompress at most 32 MiB and validate the expected result list before returning it

#### Scenario: Invalid state payload
- **WHEN** the vendor returns a JSON error or invalid compressed bytes
- **THEN** return a gateway failure without replay or secret disclosure

#### Scenario: Traffic events
- **WHEN** a traffic event contains a known type
- **THEN** replace the display label using the legacy mapping
