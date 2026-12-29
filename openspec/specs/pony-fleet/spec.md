# pony-fleet Specification

## Purpose

小马智行车队和道路状态查询依赖内部登录。

七个业务查询按 success 判定，施工及坏灯直接读取 DTO。施工分页默认 1 和 20。坏灯旧请求忽略筛选。

## Requirements

### Requirement: Fleet reads
The service SHALL authenticate before GET requests and keep credentials and tokens internal.

#### Scenario: Valid read
- **WHEN** an authorized caller requests fleet data
- **THEN** send the token only to the approved business path and reuse the unexpired session

#### Scenario: Rejected login
- **WHEN** the vendor returns no token
- **THEN** fail without sending a data request
