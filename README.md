<div align="center">

# SwiftPlayer for Android

**拖动进度条不转圈的 Emby 播放器。**

本地文件 · Emby 双源，彩色液态玻璃界面，Kotlin + Media3 原生实现；单手手势 seek、演员作品墙、迅雷字幕搜索。

*A native Android player for self-hosted home theater — no spinner when you seek. Local files and Emby, with a liquid-glass UI, one-thumb gestures and subtitle search.*

*[English](README.en.md) · 中文*

![License](https://img.shields.io/badge/License-GPL--3.0-blue)
![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B-green)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9+-purple)
![Player](https://img.shields.io/badge/Engine-Media3%20%2F%20ExoPlayer-orange)
![Emby](https://img.shields.io/badge/Emby-%E5%8E%9F%E7%94%9F%20API%20%E5%AE%A2%E6%88%B7%E7%AB%AF-teal)
[![Download](https://img.shields.io/github/v/release/cptbt22/SwiftPlayer-Android?label=Download&color=success)](https://github.com/cptbt22/SwiftPlayer-Android/releases/latest)

![SwiftPlayer 演示：横拖 seek 松手才跳转 · 连续 seek 不转圈 · 长按倍速](docs/demo.gif)

</div>

---

## 📥 下载安装

**直接装，不用编译。**

| 版本 | 大小 | 要求 | 下载 |
|---|---|---|---|
| **最新版 v2.6.0** | 4.4 MB | Android 7.0+ | **[前往 Releases 下载](https://github.com/cptbt22/SwiftPlayer-Android/releases/latest)** |

- 各版本**签名一致**，后续版本可直接覆盖升级，无需卸载。
- 首次安装系统会提示「允许安装未知来源应用」，授权即可。
- 历史版本与 SHA-256 校验值见 **[Releases](https://github.com/cptbt22/SwiftPlayer-Android/releases)**。
- 想自己编译或改代码 → 见下方 [构建](#构建)。

---

## 为什么有这个项目

**起因是一个很具体的痛点。**

媒体库挂在 NAS 上，用手机看视频——在家连 Wi-Fi 也好、在外面走外网也好——**每拖一下进度条就要转圈好几秒**。一部两小时的电影想跳过片头，来回拖几次，耐心先没了。

市面上的方案各缺一块：

| 方案 | 缺的那一块 |
|---|---|
| NAS 自带的影视播放 | 外网拖动进度缓冲长，转圈等待 |
| Emby / Jellyfin 的第三方客户端 | 多为 WebView 套壳，手势与 seek 手感差 |
| MX Player / VLC 等本地播放器 | 只管本地文件，不认 Emby 媒体库 |
| Emby 官方 Android 客户端 | 手势以点按为主，没有渐进式 seek 与"松手才提交"的策略 |

SwiftPlayer 用 **Kotlin + Media3 原生实现**，直接对症：**拖动进度条不转圈**。同时把 **本地文件 / Emby 媒体库** 装进同一个 App：**一只拇指完成快进、倍速、亮度、音量**；Emby 的演员、收藏、搜索、进度深度打通——手机上看一半，回客厅电视上同一秒续播。

> v2.6.0 起**移除了局域网 SMB 页**：客户端层的 SMB 鉴权/协议协商在部分 NAS 上始终报「账号或密码错误」，排查成本长期高于收益，因此收敛为本地 + Emby 双源。Emby 自身仍支持配置局域网地址直连。

## 核心：拖动进度条为什么不转圈

两个机制叠加：

| 机制 | 做法 | 吃掉哪段延迟 |
|---|---|---|
| **Emby 局域网优选** | 外网 + 内网双地址配置，60s TTL 探测（1.5s 超时打 `/System/Info/Public`），在家自动切内网直连 | 在家走局域网直连，快进不转圈 |
| **预览式 seek** | 拖动过程只更新 HUD 预览（目标时间 + 差值 + 缩略图），**松手才提交一次 `seekTo`**；`ACTION_CANCEL` 不提交 | 不会拖一下就 seek 一下，也不怕拖过头 |

配套缓冲策略：15s 起播 / 60s 上限 / **45s 回看缓冲**；网络流用 `SeekParameters.CLOSEST_SYNC`（本地保持 `EXACT`）。

## 功能亮点

### 🎬 单手手势播放（核心差异化）

所有播放操作**单手可达**——躺着、挤地铁、吃泡面，一只拇指看完一部电影：

- **横拖渐进式 seek**：幂函数加速曲线 `|x|^1.7`——小幅拖动秒级微调，大幅拖动一次跳 20+ 分钟（2h 电影：1 屏 ≈ 7 分钟，2 屏 ≈ 23 分钟），中心 HUD 实时预览目标时间、差值与缩略图，松手才提交，不怕拖过头
- **竖屏播放**：竖屏视频自动竖屏全屏、横屏视频横屏全屏（跟随视频宽高比），控制栏一键循环 自动 / 横屏 / 竖屏，偏好记忆
- **长按倍速**：长按 2x 起播，右拖升 3x / 4x，左拖回 2x，松手恢复原速——追剧看水份内容直接 4×
- **双击**：左 / 右 ±10s，中部播放暂停
- **竖拖**：左半屏亮度 / 右半屏音量，无需够到实体键

### 📂 两种片源，一个入口

| 片源 | 能力 |
|---|---|
| **本地** | 系统媒体库 + 「所有文件访问」浏览隐藏目录（`.` 开头文件夹），**视频帧缩略图预览**、时长、分辨率 |
| **Emby** | 原生 API 客户端（非 WebView），深度集成见下节 |

### ✨ 彩色液态玻璃界面（v2.6.0）

主界面、卡片、Tab、按钮、图标全面重做为 **Liquid Glass** 风格：

- **极光背景**：紫 / 青 / 粉 / 蓝四色弥散光斑，玻璃层透出彩色
- **玻璃材质**：外层渐变描边（上亮下暗，模拟左上光源）+ 内层半透明填充，形成厚度感
- **选中胶囊**：紫→粉渐变 + 顶部高光 + 外发光
- **彩色渐变图标**：Tab 与列表图标不再单色，用矢量渐变绘制
- **启动图标**：玻璃圆盘 + 彩色播放三角

### 📺 Emby 深度集成

不是"能播 Emby 链接"，而是把 Emby 的媒体库能力完整搬到手机上：

- **演员浏览**：全库人物按出演影片数聚合排序（主角在前），带头像网格 + 页内搜索；点演员 → TA 的全部影片
- **详情页演员墙**（v2.6.0）：影片详情直接显示参演演员（头像 + 姓名 + 角色），点击即进入该演员的全部作品，一键播放其它影片
- **类型筛选**：按 Genres（科幻 / 动作 / 剧情…）浏览，影片数计数，本地过滤秒切
- **收藏**：详情页一键收藏/取消，收藏夹独立入口
- **搜索**：服务器级全库搜索（影片/剧集），结果海报墙呈现
- **相似推荐**：详情页自动带出同类影片横滑列表
- **进度双向同步**：播放中按官方 Playback Check-ins 上报，手机上看一半，回电视上**从同一秒续播**
- **继续观看**：播放过的影片与进度一目了然，海报底边进度条显示已看百分比，一键续播；可在设置中关闭
- **外挂字幕**：自动解析外挂文本字幕轨，一键 side-load
- **字幕搜索**（v2.6.0）：播放中搜索**迅雷字幕库**——CID 文件特征精确匹配 + 片名模糊搜索，结果按匹配度与简体优先排序；下载后直接挂载播放，**不打断当前播放位置**。Emby 网络流通过 HTTP Range 只读取三段字节计算特征码，无需下载整部影片
- **管理能力**：管理员账号可直接删除影片（库条目 + 媒体文件 + 刮削文件）
- **局域网优选**：外网 + 内网双地址，在家自动切内网直连——快进不转圈
- **内建 DoH 解析**：系统 DNS 给不出地址时自动改用 DNS over HTTPS（阿里公共 DNS，IP 直连引导），只暴露 IPv6 的自建域名在部分网络上也能解析
- **连接诊断**：连不上时弹出分层结果——域名解析到的 A/AAAA 记录、每个地址的 TCP 探测耗时、HTTP 状态码，一眼看清卡在哪一层

### 🗣️ 语音转字幕（无字幕外语片救星）

片源没有字幕轨？调用系统语音识别，把对白**实时转成字幕**显示在画面上。支持 8 种语言：

> 日本語 · 한국어 · 简体中文 · 繁體中文 · English · Français · Deutsch · Español

适合没有字幕的外语片、剧集与纪录片。播放器工具栏一键开关，识别中 / 错误状态可见。

### 🧠 工程细节

- **网络出口四处同源**（踩过三次坑换来的）：Emby API / Glide 封面 / 视频流 / 进度同步 / 字幕下载全部走同一个 `DnsProvider`（系统 DNS 优先、失败回退 DoH）。只配一处必然漏，表现为「列表正常、封面空白」或「封面有了、视频黑屏」
- **本地缩略图**：IO 线程抽帧 + 内存 LRU 缓存 + 并发去重，列表滚动不掉帧
- **显式返回栈**：详情 → 演员作品墙 → 播放 → 返回，多级跳转靠快照栈还原，不靠来源枚举猜测
- **深色锁定** + M3 视觉体系，深浅色系统下 UI 一致
- 核心手势策略有 **单元测试** 覆盖

## 谁适合用

- ✅ 用 Emby，但想要更好的单手手势与原生体验
- ✅ 本地下载了一堆 mkv/mp4，要能浏览隐藏目录、看缩略图、外挂字幕
- ✅ 看无字幕外语片，需要实时语音转字幕，或在线搜字幕
- ✅ 想要好看的界面——彩色液态玻璃风格

暂不适合：需要局域网 SMB 直连、转码档位选择、多用户管理、或 Jellyfin 服务端支持（当前只做 Emby）。

## 系统要求

- Android 7.0（API 24）及以上
- Emby 服务器 4.x（演员/类型浏览需刮削元数据）
- 语音转字幕依赖系统语音识别服务
- 字幕搜索需要网络连接

## 常见问题

**Q：Emby 连不上，提示「无法连接到服务器，请检查地址与网络」？**

点「测试连接」会弹出分层诊断，直接看断在哪一层：

| 诊断结果 | 含义 | 怎么办 |
|---|---|---|
| `DNS 解析失败` | 域名只发布了 IPv6 记录（AAAA），当前网络给不出这类记录 | v2.5.6 起内建 DoH，会自动改用阿里公共 DNS 重查；仍失败说明当前网络到 NAS 的 IPv6 通路不通 |
| `TCP 超时` | 地址解析到了但没响应 | 多为端口未放行，或所在网络没有 IPv6 出口 |
| `HTTP 401` | 地址通，账号或密码不对 | 核对凭据 |
| `HTTP 200` 但列表空 | 链路正常，媒体库没内容或未刮削 | 检查 Emby 库设置 |

**Q：拖进度条还是转圈？**

视频走服务端转码流时，快进要服务端重新切片。建议添加服务器时填上**局域网地址**——在家会自动直连内网（60s TTL 探测，1.5s 超时），绕开外网带宽。

**Q：字幕搜索为什么有时搜不到？**

- CID 精确匹配依赖影片文件字节特征：本地文件可直接算，Emby 流需要服务端支持 HTTP Range 请求
- 片名搜索会自动清洗分辨率、编码、发布组等噪声，冷门版本可能无匹配字幕
- 两种都无结果时，可换个片名关键字再搜，或使用语音转字幕兜底

**Q：安装提示签名冲突？**

从 Releases 下载官方包，各版本签名一致，可直接覆盖升级。若此前装过其他来源的构建（debug 签名），需先卸载再装。

## 更新日志

- **v2.6.0** — 彩色液态玻璃 UI 重做（含启动图标）；本地视频帧缩略图预览；详情页演员墙可跳转演员作品；播放器接入迅雷字幕库搜索（CID 精确匹配 + 片名搜索，下载后不打断播放挂载）；**移除局域网 SMB 页**（客户端层鉴权/协商问题无彻底方案），收敛为本地 + Emby 双源；导航改显式返回栈
- **v2.5.8** — 视频流与播放进度同步也接入 DoH 解析（此前只修了 API 与封面，视频仍可能因解析失败而无法播放）；视频流超时放宽至 15s 建连 / 30s 读取
- **v2.5.7** — 封面加载复用同一套 DoH 解析（系统 DNS 失效时封面不再成片空白）；DNS 结果带缓存，连续加载更快
- **v2.5.6** — Emby 内建 DoH 解析（系统 DNS 返回空结果时自动回退）；连接失败改为弹出分层诊断（A/AAAA 记录、逐地址 TCP 耗时、HTTP 状态）
- **v2.5.2** — 海报布局修复、分类筛选修复、观看历史、竖屏播放
- **v2.5.1** — 首个开源版本

完整历史见 [Releases](https://github.com/cptbt22/SwiftPlayer-Android/releases)。

## 构建

```bash
git clone https://github.com/cptbt22/SwiftPlayer-Android.git
# 用 Android Studio 打开，或：
./gradlew :app:assembleDebug
```

**签名说明**：项目不带签名密钥。Release 构建时：

1. 在项目根放置你自己的 `swiftplayer-release.jks`（**请勿提交到 Git**，已在 .gitignore 忽略）；
2. 通过环境变量 `SP_STORE_PASSWORD` / `SP_KEY_ALIAS` / `SP_KEY_PASSWORD`，或在 `local.properties`（已忽略）中配置 `sp.store.password` / `sp.key.alias` / `sp.key.password`；
3. 没有密钥时 Release 自动回退 debug 签名，方便本地安装测试。

## 使用

1. **Emby**：Emby 页 → 右下角 + → 填服务器地址（可另填局域网地址）→ 登录。演员/类型浏览依赖刮削器写入的人物与 Genres 元数据。
2. **本地**：授予「所有文件访问」权限即可浏览全部存储，视频文件显示帧预览。
3. **字幕**：播放中点底部工具栏的放大镜（字幕搜索），输入片名关键字，选择结果下载后自动挂载。

## 项目结构

```
app/src/main/java/com/swiftplayer/
├── player/          # 手势状态机、seek 策略（可测纯函数）、seek HUD、语音转字幕
├── data/emby/       # Emby API / 仓库层（地址优选、播放决策、进度同步）
├── data/subtitle/   # 迅雷字幕库：CID 特征计算、片名搜索、下载
├── data/net/        # DnsProvider：系统 DNS + DoH 统一出口
└── ui/              # 主页双 Tab、Emby 视图态机 + 显式返回栈、播放器控制
```

## 技术栈与致谢

[Kotlin](https://kotlinlang.org) · [Media3/ExoPlayer](https://github.com/androidx/media) · [OkHttp](https://github.com/square/okhttp) · [Glide](https://github.com/bumptech/glide) · [Material Components](https://github.com/material-components/material-components-android)

感谢以上开源项目，本项目站在它们的肩膀上。字幕搜索使用迅雷影音公开的字幕服务接口，仅作个人使用。

## 商标声明与免责

- 本项目是 **Emby 服务器的非官方第三方客户端**，与 Emby LLC 无任何隶属或合作关系。*Emby* 是 Emby LLC 的商标。
- *Android* 是 Google LLC 的商标。
- 本项目仅供个人学习与技术研究，请遵守所在地法律法规，支持正版内容。使用本项目产生的任何后果由使用者自行承担。
- 界面演示动图为示意图，实际效果以真机运行为准。

## License

[GPL-3.0](LICENSE) © 2026 SwiftPlayer contributors

使用本项目代码的衍生作品需同样以 GPL-3.0 开源。欢迎 Issue / PR。
