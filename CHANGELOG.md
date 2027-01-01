# Changelog

本项目所有重要变更均记录在此文件中。

格式基于 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)。

## [Unreleased]

## [1.7.2] - 2027-01-01

### Added

- GitHub Release 新增 32 位（`armeabi-v7a`）和 64 位（`arm64-v8a`）单架构安装包，体积约为通用版的一半；通用版文件名不变，三者可互相覆盖安装。

### Changed

- 播放内核升级至 Media3 ExoPlayer 1.11.1，并同步升级 FFmpeg 扩展 NextLib media3ext 1.11.1-0.19.0；继续保持 Android 6.0（API 23）及 ARM 32/64 位支持。
  新版 NextLib 自带的原生库更多，通用版 APK 从约 14 MB 增至约 28 MB。

### Fixed

- 直接接收 `udp://@组播地址` 这类写法的频道时，日志不再误显示 `via udpxy`（不影响播放）。

## [1.7.1] - 2026-12-27

### Changed

- 「关于 WiTV」弹窗补充开发者、MIT 开源协议、官方网站和 GitHub 地址，保留版本、构建时间及应用 ID；同步中英文文案。

## [1.7.0] - 2026-12-26

本版把「切换应用」面板重做成盖在播放画面上的五列宫格，并集中修复节目单与换台的几类问题：
多个播放源之间节目单互相覆盖、紧凑格式的 XMLTV 和带扩展指令的 M3U 解析丢内容、
遥控器连按与切源时的状态错乱。单元测试总数增至 291 个，已在 p230（斐讯 N1）上覆盖升级实测。

> 升级提示：数据库 4→5 迁移会清空旧的节目单缓存并在启动后自动重新拉取；播放源、频道、收藏和设置保留。

### Changed

- **切换应用面板重做**：原来的竖排系统列表换成居中的五列宫格，盖在播放画面上（面板半透明，不做实时模糊）；
  保留「其他桌面」「全部应用」两个分组，「更改默认桌面…」移到标题右侧。方向键移动焦点并高亮，
  首行按上可到「更改默认桌面…」，确定才启动应用，返回关闭；没有其他应用时仍可更改默认桌面，
  WiTV 退到后台或按 Home 键时面板自动关闭。
- **数字选台**：限制输入位数，忽略长按产生的重复键，输入不存在的频道号时自动清除提示；
  支持遥控器上独立的 CH+ / CH− 键，不受「方向键反向」设置影响。
- 每次打开播放信息条都重新查询当前和下一档节目，不再显示上一个频道残留的节目信息。
- 本地构建要求从 JDK 17 改为 JDK 21，与 CI 和 F-Droid 构建保持一致（README、AGENTS.md 同步更新）。
- 使用手册「打开其他应用」一节按新面板重拍截图并补充操作说明。

### Fixed

- **多个播放源的节目单互相覆盖**：节目单原先全局共用一张表，刷新任一播放源会清空其他源的数据，
  切到已有缓存的源还可能沿用不相干的节目单。现在按实际生效的 EPG 地址分区缓存（Room 数据库 4→5 迁移），
  相同地址共享一份；同一地址的刷新串行执行，下载解析成功后在一个事务里整体替换，
  结果为空、解析失败或入库失败时保留上一次成功的数据。
- **XMLTV 解析**：按真实元素深度识别结束标签，修复紧凑（不换行）XML 里相邻频道或一条无效节目
  导致后面有效内容被跳过的问题。节目时间未带时区时按 UTC 解析，支持正负数字偏移与 UTC / GMT / BST；
  非法日期时间、畸形偏移和未知时区直接拒收，不再悄悄当成 UTC 或自动进位。
- **M3U 解析**：`#EXTINF` 与地址之间夹着注释或 `#EXTVLCOPT`、`#KODIPROP` 等扩展指令时不再丢频道
  （只保留播放地址，扩展指令的参数暂不生效）。
- **切源与空列表**：频道列表为空时清空播放器和旧线路，回到前台不会继续播上一个频道；
  设置页先成功加载频道再激活新播放源，失败时保留原来的源并提示；
  从 Web 管理页改源时关闭电视上打开着的旧列表，回到前台时核对实际激活的源。
- 换台与切源的结果统一在主线程应用，过期的加载结果不再覆盖用户刚选的频道；
  收藏操作作用于按键那一刻的频道。

## [1.6.0] - 2026-11-10

本版给 WiTV 换上可切换的界面主题和中英文界面语言，重做了频道菜单（三栏、号码牌、当日节目单），
并解决 Amlogic 盒子上硬件解码器把播放线程卡死的顽疾。发布链路同时按 F-Droid 的可复现构建要求重做，
release 开启 R8 后 APK 体积从 35 MB 降到 13.9 MB。

