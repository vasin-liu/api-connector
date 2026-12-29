## Context
NetPlatformClient 以固定 GET 读取视频流地址。旧 DTO 将 StreamUrl 映射至 streamUrl。
## Goals / Non-Goals
仅返回业务播放地址，不访问媒体或暴露嵌入式用户名密码。
## Decisions
参数逐段编码，拒绝路径控制字符和缺失段。失败显式返回，禁止伪造空 DTO。
## Risks / Trade-offs
时间格式和播放地址鉴权参数需样本确认。关闭 netvideo.enabled 回退。
