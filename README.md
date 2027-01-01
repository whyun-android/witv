# WiTV

面向 Android TV 和电视盒子的开源 IPTV 直播播放器，基于 AndroidX Media3 ExoPlayer，支持 M3U/M3U8 播放源、遥控器换台、EPG 节目预告、运营商组播和局域网 Web 管理。也可以设为默认桌面，让盒子开机直接进入直播。

[官方网站](https://witv.pages.dev/) · [下载最新版](https://github.com/whyun-android/witv/releases/latest) · [图文使用手册](docs/user-guide.md) · [更新日志](CHANGELOG.md)

> WiTV 不内置直播频道或播放源，需自行添加有权使用的 M3U/M3U8 地址。

![WiTV 新版三栏频道列表与 EPG 节目预告](docs/images/channel-list.jpg)

## 下载安装

- **系统要求**：Android 6.0（API 23）及以上；正式 APK 支持 ARM 32 位（`armeabi-v7a`）和 ARM 64 位（`arm64-v8a`）设备。
- **GitHub Releases**：[获取最新签名 APK](https://github.com/whyun-android/witv/releases/latest)，在 Release 的 Assets 中下载 APK 并安装到电视或盒子上。v1.7.1 及更早版本只有通用版，之后的版本提供三个文件：
  - `witv_vX.Y.Z.apk`：通用版，约 28 MB，不确定选哪个就用它
  - `witv_vX.Y.Z_armeabi-v7a.apk`：32 位版，约 15 MB；不少盒子 CPU 是 64 位但系统是 32 位，也要用这个
  - `witv_vX.Y.Z_arm64-v8a.apk`：64 位版，约 16 MB，只能装在 64 位系统上
- **OpenAPK TV**：[收录申请](https://github.com/harrisonxhere/openapk-tv/issues/7) 已标记完成，应用目录上线尚待确认；目前请使用上方 GitHub 下载入口。

## 功能

- **M3U 播放源管理** — 支持添加多个 M3U/M3U8 订阅地址（含 `.m3u.gz`），按分组浏览、收藏频道，在不同播放源之间快速切换
- **多源自动切换** — 同一频道聚合多个播放地址，播放失败时自动尝试下一个源
- **EPG 节目预告** — 自动读取 M3U 中的 `x-tvg-url` 属性，也支持手动配置 XMLTV（含 `.xml.gz`）地址；按实际使用的 EPG 地址隔离缓存，失败时保留上一次有效节目单
- **局域网 Web 管理** — 首次启动显示二维码和管理地址（端口 9979），使用同一局域网中的手机/电脑浏览器管理播放源和设置
- **UDP / RTP 组播** — 支持 `udp://`、`rtp://` 组播频道（含 RTP 剥头与乱序重排）；也可配置 udpxy 代理把组播改写为 HTTP 单播，详见 [docs/multicast-udp-rtp.md](docs/multicast-udp-rtp.md)
- **FFmpeg 软解兜底** — 内置 NextLib FFmpeg 解码器，补上盒子硬解常缺的 MPEG-2 视频与 MP2/AC3 音频；可选择硬解优先、音频软解 + 视频硬解、全部软解优先或仅硬解
- **遥控器适配** — 三栏频道菜单（分组 / 频道 / 当日节目单），支持方向键、独立 CH+/CH−、数字键换台与收藏
- **主题与语言** — 支持标准、电视台包装两套主题以及简体中文、English；Web 管理页也支持中英文
- **可作为桌面启动** — 开机 / 按 Home 键直接进入直播；「切换应用」使用覆盖在播放画面上的半透明五列宫格，可打开其他桌面及已安装的可启动应用，也能更改默认桌面

## 遥控器操作

| 按键 | 功能 |
|------|------|
| 确认键 / OK | 显示频道列表（不自动展开 EPG 信息栏）；列表在焦点停留无操作约 10 秒后自动关闭 |
| 上 / 下键 | 切换上一个 / 下一个频道（可在设置中反转方向） |
| CH+ / CH− | 独立频道切换，不受方向键反转设置影响 |
| 信息键 / 空格 | 显示 / 隐藏 EPG 与信号信息面板 |
| 左 / 右键 | 在频道列表的分组与频道之间移动焦点 |
| 返回键 | 返回上一级或关闭面板；播放页打开退出确认菜单 |
| 数字键 0-9 | 输入频道号直接跳转 |
| 收藏键 / F | 收藏或取消收藏当前频道 |
| 菜单键 / F6 | 打开设置面板 |

## 使用方式

1. 安装 APK 到 Android TV 设备
2. 启动应用，主界面会显示二维码与局域网管理地址（如 `http://192.168.1.100:9979`）
3. 用处于同一局域网的手机扫码，或在手机/电脑浏览器中输入该地址
4. 添加自己的 M3U 播放源地址
5. 首个播放源添加成功后，电视自动加载并开始播放；按 OK 键打开频道列表

更多信息可在「设置 → 帮助与说明 → 关于 APP」中查看，包括版本、构建时间、应用 ID、开发者、许可证和项目链接。

### 作为桌面启动（可选）

1. 菜单键 → 设置 → 播放选项 → 勾选「作为桌面启动」
2. 在打开的系统「默认应用」页点「主屏幕应用」并选择 WiTV；没有该页面的盒子会直接弹出桌面列表，选 WiTV 并点「始终」
3. 需要打开其他应用时：返回键 → 「切换应用」，方向键移动宫格焦点，OK 键启动选中的应用，返回键关闭面板
4. 想换回原来的桌面：「切换应用」→「更改默认桌面…」，或直接取消勾选「作为桌面启动」

![半透明应用切换面板](docs/images/app-switcher.png)

开机时会等网络与系统解码服务就绪再起播。图文步骤见 [使用手册](docs/user-guide.md#作为桌面启动)。部分电视盒子 ROM 锁定了默认桌面，此时选择框可能不出现，需要到系统设置里修改。

需要离线阅读手册时，可运行 `python scripts/build_user_guide.py`（依赖 `pip install markdown`），HTML 输出到 `build/user-guide/`；加 `--single-file` 生成内嵌图片的单文件 HTML。

## 技术栈

| 组件 | 技术 |
|------|------|
| 播放器 | Media3 ExoPlayer 1.11.1 |
| 软件解码 | NextLib media3ext 1.11.1-0.19.0（FFmpeg） |
| TV 界面 | 原生 View + RecyclerView（声明 LEANBACK_LAUNCHER，未使用 androidx.leanback 库） |
| 数据库 | Room 2.6.1 |
| HTTP 服务器 | NanoHTTPD 2.3.1 |
| 网络请求 | OkHttp 4.12.0 |
| JSON | Gson 2.10.1 |
| 图片加载 | Glide 4.16.0 |
| 语言 | Java |
| 最低支持 | Android 6.0 (API 23)，当前 Media3 1.11.x 与 NextLib 仍支持 API 23 |

## 构建

### 环境要求

- JDK 21（与 CI、F-Droid 构建一致）
- Android SDK（API 36）

### 本地构建

```bash
# 单元测试
./gradlew testDebugUnitTest --no-daemon

# Debug
./gradlew assembleDebug --no-daemon

# Release
./gradlew assembleRelease --no-daemon

# Release，按 32 位 / 64 位分别出包
./gradlew assembleRelease -PsplitAbi --no-daemon
```

APK 输出路径：`app/build/outputs/apk/debug/app-debug.apk`（Debug）、`app/build/outputs/apk/release/app-release-unsigned.apk`（未签名 Release）；加 `-PsplitAbi` 时为同目录下的 `app-<架构>-release-unsigned.apk`。

### CI 构建

项目配置了两个 GitHub Actions：

- **Build** — 推送到 main/master 或提交 PR 时运行单元测试并构建 Debug APK
- **Release** — 推送 `v*` 格式的 tag 时自动构建、签名并发布通用版、32 位、64 位三个 Release APK，也支持手动指定已有 tag 重新发布

发布需要在仓库 Settings → Secrets 中配置：

| Secret | 说明 |
|--------|------|
| `SIGNING_KEY` | Keystore 文件的 Base64 编码 |
| `ALIAS` | 密钥别名 |
| `KEY_STORE_PASSWORD` | Keystore 密码 |
| `KEY_PASSWORD` | 密钥密码 |

## Web 管理 API

内置 HTTP 服务器提供以下 REST API：

```
GET    /api/sources              获取所有播放源
POST   /api/sources              添加播放源 { name, url }
DELETE /api/sources/:id          删除播放源
POST   /api/sources/:id/activate 切换激活播放源
POST   /api/sources/:id/reload   重新加载播放源
GET    /api/sources/:id/channels 获取频道列表
GET    /api/settings             获取设置
PUT    /api/settings             更新设置 { epgUrl }
POST   /api/epg/reload           刷新 EPG 数据
```

## 项目结构

```
app/src/main/java/com/whyun/witv/
├── WiTVApp.java                 # Application 入口
├── data/
│   ├── db/                      # Room 数据库、Entity、DAO
│   ├── parser/                  # M3U 和 XMLTV 解析器
│   └── repository/              # 数据仓库层
├── player/
│   └── PlayerManager.java       # ExoPlayer 封装 + 多源故障转移
├── server/
│   └── WebServer.java           # NanoHTTPD HTTP 服务
└── ui/                          # TV 界面 Activity 和适配器

app/src/main/assets/web/         # Web 管理前端页面
```

## 开源协议

[MIT](LICENSE) · 开发者：[yunnysunny](https://github.com/yunnysunny)