### Added

- **界面主题**：设置里可在「标准」与「电视台包装」之间切换。后者采用演播室深蓝底、白色字幕条式焦点
  和红色号块的电视台视觉语言；频道菜单、设置页、播放页的颜色都由主题属性驱动，新增主题时在
  `themes.xml` 加一套样式并在 `AppTheme` 登记即可。
- **界面语言**：中文 / English 可切换，Web 管理页同步支持双语。
- **频道菜单重做**：三栏布局（分组 / 频道 / 节目单），频道行带全局号码牌，与数字键换台的编号一致，
  正在播的频道加「正在播」标记；右侧展示当日 EPG 节目单，当前节目加粗、已结束节目变暗。
- **EPG 地址管理**：M3U 自带的 `x-tvg-url` 与用户自定义 EPG 地址并存，可一键切换
  （Room 数据库 3→4 迁移）；刷新 M3U 不再覆盖用户填的 EPG 地址。
- 播放失败时的引导卡片；源连接超时时长可在设置里调整。

### Changed

- EPG 数据先完整下载再解析，避免源站读流超时；EPG 过期后自动刷新并向用户报告失败。
- 退出确认框、App 切换器等系统对话框保持平台原有样式，不被主题牵连换肤。
- **release 开启 R8 与资源收缩**，APK 从 35 MB 降到 13.9 MB（发布包仅保留 ARM ABI 的策略不变）。
- **可复现构建**（为 F-Droid 上架准备）：
  - 「关于」页的构建时间改取当前 git 提交的时间，同一提交任何机器编出的 APK 字节一致；
  - 关闭 AGP 默认塞进 APK 的 Google 加密依赖清单（DependencyInfoBlock）；
  - CI 签名改用 `apksigner --alignment-preserved`，签名前不再重新对齐；
  - 新增手动触发的工作流：输入已有 tag 可重编重发、替换 Release 里的 APK；
  - CI 切换到 JDK 21。
- 新增 F-Droid 商店元数据（fastlane 中英文标题、简介、截图与更新日志）、MIT LICENSE 文件，
  以及 `docs/fdroid/` 下的上架配方草稿与说明。
- 用户指南与商店截图随主题、语言、源超时设置和播放失败卡片更新。

### Fixed

- **Amlogic 盒子硬解卡死**：切到其他应用再回来几轮后，解码器输出在 SurfaceView 与占位 Surface
  之间来回倒，最终 `MediaCodec.flush()` 不再返回，ExoPlayer 播放线程被永久阻塞，
  之后每次重试和换源都只是排队，界面一直显示「所有源都失败」直到杀进程。三层自愈：
  Activity 未恢复期间销毁视频 Surface 时释放播放器，恢复时重建并续播当前频道；
  每 2 秒探测播放线程，持续 10 秒无响应则丢弃播放器换新 Surface 重建；
  重建后仍卡死或起不来，则经独立 `:restart` 进程的重启跳板重启整个应用并回到原频道。

## [1.5.1] - 2026-10-11

本版集中改善日常看电视的手感：频道菜单的焦点、编号和节目名一眼可辨，
开启「启动时刷新 M3U」后不再等刷新完才出画面（p230 实测从近 50 秒降到约 1 秒），
CCTV-4K 在默认的「硬解优先」下不再落到软解卡顿。单元测试总数增至 258 个。

### Changed

- **频道菜单更适合遥控器操作**：焦点行改为实心蓝底加白色描边，和「当前在播」行的浅色底区分开，
  在播行另加 ▶ 标记；每行显示全局频道号，与数字键换台的编号一致；
  副标题改为该频道正在播出的节目名（后台逐行查询，没有节目单时仍显示分组名）；
  右侧节目单区底部加上按键提示
- **「启动时刷新 M3U」改为后台进行**：先用本地缓存的频道列表起播，刷新完成后静默换上新列表
  （频道 id 不变，正在播的节目不受影响；频道菜单开着时不重建，下次打开即是新列表）。
  以前要刷新完才起播，源站慢时 p230 实测近 50 秒不出画面、频道菜单也打不开，现在约 1 秒起播。
  缓存为空（首次使用）时仍等刷新结果，期间提示「正在更新频道列表…」。
  正在播的是刷新前的旧地址且全部失败时，用刷新后的新地址自动重播一次
- `ChannelRepository.loadSource` 写库包进事务：播放源是先删后插的，刷新改到后台后，
  中途换台可能读到空的播放源列表
- M3U 刷新解析出 0 个频道时按刷新失败处理、不写库。以前源站临时返回空页面或错误页，
  会把本地缓存的频道全部删光；改为先用缓存起播后，这份缓存更不能被一次坏响应清掉。
  设置页与 Web 管理页的刷新同样受益

