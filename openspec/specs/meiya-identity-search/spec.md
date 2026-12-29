# meiya-identity-search Specification

## Purpose

承接美亚检索及两个兼容包装。

固定检索地址，图片地址限定部署来源，不在本地下载。各项按顺序请求，失败保留错误。

## Requirements

### Requirement: 资源检索
Web SHALL 以独立配置调用固定检索地址，保留原始、首项与逐项返回结构。

#### Scenario: 未允许的图源
- **WHEN** 请求可能指向部署外的图源
- **THEN** 拒绝且不发出检索请求
