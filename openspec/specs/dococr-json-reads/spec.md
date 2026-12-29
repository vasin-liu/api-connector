# dococr-json-reads Specification

## Purpose

旧服务支持文档链接和 Base64 两条识别链路。

两个独立开关。链接须匹配部署指定 HTTPS 文件源站。限制文件名为单段，沿用 1 MiB JSON 上限，禁止重放。

## Requirements

### Requirement: Document conversion
Web SHALL send a single projected JSON request and return only Markdown content.

#### Scenario: Allowed source
- **WHEN** a caller supplies an allowed file URL or Base64 file
- **THEN** use the corresponding fixed endpoint and preserve the returned text

#### Scenario: Unsafe file source
- **WHEN** the file origin is unconfigured or a filename contains a path
- **THEN** reject before sending the document

#### Scenario: Missing Markdown
- **WHEN** mdContent is absent
- **THEN** return an explicit failure