### Fixed

- 频道菜单里切换分组后焦点会掉到播放画面上：分组列表刷新选中态用的是 `notifyDataSetChanged`，
  带焦点的行被重新绑定后焦点丢失。改为只刷新新旧两行
- 频道列表按右键焦点会落到右侧节目单的 `ScrollView` 上，此时按返回会直接关掉整个菜单。
  `ScrollView` 构造时强制设为可获焦，XML 里关不掉，改在代码里关掉
- 换台或启动后 5 秒内打开频道菜单，会被底部信息条的自动隐藏计时器一起关掉
- **修复 CCTV-4K 在「硬解优先」下卡顿**（`LevelTolerantVideoRenderer`）。码流标的是
  `hvc1.2.4.L180`（HEVC Main10 Level 6.0），p230 的 `OMX.amlogic.hevc.decoder.awesome`
  只声明到 Level 5.1，硬解渲染器报「超出能力」、FFmpeg 报「支持」，轨道选择于是把 4K 10bit
  交给了 CPU 软解，几秒就丢一两百帧；同为 4K 的求索纪录标的是 Level 5.1，走硬解所以正常。
  切到「仅硬解」后 CCTV-4K 播放正常，说明只是 Level 标得保守。现在硬件解码器声明支持该
  Profile、且分辨率/帧率在能力内时，只是 Level 超出也按「支持」处理，硬解胜出；
  Profile 不支持等真解不了的情况仍由 FFmpeg 补位。「全部软解优先」与「仅硬解」不受影响

## [1.5.0] - 2026-10-05

本版让 WiTV 可以直接当电视盒子的桌面：开机就是电视，按 Home 回到正在播的画面，
其他桌面和应用从返回键的「切换应用」进入，随时能换回原来的桌面。
开机即播在真机（p230）上排查出系统解码服务开机崩溃约 30 秒的问题，起播前会等它恢复。
使用手册新增「作为桌面启动」一节。单元测试总数增至 251 个。

### Added

- **可作为桌面启动**：设置 → 播放选项 → 「作为桌面启动」。默认关闭——关闭时 HOME 组件
  （`HomeAlias`）是禁用的，系统完全看不到 WiTV 的桌面能力，按 Home 键不会冒出选择框。
  普通应用没法用代码把自己设成默认桌面，所以开启后会跳系统「默认桌面」设置页；
  电视盒子大多没有这个页面，就短暂启用一个伪 HOME 组件让系统丢弃已保存的默认值、重新弹出选择框
- **应用切换面板**：返回键弹窗新增「切换应用」，列出其他桌面与全部可启动应用，
  并提供「更改默认桌面…」入口。WiTV 当桌面时这是打开其他应用的唯一途径

### Changed

- `PlayerActivity` 改为 `singleTask`：作为桌面时每次按 Home 都回到同一个实例，
  只收起面板、不重新加载频道。作为默认桌面时「休息一下」改为退到后台而非 `finish()`——
  否则系统会立刻把桌面重新拉起来，看起来像退不出去
- 播放页同一时间只保留一个实例：作为桌面时按 Home，系统会在桌面栈里另起任务新建播放页，
  `singleTask` 管不到原先从启动器打开的那个，两个播放器会同时拉流。新实例创建时关掉旧的，
  旧实例销毁时也不再清掉新实例登记的 `PlayerManager`
- 首次加载等网络就绪再起播：网络未连上时提示「正在等待网络连接…」，连上后再加载
- 起播前先在后台线程预热系统解码器列表（`MediaCodecList`）。p230 实测：开机时 mediacodec
  反复 SIGILL 崩溃，约 30 秒内任何解码器查询都会阻塞。不预热时阻塞的是 ExoPlayer 播放线程——
  组播数据照收（环形缓冲溢出）、画面不出，15 秒后被换源超时判为「所有播放源均不可用」，
  udpxy 与组播直收都一样。预热期间提示「正在等待系统解码服务…」，换源计时从解码服务可用后才开始
- 切换面板的「其他桌面」排除开机向导（`com.android.provision`）与 `FallbackHome`：
  它们以非零优先级声明 HOME，打开开机向导可能会重走一遍开机设置

## [1.4.0] - 2026-10-04

本版把 v1.3.0 的组播能力真正跑通在电视盒子上：杜比频道没声音、切解码方式报错、
4K 频道间换台后全部放不出来——三个都是在真机上定位并修掉的。
另新增 Web 地址二维码与 gzip 节目单支持，并补上一份图文使用手册。
单元测试总数增至 247 个。

### Added

