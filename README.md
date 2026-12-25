
在 Android 手机上把指定文件夹通过 WebDAV 和 SMB 共享给同一局域网内的 Windows / 手机 / 浏览器 / 播放器访问。

[中文](#中文) | [English](#english)

---

## 中文

项目简介

PocketDAV 是一个运行在 Android 上的本地文件共享应用。它把手机中的某个目录作为共享根目录，启动：

· WebDAV 服务：基于 Ktor Server CIO，实现 WebDAV Class 1 + 2 常用能力，针对 Windows 资源管理器“映射网络驱动器”使用的 WebClient / Mini-Redirector 做了兼容。
· SMB 服务：内置轻量 SMB2/3 服务端实现，支持 NTLMv2 认证、SMB 签名、目录浏览、读写、删除、重命名、查询信息等局域网文件共享操作。
· Root SMB 445 转发（可选）：在拥有 Root 权限的设备上，把局域网访问的 TCP/445 通过 iptables DNAT 到应用内 SMB 服务的高端口，从而让 Windows 直接使用标准 SMB 445 端口连接。

应用以前台服务方式运行，显示常驻通知，持有 WakeLock / Wi-Fi Lock，监听网络变化，并在共享目录中生成 Windows 双击脚本工具，方便 PC 端一键映射盘符。

本项目面向可信局域网使用，不建议直接暴露到公网。

---

功能特性

· WebDAV
  · 支持 OPTIONS、PROPFIND、PROPPATCH、GET、HEAD、PUT、DELETE、MKCOL、COPY、MOVE、LOCK、UNLOCK。
  · 提供 DAV: 1, 2、MS-Author-Via: DAV 等 Windows 兼容响应头。
  · 支持 HTTP Digest 认证（MD5、qop=auth）和 Basic 认证；优先 Digest，以兼容 Windows WebClient 默认拒绝明文 HTTP Basic 的行为。
  · 支持只读模式、路径规范化与越界保护、ETag、Last-Modified、Range 分段下载。
  · 目录访问可返回简单 HTML 文件列表；媒体文件可通过 ?play 打开流媒体播放页。
  · 实现 WebDAV 锁（advisory lock），满足 Windows 写入/打开文件时的锁需求。
· SMB
  · 内置 SMB2/3 服务端子集，支持 NTLMv2 认证、SMB 签名、租约（lease）、目录查询、文件读写、删除、创建目录、重命名、查询/设置信息等。
  · 非 Root 模式默认监听高端口（默认 4450），需要 Windows 11 24H2 或更新版本使用 /TCPPORT 连接。
  · Root 模式可将外部 TCP/445 转发到应用内 SMB 端口，兼容标准 SMB 445 访问。
· Android 集成
  · 前台服务运行，通知栏显示共享状态、IP、WebDAV 地址，并提供“停止共享”操作。
  · 支持网络变化监听，自动刷新局域网 IPv4 地址，并在 Root SMB 模式下重新绑定转发规则。
  · 使用 WakeLock / Wi-Fi Lock 降低后台被休眠或断网的概率。
  · 设置通过 SharedPreferences 持久化，并通过 StateFlow 暴露给 UI。
  · 默认自动生成易输入密码，避免容易混淆的字符。
· Windows 工具脚本
  · 共享运行时在共享根目录生成 PocketDAV tools 文件夹。
  · 提供 WebDAV 映射、SMB 映射、解除 50 MB WebDAV 限制、断开驱动器、浏览器打开等 .bat / .url / .txt 文件。
  · 脚本不包含密码，连接时由 Windows 提示输入。
  · 停止共享时删除应用生成的工具文件。
· UI
  · Jetpack Compose 界面，包含首页、设置、活动日志、文件夹选择等页面。
  · 显示服务状态、访问地址、请求统计、传输日志、SMB / Root SMB 状态和错误信息。
  · 支持中文资源 values-zh-rCN。

---

默认配置

源码中的默认设置包括：

配置项 默认值
WebDAV 端口 8080（若被占用，自动顺延选择可用端口；实际端口以首页连接地址为准）
共享根目录 Android 外部存储根目录
只读模式 false
要求认证 true
用户名 android
密码 自动生成 8 位易输入密码
WebDAV 盘符 P
SMB 启用 true
SMB 端口 4450
SMB 盘符 S
Root SMB false

实际值可在应用设置页修改。

---

运行逻辑与架构

1. 设置加载

SettingsRepository 使用 SharedPreferences 保存配置，并通过 StateFlow<AppSettings> 向 UI 和服务层提供当前设置。首次启动时会生成默认密码。

2. 前台服务启动

DavService 是核心生命周期服务：

1. 读取当前设置。
2. 将状态置为 STARTING，启动前台通知。
3. 检查共享根目录是否存在。
4. 清理上次可能残留的 Root SMB 转发规则。
5. 创建并启动 DavServer。
6. 根据设置启动普通 SMB 或 Root SMB。
7. 获取 WakeLock / Wi-Fi Lock。
8. 注册网络回调，监听 Wi-Fi / 热点 / USB 网络变化。
9. 写入 PocketDAV tools 脚本。
10. 更新 ServerState 和通知栏。

启动失败时，状态进入 ERROR，并保留错误信息供 UI 展示。

3. WebDAV 请求处理

DavServer 使用 Ktor CIO 监听 0.0.0.0:port。DavHandler 负责：

· 认证检查；
· URL 解码与路径分段；
· 规范化路径并阻止越界访问；
· 按 HTTP 方法分发到对应处理函数；
· 统计请求数、上传/下载字节数、客户端地址、耗时；
· 通过 ServerState 汇总日志和统计。

4. SMB 服务

SmbServer 接受 TCP 连接，SmbConnection 处理 SMB2/3 帧、协商、NTLMv2 会话认证、树连接、文件打开、读写、目录查询、信息查询、租约与签名等。

非 Root 模式下，SMB 监听设置中的高端口，例如 4450。
Root 模式下，SMB 先监听内部高端口，然后由 RootSmbForwarder 通过 su 执行 iptables：

· 创建专用链 PDAV_SMB445、PDAV_SMB445_OUT、PDAV_SMB445_IN；
· 为每个本机局域网 IPv4 地址添加 DNAT：IP:445 -> IP:内部端口；
· 添加 INPUT 放行规则；
· 执行本机 TCP 445 回环探测；
· 网络变化时重新安装规则；
· 停止共享时清理专用链和规则。

Root 模式依赖设备 Root 授权、iptables 可用性和厂商防火墙行为，不保证所有设备成功。

5. 网络与状态

Network.localAddresses() 枚举可用 IPv4 地址，并按 Wi-Fi、热点、以太网、USB 网络共享等优先级排序。
ServerState 是进程级状态中心，保存：

· 服务状态、端口、根目录、地址列表、错误信息；
· SMB 端口、SMB 错误、Root SMB 是否生效；
· 请求日志（最多 300 条）；
· 请求数、上传/下载字节数、客户端集合。

6. 停止与清理

停止共享时：

· 停止 WebDAV / SMB；
· 删除 Root SMB 转发规则；
· 释放 WakeLock / Wi-Fi Lock；
· 注销网络回调；
· 删除 PocketDAV tools 中由应用生成的文件；
· 停止前台服务并更新状态。

---

技术架构

模块 职责
data/AppSettings.kt 设置模型、持久化、默认密码生成
data/Network.kt 局域网 IPv4 地址枚举与排序
data/ServerState.kt 全局服务状态、日志、传输统计
server/DavServer.kt Ktor CIO WebDAV 服务器启动/停止
server/DavHandler.kt WebDAV 方法处理、Range、目录页、媒体播放页、锁
server/DavAuth.kt Digest / Basic 认证
server/DavPaths.kt URL 编解码、路径分段、HTTP 日期
server/DavXml.kt WebDAV XML 解析与生成
server/DavModels.kt 配置、请求事件、属性、锁模型
service/DavService.kt 前台服务、生命周期、网络监听、SMB 启动
service/RootSmbForwarder.kt Root SMB 445 iptables 转发、探测、清理
service/WindowsTools.kt Windows 映射脚本生成与删除
smb/SmbServer.kt SMB 监听与连接管理
smb/SmbConnection.kt SMB2/3 请求处理、文件操作、签名、租约
smb/Ntlm.kt SPNEGO / NTLMv2 服务端握手
smb/SmbCrypto.kt NTLM / HMAC / RC4 / AES-CMAC 等加密工具
smb/Bytes.kt 小端字节读写工具
ui/* Compose 首页、设置、活动日志、文件夹选择、组件
MainActivity.kt 应用入口

---

目录结构（简化）

```text
app/src/main/java/com/pocketdav/app/
├── data/
│   ├── AppSettings.kt
│   ├── Network.kt
│   └── ServerState.kt
├── server/
│   ├── DavAuth.kt
│   ├── DavHandler.kt
│   ├── DavModels.kt
│   ├── DavPaths.kt
│   ├── DavServer.kt
│   └── DavXml.kt
├── service/
│   ├── DavService.kt
│   ├── RootSmbForwarder.kt
│   └── WindowsTools.kt
├── smb/
│   ├── Bytes.kt
│   ├── Ntlm.kt
│   ├── SmbConnection.kt
│   ├── SmbCrypto.kt
│   └── SmbServer.kt
├── ui/
│   ├── theme/Theme.kt
│   ├── ActivityScreen.kt
│   ├── Components.kt
│   ├── FolderPicker.kt
│   ├── HomeScreen.kt
│   ├── MainViewModel.kt
│   └── SettingsScreen.kt
└── MainActivity.kt

app/src/test/java/com/pocketdav/app/smb/SmbCryptoTest.kt
```

---

开发环境

· 语言：Kotlin
· UI：Jetpack Compose
· 异步与状态：Kotlin Coroutines、Flow / StateFlow
· WebDAV 服务端：Ktor Server CIO
· Android 组件：Service、Notification、ConnectivityManager、WifiManager、PowerManager、SharedPreferences
· 构建系统：Gradle Kotlin DSL（build.gradle.kts）
· 测试：Kotlin 测试，包含 SmbCryptoTest.kt
· 推荐 IDE：Android Studio
· SDK / JDK / AGP / Kotlin 版本：请以仓库中的 build.gradle.kts、gradle/libs.versions.toml（如有）和 Gradle Wrapper 为准。本次提供的源码材料未包含完整版本号。

---

构建与运行

构建 Debug APK

```bash
git clone <your-repo-url> PocketDAV
cd PocketDAV
./gradlew assembleDebug
```

APK 通常输出到：

```text
app/build/outputs/apk/debug/app-debug.apk
```

运行测试

```bash
./gradlew test
```

安装到设备

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

首次运行需要按系统提示授予存储、通知等权限。Android 版本较高时，前台服务类型、存储访问方式请以 AndroidManifest.xml 和目标 SDK 配置为准。

---

使用方式

1. 打开 PocketDAV。
2. 在设置中选择共享根目录、WebDAV 端口、SMB 端口、是否只读、是否要求认证、用户名和密码。
3. 根据需要启用 SMB 或 Root SMB。
4. 启动共享。
5. 在 Windows PC 上访问共享根目录中的 PocketDAV tools，双击对应脚本：
   · Connect as drive (WebDAV).bat：映射 WebDAV 盘符；
   · Connect as fast drive (SMB).bat：映射 SMB 盘符；
   · Allow files over 50 MB (WebDAV).bat：提高 Windows WebDAV 50 MB 限制；
   · Disconnect drives.bat：断开驱动器；
   · Open in browser (play videos).url：浏览器打开手机共享页。

也可以手动连接。WebDAV 示例中的端口请替换为首页显示的实际端口（默认 8080）：

```bat
net use P: \\<手机IP>@<实际端口>\DavWWWRoot /user:<用户名>
```

SMB 非 Root 高端口示例：

```bat
net use S: \\<手机IP>\<共享名> /TCPPORT:4450 /user:<用户名>
```

Root SMB 生效时，使用标准 445 端口，通常不需要 /TCPPORT。共享名以应用设置和 SmbConfig.DEFAULT_SHARE 为准。

浏览器访问时请使用首页显示的实际 WebDAV 端口（默认 8080；若被占用会自动切换）：

```text
http://<手机IP>:<实际端口>/
```

视频/音频文件可点击进入 ?play 播放页，利用 HTTP Range 流式播放。

---

安全与限制

· 本项目面向可信局域网。WebDAV 使用明文 HTTP，Basic 认证不适合在不可信网络传输；Digest 也仅用于兼容性，不等同于现代 TLS 安全。
· 不建议将端口直接映射到公网。如需远程访问，建议使用 VPN、反向代理和 HTTPS。
· SMB 实现了面向文件共享的 SMB2/3 子集，不包含完整企业域控、AD、SMB 加密等全部特性。
· 非 Root SMB 使用高端口时，Windows 11 24H2 之前版本可能不支持 /TCPPORT，可改用 WebDAV 或 Root SMB 445。
· Root SMB 会修改 iptables。应用使用专用链并尽力在停止/下次启动时清理，但 Root、厂商防火墙、系统网络栈差异可能导致失败或残留，使用前请了解风险。
· Windows WebDAV 默认有约 50 MB 文件大小限制，可使用工具脚本调整注册表。
· WebDAV 锁为应用内 advisory lock，不是完整分布式锁系统。
· 共享根目录访问受 Android 存储权限、Scoped Storage 和设备策略影响。
· 本项目未在提供的源码材料中声明 LICENSE。发布前请补充 LICENSE 文件；若为私有项目，请改为 “All rights reserved” 或相应授权说明。

---

测试

现有测试位于：

```text
app/src/test/java/com/pocketdav/app/smb/SmbCryptoTest.kt
```

主要用于验证 SMB 加密相关逻辑。运行：

```bash
./gradlew test
```

---


---

## English

Overview

PocketDAV is an Android app that shares a selected folder on the local network over WebDAV and SMB. It is designed for Windows Explorer mapped drives, browsers, and media players on the same LAN.

The app runs a foreground service, starts a Ktor CIO WebDAV server and an in-app SMB2/3 server, optionally forwards TCP/445 to the internal SMB port on rooted devices via iptables, and generates double-clickable Windows helper scripts inside the shared folder.

Intended for trusted local networks. Do not expose it directly to the public Internet.

Features

· WebDAV Class 1 + 2
  · Common WebDAV methods: OPTIONS, PROPFIND, PROPPATCH, GET, HEAD, PUT, DELETE, MKCOL, COPY, MOVE, LOCK, UNLOCK.
  · Windows WebClient / Mini-Redirector compatibility headers.
  · HTTP Digest authentication (MD5, qop=auth) and Basic authentication; Digest is preferred for Windows compatibility.
  · Read-only mode, canonical path guard, ETag, Last-Modified, HTTP Range requests.
  · Simple HTML directory listing and a ?play media streaming page.
  · Advisory WebDAV locks.
· SMB
  · Lightweight SMB2/3 server implementation with NTLMv2 authentication, SMB signing, leases, directory listing, read/write, delete, mkdir, rename, query/set info.
  · Non-root mode listens on a high port (default 4450); Windows 11 24H2+ can use /TCPPORT.
  · Optional Root mode forwards external TCP/445 to the in-app SMB port.
· Android integration
  · Foreground service with status notification and stop action.
  · Network callback refreshes LAN IPv4 addresses and rebinds Root SMB rules when the network changes.
  · WakeLock / Wi-Fi Lock to improve background reliability.
  · Settings persisted with SharedPreferences and exposed through StateFlow.
  · Auto-generated easy-to-type password.
· Windows helper tools
  · Generates PocketDAV tools in the shared root while running.
  · Includes scripts to map WebDAV/SMB drives, raise the WebDAV 50 MB limit, disconnect drives, and open the browser page.
  · Scripts never contain the password; Windows prompts for it.
  · Generated files are removed when sharing stops.
· UI
  · Jetpack Compose screens for home, settings, activity log, and folder picking.
  · Shows server status, addresses, request stats, transfer log, SMB / Root SMB state, and errors.
  · Chinese resources included under values-zh-rCN.

Defaults

Setting Default
WebDAV port 8080 (automatically falls back to an available port if occupied; use the actual port shown on the home screen)
Root path Android external storage root
Read-only false
Require auth true
Username android
Password Auto-generated 8-character easy-to-type password
WebDAV drive letter P
SMB enabled true
SMB port 4450
SMB drive letter S
Root SMB false

How It Works

1. SettingsRepository loads settings from SharedPreferences and exposes them via StateFlow.
2. DavService starts as a foreground service, validates the root folder, cleans stale Root SMB rules, and starts DavServer.
3. DavServer runs a Ktor CIO server on 0.0.0.0:<port>.
4. DavHandler handles WebDAV authentication, path resolution, methods, Range requests, directory pages, media player pages, and locks.
5. SmbServer / SmbConnection handle SMB2/3 negotiation, NTLMv2 session setup, tree connect, file operations, signing, and leases.
6. In Root SMB mode, RootSmbForwarder uses su + iptables to DNAT LAN_IP:445 to LAN_IP:<internal SMB port>, adds INPUT allow rules, probes local TCP/445, and cleans up on stop.
7. Network.localAddresses() enumerates LAN IPv4 addresses; ServerState keeps global status, logs, and transfer statistics.
8. WindowsTools writes helper scripts into the shared folder and removes them when sharing stops.

Tech Stack

· Kotlin
· Jetpack Compose
· Kotlin Coroutines / Flow / StateFlow
· Ktor Server CIO for WebDAV
· Android Service, Notification, ConnectivityManager, WifiManager, PowerManager, SharedPreferences
· Gradle Kotlin DSL
· Kotlin test under app/src/test/java/com/pocketdav/app/smb/SmbCryptoTest.kt

Exact Android SDK, JDK, AGP, Kotlin, and dependency versions should be taken from build.gradle.kts, Gradle Wrapper, and version catalogs if present. They are not fully included in the provided source snapshot.

Build & Run

```bash
git clone <your-repo-url> PocketDAV
cd PocketDAV
./gradlew assembleDebug
```

APK output is usually:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Run tests:

```bash
./gradlew test
```

Install:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Grant storage/notification permissions as prompted. For foreground service type and storage behavior, refer to AndroidManifest.xml and the target SDK configuration.

Usage

1. Open PocketDAV.
2. Configure root folder, WebDAV port, SMB port, read-only mode, authentication, username, and password.
3. Enable SMB or Root SMB if needed.
4. Start sharing.
5. On Windows, open PocketDAV tools in the shared folder and run the appropriate script:
   · Connect as drive (WebDAV).bat
   · Connect as fast drive (SMB).bat
   · Allow files over 50 MB (WebDAV).bat
   · Disconnect drives.bat
   · Open in browser (play videos).url

Manual WebDAV example (replace `<actual-port>` with the port shown on the home screen; default 8080):

```bat
net use P: \\<phone-ip>@<actual-port>\DavWWWRoot /user:<username>
```

Manual SMB high-port example:

```bat
net use S: \\<phone-ip>\<share-name> /TCPPORT:4450 /user:<username>
```

When Root SMB is active, use standard TCP/445 and usually omit /TCPPORT. The share name depends on SmbConfig.DEFAULT_SHARE and app settings.

Browser (use the actual WebDAV port shown on the home screen; the default is 8080 and a free fallback is selected automatically if it is occupied):

```text
http://<phone-ip>:<actual-port>/
```

Media files can be opened via the ?play page and streamed with HTTP Range requests.

Security & Limitations

· Designed for trusted LAN use. WebDAV uses plain HTTP; Basic authentication is not secure over untrusted networks. Digest is provided mainly for Windows compatibility, not as a replacement for TLS.
· Do not expose ports directly to the public Internet. Use VPN, reverse proxy, and HTTPS for remote access.
· SMB support is a practical SMB2/3 subset for file sharing, not a full enterprise SMB stack with domain controllers, AD integration, or SMB encryption.
· Non-root SMB high-port mode may require Windows 11 24H2+ for /TCPPORT; otherwise use WebDAV or Root SMB 445.
· Root SMB modifies iptables. Dedicated chains are used and cleanup is attempted on stop and next start, but Root authorization, OEM firewalls, and network stack differences may cause failures or leftovers.
· Windows WebDAV has a default ~50 MB file size limit; use the helper script to raise it.
· WebDAV locks are in-app advisory locks.
· Access to the shared root depends on Android storage permissions, Scoped Storage, and device policy.
· No LICENSE file is included in the provided source snapshot. Add an appropriate license before publishing.

