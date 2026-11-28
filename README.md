# openp2p-magisk

把 openp2p 官方 Android 客户端做成 Magisk / KernelSU 模块。刷入即开机自启，模块页里自带一个配置界面，不用装官方 App。

## 在手机里配置

模块带 WebUI。KernelSU 管理器里进入 模块 → OpenP2P → 「打开」，就是这个界面：

- 状态点分三档：绿色「运行中」（进程在且有到服务端的连接）、橙色「重连中」（进程在但没连上，后面写「已断开 N 分钟」）、灰色「未运行」；右上角是**开机自启开关**（默认开），页面右上角显示的是 openp2p 自己的版本号
- 网络信息：内网 IP、公网 IPv4、IPv6（跟控制台设备页显示的是同一份数据，取自客户端日志里的 `publicIP:` / `IPv6:`），**点一下复制**
- 启动 / 停止 / 重启，带图标和配色，当前状态下用不了的那个自动置灰
- 节点名右边一个铅笔，点开就地变成输入框（✓ 保存 / ✕ 取消 / 回车保存），**保存后自动重启生效，不用再点重启**；提示语会告诉你服务端最后接受的是哪个名字
- Token 一行：密码框，已配置过时占位符写「token 已配置」；输入框里**有内容时**右侧才出现小眼睛，点一下看明文，空着说明已经配好了，没什么可看的
- 「管理页」整行跳系统浏览器打开 console.openp2p.cn
- 「运行日志」默认折叠，折叠时露一行最新日志；展开后有刷新 / 清空 / 诊断 / 导出
- **常驻通知**开关（默认开），开启后通知栏常驻一条连接状态，详见下面「常驻通知」一节
- **模块更新**一行：检查新版本，查到后一键下载安装，重启生效。目前只有手动检查，没有定时自动更新
- 页面开着时每 5 秒自己刷一次状态，不用手动点；每 30 秒拉一次完整信息（网卡、版本号）
- 页脚是 GitHub 图标（点开 Releases 页）和模块修订号 `v3.25.14-r21`——右上角那个 `v3.25.14` 是 openp2p 的版本，`-rN` 才是我们这层脚本/界面的版本

模块列表里那一行描述会跟着状态变：`[运行中] Xiaomi 14 · v3.25.14`、`[已停止]`、`[未配置 Token]`，不用点进去也知道跑没跑。