- **Web 管理地址二维码**：播放页与设置页各放一个，手机扫一下即可打开管理页，
  省去在电视上用遥控器逐字符输入 URL。固定黑白、留 2 个模块的静区——
  这是贴在深色背景上的小图，没有白边很多手机扫不出来。
  IP 尚未解析出来时不画码：把 `0.0.0.0` 编进去，扫出来是个连不上的地址，比不给码更误导人
- **EPG 与 M3U 支持 gzip 地址**（`GzipAwareStreams`）。公开 EPG 源基本只提供 `.xml.gz`——
  XMLTV 节目单动辄几十 MB。这类地址返回的是 `Content-Type: application/gzip` 而非
  `Content-Encoding: gzip`，OkHttp 的透明解压不生效，拿到的是裸 gzip 字节。
  判断依据是**魔数** `0x1F 0x8B` 而不是 URL 后缀或 `Content-Type`：两者都不可靠，
  而 XML 与 m3u 都不可能以这两个字节开头。`.m3u.gz` 同样支持
- 新增图文使用手册 [`docs/user-guide.md`](docs/user-guide.md)，13 张真机截图，
  覆盖首次添加播放源、看电视、各设置分类与 Web 管理页；
  组播章节附上代理与直收的实测对比数据
- **解码方式新增「音频软解 + 视频硬解」档**（`PlaybackDecoderMode.SOFTWARE_AUDIO`）。
  实测某些盒子声称支持 AC-3/E-AC-3 直通，`MediaCodecAudioRenderer` 便以直通方式胜出、
  压根不解码，而 HDMI 下游实际解不了，表现为**杜比声道完全没声音**；
  但改用原有的「软解优先」会连视频一起转软解，老盒子软解 1080p 跟不上实时又变成卡顿。
  新档位让音频走 FFmpeg 绕开直通、视频留在硬解，两边都成立

### Fixed

- **修复 4K 频道间换台后所有频道都放不出来**。症状是一串
  `native_window_api_connect returned an error (-22)` + `Failed to initialize decoder`，
  此后每一个频道都起不来。根因在 Surface 而不在流：上一个解码器（尤其 4K sideband 那种）
  释放是异步的，`SurfaceView` 的 BufferQueue 还停在它配置的格式上没断开
  （`dumpsys SurfaceFlinger` 里那块 buffer 仍是 3840x2160），新建的 MediaCodec 连不上。
  实测换源、重建 `ExoPlayer`、前后台切换、静置均无效，只有重启进程能恢复——
  因为 `PlayerView` 复用的是同一个 `SurfaceView`。
  现在收到 `ERROR_CODE_DECODER_INIT_FAILED` 时不再当成「这路流坏了」去换源
  （换源是错的，一路换到底只会把所有源都误判成坏的），
  而是把 `PlayerView` 收起再放出，逼 `SurfaceView` 走一遍
  `surfaceDestroyed` / `surfaceCreated`，然后用新播放器原地重试当前这一路，只重试一次
- **修复 Web 管理页里的中文变成 `?`**。给播放源起中文名保存后全是问号：
  NanoHTTPD 的 `session.parseBody()` 内部是 `new String(postBytes, contentType.getEncoding())`，
  而 `getEncoding()` 在 `Content-Type` 不带 charset 时默认返回 **US-ASCII**，
  浏览器 `fetch` 发 `application/json` 时正是不带的。改为自己按 `Content-Length`
  读原始字节再按 UTF-8 解码，不依赖请求头；并加 1 MiB 上限——服务监听在局域网上且没有鉴权，
  按 `Content-Length` 预分配可被一个超大值直接 OOM 掉
- **修复开着 VPN 时 Web 地址显示隧道地址**。`getActiveNetwork()` 此时返回的就是 VPN，
  而排除虚拟接口的逻辑在它后面、根本到不了。那个地址写到界面上局域网里的手机连不上，
  而物理网卡的地址其实还可用。现在先按接口名过滤，虚拟接口一律退回枚举网卡
- **修复切换解码方式后播放失败**（`ERROR_CODE_DECODER_INIT_FAILED`）。重建播放器时先
  `player.release()` 再由 `initialize()` 调 `playerView.setPlayer(newPlayer)`，而后者会对**旧**
  播放器调 `clearVideoSurfaceView()` 去解绑 Surface——此时旧播放器已释放，消息被直接丢弃
  （`Ignoring messages sent after release`），Surface 永远停在 connected 状态，新建的
  MediaCodec 连不上：`native_window_api_connect returned an error (-22)`，两个解码器依次失败。
  改为**先 `playerView.setPlayer(null)` 解绑、再 release**；`release()` 里同样处理。
  该缺陷在 v1.3.0 中已存在
- **修复 Web 管理地址显示为 `0.0.0.0`**。原实现只读
  `WifiManager.getConnectionInfo().getIpAddress()`，而电视盒子接网线是常态，有线连接时该接口恒返回 0。
  新增 `DeviceIpUtil`：优先取系统认定的活动网络地址，取不到再枚举网卡，
  有线优先于无线并排除 `p2p`/`dummy`/`tun` 等虚拟接口

