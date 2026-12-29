# idpsnv-operations Specification

## Purpose

非机动车业务依赖碰撞查询和两类同步结果回写。

独立部署两类写入并禁止重放。空数组和非布尔回执显式失败。

IdpsNvClient 使用固定路径，学习清分四个时间字段按纯日期格式出站。

## Requirements

### Requirement: 非机动车业务契约
Web SHALL 绑定独立实例，过滤未声明字段并禁止自动重放。

#### Scenario: 学习清分
- **WHEN** 提交学习时间和处理结果
- **THEN** 转换为八位日期，返回逐条布尔回执

#### Scenario: 写入失败
- **WHEN** 上游拒绝或断开
- **THEN** 仅调用一次，不将失败当作空成功
