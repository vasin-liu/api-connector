## Context
HikvisionPmsClient 中 getParkingInfo 无入参，getVehicleInOutRecordPage 使用有序分页字段，getPassVehicle 按 syncTime 获取记录。旧控制器将厂商 DTO 包装在 Result.success 中，调用方需判定 data.code。

## Goals / Non-Goals
仅支持三条 JSON POST。两条图片下载需独立二进制响应契约，不计入本批。

## Decisions
独立 hikpms 实例默认关闭。应用标识从 BODY 凭据注入，JSON 转义后与按白名单和 SDK 顺序排列的后续字段一并拼成 wireBody。复用已验证的 hikvision-pms 引擎定义，内置 HASH 处理应用密钥，发送同一份正文并在固定路径上携带大写令牌。禁止重放。非零厂商码须显式保留，缺失代码或非法响应报网关错误。

## Risks / Trade-offs
真实部署前须核对空数据、时间和有序序列化差异，禁止记录临时令牌、车牌和真实请求。停用 hikpms 并恢复旧路径可回退。