### Changed

- **Web 管理端口由 9978 改为 9979**，并把这个数字收敛成 `WebServer.PORT` / `buildUrl()`——
  它此前在 Application、播放页、设置页三处硬编码，改端口要同时改三处且很容易漏
- 解码方式由单一全局开关改为**音频与视频分别取值**（`WiTVRenderersFactory`）。
  `DefaultRenderersFactory` 只有一个 `extensionRendererMode`，音视频共用，
  而这两者的最佳取舍常常相反；现在分别覆写 `buildAudioRenderers` 与 `buildVideoRenderers`
- 「软解优先」更名为「全部软解优先」，描述中补充了低端设备上 1080p 可能卡顿的提示
- 新增单元测试 `WiTVRenderersFactoryTest`，直接断言产出的渲染器顺序
  （顺序由 NextLib 的插入逻辑决定，升级时可能变化，只断言配置值不够）

## [1.3.0] - 2026-10-03

本版主题是 **UDP / RTP 组播直播**，并引入 FFmpeg 软解补齐电视盒子硬解常缺的编码。
期间实测暴露并修复了多个既有缺陷。新增 10 个测试类，单元测试总数增至 206 个。

### Added

- **UDP / RTP 组播播放**：新增 `udp://` 与 `rtp://` 频道支持（`MulticastDataSource`）。
  Media3 自带的 `UdpDataSource` 是 `final` 且缺三样直播必需能力：可配 `SO_RCVBUF`、
  按网卡 `joinGroup`、以及 `rtp://` 支持（Media3 的 RTP 耦合在 RTSP 会话里）。
  收包在独立线程完成并经环形缓冲（`PacketRingBuffer`）交给播放器，详见 Fixed 一节。
  新增 `CHANGE_WIFI_MULTICAST_STATE` 权限，播放组播时自动持有 `MulticastLock`
- **RTP 剥头与乱序重排**：`RtpPacketUtil` 解析 RTP 固定头（CSRC / 扩展头 / 尾部 padding），
  `RtpReorderBuffer` 提供 32 包重排窗口，收包路径零内存分配；
  源标注 `rtp://` 但实际推裸 TS 时自动回退为透传
- **组播转单播代理（udpxy）**：设置「组播 / UDP」分类与 Web 管理页均可配置代理前缀，
  配置后 `rtp://239.1.1.1:1234` 自动改写为 `http://<proxy>/rtp/239.1.1.1:1234`。
  绝大多数家宽环境收不到运营商组播（IPTV 走独立 VLAN、WiFi 下组播丢包严重），
  代理是唯一可行的方案
- **组播地址规范化**（`MulticastUrlUtil`）：统一 VLC 风格 `udp://@`、`udp://@@`
  与 SSM 源地址段 `rtp://@src@group:port` 等写法
- **FFmpeg 软解**：引入 `io.github.anilbeesetti:nextlib-media3ext:1.10.0-0.12.1`，
  补上组播 TS 高频的 MPEG-2 视频与 MP2/AC3/DTS 音频。
  ⚠️ 其版本号格式为 `<media3 版本>-<nextlib 版本>`，**升级 Media3 时必须同步升级**，
  否则运行时抛 `NoSuchMethodError`
- **解码方式设置**（`PlaybackDecoderMode`）：硬解优先（默认）/ 软解优先 / 仅硬解。
  切换后立即重建播放器并续播当前频道（`RenderersFactory` 只能在构建 ExoPlayer 时指定）；
  原生库不可用时设置页会给出提示。
  同时开启 `setEnableDecoderFallback(true)`——注意它只在同一渲染器的多个 MediaCodec
  解码器之间回退，**不会**退到 FFmpeg 渲染器，硬解整体不可用时需手动切到「软解优先」
- **组播收流诊断日志**：每 10 秒一条吞吐心跳（包速率 / 码率 / 累计丢包 / 环形缓冲占用）、
  收包超时时打印距上一个包的时长与会话累计量、`SO_RCVBUF` 被内核压缩时告警、
  关流时输出会话总结。用于区分「收流有问题」与「解码跟不上」这两类方向相反的故障
- **debug 构建挂载 ExoPlayer 官方 `EventLogger`**（tag `PlayerManager-ev`），
  可看到掉帧数、渲染器就绪状态、解码器初始化与状态变化原因；
  并新增重缓冲计数日志（`Rebuffer #N ... after only Xms of playback`），
  用于区分「缓冲慢慢耗干」与「起播后几十毫秒就又卡」
