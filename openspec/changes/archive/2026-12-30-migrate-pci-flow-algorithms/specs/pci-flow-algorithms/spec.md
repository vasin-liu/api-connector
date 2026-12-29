## ADDED Requirements

### Requirement: 交通算法兼容
Web SHALL 固定三个算法目标，按原映射返回时段、预测分组及高峰列表。

#### Scenario: 预测分组
- **WHEN** 上游包含 level1 和 level2 指标
- **THEN** 输出车道和流向信息并保留路口分组

#### Scenario: 多日高峰预测
- **WHEN** 跨日且无日期类型
- **THEN** 拒绝请求且不访问上游

#### Scenario: 时段首尾
- **WHEN** 上游返回一个划分点
- **THEN** 生成从零点开始和到零点结束的两个区间
