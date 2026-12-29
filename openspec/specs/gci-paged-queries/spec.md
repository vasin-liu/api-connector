# gci-paged-queries Specification

## Purpose

GCI 的分页查询通过同一上游访问不同数据集。

按具体方法确定凭据，不按通用方法猜测。业务标识由固定清单绑定。按 VO、DTO 过滤字段并重建分页，禁止自动重试。

## Requirements

### Requirement: gci-paged-queries
Web SHALL bind each GCI route to a trusted dataset and credential scope and return legacy page envelopes.

#### Scenario: Read a page
- **WHEN** a caller supplies filters and pagination with a valid token
- **THEN** issue one JSON POST and return records with the requested page and countTotal

#### Scenario: Vendor rejection
- **WHEN** the vendor reports a nonzero retCode
- **THEN** return business failure with that code as the message and no records