- 新增文档 [`docs/multicast-udp-rtp.md`](docs/multicast-udp-rtp.md)：
  配置方式、地址写法、实现要点与完整排查手册
- `PlayerManager.getCurrentResolvedPlaybackUrl()`，与信号源中配置的原始地址区分，
  便于排查组播改写

### Changed

- **缓冲策略按流类型分档**（`SwitchableLoadControl`）：HTTP/HLS 维持原有 35s/90s/6s/15s；
  UDP/RTP（含经 udpxy 代理的）改为 8s/30s/1.5s/3s。组播是实时推流，
  服务端没有可回拉的缓冲，厚缓冲只会单纯增加开播等待。
  两档共用同一内存池，换台时只切阈值、不重建 ExoPlayer
- **直播 TS 解复用调参只作用于组播**（`MulticastAwareExtractorsFactory`）：
  `TsExtractor.MODE_SINGLE_PMT` + `FLAG_ALLOW_NON_IDR_KEYFRAMES` 让组播起播更快，
  但「只有一个 PMT」的假定对来源不明的 HTTP TS（多节目 MPTS、中途重发 PMT）不成立，
  会导致 PID 映射走样（症状为 `PesReader: Unexpected start code prefix`）。
  HTTP 直连 `.ts` 等保持 Media3 默认；HLS 走 `DefaultHlsExtractorFactory`，两档都不影响它
- **release 包限定 ABI 为 `armeabi-v7a` + `arm64-v8a`**（Android TV 盒子全是 ARM），
  避免 FFmpeg 原生库把 x86/x86_64 一起带上；debug 包保留全部 ABI 以便模拟器调试。
  release APK 由约 7.7MB 增至约 18.9MB，其中原生库约 10.3MB

### Fixed

- **组播收包丢包**：原先由 ExoPlayer 的 Loader 线程直接 `receive()`，
  而那条线程还要做 TS 解复用、写采样队列、分配内存。UDP 是推模式，
  内核缓冲（实测被夹到 512KB，8Mbps 下仅约 0.5 秒）一满就永久丢包，
  于是解码器一挣扎或 GC 一停顿就出现突发丢包，坏数据又让解码更糟，形成恶性循环。
  改为独立收包线程 + 2048 个数据报的环形缓冲（约 4MB，8Mbps 下 2.7 秒），
  缓冲写满才丢最旧的并计入 `ringOverflow`。
  **实测同一条源 `rtpLost` 由 71 降至 0，重缓冲振荡消失**
- **组播播放数分钟后卡住、退出频道重进才恢复**：成因是 IGMP 成员关系被上游交换机剪掉，
  重进之所以有效是因为它重新 `joinGroup` 补发了 Membership Report。
  现在收包超时会原地离组再入组（socket 与端口不变），健康的流永不触发，
  默认最多 2 次、约 9 秒后仍无数据才报错换源（`MulticastStallPolicy`）
- **多网卡设备 join 错网卡收不到流**：原先只认 `getActiveNetwork()`，
  而 IPTV 常接在没有公网的以太网口上，Android 不会把它当作活动网络；
  此时在 WiFi 上 `joinGroup` 会「成功」但一个包都收不到，基于异常的回退永不触发。
  改为在所有可用组播网卡上一并 join
- **起播成功后卡在缓冲再也不恢复**：起播超时在 `STATE_READY` 时被取消后从未重新武装，
  之后再进入 `STATE_BUFFERING` 就完全没有定时器看管。
  新增重缓冲看门狗：超时后先原地重开当前线路（新解复用器、新采样队列、时间戳重新对齐），
  连续 2 次无效才换源——单线路频道换源等于放弃播放，应优先原地恢复
- **坏线路被无限重开而不换源**：恢复预算原先在每次进入 `STATE_READY` 时无条件重置，
  而坏源的典型形态正是「重开 → READY 几十毫秒 → 又卡」，于是每次看门狗都被当作第一次尝试，
  上限永远到不了。改为只有持续播放超过 30 秒才算真正恢复
- **暂停后看门狗把播放重新拉起**：退到后台时 `playWhenReady` 已被置假，
  但已武装的看门狗仍会调用 `playCurrentSource()` 将其重置为真，造成后台偷偷续播。
  现在 `pause()` 取消看门狗、`resume()` 在仍卡顿时重新武装，看门狗自身也校验 `playWhenReady`
- **RTP 发送端重启后长时间黑屏**：发送端重启会把序号重置到更小的值，
  落在当前期望值之前的半个序号空间时每个包都被判为迟到，
  最坏要丢 32767 个包（约 43 秒）才会自然追上。现在连续迟到 64 个即按新起点重新同步
- **组播断流时消费侧提前放弃**：消费侧原先只等 `socketTimeoutMs * 2`（6 秒），
  而收包线程要到约 9 秒才用完重入组预算，最后一次尝试还没来得及收包就被放弃
