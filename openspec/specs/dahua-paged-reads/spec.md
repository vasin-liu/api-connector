# dahua-paged-reads Specification

## Purpose

旧违法和事件查询在 URL 和 JSON 中使用不同的分页位置。

按固定路径区分 URL 和 JSON 双写、仅 JSON、事件原始分页。解析机动车图片数组或字符串，禁止跟随链接。

## Requirements

### Requirement: Paged reads
Web SHALL map vehicle page and pageSize to the approved query and body locations and preserve event pageNum.

#### Scenario: Default paging
- **WHEN** the caller omits both vehicle arguments
- **THEN** use page 1 and size 20, with no URL paging for speed records

#### Scenario: Encoded image list
- **WHEN** a motor record contains a JSON string imageList
- **THEN** decode and filter image metadata without fetching images