**入口依赖管理器版本。** KernelSU 官方管理器要较新的版本才认模块里的 `webroot`（模块页出现「打开」按钮就是支持）。Magisk 官方 App 没有 WebUI，需要装 [MMRL](https://github.com/MMRLApp/MMRL) 或 KsuWebUIStandalone 才能打开同一个页面。

没有 WebUI 也不影响使用，命令行完全等效，见下面的命令表。

## 它到底装了什么

官方分发包里的 `openp2p-<ver>.android-arm64.tar.gz` 就是一个 Go 静态二进制（`GOOS=android`、`GOARCH=arm64`、`CGO_ENABLED=0`，10 MB），P2P 打通、握手、转发全在这个二进制里。官方 APK 只是 Kotlin 外壳加 gomobile 绑定，界面只有登录页。

模块把二进制放进模块目录，`/data/adb/openp2p/openp2p` 软链过去，开机由 `service.sh` 拉起，`daemon.sh` 负责挂了 5 秒重拉。配置只有一件事要做：填 token。转发规则在 [console.openp2p.cn](https://console.openp2p.cn) 网页端按节点配置，客户端登录后服务器自动下发，这也是官方 App 唯一起作用的地方。

## 支持范围

| 项 | 情况 |
| --- | --- |
| 端口转发 / 内网穿透（TCP、UDP） | 支持。手机上的端口可被其他节点访问，也可以反过来访问别的节点 |
| 架构 | 只支持 arm64（arm64-v8a） |
| 系统 | Android 8 及以上（更低的没测） |
| SD-WAN 组网（网络模式） | 不支持 |

网络模式不支持是编译期决定的：`core/optun_android.go` 里 TUN 的 `Start/Read/Write` 全是桩，读写靠 Java 侧 `VpnService` 喂包。命令行方式没有 VpnService，改配置也换不出来。要组网只能用官方 App。

## 安装

1. 从 [Releases](../../releases) 下载 `openp2p-<ver>-module.zip`
2. Magisk 或 KernelSU 的模块页，从本地安装，重启
3. 进模块页点「打开」，把 token 填进去（在 console.openp2p.cn 的「我的」页面复制），点「保存并启动」
4. 回到控制台，设备列表里应该出现这台机器

命令行版本：

```sh
su -c o2p token 14970667620017705323
su -c o2p status
```

节点名自动取机型名（`ro.product.marketname`，例如 `Xiaomi 14`），它就是控制台设备列表里显示的名字。控制台本身不给改这个名字（只能改备注），要换就点模块界面里节点名右边的铅笔，或者 `su -c o2p node <8-31 个字符>`。名字里带空格没问题（`Xiaomi 14` 就是带空格的），8–31 字节。

**节点名是服务端说了算的。** 本地写进去的名字只是「申请」，登录成功后客户端会用服务端返回的 `rsp.Node` 覆盖本地配置并写盘（`core/p2pnetwork.go` 的 `MsgLogin` 分支：`setNode(rsp.Node)` + `gConf.save()`）。名字在服务端不可用（被别人占用）时，回包会带一个随机后缀，比如填 `Xiaomi-14` 变成 `Xiaomi-14-6WybQ0fi`，所以 `o2p node` 现在会等 `login ok` 再读回真实名字并把结果打出来。遇到被改名就换一个更特别的，比如 `Xiaomi-14-softbreeze`。

**改节点名 = 在控制台换一台设备。** 服务端是按节点名做设备标识的（`core/config.go` 里的 `NodeNameToID`），名字一变就是新设备：旧设备留在列表里变成离线，挂在它下面的转发规则不会跟过来。所以老版本留下的 `android-xxxxxx` 被自动改成机型名之后，去控制台把旧的那台删掉就行。

反过来也成立：把名字改回原来的 `android-xxxxxx`，认回来的就是控制台里那台旧设备，它的转发规则、备注都还在。

```sh
su -c o2p node android-e06696   # 认回旧设备（这个名字是锁定状态，开机不会再被改成机型名）
su -c o2p node auto             # 解锁，恢复按机型自动命名
```

`o2p node` 会写一个 `node_locked` 标记，之后开机不再自动改名字。

## 命令

| 命令 | 作用 |
| --- | --- |
| `o2p` / `o2p status` | 版本、节点名、token、进程状态、开机自启、本地规则条数 |
| `o2p token <TOKEN>` | 写入 token 并重启服务 |
| `o2p node <名字>` | 固定节点名（8-31 字符），并锁住不让开机自动改名；`o2p node auto` 解锁 |
| `o2p link` | 有没有到服务端的 ESTABLISHED 连接（0=通 1=断），守护和界面都用它 |
| `o2p start` / `o2p stop` / `o2p restart` | 手动控制 |
| `o2p autostart on` / `off` | 开机自启开关（界面里也有同一个开关） |
| `o2p notify on` / `off` / `test` | 常驻通知开关，`test` 立刻发一条并回显系统返回的结果 |
| `o2p update check` | 查 GitHub 上最新模块版本，输出 `cur/latest/new/url` |
| `o2p update install` | 下载并交给 ksud（或 magisk）安装，重启后生效 |
| `o2p log [行数]` | 看日志，默认 60 行 |
| `o2p clearlog` | 清空两份日志（客户端 + 守护） |
| `o2p diag` | 环境、进程、DNS、最近日志，一眼看出卡在哪 |
| `o2p export` | 诊断包写到 `Download/openp2p-<时间>.txt`，可直接发给别人看 |
| `o2p config` | 打印 config.json |

模块页的「操作」按钮等同于 `o2p status`。某些 ROM 上 `/system/bin` 被写保护导致 `o2p` 找不到，直接用 `/data/adb/openp2p/o2p status`。

`o2p stop` 会写一个停止标记，之后开机不会自启；`o2p start` 清掉标记，恢复自启。想让机器重启后不自动跑、但又不想手动停，用 `o2p autostart off`（或界面上的开关）——它只影响下次开机的行为。

## 会不会被系统杀掉 / 会不会掉线

**划掉 KernelSU 的后台不影响它。** 从模块页点「启动」时，命令是 `ksu.exec` 起的，那个 shell 属于管理器的进程组；Android 划掉最近任务会 `kill(-pgid)`，`nohup` 只挡 `SIGHUP`，挡不住整组收到的 `SIGKILL`，客户端就跟着一起死。现在 `o2p start` 和 `service.sh` 都用 `setsid` 起守护（`pgid` 等于自己的 pid，自成会话），管理器怎么退、`magiskd` 怎么重启都跟它没关系。核对：

```sh
awk '{print "pid="$1, "ppid="$4, "pgid="$5, "sid="$6}' /proc/$(pidof openp2p)/stat
```

`pgid` 和 `sid` 都等于它自己的 pid，就说明已经独立成会话了（`ppid=1` 是正常的，被 init 收养）。

**会被 LMK 杀掉，但拉得回来。** 实测过一次：客户端在 `P2PNetwork init` 中间直接消失，日志里连一行错误都没有（被 `SIGKILL` 只能是这样），守护 20 秒后才把它拉起来。所以现在 `daemon.sh` 给守护自己和客户端都写 `oom_score_adj = -1000`（root 才有权限，等于不参与 LMK 打分），重启间隔也从 20 秒缩到 5 秒。

**进程活着 ≠ 连着——所以界面不再只看 `pidof`。** 守护每 10 秒查一次 `/proc/<pid>/fd` 里这个进程有没有一条 `ESTABLISHED`（`/proc/net/tcp` 的 `st=01`）连到服务端端口，连续 3 分钟都没有就整只重启（客户端自己 60 秒读超时会重连，但卡在重连循环里时它不退出）。界面和模块列表的状态也跟着分三档：

- 绿色 `运行中`：进程在，且有到服务端的连接
- 橙色 `重连中`：进程在，但没连上——这时控制台就是离线，下面还会写「已断开 N 分钟」
- 灰色 `未运行`

断开时刻由守护写在 `run/offline_since`，界面只负责格式化，所以不用解析日志里的 UTC 时间戳。

**走代理是掉线的主要外因。** 日志里出现 `dns resolved api.openp2p.cn -> [198.18.x.x]` 就是代理的 fake-ip（真实地址是 `124.221.80.223`，腾讯云），长连接会随代理重载配置、切节点被掐断（表现为 `close 1006 (abnormal closure)`）。

要注意 **fake-ip 不一定来自手机上的 Clash**。`198.18.0.0/15` 是保留网段，公网根本不可路由；客户端却能 `login ok`，说明链路上确有一层代理在转发。这层代理可能在三个位置：

| 位置 | 判定 |
| --- | --- |
| 手机上（Clash / v2rayNG / sing-box 的后台服务，App 界面关掉服务还在跑） | `o2p diag` 打出 VPN 接口（`tun0` 之类），且到服务端的路由走它 |
| 同一 Wi-Fi 的路由器（OpenClash / ShellClash，或 DNS 劫持） | `o2p diag` 显示流量走 `wlan0`、本机 **没有** VPN 接口 |
| 手机走了别人分享的热点，热点那台设备在做代理 | 同上，走 `wlan0` / `rmnet0`，没有 tun |

`su -c o2p diag` 会直接打出「走哪个网口 / 默认路由 / VPN 接口 / 代理位置」四行。确认位置之后，在**那一层**给 `openp2p.cn` 加直连规则（Clash 系：`DOMAIN-SUFFIX,openp2p.cn,DIRECT`）。

**客户端自己也会周期性断开重连，这是它本来的行为。** `core/p2pnetwork.go` 的 `readLoop` 里超时是硬编码的：60 秒收不到服务器任何消息就 `close` + 重连。日志长这样：

```
ERROR ReadMessage timeout after 1m0s
INFO  got restart channel
INFO  P2PNetwork init start
INFO  login ok. user=softbreeze, node=...
```

从断到重新登录大约 15–20 秒（还要重做一遍 NAT 探测），**这段时间控制台就是「离线」**。运营商 CGNAT 会改映射、空闲连接被中间设备回收，都会触发。判断是不是走了代理，看日志里 DNS 解析出来的地址——`198.18.x.x` / `198.19.x.x` 是代理的 fake-ip，真地址是 `124.221.80.223`。

所以控制台偶尔闪一下离线是正常的。要是长时间回不来：

```sh
su -c o2p status   # 进程在不在
su -c o2p log 100  # 是不是卡在 ReadMessage timeout 循环，还是根本没 login ok
```

真要看是不是活着：`o2p status` 里那一行「进程 : 运行中 (pid …)」，`o2p diag` 还会顺带打出 `oom_score_adj`。

唯一会让它停下的：模块被禁用/卸载、`o2p stop`、或把「开机自启」关掉后重启。

共享带宽默认 10 Mbps（`ShareBandwidth`），只在私有网络用就把 `config.json` 里改成 0，改完 `o2p restart`。

## 文件位置

```
/data/adb/modules/openp2p/      模块本体，升级时整体替换
/data/adb/openp2p/config.json   配置，升级不丢
/data/adb/openp2p/autostart     开机自启开关（on / off）
/data/adb/openp2p/notify        常驻通知开关（on / off），没有这个文件当开启
/data/adb/openp2p/log/          openp2p.log（客户端日志）、service.log（守护进程日志）
/data/adb/openp2p/update/       更新检查结果和下载下来的 zip
```

## 常驻通知

分两条路，优先走第一条：

**1. 模块自带的 `notify.dex`（默认）**

`cmd notification post` 是 AOSP 的通用调试命令，参数里根本没有 ongoing（`FLAG_ONGOING_EVENT`），发出来的通知一定能划掉——这不是调参能解决的。真正的常驻只能自己构造 `Notification` 对象，所以模块里带了一个 4 KB 的 dex，守护用 root 跑：

```
CLASSPATH=/data/adb/modules/openp2p/notify.dex app_process /system/bin o2p.Notify "<正文>" "<包名>/<类名>"
```

它跟普通 App 一样调 `NotificationManager.notify`，因此可以：

- `setOngoing(true)`——**系统层面划不掉**，清理通知时也不会被清掉
- `IMPORTANCE_LOW` + `setSound(null)`——每 30 秒刷新正文不会响
- contentIntent 指向管理器主界面，**点通知直接进模块页**
- 客户端停止 / 关闭开关时 `o2p.Notify --cancel` 撤掉，不会留一条假的「运行中」

拿 Context 依次试两条：`ContextImpl.createSystemContext`（轻，只建 Context，不 attach 进程）、`ActivityThread.systemMain`（会走 attach，在非 system_server 进程里常抛 `Unable to create application`）。都失败就完全绕开 Context，用 binder 直接调 `INotificationManager`（自己建静音渠道 + 手工构造 Notification），通知照样常驻，只是点它不跳转——PendingIntent 必须要 Context。

源码在 `tools/notify/o2p/Notify.java`，重新编译：`scripts/build-notify.sh`（需要 JDK + Android SDK build-tools，产物是 `module/notify.dex`）。

**2. 退回 `cmd notification post`**

dex 跑不起来时（ROM 不允许 root 起 app_process、SELinux 拒绝、没有 app_process）自动降级，判定规则：返回码 0 且输出里没有 `usage:` / `Exception` / `Error`。不能要求输出为空——这台小米成功时会打印 `posting: Notification(channel=shell_cmd ...)`；也不能只看返回码——遇到不认识的参数它同样返回 0，只打一段 usage。

这条路没有 ongoing，通知能划掉，靠守护每 30 秒重发补回来（最多 30 秒自己回来）。发送顺序：`su - shell -c` 切 shell 身份 → 带 `-o` → 不带 `-o` → 最朴素。

**正文**

不显示设备名，显示真正会变的：

- 连着：`已连接 1 小时 6 分 · 共享 10Mbps · 192.168.6.245`
- 断了：`重连中 · 已断开 3 分钟`

「已连接多久」由 `run/up_since` 记起点（连上就写，断了就删），跟界面上的状态是同一套判据（`/proc/net/tcp` 里的 ESTABLISHED）。

**开关与诊断**

界面里「常驻通知」右边有「测试」按钮，命令行等价 `su -c o2p notify test`。它会依次试：自带 dex → `su - shell` → 带 `-o` → 不带 `-o` → 最朴素，再给 `dumpsys notification` 里的记录数、`shell_cmd` 渠道的 importance、两个包的 `POST_NOTIFICATION` appops 状态。appops 是 `deny` / `ignore` 时自动改成 `allow`。

判据：

- `自带 dex -> 成功（真常驻，划不掉）`：走的就是第一条路，应该划不掉。
- `自带 dex -> rc=... java.lang...`：dex 这条路在这台机器上不通，已退回第二条，看下面的结果。
- `通知进了系统，看不到就是被系统折叠或关了通知权限`：去 设置 → 通知与状态栏 → 应用通知管理 → 右上角显示系统应用 → 找 `Shell` / `Android 系统`，把「允许通知」打开。

## 日志回收

客户端自己按 `MaxLogSize`（配置里 1 MB）轮转到 `openp2p.log.0`，`service.log` 是守护写的、没人管。`daemon.sh` 每分钟调一次 `o2p rotate`：

- 任一文件超过 256 KB 就保留最后 500 行重写（客户端以 `O_APPEND` 打开，截断后下一次写仍落在末尾，不会写坏）
- 轮转出来的多份旧文件只留最近一份，其余删掉

## 更新

只做**手动**检查：界面里点「检查」才查（`o2p update check`）。没有定时自动更新，也不会有后台偷偷装包。

查询顺序是先 `github.com/<repo>/releases/latest` 的重定向，拿不到再问 `api.github.com`。大陆网络下 `api.github.com` 经常被单独阻断而 `github.com` 网页照常能开，反过来才是少见情况，所以网页在前。资产地址从 `releases/expanded_assets/<tag>` 页解析，解析不到就按打包规则拼 `openp2p-<上游版本>-module.zip`。

https 请求先做正常证书校验，只有报证书错误（`/etc/ssl/certs` 为空时 curl 必然报这个）才退回 `-k` 重试一次；网络超时不重试，免得白等。失败时界面和命令行会原样贴出 curl 的报错，不再只说一句「查询失败」。

- 查到新版本后按钮变成「更新」，点了下载并调 `ksud module install`（Magisk 环境退到 `magisk --install-module`）
- 装到 `modules_update`，**重启手机才生效**，对正在跑的进程没有影响
- 下载走设备的 `curl`，没有就试 `busybox wget`；两个都没有会在界面直接说明，只能去 Releases 页手动下
- 用 `curl` 前先校验下载到的文件头是 `PK\x03\x04`，防止拿到代理的错误页

这个仓库自己的版本号是 `上游版本-rN`（`3.25.14-r21`），`o2p update check` 比的是完整 tag，所以只改了脚本或界面也会提示更新。

## 卸载

模块页点卸载（Magisk 是删除模块），**然后重启**。KernelSU 的 `prune_modules` 和 Magisk 的启动清理都是在下次开机时才跑 `uninstall.sh`、再删模块目录。

`uninstall.sh` 按顺序做这几件事：

1. 写 `run/stopped` 停止标记，守护循环不会再把客户端拉起来
2. `pkill` 守护循环 + `kill` 客户端，5 秒还不退就 `kill -9`
3. 清 `OPSDWAN` iptables 链（SD-WAN 专用，安卓上 TUN 是桩走不到，留着也清一遍）
4. `rm -rf /data/adb/openp2p`，配置、token、日志、pid、软链整棵删掉

**所以卸载后 token 也没了**，重装要重新填。想留着就先备份 `/data/adb/openp2p/config.json`，重装后拷回去再重启。

重启之前 `su -c o2p` 还能敲（软链指向已删目录会报错），`/system/bin/o2p` 这个 overlay 也要等重启才消失。想立刻停掉客户端又不想重启，用界面上的「停止」。

覆盖安装（同 id 装新版本）不会执行 `uninstall.sh`，配置保留。唯一例外是「先卸载、没重启就直接装新版」——这时 `/data/adb/modules_update/openp2p` 存在，脚本判断为覆盖重装，跳过清理。

## 几个实现上的坑

**TLS 必须跳过校验，否则登录不上。** Go 的 `x509.SystemCertPool()` 只认 `/etc/ssl/certs/ca-certificates.crt` 那一串 Debian/Alpine 路径，Android 上都不存在（系统证书在 `/system/etc/security/cacerts/`，还是散列目录）。二进制里只内置了三张根证书，服务器的自签证书链对不上就 `login error`，控制台永远看不到这台设备。所以配置里默认 `"TLSInsecureSkipVerify": true`，`daemon.sh` 把它翻成 `-insecure` 传给客户端。要严格校验证书就把这一项改成 `false`，但很可能就登不上了。

**参数走命令行，不完全指望 config.json。** `core/config.go` 的 `parseParams` 里，命令行参数优先级最高（`fset.Visit` 会覆盖配置文件的值），而且 `flag.ExitOnError` 遇到不认识的参数会直接退出。所以 `daemon.sh` 把 token / node / serverhost / port / bandwidth / loglevel / insecure 全部从 `config.json` 读出来显式传过去，配置里哪个键名写歪了都不影响启动。日志里能看到实际使用的完整命令行。

**DNS。** 这个二进制用 Go 内置解析器（`CGO_ENABLED=0`），读 `/etc/resolv.conf`。Android 上没有这个文件，官方 App 能上网是因为 gomobile 编译时开了 cgo，走 bionic。模块通过 overlay 提供 `system/etc/resolv.conf`（223.5.5.5 / 119.29.29.29 / 114.114.114.114）。就算 overlay 没生效也有兜底：客户端自己会再拿 119.29.29.29 解析一次（`core/common.go` 的 `lookupWithCustomDNS`）。所以 DNS 通常不是卡点，`o2p diag` 里能看到实际解析结果。

**不用 `-d`。** 官方 daemon 模式依赖 `openp2p-cn/service` 注册系统服务，Android 没有 systemd，跑起来是空转。所以用模块自带的 `daemon.sh` 守护。

**配置不在模块目录。** `core.Run()` 一进来就 `os.Chdir(filepath.Dir(os.Args[0]))`，配置跟着二进制走。模块升级会替换整个模块目录，所以二进制留在模块里，配置放在 `/data/adb/openp2p`，靠软链让 chdir 落到配置目录。

**节点名要自己给。** `core/common.go` 的 `defaultNodeName()` 用 `os.Hostname()`，Android 上这个值固定是 `localhost`，几台设备刷同一个模块就会撞名。模块按 `ro.product.marketname` → `ro.product.model` → `ro.product.device` 的顺序取机型名写进配置，空着或还是老版本生成的 `android-xxxxxx` 才改；名字会被清洗成 `[A-Za-z0-9 ._+-]`（要塞进 JSON 和 sed 替换串，引号、`&` 会破坏配置），不足 8 字符补随机后缀，超 31 字符截断。

**从 WebUI 启动的进程不能挂在管理器 shell 上。** `ksu.exec` 每执行一次开一个 root shell，命令返回就关。所以启动走 `nohup sh daemon.sh &`，让守护循环脱离那个 shell，关掉管理器也不会掉线。

## WebUI 用到的接口

- `ksu.exec(cmd, optionsJson, 回调名)`：回调 `(code, stdout, stderr)`。老管理器只有两参形式，页面里做了回退，再不行 20 秒超时；返回值统一成数字和字符串（有的管理器给的是字符串码或行数组）。
- `ksu_download.openExternal(url)`：跳系统浏览器打开管理页，没有这个接口就退回 `am start`。
- 页面里的命令不依赖 PATH，也不依赖软链：依次探测 `/data/adb/openp2p/o2p`、`/data/adb/modules/openp2p/o2p`、`/data/adb/modules_update/openp2p/o2p`，挑第一个真实存在的。状态读不出来时页面会顺带打印这三个路径和进程号，用来区分「脚本不在」和「脚本在但执行失败」。

## 自动构建

`.github/workflows/build.yml` 每天 19:00 UTC（北京 03:00）跑一次：

1. 调 `https://api.openp2p.cn:27183/api/v1/update?fromver=0&os=android&arch=arm64`，返回的 URL 里带版本号
2. 跟已有 Release 比，同版本同修订号直接跳过
3. 有新版本就下载 tar.gz、解出二进制、用 `scripts/build.sh` 打成模块 zip
4. 发 Release（tag `v<版本>-r<修订号>`），同时上传 Actions artifact

**模块修订号。** 上游版本不动、只改了脚本或界面时，光推代码发不出新包（第 2 步会跳过）。所以模块有自己的一套修订号，写在 `module/rev` 里（纯数字）：**改完模块内容把它加 1 再推**，tag 就变成 `v3.25.14-r3`，`module.prop` 里的 `version` 也会带上 `-r3`，装到手机上能看出刷的是哪一版。`versionCode` = `版本号压成 6 位 × 100 + 修订号`。

手动跑：Actions → build-module → Run workflow，可以填版本号（修订号仍从 `module/rev` 读）。

本地构建：

```sh
bash scripts/latest.sh              # 打印 VER / URL
curl -fsSLk -o pkg.tar.gz "<URL>"
tar xzf pkg.tar.gz
bash scripts/build.sh 3.25.14 openp2p openp2p-3.25.14-module.zip
```

Windows 上用 Git Bash 打出来的 zip 里文件权限是 0，只适合看结构，真机刷入请用 CI 产物或 WSL / Linux 上打包。

## 关于版本号

GitHub 上的官方 release 停在 `v3.25.11`，新版本只在官方分发服务器（`console.openp2p.cn/download/v1/`）上发，控制台页面登录后从 `/api/v1/devices` 拿到 `latestVer` 再拼下载地址。这个仓库跟分发服务器走，写这份文档时是 `3.25.14`。

用的接口是控制台自己也在用的公开端点，不需要登录。哪天 openp2p 改了接口，`scripts/latest.sh` 会直接报错退出，不会悄悄打出旧版本。