- **udpxy 流被写入磁盘缓存**：`LoggingPlaybackDataSource` 对非 `.ts` 请求同样走缓存委托，
  经 udpxy 代理的无界组播流会被持续写入 96MB 缓存并持续淘汰，造成盒子闪存的无谓损耗。
  非 `.ts` 请求现在一律绕过缓存（副作用：fMP4 封装的 HLS 分片也不再缓存，
  与该设置「使用硬盘缓存预取直播分片」的定位一致）
- **频道列表惯性滚动时切换分组导致崩溃**
  （`IllegalStateException: Cannot call removeView(At) within removeView(At)`）：
  回收带焦点的行会触发 `rootViewRequestFocus()`，焦点落到分组列表项上并同步回调
  `onGroupFocused` → `setAdapter()`，而该列表仍在回收中。
  新增 `RecyclerViewUpdateGate`，在任一列表处于布局/滚动计算中时把更新推迟到下一帧
- **CI 构建失败**：`android-actions/setup-android` 的 `packages` 默认值含已被 Google
  从 SDK 仓库下架的废弃 `tools` 包，`Setup Android SDK` 步骤在任何代码被编译前即退出 1。
  `build.yml` 与 `release.yml` 同步收窄为 `platform-tools`

## [1.2.1] - 2026-04-13

### Changed

- Media3 从 `1.10.0-rc01` 升级到正式版 `1.10.0`，与官方稳定发布对齐
- 对当前项目执行 `testDebugUnitTest` 与 `assembleDebug` 验证，确认现有播放器链路可正常编译并通过单元测试

## [1.2.0] - 2026-04-13

### Added

- 直播播放新增分片预取与命中观测能力，可输出直播分片时长、预取下载耗时、缓存命中率等调试信息，便于分析卡顿、贴边播放与缓存收益

### Changed

- 直播 HLS 分片的预取策略升级：基于修正后的 `EXT-X-MEDIA-SEQUENCE` 跟踪直播窗口，并在 playlist 刷新后立即重算后续分片预取，减少窗口滑动带来的预取抖动
- 新增“启动时刷新 M3U 直播源”设置项，默认开启；进入播放页时可先刷新当前激活订阅，再使用最新频道列表起播，刷新失败时仍回退本地缓存
- 新增“使用硬盘缓存预取直播分片”设置项，默认关闭；关闭时仍保留 `m3u8` 修正能力，但不再启用直播 `ts` 的磁盘预取与缓存命中逻辑
- 直播缓存相关日志与说明文档更新，更方便定位“播放器贴近 live edge 导致预取被抢占”等问题

### Fixed

- 改善部分直播源在播放列表滑动刷新时的分片序号跟踪一致性，降低因窗口更新导致的缓存目标抖动
- 改善直播播放过程中未来分片刚进入窗口却来不及预取的问题，在 playlist 刷新后会立刻按最近播放位置补发一次预取

## [1.1.0] - 2026-03-22

### Added

- HLS 播放列表客户端修正：识别源站将 `#EXT-X-MEDIA-SEQUENCE` 误写为「最后一片序号」时，改写为第一片序号；修正 `##EXT-X-VERSION` 双井号（`HlsMediaSequenceFixUtil` + `M3u8RewritingDataSource` 注入 `DefaultDataSource`）
- 对应单元测试 `HlsMediaSequenceFixUtilTest`
- 首页「设置」分类：可点击的快捷行（`SettingsShortcutEntry` / `SettingsShortcutPresenter`），仅确认后打开设置，避免焦点路过即弹出
- 设置帮助拆分为子项：媒体信息、帮助说明、关于应用；关于中展示构建时间（`BuildConfig.BUILD_TIME_MILLIS`）
- 频道列表长按切换该行收藏（`ChannelListAdapter`）
- 超时换源偏好可在非播放页设置（`MainActivity` / `SettingsActivity` 等展示该分组）

### Changed

- Media3 升级至 **1.10.0-rc01**；`minSdk` 提升至 **23**（与 Media3 1.9+ / AndroidX 对齐）
- 首页设置浮层改为锚定窗口**左下角**；`MainActivity` `onPause` 时收起设置层，避免后台 Activity 仍挂起可见浮层
- 无 M3U 源时空状态：隐藏 Browse 根视图并为「刷新」请求焦点，避免 Leanback 抢走焦点
- 设置抽屉内从**左侧子菜单**按 **右键** 显式回到**右侧主菜单**当前分类，修复切换线路后 `notifyDataSetChanged` 导致焦点链断裂、无法返回父菜单的问题

### Fixed

- `SettingsCollapsibleFragment`：切换播放线路后子菜单刷新，方向键右键无法回到主菜单

[1.7.2]: https://github.com/whyun-android/witv/compare/v1.7.1...v1.7.2
[1.7.1]: https://github.com/whyun-android/witv/compare/v1.7.0...v1.7.1
[1.7.0]: https://github.com/whyun-android/witv/compare/v1.6.0...v1.7.0
[1.6.0]: https://github.com/whyun-android/witv/compare/v1.5.1...v1.6.0
[1.1.0]: https://github.com/whyun-android/witv/compare/v1.0.2...v1.1.0
[1.5.1]: https://github.com/whyun-android/witv/compare/v1.5.0...v1.5.1
[1.5.0]: https://github.com/whyun-android/witv/compare/v1.4.0...v1.5.0
[1.4.0]: https://github.com/whyun-android/witv/compare/v1.3.0...v1.4.0
[1.3.0]: https://github.com/whyun-android/witv/compare/v1.2.1...v1.3.0
[1.2.1]: https://github.com/whyun-android/witv/compare/v1.2.0...v1.2.1
[1.2.0]: https://github.com/whyun-android/witv/compare/v1.1.0...v1.2.0

## [1.0.2] - 2026-03-21

### Added

- 直播 HLS：`BehindLiveWindowException` 时在同源上 `seekToDefaultPosition` + `prepare` 恢复，减少误换源
- 直播稳定性：`MediaItem.LiveConfiguration`（目标/最小离边距离）、`DefaultLoadControl` 缓冲参数上调
- 网络：`DefaultHttpDataSource` 连接/读取超时 + `DefaultMediaSourceFactory`；HTTP `User-Agent` 固定为 `stagefright/1.2 (Linux;Android 7.1.2)`
- EPG 信号信息：将 `avc1` / `mp4a` 等原始 `codecs` 显示为通俗中文说明
- `MediaInfoFormatter` 单元测试；`PlayerManager` 补充 `BehindLiveWindow` 识别相关测试
- 文档：`docs/playback-and-ui-changes.md`（播放与界面改动说明）

### Changed

- 播放页设置抽屉打开时，方向键与确认键用于菜单导航，不再换台或打开频道列表；遮罩不设为可聚焦
- EPG 浮层信号信息去掉视频/音频码率与帧率，仅保留分辨率、编码、采样率、声道

## [1.0.1] - 2026-03-21

### Added

- 播放页菜单键 / F6：右侧设置抽屉（遮罩 + 面板），不离开播放界面
- 设置主菜单在右、子菜单在左：地址管理、切换源（仅播放页）、EPG、播放选项；帮助打开独立弹窗
- `SettingsCollapsibleFragment` 与 `SettingsPanelHost`，播放页与独立设置页共用同一套设置 UI
- 帮助弹窗内单独一行展示应用版本号（`versionName`）
- 应用 Logo：添加 witv 水墨风格图标（mipmap 多密度）及 Android TV banner

### Changed

- `SettingsActivity` 改为全屏承载设置 Fragment；原左右分栏布局移除
- 切换源子菜单仅显示「线路 x」，不展示播放 URL
- 设置抽屉总宽度约 480dp，便于双栏主/子菜单

### Fixed

- 播放器切换频道后陈旧回调干扰新频道播放的问题
- 所有播放源失败后未停止播放器，残留错误状态影响后续频道切换
- 切换频道时旧超时计时器未取消，可能误触发源切换
- 空源列表未清理旧播放状态

### Tests

- 新增 7 个 PlayerManager 单元测试，覆盖频道切换状态隔离、陈旧回调防护、全部失败后恢复等场景

## [1.0.0] - 2026-03-20

### Added

- 项目初始化：M3U 播放源解析与频道列表展示
- ExoPlayer 视频播放，支持 HLS / DASH / TS 流媒体
- 多播放源自动切换（超时 15 秒自动尝试下一个源）
- 手动切换播放源
- 频道上下键切换、数字键直接跳转
- 频道收藏功能（添加 / 取消收藏）
- 启动时自动播放上次观看的频道
- 首次进入频道列表自动播放第一个频道
- EPG 节目信息展示（当前播出 / 即将播出）
- 内置 Web 服务器，支持浏览器管理 M3U 播放源
- Android TV Leanback 支持
- GitHub Actions CI/CD 自动构建与签名发布

### Fixed

- 收藏状态切换后未读取数据库实际状态，导致显示不一致
- 自动播放在 Activity 重建时重复触发
- 刷新播放源时频道 ID 重建导致收藏记录级联删除

[1.0.2]: https://github.com/whyun-android/witv/compare/v1.0.1...v1.0.2
[1.0.1]: https://github.com/whyun-android/witv/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/whyun-android/witv/releases/tag/v1.0.0
